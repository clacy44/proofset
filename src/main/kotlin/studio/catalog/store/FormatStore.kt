package io.github.clacy44.creative.studio.catalog.store

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.loadCustomFormats
import io.github.clacy44.creative.studio.workspace.Workspace
import kotlinx.serialization.builtins.ListSerializer

private val formatListSerializer = ListSerializer(Format.serializer())

/** workspace/formats.json: the user's own formats (group CUSTOM), kept beside the pipeline's built-in presets. */
class FormatStore(private val ws: Workspace) {

    /** The presets, in table order. */
    fun presets(): List<Format> = builtInFormats()

    /** The user's own formats; none when the file does not exist. Read with the pipeline's own validation. */
    fun custom(): List<Format> = loadCustomFormats(ws.formatsFile)

    /** The presets, then the custom ones. */
    fun all(): List<Format> = presets() + custom()

    fun find(id: String): Format? = all().firstOrNull { it.id == id }

    @Synchronized
    fun add(format: Format) = ws.writeJsonAtomic(ws.formatsFile, custom() + format, formatListSerializer)

    @Synchronized
    fun remove(id: String) = ws.writeJsonAtomic(
        ws.formatsFile,
        custom().filterNot { it.id == id },
        formatListSerializer
    )
}
