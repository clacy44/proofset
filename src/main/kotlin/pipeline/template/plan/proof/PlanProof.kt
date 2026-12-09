package io.github.clacy44.creative.pipeline.template.plan.proof

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.overlapProblems
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.firstOfEachShape
import io.github.clacy44.creative.pipeline.template.plan.rules.tintGroundProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.word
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
private fun notesOf(notes: List<String>): List<String> =
    firstOfEachShape(
        notes,
        { note -> AspectClass.entries.firstOrNull { "(${it.word}," in note } ?: AspectClass.SQUARE },
        MAX_PROOF_NOTES
    )

/** The most notes a proof keeps; [PlanProof.dropped] and [PlanProof.squeezed] count all of them. */
const val MAX_PROOF_NOTES = 10

private const val TIMES = "\u00D7"

/**
 * What a proof is run against: one campaign as the pipeline sees it. [copy] holds the words of the campaign's first
 * product for each of [locales]; [customFormats] are the campaign's own sizes, proved besides the seventeen presets.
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
 * has to mend it (the wide and strip sizes take the landscape layout's colors, so theirs are filed under landscape).
 * [notes] (at most [MAX_PROOF_NOTES]) say what the layout leaves out or squeezes; they are not failures. [engineErrors]
 * are the exceptions the engine threw, for a log and never for a person: each problem sentence says only that the
 * engine stopped. [campaignDropped] and [campaignSqueezed] count, of [dropped] and [squeezed], only the items left out
 * or squeezed with the campaign's own words (not the copy at the limits): what the person will see. They are for
 * choosing between candidates that passed, which all faced the same limit copy.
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
    val faults: List<ProofFault> = problems.map { ProofFault(shape = null, sentence = it) }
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
 * text or button label outside its box or in a glyph the font lacks, and keep its copy apart (OverlapRules.kt). Items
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
                val shapeWord = layoutClassOf(format).word
                val size = "${format.name} ${format.width}$TIMES${format.height}"
                val where = "$size ($shapeWord, $locale, ${case.word} copy)"
                builds++
                val found = buildAndMeasure(template, format, content, campaign, locale)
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

                    notes += "$where: $it"
                }
                found.squeezed.forEach {
                    squeezed++

                    if (case == CopyCase.CAMPAIGN)
                        campaignSqueezed++

                    notes += "$where: $it"
                }
                found.engineErrors.forEach { engineErrors += "$where: $it" }
            }
        }
    }

    // A proof that built nothing has proved nothing: it must not pass.
    if (builds == 0 && campaignFaults.isEmpty())
        campaignFaults += "The campaign has no language to prove the layout in"

    val faults = campaignFaults.map { ProofFault(shape = null, sentence = it) } + mergedFaults(builtFaults, languages)

    PlanProof(
        problems = faults.map { it.sentence },
        notes = notesOf(notes),
        builds = builds,
        sizes = formats.size,
        locales = languages.size,
        dropped = dropped,
        squeezed = squeezed,
        engineErrors = engineErrors.take(MAX_PROOF_NOTES),
        campaignDropped = campaignDropped,
        campaignSqueezed = campaignSqueezed,
        faults = faults
    )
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
 * and strip sizes under landscape, whose colors their banners take).
 */
private fun mergedFaults(builtFaults: List<BuildFault>, languages: List<String>): List<ProofFault> =
    builtFaults.groupBy { it.format.id to it.reason }.values.map { group ->
        val format = group.first().format
        val shape = layoutClassOf(format)
        val locales = languages.filter { locale -> group.any { it.locale == locale } }
        val cases = CopyCase.entries.filter { case -> group.any { it.case == case } }
        val languageWords = joinedWords(locales)
        val caseWords = joinedWords(cases.map { it.word })
        val size = "${format.name} ${format.width}$TIMES${format.height}"
        val where = "$size (${shape.word}, $languageWords, $caseWords copy)"

        ProofFault(
            shape = if (shape in planShapes) shape else AspectClass.LANDSCAPE,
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
    val engineErrors: List<String> = emptyList()
)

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
    locale: String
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
            val document = result.document
            val renderContext = RenderContext(
                tokens = campaign.tokens,
                fonts = campaign.fonts,
                images = { null },
                locale = Locale.forLanguageTag(locale)
            )
            val problems = mutableListOf<String>()
            validateDocument(document).forEach { problems += "the layout is not a valid document: $it" }

            for (layer in document.layers) {
                when (layer) {
                    is Layer.Text -> measureLayer(layer, renderContext).text?.let {
                        if (it.overflow)
                            problems += "${layer.id}: the text does not fit its box"

                        if (it.missingGlyphs)
                            problems += "${layer.id}: the font has no glyph for some of the words"
                    }

                    is Layer.Cta -> measureLayer(layer, renderContext).text?.let {
                        if (it.overflow)
                            problems += "${layer.id}: the button label does not fit its button"
                    }

                    is Layer.Badge -> measureLayer(layer, renderContext).text?.let {
                        if (it.overflow)
                            problems += "badge: the badge words do not fit"
                    }
                    else -> {}
                }
            }

            overlapProblems(document, renderContext, format).forEach { problems += "copy too close: $it" }
            tintGroundProblems(document, renderContext).forEach { problems += it }
            val origin = checkNotNull(document.origin)

            Found(
                problems = problems,
                dropped = origin.dropped.map { "${it.slot} is left out: ${it.reason}" },
                squeezed = origin.squeezed.map {
                    val size = "%.1f".format(Locale.ROOT, it.size)
                    val minimum = "%.1f".format(Locale.ROOT, it.minimum)
                    "${it.slot} is squeezed to $size px, below its $minimum px minimum"
                }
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
