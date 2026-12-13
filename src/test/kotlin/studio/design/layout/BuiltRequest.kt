package io.github.clacy44.creative.studio.design.layout

/** A compose request as the studio built it for the replay: the text sent and the labels of the pictures that went with it. */
internal class BuiltRequest(
    val prompt: String,
    val pictures: List<String>
) {

    /**
     * How this request differs from the recorded one: "inputs: the same", or the first differing line of the text (the recorded
     * line, then this one) and the pictures when their labels differ.
     */
    fun against(recorded: String, recordedPictures: List<String>): String {
        val before = recorded.lines()
        val now = prompt.lines()
        val at = (0 until maxOf(before.size, now.size)).firstOrNull { before.getOrNull(it) != now.getOrNull(it) }
        val text = at?.let { "line ${it + 1} was \"${before.getOrNull(it).orEmpty().take(LINE_LIMIT)}\" and is \"${now.getOrNull(it).orEmpty().take(LINE_LIMIT)}\"" }
        val pictureSentence = if (recordedPictures == pictures) null else "pictures were $recordedPictures and are $pictures"
        val differences = listOfNotNull(text, pictureSentence)

        return if (differences.isEmpty()) "inputs: the same" else "inputs differ: " + differences.joinToString("; ")
    }
}

/** The most characters of a line that the report tells. */
private const val LINE_LIMIT = 240
