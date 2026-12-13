package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.writeFlat
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.studioJson
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertIs
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag

/** Where the sheets and the numbers are written (the tests run from the repository root). */
private val sheetFolder: Path = Path.of("build/strip-live")

/** The variable that names the folder of a recorded workspace (the one that holds layouts/made-*.json and assets/). */
private const val WORKSPACE_VARIABLE = "STRIP_LIVE_WORKSPACE"

/** The saved designs of the recorded Strideon run: the three that drew the family's own banner for the strip sizes, and the editorial one. */
private val designs = listOf("made-ie9eseh6", "made-mufp1fmj", "made-qb1btoga")

/** The Strideon photographs of the recorded run, by the asset that holds each product's photograph. */
private val heroAssets = mapOf("hero/ridgeline-trail-shoe" to "ast_azx6ar10da8n", "hero/summit-pro-high-trail-shoe" to "ast_eletwmc12ll4")

/**
 * The recorded Strideon designs drawn again with no model call on the recorded photographs and the located boxes of the recorded run, with each rule of the
 * strip and of the outline switched off (before) and on (after): the sheet of every built-in size, and the sizes asked for at four times their size. The
 * numbers of each strip's picture are written beside them. Skipped without the variable; written to build/strip-live.
 */
@Tag("slow")
class StripLiveSheetTest {
    private val formats = builtInFormats()
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val productId = brand.productIds.first()
    private val located = strideon.first().facts.heroSubject()

    private fun imagesOf(workspace: Path) = ImageSource { ref ->
        val asset = heroAssets[ref]

        if (asset != null) ImageIO.read(workspace.resolve("assets/$asset/original.jpg").toFile()) else brand.images.image(ref)
    }

    private fun planOf(workspace: Path, id: String): LayoutPlan {
        val layout = studioJson.decodeFromString(MadeLayout.serializer(), Files.readString(workspace.resolve("layouts/$id.json")))

        return assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(layout.plan.toString(), PlanForm.STORED)).value
    }

    @Test
    fun `the recorded designs are drawn before and after`() {
        val folder = System.getenv(WORKSPACE_VARIABLE)
        assumeTrue(folder != null, "set $WORKSPACE_VARIABLE to the recorded workspace")
        val workspace = Path.of(checkNotNull(folder))
        Files.createDirectories(sheetFolder)
        val context = RenderContext(brand.tokens, exampleFonts, imagesOf(workspace), Locale.ENGLISH)
        val content = brand.content(productId, "en").copy(heroSubject = located)
        val numbers = StringBuilder()
        val big = setOf("leaderboard", "large-leaderboard", "social-landscape", "social-square", "half-page", "story")

        for (id in designs) {
            val template: Template = assertIs<PlanResult.Ok<Template>>(compilePlan(planOf(workspace, id), "strip-$id")).value

            for (phase in listOf("before", "after")) {
                val options = BuildOptions(stripProductWhole = phase == "after", framedOutlines = phase == "after")
                val tiles = formats.map { format ->
                    when (val built = buildDocumentWith(template, format, content, brand.tokens, exampleFonts, options)) {
                        is BuildResult.Failed -> SheetTile(format, null, "cannot lay out: ${built.failure.reason}")
                        is BuildResult.Built -> {
                            val hero = built.document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" }
                            numbers.appendLine("$id $phase ${format.id} ${aspectClassOf(format).word} hero window ${hero?.x?.toInt()},${hero?.y?.toInt()} ${hero?.width?.toInt()}x${hero?.height?.toInt()} crop ${hero?.crop}")

                            for (shape in built.document.layers.filterIsInstance<Layer.Shape>().filter { it.slot.orEmpty().endsWith("-outline") })
                                numbers.appendLine("$id $phase ${format.id} outline ${shape.slot} at ${shape.x.toInt()},${shape.y.toInt()} ${shape.width.toInt()}x${shape.height.toInt()} points ${shape.points.size}")

                            built.document.origin?.outlineNote?.let { numbers.appendLine("$id $phase \${format.id} note $it") }

                            if (format.id in big)
                                writeFlat(sheetFolder.resolve("$id-$phase-${format.id}-x4.png"), renderDocument(built.document, context, 4.0).image)

                            SheetTile(format, renderDocument(built.document, context, 0.5).image, "")
                        }
                    }
                }

                writeFlat(sheetFolder.resolve("$id-$phase.png"), contactSheet(listOf(SheetSection("$id $phase", tiles))))
            }
        }

        Files.writeString(sheetFolder.resolve("strip-numbers.txt"), numbers.toString())
    }
}
