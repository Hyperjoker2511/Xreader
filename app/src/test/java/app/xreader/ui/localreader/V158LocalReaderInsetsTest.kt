package app.xreader.ui.localreader

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.5.8 (F2): the local readers pad THEMSELVES — the second
 * half of the F1+F2 change (Finding 5 Q4.3's latent trap:
 * registering the route immersive WITHOUT the readers' own
 * inset padding drops the PDF slider onto the gesture inset).
 * Structure-level, matching the plan's verification: both
 * readers' chrome declares statusBarsPadding (top bars) and
 * navigationBarsPadding (bottom bars), the novel reader's
 * pattern.
 *
 * v1.7 OE re-seat: the two local readers this file was
 * written against (EpubBookReader / PdfDocumentReader) are
 * deleted — EPUB and PDF both read in the ONE core reader
 * now. The pins below read the surviving surfaces: the core
 * reader (ReaderScreen.kt, text + chrome) and the PDF
 * surface inside it (PdfPagesSurface.kt). The property is
 * unchanged: every reading surface's chrome pads itself, top
 * and bottom, so nothing lands on the gesture inset.
 */
class V158LocalReaderInsetsTest {

    private fun sourceFile(pathFromMain: String): File {
        var dir = File(System.getProperty("user.dir"))
        repeat(6) {
            val candidate = File(
                dir,
                "app/src/main/java/app/xreader/$pathFromMain"
            )
            if (candidate.isFile) return candidate
            val direct = File(dir, "src/main/java/app/xreader/$pathFromMain")
            if (direct.isFile) return direct
            dir = dir.parentFile ?: return@repeat
        }
        error("cannot locate $pathFromMain from ${System.getProperty("user.dir")}")
    }

    @Test
    fun `both local readers declare their own system-bar paddings`() {
        for (name in listOf(
            "ui/reader/ReaderScreen.kt",
            "ui/reader/PdfPagesSurface.kt"
        )) {
            val source = sourceFile(name).readText()
            assertTrue(
                "$name top bar must declare statusBarsPadding",
                source.contains("statusBarsPadding")
            )
            assertTrue(
                "$name bottom bar must declare navigationBarsPadding",
                source.contains("navigationBarsPadding")
            )
        }
    }

    /**
     * v1.5.9 RECONCILIATION (F-2): the EPUB reader's geometry
     * contract changed from "Scaffold bars pad the body" to the
     * OVERLAY contract — the Scaffold keeps only the snackbar
     * host with zero content insets, the comfort host receives
     * PaddingValues(0.dp), the Scaffold's live padding is NOT
     * applied to the body, and the chrome floats over a
     * constant-size body in the overlay host. The self-padding
     * assertions above still hold (both bars still self-pad);
     * this test pins the new half of the contract.
     *
     * v1.7 OE re-seat: the river surface that carried the
     * overlay contract is deleted; the core reader realises
     * the same contract more strictly — there is no Scaffold
     * at all in the reader, so no Scaffold padding can ever
     * reach the body, and the chrome overlays the full-size
     * body (top/bottom aligned) padding ITSELF. Those are
     * the pins below, at the original strength.
     */
    @Test
    fun `epub reader follows the overlay geometry contract`() {
        val source = sourceFile("ui/reader/ReaderScreen.kt").readText()
        assertTrue(
            "no Scaffold exists to inset the reader body",
            !source.contains("Scaffold(")
        )
        assertTrue(
            "no Scaffold live padding is applied to the body",
            !source.contains("Modifier.padding(padding)")
        )
        assertTrue(
            "chrome overlays the body, top and bottom",
            source.contains("Alignment.TopCenter") &&
                source.contains("Alignment.BottomCenter")
        )
        assertTrue(
            "the overlaying chrome pads itself",
            source.contains("statusBarsPadding") &&
                source.contains("navigationBarsPadding")
        )
    }
}
