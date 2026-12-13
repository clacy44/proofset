package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.draw.coverSource
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.drawnSubject
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The single photograph fitted to the clear part of its window: the drawn subject's box, and the crop that clears the seam. */
class SubjectClearTest {
    private val square = allFrames.first { it.first.id == "social-square" }
    private val portrait = allFrames.first { it.first.id == "social-portrait" }
    private val seam = sheetSeam(SeamKind.DIAGONAL)

    /**
     * A subject of 0.2 by 0.5 of a square photograph, a little left of its middle: at the template's own focus it lies
     * too near the square window's seam, and the focus has to move for it to be clear.
     */
    private val centered = HeroSubject(1000, 1000, 0.3, 0.25, 0.2, 0.5)

    /**
     * A subject of 0.25 by 0.30 of a square photograph, a little below its middle: the portrait's window is short (742 px
     * of 1350), and the centered subject of 0.2 by 0.5 would be too tall for the band to leave it clear. At the template's
     * own focus this one lies too near the portrait window's seam, and the focus has to move for it to be clear.
     */
    private val small = HeroSubject(1000, 1000, 0.375, 0.40, 0.25, 0.30)

    private fun windowFor(name: String) = windows.first { it.first == name }.second

    private fun layoutOf(template: Template, shape: AspectClass): ClassLayout = template.layouts.getValue(shape)

    /** The crop the builder draws the hero of [template] with at the square social size, for [content]. */
    private fun squareCrop(template: Template, content: CreativeContent): Crop {
        val layout = layoutOf(template, AspectClass.SQUARE)

        return LayoutBuilder(template, square.first, content, migasol.tokens, exampleFonts).heroCrop(checkNotNull(layout.hero), layout)
    }

    @Test
    fun `the subject's box is the picture rules' drawn subject for the same crop`() {
        val random = Random(20261209)
        repeat(200) {
            val width = random.nextInt(200, 4000)
            val height = random.nextInt(200, 4000)
            val frac = Frac(
                x = random.nextDouble(0.0, 0.5),
                y = random.nextDouble(0.0, 0.5),
                w = random.nextDouble(0.1, 0.5),
                h = random.nextDouble(0.1, 0.5)
            )
            val window = Box(
                x = random.nextDouble(0.0, 500.0),
                y = random.nextDouble(0.0, 500.0),
                width = random.nextDouble(50.0, 1500.0),
                height = random.nextDouble(50.0, 1500.0)
            )
            val crop = Crop(random.nextDouble(), random.nextDouble(), random.nextDouble(1.0, 2.5))
            val facts = PictureFacts(width, height, PictureKind.PACK_SHOT, frac, null)

            val expected = drawnSubject(facts, frac, window, coverSource(width.toDouble(), height.toDouble(), window, crop))
            val actual = subjectBox(HeroSubject(width, height, frac.x, frac.y, frac.w, frac.h), window, crop)

            assertEquals(expected.x, actual.x, 1e-9)
            assertEquals(expected.y, actual.y, 1e-9)
            assertEquals(expected.width, actual.width, 1e-9)
            assertEquals(expected.height, actual.height, 1e-9)
        }
    }

    @Test
    fun `the chosen crop clears the band on the square and the portrait window and keeps the template's zoom`() {
        for ((frameOfSize, name, subject) in listOf(Triple(square, "photo right", centered), Triple(portrait, "photo top", small))) {
            val (format, frame) = frameOfSize
            val hero = windowFor(name)
            val lines = seamLines(seam, hero, frame)
            val riders = drawnRiders(seam, lines.first(), frame)
            val window = frame.box(hero.box)
            val artboard = Box(0.0, 0.0, frame.width, frame.height)
            val base = Crop(0.5, 0.5, 1.0)

            val crop = assertNotNull(clearCrop(window, artboard, base, subject, lines, riders, frame), "${format.id} has a clear crop")
            val box = subjectBox(subject, window, crop)
            val line = lines.first()
            val edge = line.edge
            val right = box.x + box.width
            val bottom = box.y + box.height
            val corners = listOf(Vec(box.x, box.y), Vec(right, box.y), Vec(box.x, bottom), Vec(right, bottom))
            val along = corners.map { ((it - edge.start) dot edge.direction) / edge.length }
            val distance = corners.minOf { (it - edge.start) dot edge.normal }
            val band = bandDepth(line, riders, maxOf(0.0, along.min()), minOf(1.0, along.max()), frame)

            assertEquals(base.zoom, crop.zoom, 0.0, "${format.id} zoom")
            assertNotEquals(base, crop, "positive control: ${format.id} at the template's own focus is not clear")
            assertTrue(distance >= band + CLEARANCE * frame.u, "${format.id}: $distance from the edge, the band reaches $band")
            assertTrue(box.x >= window.x && box.y >= window.y, "${format.id}: inside the window")
            assertTrue(right <= window.x + window.width && bottom <= window.y + window.height, "${format.id}: inside the window")
        }
    }

    @Test
    fun `with no seam, no subject or a cut-out the crop is the template's own`() {
        val own = checkNotNull(builtInTemplate("diagonal"))
        val seamed = seamTemplate(seam)
        val spec = checkNotNull(layoutOf(seamed, AspectClass.SQUARE).hero)
        val base = Crop(spec.focusX, spec.focusY, spec.zoom)
        val located = cellContent(PictureSet.PHOTO)
        val unlocated = cellContent(PictureSet.PHOTO, located = false)
        val cutOut = cellContent(PictureSet.CUTOUT).copy(heroSubject = located.heroSubject)
        val clearable = located.copy(heroSubject = centered)

        assertEquals(base, squareCrop(own, located), "no seam")
        assertEquals(base, squareCrop(seamed, unlocated), "no subject")
        assertEquals(base, squareCrop(seamed, cutOut), "a cut-out")
        assertNotEquals(base, squareCrop(seamed, clearable), "positive control: a seam and a subject move the crop")
    }

    @Test
    fun `a seam on a masked window leaves the template's crop`() {
        val seamed = seamTemplate(seam)
        val layout = layoutOf(seamed, AspectClass.SQUARE)
        val ellipse = Mask(ShapeKind.ELLIPSE)
        val masked = seamed.copy(
            layouts = seamed.layouts + (AspectClass.SQUARE to layout.copy(hero = checkNotNull(layout.hero).copy(mask = ellipse)))
        )
        val spec = checkNotNull(layout.hero)

        assertEquals(Crop(spec.focusX, spec.focusY, spec.zoom), squareCrop(masked, cellContent(PictureSet.PHOTO)))
    }

    @Test
    fun `when no candidate keeps the subject in view the template's crop stays`() {
        val (_, frame) = square
        val hero = windowFor("photo right")
        val lines = seamLines(seam, hero, frame)
        val big = HeroSubject(1000, 1000, 0.05, 0.05, 0.9, 0.9)
        val artboard = Box(0.0, 0.0, frame.width, frame.height)

        val riders = drawnRiders(seam, lines.first(), frame)

        assertNull(clearCrop(frame.box(hero.box), artboard, Crop(0.5, 0.5, 1.0), big, lines, riders, frame))
        assertNull(roomiestCrop(frame.box(hero.box), artboard, Crop(0.5, 0.5, 1.0), big, lines, frame))

        val seamed = seamTemplate(seam)
        val spec = checkNotNull(layoutOf(seamed, AspectClass.SQUARE).hero)
        val crowded = cellContent(PictureSet.PHOTO).copy(heroSubject = big)

        assertEquals(Crop(spec.focusX, spec.focusY, spec.zoom), squareCrop(seamed, crowded))
    }

    /** The portrait template's own picture window, crop and seam lines, in which no crop clears the planned band for the can. */
    private class Portrait(val window: Box, val artboard: Box, val base: Crop, val lines: List<SeamLine>, val frame: Frame)

    private fun portraitSetup(): Portrait {
        val (_, frame) = portrait
        val layout = layoutOf(seamTemplate(seam), AspectClass.PORTRAIT)
        val hero = checkNotNull(layout.hero)

        return Portrait(
            window = frame.box(hero.box),
            artboard = Box(0.0, 0.0, frame.width, frame.height),
            base = Crop(hero.focusX, hero.focusY, hero.zoom),
            lines = seamLines(seam, hero, frame),
            frame = frame
        )
    }

    @Test
    fun `when no crop is clear the crop is the one with the largest smallest gap, nearest the template's focus on a tie`() {
        val p = portraitSetup()
        val can = checkNotNull(cellContent(PictureSet.PHOTO).heroSubject)
        val riders = drawnRiders(seam, p.lines.first(), p.frame)

        assertNull(clearCrop(p.window, p.artboard, p.base, can, p.lines, riders, p.frame), "positive control: no crop is clear for the can")

        val chosen = assertNotNull(roomiestCrop(p.window, p.artboard, p.base, can, p.lines, p.frame))
        val edge = p.lines.first().edge
        fun gapOf(crop: Crop) = gapToEdge(subjectBox(can, p.window, crop), edge)

        val steps = (1.0 / SUBJECT_FOCUS_STEP).toInt()
        val window = p.window
        val inView = (0..steps).flatMap { x -> (0..steps).map { y -> Crop(x * SUBJECT_FOCUS_STEP, y * SUBJECT_FOCUS_STEP, p.base.zoom) } }
            .filter { crop ->
                val box = subjectBox(can, window, crop)
                box.x >= window.x && box.y >= window.y && box.x + box.width <= window.x + window.width &&
                    box.y + box.height <= window.y + window.height
            }

        assertTrue(inView.isNotEmpty(), "some crop keeps the can in view")
        val best = inView.maxOf { gapOf(it) }

        assertTrue(gapOf(chosen) >= best - 1e-6, "the chosen gap ${gapOf(chosen)} is the largest of the candidates in view, $best")
        // The gap does not depend on the focus x on the portrait's bottom seam, so the tie goes to the template's focus x.
        assertEquals(p.base.focusX, chosen.focusX, 1e-9, "a tie goes to the focus nearest the template's: $chosen")

        val content = cellContent(PictureSet.PHOTO)
        val layout = layoutOf(seamTemplate(seam), AspectClass.PORTRAIT)
        val builder = LayoutBuilder(seamTemplate(seam), portrait.first, content, migasol.tokens, exampleFonts)
        val drawn = builder.heroCrop(checkNotNull(layout.hero), layout)

        assertEquals(chosen, drawn, "the builder draws the hero with that crop")
    }

    @Test
    fun `a crop that draws the subject over a box to keep off is taken only when none avoids it`() {
        val (_, frame) = square
        val hero = windowFor("photo right")
        val window = frame.box(hero.box)
        val artboard = Box(0.0, 0.0, frame.width, frame.height)
        val lines = seamLines(seam, hero, frame)
        val can = checkNotNull(cellContent(PictureSet.PHOTO).heroSubject)
        val base = Crop(0.5, 0.5, 1.0)
        val plain = checkNotNull(roomiestCrop(window, artboard, base, can, lines, frame))
        val drawn = subjectBox(can, window, plain)
        val room = CLEARANCE * frame.u
        val small = Box(drawn.x + drawn.width * 0.45, drawn.y + drawn.height * 0.45, drawn.width * 0.1, drawn.height * 0.1)

        val kept = checkNotNull(roomiestCrop(window, artboard, base, can, lines, frame, listOf(small)))
        val keptBox = subjectBox(can, window, kept)

        assertNotEquals(plain, kept, "positive control: the crop moves off a box over the subject")
        assertTrue(!keptBox.overlaps(small, room), "the subject, $keptBox, meets $small")

        val everywhere = Box(window.x - 10, window.y - 10, window.width + 20, window.height + 20)

        val crowded = roomiestCrop(window, artboard, base, can, lines, frame, listOf(everywhere))

        assertEquals(plain, crowded, "no crop avoids a box over the window")
        assertEquals(plain, roomiestCrop(window, artboard, base, can, lines, frame, emptyList()))
    }

    @Test
    fun `the builder draws the picture again with a crop that keeps the subject off the badge, where one can`() {
        val (format, frame) = square
        val withBadge = seamTemplate(seam)
        val layout = layoutOf(withBadge, AspectClass.SQUARE)
        val without = withBadge.copy(layouts = withBadge.layouts + (AspectClass.SQUARE to layout.copy(badge = null)))
        val content = cellContent(PictureSet.SMALL)
        val plain = builtDocument(without, format, content, "no badge")
        val hero = plain.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }
        val subject = subjectBox(checkNotNull(content.heroSubject), layerBox(hero), hero.crop)

        // A badge of 0.06 of the artboard across, over the subject's near edge as the crop without a badge draws it.
        val across = 0.06 * frame.u
        val centerX = (subject.x + subject.width * 0.02 - across / 2) / frame.width
        val centerY = (subject.y + subject.height * 0.1 - across / 2) / frame.height
        val over = checkNotNull(layout.badge).copy(box = BoxSpec("${centerX}w", "${centerY}h", "0.06u", "0.06u"))
        val badged = withBadge.copy(layouts = withBadge.layouts + (AspectClass.SQUARE to layout.copy(badge = over)))

        val document = builtDocument(badged, format, content, "badge over the subject")
        val badges = document.layers.filterIsInstance<Layer.Badge>()
        val badge = checkNotNull(badges.firstOrNull()) { "the badge is built: ${document.origin?.dropped}" }
        val moved = document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }
        val after = subjectBox(checkNotNull(content.heroSubject), layerBox(moved), moved.crop)

        val badgeBox = turned(layerBox(badge), badge.rotation)

        assertTrue(badgeBox.overlaps(subject, 0.0), "positive control: the badge lies over the subject of the plain build")
        assertNotEquals(hero.crop, moved.crop, "the crop moved")
        assertTrue(!badgeBox.overlaps(after, CLEARANCE * frame.u), "the subject, $after, meets the badge")
    }
}
