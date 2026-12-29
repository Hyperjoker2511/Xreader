package app.xreader.ui.sources

import androidx.compose.foundation.background
import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.xreader.data.extension.CookieParsing
import app.xreader.ui.common.GhostPill
import app.xreader.ui.common.PrimaryPill
import java.net.URI
// Code 121 (W4): the scratch-M3 (R23) branch's components.
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import kotlinx.coroutines.delay

/**
 * v1.3.4 (U2): the sanctioned screen's invariants, as pure
 * constants a JVM test can pin.
 *
 * Check widgets (Turnstile & friends) anchor near the
 * viewport bottom, and the phone's screen cover overlaps
 * the lowest sliver of the display — so the web area must
 * always be able to scroll its widget into view, and the
 * viewport's bottom edge must sit well clear of the bottom
 * edge: the confirm bar already lifts ~88dp off the
 * screen's bottom edge, and the web area carries ~40dp
 * more of bottom inset on top of that (total lift
 * ≥ ~128dp).
 */
object SanctionedScreenSpec {
    /** Extra bottom inset inside the web area, in dp. */
    const val WEB_AREA_BOTTOM_INSET_DP = 40

    /** The confirm bar's existing lift off the screen's
     * bottom edge (12dp column padding + 76dp spacer), in dp. */
    const val CONFIRM_BAR_BOTTOM_LIFT_DP = 88

    /** The web area must scroll — a check widget anchored
     * low on the page is only reachable if it can be
     * scrolled into view. Always true. */
    const val REQUIRES_SCROLL = true

    /** The sanctioned WebView never needs local files or
     * content-provider data to show a site's sign-in/check page. */
    const val ALLOW_FILE_ACCESS = false

    /** See [ALLOW_FILE_ACCESS]. */
    const val ALLOW_CONTENT_ACCESS = false

    /** Mixed HTTP/HTTPS content is never allowed on the
     * sanctioned screen (WebSettings.MIXED_CONTENT_NEVER_ALLOW). */
    const val MIXED_CONTENT_NEVER_ALLOW = true

    /** Total bottom lift for content at the web viewport's
     * bottom edge, in dp. */
    fun totalBottomLiftDp(): Int =
        CONFIRM_BAR_BOTTOM_LIFT_DP + WEB_AREA_BOTTOM_INSET_DP
}

/**
 * The assisted login (PLAN §9.3): a plain built-in browser where the
 * USER signs in and passes any checks himself — there is deliberately
 * no automation here, no CAPTCHA solving, nothing that pretends to be
 * the user. When he taps "I'm signed in", the site's session cookies
 * for this source's host are captured into the KeyVault and reused by
 * that source's requests. The password is typed into the site's own
 * page and is never seen, stored, or logged by Xreader.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(
    request: LoginRequest,
    viewModel: SourcesViewModel,
    onDone: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    // v1.5.2 fix (FIX-2): the widened capture set for this source,
    // resolved once per request (request-carried hosts win; the
    // view model's config lookup fills the rest).
    var configuredHostsNow by remember(request.sessionKey) {
        mutableStateOf(request.configuredHosts)
    }
    androidx.compose.runtime.LaunchedEffect(request.sessionKey) {
        if (configuredHostsNow.isEmpty()) {
            configuredHostsNow = runCatching {
                viewModel.configuredHosts(request.sessionKey)
            }.getOrDefault(emptyList())
        }
    }
    // v1.3.4 (U2/U3): open the failure's own page when one was
    // named (e.g. the source's reader page, where its check
    // widget lives); the site root otherwise, as before. The
    // UA is whatever this WebView already uses — no per-screen
    // override is introduced here, so the flow's UA stays
    // consistent start to finish.
    val effectiveUrl = request.targetUrl ?: request.url
    var loadError by remember(request.sessionKey, effectiveUrl) {
        mutableStateOf<String?>(null)
    }
    var webProgress by remember(request.sessionKey, effectiveUrl) {
        mutableStateOf(0)
    }
    val injectTokenHook = remember(effectiveUrl) {
        val lower = effectiveUrl.lowercase()
        "fenrirealm" in lower || "/series/" in lower && request.mode == LoginMode.SITE_CHECK
    }
    val webView = remember(request.sessionKey, effectiveUrl) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.allowFileAccess = SanctionedScreenSpec.ALLOW_FILE_ACCESS
            settings.allowContentAccess =
                SanctionedScreenSpec.ALLOW_CONTENT_ACCESS
            if (SanctionedScreenSpec.MIXED_CONTENT_NEVER_ALLOW) {
                settings.mixedContentMode =
                    WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            // The page must be able to scroll (SanctionedScreenSpec):
            // scrolling stays enabled so a low-anchored check
            // widget can always be brought into view.
            isVerticalScrollBarEnabled = true
            if (injectTokenHook) {
                val tokenBridge =
                    app.xreader.data.extension.InContextBridge.Bridge()
                addJavascriptInterface(
                    tokenBridge,
                    app.xreader.data.extension.InContextBridge.INTERFACE_NAME
                )
            }
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    webProgress = newProgress
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(
                    view: WebView?,
                    url: String?,
                    favicon: android.graphics.Bitmap?
                ) {
                    loadError = null
                    if (injectTokenHook) {
                        view?.evaluateJavascript(
                            app.xreader.data.extension.InContextBridge
                                .tokenHarvestHookScript(),
                            null
                        )
                    }
                }
                override fun onReceivedError(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?,
                    error: android.webkit.WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        loadError = error?.description?.toString()
                            ?.takeIf { it.isNotBlank() }
                            ?: "Couldn't load this page"
                    }
                }
                override fun onReceivedHttpError(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?,
                    errorResponse: android.webkit.WebResourceResponse?
                ) {
                    if (request?.isForMainFrame == true &&
                        (errorResponse?.statusCode ?: 200) >= 500
                    ) {
                        loadError = "The site answered HTTP ${errorResponse?.statusCode}"
                    }
                }
                // v1.5.1 (item 2, adopted steer): if the
                // renderer process dies under the sanctioned
                // screen, destroy the view and leave the
                // screen honestly (the user can reopen the
                // solve) — a dead renderer must never kill
                // the app.
                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: android.webkit.RenderProcessGoneDetail?
                ): Boolean {
                    runCatching { view?.destroy() }
                    onCancel()
                    return true
                }
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            // 1.9.9: load is deferred to the effect below,
            // which first seeds the saved session cookies.
        }
    }
    var unlockStarted by remember(request.sessionKey, effectiveUrl) {
        mutableStateOf(false)
    }
    var stillCheckingNote by remember(request.sessionKey) {
        mutableStateOf(false)
    }
    LaunchedEffect(request.sessionKey, effectiveUrl) {
        if (unlockStarted) return@LaunchedEffect
        unlockStarted = true
        val session = runCatching {
            viewModel.loadSession(request.sessionKey)
        }.getOrNull()
        val manager = CookieManager.getInstance()
        session?.cookies?.forEach { (domain, cookies) ->
            val host = domain.trim().trimStart('.')
                .substringBefore('/').lowercase()
            if (host.isNotBlank()) {
                cookies.forEach { (name, value) ->
                    // 1.9.14: __Host- cookies are host-only;
                    // a Domain attribute invalidates them.
                    val domainPart = if (
                        name.startsWith("__Host-")
                    ) "" else "; Domain=$host"
                    manager.setCookie(
                        "https://$host/",
                        "$name=$value$domainPart; Path=/; Secure"
                    )
                }
            }
        }
        manager.flush()
        // Keep the WebView engine's authentic UA (avoids mismatched
        // Sec-CH-UA / TLS fingerprints that trigger blank screens or
        // Cloudflare loops on AsiaNovel, Bunkobon, and Empire Novel).
        webView.loadUrl(effectiveUrl)
    }
    // 1.9.9: the Done tap's true-pass guard — if the page
    // still shows the check, say so and stay here instead
    // of saving a session that earned nothing. The user
    // can still cancel, and a second Done tap after the
    // note saves anyway (their call, eyes open).
    val confirmDone: (() -> Unit) -> Unit = { save ->
        if (stillCheckingNote) {
            save()
        } else {
            webView.evaluateJavascript(
                "(document.title||'')+' '+" +
                    "(document.body?document.body.innerText" +
                    ".slice(0,4000):'')"
            ) { raw ->
                val text = raw?.trim('"')
                    ?.replace("\\u003C", "<")
                if (pageStillChecking(text)) {
                    stillCheckingNote = true
                } else {
                    save()
                }
            }
        }
    }
    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }

    // 1.9.9: ONE save path for both faces — flush, harvest
    // per origin, hand to the view model.
    val saveSessionNow: () -> Unit = {
        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()
        val currentUrl = webView.url ?: effectiveUrl
        val fallbackHost = CookieParsing.hostOf(currentUrl)
            ?: CookieParsing.hostOf(request.url) ?: ""
        val cookiesByHost = loginCookiesByOrigin(
            currentUrl = currentUrl,
            originalUrl = effectiveUrl,
            cookieHeaderFor = { candidate ->
                cookieManager.getCookie(candidate)
            },
            configuredHosts = configuredHostsNow
        )
        // 1.9.14: onDone after merge + RenderHealth clear.
        viewModel.saveLoginSession(
            sessionKey = request.sessionKey,
            cookiesByHost = cookiesByHost,
            fallbackHost = fallbackHost,
            userAgent = webView.settings.userAgentString,
            onDone = onDone
        )
    }

    // ── Code 121 (W4, scratch R23): the sanctioned web-view ──
    // screen in Material 3 — a small top app bar (site name;
    // Close action), a wavy progress line while the page loads,
    // the web content full-bleed below. The WebView above, its
    // settings and the cookie harvest are the shipped ones,
    // shared with the Nocturne form below (session cookies
    // only, never the password). Under Nocturne the shipped
    // screen renders byte-identically.
    if (isM3Design()) {
        val pageLoading = webProgress in 1..99 || (webProgress == 0 && loadError == null)
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        if (webView.canGoBack()) webView.goBack() else onCancel()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        if (request.mode == LoginMode.SITE_CHECK) {
                            "One quick check — ${request.title}"
                        } else {
                            "Sign in to ${request.title}"
                        },
                        maxLines = 1
                    )
                },
                actions = {
                    IconButton(onClick = {
                        loadError = null
                        webView.reload()
                    }) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Reload"
                        )
                    }
                    IconButton(onClick = onCancel) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Close"
                        )
                    }
                }
            )
            if (pageLoading) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
            if (loadError != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = loadError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        loadError = null
                        webView.loadUrl(effectiveUrl)
                    }) {
                        Text("Retry")
                    }
                }
            }
            AndroidView(
                factory = { webView },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(
                        bottom = SanctionedScreenSpec
                            .WEB_AREA_BOTTOM_INSET_DP.dp
                    )
            )
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    if (request.mode == LoginMode.SITE_CHECK) {
                        "This site wants a quick human check before " +
                            "it shows its pages. Do the check here; " +
                            "after that Xreader reads the site " +
                            "quietly in the background — you'll never " +
                            "see a browser while you read."
                    } else {
                        "Sign in as you normally would — including " +
                            "any “I'm not a robot” checks. Then tap " +
                            "the button below: Xreader saves this " +
                            "site's session cookies (encrypted, only " +
                            "for this source) and never sees your " +
                            "password."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    if (request.mode == LoginMode.SITE_CHECK) {
                        "Saving keeps this session — it doesn't mean " +
                            "the check is finished. If the site is " +
                            "still checking when you open a book, " +
                            "Xreader will say so and ask you to solve " +
                            "it once more here."
                    } else {
                        "Saving keeps only this session. If the site " +
                            "asks for another check later, Xreader " +
                            "will say so plainly when you open a book."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (stillCheckingNote) {
                    Text(
                        "The check still looks unfinished on " +
                            "this page. Finish it here first — " +
                            "or tap Done again to save anyway " +
                            "and let the list retry.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { confirmDone(saveSessionNow) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (request.mode == LoginMode.SITE_CHECK) {
                            "Done — continue"
                        } else {
                            "I'm signed in — save my session"
                        }
                    )
                }
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Cancel") }
                // The same bottom lift as the shipped form: the
                // action cluster sits clear of the screen's
                // bottom edge (SanctionedScreenSpec).
                Spacer(Modifier.height(76.dp))
            }
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        androidx.compose.foundation.layout.Row(
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            IconButton(onClick = onCancel) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cancel")
            }
            Column(Modifier.weight(1f)) {
                Text(
                    // v1.0.6 (W4.2): SITE_CHECK mode — the same
                    // screen, the words swapped. This screen is the
                    // ONLY place a browser ever becomes visible.
                    if (request.mode == LoginMode.SITE_CHECK) {
                        "One quick check — ${request.title}"
                    } else {
                        "Sign in to ${request.title}"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    effectiveUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        // v1.3.4 (U2): the web area carries the spec's bottom
        // inset INSIDE its own bounds — the viewport's bottom
        // edge (where check widgets anchor) sits the inset
        // higher, on top of the confirm bar's own lift, so the
        // widget is always clear of the screen's bottom edge
        // and scrollable into view.
        AndroidView(
            factory = { webView },
            modifier = Modifier.weight(1f).fillMaxWidth()
                .padding(
                    bottom = SanctionedScreenSpec
                        .WEB_AREA_BOTTOM_INSET_DP.dp
                )
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (request.mode == LoginMode.SITE_CHECK) {
                "This site wants a quick human check before it shows its pages. " +
                    "Do the check here; after that Xreader reads the site quietly " +
                    "in the background — you'll never see a browser while you read."
            } else {
                "Sign in as you normally would — including any “I'm not a robot” checks. " +
                    "Then tap the button below: Xreader saves this site's session cookies " +
                    "(encrypted, only for this source) and never sees your password."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // v1.5.8 (J10/C4): the honest echo — saving certifies
        // only that the session was SAVED. It does not claim
        // the check is finished: if the site is still cycling
        // its check, the words say so and name what happens
        // next, instead of letting "saved" imply "solved".
        Text(
            if (request.mode == LoginMode.SITE_CHECK) {
                "Saving keeps this session — it doesn't mean the check " +
                    "is finished. If the site is still checking when you " +
                    "open a book, Xreader will say so and ask you to " +
                    "solve it once more here."
            } else {
                "Saving keeps only this session. If the site asks for " +
                    "another check later, Xreader will say so plainly " +
                    "when you open a book."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (stillCheckingNote) {
            Text(
                "The check still looks unfinished on this " +
                    "page. Finish it here first — or tap " +
                    "Done again to save anyway and let the " +
                    "list retry.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(Modifier.height(8.dp))
        // §5.9 chrome only: the bottom confirm bar is a PrimaryPill,
        // lifted clear of the screen's bottom edge by the spacer
        // below. The WebView above is untouched.
        PrimaryPill(
            text = if (request.mode == LoginMode.SITE_CHECK) {
                "Done — continue"
            } else {
                "I'm signed in — save my session"
            },
            onClick = { confirmDone(saveSessionNow) },
            modifier = Modifier.fillMaxWidth()
        )
        GhostPill(
            text = "Cancel",
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth()
        )
        // 12dp column padding + this spacer = the bottom action cluster sits
        // 88dp clear of the screen's bottom edge (deep bottom
        // padding — the J10 fence, with the web area's own
        // scroll above it).
        Spacer(Modifier.height(76.dp))
    }
}

/** 1.9.9: does this page still look like an unfinished
 * human check? Pure over the page's own text/title — the
 * Done tap checks it so "saved" never quietly certifies a
 * check that is still on screen. Markers are the wall's
 * own words, matched loosely. */
internal fun pageStillChecking(pageText: String?): Boolean {
    val text = pageText?.lowercase().orEmpty()
    if (text.isBlank()) return false
    return listOf(
        "just a moment",
        "checking your browser",
        "verify you are human",
        "attention required",
        "please wait while we verify"
    ).any { it in text }
}

/** URLs to ask the cookie jar about: the page itself, its origin, and
 * the original login URL's origin. */
private fun cookieCandidateUrls(
    currentUrl: String, originalUrl: String,
    configuredHosts: List<String> = emptyList()
): List<String> {
    val urls = LinkedHashSet<String>()
    urls += currentUrl
    urls += originalUrl
    for (url in listOf(currentUrl, originalUrl)) {
        runCatching {
            val uri = URI(url)
            urls += "${uri.scheme}://${uri.host}/"
        }
    }
    // v1.5.2 fix (FIX-2, §1 residue a): the candidate set is WIDENED
    // to the source's configured hosts — a session whose cookies
    // live on a configured host the login page never visited is
    // captured too.
    for (host in configuredHosts) {
        urls += "https://$host/"
    }
    // 1.9.14: bare + www counterparts (Empire class) —
    // clearance earned on one spelling must be captured
    // under both jars, or the other spelling re-walls.
    val counterparts = urls.mapNotNull { candidate ->
        val host = CookieParsing.hostOf(candidate)
            ?: return@mapNotNull null
        val other = if (host.startsWith("www.")) {
            host.removePrefix("www.")
        } else if (host.count { it == '.' } == 1) {
            "www.$host"
        } else null
        other?.let { "https://$it/" }
    }
    urls += counterparts
    return urls.toList()
}

/**
 * v1.3.5 (P0): the login capture, grouped by origin — for every
 * candidate URL, the cookies the jar would send THERE are filed
 * under that URL's own host. Candidates on the same host merge
 * into that host's entry; different hosts never mix. Pure (the
 * jar read is the caller's lambda) so the grouping is testable
 * without a WebView.
 */
internal fun loginCookiesByOrigin(
    currentUrl: String,
    originalUrl: String,
    cookieHeaderFor: (String) -> String?,
    configuredHosts: List<String> = emptyList()
): Map<String, Map<String, String>> {
    val byHost = LinkedHashMap<String, LinkedHashMap<String, String>>()
    for (candidate in cookieCandidateUrls(currentUrl, originalUrl, configuredHosts)) {
        val host = CookieParsing.hostOf(candidate) ?: continue
        val header = cookieHeaderFor(candidate) ?: continue
        val parsed = CookieParsing.parseCookieHeader(header)
        if (parsed.isEmpty()) continue
        byHost.getOrPut(host) { LinkedHashMap() }.putAll(parsed)
    }
    return byHost
}
