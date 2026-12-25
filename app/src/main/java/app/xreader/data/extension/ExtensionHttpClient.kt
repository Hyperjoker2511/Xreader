package app.xreader.data.extension

import app.xreader.core.error.AppError
import app.xreader.core.error.AppResult
import app.xreader.data.net.HttpTransport
import app.xreader.extensionapi.HostResponse
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.URI

/**
 * Per-extension rate limiting: catalogue scraping shouldn't hammer a
 * small novel site (PLAN §5 — "politeness defaults"). One instance per
 * extension; the delay function is injectable for tests.
 */
class RateLimiter(
    private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val delayMs: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) }
) {
    private val mutex = Mutex()
    private var lastRequestAt: Long = Long.MIN_VALUE / 2

    suspend fun awaitTurn() {
        val wait = mutex.withLock {
            val now = nowMs()
            val earliest = lastRequestAt + minIntervalMs
            lastRequestAt = maxOf(now, earliest)
            (earliest - now).coerceAtLeast(0)
        }
        if (wait > 0) delayMs(wait)
    }

    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 350L
    }
}

/**
 * v1.5.2 fix (FIX-3, §4): marks a coroutine as running on behalf of
 * SEARCH. Requests issued inside it carry the search-scoped 15 s
 * call timeout ([app.xreader.data.net.OkHttpTransport
 * .SEARCH_CALL_TIMEOUT_SECONDS]) instead of the 300 s reading
 * budget — the printed §4 mechanism, wired into the actual search
 * path (GlobalSearch wraps every fan-out leg in this element).
 */
object SearchCallScope : kotlin.coroutines.CoroutineContext.Element,
    kotlinx.coroutines.ThreadContextElement<Unit> {
    override val key: kotlin.coroutines.CoroutineContext.Key<SearchCallScope>
        get() = Key
    object Key : kotlin.coroutines.CoroutineContext.Key<SearchCallScope>

    /**
     * The blocking-bridge twin (found by the FIX-3 real-set leg):
     * declarative sources reach this client through HostHttpImpl's
     * `runBlocking` bridges, which start a FRESH coroutine context —
     * a plain context element never reaches
     * `currentCoroutineContext()` on the far side, so the 15 s
     * stamp silently never landed for declarative legs. As a
     * [kotlinx.coroutines.ThreadContextElement] this object also
     * stamps the marker onto the thread for as long as a leg
     * executes on it; the nested runBlocking runs on that same
     * thread, so the stamp survives the bridge. Restored on
     * dispatch-out — pooled threads never leak the mark.
     */
    private val onThread = ThreadLocal<Boolean>()

    override fun updateThreadContext(
        context: kotlin.coroutines.CoroutineContext
    ) {
        onThread.set(true)
    }

    override fun restoreThreadContext(
        context: kotlin.coroutines.CoroutineContext,
        oldState: Unit
    ) {
        onThread.remove()
    }

    /** True when the current coroutine carries the element OR the
     * current thread is executing a search leg (the bridge case). */
    suspend fun isActive(): Boolean =
        kotlinx.coroutines.currentCoroutineContext()[Key] != null ||
            onThread.get() == true
}

/**
 * THE security-critical class of Phase 3 (§9.1): every byte of network
 * traffic an extension causes goes through here, and the whitelist is
 * enforced inside it — checked before the request AND on every
 * redirect hop, because the underlying transport does not follow
 * redirects (the container wires it a no-redirect client). An
 * extension physically cannot call a non-whitelisted host: there is
 * simply no code path that skips the check.
 *
 * Also here: the saved login session is attached (cookies + the user's
 * browser UA), Set-Cookie responses are captured back into the
 * session, and requests are rate-limited per extension.
 */
class ExtensionHttpClient(
    private val transport: HttpTransport,
    private val sessionStore: SessionStore,
    /** KeyVault session key for this extension ("ext-<row id>"). */
    private val sessionKey: String,
    /** Human label for error messages ("NovelFull"). */
    private val label: String,
    private val whitelist: () -> ExtensionPermissions,
    private val rateLimiter: RateLimiter,
    /** v1.2.0 (B1): byte fetches (chapter images) get their OWN,
     * much lighter limiter — the 350 ms page politeness interval
     * must not serialise a chapter's images one by one. Null =
     * this client makes its own (unshared) byte limiter; the
     * host factory passes a per-extension shared one so the
     * context client and the byte-fetch twin pace together. */
    byteRateLimiter: RateLimiter? = null,
    /** v1.3.4 (T1): the source's declared header bindings
     * (cookie → header, exact hosts) — attached per attempt
     * host below. Empty for every source that declares none. */
    private val credentialBindings: () -> List<HeaderBinding> = { emptyList() },
    /** v1.5.2 (§10 item 1): the source's declared static replay
     * headers (harvested interceptor headers, exact hosts) —
     * attached per attempt host below, under the bindings so a
     * live session binding wins a same-name clash. */
    private val staticHeaders: () -> List<StaticHeaderBinding> = { emptyList() },
    /** v1.3.4 (T6): the source's declared backup hosts, in
     * order — the failover list for transport failures. */
    private val backupHosts: () -> List<String> = { emptyList() },
    /** v1.3.4 (T3): the shared Retry-After scheduler. */
    private val cooldowns: AvailabilityCooldowns = SharedAvailability.cooldowns
) : PageFetcher {

    private val byteLimiter: RateLimiter = byteRateLimiter
        ?: RateLimiter(minIntervalMs = BYTE_MIN_INTERVAL_MS)

    override suspend fun get(
        url: String,
        headers: Map<String, String>
    ): AppResult<HostResponse> = request("GET", url, null, null, headers)

    override suspend fun post(
        url: String,
        body: String,
        contentType: String,
        headers: Map<String, String>
    ): AppResult<HostResponse> = request("POST", url, body, contentType, headers)

    private suspend fun request(
        method: String,
        url: String,
        body: String?,
        contentType: String?,
        headers: Map<String, String>
    ): AppResult<HostResponse> =
        when (
            val raw = requestRaw(
                method, url, body, contentType, headers,
                ::readBody, PAGE_TOO_LARGE_MESSAGE,
                limiter = rateLimiter
            )
        ) {
            is AppResult.Err -> raw
            is AppResult.Ok -> AppResult.Ok(
                HostResponse(
                    status = raw.value.status,
                    body = raw.value.body,
                    headers = raw.value.headers,
                    finalUrl = raw.value.finalUrl
                )
            )
        }

    /**
     * v1.0.6.2: one GET for raw bytes (chapter images) through the
     * SAME guarded path as page fetches — the whitelist is checked
     * before the request and on every redirect hop, the saved
     * session is attached, the rate limit is honoured. Only the
     * body handling differs: bytes come back untouched instead of
     * being decoded as text (the text path would mangle binary).
     * Unlike page fetches, whose callers read the status
     * themselves, a non-2xx answer is an Err here: an image either
     * arrived or it didn't.
     */
    suspend fun getBytes(
        url: String,
        headers: Map<String, String> = emptyMap()
    ): AppResult<ByteArray> =
        when (
            val raw = requestRaw(
                "GET", url, null, null, headers,
                ::readByteBody, FILE_TOO_LARGE_MESSAGE,
                limiter = byteLimiter
            )
        ) {
            is AppResult.Err -> raw
            is AppResult.Ok ->
                if (raw.value.status in 200..299) {
                    AppResult.Ok(raw.value.body)
                } else {
                    AppResult.Err(
                        AppError.ExtensionFailed(
                            label, "the site answered HTTP ${raw.value.status}"
                        )
                    )
                }
        }

    /**
     * Streams a binary response directly to [target] with a higher
     * size cap than in-memory HTML/image fetches (e.g. downloadable
     * EPUB volume chapters such as Bunkobon). Reuses the exact same
     * domain whitelist, redirect checks, saved session, and rate limiter.
     */
    suspend fun downloadToFile(
        url: String,
        target: java.io.File,
        maxBytes: Long = MAX_EPUB_BYTES,
        headers: Map<String, String> = emptyMap()
    ): AppResult<java.io.File> {
        val temp = java.io.File(target.parentFile, "${target.name}.part")
        val raw = requestRaw(
            "GET", url, null, null, headers,
            { resp -> streamBodyToFile(resp, temp, maxBytes) },
            "the file was too large to load (over ${maxBytes / (1024 * 1024)} MB)",
            recordShape = false,
            limiter = byteLimiter
        )
        return when (raw) {
            is AppResult.Err -> {
                runCatching { temp.delete() }
                raw
            }
            is AppResult.Ok ->
                if (raw.value.status in 200..299 && temp.isFile && temp.length() > 0L) {
                    if (target.exists()) target.delete()
                    if (temp.renameTo(target)) {
                        AppResult.Ok(target)
                    } else {
                        runCatching {
                            temp.copyTo(target, overwrite = true)
                            temp.delete()
                        }
                        if (target.isFile && target.length() > 0L) AppResult.Ok(target)
                        else AppResult.Err(
                            AppError.ExtensionFailed(label, "couldn't save the downloaded file")
                        )
                    }
                } else {
                    runCatching { temp.delete() }
                    AppResult.Err(
                        AppError.ExtensionFailed(
                            label, "the site answered HTTP ${raw.value.status}"
                        )
                    )
                }
        }
    }

    private fun streamBodyToFile(
        response: HttpTransport.Response,
        target: java.io.File,
        maxBytes: Long
    ): Boolean? {
        val stream = response.body ?: return false
        target.parentFile?.mkdirs()
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        stream.use { input ->
            target.outputStream().buffered().use { out ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) return null
                    out.write(buffer, 0, read)
                }
            }
        }
        return total > 0L
    }

    /** One fetched response with its body already read by the
     * caller's reader ([readBody] for pages, [readByteBody] for
     * files) — the loop below is shared so the whitelist, session
     * and redirect handling exist in exactly one place. */
    private data class RawResponse<T>(
        val status: Int,
        val body: T,
        val headers: Map<String, String>,
        val finalUrl: String
    )

    private suspend fun <T> requestRaw(
        method: String,
        url: String,
        body: String?,
        contentType: String?,
        headers: Map<String, String>,
        readBody: (HttpTransport.Response) -> T?,
        tooLargeMessage: String,
        limiter: RateLimiter
    ): AppResult<RawResponse<T>> {
        // 1.9.16: the whole request road — session load,
        // redirect hops, body read/close — runs on IO,
        // never the caller's thread (Main included).
        // The search-scope stamp is captured BEFORE the
        // hop (its thread-local twin lives on the
        // caller's thread across the runBlocking bridge)
        // and re-installed as a context element so the
        // 15 s search call timeout still lands.
        val searchScoped = SearchCallScope.isActive()
        val context: kotlin.coroutines.CoroutineContext =
            kotlinx.coroutines.Dispatchers.IO +
                if (searchScoped) {
                    SearchCallScope
                } else {
                    kotlin.coroutines.EmptyCoroutineContext
                }
        return kotlinx.coroutines.withContext(context) {
            requestRawOnIo(
                method, url, body, contentType, headers,
                readBody, tooLargeMessage, limiter
            )
        }
    }

    private suspend fun <T> requestRawOnIo(
        method: String,
        url: String,
        body: String?,
        contentType: String?,
        headers: Map<String, String>,
        readBody: (HttpTransport.Response) -> T?,
        tooLargeMessage: String,
        limiter: RateLimiter
    ): AppResult<RawResponse<T>> {
        // v1.3.4 (T3): the site's own Retry-After park is
        // honoured BEFORE the network is touched — every leg
        // fails fast with the same honest availability error
        // instead of each caller hammering on its own clock.
        val parkedMs = cooldowns.remainingMs(sessionKey)
        if (parkedMs > 0) {
            val origin = cooldowns.originStatus(sessionKey)
            return AppResult.Err(
                AppError.RateLimited(
                    label,
                    retryAfterSeconds = (parkedMs / 1000).coerceAtLeast(1),
                    detail = "the site is ${FetchClassification.AVAILABILITY_MARKER} " +
                        "and asked for a pause" +
                        (origin?.let { " (HTTP $it)" } ?: "")
                )
            )
        }
        // v1.3.4 (T6): the attempt hosts — the request's own
        // host first, then the source's declared backups in
        // order (whitelist-filtered: an undeclared mirror is
        // never touched).
        val originalHost = CookieParsing.hostOf(url)
        val attemptHosts = buildList {
            originalHost?.let { add(it) }
            for (raw in backupHosts()) {
                val host = CookieParsing.hostOf(raw) ?: raw.normaliseHost()
                if (host.isNotBlank() && host !in this &&
                    whitelist().allows(host)
                ) {
                    add(host)
                }
            }
        }
        var lastResult: AppResult<RawResponse<T>>? = null
        for ((attemptIndex, attemptHost) in attemptHosts.withIndex()) {
            val attemptUrl = if (attemptIndex == 0) url
                else swapHost(url, attemptHost) ?: continue
            // A caller-supplied credential header (the read
            // token's Bearer) belongs to the ORIGINAL host's
            // contract: on a mirror attempt it is dropped
            // unless the mirror is itself a declared host for
            // that header (a binding then supplies its own).
            val attemptHeaders = if (attemptIndex == 0) headers
                else stripUndeclaredAuthHeaders(headers, attemptHost)
            val result = requestOnHost(
                method, attemptUrl, body, contentType, attemptHeaders,
                readBody, tooLargeMessage, limiter,
                recordShape = limiter === rateLimiter
            )
            lastResult = result
            val moreHosts = attemptIndex < attemptHosts.lastIndex
            if (!moreHosts || !shouldFailOver(result)) return finishResult(result)
        }
        return finishResult(
            lastResult ?: AppResult.Err(
                AppError.ExtensionFailed(label, "the request couldn't be made")
            )
        )
    }

    /** v1.3.4 (T3/T6): the terminal bookkeeping for a request —
     * a 429 (or a Retry-After-carrying 503) parks the source
     * on the shared scheduler; a DNS death is translated to
     * its plain-words state — raw transport identity never
     * reaches the UI. */
    private fun <T> finishResult(
        result: AppResult<RawResponse<T>>
    ): AppResult<RawResponse<T>> {
        when (result) {
            is AppResult.Ok -> {
                val status = result.value.status
                val retryAfter = retryAfterOf(result.value.headers)
                if (status == 429) {
                    cooldowns.record(
                        sessionKey,
                        retryAfter ?: DEFAULT_429_COOLDOWN_SECONDS,
                        status = 429
                    )
                } else if (status == 503 && retryAfter != null) {
                    cooldowns.record(sessionKey, retryAfter, status = 503)
                }
            }
            is AppResult.Err -> {
                val error = result.error
                if (error is AppError.NoNetwork) {
                    PageShapeLog.record(
                        PageShape(
                            sessionKey = sessionKey,
                            host = "",
                            errorMarker = FetchClassification.DNS_MARKER,
                            atMs = System.currentTimeMillis()
                        )
                    )
                    return AppResult.Err(
                        AppError.ExtensionFailed(
                            label,
                            "${FetchClassification.DNS_MARKER} — the name " +
                                "didn't resolve; check the address, or " +
                                "your connection if other sites fail too"
                        )
                    )
                }
            }
        }
        return result
    }

    /** v1.3.4 (T6): failover is for TRANSPORT silence only —
     * a host that ANSWERED (wall, lock, auth state, 404, a
     * 5xx WITH a usable body) owns its answer. */
    private fun <T> shouldFailOver(result: AppResult<RawResponse<T>>): Boolean =
        when (result) {
            is AppResult.Err -> isTransportFailure(result.error)
            is AppResult.Ok -> result.value.status in 500..599 &&
                !hasUsableBody(result.value.body)
        }

    private fun isTransportFailure(error: AppError): Boolean = when (error) {
        is AppError.NoNetwork -> true
        // 1.9.14: timeout/TLS/connect are all retryable
        // provider-down and may fail over to a mirror.
        is AppError.ProviderDown -> error.retryable
        is AppError.Unknown -> error.detail?.let {
            "ConnectException" in it || "SSLException" in it ||
                "SocketException" in it
        } == true
        else -> false
    }

    private fun hasUsableBody(body: Any?): Boolean = when (body) {
        is String -> body.isNotBlank()
        is ByteArray -> body.isNotEmpty()
        else -> body != null
    }

    /** The same URL on another host (scheme, path, query kept). */
    private fun swapHost(url: String, newHost: String): String? =
        runCatching {
            val uri = URI(url)
            URI(
                uri.scheme, uri.userInfo, newHost, -1,
                uri.rawPath, uri.rawQuery, uri.rawFragment
            ).toString()
        }.getOrNull()

    /** Drop caller credential headers a mirror attempt must
     * not carry: any Authorization the source's bindings do
     * not declare for [attemptHost]. */
    private fun stripUndeclaredAuthHeaders(
        headers: Map<String, String>,
        attemptHost: String
    ): Map<String, String> {
        val declared = credentialBindings().any { binding ->
            binding.headerName.equals("Authorization", ignoreCase = true) &&
                binding.appliesTo(attemptHost)
        }
        if (declared) return headers
        return headers.filterKeys {
            !it.equals("Authorization", ignoreCase = true)
        }
    }

    private fun retryAfterOf(headers: Map<String, String>): Long? =
        headers.entries.firstOrNull {
            it.key.equals("Retry-After", ignoreCase = true)
        }?.value?.trim()?.toLongOrNull()

    /** One host attempt: the redirect loop the client has
     * always run, unchanged inside. */
    private suspend fun <T> requestOnHost(
        method: String,
        url: String,
        body: String?,
        contentType: String?,
        headers: Map<String, String>,
        readBody: (HttpTransport.Response) -> T?,
        tooLargeMessage: String,
        limiter: RateLimiter,
        recordShape: Boolean
    ): AppResult<RawResponse<T>> {
        var currentUrl = url
        var currentMethod = method
        var currentBody = body
        var hops = 0
        var forgetRetried = false
        var cookiesRode = false
        var sessionSavedAtMs = 0L
        while (true) {
            val host = CookieParsing.hostOf(currentUrl)
                ?: return AppResult.Err(
                    AppError.ExtensionFailed(label, "‘$currentUrl’ isn't a valid web address")
                )
            // The whitelist gate — before anything leaves the device.
            if (!whitelist().allows(host)) {
                return AppResult.Err(
                    AppError.ExtensionFailed(
                        label,
                        "blocked: this source isn't allowed to open $host. " +
                            "You can allow it from the source's page if you trust it."
                    )
                )
            }
            limiter.awaitTurn()
            val session = sessionStore.load(sessionKey)
            val requestHeaders = LinkedHashMap(headers)
            session?.cookieHeaderFor(host)?.let { cookie ->
                if (requestHeaders.keys.none { it.equals("Cookie", ignoreCase = true) }) {
                    requestHeaders["Cookie"] = cookie
                }
            }
            // 1.9.9: when session cookies ride this request,
            // the UA they were minted under wins over any
            // caller/config UA — a clearance cookie presented
            // under a different UA is a different visitor to
            // the wall, which is how a saved sign-in could
            // still fail on the plain road.
            val sessionCookiesRide = session?.cookieHeaderFor(host) != null
            cookiesRode = sessionCookiesRide
            sessionSavedAtMs = session?.savedAtMs ?: 0L
            // 1.9.14: the session UA rides ONLY when its
            // cookies ride — otherwise it is just a stale
            // fingerprint presented to a stranger site.
            session?.userAgent?.takeIf { it.isNotBlank() }?.let { ua ->
                if (sessionCookiesRide) {
                    requestHeaders.keys.removeAll {
                        it.equals("User-Agent", ignoreCase = true)
                    }
                    requestHeaders["User-Agent"] = ua
                }
            }
            // v1.5.0 (steer A4): no session UA → the pinned
            // device WebView UA, so the plain-HTTP road and
            // the hidden browser present ONE fingerprint
            // (OkHttp's own default agent never leaks).
            if (requestHeaders.keys.none {
                    it.equals("User-Agent", ignoreCase = true)
                }
            ) {
                PinnedUserAgent.current()?.let { ua ->
                    requestHeaders["User-Agent"] = ua
                }
            }
            // v1.3.4 (T1): the declared header bindings for
            // THIS host — a session cookie replayed as a
            // header to exactly the hosts its contract names
            // (BOTI's userToken → api.mystorywave.com), never
            // anywhere else. The cookie is looked up by name
            // across the session's jars: the site may set it
            // on its web host while the API host must receive
            // it. The binding's value replaces any caller
            // header of the same name on its hosts.
            // v1.5.2 (§10 item 1): the declared static replay
            // headers for THIS host — the site's own interceptor
            // headers, harvested when the source was learned
            // (BOTI's lang / site-domain to its API host). Same
            // discipline as the bindings: exact hosts only, and
            // the declared value replaces any caller header of
            // the same name on those hosts. Applied BEFORE the
            // bindings so a live cookie binding wins a clash.
            // v1.5.3 (round-16 amendment B): a static binding's
            // pinned scheme is checked against THIS attempt's
            // URL — a header learned over https never rides an
            // http attempt (or redirect hop) to the same host.
            val requestScheme = runCatching {
                URI(currentUrl).scheme
            }.getOrNull()
            for (header in staticHeaders()) {
                if (!header.appliesTo(host, requestScheme)) continue
                if (header.value.isBlank()) continue
                requestHeaders.keys
                    .firstOrNull { it.equals(header.headerName, ignoreCase = true) }
                    ?.let { requestHeaders.remove(it) }
                requestHeaders[header.headerName] = header.value
            }
            for (binding in credentialBindings()) {
                if (!binding.appliesTo(host)) continue
                val value = binding.headerValue(
                    sessionStore.cookieValueByName(sessionKey, binding.cookieName)
                ) ?: continue
                requestHeaders.keys
                    .firstOrNull { it.equals(binding.headerName, ignoreCase = true) }
                    ?.let { requestHeaders.remove(it) }
                requestHeaders[binding.headerName] = value
            }
            if (contentType != null && currentMethod == "POST") {
                requestHeaders.putIfAbsent("Content-Type", contentType)
            }
            // v1.5.2 fix (FIX-3, §4): a request issued on behalf of
            // search carries the 15 s search-scoped call timeout so
            // it fits inside the 20 s per-source leg budget. The
            // failover attempts of one leg share the leg budget via
            // StreamingSearch's timeout, which cancels this call.
            val inSearchScope = SearchCallScope.isActive()
            val response = transport.execute(
                HttpTransport.Request(
                    callTimeoutSeconds = if (inSearchScope) {
                        app.xreader.data.net.OkHttpTransport.SEARCH_CALL_TIMEOUT_SECONDS
                    } else null,
                    url = currentUrl,
                    method = currentMethod,
                    body = currentBody,
                    headers = requestHeaders
                )
            )
            when (response) {
                is AppResult.Err -> return response
                is AppResult.Ok -> {
                    val resp = response.value
                    // Capture any cookies the site set. (The shared
                    // transport's header map keeps one value per name,
                    // so this catches the common single-cookie case;
                    // the login WebView capture is the complete path.)
                    // 1.9.14: preserve EVERY Set-Cookie —
                    // the collapsed header map kept one.
                    val rawSetCookies = resp.headerValues
                        .filter {
                            it.first.equals(
                                "set-cookie", ignoreCase = true
                            )
                        }
                        .map { it.second }
                        .ifEmpty {
                            resp.headers.entries
                                .filter {
                                    it.key.equals(
                                        "set-cookie",
                                        ignoreCase = true
                                    )
                                }
                                .map { it.value }
                        }
                    if (rawSetCookies.isNotEmpty()) {
                        // Plain capture keeps the minting UA.
                        sessionStore.mergeSetCookies(
                            sessionKey, host, rawSetCookies,
                            mintingUserAgent = requestHeaders
                                .entries.firstOrNull {
                                    it.key.equals(
                                        "User-Agent",
                                        ignoreCase = true
                                    )
                                }?.value
                        )
                    }
                    val location = resp.headers.entries
                        .firstOrNull { it.key.equals("location", ignoreCase = true) }
                        ?.value
                    if (resp.code in REDIRECT_CODES && location != null) {
                        if (hops >= MAX_REDIRECTS) {
                            return AppResult.Err(
                                AppError.ExtensionFailed(
                                    label, "the site kept redirecting — giving up"
                                )
                            )
                        }
                        hops++
                        val next = runCatching {
                            URI(currentUrl).resolve(location).toString()
                        }.getOrNull() ?: return AppResult.Err(
                            AppError.ExtensionFailed(label, "the site sent a broken redirect")
                        )
                        // 1.9.16: close the redirect body
                        // (on IO, this road's thread) instead
                        // of leaking the connection.
                        runCatching { resp.body?.close() }
                        // Loop back: the whitelist check runs again for
                        // the new host before any request is made.
                        currentUrl = next
                        if (resp.code == 303) {
                            currentMethod = "GET"
                            currentBody = null
                        }
                        continue
                    }
                    val contentType = resp.headers.entries
                        .firstOrNull { it.key.equals("content-type", ignoreCase = true) }
                        ?.value?.lowercase().orEmpty()
                    if (recordShape && "application/epub+zip" in contentType) {
                        runCatching { resp.body?.close() }
                        return AppResult.Err(
                            AppError.ExtensionFailed(
                                label,
                                "this source serves downloadable EPUB files, not web chapters"
                            )
                        )
                    }
                    // v1.3.1 (item 44): body reads run on IO,
                    // never on the caller's thread — on a
                    // trickling connection this loop is where a
                    // main-thread caller used to park.
                    // v1.5.3 (finding #6): the read is also
                    // cancellable — see readBodyCancellable.
                    val parsed = readBodyCancellable(resp, readBody)
                        ?: return AppResult.Err(
                            AppError.ExtensionFailed(label, tooLargeMessage)
                        )
                    // v1.3.4 (T4): record the page's SHAPE for
                    // the source's diagnostics — status, title,
                    // wall markers, the host that answered
                    // (a mirror shows itself here). Page
                    // fetches only; bodies are never stored.
                    if (recordShape && parsed is String) {
                        PageShapeLog.record(
                            PageShape(
                                sessionKey = sessionKey,
                                status = resp.code,
                                title = PageShapeLog.titleOf(parsed),
                                markers = PageShapeLog.markersIn(parsed),
                                host = CookieParsing.hostOf(currentUrl) ?: host,
                                atMs = System.currentTimeMillis(),
                                bodyBytes = parsed.length,
                                anchorCount =
                                    PageShapeLog.anchorCountIn(parsed),
                                structuralChallenge =
                                    SiteCheck.isChallengePage(parsed)
                            )
                        )
                    }
                    // 1.9.14 forget-retry once, plain road
                    // only: cookies rode, answer is
                    // 401/403 or a structural wall, solve
                    // is >120 s old, at most 1 per 10 min.
                    val structural = parsed is String &&
                        SiteCheck.isChallengePage(parsed)
                    if (!forgetRetried && shouldForgetRetry(
                            cookiesRode = cookiesRode,
                            status = resp.code,
                            structuralChallenge = structural,
                            savedAtMs = sessionSavedAtMs,
                            nowMs = System.currentTimeMillis(),
                            lastForgetRetryMs =
                                lastForgetRetryByKey[sessionKey]
                                    ?: 0L
                        )
                    ) {
                        forgetRetried = true
                        lastForgetRetryByKey[sessionKey] =
                            System.currentTimeMillis()
                        sessionStore.clear(sessionKey)
                        currentUrl = url
                        currentMethod = method
                        currentBody = body
                        hops = 0
                        continue
                    }
                    return AppResult.Ok(
                        RawResponse(
                            status = resp.code,
                            body = parsed,
                            headers = resp.headers,
                            finalUrl = currentUrl
                        )
                    )
                }
            }
        }
    }

    /**
     * v1.5.3 (finding #6, spec item 18): run one of the body
     * readers ([readBody] / [readByteBody]) with cancellation able
     * to bite DURING the blocking read. The transport hands out a
     * live stream and returns at headers, so the caller's budget
     * (the fetcher's 75 s) used to expire while this read sat in a
     * plain `input.read()` loop that coroutine cancellation cannot
     * interrupt — a drip-feeding body then ran to OkHttp's 300 s
     * call timeout with the screen spinning silently. Here the
     * read runs inside a [kotlinx.coroutines.suspendCancellableCoroutine]
     * whose cancellation handler closes the body stream: closing
     * the stream makes the parked read throw at once, so the
     * budget regains authority. The read itself is untouched —
     * same IO dispatcher, same 8 MB cap, same decoding.
     */
    private suspend fun <T> readBodyCancellable(
        response: HttpTransport.Response,
        reader: (HttpTransport.Response) -> T?
    ): T? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        kotlinx.coroutines.suspendCancellableCoroutine<T?> { cont ->
            cont.invokeOnCancellation {
                runCatching { response.body?.close() }
            }
            val outcome = runCatching { reader(response) }
            if (cont.isActive) {
                cont.resumeWith(outcome)
            }
        }
    }

    /** The byte twin of [readBody]: same size cap, no decoding. */
    private fun readByteBody(response: HttpTransport.Response): ByteArray? {
        val stream = response.body ?: return ByteArray(0)
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        stream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_BODY_BYTES) return null
                out.write(buffer, 0, read)
            }
        }
        return out.toByteArray()
    }

    private fun readBody(response: HttpTransport.Response): String? {
        val stream = response.body ?: return ""
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        stream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_BODY_BYTES) return null
                out.write(buffer, 0, read)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        /** v1.2.0 (B1): the byte limiter's spacing — enough to
         * stay polite per host, light enough that a 30-image
         * chapter's floor is ~2 s of spacing, not ~10 s. */
        const val BYTE_MIN_INTERVAL_MS = 60L

        const val MAX_BODY_BYTES = 8L * 1024 * 1024
        const val MAX_EPUB_BYTES = 64L * 1024 * 1024
        const val MAX_REDIRECTS = 5
        const val PAGE_TOO_LARGE_MESSAGE = "the page was too large to load (over 8 MB)"
        const val FILE_TOO_LARGE_MESSAGE = "the file was too large to load (over 8 MB)"

        /** v1.3.4 (T3): a 429 that names no Retry-After still
         * parks the source briefly — the site asked for a
         * pause in as many words. */
        const val DEFAULT_429_COOLDOWN_SECONDS = 30L
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

        private val lastForgetRetryByKey =
            java.util.concurrent.ConcurrentHashMap<String, Long>()

        /** 1.9.14 forget-retry bounds, pure. */
        fun shouldForgetRetry(
            cookiesRode: Boolean,
            status: Int,
            structuralChallenge: Boolean,
            savedAtMs: Long,
            nowMs: Long,
            lastForgetRetryMs: Long
        ): Boolean =
            cookiesRode &&
                (status == 401 || status == 403 ||
                    structuralChallenge) &&
                savedAtMs > 0 &&
                nowMs - savedAtMs > 120_000L &&
                nowMs - lastForgetRetryMs >= 600_000L

        /** Session key for an installed extension row. */
        fun sessionKeyFor(extensionRowId: Long): String = "ext-$extensionRowId"

        /** Provisional session key while probing an add-from-link site. */
        fun linkProbeSessionKey(host: String): String = "linkadd_${host.normaliseHost()}"
    }
}
