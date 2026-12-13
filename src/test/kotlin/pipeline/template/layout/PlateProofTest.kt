package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Origin
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.defaultSafeArea
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordsGroundProblems
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

private val liveDesigns = listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split")

/**
 * The plate that the proof measures is the plate that the user sees. The proof reads a build of a directed design with its plate held off the frame's edges and cut back from the words ([plateAsDrawn]), as the
 * finishing build draws it before any trial, and the finished document keeps that plate except where a trial it keeps seats the logo inward or keeps the words off the plate's padding: where the clamp is skipped against a picture
 * window both read the plate as built. A design whose plate lay under its words only in the build as it is made ("its words have contrast 1.0 to 1 where the logo plate lies under them") is no longer refused for it.
 */
class PlateProofTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val subject = strideon.first().facts.heroSubject()
    private val formats = builtInFormats()
    private val context = RenderContext(brand.tokens, exampleFonts, brand.images, Locale.ENGLISH)

    /** The saved design with its own wide and strip layouts as the laws write them, which the proof judges again. */
    private fun ownOf(name: String): Template {
        val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
        val campaign = DirectionCampaign(plan.name, plan.idea, plan.type, PictureKind.SCENE, roleColorsOf(brand.tokens), true)
        val expanded = expandDirection(checkNotNull(plan.direction), campaign).plan

        return assertIs<PlanResult.Ok<Template>>(compilePlan(plan.copy(layouts = plan.layouts.copy(wide = expanded.layouts.wide, strip = expanded.layouts.strip)), name)).value
    }

    private val content = brand.content(brand.productIds.first(), "en").copy(heroSubject = subject)

    private fun plateOf(document: CreativeDocument): Box? = document.layers.firstOrNull { it.slot == "logo-plate" }?.let { Box(it.x, it.y, it.width, it.height) }

    private fun built(template: Template, format: String): CreativeDocument {
        val size = formats.first { it.id == format }

        return assertIs<BuildResult.Built>(buildDocument(template, size, content, brand.tokens, exampleFonts)).document
    }

    @Test
    fun `a product box that takes the cut off the picture's window leaves the plate as built, so a clamp without that box draws another plate`() {
        val plate = Layer.Shape(id = "logo-plate", name = "Logo plate", slot = "logo-plate", x = 2.0, y = 40.0, width = 318.0, height = 60.0, shape = ShapeKind.RECT)
        val logo = Layer.Logo(id = "logo", name = "Logo", slot = "logo", x = 60.0, y = 52.0, width = 100.0, height = 36.0)
        val window = Layer.Image(id = "hero", name = "Hero", slot = "hero", x = 300.0, y = 0.0, width = 300.0, height = 600.0, asset = "hero/proof")
        val document = CreativeDocument(
            artboard = Artboard(width = 600, height = 600, safeArea = defaultSafeArea(600, 600)),
            layers = listOf(window, plate, logo),
            origin = Origin(templateId = "t", formatId = "f", productId = "p", locale = "en")
        )
        val product = Box(300.0, 20.0, 100.0, 100.0)

        val withoutProduct = checkNotNull(plateOf(platesClamped(document, emptyList())))
        val withProduct = checkNotNull(plateOf(platesClamped(document, listOf(product))))

        assertEquals(24.0, withoutProduct.x, 0.01, "positive control: the clamp without the product holds the plate off the frame's edge")
        assertEquals(2.0, withProduct.x, 0.01, "the cut that keeps the plate off the product leaves the window, so the plate stands as built")
    }

    @Test
    fun `the proof builds and clamps with the product the finish places, so its plate is the finish's at every size, which a content with no located product does not give`() {
        var same = 0
        var apart = 0

        for (case in finishCases(finishTemplates().take(3)).filter { it.template.directed }) {
            val carried = case.content.copy(hero = PROOF_HERO)
            val bare = carried.copy(heroSubject = null)
            val seen = plateOf(case.judged)
            val proof = plateOf(plateAsDrawn(case.template, (buildDocument(case.template, case.format, carried, brand.tokens, exampleFonts) as BuildResult.Built).document, carried))
            val without = plateOf(plateAsDrawn(case.template, (buildDocument(case.template, case.format, bare, brand.tokens, exampleFonts) as BuildResult.Built).document, bare))

            if (seen == null || proof == null || without == null)
                continue

            assertEquals(seen, proof, "${case.where}: the proof's plate is the finish's")
            same++

            if (listOf(without.x - seen.x, without.y - seen.y, without.width - seen.width, without.height - seen.height).any { abs(it) > 0.05 })
                apart++
        }

        assertTrue(same > 20, "positive control: $same plates were compared")
        assertTrue(apart > 0, "positive control: a proof with no located product draws another plate at $apart sizes")
    }

    @Test
    fun `a plate that lies under the words is not found under them once the proof reads it as the finish draws it`() {
        val template = ownOf("live-strideon-diagonal-surge")
        val plain = built(template, "mobile-banner")
        val headline = plain.layers.first { it.slot == "headline" }.boxed()
        // The build keeps its plate off the words' gap itself, so the case is made: the plate grown to reach under the headline, as a plate that the build left under words would.
        val document = plain.copy(
            layers = plain.layers.map { layer ->
                val plate = layer as? Layer.Shape

                if (plate == null || plate.slot != "logo-plate") layer else {
                    val left = minOf(plate.x, headline.x)
                    val top = minOf(plate.y, headline.y)
                    val right = maxOf(plate.x + plate.width, headline.x + headline.width)
                    val bottom = maxOf(plate.y + plate.height, headline.y + headline.height)

                    plate.copy(x = left, y = top, width = right - left, height = bottom - top)
                }
            }
        )
        val shape = layoutClassOf(template, formats.first { it.id == "mobile-banner" })
        val drawn = plateAsDrawn(template, document, content)

        assertTrue(overlapArea(checkNotNull(plateOf(document)), headline) > 0.0, "positive control: the plate grown under the headline lies under the words")
        assertEquals(0.0, overlapArea(checkNotNull(plateOf(drawn)), headline), 0.0, "the plate as the finish draws it keeps off the headline")
        assertEquals(emptyList(), wordsGroundProblems(drawn, context, shape), "the plate as the finish draws it")
    }

    @Test
    fun `the proof's notes carry the sentence of a plate it read cut back, which says what the user sees`() {
        val template = ownOf("live-strideon-diagonal-surge")
        val campaign = ProofCampaign(brand.tokens, exampleFonts, listOf("en"), emptyList(), mapOf("en" to content))
        val document = built(template, "mobile-banner")
        val drawn = plateAsDrawn(template, document, content)
        val proof = runBlocking { proveTemplate(template, campaign) }

        val told = drawn.origin?.plateNote.orEmpty()

        assertEquals(null, document.origin?.plateNote, "positive control: the build as it is made says nothing of the plate")
        assertTrue(told.isNotEmpty(), "positive control: the plate as drawn says what was done to it")
        val sentences = told.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }

        assertTrue(sentences.all { sentence -> proof.notes.any { sentence in it } }, "the notes carry each sentence of \"$told\": ${proof.notes}")
    }

    @Test
    fun `the plate's sentences are told once a design with the count of the sizes that carry each, and not size by size`() {
        val template = ownOf("live-strideon-diagonal-surge")
        val campaign = ProofCampaign(brand.tokens, exampleFonts, listOf("en"), emptyList(), mapOf("en" to content))
        val proof = runBlocking { proveTemplate(template, campaign) }
        val carried = formats.mapNotNull { format ->
            val note = plateAsDrawn(template, built(template, format.id), content).origin?.plateNote ?: return@mapNotNull null
            note.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }.map { it to format.id }
        }.flatten().groupBy({ it.first }, { it.second }).mapValues { it.value.toSet().size }

        assertTrue(carried.isNotEmpty(), "positive control: the plate as drawn carries a sentence at some size")

        for ((sentence, count) in carried)
            assertTrue("At $count of ${formats.size} sizes: $sentence" in proof.notes, "$sentence at $count sizes: ${proof.notes}")

        assertTrue(proof.notes.none { "copy): The plate" in it }, "no plate sentence is told size by size: ${proof.notes}")
    }

    @Test
    fun `the plate the proof reads is the plate of the finished document at every size, except where a trial the finish kept moved it`() {
        var same = 0
        var moved = 0

        for (name in liveDesigns) {
            val template = ownOf(name)

            for (format in formats) {
                val proof = plateOf(plateAsDrawn(template, built(template, format.id), content))
                val finished = (buildDocumentFinished(template, format, content, brand.tokens, exampleFonts) as? BuildResult.Built)?.document ?: continue
                val seen = plateOf(finished)
                val deeper = (finished.photographFoot() ?: 0.0) > (built(template, format.id).photographFoot() ?: 0.0) + 0.5
                val trial = deeper || finished.origin?.plateNote?.let { PLATE_ROOM_NOTE in it || PLATE_GAP_NOTE in it } == true

                if (proof == null || seen == null) {
                    assertEquals(proof == null, seen == null, "$name ${format.id}: a plate in one and not the other")
                    continue
                }

                val equal = listOf(proof.x - seen.x, proof.y - seen.y, proof.width - seen.width, proof.height - seen.height).all { abs(it) < 0.05 }

                if (equal)
                    same++
                else
                    moved++

                assertTrue(equal || trial, "$name ${format.id}: the proof read $proof and the user sees $seen with no trial kept")

                // Where the finish drew a skyscraper's window deeper, the product stands elsewhere and the proof's plate is no longer cut back against it: the plate seen is never the smaller.
                if (deeper)
                    assertTrue(seen.width >= proof.width - 0.05 && seen.height >= proof.height - 0.05, "$name ${format.id}: the window drawn deeper leaves a plate smaller than the proof read: $proof and $seen")
            }
        }

        assertTrue(same > 20, "positive control: the two plates are the same at $same sizes (moved by a kept trial at $moved)")
    }
}
