package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

/**
 * What a design is told when the studio built it and another design of the same request at every size and found their arrangement the same: [other] is the
 * number of the other layout, [shared] are the ids of the sizes where the two agree, and [compared] is how many sizes were compared. It says where they agree, that color, riders, the
 * badge and the seam's edge do not make a difference, and what may change (the photograph's end, its share, or the inset arrangement), and asks the design to keep its name, idea, style, ground and riders.
 */
fun directionLikenessText(other: Int, shared: List<String>, compared: Int): String =
    "This layout has the same arrangement as layout $other. " +
        "The studio built both at every size and compared them as built: at ${shared.size} of the $compared sizes (${shared.joinToString(", ")}) the photograph stands on the same side of the words and takes about the same share of the frame, and the words stand in the same place. " +
        "A different color, rider, badge or seam edge does not make a different arrangement. " +
        "Put the photograph at another end (photo.end or photo.upright), set photo.share to \"compact\" or \"generous\", or set the arrangement to \"inset\", so that those sizes are not one arrangement. " +
        "photo.end lays the landscape, wide and strip sizes; photo.upright lays the skyscraper, tall, portrait and story sizes; photo.square lays the square sizes. " +
        "Keep your name, your idea, your style, your ground and your riders."
