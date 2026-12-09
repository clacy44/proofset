package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.prompt.examplePlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val PACK_SHOT_FILE = "examples/migasol/assets/hot-cake-mix/reference.png"

/**
 * What the studio refuses an answer for when its candidate carries a system (systemProblems), and what its corrections
 * leave of the system.
 */
class SystemSignatureTest {
    private fun conceptOf(spec: SystemSpec) = conceptsFor(
        4,
        PictureKind.SCENE,
        migasol.tokens,
        0,
        TypeSet.entries,
        listOf(spec),
        cutOut = true
    ).single { it.system == spec.id }

    private fun SystemSpec.problems(plan: LayoutPlan) = systemProblems(plan, conceptOf(this), systemSpecs)

    /** [this] with [change] applied to the layout of every one of the five shapes. */
    private fun LayoutPlan.everyShape(change: (ShapeLayout) -> ShapeLayout): LayoutPlan = copy(
        layouts = planShapes.fold(layouts) { layouts, shape -> layouts.with(shape, change(checkNotNull(layouts[shape]))) }
    )

    private fun LayoutPlan.without(words: Collection<PanelShape>) = everyShape { it.copy(panels = it.panels.filter { panel -> panel.shape !in words }) }

    private fun LayoutPlan.toned(tone: PictureTone) = everyShape { it.copy(picture = it.picture?.copy(tone = tone)) }

    @Test
    fun `each system passes its own check`() {
        for (spec in systemSpecs)
            assertEquals(emptyList(), spec.problems(spec.plan), spec.id)
    }

    @Test
    fun `a concept with no system has nothing to check, and a system that is not on file is left alone`() {
        val plain = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens).first()
        assertEquals(emptyList(), systemProblems(examplePlan, plain))
        assertEquals(emptyList(), systemProblems(examplePlan, plain.copy(system = "no-such-system")))
    }

    @Test
    fun `a copy of each system with its devices removed is refused with the sentence that says what to write`() {
        val red = systemSpecs.single { it.id == "red-geometric" }
        val flash = systemSpecs.single { it.id == "flash-script" }
        assertEquals(
            listOf("system red-geometric: this candidate is the \"red-geometric\" system and the answer is missing its devices; use 2 of bandDown, triangleOutline, bandDownOutline, leanRight in square, portrait and landscape, as in the system's plan."),
            red.problems(red.plan.without(red.devices))
        )
        assertEquals(
            listOf("system flash-script: this candidate is the \"flash-script\" system and the answer is missing its devices; use 1 of bandUp, brush in square, portrait and landscape, as in the system's plan."),
            flash.problems(flash.plan.without(flash.devices))
        )
    }

    @Test
    fun `a wrong type set, a missing tone and all three together are told in one sentence each, with only the clauses that apply`() {
        val red = systemSpecs.single { it.id == "red-geometric" }
        val flash = systemSpecs.single { it.id == "flash-script" }
        // What the sentences name is read from the system as its file now has it: its tone word, its devices and how
        // many of them an answer must draw.
        assertNotEquals(PictureTone.NONE, red.tone, "red-geometric is a toned system")
        val tone = red.tone.promptWord()
        val devices = red.devices.joinToString(", ") { it.word }
        val need = maxOf(1, (red.devices.size + 1) / 2)
        assertEquals(
            listOf("system red-geometric: this candidate is the \"red-geometric\" system and the answer is missing the type set; write \"typeSet\": \"caps\", as in the system's plan."),
            red.problems(red.plan.copy(typeSet = TypeSet.POSTER))
        )
        assertEquals(
            listOf("system red-geometric: this candidate is the \"red-geometric\" system and the answer is missing the photograph tone; give the picture \"tone\": \"$tone\" in square, portrait and landscape, as in the system's plan."),
            red.problems(red.plan.toned(PictureTone.NONE))
        )
        val oneShape = red.plan.copy(
            layouts = red.plan.layouts.copy(
                landscape = red.plan.layouts.landscape.copy(
                    picture = red.plan.layouts.landscape.picture!!.copy(tone = PictureTone.NONE)
                )
            )
        )
        assertEquals(1, red.problems(oneShape).size, "the tone of one shape lacking is enough")
        assertEquals(
            listOf(
                "system red-geometric: this candidate is the \"red-geometric\" system and the answer is missing the type set, the photograph tone and its devices; write \"typeSet\": \"caps\", give the picture \"tone\": \"$tone\" in square, portrait and landscape, and use $need of $devices there, as in the system's plan."
            ),
            red.problems(red.plan.copy(typeSet = TypeSet.POSTER).toned(PictureTone.NONE).without(red.devices))
        )
        assertEquals(
            listOf("system flash-script: this candidate is the \"flash-script\" system and the answer is missing the type set; write \"typeSet\": \"script\", as in the system's plan."),
            flash.problems(flash.plan.copy(typeSet = TypeSet.CLASSIC))
        )
        assertEquals(
            emptyList(),
            flash.problems(flash.plan.toned(PictureTone.MONO)),
            "a system with no tone asks for none, and does not refuse one"
        )
    }

    /**
     * A system over the red plan whose devices are [devices], and a plan with one panel of each of [drawn] in every
     * shape and [skyscraper] in the skyscraper only.
     */
    private fun problemsWith(
        devices: List<PanelShape>,
        drawn: List<PanelShape>,
        skyscraper: List<PanelShape> = emptyList()
    ): List<String> {
        val red = systemSpecs.single { it.id == "red-geometric" }
        val spec = SystemSpec(
            "red-geometric",
            red.plan,
            red.family,
            red.typeSet,
            red.tone,
            red.motif,
            red.ground,
            red.wordsOn,
            devices
        )
        fun panels(words: List<PanelShape>) = words.map { Panel(it, Area(0, 0, 1, 1), Role.ACCENT, 100, false) }
        val all = red.plan.everyShape { it.copy(panels = panels(drawn)) }
        val plan = all.copy(
            layouts = all.layouts.with(AspectClass.SKYSCRAPER, all.layouts.skyscraper.copy(panels = panels(skyscraper)))
        )
        return systemProblems(plan, conceptOf(red), listOf(spec))
    }

    @Test
    fun `the threshold is half of the devices rounded up, one at least, counted over square, portrait and landscape`() {
        val four = listOf(PanelShape.LEAN_RIGHT, PanelShape.LEAN_LEFT, PanelShape.TRIANGLE_OUTLINE, PanelShape.CHEVRONS)
        assertEquals(
            1,
            problemsWith(four, listOf(PanelShape.LEAN_RIGHT)).size,
            "one of four is not enough: two are needed"
        )
        assertEquals(
            emptyList(),
            problemsWith(four, listOf(PanelShape.LEAN_RIGHT, PanelShape.CHEVRONS)),
            "two of four are"
        )
        assertTrue(
            "use 2 of leanRight, leanLeft, triangleOutline, chevrons" in problemsWith(four, emptyList()).single()
        )
        val three = four.take(3)
        assertEquals(1, problemsWith(three, listOf(PanelShape.LEAN_LEFT)).size, "one of three is not enough")
        assertEquals(
            emptyList(),
            problemsWith(three, listOf(PanelShape.LEAN_LEFT, PanelShape.TRIANGLE_OUTLINE)),
            "two of three are"
        )
        val two = four.take(2)
        assertEquals(emptyList(), problemsWith(two, listOf(PanelShape.LEAN_LEFT)), "one of two is")
        assertEquals(1, problemsWith(two, emptyList()).size)
        val one = four.take(1)
        assertEquals(emptyList(), problemsWith(one, listOf(PanelShape.LEAN_RIGHT)))
        assertEquals(1, problemsWith(one, emptyList()).size, "one at least")
        assertEquals(
            1,
            problemsWith(one, emptyList(), skyscraper = one).size,
            "a device drawn in the skyscraper only does not count"
        )
        assertEquals(emptyList(), problemsWith(four, four))
    }

    @Test
    fun `the studio's corrections of a plan keep its devices, its type set and its tone`() {
        for (spec in systemSpecs) {
            // A name that is too long, and a decoration moved onto the words: the near misses mendPlan corrects.
            val landscape = spec.plan.layouts.landscape
            val on = landscape.text.area.copy(h = 1)
            val crossing = spec.plan.copy(
                name = "A name of a system that is much longer than thirty-two characters",
                layouts = spec.plan.layouts.with(AspectClass.LANDSCAPE, landscape.copy(panels = landscape.panels.map { if (it.shape in spec.devices) it.copy(area = on) else it }))
            )
            val (mended, mends) = mendPlan(crossing)
            assertTrue(mends.isNotEmpty(), "positive control: ${spec.id} was corrected")
            assertEquals(spec.typeSet, mended.typeSet, spec.id)

            for (shape in planShapes)
                assertEquals(
                    checkNotNull(crossing.layouts[shape]).picture?.tone,
                    checkNotNull(mended.layouts[shape]).picture?.tone,
                    "${spec.id} ${shape.word}"
                )

            for (shape in planShapes)
                assertEquals(
                    checkNotNull(crossing.layouts[shape]).panels.map { it.shape }.sortedBy { it.ordinal },
                    checkNotNull(mended.layouts[shape]).panels.map { it.shape }.sortedBy { it.ordinal },
                    "${spec.id} ${shape.word}: no panel was deleted"
                )

            assertEquals(spec.devices, systemSpec(spec.id, mended).devices, spec.id)
            assertEquals(emptyList(), spec.problems(mended), spec.id)
        }
    }

    @Test
    fun `the picture corrections keep the devices, the type set and the tone of a system, and a plan that passes its check before them passes it after them`() {
        val pictures = listOf(
            LabeledFacts(
                "product 1",
                "hero/hot-cake-mix",
                measurePicture(ImageIO.read(Path.of(PACK_SHOT_FILE).toFile()))
            )
        )
        val copy = proofCampaignOf(migasol).copy.getValue("en")
        val formats = builtInFormats()
        var mendedAny = false

        for (spec in systemSpecs) {
            val compiled = assertIs<PlanResult.Ok<Template>>(compilePlan(spec.plan, "system-${spec.id}"), spec.id)
            val accepted = fitPlan(
                AcceptedPlan(spec.plan, compiled.value),
                formats,
                copy,
                migasol.tokens,
                exampleFonts,
                pictures
            ).accepted
            val made = mendPictures(accepted, formats, copy, migasol.tokens, exampleFonts, pictures)
            val after = made?.accepted?.plan ?: accepted.plan
            mendedAny = mendedAny || made != null
            assertEquals(spec.typeSet, after.typeSet, spec.id)

            for (shape in planShapes)
                assertEquals(
                    checkNotNull(spec.plan.layouts[shape]).picture?.tone,
                    checkNotNull(after.layouts[shape]).picture?.tone,
                    "${spec.id} ${shape.word}"
                )

            for (shape in planShapes)
                assertEquals(
                    checkNotNull(spec.plan.layouts[shape]).panels.map { it.shape },
                    checkNotNull(after.layouts[shape]).panels.map { it.shape },
                    "${spec.id} ${shape.word}: no panel deleted or re-ordered"
                )

            assertEquals(emptyList(), spec.problems(after), spec.id)
        }

        println("SYSTEM-MEND-PICTURES any system's pictures were mended: $mendedAny")
    }
}
