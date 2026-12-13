package io.github.clacy44.creative.pipeline.check.document

/** The part of a piece of copy that a finding of text_contrast names: its letters. */
private const val LETTERS = "letters"

/** The part of a piece of copy that a finding of text_contrast names: the accent line or word drawn over its letters. */
private const val ACCENT = "accent"

/**
 * The faults text_contrast finds in [input], each as the id of the copy and the part of it (its letters or its accent) that has it.
 * They come from the check's own two functions (textContrastOutcome and accentContrastOutcome), so that a law that has to keep a
 * text's contrast (the wash, WashLayers.kt) reads the same measure as the check does, and the contrast of a text is decided once.
 */
internal fun copyFindings(input: CheckInput): Set<String> = input.copyLayers.flatMap { layer ->
    listOfNotNull(
        textContrastOutcome(input, layer)?.let { "${layer.id}/$LETTERS" },
        accentContrastOutcome(input, layer)?.let { "${layer.id}/$ACCENT" }
    )
}.toSet()
