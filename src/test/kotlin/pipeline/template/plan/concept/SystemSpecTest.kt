package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.PlanGround
import io.github.clacy44.creative.pipeline.template.plan.PlanMotif
import io.github.clacy44.creative.pipeline.template.plan.PlanType
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.conceptProblems
import io.github.clacy44.creative.pipeline.template.plan.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.directionProblems
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.readSystemPlans
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/** The axes of a design system, derived from its plan file and nothing else (PlanSystem.kt). */
class SystemSpecTest {
    private fun spec(id: String) = systemSpecs.single { it.id == id }

    private fun resource(path: String): String =
        (LayoutPlan::class.java.getResourceAsStream(path) ?: error("no resource $path")).use { String(it.readAllBytes(), Charsets.UTF_8) }

    @Test
    fun `the systems are those of systemPlanIds, in its order, each over its own plan`() {
        assertEquals(systemPlanIds, systemSpecs.map { it.id })
        for (spec in systemSpecs) assertSame(systemPlan(spec.id), spec.plan, spec.id)
    }

    @Test
    fun `red geometric is a diagonal design in its file's type set and tone, with leaning bars and an outline triangle, and its words on the surface`() {
        val red = spec("red-geometric")
        val plan = checkNotNull(systemPlan("red-geometric"))
        assertEquals(PlanType.DIAGONAL, red.family)
        assertEquals(plan.typeSet, red.typeSet)
        // The tone is the one all three roomy shapes of the file carry: derived, never written in the code.
        assertEquals(setOf(red.tone), listOf(plan.layouts.square, plan.layouts.portrait, plan.layouts.landscape).map { it.picture?.tone }.toSet())
        assertEquals(
            setOf(PanelShape.LEAN_RIGHT, PanelShape.TRIANGLE_OUTLINE, PanelShape.BAND_DOWN, PanelShape.BAND_DOWN_OUTLINE), red.devices.toSet(),
            "the file's devices: the lean and the outline triangle of the landscape, the bands of the square and the portrait; the cut corner of the portrait is gone, so that the photograph shows 45 percent of the frame"
        )
        assertEquals(Role.SURFACE, red.wordsOn)
        assertEquals(
            PlanMotif.BANDS,
            red.motif,
            "a lean and an outline triangle tie, and the diagonal asks for bands first"
        )
        // The picture spans the width of the portrait shape and a side of the square and landscape, so the split ground
        // is the file's.
        assertEquals(
            PlanGround.SPLIT,
            red.ground,
            "the picture of the portrait shape now spans the width, so the split ground is the plan's"
        )
    }

    @Test
    fun `flash script is a diagonal design in the script type set, with no tone, a brush and a band, and its words on the accent`() {
        val flash = spec("flash-script")
        assertEquals(PlanType.DIAGONAL, flash.family)
        assertEquals(TypeSet.SCRIPT, flash.typeSet)
        assertEquals(PictureTone.NONE, flash.tone)
        assertEquals(
            setOf(PanelShape.BRUSH, PanelShape.BAND_UP),
            flash.devices.toSet(),
            "the rect of the tall shape is a plain rectangle and tells nothing"
        )
        assertEquals(Role.ACCENT, flash.wordsOn)
        assertEquals(
            PlanGround.FLAT,
            flash.ground,
            "the framed picture does not span a side, so the split ground is not the plan's, and the flat one is"
        )
    }

    @Test
    fun `a shape that differs in tone from another leaves the system with no tone`() {
        val red = checkNotNull(systemPlan("red-geometric"))
        val plan = red.copy(
            layouts = red.layouts.copy(
                portrait = red.layouts.portrait.copy(
                    picture = red.layouts.portrait.picture!!.copy(tone = PictureTone.TINTED)
                )
            )
        )
        assertEquals(PictureTone.NONE, systemSpec("mixed", plan).tone)
    }

    @Test
    fun `a file read through readSystemPlans derives its axes with no change to the code`() {
        // A flash script plan with its brush turned into a triangle, its band into an outline triangle and its type set
        // into the poster: a new system in a new file.
        val text = resource("/layouts/systems/flash-script.json")
            .replace("\"brush\"", "\"triangle\"")
            .replace("\"bandUp\"", "\"triangleOutline\"")
            .replace("\"script\"", "\"poster\"")
        val plans = readSystemPlans(listOf("blue-triangles")) { path -> text.takeIf { path == "/layouts/systems/blue-triangles.json" } }
        val spec = systemSpec("blue-triangles", plans.getValue("blue-triangles"))
        assertEquals("blue-triangles", spec.id)
        assertEquals(PlanType.DIAGONAL, spec.family)
        assertEquals(TypeSet.POSTER, spec.typeSet)
        assertEquals(setOf(PanelShape.TRIANGLE, PanelShape.TRIANGLE_OUTLINE), spec.devices.toSet())
        assertEquals(PlanMotif.TRIANGLES, spec.motif, "both devices are words of the triangles")
        assertEquals(Role.ACCENT, spec.wordsOn)
        // Offered where its type set is, and carried by the diagonal candidate in place of the two systems on file.
        assertEquals(
            listOf("blue-triangles"),
            systemsOffered(PictureKind.PACK_SHOT, TypeSet.entries, listOf(spec), cutOut = true).map { it.id }
        )
        val concepts = conceptsFor(
            2,
            PictureKind.PACK_SHOT,
            migasol.tokens,
            0,
            TypeSet.entries,
            listOf(spec),
            cutOut = true
        )
        assertEquals(listOf(null, "blue-triangles"), concepts.map { it.system })
        assertEquals(PlanMotif.TRIANGLES, concepts[1].motif)
        assertEquals(TypeSet.POSTER, concepts[1].typeSet)
    }

    @Test
    fun `a missing text and a text the strict reader refuses are failures that name the file`() {
        assertEquals("the system plan /layouts/systems/gone.json is missing from the resources", assertFailsWith<IllegalStateException> { readSystemPlans(listOf("gone")) { null } }.message)
        assertNotNull(assertFailsWith<IllegalStateException> { readSystemPlans(listOf("bad")) { "{}" } }.message?.takeIf { it.startsWith("the system plan /layouts/systems/bad.json cannot be read") })
        assertNull(systemPlan("no-such-system"))
    }

    @Test
    fun `every system's words sit on the color of its derived words-on in all five shapes, so its own concept passes the concept check`() {
        for (spec in systemSpecs) {
            val concept = conceptsFor(
                4,
                PictureKind.SCENE,
                migasol.tokens,
                0,
                TypeSet.entries,
                listOf(spec),
                cutOut = true
            ).single { it.system == spec.id }
            assertEquals(emptyList(), conceptProblems(spec.plan, concept), spec.id)
            assertEquals(emptyList(), directionProblems(spec.plan, concept), spec.id)
        }
    }
}
