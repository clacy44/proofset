package io.github.clacy44.creative.report

import io.github.clacy44.creative.check.CheckResult
import io.github.clacy44.creative.check.LegalFlag

private const val STYLE = """
body { font-family: system-ui, sans-serif; background: #f6f6f4; color: #222; margin: 2rem; }
h1, h2 { margin-bottom: 0.3rem; }
.cards { display: flex; flex-wrap: wrap; gap: 1rem; }
.card { background: #fff; border: 1px solid #ddd; border-radius: 6px; padding: 0.6rem; }
.card img { height: 320px; display: block; }
.pass { color: #1a7f37; }
.fail { color: #b3261e; }
"""

/** The run as one self-contained HTML page, so a reviewer can see every creative and every check without any tooling. */
fun reportHtml(report: RunReport): String = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<title>${escape(report.campaignId)}</title>
<style>$STYLE</style>
</head>
<body>
${header(report)}
${listSection("Legal flags", report.legalFlags.map { legalFlagText(it) })}
${listSection("Failures", report.failures)}
${listSection("Warnings", report.warnings)}
${productSections(report.creatives)}
</body>
</html>
"""

private fun escape(text: String) = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private fun legalFlagText(flag: LegalFlag) = "${flag.locale}: \"${flag.word}\" in \"${flag.message}\""

private fun header(report: RunReport) = """
<h1>${escape(report.campaignId)}</h1>
<p>Generator: ${escape(report.generator)} | Hero mode: ${report.heroMode} |
Duration: ${report.durationMs} ms (heroes ${report.heroMs} ms, compose ${report.composeMs} ms) |
Images generated: ${report.imagesGenerated} | Images reused: ${report.imagesReused}</p>
"""

private fun listSection(title: String, items: List<String>) =
    if (items.isEmpty()) "" else "<h2>$title</h2>\n<ul>\n${items.joinToString("\n") { "<li>${escape(it)}</li>" }}\n</ul>"

private fun productSections(creatives: List<CreativeReport>) =
    creatives.groupBy { it.product }.entries.joinToString("\n") { (product, ofProduct) -> productSection(product, ofProduct) }

private fun productSection(product: String, creatives: List<CreativeReport>) = """
<h2>${escape(product)}</h2>
<div class="cards">
${creatives.joinToString("\n") { card(it) }}
</div>
"""

private fun card(creative: CreativeReport) = """
<div class="card">
<img src="${escape(creative.file)}" alt="${escape(creative.file)}">
<p>${escape(creative.ratio)} | ${escape(creative.locale)} | hero: ${creative.heroSource} | message: ${creative.messageSource}</p>
<ul>
${creative.checks.joinToString("\n") { checkItem(it) }}
</ul>
</div>
"""

private fun checkItem(check: CheckResult): String {
    val (css, label) = if (check.passed) "pass" to "PASS" else "fail" to "FAIL"
    return """<li><span class="$css">$label</span> ${escape(check.name)}: ${escape(check.detail)}</li>"""
}
