package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.Frame
import kotlin.math.max
import kotlin.math.min

/** How far a corner mark of the roomy classes (all but the tall and the skyscraper) reaches at its full size, as a share of the short side. */
private const val ROOMY_NOMINAL = 0.45

/** How far a corner mark of the tall, the story and the skyscraper reaches at its full size, as a share of the short side. */
private const val UPRIGHT_NOMINAL = 0.55

/** The least reach the builder fits a corner mark at before it leaves it out, as a share of the short side, in the roomy classes. */
private const val ROOMY_FLOOR = 0.22

/** The same in the tall, the story and the skyscraper. */
private const val UPRIGHT_FLOOR = 0.28

/** How much a fitted stroke's thickness is of its reach. */
internal const val FIT_STROKE_THICKNESS = 0.45

/** The step by which the reach is made smaller until a part keeps clear, as a share of the class's nominal reach. */
private const val REACH_STEP = 0.10

/** Whether the builder fits the corner marks of [shape] size by size; the wide banner and the strip keep the marks and numbers they always had. */
internal fun cornerFitted(shape: AspectClass): Boolean = shape != AspectClass.WIDE && shape != AspectClass.STRIP

/** The reach, as a share of the short side, of a corner mark of [shape] at its full size. */
internal fun cornerNominal(shape: AspectClass): Double = if (shape == AspectClass.TALL || shape == AspectClass.SKYSCRAPER) UPRIGHT_NOMINAL else ROOMY_NOMINAL

/** The reach, as a share of the short side, under which a corner mark of [shape] is a thin one. */
internal fun cornerFloor(shape: AspectClass): Double = if (shape == AspectClass.TALL || shape == AspectClass.SKYSCRAPER) UPRIGHT_FLOOR else ROOMY_FLOOR

/** The least a corner stroke of the wide banner reaches along its longer drawn side, as a share of the short side: a shorter one reads as a stub, not as a stroke. */
private const val WIDE_STROKE_LEAST = 0.4

/** The reach, as a share of the short side, under which a corner stroke of [shape] is not drawn: [WIDE_STROKE_LEAST] in the wide banner, the floor of the class elsewhere. */
internal fun strokeFloor(shape: AspectClass): Double = if (shape == AspectClass.WIDE) WIDE_STROKE_LEAST else cornerFloor(shape)

/**
 * The reaches, in pixels, a corner mark of [shape] that asks for [length] (from 0 to 1, the share of the class's nominal reach it
 * may grow to) is tried at, the largest first: from the nominal (at least the floor of the class) down in steps of a tenth of the
 * nominal to the floor, then on down in the same steps to [CORNER_MINIMUM], the least the laws test, which is last. None is under [DEVICE_SHAPE_MIN_PX]:
 * a part that reaches less is a chip, and where no reach is left the part is not drawn.
 */
internal fun cornerReaches(shape: AspectClass, length: Double, frame: Frame): List<Double> {
    val nominal = cornerNominal(shape)
    val floor = cornerFloor(shape)
    val step = REACH_STEP * nominal
    val shares = buildList {
        var share = max(floor, min(length, 1.0) * nominal)

        // The steps stop when the next would land within half a step of the floor: the floor itself is then the step (no 0.225 beside 0.22).
        while (share >= floor + step / 2 - EPSILON) {
            add(share)
            share -= step
        }

        add(floor)

        var under = floor - step

        while (under > CORNER_MINIMUM + EPSILON) {
            add(under)
            under -= step
        }

        add(CORNER_MINIMUM)
    }

    return shares.map { it * frame.u }.filter { it >= DEVICE_SHAPE_MIN_PX }.distinct()
}

private const val EPSILON = 1e-9
