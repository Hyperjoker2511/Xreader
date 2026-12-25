package app.xreader

import app.xreader.data.extension.BundledDefaults
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.9.3 contracts: both tabs per source (isolated routes),
 * manga uninstall UI is device-proofed; here the
 * source-shape pins. Novel Phoenix / NovelArchive were
 * NOT frozen-good after this round — both hung loading,
 * so 1.9.4 changed their definitions (see below). */
class Fix193Test {
    private fun config(id: String) =
        BundledDefaults.configs().first { it.id == "bundled-$id" }

    @Test
    fun `proven latest routes`() {
        assertTrue(
            config("novelbuddy").latest!!.url
                .contains("sort_by=latest")
        )
        assertTrue(
            config("wuxiaclick").latest!!.url
                .contains("sort=latest")
        )
        assertTrue(
            config("brightnovel").latest!!.url
                .contains("sort=updated")
        )
        assertTrue(
            config("lnt").popular!!.url.contains("most-liked")
        )
        assertTrue(
            config("lnt").latest!!.url.contains("most-recent")
        )
        assertTrue(
            config("thenovel").latest!!.results
                .contains("div.group")
        )
        // 1.9.12: Asia render-first (clearance bound to
        // the WebView TLS/UA).
        assertTrue(config("asianovel").needsRendering)
        assertTrue(
            config("asianovel").latest!!.url
                .contains("orderby=modified")
        )
        assertTrue(
            config("novelfire").latest!!.url
                .contains("sort-latest-release")
        )
        assertTrue(
            config("empirenovel").latest!!.url
                .contains("page={page}")
        )
    }

    @Test
    fun `working sources keep both tabs`() {
        for (id in listOf(
            "fenrirealm", "freewebnovel", "nobadnovel",
            "novelbin",
            "novelfull", "novelfull-net", "novellume",
            "novgo", "royalroad"
        )) {
            val c = config(id)
            assertTrue("$id popular", c.popular != null)
            assertTrue("$id latest", c.latest != null)
        }
    }

    @Test
    fun `phoenix archive broken loading keep both tabs`() {
        // Broken loading in the 1.9.4 round (not frozen-
        // good): their definitions changed, but neither
        // lost a tab in the fixing.
        for (id in listOf("novelphoenix", "novelarchive")) {
            val c = config(id)
            assertTrue("$id popular", c.popular != null)
            assertTrue("$id latest", c.latest != null)
        }
    }
}
