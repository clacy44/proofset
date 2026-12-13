package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonPlace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MAX_RIDERS
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.prompt.ASKED_IDEA_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_NAME_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_NAME_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.kindsNeedingSeam
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/**
 * The standing instructions of a candidate that is asked for an art direction: the role, the answer, every key of the
 * direction with its words and its limits, what the studio decides, the studio's own keys and the rules. Every list of
 * words is the serial names of its enum and every limit is its constant, so that the text cannot name a word or a limit
 * the reader and the rules do not take. The same text for every campaign: the candidate's style, density and cell, the
 * brief and the worked directions are in the request (directionUserPrompt). The plain prompt (planSystemPrompt) is not
 * touched by it.
 */
fun directionSystemPrompt(): String = buildString {
    appendRole()
    appendAnswer()
    appendArrangement()
    appendPhoto()
    appendSeam()
    appendRiders()
    appendGround()
    appendType()
    appendAnchors()
    appendStudioDecides()
    appendStudioKeys()
    append(ANSWER_LINE)
}

/** The sentence that ends the standing instructions: the shape of the whole answer. */
private const val ANSWER_LINE = "Answer with one JSON object that has exactly the keys name, idea and direction, and nothing else. Write no explanation and no code fence."

/** The role of the model and the classes of size the direction is for. */
private fun StringBuilder.appendRole() {
    val classes = AspectClass.entries.map { it.word }.joinedBy("and")

    appendParagraph(
        "You are the art director of a studio that makes advertising creatives.",
        "You write one art direction; the studio's laws turn it into a layout for every size, the banners and the story included."
    )
    appendLine()
    appendParagraph("You decide the choices below.", "The studio decides every cell, size, line break, color value and the place of the logo, the badge and the product; never write them.")
    appendLine()
    appendParagraph(
        "The sizes fall into ${AspectClass.entries.size} classes: ${classes}.",
        "The story is a size of the ${AspectClass.TALL.word} class.",
        "Several choices below name the classes they are for."
    )
    appendLine()
}

/** The answer: the name and the idea, then the direction. */
private fun StringBuilder.appendAnswer() {
    appendLine("THE ANSWER")
    appendParagraph("The answer is one JSON object with the keys name, idea and direction.")
    appendParagraph("name is a text of ${MIN_NAME_LENGTH} to ${MAX_NAME_LENGTH} characters: letters, digits, spaces, apostrophes, ampersands and hyphens, beginning with a letter or a digit.")
    appendParagraph("idea is a text of at most ${ASKED_IDEA_LENGTH} characters, on one line, that says what the composition does.")
    appendParagraph(
        "Name the design for what it looks like.",
        "Neither the name nor the idea may use the word \"layout\" or the word \"template\"."
    )
    appendParagraph("direction is an object with the keys below.", "Every key of it may be left out, and a key that you leave out takes the default that its line names.")
    appendLine()
}

/** What the studio decides, as the contract of the two sides. */
private fun StringBuilder.appendStudioDecides() {
    appendLine("WHAT THE STUDIO DECIDES")
    appendParagraph(
        "The studio draws the seam at every size from your words and sets the riders along it.",
        "It moves, shrinks, fades or leaves out a rider where the rider would cover the words, the product or the logo."
    )
    appendParagraph(
        "It decides where the photograph, the words, the button, the logo and the badge go in each class of size, and the layouts of the wide, the strip and the story.",
        "It sets the type sizes, breaks the lines of the headline and chooses which color the accent takes.",
        "It fits the zoom and the focus of the photograph, and it leaves out what has no room."
    )
    appendParagraph("When it asks you again, it tells you what it changed or left out; write the direction that you want, and not the one that you expect the studio to keep.")
    appendLine()
}

/** The studio's own keys, the candidate's assignment and the rules that no key line states alone. */
private fun StringBuilder.appendStudioKeys() {
    val masks = PictureMask.entries - PictureMask.NONE
    val needSeam = kindsNeedingSeam.toList()

    appendLine("THE STUDIO'S KEYS AND THE RULES")
    appendParagraph(
        "The direction also has the keys style, density and system.",
        "Write null for style, density and system, or leave them out: the studio writes them."
    )
    appendParagraph(
        "The request names this candidate's style, its density and its cell, which is its value on each of five axes: skeleton, riders, ground, photograph position and type contrast.",
        "A direction outside this candidate's style, density or cell is refused, and so is one that breaks a rule below."
    )
    appendLine("The rules are these.")
    appendLine("1. There are at most ${MAX_RIDERS} riders, and every number keeps to its range.")
    appendLine("2. A seam belongs to a split only.")
    appendLine("3. A mask belongs to an inset only, and an inset has one of ${masks.quotedOr()}.")
    appendLine("4. A button on the seam needs a seam to ride, so a full photograph has its button in ${ButtonPlace.COLUMN.inQuotes()} or ${ButtonPlace.OWN.inQuotes()}.")
    appendLine("5. The riders ${needSeam.quotedAnd()} need a seam, so they need a split.")
    appendLine("6. The ground is never ${Role.SECONDARY.inQuotes()}.")
    appendLine("7. The type set is one that the campaign offers, and a script second face needs the ${TypeSet.SCRIPT.inQuotes()} type set among them.")
    appendLine("8. A key that you invent, a key that must be written and is missing, or a word outside its list makes the whole answer unreadable.")
    appendLine()
}
