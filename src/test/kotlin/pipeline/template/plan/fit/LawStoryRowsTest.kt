package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.compiler.isWindowAcrossTop
import io.github.clacy44.creative.pipeline.template.plan.compiler.isWindowAtFoot
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import kotlin.test.assertNotEquals
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.derivedStoryRows
import io.github.clacy44.creative.pipeline.template.plan.fill.HEADLINE_TOLERANCE
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_STORY_ROWS
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.compiler.focusPointOf
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.LinkField
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import java.util.Locale
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.isWindowFull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The fit of the story's rows, on the four references on MigaSol with the photograph and with the cut-out product: the
 * plan carries the rows only where they are more than the story derives, the count is the largest from six down at which the built
 * story loses no line the derived story keeps and keeps the product whole, and every larger count is told why it was refused.
 */
class LawStoryRowsTest {
    private val cases = wordsCases().filter { it.brand.id == "migasol" }

    private fun storyOf(case: WordsCase, accepted: AcceptedPlan, meter: WordsMeter) =
        meter.read(accepted.template, AspectClass.TALL).filter { it.story && !it.isLimit }

    @Test
    fun `the plan carries the rows only where they are more than the derived story has, and the field is never written otherwise`() {
        for (case in cases) {
            val fit = fitLawWords(case.given, case.meter())
            val line = assertNotNull(fit.story, case.name)

            assertEquals(derivedStoryRows(case.given.plan.layouts.tall), line.given, case.name)
            assertTrue(line.chosen in line.given..MAX_STORY_ROWS, case.name)

            if (line.chosen == line.given) {
                assertNull(fit.accepted.plan.storyRows, case.name)
                assertFalse("storyRows" in encodePlan(fit.accepted.plan), case.name)
            } else {
                assertEquals(line.chosen, fit.accepted.plan.storyRows, case.name)
                assertNotNull(fit.accepted.template.story, case.name)
                assertTrue("\"storyRows\":${line.chosen}" in encodePlan(fit.accepted.plan), case.name)
                assertEquals(1, fit.mends.count { it.shape == null && it.kind == MendKind.FILL }, case.name)
            }
        }
    }

    /**
     * The rows kept lose no line and not the product. The headline keeps its size in a story at the top; at the foot the shorter area costs it a little (0.7 of its size); and in the story of
     * a product's cut-out over its backdrop at the top it keeps three quarters of it ([SPLIT_TOP_HEADLINE_KEEP]), or the size the story it replaces sets it at where that is smaller: the window that
     * stands the product wholly below the band the apps cover at the head takes the room the words had, but never more than the foot already takes. The foot keeps at least half of the size as given, so
     * the bound this test can hold that one story to without building the foot story beside it is half.
     */
    @Test
    fun `the rows kept lose no line and not the product, and every larger count is refused with its reason`() {
        for (case in cases) {
            val meter = case.meter()
            val fit = fitLawWords(case.given, meter)
            val line = assertNotNull(fit.story, case.name)
            // A story laid at the foot is read against the story the plan would have at the top.
            val unset = fit.accepted.plan.copy(storyRows = null, storyAtFoot = false)
            val derived = storyOf(case, AcceptedPlan(unset, assertIs<PlanResult.Ok<Template>>(compilePlan(unset, case.id)).value), meter)
            val kept = storyOf(case, fit.accepted, meter)

            assertTrue(derived.isNotEmpty(), "${case.name}: the story is read")

            for (was in derived) {
                val reading = assertNotNull(kept.firstOrNull { it.key == was.key }, "${case.name} ${was.key}")

                assertEquals(emptySet(), reading.leftOut - was.leftOut, "${case.name} ${was.key}: no line is lost")
            }

            val splitTop = line.footNote?.startsWith(STORY_SPLIT_TOP_STEM) == true

            val keep = when {
                fit.accepted.plan.storyAtFoot -> 0.7
                splitTop -> 0.5
                else -> 1.0
            }

            for (was in derived)
                assertTrue(
                    kept.first { it.key == was.key }.headline >= was.headline * keep - HEADLINE_TOLERANCE,
                    "${case.name} ${was.key}: the headline keeps its size (at the foot, 0.7 of it; at the top over a backdrop, 0.5)"
                )

            assertFalse(productLost(derived, kept), "${case.name}: the product is kept whole")
            assertEquals((line.chosen + 1..MAX_STORY_ROWS).toList(), line.refused.keys.toList().sorted(), "${case.name}: every larger count has its reason")
        }
    }

    @Test
    fun `a job that draws no story leaves the story's rows unset`() {
        for (case in cases.take(2)) {
            val meter = case.meter()
            val none = WordsMeter { template, shape -> meter.read(template, shape).filter { !it.story } }
            val fit = fitLawWords(case.given, none)

            assertNull(fitStoryRows(case.given, none), case.name)
            assertNull(fit.story, case.name)
            assertNull(fit.accepted.plan.storyRows, case.name)
        }
    }

    private val known = exampleBrands.first()
    private val knownContent = known.content(known.products.first(), "en")

    /** The plan of the recorded answer [name], expanded for a located scene and mended, compiled. */
    private fun recorded(name: String): AcceptedPlan {
        val answer = directedAnswerOf("/known-products/$name.json")
        val campaign = DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.SCENE)
        val corrected = mendPlan(expandDirection(answer.direction, campaign).plan).plan

        return AcceptedPlan(corrected, assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "story-$name")).value)
    }

    private fun realMeter(): WordsMeter = lawWordsMeter(builtInFormats(), mapOf("en" to knownContent), known.tokens, exampleFonts, strideon)

    /**
     * A meter that reads the story of a template as this test says: every story is under the band the apps cover (platform 0.4), except one drawn at the same top
     * as [plain] with a crop of its own, which stands clear; at the longest copy the story leaves out [limitLeftOut]. The pictures are the real meter's.
     */
    private fun cropClearMeter(plain: Template, limitLeftOut: Set<String>): WordsMeter {
        val real = realMeter()
        val first = checkNotNull(plain.story?.hero)

        return object : WordsMeter {
            override val pictureKind: PictureKind = PictureKind.SCENE

            override val pictures = real.pictures

            override fun read(template: Template, shape: AspectClass): List<WordsReading> {
                val hero = template.story?.hero

                if (shape != AspectClass.TALL || hero == null)
                    return emptyList()

                val cropped = hero.zoom != first.zoom || hero.focusX != first.focusX || hero.focusY != first.focusY
                val named = hero.focusY in listOf(0.3, 0.5, 0.7)
                val platform = if (cropped && named && hero.box.y == first.box.y) 0.0 else 0.4

                return listOf(
                    WordsReading("story/en", 100.0, 5.0, emptySet(), platform = platform, story = true),
                    WordsReading("story/en|limit", 100.0, 5.0, if (cropped) limitLeftOut else emptySet(), platform = platform, story = true)
                )
            }
        }
    }

    private val answers = listOf("strideon-1", "strideon-2", "strideon-3", "gstrideon-1", "gstrideon-2", "gstrideon-3")

    private fun acrossTop(): AcceptedPlan =
        assertNotNull(answers.map(::recorded).firstOrNull { isWindowAcrossTop(it.plan.layouts.tall) }, "positive control: a recorded answer has its window across the top")

    private fun atFoot(): AcceptedPlan =
        assertNotNull(answers.map(::recorded).firstOrNull { isWindowAtFoot(it.plan.layouts.tall) }, "positive control: a recorded answer has its window at the foot")

    @Test
    fun `a plan whose tall window is at the foot never gets a top crop, and the same story across the top reaches the choice`() {
        val foot = atFoot()
        val top = acrossTop()
        val atTheFoot = fitStoryRows(foot, cropClearMeter(foot.template, emptySet()))
        val across = fitStoryRows(top, cropClearMeter(top.template, emptySet()))

        assertNotEquals(STORY_TOP_CROP_NOTE, atTheFoot?.line?.footNote, "the foot's window has no top to crop")
        assertEquals(STORY_TOP_CROP_NOTE, across?.line?.footNote, "control: across the top the crop that stands clear is chosen")
        assertNull(across?.accepted?.plan?.storyAtFoot?.takeIf { it }, "a top crop keeps the photograph at the top")
        assertNotNull(across?.accepted?.plan?.storyCrop)
    }

    @Test
    fun `a top crop whose limit copy loses the button is refused, and one that loses only the subheadline is admitted`() {
        val top = acrossTop()
        val loses = fitStoryRows(top, cropClearMeter(top.template, setOf("left out cta")))
        val keeps = fitStoryRows(top, cropClearMeter(top.template, setOf("left out subheadline")))

        assertNotEquals(STORY_TOP_CROP_NOTE, loses?.line?.footNote, "the button is never left out")
        assertEquals(STORY_TOP_CROP_NOTE, keeps?.line?.footNote, "control: the subheadline may be left out at the longest copy")
    }

    @Test
    fun `the fit of the story's rows on its own result's plan returns the same three fields, and a plan with no story fields gives the same answer twice`() {
        val fields = { choice: StoryRowsChoice? -> choice?.accepted?.plan?.let { Triple(it.storyRows, it.storyAtFoot, it.storyCrop) } }
        val foot = cases.first { case -> fitStoryRows(case.given, case.meter())?.line?.atFoot == true }
        val meter = foot.meter()
        val first = assertNotNull(fitStoryRows(foot.given, meter))
        val again = fitStoryRows(first.accepted, meter)
        val kept = cases.first { case -> fitStoryRows(case.given, case.meter())?.line?.atFoot == false }
        val keptMeter = kept.meter()

        assertEquals(fields(first), fields(again), "the foot story: the second reading gives the first's fields")
        assertEquals(fields(fitStoryRows(kept.given, keptMeter)), fields(fitStoryRows(kept.given, keptMeter)), "control: no story fields, the same answer twice")
    }

    @Test
    fun `a story reading counts the badge over the product, and a reading of any other size is as before`() {
        val top = acrossTop()
        val meter = realMeter()
        val story = meter.read(top.template, AspectClass.TALL).filter { it.story }
        val others = meter.read(top.template, AspectClass.SQUARE)

        assertTrue(story.isNotEmpty(), "positive control: the story is read")
        assertTrue(story.all { it.coveredAll >= it.covered }, story.map { it.key to (it.covered to it.coveredAll) }.toString())
        assertTrue(others.isNotEmpty() && others.all { !it.story && it.coveredAll == it.covered }, "the classes' readings are unchanged")
    }

    private enum class Drawn { PLAIN, DEEPER, ANCHOR_GIVEN, ANCHOR_DEEPER, SMALLER_GIVEN, SMALLER_DEEPER, FOOT, OTHER }

    /** The logo as the story draws it at the top left, over the photograph. */
    private val storyLogo = Layer.Logo(
        id = "logo",
        name = "Logo lockup",
        slot = "logo",
        link = LinkField.LOGO,
        x = 64.8,
        y = 333.6,
        width = 302.4,
        height = 75.4,
        variant = LogoVariant.PRIMARY,
        align = HAlign.LEFT
    )

    /**
     * A meter that reads each way the story may be drawn as this test says (the platform share of the product, nothing lost, nothing covered): the plain top at the rows it has and
     * one more, the same two with an exact anchor, a foot, and any other crop. The pictures are one small product in the middle of a square photograph, so that the geometry finds
     * anchors at both row counts.
     */
    private fun anchorFake(
        top: AcceptedPlan,
        logoOver: Boolean = true,
        kind: PictureKind = PictureKind.SCENE,
        leftOutOf: (Template, Boolean) -> Set<String> = { _, _ -> emptySet() },
        maskedOf: (Drawn) -> Double = { 0.0 },
        marginOf: (Drawn) -> Double? = { null },
        nearOf: (Drawn) -> Boolean = { false },
        platformOf: (Drawn) -> Double
    ): WordsMeter {
        val plain = checkNotNull(top.template.story?.hero)
        val deeper = checkNotNull(
            (compilePlan(top.plan.copy(storyRows = checkNotNull(derivedStoryRows(top.plan.layouts.tall)) + 1), "anchor-fake") as PlanResult.Ok<Template>).value.story?.hero
        )
        val small = LabeledFacts("product 1", "hero/product-1", PictureFacts(2048, 2048, kind, Frac(0.45, 0.45, 0.1, 0.1), null))
        val given = checkNotNull(derivedStoryRows(top.plan.layouts.tall))
        val format = builtInFormats().first { it.id == "story" }
        val tall = checkNotNull(top.plan.layouts.tall.picture)

        // The story the law draws at an exact anchor is known to the fake by its value, since an anchor may be the very focus the layout names (the center) and then the layer shows no difference.
        val anchoredAt = { rows: Int, scale: Double? ->
            val plan = top.plan.copy(storyRows = rows.takeIf { it != given }, storyLogoScale = scale)
            val template = (compilePlan(plan, "anchor-fake") as PlanResult.Ok<Template>).value
            val place = checkNotNull(anchorPlaceOf(template, format, emptyList()))
            val anchor = checkNotNull(ANCHOR_ZOOMS.firstNotNullOfOrNull { cleanAnchors(listOf(small), place, it, focusPointOf(tall.focus)).firstOrNull() })

            (compilePlan(plan.copy(storyCrop = anchor.cropWith(tall.focus)), "anchor-fake") as PlanResult.Ok<Template>).value.story
        }
        val anchorGiven = anchoredAt(given, null)
        val anchorDeeper = anchoredAt(given + 1, null)
        val smallerGiven = anchoredAt(given, STORY_LOGO_SCALE)
        val smallerDeeper = anchoredAt(given + 1, STORY_LOGO_SCALE)

        return object : WordsMeter {
            override val pictureKind: PictureKind = kind

            override val pictures: List<LabeledFacts> = listOf(small)

            override fun read(template: Template, shape: AspectClass): List<WordsReading> {
                val hero = template.story?.hero

                if (shape != AspectClass.TALL || hero == null)
                    return emptyList()

                val drawn = when {
                    hero.box.y != plain.box.y -> Drawn.FOOT
                    template.story == anchorGiven -> Drawn.ANCHOR_GIVEN
                    template.story == anchorDeeper -> Drawn.ANCHOR_DEEPER
                    template.story == smallerGiven -> Drawn.SMALLER_GIVEN
                    template.story == smallerDeeper -> Drawn.SMALLER_DEEPER
                    hero == plain -> Drawn.PLAIN
                    hero.copy(focusX = deeper.focusX, focusY = deeper.focusY, zoom = deeper.zoom) == deeper -> Drawn.DEEPER
                    else -> Drawn.OTHER
                }

                val platform = platformOf(drawn)

                val over = if (logoOver) listOf(storyLogo) else emptyList()

                return listOf(
                    WordsReading("story/en", 100.0, 5.0, leftOutOf(template, false), platform = platform, story = true, over = over, masked = maskedOf(drawn), margin = marginOf(drawn), plateNear = nearOf(drawn)),
                    WordsReading("story/en|limit", 100.0, 5.0, leftOutOf(template, true), platform = platform, story = true, over = over, masked = maskedOf(drawn), margin = marginOf(drawn))
                )
            }
        }
    }

    private fun fieldsOf(choice: StoryRowsChoice?) = choice?.accepted?.plan?.let { Triple(it.storyRows, it.storyAtFoot, it.storyCrop) }

    @Test
    fun `an exact anchor at the rows the top has beats one row more and a foot, the words untouched`() {
        val top = acrossTop()
        val choice = assertNotNull(fitStoryRows(top, anchorFake(top) { if (it == Drawn.ANCHOR_GIVEN || it == Drawn.ANCHOR_DEEPER) 0.0 else if (it == Drawn.FOOT) 0.1 else 0.4 }))
        val plan = choice.accepted.plan

        assertNull(plan.storyRows, "the rows the top has")
        assertEquals(false, plan.storyAtFoot)
        assertNotNull(plan.storyCrop?.anchorX)
        assertNotNull(plan.storyCrop?.anchorY)
        assertEquals(STORY_ANCHOR_NOTE, choice.line.footNote)
        assertNull(choice.line.meterNote)
    }

    @Test
    fun `one row more with an exact anchor beats a foot that is only the clearest, and the anchor the meter refused is told`() {
        val top = acrossTop()
        val choice = assertNotNull(fitStoryRows(top, anchorFake(top) { if (it == Drawn.ANCHOR_GIVEN) 0.3 else if (it == Drawn.ANCHOR_DEEPER) 0.0 else if (it == Drawn.FOOT) 0.1 else 0.4 }))
        val plan = choice.accepted.plan

        assertEquals(checkNotNull(derivedStoryRows(top.plan.layouts.tall)) + 1, plan.storyRows)
        assertEquals(false, plan.storyAtFoot)
        assertNotNull(plan.storyCrop?.anchorX)
        assertEquals(STORY_ANCHOR_DEEPER_NOTE, choice.line.footNote)
        assertTrue(choice.line.meterNote?.contains("was refused") == true, choice.line.meterNote.toString())
    }

    @Test
    fun `a geometric choice the meter refuses everywhere falls to the foot, as before`() {
        val top = acrossTop()
        val choice = assertNotNull(fitStoryRows(top, anchorFake(top) { if (it == Drawn.FOOT) 0.1 else 0.4 }))

        assertEquals(true, choice.accepted.plan.storyAtFoot)
        assertNull(choice.accepted.plan.storyCrop?.anchorX)
        assertTrue(choice.line.meterNote?.contains("was refused") == true, "the disagreement is a note: ${choice.line.meterNote}")
    }

    @Test
    fun `a top that is clean is left as given, and a second fit of the anchor's plan changes nothing`() {
        val top = acrossTop()
        val clean = assertNotNull(fitStoryRows(top, anchorFake(top) { 0.0 }))
        val meter = anchorFake(top) { if (it == Drawn.ANCHOR_GIVEN) 0.0 else 0.4 }
        val first = assertNotNull(fitStoryRows(top, meter))
        val second = fitStoryRows(first.accepted, meter)

        assertNull(clean.accepted.plan.storyCrop, "a clean top carries no crop")
        assertEquals(false, clean.accepted.plan.storyAtFoot)
        assertNotNull(first.accepted.plan.storyCrop?.anchorX, "positive control: the anchor is chosen")
        assertEquals(fieldsOf(first), fieldsOf(second))
    }

    @Test
    fun `the smaller logo is not tried while the regular one's anchor is confirmed`() {
        val top = acrossTop()
        val choice = assertNotNull(fitStoryRows(top, anchorFake(top) { if (it == Drawn.ANCHOR_GIVEN) 0.0 else 0.4 }))

        assertNull(choice.accepted.plan.storyLogoScale)
        assertEquals(STORY_ANCHOR_NOTE, choice.line.footNote)
    }

    /** The plan across the top with its tall logo at the regular size: a logo already small is not made smaller. */
    private fun regularLogoTop(): AcceptedPlan {
        val plan = acrossTop().plan.let { it.copy(layouts = it.layouts.copy(tall = it.layouts.tall.copy(logo = it.layouts.tall.logo.copy(size = LogoSize.REGULAR)))) }

        return AcceptedPlan(plan, assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "regular-logo")).value)
    }

    @Test
    fun `the smaller logo is tried after the regular one is refused at the same rows, and the sentence says both things`() {
        val top = regularLogoTop()
        val given = checkNotNull(derivedStoryRows(top.plan.layouts.tall))
        val choice = assertNotNull(fitStoryRows(top, anchorFake(top) { if (it == Drawn.SMALLER_GIVEN) 0.0 else 0.4 }))
        val plan = choice.accepted.plan

        assertEquals(STORY_LOGO_SCALE, plan.storyLogoScale)
        assertNull(plan.storyRows, "the rows the top has: the order tries the given rows with the smaller logo before one row more (given $given)")
        assertNotNull(plan.storyCrop?.anchorX)
        assertEquals(STORY_ANCHOR_NOTE.removeSuffix(".") + STORY_SMALLER_LOGO_CLAUSE, choice.line.footNote)
        assertTrue(choice.line.meterNote?.contains("was refused") == true, choice.line.meterNote.toString())
    }

    @Test
    fun `one row more with the regular logo comes before the smaller logo at the given rows' successor, and the smaller logo is never tried where no logo stands over the photograph`() {
        val top = acrossTop()
        val deeper = assertNotNull(fitStoryRows(top, anchorFake(top) { if (it == Drawn.ANCHOR_DEEPER || it == Drawn.SMALLER_DEEPER) 0.0 else 0.4 }))
        val none = assertNotNull(fitStoryRows(top, anchorFake(top, logoOver = false) { if (it == Drawn.SMALLER_GIVEN) 0.0 else 0.4 }))

        assertNull(deeper.accepted.plan.storyLogoScale, "the regular logo at one row more is confirmed before the smaller one")
        assertEquals(STORY_ANCHOR_DEEPER_NOTE, deeper.line.footNote)
        assertNull(none.accepted.plan.storyLogoScale, "no logo over the photograph: no smaller logo")
        assertTrue(none.line.meterNote?.contains("smaller logo") != true, none.line.meterNote.toString())
    }

    private val anchoredClear: (Drawn) -> Double = { if (it == Drawn.ANCHOR_GIVEN || it == Drawn.ANCHOR_DEEPER || it == Drawn.SMALLER_GIVEN || it == Drawn.SMALLER_DEEPER) 0.0 else 0.4 }

    private val anchored = setOf(Drawn.ANCHOR_GIVEN, Drawn.ANCHOR_DEEPER, Drawn.SMALLER_GIVEN, Drawn.SMALLER_DEEPER)

    @Test
    fun `a row count whose longest copy loses the button is refused with its reason, and one that loses only the subheadline is taken`() {
        val top = acrossTop()
        val plainBox = checkNotNull(top.template.story?.hero).box
        val given = checkNotNull(derivedStoryRows(top.plan.layouts.tall))
        val loses = fitStoryRows(top, anchorFake(top, leftOutOf = { t, limit -> if (limit && t.story?.hero?.box != plainBox) setOf("left out cta") else emptySet() }) { 0.0 })
        val keeps = fitStoryRows(top, anchorFake(top, leftOutOf = { t, limit -> if (limit && t.story?.hero?.box != plainBox) setOf("left out subheadline") else emptySet() }) { 0.0 })

        assertEquals(given, assertNotNull(loses).line.chosen, "no larger count keeps the button at the longest copy")
        assertTrue(loses.line.refused.isNotEmpty() && loses.line.refused.values.all { "cta" in it }, loses.line.refused.toString())
        assertTrue(assertNotNull(keeps).line.chosen > given, "control: the subheadline may go at the longest copy")
    }

    @Test
    fun `a story that does not build at the longest copy is never the choice`() {
        val top = acrossTop()
        val plainBox = checkNotNull(top.template.story?.hero).box
        val choice = assertNotNull(fitStoryRows(top, anchorFake(top, leftOutOf = { t, limit -> if (limit && t.story?.hero?.box != plainBox) setOf("does not build") else emptySet() }) { 0.0 }))

        assertEquals(checkNotNull(derivedStoryRows(top.plan.layouts.tall)), choice.line.chosen)
        assertTrue(choice.line.refused.values.all { "does not build" in it }, choice.line.refused.toString())
    }

    @Test
    fun `an anchor whose story has the window hide the product, or a pack shot's margin short, is refused by the meter, and a kind the top already has is not charged`() {
        val top = acrossTop()
        val hides = assertNotNull(fitStoryRows(top, anchorFake(top, maskedOf = { if (it in anchored) 0.1 else 0.0 }, platformOf = anchoredClear)))
        val shortMargin = assertNotNull(fitStoryRows(top, anchorFake(top, marginOf = { if (it in anchored) 0.01 else 0.1 }, platformOf = anchoredClear)))
        val had = assertNotNull(fitStoryRows(top, anchorFake(top, maskedOf = { 0.1 }, platformOf = anchoredClear)))

        assertNull(hides.accepted.plan.storyCrop?.anchorX, "an anchor that has the window hide 10 percent is not taken")
        assertTrue(hides.line.meterNote?.contains("hide") == true, hides.line.meterNote.toString())
        assertNull(shortMargin.accepted.plan.storyCrop?.anchorX)
        assertTrue(shortMargin.line.meterNote?.contains("clear of the window's edge") == true, shortMargin.line.meterNote.toString())
        assertNotNull(had.accepted.plan.storyCrop?.anchorX, "control: the top has the same hidden share, so the anchor does not add a finding")
    }

    @Test
    fun `the geometry is left out for a masked window and for a pack shot, which keep the paths they had`() {
        val top = acrossTop()
        val picture = checkNotNull(top.plan.layouts.tall.picture)
        val masked = top.plan.copy(layouts = top.plan.layouts.copy(tall = top.plan.layouts.tall.copy(picture = picture.copy(mask = PictureMask.ELLIPSE))))
        val maskedPlan = AcceptedPlan(masked, assertIs<PlanResult.Ok<Template>>(compilePlan(masked, "masked")).value)
        val withMask = assertNotNull(fitStoryRows(maskedPlan, anchorFake(maskedPlan, platformOf = anchoredClear)))
        val packShot = assertNotNull(fitStoryRows(top, anchorFake(top, kind = PictureKind.PACK_SHOT, platformOf = anchoredClear)))
        val scene = assertNotNull(fitStoryRows(top, anchorFake(top, platformOf = anchoredClear)))

        assertNull(withMask.accepted.plan.storyCrop?.anchorX, "a masked window")
        assertNull(packShot.accepted.plan.storyCrop?.anchorX, "a pack shot")
        assertNotNull(scene.accepted.plan.storyCrop?.anchorX, "control: the same story over a scene is anchored")
    }

    @Test
    fun `the number in the meter's refusal is written the same under a comma locale`() {
        val top = acrossTop()
        val kept = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)

        try {
            val choice = assertNotNull(fitStoryRows(top, anchorFake(top) { if (it == Drawn.ANCHOR_GIVEN) 0.3 else if (it == Drawn.ANCHOR_DEEPER) 0.0 else 0.4 }))

            assertTrue(Regex("anchor \\(\\d\\.\\d\\d, \\d\\.\\d\\d\\)").containsMatchIn(choice.line.meterNote.orEmpty()), choice.line.meterNote.toString())
        } finally {
            Locale.setDefault(kept)
        }
    }

    @Test
    fun `a story that takes one row more with an anchor is told by one sentence, and a story that takes the rows for the copy is told its rows sentence`() {
        val top = acrossTop()
        val rowsSentence = { fit: LawWordsFit -> fit.mends.map { it.sentence }.filter { it.startsWith("The story gives the photograph") } }
        val deeper = fitLawStory(top, anchorFake(top) { if (it == Drawn.ANCHOR_GIVEN) 0.3 else if (it == Drawn.ANCHOR_DEEPER) 0.0 else 0.4 })
        val rows = fitLawStory(top, anchorFake(top) { 0.0 })

        assertEquals(emptyList(), rowsSentence(deeper), "no rows sentence beside an anchor's")
        assertEquals(1, deeper.mends.count { it.sentence == STORY_ANCHOR_DEEPER_NOTE }, deeper.mends.map { it.sentence }.toString())
        assertEquals(1, rowsSentence(rows).size, "control: a story with no crop of its own is told why it has more rows")
    }

    @Test
    fun `the logo of the smaller story is read from the engine's build, so a centered logo stays centered`() {
        val top = acrossTop()
        val centered = top.plan.copy(layouts = top.plan.layouts.copy(tall = top.plan.layouts.tall.copy(logo = PlanLogo(LogoCorner.TOP, LogoSize.REGULAR))), storyLogoScale = STORY_LOGO_SCALE)
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(centered, "centered")).value
        val logo = realMeter().readStory(template).flatMap { it.over }.filterIsInstance<Layer.Logo>().first()

        assertEquals(540.0, logo.x + logo.width / 2, 1.0, "the engine centers a logo at the top, scaled or not")
    }

    /** Where a story's photograph stands and how many rows it takes, which the fake below reads from the window the story's template gives its picture. */
    private data class Placed(val atFoot: Boolean, val rows: Int)

    /**
     * A meter that reads the story of [plan] as this test says, from where its photograph stands ([Placed]), whether it is at an exact anchor and whether the logo is smaller: the share of the
     * product under a band ([platformOf]) and the lines left out at the campaign's copy and at the longest ([leftOutOf]). The pictures are one small product in the middle of a square photograph.
     */
    private fun sideFake(
        plan: AcceptedPlan,
        leftOutOf: (Placed, Boolean) -> Set<String> = { _, _ -> emptySet() },
        platformOf: (Placed, Boolean) -> Double
    ): WordsMeter {
        val small = LabeledFacts("product 1", "hero/product-1", PictureFacts(2048, 2048, PictureKind.SCENE, Frac(0.45, 0.45, 0.1, 0.1), null))
        val boxes = mutableMapOf<BoxSpec, Placed>()

        for (atFoot in listOf(false, true))
            for (rows in 1..MAX_STORY_ROWS) {
                val laid = plan.plan.copy(storyRows = rows, storyAtFoot = atFoot && !isWindowAtFoot(plan.plan.layouts.tall), storyAtTop = !atFoot && isWindowAtFoot(plan.plan.layouts.tall))
                val template = (compilePlan(laid, "side-fake") as? PlanResult.Ok<Template>)?.value ?: continue
                val hero = template.story?.hero ?: continue

                boxes[hero.box] = Placed(atFoot, rows)
            }

        return object : WordsMeter {
            override val pictureKind: PictureKind = PictureKind.SCENE

            override val pictures: List<LabeledFacts> = listOf(small)

            override fun read(template: Template, shape: AspectClass): List<WordsReading> {
                val hero = template.story?.hero
                val placed = hero?.let { boxes[it.box] }

                if (shape != AspectClass.TALL || hero == null || placed == null)
                    return emptyList()

                val platform = platformOf(placed, hero.exact)

                return listOf(
                    WordsReading("story/en", 100.0, 5.0, leftOutOf(placed, false), platform = platform, story = true, over = listOf(storyLogo)),
                    WordsReading("story/en|limit", 100.0, 5.0, leftOutOf(placed, true), platform = platform, story = true, over = listOf(storyLogo))
                )
            }
        }
    }

    private fun footPlan(): AcceptedPlan = atFoot()

    /** The recorded photo-led answer: a full photograph under a scrim, whose tall window is the whole frame. */
    private fun fullPlan(): AcceptedPlan = recorded("photoled-tinted")

    @Test
    fun `a story at the foot whose product clears with an exact anchor takes the anchor and keeps its side and its rows`() {
        val foot = footPlan()
        val choice = assertNotNull(fitStoryRows(foot, sideFake(foot) { placed, anchored -> if (placed.atFoot && anchored) 0.0 else 0.4 }))
        val plan = choice.accepted.plan

        assertEquals(false, plan.storyAtTop)
        assertEquals(false, plan.storyAtFoot)
        assertNull(plan.storyRows)
        assertNotNull(plan.storyCrop?.anchorX)
        assertEquals(anchorNote(atFoot = true, moved = false, deeper = false, smaller = false), choice.line.footNote)
    }

    @Test
    fun `a story at the foot that needs one row more takes it with the anchor, and one that must move takes the top`() {
        val foot = footPlan()
        val given = checkNotNull(derivedStoryRows(foot.plan.layouts.tall))
        val deeper = assertNotNull(fitStoryRows(foot, sideFake(foot) { placed, anchored -> if (placed.atFoot && placed.rows == given + 1 && anchored) 0.0 else 0.4 }))
        val moved = assertNotNull(fitStoryRows(foot, sideFake(foot) { placed, anchored -> if (!placed.atFoot && anchored) 0.0 else 0.4 }))

        assertEquals(given + 1, deeper.accepted.plan.storyRows)
        assertEquals(false, deeper.accepted.plan.storyAtTop)
        assertEquals(anchorNote(atFoot = true, moved = false, deeper = true, smaller = false), deeper.line.footNote)
        assertEquals(true, moved.accepted.plan.storyAtTop, "the photograph is laid across the top")
        assertEquals(false, moved.accepted.plan.storyAtFoot)
        assertNotNull(moved.accepted.plan.storyCrop?.anchorX)
        assertEquals(anchorNote(atFoot = false, moved = true, deeper = false, smaller = false), moved.line.footNote)
        assertEquals(emptyList(), checkPlan(moved.accepted.plan), "the plan rules hold on the plan with its photograph moved")
    }

    @Test
    fun `a story across the top that must move to the foot, and a full photograph's story, reach the law and are set clear`() {
        val top = acrossTop()
        val toFoot = assertNotNull(fitStoryRows(top, sideFake(top) { placed, anchored -> if (placed.atFoot && anchored) 0.0 else 0.4 }))
        val full = fullPlan()
        val fullChoice = assertNotNull(fitStoryRows(full, sideFake(full) { placed, _ -> if (placed.atFoot) 0.0 else 0.4 }))

        assertEquals(true, toFoot.accepted.plan.storyAtFoot)
        assertEquals(anchorNote(atFoot = true, moved = true, deeper = false, smaller = false), toFoot.line.footNote)
        assertTrue(isWindowFull(full.plan.layouts.tall), "positive control: the tall layout's photograph is the whole frame")
        assertEquals(true, fullChoice.accepted.plan.storyAtFoot, "the window the full photograph derives across the top is too shallow to clear the head band, so the law lays the photograph at the foot")
        assertEquals(STORY_AT_FOOT_NOTE, fullChoice.line.footNote)
    }

    @Test
    fun `a story that is clean is left untouched on every side, and a second fit changes nothing`() {
        for (plan in listOf(footPlan(), acrossTop(), fullPlan())) {
            val given = checkNotNull(derivedStoryRows(plan.plan.layouts.tall))

            // Where a deeper window costs the copy a line, the clean story is left exactly as given, every field of the plan; where it costs nothing it may take the rows the copy leaves it, and nothing else of the plan changes.
            val clean = assertNotNull(fitStoryRows(plan, sideFake(plan, leftOutOf = { placed, limit -> if (!limit && placed.rows > given) setOf("left out cta") else emptySet() }) { _, _ -> 0.0 }))
            val rows = assertNotNull(fitStoryRows(plan, sideFake(plan) { _, _ -> 0.0 }))
            val p = clean.accepted.plan

            assertEquals(plan.plan, rows.accepted.plan.copy(storyRows = null), "a clean story that takes more rows changes the rows and nothing else")
            assertNull(rows.line.footNote?.takeIf { it == STORY_AT_FOOT_NOTE }, "no sentence says the photograph was set at the foot")
            assertNull(p.storyRows, "the rows the tall layout gives")
            assertNull(p.storyCrop, "no anchor")
            assertNull(p.storyLogoScale, "the logo as it is")
            assertEquals(false, p.storyAtFoot)
            assertEquals(false, p.storyAtTop)
            assertEquals(plan.plan, p, "every field of the plan is as it was given")
            assertNull(clean.line.footNote, "no sentence tells a correction that did not happen")
            assertEquals(clean.line.given, clean.line.chosen)
        }

        val foot = footPlan()
        val meter = sideFake(foot) { placed, anchored -> if (!placed.atFoot && anchored) 0.0 else 0.4 }
        val first = assertNotNull(fitStoryRows(foot, meter))
        val again = assertNotNull(fitStoryRows(first.accepted, meter))
        val fields = { choice: StoryRowsChoice -> with(choice.accepted.plan) { listOf(storyRows, storyAtFoot, storyAtTop, storyCrop, storyLogoScale) } }

        assertEquals(fields(first), fields(again), "a second fit of the plan the first returned changes nothing")
    }

    @Test
    fun `a candidate whose plate stands nearer a product than the words keep from it gives way to one that keeps its distance, and where none does it is taken and told`() {
        val top = acrossTop()
        val clearAnchors = { drawn: Drawn -> if (drawn == Drawn.ANCHOR_GIVEN || drawn == Drawn.ANCHOR_DEEPER) 0.0 else 0.4 }
        val avoids = assertNotNull(fitStoryRows(top, anchorFake(top, nearOf = { it == Drawn.ANCHOR_GIVEN }, platformOf = clearAnchors)))
        val none = assertNotNull(fitStoryRows(top, anchorFake(top, nearOf = { it == Drawn.ANCHOR_GIVEN || it == Drawn.ANCHOR_DEEPER }, platformOf = clearAnchors)))
        val plain = assertNotNull(fitStoryRows(top, anchorFake(top, platformOf = clearAnchors)))

        assertEquals(checkNotNull(derivedStoryRows(top.plan.layouts.tall)) + 1, avoids.accepted.plan.storyRows, "the window one row deeper keeps the plate's distance")
        assertEquals(anchorNote(atFoot = false, moved = false, deeper = true, smaller = false), avoids.line.footNote)
        assertEquals(anchorNote(atFoot = false, moved = false, deeper = false, smaller = false), plain.line.footNote, "control: with no plate near the first candidate is taken")
        assertTrue(none.line.footNote?.endsWith(STORY_PLATE_NEAR_CLAUSE) == true, none.line.footNote.toString())
    }

    /**
     * A meter over a product's cut-out that reads each story the law may lay as this test says: nothing lost, nothing covered, the product clear of the bands, except the lines [leftOutOf] says a story with the photograph
     * at the top and its backdrop anchored at the foot leaves out at its rows and at the longest copy (true). The story as the tall layout gives it has [givenPlatform] of the product under a band, so
     * that the law lays the story at the foot where it does not take the top.
     */
    private fun splitFake(top: AcceptedPlan, givenPlatform: Double = 0.0, leftOutOf: (Int, Boolean) -> Set<String>): WordsMeter {
        val given = checkNotNull(derivedStoryRows(top.plan.layouts.tall))
        val picture = checkNotNull(top.plan.layouts.tall.picture)
        val product = LabeledFacts("product 1", "hero/product-1", PictureFacts(2048, 2048, PictureKind.PRODUCT, Frac(0.45, 0.45, 0.1, 0.1), null))
        val split = (1..MAX_STORY_ROWS).mapNotNull { rows ->
            val plan = top.plan.copy(storyRows = rows.takeIf { it != given }, storyCrop = StoryCrop(picture.focus, picture.zoom, focusPointOf(picture.focus).first, 1.0))
            (compilePlan(plan, "split-fake") as? PlanResult.Ok<Template>)?.value?.story?.let { it to rows }
        }.toMap()

        return object : WordsMeter {
            override val pictureKind: PictureKind = PictureKind.PRODUCT

            override val pictures: List<LabeledFacts> = listOf(product)

            override fun read(template: Template, shape: AspectClass): List<WordsReading> {
                if (shape != AspectClass.TALL || template.story == null)
                    return emptyList()

                val rows = split[template.story]

                val platform = if (template.story == top.template.story) givenPlatform else 0.0

                return listOf(
                    WordsReading("story/en", 100.0, 5.0, rows?.let { leftOutOf(it, false) }.orEmpty(), platform = platform, story = true),
                    WordsReading("story/en|limit", 100.0, 5.0, rows?.let { leftOutOf(it, true) }.orEmpty(), platform = platform, story = true)
                )
            }
        }
    }

    @Test
    fun `a story with a product's cut-out stands its photograph at the top where the campaign's own copy loses no line there, and stays at the foot with its reason where it loses one`() {
        val top = acrossTop()
        val free = assertNotNull(fitStoryRows(top, splitFake(top) { _, _ -> emptySet() }))
        val limitLoses = assertNotNull(fitStoryRows(top, splitFake(top) { _, limit -> if (limit) setOf("left out subheadline") else emptySet() }))
        val campaignLoses = assertNotNull(fitStoryRows(top, splitFake(top, givenPlatform = 0.4) { _, limit -> if (!limit) setOf("left out cta") else emptySet() }))

        assertTrue(free.line.footNote?.startsWith(STORY_SPLIT_TOP_STEM) == true, "control: where the top costs no line it is taken: ${free.line.footNote}")
        assertEquals(MAX_STORY_ROWS, free.accepted.plan.storyRows, "the most rows that cost no line")
        assertTrue(limitLoses.line.footNote?.startsWith(STORY_SPLIT_TOP_STEM) == true, "a top that loses the subheadline only at the longest copy is taken: ${limitLoses.line.footNote}")
        assertEquals(MAX_STORY_ROWS, limitLoses.accepted.plan.storyRows, "the most rows whose campaign copy loses no line")
        assertTrue(campaignLoses.line.footNote?.startsWith(STORY_SPLIT_TOP_STEM) != true, "a top that loses a line at the campaign's copy is not taken: ${campaignLoses.line.footNote}")
        assertEquals("The story keeps its photograph at the foot: at the top the words would lose a line.", campaignLoses.line.footNote, "the foot says why")
    }

    @Test
    fun `a window of more rows that would put the product under a band is not taken, and one that does no harm still is`() {
        val top = acrossTop()
        val given = checkNotNull(derivedStoryRows(top.plan.layouts.tall))
        val worse = assertNotNull(fitStoryRows(top, sideFake(top) { placed, _ -> if (placed.rows > given) 0.6 else 0.4 }))
        val harmless = assertNotNull(fitStoryRows(top, sideFake(top) { _, _ -> 0.4 }))

        assertNull(worse.accepted.plan.storyRows, "a deeper window that stands the product further under a band is refused")
        assertEquals(MAX_STORY_ROWS, harmless.accepted.plan.storyRows, "control: the deeper window that does no harm is taken, as the last resort has always taken it")
    }

    @Test
    fun `the longest copy's allow-list holds on a story moved to the other side and on one that takes a row more at the foot`() {
        val foot = footPlan()
        val given = checkNotNull(derivedStoryRows(foot.plan.layouts.tall))
        val clearAtTop = { placed: Placed, anchored: Boolean -> if (!placed.atFoot && anchored) 0.0 else 0.4 }
        val loses = fitStoryRows(foot, sideFake(foot, leftOutOf = { placed, limit -> if (limit && !placed.atFoot) setOf("left out cta") else emptySet() }, platformOf = clearAtTop))
        val keeps = assertNotNull(fitStoryRows(foot, sideFake(foot, leftOutOf = { placed, limit -> if (limit && !placed.atFoot) setOf("left out subheadline") else emptySet() }, platformOf = clearAtTop)))
        val deeper = fitStoryRows(foot, sideFake(foot, leftOutOf = { placed, limit -> if (limit && placed.rows > given) setOf("does not build") else emptySet() }) { placed, anchored -> if (placed.atFoot && placed.rows == given + 1 && anchored) 0.0 else 0.4 })

        assertEquals(false, loses?.accepted?.plan?.storyAtTop ?: false, "the button is never left out, so the top is refused")
        assertEquals(true, keeps.accepted.plan.storyAtTop, "control: the subheadline may go at the longest copy")
        assertNull(deeper?.accepted?.plan?.storyCrop?.anchorX, "a story that does not build at the longest copy is never taken")
    }
}
