package io.github.clacy44.creative.report

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

class ReportHtmlTest {
    private val report = sampleReport()
    private val bare = report.copy(legalFlags = emptyList(), failures = emptyList(), warnings = emptyList())

    @Test
    fun `the page names every creative's file`() {
        val html = reportHtml(report)
        report.creatives.forEach { assertContains(html, it.file) }
    }

    @Test
    fun `the summary line shows the total and the hero and compose times`() {
        assertContains(reportHtml(report), "Duration: 1234 ms (heroes 1100 ms, compose 120 ms)")
    }

    @Test
    fun `the page has a section for every product`() {
        val html = reportHtml(report)
        assertContains(html, "<h2>citrus-sparkling-water</h2>")
        assertContains(html, "<h2>sea-salt-dark-chocolate</h2>")
    }

    @Test
    fun `a failed check shows as FAIL and a passed one as PASS`() {
        val html = reportHtml(report)
        assertContains(html, ">FAIL</span> contrast")
        assertContains(html, ">PASS</span> logo")
    }

    @Test
    fun `text containing a less-than sign and an ampersand is escaped`() {
        val html = reportHtml(report.copy(warnings = listOf("a <b> & c")))
        assertContains(html, "a &lt;b&gt; &amp; c")
        assertFalse(html.contains("<b>"))
    }

    @Test
    fun `legal flag, failure and warning sections appear when they have content`() {
        val html = reportHtml(report)
        assertContains(html, "<h2>Legal flags</h2>")
        assertContains(html, "<h2>Failures</h2>")
        assertContains(html, "<h2>Warnings</h2>")
    }

    @Test
    fun `legal flag, failure and warning sections are left out when empty`() {
        val html = reportHtml(bare)
        assertFalse(html.contains("Legal flags"))
        assertFalse(html.contains("Failures"))
        assertFalse(html.contains("Warnings"))
    }
}
