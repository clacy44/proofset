package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordsGroundProblems
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.judgedFaults
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measuredShapes
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val UNJUDGED = "a finding the judged build does not have"

private const val LEGAL_WORD = "words, legal gap, left out, squeezed, pictures or layers"

private val strideonTokens = galleryBrands.first { it.id == "strideon" }.tokens

private fun CreativeDocument.hero(): Layer.Image? = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" && it.visible }

private fun CreativeDocument.logoBox(): Box? = layers.firstOrNull { it is Layer.Logo }?.let { Box(it.x, it.y, it.width, it.height) }

private fun CreativeDocument.legalY(): Double? = layers.firstOrNull { it.slot == "legal" }?.y

private fun CreativeDocument.buttonY(): Double? = layers.firstOrNull { it is Layer.Cta }?.y

/** [this] with its legal line moved to stand [gap] px under its button, or null where it has no legal line or no button. */
private fun CreativeDocument.withLegalGap(gap: Double): CreativeDocument? {
    val button = layers.firstOrNull { it is Layer.Cta } ?: return null
    val legal = layers.firstOrNull { it.slot == "legal" } as? Layer.Text ?: return null

    return copy(layers = layers.map { if (it === legal) legal.copy(y = button.y + button.height + gap) else it })
}

private fun CreativeDocument.legalOffset(): Double? {
    val button = layers.firstOrNull { it is Layer.Cta } ?: return null
    val legal = layers.firstOrNull { it.slot == "legal" } ?: return null

    return legal.y - (button.y + button.height)
}

private fun FinishCase.endsOnOneWord(document: CreativeDocument): Boolean {
    val sub = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "subheadline" } ?: return false

    return endsOnOneWord(sub, measureLayer(sub, context).text?.lineWidths.orEmpty(), context)
}

/**
 * The finish is admitted by the judges (the picture rules judge the five shapes a plan writes, and the wide and the strip only where it
 * writes them). A trial replaces the document it stands for only when its findings are among those of the document the judges read
 * ([judgedFaults]) and it moved what its sentence names; the sentences that tell a person what the finish changed are written only
 * where that holds.
 */
class FinishJudgedTest {
    private val live = finishCases(finishTemplates().take(3))
    private val everyDesign = finishCases(finishTemplates()) + finishCases(finishTemplates(), limit = true)

    private fun refusalOf(case: FinishCase, trial: CreativeDocument): String? =
        finishRefusal(
            case.template,
            case.judged,
            judgedFaults(case.template, case.format, case.content, case.judged, case.context),
            case.judged,
            trial,
            case.content,
            case.format,
            case.context
        )

    private fun finishedOf(case: FinishCase): CreativeDocument =
        (buildDocumentFinished(case.template, case.format, case.content, strideonTokens, exampleFonts) as BuildResult.Built).document

    @Test
    fun `a trial whose plate lies across the edge of the picture's window is refused by the judges' finding`() {
        var found = 0

        for (case in live.filter { layoutClassOf(it.template, it.format) in measuredShapes(it.template) }) {
            val trial = plateAcrossWindow(case) ?: continue
            found++

            val refusal = refusalOf(case, trial)
            assertTrue(refusal?.startsWith(UNJUDGED) == true && "logo plate" in refusal, "${case.where}: $refusal")
        }

        println("FINISH-JUDGED plates across a window: $found")
        assertTrue(found > 0, "positive control: a plate is moved across a window's edge at $found sizes")
    }

    @Test
    fun `a trial that moves the words over a product is refused for the cover, which the comparison of the plate and the logo could not see`() {
        var found = 0

        for (case in live) {
            val trial = eyebrowOverProduct(case) ?: continue
            found++

            assertTrue(coverGrew(case.judged, trial, case.content, case.format, case.template), "${case.where}: the cover grew")
            assertEquals("product cover", refusalOf(case, trial), case.where)
        }

        println("FINISH-JUDGED eyebrows over a product: $found")
        assertTrue(found > 0, "positive control: an eyebrow is moved over the product at $found sizes")
    }

    @Test
    fun `a trial that turns or levels the headline is refused as a turned line, though no size of any line changed`() {
        var turned = 0

        for (case in live) {
            val trial = headlineTurned(case) ?: continue
            val sameSizes = case.judged.layers.filterIsInstance<Layer.Text>().map { it.fontSize to it.height } ==
                trial.layers.filterIsInstance<Layer.Text>().map { it.fontSize to it.height }
            turned++

            assertTrue(sameSizes, "${case.where}: positive control: the trial changes no size")
            assertEquals("a turned line", refusalOf(case, trial), case.where)
        }

        assertTrue(turned >= 20, "positive control: $turned headlines were turned")
    }

    @Test
    fun `a room trial that moved no logo and a gap trial that moved no word are not kept, and tell nothing`() {
        var roomSizes = 0
        var gapSizes = 0

        for (case in everyDesign.filter { it.template.directed }) {
            val lopsided = isLopsided(case.judged) && !sharesEdgeWithWords(case.judged)
            val near = isNearWords(case.judged)

            if (!lopsided && !near)
                continue

            val result = finishDecided(
                case.template, case.first, BuildOptions(), case.content, case.format, case.context,
                build = { case.first }
            )
            val notes = (result as BuildResult.Built).document.origin?.plateNote.orEmpty()

            if (lopsided) {
                roomSizes++
                assertTrue(PLATE_ROOM_NOTE !in notes, "${case.where}: a room that moved no logo is told")
            }

            if (near) {
                gapSizes++
                assertTrue(PLATE_GAP_NOTE !in notes, "${case.where}: a gap that moved no word is told")
            }
        }

        println("FINISH-JUDGED lopsided with no shared edge: $roomSizes, near words: $gapSizes")
        assertTrue(roomSizes > 0, "positive control: $roomSizes sizes are lopsided with no edge shared with the words")
    }

    @Test
    fun `every sentence of the finish is true of the document it was written for, at every size of the three designs`() {
        var legal = 0
        var button = 0
        var sub = 0
        var room = 0
        var gap = 0
        var facts = 0

        for (case in everyDesign.filter { it.name in liveFinishDesigns }) {
            val finished = finishedOf(case)
            val origin = checkNotNull(finished.origin)
            val told = origin.polishNote.orEmpty()
            val plate = origin.plateNote.orEmpty()
            val gapGrew = (finished.legalOffset() ?: 0.0) - (case.judged.legalOffset() ?: 0.0) > 0.5
            val legalFact = gapGrew && (finished.legalY() ?: 0.0) > (case.judged.legalY() ?: 0.0) + 0.5
            val buttonFact = gapGrew && (case.judged.buttonY() ?: 0.0) - (finished.buttonY() ?: 0.0) > 0.5
            val subFact = case.endsOnOneWord(case.judged) && !case.endsOnOneWord(finished)
            val moved = case.judged.logoBox()?.let { was ->
                finished.logoBox()?.let { now -> abs(now.x - was.x) > SAME || abs(now.y - was.y) > SAME }
            } == true
            val wordsDiffer = finished.layers.filter { it.slot in wordSlots }.any { layer ->
                case.judged.layers.firstOrNull { it.id == layer.id }
                    ?.let { abs(it.x - layer.x) > SAME || abs(it.y - layer.y) > SAME } != false
            }

            assertEquals(legalFact, POLISH_LEGAL_NOTE in told, "${case.where}: the legal line's sentence")
            assertEquals(buttonFact, POLISH_BUTTON_NOTE in told, "${case.where}: the button's sentence")
            assertEquals(subFact, POLISH_SUB_NOTE in told, "${case.where}: the subheadline's sentence")
            assertEquals(moved, PLATE_ROOM_NOTE in plate, "${case.where}: the room's sentence")

            if (PLATE_GAP_NOTE in plate)
                assertTrue(wordsDiffer, "${case.where}: the gap's sentence")

            if (legalFact)
                legal++

            if (buttonFact)
                button++

            if (subFact)
                sub++

            if (moved)
                room++

            if (PLATE_GAP_NOTE in plate)
                gap++

            if (legalFact || buttonFact || subFact || moved)
                facts++
        }

        println("FINISH-JUDGED sentences: legal=$legal button=$button subheadline=$sub room=$room gap=$gap")
        assertTrue(facts > 0, "positive control: $facts sizes told something the finish changed")
    }

    @Test
    fun `what the judges find in a finished document is among what they find in the first build, and its picture is the judged one, at every size of the seven designs with both copies`() {
        var cases = 0
        var rooms = 0
        var gaps = 0
        var polishes = 0

        for (case in everyDesign) {
            val finished = finishedOf(case)
            val faults = judgedFaults(case.template, case.format, case.content, finished, case.context)
            // The first build of the finish is the one the room decides ([roomyDecided]): a written wide banner or skyscraper is drawn with its photograph's room where that is admitted, and that is the build the finish judges.
            val first = roomyDecided(case.template, case.format, case.content, strideonTokens, exampleFonts, BuildOptions(), roomy = true).first as BuildResult.Built
            val room = plateAsDrawn(case.template, first.document, case.content)
            val judged = judgedFaults(case.template, case.format, case.content, room, case.context)

            assertTrue(judged.containsAll(faults), "${case.where}: the finished document has a finding the judged one lacks: ${faults - judged}")

            if (room.hero() != null)
                assertEquals(room.hero()?.crop, finished.hero()?.crop, "${case.where}: the picture is the judged one")

            cases++

            if (PLATE_ROOM_NOTE in finished.origin?.plateNote.orEmpty())
                rooms++

            if (PLATE_GAP_NOTE in finished.origin?.plateNote.orEmpty())
                gaps++

            if (finished.origin?.polishNote != null)
                polishes++
        }

        println("FINISH-JUDGED sizes=$cases kept: room=$rooms gap=$gaps polish=$polishes")
        assertTrue(rooms + gaps + polishes > 0, "positive control: $rooms rooms, $gaps gaps and $polishes polishes were kept")
    }

    @Test
    fun `a size costs at most three builds of the finish at any size of the seven designs with both copies`() {
        var most = 0
        var sizes = 0

        for (case in everyDesign) {
            var calls = 0
            val crop = closerDrawn(case.first.document)
            val build = { asked: BuildOptions ->
                calls++
                val trial = tiltDecided(case.template, case.format, case.content, strideonTokens, exampleFonts, asked.withoutCloser())

                if (crop == null) trial else closerCarried(case.template, case.format, case.content, trial, crop, asked.counts)
            }

            finishDecided(case.template, case.first, BuildOptions(), case.content, case.format, case.context, build)
            assertTrue(calls <= 3, "${case.where}: the finish asked for $calls builds")
            most = max(most, calls)
            sizes++
        }

        println("FINISH-JUDGED sizes=$sizes most builds asked at one size=$most")
        assertTrue(most > 0, "positive control: some size asked for a trial")
    }

    @Test
    fun `a legal line set in the flat color under it is a finding the judged build does not have, and the judges name it`() {
        var found = 0

        for (case in everyDesign) {
            val legal = case.judged.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "legal" } ?: continue
            val at = case.judged.layers.indexOf(legal)
            val under = case.judged.layers.take(at).filterIsInstance<Layer.Shape>().lastOrNull {
                it.visible && it.fill is Fill.Solid && it.x <= legal.x + legal.width / 2 && it.x + it.width >= legal.x + legal.width / 2 &&
                    it.y <= legal.y + legal.height / 2 && it.y + it.height >= legal.y + legal.height / 2
            } ?: continue
            val color = (checkNotNull(under.fill) as Fill.Solid).color
            val trial = case.judged.copy(layers = case.judged.layers.map { if (it === legal) legal.copy(color = color) else it })
            val shape = layoutClassOf(case.template, case.format)

            if (wordsGroundProblems(trial, case.context, shape).size <= wordsGroundProblems(case.judged, case.context, shape).size)
                continue

            found++
            val refusal = refusalOf(case, trial)
            assertTrue(refusal?.startsWith(UNJUDGED) == true && "legal" in refusal, "${case.where}: $refusal")
        }

        println("FINISH-JUDGED legal lines on their own color: $found")
        assertTrue(found > 0, "positive control: the words' ground grows at $found sizes")
    }

    @Test
    fun `a trial that brings the legal line nearer the button but keeps it more than the floor under it is not refused for the gap, and one that brings it under the floor is`() {
        var admitted = 0
        var refused = 0

        for (case in everyDesign) {
            val reference = judgedFaults(case.template, case.format, case.content, case.judged, case.context)
            val wide = case.judged.withLegalGap(26.0) ?: continue
            val narrowed = case.judged.withLegalGap(23.0) ?: continue
            val under = case.judged.withLegalGap(12.0) ?: continue
            val tight = case.judged.withLegalGap(8.0) ?: continue

            val nearer = finishRefusal(case.template, case.judged, reference, wide, narrowed, case.content, case.format, case.context)
            assertTrue(nearer != LEGAL_WORD, "${case.where}: a gap from 26 px to 23 px is admitted: $nearer")
            admitted++

            val below = finishRefusal(case.template, case.judged, reference, under, tight, case.content, case.format, case.context)
            assertEquals(LEGAL_WORD, below, "${case.where}: a gap from 12 px to 8 px is refused")
            refused++
        }

        println("FINISH-JUDGED T4.9 legal gaps: admitted=$admitted refused=$refused")
        assertTrue(admitted > 0 && refused > 0, "positive control: a legal line and a button at $admitted sizes")
    }
}
