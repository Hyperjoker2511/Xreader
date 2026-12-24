package app.xreader.ui.sources

import app.xreader.data.extension.ChapterListSpec
import app.xreader.data.extension.ChapterSpec
import app.xreader.data.extension.DeclarativeConfig
import app.xreader.data.extension.DetailsSpec
import app.xreader.data.extension.FetchClassification
import app.xreader.data.extension.ListSpec
import app.xreader.data.extension.SessionData
import app.xreader.data.extension.SessionNeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.9.9 Sign in / Unlock improvement (owner: AsiaNovel not
 * loading, sign-in buried, no option offered on failure,
 * still not working after sign-in):
 *
 *  - a catalogue failure/timeout offers Sign in / Unlock
 *    beside Retry — never for 429, DNS, switched-off, or
 *    locked-content verdicts;
 *  - an empty list re-offers even with a saved session
 *    (it may have expired); a no-match search does not;
 *  - the unlock page is the EXACT failing list page
 *    (Popular/Latest/search, page/query filled), never
 *    the homepage; POST lists use the source base page;
 *  - zero cookies is not a session;
 *  - the details session line never claims a broken
 *    saved session is fine;
 *  - a page still showing its check is recognised.
 */
class Unlock199Test {

    private fun config(
        signInNeeded: Boolean = false,
        needsRendering: Boolean = true
    ): DeclarativeConfig {
        val cards = ListSpec(
            url = "https://www.example.net/stories/page/{page}/" +
                "?order=desc&orderby=comment_count",
            results = "li.card", title = "a", link = "a@href"
        )
        return DeclarativeConfig(
            id = "unlock-test", name = "Example",
            baseUrl = "https://www.example.net",
            needsRendering = needsRendering,
            signInNeeded = signInNeeded,
            search = cards.copy(
                url = "https://www.example.net/?s={query}" +
                    "&post_type=story"
            ),
            popular = cards,
            latest = cards.copy(
                url = "https://www.example.net/stories/" +
                    "page/{page}/?orderby=modified"
            ),
            details = DetailsSpec(
                chapters = ChapterListSpec(
                    list = "a", name = "@text", link = "@href"
                )
            ),
            chapter = ChapterSpec(content = "section")
        )
    }

    private fun classification(
        kind: FetchClassification.Kind,
        rateLimited: Boolean = false
    ) = FetchClassification.Result(kind, rateLimited = rateLimited)

    @Test
    fun `timeout offers unlock for the wall source`() {
        assertEquals(
            SessionNeed.Kind.SITE_CHECK,
            CatalogueCopy.unlockOfferForFailure(
                config(), null, null,
                sourceOff = false, timedOut = true
            )
        )
    }

    @Test
    fun `generic failure offers unlock, sign-in source says sign in`() {
        assertEquals(
            SessionNeed.Kind.SIGN_IN,
            CatalogueCopy.unlockOfferForFailure(
                config(signInNeeded = true),
                classification(FetchClassification.Kind.GENERIC),
                null, sourceOff = false, timedOut = false
            )
        )
    }

    @Test
    fun `never unlock for 429 dns switched off or locked`() {
        assertNull(
            CatalogueCopy.unlockOfferForFailure(
                config(),
                classification(
                    FetchClassification.Kind
                        .TEMPORARILY_UNAVAILABLE,
                    rateLimited = true
                ),
                SessionNeed.Kind.SITE_CHECK,
                sourceOff = false, timedOut = false
            )
        )
        assertNull(
            CatalogueCopy.unlockOfferForFailure(
                config(),
                classification(FetchClassification.Kind.DNS_FAILURE),
                SessionNeed.Kind.SITE_CHECK,
                sourceOff = false, timedOut = false
            )
        )
        assertNull(
            CatalogueCopy.unlockOfferForFailure(
                config(), null, SessionNeed.Kind.SITE_CHECK,
                sourceOff = true, timedOut = true
            )
        )
        assertNull(
            CatalogueCopy.unlockOfferForFailure(
                config(),
                classification(FetchClassification.Kind.LOCKED),
                null, sourceOff = false, timedOut = false
            )
        )
    }

    @Test
    fun `503 offers unlock but classified need wins`() {
        assertEquals(
            SessionNeed.Kind.SIGN_IN,
            CatalogueCopy.unlockOfferForFailure(
                config(),
                classification(
                    FetchClassification.Kind
                        .TEMPORARILY_UNAVAILABLE
                ),
                SessionNeed.Kind.SIGN_IN,
                sourceOff = false, timedOut = false
            )
        )
    }

    @Test
    fun `empty list re-offers with a saved session`() {
        assertEquals(
            SessionNeed.Kind.SITE_CHECK,
            CatalogueCopy.unlockOfferForEmpty(
                config(), isSearch = false,
                hasSession = true, challengeSeen = false
            )
        )
    }

    @Test
    fun `no-match search gets no offer without evidence`() {
        assertNull(
            CatalogueCopy.unlockOfferForEmpty(
                config(needsRendering = false),
                isSearch = true,
                hasSession = false, challengeSeen = false
            )
        )
        assertEquals(
            SessionNeed.Kind.SITE_CHECK,
            CatalogueCopy.unlockOfferForEmpty(
                config(needsRendering = false),
                isSearch = true,
                hasSession = false, challengeSeen = true
            )
        )
    }

    @Test
    fun `unlock page is the exact failing list page`() {
        val cfg = config()
        assertEquals(
            "https://www.example.net/stories/page/1/" +
                "?order=desc&orderby=comment_count",
            CatalogueCopy.catalogueUnlockUrl(
                cfg, CatalogMode.POPULAR, "", 1
            )
        )
        assertEquals(
            "https://www.example.net/stories/page/2/" +
                "?orderby=modified",
            CatalogueCopy.catalogueUnlockUrl(
                cfg, CatalogMode.LATEST, "", 2
            )
        )
        assertEquals(
            "https://www.example.net/?s=sword+king" +
                "&post_type=story",
            CatalogueCopy.catalogueUnlockUrl(
                cfg, CatalogMode.SEARCH, "sword king", 1
            )
        )
    }

    @Test
    fun `post list unlocks on the source base page`() {
        val cfg = config().copy(
            popular = config().popular!!.copy(method = "POST")
        )
        assertEquals(
            "https://www.example.net",
            CatalogueCopy.catalogueUnlockUrl(
                cfg, CatalogMode.POPULAR, "", 1
            )
        )
        assertNull(
            CatalogueCopy.catalogueUnlockUrl(
                null, CatalogMode.POPULAR, "", 1
            )
        )
    }

    @Test
    fun `zero cookies is not a session`() {
        assertFalse(SessionData().hasRealCookies)
        assertFalse(
            SessionData(userAgent = "ua").hasRealCookies
        )
        assertFalse(
            SessionData(
                cookies = mapOf("example.net" to emptyMap())
            ).hasRealCookies
        )
        assertTrue(
            SessionData(
                cookies = mapOf(
                    "example.net" to mapOf("a" to "b")
                )
            ).hasRealCookies
        )
    }

    @Test
    fun `session line is honest in every state`() {
        val cfg = config()
        assertEquals(
            "Session saved",
            SessionNeed.sessionStateWord(cfg, true, false)
        )
        assertEquals(
            "Session saved, but not working — " +
                "sign in / unlock again",
            SessionNeed.sessionStateWord(cfg, true, true)
        )
        assertEquals(
            "Not signed in",
            SessionNeed.sessionStateWord(
                config(signInNeeded = true), false, false
            )
        )
        assertEquals(
            "No session saved yet",
            SessionNeed.sessionStateWord(cfg, false, false)
        )
    }

    @Test
    fun `unlock label is plain and says again when saved`() {
        assertEquals(
            "Sign in / Unlock", CatalogueCopy.unlockLabel(false)
        )
        assertEquals(
            "Sign in / Unlock again",
            CatalogueCopy.unlockLabel(true)
        )
    }

    @Test
    fun `page still checking is recognised`() {
        assertTrue(pageStillChecking("Just a moment..."))
        assertTrue(
            pageStillChecking("Checking your browser before")
        )
        assertFalse(pageStillChecking("Popular stories"))
        assertFalse(pageStillChecking(null))
        assertFalse(pageStillChecking(""))
    }
}
