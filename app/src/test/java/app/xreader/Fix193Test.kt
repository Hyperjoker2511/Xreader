package app.xreader

import app.xreader.data.extension.BundledDefaults
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.9.3 contracts: both tabs per source (isolated routes,
 * good sources untouched), manga uninstall UI is device-
 * proofed; here the source-shape pins. */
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
    fun `good sources keep both tabs`() {
        for (id in listOf(
            "fenrirealm", "freewebnovel", "nobadnovel",
            "novelphoenix", "novelarchive", "novelbin",
            "novelfull", "novelfull-net", "novellume",
            "novgo", "royalroad"
        )) {
            val c = config(id)
            assertTrue("$id popular", c.popular != null)
            assertTrue("$id latest", c.latest != null)
        }
    }
}
