package app.xreader.data.extension

/**
 * 1.9.10: QuickNovel-shaped source isolation.
 *
 * QuickNovel does not regress sources because adding or
 * fixing one provider touches one provider file and one
 * registry line; existing providers are never edited,
 * regenerated, re-stamped or overlaid. Xreader's sources
 * are declarative data interpreted by one engine, so the
 * same discipline is enforced here as data:
 *
 * - One [SourceModule] registry entry per inbuilt source.
 *   A new source is one Spec in BundledWave1 plus one
 *   entry here; the contract test fails if the two lists
 *   disagree, so no source can join or leave silently.
 * - Every source carries its OWN definition version.
 *   The global epoch stays frozen as history; it is no
 *   longer the only precedence input. A pack override for
 *   one source applies only when that source's pack
 *   definition version beats the inbuilt version for the
 *   same source (legacy packs without a per-source
 *   version keep the 1.9.8 base-epoch rule, so Source
 *   Pack v3 keeps working exactly as shipped).
 * - A fingerprint snapshot of every inbuilt definition
 *   lives in the test tree. Any definition change —
 *   builder, family template, selector, road — changes
 *   exactly the fingerprints it touches, and the gate
 *   names them. "Good sources untouched" is a checked
 *   fact, not a claim. Changing a source on purpose
 *   means updating its snapshot line and bumping only
 *   its definition version in the same commit.
 * - One channel per fix: prove a fix in a pack on the
 *   phone, then promote the identical fingerprint into
 *   inbuilt (bump that source's version) and drop it
 *   from the pack. Never mirror a guess into both.
 *
 * No source definition changes in this build: every
 * inbuilt version starts at the frozen epoch-14 baseline
 * and the snapshot is taken from the shipped 1.9.9
 * definitions verbatim.
 */
object SourceIsolation {

    /** The frozen baseline every inbuilt definition starts
     * from: the last global epoch (1.9.7, held through
     * 1.9.8–1.9.9). Per-source versions move from here,
     * one source at a time. */
    const val BASELINE_DEFINITION_VERSION = 14

    /** One inbuilt source module: its stable config id and
     * the version of the definition shipped for it. */
    data class SourceModule(
        val configId: String,
        val definitionVersion: Int = BASELINE_DEFINITION_VERSION
    )

    /** Every inbuilt source, one entry each, in the same
     * order as [BundledDefaults.SPECS]. Adding a source =
     * one Spec + one line here + one snapshot line.
     * Fixing a source = bump only its version here. */
    val MODULES: List<SourceModule> = listOf(
        SourceModule("novelbuddy"),
        SourceModule("chikari"),
        SourceModule("royalroad"),
        SourceModule("scribblehub", 15),
        SourceModule("novelbin"),
        SourceModule("novellume"),
        SourceModule("novgo"),
        SourceModule("novelfull"),
        SourceModule("novelfull-net"),
        SourceModule("freewebnovel"),
        SourceModule("libread"),
        SourceModule("wuxiabox"),
        SourceModule("fanmtl"),
        SourceModule("novelight"),
        SourceModule("botitranslation"),
        SourceModule("sonicmtl"),
        SourceModule("hiraethtranslation"),
        SourceModule("wordrain69"),
        SourceModule("wntl"),
        SourceModule("mtlnovel"),
        SourceModule("nobadnovel"),
        SourceModule("asianovel", 17),
        SourceModule("woopread"),
        SourceModule("noveli"),
        SourceModule("novelarchive", 15),
        SourceModule("wetriedtls"),
        SourceModule("fenrirealm"),
        SourceModule("lnori"),
        SourceModule("scrollerspub"),
        SourceModule("readhive"),
        SourceModule("wuxiaclick"),
        SourceModule("faqwiki"),
        SourceModule("lnt", 15),
        SourceModule("novelfire"),
        SourceModule("novelphoenix"),
        SourceModule("brightnovel", 15),
        SourceModule("syosetu"),
        SourceModule("thenovel"),
        SourceModule("empirenovel", 15),
        SourceModule("noveldex", 15),
        SourceModule("cyrisia", 17),
        SourceModule("bunkobon", 17),
        SourceModule("xnovel", 15),
        SourceModule("mvlempyr", 17)
    )

    private val versions: Map<String, Int> =
        MODULES.associate { it.configId to it.definitionVersion }

    /** The shipped definition version for one inbuilt
     * source, or null when the id names no inbuilt source
     * (a pack-only source has nothing to override). */
    fun inbuiltDefinitionVersion(configId: String): Int? =
        versions[configId]

    /**
     * Pack precedence, per source. A pack definition that
     * declares its own [packDefinitionVersion] applies
     * only when it is NEWER than the inbuilt definition
     * for that same source — promoting a proven pack fix
     * into inbuilt (same version) therefore retires the
     * pack override by itself, and uninstalling the pack
     * returns the proven inbuilt definition.
     *
     * A legacy pack (version 0 = undeclared, e.g. Source
     * Pack v3) keeps the 1.9.8 rule: it applies only
     * while its base epoch is at least the shipped epoch.
     */
    fun packOverrideApplies(
        configId: String,
        packDefinitionVersion: Int,
        packBaseEpoch: Int
    ): Boolean {
        val inbuilt = versions[configId] ?: return false
        if (packDefinitionVersion < 0) return false
        if (packDefinitionVersion > 0) {
            return packDefinitionVersion > inbuilt
        }
        // 1.9.14: legacy is STRICTLY greater. Equal epoch
        // was the Pack-v3 double-churn: every launch the
        // equal pack re-overlaid the identical inbuilt
        // definition and rewrote rows. Equal = inbuilt.
        return packBaseEpoch > maxOf(
            BundledDefaults.BUNDLED_DEFINITIONS_EPOCH, inbuilt
        )
    }

    /** 1.9.14 origin surface: plain words for Source
     * details — "Inbuilt v15", "Pack · Updated by pack",
     * or null for a source with no inbuilt/pack origin. */
    fun originLabel(
        configId: String?,
        packBadge: String?
    ): String? {
        val id = configId?.removePrefix("bundled-")
        val inbuilt = id?.let { versions[it] }
        return when {
            packBadge != null &&
                "outdated" in packBadge.lowercase() ->
                if (inbuilt != null) {
                    "Inbuilt v$inbuilt · pack outdated"
                } else packBadge
            packBadge != null -> "Pack · $packBadge"
            inbuilt != null -> "Inbuilt v$inbuilt"
            else -> null
        }
    }

    /** The canonical fingerprint of one source definition
     * — the same hash the install paths already store. */
    fun fingerprint(config: DeclarativeConfig): String =
        DeclarativeFingerprints.of(listOf(config))

    /**
     * The per-source contract every definition must hold,
     * inbuilt or pack. Returns plain violations; empty =
     * the definition may ship. Deliberately narrow: it
     * catches the shapes that produced same-list, one-tab
     * and dead-source reports, without guessing at site
     * behaviour only a phone can prove.
     *
     * - identity present, base URL a real http(s) host;
     * - at least one catalogue door (Popular, Latest or
     *   search) — a definition that lists nothing is not
     *   a definition;
     * - Popular and Latest, when both declared, are not
     *   the same list wearing two labels: same request
     *   (a fragment difference does not count — fragments
     *   never reach the server) read through the same
     *   row selector. One honest tab stays legal; a fake
     *   second tab does not.
     */
    fun contractViolations(config: DeclarativeConfig): List<String> {
        val violations = mutableListOf<String>()
        if (config.id.isBlank()) violations += "blank source id"
        if (config.name.isBlank()) violations += "blank source name"
        val lower = config.baseUrl.trim().lowercase()
        if ((!lower.startsWith("https://") &&
                !lower.startsWith("http://")) ||
            config.baseUrl.normaliseHost().isBlank()
        ) {
            violations += "base URL is not a real http(s) host"
        }
        if (config.popular == null && config.latest == null &&
            config.search == null
        ) {
            violations += "no catalogue door (Popular/Latest/search)"
        }
        val popular = config.popular
        val latest = config.latest
        if (popular != null && latest != null &&
            catalogueKey(popular) == catalogueKey(latest)
        ) {
            violations +=
                "Popular and Latest are the same list"
        }
        if (config.details.chapters.list.isBlank() ||
            config.details.chapters.link.isBlank()
        ) {
            violations += "chapter list rules are missing"
        }
        if (config.chapter.content.isBlank() &&
            config.chapter.pages.isNullOrBlank() &&
            config.chapter.ajax == null
        ) {
            violations += "chapter reading rules are missing"
        }
        return violations
    }

    /** What makes two catalogue specs the same list: the
     * request AND the rows read from it. The fragment is
     * stripped (it never reaches the server), so a
     * fragment-only difference with the same row
     * selector is the same list wearing two labels.
     * The same page read through different row selectors
     * is two real shelves (ReadHive: home swiper =
     * Popular, newest-chapter rows = Latest — distinct
     * lists, owner-proved). Method/body ride along so a
     * POST shape can never collide with a GET shelf. */
    /** 1.9.13: the ONE catalogue-identity rule, shared by
     * the contract above and DeclarativeSource's tab
     * honesty (supportsLatest). Same URL read with a
     * different sort (jsonSortField) or a different
     * local-filter reading is a DIFFERENT list — the
     * Cyrisia one-tab bug was supportsLatest comparing
     * URLs only while this key already knew better. */
    fun sameCatalogueList(a: ListSpec, b: ListSpec): Boolean =
        catalogueKey(a) == catalogueKey(b)

    private fun catalogueKey(spec: ListSpec): String =
        spec.method.uppercase() + " " +
            normaliseCatalogueUrl(spec.url) +
            " " + (spec.body ?: "") +
            " " + spec.results.trim() +
            " " + (spec.jsonPath ?: "") +
            " " + (spec.jsonSortField ?: "") +
            " " + if (spec.localFilter) "localFilter" else ""

    /** Cosmetic URL differences do not make a new list:
     * fragment stripped, scheme/host lowercased, one
     * trailing slash removed, query parameters sorted.
     * Placeholders ({page} etc.) ride through untouched. */
    private fun normaliseCatalogueUrl(raw: String): String {
        val noFragment = raw.substringBefore('#').trim()
        val queryStart = noFragment.indexOf('?')
        val base = if (queryStart >= 0) {
            noFragment.substring(0, queryStart)
        } else {
            noFragment
        }
        val query = if (queryStart >= 0) {
            noFragment.substring(queryStart + 1)
        } else {
            ""
        }
        val schemeEnd = base.indexOf("://")
        val normalisedBase = if (schemeEnd >= 0) {
            val scheme = base.substring(0, schemeEnd).lowercase()
            val rest = base.substring(schemeEnd + 3)
            val pathStart = rest.indexOf('/')
            val host = if (pathStart >= 0) {
                rest.substring(0, pathStart)
            } else {
                rest
            }
            val path = if (pathStart >= 0) {
                rest.substring(pathStart)
            } else {
                ""
            }
            scheme + "://" + host.lowercase() +
                path.trimEnd('/')
        } else {
            base.trimEnd('/')
        }
        if (query.isBlank()) return normalisedBase
        val sortedQuery = query.split('&')
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString("&")
        return "$normalisedBase?$sortedQuery"
    }
}
