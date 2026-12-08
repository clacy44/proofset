package io.github.clacy44.creative.pipeline.report

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.hero.HeroSource
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReportHtmlTest {
    private val report = sampleReport()
    private val bare = report.copy(
        legalFlags = emptyList(),
        failures = emptyList(),
        warnings = emptyList(),
        layoutFailures = emptyList()
    )

    @Test
    fun `the page names every creative's file`() {
        val html = reportHtml(report)
        report.creatives.forEach { assertContains(html, it.file) }
    }

    @Test
    fun `a creative made from a reference photo shows its hero source followed by the suffix`() {
        val fromReference = report.copy(creatives = report.creatives.map { it.copy(heroSource = HeroSource.GENERATED_NOW, heroFromReference = true) })
        val html = reportHtml(fromReference)
        assertContains(html, "hero: GENERATED_NOW from the reference photo (1:1) | message: MACHINE_TRANSLATED")
        assertContains(html, "hero: GENERATED_NOW from the reference photo (1:1) | message: SUPPLIED")
    }

    @Test
    fun `only the creative made from a reference photo shows the suffix`() {
        val first = report.creatives.first().copy(heroFromReference = true)
        val html = reportHtml(report.copy(creatives = listOf(first, report.creatives.last())))
        assertContains(html, "hero: GENERATED_NOW from the reference photo (1:1) | message")
        assertContains(html, "hero: SUPPLIED (1:1) | message: SUPPLIED")
    }

    @Test
    fun `no suffix appears when no creative was made from a reference photo`() {
        assertFalse(reportHtml(report).contains("reference photo"))
    }

    @Test
    fun `the summary line shows the total and the hero and compose times`() {
        assertContains(reportHtml(report), "Duration: 1234 ms (heroes 1100 ms, compose 120 ms)")
    }

    @Test
    fun `the header names the template and counts creatives by their worst status`() {
        val html = reportHtml(report)
        assertContains(html, "Template: diagonal")
        assertContains(
            html,
            "2 creatives: <span class=\"blocking\">0 blocking</span>, <span class=\"warning\">1 with warnings</span>"
        )
    }

    @Test
    fun `a creative with two warnings and a blocking finding counts once, under its worst status`() {
        val two = report.creatives.first().let {
            it.copy(
                outcomes = it.outcomes + CheckOutcome("safe_area", Status.WARNING, "Outside the safe area."),
                worst = Status.WARNING
            )
        }
        val blocking = report.creatives.last().copy(
            outcomes = listOf(
                CheckOutcome("placeholder_image", Status.BLOCKING, "x"),
                CheckOutcome("missing_image", Status.BLOCKING, "y")
            ),
            worst = Status.BLOCKING
        )
        val counted = report.copy(creatives = listOf(two, blocking))
        assertEquals(1, counted.count(Status.WARNING))
        assertEquals(1, counted.count(Status.BLOCKING))
        assertContains(
            reportHtml(counted),
            "2 creatives: <span class=\"blocking\">1 blocking</span>, <span class=\"warning\">1 with warnings</span>"
        )
    }

    @Test
    fun `the page has a section for every product`() {
        val html = reportHtml(report)
        assertContains(html, "<h2>citrus-sparkling-water</h2>")
        assertContains(html, "<h2>sea-salt-dark-chocolate</h2>")
    }

    @Test
    fun `each product has one row per locale`() {
        val two = report.creatives.first().let { first ->
            report.copy(creatives = listOf(first, first.copy(locale = "en", file = "x/en.png", document = "x/en.json")))
        }
        val html = reportHtml(two)
        assertContains(html, "<h3>es-MX</h3>")
        assertContains(html, "<h3>en</h3>")
    }

    @Test
    fun `a card shows its format, size and worst status, and lists only the outcomes that are not a pass`() {
        val html = reportHtml(report)
        assertContains(html, "social-square | 1080x1080 | <span class=\"status warning\">WARNING</span>")
        assertContains(html, "story | 1080x1920 | <span class=\"status pass\">PASS</span>")
        assertContains(html, "<span class=\"status warning\">WARNING</span> text_contrast: The headline has contrast 3.1 to 1 and needs 4.5.")
        assertFalse(html.contains("logo_present"))
    }

    @Test
    fun `cards come in the order the creatives were made`() {
        val html = reportHtml(
            report.copy(
                creatives = listOf(
                    report.creatives[0],
                    report.creatives[0].copy(format = "story", file = "a/story/es-MX.png")
                )
            )
        )
        assertTrue(html.indexOf("social-square | ") < html.indexOf("story | "))
    }

    @Test
    fun `text containing a less-than sign and an ampersand is escaped`() {
        val html = reportHtml(report.copy(warnings = listOf("a <b> & c")))
        assertContains(html, "a &lt;b&gt; &amp; c")
        assertFalse(html.contains("<b>"))
    }

    @Test
    fun `legal flag, failure, layout failure and warning sections appear when they have content`() {
        val html = reportHtml(report)
        assertContains(html, "<h2>Legal flags</h2>")
        assertContains(html, "<h2>Failures</h2>")
        assertContains(html, "<h2>Layout failures</h2>")
        assertContains(html, "<h2>Warnings</h2>")
    }

    @Test
    fun `a layout failure is listed with its format, its slot in plain words and its reason`() {
        assertContains(
            reportHtml(report),
            "citrus-sparkling-water skyscraper en (diagonal): the headline: the headline needs 5 lines at the 14 px minimum; this column allows 3"
        )
    }

    @Test
    fun `legal flag, failure, layout failure and warning sections are left out when empty`() {
        val html = reportHtml(bare)
        assertFalse(html.contains("Legal flags"))
        assertFalse(html.contains("Failures"))
        assertFalse(html.contains("Warnings"))
    }

    @Test
    fun `the escaped text round-trips for a quote in a legal flag`() {
        assertEquals(1, Regex("&quot;cure&quot;").findAll(reportHtml(report)).count())
    }
}
