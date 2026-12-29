package app.xreader.ui.more

/**
 * Pure searchable index for Material 3 Settings & Customise.
 * Shared by [MoreScreen]'s M3MeHub and [DesignSection]'s
 * Customise hub so users can find any setting by name or
 * synonym without digging through eleven nested pages.
 */
data class SettingSearchEntry(
    val title: String,
    val subtitle: String,
    /** Door id inside Customise (DesignSection), e.g. "manga", "reader". */
    val doorId: String,
    val keywords: List<String> = emptyList()
)

object SettingsSearchIndex {

    val entries: List<SettingSearchEntry> = listOf(
        SettingSearchEntry(
            title = "Design & theme",
            subtitle = "Material 3, Nocturne, colour presets, dynamic colour",
            doorId = "design",
            keywords = listOf("color", "colour", "palette", "seed", "paper", "nocturne", "editorial", "motion")
        ),
        SettingSearchEntry(
            title = "Theme mode",
            subtitle = "Dark, Light, or Follow system",
            doorId = "accessibility",
            keywords = listOf("dark", "light", "system", "night", "mode")
        ),
        SettingSearchEntry(
            title = "App size",
            subtitle = "Scale everything on screen",
            doorId = "accessibility",
            keywords = listOf("size", "scale", "font", "bigger", "smaller", "zoom", "density")
        ),
        SettingSearchEntry(
            title = "Reduce motion",
            subtitle = "Calm animations down to simple fades",
            doorId = "accessibility",
            keywords = listOf("animation", "motion", "smooth", "accessibility", "fade")
        ),
        SettingSearchEntry(
            title = "Navigation & bottom bar",
            subtitle = "Start screen, tab labels, floating pill or docked bar",
            doorId = "navigation",
            keywords = listOf("nav", "bar", "pill", "dock", "tabs", "labels", "start screen", "home")
        ),
        SettingSearchEntry(
            title = "Library layout",
            subtitle = "Continue carousel, default tab, grid columns",
            doorId = "library",
            keywords = listOf("library", "grid", "columns", "cover", "tab", "reading", "carousel")
        ),
        SettingSearchEntry(
            title = "Novel reader",
            subtitle = "Position line, contents tab, text display",
            doorId = "reader",
            keywords = listOf("novel", "reader", "book", "bookmarks", "highlights", "chapters", "font")
        ),
        SettingSearchEntry(
            title = "Manga tap zones & fit",
            subtitle = "Tap layout, invert taps, webtoon padding, page fit, CBZ",
            doorId = "manga",
            keywords = listOf("manga", "tap", "zones", "invert", "flip", "webtoon", "padding", "fit", "scale", "cbz", "comic")
        ),
        SettingSearchEntry(
            title = "Downloads",
            subtitle = "Auto-download, sort order, Wi-Fi and storage behaviour",
            doorId = "downloads",
            keywords = listOf("download", "offline", "queue", "wifi", "sort")
        ),
        SettingSearchEntry(
            title = "Explore & catalogues",
            subtitle = "Browse layout, columns, side preference",
            doorId = "explore",
            keywords = listOf("explore", "browse", "catalog", "catalogue", "discover", "columns")
        ),
        SettingSearchEntry(
            title = "Performance",
            subtitle = "Animation tier, low-RAM smoothness, memory budgets",
            doorId = "performance",
            keywords = listOf("lag", "slow", "fast", "smooth", "ram", "memory", "fps", "tier", "performance")
        ),
        SettingSearchEntry(
            title = "Sources & repairs",
            subtitle = "Content shown (18+), repo sorting, source health",
            doorId = "sources",
            keywords = listOf("source", "extension", "nsfw", "18+", "adult", "repair", "repo")
        ),
        SettingSearchEntry(
            title = "Advanced",
            subtitle = "Reset appearance, diagnostics, legacy data",
            doorId = "advanced",
            keywords = listOf("reset", "advanced", "debug", "diagnostic", "legacy")
        )
    )

    fun search(query: String): List<SettingSearchEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val tokens = q.split(Regex("\\s+")).filter { it.isNotBlank() }
        return entries.filter { entry ->
            val haystack = buildString {
                append(entry.title.lowercase()).append(' ')
                append(entry.subtitle.lowercase()).append(' ')
                append(entry.doorId.lowercase()).append(' ')
                append(entry.keywords.joinToString(" ").lowercase())
            }
            tokens.all { token -> haystack.contains(token) }
        }
    }
}
