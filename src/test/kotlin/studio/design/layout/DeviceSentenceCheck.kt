package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.job.model.Job
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** What a set of corners is called in a line of the report: "top left and bottom right", or "nothing" for none. */
private fun wordsOf(corners: Set<FrameCorner>): String =
    if (corners.isEmpty()) "nothing" else FrameCorner.entries.filter { it in corners }.joinToString(" and ") { it.words }

/** The sizes of [claim]'s class where the drawing differs from what the claim says, each as "at <size>: drawn <corners>". */
private fun differences(claim: DeviceClaim, sizes: List<SizeDrawing>): List<String> =
    sizes.mapNotNull { size ->
        val corners = size.drawn[claim.device]
        val here = corners.orEmpty()

        val holds = when (claim.kind) {
            ClaimKind.CORNERS -> corners != null && here == claim.corners && (!claim.onlyOne || here.size == 1)
            ClaimKind.DRAWN -> corners != null
            ClaimKind.ABSENT -> corners == null
            ClaimKind.CORNER_ABSENT -> claim.corners.none { it in here }
            ClaimKind.SOMETIMES -> true
        }

        if (holds) null else "at ${size.label}: drawn ${wordsOf(here)}"
    }

/** What is wrong with a sentence that says some creatives of the class draw the device and some do not: it is drawn by all of them, or by none. */
private fun mixedDifference(claim: DeviceClaim, sizes: List<SizeDrawing>): List<String> {
    val drawn = sizes.count { claim.device in it.drawn }

    return when (drawn) {
        0 -> listOf("drawn at none of the ${sizes.size} creatives of the class")
        sizes.size -> listOf("drawn at all of the ${sizes.size} creatives of the class")
        else -> emptyList()
    }
}

/**
 * The sentences that tell a class and device drawn while another tells it taken out, each with its line: one for each sentence that tells
 * the device drawn.
 */
private fun contradictions(claims: List<DeviceClaim>): List<Pair<String, String>> =
    claims.filter { it.kind == ClaimKind.CORNERS || it.kind == ClaimKind.DRAWN || it.kind == ClaimKind.SOMETIMES }.mapNotNull { drawn ->
        val removed = claims.firstOrNull { it.kind == ClaimKind.ABSENT && it.shape == drawn.shape && it.device == drawn.device && it.sentence != drawn.sentence }
        val line = removed?.let { "FALSE: ${drawn.sentence} at the ${drawn.shape.name.lowercase()}: the same class and device is told taken out: ${it.sentence}" }

        line?.let { drawn.sentence to it }
    }

/**
 * Compares the device [sentences] of one design with what its built [sizes] draw: a sentence that names corners must name exactly the corners
 * drawn at every size of its class (a corner is the quadrant of the center of a layer's box inside the frame), "only this stroke" means one
 * corner, a sentence that tells a device drawn needs its layer at every size, one that tells it left out needs none, and no class and device
 * may be told both. A sentence that mentions a device and that no form reads is listed as not read, and so is one whose class has no built size.
 */
internal fun checkDeviceSentences(sentences: List<String>, sizes: List<SizeDrawing>): DeviceSentenceResult {
    val claims = mutableListOf<DeviceClaim>()
    val notRead = mutableListOf<String>()

    for (sentence in sentences.distinct()) {
        val read = parseSizeSentence(sentence).ifEmpty { listOfNotNull(parseDeviceSentence(sentence)) }

        if (read.isNotEmpty())
            claims += read
        else if (mentionsDevice(sentence))
            notRead += sentence
    }

    val falseLines = mutableListOf<String>()
    val falseSentences = mutableSetOf<String>()
    val checked = mutableSetOf<String>()

    for (claim in claims) {
        val built = sizes.filter { it.shape == claim.shape && claim.speaksOf(it.size) }

        if (built.isEmpty()) {
            notRead += "${claim.sentence} (no size of the ${claim.shape.name.lowercase()} class builds)"
            continue
        }

        checked += claim.sentence
        val wrong = if (claim.kind == ClaimKind.SOMETIMES) mixedDifference(claim, built) else differences(claim, built)

        if (wrong.isNotEmpty()) {
            falseLines += "FALSE: ${claim.sentence} ${wrong.joinToString("; ")}"
            falseSentences += claim.sentence
        }
    }

    val told = contradictions(claims)
    falseSentences += told.map { it.first }

    return DeviceSentenceResult(checked.size, falseSentences.size, falseLines + told.map { it.second }, notRead)
}

/**
 * Every built size of the saved design [layoutId], for each creative of [campaign]: each product in each language it carries, at each of its sizes,
 * read for the devices it draws.
 */
internal suspend fun drawingsOf(app: StudioApp, campaign: Campaign, layoutId: String): List<SizeDrawing> {
    val template = app.layoutChoice.templateFor(layoutId, campaign.brandId, true)
    val sizes = mutableListOf<SizeDrawing>()

    for ((number, product) in campaign.brief.products.withIndex()) {
        for (locale in app.campaignViews.locales(campaign)) {
            for (format in campaign.formatIds.mapNotNull { app.formats.find(it) }) {
                val key = app.docKeys.canonicalKey(campaign.id, DocKey(product.id, format.id, locale))
                val built = app.documentBuilder.freshDocument(campaign, key, layoutId, allowCandidate = true) as? BuildResult.Built ?: continue
                val shape: AspectClass = layoutClassOf(template, format)

                sizes += drawingOf(built.document, layoutArtboardOf(template, format), shape, "${format.id} of product ${number + 1} in $locale", "${format.width}x${format.height}")
            }
        }
    }

    return sizes
}

/** The sentences that the mends of candidate [index] of [job] tell, as the replay's report lists them. */
internal fun mendedSentences(job: Job, index: Int): List<String> =
    job.events("layoutMended").filter { it.data?.get("index")?.jsonPrimitive?.content?.toIntOrNull() == index }.flatMap { event ->
        event.data?.get("sentences")?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    }

/**
 * Checks the device sentences of candidate [index] of [job], the saved design [layoutId], against the builds of every size of [campaign] and
 * writes the lines to [text] under [stem]: each false sentence ("FALSE: ... at <size>: drawn ..."), each sentence not read, and the count.
 * The number of false sentences.
 */
internal suspend fun deviceSentenceCheck(
    app: StudioApp,
    campaign: Campaign,
    layoutId: String,
    stem: String,
    job: Job,
    index: Int,
    text: StringBuilder
): Int {
    val result = checkDeviceSentences(mendedSentences(job, index), drawingsOf(app, campaign, layoutId))

    text.appendLine("  DEVICE SENTENCES $stem")
    result.lines().forEach { text.appendLine("  $it") }

    return result.falseCount
}
