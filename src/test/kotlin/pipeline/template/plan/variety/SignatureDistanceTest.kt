package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The distance between two signatures: each weight alone, and the pairs of plans the calibration measured. */
class SignatureDistanceTest {
    private val quiet = ClassSignature(
        place = PicturePlace.RIGHT,
        share = 0.5,
        mask = MaskClass.RECT,
        ground = TextGround.PRIMARY,
        devices = emptySet(),
        tone = PictureTone.NONE,
        align = TextAlign.LEFT,
        logo = LogoCorner.TOP_LEFT,
        buttonShape = ButtonShape.PILL,
        buttonIcon = ButtonIcon.ARROW,
        badge = null
    )

    private fun everyClass(look: ClassSignature) = PlanSignature(
        classes = planShapes.associateWith { look },
        typeSet = TypeSet.CLASSIC,
        headlineAccent = HeadlineAccent.NONE
    )

    private val base = everyClass(quiet)

    private fun PlanSignature.withClass(shape: AspectClass, look: ClassSignature) = copy(classes = classes + (shape to look))

    @Test
    fun `a signature is at no distance from itself`() {
        assertEquals(0.0, distanceOf(base, base))
    }

    @Test
    fun `each axis alone, in every class, moves the distance by its weight over the scale`() {
        val moved = listOf(
            PLACE_WEIGHT to quiet.copy(place = PicturePlace.LEFT),
            MASK_WEIGHT to quiet.copy(mask = MaskClass.ARCH),
            GROUND_WEIGHT to quiet.copy(ground = TextGround.INK),
            TONE_WEIGHT to quiet.copy(tone = PictureTone.MONO),
            ALIGN_WEIGHT to quiet.copy(align = TextAlign.CENTER),
            LOGO_WEIGHT to quiet.copy(logo = LogoCorner.BOTTOM_RIGHT),
            BUTTON_WEIGHT to quiet.copy(buttonShape = ButtonShape.SQUARE),
            BADGE_WEIGHT to quiet.copy(badge = BadgeStyle.BURST)
        )

        for ((weight, look) in moved)
            assertEquals(weight / DISTANCE_SCALE, distanceOf(base, everyClass(look)), 1e-9, look.toString())
    }

    @Test
    fun `the button differs by its icon as by its shape, and not twice for both`() {
        assertEquals(BUTTON_WEIGHT / DISTANCE_SCALE, distanceOf(base, everyClass(quiet.copy(buttonIcon = ButtonIcon.CHEVRON))), 1e-9)
        assertEquals(
            BUTTON_WEIGHT / DISTANCE_SCALE,
            distanceOf(base, everyClass(quiet.copy(buttonShape = ButtonShape.CIRCLE, buttonIcon = ButtonIcon.NONE))),
            1e-9
        )
    }

    @Test
    fun `the share counts in proportion up to two fifths and in full beyond`() {
        assertEquals(SHARE_WEIGHT * 0.5 / DISTANCE_SCALE, distanceOf(base, everyClass(quiet.copy(share = 0.3))), 1e-9)
        assertEquals(SHARE_WEIGHT / DISTANCE_SCALE, distanceOf(base, everyClass(quiet.copy(share = 0.1))), 1e-9)
        assertEquals(SHARE_WEIGHT / DISTANCE_SCALE, distanceOf(base, everyClass(quiet.copy(share = 0.0))), 1e-9)
    }

    @Test
    fun `the devices count by one less their Jaccard index, and two designs with none are alike`() {
        val bands = quiet.copy(devices = setOf(DeviceFamily.BANDS))
        val both = quiet.copy(devices = setOf(DeviceFamily.BANDS, DeviceFamily.LINES))
        val other = quiet.copy(devices = setOf(DeviceFamily.MARKS))

        assertEquals(0.0, distanceOf(everyClass(bands), everyClass(bands)))
        assertEquals(DEVICES_WEIGHT / DISTANCE_SCALE, distanceOf(base, everyClass(bands)), 1e-9)
        assertEquals(DEVICES_WEIGHT * 0.5 / DISTANCE_SCALE, distanceOf(everyClass(bands), everyClass(both)), 1e-9)
        assertEquals(DEVICES_WEIGHT / DISTANCE_SCALE, distanceOf(everyClass(bands), everyClass(other)), 1e-9)
    }

    @Test
    fun `one class alone counts by its weight among the weights of the five`() {
        val left = quiet.copy(place = PicturePlace.LEFT)
        val all = SQUARE_WEIGHT + LANDSCAPE_WEIGHT + PORTRAIT_WEIGHT + TALL_WEIGHT + SKYSCRAPER_WEIGHT
        val weights = mapOf(
            AspectClass.SQUARE to SQUARE_WEIGHT,
            AspectClass.LANDSCAPE to LANDSCAPE_WEIGHT,
            AspectClass.PORTRAIT to PORTRAIT_WEIGHT,
            AspectClass.TALL to TALL_WEIGHT,
            AspectClass.SKYSCRAPER to SKYSCRAPER_WEIGHT
        )

        assertEquals(6.0, all)

        for ((shape, weight) in weights) {
            val moved = base.withClass(shape, left)

            assertEquals(PLACE_WEIGHT, classDistance(base, moved, shape))
            assertEquals(PLACE_WEIGHT * weight / all / DISTANCE_SCALE, distanceOf(base, moved), 1e-9, shape.name)
        }
    }

    @Test
    fun `the type set and the headline accent count outside the classes`() {
        assertEquals(TYPE_SET_WEIGHT / DISTANCE_SCALE, distanceOf(base, base.copy(typeSet = TypeSet.POSTER)), 1e-9)
        assertEquals(HEADLINE_ACCENT_WEIGHT / DISTANCE_SCALE, distanceOf(base, base.copy(headlineAccent = HeadlineAccent.LAST_LINE)), 1e-9)
    }

    @Test
    fun `two signatures that differ in everything are one apart, and the distance has no direction`() {
        val far = quiet.copy(
            place = PicturePlace.LEFT,
            share = 0.0,
            mask = MaskClass.ARCH,
            ground = TextGround.INK,
            devices = setOf(DeviceFamily.BANDS),
            tone = PictureTone.DEEP,
            align = TextAlign.RIGHT,
            logo = LogoCorner.BOTTOM,
            buttonShape = ButtonShape.CIRCLE,
            badge = BadgeStyle.PILL
        )
        val other = everyClass(far).copy(typeSet = TypeSet.SCRIPT, headlineAccent = HeadlineAccent.FIRST_LINE)

        assertEquals(1.0, distanceOf(base, other), 1e-9)
        assertEquals(distanceOf(base, other), distanceOf(other, base))
    }

    @Test
    fun `the two thresholds are the first values`() {
        assertEquals(0.45, MIN_SIBLING_DISTANCE)
        assertEquals(0.30, MIN_SHOWN_DISTANCE)
        assertTrue(MIN_SHOWN_DISTANCE < MIN_SIBLING_DISTANCE)
    }

    private fun declared(plan: LayoutPlan) = signatureOf(
        plan,
        planShapes.associateWith { shape -> checkNotNull(plan.layouts[shape]).panels.mapNotNull { familyOf(it.shape) }.toSet() }
    )

    private fun distanceBetween(folder: String, first: String, second: String) = distanceOf(
        declared(readPlan("src/main/resources/layouts/$folder/$first.json")),
        declared(readPlan("src/main/resources/layouts/$folder/$second.json"))
    )

    /** The pairs the signature's calibration measured, with the devices read from the plans' panels. */
    @Test
    fun `the pairs of studio plans of the calibration come out as measured, to two decimals`() {
        assertEquals(0.39, distanceBetween("systems", "calm-round", "red-geometric"), 0.005)
        assertEquals(0.79, distanceBetween("systems", "flash-script", "tinted-field"), 0.005)
        assertEquals(0.23, distanceBetween("worked", "diagonal", "fullbleed"), 0.005)
        assertEquals(0.36, distanceBetween("worked", "arch", "orbit"), 0.005)
        assertEquals(0.26, distanceBetween("built-in", "arch", "orbit"), 0.005)
    }

    @Test
    fun `two near copies are under the sibling threshold and two plain opposites are over it`() {
        assertTrue(distanceBetween("systems", "calm-round", "red-geometric") < MIN_SIBLING_DISTANCE)
        assertTrue(distanceBetween("systems", "flash-script", "tinted-field") > MIN_SIBLING_DISTANCE)
    }
}
