package io.github.clacy44.creative.studio.picture.photoroom

/** The job's stage for the studio's own cut-out. */
internal const val CUTOUT_STAGE = "cutout"

/** The job's stage for Photoroom's cut-out. */
internal const val PHOTOROOM_STAGE = "photoroom"

/** The job's stage for the backdrop. */
internal const val BACKDROP_STAGE = "backdrop"

/** The job's stage for setting the two layers of the product. */
internal const val LAYERS_STAGE = "layers"

/** The cut-out was made by the studio's own rule. */
internal const val CUT_BY_STUDIO = "studio"

/** The cut-out was made by Photoroom. */
internal const val CUT_BY_PHOTOROOM = "photoroom"

/** The job's failure when the product's pictures were changed while it ran. */
internal const val PICTURES_CHANGED_SENTENCE = "The product's pictures changed while this job ran, so they were not replaced. The new cut-out is kept in the library."

/** The job's failure when the product's photograph or pictures changed before the job sent anything. */
internal const val PICTURES_CHANGED_EARLY_SENTENCE = "The product's pictures changed before this job sent anything, so nothing was sent to Photoroom and nothing was separated."

/** The job's failure when the product is gone from the campaign. */
internal const val PRODUCT_GONE_SENTENCE = "The product is no longer in this campaign, so nothing was separated."

/** The event that says Photoroom is about to be sent the photograph. */
internal const val SENDING_SENTENCE = "Sending the photograph to Photoroom to remove its background."

/** The event that says the paid cut-out is saved. */
internal const val PHOTOROOM_SAVED_SENTENCE = "Photoroom removed the background; the cut-out is saved."

/** The event that says the studio cut the product out itself. */
internal const val STUDIO_CUT_SENTENCE = "Proofset cut the product out itself; nothing was sent to Photoroom."

/** The start of the stage that sets the two layers. */
internal const val LAYERS_START_SENTENCE = "Setting the product picture and the backdrop."

/** The event that says the layers are set and the creatives that use them were made again. */
internal const val LAYERS_SET_SENTENCE = "The product picture and the backdrop are set; the creatives are made again with them."

/** The event that says the layers are set when no creative was made again: the brief is not complete, or no creative exists yet. */
internal const val LAYERS_SET_ONLY_SENTENCE = "The product picture and the backdrop are set."

/** The start of the backdrop stage. */
internal const val BACKDROP_START_SENTENCE = "Making the backdrop."

/** The end of the backdrop stage when no picture provider is set up. */
internal const val NO_DRAWER_SENTENCE = "No picture provider is set up, so the backdrop is a plain color for now."

/** The end of the backdrop stage when the brief is not complete, so that no prompt can be written for a drawn backdrop. */
internal const val BRIEF_INCOMPLETE_SENTENCE = "The creative brief is not complete yet, so the backdrop is a plain color for now."

/** The start of the stage that uses the cut-out Photoroom made earlier from this photograph. */
internal const val REUSING_SENTENCE = "Photoroom already cut this photograph out, and that cut-out is kept in the library."

/** The end of the stage that uses the cut-out Photoroom made earlier from this photograph. */
internal const val REUSED_SENTENCE = "The cut-out that Photoroom made earlier is used, so nothing is sent to Photoroom."

/** The end of the backdrop stage after a provider failed to draw it. */
internal const val PLAIN_AFTER_FAILURE_SENTENCE = "The backdrop is a plain color for now."

/** The end of the backdrop stage when the studio's own cut-out left the photograph's ground. */
internal const val PHOTO_GROUND_SENTENCE = "The backdrop is the photograph's own ground, with the gap drawn across."

/** The end of the backdrop stage when the photograph has nothing behind the product. */
internal const val NO_GROUND_SENTENCE = "The photograph has nothing behind the product, so the backdrop is a plain color for now."

/** The start of the stage of the studio's own cut-out, for the photograph called [name]. */
internal fun tryingOwnSentence(name: String) = "Proofset tries its own cut-out of \"$name\" first."

/** The end of the stage of the studio's own cut-out when it refused, with its [sentence]. */
internal fun ownRefusedSentence(sentence: String) = "Proofset could not cut it out itself: $sentence"

/** The event for the end of Photoroom's call: it took [ms] milliseconds. */
internal fun photoroomAnsweredSentence(ms: Long) = "Photoroom answered in $ms ms."

/** The end of the backdrop stage when [label] drew it from the photograph. */
internal fun drawnSentence(label: String) = "$label drew the backdrop from the photograph, with the product taken away."

/** The end of the backdrop stage when [label] cannot take a photograph. */
internal fun descriptionOnlySentence(label: String) = "$label makes pictures from a description only and cannot take the photograph, so the backdrop is a plain color for now."

/** The warning when [label] could not draw the backdrop, for the [reason] it gave. */
internal fun drawFailedSentence(label: String, reason: String): String {
    val stated = if (reason.endsWith('.')) reason else "$reason."

    return "$label could not draw the backdrop: $stated The cut-out is kept, and the backdrop is a plain color for now."
}
