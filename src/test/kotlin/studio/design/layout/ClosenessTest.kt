package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanGround
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanMotif
import io.github.clacy44.creative.pipeline.template.plan.concept.lightRolesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.decodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SeamDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.variety.ClassSignature
import io.github.clacy44.creative.pipeline.template.plan.variety.DeviceFamily
import io.github.clacy44.creative.pipeline.template.plan.variety.MIN_SHOWN_DISTANCE
import io.github.clacy44.creative.pipeline.template.plan.variety.MIN_SIBLING_DISTANCE
import io.github.clacy44.creative.pipeline.template.plan.variety.MaskClass
import io.github.clacy44.creative.pipeline.template.plan.variety.PicturePlace
import io.github.clacy44.creative.pipeline.template.plan.variety.PlanSignature
import io.github.clacy44.creative.pipeline.template.plan.variety.TextGround
import io.github.clacy44.creative.pipeline.template.plan.variety.distanceOf
import io.github.clacy44.creative.pipeline.template.plan.variety.signatureOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the likeness check says of an answer against the candidates that passed and the designs made earlier. */
class ClosenessTest {
    private fun classOf(
        place: PicturePlace = PicturePlace.RIGHT,
        mask: MaskClass = MaskClass.ARCH,
        ground: TextGround = TextGround.SURFACE
    ) = ClassSignature(
        place = place,
        share = 0.4,
        mask = mask,
        ground = ground,
        devices = setOf(DeviceFamily.ROUNDS),
        tone = PictureTone.NONE,
        align = TextAlign.LEFT,
        logo = LogoCorner.TOP_LEFT,
        buttonShape = ButtonShape.PILL,
        buttonIcon = ButtonIcon.ARROW,
        badge = BadgeStyle.entries.first()
    )

    private fun uniform(one: ClassSignature) = PlanSignature(planShapes.associateWith { one }, TypeSet.CLASSIC, HeadlineAccent.NONE)

    private val concept = PlanConcept(
        id = "arch-1",
        family = PlanType.ARCH,
        wordsOn = Role.SURFACE,
        button = FillRole.ACCENT,
        brief = "",
        motif = PlanMotif.BANDS,
        ground = PlanGround.WINDOWED
    )

    private val systemConcept = concept.copy(system = "flash-script")

    /** One design, and one that differs from it in the place, the mask and the ground only: 0.425 apart. */
    private val one = uniform(classOf())
    private val near = uniform(classOf(place = PicturePlace.LEFT, mask = MaskClass.ROUND, ground = TextGround.INK))

    /** One that differs in the place only: 0.2 apart. */
    private val nearer = uniform(classOf(place = PicturePlace.LEFT))

    @Test
    fun `the designs of the tests are the distances the floors are read against`() {
        assertEquals(0.425, distanceOf(one, near), 1e-9)
        assertEquals(0.2, distanceOf(one, nearer), 1e-9)
        assertTrue(MIN_SHOWN_DISTANCE < distanceOf(one, near) && distanceOf(one, near) < MIN_SIBLING_DISTANCE)
    }

    @Test
    fun `an answer nearer than the floor to a candidate that passed is told with the sentence for it, and the candidate itself is no sibling`() {
        val passed = mapOf(1 to PassedSignature(one, system = false))
        val told = closenessOf(passed, emptyList(), index = 2, concept = concept, mine = near)

        assertEquals(listOf("square", "portrait", "landscape"), told.siblings.map { it.substringBefore(" ") })
        assertTrue(told.siblings.all { "it looks like layout 1, which has already passed" in it }, told.siblings.toString())
        assertEquals(emptyList(), told.shown)
        assertEquals(emptyList(), closenessOf(passed, emptyList(), index = 1, concept = concept, mine = near).siblings)
    }

    @Test
    fun `the first candidate to pass has nobody to be like, whatever it looks like`() {
        val told = closenessOf(emptyMap(), emptyList(), index = 1, concept = concept, mine = one)

        assertEquals(emptyList(), told.siblings)
        assertEquals(emptyList(), told.shown)
    }

    @Test
    fun `two candidates that both carry a system are held to the shown floor, and a system and a plain one to the sibling floor`() {
        val system = mapOf(1 to PassedSignature(one, system = true))
        val plain = mapOf(1 to PassedSignature(one, system = false))

        assertEquals(emptyList(), closenessOf(system, emptyList(), 2, systemConcept, near).siblings, "0.425 is far enough for two systems")
        assertTrue(closenessOf(system, emptyList(), 2, systemConcept, nearer).siblings.isNotEmpty(), "0.2 is under the floor of two systems")
        assertTrue(closenessOf(plain, emptyList(), 2, systemConcept, near).siblings.isNotEmpty(), "a system and a plain candidate keep 0.45")
        assertTrue(closenessOf(system, emptyList(), 2, concept, near).siblings.isNotEmpty(), "so do a plain candidate and a system")
    }

    @Test
    fun `the nearest design made earlier is told when it is nearer than the shown floor, as a design already made for the campaign`() {
        val told = closenessOf(emptyMap(), listOf(ShownDesign(near), ShownDesign(one)), index = 1, concept = concept, mine = one)

        assertEquals(emptyList(), told.siblings)
        assertTrue(told.shown.isNotEmpty())
        assertTrue(told.shown.all { "it looks like a design already made for this campaign" in it }, told.shown.toString())
        assertEquals(emptyList(), closenessOf(emptyMap(), listOf(ShownDesign(near)), index = 1, concept = concept, mine = one).shown, "0.425 is not a repeat")
    }

    /** A straight split on the surface with no riders, the photograph at the start and no type contrast. */
    private val straight = ArtDirection(photo = PhotoDirection(end = LineEnd.START))

    /** The straight split with a diagonal edge and the photograph at the end: two axes apart from it. */
    private val diagonalAtEnd = straight.copy(
        seam = SeamDirection(SeamShape.DIAGONAL, lean = 24),
        photo = PhotoDirection(end = LineEnd.END)
    )

    /** The straight split with a line in the accent: one axis apart from it. */
    private val accented = straight.copy(type = TypeDirection(accent = AccentTarget.LAST_LINE))

    @Test
    fun `two directions that differ in two of the five axes are not alike, however near their signatures are`() {
        val passed = mapOf(1 to PassedSignature(one, system = false, direction = straight))
        val withPaint = diagonalAtEnd.copy(riders = listOf(RiderDirection(RiderKind.SWATH, null, Role.ACCENT)))

        assertEquals(emptyList(), closenessOf(passed, emptyList(), 2, concept, one, written = diagonalAtEnd).siblings)
        assertEquals(emptyList(), closenessOf(passed, emptyList(), 2, concept, nearer, written = withPaint).siblings)
    }

    @Test
    fun `a direction that differs from one that passed in fewer than two axes is alike, however far apart their signatures are`() {
        val passed = mapOf(1 to PassedSignature(one, system = false, direction = straight))
        val far = near.copy(typeSet = TypeSet.POSTER)

        assertTrue(MIN_SIBLING_DISTANCE <= distanceOf(one, far))
        assertTrue(closenessOf(passed, emptyList(), 2, concept, far, written = accented).siblings.isNotEmpty())
        assertTrue(closenessOf(passed, emptyList(), 2, concept, one, written = straight).siblings.isNotEmpty())
    }

    @Test
    fun `a direction beside a plain plan that passed, and a plain plan beside a direction, are held to the floor`() {
        val plain = mapOf(1 to PassedSignature(one, system = false))
        val directed = mapOf(1 to PassedSignature(one, system = false, direction = straight))

        assertTrue(closenessOf(plain, emptyList(), 2, concept, near, written = diagonalAtEnd).siblings.isNotEmpty())
        assertTrue(closenessOf(directed, emptyList(), 2, concept, near).siblings.isNotEmpty())
    }

    @Test
    fun `an earlier directed design two axes apart is not a repeat, however near their signatures are`() {
        val told = closenessOf(emptyMap(), listOf(ShownDesign(one, straight)), 1, concept, one, written = diagonalAtEnd)

        assertEquals(emptyList(), told.shown)
    }

    @Test
    fun `an earlier directed design fewer than two axes apart is a repeat, however far apart their signatures are`() {
        val far = near.copy(typeSet = TypeSet.POSTER)
        val told = closenessOf(emptyMap(), listOf(ShownDesign(one, straight)), 1, concept, far, written = accented)

        assertTrue(MIN_SHOWN_DISTANCE <= distanceOf(one, far))
        assertTrue(told.shown.isNotEmpty())
        assertTrue(told.shown.all { "it looks like a design already made for this campaign" in it }, told.shown.toString())
    }

    @Test
    fun `an earlier plain design keeps the shown floor beside a direction, and so does an earlier direction beside a plain plan`() {
        val plain = listOf(ShownDesign(one))
        val directed = listOf(ShownDesign(one, straight))

        assertTrue(closenessOf(emptyMap(), plain, 1, concept, nearer, written = diagonalAtEnd).shown.isNotEmpty(), "0.2 is under the floor")
        assertEquals(emptyList(), closenessOf(emptyMap(), plain, 1, concept, near, written = accented).shown, "0.425 is not a repeat")
        assertTrue(closenessOf(emptyMap(), directed, 1, concept, nearer).shown.isNotEmpty(), "a plain plan is read by its signature")
    }

    private fun decoded(text: String) = (decodeDirected(text) as PlanResult.Ok).value

    /** The plan of [text] stamped with [style] and expanded by the laws for a pack shot in [family], as the studio does. */
    private fun expandedPlan(text: String, style: Style, family: PlanType): LayoutPlan {
        val answer = decoded(text)
        val stamped = answer.direction.copy(style = style, density = null, system = null)

        return expandDirection(stamped, DirectionCampaign(answer.name, answer.idea, family, PictureKind.PACK_SHOT)).plan
    }

    @Test
    fun `the third candidate of the first recorded run is its own beside the first, which its signature alone could not tell`() {
        val light = lightRolesOf(migasol.tokens)
        val firstPlan = expandedPlan(CREAM_SPLIT, Style.MINIMAL, PlanType.ARCH)
        val thirdPlan = expandedPlan(DIAGONAL_SWATH, Style.GEOMETRIC, PlanType.ORBIT)
        val first = signatureOf(firstPlan, emptyMap())
        val third = signatureOf(thirdPlan, emptyMap())
        val passed = mapOf(1 to PassedSignature(first, system = false, direction = firstPlan.direction))

        assertTrue(distanceOf(first, third) < MIN_SHOWN_DISTANCE, distanceOf(first, third).toString())
        assertTrue(closenessOf(passed, emptyList(), 3, concept, third).siblings.isNotEmpty(), "the signature alone calls them alike")
        assertEquals(emptyList(), closenessOf(passed, emptyList(), 3, concept, third, thirdPlan.direction, light).siblings)
    }
}

/** Answer 1-1 of Gemini job job_mw6vqzkjs5y9 (the first recorded run, campaign gal-golden-mornings), which passed and was saved. */
private const val CREAM_SPLIT = """{"name":"Clean Cream Split","idea":"Warm breakfast photography at the start and top, paired with a cream ground and classic type.","direction":{"arrangement":"split","photo":{"end":"start","square":"start","upright":"top","share":"regular","tone":"none"},"seam":null,"riders":[],"ground":"surface","type":{"set":"classic","align":"start","accent":"none","accentFace":"same","size":"large","eyebrow":"upper"},"button":{"place":"column","shape":"pill","icon":"arrow","color":"primary"},"logo":{"size":"regular"},"badge":{"shape":"pill","color":"accent"}}}"""

/** Answer 3-1 of the same job, refused as alike although it differs from [CREAM_SPLIT] in four of the five axes. */
private const val DIAGONAL_SWATH = """{"name":"Golden Diagonal Swath","idea":"A diagonal cut on cream with golden brush swaths, bold capitals, and a script first line.","direction":{"arrangement":"split","photo":{"end":"end","square":"end","upright":"top","share":"regular","tone":"none"},"seam":{"shape":"diagonal","lean":24,"rise":"start"},"riders":[{"kind":"swath","side":"across","color":"accent"}],"ground":"surface","type":{"set":"caps","align":"start","accent":"firstLine","accentFace":"script","size":"regular","eyebrow":"upper"},"button":{"place":"column","shape":"pill","icon":"arrow","color":"primary"},"logo":{"size":"regular"},"badge":{"shape":"burst","color":"accent"}}}"""
