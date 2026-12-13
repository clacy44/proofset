package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.decorShapes
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureAnchor
import io.github.clacy44.creative.pipeline.template.plan.model.PictureAnchors
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.SHORT_SCRIM_FADE_CELLS
import io.github.clacy44.creative.pipeline.template.plan.direct.law.withShortScrim
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import io.github.clacy44.creative.studio.design.layout.thenCleared
import java.awt.Color
import java.awt.image.BufferedImage
import java.util.Locale
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isFade
import io.github.clacy44.creative.pipeline.template.plan.compiler.focusPointOf
import io.github.clacy44.creative.pipeline.document.style.Crop
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The whole artboard: where the photograph of a full photograph's class stands. */
private val whole = Area(0, 0, GRID, GRID)

/**
 * The exact placement of a photo-led design's full photograph. A can that stands in the middle of its photograph, as the live Summer Refresh design's does, is cleared of the scrim by an
 * anchor and a zoom the plan keeps, in the classes where the room beside or below the words allows it; a product too large for the room leaves the class its window; a product is never under
 * the scrim's fade in a class that keeps the full photograph; another style, and a plan with no anchors, are as they were.
 */
@Tag("slow")
class FullPlacementTest {
    private val brand = exampleBrands.first()
    private val formats = builtInFormats()
    private val content = brand.content(brand.products.first(), "en")

    private fun scene(box: Frac): List<LabeledFacts> = listOf(LabeledFacts("product 1", "hero/scene-1", PictureFacts(2048, 2048, PictureKind.SCENE, box, null)))

    /** The can of the live design: 13 percent of the photograph's width, 29 percent of its height, in the middle. */
    private val can = scene(Frac(0.438, 0.415, 0.127, 0.29))

    /** A product that fills most of the photograph: no placement leaves room beside or below the words for it. */
    private val tooTall = scene(Frac(0.2, 0.05, 0.6, 0.9))

    private class Run(
        val laws: AcceptedPlan,
        val cleared: AcceptedPlan,
        val mends: List<String>
    )

    private fun run(style: Style, scenes: List<LabeledFacts>, placeable: Set<AspectClass> = PLACEABLE_CLASSES): Run {
        val answer = directedAnswerOf("/photo-led/full-frame-tide.json")
        val direction = answer.direction.copy(style = style)
        val expanded = expandDirection(direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.SCENE, located = true)).plan
        val corrected = mendPlan(expanded).plan
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "placement")).value
        val meter = lawWordsMeter(formats, mapOf("en" to content), brand.tokens, exampleFonts, scenes)
        val laws = fitLawWords(AcceptedPlan(corrected, first), meter).accepted
        val stage = clearFullPhotographs(laws, formats, content, brand.tokens, exampleFonts, scenes, placeable)

        return Run(laws, stage.accepted, stage.mends.map { it.sentence })
    }

    /** The classes of [accepted] that keep a photograph over the whole artboard with an anchor of the plan's. */
    private fun placedClasses(accepted: AcceptedPlan): List<AspectClass> =
        AspectClass.entries.filter { accepted.plan.pictureAnchors?.get(it) != null && accepted.plan.layouts[it]?.picture?.area == whole }

    /** True when some scrim of some size of [shape] lies over the padded box of a product of [scenes], or the product is cut (the sizes with a safe area of their own are left to the story). */
    private fun productUnderScrim(accepted: AcceptedPlan, shape: AspectClass, scenes: List<LabeledFacts>): Boolean {
        val padded = paddedScenes(scenes)
        val sizes = formats.filter { it.safeArea == null }

        return heroWindowsOf(accepted.template, shape, sizes, content, brand.tokens, exampleFonts, scenes).any { window ->
            padded.indices.any { index ->
                val around = measureHero(heroWindow = window, picture = padded[index], crop = window.crop, alone = true, sampled = false)

                window.scrimOver(around.drawn) || around.cut > EPSILON
            }
        }
    }

    @Test
    fun `a photo-led design whose can stands in the middle keeps the full photograph where an anchor and a zoom stand the can clear of the scrim, and the plan keeps them`() {
        val photoLed = run(Style.PHOTO_LED, can)
        val placed = placedClasses(photoLed.cleared)

        assertTrue(AspectClass.SQUARE in placed && AspectClass.LANDSCAPE in placed, "the square and the landscape keep the full photograph: $placed, ${photoLed.mends}")

        for (shape in placed) {
            val picture = checkNotNull(photoLed.cleared.plan.layouts[shape]?.picture)
            val anchor = checkNotNull(photoLed.cleared.plan.pictureAnchors?.get(shape))
            val own = checkNotNull(photoLed.laws.plan.layouts[shape]?.picture)

            assertTrue(picture.zoom >= own.zoom && picture.zoom <= FULL_CLEAR_MAX_ZOOM, "${shape.name}: zoom ${picture.zoom} from ${own.zoom} up to $FULL_CLEAR_MAX_ZOOM")
            assertTrue(anchor.x in 0.0..1.0 && anchor.y in 0.0..1.0, "${shape.name}: the anchor is $anchor")
            assertTrue(photoLed.mends.any { "The ${shape.word}" in it && "stands clear of the scrim" in it }, "${shape.name}: the mend says so: ${photoLed.mends}")
            assertTrue(!productUnderScrim(photoLed.cleared, shape, can), "${shape.name}: the product stands whole and clear of the scrim as the build draws it")
        }
    }

    @Test
    fun `the plan as the laws give it has the can under the scrim in the classes the search placed, so the clearance is the search's and not the laws'`() {
        val photoLed = run(Style.PHOTO_LED, can)
        val placed = placedClasses(photoLed.cleared)

        assertTrue(placed.isNotEmpty(), "positive control: some class was placed")
        assertTrue(placed.any { productUnderScrim(photoLed.laws, it, can) }, "control: the laws' own photograph of $placed has the can under the scrim")
    }

    @Test
    fun `where the product is taller than the room the words leave, no placement is found, and the class keeps no anchor and is set in a window as before`() {
        val photoLed = run(Style.PHOTO_LED, tooTall)

        assertEquals(emptyList(), placedClasses(photoLed.cleared), "no class keeps an anchor: ${photoLed.mends}")
        assertNull(photoLed.cleared.plan.pictureAnchors)
        assertTrue(photoLed.mends.none { "stands clear of the scrim" in it }, photoLed.mends.toString())
        assertTrue(AspectClass.entries.any { photoLed.cleared.plan.layouts[it]?.picture?.area?.let { area -> area != whole } == true }, "the classes are set in windows")
    }

    @Test
    fun `a design of another style is not placed, and its plan holds no anchor`() {
        val editorial = run(Style.EDITORIAL, can)

        assertNull(editorial.cleared.plan.pictureAnchors)
        assertTrue(editorial.mends.none { "stands clear of the scrim" in it }, editorial.mends.toString())
        assertTrue(editorial.cleared.plan.layouts.square.panels.none { it.shape == PanelShape.RECT && it.overPicture }, "no shortened scrim was written")
    }

    private fun templateBytes(template: Template): String = studioJson.encodeToString(Template.serializer(), template)

    @Test
    fun `a plan with no anchors is written without the key and compiles as it did, and one with an anchor draws the crop of its anchor in every size of the class but the story`() {
        val photoLed = run(Style.PHOTO_LED, can)
        val none = photoLed.laws.plan

        assertTrue("pictureAnchors" !in encodePlan(none), "no key is written")
        assertNull(none.pictureAnchors)

        // A plan with no anchors compiles to the template it compiled to before the key existed: no hero is drawn exactly, and an anchor on a class that is not a full photograph (a stale one) changes not a byte, where one on a full photograph does.
        val cleared = photoLed.cleared.plan
        val bare = cleared.copy(pictureAnchors = null)
        val windowedClass = AspectClass.entries.first { cleared.layouts[it]?.picture?.area?.let { area -> area != whole } == true }
        val fullClass = AspectClass.entries.first { cleared.layouts[it]?.picture?.area == whole }
        val stale = bare.copy(pictureAnchors = PictureAnchors().with(windowedClass, PictureAnchor(0.3, 0.7)))
        val live = bare.copy(pictureAnchors = PictureAnchors().with(fullClass, PictureAnchor(0.3, 0.7)))
        val plain = assertIs<PlanResult.Ok<Template>>(compilePlan(bare, "anchors-none")).value
        val ignored = assertIs<PlanResult.Ok<Template>>(compilePlan(stale, "anchors-none")).value
        val drawn = assertIs<PlanResult.Ok<Template>>(compilePlan(live, "anchors-none")).value

        assertTrue(plain.layouts.values.none { it.hero?.exact == true }, "no hero of the plan with no anchors is drawn exactly")
        assertEquals(templateBytes(plain), templateBytes(ignored), "an anchor on a class with a window is ignored byte for byte")
        assertTrue(templateBytes(plain) != templateBytes(drawn), "control: an anchor on a full photograph changes the template")
        assertTrue(drawn.layouts.values.any { it.hero?.exact == true }, "control: and draws it exactly")

        val shape = checkNotNull(placedClasses(photoLed.cleared).firstOrNull())
        val anchor = checkNotNull(photoLed.cleared.plan.pictureAnchors?.get(shape))
        val windows = heroWindowsOf(photoLed.cleared.template, shape, formats, content, brand.tokens, exampleFonts, can)

        assertTrue(windows.isNotEmpty() && windows.all { abs(it.crop.focusX - anchor.x) < 1e-9 && abs(it.crop.focusY - anchor.y) < 1e-9 }, "every size of ${shape.name} draws the anchor")
    }

    @Test
    fun `the tall class takes no placement, so its layout and the story are what the clearing gave before placement existed, byte for byte, and the other classes keep theirs`() {
        val guarded = run(Style.PHOTO_LED, can)
        val trunk = run(Style.PHOTO_LED, can, emptySet())
        val unguarded = run(Style.PHOTO_LED, can, AspectClass.entries.toSet())

        assertNotNull(unguarded.cleared.plan.pictureAnchors?.tall, "positive control: left to the search, the tall class would take a placement: ${unguarded.mends}")
        assertNull(guarded.cleared.plan.pictureAnchors?.tall)
        assertEquals(trunk.cleared.plan.layouts.tall, guarded.cleared.plan.layouts.tall)
        assertEquals(trunk.cleared.template.layouts[AspectClass.TALL], guarded.cleared.template.layouts[AspectClass.TALL])
        assertEquals(trunk.cleared.template.story, guarded.cleared.template.story)
        assertTrue(placedClasses(guarded.cleared).containsAll(listOf(AspectClass.SQUARE, AspectClass.LANDSCAPE)), "the square and the landscape keep their placement: ${guarded.mends}")
        assertTrue(guarded.cleared.plan.layouts.square != trunk.cleared.plan.layouts.square, "control: the square differs from the plan with no placement")
    }

    // ---- the review's findings on the placement ----

    /** [accepted] with the story's rows written 0, as the unborn story writes them: the template has no story of its own, and the story is laid as the square's virtual frame. */
    private fun storyless(accepted: AcceptedPlan): AcceptedPlan {
        val plan = accepted.plan.copy(storyRows = 0)

        return AcceptedPlan(plan, assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "storyless")).value)
    }

    @Test
    fun `a square that carries an exact anchor is kept by the unborn story, and without the anchor the same call fits the pair again`() {
        val photoLed = run(Style.PHOTO_LED, can)
        val cleared = photoLed.cleared
        val square = cleared.plan.layouts.square

        assertTrue(AspectClass.SQUARE in placedClasses(cleared), "positive control: the square is placed: ${photoLed.mends}")

        val kept = assertNotNull(unbornStory(cleared, formats, content, brand.tokens, exampleFonts, can), "the story follows the square where the anchored crop shows the product in every size of it")

        assertEquals(square, kept.others[AspectClass.SQUARE], "the placed square comes back as it was: no pair of named focus and zoom was asked of it")

        val fitted = assertNotNull(unbornStory(AcceptedPlan(cleared.plan.copy(pictureAnchors = null), cleared.template), formats, content, brand.tokens, exampleFonts, can))

        assertTrue(fitted.others[AspectClass.SQUARE] != square, "control: with no anchor the square's pair is fitted again and changes: ${fitted.others[AspectClass.SQUARE]?.picture} against ${square.picture}")
    }

    /** The luminance of the pixels of [image] on the line [at] (a column of rows, or a row of columns), from [from] to [to]. */
    private fun luminanceLine(image: BufferedImage, upright: Boolean, at: Int, from: Int, to: Int): List<Double> = (from..to).map { i ->
        val rgb = if (upright) image.getRGB(at, i) else image.getRGB(i, at)

        (rgb shr 16 and 255) * 0.3 + (rgb shr 8 and 255) * 0.6 + (rgb and 255) * 0.1
    }

    /** The luminance across the junction of the shortened scrim of [shape] in [plan] at [format], with a white photograph under it: [span] pixels each side of [junction] pixels from the edge. */
    private fun junctionLine(template: Template, format: Format, shape: AspectClass, upright: Boolean, junction: Int, span: Int = 4): List<Double> {
        val white = BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB)
        val painter = white.createGraphics()
        painter.color = Color.WHITE
        painter.fillRect(0, 0, 64, 64)
        painter.dispose()
        val context = RenderContext(brand.tokens, exampleFonts, ImageSource { white }, Locale.ENGLISH)
        val built = assertIs<BuildResult.Built>(buildDocument(template, format, content.heroedBy(can.first()), brand.tokens, exampleFonts))
        val image = renderDocument(built.document, context, 1.0).image
        val margin = if (upright) image.width - 8 else image.height - 8

        return luminanceLine(image, upright, margin, junction - span, junction + span)
    }

    /** The indexes of [line] where a pixel is lighter than both its neighbors: a row of the photograph showing through the ground. */
    private fun hairlines(line: List<Double>): List<Int> = (1 until line.size - 1).filter { line[it] > line[it - 1] + 0.5 && line[it] > line[it + 1] + 0.5 }

    @Test
    fun `the shortened scrim shows no hairline where its plain panel meets its fade between two pixels, and with no outset it does`() {
        val laws = run(Style.PHOTO_LED, can).laws

        data class Case(val shape: AspectClass, val format: Format, val layout: ShapeLayout, val upright: Boolean, val junction: Double)

        val cases = listOf(AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE).flatMap { shape ->
            val layout = laws.plan.layouts[shape]
            val format = formats.first { it.safeArea == null && layoutClassOf(laws.template, it) == shape }

            SHORT_SCRIM_FADE_CELLS.mapNotNull { cells ->
                val short = layout?.withShortScrim(cells) ?: return@mapNotNull null
                val fade = short.panels.first { it.shape.isFade && it.overPicture }
                val upright = fade.shape == PanelShape.FADE_FROM_TOP || fade.shape == PanelShape.FADE_FROM_BOTTOM

                val cell = when (fade.shape) {
                    PanelShape.FADE_FROM_TOP -> fade.area.y
                    PanelShape.FADE_FROM_BOTTOM -> fade.area.y + fade.area.h
                    PanelShape.FADE_FROM_LEFT -> fade.area.x
                    else -> fade.area.x + fade.area.w
                }

                Case(shape, format, short, upright, cell * (if (upright) format.height else format.width).toDouble() / GRID)
            }
        }
        val between = cases.filter { it.junction % 1.0 != 0.0 }

        println("PROBE junctions=${cases.map { "${it.shape} ${it.junction}" }}")
        assertTrue(between.isNotEmpty(), "positive control: a shortened scrim whose junction falls between two pixels: ${cases.map { it.junction }}")

        for (case in between.distinctBy { it.shape }) {
            val plan = laws.plan.withLayout(case.shape, case.layout)
            val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "short-scrim")).value
            val line = junctionLine(template, case.format, case.shape, case.upright, Math.round(case.junction).toInt())
            val bare = studioJson.decodeFromString(Template.serializer(), templateBytes(template).replace(" - 1px", "").replace(" + 1px", ""))

            assertEquals(emptyList(), hairlines(line), "${case.shape}: no row of the photograph shows at the junction: $line")
            assertTrue(hairlines(junctionLine(bare, case.format, case.shape, case.upright, Math.round(case.junction).toInt())).isNotEmpty(), "${case.shape} control: with no outset a row at the junction is lighter than the rows around it")
        }
    }

    @Test
    fun `a see-through plain panel and fade are not outset, so the row the outset would paint twice is not there, and the full-opacity pair is outset`() {
        val laws = run(Style.PHOTO_LED, can).laws
        var pairs = 0

        for (shape in listOf(AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE)) {
            val layout = laws.plan.layouts[shape] ?: continue

            for (cells in SHORT_SCRIM_FADE_CELLS) {
                val short = layout.withShortScrim(cells) ?: continue
                val fade = short.panels.first { it.shape.isFade && it.overPicture }
                val plain = short.panels.first { it.shape == PanelShape.RECT && it.overPicture && it.color == fade.color }
                fun boxOf(panels: List<Panel>) = decorShapes(1, panels.first { it.shape.isFade && it.overPicture }, shape, short.copy(panels = panels), PlanType.DIAGONAL).map { it.box }

                val full = boxOf(listOf(plain, fade))
                val alone = boxOf(listOf(fade))
                val seeThrough = boxOf(listOf(plain.copy(opacity = 90), fade.copy(opacity = 90)))
                val fadeOnly = boxOf(listOf(plain, fade.copy(opacity = 90)))
                val plainOnly = boxOf(listOf(plain.copy(opacity = 90), fade))
                pairs++

                assertTrue(full != alone, "$shape at $cells cells: control: the pair at full opacity is outset over the plain panel")
                assertEquals(alone, seeThrough, "$shape at $cells cells: a see-through pair is not outset")
                assertEquals(alone, fadeOnly, "$shape at $cells cells: a see-through fade is not outset")
                assertEquals(alone, plainOnly, "$shape at $cells cells: a fade against a see-through plain panel is not outset")
            }
        }

        assertTrue(pairs > 0, "positive control: some shortened scrim was read ($pairs)")
    }

    @Test
    fun `the placement of a square is judged in the story's frame against every product the clearing placed it for, a cut-out's exact box as well as a scene's located one`() {
        val cleared = run(Style.PHOTO_LED, can).cleared
        assertTrue(AspectClass.SQUARE in placedClasses(cleared), "positive control: the square is placed")

        // The plan as the unborn story lays it: the story is not derived, so it is laid in the square's frame.
        val plan = cleared.plan.copy(storyRows = 0)
        val laid = AcceptedPlan(plan, assertIs<PlanResult.Ok<Template>>(compilePlan(plan, cleared.template.id)).value)

        fun clearIn(pictures: List<LabeledFacts>) = placementStandsClear(laid, AspectClass.SQUARE, formats, content, brand.tokens, exampleFonts, pictures)
        fun cutOut(box: Frac) = listOf(LabeledFacts("product 1", "hero/cut-out-1", PictureFacts(2048, 2048, PictureKind.PRODUCT, box, null)))

        assertTrue(clearIn(can), "control: the can the square was placed for, a located scene, stands clear in every size of the class")
        // A cut-out whose exact box fills the photograph is cut at any crop. A gate that judged only located scenes passed it for want of a picture to judge.
        assertTrue(!clearIn(cutOut(Frac(0.0, 0.0, 1.0, 1.0))), "a cut-out that is cut in the frames of the class is not stood clear by the placement")
        assertTrue(!clearIn(emptyList()), "with no product to judge the placement is not taken as clear")
    }

    @Test
    fun `a class the clearing placed keeps the sentences the words' fit told of its layout, and one it laid anew keeps none`() {
        val photoLed = run(Style.PHOTO_LED, can)
        val placed = placedClasses(photoLed.cleared)
        val anew = AspectClass.entries.filter { it !in placed && photoLed.laws.plan.layouts[it]?.picture?.area == whole && photoLed.cleared.plan.layouts[it]?.picture?.area != whole }
        val told = (placed + anew).associateWith { Mend(it, MendKind.FILL, "The ${it.word} gives the photograph more cells.") }
        val words = FilledPlan(photoLed.laws, emptyList(), told.values.toList(), emptyList())
        val stage = clearFullPhotographs(photoLed.laws, formats, content, brand.tokens, exampleFonts, can)
        val merged = words.thenCleared(stage)

        assertTrue(placed.isNotEmpty() && anew.isNotEmpty(), "positive control: some class was placed and some laid anew: $placed $anew")
        assertTrue(stage.kept.containsAll(placed) && stage.kept.none { it in anew } && stage.shapes.containsAll(anew + placed), "the clearing's kept classes are the ones it placed or cropped, and its shapes still name every class it changed: ${stage.kept} of ${stage.shapes}")

        for (shape in placed) {
            assertTrue(told.getValue(shape) in merged.mends, "${shape.name}: the words' sentence is kept")
            assertTrue(merged.mends.any { it.shape == shape && "stands clear of the scrim" in it.sentence }, "${shape.name}: and the clearing's own after it")
        }

        for (shape in anew)
            assertTrue(told.getValue(shape) !in merged.mends, "${shape.name}: the layout was laid anew, so the words' sentence is dropped")
    }

    @Test
    fun `where the template has no story the story is laid as the square's frame, so the placement is read in it too, and the story's crop is the anchor's`() {
        val storied = run(Style.PHOTO_LED, can)
        val laws = storyless(storied.laws)
        val story = formats.first { it.safeArea != null && it.height > it.width }
        val padded = paddedScenes(can)

        assertNull(laws.template.story, "positive control: the plan has no story of its own")

        val stage = clearFullPhotographs(laws, formats, content, brand.tokens, exampleFonts, can)
        val anchor = checkNotNull(stage.accepted.plan.pictureAnchors?.square) { "the square is placed: ${stage.mends}" }
        val crop = Crop(anchor.x, anchor.y, checkNotNull(stage.accepted.plan.layouts.square.picture).zoom / 100.0)
        val windows = heroWindowsOf(stage.accepted.template, AspectClass.SQUARE, formats, content, brand.tokens, exampleFonts, can)

        assertTrue(story in placementSizes(formats, laws.template), "the placement reads the story where the template has none of its own")
        assertTrue(story !in placementSizes(formats, storied.cleared.template), "control: and does not where it has one")
        assertTrue(windows.any { story.name in it.where }, "the square's windows include the story's frame: ${windows.map { it.where }}")
        assertTrue(standsClear(windows, can, padded, crop), "the product stands whole and clear of the scrim in every size of the square, the story's frame included")
        assertEquals(crop, placementCropAt(stage.accepted, AspectClass.SQUARE, story), "the story draws the anchor")
        assertNull(placementCropAt(storied.cleared, AspectClass.SQUARE, story), "control: a template with a story of its own gives the story its own crop, not the anchor")
        assertTrue(heroWindowsOf(storied.cleared.template, AspectClass.SQUARE, formats, content, brand.tokens, exampleFonts, can).none { story.name in it.where }, "control: and the story is no size of the square")

        // A product at the photograph's right edge: the story's frame (1080 by 1138) is cropped closer than the square's, so the first placement that stands clear in the sizes without a safe area cuts it there, and the first the story's frame allows does not.
        val edge = scene(Frac(0.88, 0.3, 0.1, 0.3))
        val edgePadded = paddedScenes(edge)
        val picture = checkNotNull(laws.plan.layouts.square.picture)
        val without = heroWindowsOf(laws.template, AspectClass.SQUARE, formats.filter { it.safeArea == null }, content, brand.tokens, exampleFonts, edge)
        val with = heroWindowsOf(laws.template, AspectClass.SQUARE, formats, content, brand.tokens, exampleFonts, edge)
        val first = checkNotNull(fullPlacements(without, edge, edgePadded, picture.zoom, 150, focusPointOf(picture.focus)).firstOrNull())
        val firstWith = checkNotNull(fullPlacements(with, edge, edgePadded, picture.zoom, 150, focusPointOf(picture.focus)).firstOrNull())

        assertTrue(!standsClear(with, edge, edgePadded, first.crop), "the placement the sizes without a safe area give leaves the product cut in the story's frame")
        assertTrue(standsClear(with, edge, edgePadded, firstWith.crop) && firstWith.anchorX != first.anchorX, "the placement that reads the story's frame stands it clear: ${firstWith.anchorX} against ${first.anchorX}")

        // The same through the stage itself, for a product at the right of the photograph's middle: the clearing of the storyless plan keeps an anchor that stands it clear in the story's frame too,
        // which is not the one the placement read in the sizes without a safe area picks.
        val right = scene(Frac(0.6, 0.3, 0.1, 0.3))
        val rightPadded = paddedScenes(right)
        val stage2 = clearFullPhotographs(laws, formats, content, brand.tokens, exampleFonts, right)
        val kept = checkNotNull(stage2.accepted.plan.pictureAnchors?.square) { "the square is placed for the product at the right: ${stage2.mends}" }
        val keptCrop = Crop(kept.x, kept.y, checkNotNull(stage2.accepted.plan.layouts.square.picture).zoom / 100.0)
        val rightWith = heroWindowsOf(stage2.accepted.template, AspectClass.SQUARE, formats, content, brand.tokens, exampleFonts, right)
        val rightWithout = heroWindowsOf(laws.template, AspectClass.SQUARE, formats.filter { it.safeArea == null }, content, brand.tokens, exampleFonts, right)
        val rightFirst = checkNotNull(fullPlacements(rightWithout, right, rightPadded, picture.zoom, 150, focusPointOf(picture.focus)).firstOrNull())

        assertTrue(rightWith.any { story.name in it.where }, "the square's windows include the story's frame")
        assertTrue(standsClear(rightWith, right, rightPadded, keptCrop), "the clearing keeps an anchor that stands the product clear in every size of the square, the story's frame included")
        assertTrue(!standsClear(rightWith, right, rightPadded, rightFirst.crop), "control: the placement read without the story's frame cuts it there")
        assertTrue(kept.x != rightFirst.anchorX, "so the anchor the clearing keeps (${kept.x}) is not the one read without the story's frame (${rightFirst.anchorX})")
    }
}
