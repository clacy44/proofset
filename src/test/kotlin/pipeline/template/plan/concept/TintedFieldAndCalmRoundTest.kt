package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.CopyVariant
import io.github.clacy44.creative.pipeline.template.briefOf
import io.github.clacy44.creative.pipeline.template.campaignContent
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.localesOf
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.PlanGround
import io.github.clacy44.creative.pipeline.template.plan.PlanMotif
import io.github.clacy44.creative.pipeline.template.plan.PlanType
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.conceptProblems
import io.github.clacy44.creative.pipeline.template.plan.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.directionProblems
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/**
 * The tinted field and the calm round systems (layouts/systems): their derived axes, and each one accepted and proved
 * for every product of both example brands.
 */
@Tag("slow")
class TintedFieldAndCalmRoundTest {
    private fun spec(id: String) = systemSpecs.single { it.id == id }

    private val roomy = listOf("square", "portrait", "landscape")

    @Test
    fun `both are on file, in the order of the ids, after the two systems that were there`() {
        assertEquals(listOf("red-geometric", "flash-script", "tinted-field", "calm-round"), systemPlanIds)
        assertEquals(systemPlanIds, systemSpecs.map { it.id })
    }

    @Test
    fun `tinted field is a full-bleed design in the kicker type set, with a tinted picture, a leaning bar, and its words on the primary color`() {
        val tinted = spec("tinted-field")
        val plan = checkNotNull(systemPlan("tinted-field"))
        assertEquals(PlanType.FULLBLEED, tinted.family)
        assertEquals(TypeSet.KICKER, tinted.typeSet)
        assertEquals(plan.typeSet, tinted.typeSet)
        assertEquals(PictureTone.TINTED, tinted.tone)
        assertEquals(setOf(PanelShape.LEAN_RIGHT), tinted.devices.toSet(), "the one leaning bar (the slash) of the portrait, the square and the landscape; the portrait's rule, which lay under a full-bleed picture and could not be seen, is gone")
        assertEquals(Role.PRIMARY, tinted.wordsOn)
        assertEquals(PlanGround.TINTED, tinted.ground, "the picture is tinted, and the words are on that ground")
        for (layout in listOf(plan.layouts.square, plan.layouts.portrait, plan.layouts.landscape)) assertEquals(
            PictureTone.TINTED,
            layout.picture?.tone
        )
    }

    @Test
    fun `calm round is an orbit design in the caps type set, with a photograph whose edge an oval of the ground cuts to a curve, and its words on the surface`() {
        val calm = spec("calm-round")
        val plan = checkNotNull(systemPlan("calm-round"))
        assertEquals(PlanType.ORBIT, calm.family)
        assertEquals(TypeSet.CAPS, calm.typeSet)
        assertEquals(plan.typeSet, calm.typeSet)
        assertEquals(PictureTone.NONE, calm.tone)
        assertEquals(setOf(PanelShape.ELLIPSE), calm.devices.toSet(), "the oval of the ground that cuts the curve")
        assertEquals(PlanMotif.ROUNDS, calm.motif)
        assertEquals(Role.SURFACE, calm.wordsOn)
        // The curve is the ground-colored oval's, not a mask of the photograph, so that the product is set in the
        // whole of the window and not in a circle.
        for (layout in listOf(plan.layouts.square, plan.layouts.portrait, plan.layouts.landscape)) assertEquals(
            PictureMask.NONE,
            layout.picture?.mask
        )
    }

    @Test
    fun `both pass the concept check of their own derived axes, and every ground a shape's words sit on is the one the system names`() {
        for (id in listOf("tinted-field", "calm-round")) {
            val spec = spec(id)
            val concept = conceptsFor(
                4,
                PictureKind.SCENE,
                migasol.tokens,
                0,
                TypeSet.entries,
                listOf(spec),
                cutOut = true
            ).single { it.system == id }
            assertEquals(emptyList(), conceptProblems(spec.plan, concept), id)
            assertEquals(emptyList(), directionProblems(spec.plan, concept), id)
            assertEquals(emptyList(), systemProblems(spec.plan, concept, listOf(spec)), id)
        }
    }

    @Test
    fun `each is accepted by every check of the plan, and proved for every product of both example brands in every language, with campaign and limit copy`() = runBlocking {
        var proved = 0
        for (id in listOf("tinted-field", "calm-round")) {
            val accepted = assertIs<PlanOk<AcceptedPlan>>(
                acceptPlan(planText("src/main/resources/layouts/systems/$id.json"), "system-$id"),
                id
            ).value
            assertEquals(emptyList(), checkPlan(accepted.plan), id)
            for (brand in exampleBrands) for (product in briefOf(brand).products) {
                val locales = localesOf(brand)
                val campaign = ProofCampaign(
                    brand.tokens,
                    exampleFonts,
                    locales,
                    emptyList(),
                    locales.associateWith { campaignContent(brand, CopyVariant.STUDIO, product, it) }
                )
                assertEquals(
                    emptyList(),
                    proveTemplate(accepted.template, campaign).problems,
                    "$id ${brand.id} $product"
                )
                proved++
            }
        }
        assertTrue(proved >= 4, "the positive control: $proved proofs")
        assertEquals(2 * exampleBrands.sumOf { briefOf(it).products.size }, proved)
    }

    @Test
    fun `the shapes the three roomy sizes stand for are all there, and a product shown as a cut-out over its backdrop is offered both, and a single uncut photograph neither`() {
        for (id in listOf("tinted-field", "calm-round")) {
            val plan = checkNotNull(systemPlan(id))
            assertEquals(roomy.size, listOf(plan.layouts.square, plan.layouts.portrait, plan.layouts.landscape).size)
            for (kind in listOf(PictureKind.SCENE, PictureKind.PRODUCT)) assertTrue(
                id in systemsOffered(kind, TypeSet.entries, cutOut = true).map { it.id },
                "$id for $kind as a cut-out"
            )
            for (kind in listOf(PictureKind.SCENE, PictureKind.PRODUCT)) assertTrue(
                id !in systemsOffered(kind, TypeSet.entries, cutOut = false).map { it.id },
                "$id for $kind from one uncut photograph: it lies over the picture"
            )
        }
        assertTrue(
            "tinted-field" !in systemsOffered(PictureKind.PACK_SHOT, TypeSet.entries).map { it.id },
            "a pack shot's own photograph is never toned"
        )
        assertTrue("calm-round" in systemsOffered(null, TypeSet.entries).map { it.id })
    }
}
