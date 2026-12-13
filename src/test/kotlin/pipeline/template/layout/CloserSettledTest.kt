package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.mergeRebuild
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.layout.seam.closerCarries
import io.github.clacy44.creative.pipeline.template.layout.seam.closerCrop
import io.github.clacy44.creative.pipeline.template.layout.seam.closerDecide
import io.github.clacy44.creative.pipeline.template.layout.seam.closerStands
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.paddedScenes
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import java.awt.geom.Rectangle2D
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A creative whose words are edited is built again with no closer, merged with what was saved, and its photograph's crop is settled on the merged layers ([closerSettled]): the saved crop stays where it still
 * stands clear, a crop the person changed is never touched, and where the crop is decided again the person's own layers are in its way. The fixtures are the closer's: a live design of a trail shoe's photograph at the half page.
 */
class CloserSettledTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val formats = builtInFormats()
    private val template: Template = assertIs<PlanResult.Ok<Template>>(compilePlan(planOf("live-strideon-diagonal-surge"), "closer-settled")).value
    private val size: Format = formats.first { it.width == 300 && it.height == 600 }
    private val content: CreativeContent = brand.content(brand.productIds[0], "en").copy(heroSubject = strideon[0].facts.heroSubject())
    private val subject = checkNotNull(content.heroSubject)

    private fun planOf(name: String) = assertIs<PlanResult.Ok<LayoutPlan>>(
        decodePlan(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), PlanForm.STORED)
    ).value

    /** The document the studio's fresh build gives for [words]: the finished build, the photograph at the template's crop. */
    private fun freshOf(words: CreativeContent): CreativeDocument =
        (buildDocumentFinishedWith(template, size, words, brand.tokens, exampleFonts, BuildOptions().withoutCloser()) as BuildResult.Built).document

    /** The document as it was saved: the build with the closer, which the person's creative was made from. */
    private fun savedOf(words: CreativeContent): CreativeDocument =
        (buildDocumentFinishedWith(template, size, words, brand.tokens, exampleFonts) as BuildResult.Built).document

    private fun heroOf(document: CreativeDocument): Layer.Image = document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }

    private fun withCrop(document: CreativeDocument, crop: Crop, overrides: Set<String> = emptySet()): CreativeDocument =
        document.copy(layers = document.layers.map { if (it is Layer.Image && it.slot == "hero") it.copy(crop = crop, overrides = overrides) else it })

    private fun readOf(document: CreativeDocument) = checkNotNull(windowOf(document, size))

    private fun reworded(): CreativeContent = content.copy(headline = content.headline + " on every trail")

    /** The padded box of the product drawn in [document] at [crop], grown by [room]. */
    private fun grown(document: CreativeDocument, crop: Crop, room: Double): Rectangle2D {
        val hero = heroOf(document)
        val drawn = subjectBox(subject, Box(hero.x, hero.y, hero.width, hero.height), crop)

        return Rectangle2D.Double(drawn.x - 0.03 * drawn.width - room, drawn.y - 0.03 * drawn.height - room, drawn.width * 1.06 + 2 * room, drawn.height * 1.06 + 2 * room)
    }

    @Test
    fun `a saved crop that still stands clear is kept through an edit of the words, where the closer alone would decide another`() {
        val judged = savedOf(content)
        val plain = heroOf(freshOf(content)).crop
        val own = Crop(plain.focusX, plain.focusY, plain.zoom + 0.05)
        val saved = withCrop(judged, own)
        val merged = mergeRebuild(freshOf(reworded()), saved)

        assertEquals(content.hero, heroOf(saved).asset)
        assertTrue(closerStands(readOf(merged), subject, own, clearanceOf(size), null), "precondition: the saved crop stands on the merged layers")
        assertNotEquals(own, heroOf(judged).crop, "precondition: the saved crop is not the one the closer decides")

        assertEquals(own, heroOf(closerSettled(template, size, reworded(), merged, saved)).crop)
        assertNotEquals(own, heroOf(closerSettled(template, size, reworded(), merged, null)).crop, "control: with nothing saved the closer decides anew")
    }

    @Test
    fun `a crop the person changed is never touched, and the same crop without the override is not kept where it does not stand`() {
        val plain = heroOf(freshOf(content)).crop
        val wild = Crop(0.9, 0.9, 4.0)
        val own = withCrop(savedOf(content), wild, setOf("crop"))
        val merged = mergeRebuild(freshOf(reworded()), own)

        assertEquals(wild, heroOf(closerSettled(template, size, reworded(), merged, own)).crop)

        val plainSaved = withCrop(savedOf(content), wild)
        val mergedPlain = mergeRebuild(freshOf(reworded()), plainSaved)
        val settled = heroOf(closerSettled(template, size, reworded(), mergedPlain, plainSaved)).crop

        assertTrue(!closerStands(readOf(mergedPlain), subject, wild, clearanceOf(size), null), "precondition: the crop does not stand")
        assertNotEquals(wild, settled, "control: with no override the crop is decided")
        assertEquals(closerCrop(readOf(mergedPlain), subject, plain, clearanceOf(size), null) ?: plain, settled)
    }

    @Test
    fun `the person's own layer is in the way of the crop, kept at the saved crop and decided around where nothing is saved`() {
        val judged = savedOf(content)
        val off = freshOf(content)
        val plain = heroOf(off).crop
        val decided = heroOf(judged).crop
        val room = clearanceOf(size)
        val reach = grown(off, decided, 0.0)
        val own = Layer.Shape(
            id = "own-layer",
            name = "Own layer",
            slot = null,
            x = reach.x + 1,
            y = reach.y + 1,
            width = 6.0,
            height = 6.0,
            shape = ShapeKind.RECT,
            fill = Fill.Solid("#102030")
        )
        val at = off.layers.indexOfFirst { it is Layer.Image && it.slot == "hero" }
        val saved = off.copy(layers = off.layers.take(at + 1) + own + off.layers.drop(at + 1))
        val merged = mergeRebuild(freshOf(reworded()), saved)
        val ownOutline = Rectangle2D.Double(own.x, own.y, own.width, own.height)

        assertTrue(ownOutline.intersects(grown(off, decided, 0.0)), "precondition: the layer meets the box the closer would draw")
        assertTrue(!ownOutline.intersects(grown(off, plain, room)), "precondition: the layer is clear of the saved crop")
        assertTrue(readOf(merged).obstacles.any { it.intersects(grown(merged, decided, room)) }, "control: the crop decided without the layer meets it in the merged layers")

        val kept = closerSettled(template, size, reworded(), merged, saved)
        val measure = measureHero(
            heroWindow = checkNotNull(heroWindowOf(kept, layoutClassOf(template, size), "300x600", layoutArtboardOf(template, size))),
            picture = paddedScenes(strideon)[0],
            crop = heroOf(kept).crop,
            alone = true,
            sampled = true,
            lines = true
        )
        assertEquals(plain, heroOf(kept).crop)
        assertEquals(0.0, measure.covered)

        val anew = closerSettled(template, size, reworded(), merged, null)

        assertTrue(readOf(anew).obstacles.none { it.intersects(grown(anew, heroOf(anew).crop, room)) }, "decided anew, the crop keeps clear of the layer")
    }

    @Test
    fun `a saved zoomed crop is not kept in a window that now has words over it, which the closer never draws closer`() {
        val judged = savedOf(content)
        val zoomed = heroOf(judged).crop
        val hero = heroOf(judged)
        val words = judged.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }.copy(
            id = "moved-words",
            slot = null,
            x = hero.x,
            y = hero.y,
            width = 40.0,
            height = 20.0,
            overrides = setOf("x", "y")
        )
        val at = judged.layers.indexOfFirst { it is Layer.Image && it.slot == "hero" }
        val saved = judged.copy(layers = judged.layers.take(at + 1) + words + judged.layers.drop(at + 1))
        val merged = mergeRebuild(freshOf(reworded()), saved)
        val window = readOf(merged)
        val plain = heroOf(merged).crop

        assertNotEquals(plain, zoomed, "precondition: the closer drew the saved crop")
        assertTrue(closerStands(window, subject, zoomed, clearanceOf(size), null), "precondition: the crop stands clear of the words in the corner")
        assertEquals("words", closerDecide(window, subject, plain, clearanceOf(size), null).stop, "precondition: the closer stops at words in this window")
        assertTrue(!closerCarries(window, subject, plain, zoomed, clearanceOf(size), null))

        val settled = closerSettled(template, size, reworded(), merged, saved)

        assertEquals(plain, heroOf(settled).crop, "the template's crop is drawn")
        assertEquals(null, settled.origin?.closerZoom)
    }

    @Test
    fun `a saved crop that the closer did not draw and the template does not have is not kept, as one that the closer drew is`() {
        val off = freshOf(content)
        val plain = heroOf(off).crop
        val own = Crop(plain.focusX, plain.focusY, plain.zoom + 0.05)
        val stale = withCrop(off, own)
        val merged = mergeRebuild(freshOf(reworded()), stale)

        assertNull(stale.origin?.closerZoom, "precondition: the saved creative tells no closer crop")
        assertTrue(closerStands(readOf(merged), subject, own, clearanceOf(size), null), "precondition: the saved crop stands on the merged layers")

        val settled = heroOf(closerSettled(template, size, reworded(), merged, stale)).crop

        assertNotEquals(own, settled, "the crop is decided anew, as the template says")
        assertEquals(heroOf(closerSettled(template, size, reworded(), merged, null)).crop, settled)
    }
}
