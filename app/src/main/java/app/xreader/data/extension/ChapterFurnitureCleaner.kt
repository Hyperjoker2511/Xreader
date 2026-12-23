package app.xreader.data.extension

import app.xreader.domain.content.ChapterBlock
import app.xreader.domain.content.ChapterContent
import java.net.URI
import org.jsoup.nodes.Element

/**
 * §E3 (week of 2026-12-07): chapter-content cleanliness for
 * FETCHED (extension) chapters only. Local books' own files never
 * pass through here — this module is called only from
 * [ExtensionChapterFetcher], the extension fetch road.
 *
 * Two layers, both conservative, both running BEFORE the user's
 * own cleaner rules ([CleanerEngine] via the fetcher's
 * applyCleaners — E3 is the floor, user rules remain the user's
 * and keep their exact behaviour and ordering after E3):
 *
 * - Layer 1 ([stripFurniture]): structural removal at the
 *   fragment stage, on the resolver's prepared clone. An element
 *   dies only on a STRUCTURAL test (off-page link host, widget
 *   class/id, interactive tag) — never on a prose/topic test.
 * - Layer 2 ([cleanBlocks]): promo Paragraph blocks after
 *   conversion, under the SHRUNK rules (Goldfish C-23): an
 *   invitation pattern fires only when it covers ≥ 80% of the
 *   block, the block carries no quotation marks and no narrative
 *   attribution, and the block sits at a chapter edge (first/last
 *   three blocks) or adjacent to a Layer-1-dropped element. The
 *   literal browser-chrome fingerprint "opens in a new tab" is
 *   EXEMPT from the shrink — it can never be chapter prose — but
 *   stays position-gated.
 *
 * Images are classified by [imageFurnitureClass] for the fetch
 * pass in [ExtensionChapterFetcher.downloadImages]: provably
 * furniture images (placeholder/spacer name class, or decoded
 * tiny) are never stored as illustrations and emit NO block. The
 * repeat-URL signal (C-24) NEVER fires alone — scene-break
 * divider ornaments repeat legitimately 3–10× per chapter — it
 * only upgrades a name/tiny hit to the REPEATED class.
 *
 * Circuit-breaker (C-24): if a chapter would lose more than 5%
 * of its blocks — IMAGE blocks counted as well as text blocks —
 * the chapter keeps EVERYTHING and the attempted cleaning is
 * reported instead (see [ChapterCleaningLog] and the fetcher's
 * restore pass). Every chapter's removals are counted by class
 * and recorded in [ChapterCleaningLog]: cleaning is inspectable,
 * never silent.
 */
enum class FurnitureClass {
    /** Layer 1: link/button block to an off-page destination
     * (discord.gg / discord invite paths), short text. */
    OFF_PAGE_LINK,

    /** Layer 1: share/social widget class or id, no long
     * paragraph inside. */
    WIDGET_BLOCK,

    /** Layer 1: form / button / input / nav / aside inside the
     * content root. */
    INTERACTIVE_ELEMENT,

    /** Layer 2: invitation promo paragraph under the shrunk
     * rules (≥80% coverage, no quotes, no attribution). */
    PROMO_TEXT,

    /** Layer 2: literal "opens in a new tab" fingerprint. */
    BROWSER_FINGERPRINT,

    /** Fetch pass: URL/filename in the placeholder/spacer
     * name class. */
    FURNITURE_IMAGE_NAME,

    /** Fetch pass: decoded tiny image (< 8 KB and both
     * dimensions ≤ 48 px). */
    FURNITURE_IMAGE_TINY,

    /** Fetch pass: URL repeats 3+ times in the chapter AND a
     * name/tiny co-signal fired (never fires alone, C-24). */
    FURNITURE_IMAGE_REPEATED
}

/** One chapter's E3 outcome, counted by class — the unit the
 * Diagnostics listing renders. [totalBlocks] counts text AND
 * image blocks (the pre-clean chapter's block-equivalent total);
 * [removedByClass] is what was actually removed (empty when the
 * circuit-breaker tripped — then [attemptedByClass] carries what
 * WOULD have been removed and [breakerTripped] is true). */
data class ChapterCleaningReport(
    val bookId: Long,
    val chapterKey: String,
    val totalBlocks: Int,
    val removedByClass: Map<FurnitureClass, Int>,
    val attemptedByClass: Map<FurnitureClass, Int> = emptyMap(),
    val breakerTripped: Boolean = false,
    val atMillis: Long = System.currentTimeMillis()
) {
    val removedTotal: Int get() = removedByClass.values.sum()

    /** One plain-words line for Diagnostics / problem pastes. */
    fun summaryLine(): String {
        val counts = (if (breakerTripped) attemptedByClass else removedByClass)
            .entries.filter { it.value > 0 }
            .joinToString(", ") { "${it.key.name} ×${it.value}" }
            .ifBlank { "nothing" }
        return if (breakerTripped) {
            "Chapter cleaning kept this chapter exactly as fetched " +
                "(cleaning would have removed $counts of $totalBlocks blocks, " +
                "over the 5% safety limit)."
        } else {
            "Chapter cleaning removed $counts of $totalBlocks blocks."
        }
    }
}

/**
 * The inspectable record of E3's work: a bounded, in-memory,
 * per-chapter history (oldest first), in the [DiagnosticLog]
 * shape — no persistence, no disk I/O; it dies with the process,
 * exactly like the session it describes. The Diagnostics surface
 * reads [entries] / [formatSection]; a breaker trip is ALSO
 * recorded into [DiagnosticLog] by the fetcher, so it rides the
 * existing problem-history pastes.
 */
object ChapterCleaningLog {

    data class Entry(val report: ChapterCleaningReport)

    private const val MAX_ENTRIES = 60

    private val lock = Any()
    private val buffer = ArrayDeque<Entry>()

    fun record(report: ChapterCleaningReport) {
        // Chapters cleaned with zero removals and no breaker trip
        // are not news; recording them would drown the listing.
        if (report.removedTotal == 0 && !report.breakerTripped) return
        synchronized(lock) {
            buffer.addLast(Entry(report))
            while (buffer.size > MAX_ENTRIES) buffer.removeFirst()
        }
    }

    /** Oldest first — the order a person reads a story in. */
    fun entries(): List<Entry> = synchronized(lock) { buffer.toList() }

    fun forBook(bookId: Long): List<Entry> =
        entries().filter { it.report.bookId == bookId }

    /** Pre-formatted section for a Diagnostics / problem-details
     * paste; blank when nothing was cleaned this session. */
    fun formatSection(): String {
        val all = entries()
        if (all.isEmpty()) return ""
        val lines = mutableListOf("Chapter cleaning (this session):")
        all.forEach { entry ->
            lines += "- book ${entry.report.bookId} · " +
                entry.report.summaryLine()
        }
        return lines.joinToString("\n")
    }

    /** Test suites reset it between tests (same law as
     * [DiagnosticLog.clear]). */
    fun clear() {
        synchronized(lock) { buffer.clear() }
    }
}

object ChapterFurnitureCleaner {

    // ── Layer 1 ─────────────────────────────────────────────

    /** What Layer 1 did to one fragment: removal counts by class,
     * the removed elements' block-equivalents (for the 5%
     * breaker's denominator/numerator), the image equivalents
     * inside removed elements, and the normalised texts of the
     * prose blocks that stood immediately beside a removed
     * element (Layer 2's adjacency evidence). */
    class Layer1Result(
        val counts: Map<FurnitureClass, Int>,
        val blockEquivalents: Int,
        val imageEquivalents: Int,
        val adjacentBlockTexts: Set<String>
    ) {
        companion object {
            val NONE = Layer1Result(emptyMap(), 0, 0, emptySet())
        }
    }

    private val WIDGET_TOKENS = setOf(
        "share", "social", "discord", "follow", "subscribe",
        "patreon", "novelupdates"
    )

    private val BLOCK_TAGS = setOf(
        "p", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "pre"
    )

    /**
     * Remove furniture elements from [root] (the prepared clone's
     * body). Mutates [root]; the caller keeps a pristine clone
     * for the circuit-breaker restore. An element is removed only
     * on a structural test:
     *
     * (a) a link/button block whose href host is an off-page
     *     destination class (discord.gg, or discord.com /
     *     discordapp.com invite paths) AND whose text is short
     *     (< 120 chars) — a paragraph of prose that merely links
     *     or mentions Discord keeps its prose (only the anchor
     *     itself is lifted when it stands alone);
     * (b) an element carrying a share/social widget class or id
     *     token (share, social, discord, follow, subscribe) AND
     *     containing no paragraph longer than 200 chars — a real
     *     author's note is prose-length and survives; a sanity
     *     cap (element text > 1,200 chars) keeps a mis-classed
     *     chapter wrapper out of this rule entirely;
     * (c) form / button / input / nav / aside elements inside
     *     the content root — interactive furniture, never prose.
     */
    fun stripFurniture(root: Element): Layer1Result {
        val counts = mutableMapOf<FurnitureClass, Int>()
        var blockEquiv = 0
        var imageEquiv = 0
        val adjacent = mutableSetOf<String>()

        fun isAttached(el: Element): Boolean {
            var node: org.jsoup.nodes.Node? = el
            while (node != null) {
                if (node === root) return true
                node = node.parent()
            }
            return false
        }

        fun recordNeighbours(el: Element) {
            val parent = el.parent() ?: return
            val siblings = parent.children()
            val index = siblings.indexOf(el)
            for (i in listOf(index - 1, index + 1)) {
                val sib = siblings.getOrNull(i) ?: continue
                if (sib.tagName() in BLOCK_TAGS) {
                    val text = normaliseText(sib.text())
                    if (text.isNotEmpty()) adjacent += text
                }
            }
        }

        fun remove(el: Element, kind: FurnitureClass) {
            if (!isAttached(el)) return
            recordNeighbours(el)
            blockEquiv += blockEquivalentsOf(el)
            imageEquiv += el.select("img").size +
                if (el.tagName() == "img") 1 else 0
            counts[kind] = (counts[kind] ?: 0) + 1
            el.remove()
        }

        // (c) Interactive furniture first — a form or nav can
        // CONTAIN widget-classed children, and the outer removal
        // is the honest count.
        for (el in root.select("form, button, input, nav, aside")) {
            remove(el, FurnitureClass.INTERACTIVE_ELEMENT)
        }

        // (b) Widget class/id blocks.
        for (el in root.select("*")) {
            if (el === root) continue
            if (!isAttached(el)) continue
            if (!hasWidgetToken(el)) continue
            if (el.text().length > MAX_WIDGET_ELEMENT_CHARS) continue
            val hasLongParagraph = el.select("p").any {
                it.text().length > MAX_WIDGET_PARAGRAPH_CHARS
            }
            if (hasLongParagraph) continue
            remove(el, FurnitureClass.WIDGET_BLOCK)
        }

        // (a) Off-page link blocks: first whole blocks that are
        // nothing but the off-page link, then lone anchors.
        val blockCandidates = root.select("div, li, section, span, p, td")
        for (el in blockCandidates) {
            if (!isAttached(el)) continue
            val text = el.text()
            if (text.length >= MAX_LINK_BLOCK_CHARS) continue
            val anchors = el.select("a")
            if (anchors.isEmpty()) continue
            if (!anchors.all { isOffPageHref(it.absUrl("href")) }) continue
            val anchorTextLength = anchors.sumOf { it.text().length }
            // The block must BE the link widget: at least 80% of
            // its visible text is the anchors' own text.
            if (anchorTextLength * 5 < text.length * 4) continue
            remove(el, FurnitureClass.OFF_PAGE_LINK)
        }
        for (el in root.select("a")) {
            if (!isAttached(el)) continue
            if (!isOffPageHref(el.absUrl("href"))) continue
            if (el.text().length >= MAX_LINK_BLOCK_CHARS) continue
            // An anchor standing alone in a one-link paragraph
            // takes the paragraph with it; an anchor inside real
            // prose is lifted alone and the prose stays.
            val parent = el.parent()
            if (parent != null && parent.tagName() in
                setOf("p", "span", "div", "li") &&
                parent.select("a").size == 1 &&
                parent.text() == el.text()
            ) {
                remove(parent, FurnitureClass.OFF_PAGE_LINK)
            } else {
                // Inline anchor: no block-equivalent (its
                // paragraph survives), counted by class only.
                counts[FurnitureClass.OFF_PAGE_LINK] =
                    (counts[FurnitureClass.OFF_PAGE_LINK] ?: 0) + 1
                el.remove()
            }
        }

        return Layer1Result(counts, blockEquiv, imageEquiv, adjacent)
    }

    /** Block-equivalents of an element about to be removed:
     * itself plus descendants that would have converted to
     * blocks (paragraphs, headings, quotes, pre). An element with
     * none of those still counts once when it carries visible
     * text of its own — it occupied a block's place. */
    private fun blockEquivalentsOf(el: Element): Int {
        var count = el.select("p, h1, h2, h3, h4, h5, h6, blockquote, pre").size
        if (el.tagName() in BLOCK_TAGS) count += 1
        if (count == 0 && el.text().isNotBlank()) count = 1
        return count
    }

    private fun hasWidgetToken(el: Element): Boolean {
        val tokens = mutableSetOf<String>()
        el.classNames().forEach { className ->
            className.lowercase().split(Regex("[^a-z0-9]+"))
                .filter { it.isNotEmpty() }.forEach { tokens += it }
        }
        el.id().lowercase().split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }.forEach { tokens += it }
        return tokens.any { it in WIDGET_TOKENS }
    }

    /** The off-page destination classes: discord.gg outright, or
     * a discord.com / discordapp.com INVITE path. A plain link to
     * discord.com's homepage is not an invite widget. */
    internal fun isOffPageHref(href: String): Boolean {
        if (href.isBlank()) return false
        val uri = runCatching { URI(href) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return when {
            host == "discord.gg" -> true
            host == "discord.com" || host == "www.discord.com" ||
                host == "discordapp.com" || host == "www.discordapp.com" ->
                (uri.path ?: "").startsWith("/invite")
            // 1.9.2 promo destinations: Patreon /
            // NovelUpdates links inside chapter text are
            // furniture, never prose (short-block and
            // 80%-link guards above still apply).
            host == "patreon.com" || host == "www.patreon.com" ||
                host == "novelupdates.com" ||
                host == "www.novelupdates.com" -> true
            else -> false
        }
    }

    // ── Image classification (fetch pass) ───────────────────

    private val PLACEHOLDER_NAME_TOKENS = setOf(
        "blank", "spacer", "placeholder", "loading", "transparent", "1x1",
        // 1.9.2: site logo images in chapter text.
        "logo"
    )

    /**
     * Classify one fetched image. Returns the furniture class
     * when the image is PROVABLY furniture, else null (a genuine
     * illustration — untouched):
     *
     * - the URL/filename is in the placeholder/spacer name class
     *   (a short stem — at most two tokens — carrying one of
     *   blank / spacer / placeholder / loading / transparent /
     *   1x1), or
     * - the decoded size is tiny: [byteSize] < 8 KB AND both
     *   decoded dimensions ≤ 48 px (an undecodable payload has no
     *   proven dimensions and is NOT tiny — it stays genuine).
     *
     * C-24: [occurrences] (the URL's repeat count in this
     * chapter) NEVER fires alone — divider ornaments repeat
     * legitimately. At 3+ repeats WITH a name/tiny co-signal the
     * hit is reported as [FurnitureClass.FURNITURE_IMAGE_REPEATED]
     * so the repeat evidence is visible in the counts.
     */
    fun imageFurnitureClass(
        url: String,
        byteSize: Int? = null,
        width: Int? = null,
        height: Int? = null,
        occurrences: Int = 1
    ): FurnitureClass? {
        val nameHit = hasPlaceholderName(url)
        val tinyHit = byteSize != null && width != null && height != null &&
            byteSize < TINY_MAX_BYTES &&
            width <= TINY_MAX_DIMENSION_PX && height <= TINY_MAX_DIMENSION_PX
        if (!nameHit && !tinyHit) return null
        return when {
            occurrences >= REPEAT_CO_SIGNAL_MIN ->
                FurnitureClass.FURNITURE_IMAGE_REPEATED
            nameHit -> FurnitureClass.FURNITURE_IMAGE_NAME
            else -> FurnitureClass.FURNITURE_IMAGE_TINY
        }
    }

    /** The placeholder/spacer NAME class alone (the pre-fetch
     * test — no bytes exist yet). The filename stem must be
     * short (≤ 2 tokens): "placeholder.png" and "loading.gif"
     * are furniture names; a real chapter file that merely
     * CONTAINS a class word in a longer name
     * ("loading-screen-chapter1.jpg") is not convicted by its
     * name alone. */
    fun hasPlaceholderName(url: String): Boolean {
        val path = runCatching { URI(url).path }.getOrNull()
            ?: url.substringBefore('?').substringBefore('#')
        val fileName = path.substringAfterLast('/').lowercase()
        if (fileName.isBlank()) return false
        val stem = fileName.substringBeforeLast('.', fileName)
        val tokens = stem.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty() || tokens.size > 2) return false
        return tokens.any { it in PLACEHOLDER_NAME_TOKENS }
    }

    // ── Layer 2 ─────────────────────────────────────────────

    /** Invitation patterns, each defined to consume the rest of
     * its sentence — the coverage test below then measures how
     * much of the BLOCK the promo span covers. These classes are
     * topic-shaped, which is exactly why C-23 shrunk them: they
     * may only fire at ≥ 80% coverage, with no quotation marks
     * and no narrative attribution in the block. */
    private val INVITATION_PATTERNS: List<Regex> = listOf(
        // join … discord
        Regex("""join\b[^.!?]*\bdiscord\b[^.!?]*""", RegexOption.IGNORE_CASE),
        // follow us …
        Regex("""follow\s+us\b[^.!?]*""", RegexOption.IGNORE_CASE),
        // support / back / subscribe … patreon / ko-fi
        Regex(
            """(support|back|subscribe)\b[^.!?]*\b(patreon|ko-fi)\b[^.!?]*""",
            RegexOption.IGNORE_CASE
        ),
        // … on patreon (e.g. "find us on Patreon")
        Regex(
            """\b(find|follow|join|support|read)\b[^.!?]*\bon\s+patreon\b[^.!?]*""",
            RegexOption.IGNORE_CASE
        ),
        // read more at …
        Regex("""read\s+more\s+at\b[^.!?]*""", RegexOption.IGNORE_CASE),
        // 1.9.2: … novelupdates / patreon promo lines
        Regex(
            """\b(find|follow|join|support|read|check)\b[^.!?]*\b(novelupdates|patreon)\b[^.!?]*""",
            RegexOption.IGNORE_CASE
        )
    )

    /** Speech/narrative attribution verbs — a block carrying one
     * is narration or dialogue ABOUT the words, not the promo
     * itself, and the shrunk invitation classes never fire. */
    private val ATTRIBUTION_PATTERN = Regex(
        """\b(said|asked|replied|whispered|shouted|murmured|muttered|""" +
            """exclaimed|answered|added|continued|cried|snapped|growled|""" +
            """hissed|sighed|declared|insisted|warned)\b""",
        RegexOption.IGNORE_CASE
    )

    private val QUOTE_CHARS = setOf(
        '"', '“', '”', '‘', '’', '«', '»'
    )

    /** The literal browser-chrome fingerprint (C-23 exempt from
     * the shrink): scraped widget text, never chapter prose. */
    private const val FINGERPRINT = "opens in a new tab"

    class BlockOutcome(
        val content: ChapterContent,
        /** Layer-2 counts actually applied (empty on a trip). */
        val counts: Map<FurnitureClass, Int>,
        /** Layer-2 counts that WOULD have applied, on a trip. */
        val attemptedCounts: Map<FurnitureClass, Int>,
        val breakerTripped: Boolean,
        /** Pre-clean block total: text + image blocks, including
         * Layer-1 and skipped-image equivalents (C-24). */
        val totalBlocks: Int,
        /** Everything E3 removed (or attempted) across layers. */
        val removedTotal: Int
    )

    /**
     * Layer 2 + the circuit-breaker, over converted [content].
     * [layer1] carries Layer 1's counts/equivalents (or
     * [Layer1Result.NONE] on roads with no fragment stage);
     * [furnitureImageCounts] carries the fetch pass's skipped
     * furniture images by class.
     *
     * The breaker counts IMAGE blocks as well as text blocks
     * (C-24): the pre-clean total is the converted blocks PLUS
     * Layer-1 block-equivalents PLUS Layer-1 image-equivalents
     * PLUS skipped furniture images; the removed total is those
     * same equivalents PLUS the Layer-2 candidates. Over 5% →
     * [BlockOutcome.breakerTripped] and the content is returned
     * UNCHANGED from this layer — the caller restores Layer 1 /
     * the image pass from its pristine clone so the chapter
     * keeps EVERYTHING.
     */
    fun cleanBlocks(
        content: ChapterContent,
        layer1: Layer1Result = Layer1Result.NONE,
        furnitureImageCounts: Map<FurnitureClass, Int> = emptyMap()
    ): BlockOutcome {
        val blocks = content.blocks
        val furnitureImages = furnitureImageCounts.values.sum()
        val totalBlocks = blocks.size + layer1.blockEquivalents +
            layer1.imageEquivalents + furnitureImages
        // The breaker's numerator counts block-EQUIVALENTS, not
        // removed elements: one widget element can hold several
        // paragraphs, and the breaker must see all of them.
        val layer1Removed = layer1.blockEquivalents +
            layer1.imageEquivalents

        val candidates = mutableMapOf<Int, FurnitureClass>()
        blocks.forEachIndexed { index, block ->
            if (block !is ChapterBlock.Paragraph) return@forEachIndexed
            val atEdge = index < EDGE_BLOCKS ||
                index >= blocks.size - EDGE_BLOCKS
            val adjacent = layer1.adjacentBlockTexts.isNotEmpty() &&
                normaliseText(block.text) in layer1.adjacentBlockTexts
            if (!atEdge && !adjacent) return@forEachIndexed
            val text = block.text.trim()
            if (text.contains(FINGERPRINT, ignoreCase = true)) {
                candidates[index] = FurnitureClass.BROWSER_FINGERPRINT
                return@forEachIndexed
            }
            if (isShrunkPromo(text)) {
                candidates[index] = FurnitureClass.PROMO_TEXT
            }
        }

        val layer2Counts = candidates.values.groupingBy { it }.eachCount()
        val removedTotal = layer1Removed + furnitureImages + candidates.size
        val tripped = totalBlocks > 0 && removedTotal * 20 > totalBlocks
        if (tripped) {
            return BlockOutcome(
                content = content,
                counts = emptyMap(),
                attemptedCounts = layer2Counts,
                breakerTripped = true,
                totalBlocks = totalBlocks,
                removedTotal = removedTotal
            )
        }
        if (candidates.isEmpty()) {
            return BlockOutcome(
                content = content,
                counts = emptyMap(),
                attemptedCounts = emptyMap(),
                breakerTripped = false,
                totalBlocks = totalBlocks,
                removedTotal = removedTotal
            )
        }
        val kept = blocks.filterIndexed { index, _ -> index !in candidates }
        return BlockOutcome(
            content = ChapterContent(kept, content.mediaOverlay, content.pages),
            counts = layer2Counts,
            attemptedCounts = emptyMap(),
            breakerTripped = false,
            totalBlocks = totalBlocks,
            removedTotal = removedTotal
        )
    }

    /** The C-23 shrunk invitation test: short block, an
     * invitation pattern covering ≥ 80% of the block's text, no
     * quotation marks, no narrative attribution. Invitation or
     * topic phrases alone NEVER kill a block. */
    internal fun isShrunkPromo(text: String): Boolean {
        if (text.isEmpty() || text.length >= MAX_PROMO_BLOCK_CHARS) return false
        if (text.any { it in QUOTE_CHARS }) return false
        if (ATTRIBUTION_PATTERN.containsMatchIn(text)) return false
        var covered = 0
        for (pattern in INVITATION_PATTERNS) {
            for (match in pattern.findAll(text)) {
                covered += match.value.length
            }
        }
        if (covered == 0) return false
        // ≥ 80% coverage: covered / length ≥ 4/5.
        return covered * 5 >= text.length * 4
    }

    internal fun normaliseText(text: String): String =
        text.lowercase().replace(Regex("\\s+"), " ").trim().take(200)

    // ── Numbers ─────────────────────────────────────────────

    /** Layer 1(a): a link block's text ceiling. */
    private const val MAX_LINK_BLOCK_CHARS = 120

    /** Layer 1(b): a widget may contain no paragraph longer
     * than this, and (sanity cap) no more total text than this. */
    private const val MAX_WIDGET_PARAGRAPH_CHARS = 200
    private const val MAX_WIDGET_ELEMENT_CHARS = 1_200

    /** Layer 2: promo blocks are short; the fingerprint class
     * is exempt from this ceiling's shrink companions but the
     * position gate still applies to it. */
    private const val MAX_PROMO_BLOCK_CHARS = 160

    /** Layer 2: promos live in the first / last this many
     * blocks (or beside a dropped furniture element). */
    private const val EDGE_BLOCKS = 3

    /** Image rule: decoded-tiny thresholds. */
    private const val TINY_MAX_BYTES = 8 * 1024
    private const val TINY_MAX_DIMENSION_PX = 48

    /** Image rule: repeats at or above this count may act as a
     * co-signal (never alone, C-24). */
    private const val REPEAT_CO_SIGNAL_MIN = 3
}
