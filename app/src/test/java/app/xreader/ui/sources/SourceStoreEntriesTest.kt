package app.xreader.ui.sources

import app.xreader.data.db.ExtensionKind
import app.xreader.data.db.ExtensionRepo
import app.xreader.data.db.InstalledExtension
import app.xreader.data.extension.ContentRating
import app.xreader.data.extension.ForeignSite
import app.xreader.data.extension.KeiyoushiIndex
import app.xreader.data.extension.ProviderPackManager
import app.xreader.data.extension.RepoFormat
import app.xreader.data.extension.RepoManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.9.4 store contracts: Keiyoushi rides as packages
 * (player consent, never learner sites), Installed carries
 * pack/link/Keiyoushi truth with uninstall doors, and
 * duplicate catalogue rows cannot duplicate Lazy keys. */
class SourceStoreEntriesTest {

    private fun ext(
        id: Long,
        repoId: Long,
        name: String,
        packageId: String,
        kind: ExtensionKind = ExtensionKind.DECLARATIVE
    ) = InstalledExtension(
        id = id,
        repoId = repoId,
        displayName = name,
        packageId = packageId,
        versionName = "1.0",
        versionCode = 1,
        kind = kind,
        artifactPath = null,
        sha256 = "",
        apiLevel = 1,
        languages = "en",
        installedAt = 0,
        updatedAt = 0
    )

    private fun keiyoushiRow(
        packageName: String,
        name: String,
        state: KeiyoushiIndex.State,
        action: KeiyoushiIndex.RowAction
    ) = KeiyoushiIndex.PackageRow(
        packageName = packageName,
        name = name,
        langs = listOf("en"),
        domains = listOf("manga.example"),
        rating = ContentRating.SAFE,
        badge = null,
        state = state,
        action = action,
        sourceCount = 1
    )

    private fun fixture(): SourcesUiState {
        val keiyoushiRepo = ExtensionRepo(
            id = 1,
            name = KeiyoushiIndex.REPO_NAME,
            indexUrl = KeiyoushiIndex.INDEX_URL
        )
        val packRepo = ExtensionRepo(
            id = 2,
            name = "Provider packs",
            indexUrl = ProviderPackManager.PACK_REPO_URL
        )
        val linkRepo = ExtensionRepo(
            id = 3,
            name = "My link sources",
            indexUrl = RepoManager.LINK_REPO_URL
        )
        val foreignRepo = ExtensionRepo(
            id = 4,
            name = "LNReader",
            indexUrl = "https://example.com/plugins.json"
        )
        val installedPkg = "eu.kanade.tachiyomi.extension.en.installed"
        val availablePkg = "eu.kanade.tachiyomi.extension.en.available"
        return SourcesUiState(
            repos = listOf(
                keiyoushiRepo, packRepo, linkRepo, foreignRepo
            ),
            extensions = listOf(
                ext(10, 99, "Built In", "bundled.builtin"),
                ext(11, 2, "Pack Source", "packs.packsource"),
                ext(12, 3, "Link Source", "link.linksource"),
                ext(
                    13, 1, "Installed Manga", installedPkg,
                    ExtensionKind.KEIYOUSHI
                ),
                ext(14, 3, "Foreign Site", "link.foreignsite")
            ),
            foreignRepos = mapOf(
                1L to RepoFormat.ForeignRepo(
                    ecosystemName = "Keiyoushi",
                    sites = listOf(
                        ForeignSite(
                            name = "Installed Manga",
                            lang = "en",
                            baseUrl = "https://manga.example",
                            packageName = installedPkg
                        ),
                        ForeignSite(
                            name = "Available Manga",
                            lang = "en",
                            baseUrl = "https://manga.example",
                            packageName = availablePkg
                        ),
                        // Exact duplicate site: must not
                        // duplicate a Lazy key or a row.
                        ForeignSite(
                            name = "Available Manga",
                            lang = "en",
                            baseUrl = "https://manga.example",
                            packageName = availablePkg
                        )
                    )
                ),
                4L to RepoFormat.ForeignRepo(
                    ecosystemName = "LNReader",
                    sites = listOf(
                        ForeignSite(
                            name = "Foreign Site",
                            lang = "en",
                            baseUrl = "https://foreign.example"
                        ),
                        ForeignSite(
                            name = "New Site",
                            lang = "en",
                            baseUrl = "https://new.example"
                        ),
                        ForeignSite(
                            name = "New Site",
                            lang = "en",
                            baseUrl = "https://new.example"
                        )
                    )
                )
            ),
            keiyoushiRows = listOf(
                keiyoushiRow(
                    installedPkg, "Installed Manga",
                    KeiyoushiIndex.State.READY,
                    KeiyoushiIndex.RowAction.REMOVE
                ),
                keiyoushiRow(
                    availablePkg, "Available Manga",
                    KeiyoushiIndex.State.NOT_INSTALLED,
                    KeiyoushiIndex.RowAction.INSTALL
                ),
                // Native conversion already covers it.
                keiyoushiRow(
                    "eu.kanade.tachiyomi.extension.en.converted",
                    "Converted Manga",
                    KeiyoushiIndex.State.READY,
                    KeiyoushiIndex.RowAction.NONE
                )
            )
        )
    }

    @Test
    fun `keiyoushi packages not foreign sites`() {
        val state = fixture()
        // The screen's ordered list: pack channel excluded.
        val ordered = state.repos.filter {
            it.indexUrl != ProviderPackManager.PACK_REPO_URL
        }
        val entries = buildStoreEntries(state, ordered)

        // No Keiyoushi site row ever reaches the learner.
        assertTrue(
            entries.filter { it.site != null }
                .all { it.site!!.packageName.isBlank() }
        )
        val available = entries.single {
            it.name == "Available Manga"
        }
        assertEquals(
            KeiyoushiIndex.RowAction.INSTALL,
            available.keiyoushiAction
        )
        assertFalse(available.installed)
        assertFalse(available.canUninstall)
        assertFalse(available.hasUpdate)

        // Converted-ready duplicates no native row here.
        assertTrue(entries.none { it.name == "Converted Manga" })

        // Duplicate keys are impossible in the list.
        assertEquals(
            entries.size, entries.map { it.key }.distinct().size
        )
        // The duplicated foreign site shows once.
        assertEquals(1, entries.count { it.name == "New Site" })
    }

    @Test
    fun `installed pack link keiyoushi with uninstall`() {
        val state = fixture()
        val ordered = state.repos.filter {
            it.indexUrl != ProviderPackManager.PACK_REPO_URL
        }
        val entries = buildStoreEntries(state, ordered)
        val installed = entries.filter { it.installed }

        for (name in listOf(
            "Built In", "Pack Source", "Link Source",
            "Installed Manga", "Foreign Site"
        )) {
            assertEquals(
                "$name once", 1,
                installed.count { it.name == name }
            )
        }
        // Built-ins have no uninstall door anywhere.
        assertFalse(
            installed.single { it.name == "Built In" }
                .canUninstall
        )
        for (name in listOf(
            "Pack Source", "Link Source",
            "Installed Manga", "Foreign Site"
        )) {
            assertTrue(
                "$name uninstall",
                installed.single { it.name == name }.canUninstall
            )
        }
        assertTrue(
            installed.single { it.name == "Pack Source" }
                .meta.contains("Provider pack")
        )
        assertTrue(
            installed.single { it.name == "Link Source" }
                .meta.contains("Added by link")
        )
        // The installed foreign site is its installed row,
        // not a second catalogue site row.
        assertTrue(
            entries.none {
                it.name == "Foreign Site" && it.site != null
            }
        )
    }

    @Test
    fun `keiyoushi update entry routes player update`() {
        val base = fixture()
        val pkg = "eu.kanade.tachiyomi.extension.en.installed"
        val state = base.copy(
            keiyoushiRows = listOf(
                keiyoushiRow(
                    pkg, "Installed Manga",
                    KeiyoushiIndex.State.UPDATE_AVAILABLE,
                    KeiyoushiIndex.RowAction.UPDATE
                )
            )
        )
        val updates = buildUpdateEntries(state)
        assertEquals(1, updates.size)
        assertTrue(updates[0].hasUpdate)
        assertEquals(
            KeiyoushiIndex.RowAction.UPDATE,
            updates[0].keiyoushiAction
        )
        assertTrue(updates[0].canUninstall)
    }

    @Test
    fun `media filter separates novel and manga store entries cleanly`() {
        val state = fixture()
        val ordered = state.repos.filter {
            it.indexUrl != ProviderPackManager.PACK_REPO_URL
        }
        val entries = buildStoreEntries(state, ordered)
        val mangaEntry = entries.first { it.name == "Available Manga" }
        val novelEntry = entries.first { it.name == "New Site" }

        assertTrue(mangaEntry.isManga)
        assertFalse(novelEntry.isManga)
        assertTrue(mediaFilterMatches(mangaEntry, StoreMediaFilter.MANGA))
        assertFalse(mediaFilterMatches(mangaEntry, StoreMediaFilter.NOVELS))
        assertTrue(mediaFilterMatches(novelEntry, StoreMediaFilter.NOVELS))
        assertFalse(mediaFilterMatches(novelEntry, StoreMediaFilter.MANGA))
        assertTrue(mediaFilterMatches(mangaEntry, StoreMediaFilter.ALL))
        assertTrue(mediaFilterMatches(novelEntry, StoreMediaFilter.ALL))
    }
}
