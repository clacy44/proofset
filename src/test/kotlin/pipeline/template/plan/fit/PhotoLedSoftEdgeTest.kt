package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.law.forPicture
import io.github.clacy44.creative.pipeline.template.plan.direct.law.resolveSystem
import io.github.clacy44.creative.pipeline.template.plan.direct.law.softDepths
import io.github.clacy44.creative.pipeline.template.plan.direct.law.withSoftEdge
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.writtenShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.studio.studioJson
import java.awt.Color
import java.awt.image.BufferedImage
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private val fades = setOf(PanelShape.FADE_FROM_TOP, PanelShape.FADE_FROM_BOTTOM, PanelShape.FADE_FROM_LEFT, PanelShape.FADE_FROM_RIGHT)

private const val SOFT_SENTENCE = "the ground out over it"

/** The whole artboard: a class whose photograph is there keeps a full photograph, whose fade is a scrim's and not a window's soft edge. */
private val whole = Area(0, 0, GRID, GRID)

/**
 * Where a photo-led design sets its photograph in a window beside the ground, the edge between them is soft: the photograph runs on
 * under the ground's edge and the ground fades out over it, in place of the straight cut. The saved direction of Full Frame Tide (a
 * live run's: a full photograph under a primary scrim, the photograph at the bottom of the upright classes), expanded for scenes whose
 * located product stands mid-frame and is too large for any exact placement of the full photograph (FullPlacement.kt) but not for a window, is taken through the clearing of the full photographs and the fit: the classes whose window shows the
 * product clear of the fade take a fade panel inside the window, the same direction in another style keeps its seam (the control), the
 * fade of every class lies clear of the padded box of every product, the wide class has one and the strip has none, a window laid anew by
 * the relay has one again, and the fit tells it in one sentence.
 */
@Tag("slow")
class PhotoLedSoftEdgeTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val formats = builtInFormats()
    private val content = brand.content(product, "en")

    // Two products of a middle size, centered: a third of the photograph wide and a little over a third tall (about 0.35 padded by 3 percent on every side). The exact placement keeps the full
    // photograph only where the padded box fits the room the shortened scrim leaves, which at the greatest zoom the clearing tries (150) is a third of the frame along the scrim's axis: the can of
    // FullPlacementTest (0.13 by 0.29) fits, these do not, in any class. A product that size still stands whole and clear of a soft edge in the windows beside the words of the other classes (the portrait's window, which the clearing fills to the greatest zoom, has no room left for a fade: see `can`).
    private val cans = listOf(listOf(320, 330, 680, 670), listOf(310, 320, 690, 680)).mapIndexed { index, (ymin, xmin, ymax, xmax) ->
        val box = Frac(xmin / 1000.0, ymin / 1000.0, (xmax - xmin) / 1000.0, (ymax - ymin) / 1000.0)

        LabeledFacts("product ${index + 1}", "hero/scene-${index + 1}", PictureFacts(2048, 2048, PictureKind.SCENE, box, null))
    }

    // The can of the live Summer Refresh design (0.13 by 0.29), which the clearing places in the portrait as a full photograph. The two cases that need the portrait's window (the relay and the
    // hairline) set that window by hand and give the fit the can: a product of the middle size above fills the window at the greatest zoom the clearing tries, leaving no room for a fade there.
    private val can = listOf(LabeledFacts("product 1", "hero/scene-1", PictureFacts(2048, 2048, PictureKind.SCENE, Frac(0.438, 0.415, 0.127, 0.29), null)))

    private class Fitted(
        val plan: AcceptedPlan,
        val mends: List<String>,
        val softMends: List<Mend>
    )

    private fun fitted(style: Style, scenes: List<LabeledFacts> = cans, end: LineEnd? = null): Fitted {
        val answer = directedAnswerOf("/photo-led/full-frame-tide.json")
        val styled = answer.direction.copy(style = style)
        val direction = if (end == null) styled else styled.copy(photo = styled.photo.copy(end = end))
        val expanded = expandDirection(direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.SCENE)).plan
        val corrected = mendPlan(expanded).plan
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "soft-edge")).value
        val meter = lawWordsMeter(formats, mapOf("en" to content), brand.tokens, exampleFonts, scenes)
        val words = fitLawWords(AcceptedPlan(corrected, first), meter).accepted
        val cleared = clearFullPhotographs(words, formats, content, brand.tokens, exampleFonts, scenes)
        val fit = fitPlan(cleared.accepted, formats, content, brand.tokens, exampleFonts, scenes)

        val all = cleared.mends + fit.mends

        return Fitted(fit.accepted, all.map { it.sentence }, all.filter { SOFT_SENTENCE in it.sentence })
    }

    /** The plan of [can] with its portrait set in a window as the laws lay it (seven rows) and the fit run on it, so that the portrait's window has the soft edge the fit gives it. */
    private fun windowedPortrait(): AcceptedPlan {
        val base = fitted(Style.PHOTO_LED, can).plan
        val direction = checkNotNull(base.plan.direction)
        val resolved = resolveSystem(direction, mutableListOf()).forPicture(PictureKind.SCENE, true)
        val laid = base.plan.withLayout(AspectClass.PORTRAIT, laidAt(AspectClass.PORTRAIT, resolved, 7)).copy(pictureAnchors = base.plan.pictureAnchors?.with(AspectClass.PORTRAIT, null))
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(laid, "soft-edge-portrait")).value

        return fitPlan(AcceptedPlan(laid, template), formats, content, brand.tokens, exampleFonts, can).accepted
    }

    private fun softened(layout: ShapeLayout): Boolean {
        val window = layout.picture?.area ?: return false

        if (window == whole)
            return false

        return layout.panels.any {
            it.shape in fades && it.overPicture && it.area.x >= window.x && it.area.y >= window.y &&
                it.area.x + it.area.w <= window.x + window.w && it.area.y + it.area.h <= window.y + window.h
        }
    }

    /** True when the fade of [layout]'s window has its solid end on the window's interior edge: the edge that is not the artboard's. */
    private fun solidOnInnerEdge(layout: ShapeLayout): Boolean {
        val window = checkNotNull(layout.picture).area
        val fade = layout.panels.first { it.shape in fades }
        val sideways = window.h == GRID

        return when {
            sideways && window.x == 0 -> fade.shape == PanelShape.FADE_FROM_RIGHT && fade.area.x + fade.area.w == window.x + window.w
            sideways -> fade.shape == PanelShape.FADE_FROM_LEFT && fade.area.x == window.x
            window.y == 0 -> fade.shape == PanelShape.FADE_FROM_BOTTOM && fade.area.y + fade.area.h == window.y + window.h
            else -> fade.shape == PanelShape.FADE_FROM_TOP && fade.area.y == window.y
        }
    }

    private fun softClasses(accepted: AcceptedPlan): List<AspectClass> =
        writtenShapes(accepted.plan).filter { shape -> accepted.plan.layouts[shape]?.let { softened(it) } == true }

    private fun depthOf(layout: ShapeLayout): Int =
        layout.panels.first { it.shape in fades }.let { fade ->
            if (fade.shape == PanelShape.FADE_FROM_TOP || fade.shape == PanelShape.FADE_FROM_BOTTOM) fade.area.h else fade.area.w
        }

    private fun covers(accepted: AcceptedPlan, shape: AspectClass, scenes: List<LabeledFacts>): Boolean {
        val padded = paddedScenes(scenes)

        return heroWindowsOf(accepted.template, shape, formats, content, brand.tokens, exampleFonts, scenes).any { window ->
            padded.filter { window.judges(it) }
                .any { window.scrimOver(measureHero(window, it, window.crop, alone = true, sampled = false).drawn) }
        }
    }

    @Test
    fun `a photo-led tall class has a soft edge, and the same direction in another style keeps its seam`() {
        val photoLed = fitted(Style.PHOTO_LED)
        val other = fitted(Style.EDITORIAL)
        val soft = softClasses(photoLed.plan)

        val tall = setOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT)

        assertTrue(soft.any { it in tall }, "a tall class has a soft edge: ${soft}")
        assertTrue(photoLed.mends.any { SOFT_SENTENCE in it }, "the fit says what it did: ${photoLed.mends}")
        assertEquals(emptyList(), softClasses(other.plan), "control: another style keeps its seam")
        assertEquals(emptyList(), other.mends.filter { SOFT_SENTENCE in it }, "control: another style is not told a soft edge")
    }

    @Test
    fun `the fade of a soft edge never lies over either product's padded box`() {
        val photoLed = fitted(Style.PHOTO_LED)
        val soft = softClasses(photoLed.plan)

        assertTrue(soft.isNotEmpty(), "positive control: some class has a soft edge")
        assertEquals(emptyList(), soft.filter { covers(photoLed.plan, it, cans) })
    }

    @Test
    fun `where the product stands near the edge the fade takes the deepest depth that stays off it, and a deeper one would cover it`() {
        val photoLed = fitted(Style.PHOTO_LED)
        val soft = softClasses(photoLed.plan)
        val shorter = soft.filter { shape ->
            val layout = checkNotNull(photoLed.plan.plan.layouts[shape])
            val straight = layout.copy(panels = layout.panels.filter { it.shape !in fades })

            depthOf(layout) < straight.softDepths().first()
        }

        assertTrue(shorter.isNotEmpty(), "positive control: some class takes a fade shorter than its deepest: ${soft}")
        assertEquals(emptyList(), soft.filter { covers(photoLed.plan, it, cans) })

        val deeperCovers = shorter.filter { shape ->
            val layout = checkNotNull(photoLed.plan.plan.layouts[shape])
            val straight = layout.copy(panels = layout.panels.filter { it.shape !in fades })
            val plan = photoLed.plan.plan.withLayout(shape, straight.withSoftEdge(straight.softDepths().first()))
            val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "soft-edge-control")).value

            covers(AcceptedPlan(plan, template), shape, cans)
        }

        assertEquals(shorter, deeperCovers, "a fade of the deepest depth would lie over the product in every class that took a shorter one")
    }

    @Test
    fun `the wide class takes the soft edge at its inner edge, its window at the left and at the right, and the strip keeps its straight one`() {
        for (end in listOf(LineEnd.START, LineEnd.END)) {
            val photoLed = fitted(Style.PHOTO_LED, end = end)
            val wide = checkNotNull(photoLed.plan.plan.layouts.wide)
            val window = checkNotNull(wide.picture).area

            assertTrue(if (end == LineEnd.START) window.x == 0 else window.x + window.w == GRID, "$end: the wide window stands at the end the photograph asks for: $window")
            assertTrue(AspectClass.WIDE in softClasses(photoLed.plan), "$end: the wide class has a soft edge: ${softClasses(photoLed.plan)}")
            assertTrue(solidOnInnerEdge(wide), "$end: the wide fade's solid end is on the window's inner edge: ${wide.panels}")

            for (shape in softClasses(photoLed.plan))
                assertTrue(solidOnInnerEdge(checkNotNull(photoLed.plan.plan.layouts[shape])), "$end: the ${shape.word}'s solid end is on its window's inner edge")

            val strip = checkNotNull(photoLed.plan.plan.layouts.strip)

            assertTrue(checkNotNull(strip.picture).area.w > 0 && strip.panels.none { it.shape in fades }, "$end: the strip keeps its straight edge: ${strip.panels}")
        }

        assertEquals(emptyList(), softClasses(fitted(Style.EDITORIAL).plan).filter { it == AspectClass.WIDE }, "control: another style keeps its wide window straight")
    }

    @Test
    fun `a window the relay lays anew takes the soft edge again, as one the laws laid does`() {
        val windowed = windowedPortrait()
        val direction = checkNotNull(windowed.plan.direction)
        val resolved = resolveSystem(direction, mutableListOf()).forPicture(PictureKind.SCENE, true)
        val shape = AspectClass.PORTRAIT
        val own = checkNotNull(windowed.plan.layouts[shape])

        assertTrue(softened(own), "positive control: the portrait has a soft edge before the relay: ${own.picture} ${own.panels}")

        val cells = checkNotNull(own.picture).area.h
        val relaid = windowed.plan.withLayout(shape, laidAt(shape, resolved, cells))
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(relaid, "soft-edge-relaid")).value

        assertTrue(!softened(checkNotNull(relaid.layouts[shape])), "control: the window as the relay lays it has a straight edge")

        val again = fitPlan(AcceptedPlan(relaid, template), formats, content, brand.tokens, exampleFonts, can)

        assertTrue(softened(checkNotNull(again.accepted.plan.layouts[shape])), "the relaid window has a soft edge again")
    }

    @Test
    fun `the fit tells the soft edge in one sentence that names each class once`() {
        val photoLed = fitted(Style.PHOTO_LED)
        val told = photoLed.mends.filter { SOFT_SENTENCE in it }
        val soft = softClasses(photoLed.plan)

        assertEquals(1, told.size, "one sentence: ${photoLed.mends}")
        assertEquals(listOf(null), photoLed.softMends.map { it.shape }, "the sentence is about the whole plan: it names its classes itself, so no class stands in front of it")
        assertTrue(soft.size > 1, "positive control: several classes took it: ${soft}")

        for (shape in soft)
            assertEquals(1, Regex("(?i)the ${shape.word}\\b").findAll(told.single()).count(), "the ${shape.word} is named once in: ${told.single()}")
    }

    /** The luminance down the right margin of [accepted]'s portrait drawn with a white photograph, from the top to the end of the fade. */
    private fun marginOf(template: Template, scenes: List<LabeledFacts> = can): List<Double> {
        val format = formats.first { it.id == "social-portrait" }
        val white = BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB)
        val painter = white.createGraphics()
        painter.color = Color.WHITE
        painter.fillRect(0, 0, 64, 64)
        painter.dispose()
        val context = RenderContext(brand.tokens, exampleFonts, ImageSource { white }, Locale.ENGLISH)
        val built = assertIs<BuildResult.Built>(buildDocument(template, format, content.heroedBy(scenes.first()), brand.tokens, exampleFonts))
        val image = renderDocument(built.document, context, 1.0).image

        return (0 until image.height * 2 / 3).map { y ->
            val rgb = image.getRGB(image.width - 8, y)

            (rgb shr 16 and 255) * 0.3 + (rgb shr 8 and 255) * 0.6 + (rgb and 255) * 0.1
        }
    }

    @Test
    fun `no row between the ground and the end of the fade breaks the gradient, and a fade with no outset shows a hairline`() {
        val windowed = windowedPortrait()
        val portrait = checkNotNull(windowed.plan.layouts[AspectClass.PORTRAIT])

        assertTrue(softened(portrait), "positive control: the portrait has a soft edge: ${portrait.picture} ${portrait.panels}")
        assertTrue(checkNotNull(portrait.picture).area.y * 1350 % 12 != 0, "the window's edge falls between two pixels at 1080 by 1350")

        val margin = marginOf(windowed.template)
        val breaks = margin.zipWithNext().withIndex().filter { (_, pair) -> pair.second < pair.first - 0.5 }.map { it.index }

        assertEquals(emptyList(), breaks, "rows where the luminance falls going down: the margin is ${margin.take(40)}")

        val bare = studioJson.decodeFromString(
            Template.serializer(),
            studioJson.encodeToString(Template.serializer(), windowed.template).replace(" - 1px", "").replace(" + 1px", "")
        )
        val bareBreaks = marginOf(bare).zipWithNext().count { pair -> pair.second < pair.first - 0.5 }

        assertTrue(bareBreaks > 0, "control: with no outset a row at the edge is lighter than the rows around it")
    }

    @Test
    fun `a soft edge is only for a plain window at one end, so a full photograph has none and a mask, a fade or six panels refuse it`() {
        val answer = directedAnswerOf("/photo-led/full-frame-tide.json")
        val packShot = DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.PACK_SHOT)
        val sceneCampaign = DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.SCENE)
        val pack = expandDirection(answer.direction, packShot).plan.layouts
        val scene = expandDirection(answer.direction, sceneCampaign).plan.layouts
        val window = pack.tall

        assertEquals(listOf(3, 2, 1), window.softDepths(), "a pack shot's tall window takes a fade of three, two or one cell")
        assertEquals(emptyList(), scene.tall.softDepths(), "a full photograph over the artboard has a scrim, not a window")

        val masked = window.copy(picture = checkNotNull(window.picture).copy(mask = PictureMask.ARCH))
        val faded = window.copy(panels = window.panels + Panel(PanelShape.FADE_FROM_TOP, Area(0, 5, GRID, 2), window.background, 100, true))
        val corner = Panel(PanelShape.RING, Area(0, 0, 2, 2), window.background, 100, false)
        val five = window.copy(panels = List(MAX_PANELS - 1) { corner })
        val six = window.copy(panels = List(MAX_PANELS) { corner })

        assertEquals(emptyList(), masked.softDepths(), "a masked window is refused")
        assertEquals(emptyList(), faded.softDepths(), "a layout that already has a fade is refused")
        assertEquals(emptyList(), six.softDepths(), "a layout with the most panels the plan allows is refused")
        assertEquals(listOf(3, 2, 1), five.softDepths(), "control: one panel fewer is not")
    }

    @Test
    fun `a fade the model wrote on a window's interior edge has no hairline either, and without the outset it has one`() {
        val photoLed = fitted(Style.PHOTO_LED)
        val portrait = checkNotNull(photoLed.plan.plan.layouts.portrait)
        val window = checkNotNull(portrait.picture).area
        val written = Panel(PanelShape.FADE_FROM_TOP, Area(0, window.y, GRID, 3), portrait.background, 100, true)
        val plan = photoLed.plan.plan.withLayout(AspectClass.PORTRAIT, portrait.copy(panels = portrait.panels.filter { it.shape !in fades } + written))
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "model-fade")).value

        assertTrue(window.y * 1350 % GRID != 0, "positive control: the window's edge falls between two pixels at 1080 by 1350")
        assertEquals(emptyList(), darkening(marginOf(template)), "a fade of the model's own, with the outset")

        val bare = studioJson.decodeFromString(
            Template.serializer(),
            studioJson.encodeToString(Template.serializer(), template).replace(" - 1px", "").replace(" + 1px", "")
        )

        assertTrue(darkening(marginOf(bare)).isNotEmpty(), "control: without the outset a row at the edge is lighter than the rows around it")
    }

    /** The rows of [margin] where the luminance falls going down. */
    private fun darkening(margin: List<Double>): List<Int> = margin.zipWithNext().withIndex().filter { (_, pair) -> pair.second < pair.first - 0.5 }.map { it.index }
}
