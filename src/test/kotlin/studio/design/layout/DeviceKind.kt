package io.github.clacy44.creative.studio.design.layout

/** The kinds of device a design's sentences name, with the words the sentences use and the part of a layer's slot that names the kind. */
internal enum class DeviceWord(
    val slot: String,
    val words: List<String>
) {

    BAND("band", listOf("band")),
    GHOST("ghost", listOf("ghost")),
    OUTLINE("outline", listOf("outline")),
    ECHO("echo", listOf("echo")),
    SWATH("swath", listOf("swath", "stroke")),
    DOTS("dots", listOf("dots"));

    /** Whether the layers of this device are read as one mark (the dots of a fan), not one mark a layer (the strokes of a swath). */
    val oneMark: Boolean get() = this == DOTS
}

/** The device that [word] names, or null when it names none. */
internal fun deviceNamed(word: String): DeviceWord? = DeviceWord.entries.firstOrNull { word.lowercase() in it.words }
