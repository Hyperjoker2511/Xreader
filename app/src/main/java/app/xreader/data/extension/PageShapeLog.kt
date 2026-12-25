package app.xreader.data.extension

import java.util.concurrent.ConcurrentHashMap

/**
 * v1.3.4 (T4): the PAGE-SHAPE record — what a fetch actually
 * received, kept per source so the next wall variant (or
 * mirror answer, or DNS death) is DATA on the source's
 * diagnostics (Repair) screen instead of a guess.
 *
 * Recorded by the fetch layer for every GET, rendered or
 * static: the HTTP status (null when no response arrived),
 * the page title, the challenge-marker hits, the host that
 * actually answered (a mirror shows itself here), and the
 * transport error's plain marker when there was one. The
 * catalogue layer adds the extracted-row count when a
 * listing comes back empty — the exact evidence the
 * BrightNovel class of failure was missing.
 *
 * REDACTED by construction: no bodies, no headers, no
 * cookies, no credentials — shape only. In-memory (the
 * current session's evidence) and mirrored into
 * [DiagnosticLog] for the shareable problem report.
 */
data class PageShape(
    val sessionKey: String,
    val status: Int? = null,
    val title: String? = null,
    val markers: List<String> = emptyList(),
    val rows: Int? = null,
    val host: String = "",
    val errorMarker: String? = null,
    val atMs: Long = 0L,
    /** 1.9.13 (AsiaNovel evidence): shape counts only —
     * how big the received page was and how many anchors
     * it carried. Together with [rows] they separate
     * "challenge page returned as empty" from "real
     * page, extraction read zero" from "JS shell" on
     * the device, where the wall legs can actually be
     * proven. No body, no URLs, no values. */
    val bodyBytes: Int? = null,
    val anchorCount: Int? = null,
    /** 1.9.14: SiteCheck.isChallengePage on the received
     * body — structural proof, unlike [markers] which are
     * cheap substrings a content page can also carry. */
    val structuralChallenge: Boolean = false
) {
    /** 1.9.13: the page-shape classification — one word
     * for what the fetch actually received, so a
     * zero-row catalogue names its own cause class in
     * the problem report instead of a selector guess. */
    fun classification(): String = when {
        errorMarker != null || status == null -> "no-answer"
        structuralChallenge -> "challenge"
        status >= 400 -> "http-error"
        rows != null && rows > 0 -> "content"
        rows == 0 && (anchorCount ?: 0) > 20 ->
            "content-zero-rows"
        rows == 0 && (bodyBytes ?: Int.MAX_VALUE) < 20_000 ->
            "shell-or-empty"
        rows == 0 -> "zero-rows"
        else -> "unjudged"
    }

    /** One plain line for the diagnostics screen. */
    fun summary(): String = buildString {
        append("Last page received: ")
        append(status?.let { "HTTP $it" } ?: "no answer")
        append(" · shape: ${classification()}")
        title?.takeIf { it.isNotBlank() }?.let { append(" · “$it”") }
        if (markers.isNotEmpty()) {
            append(" · markers: ${markers.joinToString(", ")}")
        }
        rows?.let { append(" · $it rows read") }
        bodyBytes?.let { append(" · $it bytes") }
        anchorCount?.let { append(" · $it anchors") }
        if (host.isNotBlank()) append(" · from $host")
        errorMarker?.let { append(" · $it") }
    }
}

object PageShapeLog {

    private val bySession = ConcurrentHashMap<String, PageShape>()

    /** The newest shape wins per field: a fetch record sets
     * the transport fields; a catalogue note adds its row
     * count to the record its own fetch just made. */
    fun record(shape: PageShape) {
        bySession.merge(shape.sessionKey, shape) { old, new ->
            new.copy(rows = new.rows ?: old.rows)
        }
        // Only NOTABLE shapes enter the shared diagnostic log
        // (it is capped and user-shareable): a wall, an error,
        // a non-answer. Healthy fetches stay in-memory only.
        val notable = shape.errorMarker != null ||
            shape.markers.isNotEmpty() ||
            (shape.status ?: 0) >= 400 || shape.status == null
        if (notable) {
            DiagnosticLog.record("page-shape", shape.summary(), shape.sessionKey)
        }
    }

    /** Attach an extracted-row count to the session's last
     * fetch record (the catalogue's empty-listing note).
     * 1.9.13: a ZERO-row note is notable evidence — it
     * enters the shareable diagnostic log with its
     * classification (challenge / shell-or-empty /
     * content-zero-rows), the device fact the next fix
     * must be built on. */
    fun noteRows(sessionKey: String, rows: Int) {
        val old = bySession[sessionKey] ?: PageShape(
            sessionKey = sessionKey, atMs = System.currentTimeMillis()
        )
        val noted = old.copy(rows = rows)
        bySession[sessionKey] = noted
        if (rows == 0) {
            DiagnosticLog.record(
                "page-shape", noted.summary(), sessionKey
            )
        }
    }

    /** 1.9.13: anchor count of a received body — a cheap
     * substring count, shape only (no hrefs read). */
    fun anchorCountIn(body: String): Int {
        var count = 0
        var index = body.indexOf("<a ", ignoreCase = true)
        while (index >= 0) {
            count++
            index = body.indexOf("<a ", index + 3, ignoreCase = true)
        }
        return count
    }

    fun lastFor(sessionKey: String): PageShape? = bySession[sessionKey]

    fun clearForTests() = bySession.clear()

    /** The challenge markers a body carries, by name — the
     * same phrases/markup [SiteCheck] judges by, listed for
     * the diagnostics instead of re-derived there. */
    fun markersIn(body: String): List<String> {
        val text = body.lowercase()
        val found = mutableListOf<String>()
        for (phrase in listOf(
            "just a moment", "checking your browser",
            "verify you are human", "are you a robot",
            "attention required"
        )) {
            if (phrase in text) found += phrase
        }
        if ("cf-turnstile" in text) found += "cf-turnstile"
        if ("challenge-form" in text) found += "challenge-form"
        if ("challenges.cloudflare" in text) found += "challenges.cloudflare"
        return found
    }

    /** A page's <title>, trimmed and capped — shape, not content. */
    fun titleOf(body: String): String? {
        val match = Regex("(?is)<title[^>]*>(.*?)</title>").find(body)
            ?: return null
        return match.groupValues[1].replace(Regex("\\s+"), " ")
            .trim().take(120).ifBlank { null }
    }
}
