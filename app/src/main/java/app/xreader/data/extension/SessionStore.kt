package app.xreader.data.extension

import app.xreader.core.security.KeyVault
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.net.URI

/**
 * A source's saved login session (§9.3): cookies + the user-agent the
 * user was browsing with, stored ONLY in the KeyVault (encrypted at
 * rest), keyed per source. Cookie values are never surfaced in UI or
 * logs — they are attached to that source's requests and nothing else
 * can read them.
 */
@Serializable
data class SessionData(
    /** host (or parent domain) → cookie name → value. */
    val cookies: Map<String, Map<String, String>> = emptyMap(),
    val userAgent: String? = null,
    /** 1.9.14: host → cookie name → expiry epoch ms.
     * Absent = no known expiry (legacy records decode
     * unchanged — backward compatible). Expired cookies
     * are neither sent nor counted as a session. */
    val cookieExpiresAtMs: Map<String, Map<String, Long>> =
        emptyMap(),
    /** 1.9.14: when this session was last saved/solved —
     * the forget-retry bound reads it. 0 = legacy. */
    val savedAtMs: Long = 0L
) {
    fun isExpired(host: String, name: String, nowMs: Long): Boolean {
        val exp = cookieExpiresAtMs[host.normaliseHost()]
            ?.get(name) ?: return false
        return exp <= nowMs
    }

    /** The Cookie header for [host]: exact-host jars first, then any
     * parent-domain jars (a cookie saved for example.com applies to
     * www.example.com, like a browser). Code 134 (item 3) adds one
     * rider: for a bare-domain request the www jar merges FIRST
     * (lowest precedence), so a session earned on the www host —
     * the host pages are actually fetched from — also answers a
     * request to the bare domain, whose covers may live there. */
    fun cookieHeaderFor(
        host: String,
        nowMs: Long = System.currentTimeMillis()
    ): String? {
        val h = host.normaliseHost()
        val pairs = LinkedHashMap<String, String>()
        // Code 134 (item 3): the www jar merges first for a
        // bare-domain request (exactly one dot), so exact-host
        // and parent values still win every collision — the
        // precedence the chain below already keeps. Hosts of
        // any other shape (subdomains, deep hosts) are
        // untouched: siblings still never share.
        if (h.count { it == '.' } == 1) {
            cookies["www.$h"]?.let { jar ->
                jar.filterKeys {
                    !isExpired("www.$h", it, nowMs)
                }.let { pairs.putAll(it) }
            }
        }
        // Parent domains first so exact-host values win on collision.
        val chain = generateSequence(h) { current ->
            val dot = current.indexOf('.')
            if (dot < 0 || current.count { it == '.' } <= 1) null
            else current.substring(dot + 1)
        }.toList().asReversed()
        for (domain in chain) {
            cookies[domain]?.let { jar ->
                jar.filterKeys {
                    !isExpired(domain, it, nowMs)
                }.let { pairs.putAll(it) }
            }
        }
        if (pairs.isEmpty()) return null
        return pairs.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /** 1.9.9: a session is real only when it holds at least
     * one cookie. A record carrying only a user-agent (a
     * zero-cookie save) is NOT a sign-in and must never read
     * as one — that fake "signed in" state suppressed the
     * unlock offer after a check that earned nothing. */
    val hasRealCookies: Boolean
        get() {
            val now = System.currentTimeMillis()
            return cookies.any { (host, jar) ->
                jar.keys.any { !isExpired(host, it, now) }
            }
        }

    fun withCookies(
        host: String,
        newCookies: Map<String, String>,
        expiresAtMs: Map<String, Long> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): SessionData {
        if (newCookies.isEmpty() && expiresAtMs.isEmpty()) {
            return this
        }
        val h = host.normaliseHost()
        val merged = cookies.toMutableMap()
        val jar = (merged[h] ?: emptyMap()).toMutableMap()
        val meta = cookieExpiresAtMs.toMutableMap()
        val jarMeta = (meta[h] ?: emptyMap()).toMutableMap()
        for ((name, value) in newCookies) {
            val exp = expiresAtMs[name]
                ?: if (name == "cf_clearance") {
                    // 1.9.14: attribute-less clearance gets
                    // a 12 h TTL instead of living forever.
                    nowMs + CF_CLEARANCE_TTL_MS
                } else null
            if (exp != null && exp <= nowMs) {
                // Expired Set-Cookie deletes, never stores.
                jar.remove(name); jarMeta.remove(name)
            } else {
                jar[name] = value
                if (exp != null) jarMeta[name] = exp
                else jarMeta.remove(name)
            }
        }
        // Deletions named only in expiry metadata.
        for ((name, exp) in expiresAtMs) {
            if (name !in newCookies && exp <= nowMs) {
                jar.remove(name); jarMeta.remove(name)
            }
        }
        if (jar.isEmpty()) merged.remove(h) else merged[h] = jar
        if (jarMeta.isEmpty()) meta.remove(h) else meta[h] = jarMeta
        return copy(
            cookies = merged, cookieExpiresAtMs = meta,
            savedAtMs = nowMs
        )
    }

    companion object {
        const val CF_CLEARANCE_TTL_MS: Long =
            12L * 60 * 60 * 1000
    }
}

class SessionStore(private val vault: KeyVault) {

    private val json = Json { ignoreUnknownKeys = true }
    private val cache = java.util.concurrent.ConcurrentHashMap<String, CacheEntry>()

    private class CacheEntry(val data: SessionData?)

    suspend fun load(sessionKey: String): SessionData? {
        cache[sessionKey]?.let { return it.data }
        val raw = vault.get(KeyVault.sessionCookies(sessionKey))
        val decoded = raw?.let {
            runCatching {
                json.decodeFromString(SessionData.serializer(), it)
            }.getOrNull()
        }
        cache[sessionKey] = CacheEntry(decoded)
        return decoded
    }

    suspend fun save(sessionKey: String, data: SessionData) {
        vault.put(
            KeyVault.sessionCookies(sessionKey),
            json.encodeToString(SessionData.serializer(), data)
        )
        cache[sessionKey] = CacheEntry(data)
    }

    /** 1.9.9: true only for a session holding real cookies
     * (see [SessionData.hasRealCookies]). */
    suspend fun has(sessionKey: String): Boolean =
        load(sessionKey)?.hasRealCookies == true

    suspend fun clear(sessionKey: String) {
        vault.remove(KeyVault.sessionCookies(sessionKey))
        cache[sessionKey] = CacheEntry(null)
    }

    /** Move a provisional session (link-add probing) to its real key. */
    suspend fun copyTo(fromKey: String, toKey: String) {
        val raw = vault.get(KeyVault.sessionCookies(fromKey)) ?: return
        vault.put(KeyVault.sessionCookies(toKey), raw)
        vault.remove(KeyVault.sessionCookies(fromKey))
        cache[fromKey] = CacheEntry(null)
        cache.remove(toKey)
    }

    /** Merge freshly captured cookies (from a Set-Cookie capture or
     * the login WebView) into the saved session. */
    suspend fun mergeCookies(
        sessionKey: String,
        host: String,
        cookies: Map<String, String>,
        userAgent: String? = null
    ) {
        // 1.9.14: zero cookies never overwrites the UA and
        // never creates/updates a record.
        if (cookies.isEmpty()) return
        val current = load(sessionKey)
        save(
            sessionKey,
            (current ?: SessionData()).withCookies(host, cookies)
                .let {
                    if (userAgent != null) {
                        it.copy(userAgent = userAgent)
                    } else it
                }
        )
    }

    /** 1.9.14: atomic multi-host merge — one load, one
     * save. The old per-host loop could leave a half-merged
     * session if the process died between hosts. */
    suspend fun mergeCookiesByHost(
        sessionKey: String,
        cookiesByHost: Map<String, Map<String, String>>,
        userAgent: String? = null
    ) {
        val nonEmpty = cookiesByHost.filterValues {
            it.isNotEmpty()
        }
        if (nonEmpty.isEmpty()) return
        var data = load(sessionKey) ?: SessionData()
        for ((host, cookies) in nonEmpty) {
            data = data.withCookies(host, cookies)
        }
        if (userAgent != null) {
            data = data.copy(userAgent = userAgent)
        }
        save(sessionKey, data)
    }

    /** 1.9.14: merge raw Set-Cookie headers with their
     * Max-Age/Expires/Domain honoured. [mintingUserAgent]
     * is the UA the plain request rode under — captured
     * cookies are bound to it. */
    suspend fun mergeSetCookies(
        sessionKey: String,
        host: String,
        rawHeaders: List<String>,
        mintingUserAgent: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (rawHeaders.isEmpty()) return
        var data = load(sessionKey) ?: SessionData()
        var changed = false
        for (raw in rawHeaders) {
            val parsed = CookieParsing.parseSetCookieFull(
                raw, host, nowMs
            ) ?: continue
            data = data.withCookies(
                parsed.domain,
                mapOf(parsed.name to parsed.value),
                parsed.expiresAtMs?.let {
                    mapOf(parsed.name to it)
                } ?: emptyMap(),
                nowMs
            )
            changed = true
        }
        if (!changed) return
        if (mintingUserAgent != null &&
            data.hasRealCookies
        ) {
            data = data.copy(userAgent = mintingUserAgent)
        }
        save(sessionKey, data)
    }

    // ── v1.3.4 (session v2, T1): operation-token persistence ──
    //
    // Read tokens ride the SAME encrypted vault as the
    // sessions (KeyVault = AES-256/GCM, Keystore-wrapped) in a
    // versioned record, so a still-valid token survives an app
    // restart instead of re-minting on every cold open. A
    // record that fails to decode (an older shape, corruption)
    // reads as ABSENT — the source simply re-mints; the read
    // path never crashes on stored credential data. Sign-out
    // clears a source's records together with its cookies
    // (the coordinator's store is this class, see
    // ReadTokenCoordinator).
    //
    // v1.3.5 (P0, slice D1): records are PER CHAPTER SCOPE —
    // whether FenrirRealm binds a read token to the chapter it
    // was minted for is unproven either way, so the safe shape
    // is one record per (source, chapterScopeKey): the scope
    // rides in the STORE KEY (a SHA-256 of the scope string,
    // so arbitrary chapter URLs stay bounded and unambiguous),
    // and a per-source index record lists the scope hashes so
    // sign-out can remove EVERY scope's record even after a
    // restart, when no coordinator remembers the scopes. The
    // unscoped methods below remain as the LEGACY scope (the
    // physical key the v1.3.4 records used) for compatibility;
    // the legacy clear removes every scope, so an old caller
    // can never leave a scoped token behind on sign-out.

    private val readTokenMutex = kotlinx.coroutines.sync.Mutex()

    private val scopeIndexSerializer =
        kotlinx.serialization.builtins.ListSerializer(String.serializer())

    /** The vault key of [tokenKey]'s scope-index record. */
    private fun readTokenIndexKey(tokenKey: String): String =
        KeyVault.readTokenKey("$tokenKey|index")

    /** The vault key of the record for ([tokenKey], [scopeKey]). */
    private fun scopedReadTokenKey(tokenKey: String, scopeKey: String): String {
        if (scopeKey.isEmpty()) return KeyVault.readTokenKey(tokenKey)
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(scopeKey.toByteArray(Charsets.UTF_8))
        val hash = digest.joinToString("") { "%02x".format(it) }
        return KeyVault.readTokenKey("$tokenKey|scope:$hash")
    }

    /** The scope hashes the index holds for [tokenKey]
     * (corrupt index = no scopes known, never a crash). */
    private suspend fun readTokenScopeHashes(tokenKey: String): List<String> {
        val raw = vault.get(readTokenIndexKey(tokenKey)) ?: return emptyList()
        return runCatching {
            json.decodeFromString(scopeIndexSerializer, raw)
        }.getOrDefault(emptyList())
    }

    private suspend fun writeReadTokenScopeHashes(
        tokenKey: String,
        hashes: List<String>
    ) {
        if (hashes.isEmpty()) {
            vault.remove(readTokenIndexKey(tokenKey))
        } else {
            vault.put(
                readTokenIndexKey(tokenKey),
                json.encodeToString(scopeIndexSerializer, hashes)
            )
        }
    }

    private fun scopeHashOf(scopedKey: String, tokenKey: String): String? {
        val prefix = KeyVault.readTokenKey("$tokenKey|scope:")
        return scopedKey.removePrefix(prefix).takeIf { it != scopedKey }
    }

    /** The stored read token for ([tokenKey], [scopeKey]), or null. */
    suspend fun loadReadToken(tokenKey: String, scopeKey: String): StoredReadToken? {
        val raw = vault.get(scopedReadTokenKey(tokenKey, scopeKey)) ?: return null
        return runCatching {
            json.decodeFromString(StoredReadToken.serializer(), raw)
        }.getOrNull()?.takeIf { it.version == StoredReadToken.CURRENT_VERSION }
    }

    suspend fun saveReadToken(tokenKey: String, scopeKey: String, token: StoredReadToken) {
        readTokenMutex.withLock {
            val scopedKey = scopedReadTokenKey(tokenKey, scopeKey)
            vault.put(
                scopedKey,
                json.encodeToString(StoredReadToken.serializer(), token)
            )
            if (scopeKey.isNotEmpty()) {
                val hash = scopeHashOf(scopedKey, tokenKey) ?: return@withLock
                val hashes = readTokenScopeHashes(tokenKey)
                if (hash !in hashes) {
                    writeReadTokenScopeHashes(tokenKey, hashes + hash)
                }
            }
        }
    }

    /** Remove ONLY ([tokenKey], [scopeKey])'s record. */
    suspend fun clearReadToken(tokenKey: String, scopeKey: String) {
        readTokenMutex.withLock {
            val scopedKey = scopedReadTokenKey(tokenKey, scopeKey)
            vault.remove(scopedKey)
            if (scopeKey.isNotEmpty()) {
                val hash = scopeHashOf(scopedKey, tokenKey) ?: return@withLock
                writeReadTokenScopeHashes(
                    tokenKey,
                    readTokenScopeHashes(tokenKey) - hash
                )
            }
        }
    }

    /** Remove EVERY read-token record for [tokenKey]: all
     * chapter scopes in the index, the index itself, and the
     * legacy unscoped record. This is the sign-out operation. */
    suspend fun clearReadTokens(tokenKey: String) {
        readTokenMutex.withLock {
            for (hash in readTokenScopeHashes(tokenKey)) {
                vault.remove(KeyVault.readTokenKey("$tokenKey|scope:$hash"))
            }
            vault.remove(readTokenIndexKey(tokenKey))
            vault.remove(KeyVault.readTokenKey(tokenKey))
        }
    }

    /** The stored read token for [tokenKey]'s LEGACY (unscoped)
     * record, or null. New code uses the scoped overload. */
    suspend fun loadReadToken(tokenKey: String): StoredReadToken? =
        loadReadToken(tokenKey, "")

    suspend fun saveReadToken(tokenKey: String, token: StoredReadToken) =
        saveReadToken(tokenKey, "", token)

    /** Legacy clear = the sign-out operation: removes every
     * scope's record too (see [clearReadTokens]). */
    suspend fun clearReadToken(tokenKey: String) = clearReadTokens(tokenKey)

    /** v1.3.4 (T1): the value of a session cookie by NAME,
     * searched across every host jar of the session — the
     * declared header binding's capture half (a site may set
     * its token cookie on the web host while the binding
     * replays it to the API host). Null when absent. */
    suspend fun cookieValueByName(sessionKey: String, cookieName: String): String? {
        val data = load(sessionKey) ?: return null
        for ((_, jar) in data.cookies) {
            jar[cookieName]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }
}

/**
 * v1.3.4 (T1): one stored operation token (FenrirRealm's
 * read token). [generation] increments on every mint /
 * re-issue: a failure may invalidate ONLY its own
 * generation, so a stale answer can never revoke a newer
 * token (the generation rule from the Prompt N reviews).
 * [version] versions the RECORD format, not the token.
 */
@kotlinx.serialization.Serializable
data class StoredReadToken(
    val value: String,
    val expiresAtMs: Long,
    val generation: Long,
    val version: Int = CURRENT_VERSION
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

/** Cookie-string helpers — pure, so the login capture is testable
 * without a WebView. */
object CookieParsing {

    /** Parse a `Set-Cookie` response header into name→value for [host]
     * (attributes ignored; the session is scoped by the host that set
     * it, which is the response's own host). */
    fun parseSetCookie(header: String): Pair<String, String>? {
        val first = header.substringBefore(';').trim()
        val eq = first.indexOf('=')
        if (eq <= 0) return null
        val name = first.substring(0, eq).trim()
        val value = first.substring(eq + 1).trim()
        if (name.isEmpty()) return null
        return name to value
    }

    /** Parse a WebView `document.cookie`-style string ("a=1; b=2"). */
    fun parseCookieHeader(header: String?): Map<String, String> {
        if (header.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (part in header.split(';')) {
            val pair = parseSetCookie(part) ?: continue
            out[pair.first] = pair.second
        }
        return out
    }

    data class ParsedSetCookie(
        val name: String,
        val value: String,
        val domain: String,
        val expiresAtMs: Long?
    )

    /** 1.9.14: full Set-Cookie parse — Max-Age beats
     * Expires, Domain must be a suffix of the setting
     * host, __Host- cookies are host-only (no Domain),
     * attribute-less cf_clearance gets the 12 h TTL. */
    fun parseSetCookieFull(
        header: String,
        settingHost: String,
        nowMs: Long = System.currentTimeMillis()
    ): ParsedSetCookie? {
        val pair = parseSetCookie(header) ?: return null
        val host = settingHost.normaliseHost()
        var domain = host
        var maxAgeSec: Long? = null
        var expiresMs: Long? = null
        var sawExpiryAttr = false
        for (part in header.split(';').drop(1)) {
            val attr = part.trim()
            val eq = attr.indexOf('=')
            val name = (if (eq >= 0) attr.substring(0, eq)
                else attr).trim().lowercase()
            val value = if (eq >= 0) {
                attr.substring(eq + 1).trim()
            } else ""
            when (name) {
                "max-age" -> {
                    sawExpiryAttr = true
                    maxAgeSec = value.toLongOrNull()
                }
                "expires" -> {
                    sawExpiryAttr = true
                    expiresMs = runCatching {
                        java.time.ZonedDateTime.parse(
                            value,
                            java.time.format.DateTimeFormatter
                                .RFC_1123_DATE_TIME
                        ).toInstant().toEpochMilli()
                    }.getOrNull()
                }
                "domain" -> {
                    val d = value.trimStart('.')
                        .lowercase().normaliseHost()
                    // __Host- must not carry Domain; a
                    // foreign Domain is ignored (host-only).
                    if (!pair.first.startsWith("__Host-") &&
                        d.isNotBlank() &&
                        (host == d || host.endsWith(".$d"))
                    ) {
                        domain = d
                    }
                }
            }
        }
        val expiry = when {
            maxAgeSec != null -> nowMs + maxAgeSec * 1000
            expiresMs != null -> expiresMs
            !sawExpiryAttr && pair.first == "cf_clearance" ->
                nowMs + SessionData.CF_CLEARANCE_TTL_MS
            else -> null
        }
        return ParsedSetCookie(pair.first, pair.second, domain, expiry)
    }

    fun hostOf(url: String): String? =
        runCatching { URI(url).host }.getOrNull()?.normaliseHost()
}
