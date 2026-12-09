package io.github.clacy44.creative.pipeline.report

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.LegalFlag
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.slotSentenceName
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure

private const val STYLE = """
body { font-family: system-ui, sans-serif; background: #f6f6f4; color: #222; margin: 2rem; }
h1, h2, h3 { margin-bottom: 0.3rem; }
h2 { margin-top: 2rem; }
h3 { margin-top: 1.2rem; font-size: 1rem; color: #555; }
.cards { display: flex; flex-wrap: wrap; gap: 1rem; align-items: flex-start; }
.card { background: #fff; border: 1px solid #ddd; border-top-width: 4px; border-radius: 6px; padding: 0.6rem; max-width: 300px; margin: 0; }
.card img { display: block; max-width: 280px; max-height: 280px; background: #eee; }
.card figcaption { font-size: 0.85rem; margin-top: 0.4rem; }
.card ul { margin: 0.3rem 0 0; padding-left: 1.1rem; }
.card.pass { border-top-color: #1a7f37; }
.card.info { border-top-color: #4a7bb7; }
.card.notchecked { border-top-color: #8a6d00; }
.card.warning { border-top-color: #c47f00; }
.card.blocking { border-top-color: #b3261e; }
.pass { color: #1a7f37; }
.info { color: #2c5d9a; }
.notchecked { color: #8a6d00; }
.warning { color: #a86400; }
.blocking { color: #b3261e; }
.status { font-weight: 600; }
"""

/**
 * The run as one self-contained HTML page, so a reviewer can see every creative and everything the review found without
 * any tooling.
 */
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
${listSection("Layout failures", report.layoutFailures.map { layoutFailureText(it) })}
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

private fun layoutFailureText(failure: LayoutFailure) =
    "${failure.productId} ${failure.formatId} ${failure.locale} (${failure.templateId}): " +
        "${slotSentenceName(failure.slot)}: ${failure.reason}"

private fun header(report: RunReport): String {
    val blocking = report.count(Status.BLOCKING)
    val warnings = report.count(Status.WARNING)

    return """
<h1>${escape(report.campaignId)}</h1>
<p>Template: ${escape(report.template)} | Formats: ${report.formats.size} | Generator: ${escape(report.generator)} | Hero mode: ${report.heroMode} |
Duration: ${report.durationMs} ms (heroes ${report.heroMs} ms, compose ${report.composeMs} ms) |
Images generated: ${report.imagesGenerated} | Images reused: ${report.imagesReused}</p>
<p>${report.creatives.size} creatives: <span class="blocking">$blocking blocking</span>, <span class="warning">$warnings with warnings</span></p>
"""
}

private fun listSection(title: String, items: List<String>): String {
    if (items.isEmpty()) return ""

    val entries = items.joinToString("\n") { "<li>${escape(it)}</li>" }

    return "<h2>$title</h2>\n<ul>\n$entries\n</ul>"
}

private fun productSections(creatives: List<CreativeReport>) = creatives
    .groupBy { it.product }
    .entries
    .joinToString("\n") { (product, ofProduct) -> productSection(product, ofProduct) }

// One row per locale; within it the cards keep the order the creatives were made in, which is the format table's order.
private fun productSection(product: String, creatives: List<CreativeReport>) = """
<h2>${escape(product)}</h2>
${creatives.groupBy { it.locale }.entries.joinToString("\n") { (locale, ofLocale) -> localeRow(locale, ofLocale) }}
"""

private fun localeRow(locale: String, creatives: List<CreativeReport>) = """
<h3>${escape(locale)}</h3>
<div class="cards">
${creatives.joinToString("\n") { card(it) }}
</div>
"""

private fun card(creative: CreativeReport): String {
    val shown = creative.outcomes.filter { it.status != Status.PASS }
    val outcomeList = if (shown.isEmpty()) "" else "<ul>\n" + shown.joinToString("\n") { outcomeItem(it) } + "\n</ul>"

    return """
<figure class="card ${css(creative.worst)}">
<a href="${escape(creative.file)}"><img src="${escape(creative.file)}" alt="${escape(creative.file)}" loading="lazy"></a>
<figcaption>
<div>${escape(creative.format)} | ${escape(creative.size)} | <span class="status ${css(creative.worst)}">${label(creative.worst)}</span></div>
<div>hero: ${heroLabel(creative)} (${escape(creative.heroShape)}) | message: ${creative.messageSource}</div>
$outcomeList
</figcaption>
</figure>
"""
}

private fun heroLabel(creative: CreativeReport) =
    if (creative.heroFromReference) {
        "${creative.heroSource} from the reference photo"
    } else {
        creative.heroSource.toString()
    }

private fun css(status: Status) = status.name.replace("_", "").lowercase()

private fun label(status: Status) = status.name.replace("_", " ")

private fun outcomeItem(outcome: CheckOutcome): String =
    """<li><span class="status ${css(outcome.status)}">${label(outcome.status)}</span> """ +
        """${escape(outcome.check)}: ${escape(outcome.message)}</li>"""
