package io.github.clacy44.creative.studio.font.inspect

import java.awt.Font
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream

private const val TRIAL_SIZE = 48f
private const val TRIAL_WIDTH = 512
private const val TRIAL_HEIGHT = 128
private const val TRIAL_BASELINE = 80

/**
 * The file as the JDK's font reader makes it, and proved by drawing the family's name and "Aa0" once at 48 px: the
 * reader must accept it and the face must hold more than one glyph. Call it only for bytes [checkFontFile] accepted, and
 * off the request thread (the reader and the drawing are the slow and the heavy part). The reader gets the bytes as a
 * stream, so no file of the studio is held open. Whatever goes wrong inside is refused as a file that cannot be read.
 *
 * What this leaves behind: the JDK's reader writes a temporary copy of every file it accepts into the system's temporary
 * folder and removes it only when the process ends cleanly; measured, collecting the font does not remove it. So the copy
 * of an accepted font lives as long as the process (the studio keeps the font), and a process that ends without a clean
 * exit leaves every copy. A file the JDK's reader refuses leaves none. The refusals that need only the file's own face
 * and its digest, and the refusal of a file with no glyphs or whose glyph count its loca table does not bear out
 * ([checkFontFile] reads both), are made before this runs, so a repeated attempt with a file that is refused for one of
 * them costs no copy; a second add of the same family that wins the race for the lock is refused after this has run and
 * leaves one. The glyph count the reader gives is the file's own maxp count, which [checkFontFile] has already checked
 * against the loca table, so the test here is not a second check of the file: it guards only against a reader that counts
 * otherwise.
 */
fun parseFont(bytes: ByteArray, family: String): Font {
    try {
        val font = Font.createFont(Font.TRUETYPE_FONT, ByteArrayInputStream(bytes))

        val image = BufferedImage(TRIAL_WIDTH, TRIAL_HEIGHT, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()

        try {
            graphics.font = font.deriveFont(TRIAL_SIZE)
            graphics.drawString("$family Aa0", 16, TRIAL_BASELINE)
        } finally {
            graphics.dispose()
        }

        if (font.numGlyphs <= 1)
            throw unreadableFont("no_glyphs")

        return font
    } catch (e: FontRefusal) {
        throw e
    } catch (_: Exception) {
        throw unreadableFont("reader")
    }
}
