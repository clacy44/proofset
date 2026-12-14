package io.github.clacy44.creative.studio.workspace.seed

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject

/**
 * examples/<brand>/layout.json: a design a model made for the brand's example campaign, and what is known of how it was
 * made. The [id] is the example's own, in the form of a made layout's id. The [plan] is checked and proved again on
 * this machine by the step that finishes the example campaigns after the first start, so nothing stored here is trusted.
 */
@Serializable
internal data class ExampleLayout(
    val id: String,
    val provider: String,
    val model: String,
    val promptVersion: Int,
    val direction: String,
    val style: String? = null,
    val density: String? = null,
    val path: String? = null,
    val cast: String? = null,
    val castReason: String? = null,
    val plan: JsonObject
)

/** The file of the layout of the example brand folder [brandFolder]. */
internal fun exampleLayoutFile(brandFolder: Path): Path = brandFolder.resolve("layout.json")

/** The layout [file] holds; a file that cannot be read is a [SeedException] that names it. */
internal fun readExampleLayout(file: Path): ExampleLayout =
    try {
        picturesJson.decodeFromString(ExampleLayout.serializer(), Files.readString(file))
    } catch (e: SerializationException) {
        val reason = e.message?.lineSequence()?.first()

        throw SeedException("examples/${file.parent.fileName}/${file.fileName} is not a valid layout file: $reason")
    }
