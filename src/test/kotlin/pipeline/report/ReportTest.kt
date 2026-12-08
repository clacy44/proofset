package io.github.clacy44.creative.pipeline.report

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.LegalFlag
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.hero.HeroMode
import io.github.clacy44.creative.pipeline.hero.HeroSource
import io.github.clacy44.creative.pipeline.localize.MessageSource
import io.github.clacy44.creative.pipeline.storage.impl.LocalStorage
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.io.TempDir

/**
 * A small run with two products, one passed and one warning outcome, and one entry in each list, shared by both report
 * test files.
 */
internal fun sampleReport() = RunReport(
    campaignId = "summer-refresh",
    generator = "placeholder",
    heroMode = HeroMode.SINGLE,
    template = "diagonal",
    formats = listOf("social-square", "story"),
    startedAt = "2026-01-01T00:00:00Z",
    durationMs = 1234,
    heroMs = 1100,
    composeMs = 120,
    imagesGenerated = 1,
    imagesReused = 2,
    creatives = listOf(
        CreativeReport(
            product = "citrus-sparkling-water",
            format = "social-square",
            size = "1080x1080",
            locale = "es-MX",
            file = "citrus-sparkling-water/social-square/es-MX.png",
            document = "citrus-sparkling-water/social-square/es-MX.json",
            template = "diagonal",
            heroShape = "1:1",
            heroSource = HeroSource.GENERATED_NOW,
            messageSource = MessageSource.MACHINE_TRANSLATED,
            outcomes = listOf(
                CheckOutcome("logo_present", Status.PASS, "Logo is unchanged."),
                CheckOutcome(
                    "text_contrast",
                    Status.WARNING,
                    "The headline has contrast 3.1 to 1 and needs 4.5.",
                    "headline",
                    "3.1 to 1",
                    "4.5 to 1"
                )
            ),
            worst = Status.WARNING
        ),
        CreativeReport(
            product = "sea-salt-dark-chocolate", format = "story", size = "1080x1920", locale = "en",
            file = "sea-salt-dark-chocolate/story/en.png", document = "sea-salt-dark-chocolate/story/en.json",
            template = "diagonal", heroShape = "1:1", heroSource = HeroSource.SUPPLIED,
            messageSource = MessageSource.SUPPLIED, outcomes = emptyList(), worst = Status.PASS
        )
    ),
    legalFlags = listOf(LegalFlag("en", "cure", "A cure for thirst")),
    failures = listOf("no hero for tea"),
    warnings = listOf("placeholder used"),
    layoutFailures = listOf(
        LayoutFailure(
            "diagonal",
            "skyscraper",
            "citrus-sparkling-water",
            "en",
            "headline",
            "the headline needs 5 lines at the 14 px minimum; this column allows 3",
            5.0,
            3.0
        )
    )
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
    fun `report json carries heroFromReference for every creative`() {
        val first = sampleReport().creatives.first()
        val report = sampleReport().copy(
            creatives = listOf(first.copy(heroFromReference = true), sampleReport().creatives.last())
        )
        val json = reportJson(report)
        assertEquals(1, Regex("\"heroFromReference\": true").findAll(json).count())
        assertEquals(1, Regex("\"heroFromReference\": false").findAll(json).count())
        assertEquals(report, Json.decodeFromString<RunReport>(json))
    }

    @Test
    fun `a report written before heroFromReference existed decodes with it false`() {
        val old = reportJson(sampleReport()).lines().filter { "heroFromReference" !in it }.joinToString("\n")
        assertTrue(Json.decodeFromString<RunReport>(old).creatives.none { it.heroFromReference })
    }

    @Test
    fun `report json names the template, the formats, the document and the worst status of each creative`() {
        val json = reportJson(sampleReport())
        assertTrue("\"template\": \"diagonal\"" in json)
        assertTrue("\"formats\": [" in json)
        assertTrue("\"document\": \"sea-salt-dark-chocolate/story/en.json\"" in json)
        assertTrue("\"worst\": \"warning\"" in json)
        assertTrue("\"heroSource\": \"generatedNow\"" in json)
        assertTrue("\"layoutFailures\": [" in json)
    }

    @Test
    fun `writeReport writes both files under the campaign folder`() {
        val report = sampleReport()
        writeReport(report, LocalStorage(dir))
        assertEquals(reportJson(report), Files.readString(dir.resolve("summer-refresh/report.json")))
        assertEquals(reportHtml(report), Files.readString(dir.resolve("summer-refresh/report.html")))
    }
}
