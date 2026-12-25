package app.xreader.di

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import app.xreader.XreaderApp
import app.xreader.core.security.KeyVault
import app.xreader.data.extension.CookieParsing
import app.xreader.data.extension.SessionStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * v1.3.2 (scope A3): the image loader's HTTP client — cover
 * requests ride the SAME session as everything else.
 *
 * v1.3.1 loaded covers through Coil's stock client: no
 * session cookies, a stock user agent. On a site behind a
 * check (the NovelFire family), the catalogue's book data
 * came through the cleared browser-view session while every
 * cover request arrived as a stranger and was refused — the
 * rows rendered as bare titles with monogram placeholders.
 *
 * v1.3.5 (P0, session lifecycle): the cookies now resolve
 * from the [SessionStore] — the app's own session authority —
 * and NEVER from the global WebView cookie jar. The jar is
 * shared scratch space: it can hold cookies a session left
 * behind after the user signed out of that source, and an
 * image request must not present a credential the app itself
 * considers forgotten. The store holds exactly the sessions
 * the user still has, keyed per source; a request takes the
 * cookies any saved session holds for its host (parent-domain
 * jars included, the store's own rule). The user agent is
 * still the system WebView's own, so a clearance cookie
 * earned in the browser view is presented the way it was
 * earned. No whitelist change: covers already only load
 * from URLs sources produced; this changes WHO the request
 * claims to be, not WHERE it may go.
 */
object ImageSessionClient {

    @Volatile
    private var userAgent: String? = null

    /** v1.7 Patch 1 (item 5): [dns] is the resolver cover
     * lookups resolve through — the system resolver by
     * default, the app's switchable DoH resolver when the
     * app builds the loader. */
    fun create(
        context: Context,
        dns: okhttp3.Dns = okhttp3.Dns.SYSTEM
    ): Call.Factory {
        val appContext = context.applicationContext
        val dispatcher = okhttp3.Dispatcher().apply {
            maxRequestsPerHost = 10
            maxRequests = 48
        }
        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .dns(dns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            // v1.5.0 (steer B3): burst-shaping for
            // hostile-flagged hosts (see HostPoliteness).
            .addInterceptor(
                app.xreader.data.extension.HostPolitenessInterceptor()
            )
            .addInterceptor(Interceptor { chain ->
                val request = chain.request()
                val builder = request.newBuilder()
                // 1.9.12 (universal Unlock): cookies ride
                // with the UA they were minted under — a
                // clearance presented under another UA is a
                // different visitor and walled covers stay
                // blank. No session: pinned WebView UA.
                val identity = if (
                    request.header("Cookie") == null
                ) {
                    sessionIdentity(appContext, request.url.host)
                } else null
                identity?.first?.let { builder.header("Cookie", it) }
                if (request.header("User-Agent") == null) {
                    (identity?.second?.takeIf { it.isNotBlank() }
                        ?: webViewUserAgent(appContext))?.let {
                        builder.header("User-Agent", it)
                    }
                }
                chain.proceed(builder.build())
            })
            .build()
    }

    /** The Cookie header the saved sessions hold for [host],
     * or null — resolved per request from the store, so a
     * sign-out takes effect for images immediately. Any
     * failure (container not built yet, store unreadable)
     * reads as "no cookies": the request goes out anonymous
     * rather than failing. */
    private fun sessionIdentity(
        appContext: Context,
        host: String
    ): Pair<String, String?>? {
        val (store, vault) = sessionAuthority(appContext) ?: return null
        return runCatching {
            runBlocking { identityFromSessions(store, vault, host) }
        }.getOrNull()
    }

    /** Cookie header + minting UA from saved sessions. */
    internal suspend fun identityFromSessions(
        store: SessionStore,
        vault: KeyVault,
        host: String
    ): Pair<String, String?>? {
        val prefix = KeyVault.sessionCookies("")
        val sessionKeys = vault.presentKeys.value
            .filter { it.startsWith(prefix) }
            .map { it.removePrefix(prefix) }
            .sorted()
        if (sessionKeys.isEmpty()) return null
        val merged = LinkedHashMap<String, String>()
        var ua: String? = null
        for (key in sessionKeys) {
            val data = store.load(key) ?: continue
            val header = data.cookieHeaderFor(host) ?: continue
            CookieParsing.parseCookieHeader(header)
                .forEach { (name, value) -> merged[name] = value }
            if (data.userAgent?.isNotBlank() == true) {
                ua = data.userAgent
            }
        }
        if (merged.isEmpty()) return null
        return merged.entries.joinToString("; ") {
            "${it.key}=${it.value}"
        } to ua
    }

    /** The app's session store + vault, reached through the
     * Application's container (the factory is built by the
     * Application itself, after the container). Null under a
     * foreign Application (tests, previews). */
    private fun sessionAuthority(
        context: Context
    ): Pair<SessionStore, KeyVault>? {
        val app = context.applicationContext as? XreaderApp ?: return null
        return runCatching {
            app.container.sessionStore to app.container.keyVault
        }.getOrNull()
    }

    /**
     * Merge the Cookie headers every saved session holds for
     * [host] (later sessions win on a name collision; session
     * keys are visited in sorted order so the result is
     * deterministic). Session keys are enumerated from the
     * vault's present-key names — names only, never values —
     * under the store's own key prefix. Internal so the
     * resolution is testable without Android.
     */
    internal suspend fun cookieHeaderFromSessions(
        store: SessionStore,
        vault: KeyVault,
        host: String
    ): String? {
        val prefix = KeyVault.sessionCookies("")
        val sessionKeys = vault.presentKeys.value
            .filter { it.startsWith(prefix) }
            .map { it.removePrefix(prefix) }
            .sorted()
        if (sessionKeys.isEmpty()) return null
        val merged = LinkedHashMap<String, String>()
        for (key in sessionKeys) {
            val data = store.load(key) ?: continue
            val header = data.cookieHeaderFor(host) ?: continue
            CookieParsing.parseCookieHeader(header)
                .forEach { (name, value) -> merged[name] = value }
        }
        if (merged.isEmpty()) return null
        return merged.entries.joinToString("; ") {
            "${it.key}=${it.value}"
        }
    }

    /** The system WebView's default user agent — the exact
     * string the render engine presents, read once from a
     * throwaway view on the main thread and cached. Null
     * when it can't be read (the request then goes out with
     * OkHttp's own agent rather than failing). */
    private fun webViewUserAgent(context: Context): String? {
        userAgent?.let { return it }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return runCatching {
                WebView(context).settings.userAgentString
            }.getOrNull()?.also { userAgent = it }
        }
        val latch = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            userAgent = runCatching {
                WebView(context).settings.userAgentString
            }.getOrNull()
            latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
        return userAgent
    }
}
