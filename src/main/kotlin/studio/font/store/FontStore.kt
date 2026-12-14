package io.github.clacy44.creative.studio.font.store

import io.github.clacy44.creative.studio.font.model.AddedFont
import io.github.clacy44.creative.studio.font.model.AddedFontIndex
import io.github.clacy44.creative.studio.font.model.FontScope
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.childFolders
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

private const val INDEX_FILE = "fonts.json"

/**
 * The added fonts on disk: fonts/<id>.ttf and fonts/fonts.json for the studio, and the same under brands/<brandId> for
 * a brand kit. Every write goes through the [Workspace], so a bucket receives it first. A file is stored under its own
 * id and never under the name it came with.
 */
class FontStore(private val ws: Workspace) {

    private fun folderNames(scope: FontScope): Array<String> = when (scope) {
        FontScope.Studio -> arrayOf("fonts")
        is FontScope.Kit -> arrayOf("brands", scope.brandId, "fonts")
    }

    /** The font file of [fontId] in [scope]; it need not exist. */
    fun fileOf(scope: FontScope, fontId: String): Path = ws.resolve(*folderNames(scope), "$fontId.ttf")

    /** The index file of [scope]; it need not exist. */
    fun indexFile(scope: FontScope): Path = ws.resolve(*folderNames(scope), INDEX_FILE)

    /** The fonts of [scope] in the order they were added; none when it has no index. */
    fun index(scope: FontScope): List<AddedFont> = ws.readJson<AddedFontIndex>(indexFile(scope))?.fonts.orEmpty()

    /** The brand kits that have an index of fonts. */
    fun kitsWithFonts(): List<String> = childFolders(ws.resolve("brands"))
        .filter { Files.isRegularFile(it.resolve("fonts").resolve(INDEX_FILE)) }
        .map { it.fileName.toString() }
        .sorted()

    /** Stores the file of [font] and then its entry in the index of [scope]: a crash between the two leaves a file no index names. */
    fun add(scope: FontScope, font: AddedFont, bytes: ByteArray) {
        ws.createBytes(fileOf(scope, font.id), bytes)
        writeIndex(scope, index(scope) + font)
    }

    /** Replaces the index of [scope] with [fonts]. */
    fun writeIndex(scope: FontScope, fonts: List<AddedFont>) = ws.writeJsonAtomic(indexFile(scope), AddedFontIndex(fonts))

    /** Removes the file of [fontId]; nothing happens when it is not there. */
    fun deleteFile(scope: FontScope, fontId: String) = ws.delete(fileOf(scope, fontId))

    /** The bytes of the file of [fontId], or null when it is gone or cannot be read. */
    fun readFile(scope: FontScope, fontId: String): ByteArray? = try {
        Files.readAllBytes(fileOf(scope, fontId))
    } catch (_: IOException) {
        null
    }
}
