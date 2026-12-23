package app.xreader.data.migration

/**
 * The one shape every importer in the Migration Studio produces
 * (Phase 6): a library list with per-book read state, in plain
 * Kotlin, whoever the source app was. The apply step
 * ([MigrationService]) only ever sees this model, so a new backup
 * format is a new parser, never new import logic.
 */
data class MigratedChapter(
    val name: String,
    val url: String,
    val read: Boolean = false,
    val number: Float? = null,
    /** The source app's own ordering, when it records one. */
    val sourceOrder: Long? = null
)

data class MigratedBook(
    val title: String,
    val author: String = "",
    val description: String = "",
    /** Display name of the source in the old app ("" when unknown). */
    val sourceName: String = "",
    /** The old app's numeric source id (Mihon), when it has one. */
    val sourceId: Long? = null,
    /** The book's address on its source — becomes the remote id. */
    val url: String = "",
    val thumbnailUrl: String? = null,
    /** Mihon status code (1 ongoing, 2 completed, …), when known. */
    val status: Int? = null,
    val chapters: List<MigratedChapter> = emptyList(),
    val categoryNames: List<String> = emptyList(),
    /** Patch 3: total chapters the old app knew, when the
     * backup carries no chapter list (QuickNovel/NeoQN). */
    val totalChapters: Int = 0,
    /** Patch 3: 0-based index of the last chapter read, when
     * the backup records a position but no chapter list. */
    val lastReadChapterIndex: Int? = null,
    /** Patch 3: reading status name (ReadingStatus), when the
     * old app recorded one. Applied only where Xreader has
     * none yet — never overwrites the reader's own status. */
    val readingStatus: String? = null,
    /** Patch 3: false for history-only entries — reading adds
     * History, not Library (the library is explicit-only). */
    val inLibrary: Boolean = true,
    /** Patch 3: the old app's tags for this book. */
    val tags: List<String> = emptyList(),
    /** Patch 3: when the old app last recorded this book
     * (history order), epoch millis; 0 = unknown. */
    val lastRecordedAt: Long = 0L
)

data class MigratedLibrary(
    /** Plain-words name of the format that was read. */
    val formatName: String,
    val books: List<MigratedBook> = emptyList(),
    /** Every category/shelf name the backup carried. Patch 3:
     * these become real shelves where the apply step has a
     * shelf store; otherwise they are reported, never dropped
     * silently (PLAN §8). */
    val categories: List<String> = emptyList(),
    /** Patch 3: titles that were in the old app's History
     * (a subset of [books], flagged inLibrary=false when they
     * were never bookmarked). History records are written for
     * these where matchable. */
    val historyTitles: List<String> = emptyList(),
    /** Patch 3: allowlisted settings read from the backup, as
     * plain key→value lines (see MigrationSettings). Nothing
     * outside the allowlist is ever carried, and the preview
     * names them before anything is applied. */
    val settings: Map<String, String> = emptyMap()
)
