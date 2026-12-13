package io.github.clacy44.creative.pipeline.template.plan.richness

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density

/**
 * The quantiles of the gain over the standard design (the density bands use the gain, not the richness) of the 64
 * plans of the richness calibration (RichnessCalibrationTest, the run printed "quantiles of gain over all 64 plans:
 * q10=-0.019 q35=0.014 q40=0.017 q65=0.051 q70=0.062", found in the test results of the richness calibration, where
 * the richness code is as it is here). They are written in as numbers: the bands
 * move only when a calibration is run again and its numbers are put here.
 */
private const val GAIN_Q10 = -0.019
private const val GAIN_Q35 = 0.014
private const val GAIN_Q40 = 0.017
private const val GAIN_Q65 = 0.051
private const val GAIN_Q70 = 0.062

/** The top of the rich band: no gain is richer than the band reaches. */
private const val GAIN_TOP = 1.0

/**
 * The range of gains a design of this density is aimed at: quiet from q10 to q40,
 * balanced from q35 to q70, rich from q65 up. The bands overlap on purpose: a design in the overlap suits either
 * density. The studio ranks the designs that passed by their distance to the band and the look-repair guard compares
 * it; a density is told and ranked, never a refusal.
 */
val Density.band: ClosedFloatingPointRange<Double>
    get() = when (this) {
        Density.QUIET -> GAIN_Q10..GAIN_Q40
        Density.BALANCED -> GAIN_Q35..GAIN_Q70
        Density.RICH -> GAIN_Q65..GAIN_TOP
    }
