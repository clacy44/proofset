package io.github.clacy44.creative.studio.picture.photoroom

/**
 * Who makes the backdrop of a separation whose cut-out is not the studio's own, as it was decided when the job was
 * accepted: the page tells the person this before the click, so a job that waits in the queue does what was said.
 */
internal sealed interface BackdropMaker {

    /** A picture provider draws it from the photograph: [provider] is its id and [label] its name for a sentence. */
    class Draws(val provider: String, val label: String) : BackdropMaker

    /** It is a plain color, and the backdrop stage ends with [ending]. */
    class Plain(val ending: String) : BackdropMaker
}
