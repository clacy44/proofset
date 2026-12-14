package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.pipeline.generate.photoroom.PHOTOROOM_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomAnswer
import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomOutcome
import io.github.clacy44.creative.studio.picture.cutout.MaskProblem
import io.github.clacy44.creative.studio.picture.cutout.NO_PHOTOGRAPH

/** 409 stand_in: a stand-in pattern is not a photograph, so it is not sent. */
const val PHOTOROOM_STAND_IN_SENTENCE = "This picture is a stand-in pattern, not a photograph, so it is not sent to Photoroom."

/** 409 already_cut_out: a cut-out has no background to remove, so it is not sent. */
const val PHOTOROOM_ALREADY_CUT_OUT_SENTENCE = "This picture is already a cut-out, so it is not sent to Photoroom."

/** 422 photoroom_limit: the picture is over what Photoroom takes even after being made smaller. */
const val PHOTOROOM_TOO_LARGE_SENTENCE = "This picture is larger than Photoroom takes (50 MB) even made smaller, so it was not sent."

/** 409 already_cutting_out: a send of this picture to Photoroom is under way, from this route or from a separation job. */
const val PHOTOROOM_ALREADY_CUTTING_SENTENCE = "A cut-out of this picture is already being made with Photoroom, so it is not sent a second time."

/** 409 already_separating: a job of this product is already running. */
const val ALREADY_SEPARATING_SENTENCE = "This product is already being separated."

/** 409 not_separate: a cut-out cannot be made again for a product that has no product picture and backdrop of the studio's yet. */
const val NOT_SEPARATE_SENTENCE = "This product has no cut-out and backdrop of Proofset's yet, so there is nothing to cut out again. Nothing was sent to Photoroom."

/** 409 not_studio_cut: the product picture is not the cut-out the studio made from the product's photograph. */
const val NOT_STUDIO_CUT_SENTENCE = "The product picture is not the cut-out Proofset made from this photograph, so it is not cut out again. Nothing was sent to Photoroom."

/** 409 no_hero on the again route: the product has no photograph, and nothing was sent. */
internal const val NO_PHOTOGRAPH_AGAIN_SENTENCE = "$NO_PHOTOGRAPH Nothing was sent to Photoroom."

/** 409 generated_photograph: a generated photograph is not cut out again with Photoroom. */
const val GENERATED_PHOTOGRAPH_SENTENCE = "This photograph was generated, so it is not cut out again with Photoroom; generate the product picture again instead. Nothing was sent to Photoroom."

/** What the end of every sentence about a refusal says: Photoroom charges nothing for an error. */
private const val NO_IMAGE_USED = "An error uses no Photoroom image."

/** What the end of a sentence about a request that may have been charged says. */
private const val MAY_HAVE_USED = "The request may have used one Photoroom image."

/** What the end of a sentence about a reply that was paid for but could not be used says. */
private const val USED_ONE = "The request used one Photoroom image."

/** 502 photoroom_failed: a 200 whose body is not a picture the studio reads. */
const val PHOTOROOM_NOT_A_PICTURE_SENTENCE = "Photoroom's answer could not be read as a picture, so nothing was made. $USED_ONE"

/** 502 photoroom_failed: the cut-out is still over the library's limit after being made smaller three times. */
const val PHOTOROOM_STILL_TOO_LARGE_SENTENCE = "The cut-out was still larger than 25 MB after being made smaller three times, so it was not saved. $USED_ONE"

/** 502 photoroom_failed: Photoroom answered and the studio could not keep the cut-out, for a reason that is not one to quote. */
const val PHOTOROOM_NOT_KEPT_SENTENCE = "Photoroom cut the picture out, but the studio could not save the cut-out, so it was not kept. $USED_ONE"

/** The warning beside a cut-out that holds more than one thing: all of them are kept, and the product's card can keep the largest. */
const val PHOTOROOM_SEVERAL_THINGS_SENTENCE = "Photoroom kept more than one thing in this photograph, and all of them are in the cut-out. If only one of them is the product, press Keep only the largest on the product's card."

/**
 * The sentence for a call that did not cut the picture out, in the studio's own words: the status and the code word are
 * all of Photoroom's reply that appear. A 200 is no failure of the call; one whose picture cannot be read is the
 * not-a-picture sentence.
 */
fun failureSentence(answer: PhotoroomAnswer): String {
    val status = answer.status
    val code = answer.codeWord?.let { " ($it)" }.orEmpty()

    return when (answer.outcome) {
        PhotoroomOutcome.CUT -> PHOTOROOM_NOT_A_PICTURE_SENTENCE
        PhotoroomOutcome.PICTURE_REFUSED -> "Photoroom refused this picture$code, so nothing was cut out. $NO_IMAGE_USED"
        PhotoroomOutcome.KEY_REFUSED -> "Photoroom refused the key, so nothing was cut out. It answers this way for a key it does not know and for an account with no images left: check the key in Settings. $NO_IMAGE_USED"
        PhotoroomOutcome.NO_IMAGES_LEFT -> "Photoroom says this account has no images left, so nothing was cut out. $NO_IMAGE_USED"
        PhotoroomOutcome.FORBIDDEN -> "Photoroom refused the request (HTTP 403) without saying why, so nothing was cut out. Check the key in Settings. $NO_IMAGE_USED"
        PhotoroomOutcome.LIMITED -> "Photoroom is limiting requests right now (HTTP 429), so nothing was cut out. Wait a minute, then try again. $NO_IMAGE_USED"
        PhotoroomOutcome.SERVICE_FAILED -> "Photoroom had a problem of its own (HTTP $status), so nothing was cut out. Try again later. $NO_IMAGE_USED"
        PhotoroomOutcome.OTHER_STATUS -> "Photoroom answered HTTP $status$code, so nothing was cut out. $NO_IMAGE_USED"
        PhotoroomOutcome.TIMED_OUT -> "Photoroom did not answer within ${PHOTOROOM_CALL_TIMEOUT.inWholeSeconds} s, so nothing was cut out. $MAY_HAVE_USED"
        PhotoroomOutcome.UNREACHABLE -> "Photoroom could not be reached, so the photograph was not sent. Check the internet connection."
        PhotoroomOutcome.NO_ANSWER -> "The connection to Photoroom ended without an answer, so nothing was cut out. $MAY_HAVE_USED"
        PhotoroomOutcome.OVERSIZED -> "Photoroom's answer was larger than 64 MB, so it was not read. $MAY_HAVE_USED"
    }
}

/** The sentence for a cut-out that could not be kept for the studio's own [reason], which ends the way a sentence does. */
fun notKeptSentence(reason: String): String {
    val stated = if (reason.endsWith('.')) reason else "$reason."

    return "$stated The cut-out could not be kept. $USED_ONE"
}

/** The sentence for an answer that could not be used as a mask: Photoroom had counted the call as one image. */
fun maskSentence(problem: MaskProblem): String = when (problem) {
    MaskProblem.NO_ALPHA -> "Photoroom answered with a picture that has no see-through part, so nothing was made. $USED_ONE"
    MaskProblem.OTHER_SHAPE -> "Photoroom's answer does not have the photograph's shape, so it was not used. $USED_ONE"
    MaskProblem.NOTHING_KEPT -> "Photoroom kept nothing of this picture, so nothing was made. $USED_ONE"
}
