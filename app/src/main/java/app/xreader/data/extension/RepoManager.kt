package app.xreader.data.extension

import app.xreader.core.error.AppError
import app.xreader.core.error.AppResult
import app.xreader.data.db.ExtensionRepo
import app.xreader.data.db.ExtensionRepoDao
import app.xreader.data.db.InstalledExtension
import app.xreader.data.db.InstalledExtensionDao
import app.xreader.data.db.TrustState
import app.xreader.data.extension.ExtensionPermissions.Companion.encode
import app.xreader.data.net.HttpTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File

/**
 * Repositories and installs (PLAN §5/§9.1):
 *
 * - A repo is a user-added index URL. The first fetch PINS the index's
 *   SHA-256 (trust on first use); a later index that doesn't match
 *   the pin is NOT silently accepted — the fetch reports
 *   [IndexFetch.Changed] and the user must explicitly accept the new
 *   list. (A changed index can mean a new maintainer — or a hijack.)
 * - Installs verify bytes against the index-declared hash before
 *   anything is written as trusted.
 * - Updates follow [TrustEngine]: changed fingerprint or widened
 *   permissions stage into pending-* files, freeze the extension,
 *   and wait for re-trust; the live artifact is never overwritten
 *   before the user accepts.
 * - "Add source from link" sources live in a built-in repo row
 *   ("My link sources") so they get the same fingerprint/trust life
 *   as everything else (Amendment 7).
 */
class RepoManager(
    private val repoDao: ExtensionRepoDao,
    private val extensionDao: InstalledExtensionDao,
    private val store: ExtensionStore,
    private val transport: HttpTransport,
    private val service: ExtensionService,
    private val sessionStore: SessionStore,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    /** Keiyoushi player (K6): the player's own uninstall, by
     * package name — wired to KeiyoushiPlayerManager.uninstall
     * in production. KEIYOUSHI rows route through it from
     * every manager removal path (repo removal, single
     * uninstall): the generic cascade knows nothing of the
     * player record, the .ext file in keiyoushi-exts/, the
     * live registry or the namespaced prefs, and would orphan
     * all four. Null in tests that don't exercise the player
     * track (the generic steps then apply, as before K6).
     * Declared last: every existing construction is
     * positional over the parameters above. */
    private val keiyoushiUninstaller:
        (suspend (packageName: String) -> Unit)? = null
) {

    sealed interface IndexFetch {
        data class Fetched(val index: RepoIndex, val sha256: String) : IndexFetch
        /** The index changed since it was pinned — needs the user's OK. */
        data class Changed(
            val index: RepoIndex,
            val pinnedSha256: String,
            val newSha256: String
        ) : IndexFetch
    }

    private val repoJson = Json { ignoreUnknownKeys = true; isLenient = true }

    /** v1.5.10 (C1) named test seam: how many times the epoch
     * CURRENT branch has parsed a stored permissions blob.
     * The gate (V1510EpochPreCheckTest) asserts a matching
     * row costs ZERO parses under the string pre-check, and
     * a drifted blob costs exactly one. Test scaffolding
     * only — no production behaviour reads this. */
    var epochCurrentParseCount: Int = 0
        private set

    // ── repos ───────────────────────────────────────────────────────

    /** What adding a repository URL turned out to be (v1.0.1). */
    sealed interface AddRepoOutcome {
        /** v1.3.1 (item 59): [sourceCount] is the REAL number of
         * sources the parsed index carried — the add screen's
         * outcome line quotes it, never a guess. */
        data class Added(
            val repo: ExtensionRepo,
            val sourceCount: Int = 0
        ) : AddRepoOutcome
        /** The URL is another reader app's repository — Xreader
         * can't install those packages, but it can build its own
         * sources for the same sites (the UI lists them). */
        data class Foreign(val format: RepoFormat.ForeignRepo) : AddRepoOutcome
        data class Failed(val error: AppError) : AddRepoOutcome
    }

    /**
     * Detection-aware repo add (v1.0.1): the fetched text is
     * classified FIRST ([RepoFormatDetector]) — a Mihon / LNReader /
     * Legado / generic foreign index is never a raw format error.
     *
     * v1.0.9: the paste is normalised FIRST ([RepoLinkNormaliser])
     * and the candidate index URLs are walked in order — a repo
     * page link, a directory link, an `owner/repo` shorthand and
     * every sibling index shape resolve to the same repo. A stub
     * index (upgrade nags only) never ends the walk; it is the
     * answer only when nothing better exists.
     */
    suspend fun addRepoOrDetect(
        name: String,
        indexUrl: String,
        onStage: (String) -> Unit = {}
    ): AddRepoOutcome {
        // v1.2.2 crash net: the walk's parsers guard their own
        // work, but the caller launches uncaught — any escape
        // (a transport throwing past its contract, an Error
        // from a pathological index body) must land as an
        // honest failure, never as an app crash. (First
        // external crash report, 2026-10-31.)
        // v1.3.1 (item 59): [onStage] reports plain-words stages
        // ("Fetching the list…" / "Reading the sources…") so a
        // minutes-long fetch on a slow connection is never a
        // silent form again.
        return try {
            addRepoOrDetectWalk(name, indexUrl, onStage)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            AddRepoOutcome.Failed(
                AppError.ParseFailed(
                    "repository",
                    "something went wrong while reading that link — nothing was added"
                )
            )
        }
    }

    private suspend fun addRepoOrDetectWalk(
        name: String,
        indexUrl: String,
        onStage: (String) -> Unit = {}
    ): AddRepoOutcome {
        val candidates = RepoLinkNormaliser.candidates(indexUrl)
            .ifEmpty { listOf(indexUrl) }
        var stub: RepoFormat.ForeignRepo? = null
        var firstFailure: AddRepoOutcome.Failed? = null
        for (candidate in candidates) {
            val outcome = detectCandidate(name, candidate, hops = 0, onStage = onStage)
            when (outcome) {
                is AddRepoOutcome.Added -> return outcome
                is AddRepoOutcome.Foreign -> {
                    if (outcome.format.stubIndex) {
                        if (stub == null) stub = outcome.format
                    } else {
                        return outcome
                    }
                }
                is AddRepoOutcome.Failed ->
                    if (firstFailure == null) firstFailure = outcome
            }
        }
        stub?.let { return AddRepoOutcome.Foreign(it) }
        return firstFailure ?: AddRepoOutcome.Failed(
            AppError.ParseFailed("repository", "the link couldn't be read")
        )
    }

    /** One candidate index URL: fetch + classify, following the
     * pointer files (repo.json's index_v2, a tachiyomix
     * extensionListUrl, an index.pb pointer) up to two hops. */
    private suspend fun detectCandidate(
        name: String,
        url: String,
        hops: Int,
        onStage: (String) -> Unit = {}
    ): AddRepoOutcome {
        onStage("Fetching the list…")
        if (url.endsWith(".pb")) {
            val bytes = when (val raw = downloadBytes(url)) {
                is AppResult.Err -> return AddRepoOutcome.Failed(raw.error)
                is AppResult.Ok -> raw.value
            }
            onStage("Reading the sources…")
            if (bytes.size > MAX_INDEX_BYTES) {
                return AddRepoOutcome.Failed(
                    AppError.ProviderDown("repository", detail = "the list was too large")
                )
            }
            val index = PbIndexReader.read(bytes)
            val pointer = index?.extensionListUrl
            if (index != null && index.extensions.isEmpty() &&
                !pointer.isNullOrBlank() && hops < 2
            ) {
                return detectCandidate(name, pointer, hops + 1, onStage)
            }
            return when (val format = RepoFormatDetector.detectPb(bytes)) {
                null -> AddRepoOutcome.Failed(
                    AppError.ParseFailed(
                        "repository",
                        "the binary index (index.pb) couldn't be read"
                    )
                )
                else -> AddRepoOutcome.Foreign(format)
            }
        }
        val body = when (val raw = fetchRaw(url)) {
            is AppResult.Err -> return AddRepoOutcome.Failed(raw.error)
            is AppResult.Ok -> raw.value
        }
        onStage("Reading the sources…")
        // Pointer files: repo.json names the real (v2) index; a
        // tachiyomix JSON index may likewise point at a separate
        // extension-list file. Follow either, once or twice.
        if (hops < 2) {
            pointerTarget(body)?.let { target ->
                return detectCandidate(name, target, hops + 1, onStage)
            }
        }
        return when (val format = RepoFormatDetector.detect(body)) {
            is RepoFormat.ForeignRepo -> AddRepoOutcome.Foreign(format)
            is RepoFormat.Unknown ->
                AddRepoOutcome.Failed(AppError.ParseFailed("repository", format.reason))
            RepoFormat.XreaderIndex ->
                when (val added = addRepo(name, url)) {
                    is AppResult.Ok -> {
                        // v1.3.1 (item 59): count from the index
                        // addRepo just stored — a local re-parse,
                        // no second fetch on a slow link.
                        val count = runCatching {
                            store.readText(store.repoIndexFile(added.value.id))
                                ?.let { stored ->
                                    (parseRepoIndex(stored) as? AppResult.Ok)
                                        ?.value?.packages?.size
                                }
                        }.getOrNull() ?: 0
                        AddRepoOutcome.Added(added.value, count)
                    }
                    is AppResult.Err -> AddRepoOutcome.Failed(added.error)
                }
        }
    }

    /** The URL a pointer body names, or null when [body] isn't a
     * pointer: repo.json's `index_v2`, or a tachiyomix object's
     * `extensionListUrl` when it carries no inline list. */
    private fun pointerTarget(body: String): String? {
        val root = runCatching {
            repoJson.parseToJsonElement(body) as? JsonObject
        }.getOrNull() ?: return null
        (root["index_v2"] as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.startsWith("http") }
            ?.let { return it }
        if (root["extensionList"] == null) {
            (root["extensionListUrl"] as? JsonPrimitive)?.contentOrNull
                ?.takeIf { it.startsWith("http") }
                ?.let { return it }
        }
        return null
    }

    /** Raw text fetch (v1.0.1: the Legado import path reads source
     * files from a URL through the same transport). */
    suspend fun fetchText(url: String): AppResult<String> = fetchRaw(url)

    suspend fun addRepo(name: String, indexUrl: String): AppResult<ExtensionRepo> {
        val (index, rawBody) = when (val fetched = fetchIndexBody(indexUrl)) {
            is AppResult.Err -> return fetched
            is AppResult.Ok -> fetched.value
        }
        val repo = ExtensionRepo(
            name = name.ifBlank { index.name.ifBlank { "Repository" } },
            indexUrl = indexUrl,
            indexSha256 = Hashes.sha256Hex(rawBody),
            lastFetchedAt = nowMs()
        )
        val id = repoDao.insert(repo)
        store.writeText(store.repoIndexFile(id), rawBody)
        return AppResult.Ok(repo.copy(id = id))
    }

    suspend fun removeRepo(repo: ExtensionRepo) {
        // Installed extensions cascade-delete with the repo (FK).
        val installed = installedSnapshot()
            .filter { it.repoId == repo.id }
        installed.forEach { ext ->
            // Keiyoushi player (K6): a player row leaves
            // through the player's own cascade — it deletes
            // the mirroring row itself as its last-but-one
            // step, so the generic per-extension steps (which
            // would orphan the player record + .ext file)
            // must not also run for it.
            if (ext.kind ==
                app.xreader.data.db.ExtensionKind.KEIYOUSHI &&
                keiyoushiUninstaller != null
            ) {
                keiyoushiUninstaller.invoke(ext.packageId)
            } else {
                // Same order as uninstall(), for the same reason:
                // the session cascade names the extension's
                // sources through the service, which needs the
                // row AND its definition file still in place —
                // clearing after deletePackage silently cleared
                // nothing (the D2b cascade's read tokens survived
                // a repo removal; gate-found at v1.4.0). The row
                // delete is explicit rather than left to the
                // repo FK cascade alone, so the manager's
                // contract holds regardless of schema details.
                clearExtensionSession(ext.id)
                extensionDao.delete(ext)
                store.deletePackage(ext.packageId)
                service.invalidate(ext.id)
            }
        }
        repoDao.delete(repo)
        runCatching { store.repoIndexFile(repo.id).delete() }
        runCatching { store.foreignRepoFile(repo.id).delete() }
    }

    /**
     * v1.3.2 (scope E): persist a FOREIGN repository (another
     * app's index) as a repo row + a sidecar site list, so the
     * Repositories view can give it its own screen — the full
     * list, searchable — instead of the add flow's one-shot
     * 40-row preview card with its "…and N more" dead end.
     */
    suspend fun saveForeignRepo(
        name: String,
        indexUrl: String,
        format: RepoFormat.ForeignRepo
    ): ExtensionRepo {
        val repo = ExtensionRepo(
            name = name.ifBlank { format.ecosystemName },
            indexUrl = indexUrl,
            lastFetchedAt = nowMs()
        )
        val id = repoDao.insert(repo)
        store.writeText(
            store.foreignRepoFile(id),
            repoJson.encodeToString(
                RepoFormat.ForeignRepo.serializer(), format
            )
        )
        return repo.copy(id = id)
    }

    /** The persisted site list of a foreign repo, if [repoId]
     * is one. */
    fun loadForeignRepo(repoId: Long): RepoFormat.ForeignRepo? {
        val raw = store.readText(store.foreignRepoFile(repoId))
            ?: return null
        return runCatching {
            repoJson.decodeFromString(
                RepoFormat.ForeignRepo.serializer(), raw
            )
        }.getOrNull()
    }

    /** Re-read a foreign repo's index and refresh its sidecar. */
    suspend fun refreshForeignRepo(
        repo: ExtensionRepo
    ): AppResult<RepoFormat.ForeignRepo> = reconstructForeignRepo(repo)

    /**
     * v1.3.3 (V132-CHECK 6a, scope S7): RECONSTRUCTION — give
     * an EXISTING repo row its foreign site list, for repos
     * added before v1.3.2 persisted one (his Keiyoushi among
     * them: the row existed, the sidecar didn't, so the
     * Repositories view had no page for it and he faced a
     * re-add). The index is re-read from the repo's own
     * recorded address — binary (.pb) indexes included, the
     * same detection the add path runs — and the format is
     * persisted against the row that's already there. No new
     * row, no re-add, nothing about the user's sources
     * changes.
     */
    suspend fun reconstructForeignRepo(
        repo: ExtensionRepo
    ): AppResult<RepoFormat.ForeignRepo> {
        val format = if (repo.indexUrl.endsWith(".pb")) {
            val bytes = when (val raw = downloadBytes(repo.indexUrl)) {
                is AppResult.Err -> return raw
                is AppResult.Ok -> raw.value
            }
            RepoFormatDetector.detectPb(bytes)
                ?: return AppResult.Err(
                    AppError.ParseFailed(
                        "repository",
                        "the binary index (index.pb) couldn't be read"
                    )
                )
        } else {
            val text = when (val fetched = fetchText(repo.indexUrl)) {
                is AppResult.Err -> return fetched
                is AppResult.Ok -> fetched.value
            }
            RepoFormatDetector.detect(text)
                as? RepoFormat.ForeignRepo
                ?: return AppResult.Err(
                    AppError.ExtensionFailed(
                        repo.name,
                        "the list no longer reads as a ${repo.name} list"
                    )
                )
        }
        repoDao.update(repo.copy(lastFetchedAt = nowMs()))
        store.writeText(
            store.foreignRepoFile(repo.id),
            repoJson.encodeToString(
                RepoFormat.ForeignRepo.serializer(), format
            )
        )
        return AppResult.Ok(format)
    }

    /** Fetch + TOFU-check a repo's index. */
    suspend fun refresh(repo: ExtensionRepo): AppResult<IndexFetch> {
        val bodyResult = fetchRaw(repo.indexUrl)
        val body = when (bodyResult) {
            is AppResult.Err -> return bodyResult
            is AppResult.Ok -> bodyResult.value
        }
        val index = when (val parsed = parseRepoIndex(body)) {
            is AppResult.Err -> return parsed
            is AppResult.Ok -> parsed.value
        }
        val newHash = Hashes.sha256Hex(body)
        val pinned = repo.indexSha256
        return if (pinned == null) {
            repoDao.update(
                repo.copy(indexSha256 = newHash, lastFetchedAt = nowMs())
            )
            store.writeText(store.repoIndexFile(repo.id), body)
            AppResult.Ok(IndexFetch.Fetched(index, newHash))
        } else if (Hashes.hashesEqual(pinned, newHash)) {
            repoDao.update(repo.copy(lastFetchedAt = nowMs()))
            store.writeText(store.repoIndexFile(repo.id), body)
            AppResult.Ok(IndexFetch.Fetched(index, newHash))
        } else {
            // Stash the new body so acceptIndexChange doesn't refetch.
            pendingIndexes[repo.id] = body
            AppResult.Ok(IndexFetch.Changed(index, pinned, newHash))
        }
    }

    /** The user accepted a changed index: re-pin and keep it. */
    suspend fun acceptIndexChange(repo: ExtensionRepo): AppResult<RepoIndex> {
        val body = pendingIndexes.remove(repo.id)
            ?: return refresh(repo).map { fetch ->
                when (fetch) {
                    is IndexFetch.Fetched -> fetch.index
                    is IndexFetch.Changed -> fetch.index
                }
            }
        val index = when (val parsed = parseRepoIndex(body)) {
            is AppResult.Err -> return parsed
            is AppResult.Ok -> parsed.value
        }
        repoDao.update(
            repo.copy(indexSha256 = Hashes.sha256Hex(body), lastFetchedAt = nowMs())
        )
        store.writeText(store.repoIndexFile(repo.id), body)
        return AppResult.Ok(index)
    }

    /** The last fetched index for a repo (offline catalogue). */
    fun cachedIndex(repoId: Long): RepoIndex? {
        val raw = store.readText(store.repoIndexFile(repoId)) ?: return null
        return parseRepoIndex(raw).getOrNull()
    }

    // ── install / update ────────────────────────────────────────────

    suspend fun install(repo: ExtensionRepo, pkg: IndexPackage): AppResult<InstalledExtension> {
        val kind = pkg.kindEnum
            ?: return AppResult.Err(
                AppError.ExtensionFailed(pkg.name, "Xreader doesn't know this kind of source")
            )
        if (extensionDao.getByPackageId(pkg.pkg) != null) {
            return AppResult.Err(
                AppError.ExtensionFailed(pkg.name, "this source is already installed")
            )
        }
        val prepared = when (val prep = preparePackage(pkg)) {
            is AppResult.Err -> return prep
            is AppResult.Ok -> prep.value
        }
        val decision = TrustEngine.decideInstall(
            pkg, prepared.fingerprint, prepared.artifactVerified
        )
        val accept = when (decision) {
            is TrustEngine.InstallDecision.Refuse -> return AppResult.Err(
                AppError.ExtensionFailed(pkg.name, decision.reason)
            )
            is TrustEngine.InstallDecision.Accept -> decision
        }
        writePrepared(pkg, prepared, pending = false)
        val now = nowMs()
        val row = InstalledExtension(
            repoId = repo.id,
            displayName = pkg.name,
            packageId = pkg.pkg,
            versionName = pkg.versionName,
            versionCode = pkg.versionCode,
            kind = dbKind(kind),
            artifactPath = if (kind == ExtensionKind.DECLARATIVE) null
            else "extensions/${pkg.pkg.sanitisePath()}/artifact",
            sha256 = accept.fingerprint,
            apiLevel = pkg.apiLevel,
            languages = pkg.languages.joinToString(","),
            sourceIds = pkg.sourceIds.joinToString(","),
            enabled = true,
            trustState = TrustState.TRUSTED,
            permissionsJson = accept.permissions.encode(),
            installedAt = now,
            updatedAt = now
        )
        val id = extensionDao.insert(row)
        return AppResult.Ok(row.copy(id = id))
    }

    /** An update candidate found in a refreshed index. */
    data class UpdateCandidate(
        val installed: InstalledExtension,
        val pkg: IndexPackage,
        val decision: TrustEngine.UpdateDecision
    )

    suspend fun findUpdates(index: RepoIndex): List<UpdateCandidate> {
        val installed = installedSnapshot()
        val autoApply = autoApplySafeUpdates
        return index.packages.mapNotNull { pkg ->
            val row = installed.firstOrNull { it.packageId == pkg.pkg }
                ?: return@mapNotNull null
            if (pkg.versionCode <= row.versionCode) return@mapNotNull null
            val fingerprint = fingerprintOf(pkg)
            val decision = TrustEngine.decideUpdate(
                installed = row,
                pkg = pkg,
                newFingerprint = fingerprint,
                newDeclaredPermissions = pkg.installPermissions(),
                autoApplySafeUpdates = autoApply
            )
            UpdateCandidate(row, pkg, decision)
        }
    }

    /**
     * Apply or stage an update per its decision. AutoApply/ApplyOnTap
     * overwrite in place (fingerprint + permissions unchanged, so the
     * trust story is identical); RetrustRequired stages pending files
     * and freezes the row. Returns the decision actually carried out.
     */
    suspend fun applyUpdate(
        candidate: UpdateCandidate
    ): AppResult<TrustEngine.UpdateDecision> {
        val (row, pkg, decision) = candidate
        when (decision) {
            is TrustEngine.UpdateDecision.UpToDate -> return AppResult.Ok(decision)
            is TrustEngine.UpdateDecision.Refuse -> return AppResult.Err(
                AppError.ExtensionFailed(pkg.name, decision.reason)
            )
            else -> Unit
        }
        val prepared = when (val prep = preparePackage(pkg)) {
            is AppResult.Err -> return prep
            is AppResult.Ok -> prep.value
        }
        // Re-verify bytes before staging OR applying.
        if (pkg.kindEnum != ExtensionKind.DECLARATIVE && !prepared.artifactVerified) {
            return AppResult.Err(
                AppError.ExtensionFailed(
                    pkg.name,
                    "the update's file didn't match the fingerprint the repository " +
                        "published, so it was refused"
                )
            )
        }
        val newPermissions = mergePermissions(
            old = ExtensionPermissions.parse(row.permissionsJson),
            declared = pkg.installPermissions()
        )
        return when (decision) {
            is TrustEngine.UpdateDecision.AutoApply,
            is TrustEngine.UpdateDecision.ApplyOnTap -> {
                writePrepared(pkg, prepared, pending = false)
                extensionDao.update(
                    row.copy(
                        displayName = pkg.name,
                        versionName = pkg.versionName,
                        versionCode = pkg.versionCode,
                        sha256 = prepared.fingerprint,
                        apiLevel = pkg.apiLevel,
                        languages = pkg.languages.joinToString(","),
                        sourceIds = pkg.sourceIds.joinToString(","),
                        permissionsJson = newPermissions.encode(),
                        updatedAt = nowMs()
                    )
                )
                service.invalidate(row.id)
                AppResult.Ok(decision)
            }
            is TrustEngine.UpdateDecision.RetrustRequired -> {
                writePrepared(pkg, prepared, pending = true)
                store.writePending(
                    pkg.pkg,
                    PendingUpdate(
                        versionName = pkg.versionName,
                        versionCode = pkg.versionCode,
                        fingerprint = prepared.fingerprint,
                        permissionsJson = newPermissions.encode(),
                        reasons = decision.reasons,
                        stagedAt = nowMs()
                    )
                )
                extensionDao.update(
                    row.copy(trustState = TrustState.CHANGED_REQUIRES_RETRUST)
                )
                service.invalidate(row.id)
                AppResult.Ok(decision)
            }
            else -> AppResult.Ok(decision)
        }
    }

    /** Accept a staged update: promote files, pin the new fingerprint. */
    suspend fun acceptPendingUpdate(row: InstalledExtension): AppResult<InstalledExtension> {
        val pending = store.readPending(row.packageId)
            ?: return AppResult.Err(
                AppError.ExtensionFailed(row.displayName, "there's no waiting update")
            )
        store.promotePending(row.packageId)
        val updated = row.copy(
            versionName = pending.versionName,
            versionCode = pending.versionCode,
            sha256 = pending.fingerprint,
            permissionsJson = pending.permissionsJson,
            trustState = TrustState.TRUSTED,
            enabled = true,
            updatedAt = nowMs()
        )
        extensionDao.update(updated)
        service.invalidate(row.id)
        return AppResult.Ok(updated)
    }

    /** Discard a staged update; the trusted version stays as it was. */
    suspend fun rejectPendingUpdate(row: InstalledExtension) {
        store.clearPending(row.packageId)
        extensionDao.update(
            row.copy(trustState = TrustState.TRUSTED, updatedAt = nowMs())
        )
        service.invalidate(row.id)
    }

    /**
     * Re-trust without a pending update: the user inspected a frozen
     * source (e.g. after a tamper freeze) and accepts what's on disk —
     * the current bytes become the new pin.
     */
    suspend fun retrust(row: InstalledExtension): AppResult<InstalledExtension> {
        if (store.hasPending(row.packageId)) return acceptPendingUpdate(row)
        val newPin = when (row.kind) {
            app.xreader.data.db.ExtensionKind.DECLARATIVE -> {
                val raw = store.readText(store.definitionFile(row.packageId))
                    ?: return AppResult.Err(
                        AppError.ExtensionFailed(row.displayName, "its rules file is missing")
                    )
                DeclarativeFingerprints.of(DeclarativeFingerprints.decode(raw))
            }
            // v1.0.9: a Live Source's pin is its stored spec,
            // hashed exactly as installLiveSource pinned it.
            app.xreader.data.db.ExtensionKind.LIVE -> {
                val raw = store.readText(store.definitionFile(row.packageId))
                    ?: return AppResult.Err(
                        AppError.ExtensionFailed(row.displayName, "its live-source file is missing")
                    )
                Hashes.sha256Hex(raw)
            }
            else -> store.hashFile(store.artifactFile(row.packageId))
                ?: return AppResult.Err(
                    AppError.ExtensionFailed(row.displayName, "its file is missing")
                )
        }
        val updated = row.copy(
            sha256 = newPin,
            trustState = TrustState.TRUSTED,
            enabled = true,
            updatedAt = nowMs()
        )
        extensionDao.update(updated)
        service.invalidate(row.id)
        return AppResult.Ok(updated)
    }

    suspend fun uninstall(row: InstalledExtension) {
        // Keiyoushi player (K6): the detail page's uninstall
        // reaches this generic entry too — a player row leaves
        // through the player's cascade (record, .ext file,
        // live sources, namespaced prefs, session cookies,
        // row), never the generic steps below.
        if (row.kind ==
            app.xreader.data.db.ExtensionKind.KEIYOUSHI &&
            keiyoushiUninstaller != null
        ) {
            keiyoushiUninstaller.invoke(row.packageId)
            return
        }
        // v1.3.5 (P0, D2b): the session cascade runs FIRST —
        // it names the extension's sources through the service,
        // which needs the row still installed.
        clearExtensionSession(row.id)
        extensionDao.delete(row)
        store.deletePackage(row.packageId)
        service.invalidate(row.id)
    }

    /**
     * v1.3.5 (P0, D2b): the manager-side session cascade — the
     * same complete clear the detail screen's sign-out performs,
     * for the parts that live at this layer: every read token of
     * every source in the extension (the coordinator registry's
     * clear plus the persisted records under the same key, all
     * chapter scopes — slice D1's shape) and the vault session
     * record itself. Removal through any manager path (repo
     * removal, the storefront's uninstall) now leaves no stored
     * credential behind; before this, those paths cleared only
     * the vault record and a removed source's read tokens
     * survived in the vault.
     *
     * The WebView-jar half of the clear stays with the UI path
     * (ExtensionDetailViewModel.clearSourceSession): expiring
     * jar cookies needs android.webkit.CookieManager, which this
     * layer deliberately does not touch — so a removal that only
     * ever passes through the manager (the storefront's
     * uninstall, repo removal) still owes the jar half, and the
     * removed source's cookies can linger in the shared jar
     * until a later sign-out on that host expires them. Nothing
     * in the vault or the token store survives, and the image
     * path reads the store, not the jar (slice D2), so the
     * residue is inert for reading. Duplication note: the token
     * loop mirrors the ViewModel's — the two layers cannot share
     * the code without the data layer depending on the UI (or
     * vice versa), so both call the same registry + store APIs.
     */
    private suspend fun clearExtensionSession(extensionRowId: Long) {
        val sourceIds = runCatching {
            service.sourcesOf(extensionRowId).getOrNull()
        }.getOrNull().orEmpty().map { it.source.id }.distinct()
        for (sourceId in sourceIds) {
            ReadTokenCoordinators.clear(sourceId)
            runCatching { sessionStore.clearReadToken(sourceId) }
        }
        sessionStore.clear(ExtensionHttpClient.sessionKeyFor(extensionRowId))
    }

    suspend fun setEnabled(row: InstalledExtension, enabled: Boolean) {
        extensionDao.update(row.copy(enabled = enabled, updatedAt = nowMs()))
        service.invalidate(row.id)
    }

    suspend fun updatePermissions(row: InstalledExtension, permissions: ExtensionPermissions) {
        extensionDao.update(
            row.copy(permissionsJson = permissions.encode(), updatedAt = nowMs())
        )
        service.invalidate(row.id)
    }

    // ── link sources (Amendment 7) ──────────────────────────────────

    /**
     * Save a probed add-from-link source: a normal declarative install
     * inside the built-in "My link sources" repo, fingerprinted from
     * its inferred rules. The probe session (if the user logged in
     * during probing) moves to the new extension's session key.
     */
    suspend fun saveLinkSource(
        config: DeclarativeConfig,
        probeHost: String,
        // v1.0.6.1 (P5): a Repair save writes into the EXISTING
        // row's package (the row's packageId), never a package
        // derived from the rebuilt config's id — a rebuilt id
        // that differs from the original would fork the source
        // into a second package. Repair callers pass the row's
        // packageId; new-source saves leave this null and keep
        // the derived package.
        packageIdOverride: String? = null
    ): AppResult<InstalledExtension> {
        // v1.2.3: the save path enforces the same catalogue
        // rule as the probe's gate. A config with neither a
        // popular nor a latest spec opens to an empty source
        // and fails Health with "has no catalogue page" before
        // any fetch — refusing it HERE turns every caller
        // (add-from-link, Repair, the heal sweep) honest at
        // once: nothing catalogue-less is ever persisted.
        if (config.popular == null && config.latest == null) {
            return AppResult.Err(
                AppError.BadFile(
                    "These rules have no book list (popular or " +
                        "latest page), so the source would open " +
                        "empty — nothing was saved."
                )
            )
        }
        val repo = linkRepo()
        val packageId = packageIdOverride ?: "link.${config.id}"
        val existing = extensionDao.getByPackageId(packageId)
        val fingerprint = DeclarativeFingerprints.of(listOf(config))
        val permissions = ExtensionPermissions(
            domains = listOf(config.baseUrl.normaliseHost()) +
                config.extraDomains
        )
        store.writeText(
            store.definitionFile(packageId),
            DeclarativeFingerprints.encode(listOf(config))
        )
        val now = nowMs()
        val row = if (existing != null) {
            existing.copy(
                displayName = config.name,
                // v1.1.0 (design §6.3 step 2): converting a
                // LIVE row in place — the stored definition was
                // a LiveSourceSpec and is now a declarative
                // config list, so the row's KIND must flip with
                // it, or the source fails to start on the decode
                // mismatch (ExtensionService reads LIVE rows as
                // LiveSourceSpec, DECLARATIVE rows as configs).
                // Same row, same packageId, same library links.
                kind = if (
                    existing.kind == app.xreader.data.db.ExtensionKind.LIVE
                ) {
                    app.xreader.data.db.ExtensionKind.DECLARATIVE
                } else {
                    existing.kind
                },
                versionCode = existing.versionCode + 1,
                sha256 = fingerprint,
                sourceIds = config.id,
                permissionsJson = permissions.encode(),
                trustState = TrustState.TRUSTED,
                enabled = true,
                updatedAt = now
            ).also { extensionDao.update(it) }
        } else {
            InstalledExtension(
                repoId = repo.id,
                displayName = config.name,
                packageId = packageId,
                versionName = "1.0",
                versionCode = 1,
                kind = app.xreader.data.db.ExtensionKind.DECLARATIVE,
                artifactPath = null,
                sha256 = fingerprint,
                apiLevel = app.xreader.extensionapi.ExtensionApi.API_LEVEL,
                languages = config.lang,
                sourceIds = config.id,
                enabled = true,
                trustState = TrustState.TRUSTED,
                permissionsJson = permissions.encode(),
                installedAt = now,
                updatedAt = now
            ).let { it.copy(id = extensionDao.insert(it)) }
        }
        // The probe session becomes the source's session.
        sessionStore.copyTo(
            ExtensionHttpClient.linkProbeSessionKey(probeHost),
            ExtensionHttpClient.sessionKeyFor(row.id)
        )
        service.invalidate(row.id)
        return AppResult.Ok(row)
    }

    /**
     * Install a Live Source (v1.0.9): the user's pasted link
     * becomes a source that derives its catalogue / book /
     * reader views live from the site's pages — there is no
     * probe and no failure state at install time; the worst a
     * site can do is read poorly on a specific page, in place.
     * Display identity (name, icon) is discovered from the
     * site's own manifest / meta tags, falling back to its
     * host name. Re-installing the same host replaces the row.
     */
    suspend fun installLiveSource(rawUrl: String): AppResult<InstalledExtension> {
        // v1.0.9.1 fix (the on-device "storage problem"): the
        // raw input went straight to java.net.URI, whose host
        // is null for a scheme-less paste like "chikari.moe"
        // — the install refused a link the probe accepts.
        // Normalise exactly like the probe does (bare domains
        // gain https://, share-text junk is stripped).
        val startUrl = LinkProber.normaliseUrl(rawUrl)
            ?: return AppResult.Err(
                AppError.ParseFailed("link", "that link doesn't name a website")
            )
        val uri = runCatching { java.net.URI(startUrl) }.getOrNull()
        val host = uri?.host?.takeIf { it.isNotBlank() }
            ?: return AppResult.Err(
                AppError.ParseFailed("link", "that link doesn't name a website")
            )
        val baseUrl = "${uri.scheme ?: "https"}://$host" +
            if (uri.port != -1) ":${uri.port}" else ""
        // v1.0.9: a seeded catalogue name beats the bare host
        // when the site's own pages don't name it better.
        var name = SeedCatalog.nameFor(host) ?: host.removePrefix("www.")
        var iconUrl: String? = "$baseUrl/favicon.ico"
        var namedByManifest = false
        // Best-effort identity discovery — the install never
        // waits on it and never fails because of it.
        val pageText = (fetchRaw(startUrl) as? AppResult.Ok)?.value
        if (pageText != null) {
            runCatching {
                val doc = org.jsoup.Jsoup.parse(pageText, startUrl)
                val manifestHref = doc.selectFirst("link[rel=manifest]")
                    ?.attr("abs:href")?.ifBlank { null }
                val manifestText = manifestHref?.let {
                    (fetchRaw(it) as? AppResult.Ok)?.value
                }
                if (manifestText != null) {
                    val manifest = repoJson.parseToJsonElement(manifestText)
                        as? JsonObject
                    val manifestName = manifest?.let {
                        (it["name"] as? JsonPrimitive)?.contentOrNull
                            ?: (it["short_name"] as? JsonPrimitive)?.contentOrNull
                    }?.ifBlank { null }
                    if (manifestName != null) {
                        // v1.5.2 (§3): the manifest name rides the
                        // og rung of the ONE precedence function —
                        // a seed name still wins over it.
                        name = SourceIdentity.resolve(
                            seedName = SeedCatalog.nameFor(host),
                            host = host,
                            manifestName = manifestName
                        )
                        namedByManifest = true
                    }
                    val icons = (manifest?.get("icons") as? kotlinx.serialization.json.JsonArray)
                    val bestIcon = icons?.mapNotNull { element ->
                        val icon = element as? JsonObject ?: return@mapNotNull null
                        val src = (icon["src"] as? JsonPrimitive)?.contentOrNull
                            ?: return@mapNotNull null
                        val size = (icon["sizes"] as? JsonPrimitive)?.contentOrNull
                            ?.substringBefore("x")?.toIntOrNull() ?: 0
                        size to src
                    }?.maxByOrNull { it.first }
                    if (bestIcon != null) {
                        iconUrl = java.net.URI(manifestHref)
                            .resolve(bestIcon.second).toString()
                    }
                }
                if (!namedByManifest) {
                    val siteName = doc.selectFirst("meta[property=og:site_name]")
                        ?.attr("content")?.ifBlank { null }
                    val title = doc.title().ifBlank { null }
                    // v1.5.2 (§3): identity precedence is ONE
                    // function — SeedCatalog → host-derived →
                    // og:site_name → page title. A generic title
                    // ("Home") can never become the display name
                    // (Failure B: BOTI installed as "Home").
                    name = SourceIdentity.resolve(
                        seedName = SeedCatalog.nameFor(host),
                        host = host,
                        ogSiteName = siteName,
                        pageTitle = title?.let { cleanSiteTitle(it) }
                    )
                }
                val touchIcon = doc.selectFirst("link[rel=apple-touch-icon]")
                    ?.attr("abs:href")?.ifBlank { null }
                val icon = doc.selectFirst("link[rel=icon]")
                    ?.attr("abs:href")?.ifBlank { null }
                if (manifestText == null) iconUrl = touchIcon ?: icon ?: iconUrl
            }
        }
        val spec = LiveSourceSpec(
            id = "live." + host.replace('.', '-'),
            name = name,
            baseUrl = baseUrl,
            startUrl = startUrl,
            iconUrl = iconUrl
        )
        val repo = linkRepo()
        val packageId = "live.$host"
        val fingerprint = Hashes.sha256Hex(spec.encode())
        val permissions = ExtensionPermissions(domains = listOf(host))
        store.writeText(store.definitionFile(packageId), spec.encode())
        val now = nowMs()
        val existing = extensionDao.getByPackageId(packageId)
        val row = if (existing != null) {
            existing.copy(
                displayName = spec.name,
                kind = app.xreader.data.db.ExtensionKind.LIVE,
                versionCode = existing.versionCode + 1,
                sha256 = fingerprint,
                sourceIds = spec.id,
                permissionsJson = permissions.encode(),
                trustState = TrustState.TRUSTED,
                enabled = true,
                updatedAt = now
            ).also { extensionDao.update(it) }
        } else {
            InstalledExtension(
                repoId = repo.id,
                displayName = spec.name,
                packageId = packageId,
                versionName = "1.0",
                versionCode = 1,
                kind = app.xreader.data.db.ExtensionKind.LIVE,
                artifactPath = null,
                sha256 = fingerprint,
                apiLevel = app.xreader.extensionapi.ExtensionApi.API_LEVEL,
                languages = spec.lang,
                sourceIds = spec.id,
                enabled = true,
                trustState = TrustState.TRUSTED,
                permissionsJson = permissions.encode(),
                installedAt = now,
                updatedAt = now
            ).let { it.copy(id = extensionDao.insert(it)) }
        }
        service.invalidate(row.id)
        return AppResult.Ok(row)
    }

    /** Raw bytes for a URL (v1.0.9: site icons for home-screen
     * shortcuts) through the same capped download path repos use. */
    suspend fun fetchBytes(url: String): AppResult<ByteArray> = downloadBytes(url)

    private suspend fun linkRepo(): ExtensionRepo {
        val repos = repoDaoSnapshot()
        repos.firstOrNull { it.indexUrl == LINK_REPO_URL }?.let { return it }
        val repo = ExtensionRepo(
            name = "My link sources",
            indexUrl = LINK_REPO_URL,
            indexSha256 = null,
            lastFetchedAt = null,
            enabled = true
        )
        return repo.copy(id = repoDao.insert(repo))
    }

    private suspend fun bundledRepo(): ExtensionRepo {
        val repos = repoDaoSnapshot()
        repos.firstOrNull { it.indexUrl == BUNDLED_REPO_URL }?.let { return it }
        val repo = ExtensionRepo(
            name = "Built-in sources",
            indexUrl = BUNDLED_REPO_URL,
            indexSha256 = null,
            lastFetchedAt = null,
            enabled = true
        )
        return repo.copy(id = repoDao.insert(repo))
    }

    /**
     * Manga programme (M1): the Keiyoushi repository row —
     * pre-registered at startup so the manga catalogue's home
     * exists in the Repositories list from first launch. The
     * row points at the repo's real published index (see
     * [KeiyoushiIndex]); its site list arrives through the
     * ordinary foreign-repo reconstruction (the index is the
     * tachiyomix form the detector already reads, ratings
     * included), and a site becomes installable only when a
     * native manga conversion for it ships — the row itself
     * installs nothing, and no foreign code ever runs.
     * Idempotent, like [bundledRepo]: a row the user already
     * added by hand for the same address is returned
     * untouched, and the row stays removable like any repo.
     */
    suspend fun registerKeiyoushiRepo(): ExtensionRepo {
        val repos = repoDaoSnapshot()
        val keiyoushiRows = repos.filter {
            KeiyoushiIndex.isKeiyoushiRepo(it.name, it.indexUrl)
        }
        if (keiyoushiRows.isEmpty()) {
            val repo = ExtensionRepo(
                name = KeiyoushiIndex.REPO_NAME,
                indexUrl = KeiyoushiIndex.INDEX_URL,
                indexSha256 = null,
                lastFetchedAt = null,
                enabled = true
            )
            return repo.copy(id = repoDao.insert(repo))
        }
        // v1.4.3: ONE Keiyoushi row, by identity. The canonical
        // row is the exact-index one when it exists, else the
        // oldest; its address normalises to the canonical
        // index. Every other Keiyoushi-shaped row is a
        // duplicate the pre-1.4.3 exact-URL checks couldn't
        // see (a hand-added variant opened a different screen
        // with different counts and verbs): its installed
        // extensions move to the canonical row, its site list
        // fills the canonical sidecar when that is missing,
        // and the row goes — so only one shelf can ever exist.
        val canonical = keiyoushiRows.firstOrNull {
            it.indexUrl == KeiyoushiIndex.INDEX_URL
        } ?: keiyoushiRows.minByOrNull { it.id }!!
        var result = canonical
        if (canonical.indexUrl != KeiyoushiIndex.INDEX_URL) {
            result = canonical.copy(indexUrl = KeiyoushiIndex.INDEX_URL)
            repoDao.update(result)
        }
        for (duplicate in keiyoushiRows) {
            if (duplicate.id == canonical.id) continue
            installedSnapshot()
                .filter { it.repoId == duplicate.id }
                .forEach { ext ->
                    extensionDao.update(ext.copy(repoId = canonical.id))
                }
            val canonicalSidecar = store.readText(
                store.foreignRepoFile(canonical.id)
            )
            if (canonicalSidecar == null) {
                store.readText(store.foreignRepoFile(duplicate.id))
                    ?.let { sidecar ->
                        store.writeText(
                            store.foreignRepoFile(canonical.id), sidecar
                        )
                    }
            }
            repoDao.delete(duplicate)
            runCatching { store.repoIndexFile(duplicate.id).delete() }
            runCatching { store.foreignRepoFile(duplicate.id).delete() }
        }
        return result
    }

    /**
     * v1.3.0: install (or safely refresh) the app's BUILT-IN
     * default sources ([BundledDefaults]) — layer 1 of the
     * three-layer source model. Runs once per process at
     * startup; idempotent and offline (nothing is fetched).
     *
     * - A bundled source that isn't installed is installed
     *   under the "Built-in sources" repo, exactly like a
     *   link source's row (declarative kind, trusted, enabled).
     * - v1.5.4 (finding #3 close-out, spec §0.3): an installed
     *   bundled row refreshes to the shipped rules when the
     *   DEFINITIONS EPOCH recorded beside its package (the
     *   [BUNDLED_EPOCH_FILE] sidecar in its package dir) is
     *   older than [BundledDefaults.BUNDLED_DEFINITIONS_EPOCH]
     *   — the epoch, never a reconstructed fingerprint, is
     *   the decision. The v1.5.3 gate (the stored sha256 had
     *   to sit in a hand-reconstructed set of historical
     *   hashes) stranded the owner's BrightNovel row when its
     *   stored hash matched no reconstructed value, and the
     *   catalogue kept shape-missing on a definition the app
     *   itself had shipped. Provenance is the boundary
     *   instead: this pass only ever touches rows under
     *   bundled package ids, so a bundled-provenance row IS
     *   the app's own to move; link-added, learned and pack
     *   rows never enter the loop. Within eligibility, a row
     *   whose stored definition already IS the shipped one is
     *   only stamped (no rewrite, no version bump); any other
     *   is replaced wholesale — rules AND permissions
     *   re-derived exactly as at first insert. Rows are NEVER
     *   deleted here (the sole exception: the retired-package
     *   step at the end of the pass, v1.5.39 item 2), and a
     *   row the user disabled stays disabled (a refresh keeps
     *   its enabled state; only the rules move).
     * - One config's failure never blocks the rest: each is
     *   isolated, logged loudly in [DiagnosticLog], and a
     *   pass summary is recorded whenever anything was
     *   replaced or failed — a silent half-applied pass is
     *   the failure shape this build exists to end.
     *
     * Returns how many rows were installed or refreshed.
     */
    suspend fun installBundledDefaults(): Int =
        withContext(Dispatchers.IO) { installBundledDefaultsOnIo() }

    /** The bundled pass itself — always entered through
     * [installBundledDefaults], which puts it on
     * [Dispatchers.IO] (v1.6.2, spec §4): building the 39
     * bundled configs and installing them used to run on the
     * caller's thread — the shell's Main scope — and stalled
     * the first frame for ~6 s on a 2 GB phone. The pass's
     * contract is unchanged; only its thread moved. */
    private suspend fun installBundledDefaultsOnIo(): Int {
        val configs = BundledDefaults.configs()
        if (configs.isEmpty()) return 0
        val repo = bundledRepo()
        val now = nowMs()
        var changed = 0
        var replaced = 0
        var alreadyCurrent = 0
        val failed = mutableListOf<String>()
        for (config in configs) {
            try {
                when (installOneBundledDefault(repo, config, now)) {
                    BundledPassOutcome.INSTALLED -> changed++
                    BundledPassOutcome.REPLACED -> {
                        changed++
                        replaced++
                    }
                    BundledPassOutcome.CURRENT -> alreadyCurrent++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed += config.id
                DiagnosticLog.record(
                    "bundled-defaults",
                    "bundled definition update failed for " +
                        "${config.id}: ${e.javaClass.simpleName}",
                    config.id
                )
            }
        }
        // v1.5.39 (item 2): retire bundled packages the app
        // no longer ships (BundledDefaults
        // .RETIRED_BUNDLED_PACKAGE_IDS — Xnovel is the first).
        // The ONE deliberate exception to this pass's
        // never-delete rule, reaching only rows under the
        // retired bundled ids: each leaves through the
        // ordinary uninstall cascade (session cleared, row
        // and definition files removed, service invalidated).
        // The user's books on the source stay in
        // Library/History with their downloaded chapters;
        // opening one meets the existing source-gone answer.
        // Idempotent: an absent row is a no-op, so the step
        // costs nothing on later launches.
        for (retiredId in BundledDefaults.RETIRED_BUNDLED_PACKAGE_IDS) {
            try {
                val stale = extensionDao.getByPackageId(retiredId)
                if (stale != null) {
                    uninstall(stale)
                    changed++
                    DiagnosticLog.record(
                        "bundled-defaults",
                        "retired bundled source removed: $retiredId",
                        retiredId
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DiagnosticLog.record(
                    "bundled-defaults",
                    "retiring $retiredId failed: " +
                        e.javaClass.simpleName,
                    retiredId
                )
            }
        }
        if (replaced > 0 || failed.isNotEmpty()) {
            DiagnosticLog.record(
                "bundled-defaults",
                "bundled definitions epoch " +
                    "${BundledDefaults.BUNDLED_DEFINITIONS_EPOCH} " +
                    "pass: $replaced replaced, $alreadyCurrent " +
                    "already current, ${failed.size} failed",
                failed.joinToString(",")
            )
        }
        return changed
    }

    /** What one config's step of the bundled pass did. */
    private enum class BundledPassOutcome {
        INSTALLED, REPLACED, CURRENT
    }

    /** One bundled config's install / epoch-refresh step —
     * see [installBundledDefaults] for the contract. */
    private suspend fun installOneBundledDefault(
        repo: ExtensionRepo,
        config: DeclarativeConfig,
        now: Long
    ): BundledPassOutcome {
        val packageId = "bundled.${config.id}"
        val fingerprint = DeclarativeFingerprints.of(listOf(config))
        val existing = extensionDao.getByPackageId(packageId)
        if (existing == null) {
            store.writeText(
                store.definitionFile(packageId),
                DeclarativeFingerprints.encode(listOf(config))
            )
            val permissions = bundledPermissions(config)
            val row = InstalledExtension(
                repoId = repo.id,
                displayName = config.name,
                packageId = packageId,
                versionName = "1.0",
                versionCode = 1,
                kind = app.xreader.data.db.ExtensionKind.DECLARATIVE,
                artifactPath = null,
                sha256 = fingerprint,
                apiLevel = app.xreader.extensionapi.ExtensionApi.API_LEVEL,
                languages = config.lang,
                sourceIds = config.id,
                enabled = true,
                trustState = TrustState.TRUSTED,
                permissionsJson = permissions.encode(),
                installedAt = now,
                updatedAt = now
            )
            extensionDao.insert(row)
            stampBundledEpoch(packageId, config.id)
            return BundledPassOutcome.INSTALLED
        }
        // 1.9.13 (Xnovel same-list): a CURRENT stamp alone
        // no longer proves the stored definition is the
        // shipped one. A re-added source can carry a row
        // stamped current over a STALE definition (the
        // pre-removal shape), and this branch returned
        // CURRENT without ever comparing fingerprints —
        // the stale rules then served forever. The row's
        // own sha256 column is the cheap proof (no file
        // read, no parse): stamp current AND row
        // fingerprint == shipped fingerprint = CURRENT;
        // anything else falls through to the replace
        // path below, which re-reads the definition file
        // and replaces wholesale on mismatch.
        if (recordedBundledEpoch(packageId) >=
            requiredBundledStamp(config.id) &&
            existing.sha256 == fingerprint
        ) {
            // v1.5.9 (Finding 2 §5.3): close the epoch gate's
            // permissions blind spot. The CURRENT verdict used
            // to return before any permissions comparison, so
            // a row whose permissionsJson was written wrong by
            // any earlier version — while its definition has
            // since matched the shipped one — kept the wrong
            // permissions forever, and the allowed-hosts guard
            // judged the source's own pages as foreign.
            // Bundled rows' permissions are system-managed
            // (the REPLACE branch's own doctrine below), so
            // re-derive them from the config here too and
            // rewrite the stored blob when the PARSED set
            // differs. A row whose permissions already ARE the
            // derived set is left byte-identical — no update,
            // no invalidation.
            val derived = bundledPermissions(config)
            // v1.5.10 (C1, Finding 7's own fix shape): the
            // string-equality PRE-CHECK. The stored blob was
            // written by encode() on every bundled write
            // path, so a row already holding the derived set
            // holds these exact bytes: equal strings skip the
            // parse AND the drift check entirely (the CURRENT
            // branch never decodes a definition — the parse
            // was its per-launch waste). Any inequality runs
            // today's exact path below (parse, compare,
            // write-on-drift), so outcomes are byte-identical
            // by construction: an equal-meaning blob in a
            // different byte shape still parses, compares
            // equal, and is left untouched.
            val storedMatchesDerived =
                existing.permissionsJson == derived.encode()
            if (!storedMatchesDerived) {
                epochCurrentParseCount++
                if (ExtensionPermissions.parse(existing.permissionsJson) !=
                    derived
                ) {
                    extensionDao.update(
                        existing.copy(
                            permissionsJson = derived.encode(),
                            updatedAt = now
                        )
                    )
                    service.invalidate(existing.id)
                }
            }
            return BundledPassOutcome.CURRENT
        }
        // Epoch-eligible. The stored definition itself decides
        // whether anything must move: one that already IS the
        // shipped definition (its fingerprint matches — a fact
        // read off the bytes on disk, never a membership test
        // against reconstructed history) is only stamped.
        val storedText = store.readText(store.definitionFile(packageId))
        val storedFingerprint = storedText?.let { text ->
            DeclarativeFingerprints.of(
                DeclarativeFingerprints.decode(text)
            )
        }
        if (storedFingerprint == fingerprint) {
            // 1.9.13: definition file is right but the
            // row's fingerprint column lagged — heal the
            // column so the cheap CURRENT proof above can
            // pass next launch.
            if (existing.sha256 != fingerprint) {
                extensionDao.update(
                    existing.copy(
                        sha256 = fingerprint, updatedAt = now
                    )
                )
            }
            stampBundledEpoch(packageId, config.id)
            return BundledPassOutcome.CURRENT
        }
        // Replace wholesale: the definition file is rewritten
        // and the row's PERMISSIONS move with its rules —
        // re-derived exactly as at first insert (base host +
        // the config's extraDomains), the v1.5.3 item-12 shape
        // (a config that gains an extra domain must reach
        // existing installs, or the new host's files stay
        // refused). Bundled rows' permissions are
        // system-managed; link/learned rows never pass
        // through here.
        store.writeText(
            store.definitionFile(packageId),
            DeclarativeFingerprints.encode(listOf(config))
        )
        val permissions = bundledPermissions(config)
        extensionDao.update(
            existing.copy(
                displayName = config.name,
                versionCode = existing.versionCode + 1,
                sha256 = fingerprint,
                sourceIds = config.id,
                permissionsJson = permissions.encode(),
                updatedAt = now
            )
        )
        service.invalidate(existing.id)
        stampBundledEpoch(packageId, config.id)
        return BundledPassOutcome.REPLACED
    }

    /** The permissions a bundled config declares: its base
     * host plus its extraDomains — THE derivation every
     * bundled write path (first insert, epoch REPLACE, and
     * the v1.5.9 CURRENT-branch heal) shares, and the one
     * DeclarativeSource's stored-URL heal mirrors
     * (DeclarativeSource.derivedPermissions; a test pins the
     * two in agreement). */
    private fun bundledPermissions(
        config: DeclarativeConfig
    ): ExtensionPermissions = ExtensionPermissions(
        domains = listOf(config.baseUrl.normaliseHost()) +
            config.extraDomains
    )

    /**
     * The definitions epoch recorded for one bundled package:
     * the integer in its [BUNDLED_EPOCH_FILE] sidecar, or 0
     * when the sidecar is absent or unreadable. Every install
     * from before the epoch existed (≤ v1.5.3) therefore reads
     * as epoch 0 — eligible for exactly one epoch pass, after
     * which its own stamp keeps it untouched.
     */
    private fun recordedBundledEpoch(packageId: String): Int =
        store.readText(
            File(store.packageDir(packageId), BUNDLED_EPOCH_FILE)
        )?.trim()?.toIntOrNull() ?: 0

    /** 1.9.10: the stamp one bundled source must carry to
     * be current — the frozen epoch, or its own promoted
     * definition version when that is newer. A per-source
     * promotion (SourceIsolation version bump) therefore
     * refreshes exactly that source on existing installs;
     * every other row stays CURRENT, untouched. */
    private fun requiredBundledStamp(configId: String): Int =
        maxOf(
            BundledDefaults.BUNDLED_DEFINITIONS_EPOCH,
            SourceIsolation.inbuiltDefinitionVersion(
                configId.removePrefix("bundled-")
            ) ?: BundledDefaults.BUNDLED_DEFINITIONS_EPOCH
        )

    /** Stamp the required epoch/version beside a bundled
     * package (see [recordedBundledEpoch]). */
    private fun stampBundledEpoch(
        packageId: String,
        configId: String
    ) {
        store.writeText(
            File(store.packageDir(packageId), BUNDLED_EPOCH_FILE),
            requiredBundledStamp(configId).toString()
        )
    }

    /** 1.9.6: restore one inbuilt source's SHIPPED
     * definition — the pack-uninstall fallback. Same write
     * shape as the epoch REPLACE branch: definition file,
     * re-derived permissions, row bookkeeping, epoch
     * re-stamped. Enabled state, library books, history
     * and downloaded chapters are untouched. False when
     * the configId names no shipped source or its row is
     * absent (nothing to restore). */
    suspend fun restoreBundledDefinition(
        configId: String
    ): Boolean = withContext(Dispatchers.IO) {
        val bundled = BundledDefaults.configs()
            .firstOrNull { it.id == "bundled-$configId" }
            ?: return@withContext false
        val packageId = "bundled.${bundled.id}"
        val existing = extensionDao.getByPackageId(packageId)
            ?: return@withContext false
        store.writeText(
            store.definitionFile(packageId),
            DeclarativeFingerprints.encode(listOf(bundled))
        )
        val permissions = bundledPermissions(bundled)
        extensionDao.update(
            existing.copy(
                displayName = bundled.name,
                versionCode = existing.versionCode + 1,
                sha256 = DeclarativeFingerprints.of(
                    listOf(bundled)
                ),
                sourceIds = bundled.id,
                permissionsJson = permissions.encode(),
                updatedAt = nowMs()
            )
        )
        stampBundledEpoch(packageId, bundled.id)
        service.invalidate(existing.id)
        DiagnosticLog.record(
            "source-pack",
            "inbuilt definition restored for $configId",
            configId
        )
        true
    }

    // ── Patch A (code 131): source-pack overlay ─────────────
    //
    // The application seam for downloaded source packs (see
    // SourcePackLoader). A stored, validated pack overlays
    // the DEFINITION of its bundled row through the SAME
    // write the epoch REPLACE branch above performs
    // (definition file rewritten via DeclarativeFingerprints
    // .encode, permissions re-derived from the effective
    // config, row updated in place, service invalidated).
    // The invariants, enforced here:
    //  - the row must already exist (looked up by its bundled
    //    package id): a pack NEVER creates a row, never
    //    deletes one, and never touches enabled state, the
    //    user's books, or any non-bundled row;
    //  - the overlay only moves a stored definition that IS
    //    the shipped bundled definition, the previous pack,
    //    or the pack itself — a definition the user changed
    //    themselves (Repair) is left exactly as it is, no
    //    worse than the epoch mechanism treats it: the next
    //    epoch bump displaces it to the shipped definition,
    //    and the overlay re-applies on top of that (the
    //    startup sequence runs the bundled pass first, then
    //    [reapplyStoredSourcePacks], on every launch);
    //  - with no stored pack, nothing here runs at all: the
    //    bundled definitions are the floor, exactly as
    //    before this patch.

    /**
     * Apply one validated [pack] (its id is the bundled
     * spec's configId, e.g. "freewebnovel") over its bundled
     * row's stored definition. [previousPack] is the pack
     * stored before it, when one existed — a stored
     * definition equal to the previous pack's effective form
     * is a pack-managed definition and may move to the new
     * pack. Returns true when the stored definition was
     * replaced. Silent no-op (false) in every other case.
     */
    suspend fun applySourcePackOverlay(
        pack: DeclarativeConfig,
        previousPack: DeclarativeConfig?,
        baseEpoch: Int = 0
    ): Boolean = withContext(Dispatchers.IO) {
        applySourcePackOverlayOnIo(pack, previousPack, baseEpoch)
    }

    /**
     * Re-apply every stored pack over its bundled row — run
     * once per launch by the startup sequence, AFTER
     * [installBundledDefaults], so an epoch bump that
     * displaced a pack definition is healed on that same
     * launch. Returns how many definitions were replaced.
     */
    suspend fun reapplyStoredSourcePacks(): Int =
        withContext(Dispatchers.IO) {
            var replaced = 0
            for (spec in BundledDefaults.SPECS) {
                try {
                    val raw = store.readText(
                        store.sourcePackFile(spec.configId)
                    ) ?: continue
                    val document = SourcePackCodec.parseDocument(
                        raw, spec.configId
                    ) ?: continue
                    if (!SourceIsolation.packOverrideApplies(
                            spec.configId,
                            document.definitionVersion,
                            document.baseEpoch
                        )
                    ) {
                        // 1.9.8: an outdated pack never
                        // overlays the shipped inbuilt
                        // definition. If its definition is
                        // still the stored one, the inbuilt
                        // definition wins back; a definition
                        // the user changed themselves stands.
                        // The outdated document is dropped so
                        // it cannot re-apply on a later launch.
                        restoreOutdatedOverlay(
                            spec.configId, document.config
                        )
                        store.deleteSourcePackFile(spec.configId)
                        DiagnosticLog.record(
                            "source-pack",
                            "outdated pack overlay dropped for " +
                                "${spec.configId} (base epoch " +
                                "${document.baseEpoch} < shipped " +
                                "${BundledDefaults.BUNDLED_DEFINITIONS_EPOCH}); " +
                                "inbuilt definition in use",
                            spec.configId
                        )
                        continue
                    }
                    if (applySourcePackOverlayOnIo(
                            document.config, null,
                            if (document.definitionVersion > 0) {
                                maxOf(
                                    document.baseEpoch,
                                    BundledDefaults
                                        .BUNDLED_DEFINITIONS_EPOCH + 1
                                )
                            } else {
                                document.baseEpoch
                            }
                        )
                    ) {
                        replaced++
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    DiagnosticLog.record(
                        "source-pack",
                        "stored pack re-apply failed for " +
                            "${spec.configId}: " +
                            e.javaClass.simpleName,
                        spec.configId
                    )
                }
            }
            replaced
        }

    /** 1.9.8: an outdated overlay's definition, if it is
     * still the stored one, returns to the shipped inbuilt
     * definition. A stored definition that is neither the
     * overlay nor the shipped one is the user's own change
     * and stands untouched. */
    private suspend fun restoreOutdatedOverlay(
        configId: String,
        pack: DeclarativeConfig
    ) {
        val bundled = BundledDefaults.configs()
            .firstOrNull { it.id == "bundled-$configId" }
            ?: return
        val packageId = "bundled.${bundled.id}"
        val storedText = store.readText(
            store.definitionFile(packageId)
        ) ?: return
        val stored = DeclarativeFingerprints.decode(storedText)
        if (stored.size != 1) return
        val storedFingerprint =
            DeclarativeFingerprints.of(stored)
        val effectiveFingerprint = DeclarativeFingerprints.of(
            listOf(
                pack.copy(
                    id = bundled.id,
                    name = bundled.name,
                    maintainerVerified = true
                )
            )
        )
        if (storedFingerprint == effectiveFingerprint) {
            restoreBundledDefinition(configId)
        }
    }

    /** The overlay itself — always entered through
     * [applySourcePackOverlay] / [reapplyStoredSourcePacks],
     * which put it on [Dispatchers.IO]. */
    private suspend fun applySourcePackOverlayOnIo(
        pack: DeclarativeConfig,
        previousPack: DeclarativeConfig?,
        baseEpoch: Int = 0
    ): Boolean {
        // 1.9.8: the precedence gate itself — a pack written
        // against an older inbuilt epoch never moves a
        // definition, whatever road it arrived by.
        // 1.9.14: strict — equal epoch never overlays.
        if (baseEpoch <=
            BundledDefaults.BUNDLED_DEFINITIONS_EPOCH
        ) {
            DiagnosticLog.record(
                "source-pack",
                "pack overlay refused for ${pack.id}: pack " +
                    "outdated (base epoch $baseEpoch < shipped " +
                    "${BundledDefaults.BUNDLED_DEFINITIONS_EPOCH}); " +
                    "inbuilt definition in use",
                pack.id
            )
            return false
        }
        // 1.9.10: the per-source contract guards EVERY
        // overlay road (quiet channel, storage pack,
        // stored re-apply) — no caller can skip it.
        val violations =
            SourceIsolation.contractViolations(pack)
        if (violations.isNotEmpty()) {
            DiagnosticLog.record(
                "source-pack",
                "pack overlay refused for ${pack.id}: " +
                    violations.joinToString("; "),
                pack.id
            )
            return false
        }
        val bundled = BundledDefaults.configs()
            .firstOrNull { it.id == "bundled-${pack.id}" }
            ?: return false
        // The pack speaks in configIds ("freewebnovel"); the
        // stored bundled definition carries the row's full id
        // ("bundled-freewebnovel") and the shipped name, and
        // is maintainer-verified like every bundled config.
        val effective = pack.copy(
            id = bundled.id,
            name = bundled.name,
            maintainerVerified = true
        )
        val packageId = "bundled.${bundled.id}"
        val existing = extensionDao.getByPackageId(packageId)
            ?: return false
        val storedText = store.readText(store.definitionFile(packageId))
            ?: return false
        val stored = DeclarativeFingerprints.decode(storedText)
        if (stored.size != 1) return false
        val storedFingerprint = DeclarativeFingerprints.of(stored)
        val effectiveFingerprint =
            DeclarativeFingerprints.of(listOf(effective))
        if (storedFingerprint == effectiveFingerprint) {
            // Already the pack's definition: only a
            // permissions drift (e.g. the bundled pass's
            // CURRENT-branch heal re-derived them from the
            // shipped config earlier this launch) is repaired.
            val derived = bundledPermissions(effective)
            if (existing.permissionsJson != derived.encode() &&
                ExtensionPermissions.parse(existing.permissionsJson) !=
                derived
            ) {
                extensionDao.update(
                    existing.copy(
                        permissionsJson = derived.encode(),
                        updatedAt = nowMs()
                    )
                )
                service.invalidate(existing.id)
            }
            return false
        }
        // Only pack-managed or shipped definitions may move:
        // the shipped bundled definition, or the previous
        // pack's effective form. Anything else is the user's
        // own change to this row and stands.
        val movable = mutableSetOf(
            DeclarativeFingerprints.of(listOf(bundled))
        )
        if (previousPack != null) {
            movable += DeclarativeFingerprints.of(
                listOf(
                    previousPack.copy(
                        id = bundled.id,
                        name = bundled.name,
                        maintainerVerified = true
                    )
                )
            )
        }
        if (storedFingerprint !in movable) {
            DiagnosticLog.record(
                "source-pack",
                "pack overlay skipped for ${pack.id}: the " +
                    "stored definition is neither the shipped " +
                    "one nor the previous pack (user-changed)",
                pack.id
            )
            return false
        }
        // Replace wholesale, exactly as the epoch REPLACE
        // branch does: definition file, re-derived
        // permissions, row bookkeeping. Enabled state and
        // everything outside this row are untouched.
        store.writeText(
            store.definitionFile(packageId),
            DeclarativeFingerprints.encode(listOf(effective))
        )
        val permissions = bundledPermissions(effective)
        extensionDao.update(
            existing.copy(
                displayName = effective.name,
                versionCode = existing.versionCode + 1,
                sha256 = effectiveFingerprint,
                sourceIds = effective.id,
                permissionsJson = permissions.encode(),
                updatedAt = nowMs()
            )
        )
        MirrorHosts.register(effective.baseUrl, effective.backupHosts)
        service.invalidate(existing.id)
        DiagnosticLog.record(
            "source-pack",
            "pack definition applied for ${pack.id}",
            pack.id
        )
        return true
    }

    // ── internals ───────────────────────────────────────────────────

    /** Downloaded/derived content of one package, ready to write. */
    private data class Prepared(
        val fingerprint: String,
        val artifactBytes: ByteArray?,
        val definitionJson: String,
        val artifactVerified: Boolean
    )

    private suspend fun preparePackage(pkg: IndexPackage): AppResult<Prepared> {
        val kind = pkg.kindEnum
            ?: return AppResult.Err(
                AppError.ExtensionFailed(pkg.name, "unknown source kind")
            )
        return when (kind) {
            ExtensionKind.DECLARATIVE -> AppResult.Ok(
                Prepared(
                    fingerprint = DeclarativeFingerprints.of(pkg.sources),
                    artifactBytes = null,
                    definitionJson = DeclarativeFingerprints.encode(pkg.sources),
                    artifactVerified = true
                )
            )
            ExtensionKind.JS, ExtensionKind.DEX -> {
                val url = pkg.artifactUrl
                    ?: return AppResult.Err(
                        AppError.ExtensionFailed(pkg.name, "the index didn't say where its file lives")
                    )
                val bytes = when (val downloaded = downloadBytes(url)) {
                    is AppResult.Err -> return downloaded
                    is AppResult.Ok -> downloaded.value
                }
                val hash = Hashes.sha256Hex(bytes)
                AppResult.Ok(
                    Prepared(
                        fingerprint = hash,
                        artifactBytes = bytes,
                        definitionJson = Json { ignoreUnknownKeys = true }.encodeToString(
                            CodeDefinition.serializer(),
                            CodeDefinition(pkg.entryClass, pkg.sourcesMeta)
                        ),
                        artifactVerified = Hashes.hashesEqual(hash, pkg.sha256)
                    )
                )
            }
        }
    }

    /** The fingerprint used for update decisions: rules-hash for
     * declarative, the index-declared artifact hash otherwise (bytes
     * are verified at stage/apply time). */
    private fun fingerprintOf(pkg: IndexPackage): String =
        if (pkg.kindEnum == ExtensionKind.DECLARATIVE) {
            DeclarativeFingerprints.of(pkg.sources)
        } else {
            pkg.sha256.lowercase()
        }

    private fun writePrepared(pkg: IndexPackage, prepared: Prepared, pending: Boolean) {
        if (prepared.artifactBytes != null) {
            store.writeArtifact(
                if (pending) store.pendingArtifactFile(pkg.pkg)
                else store.artifactFile(pkg.pkg),
                prepared.artifactBytes
            )
        }
        store.writeText(
            if (pending) store.pendingDefinitionFile(pkg.pkg)
            else store.definitionFile(pkg.pkg),
            prepared.definitionJson
        )
    }

    /** Keep the user's per-domain blocks and dex opt-in across updates;
     * declared domains/canNotify come from the new index entry. */
    private fun mergePermissions(
        old: ExtensionPermissions,
        declared: ExtensionPermissions
    ): ExtensionPermissions = declared.copy(
        blockedDomains = old.blockedDomains.filter { blocked ->
            declared.domains.any { it.normaliseHost() == blocked.normaliseHost() }
        },
        dexOptIn = old.dexOptIn
    )

    private suspend fun fetchIndexBody(
        indexUrl: String
    ): AppResult<Pair<RepoIndex, String>> {
        val body = when (val raw = fetchRaw(indexUrl)) {
            is AppResult.Err -> return raw
            is AppResult.Ok -> raw.value
        }
        val index = when (val parsed = parseRepoIndex(body)) {
            is AppResult.Err -> return parsed
            is AppResult.Ok -> parsed.value
        }
        return AppResult.Ok(index to body)
    }

    private suspend fun fetchRaw(url: String): AppResult<String> =
        withContext(Dispatchers.IO) { fetchRawOnIo(url) }

    private suspend fun fetchRawOnIo(url: String): AppResult<String> {
        val response = when (
            val result = transport.execute(HttpTransport.Request(url = url))
        ) {
            is AppResult.Err -> return result
            is AppResult.Ok -> result.value
        }
        if (response.code !in 200..299) {
            response.body?.close()
            return AppResult.Err(HttpTransport.statusError(response.code))
        }
        val bytes = response.body?.use { it.readBytes() }
            ?: return AppResult.Err(
                AppError.ProviderDown("repository", detail = "empty response")
            )
        if (bytes.size > MAX_INDEX_BYTES) {
            return AppResult.Err(
                AppError.ProviderDown("repository", detail = "the list was too large")
            )
        }
        return AppResult.Ok(bytes.toString(Charsets.UTF_8))
    }

    private suspend fun downloadBytes(url: String): AppResult<ByteArray> =
        withContext(Dispatchers.IO) { downloadBytesOnIo(url) }

    private suspend fun downloadBytesOnIo(url: String): AppResult<ByteArray> {
        val response = when (
            val result = transport.execute(HttpTransport.Request(url = url))
        ) {
            is AppResult.Err -> return result
            is AppResult.Ok -> result.value
        }
        if (response.code !in 200..299) {
            response.body?.close()
            return AppResult.Err(HttpTransport.statusError(response.code))
        }
        val bytes = response.body?.use { stream -> stream.readBytes() }
            ?: return AppResult.Err(
                AppError.ProviderDown("repository", detail = "empty download")
            )
        if (bytes.size > MAX_ARTIFACT_BYTES) {
            return AppResult.Err(
                AppError.ProviderDown("repository", detail = "the source file was too large")
            )
        }
        return AppResult.Ok(bytes)
    }

    private suspend fun installedSnapshot(): List<InstalledExtension> =
        extensionDao.observeAll().first()

    private suspend fun repoDaoSnapshot(): List<ExtensionRepo> =
        repoDao.observeAll().first()

    /** Policy toggle (§9.1): safe updates auto-apply when on. Default on. */
    @Volatile
    var autoApplySafeUpdates: Boolean = true

    private val pendingIndexes = mutableMapOf<Long, String>()

    private fun dbKind(kind: ExtensionKind) = when (kind) {
        ExtensionKind.DECLARATIVE -> app.xreader.data.db.ExtensionKind.DECLARATIVE
        ExtensionKind.JS -> app.xreader.data.db.ExtensionKind.JS
        ExtensionKind.DEX -> app.xreader.data.db.ExtensionKind.DEX
    }

    private fun String.sanitisePath(): String =
        replace(Regex("[^A-Za-z0-9._-]"), "_").take(120).ifBlank { "pkg" }

    companion object {
        const val LINK_REPO_URL = "xreader://link-sources"
        /** v1.3.0: the synthetic repo the built-in default
         * sources live under (see [installBundledDefaults]). */
        const val BUNDLED_REPO_URL = "xreader://bundled-sources"

        /** v1.5.4 (spec §0.3): the sidecar file inside a
         * bundled package's dir recording the definitions
         * epoch the pass has applied to it (see
         * [BundledDefaults.BUNDLED_DEFINITIONS_EPOCH]). It
         * lives in the package dir — the per-package home the
         * store already keeps the definition file in — so it
         * is keyed by package id by construction and is
         * deleted with the package on uninstall. Absent =
         * epoch 0 (every pre-epoch install). */
        const val BUNDLED_EPOCH_FILE = "bundled-epoch"
        const val MAX_INDEX_BYTES = 4 * 1024 * 1024
        const val MAX_ARTIFACT_BYTES = 64 * 1024 * 1024

        /** v1.2.3: separators a page <title> uses between the
         * site's name and its tagline ("NovelBuddy— Read Web
         * Novels Online Free", "Site Name | Read Novels"). */
        private val TITLE_SEPARATORS = listOf(
            " — ", " – ", " | ", " · ", " - ", "—", "–"
        )

        /**
         * v1.2.3: a source name from a raw page title — the
         * HEAD segment only ("NovelBuddy"), never the tagline,
         * never a mid-word cut. A head that is implausibly
         * short (< 2 chars) or long (> 40) falls back to the
         * whole title trimmed to 40 chars at a word boundary.
         */
        fun cleanSiteTitle(rawTitle: String): String? {
            val title = rawTitle.trim()
            if (title.isEmpty()) return null
            var head = title
            for (separator in TITLE_SEPARATORS) {
                val index = title.indexOf(separator)
                if (index >= 2) {
                    head = title.substring(0, index).trim()
                    break
                }
            }
            if (head.length in 2..40) return head
            if (head.length <= 40) return head.ifBlank { null }
            val cut = head.substring(0, 40)
            return cut.substringBeforeLast(' ').ifBlank { cut }.trim()
                .ifBlank { null }
        }
    }
}
