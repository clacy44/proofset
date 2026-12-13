package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanGround
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanMotif
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.wordsOfMotif
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The three sentences of the variety checks: the assigned place, the motif present, and the likeness to another design. */
class VarietyRulesTest {
    private val first = conceptsFor(3, PictureKind.PRODUCT, migasol.tokens).first()

    private val arch: LayoutPlan = checkNotNull(builtInPlan("arch")) { "the built-in arch plan is on file" }

    private fun ShapeLayout.withPicture(area: Area, text: Area) = copy(picture = checkNotNull(picture).copy(area = area), text = this.text.copy(area = text))

    private fun LayoutPlan.square(change: (ShapeLayout) -> ShapeLayout) = copy(layouts = layouts.copy(square = change(layouts.square)))

    /** The places [plan] writes, as a stance that asks for them, except that square asks for [asked]. */
    private fun asking(plan: LayoutPlan, asked: PicturePlace): PlanConcept {
        val stance = checkNotNull(first.stance)
        val written = planShapes.associateWith { shape ->
            val layout = checkNotNull(plan.layouts[shape])

            placeOf(layout.picture, layout.text.area)
        }

        return first.copy(stance = stance.copy(place = written + (AspectClass.SQUARE to asked)))
    }

    private val right = arch.square { it.withPicture(Area(6, 0, 6, 12), Area(0, 3, 6, 6)) }
    private val left = arch.square { it.withPicture(Area(0, 0, 6, 12), Area(6, 3, 6, 6)) }
    private val top = arch.square { it.withPicture(Area(0, 0, 12, 5), Area(0, 6, 12, 5)) }
    private val bottom = arch.square { it.withPicture(Area(0, 7, 12, 5), Area(0, 0, 12, 6)) }
    private val full = arch.square { it.withPicture(Area(0, 0, 12, 9), Area(0, 9, 12, 3)) }

    @Test
    fun `a picture that lies where the stance puts it is no fault`() {
        for ((plan, place) in listOf(right to PicturePlace.RIGHT, left to PicturePlace.LEFT, top to PicturePlace.TOP, bottom to PicturePlace.BOTTOM, full to PicturePlace.FULL))
            assertEquals(emptyList(), placeProblems(plan, asking(plan, place)), place.name)
    }

    @Test
    fun `a picture on the right where the stance asks for the left is told, with how to move it`() {
        assertEquals(
            listOf(
                "square layout: this candidate's picture is on the left of the words (its position); the answer puts it on the right of the words; put the picture window in the left columns and the text area beside it on the right."
            ),
            placeProblems(right, asking(right, PicturePlace.LEFT))
        )
    }

    @Test
    fun `each direction has its own words, for what is asked and for what is written`() {
        val sentence = { plan: LayoutPlan, asked: PicturePlace -> placeProblems(plan, asking(plan, asked)).single() }

        assertTrue(sentence(left, PicturePlace.RIGHT).startsWith("square layout: this candidate's picture is on the right of the words (its position); the answer puts it on the left of the words; "))
        assertTrue(sentence(left, PicturePlace.RIGHT).endsWith("put the picture window in the right columns and the text area beside it on the left."))
        assertTrue(sentence(bottom, PicturePlace.TOP).startsWith("square layout: this candidate's picture is above the words (its position); the answer puts it below the words; "))
        assertTrue(sentence(bottom, PicturePlace.TOP).endsWith("put the picture window in the upper rows and the text area below it."))
        assertTrue(sentence(top, PicturePlace.BOTTOM).startsWith("square layout: this candidate's picture is below the words (its position); the answer puts it above the words; "))
        assertTrue(sentence(top, PicturePlace.BOTTOM).endsWith("put the picture window in the lower rows and the text area above it."))
        assertTrue(sentence(top, PicturePlace.FULL).startsWith("square layout: this candidate's picture is over most of the artboard (its position); the answer puts it above the words; "))
        assertTrue(sentence(top, PicturePlace.FULL).endsWith("let the picture window cover most of the artboard, with the text area over it."))
        assertTrue(sentence(right, PicturePlace.TOP).contains("the answer puts it on the right of the words"))
    }

    @Test
    fun `a full-bleed design says its family, and a candidate with a system says its system's plan`() {
        val fullbleed = asking(full, PicturePlace.FULL).copy(family = PlanType.FULLBLEED)
        val ofSystem = asking(top, PicturePlace.BOTTOM).copy(system = "flash-script")

        assertEquals(emptyList(), placeProblems(full, fullbleed))
        assertTrue("(its family)" in placeProblems(top, asking(top, PicturePlace.FULL).copy(family = PlanType.FULLBLEED)).single())
        assertTrue("(as in its system's plan)" in placeProblems(top, ofSystem).single())
    }

    @Test
    fun `only square, portrait and landscape are checked, and a concept with no stance is not`() {
        val tall = arch.copy(layouts = arch.layouts.copy(tall = arch.layouts.tall.withPicture(Area(0, 0, 12, 4), Area(0, 5, 12, 5))))
        val stance = checkNotNull(first.stance)
        val asksTallOnly = first.copy(stance = stance.copy(place = planShapes.associateWith { PicturePlace.NONE } + (AspectClass.TALL to PicturePlace.RIGHT)))

        assertEquals(emptyList(), placeProblems(tall, asksTallOnly), "tall is told, not checked, and a place of none asks nothing")
        assertEquals(emptyList(), placeProblems(right, first.copy(stance = null)))
    }

    private val bands = Panel(PanelShape.BAND_UP, Area(0, 0, 4, 12), Role.ACCENT, 100, false)

    private fun withPanels(vararg panels: Pair<AspectClass, List<Panel>>): LayoutPlan = panels.fold(arch) { plan, (shape, list) ->
        plan.copy(
            layouts = when (shape) {
                AspectClass.SQUARE -> plan.layouts.copy(square = plan.layouts.square.copy(panels = list))
                AspectClass.PORTRAIT -> plan.layouts.copy(portrait = plan.layouts.portrait.copy(panels = list))
                AspectClass.LANDSCAPE -> plan.layouts.copy(landscape = plan.layouts.landscape.copy(panels = list))
                else -> plan.layouts
            }
        )
    }

    @Test
    fun `a shape with none of the motif's panels is told, with the words that would do`() {
        val plan = withPanels(AspectClass.SQUARE to emptyList(), AspectClass.PORTRAIT to listOf(bands), AspectClass.LANDSCAPE to listOf(bands))
        val concept = first.copy(motif = PlanMotif.BANDS)

        assertEquals(
            listOf(
                "square motif: this candidate's motif is bands; the layout has none of its panels; add one of ${wordsOfMotif(PlanMotif.BANDS).joinToString(", ")} where it can cross the picture's edge."
            ),
            motifPresenceProblems(plan, concept)
        )
    }

    @Test
    fun `one panel of the motif is enough, a corner word counts for bands and triangles, and the quiet motif asks for none`() {
        val corner = Panel(PanelShape.CORNER_TOP_LEFT, Area(0, 0, 4, 4), Role.ACCENT, 100, false)
        val plan = withPanels(AspectClass.SQUARE to listOf(corner), AspectClass.PORTRAIT to listOf(bands), AspectClass.LANDSCAPE to listOf(corner))

        assertEquals(emptyList(), motifPresenceProblems(plan, first.copy(motif = PlanMotif.BANDS)))
        assertEquals(listOf("portrait"), motifPresenceProblems(plan, first.copy(motif = PlanMotif.TRIANGLES)).map { it.substringBefore(" ") })
        assertEquals(emptyList(), motifPresenceProblems(withPanels(AspectClass.SQUARE to emptyList()), first.copy(motif = PlanMotif.QUIET)))
        assertEquals(emptyList(), motifPresenceProblems(withPanels(AspectClass.SQUARE to emptyList()), first.copy(motif = null)))
    }

    @Test
    fun `for the frames the framed picture mask counts, and the sentence says so`() {
        val bare = withPanels(AspectClass.SQUARE to emptyList(), AspectClass.PORTRAIT to emptyList(), AspectClass.LANDSCAPE to emptyList())
        val framed = bare.copy(
            layouts = bare.layouts.copy(
                square = bare.layouts.square.copy(picture = checkNotNull(bare.layouts.square.picture).copy(mask = PictureMask.FRAMED))
            )
        )
        val concept = first.copy(motif = PlanMotif.FRAMES)

        assertEquals(listOf("portrait", "landscape"), motifPresenceProblems(framed, concept).map { it.substringBefore(" ") })
        assertTrue(motifPresenceProblems(framed, concept).all { " or the framed picture mask where it can cross the picture's edge." in it })
    }

    private fun classOf(
        place: PicturePlace = PicturePlace.RIGHT,
        mask: MaskClass = MaskClass.ARCH,
        ground: TextGround = TextGround.SURFACE,
        devices: Set<DeviceFamily> = setOf(DeviceFamily.ROUNDS),
        align: TextAlign = TextAlign.LEFT
    ) = ClassSignature(
        place = place,
        share = 0.4,
        mask = mask,
        ground = ground,
        devices = devices,
        tone = PictureTone.NONE,
        align = align,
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

    @Test
    fun `the closeness sentence lists the axes that are equal in each shape that is too near, and tells the motif and the ground`() {
        val mine = uniform(classOf())
        val other = uniform(classOf(place = PicturePlace.TOP, align = TextAlign.RIGHT))
        val sentences = closenessProblems(mine, other, "layout 1, which has already passed", MIN_SIBLING_DISTANCE, concept)

        assertEquals(listOf("square", "portrait", "landscape"), sentences.map { it.substringBefore(" ") })
        assertEquals(
            "square layout: it looks like layout 1, which has already passed: the arch window, the words on surface and the same decoration (rounds); make it this candidate's own: draw this candidate's motif, bands, and keep this candidate's ground, windowed.",
            sentences.first()
        )
    }

    @Test
    fun `a shape that is the same in place says where the picture lies, and a design made earlier is told as one`() {
        val mine = uniform(classOf())
        val other = uniform(classOf(align = TextAlign.RIGHT, mask = MaskClass.RECT, devices = emptySet()))
        val sentence = closenessProblems(mine, other, "a design already made for this campaign", MIN_SHOWN_DISTANCE, concept).first()

        assertTrue(sentence.startsWith("square layout: it looks like a design already made for this campaign: the picture on the right and the words on surface;"), sentence)
    }

    @Test
    fun `when no shape is nearer than the floor the nearest one is told, and a design that has nothing in common is told as much of its arrangement`() {
        val mine = uniform(classOf())
        val far = uniform(
            classOf(
                place = PicturePlace.LEFT,
                mask = MaskClass.ROUND,
                ground = TextGround.INK,
                devices = setOf(DeviceFamily.BANDS),
                align = TextAlign.CENTER
            )
        )
        val sentences = closenessProblems(mine, far, "layout 2, which has already passed", MIN_SIBLING_DISTANCE, concept)

        assertEquals(1, sentences.size)
        assertEquals("square", sentences.single().substringBefore(" "))
        assertTrue("it looks like layout 2, which has already passed: much of its arrangement;" in sentences.single(), sentences.single())
    }

    @Test
    fun `only the shapes under the floor are told, the others are left alone`() {
        val mine = PlanSignature(planShapes.associateWith { classOf() }, TypeSet.CLASSIC, HeadlineAccent.NONE)
        val apart = classOf(
            place = PicturePlace.LEFT,
            mask = MaskClass.ROUND,
            ground = TextGround.INK,
            devices = setOf(DeviceFamily.BANDS),
            align = TextAlign.CENTER
        )
        val other = PlanSignature(
            planShapes.associateWith { if (it == AspectClass.PORTRAIT) classOf() else apart },
            TypeSet.CLASSIC,
            HeadlineAccent.NONE
        )

        assertEquals(
            listOf("portrait"),
            closenessProblems(mine, other, "layout 1, which has already passed", MIN_SIBLING_DISTANCE, concept).map { it.substringBefore(" ") }
        )
    }
}
