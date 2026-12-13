package io.github.clacy44.creative.studio.design.layout

/** One file of a workspace's layouts/answers: what a model was asked, what it answered and what the studio made of it. */
internal class RecordedAnswer(
    val job: String,
    val candidate: Int,
    val attempt: Int,
    val provider: String,
    val model: String,
    val kind: String,
    val answer: String,
    val outcome: String,
    val problems: List<String>,
    val prompt: String,
    val thinking: String?,
    val fitted: List<String>,
    val pictures: List<String>
)
