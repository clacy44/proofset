package io.github.clacy44.creative.studio.picture.cutout

/** What applying a service's mask to a photograph came to. */
sealed interface MaskOutcome {
    /** The cut-out [made]; [severalThings] when the mask kept more than one thing and all of them were kept. */
    class Cut(
        val made: CutOutcome.CutOut,
        val severalThings: Boolean
    ) : MaskOutcome

    /** No cut-out could be made; [problem] says why. */
    class Unusable(val problem: MaskProblem) : MaskOutcome
}
