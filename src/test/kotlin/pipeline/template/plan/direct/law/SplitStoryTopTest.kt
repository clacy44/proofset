package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.safeAreaOf
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.plateEdgeFloor
import io.github.clacy44.creative.pipeline.template.plan.compiler.isWindowAtFoot
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import io.github.clacy44.creative.pipeline.template.plan.fit.LIMIT_SUFFIX
import io.github.clacy44.creative.pipeline.template.plan.fit.LawStoryLine
import io.github.clacy44.creative.pipeline.template.plan.fit.STORY_SPLIT_TOP_STEM
import io.github.clacy44.creative.pipeline.template.plan.fit.cutoutPictures
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The story of a product's cut-out over its backdrop stands its photograph at the top of the frame, with the backdrop drawn to its own lower
 * edge and the product's foot at the window's lower edge, so that the product stands on what the backdrop shows at its foot, as it does at every
 * other size; the foot band keeps the ground. The headline may be set at three quarters of its size there, and every story whose headline is set smaller says so in its sentence, with the size it
 * took. The story of a single photograph is not this rule's.
 */
@Tag("slow")
class SplitStoryTopTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val formats = builtInFormats()
    private val story = formats.first { it.safeArea != null }

    private class Story(val file: String, val notes: List<String>, val layers: List<Layer>, val plan: LayoutPlan, val line: LawStoryLine?, val lost: Set<String>, val lostAtLimit: Set<String>)

    private fun familyOf(file: String): PlanType = when (file) {
        "ref-4-curve" -> PlanType.ORBIT
        "ref-2-navy" -> PlanType.FULLBLEED
        else -> PlanType.DIAGONAL
    }

    private fun storiesOf(cutOut: Boolean, short: Boolean = false): List<Story> = referenceDirections.map { reference ->
        val answer = reference.answer
        val expanded = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference.file))).plan
        val corrected = mendPlan(expanded).plan
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "law-" + reference.file), reference.file).value
        val wording = { it: CreativeContent -> if (short) it.copy(headline = "Fresh", eyebrow = null, subheadline = null) else it }
        val content = if (cutOut) wording(splitExamples.first().content("en")) else brand.content(product, "en")
        val copy = exampleLocales.associateWith { if (cutOut) wording(splitExamples.first().content(it)) else brand.content(product, it) }
        val pictures = if (cutOut) cutoutPictures(content) else listOf()
        val meter = lawWordsMeter(formats, copy, brand.tokens, exampleFonts, pictures)
        val fit = fitLawWords(AcceptedPlan(corrected, first), meter)
        val built = assertIs<BuildResult.Built>(buildDocument(fit.accepted.template, story, content, brand.tokens, exampleFonts), reference.file)

        // The lines the story leaves out at the campaign's copy, and at the longest copy, in every language, that the story as the tall layout gives it keeps.
        val given = meter.read(first, AspectClass.TALL).filter { it.story }
        val readings = meter.read(fit.accepted.template, AspectClass.TALL).filter { it.story }

        // Only what the story as the tall layout gives it keeps counts as lost.
        fun lostOf(limit: Boolean): Set<String> = readings.filter { it.key.endsWith(LIMIT_SUFFIX) == limit }.flatMap { reading ->
            val was = given.firstOrNull { it.key == reading.key }?.leftOut.orEmpty()

            (reading.leftOut - was).map { reading.key + " " + it }
        }.toSet()

        val lost = lostOf(limit = false)
        val lostAtLimit = lostOf(limit = true)

        Story(reference.file, fit.mends.map { it.sentence }, built.document.layers, fit.accepted.plan, fit.story, lost, lostAtLimit)
    }

    private val splitStories: List<Story> by lazy { storiesOf(cutOut = true) }

    /** The same references with the shortest copy, a one-word headline and no eyebrow or subheadline, which keeps its size in a window of five rows or more. */
    private val shortStories: List<Story> by lazy { storiesOf(cutOut = true, short = true) }

    /** The story of each reference's cut-out drawn with its photograph at the top, five rows deep, the backdrop anchored at its foot: what the law lays where the top costs the words no line. */
    private val forced: List<Story> by lazy {
        val formats = builtInFormats()

        referenceDirections.filter { it.file != "ref-2-navy" }.map { reference ->
            val answer = reference.answer
            val expanded = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference.file))).plan
            val corrected = mendPlan(expanded).plan
            val picture = checkNotNull(corrected.layouts.tall.picture)
            val atFoot = isWindowAtFoot(corrected.layouts.tall)
            val laid = corrected.copy(storyRows = 5, storyAtTop = atFoot, storyCrop = StoryCrop(picture.focus, picture.zoom, 0.5, 1.0))
            val template = assertIs<PlanResult.Ok<Template>>(compilePlan(laid, "forced-" + reference.file), reference.file).value
            val content = splitExamples.first().content("en")
            val built = assertIs<BuildResult.Built>(buildDocument(template, story, content, brand.tokens, exampleFonts), reference.file)

            Story(reference.file, emptyList(), built.document.layers, laid, null, emptySet(), emptySet())
        }
    }

    @Test
    fun `a split picture's story at the top has its product's foot at the window's lower edge, wholly below the head band`() {
        val head = safeAreaOf(story).top
        val air = plateEdgeFloor(minOf(story.width, story.height).toDouble())

        // A product stands wholly below the band's line. It keeps the air where its box with the air is at or over the size floor, and stands on the line where it is not (the red reference's). Where the rows
        // from the line are under the size floor too (the curve reference's), the product is drawn at the share it has, in part under the band, and the others' rules are not asked of it.
        val tops = forced.associate { laid -> laid.file to layerBox(laid.layers.filterIsInstance<Layer.Image>().first { it.slot == "product" }).y }
        val standing = tops.filterValues { it >= head - 0.5 }
        val aired = standing.filterValues { it >= head + air - 0.5 }
        val online = standing.filterValues { it < head + air - 0.5 }

        assertTrue(aired.isNotEmpty(), "positive control: some product keeps the air under the band: $tops")
        assertTrue(online.isNotEmpty(), "positive control: some product stands on the band's line, its box with the air being under the size floor: $tops")

        for (laid in forced.filter { it.file in standing }) {
            val backdrop = assertNotNull(laid.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "backdrop" }, laid.file)
            val cutOut = assertNotNull(laid.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" }, laid.file)
            val window = layerBox(backdrop)
            val foot = cutOut.y + cutOut.height

            assertEquals(0.0, window.y, 0.5, laid.file + " the window starts at the top of the frame")
            assertEquals(1.0, backdrop.crop.focusY, 1e-9, laid.file + " the backdrop is drawn to its own lower edge")
            assertTrue(cutOut.y >= head - 0.5, laid.file + " the product stands wholly below the head band: " + cutOut.y)
            assertTrue(window.y + window.height - foot <= 0.1 * window.height, laid.file + " the product's foot is at the window's lower edge: foot " + foot + ", window foot " + (window.y + window.height))
        }
    }

    @Test
    fun `a story whose headline is set smaller says so with the size it took, and one whose headline keeps its size does not`() {
        val told = (splitStories + shortStories).mapNotNull { laid -> laid.line?.footNote?.let { laid to it } }.filter { it.second.startsWith("The story") }
        val clause = Regex("; the headline is set at (\\d+) percent of its size\\.$")

        assertTrue(told.any { clause.containsMatchIn(it.second) }, "positive control: some story's headline is set smaller: " + told.map { it.first.file + " " + it.second })
        assertTrue(told.any { !clause.containsMatchIn(it.second) }, "positive control: some story's headline keeps its size: " + told.map { it.first.file + " " + it.second })

        for ((laid, note) in told) {
            val line = checkNotNull(laid.line)
            val match = clause.find(note)

            assertEquals(line.headlineShare < 0.995, match != null, laid.file + " the sentence says what the headline took: " + note)

            if (match != null)
                assertEquals(Math.round(line.headlineShare * 100).toInt(), match.groupValues[1].toInt(), laid.file + " the percent is the headline's share: " + note)

            if (note.startsWith(STORY_SPLIT_TOP_STEM) && match != null)
                assertTrue(line.headlineShare >= 0.5 - 0.01, laid.file + " the top costs the headline no more than the foot's own bound: " + note)
        }
    }

    @Test
    fun `a story stands at the top where the campaign's copy leaves out no line that the story as the tall layout gives it keeps, though the longest copy may`() {
        val everyStory = splitStories + shortStories
        val stood = everyStory.filter { laid -> laid.notes.any { it.startsWith(STORY_SPLIT_TOP_STEM) } }

        assertTrue(stood.isNotEmpty(), "positive control: some story stands at the top: " + everyStory.map { it.file + " " + it.notes.filter { n -> n.startsWith("The story") } })
        assertEquals(emptyList(), stood.filter { it.lost.isNotEmpty() }.map { it.file + " " + it.lost }, "a story at the top leaves out no line at the campaign's copy")
        assertTrue(stood.any { it.lostAtLimit.isNotEmpty() }, "positive control: a story at the top leaves out a line at the longest copy alone: " + stood.map { it.file + " " + it.lostAtLimit })
    }

    @Test
    fun `a single photograph's story is not laid by this rule`() {
        val single = storiesOf(cutOut = false)

        Files.createDirectories(Path.of("build/law-sheets"))
        Files.writeString(
            Path.of("build/law-sheets/split-story-report.txt"),
            (splitStories.map { "cutout" to it } + shortStories.map { "cutout, short copy" to it } + single.map { "photograph" to it }).joinToString("\n") { (kind, laid) ->
                "${laid.file} $kind: share ${laid.line?.headlineShare}, rows ${laid.plan.storyRows}, at foot ${laid.plan.storyAtFoot}, at top ${laid.plan.storyAtTop}, crop ${laid.plan.storyCrop}; story notes ${laid.notes.filter { it.startsWith("The story") }}"
            }
        )

        assertFalse(single.any { laid -> laid.notes.any { it.startsWith(STORY_SPLIT_TOP_STEM) } }, single.map { it.file + " " + it.notes }.toString())
        assertTrue(single.all { laid -> laid.layers.none { it is Layer.Image && it.slot == "backdrop" } }, "a single photograph has no backdrop layer")
    }
}
