package app.xreader.data.extension

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 1.9.10 QuickNovel-shaped source isolation contracts.
 *
 * - One registry module per inbuilt source, 1:1 with the
 *   bundled Specs: a source cannot join or leave silently.
 * - Fingerprint snapshot: every inbuilt definition's
 *   canonical hash is pinned in
 *   `source-fingerprints.txt`. A builder, family-template
 *   or selector edit changes exactly the fingerprints it
 *   touches and this gate names them. Changing a source
 *   on purpose = update its snapshot line AND bump only
 *   its definition version in SourceIsolation, same
 *   commit. "Good sources untouched" is checked, never
 *   claimed.
 * - Per-source pack precedence, with the legacy
 *   base-epoch rule preserved for packs that declare no
 *   per-source version (Source Pack v3).
 * - The per-source contract: no fake Popular/Latest tab
 *   (gate rerun after a transient plugin-repository failure)
 *   (fragment-only differences count as the same list),
 *   one honest tab stays legal.
 */
class SourceIsolationTest {

    @Test
    fun registryIsOneModulePerInbuiltSource() {
        val specIds = BundledDefaults.SPECS.map { it.configId }
        val moduleIds = SourceIsolation.MODULES.map { it.configId }
        assertEquals(
            "one SourceModule per bundled Spec, same order",
            specIds, moduleIds
        )
        assertEquals(
            "no duplicate source modules",
            moduleIds.size, moduleIds.toSet().size
        )
        for (module in SourceIsolation.MODULES) {
            assertTrue(
                "${module.configId} version must be positive",
                module.definitionVersion > 0
            )
        }
    }

    @Test
    fun inbuiltFingerprintsMatchSnapshot() {
        val actual = BundledDefaults.configs()
            .associate { config ->
                config.id.removePrefix("bundled-") to
                    SourceIsolation.fingerprint(config)
            }
        val snapshotText = javaClass.classLoader
            ?.getResourceAsStream("source-fingerprints.txt")
            ?.bufferedReader()?.readText()
            ?: fail(
                "source-fingerprints.txt missing; actual:\n" +
                    actual.entries.sortedBy { it.key }
                        .joinToString("\n") {
                            "${it.key} ${it.value}"
                        }
            ).let { "" }
        // Diagnostics: the actual fingerprints, one per
        // line, in the test report — the snapshot update
        // road when a source changes on purpose.
        actual.entries.sortedBy { it.key }.forEach {
            println("FINGERPRINT ${it.key} ${it.value}")
        }
        val snapshot = snapshotText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .associate { line ->
                val parts = line.split(Regex("\\s+"))
                parts[0] to parts[1]
            }
        if (snapshot != actual) {
            val changed = (snapshot.keys + actual.keys)
                .filter { snapshot[it] != actual[it] }
                .sorted()
            // Short on purpose: the CI annotation cap is
            // 900 chars and must carry the changed hashes
            // (the approved-list update road).
            fail(
                "changed $changed\n" +
                    changed.joinToString("\n") {
                        "$it ${actual[it]}"
                    }
            )
        }
    }

    @Test
    fun everyInbuiltSourceHoldsTheContract() {
        for (config in BundledDefaults.configs()) {
            val violations =
                SourceIsolation.contractViolations(config)
            assertTrue(
                "${config.id} breaks the source contract: " +
                    violations.joinToString("; "),
                violations.isEmpty()
            )
        }
    }

    @Test
    fun packPrecedenceIsPerSource() {
        val inbuilt = SourceIsolation
            .inbuiltDefinitionVersion("brightnovel")!!
        // A newer per-source version applies even when the
        // pack's base epoch is old: precedence is the
        // source's own version now.
        assertTrue(
            SourceIsolation.packOverrideApplies(
                "brightnovel", inbuilt + 1, packBaseEpoch = 0
            )
        )
        // Same version = already promoted into inbuilt;
        // the pack override retires by itself.
        assertFalse(
            SourceIsolation.packOverrideApplies(
                "brightnovel", inbuilt,
                BundledDefaults.BUNDLED_DEFINITIONS_EPOCH
            )
        )
        // Older per-source version never overlays, whatever
        // the pack epoch says.
        assertFalse(
            SourceIsolation.packOverrideApplies(
                "brightnovel", inbuilt - 1,
                BundledDefaults.BUNDLED_DEFINITIONS_EPOCH + 5
            )
        )
        // Legacy pack (no per-source version, e.g. Source
        // Pack v3): applies only while its base epoch is
        // at least the source's own version (1.9.13:
        // BrightNovel v15, so an epoch-14 legacy pack no
        // longer overlays it — the promotion retires it).
        // 1.9.14 strict: equal legacy epoch does NOT
        // overlay (double-churn); strictly greater does.
        assertFalse(
            SourceIsolation.packOverrideApplies(
                "brightnovel", 0, inbuilt
            )
        )
        assertTrue(
            SourceIsolation.packOverrideApplies(
                "brightnovel", 0,
                maxOf(BundledDefaults.BUNDLED_DEFINITIONS_EPOCH, inbuilt) + 1
            )
        )
        assertFalse(
            SourceIsolation.packOverrideApplies(
                "brightnovel", 0,
                BundledDefaults.BUNDLED_DEFINITIONS_EPOCH
            )
        )
        // A pack-only source has no inbuilt definition to
        // override.
        assertFalse(
            SourceIsolation.packOverrideApplies(
                "pack-only-example", 99, 99
            )
        )
    }

    private fun config(
        popularUrl: String?,
        latestUrl: String?
    ): DeclarativeConfig {
        fun shelf(url: String?) = url?.let {
            ListSpec(
                url = it,
                results = "div.card",
                title = "a.t",
                link = "a.t@href",
                cover = "img@src"
            )
        }
        return DeclarativeConfig(
            id = "pack-test",
            name = "Pack Test",
            baseUrl = "https://novels.example",
            popular = shelf(popularUrl),
            latest = shelf(latestUrl),
            details = DetailsSpec(
                chapters = ChapterListSpec(
                    list = "li.chap",
                    name = "a@text",
                    link = "a@href"
                )
            ),
            chapter = ChapterSpec(content = "div.text")
        )
    }

    @Test
    fun contractRejectsFakeSecondTab() {
        // Same URL under two labels.
        assertTrue(
            SourceIsolation.contractViolations(
                config(
                    "https://novels.example/list",
                    "https://novels.example/list"
                )
            ).isNotEmpty()
        )
        // Fragment-only difference: fragments never reach
        // the server, so it is the same list (ReadHive).
        assertTrue(
            SourceIsolation.contractViolations(
                config(
                    "https://novels.example/list#popular",
                    "https://novels.example/list#latest"
                )
            ).isNotEmpty()
        )
        // Real distinct shelves pass; one honest tab passes.
        assertTrue(
            SourceIsolation.contractViolations(
                config(
                    "https://novels.example/popular",
                    "https://novels.example/latest"
                )
            ).isEmpty()
        )
        assertTrue(
            SourceIsolation.contractViolations(
                config(null, "https://novels.example/latest")
            ).isEmpty()
        )
        // No catalogue door at all fails.
        assertTrue(
            SourceIsolation.contractViolations(
                config(null, null)
            ).isNotEmpty()
        )
    }

    @Test
    fun packCodecCarriesPerSourceVersionAndContract() {
        val good = ProviderPack(
            id = "test-pack",
            version = 1,
            date = "2026-12-25",
            baseEpoch = 0,
            formatVersion =
                ProviderPackCodec.FORMAT_VERSION_STORAGE,
            sources = listOf(
                PackSource(
                    id = "bundled-brightnovel",
                    name = "BrightNovel",
                    baseUrl = "https://novels.example",
                    config = config(
                        "https://novels.example/popular",
                        "https://novels.example/latest"
                    ).copy(id = "bundled-brightnovel"),
                    definitionVersion = 15
                )
            )
        )
        val parsed = ProviderPackCodec.parse(
            ProviderPackCodec.encode(good)
        )
        assertTrue(parsed is app.xreader.core.error.AppResult.Ok)
        val pack = (parsed as
            app.xreader.core.error.AppResult.Ok).value
        assertEquals(15, pack.sources[0].definitionVersion)

        // A fake-tab source rejects the whole pack.
        val fake = good.copy(
            sources = listOf(
                good.sources[0].copy(
                    config = config(
                        "https://novels.example/list#popular",
                        "https://novels.example/list#latest"
                    ).copy(id = "bundled-brightnovel")
                )
            )
        )
        assertTrue(
            ProviderPackCodec.parse(
                ProviderPackCodec.encode(fake)
            ) is app.xreader.core.error.AppResult.Err
        )
    }

    @Test
    fun overlayDocumentCarriesPerSourceVersion() {
        val cfg = config(
            "https://novels.example/popular",
            "https://novels.example/latest"
        ).copy(id = "brightnovel")
        val raw = SourcePackCodec.encodeDocument(cfg, 0, 15)
        val document = SourcePackCodec.parseDocument(
            raw, "brightnovel"
        )
        assertEquals(15, document?.definitionVersion)
        // Legacy documents without the field read as 0.
        val legacy = SourcePackCodec.parseDocument(
            SourcePackCodec.encodeDocument(cfg, 14),
            "brightnovel"
        )
        assertEquals(0, legacy?.definitionVersion)
        assertEquals(14, legacy?.baseEpoch)
    }

    @Test
    fun shippedPackFilesPassTheContract() {
        // The gate must prove the packs users already have
        // installed stay parseable under the contract: a
        // contract edit that rejects a shipped pack would
        // strand it (no names, no rollback, no uninstall).
        val candidates = listOf(
            "../packs/novels.json",
            "packs/novels.json",
            "../sourcepack/src/main/assets/xreader-pack.json",
            "sourcepack/src/main/assets/xreader-pack.json"
        )
        val found = candidates
            .map { java.io.File(it) }
            .filter { it.isFile }
            .distinctBy { it.name }
        assertEquals(
            "both shipped pack files must be in the tree",
            2, found.size
        )
        for (file in found) {
            val parsed = ProviderPackCodec.parse(file.readText())
            assertTrue(
                "${file.path} must parse under the contract",
                parsed is app.xreader.core.error.AppResult.Ok
            )
            val pack = (parsed as
                app.xreader.core.error.AppResult.Ok).value
            for (source in pack.sources) {
                assertTrue(
                    "${file.name}:${source.id} contract",
                    SourceIsolation
                        .contractViolations(source.config)
                        .isEmpty()
                )
            }
        }
    }
}
