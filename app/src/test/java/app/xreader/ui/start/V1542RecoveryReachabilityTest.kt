package app.xreader.ui.start

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.5.42 hotfix pins (Defect 2): the recovery screen's column
 * never scrolled, so a long crash note pushed "Continue to
 * your library" off the bottom of small screens — and since
 * the note is cleared only from that button (or the
 * safe-appearance row below it), the screen returned on every
 * launch and locked the user out.
 *
 * Source-structure pins, same census style as
 * [ScreenRootStructureTest]: the crash-note card is the ONE
 * bounded, flexible region (weight) with the note text
 * scrolling inside it, and the actions live below/outside
 * that region so they are always on screen. No device is
 * needed and none is claimed — this is a static gate.
 *
 * Code-136 re-seat: RecoveryScreen.kt now hosts THREE
 * variants of the screen (the Nocturne original, the
 * Material 3 face's, and the crash-loop Minimal), each with
 * the same bounded structure. The pins below are applied per
 * variant slice — the original whole-file slicing read the
 * later variants' note scrolls as part of the first
 * variant's "actions" region and failed on a file that is,
 * variant by variant, exactly as pinned.
 */
class V1542RecoveryReachabilityTest {

    private fun source(relative: String): String {
        val roots = listOf(
            File("src/main/java/app/xreader"),
            File("app/src/main/java/app/xreader"),
            File(System.getProperty("user.dir") ?: ".")
                .resolve("src/main/java/app/xreader")
        )
        val file = roots.map { it.resolve(relative) }.firstOrNull { it.exists() }
            ?: throw AssertionError("source file not found from any known root: $relative")
        return file.readText()
    }

    /** The file's variant slices: each top-level recovery
     * composable's body, from its declaration to the next
     * one's (or end of file). */
    private fun variants(text: String): List<String> {
        val starts = listOf(
            "fun RecoveryScreen(",
            "fun RecoveryScreenM3(",
            "fun RecoveryScreenMinimal("
        ).map { marker ->
            val at = text.indexOf(marker)
            assertTrue("variant not found: $marker", at >= 0)
            at
        }.sorted()
        return starts.mapIndexed { index, start ->
            val end = starts.getOrNull(index + 1) ?: text.length
            text.substring(start, end)
        }
    }

    private fun noteRegion(variant: String): String {
        val noteStart = variant.indexOf("if (!note.isNullOrBlank())")
        assertTrue("note card block not found", noteStart >= 0)
        val pillAt = variant.indexOf("PrimaryPill(")
        val buttonAt = variant.indexOf("androidx.compose.material3.Button(")
        val actionAt = listOf(pillAt, buttonAt).filter { it >= 0 }.minOrNull()
        assertTrue("action not found", actionAt != null && actionAt > noteStart)
        return variant.substring(noteStart, actionAt!!)
    }

    @Test
    fun `the crash note is the bounded region and scrolls inside its card`() {
        for (variant in variants(source("ui/start/RecoveryScreen.kt"))) {
            val region = noteRegion(variant)
            assertTrue(
                "the note card must take the column's flexible space " +
                    "(weight), or a long note pushes the actions off screen",
                region.contains("weight(1f)")
            )
            assertTrue(
                "the note text must scroll inside the card",
                region.contains("verticalScroll(rememberScrollState())")
            )
            assertTrue(
                "the scrolling region must be the note text itself",
                region.contains("note.trim()")
            )
        }
    }

    @Test
    fun `the actions sit outside and below the note region`() {
        val slices = variants(source("ui/start/RecoveryScreen.kt"))
        // Per-variant action labels: the Nocturne and Material
        // 3 variants carry Continue + the safe-appearance door;
        // the Minimal crash-loop variant carries only its
        // clear-and-open button, by design.
        val expectations = listOf(
            listOf("Continue to your library", "Open with safe appearance"),
            listOf("Continue to your library", "Safe appearance"),
            listOf("Clear this note and open the library")
        )
        slices.zip(expectations).forEach { (variant, labels) ->
            val pillAt = variant.indexOf("PrimaryPill(")
            val buttonAt = variant.indexOf("androidx.compose.material3.Button(")
            val actionAt = listOf(pillAt, buttonAt).filter { it >= 0 }.minOrNull()
            assertTrue("action not found", actionAt != null)
            val actions = variant.substring(actionAt!!)
            for (label in labels) {
                assertTrue(
                    "\"$label\" must be an action below the note region",
                    actions.contains(label)
                )
            }
            assertFalse(
                "nothing scrollable may wrap the actions themselves",
                actions.contains("verticalScroll")
            )
        }
    }

    @Test
    fun `recovery still composes zero glass machinery`() {
        val text = source("ui/start/RecoveryScreen.kt")
        assertFalse(text.contains("GlassCard("))
        assertFalse(text.contains("frostedGlass("))
        assertFalse(text.contains("hazeSource("))
        assertFalse(text.contains("hazeEffect("))
    }
}
