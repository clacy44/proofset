package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.template.plan.proof.CutMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.SliverMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.WordsGroundMeasure

internal class Measured(
    val heroes: List<HeroMeasure>,
    val bands: List<BandMeasure>,
    val buttons: List<ButtonMeasure> = emptyList(),
    val cuts: List<CutMeasure> = emptyList(),
    val slivers: List<SliverMeasure> = emptyList(),
    val wordsLines: List<WordsLineMeasure> = emptyList(),
    val wordsGrounds: List<WordsGroundMeasure> = emptyList(),
    val plates: List<PlateMeasure> = emptyList(),
    val riderWords: List<RiderWordsMeasure> = emptyList()
)
