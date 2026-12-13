package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Origin
import io.github.clacy44.creative.pipeline.document.mergeRebuild
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.fit.veilLab
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag

/** The sentence that closes a headline edited in the tests below: the words change and nothing else does. */
private const val EDIT = " on every trail"

/** One design under test: its [name], its compiled [template], the brand's [tokens] and the [contents] of its two products, each with the located subject the recorded run found. */
private class RecordedDesign(val name: String, val template: Template, val tokens: BrandTokens, val contents: List<CreativeContent>)

/**
 * A creative that is rebuilt as the studio rebuilds it (a fresh build with no closer whose finish judges against the saved creative, merged with the saved layers, the crop settled by [closerSettled])
 * is measured against the document the production run built and saved (the finish with the closer): at every size, and for each of the design's two products, whether every layer's box and property, the
 * crop, the zoom told and the origin's notes are the same. A rebuild after an edit of the words alone is measured against the saved document and the production run for the edited words: the photograph's window is the production's, the crop is the saved one, kept while it stands, or the production's, and the logo's seat is the production's.
 * The designs are the recorded ones of the test resources; the made designs of a workspace are measured too where REBUILD_DESIGNS names its layouts folder (REBUILD_FROM and REBUILD_TO, counted from 0, choose
 * which; the table is written to build/rebuild-unedited).
 */
@Tag("slow")
class RebuildUneditedTest {
    private val formats = builtInFormats()
    private val json = Json
    private val strideonBrand = galleryBrands.first { it.id == "strideon" }
    private val larkwell = exampleBrands.first { it.id == "larkwell" }

    private fun planOf(text: String): LayoutPlan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(text, PlanForm.STORED)).value

    private fun designOf(name: String, plan: LayoutPlan, id: String, strideonDesign: Boolean): RecordedDesign {
        val compiled = compilePlan(plan, id)
        val template = (compiled as? PlanResult.Ok<Template>)?.value ?: error("$name: ${(compiled as PlanResult.Refused).problems}")
        val pictures = if (strideonDesign) strideon else veilLab
        val contents = (0..1).map { index ->
            val content = if (strideonDesign) strideonBrand.content(strideonBrand.productIds[index], "en") else larkwell.content(larkwell.products[index], "en")

            content.copy(heroSubject = pictures[index].facts.heroSubject())
        }

        return RecordedDesign(name, template, if (strideonDesign) strideonBrand.tokens else larkwell.tokens, contents)
    }

    private fun recorded(): List<RecordedDesign> = listOf(
        "live-strideon-diagonal-surge",
        "live-strideon-full-trail-poster",
        "live-strideon-crisp-trail-split",
        "live-summer-refresh-full-frame-tide",
        "live-summer-refresh-strip"
    ).map { name ->
        designOf(name, planOf(Files.readString(Path.of("src/test/resources/layout-live/$name.json"))), "rebuild-recorded", name.startsWith("live-strideon"))
    }

    private fun fieldsOf(layer: Layer): JsonObject = json.encodeToJsonElement(Layer.serializer(), layer).jsonObject

    private fun originOf(origin: Origin?): JsonObject = origin?.let { json.encodeToJsonElement(Origin.serializer(), it).jsonObject } ?: JsonObject(emptyMap())

    /** What differs between the saved document and the one the rebuild gives: the layers' properties by name, the order, and the origin's fields. */
    private fun differences(saved: CreativeDocument, rebuilt: CreativeDocument): List<String> {
        val found = mutableListOf<String>()

        if (saved.layers.map { it.id } != rebuilt.layers.map { it.id })
            found += "layer order or set"

        val after = rebuilt.layers.associateBy { it.id }

        for (layer in saved.layers) {
            val other = after[layer.id] ?: continue

            if (layer == other)
                continue

            val a = fieldsOf(layer)
            val b = fieldsOf(other)
            val names = (a.keys + b.keys).filter { a[it] != b[it] }
            val zooms = if (layer is Layer.Image && other is Layer.Image && layer.crop != other.crop) " (zoom ${layer.crop.zoom} to ${other.crop.zoom})" else ""
            found += "${layer.slot ?: layer.id}: ${names.joinToString("+")}$zooms"
        }

        val before = originOf(saved.origin)
        val now = originOf(rebuilt.origin)
        val fields = (before.keys + now.keys).filter { before[it] != now[it] && it != "templateOverridden" }

        if (fields.isNotEmpty())
            found += "origin: ${fields.joinToString("+")}"

        return found
    }

    private fun builtOf(result: BuildResult): CreativeDocument? = (result as? BuildResult.Built)?.document

    /** The production's document at [size]: the finish with the closer. */
    private fun savedOf(design: RecordedDesign, size: Format, content: CreativeContent): CreativeDocument? =
        builtOf(buildDocumentFinishedWith(design.template, size, content, design.tokens, exampleFonts))

    /** The document a studio rebuild gives for [saved] at [size] with [content]: the fresh build with no closer, merged with [saved], the crop settled. [carry] false builds the finish without the saved crop. */
    private fun rebuiltOf(design: RecordedDesign, size: Format, content: CreativeContent, saved: CreativeDocument, carry: Boolean = true): CreativeDocument? {
        val fresh = builtOf(
            buildDocumentFinishedWith(design.template, size, content, design.tokens, exampleFonts, BuildOptions().withoutCloser(), saved.takeIf { carry })
        ) ?: return null

        return closerSettled(design.template, size, content, mergeRebuild(fresh, saved), saved)
    }

    /** The cases of [design] at every size that differ, as lines, and the number of cases measured. */
    private fun unedited(design: RecordedDesign, carry: Boolean = true): Pair<List<String>, Int> {
        val lines = mutableListOf<String>()
        var cases = 0

        for ((index, content) in design.contents.withIndex()) {
            for (size in formats) {
                val saved = savedOf(design, size, content) ?: continue
                val rebuilt = rebuiltOf(design, size, content, saved, carry) ?: continue
                val found = differences(saved, rebuilt)
                cases++

                if (found.isNotEmpty())
                    lines += "${design.name} product ${index + 1} ${size.id} ${size.width}x${size.height}: ${found.joinToString("; ")}"
            }
        }

        return lines to cases
    }

    @Test
    fun `a creative rebuilt with nothing edited is the document the production run saved, at every size of the recorded designs`() {
        val designs = recorded()
        val measured = designs.map { unedited(it) }

        measured.forEach { (lines, _) -> lines.forEach(::println) }
        assertEquals(emptyList(), measured.flatMap { it.first }, "every size is the production document")
        assertTrue(measured.sumOf { it.second } > 100, "positive control: sizes were measured")

        val without = designs.map { unedited(it, carry = false) }.flatMap { it.first }

        assertTrue(without.isNotEmpty(), "control: without the crop carried into the finish some size is not the production document")
    }

    @Test
    fun `a rebuild after an edit of the words alone keeps the saved crop or draws the one the production run draws for those words, and seats the logo as it does, at every size of the recorded designs`() {
        val kept = mutableListOf<String>()
        var closers = 0

        for (design in recorded()) {
            for ((index, content) in design.contents.withIndex()) {
                for (size in formats) {
                    val saved = savedOf(design, size, content) ?: continue
                    val edited = saved.copy(
                        layers = saved.layers.map {
                            if (it is Layer.Text && it.slot == "headline") it.copy(text = it.text + EDIT, overrides = it.overrides + "text") else it
                        }
                    )
                    val words = content.copy(headline = content.headline + EDIT)
                    val rebuilt = rebuiltOf(design, size, words, edited) ?: continue
                    val produced = savedOf(design, size, words) ?: continue
                    val hero = { document: CreativeDocument -> document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" } }
                    val window = { document: CreativeDocument -> hero(document).let { listOf(it.x, it.y, it.width, it.height) } }
                    val seat = { document: CreativeDocument -> document.layers.filter { it.slot == "logo" || it.slot == "logo-plate" }.map { listOf(it.x, it.y, it.width, it.height) } }
                    val where = "${design.name} product ${index + 1} ${size.id}"

                    if (closerDrawn(saved) != null)
                        closers++

                    if (window(produced) != window(rebuilt))
                        kept += "$where: the photograph's window is not the production's"

                    if (hero(rebuilt).crop != hero(saved).crop && hero(rebuilt).crop != hero(produced).crop)
                        kept += "$where: crop ${hero(rebuilt).crop} is neither the saved ${hero(saved).crop} nor the production's ${hero(produced).crop}"

                    if (seat(produced) != seat(rebuilt))
                        kept += "$where: the logo's seat is not the production's"
                }
            }
        }

        kept.forEach(::println)
        assertEquals(emptyList(), kept)
        assertTrue(closers > 0, "positive control: the closer drew a crop at some size")
    }

    @Test
    fun `the made designs of a workspace are rebuilt as the production run built them`() {
        val folder = System.getenv("REBUILD_DESIGNS")
        assumeTrue(folder != null, "set REBUILD_DESIGNS to the workspace's layouts folder")
        val from = System.getenv("REBUILD_FROM")?.toInt() ?: 0
        val to = System.getenv("REBUILD_TO")?.toInt() ?: Int.MAX_VALUE
        val files = Files.list(Path.of(folder)).use { list -> list.filter { it.fileName.toString().startsWith("made-") }.sorted().toList() }
        val table = StringBuilder()
        var cases = 0
        var differing = 0

        for ((number, file) in files.withIndex()) {
            if (number !in from..to)
                continue

            val plan = planOf(json.parseToJsonElement(Files.readString(file)).jsonObject.getValue("plan").toString())
            val design = designOf(plan.name, plan, "rebuild-design-$number", plan.name in setOf("Diagonal Surge", "Dark Trail Tint", "Framed Trail"))
            val (lines, measured) = unedited(design)
            cases += measured
            differing += lines.size
            table.appendLine("${plan.name}: ${lines.size} of $measured sizes differ")
            lines.forEach { table.appendLine("   $it") }
        }

        table.appendLine("total: $differing of $cases")
        val out = Path.of("build/rebuild-unedited")
        Files.createDirectories(out)
        Files.writeString(out.resolve("table-$from-$to.txt"), table.toString())
        assertEquals(0, differing, table.toString())
    }
}
