package io.github.clacy44.creative.pipeline.report

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.LegalFlag
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.hero.HeroMode
import io.github.clacy44.creative.pipeline.hero.HeroSource
import io.github.clacy44.creative.pipeline.localize.MessageSource
import io.github.clacy44.creative.pipeline.storage.Storage
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val prettyJson = Json {
    prettyPrint = true
    // Write empty lists too, so report.json always has the same keys whatever the run found.
    encodeDefaults = true
}

/**
 * One finished creative. [product] is the product id, [format] the format id (also its folder) and [size] its pixels
 * such as "1080x1080". [file] is the image's path relative to the campaign folder with forward slashes, such as
 * "citrus-sparkling-water/social-square/es-MX.png", and [document] the creative document saved beside it
 * ("citrus-sparkling-water/social-square/es-MX.json"). [template] is the template that laid it out and [heroShape] the
 * shape of the generated hero it uses, such as "1:1". [heroFromReference] is true when the hero was generated from the
 * product's reference photo. [outcomes] is every check of the review, passes included, and [worst] the worst of their
 * statuses.
 */
@Serializable
data class CreativeReport(
    val product: String,
    val format: String,
    val size: String,
    val locale: String,
    val file: String,
    val document: String,
    val template: String,
    val heroShape: String,
    val heroSource: HeroSource,
    val heroFromReference: Boolean = false,
    val messageSource: MessageSource,
    val outcomes: List<CheckOutcome>,
    val worst: Status
)

/**
 * Everything one run did. [imagesGenerated] against [imagesReused] is the cost story, because generation is what costs
 * money. [failures] are products or creatives that could not be produced, [warnings] are things a person should know,
 * and [startedAt] is an ISO-8601 instant supplied by the caller so this code never reads the clock. [durationMs] is the
 * pipeline's own work in milliseconds (prepareRun and finishRun, not the time between them), of which [heroMs] is stage
 * 4 (finding or generating the hero images, the slow step that costs money) and [composeMs] is stages 5 to 7 (lay out,
 * render, review and save every creative). [template] and [formats] (format ids) say what the run made, and
 * [layoutFailures] lists each creative the layout could not place, with its reason.
 */
@Serializable
data class RunReport(
    val campaignId: String,
    val generator: String,
    val heroMode: HeroMode,
    val template: String,
    val formats: List<String>,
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
    val layoutFailures: List<LayoutFailure> = emptyList()
)

/**
 * How many creatives have [status] as their worst status, for the summary line. A creative with several findings counts
 * once, under the worst of them, so the numbers add up to at most the number of creatives.
 */
fun RunReport.count(status: Status): Int = creatives.count { it.worst == status }

/** The report as pretty-printed JSON, the machine-readable record of the run. */
fun reportJson(report: RunReport): String = prettyJson.encodeToString(report)

/** Writes report.json and report.html into the campaign's folder, so a person can open the page next to the images. */
fun writeReport(report: RunReport, output: Storage) {
    output.write("${report.campaignId}/report.json", reportJson(report).toByteArray(Charsets.UTF_8))
    output.write("${report.campaignId}/report.html", reportHtml(report).toByteArray(Charsets.UTF_8))
}
