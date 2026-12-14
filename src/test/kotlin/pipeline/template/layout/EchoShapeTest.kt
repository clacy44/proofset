package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

private val recordedJson = Json { ignoreUnknownKeys = true }

/**
 * An echo of an arc seam repeats the seam's shape beside the seam: drawn on the ground's side it is three lines that read as curves, each bulging from its chord by at least a twentieth of its run, or it is
 * left out whole and told. The design is a recorded one: a split with a shallow arc edge, an echo and a fan of dots, the photograph on top in a skyscraper. At 120 by 600 and 160 by 600 the lines, cut to the
 * echo's span of a shallow arc, bulge less than a twentieth of their run and read as flat rules; at 160 by 600 the words stand within the third line's reach, so the echo is left out whole
 * with the reading and without it; at the billboard the lines bulge a sixteenth.
 */
class EchoShapeTest {
    private val brand = exampleBrands.first()
    private val recorded = """{"name":"Warm Arc & Script","idea":"A curved split on warm cream with echo lines, dots, and a brush-script last line.","direction":{"arrangement":"split","photo":{"end":"start","square":"start","strip":"start","upright":"top","share":"regular","tone":"none"},"seam":{"shape":"arc","bulge":"out","depth":"shallow"},"riders":[{"kind":"echo","side":"ground","color":"secondary","weight":"thin","at":50,"length":80},{"kind":"dots","side":"ground","color":"accent","weight":"regular","at":30,"length":50}],"ground":"surface","type":{"set":"classic","align":"end","accent":"lastLine","accentFace":"script","size":"large","eyebrow":"upper"},"button":{"place":"column","shape":"pill","icon":"arrow","color":"accent"},"logo":{"size":"regular"},"badge":null}}"""

    private val template: Template = run {
        val answer = recordedJson.decodeFromString<DirectedAnswer>(recorded)
        val campaign = DirectionCampaign(answer.name, answer.idea, PlanType.ORBIT, null, roleColorsOf(brand.tokens))
        val plan = mendPlan(expandDirection(answer.direction, campaign).plan).plan

        (compilePlan(plan, "echo-shape") as PlanResult.Ok<Template>).value
    }

    private fun built(id: String, options: BuildOptions): CreativeDocument {
        val format: Format = builtInFormats().first { it.id == id }
        val result = buildDocumentWith(template, format, brand.content(brand.products.first(), "en"), brand.tokens, exampleFonts, options)

        return (result as BuildResult.Built).document
    }

    private fun echoOf(document: CreativeDocument): List<Layer.Shape> =
        document.layers.filterIsInstance<Layer.Shape>().filter { Regex("rider-\\d+-echo-\\d+").matches(it.slot.orEmpty()) }

    /** How far the line bulges from its chord as a share of its run: the box across the seam less the line's width, over the box along it (an arc's edge is a side of the window, so the box is upright). */
    private fun bulgeOf(line: Layer.Shape): Double {
        val across = min(line.width, line.height)
        val run = max(line.width, line.height)

        return (across - 3.0) / run
    }

    private fun drawnSentence(format: Format) = "The ${aspectClassOf(format).subject} draws the seam's echo on the ground's side: on the photograph it cannot be shown to read."

    private fun leftOutSentence(format: Format) =
        "The ${aspectClassOf(format).subject} leaves out the seam's echo: it would lie on the photograph, whose colors the build does not know, and a line is drawn only where it can be shown to reach 3.00 to 1."

    @Test
    fun `the skyscrapers leave out an echo whose lines read as flat rules and tell it, and the billboard keeps its three arcs`() {
        for (id in listOf("skyscraper", "wide-skyscraper")) {
            val format = builtInFormats().first { it.id == id }
            val document = built(id, BuildOptions())

            assertTrue(echoOf(document).isEmpty(), "$id: no flat echo is drawn")
            assertTrue(leftOutSentence(format) in document.origin?.deviceNote.orEmpty(), "$id: the echo left out is told: ${document.origin?.deviceNote}")
            assertFalse(drawnSentence(format) in document.origin?.deviceNote.orEmpty(), "$id: the echo is not told as drawn")
        }

        val billboard = built("billboard", BuildOptions())
        val format = builtInFormats().first { it.id == "billboard" }

        assertEquals(3, echoOf(billboard).size, "the billboard keeps its three arcs")
        assertTrue(drawnSentence(format) in billboard.origin?.deviceNote.orEmpty(), "the billboard's echo is told")
        assertTrue(echoOf(billboard).all { bulgeOf(it) >= 0.05 }, "the billboard's lines bulge: ${echoOf(billboard).map { bulgeOf(it) }}")
    }

    @Test
    fun `control, an echo that is drawn at the skyscrapers without the reading is flat, which the billboard's is not`() {
        val lines = echoOf(built("skyscraper", BuildOptions().withoutEchoShape()))

        assertEquals(3, lines.size, "skyscraper: the echo is drawn without the reading")
        assertTrue(lines.all { bulgeOf(it) < 0.05 }, "skyscraper: its lines are flat: ${lines.map { bulgeOf(it) }}")

        val wide = built("wide-skyscraper", BuildOptions().withoutEchoShape())
        val wideNote = wide.origin?.deviceNote.orEmpty()

        assertTrue(echoOf(wide).isEmpty(), "wide-skyscraper: the words leave the echo no room, so it is left out without the reading as well")
        assertTrue(leftOutSentence(builtInFormats().first { it.id == "wide-skyscraper" }) in wideNote, "wide-skyscraper: the echo left out is told")

        assertTrue(echoOf(built("billboard", BuildOptions().withoutEchoShape())).all { bulgeOf(it) >= 0.05 }, "the billboard's lines read as curves either way")
    }
}
