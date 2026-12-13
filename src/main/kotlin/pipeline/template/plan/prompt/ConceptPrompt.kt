package io.github.clacy44.creative.pipeline.template.plan.prompt

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanStance
import io.github.clacy44.creative.pipeline.template.plan.concept.groundIsChecked
import io.github.clacy44.creative.pipeline.template.plan.concept.groundSentence
import io.github.clacy44.creative.pipeline.template.plan.concept.motifSentence
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.concept.promptWord
import io.github.clacy44.creative.pipeline.template.plan.concept.systemProblems
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.concept.wireWord
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.plan.variety.PicturePlace

/** "a diagonal" or "an orbit": the article by the first letter of the word. */
private fun article(word: String) = (if (word.first() in "aeiou") "an " else "a ") + "\"" + word + "\""

/** The shapes in the order that the instructions name them. */
private val shapeOrder = listOf(
    AspectClass.SQUARE,
    AspectClass.LANDSCAPE,
    AspectClass.TALL,
    AspectClass.PORTRAIT,
    AspectClass.SKYSCRAPER
)

/** [this] as a list in words: "a", "a and b", "a, b and c". */
private fun List<String>.inWords(): String = if (size < 2) joinToString() else dropLast(1).joinToString(", ") + " and " + last()

internal fun StringBuilder.appendConcept(concept: PlanConcept, brief: PlanBrief) {
    val family = planTypeWord(concept.family)
    val ground = brief.tokens.colors[concept.wordsOn.name.lowercase()]?.let { " (${describe(it)})" }.orEmpty()

    appendLine("YOUR CONCEPT")
    appendLine("family: \"$family\": write \"type\": \"$family\"")
    appendLine("typeSet: write \"typeSet\": \"${concept.typeSet.promptWord()}\"")
    appendSystem(concept)
    appendLine("the words sit on: ${concept.wordsOn.name.lowercase()}$ground in every shape")
    appendLine("button: ${concept.button.name.lowercase()}")
    concept.stance?.let { appendStance(it, concept) }
    appendLine(concept.brief)

    if (brief.others.isNotEmpty()) {
        val others = brief.others.map { other ->
            val system = other.system?.let { id -> " in the \"$id\" system" } ?: ""
            article(planTypeWord(other.family)) + " layout with the words on " + other.wordsOn.name.lowercase() +
                " in the \"" + other.typeSet.promptWord() + "\" type set" + system
        }

        val list = if (others.size == 1) {
            others.single()
        } else {
            others.dropLast(1).joinToString(", ") + " and " + others.last()
        }

        val unlike = othersLook(brief.others)?.let { ": $it" }.orEmpty()

        appendLine("The other candidates of this request are $list; yours must not look like them$unlike.")
    }

    concept.motif?.let { appendLine("motif: ${motifSentence(it)}") }
    concept.density?.let { appendLine(densitySentence(it)) }
    concept.ground?.let { appendLine("ground: ${groundSentence(it)}") }

    if (groundIsChecked(concept))
        appendLine(DIRECTION_IS_CHECKED)

    appendLine()
}

/**
 * What a candidate is told of its stance, after its button: how the words are aligned, where the logo goes, the button's
 * form (not for a system, whose button is its plan's own), the tone of the picture where the stance has one, and that
 * the studio writes those itself. The place of the picture is in the position sentence.
 */
private fun StringBuilder.appendStance(stance: PlanStance, concept: PlanConcept) {
    val ownsButton = concept.system == null

    appendLine("the words: ${alignSentence(stance)}")
    appendLine("the logo: ${stance.logo.wireWord()} in every shape")

    if (ownsButton)
        appendLine("the button: \"shape\": \"${stance.buttonShape.wireWord()}\", \"icon\": \"${stance.buttonIcon.wireWord()}\" in every shape")

    stance.tone?.let { appendLine("the photograph: tone \"${it.promptWord()}\" in every shape") }

    val written = listOfNotNull(
        "the alignment",
        "the logo place",
        "the button form".takeIf { ownsButton },
        "the type set",
        "the tone".takeIf { stance.tone != null }
    )

    appendLine("The studio writes ${written.inWords()} of this candidate itself; spend your answer on where the picture goes, where the words go and what the decoration is.")
}

/** How the words of [stance] are aligned: one phrase for all five shapes, or one for each alignment with its shapes. */
private fun alignSentence(stance: PlanStance): String {
    val groups = shapeOrder.groupBy({ stance.align.getValue(it) }, { it.word })

    return if (groups.size == 1) {
        alignWord(groups.keys.single()) + " in all five shapes"
    } else {
        groups.entries.joinToString(", ") { (align, shapes) -> alignWord(align) + " in " + shapes.inWords() }
    }
}

private fun alignWord(align: TextAlign): String = when (align) {
    TextAlign.LEFT -> "aligned left"
    TextAlign.RIGHT -> "aligned right"
    TextAlign.CENTER -> "centered"
}

/**
 * How the stances of the [others] differ from this candidate's, so that it does not copy them: where they put the picture
 * in square and how their words are aligned there ("theirs put the picture on the left and on top in square, with the
 * words aligned right and centered"). Null when one of them has no stance.
 */
private fun othersLook(others: List<PlanConcept>): String? {
    val stances = others.map { it.stance ?: return null }
    val places = stances.map { it.place.getValue(AspectClass.SQUARE) }.distinct().mapNotNull { placeWords(it) }
    val aligns = stances.map { it.align.getValue(AspectClass.SQUARE) }.distinct()
    val sides = aligns.filter { it != TextAlign.CENTER }.map { it.wireWord() }
    val kept = listOfNotNull(
        "aligned ${sides.inWords()}".takeIf { sides.isNotEmpty() },
        "centered".takeIf { TextAlign.CENTER in aligns }
    )
    val words = "the words ${kept.inWords()}"

    return if (places.isEmpty())
        "theirs have $words"
    else
        "theirs put the picture ${places.inWords()} in square, with $words"
}

/** Where a picture lies, as a phrase after "the picture"; null where there is no picture. */
private fun placeWords(place: PicturePlace): String? = when (place) {
    PicturePlace.TOP -> "on top"
    PicturePlace.BOTTOM -> "at the bottom"
    PicturePlace.LEFT -> "on the left"
    PicturePlace.RIGHT -> "on the right"
    PicturePlace.FULL -> "over the whole page"
    PicturePlace.NONE -> null
}

/**
 * What a candidate that carries a system is told of it, after its type set: the system and its idea, the devices, type
 * set and tone to keep, and that the studio refuses an answer without them ([systemProblems]). Nothing for a candidate
 * with no system, or whose system is no longer on file.
 */
private fun StringBuilder.appendSystem(concept: PlanConcept) {
    val spec = concept.system?.let { id -> systemSpecs.firstOrNull { it.id == id } } ?: return

    val toneOf = concept.stance?.tone ?: spec.tone
    val tone = if (toneOf == PictureTone.NONE) "" else ", the photograph tone \"${toneOf.promptWord()}\""
    val devices = spec.devices.joinToString(", ") { it.word }
    val typeSet = spec.typeSet.promptWord()

    appendLine("system: \"${spec.id}\" (${spec.plan.name}): ${spec.plan.idea}")
    appendLine(
        "This candidate is a system: the worked example below is its target. " +
            "Keep its devices: $devices, the type set \"$typeSet\"$tone. " +
            "The studio refuses an answer that has none of those shapes or leaves out that type set or tone. " +
            "Where COMPOSITION in the standing instructions differs from the system, follow the system."
    )
}

/** What a candidate is told of a ground the studio checks: it refuses an answer that does not have it. */
private const val DIRECTION_IS_CHECKED =
    "The studio refuses an answer that does not have this ground in square, portrait and landscape."
