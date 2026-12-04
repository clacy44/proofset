package io.github.clacy44.creative.report

import io.github.clacy44.creative.check.CheckResult
import io.github.clacy44.creative.check.LegalFlag
import io.github.clacy44.creative.hero.HeroMode
import io.github.clacy44.creative.hero.HeroSource
import io.github.clacy44.creative.localize.MessageSource
import io.github.clacy44.creative.storage.Storage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val prettyJson = Json {
    prettyPrint = true
    // Write empty lists too, so report.json always has the same keys whatever the run found.
    encodeDefaults = true
}

/**
 * One finished creative. [product] is the product id, [ratio] the label such as "9:16", and [file] its path
 * relative to the campaign folder with forward slashes, such as "citrus-sparkling-water/9x16/es-MX.png".
 */
@Serializable
data class CreativeReport(
    val product: String,
    val ratio: String,
    val locale: String,
    val file: String,
    val heroSource: HeroSource,
    val messageSource: MessageSource,
    val checks: List<CheckResult>,
)

/**
 * Everything one run did. [imagesGenerated] against [imagesReused] is the cost story, because generation is what costs money.
 * [failures] are products or creatives that could not be produced, [warnings] are things a person should know,
 * and [startedAt] is an ISO-8601 instant supplied by the caller so this code never reads the clock. [durationMs] is the
 * whole run in milliseconds, of which [heroMs] is stage 4 (finding or generating the hero images, the slow step that
 * costs money) and [composeMs] is stages 5 to 7 (compose, check and save every creative).
 */
@Serializable
data class RunReport(
    val campaignId: String,
    val generator: String,
    val heroMode: HeroMode,
    val startedAt: String,
    val durationMs: Long,
    val heroMs: Long,
    val composeMs: Long,
    val imagesGenerated: Int,
    val imagesReused: Int,
    val creatives: List<CreativeReport>,
    val legalFlags: List<LegalFlag> = emptyList(),
    val failures: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
)

/** The report as pretty-printed JSON, the machine-readable record of the run. */
fun reportJson(report: RunReport): String = prettyJson.encodeToString(report)

/** Writes report.json and report.html into the campaign's folder, so a person can open the page next to the images. */
fun writeReport(report: RunReport, output: Storage) {
    output.write("${report.campaignId}/report.json", reportJson(report).toByteArray(Charsets.UTF_8))
    output.write("${report.campaignId}/report.html", reportHtml(report).toByteArray(Charsets.UTF_8))
}
