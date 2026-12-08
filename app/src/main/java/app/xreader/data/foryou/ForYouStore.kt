package app.xreader.data.foryou

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * D1 (Dec-7 update, Goldfish C-18): the persisted per-source
 * Popular snapshot the Explore For You pool rides.
 *
 * There is NO catalogue cache in this app — SourceCatalogViewModel
 * fetches live per visit — so the pool owns this small store
 * instead: one JSON file per source under filesDir/foryou/,
 * written by [app.xreader.data.foryou.ForYouPoolService] when a
 * source's Popular page is fetched, read back on every Explore
 * open. File-based on purpose: no Room entity, no DB migration —
 * a snapshot is a cache, and a cache that vanishes costs a
 * re-fetch, never data.
 *
 * Staleness rule: a snapshot is STALE when it is absent or older
 * than [STALE_AFTER_MS]. Only stale sources are re-fetched, and
 * only when Explore (or a book page) asks the pool to load. A
 * failed fetch keeps the last snapshot on disk untouched — the
 * pool falls back to it; a source with no snapshot at all is
 * skipped for this round and named in the pool note.
 */
@Serializable
data class SnapshotBook(
    /** The source's own id for this book (usually its URL) —
     * the remote identity exclusion keys on (C-19). */
    val remoteId: String,
    val title: String,
    val author: String? = null,
    val coverUrl: String? = null,
    /** The listing's own kind evidence ("TEXT" / "MANGA" / null). */
    val kind: String? = null,
    /** Canonical tag slugs inferred on-device from the book's
     * own description (TagRegistry synopsis rules — the same
     * INFERRED evidence the book page's tag suggestions use).
     * Empty when no description could be read: the book stays
     * in the pool count but cannot rank into a tag row. */
    val tagSlugs: List<String> = emptyList()
)

@Serializable
data class SourceSnapshot(
    val extensionId: Long,
    val sourceId: String,
    val sourceName: String,
    /** The source's media kind at fetch time ("TEXT" / "MANGA")
     * — Explore's Novels | Manga side filters on it. */
    val mediaKind: String = "TEXT",
    val fetchedAtMillis: Long,
    val books: List<SnapshotBook> = emptyList(),
    /** Code 142 (Item 3): which listing this snapshot holds —
     * "POPULAR" (the default; every pre-142 file decodes
     * unchanged) or "LATEST" (the Novels feed's per-source
     * latest listing). Snapshot identity is the triple
     * (extensionId, sourceId, listing) everywhere. */
    val listing: String = "POPULAR"
)

class ForYouStore(private val dir: File) {

    private val json = Json { ignoreUnknownKeys = true }

    /** Every snapshot currently on disk. A file that fails to
     * decode is skipped (it costs one re-fetch, never a crash). */
    fun loadAll(): List<SourceSnapshot> {
        val files = dir.listFiles { f ->
            f.isFile && f.name.endsWith(".json")
        } ?: return emptyList()
        return files.mapNotNull { file ->
            runCatching {
                json.decodeFromString<SourceSnapshot>(
                    file.readText(Charsets.UTF_8)
                )
            }.getOrNull()
        }
    }

    fun load(
        extensionId: Long,
        sourceId: String,
        listing: String = "POPULAR"
    ): SourceSnapshot? =
        runCatching {
            val file = fileFor(extensionId, sourceId, listing)
            if (!file.isFile) {
                null
            } else {
                json.decodeFromString<SourceSnapshot>(
                    file.readText(Charsets.UTF_8)
                )
            }
        }.getOrNull()

    /** Atomic-enough write: tmp file + rename, so a killed
     * write never leaves a torn snapshot behind. */
    fun save(snapshot: SourceSnapshot) {
        runCatching {
            dir.mkdirs()
            val target = fileFor(
                snapshot.extensionId, snapshot.sourceId, snapshot.listing
            )
            val tmp = File(dir, target.name + ".tmp")
            tmp.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun isStale(
        snapshot: SourceSnapshot?,
        nowMillis: Long
    ): Boolean =
        snapshot == null ||
            nowMillis - snapshot.fetchedAtMillis > STALE_AFTER_MS

    /** File name from a hash of the identity — source ids are
     * URLs and names on some packages, never safe file names.
     * Code 142 (Item 3, correction 3): POPULAR keeps the EXACT
     * pre-142 hash input ("$extensionId|$sourceId") and so its
     * exact file name — no existing snapshot is orphaned;
     * LATEST hashes "$extensionId|$sourceId|LATEST". */
    private fun fileFor(
        extensionId: Long,
        sourceId: String,
        listing: String = "POPULAR"
    ): File {
        val hashInput = if (listing == "LATEST") {
            "$extensionId|$sourceId|LATEST"
        } else {
            "$extensionId|$sourceId"
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(hashInput.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return File(dir, "src-${hex.take(24)}.json")
    }

    companion object {
        /** One day: Popular lists move slowly, and the pool is a
         * discovery surface, not a news feed. */
        const val STALE_AFTER_MS: Long = 24L * 60L * 60L * 1000L
    }
}
