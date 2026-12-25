package app.xreader.data.extension

import app.xreader.core.error.AppError
import app.xreader.core.error.AppResult
import app.xreader.data.db.ExtensionRepo
import app.xreader.data.db.InstalledExtension
import app.xreader.data.db.TrustState
import app.xreader.data.extension.ExtensionPermissions.Companion.encode
import app.xreader.data.net.HttpTransport
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Provider packs (Cycle 1 — layer 2 of the three-layer source
 * model: built-in verified defaults · PROVIDER PACKS through
 * the repo channel · the paste-a-link learner as safety net).
 *
 * A pack is a versioned JSON document the maintainer publishes
 * in the Xreader GitHub repo. It carries declarative source
 * configs in EXACTLY the shape the bundled defaults use
 * ([DeclarativeConfig]) and feeds the EXACT same install
 * pipeline: applying a pack materialises one trusted
 * declarative row per source under a synthetic "Provider
 * packs" repo, with the rules written to the same definition
 * files [ExtensionService] already loads. There is no second
 * engine.
 *
 * Trust rules (the plan's pack-trust recommendation):
 * - A pack is validated COMPLETELY — schema, every config
 *   through the declarative decoder, semantic checks — before
 *   anything is applied. An invalid pack changes nothing.
 * - Pack sources live in their own namespace: every source id
 *   starts with `pack-`, rows carry package ids under
 *   `packs.`, and a pack may only ever add/update/remove ITS
 *   OWN rows. User-added (link) sources, repo-installed
 *   sources and bundled defaults are structurally out of
 *   reach.
 * - The previous pack version is kept whole; one-tap rollback
 *   re-materialises it exactly (sources the newer pack added
 *   are removed, sources it dropped come back).
 * - Fetch failures are silent: the app keeps working with
 *   whatever pack state it already has.
 */

/** One pack document, as published. [sources] may be empty —
 * a live channel that has shipped nothing yet is a valid,
 * no-op pack (that is the state of the hosted file until the
 * first site conversions land). */
@Serializable
data class ProviderPack(
    val format: String = ProviderPackCodec.FORMAT_TAG,
    val formatVersion: Int = ProviderPackCodec.FORMAT_VERSION,
    val id: String,
    val version: Int,
    /** ISO calendar date (yyyy-MM-dd) the pack was published. */
    val date: String,
    /** 1.9.8: the inbuilt definitions epoch this pack was
     * written against. Its inbuilt overrides apply only
     * while this is at least the shipped epoch; an older
     * pack is outdated and the inbuilt definitions win.
     * Packs written before this field existed read as 0. */
    val baseEpoch: Int = 0,
    val sources: List<PackSource> = emptyList()
)

/** One source inside a pack: display metadata beside the
 * config itself. The metadata is what list UIs show before
 * (or without) materialising; [config] is the source of
 * truth and validation requires the two to agree on identity
 * (id, and the base URL's host). */
@Serializable
data class PackSource(
    val id: String,
    val name: String,
    val lang: String = "en",
    val baseUrl: String,
    val config: DeclarativeConfig,
    /** 1.9.10: this source's own definition version
     * (SourceIsolation). An override applies only when
     * this beats the inbuilt version for the same
     * source. 0 = undeclared (legacy packs, e.g. Source
     * Pack v3): the pack's baseEpoch rule decides, as
     * before. */
    val definitionVersion: Int = 0
)

object ProviderPackCodec {

    const val FORMAT_TAG = "xreader-provider-pack"
    const val FORMAT_VERSION = 1

    /** 1.9.6: format v2 — a storage pack (signed APK) may
     * also carry `bundled-<site>` ids: when that id names a
     * shipped inbuilt source the pack OVERRIDES it in place
     * (same row, same sourceId, library untouched); when it
     * names no shipped source (NovelDex/Cyrisia/Bunkobon,
     * removed from inbuilt in 1.9.6) it materialises as a
     * pack row keeping the id, so books already added keep
     * resolving. v1 documents stay pack-namespace only. */
    const val FORMAT_VERSION_STORAGE = 2

    /** The namespace every pack-managed source id lives in. */
    const val SOURCE_ID_PREFIX = "pack-"

    private val json = Json { ignoreUnknownKeys = true }
    private val packIdPattern = Regex("^[a-z0-9][a-z0-9-]*$")
    private val sourceIdPattern = Regex("^pack-[a-z0-9][a-z0-9-]*$")
    private val storageSourceIdPattern =
        Regex("^(pack|bundled)-[a-z0-9][a-z0-9-]*$")

    /**
     * Parse + validate a pack document. ANY problem — bad
     * JSON, wrong format/version shape, one bad config among
     * good ones, a duplicate or out-of-namespace id, metadata
     * that disagrees with its config — rejects the WHOLE pack
     * (an invalid pack changes nothing, by construction: this
     * runs before any apply step exists).
     */
    fun parse(raw: String): AppResult<ProviderPack> {
        val pack = runCatching {
            json.decodeFromString(ProviderPack.serializer(), raw)
        }.getOrElse {
            return AppResult.Err(
                AppError.ParseFailed(
                    "provider pack", "that pack file couldn't be read"
                )
            )
        }
        fun reject(detail: String): AppResult<ProviderPack> =
            AppResult.Err(AppError.ParseFailed("provider pack", detail))

        // Shape gate for the two version fields: kotlinx's JSON
        // decoder coerces a QUOTED number ("1") into an Int field
        // without complaint, so the decode above cannot tell a
        // well-shaped pack from a misshapen one. The published
        // format is strict — both versions are bare integer
        // tokens — so inspect the raw elements before trusting
        // the decoded values. (Gate-found at v1.4.0: the codec
        // accepted "version":"1".)
        val root = runCatching {
            json.parseToJsonElement(raw).jsonObject
        }.getOrNull()
        fun versionShapeOk(field: String): Boolean {
            val prim = root?.get(field) as? JsonPrimitive
                ?: return false
            return !prim.isString &&
                prim.content.toLongOrNull() != null
        }
        if (!versionShapeOk("formatVersion") ||
            !versionShapeOk("version")
        ) {
            return reject("that pack's version is misshapen")
        }
        // 1.9.8: baseEpoch, when present, is a bare
        // non-negative integer token like the versions.
        if (root?.containsKey("baseEpoch") == true &&
            !versionShapeOk("baseEpoch")
        ) {
            return reject("that pack's version is misshapen")
        }
        if (pack.baseEpoch < 0) {
            return reject("that pack's version is misshapen")
        }
        // 1.9.10: definitionVersion, when present on a
        // source, is a bare integer token too — a quoted
        // "15" must not coerce into a version.
        val rawSources = root?.get("sources") as?
            kotlinx.serialization.json.JsonArray
        if (rawSources != null) {
            for (element in rawSources) {
                val obj = element as? kotlinx.serialization
                    .json.JsonObject ?: continue
                val prim = obj["definitionVersion"] as?
                    JsonPrimitive ?: continue
                if (prim.isString ||
                    prim.content.toLongOrNull() == null
                ) {
                    return reject(
                        "that pack's version is misshapen"
                    )
                }
            }
        }

        if (pack.format != FORMAT_TAG) {
            return reject("that file isn't an Xreader provider pack")
        }
        if (pack.formatVersion != FORMAT_VERSION &&
            pack.formatVersion != FORMAT_VERSION_STORAGE
        ) {
            return reject("that pack needs a newer Xreader")
        }
        if (!packIdPattern.matches(pack.id)) {
            return reject("that pack's id is misshapen")
        }
        if (pack.version < 1) {
            return reject("that pack's version is misshapen")
        }
        val dateOk = runCatching {
            LocalDate.parse(pack.date, DateTimeFormatter.ISO_LOCAL_DATE)
        }.isSuccess
        if (!dateOk) return reject("that pack's date is misshapen")

        val seen = mutableSetOf<String>()
        val idPattern = if (
            pack.formatVersion == FORMAT_VERSION_STORAGE
        ) {
            storageSourceIdPattern
        } else {
            sourceIdPattern
        }
        for (source in pack.sources) {
            if (!idPattern.matches(source.id)) {
                return reject(
                    "a source in that pack sits outside the pack namespace"
                )
            }
            if (!seen.add(source.id)) {
                return reject("that pack lists one source twice")
            }
            if (source.name.isBlank() || source.lang.isBlank()) {
                return reject("a source in that pack is missing its name")
            }
            val config = source.config
            if (config.id != source.id) {
                return reject("a source in that pack disagrees with its rules")
            }
            val metaHost = source.baseUrl.normaliseHost()
            val configHost = config.baseUrl.normaliseHost()
            if (metaHost.isBlank() || metaHost != configHost) {
                return reject("a source in that pack points two ways at once")
            }
            if (source.definitionVersion < 0 ||
                source.definitionVersion >
                SourceIsolation.BASELINE_DEFINITION_VERSION + 100
            ) {
                // A version far beyond any shipped baseline
                // is a typo, not a fix: it could never be
                // retired by inbuilt promotion.
                return reject("that pack's version is misshapen")
            }
            // 1.9.10: the per-source contract (SourceIsolation)
            // — identity, a real host, a catalogue door,
            // Popular/Latest not the same list (a fragment
            // difference does not count), chapter rules
            // present. Chapter name may be blank (Empire
            // Novel's inbuilt recipe: the engine derives
            // the name from the chapter link).
            val violations =
                SourceIsolation.contractViolations(config)
            if (violations.isNotEmpty()) {
                return reject(
                    "a source in that pack breaks the " +
                        "source rules: " +
                        violations.joinToString("; ")
                )
            }
        }
        return AppResult.Ok(pack)
    }

    fun encode(pack: ProviderPack): String =
        json.encodeToString(ProviderPack.serializer(), pack)
}

/** The persisted state of one pack channel: the active pack
 * document and the previous one, kept WHOLE (raw JSON) so a
 * rollback restores the previous pack exactly, plus the
 * check bookkeeping the throttle runs on. */
@Serializable
data class StoredPackState(
    val packId: String,
    val activeRaw: String? = null,
    val activeVersion: Int = 0,
    val activeDate: String = "",
    val activeSourceIds: List<String> = emptyList(),
    val previousRaw: String? = null,
    val previousVersion: Int = 0,
    val lastCheckAtMs: Long = 0L,
    val lastOutcome: String = "",
    /** 1.9.6: "repo" (the quiet channel) or "storage"
     * (a signed pack APK the user picked from storage). */
    val origin: String = "repo"
)

/** The store seam pack state persists through — file-backed
 * in the app ([FileProviderPackStateStore] over
 * [ExtensionStore]), fakeable in tests. */
interface ProviderPackStateStore {
    fun load(packId: String): StoredPackState
    fun save(state: StoredPackState)
    fun knownPackIds(): List<String>

    /** 1.9.6: forget a pack entirely (uninstall). Default
     * keeps older fakes compiling: an empty state reads as
     * "no pack" everywhere [ProviderPackManager.info] looks. */
    fun delete(packId: String) {
        save(StoredPackState(packId = packId))
    }
}

class FileProviderPackStateStore(
    private val store: ExtensionStore
) : ProviderPackStateStore {

    private val json = Json { ignoreUnknownKeys = true }

    override fun load(packId: String): StoredPackState {
        val raw = store.readText(store.packStateFile(packId))
            ?: return StoredPackState(packId = packId)
        return runCatching {
            json.decodeFromString(StoredPackState.serializer(), raw)
        }.getOrNull()?.takeIf { it.packId == packId }
            ?: StoredPackState(packId = packId)
    }

    override fun save(state: StoredPackState) {
        store.writeText(
            store.packStateFile(state.packId),
            json.encodeToString(StoredPackState.serializer(), state)
        )
    }

    override fun knownPackIds(): List<String> = store.packIdsOnDisk()

    override fun delete(packId: String) {
        store.deletePackState(packId)
    }
}

/** What one apply did, in source ids. [skipped] names
 * inbuilt sources the pack meant to override but did not:
 * the stored definition was the user's own change, which
 * a pack never overwrites (the overlay seam's rule). */
data class PackApplyReport(
    val packId: String,
    val version: Int,
    val date: String,
    val added: List<String>,
    val updated: List<String>,
    val removed: List<String>,
    val skipped: List<String> = emptyList(),
    /** 1.9.8: inbuilt sources this pack meant to override
     * but did not because the pack is outdated — the
     * inbuilt definitions are in use for these. */
    val outdatedOverrides: List<String> = emptyList()
)

/** The pack channel's user-facing state (the pack row). */
data class PackInfo(
    val packId: String,
    val version: Int,
    val date: String,
    val sourceIds: List<String>,
    val canRollback: Boolean,
    val previousVersion: Int,
    /** 1.9.6: display names of the applied sources, in
     * pack order — the details list reads these, not ids. */
    val sourceNames: List<String> = emptyList(),
    val origin: String = "repo",
    /** 1.9.8: the pack was written against an older
     * inbuilt epoch — its inbuilt overrides no longer
     * apply and the inbuilt definitions are in use.
     * Sources the pack itself added keep working. */
    val outdated: Boolean = false,
    /** 1.9.10: names of the overrides that did not apply
     * because they are outdated for this Xreader — the
     * pack row names them instead of vanishing them. */
    val outdatedSourceNames: List<String> = emptyList()
)

sealed interface PackCheckOutcome {
    /** The automatic check ran too recently — nothing fetched. */
    data object SkippedThrottled : PackCheckOutcome
    data class UpToDate(val version: Int) : PackCheckOutcome
    data class Updated(val report: PackApplyReport) : PackCheckOutcome
    /** Silent by design at call sites: whatever pack state the
     * app already has keeps working. */
    data class Failed(val error: AppError) : PackCheckOutcome
}

/**
 * Applies, updates and rolls back provider packs. Mirrors
 * [RepoManager.installBundledDefaults]' materialisation
 * exactly — same row shape, same definition files, same
 * fingerprint bookkeeping — under the synthetic pack repo.
 */
class ProviderPackManager(
    private val repoDao: app.xreader.data.db.ExtensionRepoDao,
    private val extensionDao: app.xreader.data.db.InstalledExtensionDao,
    private val store: ExtensionStore,
    private val transport: HttpTransport,
    private val service: ExtensionService,
    private val stateStore: ProviderPackStateStore,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    /** 1.9.6: the inbuilt-override seam — wired to
     * RepoManager.applySourcePackOverlay in production
     * (the same overlay the quiet source-pack channel
     * uses: shipped-or-previous-pack definitions move, a
     * user-changed definition never does). The config
     * speaks in configIds ("brightnovel"), exactly as the
     * overlay expects. Null in tests that don't exercise
     * overrides; an override pack then refuses plainly. */
    private val applyBundledOverlay: (suspend (
        pack: DeclarativeConfig,
        previousPack: DeclarativeConfig?,
        baseEpoch: Int
    ) -> Boolean)? = null,
    /** 1.9.6: restore one inbuilt source's shipped
     * definition (pack uninstall / dropped override) —
     * wired to RepoManager.restoreBundledDefinition. */
    private val restoreBundled: (suspend (
        configId: String
    ) -> Boolean)? = null
) {

    /** 1.9.8: is this pack outdated for the shipped
     * inbuilt definitions? Only a pack that overrides
     * inbuilt sources can be — a pack that only adds its
     * own sources has nothing to be outdated against. */
    private fun isOutdated(pack: ProviderPack): Boolean =
        pack.sources.any { source ->
            val configId = overrideConfigId(source.id)
            configId != null && !SourceIsolation
                .packOverrideApplies(
                    configId,
                    source.definitionVersion,
                    pack.baseEpoch
                )
        }

    /** 1.9.10: is this one pack source an outdated
     * override? Precedence is per source now: one stale
     * override never blocks the pack's other sources. */
    private fun isOutdatedOverride(
        pack: ProviderPack,
        source: PackSource
    ): Boolean {
        val configId = overrideConfigId(source.id)
            ?: return false
        return !SourceIsolation.packOverrideApplies(
            configId, source.definitionVersion, pack.baseEpoch
        )
    }

    /** One pack's live state, for its pack row. */
    fun info(packId: String = PACK_ID): PackInfo? {
        val state = stateStore.load(packId)
        val raw = state.activeRaw ?: return null
        val parsed = ProviderPackCodec.parse(raw)
        val names = when (parsed) {
            is AppResult.Ok -> parsed.value.sources
                .filter { it.id in state.activeSourceIds }
                .map { it.name }
            is AppResult.Err -> emptyList()
        }
        val outdated = when (parsed) {
            is AppResult.Ok -> isOutdated(parsed.value)
            is AppResult.Err -> false
        }
        val outdatedNames = when (parsed) {
            is AppResult.Ok -> parsed.value.sources
                .filter { isOutdatedOverride(parsed.value, it) }
                .map { it.name }
            is AppResult.Err -> emptyList()
        }
        return PackInfo(
            packId = state.packId,
            version = state.activeVersion,
            date = state.activeDate,
            sourceIds = state.activeSourceIds,
            canRollback = state.previousRaw != null,
            previousVersion = state.previousVersion,
            sourceNames = names,
            origin = state.origin,
            outdated = outdated,
            outdatedSourceNames = outdatedNames
        )
    }

    /** 1.9.6: every installed pack, repo channel first —
     * the installed-packs list reads this. */
    fun infos(): List<PackInfo> =
        stateStore.knownPackIds()
            .sortedWith(compareBy({ it != PACK_ID }, { it }))
            .mapNotNull { info(it) }

    /** The plain-words badge a pack-managed source carries:
     * "Updated by pack · <date>". Null for any source no
     * active pack manages. */
    fun badgeFor(sourceId: String): String? {
        for (packId in stateStore.knownPackIds()) {
            val state = stateStore.load(packId)
            val raw = state.activeRaw ?: continue
            if (sourceId in state.activeSourceIds) {
                val parsed = ProviderPackCodec.parse(raw)
                if (parsed is AppResult.Ok &&
                    parsed.value.sources.any {
                        it.id == sourceId &&
                            isOutdatedOverride(parsed.value, it)
                    }
                ) {
                    return "Pack outdated · inbuilt in use"
                }
                return "Updated by pack · ${state.activeDate}"
            }
            // An outdated pack's overrides are no longer in
            // activeSourceIds (they were not applied), but
            // the source still carries the plain state.
            val parsed = ProviderPackCodec.parse(raw)
            if (parsed is AppResult.Ok &&
                parsed.value.sources.any {
                    it.id == sourceId &&
                        isOutdatedOverride(parsed.value, it)
                }
            ) {
                return "Pack outdated · inbuilt in use"
            }
        }
        return null
    }

    /** 1.9.6: does this pack source override a shipped
     * inbuilt source? The id is `bundled-<configId>` and
     * the configId names a bundled spec. A `bundled-` id
     * naming no shipped spec is a pack row that keeps the
     * id (books added under it keep resolving). */
    private fun overrideConfigId(sourceId: String): String? {
        if (!sourceId.startsWith("bundled-")) return null
        val configId = sourceId.removePrefix("bundled-")
        return configId.takeIf { id ->
            BundledDefaults.SPECS.any { it.configId == id }
        }
    }

    /**
     * The pack check. [manual] = the user tapped "Check for
     * pack updates" (never throttled); the automatic check is
     * throttled to once per [AUTO_CHECK_INTERVAL_MS]. Every
     * failure — network, HTTP, an invalid document, a version
     * that isn't newer — leaves the applied pack untouched.
     */
    suspend fun checkForUpdates(manual: Boolean): PackCheckOutcome {
        val state = stateStore.load(PACK_ID)
        val now = nowMs()
        if (!manual &&
            state.lastCheckAtMs > 0 &&
            now - state.lastCheckAtMs < AUTO_CHECK_INTERVAL_MS
        ) {
            return PackCheckOutcome.SkippedThrottled
        }
        val raw = when (val fetched = fetchRaw(PACK_URL)) {
            is AppResult.Err -> {
                recordCheck(state, now, "failed")
                return PackCheckOutcome.Failed(fetched.error)
            }
            is AppResult.Ok -> fetched.value
        }
        val pack = when (val parsed = ProviderPackCodec.parse(raw)) {
            is AppResult.Err -> {
                recordCheck(state, now, "failed")
                return PackCheckOutcome.Failed(parsed.error)
            }
            is AppResult.Ok -> parsed.value
        }
        // The repo channel is unsigned HTTPS: it may only
        // ever carry v1 pack-namespace documents. Inbuilt
        // overrides (v2) arrive only in a signed storage
        // pack APK.
        if (pack.id != PACK_ID ||
            pack.formatVersion !=
            ProviderPackCodec.FORMAT_VERSION
        ) {
            recordCheck(state, now, "failed")
            return PackCheckOutcome.Failed(
                AppError.ParseFailed(
                    "provider pack", "that pack belongs to another channel"
                )
            )
        }
        if (pack.version <= state.activeVersion) {
            recordCheck(state, now, "up-to-date")
            return PackCheckOutcome.UpToDate(state.activeVersion)
        }
        return when (
            val applied = applyInternal(pack, raw, state.activeRaw)
        ) {
            is AppResult.Err -> {
                recordCheck(state, now, "failed")
                PackCheckOutcome.Failed(applied.error)
            }
            is AppResult.Ok -> {
                // applyInternal saved its own state; re-stamp
                // the check bookkeeping on top of it.
                val fresh = stateStore.load(PACK_ID)
                stateStore.save(
                    fresh.copy(lastCheckAtMs = now, lastOutcome = "updated")
                )
                PackCheckOutcome.Updated(applied.value)
            }
        }
    }

    /**
     * Apply a validated pack document directly (the manual /
     * test entry point; the check path calls the same code).
     * The pack being applied becomes active; the pack that
     * was active becomes the stored previous version.
     */
    suspend fun applyPack(pack: ProviderPack, rawJson: String): AppResult<PackApplyReport> {
        val state = stateStore.load(pack.id)
        return applyInternal(pack, rawJson, state.activeRaw)
    }

    /** 1.9.6: install a pack document the user picked from
     * storage (already signature-verified by the APK road —
     * see StoragePackApk). Same validation and apply as the
     * repo channel; the version must move forward, so
     * re-picking the same or an older pack answers plainly
     * instead of silently re-applying. */
    suspend fun installStoragePack(
        rawJson: String
    ): AppResult<PackApplyReport> {
        val pack = when (val parsed = ProviderPackCodec.parse(rawJson)) {
            is AppResult.Err -> return parsed
            is AppResult.Ok -> parsed.value
        }
        if (pack.id == PACK_ID ||
            pack.formatVersion !=
            ProviderPackCodec.FORMAT_VERSION_STORAGE
        ) {
            return AppResult.Err(
                AppError.ParseFailed(
                    "provider pack",
                    "that file isn't an Xreader source pack"
                )
            )
        }
        // 1.9.8/1.9.10: an outdated override must never
        // overlay the shipped definition. Precedence is
        // per source: a mixed pack still applies its
        // current sources and names the outdated ones in
        // the report. Refuse plainly only when NOTHING in
        // the pack would apply.
        if (pack.sources.isNotEmpty() &&
            pack.sources.all { isOutdatedOverride(pack, it) }
        ) {
            return AppResult.Err(
                AppError.ParseFailed(
                    "provider pack",
                    "that source pack is outdated for this " +
                        "Xreader — your inbuilt sources stay " +
                        "in use. Install a newer pack."
                )
            )
        }
        val state = stateStore.load(pack.id)
        // Same version may re-apply only when the last
        // apply skipped a source (user-changed definition
        // since reset). Outdated overrides are excluded
        // from that count: a mixed pack re-picked must
        // answer "already installed", never re-apply and
        // destroy the stored previous version (rollback).
        val applicableCount = pack.sources.count {
            !isOutdatedOverride(pack, it)
        }
        val retrySkipped = state.activeRaw != null &&
            pack.version == state.activeVersion &&
            state.activeSourceIds.size < applicableCount
        if (state.activeRaw != null &&
            pack.version <= state.activeVersion &&
            !retrySkipped
        ) {
            return AppResult.Err(
                AppError.ParseFailed(
                    "provider pack",
                    if (pack.version == state.activeVersion) {
                        "that source pack is already installed"
                    } else {
                        "that source pack is older than the " +
                            "installed one"
                    }
                )
            )
        }
        return applyInternal(
            pack, rawJson, state.activeRaw, origin = "storage"
        )
    }

    /** 1.9.6: uninstall one pack whole. Pack rows it added
     * are removed; inbuilt sources it overrode return to
     * their shipped inbuilt definition; library books,
     * history and downloaded chapters are never touched.
     * The pack state is forgotten, so the same pack can be
     * installed again later. */
    suspend fun uninstallPack(
        packId: String
    ): AppResult<PackApplyReport> {
        val state = stateStore.load(packId)
        val raw = state.activeRaw ?: return AppResult.Err(
            AppError.ParseFailed(
                "provider pack", "that source pack isn't installed"
            )
        )
        val removed = mutableListOf<String>()
        val repo = packRepoOrNull()
        val activeSources = when (
            val parsed = ProviderPackCodec.parse(raw)
        ) {
            is AppResult.Ok -> parsed.value.sources
                .associateBy { it.id }
            is AppResult.Err -> emptyMap()
        }
        // Overrides first: if a restore genuinely fails,
        // pack state stays so uninstall can be retried.
        for (sourceId in state.activeSourceIds) {
            if (overrideConfigId(sourceId) == null) continue
            val source = activeSources[sourceId]
            val restored = source?.let {
                restoreOverride(it)
            } ?: false
            if (!restored) {
                return AppResult.Err(
                    AppError.ParseFailed(
                        "provider pack",
                        "that source pack couldn't be " +
                            "removed — your sources keep " +
                            "working as they are"
                    )
                )
            }
            removed += sourceId
        }
        for (sourceId in state.activeSourceIds) {
            if (overrideConfigId(sourceId) != null) continue
            val packageId = packageIdFor(sourceId)
            val row = extensionDao.getByPackageId(packageId)
                ?: continue
            if (repo == null || row.repoId != repo.id) continue
            extensionDao.delete(row)
            store.deletePackage(packageId)
            service.invalidate(row.id)
            removed += sourceId
        }
        stateStore.delete(packId)
        return AppResult.Ok(
            PackApplyReport(
                packId = packId,
                version = state.activeVersion,
                date = state.activeDate,
                added = emptyList(),
                updated = emptyList(),
                removed = removed
            )
        )
    }

    /**
     * One-tap rollback: the stored previous pack becomes
     * active again — its sources re-materialised exactly,
     * sources the newer pack added removed, sources it had
     * dropped restored. The pack rolled away from becomes
     * the new previous (rollback is itself reversible).
     */
    suspend fun rollback(
        packId: String = PACK_ID
    ): AppResult<PackApplyReport> {
        val state = stateStore.load(packId)
        val previousRaw = state.previousRaw ?: return AppResult.Err(
            AppError.ParseFailed(
                "provider pack", "there's no earlier pack to go back to"
            )
        )
        val previous = when (val parsed = ProviderPackCodec.parse(previousRaw)) {
            is AppResult.Err -> return parsed
            is AppResult.Ok -> parsed.value
        }
        return applyInternal(previous, previousRaw, state.activeRaw)
    }


    /** 1.9.6: undo one inbuilt override safely. Restores
     * the shipped definition ONLY when the stored
     * definition is still the pack's (or already shipped);
     * a definition the user changed after the pack stands
     * untouched. The overlay document is deleted either
     * way so the launch re-apply cannot resurrect it.
     * False = restore genuinely failed; caller keeps pack
     * state so uninstall can be retried. */
    private suspend fun restoreOverride(
        source: PackSource
    ): Boolean {
        val configId = overrideConfigId(source.id)
            ?: return true
        val packageId = "bundled.${source.id}"
        val storedText = store.readText(
            store.definitionFile(packageId)
        )
        val storedFingerprint = storedText?.let { text ->
            runCatching {
                DeclarativeFingerprints.of(
                    DeclarativeFingerprints.decode(text)
                )
            }.getOrNull()
        }
        val shipped = BundledDefaults.configs()
            .firstOrNull { it.id == source.id }
        val shippedFingerprint = shipped?.let {
            DeclarativeFingerprints.of(listOf(it))
        }
        val bundledName = BundledDefaults.SPECS
            .firstOrNull { it.configId == configId }?.name
            ?: source.name
        val packFingerprint = DeclarativeFingerprints.of(
            listOf(
                source.config.copy(
                    name = bundledName,
                    maintainerVerified = true
                )
            )
        )
        val restored = when {
            storedFingerprint == null -> false
            storedFingerprint == shippedFingerprint -> true
            storedFingerprint == packFingerprint ->
                restoreBundled?.invoke(configId) ?: false
            else -> true // user's own change stands
        }
        if (restored) store.deleteSourcePackFile(configId)
        return restored
    }

    private fun recordCheck(state: StoredPackState, atMs: Long, outcome: String) {
        stateStore.save(state.copy(lastCheckAtMs = atMs, lastOutcome = outcome))
    }

    private suspend fun applyInternal(
        pack: ProviderPack,
        rawJson: String,
        previousRaw: String?,
        origin: String? = null
    ): AppResult<PackApplyReport> {
        // ── Pre-flight: EVERY refusal happens before a single
        // write, so a rejected pack changes nothing. ─────────
        val existingRepo = packRepoOrNull()
        for (source in pack.sources) {
            if (overrideConfigId(source.id) != null) {
                // 1.9.6 inbuilt override: the bundled row must
                // exist (the startup bundled pass creates it)
                // and the overlay seam must be wired.
                if (applyBundledOverlay == null) {
                    return AppResult.Err(
                        AppError.ParseFailed(
                            "provider pack",
                            "this pack updates an inbuilt source " +
                                "and needs a newer Xreader"
                        )
                    )
                }
                val bundledRow = extensionDao.getByPackageId(
                    "bundled.${source.id}"
                )
                if (bundledRow == null) {
                    return AppResult.Err(
                        AppError.ParseFailed(
                            "provider pack",
                            "${source.name} isn't installed as an " +
                                "inbuilt source on this phone"
                        )
                    )
                }
                continue
            }
            val row = extensionDao.getByPackageId(packageIdFor(source.id))
            if (row != null &&
                (existingRepo == null || row.repoId != existingRepo.id)
            ) {
                return AppResult.Err(
                    AppError.ParseFailed(
                        "provider pack",
                        "one of that pack's sources is already yours another way"
                    )
                )
            }
        }
        // A source id another row already declares (link-
        // added, learned, repo-installed) would duplicate
        // in Explore — refuse plainly. The pack's own row
        // and the bundled row it overrides are the only
        // allowed holders.
        val allRows = extensionDao.allNow()
        for (source in pack.sources) {
            val allowed = setOf(
                packageIdFor(source.id), "bundled.${source.id}"
            )
            val clashRow = allRows.firstOrNull { row ->
                row.packageId !in allowed &&
                    row.sourceIds.split(",")
                        .map { it.trim() }
                        .contains(source.id)
            }
            if (clashRow != null) {
                return AppResult.Err(
                    AppError.ParseFailed(
                        "provider pack",
                        "${source.name} is already in your " +
                            "sources another way — remove " +
                            "that one first"
                    )
                )
            }
        }
        for (otherId in stateStore.knownPackIds()) {
            if (otherId == pack.id) continue
            val other = stateStore.load(otherId)
            val clash = pack.sources.firstOrNull {
                it.id in other.activeSourceIds
            }
            if (clash != null) {
                return AppResult.Err(
                    AppError.ParseFailed(
                        "provider pack",
                        "another pack already provides ${clash.name}"
                    )
                )
            }
        }

        // ── Materialise, exactly like the bundled defaults. ─
        val repo = existingRepo ?: createPackRepo()
        val state = stateStore.load(pack.id)
        val now = nowMs()
        val added = mutableListOf<String>()
        val updated = mutableListOf<String>()
        val removed = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val outdatedOverrides = mutableListOf<String>()
        val appliedIds = mutableListOf<String>()
        val previousPackSources = state.activeRaw?.let { raw ->
            when (val parsed = ProviderPackCodec.parse(raw)) {
                is AppResult.Ok -> parsed.value.sources
                    .associateBy { it.id }
                is AppResult.Err -> emptyMap()
            }
        } ?: emptyMap()

        for (source in pack.sources) {
            val config = source.config
            MirrorHosts.register(config.baseUrl, config.backupHosts)
            val overrideId = overrideConfigId(config.id)
            if (overrideId != null &&
                isOutdatedOverride(pack, source)
            ) {
                // 1.9.8: an outdated pack never overlays an
                // inbuilt source (rollback to an old pack
                // lands here; a fresh outdated install is
                // refused earlier). If a pack definition —
                // this pack's or the previous pack's — is
                // still stored, the inbuilt definition wins
                // back. A user-changed definition stands.
                val bundledName = BundledDefaults.SPECS
                    .first { it.configId == overrideId }.name
                fun effectiveFingerprint(
                    c: DeclarativeConfig
                ): String = DeclarativeFingerprints.of(
                    listOf(
                        c.copy(
                            id = config.id,
                            name = bundledName,
                            maintainerVerified = true
                        )
                    )
                )
                val storedText = store.readText(
                    store.definitionFile("bundled.${config.id}")
                )
                val storedFingerprint = storedText?.let { text ->
                    runCatching {
                        DeclarativeFingerprints.of(
                            DeclarativeFingerprints.decode(text)
                        )
                    }.getOrNull()
                }
                val packManaged = storedFingerprint != null &&
                    (storedFingerprint ==
                        effectiveFingerprint(config) ||
                        previousPackSources[config.id]?.let {
                            storedFingerprint ==
                                effectiveFingerprint(it.config)
                        } == true)
                if (packManaged) {
                    restoreBundled?.invoke(overrideId)
                }
                store.deleteSourcePackFile(overrideId)
                outdatedOverrides += config.id
                continue
            }
            if (overrideId != null) {
                // 1.9.6: override the inbuilt source in place
                // through the existing overlay seam. The
                // overlay speaks in configIds and only moves
                // shipped-or-previous-pack definitions; a
                // user-changed definition is skipped and
                // named in the report, never overwritten.
                val overlayConfig = config.copy(id = overrideId)
                val previousRawOverlay = store.readText(
                    store.sourcePackFile(overrideId)
                )
                val previousOverlay = previousRawOverlay?.let {
                    SourcePackCodec.parseDocument(it, overrideId)
                        ?.config
                }
                // 1.9.10: a per-source version that beats
                // inbuilt is current by definition; the
                // seam's epoch gate sees it as current.
                val effectiveBaseEpoch =
                    if (source.definitionVersion > 0) {
                        maxOf(
                            pack.baseEpoch,
                            BundledDefaults
                                .BUNDLED_DEFINITIONS_EPOCH + 1
                        )
                    } else {
                        pack.baseEpoch
                    }
                val moved = applyBundledOverlay?.invoke(
                    overlayConfig, previousOverlay,
                    effectiveBaseEpoch
                ) ?: false
                // Already exactly this pack's rules also reads
                // as not-moved; tell the two apart by the
                // stored definition's fingerprint.
                val bundledName = BundledDefaults.SPECS
                    .first { it.configId == overrideId }.name
                val effective = overlayConfig.copy(
                    id = config.id,
                    name = bundledName,
                    maintainerVerified = true
                )
                val storedText = store.readText(
                    store.definitionFile("bundled.${config.id}")
                )
                val alreadyEffective = storedText != null &&
                    runCatching {
                        DeclarativeFingerprints.of(
                            DeclarativeFingerprints.decode(storedText)
                        ) == DeclarativeFingerprints.of(
                            listOf(effective)
                        )
                    }.getOrDefault(false)
                if (moved || alreadyEffective) {
                    // Persist the overlay document so the
                    // launch re-apply pass can restore it —
                    // but only while its base epoch is still
                    // current (1.9.8: the wrapper carries the
                    // epoch; an outdated document is dropped
                    // at launch and the inbuilt wins).
                    // Written only after the apply.
                    store.writeText(
                        store.sourcePackFile(overrideId),
                        SourcePackCodec.encodeDocument(
                            overlayConfig, pack.baseEpoch,
                            source.definitionVersion
                        )
                    )
                    appliedIds += config.id
                    if (moved) updated += config.id
                } else {
                    skipped += config.id
                }
                continue
            }
            val packageId = packageIdFor(config.id)
            val fingerprint = DeclarativeFingerprints.of(listOf(config))
            store.writeText(
                store.definitionFile(packageId),
                DeclarativeFingerprints.encode(listOf(config))
            )
            val permissions = ExtensionPermissions(
                domains = listOf(config.baseUrl.normaliseHost()) +
                    config.extraDomains
            )
            val existing = extensionDao.getByPackageId(packageId)
            appliedIds += config.id
            if (existing != null && existing.sha256 == fingerprint) {
                // Already exactly this pack's rules — the row
                // is current; counting it as updated would be
                // a lie in the report.
            } else if (existing == null) {
                extensionDao.insert(
                    InstalledExtension(
                        repoId = repo.id,
                        displayName = config.name,
                        packageId = packageId,
                        versionName = "Pack v${pack.version}",
                        versionCode = pack.version.toLong(),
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
                )
                added += config.id
            } else {
                extensionDao.update(
                    existing.copy(
                        displayName = config.name,
                        versionName = "Pack v${pack.version}",
                        versionCode = existing.versionCode + 1,
                        sha256 = fingerprint,
                        sourceIds = config.id,
                        languages = config.lang,
                        permissionsJson = permissions.encode(),
                        updatedAt = now
                    )
                )
                service.invalidate(existing.id)
                updated += config.id
            }
        }

        // Sources the previous active pack shipped that this
        // one doesn't: pack rows go away; an inbuilt source
        // the pack no longer overrides returns to its
        // shipped definition. Only rows under the pack repo
        // with pack package ids are ever deleted.
        val previousActiveSources = state.activeRaw?.let {
            when (val parsed = ProviderPackCodec.parse(it)) {
                is AppResult.Ok -> parsed.value.sources
                    .associateBy { source -> source.id }
                is AppResult.Err -> emptyMap()
            }
        } ?: emptyMap()
        val newIds = pack.sources.map { it.id }.toSet()
        for (oldId in state.activeSourceIds) {
            if (oldId in newIds) continue
            val overrideId = overrideConfigId(oldId)
            if (overrideId != null) {
                val oldSource = previousActiveSources[oldId]
                val restored = oldSource?.let {
                    restoreOverride(it)
                } ?: false
                if (restored) {
                    removed += oldId
                } else {
                    skipped += oldId
                }
                continue
            }
            val packageId = packageIdFor(oldId)
            val row = extensionDao.getByPackageId(packageId) ?: continue
            if (row.repoId != repo.id) continue
            extensionDao.delete(row)
            store.deletePackage(packageId)
            service.invalidate(row.id)
            removed += oldId
        }

        // 1.9.10: re-applying the SAME pack (same version,
        // same document — the retry-skipped road) must not
        // overwrite the stored previous version with
        // itself; rollback would lose the real previous.
        val samePackReapply =
            pack.version == state.activeVersion &&
                rawJson == state.activeRaw
        val keptPreviousRaw = if (samePackReapply) {
            state.previousRaw
        } else {
            previousRaw
        }
        val previousVersion = keptPreviousRaw?.let { raw ->
            when (val parsed = ProviderPackCodec.parse(raw)) {
                is AppResult.Ok -> parsed.value.version
                is AppResult.Err -> 0
            }
        } ?: 0
        stateStore.save(
            StoredPackState(
                packId = pack.id,
                activeRaw = rawJson,
                activeVersion = pack.version,
                activeDate = pack.date,
                activeSourceIds = appliedIds,
                previousRaw = keptPreviousRaw,
                previousVersion = previousVersion,
                lastCheckAtMs = state.lastCheckAtMs,
                lastOutcome = "applied",
                origin = origin ?: state.origin
            )
        )
        return AppResult.Ok(
            PackApplyReport(
                packId = pack.id,
                version = pack.version,
                date = pack.date,
                added = added,
                updated = updated,
                removed = removed,
                skipped = skipped,
                outdatedOverrides = outdatedOverrides
            )
        )
    }

    private suspend fun packRepoOrNull(): ExtensionRepo? =
        repoDao.observeAll().first()
            .firstOrNull { it.indexUrl == PACK_REPO_URL }

    private suspend fun createPackRepo(): ExtensionRepo {
        val repo = ExtensionRepo(
            name = "Provider packs",
            indexUrl = PACK_REPO_URL,
            indexSha256 = null,
            lastFetchedAt = null,
            enabled = true
        )
        return repo.copy(id = repoDao.insert(repo))
    }

    private suspend fun fetchRaw(url: String): AppResult<String> =
        kotlinx.coroutines.withContext(
            kotlinx.coroutines.Dispatchers.IO
        ) { fetchRawOnIo(url) }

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
                AppError.ProviderDown("provider pack", detail = "empty response")
            )
        if (bytes.size > MAX_PACK_BYTES) {
            return AppResult.Err(
                AppError.ProviderDown(
                    "provider pack", detail = "the pack was too large"
                )
            )
        }
        return AppResult.Ok(bytes.toString(Charsets.UTF_8))
    }

    companion object {
        /** The one pack channel this build ships. */
        const val PACK_ID = "novels"

        /** Where the pack document lives — the repo must host
         * a file at exactly this path (packs/novels.json). */
        const val PACK_URL =
            "https://raw.githubusercontent.com/Hyperjoker2511/Xreader" +
                "/main/packs/novels.json"

        /** The synthetic repo pack sources live under. */
        const val PACK_REPO_URL = "xreader://provider-packs"

        const val AUTO_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000
        const val MAX_PACK_BYTES = 4 * 1024 * 1024

        /** A pack source's extension package id — the `packs.`
         * prefix is the marker that keeps pack rows distinct
         * from bundled (`bundled.`), repo and link rows. */
        fun packageIdFor(sourceId: String): String = "packs.$sourceId"
    }
}
