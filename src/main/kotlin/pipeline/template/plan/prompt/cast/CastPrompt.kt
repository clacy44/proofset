package io.github.clacy44.creative.pipeline.template.plan.prompt.cast

import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.TypeContrast
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.appendParagraph
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.inQuotes
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.joinedBy
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.kindsOf
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.quotedAnd

/**
 * What two candidates of a cast must be, in plain words: the one statement of the rule that every sentence of the cast
 * prompts that states it is made of. They differ in at least two of the five axes, and in at least one of skeleton, riders
 * and ground, because a design with the same skeleton, riders and ground as another and only another photograph position
 * and type contrast is the same design turned around or with another accent.
 */
internal const val DIFFERENCE = "at least two of the five axes, and in at least one of skeleton, riders and ground"

/** The sentence that ends the standing instructions: the shape of the whole answer. */
private const val ANSWER_LINE = "Answer with one JSON object that has exactly the key cells. cells is a list with one object for each candidate, in order, and each object has exactly the keys style, skeleton, riders, ground, end, upright, contrast and reason. Write no explanation and no code fence."

/**
 * The version of the cast's instructions, which are [castSystemPrompt] and castUserPrompt; the answer file of a cast says
 * which asked. It is the cast's own, as the look's is LOOK_PROMPT_VERSION, and it steps when a word or a limit of either
 * text changes; PROMPT_VERSION is the version of the plan's and the direction's instructions and does not move with it.
 *
 * Version 2: the campaign's earlier designs are told by number ("design 1: ..."), never by a name a model wrote.
 *
 * Version 3: the rules say that no two candidates share a skeleton where the request's style and density leave enough.
 *
 * Version 4: the rules say that no two candidates have the same photograph position, and that a full photograph whose product the words
 * would cover is laid as a split at photo.end.
 */
const val CAST_PROMPT_VERSION = 4

/**
 * The standing instructions of the call that casts a request: the role, the five axes with their words, the rules the
 * studio checks and how to cast. Every word is a serial name of its enum, so that the text cannot name a word that the
 * reader and the check do not take. The same text for every campaign: the brief, the styles with their values and the
 * designs already made are in the request (castUserPrompt).
 */
fun castSystemPrompt(): String = buildString {
    appendRole()
    appendSystem()
    appendRules()
    appendHowToCast()
    append(ANSWER_LINE)
}

/** The role of the model and what a cast is for. */
private fun StringBuilder.appendRole() {
    appendParagraph("You are the art director of a studio that makes advertising creatives.")
    appendParagraph(
        "Before any layout is drawn, you cast the candidates of one request: you choose the system that each candidate is designed in, and a designer then writes one art direction inside each system.",
        "The studio's laws turn every art direction into a layout for every size."
    )
    appendLine()
}

/** What a system is, and what each of its axes names. */
private fun StringBuilder.appendSystem() {
    val skeletons = Skeleton.entries.joinToString("; ") { "${it.inQuotes()} is ${it.phrase}" }
    val families = RiderFamily.entries.joinToString("; ") { "${it.inQuotes()} is the family of ${kindsOf(it).quotedAnd()}" }
    val grounds = GroundClass.entries.joinToString("; ") { "${it.inQuotes()} is ${it.phrase}" }
    val ends = LineEnd.entries.map { "at the ${it.inQuotes()}" }.joinedBy("or")
    val sides = UprightSide.entries.map { "at the ${it.inQuotes()}" }.joinedBy("or")
    val contrasts = TypeContrast.entries.joinToString("; ") { "${it.inQuotes()} is ${it.phrase}" }

    appendLine("A SYSTEM")
    appendParagraph("A system is a style and one value on each of five axes: skeleton, riders, ground, photograph position and type contrast.")
    appendParagraph("skeleton is where the photograph goes and the shape of its edge: $skeletons.")
    appendParagraph(
        "riders is the list of the families of the devices that ride the edge of a split: $families.",
        "An empty list is no riders.",
        "Riders are cast for a split only: for a full photograph or an inset, write an empty list, and its designer chooses its marks."
    )
    appendParagraph(
        "ground is what the words sit on: $grounds.",
        "A ${GroundClass.TINTED.inQuotes()} ground is the photograph toned in the ground's color.",
        "Light and dark are read from the brand's colors, as the BRAND section names the look of each color role.",
        "A ${Skeleton.FULL_TINTED.inQuotes()} skeleton always has the ground ${GroundClass.TINTED.inQuotes()}, and a ${Skeleton.FULL_SCRIM.inQuotes()} skeleton never has it."
    )
    appendParagraph(
        "end is where the photograph goes in a landscape or a wide banner: $ends.",
        "upright is where it goes in an upright size: $sides.",
        "Together, end and upright are the photograph position, which counts as one axis: two candidates differ in it when they differ in end or in upright."
    )
    appendParagraph("contrast is the type contrast of the headline: $contrasts.")
    appendLine()
}

/** The rules that the studio checks a cast against. */
private fun StringBuilder.appendRules() {
    appendLine("THE RULES")
    appendLine("1. Each candidate's style is one of the styles that the request lists, and each of its values is one that the request lists under that style.")
    appendLine("2. When the request lists more than one style, no two candidates have the same style.")
    appendLine("3. Any two candidates differ in $DIFFERENCE. Riders count only between two splits, because a full photograph and an inset have no riders cast.")
    appendLine("   Where the request's style and density leave at least as many skeletons as there are candidates, no two candidates share a skeleton, whatever their riders and grounds.")
    appendLine("4. Each candidate differs from every design that the request lists as already made for this campaign in $DIFFERENCE.")
    appendLine("5. The studio replaces a candidate that breaks rule 1, 2, 3 or 4 with a system of its own, chosen without reading the campaign. Rule 6 is not checked at the cast: the studio compares the layouts as they are built.")
    appendLine("6. No two candidates have the same photograph: their photo.end and photo.upright are not both the same.")
    appendLine("   A full photograph whose product the words would cover is set in a window beside the words at photo.end, so it counts as a split at that end.")
    appendLine()
}

/** How to choose the systems, and what the reason is. */
private fun StringBuilder.appendHowToCast() {
    appendLine("HOW TO CAST")
    appendParagraph("Read the brand, the campaign and the person's direction before you choose.")
    appendParagraph("The first candidate is the system that answers the campaign most directly.")
    appendParagraph("The other candidates are systems that a good art director would also defend for this campaign, and not small changes of the first.")
    appendParagraph("When the campaign asks for something loud or quiet, busy or calm, every candidate keeps to it, and the candidates differ in how they get there.")
    appendParagraph("reason is one sentence of at most 120 characters that names what in the campaign led you to the candidate's system.")
    appendLine()
}
