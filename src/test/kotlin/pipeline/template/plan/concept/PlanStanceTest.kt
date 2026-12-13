package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.variety.ClassSignature
import io.github.clacy44.creative.pipeline.template.plan.variety.DeviceFamily
import io.github.clacy44.creative.pipeline.template.plan.variety.MIN_SIBLING_DISTANCE
import io.github.clacy44.creative.pipeline.template.plan.variety.MaskClass
import io.github.clacy44.creative.pipeline.template.plan.variety.PicturePlace
import io.github.clacy44.creative.pipeline.template.plan.variety.PlanSignature
import io.github.clacy44.creative.pipeline.template.plan.variety.TextGround
import io.github.clacy44.creative.pipeline.template.plan.variety.distanceOf
import io.github.clacy44.creative.pipeline.template.plan.variety.placeOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The stance of a candidate: the table, the kinds of photograph, and its capacity. */
class PlanStanceTest {
    private val kinds = PictureKind.entries + listOf(null)

    private fun positionOf(concept: PlanConcept): Int = concept.id.substringAfterLast('-').toInt()

    private fun stanceOf(position: Int, round: Int = 0, kind: PictureKind? = PictureKind.PACK_SHOT) =
        stanceFor(position, round, kind, PlanType.ARCH, PlanGround.WINDOWED)

    @Test
    fun `positions 1, 2 and 3 put the picture right and above, left and below, large and central, in the five shapes`() {
        assertEquals(
            mapOf(
                AspectClass.SQUARE to PicturePlace.RIGHT,
                AspectClass.PORTRAIT to PicturePlace.TOP,
                AspectClass.LANDSCAPE to PicturePlace.RIGHT,
                AspectClass.TALL to PicturePlace.TOP,
                AspectClass.SKYSCRAPER to PicturePlace.TOP
            ),
            stanceOf(1).place
        )
        assertEquals(
            mapOf(
                AspectClass.SQUARE to PicturePlace.LEFT,
                AspectClass.PORTRAIT to PicturePlace.BOTTOM,
                AspectClass.LANDSCAPE to PicturePlace.LEFT,
                AspectClass.TALL to PicturePlace.BOTTOM,
                AspectClass.SKYSCRAPER to PicturePlace.BOTTOM
            ),
            stanceOf(2).place
        )
        assertEquals(
            mapOf(
                AspectClass.SQUARE to PicturePlace.TOP,
                AspectClass.PORTRAIT to PicturePlace.TOP,
                AspectClass.LANDSCAPE to PicturePlace.RIGHT,
                AspectClass.TALL to PicturePlace.TOP,
                AspectClass.SKYSCRAPER to PicturePlace.TOP
            ),
            stanceOf(3).place
        )
    }

    @Test
    fun `the words are aligned left, then right in square and landscape and centered in the narrow shapes, then centered, and the logo goes top left, top right and top`() {
        assertEquals(planShapes.associateWith { TextAlign.LEFT }, stanceOf(1).align)
        assertEquals(
            mapOf(
                AspectClass.SQUARE to TextAlign.RIGHT,
                AspectClass.LANDSCAPE to TextAlign.RIGHT,
                AspectClass.TALL to TextAlign.CENTER,
                AspectClass.PORTRAIT to TextAlign.CENTER,
                AspectClass.SKYSCRAPER to TextAlign.CENTER
            ),
            stanceOf(2).align
        )
        assertEquals(planShapes.associateWith { TextAlign.CENTER }, stanceOf(3).align)
        assertEquals(
            listOf(LogoCorner.TOP_LEFT, LogoCorner.TOP_RIGHT, LogoCorner.TOP),
            (1..3).map { stanceOf(it).logo }
        )
    }

    @Test
    fun `the button form of position p in round r is form (p - 1 + r) mod 3 of pill with arrow, square with none, rounded with chevron`() {
        val forms = listOf(
            ButtonShape.PILL to ButtonIcon.ARROW,
            ButtonShape.SQUARE to ButtonIcon.NONE,
            ButtonShape.ROUNDED to ButtonIcon.CHEVRON
        )

        for (round in 0..5)
            for (position in 1..3) {
                val stance = stanceOf(position, round)

                assertEquals(forms[(position - 1 + round) % 3], stance.buttonShape to stance.buttonIcon, "position $position round $round")
            }
    }

    @Test
    fun `a fullbleed candidate has the picture full in square, portrait and landscape whatever its position, and its position's place in tall and skyscraper`() {
        for (position in 1..3) {
            val stance = stanceFor(position, 0, PictureKind.SCENE, PlanType.FULLBLEED, PlanGround.FADED)

            for (shape in roomyShapes)
                assertEquals(PicturePlace.FULL, stance.place.getValue(shape), "position $position $shape")

            assertEquals(stanceOf(position).place.getValue(AspectClass.TALL), stance.place.getValue(AspectClass.TALL))
            assertEquals(stanceOf(position).place.getValue(AspectClass.SKYSCRAPER), stance.place.getValue(AspectClass.SKYSCRAPER))
        }
    }

    @Test
    fun `the tone is none for a pack shot, mono for the central candidate of a product on its backdrop, none for a scene, and none of them where the ground is tinted or there is no photograph`() {
        for (position in 1..3) {
            assertEquals(PictureTone.NONE, stanceOf(position, kind = PictureKind.PACK_SHOT).tone, "pack shot $position")
            assertEquals(PictureTone.NONE, stanceOf(position, kind = PictureKind.SCENE).tone, "scene $position")
            assertNull(stanceOf(position, kind = null).tone, "no photograph $position")
            assertEquals(
                if (position == 3) PictureTone.MONO else PictureTone.NONE,
                stanceOf(position, kind = PictureKind.PRODUCT).tone,
                "product $position"
            )
        }

        val tinted = { kind: PictureKind -> stanceFor(3, 0, kind, PlanType.FULLBLEED, PlanGround.TINTED).tone }

        assertNull(tinted(PictureKind.SCENE), "a tinted ground keeps its own tint on a scene")
        assertNull(tinted(PictureKind.PRODUCT), "a tinted ground keeps its own tint on a product")
        assertEquals(PictureTone.NONE, tinted(PictureKind.PACK_SHOT), "a pack shot's photograph is never toned")
    }

    @Test
    fun `a tone is only ever asked of a product and only mono, so no concept of a pack shot or a scene is asked for a toned picture`() {
        for (brand in listOf(migasol, larkwell))
            for (round in 0..11)
                for (kind in kinds)
                    for (concept in conceptsFor(3, kind, brand.tokens, round)) {
                        val tone = checkNotNull(concept.stance).tone

                        assertTrue(tone == null || tone == PictureTone.NONE || (kind == PictureKind.PRODUCT && tone == PictureTone.MONO), "$kind round $round ${concept.id}: $tone")
                    }
    }

    @Test
    fun `every concept carries the stance of its position, its round, its kind and its ground`() {
        for (round in 0..5)
            for (kind in kinds)
                for (concept in conceptsFor(3, kind, migasol.tokens, round))
                    assertEquals(
                        stanceFor(positionOf(concept), round, kind, concept.family, concept.ground),
                        concept.stance,
                        "$kind round $round ${concept.id}"
                    )
    }

    @Test
    fun `a candidate that carries a system takes the system plan's own places, button and tone and the position's alignment and logo, and a pack shot's tone is dropped`() {
        val everySystem = systemSpecs.map { it.id }.toSet()

        for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE, PictureKind.PRODUCT))
            for (round in 0..3) {
                val concepts = conceptsFor(3, kind, migasol.tokens, round, TypeSet.entries, systemSpecs, cleared = everySystem)

                for (concept in concepts.filter { it.system != null }) {
                    val spec = systemSpecs.single { it.id == concept.system }
                    val stance = checkNotNull(concept.stance)
                    val square = spec.plan.layouts.square

                    assertEquals(square.button.shape, stance.buttonShape, "${concept.id} button")
                    assertEquals(square.button.icon, stance.buttonIcon, "${concept.id} button icon")
                    assertEquals(if (kind == PictureKind.PACK_SHOT) PictureTone.NONE else spec.tone, stance.tone, "${concept.id} tone on $kind")
                    assertEquals(
                        stanceOf(positionOf(concept), round).align,
                        stance.align,
                        "${concept.id}: the alignment is the position's"
                    )
                    assertEquals(stanceOf(positionOf(concept), round).logo, stance.logo, "${concept.id}: the logo is the position's")

                    for (shape in planShapes) {
                        val layout = checkNotNull(spec.plan.layouts[shape])

                        assertEquals(
                            placeOf(layout.picture, layout.text.area),
                            stance.place.getValue(shape),
                            "${concept.id} place in ${shape.name}"
                        )
                    }
                }
            }
    }

    /**
     * The signature of the candidate that the stance and the concept predict, on the axes that code fixes before the
     * model answers: place, alignment, logo, button, tone, the ground of the words (their color), the type set and the
     * devices, which are counted as unlike between two candidates of one request because their motifs are unlike
     * (devices are the one axis here that the model draws, so the prediction is the rule's: "with distinct words-on
     * colors and distinct motifs"). Axes that nothing here knows (share, mask, badge, headline accent) are the same in
     * every candidate.
     */
    private fun predicted(concept: PlanConcept, devices: DeviceFamily, ground: Role = concept.wordsOn): PlanSignature {
        val stance = checkNotNull(concept.stance)

        return PlanSignature(
            classes = planShapes.associateWith { shape ->
                ClassSignature(
                    place = stance.place.getValue(shape),
                    share = 0.0,
                    mask = MaskClass.RECT,
                    ground = TextGround.valueOf(ground.name),
                    devices = setOf(devices),
                    tone = stance.tone ?: PictureTone.NONE,
                    align = stance.align.getValue(shape),
                    logo = stance.logo,
                    buttonShape = stance.buttonShape,
                    buttonIcon = stance.buttonIcon,
                    badge = null
                )
            },
            typeSet = concept.typeSet,
            headlineAccent = HeadlineAccent.NONE
        )
    }

    private fun closest(concepts: List<PlanConcept>): Double {
        val signatures = concepts.mapIndexed { i, concept -> predicted(concept, DeviceFamily.entries[i]) }

        return signatures.indices.flatMap { i -> (i + 1 until signatures.size).map { j -> distanceOf(signatures[i], signatures[j]) } }.min()
    }

    @Test
    fun `the three candidates of a request are at least forty-five hundredths apart on the stance axes for both test brands, every kind of photograph and rounds 0 to 11`() {
        var requests = 0

        for (brand in listOf(migasol, larkwell))
            for (kind in kinds)
                for (round in 0..11) {
                    val concepts = conceptsFor(3, kind, brand.tokens, round)
                    val where = "${brand.tokens.colors} $kind round $round: ${concepts.map { it.id }}"
                    val hexes = concepts.map { brand.tokens.colors.getValue(it.wordsOn.name.lowercase()) }

                    assertEquals(3, hexes.toSet().size, "the premise, three words-on colors: $where")
                    assertEquals(3, concepts.map { it.motif }.toSet().size, "the premise, three motifs: $where")
                    assertEquals(3, concepts.map { it.typeSet }.toSet().size, "the premise, three type sets: $where")
                    assertEquals(3, concepts.map { positionOf(it) }.toSet().size, "the premise, three positions: $where")

                    val least = closest(concepts)

                    assertTrue(least >= MIN_SIBLING_DISTANCE, "the closest pair is $least apart: $where")
                    requests++
                }

        assertEquals(2 * 4 * 12, requests, "positive control: every request was measured")
    }

    @Test
    fun `the capacity measure can fail because a repeated color under the words or a repeated motif takes the p1 and p3 pair under forty-five hundredths as the calibration measured`() {
        val concepts = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens)
        val first = concepts.first { positionOf(it) == 1 }
        val third = concepts.first { positionOf(it) == 3 }
        val apart = distanceOf(predicted(first, DeviceFamily.ROUNDS), predicted(third, DeviceFamily.MARKS))
        val sameColor = distanceOf(predicted(first, DeviceFamily.ROUNDS), predicted(third, DeviceFamily.MARKS, ground = first.wordsOn))
        val sameMotif = distanceOf(predicted(first, DeviceFamily.ROUNDS), predicted(third, DeviceFamily.ROUNDS))

        assertEquals(0.56, apart, 0.005)
        assertEquals(0.43, sameColor, 0.005)
        assertEquals(0.41, sameMotif, 0.005)
        assertNotNull(concepts.first().stance)
    }
}
