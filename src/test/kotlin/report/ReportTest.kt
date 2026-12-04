package io.github.clacy44.creative.report

import io.github.clacy44.creative.check.CheckResult
import io.github.clacy44.creative.check.LegalFlag
import io.github.clacy44.creative.hero.HeroMode
import io.github.clacy44.creative.hero.HeroSource
import io.github.clacy44.creative.localize.MessageSource
import io.github.clacy44.creative.storage.LocalStorage
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.io.TempDir

/**
 * A small run with two products, one passed and one failed check, and one entry in each list, shared by both report
 * test files.
 */
internal fun sampleReport() = RunReport(
    campaignId = "summer-refresh",
    generator = "placeholder",
    heroMode = HeroMode.SINGLE,
    startedAt = "2026-01-01T00:00:00Z",
    durationMs = 1234,
    heroMs = 1100,
    composeMs = 120,
    imagesGenerated = 1,
    imagesReused = 2,
    creatives = listOf(
        CreativeReport(
            "citrus-sparkling-water", "9:16", "es-MX", "citrus-sparkling-water/9x16/es-MX.png",
            HeroSource.GENERATED_NOW, MessageSource.MACHINE_TRANSLATED,
            listOf(CheckResult("logo", true, "ok"), CheckResult("contrast", false, "3.1 against 4.5")),
        ),
        CreativeReport(
            "sea-salt-dark-chocolate", "1:1", "en", "sea-salt-dark-chocolate/1x1/en.png",
            HeroSource.SUPPLIED, MessageSource.SUPPLIED, emptyList(),
        ),
    ),
    legalFlags = listOf(LegalFlag("en", "cure", "A cure for thirst")),
    failures = listOf("no hero for tea"),
    warnings = listOf("placeholder used"),
)

class ReportTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `reportJson decodes back to an equal RunReport`() {
        val report = sampleReport()
        val decoded = Json.decodeFromString<RunReport>(reportJson(report))
        assertEquals(report, decoded)
        assertEquals(1100, decoded.heroMs)
        assertEquals(120, decoded.composeMs)
    }

    @Test
    fun `writeReport writes both files under the campaign folder`() {
        val report = sampleReport()
        writeReport(report, LocalStorage(dir))
        assertEquals(reportJson(report), Files.readString(dir.resolve("summer-refresh/report.json")))
        assertEquals(reportHtml(report), Files.readString(dir.resolve("summer-refresh/report.html")))
    }
}
