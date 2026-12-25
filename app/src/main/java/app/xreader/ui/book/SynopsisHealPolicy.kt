package app.xreader.ui.book

import app.xreader.data.db.SourceType

/**
 * 1.9.11 (owner: BrightNovel details, no synopsis):
 * a source book whose stored description is blank but
 * whose chapters already landed never re-fetched its
 * details on open — openBook returns the stored row and
 * the page auto-loads only when chapters are empty — so
 * a blank synopsis (BrightNovel's payload-carrier miss)
 * stayed blank forever until a manual Refresh. The page
 * now heals itself: ONE details-carrying refresh per
 * book per process when the synopsis is blank. A book
 * whose site truly has no synopsis pays that one fetch
 * per process, never a loop.
 */
object SynopsisHealPolicy {

    private val attempted = mutableSetOf<Long>()

    /** Pure decision, unit-pinned: heal only a source
     * book with a blank synopsis and chapters already on
     * the page (the empty-chapters road already loads). */
    fun shouldHeal(
        sourceType: SourceType,
        description: String,
        chapterCount: Int
    ): Boolean =
        sourceType == SourceType.EXTENSION &&
            description.isBlank() &&
            chapterCount > 0

    /** Once per book per process. */
    @Synchronized
    fun claim(bookId: Long): Boolean = attempted.add(bookId)

    @Synchronized
    fun resetForTest() {
        attempted.clear()
    }
}
