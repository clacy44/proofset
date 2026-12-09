package io.github.clacy44.creative.studio.brand.store

import java.awt.image.BufferedImage
import java.util.Random

/**
 * Up to [k] representative colors of [image] as "#RRGGBB", most common first: k-means on at most 20000 evenly spaced
 * opaque pixels (alpha at least 128). It is deterministic: the same picture always gives the same colors.
 */
fun suggestPalette(image: BufferedImage, k: Int = 5): List<String> {
    val total = image.width.toLong() * image.height
    val step = maxOf(1L, total / 20000)
    val samples = ArrayList<IntArray>()
    var index = 0L

    while (index < total) {
        val argb = image.getRGB((index % image.width).toInt(), (index / image.width).toInt())
        val opaque = (argb ushr 24) >= 128

        if (opaque)
            samples.add(intArrayOf((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF))

        index += step
    }

    if (samples.isEmpty())
        return emptyList()

    // k-means++ seeding with a fixed seed, then ten rounds of assign and move.
    val random = Random(42)
    val centers = ArrayList<DoubleArray>()
    centers.add(samples[random.nextInt(samples.size)].map { it.toDouble() }.toDoubleArray())

    while (centers.size < k) {
        val distances = samples.map { sample -> centers.minOf { center -> distance(sample, center) } }
        val sum = distances.sum()

        if (sum == 0.0)
            break // every remaining pixel already equals a center

        var pick = random.nextDouble() * sum
        var chosen = samples.size - 1

        for (i in distances.indices) {
            pick -= distances[i]

            if (pick <= 0) {
                chosen = i
                break
            }
        }

        centers.add(samples[chosen].map { it.toDouble() }.toDoubleArray())
    }

    val sizes = IntArray(centers.size)
    repeat(10) {
        val sums = Array(centers.size) { DoubleArray(3) }
        sizes.fill(0)

        for (sample in samples) {
            val nearest = centers.indices.minByOrNull { distance(sample, centers[it]) }!!
            sizes[nearest]++

            for (channel in 0..2)
                sums[nearest][channel] += sample[channel].toDouble()
        }

        for (c in centers.indices)
            if (sizes[c] > 0)
                for (channel in 0..2)
                    centers[c][channel] = sums[c][channel] / sizes[c]
    }

    return centers.indices
        .filter { sizes[it] > 0 }
        .sortedByDescending { sizes[it] }
        .map { c ->
            "#%02X%02X%02X".format(
                centers[c][0].toInt().coerceIn(0, 255),
                centers[c][1].toInt().coerceIn(0, 255),
                centers[c][2].toInt().coerceIn(0, 255)
            )
        }
}

private fun distance(a: IntArray, b: DoubleArray): Double {
    val dr = a[0] - b[0]
    val dg = a[1] - b[1]
    val db = a[2] - b[2]

    return dr * dr + dg * dg + db * db
}
