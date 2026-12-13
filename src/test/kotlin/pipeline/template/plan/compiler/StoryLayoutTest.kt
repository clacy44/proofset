package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.heroWindowAspect
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.heroCropAt
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.holdsInSolidHalf
import io.github.clacy44.creative.pipeline.template.plan.direct.ReferenceDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Axis
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Placement
import io.github.clacy44.creative.pipeline.template.plan.direct.law.mirrored
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.builtFor
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The family each reference builds on: the family of the system plan that reproduces it (as LawSheetTest has it). */
internal fun familyOf(reference: ReferenceDirection): PlanType = when (reference.file) {
    "ref-4-curve" -> PlanType.ORBIT
    "ref-2-navy" -> PlanType.FULLBLEED
    else -> PlanType.DIAGONAL
}

/** The plan the laws expand from [reference], which carries the direction it came from. */
internal fun expandedPlanOf(reference: ReferenceDirection): LayoutPlan {
    val answer = reference.answer

    return expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference))).plan
}

/**
 * The plan the laws expand from [reference] with its tall layout's photograph left in its own tone and a scrim under the
 * words, as a full photograph of the laws has when the scrim covers little enough of it (the laws tint the four references'
 * photographs instead): a fade of the ground, solid at the foot, over the whole artboard.
 */
internal fun scrimPlanOf(reference: ReferenceDirection): LayoutPlan {
    val plan = expandedPlanOf(reference)
    val tall = plan.layouts.tall
    val scrim = Panel(PanelShape.FADE_FROM_BOTTOM, Area(0, 0, 12, 12), tall.background, 100, true)
    val picture = checkNotNull(tall.picture)

    return plan.copy(layouts = plan.layouts.copy(tall = tall.copy(panels = listOf(scrim), picture = picture.copy(tone = PictureTone.NONE))))
}

/**
 * The story of a plan expanded from an art direction (PlanStory.kt): the fixed remap of its tall layout into the real
 * 1080 by 1920 frame, whose safe rows are 3 to 8 of 12, and what the engine builds and the proofs measure at that size
 * (LayoutSetup.kt).
 */
class StoryLayoutTest {
    private val story: Format = builtInFormats().first { it.id == "story" }
    private val locales = listOf("en", "es-MX")
    private val topOfSafeRows = 3 * story.height / 12.0
    private val bottomOfSafeRows = 9 * story.height / 12.0
    private val tolerance = 1.0

    private val directed: List<Pair<String, LayoutPlan>> = referenceDirections.map { it.file to expandedPlanOf(it) }

    /** A tall layout with the photograph on top for [rows] rows, the words under it in the column, and nothing else. */
    private fun tallWith(rows: Int, ownButton: Boolean = false): ShapeLayout {
        val tall = directed.first().second.layouts.tall
        val button = if (ownButton) Area(1, 10, 10, 1) else null

        return tall.copy(
            panels = emptyList(),
            picture = tall.picture?.copy(area = Area(0, 0, 12, rows)),
            text = tall.text.copy(area = Area(1, rows, 10, if (ownButton) 10 - rows else 11 - rows)),
            button = tall.button.copy(area = button, straddle = false),
            legal = LegalBlock(Area(1, 11, 10, 1))
        )
    }

    @Test
    fun `the story's photograph takes one row fewer than the tall layout's, at most four, and the words the rows down to the legal line`() {
        val expected = mapOf(3 to 2, 4 to 3, 5 to 4, 6 to 4, 7 to 4)

        for ((tallRows, rows) in expected) {
            val derived = assertNotNull(storyShapeOf(tallWith(tallRows)), "tall P = $tallRows")

            assertEquals(Area(0, 0, 12, rows), derived.picture?.area, "tall P = $tallRows: picture")
            assertEquals(Area(1, rows, 10, 8 - rows), derived.text.area, "tall P = $tallRows: text")
            assertEquals(Area(1, 8, 10, 1), derived.legal.area, "tall P = $tallRows: legal")
            assertNull(derived.button.area, "tall P = $tallRows: the button stays at the end of the words")
        }
    }

    @Test
    fun `a button of its own takes row 7, the photograph at most four rows and the words the rows above it, and the legal line stays on row 8`() {
        for (tallRows in 5..7) {
            val derived = assertNotNull(storyShapeOf(tallWith(tallRows, ownButton = true)), "tall P = $tallRows")
            val rows = minOf(tallRows - 1, 4)

            assertEquals(Area(0, 0, 12, rows), derived.picture?.area, "tall P = $tallRows: picture")
            assertEquals(Area(1, rows, 10, 7 - rows), derived.text.area, "tall P = $tallRows: text")
            assertEquals(Area(1, 7, 10, 1), derived.button.area, "tall P = $tallRows: button")
            assertEquals(Area(1, 8, 10, 1), derived.legal.area, "tall P = $tallRows: legal")
        }
    }

    @Test
    fun `words above a button of their own are bottom-aligned at the story, and a stack that carries its button is centered in its rows`() {
        for (tallRows in 5..7) {
            val own = assertNotNull(storyShapeOf(tallWith(tallRows, ownButton = true)), "tall P = $tallRows")
            val carried = assertNotNull(storyShapeOf(tallWith(tallRows)), "tall P = $tallRows")

            assertEquals(TextValign.BOTTOM, own.text.valign, "tall P = $tallRows: own button")
            assertEquals(TextValign.MIDDLE, carried.text.valign, "tall P = $tallRows: the button rides in the words")
        }
    }

    @Test
    fun `a button on the seam moves with the seam, and the words start under it`() {
        val tall = tallWith(7).let {
            it.copy(
                text = it.text.copy(area = Area(1, 8, 10, 3)),
                button = it.button.copy(area = Area(4, 6, 4, 2), straddle = true)
            )
        }
        val derived = assertNotNull(storyShapeOf(tall))

        assertEquals(Area(0, 0, 12, 4), derived.picture?.area)
        assertEquals(Area(4, 3, 4, 2), derived.button.area)
        assertEquals(Area(1, 5, 10, 3), derived.text.area)
    }

    private fun panel(shape: PanelShape, area: Area) = Panel(shape, area, Role.PRIMARY, 100, true)

    @Test
    fun `a panel under the words in the tall layout follows the words with the insets it had, and any other panel follows the rows`() {
        val scrim = panel(PanelShape.FADE_FROM_BOTTOM, Area(0, 0, 12, 12))
        val sun = panel(PanelShape.CIRCLE, Area(2, 1, 3, 3))
        val dots = panel(PanelShape.DOTS, Area(1, 6, 10, 3))
        val derived = assertNotNull(storyShapeOf(tallWith(6).copy(panels = listOf(scrim, sun, dots))))

        assertEquals(Area(0, -2, 12, 11), derived.panels[0].area)
        assertEquals(PanelShape.FADE_FROM_BOTTOM, derived.panels[0].shape)
        assertTrue(derived.panels[0].holdsInSolidHalf(derived.text.area), "the words stay in the solid half of the scrim")
        assertEquals(Area(2, 1, 3, 2), derived.panels[1].area)
        assertEquals(Area(1, 4, 10, 3), derived.panels[2].area)
    }

    @Test
    fun `a panel is left out when its place would cover the button that it did not cover in the tall layout`() {
        val own = tallWith(6, ownButton = true)
        val tall = own.copy(text = own.text.copy(area = Area(1, 6, 10, 3)))
        val between = panel(PanelShape.RECT, Area(1, 9, 4, 1))
        val derived = assertNotNull(storyShapeOf(tall.copy(panels = listOf(between))))

        assertEquals(Area(1, 7, 10, 1), derived.button.area)
        assertEquals(emptyList(), derived.panels)
    }

    @Test
    fun `the scrim of a full photograph that is not tinted is kept at the story and the words keep their place on it`() {
        val plan = scrimPlanOf(referenceDirections.first { it.file == "ref-2-navy" })
        val scrim = plan.layouts.tall.panels.single()
        val derived = assertNotNull(storyShapeOf(plan.layouts.tall))
        val template = compiled(plan)

        assertEquals(scrim.shape, derived.panels.single().shape)
        assertTrue(derived.panels.single().holdsInSolidHalf(derived.text.area))
        assertTrue(assertNotNull(template.story).shapes.isNotEmpty())
    }

    @Test
    fun `the rows the plan names are the photograph's rows, up to six, the words keep the rows down to the legal line or the button, and the rows it derives are what no rows give`() {
        val derivedRows = mapOf(3 to 2, 4 to 3, 5 to 4, 6 to 4)

        for ((tallRows, rows) in derivedRows) {
            assertEquals(storyShapeOf(tallWith(tallRows)), storyShapeOf(tallWith(tallRows), rows), "tall P = ${tallRows}: the derived count named")
            assertEquals(rows, derivedStoryRows(tallWith(tallRows)), "tall P = ${tallRows}")
        }

        for (rows in 1..6) {
            val carried = assertNotNull(storyShapeOf(tallWith(5), rows), "rows ${rows}")
            val own = assertNotNull(storyShapeOf(tallWith(5, ownButton = true), rows), "rows ${rows} with a button of its own")

            assertEquals(Area(0, 0, 12, rows), carried.picture?.area, "rows ${rows}: picture")
            assertEquals(Area(1, rows, 10, 8 - rows), carried.text.area, "rows ${rows}: words down to the legal line")
            assertEquals(Area(0, 0, 12, rows), own.picture?.area, "rows ${rows}: picture with a button of its own")
            assertEquals(Area(1, rows, 10, 7 - rows), own.text.area, "rows ${rows}: words down to the button")
            assertEquals(Area(1, 7, 10, 1), own.button.area, "rows ${rows}: the button stays on row 7")
            assertEquals(TextValign.BOTTOM, own.text.valign, "rows ${rows}: the stack ends where the rows say")
            assertEquals(Area(1, 8, 10, 1), own.legal.area, "rows ${rows}: legal")
        }

        assertEquals(Area(0, 0, 12, 6), storyShapeOf(tallWith(5), 9)?.picture?.area, "more than six is six")
    }

    @Test
    fun `the rows of a photograph at the foot count from the foot`() {
        val tall = tallWith(6)
        val atTheFoot = tall.mirrored(Placement(Axis.UPRIGHT, flipRows = true))
        val derived = assertNotNull(storyShapeOf(atTheFoot))
        val taller = assertNotNull(storyShapeOf(atTheFoot, 6))

        assertEquals(Area(0, 8, 12, 4), derived.picture?.area)
        assertEquals(4, derivedStoryRows(atTheFoot))
        assertEquals(Area(0, 6, 12, 6), taller.picture?.area, "six rows from the foot")
        // The words of a story at the foot run to row 9 before the turn, so that they start at row 2, the first row that reaches the safe area.
        assertEquals(Area(1, 2, 10, 3), taller.text.area, "the words keep the head of the safe rows")
        assertEquals(Area(1, 5, 10, 1), taller.legal.area, "the legal line is under the words, above the photograph")
    }

    /** The rows of twelve that the photograph window of the built story takes. */
    private fun windowRows(document: CreativeDocument): Int {
        val window = document.layers.filterIsInstance<Layer.Image>().first { it.visible && (it.slot == "hero" || it.slot == "backdrop") }

        return Math.round(window.height / (story.height / 12.0)).toInt()
    }

    @Test
    fun `a plan names its story rows and the compiled story has them, and a plan that does not name them has the story it had`() {
        for ((file, plan) in directed) {
            val tall = plan.layouts.tall
            val rows = checkNotNull(derivedStoryRows(tall)) + 1

            assertNull(plan.storyRows, file)
            assertEquals(rows - 1, windowRows(builtStory(file, compiled(plan), 0, "en")), "${file}: derived")
            assertEquals(compiled(plan), compiled(plan.copy(storyRows = rows - 1)), "${file}: the derived count named builds the same template")
            assertEquals(rows, windowRows(builtStory(file, compiled(plan.copy(storyRows = rows)), 0, "en")), "${file}: named")
        }
    }

    @Test
    fun `a tall layout whose photograph is at the side has no story, and one at the foot has the story turned over`() {
        val tall = tallWith(6)
        val picture = checkNotNull(tall.picture)
        val atTheSide = tall.copy(picture = picture.copy(area = Area(6, 0, 6, 12)))
        assertNull(storyShapeOf(atTheSide))

        // This assertion said null for a photograph at the foot, whose story then fell back to the square's virtual frame
        val atTheFoot = assertNotNull(storyShapeOf(tall.mirrored(Placement(Axis.UPRIGHT, flipRows = true))))

        assertEquals(Area(0, 8, 12, 4), atTheFoot.picture?.area)
        assertEquals(Area(1, 2, 10, 5), atTheFoot.text.area, "the words start at the head of the safe rows (row 2, the first that reaches the safe area)")
        assertEquals(Area(1, 7, 10, 1), atTheFoot.legal.area, "the legal line is under the words and above the photograph")
    }

    @Test
    fun `the story of a direction with the photograph at the bottom is drawn turned over, not as two columns, with its product above the covered band at the foot`() {
        val answer = grillFlash
        val plan = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL)).plan
        val template = compiled(plan)
        val layout = assertNotNull(template.story, "the story is a layout of its own, as it is when the photograph is on top")
        val document = builtStory("grill-flash", template, 0, "en")
        val safe = checkNotNull(story.safeArea)

        val window = document.layers.filterIsInstance<Layer.Image>().first { it.visible && (it.slot == "hero" || it.slot == "backdrop") }
        val headline = document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }
        val legal = document.layers.filterIsInstance<Layer.Text>().first { it.slot == "legal" }
        val cta = document.layers.filterIsInstance<Layer.Cta>().first()

        assertEquals(story.height.toDouble(), window.y + window.height, tolerance, "the photograph runs to the foot of the frame")
        assertTrue(window.y >= legal.y + legal.height - tolerance, "the photograph starts under the legal line, which is under the words")
        assertTrue(headline.y >= safe.top - tolerance, "the words start in the safe rows, under the covered top band")
        assertTrue(cta.y + cta.height <= legal.y + tolerance, "the button is above the legal line")
        assertEquals(story.width.toDouble(), window.width, tolerance, "the photograph is as wide as the frame, not a narrow column")
        assertNotNull(layout.hero)
    }

    @Test
    fun `the template of a directed plan has a story and a plain plan's has none`() {
        for ((file, plan) in directed) {
            val template = compiled(plan)

            assertNotNull(template.story, file)
            assertTrue(template.virtualFrame, "$file: the flag that says it is a plan's template stays")
        }

        val plain = basePlan
        assertNull(plain.direction)
        assertNull(compiled(plain).story)
    }

    @Test
    fun `a plan with no direction is laid out at the story's virtual frame as before`() {
        val template = compiled(basePlan)

        assertEquals(AspectClass.SQUARE, layoutClassOf(template, story))
        assertEquals(checkNotNull(story.safeArea).top, layoutArtboardOf(template, story).y)
    }

    private fun contentOf(brandIndex: Int, locale: String) = proofCampaignOf(exampleBrands[brandIndex]).copy.getValue(locale)

    private fun contentFor(template: Template, brandIndex: Int, locale: String): CreativeContent {
        val content = contentOf(brandIndex, locale)

        return if (template.layouts.getValue(AspectClass.TALL).badge == null) content.copy(badge = emptyList()) else content
    }

    /** What the story builds for the copy of a brand at [locale], at the story's size: the document, or why it is not. */
    private fun builtStory(file: String, template: Template, brandIndex: Int, locale: String): CreativeDocument =
        assertIs<BuildResult.Built>(
            buildDocument(template, story, contentFor(template, brandIndex, locale), exampleBrands[brandIndex].tokens, exampleFonts),
            "$file ${exampleBrands[brandIndex].id} $locale"
        ).document

    @Test
    fun `the story is built at 1080 by 1920 and the English copy of both brands is drawn whole, item for item as the tall layout has them`() {
        val faults = mutableListOf<String>()
        var checked = 0

        for ((file, plan) in directed) {
            val template = compiled(plan)

            for ((index, brand) in exampleBrands.withIndex()) {
                val where = "$file ${brand.id} en"
                val document = builtStory(file, template, index, "en")
                checked++

                if (document.artboard.width != story.width || document.artboard.height != story.height)
                    faults += "$where: built at ${document.artboard.width}x${document.artboard.height}"

                // A seam's rider that the builder moved or left out is a decoration noted in the same list (rider-N); the words are what this test is about.
                val dropped = document.origin?.dropped?.map { it.slot }.orEmpty().filter { !it.startsWith("rider-") }.toSet()

                if (dropped != leftOutOfEnglish["$file ${brand.id}"].orEmpty())
                    faults += "$where: left out $dropped"

                document.origin?.squeezed?.forEach { faults += "$where: squeezed ${it.slot}" }
                faults += inSafeRows(where, document)
            }
        }

        assertEquals(emptyList(), faults)
        assertEquals(directed.size * exampleBrands.size, checked)
    }

    @Test
    fun `the Spanish copy keeps its headline, its button and its legal line, and what else the story leaves out is named`() {
        val faults = mutableListOf<String>()
        val seen = mutableMapOf<String, Set<String>>()

        for ((file, plan) in directed) {
            val template = compiled(plan)

            for ((index, brand) in exampleBrands.withIndex()) {
                val where = "$file ${brand.id} es-MX"
                val document = builtStory(file, template, index, "es-MX")
                val dropped = document.origin?.dropped?.map { it.slot }.orEmpty().filter { !it.startsWith("rider-") }.toSet()

                if (dropped.isNotEmpty())
                    seen["$file ${brand.id}"] = dropped

                faults += inSafeRows(where, document)
            }
        }

        assertEquals(emptyList(), faults)
        assertEquals(leftOutOfSpanish, seen)
    }

    /** The faults of [document]: what must lie in the safe rows does not, or a headline, the button or the legal line is not drawn. */
    private fun inSafeRows(where: String, document: CreativeDocument): List<String> = buildList {
        val safe = checkNotNull(document.artboard.safeArea)

        for (logo in document.layers.filterIsInstance<Layer.Logo>().filter { it.visible })
            if (logo.y < safe.top - tolerance || logo.y + logo.height > story.height - safe.bottom + tolerance)
                add("$where: the logo lies at ${logo.y} to ${logo.y + logo.height}")

        val words = document.layers.filter { it.visible && (it is Layer.Cta || (it is Layer.Text && it.slot in wordSlots)) }

        for (slot in listOf("headline", "cta", "legal"))
            if (words.none { it.slot == slot }) add("$where: no $slot is drawn")

        for (layer in words)
            if (layer.y < topOfSafeRows - tolerance || layer.y + layer.height > bottomOfSafeRows + tolerance)
                add("$where: ${layer.slot} lies at ${layer.y} to ${layer.y + layer.height}, outside rows 3 to 8")
    }

    @Test
    fun `what a proof measures at the story is what is drawn there`() {
        var measured = 0

        for ((file, plan) in directed) {
            val template = compiled(plan)
            val brand = migasol
            val content = contentOf(exampleBrands.indexOf(brand), "en")
            val drawn = assertIs<BuildResult.Built>(buildDocument(template, story, content, brand.tokens, exampleFonts), file).document
            val proofs = assertNotNull(builtFor(template, story, content, brand.tokens, exampleFonts), file)
            val artboard = layoutArtboardOf(template, story)

            assertEquals(drawn, proofs, file)
            assertEquals(AspectClass.TALL, layoutClassOf(template, story), file)
            assertEquals(Box(0.0, 0.0, story.width.toDouble(), story.height.toDouble()), artboard, file)

            val window = assertNotNull(heroWindowOf(drawn, AspectClass.TALL, file, artboard), file)
            assertEquals(window.window.width / window.window.height, checkNotNull(heroWindowAspect(template, story)), 1e-6, file)
            measured++
        }

        assertEquals(directed.size, measured)
    }

    @Test
    fun `the crop the fit asks for at the story is the crop the document draws`() {
        val content = migasol.content(migasol.products.first(), "en").copy(
            hero = "hero/located",
            heroSubject = HeroSubject(1000, 1000, 0.4, 0.25, 0.2, 0.5)
        )
        var compared = 0

        for ((file, plan) in directed) {
            val template = compiled(plan)
            val layout = checkNotNull(template.story)
            val spec = checkNotNull(layout.hero)

            for (pair in listOf(Crop(0.2, 0.2, 1.0), Crop(0.5, 0.5, 1.2), Crop(0.8, 0.8, 1.0))) {
                val aimed = spec.copy(focusX = pair.focusX, focusY = pair.focusY, zoom = pair.zoom)
                val retargeted = template.copy(story = layout.copy(hero = aimed))
                val built = assertIs<BuildResult.Built>(buildDocument(retargeted, story, content, migasol.tokens, exampleFonts), file)
                val hero = built.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }

                assertEquals(hero.crop, heroCropAt(template, story, content, migasol.tokens, exampleFonts, pair), "$file $pair")
                compared++
            }
        }

        assertEquals(directed.size * 3, compared)
    }
}

private val wordSlots = setOf("eyebrow", "headline", "subheadline", "legal")

/**
 * What the story leaves out of the English copy, by reference and brand: the badge of the flash reference on MigaSol, which
 * the tall layout at the same size leaves out as well (its words do not fit the badge).
 */
private val leftOutOfEnglish = mapOf("ref-3-flash migasol" to setOf("badge"))

/**
 * What the story leaves out of the Spanish copy, by reference and brand (the slots whose copy does not fit). The subheadline of
 * the navy reference on MigaSol, which the story used to leave out, stays: the headline grows into the height its column leaves
 * over, so the walk's sizes (which decide what the subheadline costs the headline) are the ones the subheadline fits at.
 */
private val leftOutOfSpanish = mapOf("ref-3-flash migasol" to setOf("badge"))
