package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomAnswer
import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomCall
import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomOutcome
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.PHOTOROOM_FAILED_CODE
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.photoroomFailed
import io.github.clacy44.creative.studio.asset.image.ImageGate
import io.github.clacy44.creative.studio.asset.image.MAX_IMAGE_PIXELS
import io.github.clacy44.creative.studio.asset.image.MAX_IMAGE_SIDE
import io.github.clacy44.creative.studio.asset.image.MAX_UPLOAD_BYTES
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.keys.ProviderKey
import io.github.clacy44.creative.studio.keys.ProviderService
import io.github.clacy44.creative.studio.picture.cutout.CutOutcome
import io.github.clacy44.creative.studio.picture.cutout.MaskOutcome
import io.github.clacy44.creative.studio.picture.cutout.cutOutWithMask
import io.github.clacy44.creative.studio.picture.cutout.derivedProvenance
import io.github.clacy44.creative.studio.picture.cutout.libraryCutoutDraft
import io.github.clacy44.creative.studio.picture.cutout.readPicture
import io.github.clacy44.creative.studio.picture.cutout.recounted
import io.github.clacy44.creative.studio.picture.cutout.requireCutOutKind
import io.github.clacy44.creative.studio.picture.cutout.scaledBy
import io.github.clacy44.creative.studio.picture.model.PhotoroomCutoutAnswer
import io.github.clacy44.creative.studio.render.encodePng
import io.github.clacy44.creative.studio.serverLog
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** How many times a cut-out that is over the library's limit is made smaller before it is given up. */
private const val FITTING_TRIES = 3

/** A little under the exact scale, so that a picture made smaller does not land on the edge of the limit. */
private const val FITTING_MARGIN = 0.95

/**
 * Cuts a picture out with Photoroom, only when asked, and saves the result as the studio's own cut-outs are saved. The key
 * is read only through [providerService] and goes only to [call]; no log line and no sentence holds it, the picture, the
 * reply or a name of the product.
 */
class PhotoroomCutout(
    private val assets: AssetStore,
    private val providerService: ProviderService,
    private val call: PhotoroomCall,
    /** The ids of the pictures that are being sent to Photoroom now; a test may pass its own to watch the guard. */
    internal val sending: MutableSet<String> = ConcurrentHashMap.newKeySet()
) {

    /**
     * Runs [block], which sends [source] to Photoroom and saves what comes back, unless a send of the same picture is under way
     * (from the route or from a separation job): then it is 409 already_cutting_out and nothing is sent. The picture is free again
     * when [block] ends, however it ends.
     */
    suspend fun <T> sendingOnce(source: Asset, block: suspend () -> T): T {
        if (!sending.add(source.id))
            throw conflict("already_cutting_out", PHOTOROOM_ALREADY_CUTTING_SENTENCE)

        try {
            return block()
        } finally {
            sending.remove(source.id)
        }
    }

    /**
     * The usable Photoroom key, or 409 provider_unavailable in the providers' words. A key that is a legal header value
     * is all that gets this far, so the call never meets one it cannot send.
     */
    fun requireKey(): String = providerService.keyNow(ProviderKey.PHOTOROOM)

    /**
     * Sends [source] to Photoroom once and cuts it out by the answer: 422 cannot_cut_out for a kind of picture no cut-out is
     * made from, 409 provider_unavailable, stand_in or already_cut_out before anything is read or sent, 422 photoroom_limit
     * when the picture is over what Photoroom takes, and 502 photoroom_failed when the call or its answer fails (a sentence
     * that says an image was used whenever one was). Nothing is saved here.
     */
    suspend fun cutOut(source: Asset): PhotoroomCut {
        requireCutOutKind(source)
        val key = requireKey()

        if (source.provenance.placeholder)
            throw conflict("stand_in", PHOTOROOM_STAND_IN_SENTENCE)

        if (source.cutout != null)
            throw conflict("already_cut_out", PHOTOROOM_ALREADY_CUT_OUT_SENTENCE)

        val original = withContext(Dispatchers.IO) { assets.readOriginal(source) }
        val sent = ImageGate.decodingOffThread { sentPictureOf(readPicture(original)) }
        val answer = call.segment(key, sent)
        serverLog.info("Photoroom cut-out: {}{}.", answer.outcome.word, answer.status?.let { " (HTTP $it)" }.orEmpty())
        val image = answer.image

        if (answer.outcome != PhotoroomOutcome.CUT || image == null)
            throw photoroomFailed(failureSentence(answer))

        // The answer is paid for: reading it, however long it waits for a permit, is not stopped by a cancel.
        return withContext(NonCancellable) { paidFor { usable(original, image, answer) } }
    }

    /**
     * Cuts [source] out with Photoroom as [cutOut] does and saves the cut-out in the library as an active asset. Once the
     * picture leaves, an image may be used, so the send, the reading of the answer and the save all run to the end whatever a
     * cancel says (the call's own time limit still bounds the send); a failure after the answer says an image was used.
     */
    suspend fun cutOutAndSave(source: Asset): PhotoroomCutoutAnswer = withContext(NonCancellable) {
        val cut = cutOut(source)
        val draft = paidFor { libraryCutoutDraft(source, cut.made.facts) }
        val asset = withContext(Dispatchers.IO) { save(source, cut, draft) }

        PhotoroomCutoutAnswer(asset, cut.warning)
    }

    /** The cut-out of [original] by Photoroom's [image], made to fit the library; 502 photoroom_failed when it cannot be used. */
    private suspend fun usable(original: ByteArray, image: ByteArray, answer: PhotoroomAnswer): PhotoroomCut {
        val cut = when (val outcome = ImageGate.decodingOffThread { maskedOutcome(original, image) }) {
            null -> throw unusableAnswer(PHOTOROOM_NOT_A_PICTURE_SENTENCE)
            is MaskOutcome.Unusable -> throw unusableAnswer(maskSentence(outcome.problem))
            is MaskOutcome.Cut -> outcome
        }

        return withContext(Dispatchers.IO) { fitted(cut.made, answer) }
    }

    /** The failure for an answer that was paid for and cannot be used; the log says only that it was unusable. */
    private fun unusableAnswer(sentence: String): ApiException {
        serverLog.info("Photoroom cut-out: {}.", "unusable answer")

        return photoroomFailed(sentence)
    }

    /**
     * Saves [cut] from [source] as an active cut-out by [draft], made in job [jobId] when one made it. A cut-out of a
     * photograph says Photoroom made it; one of a generated picture keeps that picture's provenance, so that a review
     * still sees what drew it, and its note says Photoroom removed the background. A save that fails is 502 photoroom_failed
     * with a sentence that says an image was used and the cut-out was not kept. Blocking: call it on the IO dispatcher.
     */
    fun save(source: Asset, cut: PhotoroomCut, draft: AssetDraft, jobId: String? = null): Asset {
        val given = derivedProvenance(source, "Background removed by Photoroom from \"${source.name}\".")

        val provenance = if (given.origin == AssetOrigin.DERIVED)
            given.copy(provider = ProviderKey.PHOTOROOM.id, durationMs = cut.ms, jobId = jobId)
        else
            given

        return paidFor { assets.create(draft.copy(cutout = cut.made.facts), cut.picture, provenance) }
    }

    /**
     * Runs [block], which holds what a paid answer is made into, and tells a failure that is not Photoroom's own as one that
     * cost an image and kept nothing. A sentence of the studio is kept and has the fact added; for any other failure the log
     * holds only the kind of exception, never its text.
     */
    private inline fun <T> paidFor(block: () -> T): T {
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.code == PHOTOROOM_FAILED_CODE)
                throw e

            serverLog.info("Photoroom cut-out: {}.", "not kept")
            throw photoroomFailed(e.message?.takeIf { it.isNotBlank() }?.let(::notKeptSentence) ?: PHOTOROOM_NOT_KEPT_SENTENCE)
        } catch (e: Exception) {
            serverLog.error("Photoroom cut-out: not kept ({}).", e.javaClass.simpleName)
            throw photoroomFailed(PHOTOROOM_NOT_KEPT_SENTENCE)
        }
    }

    /**
     * The mask of [answer] applied to the original held in [original], or null when [answer] is not a picture the studio
     * reads. The original is decoded again here rather than kept while the call waited, so a long wait holds no picture
     * in memory.
     */
    private fun maskedOutcome(original: ByteArray, answer: ByteArray): MaskOutcome? {
        val mask = decodedAnswer(answer) ?: return null

        return cutOutWithMask(readPicture(original), mask)
    }

    /**
     * The cut-out as a picture the library takes: at most 25 MB as a PNG. A larger one is made smaller, up to three times,
     * because the library would refuse it and a paid result would be lost. A shrink can close a gap between two things, so the
     * things are counted again on the picture that is kept, and the warning follows that number.
     */
    private fun fitted(first: CutOutcome.CutOut, answer: PhotoroomAnswer): PhotoroomCut {
        var made = first

        for (attempt in 1..FITTING_TRIES) {
            val png = encodePng(made.cutout)

            if (png.size <= MAX_UPLOAD_BYTES) {
                val warning = PHOTOROOM_SEVERAL_THINGS_SENTENCE.takeIf { made.facts.pieces > 1 }

                return PhotoroomCut(made, inspectImage(png), answer.ms, answer.uncertainty, warning)
            }

            if (attempt < FITTING_TRIES)
                made = made.scaledBy(sqrt(MAX_UPLOAD_BYTES.toDouble() / png.size) * FITTING_MARGIN).recounted()
        }

        throw photoroomFailed(PHOTOROOM_STILL_TOO_LARGE_SENTENCE)
    }
}

/**
 * The picture in [bytes], or null when it cannot be read or is larger than the studio decodes (a side of
 * [MAX_IMAGE_SIDE] or [MAX_IMAGE_PIXELS] in all): a reply is never trusted with the memory of a picture it declares.
 */
private fun decodedAnswer(bytes: ByteArray): BufferedImage? {
    try {
        ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return null

            try {
                reader.input = input
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)

                if (width > MAX_IMAGE_SIDE || height > MAX_IMAGE_SIDE || width.toLong() * height > MAX_IMAGE_PIXELS)
                    return null

                return reader.read(0)
            } finally {
                reader.dispose()
            }
        }
    } catch (_: IOException) {
        return null
    } catch (_: RuntimeException) {
        return null
    }
}
