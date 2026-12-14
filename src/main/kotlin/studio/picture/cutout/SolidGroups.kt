package io.github.clacy44.creative.studio.picture.cutout

import kotlin.math.max
import kotlin.math.min

/** A group of solid pixels smaller than this share of the largest group is a speck. */
private const val SPECKLE_SHARE = 0.005

/**
 * The 8-connected groups of solid pixels of a picture. [label] says which group each pixel is in (-1 for a pixel that is
 * not solid) and [sizes] holds the pixel count of every group, in the order the groups are first met.
 */
internal class SolidGroups(
    val label: IntArray,
    val sizes: List<Int>
) {

    /** The pixel count of the largest group, or 0 when no pixel is solid. */
    val largest: Int = sizes.maxOrNull() ?: 0

    /** True when group [id] is not a speck: it is at least [SPECKLE_SHARE] of the largest group. */
    fun counts(id: Int): Boolean = sizes[id] >= SPECKLE_SHARE * largest

    /** How many groups are not specks. */
    val pieces: Int = sizes.indices.count { counts(it) }
}

/** The groups of the [w] by [h] pixels that [solidAt] calls solid. */
internal fun solidGroupsOf(w: Int, h: Int, solidAt: (Int) -> Boolean): SolidGroups {
    val label = IntArray(w * h) { -1 }
    val sizes = ArrayList<Int>()
    val queue = IntArray(label.size)

    for (start in label.indices) {
        if (!solidAt(start) || label[start] >= 0)
            continue

        val id = sizes.size
        label[start] = id
        var head = 0
        var tail = 0
        queue[tail++] = start

        while (head < tail) {
            val from = queue[head++]
            val x = from % w
            val y = from / w

            for (yy in max(0, y - 1)..min(h - 1, y + 1)) {
                for (xx in max(0, x - 1)..min(w - 1, x + 1)) {
                    val q = yy * w + xx

                    if (!solidAt(q) || label[q] >= 0)
                        continue

                    label[q] = id
                    queue[tail++] = q
                }
            }
        }

        sizes.add(tail)
    }

    return SolidGroups(label, sizes)
}
