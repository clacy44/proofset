package io.github.clacy44.creative.pipeline.template.layout

/** A device of a seam's rider that is drawn as shapes of its own, how it is called in a sentence, and the slots of its parts. */
internal enum class DeviceKind(
    val device: String,
    val isLine: Boolean,
    private val slot: Regex
) {

    OUTLINE("seam's outline", true, Regex("rider-(\\d+)-outline(-\\d+)?")),
    ECHO("seam's echo", true, Regex("rider-(\\d+)-echo-\\d+")),
    DOTS("dots", false, Regex("rider-(\\d+)-dots-\\d+"));

    /** The key of the rider this device belongs to ("rider-1-echo" for the part "rider-1-echo-2"), or null when [part] is not a part of this device. */
    fun keyOf(part: String): String? = slot.matchEntire(part)?.let { "rider-${it.groupValues[1]}-${name.lowercase()}" }
}
