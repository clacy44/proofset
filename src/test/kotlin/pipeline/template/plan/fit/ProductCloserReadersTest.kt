package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildCounts
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeterWith
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_ZOOM
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_ZOOM
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The readers of the crop and the builder agree, and the closer changes no judgment: for every window of the recorded Strideon and Calm designs the crop the fit reads for the template's own pair is the crop the document
 * has ([HeroWindow.drawnCrop]); the fit's verdict for every pair of the grid is the same with the plan's crop as with the drawn one ([HeroWindow.plannedCrop]); a pack shot's windows are drawn as planned; and the words'
 * meter builds with no closer.
 */
@Tag("slow")
class ProductCloserReadersTest {
    private val brand = exampleBrands.first()
    private val formats = builtInFormats().filter { it.safeArea == null }
    private val content = brand.content(brand.products.first(), "en")

    private fun worded(name: String, pictures: List<LabeledFacts>): AcceptedPlan = wordedAnswer(name, pictures, "closer-$name", formats, content, brand.tokens)

    private fun windowsOf(template: Template, pictures: List<LabeledFacts>): List<HeroWindow> =
        AspectClass.entries.flatMap { shape -> heroWindowsOf(template, shape, formats, content, brand.tokens, exampleFonts, pictures) }

    /** The crop the template's own picture has in [window]'s class. */
    private fun ownPairOf(template: Template, window: HeroWindow): Crop? =
        template.layouts[window.shape]?.hero?.let { Crop(it.focusX, it.focusY, it.zoom) }

    @Test
    fun `T4 the reader's drawn crop for the template's own pair is the crop of the built document at every window of Strideon and Calm`() {
        var closerActed = 0
        var windows = 0

        for ((name, pictures) in listOf("strideon-1" to strideon, "gstrideon-2" to strideon, "strideon-1" to calm)) {
            val template = worded(name, pictures).template

            for (window in windowsOf(template, pictures)) {
                val pair = ownPairOf(template, window) ?: continue
                windows++
                assertEquals(window.crop, window.drawnCrop(pair), "$name ${window.where}: the reader and the builder draw the same crop")

                if (window.drawnCrop(pair) != window.plannedCrop(pair))
                    closerActed++
            }
        }

        println("closer readers: windows=$windows closerActed=$closerActed")
        assertTrue(windows > 0)
        assertTrue(closerActed > 0, "control: the closer acts in some window, whose crop differs from the plan's")
    }

    @Test
    fun `T6 the fit's verdict is the same with the plan's crop and with the drawn one, over every pair of the grid`() {
        var drew = 0
        var cutPairs = 0
        var shownPairs = 0

        for ((name, pictures) in listOf("strideon-1" to strideon, "strideon-3" to strideon, "gstrideon-2" to flatStrideon)) {
            val template = worded(name, pictures).template
            val windows = windowsOf(template, pictures)
            val planned = windows.map { window ->
                HeroWindow(
                    shape = window.shape,
                    where = window.where,
                    window = window.window,
                    artboard = window.artboard,
                    mask = window.mask,
                    maskWord = window.maskWord,
                    crop = window.crop,
                    over = window.over,
                    lines = window.lines,
                    product = window.product,
                    picture = window.picture,
                    drawnCrop = window.plannedCrop,
                    reach = window.reach,
                    plannedCrop = window.plannedCrop
                )
            }
            val padded = paddedScenes(pictures)

            for ((index, window) in windows.withIndex()) {
                for (zoom in MIN_ZOOM..MAX_ZOOM step FIT_ZOOM_STEP) {
                    for (focus in PictureFocus.entries) {
                        val withDrawn = sceneProductShown(listOf(window), pictures, padded, focus, zoom)
                        val withPlanned = sceneProductShown(listOf(planned[index]), pictures, padded, focus, zoom)

                        assertEquals(withPlanned, withDrawn, "$name ${window.where} $focus $zoom: the same verdict")

                        if (withDrawn)
                            shownPairs++
                        else
                            cutPairs++

                        if (window.drawnAt(focus, zoom) != window.plannedAt(focus, zoom))
                            drew++
                    }
                }
            }
        }

        println("closer readers: shown=$shownPairs cut=$cutPairs closerActed=$drew")
        assertTrue(cutPairs > 0 && shownPairs > 0, "control: the grid has pairs that cut and pairs that show")
        assertTrue(drew > 0, "control: the grid has pairs where the closer acted")
    }

    @Test
    fun `T7 a pack shot's windows are drawn as the plan has them`() {
        val template = worded("veil-oai-1", veilLab).template
        val packOnly = veilLab.drop(1)
        var windows = 0

        for (window in windowsOf(template, packOnly)) {
            val pair = ownPairOf(template, window) ?: continue
            windows++
            assertEquals(window.plannedCrop(pair), window.drawnCrop(pair), "${window.where}: a pack shot is never drawn closer")
        }

        assertTrue(windows > 0)
    }

    @Test
    fun `T8 the words meter builds with no closer`() {
        val template = worded("strideon-1", strideon).template
        val counts = BuildCounts()
        val meter = campaignMeterWith(formats, mapOf("en" to content), brand.tokens, exampleFonts, strideon, true, BuildOptions(counts = counts))

        AspectClass.entries.forEach { meter.read(template, it) }
        assertTrue(counts.builds > 0, "control: the meter built documents")
        assertEquals(0, counts.closerChecks, "no closer ran in the meter's builds")

        val on = BuildCounts()
        buildOnce(template, on)
        assertTrue(on.closerChecks > 0, "control: the same builds with the closer on run it")
    }

    @Test
    fun `T9 the words meter's main build, where the content's hero is the first measured photograph, draws no closer either`() {
        val template = worded("strideon-1", strideon).template
        val located = content.copy(hero = strideon[0].asset)
        val counts = BuildCounts()
        val meter = campaignMeterWith(formats, mapOf("en" to located), brand.tokens, exampleFonts, strideon, true, BuildOptions(counts = counts))

        AspectClass.entries.forEach { meter.read(template, it) }
        assertTrue(counts.builds > 0, "control: the meter built documents")
        assertEquals(0, counts.closerChecks, "no closer ran in the builds of a content drawn with its located product")

        val on = BuildCounts()

        for (format in formats)
            buildDocumentWith(template, format, located.copy(heroSubject = strideon[0].facts.heroSubject()), brand.tokens, exampleFonts, BuildOptions(counts = on))

        assertTrue(on.closerChecks > 0, "control: the same content built directly, with the closer on, runs it")
    }

    private fun buildOnce(template: Template, counts: BuildCounts) {
        for (format in formats)
            buildDocumentWith(template, format, content.copy(heroSubject = strideon[0].facts.heroSubject()), brand.tokens, exampleFonts, BuildOptions(counts = counts))
    }
}
