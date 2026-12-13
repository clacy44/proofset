package io.github.clacy44.creative.pipeline.template.plan.truth

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val ONLY = " Only this stroke is drawn: the other would meet something at some size or lie where another swath does."

/** A sentence that says the class [shape] draws the swath at [corners], with the claim that goes with it. */
private fun swathAt(shape: AspectClass, vararg corners: FrameCorner, only: Boolean = false): Mend {
    val named = corners.joinToString(" and ") { it.words } + if (corners.size == 1) " corner" else " corners"
    val sentence = "The ${shape.name.lowercase()} draws the swath at the $named: the corner it asks for would meet the words.${if (only) ONLY else ""}"

    return Mend(shape, MendKind.LAW_NOTE, sentence, DeviceClaim(RiderKind.SWATH, drawn = true, corners = corners.toList(), onlyThisStroke = only))
}

/** A size of a class that draws [kind] at [corners] and nothing else. */
private fun size(name: String, kind: RiderKind, vararg corners: FrameCorner, notes: List<String> = emptyList(), moves: List<String> = emptyList()) =
    SizeReading(name, mapOf(kind to corners.toSet()), notes, moves)

private fun bare(name: String) = SizeReading(name, emptyMap())

private fun sentencesOf(mends: List<Mend>): List<String> = mends.map { it.sentence }

/** The reading of the same size built with another creative's words: [kind] at [corners]. */
private fun other(name: String, kind: RiderKind, vararg corners: FrameCorner, notes: List<String> = emptyList(), moves: List<String> = emptyList()) =
    size(name, kind, *corners, notes = notes, moves = moves)

class TrueDeviceSentencesTest {
    @Test
    fun `a sentence that is true of every creative at every size of its class is kept as it was written`() {
        val claim = swathAt(AspectClass.WIDE, FrameCorner.TOP_RIGHT, FrameCorner.BOTTOM_LEFT)
        val sizes = listOf(
            size("728x90", RiderKind.SWATH, FrameCorner.TOP_RIGHT, FrameCorner.BOTTOM_LEFT),
            size("970x250", RiderKind.SWATH, FrameCorner.BOTTOM_LEFT, FrameCorner.TOP_RIGHT)
        )

        val told = trueDeviceSentences(listOf(claim), mapOf(AspectClass.WIDE to sizes))

        assertEquals(1, told.size)
        assertSame(claim, told.single())
    }

    @Test
    fun `a sentence that names corners the class does not draw says the corners it draws, and the builders reason for a stroke it moved`() {
        val claim = swathAt(AspectClass.LANDSCAPE, FrameCorner.BOTTOM_RIGHT)
        val moved = "its stroke was moved from the bottom left corner to the bottom right corner: the words, the logo, the badge or the product stand there; it is not left out"
        val sizes = listOf(
            size("1200x628", RiderKind.SWATH, FrameCorner.TOP_RIGHT, FrameCorner.BOTTOM_RIGHT, moves = listOf(moved)),
            size("1920x1080", RiderKind.SWATH, FrameCorner.TOP_RIGHT, FrameCorner.BOTTOM_RIGHT, moves = listOf(moved))
        )

        val told = trueDeviceSentences(listOf(claim), mapOf(AspectClass.LANDSCAPE to sizes)).single()

        assertEquals(
            "The landscape draws the swath at the top right and bottom right corners: its stroke was moved from the bottom left corner to the bottom right corner because the words, the logo, the badge or the product stand there; it is not left out.",
            told.sentence
        )
        assertEquals(listOf(FrameCorner.TOP_RIGHT, FrameCorner.BOTTOM_RIGHT), told.claim?.corners)
    }

    @Test
    fun `a sentence that says only one stroke is drawn no longer says it where a second stroke is drawn, and keeps it where it is true`() {
        val claim = swathAt(AspectClass.WIDE, FrameCorner.TOP_RIGHT, only = true)

        val second = trueDeviceSentences(
            listOf(claim),
            mapOf(AspectClass.WIDE to listOf(size("728x90", RiderKind.SWATH, FrameCorner.TOP_RIGHT, FrameCorner.BOTTOM_LEFT)))
        ).single()
        val alone = trueDeviceSentences(
            listOf(claim),
            mapOf(AspectClass.WIDE to listOf(size("728x90", RiderKind.SWATH, FrameCorner.TOP_RIGHT)))
        ).single()

        assertEquals("The wide format draws the swath at the top right and bottom left corners.", second.sentence)
        assertFalse("Only this stroke" in second.sentence)
        assertSame(claim, alone)
        assertTrue("Only this stroke" in alone.sentence)
    }

    @Test
    fun `a sentence about a class and a device that another sentence takes out is dropped, and the removal stays`() {
        val bandSentence = "The tall draws the band rider on the photograph's side: on a straight seam it lies flush with the seam, where the words do not stand."
        val drawn = Mend(AspectClass.TALL, MendKind.LAW_NOTE, bandSentence, DeviceClaim(RiderKind.BAND, drawn = true))
        val removal = Mend(
            AspectClass.TALL,
            MendKind.RIDER_REMOVED,
            "tall: rider 1, the band, was taken out because it lay under or beside the words however it was moved or made fainter.",
            DeviceClaim(RiderKind.BAND, drawn = false)
        )
        val skyscraper = Mend(AspectClass.SKYSCRAPER, MendKind.LAW_NOTE, bandSentence.replace("tall", "skyscraper"), DeviceClaim(RiderKind.BAND, drawn = true))
        val outline = Mend(AspectClass.TALL, MendKind.LAW_NOTE, "The tall draws the outline rider.", DeviceClaim(RiderKind.OUTLINE, drawn = true))
        val readings = mapOf(
            AspectClass.TALL to listOf(size("600x1500", RiderKind.OUTLINE, FrameCorner.TOP_LEFT), size("1080x1920", RiderKind.OUTLINE, FrameCorner.TOP_LEFT)),
            AspectClass.SKYSCRAPER to listOf(size("300x1050", RiderKind.BAND, FrameCorner.TOP_RIGHT))
        )

        val told = trueDeviceSentences(listOf(drawn, removal, skyscraper, outline), readings)

        assertEquals(listOf(removal, skyscraper, outline), told)
    }

    @Test
    fun `a device drawn at no size with no removal says the class leaves it out, with the builders own sentence or the reason the class was cleared`() {
        val claim = Mend(AspectClass.SQUARE, MendKind.LAW_NOTE, "The square draws the dots at the bottom left corner: a reason.", DeviceClaim(RiderKind.DOTS, drawn = true, corners = listOf(FrameCorner.BOTTOM_LEFT)))
        val said = "The square leaves out the dots: no corner holds them whole on a ground where they reach 3.00 to 1, clear of the words, the logo, the badge and the product."
        val withNote = listOf(SizeReading("1080x1080", emptyMap(), notes = listOf(said)), SizeReading("1200x1200", emptyMap(), notes = listOf(said)))

        val builder = trueDeviceSentences(listOf(claim), mapOf(AspectClass.SQUARE to withNote)).single()

        assertEquals(said, builder.sentence)
        assertFalse(builder.claim?.drawn ?: true)

        val clearing = Mend(
            AspectClass.TALL,
            MendKind.FILL,
            "The tall sets the photograph in a window beside the words, so that the product stands clear of them.",
            DeviceClaim(device = null, drawn = false, reason = "the photograph is set in a window beside the words")
        )
        val tall = Mend(AspectClass.TALL, MendKind.LAW_NOTE, "The tall draws the dots at the bottom right corner: a reason.", DeviceClaim(RiderKind.DOTS, drawn = true))
        val cleared = trueDeviceSentences(listOf(tall, clearing), mapOf(AspectClass.TALL to listOf(bare("600x1500"), bare("1080x1920"))))

        assertEquals(listOf("The tall format leaves out the dots: the photograph is set in a window beside the words.", clearing.sentence), sentencesOf(cleared))

        val plain = trueDeviceSentences(listOf(tall), mapOf(AspectClass.TALL to listOf(bare("600x1500")))).single()

        assertEquals("The tall format leaves out the dots: the layout draws none of it.", plain.sentence)
    }

    @Test
    fun `dots the builder moved to another corner are told with the builders own sentence`() {
        val claim = Mend(
            AspectClass.SQUARE,
            MendKind.LAW_NOTE,
            "The square draws the dots at the top left corner: a reason.",
            DeviceClaim(RiderKind.DOTS, drawn = true, corners = listOf(FrameCorner.TOP_LEFT))
        )
        val moved = "The square draws the dots at the bottom right corner: at the top left corner they would lie on the photograph or meet something."
        val sizes = listOf(size("1080x1080", RiderKind.DOTS, FrameCorner.BOTTOM_RIGHT, notes = listOf(moved)))

        val told = trueDeviceSentences(listOf(claim), mapOf(AspectClass.SQUARE to sizes)).single()

        assertEquals(moved, told.sentence)
    }

    @Test
    fun `where the sizes of a class differ one sentence names the sizes that differ and the other sizes of the class`() {
        val claim = swathAt(AspectClass.TALL, FrameCorner.BOTTOM_RIGHT)
        val sizes = listOf(
            size("300x600", RiderKind.SWATH, FrameCorner.TOP_LEFT),
            size("1080x1350", RiderKind.SWATH, FrameCorner.TOP_LEFT),
            size("1080x1920", RiderKind.SWATH, FrameCorner.BOTTOM_RIGHT),
            size("1200x1800", RiderKind.SWATH, FrameCorner.BOTTOM_RIGHT),
            size("600x1500", RiderKind.SWATH, FrameCorner.BOTTOM_RIGHT)
        )

        val told = trueDeviceSentences(listOf(claim), mapOf(AspectClass.TALL to sizes)).single()

        assertEquals("At 300x600 and 1080x1350 the tall format draws the swath at the top left corner; at the other tall sizes it draws the swath at the bottom right corner.", told.sentence)
    }

    @Test
    fun `a class drawn at some sizes and not at others names the sizes that leave the device out`() {
        val claim = Mend(AspectClass.WIDE, MendKind.LAW_NOTE, "The wide draws the band rider on the photograph's side.", DeviceClaim(RiderKind.BAND, drawn = true))
        val sizes = listOf(size("728x90", RiderKind.BAND, FrameCorner.TOP_LEFT), size("970x250", RiderKind.BAND, FrameCorner.BOTTOM_RIGHT), bare("1920x1000"))

        val told = trueDeviceSentences(listOf(claim), mapOf(AspectClass.WIDE to sizes)).single()

        assertEquals("At 1920x1000 the wide format leaves out the band rider; at the other wide sizes it draws the band rider.", told.sentence)
    }

    @Test
    fun `a sentence of a class that was not built, and a sentence that claims nothing, stay as they are`() {
        val claim = swathAt(AspectClass.STRIP, FrameCorner.TOP_LEFT)
        val plain = Mend(AspectClass.STRIP, MendKind.FILL, "The strip leaves out the badge: it has no room for one.")

        val told = trueDeviceSentences(listOf(claim, plain), mapOf(AspectClass.WIDE to listOf(bare("728x90"))))

        assertEquals(listOf(claim, plain), told)
    }

    @Test
    fun `creatives that draw the swath at different corners are told without a corner and without the words or the product that move it`() {
        val claim = swathAt(AspectClass.TALL, FrameCorner.BOTTOM_RIGHT)
        val sizes = listOf(size("1080x1920", RiderKind.SWATH, FrameCorner.BOTTOM_RIGHT), other("1080x1920", RiderKind.SWATH, FrameCorner.TOP_RIGHT))

        val told = trueDeviceSentences(listOf(claim), mapOf(AspectClass.TALL to sizes)).single()

        assertEquals("The tall format draws the swath; where it stands follows the words and the product.", told.sentence)
        assertEquals(emptyList(), told.claim?.corners)
        assertTrue(told.claim?.drawn ?: false)
    }

    @Test
    fun `a device one creative draws and another does not is told as drawn where the words and the product leave it room`() {
        val claim = Mend(AspectClass.WIDE, MendKind.LAW_NOTE, "The wide draws the band rider on the photograph's side.", DeviceClaim(RiderKind.BAND, drawn = true))
        val sizes = listOf(size("728x90", RiderKind.BAND, FrameCorner.TOP_LEFT), bare("728x90"), size("970x250", RiderKind.BAND, FrameCorner.TOP_LEFT), bare("970x250"))

        val told = trueDeviceSentences(listOf(claim), mapOf(AspectClass.WIDE to sizes)).single()

        assertEquals("The wide format draws the band rider where the words and the product leave it room.", told.sentence)
    }

    @Test
    fun `a sentence that says a device is left out is told again where some creative draws it`() {
        val claim = Mend(AspectClass.SQUARE, MendKind.LAW_NOTE, "The square leaves out the swath: the layout draws none of it.", DeviceClaim(RiderKind.SWATH, drawn = false))
        val none = trueDeviceSentences(listOf(claim), mapOf(AspectClass.SQUARE to listOf(bare("1080x1080"), bare("1080x1080"))))
        val some = trueDeviceSentences(
            listOf(claim),
            mapOf(AspectClass.SQUARE to listOf(bare("1080x1080"), size("1080x1080", RiderKind.SWATH, FrameCorner.TOP_LEFT)))
        ).single()

        assertEquals(listOf(claim), none)
        assertEquals("The square draws the swath where the words and the product leave it room.", some.sentence)
        assertTrue(some.claim?.drawn ?: false)
    }

    @Test
    fun `the reason for a moved stroke is told only where every creative moved it`() {
        val claim = swathAt(AspectClass.LANDSCAPE, FrameCorner.TOP_RIGHT)
        val moved = "its stroke was moved from the top left corner to the top right corner: the words stand there; it is not left out"
        val sizes = listOf(
            size("1200x628", RiderKind.SWATH, FrameCorner.BOTTOM_RIGHT, moves = listOf(moved)),
            other("1200x628", RiderKind.SWATH, FrameCorner.BOTTOM_RIGHT)
        )

        val told = trueDeviceSentences(listOf(claim), mapOf(AspectClass.LANDSCAPE to sizes)).single()

        assertEquals("The landscape draws the swath at the bottom right corner.", told.sentence)
    }

    @Test
    fun `a campaign too large to read tells a corner with the form that names none, a device that is drawn with the other, and leaves the rest`() {
        val corner = swathAt(AspectClass.TALL, FrameCorner.BOTTOM_RIGHT)
        val again = swathAt(AspectClass.TALL, FrameCorner.TOP_LEFT)
        val presence = Mend(AspectClass.WIDE, MendKind.LAW_NOTE, "The wide draws the band rider on the photograph's side.", DeviceClaim(RiderKind.BAND, drawn = true))
        val removal = Mend(AspectClass.TALL, MendKind.RIDER_REMOVED, "tall: rider 1, the band, was taken out.", DeviceClaim(RiderKind.BAND, drawn = false))
        val plain = Mend(AspectClass.STRIP, MendKind.FILL, "The strip leaves out the badge: it has no room for one.")

        val told = trueDeviceSentences(listOf(corner, again, presence, removal, plain), null)

        assertEquals(
            listOf(
                "The tall format draws the swath; where it stands follows the words and the product.",
                "The wide format draws the band rider where the words and the product leave it room.",
                removal.sentence,
                plain.sentence
            ),
            sentencesOf(told)
        )
    }
}
