package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.reduceTo
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

// What the studio measures of a product photograph, and the rules a layout must meet to show that product well. Every
// number below is a first estimate: the four built-in templates meet them on the seeded photograph (PlanPictureTest),
// and a number moves only on that evidence.

/** The longest side, in pixels, of the copy of a photograph that is measured. */
const val PICTURE_SCAN_SIDE = 256

/**
 * The border band that gives the photograph's ground: this share of each edge, at least [PICTURE_BORDER_MIN] pixels.
 */
const val PICTURE_BORDER_SHARE = 0.03

const val PICTURE_BORDER_MIN = 2

/**
 * A pixel is foreground when its largest difference in one color channel from the ground is more than this (of 255).
 */
const val PICTURE_FOREGROUND_DISTANCE = 28

/** The ground is plain when at least this share of the border band is within [PICTURE_FOREGROUND_DISTANCE] of it. */
const val PICTURE_PLAIN_SHARE = 0.92

/**
 * A row or column is occupied when at least this share of its pixels (and at least [PICTURE_OCCUPIED_MIN] of them) are
 * foreground.
 */
const val PICTURE_OCCUPIED_SHARE = 0.015

const val PICTURE_OCCUPIED_MIN = 2

/**
 * The second pass: inside the box the first pass found, a row or column belongs to the product only when this share of
 * the box's other side is foreground. A cast shadow that runs out from under the product is a few pixels thick and
 * fails this; the product's own rows and columns, including a thin product's, are the whole of the box's other side and
 * pass.
 */
const val PICTURE_BODY_SHARE = 0.10

/**
 * A pack shot's subject covers between these shares of the photograph's area, and touches at most [PICTURE_MAX_TOUCHED]
 * of its four edges.
 */
const val PICTURE_MIN_AREA = 0.02

const val PICTURE_MAX_AREA = 0.75

const val PICTURE_MAX_TOUCHED = 2

/** A rectangle in fractions of a picture: [x] and [w] of its width, [y] and [h] of its height. */
data class Frac(
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double
)

/**
 * What the studio knows of a photograph: its size, whether it shows one product on a plain ground
 * ([PictureKind.PACK_SHOT]) or anything else ([PictureKind.SCENE]), where the product is ([subject], with no padding)
 * and the [ground] color (only for a pack shot). A pack shot's subject is measured from its pixels; a scene has none
 * unless the model located the product in it (SubjectLocator), when it keeps its kind and carries the located box as
 * its subject ([located]).
 */
data class PictureFacts(
    val width: Int,
    val height: Int,
    val kind: PictureKind,
    val subject: Frac?,
    val ground: Color?
)

/**
 * True for a scene whose product was located: it is not a pack shot, and it has a subject box that is approximate,
 * where a pack shot's is measured.
 */
val PictureFacts.located: Boolean get() = kind == PictureKind.SCENE && subject != null

/** True for a pack shot or a product on its own backdrop, with its exact subject. */
internal val PictureFacts.measured: Boolean
    get() = (kind == PictureKind.PACK_SHOT || kind == PictureKind.PRODUCT) && subject != null

/**
 * Where the product of this single photograph is, as the layout builder takes it ([HeroSubject]): the measured subject
 * of a pack shot, or the located one of a scene, in the photograph's own size. Null for a cut-out pair
 * ([PictureKind.PRODUCT], whose product the layout places itself) and where nothing was located.
 */
fun PictureFacts.heroSubject(): HeroSubject? {
    val box = subject ?: return null

    if (kind == PictureKind.PRODUCT)
        return null

    return HeroSubject(
        width = width,
        height = height,
        x = box.x,
        y = box.y,
        w = box.w,
        h = box.h,
        scene = kind == PictureKind.SCENE
    )
}

/**
 * The scene of [this] photograph with [box] as the product's place in it; the facts of a pack shot are never changed.
 */
fun PictureFacts.locatedAt(box: Frac): PictureFacts = if (kind == PictureKind.SCENE) copy(subject = box) else this

/**
 * A photograph's facts with the name the request gives it ([label], such as "product 1") and the asset that holds it.
 */
class LabeledFacts(
    val label: String,
    val asset: String,
    val facts: PictureFacts
)

/**
 * Measures a photograph: a copy of at most [PICTURE_SCAN_SIDE] pixels is scanned; the ground is the median color of
 * the border band; a pixel far from it is foreground; the subject is the first to the last occupied row and column,
 * found in two passes (a loose one over the whole copy, then a strict one inside the box it found,
 * [PICTURE_BODY_SHARE], which sheds a cast shadow). A pack shot has a plain ground and one subject that is neither
 * tiny, nor most of the picture, nor against more than two edges; every other photograph is a scene with no subject.
 * Transparent pixels are taken as white.
 */
fun measurePicture(image: BufferedImage): PictureFacts {
    val scan = scanCopy(image)
    val w = scan.width
    val h = scan.height
    val pixels = IntArray(w * h)
    scan.getRGB(0, 0, w, h, pixels, 0, w)
    val colors = Array(w * h) { whiteBlended(pixels[it]) }

    val bandCols = max(PICTURE_BORDER_MIN, ceil(PICTURE_BORDER_SHARE * w).toInt())
    val bandRows = max(PICTURE_BORDER_MIN, ceil(PICTURE_BORDER_SHARE * h).toInt())
    val inBand = { x: Int, y: Int -> x < bandCols || x >= w - bandCols || y < bandRows || y >= h - bandRows }
    val band = (0 until h).flatMap { y -> (0 until w).filter { x -> inBand(x, y) }.map { x -> colors[y * w + x] } }
    val ground = Color(median(band.map { it[0] }), median(band.map { it[1] }), median(band.map { it[2] }))
    val far = BooleanArray(w * h) { distance(colors[it], ground) > PICTURE_FOREGROUND_DISTANCE }
    val plain = band.count { distance(it, ground) <= PICTURE_FOREGROUND_DISTANCE } >= PICTURE_PLAIN_SHARE * band.size
    val scene = PictureFacts(
        width = image.width,
        height = image.height,
        kind = PictureKind.SCENE,
        subject = null,
        ground = null
    )

    if (!plain)
        return scene

    val rough = occupied(
        far = far,
        w = w,
        xs = 0 until w,
        ys = 0 until h,
        share = PICTURE_OCCUPIED_SHARE
    )

    if (rough.columns.isEmpty() || rough.rows.isEmpty())
        return scene

    val (cols, rows) = occupied(
        far = far,
        w = w,
        xs = rough.columns.first()..rough.columns.last(),
        ys = rough.rows.first()..rough.rows.last(),
        share = PICTURE_BODY_SHARE
    )

    if (rows.isEmpty() || cols.isEmpty())
        return scene

    val subject = Frac(
        x = cols.first().toDouble() / w,
        y = rows.first().toDouble() / h,
        w = (cols.last() + 1 - cols.first()).toDouble() / w,
        h = (rows.last() + 1 - rows.first()).toDouble() / h
    )
    val touched = listOf(
        cols.first() < bandCols,
        cols.last() >= w - bandCols,
        rows.first() < bandRows,
        rows.last() >= h - bandRows
    ).count { it }
    val area = subject.w * subject.h

    if (area !in PICTURE_MIN_AREA..PICTURE_MAX_AREA || touched > PICTURE_MAX_TOUCHED)
        return scene

    return PictureFacts(
        width = image.width,
        height = image.height,
        kind = PictureKind.PACK_SHOT,
        subject = subject,
        ground = ground
    )
}

/** The [columns] and [rows] of a window that hold foreground. */
private data class OccupiedCells(
    val columns: List<Int>,
    val rows: List<Int>
)

/**
 * The columns and rows of the window [xs] by [ys] that hold at least [share] of its rows or columns, and at least
 * [PICTURE_OCCUPIED_MIN] pixels, of foreground.
 */
private fun occupied(
    far: BooleanArray,
    w: Int,
    xs: IntRange,
    ys: IntRange,
    share: Double
): OccupiedCells {
    val colsNeeded = max(PICTURE_OCCUPIED_MIN.toDouble(), share * ys.count())
    val cols = xs.filter { x -> ys.count { y -> far[y * w + x] } >= colsNeeded }
    val rowsNeeded = max(PICTURE_OCCUPIED_MIN.toDouble(), share * xs.count())
    val rows = ys.filter { y -> xs.count { x -> far[y * w + x] } >= rowsNeeded }

    return OccupiedCells(cols, rows)
}

private fun scanCopy(image: BufferedImage): BufferedImage {
    val longest = max(image.width, image.height)

    if (longest <= PICTURE_SCAN_SIDE)
        return image

    val factor = PICTURE_SCAN_SIDE.toDouble() / longest
    val width = max(1, (image.width * factor).roundToInt())
    val height = max(1, (image.height * factor).roundToInt())

    return reduceTo(image, width, height)
}

/** The red, green and blue of an ARGB pixel laid over white. */
private fun whiteBlended(argb: Int): IntArray {
    val alpha = (argb ushr 24) / 255.0
    fun over(channel: Int) = (channel * alpha + 255 * (1 - alpha)).roundToInt()

    return intArrayOf(over((argb shr 16) and 0xFF), over((argb shr 8) and 0xFF), over(argb and 0xFF))
}

private fun median(values: List<Int>): Int = values.sorted()[values.size / 2]

private fun distance(color: IntArray, ground: Color): Int =
    maxOf(abs(color[0] - ground.red), abs(color[1] - ground.green), abs(color[2] - ground.blue))

internal fun luminance(color: Color): Double {
    fun channel(value: Int): Double = (value / 255.0).let {
        if (it <= 0.03928)
            it / 12.92
        else
            ((it + 0.055) / 1.055).pow(2.4)
    }

    return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
}

internal fun percent(share: Double): Int = (share * 100).roundToInt()

internal fun drawnSubject(facts: PictureFacts, subject: Frac, window: Box, source: Box): Box {
    val ratio = window.width / source.width
    val x = window.x + (subject.x * facts.width - source.x) * ratio
    val y = window.y + (subject.y * facts.height - source.y) * ratio

    return Box(
        x = x,
        y = y,
        width = subject.w * facts.width * ratio,
        height = subject.h * facts.height * ratio
    )
}
