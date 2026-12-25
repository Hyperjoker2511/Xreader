package app.xreader.data.extension

import app.xreader.ui.sources.CatalogueCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 1.9.15: Android ICU rejects a bare } in a regex
 * (WoopRead phone crash) though JVM accepts it. The
 * field-template pattern keeps its trailing brace
 * escaped, and an internal code error never offers
 * Sign in / Unlock. */
class Regex1915Test {

    @Test
    fun `field template pattern escaped brace matches`() {
        val pattern =
            Regex("""\{(fieldEncoded|field):([^}]+)\}""")
        val m = pattern.find("?series={fieldEncoded:name}&v={field:cover_volume}")
        assertEquals("fieldEncoded", m!!.groupValues[1])
        assertEquals("name", m.groupValues[2])
        assertEquals(
            2,
            pattern.findAll(
                "?series={fieldEncoded:name}&v={field:cover_volume}"
            ).count()
        )
    }

    @Test
    fun `internal regex error never offers unlock`() {
        assertNull(
            CatalogueCopy.unlockOfferForFailure(
                null, null, SessionNeed.Kind.SITE_CHECK,
                sourceOff = false, timedOut = false,
                detail = "Syntax error in regexp pattern " +
                    "near index 31"
            )
        )
        assertNull(
            CatalogueCopy.unlockOfferForFailure(
                null, null, SessionNeed.Kind.SITE_CHECK,
                sourceOff = false, timedOut = false,
                detail = "NullPointerException"
            )
        )
    }
}
