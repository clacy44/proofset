package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentFinishedWith
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.document.store.DocKey
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The name of a rider's layer: "rider-N-<kind>" with the number of its part after it. */
private val riderSlot = Regex("^rider-\\d+-([a-z]+)(?:-\\d+)?$")

/** The visible rider layers of [document] with their boxes, as a list of lines to compare. */
private fun riderBoxes(document: CreativeDocument): List<String> = document.layers
    .filter { it.visible && it.opacity > 0.0 && it.slot?.let(riderSlot::matches) == true }
    .map { "${it.slot} ${it.x},${it.y},${it.width},${it.height}" }

/** [boxes] of what [result] built, or null where it did not build. */
private fun boxesOf(result: BuildResult): List<String>? = (result as? BuildResult.Built)?.document?.let(::riderBoxes)

/**
 * What the sentences about a design's devices are read from is what the studio draws: for every design a replay saves, every product, every
 * language and every size of the campaign, the rider layers of the build the reading makes ([LayoutContext.drawnContents]) are those of the
 * studio's own build of the creative, box for box. The control is the reading as it was made before, from the first product in the market's
 * language: it must differ from the studio's pictures (the first language of the copy) where the market's language is not that one. Runs the
 * replay of the class it builds on, and takes the same variables.
 */
@Tag("slow")
class DeviceReadingsMatchStudioTest : LayoutReplayTest() {
    private val mismatches = mutableListOf<String>()
    private val control = mutableListOf<String>()
    private val seconds = mutableListOf<String>()
    private var compared = 0
    private var logFolder: Path? = null

    override suspend fun afterSaved(app: StudioApp, campaign: Campaign, layoutId: String, name: String, out: Path) {
        logFolder = out

        val context = app.layoutContexts.layoutContext(campaign.id)
        val template = app.layoutChoice.templateFor(layoutId, campaign.brandId, allowCandidate = true)
        val formats = campaign.formatIds.mapNotNull { app.formats.find(it) }
        val tokens = context.proof.tokens
        val fonts = context.proof.fonts

        fun read(content: CreativeContent, format: Format): List<String>? =
            boxesOf(buildDocumentFinishedWith(template, format, content, tokens, fonts))

        suspend fun studio(product: String, locale: String, format: Format): List<String>? =
            boxesOf(app.documentBuilder.freshDocument(campaign, DocKey(product, format.id, locale), layoutId, allowCandidate = true))

        for ((key, content) in context.drawnContents) {
            for (format in formats) {
                val built = studio(key.first, key.second, format)
                val reading = read(content, format)

                compared++

                if (built != reading)
                    mismatches += "$name ${key.first} ${key.second} ${format.width}x${format.height}: the studio draws $built, the reading builds $reading"
            }
        }

        val product = campaign.brief.products.first().id
        val first = campaign.copy.keys.first()
        val market = campaign.brief.market.locale
        val today = context.drawnContents[product to market] ?: context.drawnContents.getValue(product to first)
        val differing = formats.mapNotNull { format ->
            val built = studio(product, first, format)
            val reading = read(today, format)

            if (built != reading) "${format.width}x${format.height}: the studio draws $built, the earlier reading builds $reading" else null
        }

        control += if (market == first) {
            "$name: the market's language is the first language of the copy, so the earlier reading is the studio's"
        } else {
            "$name: the reading made from $market and the first product differs from the studio's pictures in $first at ${differing.size} of ${formats.size} sizes" + differing.firstOrNull()?.let { "; first, $it" }.orEmpty()
        }

        for (count in listOf(1, 2, 4)) {
            val used = context.drawnContents.values.toList().let { all -> List(count) { all[it % all.size] } }
            val start = System.nanoTime()

            for (content in used)
                for (format in formats)
                    read(content, format)

            seconds += "$name: ${"%.1f".format((System.nanoTime() - start) / 1e9)} s for $count creatives a size at ${formats.size} sizes"
        }
    }

    override fun concluded() {
        val text = (listOf("compared $compared builds of the reading with the studio's; ${mismatches.size} differ") + mismatches.take(20) + control + seconds).joinToString("\n")

        logFolder?.let { Files.writeString(it.resolve("readings-match.txt"), text) }
        println(text)

        assertTrue(compared > 0, "no design was compared")
        assertTrue(mismatches.isEmpty(), mismatches.take(20).joinToString("\n"))
        val applicable = control.filter { it.contains(" differs from the studio's pictures ") }

        assertTrue(
            applicable.isEmpty() || applicable.any { !it.contains(" at 0 of ") },
            "the control found no difference between the earlier reading and the studio's pictures: " + control.joinToString("; ")
        )
    }
}
