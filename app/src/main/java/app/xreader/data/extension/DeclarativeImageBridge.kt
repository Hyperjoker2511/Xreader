package app.xreader.data.extension

/**
 * Code 134 (item 3): the declarative half of the image road
 * for WALLED sources — the mirror of the player's
 * [app.xreader.data.extension.player.PlayerImageBridge],
 * built from the Empire covers diagnosis
 * (DIAGNOSIS-EMPIRE-COVERS-2026-12-01).
 *
 * A source marked `needsRendering` exists in that shape
 * because every plain request to its origin is refused —
 * yet its covers used to ride Coil's stock network fetcher
 * over the session client (cookie + UA, no challenge
 * machinery), the exact request shape the origin refuses.
 * The text works because it rides the browser view; the
 * posters went out as strangers and never arrived.
 *
 * The bridge closes that the player side's way: a cover URL
 * a walled source produces is REGISTERED here when the
 * source's own parse resolves it (and the source's hosts
 * are PUBLISHED here up front, so a Library cover — shown
 * from the stored URL with no parse in sight — claims the
 * route too). The app's Coil loader carries a fetcher that
 * claims exactly the registered URLs and walled hosts and
 * serves the bytes through ONE installed byte fetch: a
 * session + Cloudflare-capable client the container builds
 * (solve-and-replay, the player client's own machinery).
 * A claimed cover NEVER degrades to the plain fetcher —
 * the fetcher throws instead, the player side's law.
 * Everything unregistered and unwalled takes the normal
 * network path, untouched.
 *
 * Registrations are bounded (a long browsing session must
 * not grow this without limit): eldest entries evict past
 * [MAX_ENTRIES]. Eviction is safe here in a way it is not
 * for player pages: the walled-HOST claim outlives any
 * single URL's registration, so an evicted cover still
 * routes through the byte fetch by its host.
 */
object DeclarativeImageBridge {

    /** A walled cover's bytes through the protected route,
     * or null when the route can't serve it. */
    fun interface ByteFetch {
        suspend fun fetch(url: String): ByteArray?
    }

    /** The container's byte fetch, installed once at
     * construction. Null until installed (tests, previews):
     * claims still resolve, fetches read as failures. */
    @Volatile
    var byteFetch: ByteFetch? = null
        private set

    fun install(fetch: ByteFetch) {
        byteFetch = fetch
    }

    const val MAX_ENTRIES = 2_000

    /** Cover URLs a walled source's parse resolved. The
     * value is a marker only — the byte fetch is the single
     * installed one, not a per-URL fetch. */
    private val known = object :
        LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, Boolean>?
        ): Boolean = size > MAX_ENTRIES
    }

    /** Normalised hosts of every known walled source
     * (bundled + installed + parsed), published up front so
     * stored covers claim the route with no parse in sight. */
    private val walledHosts = LinkedHashSet<String>()

    fun register(url: String) {
        if (url.isBlank()) return
        synchronized(known) { known[url] = true }
    }

    fun knows(url: String): Boolean =
        synchronized(known) { known.containsKey(url) }

    /** Publish one walled host. [raw] may be a base URL or a
     * bare host (a config's backupHosts carry either shape);
     * normalisation matches MirrorHosts' rule. */
    fun registerWalledHost(raw: String?) {
        val host = raw?.let {
            CookieParsing.hostOf(it) ?: it.normaliseHost()
        }?.takeIf { it.isNotBlank() } ?: return
        synchronized(walledHosts) { walledHosts.add(host) }
    }

    /** True when [host] is a published walled host — the
     * exact host OR its www/bare pair (a source published
     * under www answers for the bare domain too, and the
     * other way round: covers may live on either form). */
    fun claimsHost(host: String?): Boolean {
        val h = host?.normaliseHost()
            ?.takeIf { it.isNotBlank() } ?: return false
        val pair = if (h.startsWith("www.")) {
            h.removePrefix("www.")
        } else {
            "www.$h"
        }
        return synchronized(walledHosts) {
            h in walledHosts || pair in walledHosts
        }
    }

    /** The fetcher's read: the installed byte fetch, or null
     * when none is installed or the route failed. Null means
     * the cover cannot be served through the protected route
     * at all: the caller must surface an error, never fall
     * back to a plain fetch. */
    suspend fun fetch(url: String): ByteArray? {
        val installed = byteFetch ?: return null
        // 1.9.16: cover bytes never fetch on the
        // caller's thread (Main included).
        return kotlinx.coroutines.withContext(
            kotlinx.coroutines.Dispatchers.IO
        ) {
            runCatching { installed.fetch(url) }.getOrNull()
        }
    }

    /** Test seam: the bridge is a process singleton, so JVM
     * harnesses reset it to model a cold process / a clean
     * session. Production never calls this. */
    fun clearForTest() {
        synchronized(known) { known.clear() }
        synchronized(walledHosts) { walledHosts.clear() }
        byteFetch = null
    }
}
