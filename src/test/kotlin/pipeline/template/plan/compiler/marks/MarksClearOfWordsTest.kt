package io.github.clacy44.creative.pipeline.template.plan.compiler.marks

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import java.awt.geom.Area
import java.awt.geom.Rectangle2D
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The fixture plan that uses every mark word. */
private const val MARKS_FIXTURE = "src/test/resources/layout-plans/marks-every-word.json"

/** The folders of stored plans that are searched for the ones that carry marks. */
private val storedPlanFolders = listOf(
    "src/main/resources/layouts/systems",
    "src/main/resources/layouts/worked",
    "src/test/resources/layout-plans",
    "src/test/resources/layout-fill-plans",
    "src/test/resources/layout-made-by-model",
    "src/test/resources/product-clear",
    "src/test/resources/richness-calibration/model"
)

/** The picture every build of the picture rules carries; nothing is drawn, so no picture has to exist. */
private const val PROOF_PICTURE = "hero/proof"

/**
 * The words of a design are never covered or crowded by its marks: in every built-in size, no small shape of a mark that
 * is drawn meets the box of a text layer or of a button grown by the clearance the layout builder keeps between boxes
 * ([CLEARANCE]). The calm ground that the picture rules ask of the legal line, the subheadline and the eyebrow holds only
 * while this does.
 */
@Tag("slow")
class MarksClearOfWordsTest {
    private val fixture: LayoutPlan by lazy { readPlan(Path.of(MARKS_FIXTURE)) }

    /** The stored plans that carry marks, by the path they are kept at. */
    private val storedWithMarks: Map<String, LayoutPlan> by lazy {
        storedPlanFolders
            .flatMap { folder -> Files.list(Path.of(folder)).use { files -> files.toList() } }
            .filter { it.toString().endsWith(".json") }
            .sorted()
            .mapNotNull { path ->
                val plan = (decodePlan(Files.readString(path)) as? PlanResult.Ok)?.value ?: return@mapNotNull null

                path.toString().replace('\\', '/') to plan
            }
            .filter { (_, plan) -> carriesMarks(plan) }
            .toMap()
    }

    private fun readPlan(path: Path): LayoutPlan {
        val decoded = decodePlan(Files.readString(path))

        return assertIs<PlanResult.Ok<LayoutPlan>>(decoded, path.toString()).value
    }

    private fun carriesMarks(plan: LayoutPlan): Boolean =
        planShapes.any { shape -> plan.layouts[shape]?.panels.orEmpty().any { it.shape.isMark } }

    /**
     * What the marks of [template] meet in the words of both example brands, in every language and every built-in size:
     * one sentence for each mark and text, and the number of marks that were drawn.
     */
    private fun marksMeetingWords(name: String, template: Template): Pair<List<String>, Int> {
        val problems = mutableListOf<String>()
        var drawn = 0

        for (brand in exampleBrands)
            for ((locale, copy) in proofCampaignOf(brand).copy)
                for (format in builtInFormats()) {
                    val label = "$name ${brand.id} $locale ${format.id}"
                    val content = copy.copy(hero = PROOF_PICTURE)
                    val built = buildDocument(template, format, content, brand.tokens, exampleFonts) as? BuildResult.Built ?: continue
                    val room = CLEARANCE * frameOf(format).u
                    val words = built.document.layers.filter { it.visible && (it is Layer.Text || it is Layer.Cta) }

                    for (mark in built.document.layers.filterIsInstance<Layer.Shape>().filter { isMarkSlot(it.slot) }) {
                        drawn++
                        val box = Box(mark.x, mark.y, mark.width, mark.height)
                        val outline = shapePath(mark.shape, box, mark.cornerRadius, mark.points)

                        for (text in words) {
                            val grown = Rectangle2D.Double(text.x - room, text.y - room, text.width + 2 * room, text.height + 2 * room)
                            val shared = Area(outline).apply { intersect(Area(grown)) }

                            if (!shared.isEmpty)
                                problems += "$label: ${mark.slot} meets ${text.slot ?: text.id}"
                        }
                    }
                }

        return problems to drawn
    }

    @Test
    fun `no mark of the fixture meets a text layer or the button grown by the clearance, in any size, for both brands and languages`() {
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(fixture, "made-test")).value
        val (problems, drawn) = marksMeetingWords("marks-every-word", template)
        println("MEASURED checked $drawn marks of the fixture against the words")
        assertEquals(emptyList(), problems)
        assertTrue(drawn > 0, "there were marks to keep off the words: $drawn")
    }

    @Test
    fun `no mark of a stored plan meets a text layer or the button grown by the clearance, in any size, for both brands and languages`() {
        assertTrue(storedWithMarks.isNotEmpty(), "no stored plan with marks was found")
        val problems = mutableListOf<String>()
        var drawn = 0

        for ((path, plan) in storedWithMarks) {
            val template = (compilePlan(plan, "made-test") as? PlanResult.Ok)?.value ?: continue
            val (found, count) = marksMeetingWords(path.substringAfterLast('/'), template)
            problems += found
            drawn += count
        }

        println("MEASURED checked $drawn marks of ${storedWithMarks.size} stored plans against the words")
        assertEquals(emptyList(), problems)
        assertTrue(drawn > 0, "there were marks to keep off the words: $drawn")
    }
}
