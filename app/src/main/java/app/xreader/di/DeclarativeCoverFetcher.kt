package app.xreader.di

import app.xreader.data.extension.CookieParsing
import app.xreader.data.extension.DeclarativeImageBridge
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import okio.Buffer

/**
 * Code 134 (item 3): the Coil fetcher for declarative
 * covers from WALLED sources (see [DeclarativeImageBridge]).
 * It claims ONLY string URLs the bridge has registered or
 * whose host the bridge has published as walled — a
 * `needsRendering` source's covers — and serves the bytes
 * the protected route returned, so the request presents
 * the source's session and can solve-and-replay a
 * Cloudflare challenge exactly as a player image does.
 * Every other URL — local files, plain sources' covers,
 * novel images — falls through to Coil's normal fetchers,
 * untouched.
 *
 * A claimed cover NEVER silently degrades to a plain
 * fetch (the player side's M2 law): when the protected
 * route comes back empty, [fetch] THROWS — the cover takes
 * the visible error state instead of Coil's plain fetcher
 * presenting the request as a stranger to an origin that
 * refuses strangers.
 */
class DeclarativeCoverFetcher(
    private val url: String,
    private val context: android.content.Context
) : Fetcher {

    override suspend fun fetch(): SourceResult {
        val bytes = DeclarativeImageBridge.fetch(url)
        if (bytes == null || bytes.isEmpty()) {
            throw java.io.IOException(
                "the walled source's cover request came back empty"
            )
        }
        return SourceResult(
            source = ImageSource(Buffer().write(bytes), context),
            mimeType = null,
            dataSource = DataSource.NETWORK
        )
    }

    class Factory : Fetcher.Factory<String> {
        override fun create(
            data: String,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher? {
            if (!DeclarativeCoverClaim.claims(data)) return null
            return DeclarativeCoverFetcher(data, options.context)
        }
    }
}

/**
 * Code 134 (item 3): the factory's claim decision, pure so
 * the harness can pin it without a Coil runtime: an
 * http(s) URL is the cover fetcher's when the bridge holds
 * its registration OR its host is a published walled host
 * (exact or www/bare pair). Anything else declines to
 * Coil's normal fetchers.
 */
object DeclarativeCoverClaim {
    fun claims(url: String): Boolean {
        if (!url.startsWith("http://") &&
            !url.startsWith("https://")
        ) {
            return false
        }
        if (DeclarativeImageBridge.knows(url)) return true
        val host = CookieParsing.hostOf(url) ?: return false
        return DeclarativeImageBridge.claimsHost(host)
    }
}
