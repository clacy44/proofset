package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.SplitExample
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.writeFlat
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.studioJson
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertIs
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag

/** Where the sheets and the trace are written (the tests run from the repository root). */
private val sheetFolder: Path = Path.of("build/corner-live")

/** The variable that names the folder of a workspace's saved layouts (made-*.json) whose corner marks are drawn. */
private const val LAYOUTS_VARIABLE = "CORNER_LIVE_LAYOUTS"

/** The saved designs of the live run whose cut-out product is Larkwell's citrus water: the angled one and the other cut-out design. */
private val designs = listOf("made-64rl85qm", "made-510fsz9q")

/**
 * The corner marks of two saved designs of a live run, drawn again with no model call on Larkwell's cut-out of the citrus water: a sheet of every built-in
 * size, the square at four times its tile, and the corner trace (why each corner and reach of each stroke was refused or fitted) of the sizes that
 * lack their strokes. Skipped without the variable; written to build/corner-live.
 */
@Tag("slow")
class CornerLiveSheetTest {
    private val formats = builtInFormats()
    private val brand = exampleBrands.first { it.id == "larkwell" }
    private val example = SplitExample(brand, brand.products.first())

    private fun planOf(layouts: Path, id: String): LayoutPlan {
        val layout = studioJson.decodeFromString(MadeLayout.serializer(), Files.readString(layouts.resolve("$id.json")))

        return assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(layout.plan.toString(), PlanForm.STORED)).value
    }

    @Test
    fun `the corner marks of the saved designs are drawn and traced`() {
        val folder = System.getenv(LAYOUTS_VARIABLE)
        assumeTrue(folder != null, "set $LAYOUTS_VARIABLE to the layouts folder of the workspace")
        Files.createDirectories(sheetFolder)
        val trace = StringBuilder()

        for (id in designs) {
            val template: Template = assertIs<PlanResult.Ok<Template>>(compilePlan(planOf(Path.of(checkNotNull(folder)), id), "corner-$id")).value

            for (phase in listOf("before", "after")) {
                val tiles = formats.map { format ->
                    val lines = mutableListOf<String>()
                    val options = BuildOptions(cornerTrace = lines, smallerStrokes = phase == "after")
                    val built = buildDocumentWith(template, format, example.content("en"), brand.tokens, exampleFonts, options)
                    lines.forEach { trace.appendLine("$id $phase ${format.id} ${aspectClassOf(format).word} $it") }

                    when (built) {
                        is BuildResult.Failed -> SheetTile(format, null, "cannot lay out: ${built.failure.reason}")
                        is BuildResult.Built -> {
                            if (format.id == "social-square")
                                writeFlat(sheetFolder.resolve("$id-$phase-square-x4.png"), renderDocument(built.document, example.context("en"), 2.0).image)

                            SheetTile(format, renderDocument(built.document, example.context("en"), 0.5).image, "")
                        }
                    }
                }

                writeFlat(sheetFolder.resolve("$id-$phase.png"), contactSheet(listOf(SheetSection("$id $phase", tiles))))
            }
        }

        Files.writeString(sheetFolder.resolve("corner-trace.txt"), trace.toString())
    }
}
