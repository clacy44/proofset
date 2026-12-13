package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.writeFlat
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** Where the sheets are written (the tests run from the repository root). */
private val sheetFolder: Path = Path.of("build/story-sheets")

/** How much of its own size each story is drawn at on a sheet. */
private const val SHEET_SCALE = 0.6

/** The space around each story on a sheet, in pixels. */
private const val SHEET_PAD = 24

/**
 * The story of each of the four reference directions' expanded plans on MigaSol, of a saved direction with the photograph at the foot
 * (GrillFlashFixture.kt), and of the navy one with its photograph left
 * in its own tone and a scrim under its words, with the photograph and the product located in it: as it was (the same
 * template with no story, laid out in the square's virtual frame in the middle of the story) beside as it is derived
 * (PlanStory.kt) of the plan after the fit of the words (LawWords.kt, which chooses the photograph's share the story follows), to
 * build/story-sheets/story-<reference>.png for a person to look at. A thin guide marks each edge of the
 * safe rows (y = 480 and y = 1440). Only that both build and that the sheet is written is asserted.
 */
@Tag("slow")
class StorySheetTest {
    private val story: Format = builtInFormats().first { it.id == "story" }
    private val guides = listOf(3 * story.height / 12, 9 * story.height / 12)
    private val facts = measurePicture(ImageIO.read(Path.of(migasol.products.first().picture).toFile()))
    private val context = migasol.context("en")
    private val shownWidth = (story.width * SHEET_SCALE).toInt()
    private val shownHeight = (story.height * SHEET_SCALE).toInt()
    private val copy = exampleLocales.associateWith { migasol.content(migasol.products.first(), it).copy(heroSubject = facts.heroSubject()) }
    private val pictures = listOf(LabeledFacts("product 1", "hero/" + migasol.products.first().id, facts))
    private val meter = lawWordsMeter(builtInFormats(), copy, migasol.tokens, exampleFonts, pictures)

    private fun contentFor(template: Template, base: CreativeContent = migasol.content(migasol.products.first(), "en")): CreativeContent {
        val subject = assertNotNull(facts.subject, "the photograph has a subject")
        val content = base
            .copy(heroSubject = HeroSubject(facts.width, facts.height, subject.x, subject.y, subject.w, subject.h))

        return if (template.layouts.getValue(AspectClass.TALL).badge == null) content.copy(badge = emptyList()) else content
    }

    private fun builtAt(template: Template, base: CreativeContent = migasol.content(migasol.products.first(), "en")): CreativeDocument =
        assertIs<BuildResult.Built>(buildDocument(template, story, contentFor(template, base), migasol.tokens, exampleFonts)).document

    private fun drawn(document: CreativeDocument): BufferedImage {
        val rendered = renderDocument(document, context, 1.0).image
        val image = BufferedImage(rendered.width, rendered.height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.drawImage(rendered, 0, 0, null)
        g.color = Color(0xFF, 0x00, 0xA0)

        for (y in guides)
            g.drawLine(0, y, image.width, y)

        g.dispose()

        return image
    }

    /**
     * One sheet: the story of [plan] as it was and as derived after the fit of the words with [campaign]'s copy, and a line on the
     * rows of the story's photograph in the notes file.
     */
    private fun writeSheet(file: String, plan: LayoutPlan, campaign: CreativeContent, sized: WordsMeter, notes: MutableList<String>) {
        val written = compiled(plan, "story-sheet")
        val mended = mendPlan(plan).plan
        val fit = fitLawWords(AcceptedPlan(mended, compiled(mended, "story-sheet")), sized)
        val template = fit.accepted.template
        assertNotNull(template.story, file)
        val before = builtAt(written.copy(story = null), campaign)
        val after = builtAt(template, campaign)
        val rows = fit.story
        val rowsText = if (rows == null) "no story rows decided" else "story rows ${rows.given} to ${rows.chosen}"
        val derived = builtAt(compiled(mended.copy(storyRows = null), "story-sheet"), campaign)
        notes += "$file: $rowsText; refused ${rows?.refused.orEmpty()}; headline share ${rows?.headlineShare}; words of the story as derived: ${wordsRows(derived)}; as kept: ${wordsRows(after)}"
        val tiles = listOf(
            "as it was: the square's virtual frame" to before,
            "as derived, after the fit of the words (${fit.mends.size} changes, $rowsText): the story layout" to after
        )
        val width = 2 * (SHEET_PAD + shownWidth) + SHEET_PAD
        val height = shownHeight + 4 * SHEET_PAD
        val sheet = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = sheet.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Color.WHITE
        g.fillRect(0, 0, width, height)
        g.font = Font(Font.SANS_SERIF, Font.PLAIN, 15)

        for ((index, tile) in tiles.withIndex()) {
            val x = SHEET_PAD + index * (shownWidth + SHEET_PAD)
            val document = tile.second
            val dropped = document.origin?.dropped?.joinToString { it.slot }.orEmpty()

            g.color = Color.BLACK
            g.drawString("${file}: ${tile.first}", x, SHEET_PAD)
            g.drawImage(drawn(document), x, 2 * SHEET_PAD, shownWidth, shownHeight, null)
            g.drawString("left out: ${dropped.ifEmpty { "nothing" }}", x, 3 * SHEET_PAD + shownHeight)
        }

        g.dispose()
        writeFlat(sheetFolder.resolve("story-${file}.png"), sheet)
        assertEquals(story.width, before.artboard.width, file)
        assertEquals(story.height, after.artboard.height, file)
        assertTrue(Files.size(sheetFolder.resolve("story-${file}.png")) > 5_000, file)
    }

    /** The top and the bottom of the words of [document] (headline, subheadline, eyebrow, button, legal), as pixel rows, for the notes. */
    private fun wordsRows(document: CreativeDocument): String {
        val words = document.layers.filter { it.visible && it.slot in setOf("eyebrow", "headline", "subheadline", "cta", "button", "legal") }
        val headline = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" }

        return "y ${words.minOfOrNull { it.y }?.toInt()}..${words.maxOfOrNull { (it.y + it.height).toInt() }}, headline ${headline?.fontSize?.toInt()} px"
    }

    @Test
    fun `each reference's story is drawn as it was beside as it is derived to build story-sheets`() {
        Files.createDirectories(sheetFolder)

        val navy = referenceDirections.first { it.file == "ref-2-navy" }
        val answer = grillFlash
        val atTheFoot = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL)).plan
        val plans = referenceDirections.map { it.file to expandedPlanOf(it) } + ("ref-2-navy-scrim" to scrimPlanOf(navy)) +
            ("grill-flash" to atTheFoot)
        val notes = mutableListOf<String>()

        for ((file, plan) in plans)
            writeSheet(file, plan, migasol.content(migasol.products.first(), "en"), meter, notes)

        Files.writeString(sheetFolder.resolve("story-rows.txt"), notes.joinToString("\n"))
    }

    /** The copy of the live run: a one-line headline, a one-line subheadline and a short legal line. */
    private val oneLine: CreativeContent = migasol.content(migasol.products.first(), "en").copy(
        eyebrow = "SMALL BATCH, BIG HEAT",
        headline = "Turn it up",
        subheadline = "Fermented chilies and nothing else to hide behind.",
        cta = "Grab a bottle",
        legal = "Please enjoy responsibly.",
        badge = emptyList()
    )

    @Test
    fun `a story with a one-line headline is drawn with the photograph at the top and at the bottom`() {
        Files.createDirectories(sheetFolder)

        val answer = grillFlash
        val atTheFoot = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL)).plan
        val atTheTop = expandedPlanOf(referenceDirections.first { it.file == "ref-3-flash" })
        val notes = mutableListOf<String>()

        val sized = lawWordsMeter(builtInFormats(), mapOf("en" to oneLine.copy(heroSubject = facts.heroSubject())), migasol.tokens, exampleFonts, pictures)

        writeSheet("one-line-top", atTheTop, oneLine, sized, notes)
        writeSheet("one-line-bottom", atTheFoot, oneLine, sized, notes)
        Files.writeString(sheetFolder.resolve("story-rows-one-line.txt"), notes.joinToString("\n"))
    }
}
