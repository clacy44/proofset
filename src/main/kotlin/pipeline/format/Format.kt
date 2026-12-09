package io.github.clacy44.creative.pipeline.format

import io.github.clacy44.creative.pipeline.document.Insets
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Read from formats.json and sent to the page; no Kotlin code names an entry.
@Suppress("unused")
@Serializable
enum class FormatGroup {
    @SerialName("social") SOCIAL,
    @SerialName("display") DISPLAY,
    @SerialName("web") WEB,
    @SerialName("email") EMAIL,
    @SerialName("custom") CUSTOM
}

@Serializable
data class Format(
    val id: String, // [a-z0-9]+(-[a-z0-9]+)*; also the output folder name
    val name: String,
    val group: FormatGroup,
    val width: Int,
    val height: Int, // 16..4096
    val safeArea: Insets? = null, // null: defaultSafeArea
    val inDefaultSet: Boolean = true // produced by a run that names no formats
)

/** The seven shapes a template lays out; every format falls into exactly one, decided by its width over its height. */
@Serializable
enum class AspectClass {
    @SerialName("skyscraper") SKYSCRAPER,
    @SerialName("tall") TALL,
    @SerialName("portrait") PORTRAIT,
    @SerialName("square") SQUARE,
    @SerialName("landscape") LANDSCAPE,
    @SerialName("wide") WIDE,
    @SerialName("strip") STRIP
}

/**
 * The class of a width x height artboard; each lower bound of a < 0.35 | 0.65 | 0.90 | 1.30 | 2.20 | 5.00 is inclusive.
 */
fun aspectClassOf(width: Int, height: Int): AspectClass {
    val a = width.toDouble() / height

    return when {
        a < 0.35 -> AspectClass.SKYSCRAPER
        a < 0.65 -> AspectClass.TALL
        a < 0.90 -> AspectClass.PORTRAIT
        a < 1.30 -> AspectClass.SQUARE
        a < 2.20 -> AspectClass.LANDSCAPE
        a < 5.00 -> AspectClass.WIDE
        else -> AspectClass.STRIP
    }
}

/** Every side max(0.06u, 4 px), where u is the shorter side. */
fun defaultSafeArea(width: Int, height: Int): Insets {
    val side = max(0.06 * min(width, height), 4.0)

    return Insets(
        top = side,
        right = side,
        bottom = side,
        left = side
    )
}

/** The format's own safe area, or the default for its size. */
fun safeAreaOf(format: Format): Insets = format.safeArea ?: defaultSafeArea(format.width, format.height)

/** The aspect class of the format's size. */
fun aspectClassOf(format: Format): AspectClass = aspectClassOf(format.width, format.height)
