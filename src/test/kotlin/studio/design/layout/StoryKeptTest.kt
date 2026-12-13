package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.safeAreaOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.GalleryBrand
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.derivedStoryRows
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.decodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.law.fallBackToFamilyBanners
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofFault
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawStory
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fit.rankedStoryCrops
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_COVERED
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_STORY_ROWS
import io.github.clacy44.creative.pipeline.template.plan.fit.STORY_AT_FOOT_NOTE
import io.github.clacy44.creative.pipeline.template.plan.fit.STORY_PLATE_NEAR_CLAUSE
import io.github.clacy44.creative.pipeline.template.plan.fit.STORY_SPLIT_TOP_STEM
import io.github.clacy44.creative.pipeline.template.plan.fit.WordsCase
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.fit.wordsCases
import io.github.clacy44.creative.pipeline.template.plan.fit.isLimit
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.focusPointOf
import io.github.clacy44.creative.pipeline.template.plan.fit.ANCHOR_ZOOMS
import io.github.clacy44.creative.pipeline.template.plan.fit.AnchorReading
import io.github.clacy44.creative.pipeline.template.plan.fit.anchorPlaceOf
import io.github.clacy44.creative.pipeline.template.plan.fit.anchorReadings
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.render.draw.coverSource
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.drawnSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.hides
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.samplePoints
import io.github.clacy44.creative.pipeline.template.plan.fit.fitStoryRows
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The seeded brand's references with the fit of the words each gets: the story's law reads every one, once for the whole run of the class. */
private val footFits by lazy { wordsCases().filter { it.brand.id == "migasol" }.map { it to fitLawWords(it.given, it.meter()) } }

/** The recorded answer of the Strideon run whose story kept its photograph at the top and drew the plate over product 2 (job_3hj2gwxcf718, candidate 1). */
private const val RECORDED_ANSWER = "/layout-answers/strideon-diagonal-surge.json"

/** What the picture rules may find at the story, as kinds (the tall class holds the story and the 300 by 600 size). */
private val STORY_COVER_KINDS = setOf("COVER", "PLATE")

/**
 * The story's logo and the cover rule (story-logo.md), on the recorded Strideon answer with both its pictures located: the law's own readings of every
 * foot and top-crop candidate are printed, the judge is run on the plan as the studio runs it, and the guard's retry of the story alone is held to
 * its terms with fake corrections. The tests that name the plan as the studio ends it ([the judge keeps]) are the ones the story's logo corner turns on.
 */
@Tag("slow")
class StoryKeptTest {
    @TempDir
    lateinit var dir: Path

    private val brand: GalleryBrand = galleryBrands.first { it.id == "strideon" }
    private val formats: List<Format> = builtInFormats()
    private val story: Format = formats.first { it.id == "story" }

    /** The campaign's words, the market's language first (Germany). */
    private val copy: Map<String, CreativeContent> = linkedMapOf("de-DE" to brand.content(brand.productIds.first(), "de-DE"), "en" to brand.content(brand.productIds.first(), "en"))

    private val pictures: List<LabeledFacts> = strideon.mapIndexed { index, labeled -> LabeledFacts(labeled.label, "hero/" + brand.productIds[index], labeled.facts) }

    private fun answer(): DirectedAnswer {
        val text = Json.parseToJsonElement(checkNotNull(StoryKeptTest::class.java.getResource(RECORDED_ANSWER)) { "no recorded answer" }.readText())
            .jsonObject.getValue("answer").jsonPrimitive.content

        return assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(text)).value
    }

    /** The plan as the judge hands it to the fill: the recorded direction stamped bold and rich, expanded for a located scene, mended. */
    private fun givenPlan(tokens: BrandTokens = brand.tokens): AcceptedPlan {
        val recorded = answer()
        val stamped = recorded.direction.copy(style = Style.BOLD, density = Density.RICH, system = null)
        val campaign = DirectionCampaign(recorded.name, recorded.idea, PlanType.ORBIT, PictureKind.SCENE, roleColorsOf(tokens), true)
        val corrected = mendPlan(expandDirection(stamped, campaign).plan).plan

        return AcceptedPlan(corrected, assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "story-kept")).value)
    }

    private fun meter(): WordsMeter = lawWordsMeter(formats, copy, brand.tokens, exampleFonts, pictures)

    private fun AcceptedPlan.withStory(rows: Int?, atFoot: Boolean, crop: StoryCrop?): AcceptedPlan? {
        val changed = plan.copy(storyRows = rows, storyAtFoot = atFoot, storyCrop = crop)
        val built = (compilePlan(changed, template.id) as? PlanResult.Ok<Template>)?.value ?: return null

        return AcceptedPlan(changed, built).takeIf { built.story != null }
    }

    private fun fmt(value: Double) = "%.3f".format(value)

    private fun describe(label: String, plan: AcceptedPlan, readings: List<WordsReading>, limit: List<WordsReading>): String {
        val p = plan.plan
        val campaignLost = readings.flatMap { it.leftOut }.toSortedSet()
        val limitLost = limit.flatMap { it.leftOut }.toSortedSet()

        return "CAND $label rows=${p.storyRows} foot=${p.storyAtFoot} crop=${p.storyCrop} platform=${fmt(readings.maxOf { it.platform })} cut=${fmt(readings.maxOf { it.cut })} covered=${fmt(readings.maxOf { it.covered })} headline=${fmt(readings.minOf { it.headline })} leftOut=$campaignLost limitLeftOut=$limitLost"
    }

    /** Every window of the story at the foot and across the top, plain and with its best two crops, read as the law reads it. */
    private fun candidates(accepted: AcceptedPlan, meter: WordsMeter): List<Pair<AcceptedPlan, List<WordsReading>>> {
        val given = checkNotNull(derivedStoryRows(accepted.plan.layouts.tall))
        val safe = safeAreaOf(story)
        val height = story.height.toDouble()
        val out = mutableListOf<Pair<AcceptedPlan, List<WordsReading>>>()

        for (atFoot in listOf(true, false))
            for (rows in MAX_STORY_ROWS downTo given) {
                val window = Box(0.0, if (atFoot) height * (GRID - rows) / GRID else 0.0, story.width.toDouble(), height * rows / GRID)
                val crops = listOf<StoryCrop?>(null) + rankedStoryCrops(meter.pictures, window, height, safe.top, safe.bottom).take(2).map { it.crop }

                for (crop in crops) {
                    val plan = accepted.withStory(rows.takeIf { it != given }, atFoot, crop) ?: continue

                    out += plan to meter.read(plan.template, AspectClass.TALL).filter { it.story }
                }
            }

        return out
    }

    @Test
    fun `the law's candidates on the recorded Strideon answer are printed, and none is clear of the band and of the products at once`() {
        val meter = meter()
        val given = givenPlan()
        val lines = mutableListOf<String>()
        var clearOfBoth = 0

        for ((plan, read) in candidates(given, meter)) {
            val readings = read.filter { !it.isLimit }
            val limit = read.filter { it.isLimit }

            if (readings.isEmpty())
                continue

            val label = if (plan.plan.storyAtFoot) "foot" else "top"
            lines += describe(label, plan, readings, limit)

            if (readings.maxOf { it.platform } <= 0.02 && readings.maxOf { it.cut } <= 0.005 && readings.maxOf { it.covered } <= PICTURE_MAX_COVERED)
                clearOfBoth++
        }

        lines.forEach(::println)

        val fit = fitLawWords(given, meter)
        println("LAW chosen foot=${fit.accepted.plan.storyAtFoot} rows=${fit.accepted.plan.storyRows} crop=${fit.accepted.plan.storyCrop} note=${fit.story?.footNote}")

        assertTrue(lines.isNotEmpty(), "positive control: the candidates are read")
        assertTrue(lines.any { it.startsWith("CAND foot") } && lines.any { it.startsWith("CAND top") }, "positive control: foot and top candidates are both read")
        assertEquals(0, clearOfBoth, "the premise of story-logo.md: no candidate is clear of the band and of the products at once")
    }

    @Test
    fun `the law's fit of the words on the recorded answer takes this long (median of three, in ms)`() {
        val given = givenPlan()
        val times = List(3) {
            val started = System.nanoTime()
            fitLawWords(given, meter())

            (System.nanoTime() - started) / 1_000_000
        }.sorted()

        println("TIME fitLawWords strideon ms=$times median=${times[1]}")
        assertTrue(times.all { it > 0 })
    }

    /** [plan] as the directed judge judges it: once, and again with the family's banners for a class whose banner is refused (BannerFallback.kt). */
    private suspend fun judgedAsStudio(judging: StoryJudging, plan: LayoutPlan, id: String): Judged {
        suspend fun judged(of: LayoutPlan, made: List<Mend>) =
            judging.design.judge.judgePlan(judging.jobContext, judging.plan, 0, id, of, made, null, judging.look, true)

        val first = judged(plan, emptyList())

        if (first.accepted != null)
            return first

        val given = fallBackToFamilyBanners(plan, first.faults.map { ProofFault(it.shape, it.sentence) })

        return if (given.mends.isEmpty()) first else judged(given.plan, given.mends)
    }

    /** The picture rules' findings of [accepted] as the judge reads them: after the studio's fit of the windows. */
    private fun findingsOf(
        judging: StoryJudging,
        accepted: AcceptedPlan,
        tokens: BrandTokens = brand.tokens,
        facts: List<LabeledFacts> = pictures
    ) = judgePictures(judging.design, judging.plan, accepted, judging.look).accepted.let { fitted ->
        pictureFindings(fitted.template, judging.formats, judging.plan.context.marketContent, tokens, exampleFonts, facts)
    }

    @Test
    fun `the judge keeps the story the law chose, and the picture rules find no cover or plate at the story`() = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(brand.tokens, copy, pictures)
        val given = givenPlan()
        val law = fitLawWords(given, meter()).accepted.plan
        val judged = judgedAsStudio(judging, given.plan, "story-kept")
        val accepted = assertNotNull(judged.accepted, "the plan is accepted: ${judged.problems}")
        val found = findingsOf(judging, accepted).map { it.shape to it.kind.name }

        println("JUDGED foot=${accepted.plan.storyAtFoot} rows=${accepted.plan.storyRows} crop=${accepted.plan.storyCrop} law foot=${law.storyAtFoot} rows=${law.storyRows} crop=${law.storyCrop}")
        println("JUDGED findings=$found mends=${judged.mends.map { it.sentence.take(90) }}")

        assertEquals(
            listOf(law.storyRows, law.storyAtFoot, law.storyCrop, law.storyLogoScale),
            listOf(accepted.plan.storyRows, accepted.plan.storyAtFoot, accepted.plan.storyCrop, accepted.plan.storyLogoScale),
            "the judge's accepted plan carries the story the law chose: rows, foot, crop with its anchor, logo scale"
        )
        assertNotNull(accepted.plan.storyCrop?.anchorX, "positive control: the law chose an exact anchor on this answer")
        assertEquals(emptyList(), found.filter { (shape, kind) -> shape == AspectClass.TALL && kind in STORY_COVER_KINDS }, "no cover and no plate at the story")
    }

    @Test
    fun `the plan as it was is judged once for the whole fill and the story's retry together`() = runBlocking {
        val case = storyCase()
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(case.brand.tokens, case.copy, case.pictures)
        val storyOnly = fitLawStory(case.given, case.meter()).asFilled()
        val (broken, _) = assertNotNull(firstNewKind(judging, case, case.given, AspectClass.SQUARE, squareVariants(case.given)))
        var judgedAsWritten = 0
        judging.design.corrections = Corrections(
            lawWords = { _, _ -> filledOf(broken, AspectClass.SQUARE) },
            lawStory = { _, _ -> storyOnly },
            fullClear = noClear,
            fit = { accepted, formats, content, tokens, fonts, facts ->
                if (accepted.plan == case.given.plan)
                    judgedAsWritten++

                fitPlan(accepted, formats, content, tokens, fonts, facts)
            }
        )

        assertNotNull(filledJudgment(judging.design, judging.plan, case.given, judging.look, null, emptyList(), true), "positive control: the story alone is kept")
        assertEquals(1, judgedAsWritten, "the plan as it was is fitted and judged once, for the whole fill and for the retry")
    }

    /** The same answer, judged: which refusal acts is printed, not asserted (the diagnostic of story-logo.md). */
    @Test
    fun `the diagnostic prints which refusal acts on the recorded answer`() = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(brand.tokens, copy, pictures)
        val given = givenPlan()
        val meter = meter()
        val before = findingsOf(judging, given).map { it.shape to it.kind.name }.toSet()

        val whole = fitLawWords(given, meter).asFilled()
        val alone = fitLawStory(given, meter).asFilled()

        for ((name, filled) in listOf("whole" to whole, "story" to alone)) {
            val after = runCatching { findingsOf(judging, filled.accepted).map { it.shape to it.kind.name }.toSet() }
            val p = filled.accepted.plan

            println("DIAG $name story=(${p.storyAtFoot},${p.storyRows},${p.storyCrop}) before=$before after=${after.getOrElse { "threw " + it::class.simpleName }}")
            println("DIAG $name new=${after.getOrNull()?.minus(before)} mends=${filled.mends.size}")
        }

        val filled = filledJudgment(judging.design, judging.plan, given, judging.look, null, emptyList(), true)

        println("DIAG filledJudgment=${if (filled == null) "null" else "kept foot=${filled.judgment.accepted.plan.storyAtFoot}"}")
    }


    /**
     * A reference of the seeded brand whose story the law moves off the side and the crop the tall layout gives it: laid at the foot, or, for a product's cut-out over its backdrop, stood at the top with the backdrop
     * drawn to its own lower edge (a story that keeps its headline's size there, or sets it at no less than the foot does). The case taken is one whose note is the foot's own, else the first that moves. A story the law
     * did not move is no case: the guard's retry and the judge's keeping of the law's story are about a story the law decided.
     */
    private fun storyCase(): WordsCase {
        val moved = footFits.filter { (_, fit) -> fit.story?.atFoot == true || fit.story?.footNote?.startsWith(STORY_SPLIT_TOP_STEM) == true }
        println("MOVED CASES " + moved.map { it.first.name + " " + it.second.story?.footNote })

        return (moved.firstOrNull { (_, fit) -> fit.story?.footNote == STORY_AT_FOOT_NOTE } ?: moved.first()).first
    }

    /** True when the story of [plan] is not the one the tall layout gives: at the foot, or at an exact anchor of its own crop. */
    private fun moved(plan: LayoutPlan): Boolean = plan.storyAtFoot || plan.storyCrop != null

    private fun kindsOf(judging: StoryJudging, accepted: AcceptedPlan, case: WordsCase) =
        findingsOf(judging, accepted, case.brand.tokens, case.pictures).map { it.shape to it.kind.name }.toSet()

    @Test
    fun `a story the law proved clean keeps its fields through the judge`() = runBlocking {
        val case = storyCase()
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(case.brand.tokens, case.copy, case.pictures)
        val law = fitLawWords(case.given, case.meter()).accepted.plan
        val judged = judgedAsStudio(judging, case.given.plan, "story-control")
        val accepted = assertNotNull(judged.accepted, "the plan is accepted: ${judged.problems}").plan

        assertTrue(moved(law), "positive control: the law moved the story off the tall layout's own side or crop")
        assertEquals(Triple(law.storyRows, law.storyAtFoot, law.storyCrop), Triple(accepted.storyRows, accepted.storyAtFoot, accepted.storyCrop))
    }

    /** The first of [variants] whose findings hold a kind at [shape] that [base] has none of, with that kind; null when none does. */
    private fun firstNewKind(judging: StoryJudging, case: WordsCase, base: AcceptedPlan, shape: AspectClass, variants: Sequence<AcceptedPlan?>): Pair<AcceptedPlan, String>? {
        val known = kindsOf(judging, base, case)

        for (variant in variants.filterNotNull()) {
            val added = kindsOf(judging, variant, case).filter { it.first == shape && it !in known }

            if (added.isNotEmpty())
                return variant to added.first().second
        }

        return null
    }

    /** [plan] with every size laid anew as [AcceptedPlan] of the plan [change] makes of it, or null when the plan does not compile. */
    private fun AcceptedPlan.changed(change: (LayoutPlan) -> LayoutPlan): AcceptedPlan? {
        val next = change(plan)
        val built = (compilePlan(next, template.id) as? PlanResult.Ok<Template>)?.value ?: return null

        return AcceptedPlan(next, built)
    }

    private fun squareVariants(plan: AcceptedPlan): Sequence<AcceptedPlan?> = LogoCorner.entries.asSequence().flatMap { corner ->
        LogoSize.entries.asSequence().map { size ->
            plan.changed { it.copy(layouts = it.layouts.copy(square = it.layouts.square.copy(logo = PlanLogo(corner, size)))) }
        }
    }

    private fun tallStoryVariants(plan: AcceptedPlan): Sequence<AcceptedPlan?> = PictureFocus.entries.asSequence().flatMap { focus ->
        listOf(100, 130, 160, 200, 300).asSequence().map { zoom -> plan.changed { it.copy(storyCrop = StoryCrop(focus, zoom)) } }
    }

    private fun filledOf(accepted: AcceptedPlan, shape: AspectClass) = FilledPlan(accepted, listOf(shape), listOf(Mend(shape, MendKind.FILL, "A fake fill.")), emptyList())

    private val noClear: (AcceptedPlan, List<Format>, CreativeContent, BrandTokens, FontRegistry, List<LabeledFacts>) -> FilledPlan =
        { accepted, _, _, _, _, _ -> FilledPlan(accepted, emptyList(), emptyList(), emptyList()) }

    @Test
    fun `a fill the guard turns away is tried again with the story alone, which keeps the story and drops the cells`() = runBlocking {
        val case = storyCase()
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(case.brand.tokens, case.copy, case.pictures)
        val storyOnly = fitLawStory(case.given, case.meter()).asFilled()
        val (broken, kind) = assertNotNull(
            firstNewKind(judging, case, case.given, AspectClass.SQUARE, squareVariants(case.given)),
            "positive control: some corner or size of the square's logo adds a kind of fault there"
        )
        val whole = filledOf(broken.changed { it.copy(storyRows = storyOnly.accepted.plan.storyRows, storyAtFoot = storyOnly.accepted.plan.storyAtFoot, storyCrop = storyOnly.accepted.plan.storyCrop) } ?: broken, AspectClass.SQUARE)
        judging.design.corrections = Corrections(lawWords = { _, _ -> whole }, lawStory = { _, _ -> storyOnly }, fullClear = noClear)

        val kept = assertNotNull(filledJudgment(judging.design, judging.plan, case.given, judging.look, null, emptyList(), true), "the story alone is kept (the whole fill added SQUARE $kind)")
        val plan = kept.judgment.accepted.plan

        assertTrue(moved(storyOnly.accepted.plan), "positive control: the story alone moves the photograph off the tall layout's own side or crop")
        assertEquals(storyOnly.accepted.plan.storyAtFoot to storyOnly.accepted.plan.storyRows, plan.storyAtFoot to plan.storyRows)
        assertEquals(case.given.plan.layouts.square, plan.layouts.square, "the cells the whole fill added are dropped")
    }

    @Test
    fun `a story alone whose own plan adds a kind of fault is refused, and the plan stays as written`() = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(brand.tokens, copy, pictures)
        val given = givenPlan()
        // The build seats the logo's plate clear of the product by its own means, so the foot the law once chose here no longer puts the plate over product 2: the story that adds a fault is found among the crops.
        val known = findingsOf(judging, given).map { it.shape to it.kind.name }.toSet()
        val found = tallStoryVariants(given).filterNotNull().firstNotNullOfOrNull { variant ->
            val new = findingsOf(judging, variant).map { it.shape to it.kind.name }.toSet() - known

            new.takeIf { set -> set.any { it.first == AspectClass.TALL } }?.let { variant to it }
        }
        val (worse, added) = assertNotNull(found, "positive control: some crop of the story alone adds a kind of fault at the tall class")
        judging.design.corrections = Corrections(lawWords = { _, _ -> filledOf(worse, AspectClass.TALL) }, lawStory = { _, _ -> filledOf(worse, AspectClass.TALL) }, fullClear = noClear)

        println("NEGATIVE the story alone adds $added")
        assertTrue(added.any { it.first == AspectClass.TALL }, "positive control: the story alone adds a kind of fault at the tall class: $added")
        assertEquals(null, filledJudgment(judging.design, judging.plan, given, judging.look, null, emptyList(), true), "the story alone is refused, and the plan stays as written")
    }

    /** The layers over the picture, and the boxes of the badge, of the story drawn by [plan] in [locale], as one build of it shows them. */
    private fun coversOf(plan: AcceptedPlan, locale: String): Pair<List<Layer>, List<Box>> {
        val content = copy.getValue(locale).heroedBy(pictures.first())
        val built = assertIs<BuildResult.Built>(buildDocument(plan.template, story, content, brand.tokens, exampleFonts))
        val window = checkNotNull(heroWindowOf(built.document, AspectClass.TALL, "story", layoutArtboardOf(plan.template, story)))
        val badges = built.document.layers.filterIsInstance<Layer.Badge>().map { layerBox(it) }

        return window.over to badges
    }

    private data class Variant(val label: String, val scale: Double, val pad: Double?, val dropBadge: Boolean)

    /**
     * [layers] with the logo drawn [scale] times its size from the same corner and its plate round it: [pad] px all round when it is given, else the margin the engine lays (0.45 of the logo's height
     * across and 0.3 up); every other layer as it is.
     */
    private fun scaledLogos(layers: List<Layer>, scale: Double, pad: Double?): List<Layer> {
        if (scale == 1.0)
            return layers

        return layers.map { layer ->
            val logo = layers.filterIsInstance<Layer.Logo>().firstOrNull { it.slot == "logo" && it.id == "logo" }
            val width = (logo?.width ?: 0.0) * scale
            val height = (logo?.height ?: 0.0) * scale

            when {
                layer is Layer.Logo && layer.slot == "logo" -> layer.copy(width = width, height = height)
                layer is Layer.Shape && layer.slot == "logo-plate" && logo != null -> {
                    val across = pad ?: (0.45 * height)
                    val up = pad ?: (0.3 * height)

                    layer.copy(x = logo.x - across, y = logo.y - up, width = width + 2 * across, height = height + 2 * up)
                }
                else -> layer
            }
        }
    }

    /** The anchors of the top window at the given rows and at one more, over the zooms the law may use, with the story's logo at its size and 0.8 of it. */
    @Test
    fun `the anchor table prints, for each rows and zoom, the anchors that are clean for both pictures or the nearest miss`() {
        val given = givenPlan()
        val rows = checkNotNull(derivedStoryRows(given.plan.layouts.tall))
        val picture = checkNotNull(given.plan.layouts.tall.picture)
        val focus = focusPointOf(picture.focus)
        val logo = given.plan.layouts.tall.logo
        val fmtR = { r: AnchorReading -> "(${fmt(r.focusX)},${fmt(r.focusY)}) whole=${r.whole} seam=${r.seam} platform=${fmt(r.platform)} covered=${fmt(r.covered)}" }
        val score = { it: AnchorReading -> (if (it.whole) 0.0 else 10.0) + (if (it.seam == false) 5.0 else 0.0) + it.platform + it.covered }

        println("ANCHOR the tall layout's logo is ${logo.size} at ${logo.place}, the picture's focus is ${picture.focus} = $focus")

        for (count in listOf(rows, rows + 1)) {
            for ((label, scale, pad, dropBadge) in listOf(
                Variant("regular", 1.0, null, false),
                Variant("0.8 with its plate in proportion", 0.8, 0.0, false),
                Variant("0.8 with the plate at 2 px", 0.8, 2.0, false),
                Variant("regular, no badge", 1.0, null, true),
                Variant("0.8 with the plate at 2 px, no badge", 0.8, 2.0, true)
            )) {
                val plan = checkNotNull(given.withStory(count.takeIf { it != rows }, false, null))
                val covers = brand.locales.map { coversOf(plan, it) }
                val over = scaledLogos(covers.flatMap { it.first }, scale, if (pad == 0.0) null else pad).filter { !dropBadge || it.slot != "badge" }
                val badges = if (dropBadge) emptyList() else covers.flatMap { it.second }
                val place = checkNotNull(anchorPlaceOf(plan.template, story, over))
                val box = { slot: String -> over.firstOrNull { it.slot == slot }?.let { layerBox(it) } }

                println("ANCHOR rows=$count logo=$label window=${place.window.height} plate=${box("logo-plate")} logoBox=${box("logo")} badge=${box("badge")}")

                for (zoom in ANCHOR_ZOOMS) {
                    val readings = anchorReadings(pictures, place, zoom, focus)
                    val clean = readings.filter { it.clean }

                    if (clean.isNotEmpty()) {
                        println("ANCHOR rows=$count logo=$label zoom=$zoom clean ${clean.size}: " + clean.take(4).joinToString("; ") { fmtR(it) })
                        continue
                    }

                    val fine = anchorReadings(pictures, place, zoom, focus, 0.01)
                    val fineClean = fine.filter { it.clean }
                    val best = fine.minBy(score)
                    println("ANCHOR rows=$count logo=$label zoom=$zoom NONE at 0.05; step 0.01: clean ${fineClean.size}" + (fineClean.firstOrNull()?.let { " first " + fmtR(it) } ?: "; nearest miss " + fmtR(best)))

                    val seamed = fine.filter { it.seam != null }
                    println("ANCHOR   anchors that pass the band and the cover before the seam: ${seamed.size}, the builder keeps ${seamed.count { it.seam == true }}; e.g. ${seamed.take(3).joinToString("; ") { fmtR(it) }}")

                    val drawn = pictures.map { p ->
                        val f = p.facts
                        drawnSubject(f, checkNotNull(f.subject), place.window, coverSource(f.width.toDouble(), f.height.toDouble(), place.window, Crop(best.focusX, best.focusY, zoom / 100.0)))
                    }
                    drawn.forEachIndexed { i, drawnBox ->
                        val points = samplePoints(drawnBox)
                        val shares = place.over.map { layer -> layer.slot to points.count { hides(layer, it) }.toDouble() / points.size }.filter { it.second > 0.0 }.distinct()

                        println("ANCHOR   at the miss, product ${i + 1} drawn $drawnBox covered by $shares")
                    }
                }
            }
        }
    }

    @Test
    fun `the law sets the recorded answer's story at an exact anchor with the logo as drawn, and the meter reads it clean for both pictures`() {
        val given = givenPlan()
        val meter = meter()
        val choice = assertNotNull(fitStoryRows(given, meter))
        val plan = choice.accepted.plan
        val read = meter.read(choice.accepted.template, AspectClass.TALL).filter { reading -> reading.story }

        println("CHOICE rows=${plan.storyRows} crop=${plan.storyCrop} logoScale=${plan.storyLogoScale} note=${choice.line.footNote} meterNote=${choice.line.meterNote}")
        read.forEach { println("CHOICE ${it.key} headline=${fmt(it.headline)} platform=${fmt(it.platform)} cut=${fmt(it.cut)} coveredAll=${fmt(it.coveredAll)} leftOut=${it.leftOut}") }

        assertEquals(false, plan.storyAtFoot)
        assertNotNull(plan.storyCrop?.anchorX)
        assertEquals(null, plan.storyLogoScale, "the build seats the logo's plate clear of the product by its own means, so the regular logo has a clean anchor and the smaller one is not needed")
        assertTrue(choice.line.footNote?.contains(STORY_PLATE_NEAR_CLAUSE) != true, "no sentence says the plate stands near the product")
        assertTrue(read.isNotEmpty() && read.all { it.platform <= 0.02 && it.cut <= 0.005 && it.coveredAll <= 0.05 }, "every picture whole, clear of the bands, covered by 5 percent or less")
        assertEquals(emptySet(), read.filter { !it.isLimit }.flatMap { it.leftOut }.toSet(), "the campaign's copy loses nothing")
    }

    @Test
    fun `the builder draws an exact anchor as given, and a crop without one is built as before`() {
        val given = givenPlan()
        val plan = checkNotNull(given.withStory(5, false, StoryCrop(PictureFocus.CENTER, 100, 0.5, 0.4)))
        // The second product stands closer to the seam than the builder's rule allows at this anchor, so the builder would move it were the crop not exact.
        val content = copy.getValue("en").heroedBy(pictures[1])
        val cropOf = { template: Template ->
            val built = assertIs<BuildResult.Built>(buildDocument(template, story, content, brand.tokens, exampleFonts))

            built.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }.crop
        }
        val unmeasured = plan.template.copy(story = plan.template.story?.copy(hero = plan.template.story?.hero?.copy(exact = false)))

        assertEquals(0.5 to 0.4, cropOf(plan.template).let { it.focusX to it.focusY }, "the anchor is the layer's own focus")
        assertTrue(cropOf(unmeasured).let { it.focusX to it.focusY } != (0.5 to 0.4), "control: the same focus not marked exact is moved clear of the seam by the builder")
        assertTrue("\"exact\"" !in Json.encodeToString(Template.serializer(), checkNotNull(given.withStory(5, false, null)).template), "a plan without an anchor builds a template with no new key")
    }
}
