package app.xreader.data.migration

import app.xreader.core.error.AppError
import app.xreader.core.error.AppResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Patch 3 (owner, 2026-12-23): import a NeoQN / QuickNovel
 * backup. The format differs from Xreader's own backup, so
 * this is an IMPORT into the shared [MigratedLibrary] model —
 * never a restore over the library.
 *
 * Format facts (read from the public format, implemented
 * natively here; no QuickNovel/NeoQN code): the backup file
 * is one JSON object with `datastore` and `settings` members,
 * each a typed preference dump (`_Bool`, `_Int`, `_String`,
 * `_Float`, `_Long`, `_StringSet` maps). Inside `datastore`:
 * bookmarked books live under `result_bookmarked/<id>` and
 * history under `result_history/<id>`, each value a JSON
 * string describing the book (source address, name, provider
 * name, author, poster, tags, total chapters, synopsis);
 * reading state is `result_bookmarked_state/<id>` (an int);
 * the reading position is keyed by book NAME —
 * `reader_epub_position/<name>` (chapter index) with
 * `reader_epub_position_read/<name>` (when it was read).
 * Forks may add shelf/list keys; those are read tolerantly
 * (any key naming a shelf/list/category/collection whose
 * value maps names to book ids or titles).
 *
 * Everything unrecognised is ignored; settings pass only
 * through the [MigrationSettings] allowlist.
 */
object QuickNovelBackupParser {

    private val json = Json { ignoreUnknownKeys = true }

    /** True when [root] has the QuickNovel-family shape. */
    fun looksLike(root: JsonObject): Boolean {
        val datastore = root["datastore"] as? JsonObject
        val settings = root["settings"] as? JsonObject
        if (datastore == null && settings == null) return false
        val typed = listOfNotNull(datastore, settings).any { dump ->
            dump.keys.any {
                it in setOf(
                    "_Bool", "_Int", "_String", "_Float",
                    "_Long", "_StringSet"
                )
            }
        }
        if (!typed) return false
        val strings = (datastore?.get("_String") as? JsonObject)
            ?: return true
        return strings.keys.any {
            it.startsWith("result_bookmarked/") ||
                it.startsWith("result_history/")
        } || datastore != null
    }

    fun parse(root: JsonObject): AppResult<MigratedLibrary> {
        val datastore = root["datastore"] as? JsonObject
        val settingsDump = root["settings"] as? JsonObject
        val strings = stringMap(datastore, "_String")
        val ints = longMap(datastore, "_Int")
        val longs = longMap(datastore, "_Long")

        // Reading positions, keyed by book name in the backup.
        val positionByName = HashMap<String, Int>()
        val readAtByName = HashMap<String, Long>()
        for ((key, value) in ints) {
            if (key.startsWith("reader_epub_position/")) {
                val name = key.removePrefix("reader_epub_position/")
                positionByName[name] = value.toInt()
            }
        }
        for ((key, value) in longs) {
            if (key.startsWith("reader_epub_position_read/")) {
                val name = key.removePrefix(
                    "reader_epub_position_read/"
                )
                readAtByName[name] = value
            }
        }
        // Some builds keep the position in the long dump.
        for ((key, value) in longs) {
            if (key.startsWith("reader_epub_position/") &&
                !key.startsWith("reader_epub_position_")
            ) {
                val name = key.removePrefix("reader_epub_position/")
                positionByName.putIfAbsent(name, value.toInt())
            }
        }

        fun bookFrom(
            raw: String,
            inLibrary: Boolean
        ): MigratedBook? {
            val obj = runCatching {
                json.parseToJsonElement(raw) as? JsonObject
            }.getOrNull() ?: return null
            val title = obj.str("name", "title")
                ?.takeIf { it.isNotBlank() } ?: return null
            val total = obj.long("totalChapters", "total_chapters")
                ?.toInt()?.coerceAtLeast(0) ?: 0
            return MigratedBook(
                title = title,
                author = obj.str("author") ?: "",
                description = obj.str("synopsis", "description")
                    ?: "",
                sourceName = obj.str("apiName", "provider", "sourceName")
                    ?: "",
                url = obj.str("source", "url") ?: "",
                thumbnailUrl = obj.str("poster", "cover", "image"),
                totalChapters = total,
                lastReadChapterIndex = positionByName[title]
                    ?.takeIf { it >= 0 },
                inLibrary = inLibrary,
                tags = (obj["tags"] as? JsonArray)
                    ?.mapNotNull {
                        (it as? JsonPrimitive)?.contentOrNull
                    }
                    ?.filter { it.isNotBlank() }
                    ?: emptyList(),
                lastRecordedAt = obj.long("cachedTime")
                    ?: readAtByName[title] ?: 0L
            )
        }

        // Bookmarked = library. History-only stays history.
        val byTitle = LinkedHashMap<String, MigratedBook>()
        val historyTitles = mutableListOf<String>()
        for ((key, raw) in strings) {
            if (!key.startsWith("result_history/")) continue
            val book = bookFrom(raw, inLibrary = false) ?: continue
            byTitle[normaliseTitle(book.title)] = book
            historyTitles += book.title
        }
        for ((key, raw) in strings) {
            if (!key.startsWith("result_bookmarked/")) continue
            val book = bookFrom(raw, inLibrary = true) ?: continue
            val id = key.removePrefix("result_bookmarked/")
            val state = ints["result_bookmarked_state/$id"]
                ?.toInt()
            val withState = book.copy(
                readingStatus = readingStatusName(state),
                // A completed book's position is its end even
                // when no position key survived.
                lastReadChapterIndex = book.lastReadChapterIndex
                    ?: if (state == STATE_COMPLETED &&
                        book.totalChapters > 0
                    ) {
                        book.totalChapters - 1
                    } else {
                        null
                    }
            )
            byTitle[normaliseTitle(book.title)] = withState
        }

        if (byTitle.isEmpty()) {
            return AppResult.Err(
                AppError.BadFile(
                    "that QuickNovel / NeoQN backup held no " +
                        "library or history books to import"
                )
            )
        }

        // Shelves/lists a fork may carry: tolerant scan.
        val (categories, membership) = readShelves(strings, byTitle)
        val books = byTitle.values.map { book ->
            val shelves = membership[normaliseTitle(book.title)]
            if (shelves.isNullOrEmpty()) {
                book
            } else {
                book.copy(categoryNames = shelves.distinct())
            }
        }

        return AppResult.Ok(
            MigratedLibrary(
                formatName = "NeoQN / QuickNovel backup",
                books = books,
                categories = categories,
                historyTitles = historyTitles.distinct(),
                settings = MigrationSettings.readAllowlisted(
                    boolDump = boolMap(datastore, "_Bool") +
                        boolMap(settingsDump, "_Bool"),
                    intDump = ints + longMap(settingsDump, "_Int"),
                    floatDump = floatMap(datastore, "_Float") +
                        floatMap(settingsDump, "_Float")
                )
            )
        )
    }

    // QuickNovel reading-state ints (format fact).
    private const val STATE_COMPLETED = 3

    private fun readingStatusName(state: Int?): String? =
        when (state) {
            1 -> "PLAN_TO_READ"
            2 -> "DROPPED"
            3 -> "COMPLETED"
            4 -> "ON_HOLD"
            5 -> "READING"
            else -> null
        }

    /**
     * Shelf shapes a fork might write, read tolerantly:
     * a JSON object mapping shelf name → list of book ids or
     * titles, or a JSON array of {name, books:[…]}. Book ids
     * resolve through the bookmarked/history entries' own id
     * fields where present; titles match by normalised title.
     * Returns (shelf names, title → shelf names).
     */
    private fun readShelves(
        strings: Map<String, String>,
        byTitle: Map<String, MigratedBook>
    ): Pair<List<String>, Map<String, List<String>>> {
        val idToTitle = HashMap<String, String>()
        for ((key, raw) in strings) {
            val prefix = when {
                key.startsWith("result_bookmarked/") ->
                    "result_bookmarked/"
                key.startsWith("result_history/") ->
                    "result_history/"
                else -> continue
            }
            val obj = runCatching {
                json.parseToJsonElement(raw) as? JsonObject
            }.getOrNull() ?: continue
            val title = obj.str("name", "title") ?: continue
            idToTitle[key.removePrefix(prefix)] =
                normaliseTitle(title)
            obj.long("id")?.let {
                idToTitle[it.toString()] = normaliseTitle(title)
            }
        }
        val categories = mutableListOf<String>()
        val membership = HashMap<String, MutableList<String>>()
        fun addShelf(name: String, members: List<String>) {
            val shelf = name.trim()
            if (shelf.isBlank()) return
            var matched = false
            for (member in members) {
                val titleKey = idToTitle[member.trim()]
                    ?: normaliseTitle(member)
                if (titleKey in byTitle) {
                    membership.getOrPut(titleKey) { mutableListOf() }
                        .add(shelf)
                    matched = true
                }
            }
            if (matched && shelf !in categories) categories += shelf
        }
        for ((key, raw) in strings) {
            val lower = key.lowercase()
            val shelfish = listOf(
                "shelf", "shelves", "list", "lists",
                "category", "categories", "collection"
            ).any { lower.contains(it) }
            if (!shelfish) continue
            val element = runCatching {
                json.parseToJsonElement(raw)
            }.getOrNull() ?: continue
            when (element) {
                is JsonObject -> for ((name, members) in element) {
                    val list = (members as? JsonArray)
                        ?.mapNotNull {
                            (it as? JsonPrimitive)?.contentOrNull
                        } ?: continue
                    addShelf(name, list)
                }
                is JsonArray -> for (entry in element) {
                    val obj = entry as? JsonObject ?: continue
                    val name = obj.str("name", "title") ?: continue
                    val members = listOf(
                        "books", "items", "ids", "bookIds", "titles"
                    ).firstNotNullOfOrNull { field ->
                        (obj[field] as? JsonArray)?.mapNotNull {
                            (it as? JsonPrimitive)?.contentOrNull
                        }
                    } ?: continue
                    addShelf(name, members)
                }
                else -> Unit
            }
        }
        return categories to membership
    }

    private fun normaliseTitle(title: String): String =
        title.trim().lowercase().replace(Regex("\\s+"), " ")

    // -- typed-dump readers --------------------------------------

    private fun stringMap(
        dump: JsonObject?,
        field: String
    ): Map<String, String> {
        val map = dump?.get(field) as? JsonObject ?: return emptyMap()
        return map.entries.mapNotNull { (key, value) ->
            (value as? JsonPrimitive)?.contentOrNull
                ?.let { key to it }
        }.toMap()
    }

    private fun longMap(
        dump: JsonObject?,
        field: String
    ): Map<String, Long> {
        val map = dump?.get(field) as? JsonObject ?: return emptyMap()
        return map.entries.mapNotNull { (key, value) ->
            val primitive = value as? JsonPrimitive
                ?: return@mapNotNull null
            val number = primitive.longOrNull
                ?: primitive.contentOrNull?.toLongOrNull()
                ?: return@mapNotNull null
            key to number
        }.toMap()
    }

    private fun boolMap(
        dump: JsonObject?,
        field: String
    ): Map<String, Boolean> {
        val map = dump?.get(field) as? JsonObject ?: return emptyMap()
        return map.entries.mapNotNull { (key, value) ->
            when ((value as? JsonPrimitive)?.contentOrNull) {
                "true" -> key to true
                "false" -> key to false
                else -> null
            }
        }.toMap()
    }

    private fun floatMap(
        dump: JsonObject?,
        field: String
    ): Map<String, Float> {
        val map = dump?.get(field) as? JsonObject ?: return emptyMap()
        return map.entries.mapNotNull { (key, value) ->
            (value as? JsonPrimitive)?.contentOrNull
                ?.toFloatOrNull()?.let { key to it }
        }.toMap()
    }

    private fun JsonObject.str(vararg keys: String): String? {
        for (key in keys) {
            val value = (this[key] as? JsonPrimitive)?.contentOrNull
            if (!value.isNullOrBlank()) return value
        }
        return null
    }

    private fun JsonObject.long(vararg keys: String): Long? {
        for (key in keys) {
            val primitive = this[key] as? JsonPrimitive ?: continue
            val value = primitive.longOrNull
                ?: primitive.contentOrNull?.toLongOrNull()
            if (value != null) return value
        }
        return null
    }
}
