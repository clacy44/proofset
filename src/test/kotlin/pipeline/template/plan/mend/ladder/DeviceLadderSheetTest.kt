package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.seam.PictureSet
import io.github.clacy44.creative.pipeline.template.layout.seam.cellContent
import io.github.clacy44.creative.pipeline.template.layout.seam.cellContext
import io.github.clacy44.creative.pipeline.template.layout.seam.cellFacts
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** Where the pictures are written (the tests run from the repository root). */
private val sheetFolder = File("build/ladder-sheets")

/** The longest side, in pixels, a picture is written at. */
private const val SHEET_SIDE = 800

/** These facts as a cut-out product placed on its own backdrop when [cutOut]: the builder is not told where the product is, so the seam can cover it. */
private fun PictureFacts.asCutOut(cutOut: Boolean): PictureFacts = if (cutOut) copy(kind = PictureKind.PRODUCT) else this

/** One case of the sheets: the plan as written, with the content and the pictures it is built and drawn with. */
private class SheetCase(
    val name: String,
    val plan: LayoutPlan,
    val set: PictureSet,
    located: Boolean = true,
    cutOut: Boolean = false
) {

    val content: CreativeContent = cellContent(set, located)
    val context: RenderContext = cellContext(set)
    val pictures: List<LabeledFacts> = listOf(LabeledFacts("product 1", content.hero ?: "hero/proof", cellFacts(set).asCutOut(cutOut)))
}

/**
 * The ladder, drawn: each case is the seeded brand's creative at the square size before the ladder (the plan as written,
 * its zoom and focus fitted) and after it (the plan the ladder returns), rendered by the product's own renderer to
 * build/ladder-sheets/ladder-<case>-before.png and -after.png, with the mends written to ladder-sheets.txt. The cases are a
 * band over the cut-out product, an opaque echo under the subheadline, and a disc with no room on the seam.
 */
@Tag("slow")
class DeviceLadderSheetTest {
    private val format: Format = builtInFormats().single { it.id == "social-square" }
    private val logo = PlanLogo(LogoCorner.TOP, LogoSize.LARGE)

    private val cases = listOf(
        bandCase("band-over-product-a", 60, 40),
        bandCase("band-over-product-c", 50, 100),
        SheetCase(
            "echo-under-subheadline",
            squarePlan(diagonal, listOf(Rider(RiderKind.ECHO, RiderSide.GROUND, Role.ACCENT, RiderWeight.THIN))),
            PictureSet.PHOTO
        ),
        SheetCase("disc-no-room", discPlan(Area(5, 9, 3, 2), logo), PictureSet.PHOTO),
        SheetCase("disc-no-room-diagonal", discPlan(Area(5, 9, 3, 2), logo, diagonal), PictureSet.PHOTO)
    )

    private fun bandCase(name: String, at: Int, length: Int) = SheetCase(
        name,
        squarePlan(diagonal, listOf(Rider(RiderKind.BAND, RiderSide.PHOTO, Role.INK, RiderWeight.WIDE, at, length))),
        PictureSet.PHOTO,
        located = false,
        cutOut = true
    )

    private fun draw(template: Template, case: SheetCase, name: String) {
        val built = assertIs<BuildResult.Built>(buildDocument(template, format, case.content, migasol.tokens, exampleFonts), name)
        val image = renderDocument(built.document, case.context, 1.0).image
        val scale = SHEET_SIDE.toDouble() / max(image.width, image.height)
        val shown = BufferedImage((image.width * scale).toInt(), (image.height * scale).toInt(), BufferedImage.TYPE_INT_RGB)
        val g = shown.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(image, 0, 0, shown.width, shown.height, null)
        g.dispose()

        val file = File(sheetFolder, "ladder-$name.png")
        assertTrue(ImageIO.write(shown, "png", file), name)
        assertTrue(file.length() > 5_000, "$name is a picture")
    }

    @Test
    fun `the cases are drawn before and after the ladder to build ladder-sheets`() {
        sheetFolder.mkdirs()
        val text = StringBuilder()

        for (case in cases) {
            val written = AcceptedPlan(case.plan, compiled(case.plan))
            val before = fitPlan(written, listOf(format), case.content, migasol.tokens, exampleFonts, case.pictures).accepted
            draw(before.template, case, "${case.name}-before")

            val made = mendPictures(before, listOf(format), case.content, migasol.tokens, exampleFonts, case.pictures)
            text.appendLine("== ${case.name}")

            if (made == null)
                text.appendLine("no mend")

            made?.mends?.forEach { text.appendLine("${it.kind} ${it.shape}: ${it.sentence}") }
            draw((made?.accepted ?: before).template, case, "${case.name}-after")

            if (case.name == "disc-no-room") {
                val mended = assertNotNull(made, case.name)
                assertTrue(MendKind.DISC_TO_COLUMN in mended.mends.map { it.kind }, case.name)
                assertNull(mended.accepted.plan.layouts.square.button.area, case.name)
            }
        }

        File(sheetFolder, "ladder-sheets.txt").writeText(text.toString())
    }
}
