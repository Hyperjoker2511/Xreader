package app.xreader.data.extension
import app.xreader.core.error.AppResult
import app.xreader.domain.content.ChapterContent
import app.xreader.domain.content.ChapterPage
import app.xreader.domain.content.ChapterPages
import app.xreader.extensionapi.Source
import app.xreader.extensionapi.SourceBook
import app.xreader.extensionapi.SourceBookPage
import app.xreader.extensionapi.SourceChapter
import app.xreader.extensionapi.SourceChapterContent
import app.xreader.extensionapi.SourceContext
import app.xreader.extensionapi.SourceException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import java.net.URLEncoder

// Code map: Chapter number extraction and chapter-order detection, split verbatim from DeclarativeSource.kt. Owns: parsing chapter numbers from titles/URLs, newest-first list detection. Must never break: null when no number, descending verdict thresholds.

/** Chapter-number extraction shared by the engine, the failover
 * matcher and link inference: "Chapter 10.5", "Ch. 3", "第12章",
 * a bare leading "12." — null when there's no number to find. */
object ChapterNumbers {
    private val patterns = listOf(
        Regex("(?i)chapter\\s*(\\d+(?:\\.\\d+)?)"),
        Regex("(?i)\\bch\\.?\\s*(\\d+(?:\\.\\d+)?)"),
        Regex("(?i)episode\\s*(\\d+(?:\\.\\d+)?)"),
        Regex("第\\s*(\\d+)\\s*[章话話节節回]"),
        Regex("^\\s*(\\d+(?:\\.\\d+)?)\\s*[.:\\-]"),
        // v1.3.2: the number-first house style — "760 chapter"
        // (Novelight). The word must follow the number, so a
        // rating-led title ("5.0 The Star-Painting Genius")
        // never parses.
        Regex("(?i)^\\s*(\\d+(?:\\.\\d+)?)\\s+chapter\\b")
    )

    fun parse(name: String): Float? {
        for (pattern in patterns) {
            pattern.find(name)?.let { return it.groupValues[1].toFloatOrNull() }
        }
        return null
    }

    // ── v1.3.2 (items 78/79/80): slug-shaped names ─────────────
    // Chapter URLs and some sites' row text name chapters in
    // slug form — "chapter-156-totally-awful", "ch-12",
    // "episode-3-part-1". The word patterns above all demand
    // whitespace (or a word boundary the hyphen defeats), so a
    // slug-named list parsed to NO numbers at all: the
    // strongly-descending detector went blind, a newest-first
    // list was stored as-is, and the reader — labelling by
    // position — opened chapter 158 under a "Chapter 1" label.
    private val slugPatterns = listOf(
        Regex("(?i)(?:^|[-_])chapter[-_](\\d+(?:\\.\\d+)?)(?:[-_]|$)"),
        Regex("(?i)(?:^|[-_])ch[-_](\\d+(?:\\.\\d+)?)(?:[-_]|$)"),
        Regex("(?i)(?:^|[-_])episode[-_](\\d+(?:\\.\\d+)?)(?:[-_]|$)")
    )

    /** The number inside a slug-shaped name or URL tail
     * ("chapter-156-totally-awful" → 156). Null when the text
     * is not slug-shaped chapter naming. */
    fun parseSlug(text: String): Float? {
        for (pattern in slugPatterns) {
            pattern.find(text)?.let { return it.groupValues[1].toFloatOrNull() }
        }
        return null
    }

    /** The number a chapter URL itself carries: its last path
     * segment read as a name, then as a slug, then as a bare
     * number ("…/chapter-214", "…/214", "…/chapter/214").
     * Null when the URL carries no chapter number. */
    fun parseFromUrl(url: String): Float? {
        val path = url.substringBefore('?').substringBefore('#')
        val segments = path.split('/').filter { it.isNotBlank() }
        val tail = segments.lastOrNull() ?: return null
        return parse(tail) ?: parseSlug(tail) ?: tail.toFloatOrNull()
            ?: segments.getOrNull(segments.lastIndex - 1)
                ?.takeIf { prev ->
                    prev.equals("chapter", ignoreCase = true) ||
                        prev.equals("ch", ignoreCase = true)
                }?.let { tail.toFloatOrNull() }
    }

    /** Any number a chapter row carries, name first, then
     * slug-shaped name, then its URL — the identity number
     * the merge, the ordering and the reader all key on. */
    fun parseAny(name: String, url: String): Float? =
        parse(name) ?: parseSlug(name) ?: parseFromUrl(url)

    /** The number for ORDERING a list: the name's own number,
     * or a slug-shaped number in the name or URL — but never a
     * bare numeric URL tail. A bare tail is as often a
     * database id as a chapter number (Novelight's
     * …/chapter/346374 is chapter 760), and one list mixing
     * name numbers with id numbers sorts into nonsense:
     * v1.3.2's first gate run caught exactly that — the
     * Novelight list "sorted" by id interleaved its fragments.
     * A list whose numbers live only in bare tails keeps its
     * site order instead (the fallback finishing). */
    fun parseForOrder(name: String, url: String): Float? {
        parse(name)?.let { return it }
        parseSlug(name)?.let { return it }
        val path = url.substringBefore('?').substringBefore('#')
        val segments = path.split('/').filter { it.isNotBlank() }
        val tail = segments.lastOrNull() ?: return null
        parse(tail)?.let { return it }
        parseSlug(tail)?.let { return it }
        val prev = segments.getOrNull(segments.lastIndex - 1)
        if (prev != null &&
            (prev.equals("chapter", ignoreCase = true) ||
                prev.equals("ch", ignoreCase = true))
        ) {
            return tail.toFloatOrNull()
        }
        return null
    }
}

/**
 * v1.1.2: the reading-order trend test. A finished chapter
 * list is STRONGLY DESCENDING when its chapter numbers —
 * read from the chapter names, or from the chapter URLs'
 * tails when a name carries none — fall overall: the first
 * number exceeds the last AND at least four fifths of the
 * adjacent steps go down. The bar is set so real reading
 * orders can never trip it: ascending lists have almost no
 * descending steps; per-volume numbering restarts produce
 * one descending step per volume; specials (10.5) sit
 * between their neighbours. Only a list that was captured
 * newest-first and never flipped looks like this — and such
 * a list stored as-is turns the whole book upside down
 * (chapter 1 at the last index, progress reading ~97% for a
 * book just opened). Too few numbered rows to judge (under
 * three, or under a quarter of the list) is not a verdict.
 */
object ChapterOrder {

    fun isStronglyDescending(rows: List<SourceChapter>): Boolean {
        val numbers = rows.mapNotNull { row ->
            row.number ?: hrefTailNumber(row.id)
        }
        if (numbers.size < 3) return false
        if (numbers.size < (rows.size + 3) / 4) return false
        if (numbers.first() <= numbers.last()) return false
        var descending = 0
        var steps = 0
        for (i in 0 until numbers.lastIndex) {
            steps++
            if (numbers[i] > numbers[i + 1]) descending++
        }
        return steps > 0 && descending * 5 >= steps * 4
    }

    /** The chapter number a chapter URL's tail carries, when
     * it carries one ("…/series/x/214", "…/chapter-214") —
     * the shape chapter links take on sites whose row text
     * shows only a date. v1.3.2: slug tails parse too
     * ("chapter-214-a-title" → 214) via [ChapterNumbers]. */
    private fun hrefTailNumber(id: String): Float? =
        ChapterNumbers.parseFromUrl(id)
}
