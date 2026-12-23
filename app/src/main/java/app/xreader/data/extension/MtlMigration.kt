package app.xreader.data.extension

/**
 * 1.9.1: the duplicate MTL Novel (mtl-novel.com) row
 * retires; original MtlNovel (mtlnovel.me) stays. Library
 * books that pointed at the retired row are re-pointed at
 * the original row and their stored addresses move host,
 * keeping path/slug, progress and downloaded chapters
 * exactly as they are. Pure so the gate pins it.
 */
object MtlMigration {

    const val RETIRED_HOST = "mtl-novel.com"
    const val ORIGINAL_HOST = "mtlnovel.me"

    /** True when a stored address belongs to the retired
     * duplicate source. */
    fun isRetiredAddress(url: String?): Boolean =
        url != null && url.contains(RETIRED_HOST)

    /** The same address on the original source's host.
     * Non-retired addresses pass through unchanged. */
    fun migratedAddress(url: String?): String? =
        url?.replace(RETIRED_HOST, ORIGINAL_HOST)
}
