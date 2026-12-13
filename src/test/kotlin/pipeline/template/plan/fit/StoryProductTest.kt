package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroMeasures
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Where the numbers of the measure are written (the tests run from the repository root). */
private val measureFolder: Path = Path.of("build/law-fill")

/**
 * Where the product of the four references is drawn at the story, with the photograph and with the cut-out product (the box the
 * picture rules measure, HeroMeasure.drawn), against the covered top and bottom bands of the format's safe area, written to
 * build/law-fill/story-product.txt. Nothing about the place is asserted yet: the story's photograph takes rows 0 to 4 (640 px)
 * and the covered top band is 333.6 px of them, so no product of 397 px or more can lie whole below it, and the photograph's own
 * crop is the seam's (layout/seam).
 */
class StoryProductTest {
    private val story: Format = builtInFormats().first { it.id == "story" }
    private val top = checkNotNull(story.safeArea).top
    private val bottom = story.height - checkNotNull(story.safeArea).bottom
    private val cases = wordsCases().filter { it.brand.id == "migasol" }

    private fun contentOf(case: WordsCase, template: Template): CreativeContent {
        val content = case.copy.getValue("en")

        return if (template.layouts.getValue(AspectClass.TALL).badge == null) content.copy(badge = emptyList()) else content
    }

    private fun builtAt(case: WordsCase, template: Template): CreativeDocument = assertIs<BuildResult.Built>(
        buildDocument(template, story, contentOf(case, template), case.brand.tokens, exampleFonts),
        case.name
    ).document

    @Test
    fun `the product of each reference is measured at the story and the numbers are written`() {
        Files.createDirectories(measureFolder)
        val lines = StringBuilder("covered top band 0 to $top px, covered bottom band from $bottom px\n")
        var measured = 0

        for (case in cases) {
            val template = case.given.template
            val document = builtAt(case, template)
            val artboard = layoutArtboardOf(template, story)
            val window = assertNotNull(heroWindowOf(document, AspectClass.TALL, case.name, artboard), case.name)
            val drawn = heroMeasures(window, case.pictures).first().drawn
            val center = drawn.y + drawn.height / 2

            lines.append("${case.name}: window ${window.window.y} to ${window.window.y + window.window.height}, product y ${drawn.y} to ${drawn.y + drawn.height}, center $center\n")

            measured++
        }

        Files.writeString(measureFolder.resolve("story-product.txt"), lines)
        assertEquals(cases.size, measured)
        assertTrue(cases.isNotEmpty())
    }
}
