package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.template.plan.prompt.MAX_PROMPT_PICTURES
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanPictureNote
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/**
 * The PICTURES section: for each product its photograph's line, as the plain request writes it, and under it the
 * sentences of the note, which for a direction are the kind of the photograph and the fit only (the studio's window
 * guides speak in cells, which a direction does not write).
 */
internal fun StringBuilder.appendPictures(notes: List<PlanPictureNote>) {
    appendLine("PICTURES")
    notes.forEach { appendPicture(it) }
}

private fun StringBuilder.appendPicture(note: PlanPictureNote) {
    val size = if (note.width != null && note.height != null) "${note.width}x${note.height}" else null

    when {
        note.overLimit -> appendLine("Product ${note.product} has a photograph; the studio sends and measures the first $MAX_PROMPT_PICTURES only.")
        size == null -> appendLine("Product ${note.product} has no photograph yet.")
        note.attached != null -> appendLine("picture ${note.attached}, attached as image ${note.attached}: product ${note.product}'s photograph, $size.")
        else -> appendLine("product ${note.product}'s photograph, $size (not attached).")
    }

    note.facts.forEach { appendLine("  $it") }
}

/**
 * The FORMATS section: every class of size that has a size in [formats], with the key of the direction that decides
 * where the photograph goes in it and the sizes. The story is filed under the tall class, as a directed plan files it.
 */
internal fun StringBuilder.appendFormats(formats: List<Format>) {
    appendLine("FORMATS, by shape, with the key of your direction that places the photograph in it")

    for (shape in AspectClass.entries) {
        val sized = formats.filter { aspectClassOf(it) == shape }

        if (sized.isEmpty())
            continue

        appendLine("${shape.word} (${shape.photoKey()}): ${sized.joinToString(", ") { "${it.width}x${it.height}" }}")
    }
}
