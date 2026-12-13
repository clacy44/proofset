package io.github.clacy44.creative.studio.design.layout

/** What the live run recorded of a candidate's first answer: whether the studio accepted it and the sentences it was refused with. */
internal class RecordedFirst(
    val accepted: Boolean,
    val outcome: String,
    val sentences: List<String>
)
