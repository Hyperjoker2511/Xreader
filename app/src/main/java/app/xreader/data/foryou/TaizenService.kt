package app.xreader.data.foryou

import app.xreader.di.AppContainer
import java.io.File
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/** One Taizen pick: title + poster, tap searches sources. */
@Serializable
data class TaizenPick(
    val id: Long,
    val title: String,
    val coverUrl: String? = null,
    val score: Int? = null
)

data class TaizenState(
    val novels: List<TaizenPick> = emptyList(),
    val manga: List<TaizenPick> = emptyList(),
    /** True once a fetch settled (success or failure) —
     * the page labels its source-pool fallback honestly
     * instead of sitting blank. */
    val settled: Boolean = false
)

@Serializable
data class TaizenCache(
    val fetchedAtMillis: Long,
    val novels: List<TaizenPick> = emptyList(),
    val manga: List<TaizenPick> = emptyList()
)

/**
 * 1.9.1 Recommend fast path: Taizen's free GraphQL API
 * (https://taizen.moe/api/graphql, no key, AniList
 * schema). One GET (edge-cached by Taizen) asks for
 * trending novels (format NOVEL) + trending manga with
 * posters. Cached on disk and published instantly on
 * open; refreshed at most every [TTL_MS], far inside
 * Taizen's 120 req/min limit. Every screen showing this
 * data credits "Data from Taizen" (their terms).
 *
 * Honest limit: Taizen/AniList novel coverage is light
 * novels — Korean/Chinese webnovels are thin there. The
 * Recommend page therefore keeps the cached source-pool
 * feed under the Taizen row, labelled "From your
 * sources", and a Taizen tap searches the reader's own
 * sources for the title. Never a long blank page.
 */
class TaizenService(private val container: AppContainer) {

    private val cacheFile = File(
        File(container.applicationContext.filesDir, "taizen"),
        "picks.json"
    )
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default
    )
    private val mutex = Mutex()
    private val _state = MutableStateFlow(TaizenState())
    val state: StateFlow<TaizenState> = _state.asStateFlow()

    /** Cache first (instant posters), then one refresh
     * when the cache is older than [TTL_MS]. */
    fun onRecommendVisible() {
        scope.launch {
            mutex.withLock {
                val cached = readCache()
                if (cached != null &&
                    (cached.novels.isNotEmpty() ||
                        cached.manga.isNotEmpty())
                ) {
                    _state.value = TaizenState(
                        novels = cached.novels,
                        manga = cached.manga,
                        settled = true
                    )
                    val age = System.currentTimeMillis() -
                        cached.fetchedAtMillis
                    if (age < TTL_MS) return@withLock
                }
                val fresh = fetch()
                if (fresh != null) {
                    _state.value = TaizenState(
                        novels = fresh.novels,
                        manga = fresh.manga,
                        settled = true
                    )
                    writeCache(fresh)
                } else {
                    // Failure keeps any cached picks; the
                    // page's labelled source fallback shows.
                    _state.value = _state.value.copy(
                        settled = true
                    )
                }
            }
        }
    }

    private fun readCache(): TaizenCache? = runCatching {
        if (!cacheFile.isFile) return null
        json.decodeFromString<TaizenCache>(cacheFile.readText())
    }.getOrNull()

    private fun writeCache(cache: TaizenCache) {
        runCatching {
            cacheFile.parentFile?.mkdirs()
            cacheFile.writeText(json.encodeToString(cache))
        }
    }

    private suspend fun fetch(): TaizenCache? =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = ENDPOINT + "?query=" +
                    URLEncoder.encode(QUERY, "UTF-8")
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Xreader/1.9.1")
                    .header("X-Taizen-Client", "Xreader/1.9.1")
                    .build()
                OkHttpClient().newCall(request).execute()
                    .use { response ->
                        if (!response.isSuccessful) {
                            return@use null
                        }
                        val body = response.body?.string()
                            ?: return@use null
                        parse(body)
                    }
            }.getOrNull()
        }

    companion object {
        const val ENDPOINT = "https://taizen.moe/api/graphql"
        const val CREDIT = "Data from Taizen"
        const val TTL_MS = 6L * 60 * 60 * 1000

        /** AniList-schema query Taizen serves: trending
         * novels first (webnovel-first page), manga
         * beside it, posters + score only. */
        const val QUERY =
            "{ novels: Page(perPage: 24) { media(" +
                "type: MANGA, format: NOVEL, " +
                "sort: TRENDING_DESC, isAdult: false) { " +
                "id title { english romaji } " +
                "coverImage { large } averageScore } } " +
                "manga: Page(perPage: 24) { media(" +
                "type: MANGA, format: MANGA, " +
                "sort: TRENDING_DESC, isAdult: false) { " +
                "id title { english romaji } " +
                "coverImage { large } averageScore } } }"

        /** Pure parse, gate-pinned. Null on any shape the
         * API did not promise (errors array included). */
        fun parse(body: String): TaizenCache? {
            val root = runCatching {
                Json.parseToJsonElement(body).jsonObject
            }.getOrNull() ?: return null
            if (root.containsKey("errors")) return null
            val data = root["data"] as? JsonObject
                ?: return null
            fun picks(key: String): List<TaizenPick> {
                val media = ((data[key] as? JsonObject)
                    ?.get("media")) ?: return emptyList()
                val array = runCatching { media.jsonArray }
                    .getOrNull() ?: return emptyList()
                return array.mapNotNull { element ->
                    val obj = element as? JsonObject
                        ?: return@mapNotNull null
                    val id = obj["id"]?.jsonPrimitive
                        ?.contentOrNull?.toLongOrNull()
                        ?: return@mapNotNull null
                    val titleObj = obj["title"] as? JsonObject
                    val title = titleObj?.get("english")
                        ?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                        ?: titleObj?.get("romaji")
                            ?.jsonPrimitive?.contentOrNull
                            ?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val cover = (obj["coverImage"]
                        as? JsonObject)?.get("large")
                        ?.jsonPrimitive?.contentOrNull
                    TaizenPick(
                        id = id,
                        title = title,
                        coverUrl = cover,
                        score = obj["averageScore"]
                            ?.jsonPrimitive?.intOrNull
                    )
                }
            }
            val novels = picks("novels")
            val manga = picks("manga")
            if (novels.isEmpty() && manga.isEmpty()) {
                return null
            }
            return TaizenCache(
                fetchedAtMillis = System.currentTimeMillis(),
                novels = novels,
                manga = manga
            )
        }
    }
}
