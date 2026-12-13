package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.bandProblem
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.fit.enlargeToSizeFloor
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_IDEA_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_NAME_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val PACK_SHOT_FILE = "examples/migasol/assets/hot-cake-mix/reference.png"
private val WINDOW_SHAPE = AspectClass.SQUARE
private const val WORKED_ARCH = "src/main/resources/layouts/worked/arch.json"
private const val LIVE_ARCH = "src/test/resources/layout-live-batch/live-batch-arch-product-too-small-in-tall-and-portrait.json"
private const val LIVE_ORBIT = "src/test/resources/layout-live-batch/live-batch-orbit-product-too-small-in-tall-portrait-and-square.json"

/**
 * The recorded answers the corrections are tried on: each was written by the model and refused for the fault its name
 * gives, and is kept as it was recorded. They are kept in src/test/resources/layout-mend and not among the answers of
 * layout-answers: a plan that is faulty on purpose is the input of a test, not a design on file that the rules must
 * leave alone.
 */
private val recorded = listOf(
    "mend-idea-too-long",
    "mend-crossing-behind-panel",
    "mend-crossing-trim-one-cell",
    "mend-crossing-trim-two-cells",
    "mend-crossing-move-band",
    "mend-crossing-panel-holds-words",
    "mend-cover-over-half",
    "mend-cover-by-fade-that-holds-words"
)

/** The plan a recorded answer holds, read as the studio reads an answer. */
private fun answerPlan(name: String): LayoutPlan {
    val text = Json
        .parseToJsonElement(planText("src/test/resources/layout-mend/$name.json"))
        .jsonObject
        .getValue("answer")
        .jsonPrimitive.content
    return assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(text), name).value
}

/** The number of cells [first] and [second] have in common. */
private fun cellsShared(first: Area, second: Area): Int =
    maxOf(0, minOf(first.x + first.w, second.x + second.w) - maxOf(first.x, second.x)) * maxOf(0, minOf(first.y + first.h, second.y + second.h) - maxOf(first.y, second.y))

private fun Area.holds(other: Area) = x <= other.x && y <= other.y && x + w >= other.x + other.w && y + h >= other.y + other.h

/** What a panel is, apart from where it lies and which layer it is in: a correction never changes this. */
private fun Panel.kind() = Triple(shape, color, opacity)

/**
 * The studio's corrections of the near misses of the written rules (PlanMend.kt), each tried on the answer the model
 * gave when it made that fault.
 */
class PlanMendTest {
    private val pictures = listOf(
        LabeledFacts("product 1", "hero/hot-cake-mix", measurePicture(ImageIO.read(Path.of(PACK_SHOT_FILE).toFile())))
    )
    private val copy = proofCampaignOf(migasol).copy.getValue("en")
    private val formats = builtInFormats()

    private fun problemsOf(plan: LayoutPlan, shape: AspectClass) = checkPlan(plan).filter { it.startsWith(shape.word + " ") }

    // A plan that passes, and what a correction never does.

    @Test
    fun `a plan that passes comes back as it is, with no corrections`() {
        for (file in goodPlanFiles + "src/main/resources/layouts/worked/arch.json" + "src/main/resources/layouts/worked/diagonal.json") {
            val plan = readPlan(file)
            val (mended, mends) = mendPlan(plan)
            assertSame(plan, mended, file)
            assertEquals(emptyList(), mends, file)
        }

        val plan = answerPlan("mend-accepted")
        assertEquals(emptyList(), checkPlan(plan))
        assertSame(plan, mendPlan(plan).plan)
        assertEquals(emptyList(), mendPlan(plan).mends)
    }

    @Test
    fun `every stored plan that passes comes back as it is, with no corrections`() {
        val files = listOf("src/main/resources/layouts", "src/test/resources/layout-plans").flatMap { root ->
            Files.walk(Path.of(root)).use { walk -> walk
                .filter { it.toString().endsWith(".json") }
                .map { it.toString().replace('\\', '/') }
                .sorted()
                .toList() }
        }
        assertTrue(files.size >= 20, "the stored plans were found: ${files.size}")
        var judged = 0

        for (file in files) {
            val plan = (decodePlan(planText(file)) as? PlanResult.Ok<LayoutPlan>)?.value ?: continue

            if (checkPlan(plan).isNotEmpty())
                continue

            judged++
            val (mended, mends) = mendPlan(plan)
            assertSame(plan, mended, file)
            assertEquals(emptyList(), mends, file)
        }

        assertTrue(judged >= 20, "the plans that pass were judged: $judged")
    }

    @Test
    fun `a panel that is trimmed or moved keeps off every word area and moves at most two cells`() {
        val tall = answerPlan("mend-crossing-trim-one-cell")
        // The oval of the recording is a device, which the words may lie over and the proof measures; a plain panel of the
        // same cells is still refused for crossing the words, and it is what these corrections are for.
        fun withOval(area: Area) = tall.withShape(AspectClass.TALL) { layout -> layout.copy(panels = layout.panels.mapIndexed { i, panel -> if (i == 1) panel.copy(shape = PanelShape.RECT, opacity = 100, area = area) else panel }) }
        val plans = buildList {
            recorded.mapTo(this) { it to answerPlan(it) }
            add("oval 5 rows" to withOval(Area(4, 0, 8, 5)))
            add("oval 6 rows" to withOval(Area(4, 0, 8, 6)))
        }
        var changed = 0

        for ((name, plan) in plans) {
            val mended = mendPlan(plan).plan

            for (shape in planShapes) {
                val before = checkNotNull(plan.layouts[shape])
                val after = checkNotNull(mended.layouts[shape])
                val words = listOfNotNull(after.text.area, after.legal.area, after.button.area)
                val remaining = after.panels.toMutableList()

                for (panel in before.panels) {
                    val twin = remaining.first { it.kind() == panel.kind() }
                    remaining.remove(twin)

                    if (twin.area == panel.area)
                        continue

                    changed++
                    val (a, b) = panel.area to twin.area

                    val moved = if (a.w == b.w && a.h == b.h) abs(b.x - a.x) + abs(b.y - a.y)
                    else abs(b.x - a.x) + abs((b.x + b.w) - (a.x + a.w)) + abs(b.y - a.y) + abs((b.y + b.h) - (a.y + a.h))

                    assertTrue(moved <= 2, "$name ${shape.word}: panel moved $moved cells")

                    for (word in words)
                        assertTrue(cellsShared(b, word) == 0, "$name ${shape.word}: panel at $b is on the words at $word")
                }
            }
        }

        assertTrue(changed > 0, "some panel was trimmed or moved")
    }

    @Test
    fun `a correction adds nothing and removes nothing, so the panels the windows and the words keep their kinds and their number`() {
        for (name in recorded) {
            val plan = answerPlan(name)
            val mended = mendPlan(plan).plan
            assertEquals(plan.type, mended.type, name)
            assertEquals(plan.typeSet, mended.typeSet, name)
            assertEquals(plan.headlineAccent, mended.headlineAccent, name)

            for (shape in planShapes) {
                val before = checkNotNull(plan.layouts[shape])
                val after = checkNotNull(mended.layouts[shape])
                assertEquals(
                    before.panels.map { it.kind() }.sortedBy { it.toString() },
                    after.panels.map { it.kind() }.sortedBy { it.toString() },
                    "$name ${shape.word} panels"
                )
                assertEquals(before.picture, after.picture, "$name ${shape.word} picture")
                assertEquals(before.text, after.text, "$name ${shape.word} text")
                assertEquals(before.legal, after.legal, "$name ${shape.word} legal")
                assertEquals(before.badge, after.badge, "$name ${shape.word} badge")
                assertEquals(before.logo, after.logo, "$name ${shape.word} logo")
            }
        }
    }

    @Test
    fun `a plan that has been corrected needs no further correction`() {
        for (name in recorded) {
            val once = mendPlan(answerPlan(name)).plan
            val (twice, mends) = mendPlan(once)
            assertSame(once, twice, name)
            assertEquals(emptyList(), mends, name)
        }
    }

    @Test
    fun `every correction says in one sentence which shape it was made in and what was changed`() {
        for (name in recorded)
            for (mend in mendPlan(answerPlan(name)).mends) {
                assertTrue(
                    mend.sentence.isNotBlank() && "\n" !in mend.sentence && mend.sentence.endsWith("."),
                    "$name: ${mend.sentence}"
                )

                if (mend.kind != MendKind.NAME)
                    assertTrue(
                        mend.sentence.startsWith(checkNotNull(mend.shape).word + ": "),
                        "$name: ${mend.sentence}"
                    )
            }
    }

    // The name and the idea.

    @Test
    fun `an idea of 121 characters, as the model wrote one, is cut at the end of a word and the plan passes`() {
        val plan = answerPlan("mend-idea-too-long")
        assertEquals(listOf("idea: has 121 characters; use at most 120, on one line"), checkPlan(plan))
        val (mended, mends) = mendPlan(plan)
        assertTrue(mended.idea.length <= MAX_IDEA_LENGTH, mended.idea)
        assertTrue(
            plan.idea.startsWith(mended.idea) && plan.idea[mended.idea.length] == ' ',
            "the idea is cut where a word ends: ${mended.idea}"
        )
        assertEquals(emptyList(), checkPlan(mended))
        assertEquals(plan.copy(idea = mended.idea), mended, "nothing but the idea changed")
        assertEquals(listOf(MendKind.NAME), mends.map { it.kind })
        assertNull(mends.single().shape)
    }

    @Test
    fun `a name of more than 32 characters is cut at the end of a word, and one of a single long word at 32`() {
        val long = basePlan.copy(name = "Orchard Nights Golden Hour Apple Cider")
        assertEquals(1, checkPlan(long).size)
        val (mended, mends) = mendPlan(long)
        assertEquals("Orchard Nights Golden Hour Apple", mended.name)
        assertEquals(emptyList(), checkPlan(mended))
        assertEquals(listOf(MendKind.NAME), mends.map { it.kind })
        val word = basePlan.copy(name = "A".repeat(40))
        assertEquals("A".repeat(MAX_NAME_LENGTH), mendPlan(word).plan.name)
        assertEquals(
            "Fresh",
            cutAtWord("Fresh & Tasty Things To Eat Every Day Now", 12),
            "the signs that join words are not left at the end"
        )
        assertEquals("Short", cutAtWord("Short", MAX_NAME_LENGTH))
    }

    @Test
    fun `a name and an idea that are within the limits are left alone, whatever else is wrong with the plan`() {
        val plan = answerPlan("mend-crossing-trim-one-cell")
        assertEquals(plan.name, mendPlan(plan).plan.name)
        assertEquals(plan.idea, mendPlan(plan).plan.idea)
    }

    // The button.

    @Test
    fun `a button drawn in the color it sits on is drawn in the other color`() {
        val layout = basePlan.layouts.square.copy(background = Role.PRIMARY, panels = emptyList(), picture = null)
        val sits = layout.copy(button = layout.button.copy(color = FillRole.PRIMARY))
        val plan = basePlan.withShape(AspectClass.SQUARE) { sits }
        assertEquals(
            listOf("square button: its color, primary, is the color it sits on; use the other color"),
            problemsOf(plan, AspectClass.SQUARE).filter { "button" in it }
        )
        val (mended, mends) = mendPlan(plan)
        assertEquals(FillRole.ACCENT, mended.layouts.square.button.color)
        assertEquals(emptyList(), problemsOf(mended, AspectClass.SQUARE).filter { "button" in it })
        assertEquals(listOf(MendKind.BUTTON_COLOR to AspectClass.SQUARE), mends.map { it.kind to it.shape })
        assertEquals(
            plan.layouts.square.copy(button = sits.button.copy(color = FillRole.ACCENT)),
            mended.layouts.square,
            "only the button's color changed"
        )
        // The same on an accent ground gives primary.
        val onAccent = layout.copy(background = Role.ACCENT, button = layout.button.copy(color = FillRole.ACCENT))
        assertEquals(
            FillRole.PRIMARY,
            mendPlan(basePlan.withShape(AspectClass.SQUARE) { onAccent }).plan.layouts.square.button.color
        )
    }

    @Test
    fun `a button that does not sit on its own color is left as it is`() {
        val layout = basePlan.layouts.square.copy(background = Role.SURFACE, panels = emptyList(), picture = null)
        val plan = basePlan.withShape(AspectClass.SQUARE) { layout }
        assertSame(plan, mendPlan(plan).plan)
    }

    /**
     * [this] with panel [index] of [shape] made a plain opaque rectangle: a device that crosses the words is measured
     * on the built document, and a plain panel across them is still refused and corrected here.
     */
    private fun LayoutPlan.withPlainPanel(shape: AspectClass, index: Int): LayoutPlan =
        withShape(shape) { layout ->
            layout.copy(panels = layout.panels.mapIndexed { i, panel -> if (i == index) panel.copy(shape = PanelShape.RECT, opacity = 100) else panel })
        }

    // The crossings.

    @Test
    fun `a panel that crosses the text area, with a plain panel holding the whole area under it, is listed just before that panel so that it passes behind it`() {
        val plan = answerPlan("mend-crossing-behind-panel")
        assertEquals(
            listOf("tall text area: panel 3 crosses it; the panel must cover all of the area or none of it: widen it to hold the whole area, or slide it along its edge until it clears the area; leave it out only as a last resort"),
            checkPlan(plan).map { it.substringBefore(';') + "; the panel must cover all of the area or none of it: widen it to hold the whole area, or slide it along its edge until it clears the area; leave it out only as a last resort" }
        )
        val before = plan.layouts.tall.panels
        val (mended, mends) = mendPlan(plan)
        val after = mended.layouts.tall.panels
        assertEquals(
            listOf(before[0], before[2], before[1], before[3], before[4]),
            after,
            "panel 3 now comes before panel 2, in panel 2's layer"
        )
        assertEquals(before[1].overPicture, after[1].overPicture)
        assertEquals(emptyList(), checkPlan(mended))
        assertEquals(listOf(MendKind.DECOR_CROSSES_WORDS to AspectClass.TALL), mends.map { it.kind to it.shape })

        for (shape in planShapes - AspectClass.TALL)
            assertEquals(plan.layouts[shape], mended.layouts[shape], shape.word)
    }

    @Test
    fun `a plain panel that crosses a word area by one cell is trimmed on the side that touches the words, and the oval of the recording is left to the proof`() {
        val recorded = answerPlan("mend-crossing-trim-one-cell")
        assertEquals(emptyList(), checkPlan(recorded).filter { "crosses it" in it }, "an oval is a device: it is measured, not refused")
        assertTrue(mendPlan(recorded).mends.none { it.kind == MendKind.DECOR_CROSSES_WORDS })
        val plan = recorded.withPlainPanel(AspectClass.TALL, 1)
        val (mended, mends) = mendPlan(plan)
        assertEquals(Area(4, 0, 8, 5), plan.layouts.tall.panels[1].area)
        assertEquals(
            Area(4, 0, 8, 4),
            mended.layouts.tall.panels[1].area,
            "the bottom edge of the panel is a row higher, so it ends where the text area begins"
        )
        assertEquals(
            plan.layouts.tall.panels.map { it.copy(area = Area(0, 0, 0, 0)) },
            mended.layouts.tall.panels.map { it.copy(area = Area(0, 0, 0, 0)) }
        )
        assertEquals(emptyList(), checkPlan(mended))
        assertEquals(listOf(MendKind.DECOR_CROSSES_WORDS), mends.map { it.kind })
        assertTrue("1 cell" in mends.single().sentence, mends.single().sentence)
    }

    @Test
    fun `a plain panel that crosses by two cells is trimmed by two`() {
        val plan = answerPlan("mend-crossing-trim-two-cells").withPlainPanel(AspectClass.TALL, 2)
        val (mended, mends) = mendPlan(plan)
        assertEquals(Area(8, 3, 4, 3), plan.layouts.tall.panels[2].area)
        assertEquals(
            Area(10, 3, 2, 3),
            mended.layouts.tall.panels[2].area,
            "the left edge of the panel moves in by two cells, to where the text area ends"
        )
        assertEquals(emptyList(), checkPlan(mended))
        assertTrue("2 cells" in mends.single().sentence, mends.single().sentence)
    }

    @Test
    fun `a band across the legal line is a device that is not refused for crossing and not moved, and the proof measures the ground under the words`() {
        val plan = answerPlan("mend-crossing-move-band")
        val band = plan.layouts.portrait.panels[3]
        assertEquals(PanelShape.BAND_UP, band.shape)
        assertEquals(Area(6, 6, 6, 3), band.area)
        assertEquals(emptyList(), checkPlan(plan).filter { "crosses it" in it })
        val (mended, mends) = mendPlan(plan)
        assertEquals(band.area, mended.layouts.portrait.panels[3].area, "no crossing, so nothing is moved")
        assertTrue(mends.none { it.kind == MendKind.DECOR_CROSSES_WORDS }, mends.toString())
        assertEquals(null, bandProblem(AspectClass.PORTRAIT, 4, band))
    }

    @Test
    fun `a plain panel that crosses a word area by three cells or more is left to the model`() {
        val plan = answerPlan("mend-crossing-trim-one-cell").withPlainPanel(AspectClass.TALL, 1)
        val deep = plan.withShape(AspectClass.TALL) { layout -> layout.copy(panels = layout.panels.mapIndexed { i, panel -> if (i == 1) panel.copy(area = Area(4, 0, 8, 7)) else panel }) }
        assertTrue(checkPlan(deep).any { it.startsWith("tall text area: panel 2 crosses it") }, "three rows of the oval lie in the text area")
        val (mended, mends) = mendPlan(deep)
        assertSame(deep, mended)
        assertEquals(emptyList(), mends)
        val twice = plan.withShape(AspectClass.TALL) { layout -> layout.copy(panels = layout.panels.mapIndexed { i, panel -> if (i == 1) panel.copy(area = Area(4, 0, 8, 6)) else panel }) }
        assertEquals(listOf(MendKind.DECOR_CROSSES_WORDS), mendPlan(twice).mends.map { it.kind }, "two cells is still corrected")
    }

    @Test
    fun `a panel that holds words is never moved, whatever it crosses`() {
        val plan = answerPlan("mend-crossing-panel-holds-words")
        val square = plan.layouts.square
        assertEquals(PanelShape.RECT, square.panels[2].shape)
        assertTrue(square.panels[2].area.holds(square.text.area) && square.panels[2].area.shares(square.legal.area) && !square.panels[2].area.holds(square.legal.area))
        val (mended, mends) = mendPlan(plan)
        assertEquals(square, mended.layouts.square, "the block the words sit on crosses the legal line, and is left where the model put it")
        assertTrue(mends.none { it.shape == AspectClass.SQUARE }, mends.toString())
        assertTrue(problemsOf(mended, AspectClass.SQUARE).any { "crosses it" in it })
    }

    // The cover of the picture.

    @Test
    fun `panels over the picture that cover more than half of it and keep off the words are put behind it, one at a time, until the fault is gone`() {
        val plan = answerPlan("mend-cover-over-half")
        assertEquals(
            listOf("portrait picture: opaque panels over it cover 56 percent of it; keep that to 50 or less"),
            problemsOf(plan, AspectClass.PORTRAIT)
        )
        val (mended, mends) = mendPlan(plan)
        val before = plan.layouts.portrait
        val after = mended.layouts.portrait
        val flipped = before.panels.indices.filter { before.panels[it].overPicture != after.panels[it].overPicture }
        assertEquals(1, flipped.size, "the cover is cleared by one panel")
        assertTrue(before.panels[flipped.single()].overPicture && !after.panels[flipped.single()].overPicture)
        assertEquals(
            before.panels.map { it.copy(overPicture = false) },
            after.panels.map { it.copy(overPicture = false) },
            "nothing but the layer of that panel changed"
        )
        val words = listOf(before.text.area, before.legal.area)
        assertTrue(
            words.none { it.shares(before.panels[flipped.single()].area) },
            "the panel shares no cell with the words"
        )
        assertEquals(emptyList(), problemsOf(mended, AspectClass.PORTRAIT))
        assertEquals(listOf(MendKind.DECOR_OVER_PICTURE to AspectClass.PORTRAIT), mends.map { it.kind to it.shape })
    }

    @Test
    fun `a cover that only a panel the words sit on can clear is left to the model, and no panel is moved`() {
        val plan = answerPlan("mend-cover-by-fade-that-holds-words")
        assertTrue(checkPlan(plan).any { "cover 63 percent" in it })
        val (mended, mends) = mendPlan(plan)
        assertEquals(plan.layouts.portrait, mended.layouts.portrait)
        assertTrue(mends.none { it.shape == AspectClass.PORTRAIT }, mends.toString())
    }

    // The pictures.

    private fun fitted(plan: LayoutPlan): AcceptedPlan = fitPlan(
        AcceptedPlan(plan, compiled(plan)),
        formats,
        copy,
        migasol.tokens,
        exampleFonts,
        pictures
    ).accepted

    private fun findings(of: AcceptedPlan) = pictureFindings(
        of.template,
        formats,
        copy,
        migasol.tokens,
        exampleFonts,
        pictures
    )

    private fun mendPictures(of: AcceptedPlan) = mendPictures(of, formats, copy, migasol.tokens, exampleFonts, pictures)

    @Test
    fun `a panel over the picture that covers the product on a pack shot is put behind the picture, and the plan then has no fault in its pictures`() {
        val accepted = fitted(answerPlan("mend-picture-cover-on-pack-shot"))
        val found = findings(accepted)
        assertEquals(
            setOf(AspectClass.TALL, AspectClass.PORTRAIT),
            found.filter { it.kind == Kind.COVER }.map { it.shape }.toSet()
        )
        assertTrue(
            found.all { it.kind == Kind.COVER || it.kind == Kind.SLIVER },
            "the cover is the fault, and the sliver it leaves behind: ${found.map { it.kind }}"
        )
        val made = assertNotNull(mendPictures(accepted))
        assertEquals(emptyList(), findings(made.accepted).map { it.sentence })
        assertEquals(emptyList(), checkPlan(made.accepted.plan))
        assertEquals(setOf(AspectClass.TALL, AspectClass.PORTRAIT), made.mends.map { checkNotNull(it.shape) }.toSet())
        // The ladder (a panel is faded before the strip it leaves is mended) goes before these mends.
        assertTrue(made.mends.all { it.kind == MendKind.PANEL_FADED || it.kind == MendKind.DECOR_OVER_PICTURE }, made.mends.toString())

        for (shape in planShapes) {
            val before = checkNotNull(accepted.plan.layouts[shape])
            val after = checkNotNull(made.accepted.plan.layouts[shape])
            assertEquals(
                before.panels.map { it.copy(overPicture = false, opacity = 0) },
                after.panels.map { it.copy(overPicture = false, opacity = 0) },
                "${shape.word}: only layers changed"
            )
            assertEquals(
                before.copy(panels = emptyList(), picture = null),
                after.copy(panels = emptyList(), picture = null),
                shape.word
            )
        }

        val words = planShapes.associateWith { shape -> accepted.plan.layouts[shape]!!.let { listOf(it.text.area, it.legal.area) + listOfNotNull(it.button.area) } }

        for (shape in planShapes) {
            val before = accepted.plan.layouts[shape]!!.panels
            val after = made.accepted.plan.layouts[shape]!!.panels

            for (i in before.indices) if (before[i].overPicture != after[i].overPicture) assertTrue(
                words.getValue(shape).none { it.shares(before[i].area) },
                "${shape.word} panel ${i + 1}"
            )
        }
    }

    @Test
    fun `a plan with no fault in its pictures, or whose window has no room to grow, comes back as null`() {
        assertEquals(emptyList(), findings(fitted(readPlan(LIVE_ORBIT))))
        assertNull(mendPictures(fitted(readPlan(LIVE_ORBIT))))
        assertNull(mendPictures(fitted(readPlan(LIVE_ARCH))), "the tall window sits between the words and the badge")
    }

    private val worked: LayoutPlan by lazy { readPlan(WORKED_ARCH) }

    private fun withWindow(area: Area): LayoutPlan = worked.withShape(WINDOW_SHAPE) { it.copy(picture = checkNotNull(it.picture).copy(area = area)) }

    private fun assertGrew(plan: LayoutPlan, kind: MendKind, faults: Set<Kind>) {
        val accepted = fitted(plan)
        assertEquals(emptyList(), checkPlan(plan))
        assertEquals(
            faults,
            findings(accepted).map { it.kind }.toSet(),
            "the window is refused for exactly these faults"
        )
        val made = assertNotNull(mendPictures(accepted))
        val before = checkNotNull(accepted.plan.layouts[WINDOW_SHAPE]?.picture).area
        val layout = checkNotNull(made.accepted.plan.layouts[WINDOW_SHAPE])
        val after = checkNotNull(layout.picture).area
        assertTrue(after.holds(before) && after != before, "the window grew: $before to $after")

        for (room in listOfNotNull(layout.text.area, layout.legal.area, layout.button.area, layout.badge?.area))
            assertEquals(cellsShared(before, room), cellsShared(after, room), "the window took no cell of the words or the badge")

        assertEquals(emptyList(), findings(made.accepted).map { it.sentence })
        assertEquals(emptyList(), checkPlan(made.accepted.plan))
        assertEquals(listOf(kind to WINDOW_SHAPE), made.mends.map { it.kind to it.shape })
        assertTrue(
            "${before.w} by ${before.h} cells to ${after.w} by ${after.h}" in made.mends.single().sentence,
            made.mends.single().sentence
        )

        for (other in planShapes - WINDOW_SHAPE)
            assertEquals(accepted.plan.layouts[other], made.accepted.plan.layouts[other], "${other.word} is as it was")
    }

    @Test
    fun `a window that cuts the product grows on the side the fault names, to the first size that shows it whole`() {
        assertGrew(
            withWindow(Area(7, 2, 2, 8)),
            MendKind.WINDOW_CUT,
            setOf(Kind.CUT)
        )
    }

    @Test
    fun `a window that leaves the product too near its edge grows on the side that edge is on`() {
        assertGrew(
            withWindow(Area(7, 2, 3, 9)),
            MendKind.WINDOW_MARGIN,
            setOf(Kind.MARGIN)
        )
    }

    @Test
    fun `a window under the size floor grows as enlargeToSizeFloor grows it, and the call that stays gives the same window`() {
        // Two cells in: the half-page, the tall shape alone since the story is laid out as a square (StoryFrame.kt),
        // draws the product above the floor with one.
        val roomy = worked.withShape(AspectClass.TALL) { layout -> layout.copy(picture = checkNotNull(layout.picture).let { it.copy(area = Area(it.area.x + 2, it.area.y + 2, it.area.w - 4, it.area.h - 4)) }) }
        val accepted = fitted(roomy)
        assertEquals(setOf(Kind.SIZE), findings(accepted).map { it.kind }.toSet())
        val made = assertNotNull(mendPictures(accepted))
        val old = assertNotNull(enlargeToSizeFloor(accepted, formats, copy, migasol.tokens, exampleFonts, pictures))
        assertEquals(old.growth.single().after, made.accepted.plan.layouts.tall.picture!!.area)
        assertEquals(listOf(MendKind.WINDOW_SIZE to AspectClass.TALL), made.mends.map { it.kind to it.shape })
        assertEquals(emptyList(), findings(made.accepted))
    }

    @Test
    fun `a window that is cut and under the floor in different shapes is mended shape by shape, and the call that stays leaves it alone`() {
        val mixed = withWindow(Area(7, 2, 2, 8)).withShape(AspectClass.TALL) { layout ->
            layout.copy(picture = checkNotNull(layout.picture).let { it.copy(area = Area(it.area.x + 2, it.area.y + 2, it.area.w - 4, it.area.h - 4)) })
        }
        val accepted = fitted(mixed)
        assertEquals(
            setOf(Kind.SIZE to AspectClass.TALL, Kind.CUT to AspectClass.SQUARE),
            findings(accepted).map { it.kind to it.shape }.toSet()
        )
        assertNull(
            enlargeToSizeFloor(accepted, formats, copy, migasol.tokens, exampleFonts, pictures),
            "the size floor is not the only fault"
        )
        val made = assertNotNull(mendPictures(accepted))
        assertEquals(
            setOf(MendKind.WINDOW_SIZE to AspectClass.TALL, MendKind.WINDOW_CUT to AspectClass.SQUARE),
            made.mends.map { it.kind to it.shape }.toSet()
        )
        assertEquals(emptyList(), findings(made.accepted))
    }

    @Test
    fun `a button too near the color under it is drawn in the other color, in the shapes where the picture rules find it`() {
        val brand = galleryBrands.first { it.id == "strideon" }
        val content = brand.content(brand.productIds.first(), "en")
        val plan = answerPlan("mend-picture-button-near-ground")
        val accepted = AcceptedPlan(plan, compiled(plan))
        val before = pictureFindings(accepted.template, formats, content, brand.tokens, exampleFonts, emptyList())
        assertEquals(
            planShapes.toSet(),
            before.filter { it.kind == Kind.BUTTON }.map { it.shape }.toSet(),
            "the button is refused in every shape"
        )
        val made = assertNotNull(mendPictures(accepted, formats, content, brand.tokens, exampleFonts, emptyList()))
        val after = pictureFindings(made.accepted.template, formats, content, brand.tokens, exampleFonts, emptyList())
        assertEquals(emptyList(), after.filter { it.kind == Kind.BUTTON }.map { it.sentence })
        assertTrue(made.mends.isNotEmpty() && made.mends.all { it.kind == MendKind.BUTTON_COLOR })

        for (mend in made.mends) {
            val shape = checkNotNull(mend.shape)
            val was = checkNotNull(plan.layouts[shape]).button.color
            assertNotEquals(was, checkNotNull(made.accepted.plan.layouts[shape]).button.color, shape.word)
            assertEquals(
                checkNotNull(plan.layouts[shape]).copy(
                    button = checkNotNull(plan.layouts[shape]).button.copy(
                        color = checkNotNull(made.accepted.plan.layouts[shape]).button.color
                    )
                ),
                made.accepted.plan.layouts[shape].let { l -> l!!.copy(picture = plan.layouts[shape]!!.picture) },
                "${shape.word}: only the button's color changed"
            )
        }
    }
}
