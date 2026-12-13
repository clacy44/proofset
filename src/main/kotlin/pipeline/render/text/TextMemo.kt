package io.github.clacy44.creative.pipeline.render.text

import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.HAlign
import java.awt.Color
import java.awt.Font
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * The most extents a [TextMemo] holds: a distinct text, size, width and face each; the profile of a design makes about 5,500 (the bound
 * is 18 times that).
 */
internal const val EXTENT_LIMIT = 100_000

/** The most line-break records a [TextMemo] holds: each is a few numbers per line, so the bound is as high as the extents'. */
internal const val BREAKS_LIMIT = 100_000

/**
 * A font in a key, compared by identity: the registry hands out one object for a face for the life of a job, and two files that carry one
 * name never share an answer.
 */
internal class FontKey(val font: Font) {
    override fun equals(other: Any?): Boolean = other is FontKey && other.font === font

    override fun hashCode(): Int = System.identityHashCode(font)
}

/** A word set in its own face, as a key: the fields [layoutText] reads of a [WordRun]. */
internal data class RunKey(
    val start: Int,
    val end: Int,
    val font: FontKey?,
    val color: Color?,
    val scale: Double
)

internal fun WordRun.key(): RunKey = RunKey(start, end, font?.let { FontKey(it) }, color, scale)

/**
 * Every input of [layoutText]: the text as set (after its transform), the resolved face, the size, the column, the spacing, the line
 * limit, the locale, the run and the plate's pad.
 */
internal data class LayoutKey(
    val text: String,
    val font: FontKey,
    val size: Double,
    val maxWidth: Double,
    val letterSpacing: Double,
    val maxLines: Int?,
    val locale: Locale,
    val run: RunKey?,
    val insetEm: Double,
    val lineAccent: AccentLine?
)

/** Every input of [measureText] that [LayoutKey] does not hold: the line height, which the extent's height multiplies, and the alignment the lines stand in, which decides where their ink meets. */
internal data class ExtentKey(
    val layout: LayoutKey,
    val lineHeight: Double,
    val align: HAlign
)

/**
 * One broken line as plain numbers: where it starts in the text, how many characters it holds (0 for the line of an empty paragraph) and
 * how wide it is.
 */
internal data class BrokenLine(
    val start: Int,
    val length: Int,
    val width: Double
)

/** How a text breaks into lines, as plain numbers: the size reached, whether a word was too wide, the plate's pad and each line. */
internal data class LineBreaks(
    val size: Double,
    val wordTooWide: Boolean,
    val inset: Double,
    val lines: List<BrokenLine>
)

/** The breaks of a laid-out text, taken before they are stored: no JDK object goes with them. */
internal fun LaidOutText.toBreaks(): LineBreaks =
    LineBreaks(size, wordTooWide, inset, lines.map { BrokenLine(it.start, it.length, it.width) })

/** An answer that may be null (a text that does not fit has no extent), so that a miss and a stored null differ. */
internal class Kept<T>(val value: T?)

/**
 * What a job remembers of its text: the extent of a text in a column ([measureText]) and how a text breaks into lines ([layoutText]),
 * each a pure function of its key, so that the many builds of one design, which set the same words at the same sizes again and again,
 * measure them once. A job makes one and hands it down in its font registry ([FontRegistry.withTextMemo]); where none is handed down
 * nothing is remembered. No JDK text object is ever in the memo, only numbers and strings: a TextLayout's glyph vector is rewritten by
 * every draw at another transform, so one design's draw would change what another design's measure reads. A hit builds a new
 * [LaidOutText] whose lines make their layouts on the thread that asks for them. A font in a key is compared by identity. The maps are
 * concurrent (a job's designs run at the same time): two threads that compute the same key both compute it, the answers are equal, and
 * the first stored stays. When a map holds its limit, nothing more is added (nothing is evicted) and the text is measured as without a
 * memo. The memo counts its own hits, as state of the job's object.
 */
class TextMemo(
    private val extentLimit: Int = EXTENT_LIMIT,
    private val breaksLimit: Int = BREAKS_LIMIT
) {

    private val extents = ConcurrentHashMap<ExtentKey, Kept<TextExtent>>()
    private val breaks = ConcurrentHashMap<LayoutKey, Kept<LineBreaks>>()
    private val extentHits = AtomicLong()
    private val extentMisses = AtomicLong()
    private val breaksHits = AtomicLong()
    private val breaksMisses = AtomicLong()
    private val extentSkipped = AtomicLong()
    private val breaksSkipped = AtomicLong()

    internal fun extent(key: ExtentKey, compute: () -> TextExtent?): TextExtent? {
        extents[key]?.let {
            extentHits.incrementAndGet()
            return it.value
        }

        extentMisses.incrementAndGet()
        val value = compute()

        if (extents.size < extentLimit)
            extents.putIfAbsent(key, Kept(value))
        else
            extentSkipped.incrementAndGet()

        return value
    }

    /** The breaks stored for [key], or null when none are (a stored null answer is a [Kept] with no value). */
    internal fun breaksOf(key: LayoutKey): Kept<LineBreaks>? {
        val kept = breaks[key]

        if (kept != null)
            breaksHits.incrementAndGet()
        else
            breaksMisses.incrementAndGet()

        return kept
    }

    internal fun keep(key: LayoutKey, value: LineBreaks?) {
        if (breaks.size < breaksLimit)
            breaks.putIfAbsent(key, Kept(value))
        else
            breaksSkipped.incrementAndGet()
    }

    /** The distinct extents held, and how often one was asked for again. */
    val extentEntries: Int get() = extents.size
    val extentHitCount: Long get() = extentHits.get()
    val extentMissCount: Long get() = extentMisses.get()

    /** The distinct break records held, and how often one was asked for again. */
    val breaksEntries: Int get() = breaks.size
    val breaksHitCount: Long get() = breaksHits.get()
    val breaksMissCount: Long get() = breaksMisses.get()

    /** How many extents, and how many break records, were not stored because their map held its limit. */
    val extentSkippedCount: Long get() = extentSkipped.get()
    val breaksSkippedCount: Long get() = breaksSkipped.get()
}
