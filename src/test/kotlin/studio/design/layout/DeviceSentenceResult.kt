package io.github.clacy44.creative.studio.design.layout

/** What the check made of a design's device sentences: how many it read, how many are false, the lines for the false ones (a sentence may have two) and the sentences it could not read. */
internal class DeviceSentenceResult(
    val checked: Int,
    val falseCount: Int,
    val falseLines: List<String>,
    val notRead: List<String>
) {

    /** The lines of the report: each false sentence, each sentence not read, and the count. */
    fun lines(): List<String> =
        falseLines + notRead.map { "NOT READ: $it" } + "device sentences checked $checked, false $falseCount, not read ${notRead.size}"
}
