package io.github.clacy44.creative.pipeline.template.plan.proof

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.draw.wordsFit
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.EYEBROW_SMALL_REASON
import io.github.clacy44.creative.pipeline.template.layout.NO_ROOM_REASON
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.overlapProblems
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordsGroundProblems
import io.github.clacy44.creative.pipeline.template.layout.plateAsDrawn
import io.github.clacy44.creative.pipeline.template.layout.seam.isMovedStroke
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.firstOfEachShape
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.writesBanner
import io.github.clacy44.creative.pipeline.template.plan.rules.tintGroundProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.plan.variety.SizePrint
import io.github.clacy44.creative.pipeline.template.plan.variety.sizePrintOf
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * At most [MAX_PROOF_NOTES] of the proof's [notes], picked one shape at a time ([firstOfEachShape], each note names its
 * shape in its place: "(square, en, limit copy)") and kept in their own order, so that the several sizes of one shape
 * (the story is a square size) do not hide the notes of the shapes that follow them.
 */
private fun notesOf(notes: List<String>, most: Int = MAX_PROOF_NOTES): List<String> =
    firstOfEachShape(
        notes,
        { note -> AspectClass.entries.firstOrNull { "(${it.word}," in note } ?: AspectClass.SQUARE },
        most.coerceAtLeast(0)
    )

/** The most notes a proof keeps, the sentences about what a design leaves out at some sizes (one a reason) among them; [PlanProof.dropped] and [PlanProof.squeezed] count all of them. */
const val MAX_PROOF_NOTES = 10

/** The notes of its own builds that a proof keeps at least, beside what is told once for the design, when the builds have so many. */
internal const val MIN_BUILD_NOTES = 3

/**
 * The notes of a proof, never more than [MAX_PROOF_NOTES]: what is told once for the design ([once], already in the order of its worth, the first being what a person must act on first), then the notes of its builds ([builds], chosen
 * round-robin by shape). The builds keep at least [MIN_BUILD_NOTES] places (fewer only when they have fewer notes), so that a design with many sentences told once cannot crowd out every squeeze and every left-out item; what [once] has
 * beyond the rest of the room is cut from its end and counted in one last sentence, which takes a place of its own.
 */
internal fun proofNotes(once: List<String>, builds: List<String>): List<String> {
    val room = MAX_PROOF_NOTES - builds.size.coerceAtMost(MIN_BUILD_NOTES)

    if (once.size <= room)
        return once + notesOf(builds, MAX_PROOF_NOTES - once.size)

    val kept = once.take(room - 1)
    val cut = once.size - kept.size

    return kept + "And $cut more sentences told once for the design are not shown here." + notesOf(builds, MAX_PROOF_NOTES - room)
}

private const val TIMES = "\u00D7"

/** What the proof says when a headline's accent word kept its line's face (MendKind.ACCENT_FACE_DROPPED). */
private const val ACCENT_FACE_DROPPED = "the accent word is set in the headline's own face, because its second face cannot set that word"

/**
 * What a proof is run against: one campaign as the pipeline sees it. [copy] holds the words of the campaign's first
 * product for each of [locales], with the located product of its single photograph ([CreativeContent.heroSubject]) where there is one, so that
 * the plate the proof reads is cut back from the product the creatives place; [customFormats] are the campaign's own sizes, proved besides the
 * seventeen presets.
 */
class ProofCampaign(
    val tokens: BrandTokens,
    val fonts: FontRegistry,
    val locales: List<String>,
    val customFormats: List<Format>,
    val copy: Map<String, CreativeContent>
)

/**
 * What a proof found. [problems] are sentences in the form "<format name> <w>x<h> (<shape>, <languages>,
 * <campaign|limit|campaign and limit> copy): <slot>: <reason>" and the layout is refused when there is one. Every size,
 * language and copy case is built, so the list is whole: a fault that differs between two builds only by language or
 * copy case is one sentence, naming each. [faults] are the same sentences, each filed under the shape of the plan that
 * has to mend it (the wide and strip sizes the family draws take the landscape layout's colors, so theirs are filed under
 * landscape; a wide or strip the plan wrote is filed under its own shape, which the fallback to the family banner reads).
 * [notes] (at most [MAX_PROOF_NOTES]) say what the layout leaves out or squeezes, and, in the wide and strip classes that
 * the family draws in a plan's template, where the words lack the contrast they need against the ground under them; they
 * are not failures. [engineErrors]
 * are the exceptions the engine threw, for a log and never for a person: each problem sentence says only that the
 * engine stopped. [campaignDropped] and [campaignSqueezed] count, of [dropped] and [squeezed], only the items left out
 * or squeezed with the campaign's own words (not the copy at the limits): what the person will see. They are for
 * choosing between candidates that passed, which all faced the same limit copy. [mends] are the corrections the builds
 * themselves made, one for each shape they were made in: a word accent whose second face could not set the word kept
 * the headline's face (MendKind.ACCENT_FACE_DROPPED); each is also a note. [prints] are how the design is arranged at each of the preset sizes, by the size's id, taken from
 * the build with the campaign's own copy in the first language ([sizePrintOf]); empty for a proof that did not take them.
 */
class PlanProof(
    val problems: List<String>,
    val notes: List<String>,
    val builds: Int,
    val sizes: Int,
    val locales: Int,
    val dropped: Int,
    val squeezed: Int,
    val engineErrors: List<String> = emptyList(),
    val campaignDropped: Int = 0,
    val campaignSqueezed: Int = 0,
    val faults: List<ProofFault> = problems.map { ProofFault(shape = null, sentence = it) },
    val mends: List<Mend> = emptyList(),
    val prints: Map<String, SizePrint> = emptyMap()
) {

    val passed: Boolean = problems.isEmpty()
}

/**
 * One sentence of a proof and the shape that has to mend it: null for a fault of the campaign (a language it has no
 * copy for) and not of a size.
 */
class ProofFault(
    val shape: AspectClass?,
    val sentence: String
)

/**
 * The copy cases the proof builds. Every built-in template keeps its copy apart at the limits too (PlanProofTest), so
 * the overlap rules apply to both.
 */
private enum class CopyCase(val word: String) {
    CAMPAIGN("campaign"),
    LIMIT("limit"),
}

/**
 * Check 10: the bar the built-in templates meet in the tests (LayoutGuaranteeTest), applied to one campaign's brand and
 * words. Every preset size and every size in [ProofCampaign.customFormats], in each language, with the campaign's own
 * copy and with copy at the limits of the interface, is built; each build must succeed, be a valid document, set no
 * text or button label outside its box or in a glyph the font lacks, and keep its copy apart (OverlapRules.kt); for a plan's template the words must also keep the contrast they need against the
 * worst color that can lie under them (WordsGround.kt, groundSentencesOf). Items
 * the layout leaves out or squeezes are notes. The proof runs to the end whatever it finds, so that one answer tells
 * every fault at once, and a fault that is the same in two languages or two copy cases is one sentence
 * ([PlanProof.problems]). The fonts the campaign has are the fonts proved; the tests prove the built-ins under every
 * font case. It builds and measures, never renders, and checks that its caller is still active between builds, so
 * cancelling it stops it within one build.
 */
suspend fun proveTemplate(template: Template, campaign: ProofCampaign): PlanProof = withContext(Dispatchers.Default) {
    val formats = (builtInFormats() + campaign.customFormats).distinctBy { it.id }
    val builtFaults = mutableListOf<BuildFault>()
    val notes = mutableListOf<String>()
    val engineErrors = mutableListOf<String>()
    var builds = 0
    var dropped = 0
    var squeezed = 0
    var campaignDropped = 0
    var campaignSqueezed = 0
    val legalSizes = linkedMapOf<String, MutableSet<String>>()
    val eyebrowSizes = mutableSetOf<String>()
    val legalLimitSizes = linkedMapOf<String, MutableSet<String>>()
    val plateSizes = linkedMapOf<String, MutableSet<String>>()
    val plateLimitSizes = linkedMapOf<String, MutableSet<String>>()
    val mends = mutableListOf<Mend>()
    val prints = linkedMapOf<String, SizePrint>()
    val presetIds = builtInFormats().map { it.id }.toSet()
    val closerSizes = mutableSetOf<String>()
    var ringTold: String? = null
    val missing = campaign.locales.filter { it !in campaign.copy }
    val campaignFaults = missing
        .map { "There is no copy for the language $it, so the layout cannot be proved in it" }
        .toMutableList()
    val languages = campaign.locales - missing.toSet()

    for (format in formats) {
        for (locale in languages) {
            for (case in CopyCase.entries) {
                ensureActive()

                val campaignCopy = campaign.copy.getValue(locale).copy(hero = PROOF_HERO)
                val content = if (case == CopyCase.CAMPAIGN) campaignCopy else limitCopy(campaignCopy)
                val shapeWord = layoutClassOf(template, format).word
                val size = "${format.name} ${format.width}$TIMES${format.height}"
                val where = "$size ($shapeWord, $locale, ${case.word} copy)"
                builds++
                val printed = case == CopyCase.CAMPAIGN && locale == languages.first() && format.id in presetIds
                val found = buildAndMeasure(template, format, content, campaign, locale, printed)
                found.print?.let { prints[format.id] = it }
                found.problems.forEach {
                    builtFaults += BuildFault(
                        format = format,
                        locale = locale,
                        case = case,
                        reason = it
                    )
                }
                found.dropped.forEach {
                    dropped++

                    if (case == CopyCase.CAMPAIGN)
                        campaignDropped++

                    // The legal line and the eyebrow of a small frame are told once a design, with the count of the sizes that leave them out, and not size by size.
                    when {
                        it.startsWith("legal is left out: ") -> (if (case == CopyCase.CAMPAIGN) legalSizes else legalLimitSizes).getOrPut(legalReasonOf(it.removePrefix("legal is left out: "))) { mutableSetOf() }.add(format.id)
                        it == "eyebrow is left out: $EYEBROW_SMALL_REASON" -> eyebrowSizes += format.id
                        else -> notes += "$where: $it"
                    }
                }
                found.squeezed.forEach {
                    squeezed++

                    if (case == CopyCase.CAMPAIGN)
                        campaignSqueezed++

                    notes += "$where: $it"
                }
                found.groundNotes.forEach { notes += "$where: $it" }
                // Each count is of the sizes the campaign's own copy meets it at; the copy at the limits is told apart, as the legal line's is.
                found.plateNote?.split(sentenceEnd)?.filter { it.isNotBlank() }?.forEach {
                    (if (case == CopyCase.CAMPAIGN) plateSizes else plateLimitSizes).getOrPut(it.trim()) { mutableSetOf() }.add(format.id)
                }

                if (found.closer)
                    closerSizes += format.id

                if (found.ringNote != null && ringTold == null)
                    ringTold = found.ringNote

                if (found.accentFaceDropped) {
                    notes += "$where: $ACCENT_FACE_DROPPED"
                    mends += Mend(
                        shape = layoutClassOf(template, format),
                        kind = MendKind.ACCENT_FACE_DROPPED,
                        sentence = ACCENT_FACE_DROPPED
                    )
                }

                found.engineErrors.forEach { engineErrors += "$where: $it" }
            }
        }
    }

    // A proof that built nothing has proved nothing: it must not pass.
    if (builds == 0 && campaignFaults.isEmpty())
        campaignFaults += "The campaign has no language to prove the layout in"

    // A legal line that only the copy at the interface's limits leaves out, at a size the campaign's own copy keeps it, is told in a sentence of its own.
    val legalLimit = legalLimitSizes.mapNotNull { (reason, sizes) ->
        val only = sizes - legalSizes.values.flatten().toSet()

        if (only.isEmpty()) null else "At ${only.size} of ${formats.size} sizes the legal line is left out with copy at the limits: $reason."
    }
    // The plate's sentences are told once a design as well, each with the count of the sizes that carry it (a note holds several, joined by a space).
    val plates = plateSentences(plateSizes, plateLimitSizes, formats.size)
    val legal = legalSizes.map { (reason, sizes) -> "At ${sizes.size} of ${formats.size} sizes the legal line is left out: $reason." }
    val eyebrow = listOfNotNull(
        eyebrowSizes.takeIf { it.isNotEmpty() }?.let { "At ${it.size} of ${formats.size} sizes the eyebrow is left out: a frame under 100 px high draws none." }
    )
    val faults = campaignFaults.map { ProofFault(shape = null, sentence = it) } + mergedFaults(template, builtFaults, languages)

    // What is told once for the design, in the order of its worth to the person who reads it: first what the design leaves out of the copy (the legal line, the eyebrow, a line of an echo a story left out), then what the finish moved
    // (the plate), last the sizes whose photograph is shown closer, which no rule reads. [proofNotes] keeps the first of them when there are too many.
    val once = legal + legalLimit + eyebrow + listOfNotNull(ringTold) + plates + listOfNotNull(
        if (closerSizes.isEmpty()) null else "At ${closerSizes.size} of ${formats.size} sizes the photograph is shown closer, so that the product takes more of its window."
    )

    PlanProof(
        problems = faults.map { it.sentence },
        notes = proofNotes(once, notes),
        builds = builds,
        sizes = formats.size,
        locales = languages.size,
        dropped = dropped,
        squeezed = squeezed,
        engineErrors = engineErrors.take(MAX_PROOF_NOTES),
        campaignDropped = campaignDropped,
        campaignSqueezed = campaignSqueezed,
        faults = faults,
        mends = mends.distinctBy { it.shape },
        prints = prints
    )
}

/**
 * The plate's sentences told once a design, each with the count of the sizes that carry it: [carried] holds, for each sentence, the sizes the campaign's own copy meets it at, which is what a person will see. A sentence that only the copy at
 * the limits earns at some size ([atLimits], minus [carried]) is told apart, as the legal line's is, and never added to the count of the others. [sizes] is how many sizes there are.
 */
internal fun plateSentences(carried: Map<String, Set<String>>, atLimits: Map<String, Set<String>>, sizes: Int): List<String> {
    val own = carried.map { (sentence, at) -> "At ${at.size} of $sizes sizes: $sentence" }
    val limits = atLimits.mapNotNull { (sentence, at) ->
        val only = at - carried[sentence].orEmpty()

        if (only.isEmpty()) null else "At ${only.size} of $sizes sizes with copy at the limits: $sentence"
    }

    return own + limits
}

/** The end of a sentence of a note that holds several, joined by a space. */
private val sentenceEnd = Regex("(?<=[.!?])\\s+")

/**
 * The reason the build recorded for leaving the legal line out, as a clause for the proof's one sentence: sizes are grouped by it, and no size is told a reason the build did not take. A column too small to hold the line
 * at its smallest size is the fit's ([NO_ROOM_REASON], which only a line that was tried at its smallest size gets); a layout with no place for it, and a column outside the safe area, say so.
 */
private fun legalReasonOf(reason: String): String = when {
    reason == NO_ROOM_REASON -> "there was not enough room for it in its column at its smallest size"
    reason == "this layout has no place for the legal line" -> "this layout has no place for it"
    reason == "the column lies outside the safe area" -> "its column lies outside the safe area"
    else -> reason
}

/**
 * One fault found in one build: the size, the language, the copy case and the reason, which begins with the slot it
 * names.
 */
private class BuildFault(
    val format: Format,
    val locale: String,
    val case: CopyCase,
    val reason: String
)

/**
 * The [builtFaults] as sentences, in the order the sizes and faults were first met: one sentence for each size and
 * reason, which names every language and every copy case it was found in, filed under the shape of its size (the wide
 * and strip sizes the family draws under landscape, whose colors their banners take; the ones [template]'s plan wrote
 * under their own).
 */
private fun mergedFaults(template: Template, builtFaults: List<BuildFault>, languages: List<String>): List<ProofFault> =
    builtFaults.groupBy { it.format.id to it.reason }.values.map { group ->
        val format = group.first().format
        val shape = layoutClassOf(template, format)
        val locales = languages.filter { locale -> group.any { it.locale == locale } }
        val cases = CopyCase.entries.filter { case -> group.any { it.case == case } }
        val languageWords = joinedWords(locales)
        val caseWords = joinedWords(cases.map { it.word })
        val size = "${format.name} ${format.width}$TIMES${format.height}"
        val where = "$size (${shape.word}, $languageWords, $caseWords copy)"

        ProofFault(
            shape = if (shape in planShapes || writesBanner(template, shape)) shape else AspectClass.LANDSCAPE,
            sentence = "$where: ${group.first().reason}"
        )
    }

/** [words] as a list in a sentence: "en", "en and es-MX", "a, b and c". */
private fun joinedWords(words: List<String>): String =
    if (words.size <= 1) words.joinToString() else words.dropLast(1).joinToString(", ") + " and " + words.last()

private class Found(
    val problems: List<String>,
    val dropped: List<String>,
    val squeezed: List<String>,
    val engineErrors: List<String> = emptyList(),
    val groundNotes: List<String> = emptyList(),
    val accentFaceDropped: Boolean = false,
    /** The origin's sentences about the logo's plate, joined by a space; told once a design ([plateSizes]). */
    val plateNote: String? = null,
    /** The origin's sentence that says a story left a line of an echo out, and whether the photograph was drawn closer on a small located product (the origin's closerZoom). */
    val ringNote: String? = null,
    val closer: Boolean = false,
    /** How the build is arranged ([sizePrintOf]); null where the proof was not asked for it. */
    val print: SizePrint? = null
)

/** What the ground under the words of one build comes to: the sentences that refuse it and the ones that only note. */
internal class GroundSentences(
    val refused: List<String>,
    val noted: List<String>
)

/**
 * The ground under the words of the build [document], as it is drawn ([wordsGroundProblems]), for the proof of a plan a writer wrote: its template
 * has a virtual frame (Template.virtualFrame, true for a plan's template and never for a hand-built family template).
 * The family templates, and the proof-based choice of the type sets that fit one, keep the proof they had: their words are
 * set by code that was written and checked as a whole. In the wide and strip classes of a plan that does not write them
 * (the family banner code lays them out and the plan cannot repair what it decides), what is found is a note and not a
 * refusal; in a plan that writes them it is a refusal like any other, and the fallback gives the class back to the family.
 */
internal fun groundSentencesOf(
    template: Template,
    document: CreativeDocument,
    renderContext: RenderContext,
    format: Format
): GroundSentences {
    if (!template.virtualFrame)
        return GroundSentences(emptyList(), emptyList())

    val shape = layoutClassOf(template, format)
    val found = wordsGroundProblems(document, renderContext, shape)

    return if ((shape == AspectClass.WIDE || shape == AspectClass.STRIP) && !writesBanner(template, shape))
        GroundSentences(emptyList(), found)
    else
        GroundSentences(found, emptyList())
}

/** What the judges find in one document: the [problems] that refuse it, and the [noted] sentences that only say something of it. */
internal class DocumentProblems(
    val problems: List<String>,
    val noted: List<String>
)

/**
 * Everything the proof finds in the built [document] of [template] at [format] by measuring the document alone: it is a valid document, no text or button label
 * lies outside its box or in a glyph the font lacks, the copy is kept apart ([overlapProblems]), no words lie on a tinted photograph they do not read on
 * ([tintGroundProblems]), and the ground under the words ([groundSentencesOf]).
 */
internal fun documentProblems(
    template: Template,
    format: Format,
    document: CreativeDocument,
    renderContext: RenderContext
): DocumentProblems {
    val problems = mutableListOf<String>()
    validateDocument(document).forEach { problems += "the layout is not a valid document: $it" }

    for (layer in document.layers) {
        when (layer) {
            is Layer.Text -> measureLayer(layer, renderContext).text?.let {
                if (!wordsFit(it))
                    problems += "${layer.id}: the text does not fit its box"

                if (it.missingGlyphs)
                    problems += "${layer.id}: the font has no glyph for some of the words"
            }

            is Layer.Cta -> measureLayer(layer, renderContext).text?.let {
                if (!wordsFit(it))
                    problems += "${layer.id}: the button label does not fit its button"
            }

            is Layer.Badge -> measureLayer(layer, renderContext).text?.let {
                if (!wordsFit(it))
                    problems += "badge: the badge words do not fit"
            }
            else -> {}
        }
    }

    overlapProblems(document, renderContext, format).forEach { problems += "copy too close: $it" }
    tintGroundProblems(document, renderContext).forEach { problems += it }
    val ground = groundSentencesOf(template, document, renderContext, format)
    problems += ground.refused

    return DocumentProblems(problems, ground.noted)
}

/**
 * One build and everything measured of it. An engine that throws is a problem in a fixed sentence, not an exception,
 * and the exception is kept in [PlanProof.engineErrors]: a made layout must never take a job down, and what a person
 * reads never quotes the engine.
 */
private fun buildAndMeasure(
    template: Template,
    format: Format,
    content: CreativeContent,
    campaign: ProofCampaign,
    locale: String,
    printed: Boolean
): Found = try {
    val result = buildDocument(
        template = template,
        format = format,
        content = content,
        tokens = campaign.tokens,
        fonts = campaign.fonts
    )

    when (result) {
        is BuildResult.Failed -> Found(
            problems = listOf("${result.failure.slot}: ${result.failure.reason}"),
            dropped = emptyList(),
            squeezed = emptyList()
        )

        is BuildResult.Built -> {
            val document = plateAsDrawn(template, result.document, content)
            val renderContext = RenderContext(
                tokens = campaign.tokens,
                fonts = campaign.fonts,
                images = { null },
                locale = Locale.forLanguageTag(locale)
            )
            val found = documentProblems(template, format, document, renderContext)
            val origin = checkNotNull(document.origin)

            Found(
                problems = found.problems,
                dropped = origin.dropped.filter { !it.isMovedStroke() }.map { "${it.slot} is left out: ${it.reason}" },
                squeezed = origin.squeezed.map {
                    val size = "%.1f".format(Locale.ROOT, it.size)
                    val minimum = "%.1f".format(Locale.ROOT, it.minimum)
                    "${it.slot} is squeezed to $size px, below its $minimum px minimum"
                },
                groundNotes = found.noted + listOfNotNull(origin.washNote, origin.stripNote, origin.slideNote, origin.outlineNote, origin.roomNote, origin.ghostNote, origin.tiltNote, origin.besideNote, origin.logoNote, origin.deviceNote, origin.accentNote),
                plateNote = origin.plateNote,
                accentFaceDropped = origin.accentFaceDropped,
                ringNote = origin.ringNote,
                closer = origin.closerZoom != null,
                print = if (printed) sizePrintOf(document) else null
            )
        }
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Found(
        problems = listOf("the layout engine stopped before it could build this size"),
        dropped = emptyList(),
        squeezed = emptyList(),
        engineErrors = listOf("${e::class.qualifiedName}: ${e.message}")
    )
}
