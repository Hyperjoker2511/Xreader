package app.xreader.data.engine

import android.app.Application
import app.xreader.data.db.Book
import app.xreader.data.db.BookFormat
import app.xreader.data.db.SourceType
import app.xreader.data.parse.PdfOutlineReader
import app.xreader.data.parse.PdfStripperLoop
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * v1.5.6 (§3 targeted checks): the engine-contract harness.
 *
 * The EPUB leg (a fixture EPUB opening through the production
 * ReadiumEpubSession) was removed in the B4 test cleanup
 * (2026-12-08): the Readium engine was retired in OE-2 and the
 * session class no longer exists. The registry truth table and
 * the PDF probe leg below are the surviving contract checks.
 *
 * PDF leg is at the contract seam the brief allows: [PdfRenderer]
 * is a device API Robolectric cannot faithfully shadow, so the
 * JVM proof covers exactly the components [PdfSession] probes
 * with — [PdfOutlineReader] + [PdfStripperLoop] over a fixture
 * PDF with an outline — and page RENDERING is device-unproven
 * (stated in the build report, proven on the owner's phones).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class V156EngineContractTest {

    @get:Rule val temp = TemporaryFolder()

    @Before fun initPdfBox() {
        PDFBoxResourceLoader.init(RuntimeEnvironment.getApplication())
    }

    // ── Registry truth table ─────────────────────────────────────

    @Test fun registryClassifiesPopulations() {
        fun book(format: BookFormat, uri: String?, path: String?) = Book(
            title = "T", localFormat = format, sourceType = SourceType.LOCAL_FILE,
            documentUri = uri, filePath = path, addedAt = 0, updatedAt = 0
        )
        assertTrue(BookEngine.isInPlaceBook(book(BookFormat.EPUB, "content://x", null)))
        assertTrue(BookEngine.isInPlaceBook(book(BookFormat.PDF, null, "books/1/b.pdf")))
        assertTrue(!BookEngine.isInPlaceBook(book(BookFormat.CBZ, "content://x", null)))
        assertTrue(!BookEngine.isInPlaceBook(book(BookFormat.EPUB, null, null)))
        assertTrue(BookEngine.isLegacyLaneBook(book(BookFormat.EPUB, null, null)))
        assertTrue(!BookEngine.isLegacyLaneBook(book(BookFormat.PDF, null, "books/1/b.pdf")))
    }

    // ── EPUB leg ─────────────────────────────────────────────────



    private fun buildPdfWithOutline(dir: File): File {
        val file = File(dir, "fixture.pdf")
        PDDocument().use { document ->
            val pages = mutableListOf<PDPage>()
            fun addPage(lines: List<String>): PDPage {
                val page = PDPage()
                document.addPage(page)
                pages += page
                PDPageContentStream(document, page).use { stream ->
                    stream.beginText()
                    stream.setFont(PDType1Font.HELVETICA, 12f)
                    stream.newLineAtOffset(50f, 750f)
                    stream.setLeading(16f)
                    for (line in lines) {
                        stream.showText(line)
                        stream.newLine()
                    }
                    stream.endText()
                }
                return page
            }
            val p0 = addPage(listOf("Opening", "The plate page holds the frontispiece."))
            addPage(listOf("Middle", "Plain prose fills the middle pages fully."))
            val p2 = addPage(listOf("Finale", "The last page closes the story out."))
            val outline = PDDocumentOutline()
            document.documentCatalog.documentOutline = outline
            fun item(title: String, page: PDPage): PDOutlineItem {
                val dest = PDPageFitDestination().apply { this.page = page }
                return PDOutlineItem().apply {
                    this.title = title
                    action = PDActionGoTo().apply { destination = dest }
                }
            }
            outline.addLast(item("Opening", p0))
            outline.addLast(item("Finale", p2))
            document.save(file)
        }
        return file
    }

    @Test fun pdfProbeEnumeratesOutlineAndText() {
        val file = buildPdfWithOutline(temp.newFolder("pdf"))
        PDDocument.load(file).use { document ->
            assertEquals(3, document.numberOfPages)
            val outline = PdfOutlineReader.read(document)
            assertEquals(listOf("Opening", "Finale"), outline.map { it.title })
            assertEquals(listOf(0, 2), outline.map { it.pageIndex })
            assertEquals(
                listOf("""{"page":0}""", """{"page":2}"""),
                outline.map { LocatorJson.pdfPageTarget(it.pageIndex) }
            )
            val texts = PdfStripperLoop.strip(document)
            assertEquals(3, texts.size)
            assertTrue(texts[0].contains("frontispiece"))
            assertTrue(texts[2].contains("closes the story"))
        }
    }
}
