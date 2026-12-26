package app.xreader.data.extension

import app.xreader.core.error.AppError
import app.xreader.data.net.HttpTransport
import app.xreader.data.net.OkHttpTransport
import app.xreader.data.prefs.PerfTier
import app.xreader.ui.sources.CatalogueCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.9.14 core fix, stage by stage. Stage 1: honest
 * classification — negative cases never read as a human
 * check; a structural wall still does. */
class CoreFix1914Test {

    private fun kind(detail: String) =
        FetchClassification.classifyDetail(null, detail).kind

    @Test
    fun `stage1 negative failures never human check`() {
        val cases = mapOf(
            "the server took too long to answer" to
                FetchClassification.Kind.TEMPORARILY_UNAVAILABLE,
            "couldn't load that page in time" to
                FetchClassification.Kind.TEMPORARILY_UNAVAILABLE,
            "SSLHandshakeException: handshake failed" to
                FetchClassification.Kind.TEMPORARILY_UNAVAILABLE,
            "ConnectException: refused" to
                FetchClassification.Kind.TEMPORARILY_UNAVAILABLE,
            "page-shape-not-understood: data unread" to
                FetchClassification.Kind.SHAPE_MISS,
            "endpoint-shape-not-understood" to
                FetchClassification.Kind.SHAPE_MISS,
            "the page was too large to load (over 8 MB)" to
                FetchClassification.Kind.TOO_LARGE,
            "rest_invalid_param" to
                FetchClassification.Kind.BAD_JSON,
            "answer-not-readable-json" to
                FetchClassification.Kind.BAD_JSON,
            "the site answered HTTP 500" to
                FetchClassification.Kind.TEMPORARILY_UNAVAILABLE
        )
        for ((detail, expected) in cases) {
            assertEquals(detail, expected, kind(detail))
            val headline = CatalogueCopy.failureHeadline(
                FetchClassification.classifyDetail(null, detail),
                provenNeed = null,
                errorMessage = detail
            )
            assertFalse(
                "$detail borrowed human-check copy: $headline",
                "human check" in headline.lowercase()
            )
            assertNull(
                "$detail must not offer unlock when typed",
                if (expected in setOf(
                        FetchClassification.Kind.SHAPE_MISS,
                        FetchClassification.Kind.TOO_LARGE,
                        FetchClassification.Kind.BAD_JSON
                    )
                ) {
                    CatalogueCopy.unlockOfferForFailure(
                        null,
                        FetchClassification.classifyDetail(
                            null, detail
                        ),
                        null, sourceOff = false,
                        timedOut = false, detail = detail
                    )
                } else null
            )
        }
    }

    @Test
    fun `stage1 structural wall is proven session check`() {
        val wall = "<html><head><title>Just a moment...</title>" +
            "</head><body><form id=\"challenge-form\">" +
            "Checking your browser</form></body></html>"
        assertTrue(SiteCheck.isChallengePage(wall))
        assertEquals(
            FetchClassification.Kind.SESSION_CHECK,
            kind(SiteCheck.challengeDetail() + " (HTTP 403)")
        )
        val headline = CatalogueCopy.failureHeadline(
            FetchClassification.Result(
                FetchClassification.Kind.SESSION_CHECK
            ),
            SessionNeed.Kind.SITE_CHECK, "x"
        )
        assertTrue("human check" in headline)
    }

    @Test
    fun `stage1 cheap markers alone do not prove a wall`() {
        assertFalse(
            SessionNeed.challengeSeenIn(
                listOf("cf-turnstile"), null,
                structuralChallenge = false
            )
        )
        assertTrue(
            SessionNeed.challengeSeenIn(
                emptyList(), null, structuralChallenge = true
            )
        )
        // A content page carrying Turnstile markup is not
        // an interstitial.
        val content = "<html><head><title>Books</title></head>" +
            "<body>" + "<a href=\"/b\">Book</a> ".repeat(200) +
            "<div class=\"cf-turnstile\"></div>" +
            "word ".repeat(500) + "</body></html>"
        assertFalse(SiteCheck.isChallengePage(content))
    }

    @Test
    fun `stage1 timeout headline is temporarily unavailable`() {
        val headline = CatalogueCopy.failureHeadline(
            FetchClassification.Result(
                FetchClassification.Kind
                    .TEMPORARILY_UNAVAILABLE
            ),
            provenNeed = null,
            errorMessage = CatalogueCopy.TIMEOUT_MESSAGE
        )
        assertFalse("human check" in headline.lowercase())
        assertTrue("isn't answering" in headline)
    }

    @Test
    fun `stage2 budgets and timeouts`() {
        assertEquals(25_000L, RenderSettle.hardTimeoutMs(PerfTier.FULL))
        assertEquals(35_000L, RenderSettle.fetchBudgetMs(PerfTier.FULL))
        assertEquals(45_000L, RenderSettle.fetchBudgetMs(PerfTier.MINIMAL))
        assertEquals(25_000L, WALL_RENDER_BUDGET_CAP_MS)
        assertEquals(25L, OkHttpTransport.SOURCE_READ_TIMEOUT_SECONDS)
        assertEquals(60L, OkHttpTransport.SOURCE_CALL_TIMEOUT_SECONDS)
        val ext = OkHttpTransport.extensionClient()
        assertEquals(25_000, ext.readTimeoutMillis)
        assertEquals(60_000, ext.callTimeoutMillis)
    }

    @Test
    fun `stage2 tls connect are retryable provider down`() {
        for (e in listOf(
            javax.net.ssl.SSLHandshakeException("x"),
            java.net.ConnectException("x"),
            java.net.SocketException("x")
        )) {
            val err = HttpTransport.ioError(e)
            assertTrue(err is AppError.ProviderDown)
            assertTrue((err as AppError.ProviderDown).retryable)
        }
    }

    @Test
    fun `stage2 json bypass predicates`() {
        assertTrue(isJsonBody(" {\"a\":1}"))
        assertTrue(isJsonBody("[1,2]"))
        assertFalse(isJsonBody("<html>{</html>"))
        assertTrue(looksLikeJsonUrl("https://x.test/api/books?page=1"))
        assertTrue(looksLikeJsonUrl("https://x.test/wp-json/wp/v2/x"))
        assertFalse(looksLikeJsonUrl("https://x.test/books/1"))
    }

    @Test
    fun `stage3 cookie expiry metadata`() {
        val now = 1_700_000_000_000L
        val maxAge = CookieParsing.parseSetCookieFull(
            "a=1; Max-Age=60; Domain=.example.net",
            "www.example.net", now
        )!!
        assertEquals("example.net", maxAge.domain)
        assertEquals(now + 60_000L, maxAge.expiresAtMs)
        val expired = CookieParsing.parseSetCookieFull(
            "a=; Max-Age=0", "example.net", now
        )!!
        assertEquals(now, expired.expiresAtMs)
        val hostCookie = CookieParsing.parseSetCookieFull(
            "__Host-a=1; Domain=example.net; Secure; Path=/",
            "www.example.net", now
        )!!
        assertEquals("www.example.net", hostCookie.domain)
        val clearance = CookieParsing.parseSetCookieFull(
            "cf_clearance=xyz", "example.net", now
        )!!
        assertEquals(
            now + SessionData.CF_CLEARANCE_TTL_MS,
            clearance.expiresAtMs
        )
        // Expired cookies are not sent and delete on merge.
        var data = SessionData().withCookies(
            "example.net", mapOf("a" to "1"),
            mapOf("a" to now + 1000), now
        )
        assertEquals("a=1", data.cookieHeaderFor("example.net", now))
        assertNull(data.cookieHeaderFor("example.net", now + 2000))
        data = data.withCookies(
            "example.net", mapOf("a" to ""),
            mapOf("a" to now), now
        )
        assertFalse(data.hasRealCookies)
        // Legacy record shape still decodes (defaults).
        assertEquals(0L, SessionData().savedAtMs)
    }

    @Test
    fun `stage3 forget retry bounds`() {
        val now = 1_000_000L
        assertTrue(
            ExtensionHttpClient.shouldForgetRetry(
                true, 403, false, now - 121_000, now, 0
            )
        )
        assertFalse( // fresh solve
            ExtensionHttpClient.shouldForgetRetry(
                true, 403, false, now - 60_000, now, 0
            )
        )
        assertFalse( // no cookies rode
            ExtensionHttpClient.shouldForgetRetry(
                false, 403, true, now - 999_000, now, 0
            )
        )
        assertFalse( // ordinary status
            ExtensionHttpClient.shouldForgetRetry(
                true, 404, false, now - 999_000, now, 0
            )
        )
        assertFalse( // 1 per 10 min
            ExtensionHttpClient.shouldForgetRetry(
                true, 401, false, now - 999_000, now,
                now - 60_000
            )
        )
        assertTrue( // structural wall
            ExtensionHttpClient.shouldForgetRetry(
                true, 200, true, now - 999_000, now, 0
            )
        )
    }

    @Test
    fun `stage4 pack strict greater and origin`() {
        val inbuilt = SourceIsolation
            .inbuiltDefinitionVersion("brightnovel")!!
        assertFalse(
            SourceIsolation.packOverrideApplies(
                "brightnovel", inbuilt, 99
            )
        )
        assertTrue(
            SourceIsolation.packOverrideApplies(
                "brightnovel", inbuilt + 1, 0
            )
        )
        assertFalse( // legacy equal: no double-churn
            SourceIsolation.packOverrideApplies(
                "brightnovel", 0, inbuilt
            )
        )
        assertTrue(
            SourceIsolation.packOverrideApplies(
                "brightnovel", 0,
                maxOf(BundledDefaults.BUNDLED_DEFINITIONS_EPOCH, inbuilt) + 1
            )
        )
        assertEquals(
            "Inbuilt v$inbuilt",
            SourceIsolation.originLabel(
                "bundled-brightnovel", null
            )
        )
        assertTrue(
            SourceIsolation.originLabel(
                "bundled-brightnovel",
                "Updated by pack · 2026-12-24"
            )!!.startsWith("Pack")
        )
        assertNull(
            SourceIsolation.originLabel("pack-only-x", null)
        )
    }
}
