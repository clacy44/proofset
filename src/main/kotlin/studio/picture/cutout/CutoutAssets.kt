package io.github.clacy44.creative.studio.picture.cutout

import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.asset.image.ImageGate
import io.github.clacy44.creative.studio.asset.image.InspectedImage
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.render.encodeJpeg
import io.github.clacy44.creative.studio.render.encodePng
import io.github.clacy44.creative.studio.workspace.nowIso
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/**
 * [cutOut] of the picture held in [bytes] (a library original). Blocking: it decodes and cuts out inside the
 * [ImageGate], whose permit bounds the memory of both, so call it on the IO dispatcher.
 */
fun cutOutOriginal(bytes: ByteArray): CutOutcome {
    val outcome = ImageGate.decoding { ImageIO.read(ByteArrayInputStream(bytes))?.let { cutOut(it) } }

    return outcome ?: throw unreadablePicture()
}

/** 422 invalid: the picture cannot be decoded. */
private fun unreadablePicture(): ApiException {
    val unreadable = "That picture could not be read; it may be damaged or use a color mode the studio does not support."

    return invalid(unreadable, listOf(unreadable))
}

/**
 * The picture held in [bytes], or 422 invalid when it cannot be decoded. It decodes the whole picture, so call it on the
 * IO dispatcher inside the [ImageGate], whose permit bounds the memory of decoding.
 */
internal fun readPicture(bytes: ByteArray): BufferedImage = ImageIO.read(ByteArrayInputStream(bytes)) ?: throw unreadablePicture()

/**
 * Where a picture made from [source] says it came from: a derived picture of the source; but made from a generated
 * picture it keeps the generated picture's provenance (provider, model, prompt, shape and stand-in flag), so a review
 * still sees what the picture was made by.
 */
fun derivedProvenance(source: Asset, note: String): Provenance {
    val given = source.provenance

    return if (given.origin == AssetOrigin.GENERATED) {
        Provenance(
            origin = AssetOrigin.GENERATED,
            derivedFrom = given.derivedFrom,
            provider = given.provider,
            model = given.model,
            prompt = given.prompt,
            creativePrompt = given.creativePrompt,
            shape = given.shape,
            placeholder = given.placeholder,
            note = note,
            createdAt = nowIso()
        )
    } else {
        Provenance(
            origin = AssetOrigin.DERIVED,
            derivedFrom = listOf(source.id),
            note = note,
            createdAt = nowIso()
        )
    }
}

/** The cut-out as a PNG ready to become a library asset. */
fun CutOutcome.CutOut.cutoutPicture(): InspectedImage = inspectImage(encodePng(cutout))

/**
 * The plate in the media type of the picture it was made from ([sourceMediaType]), or null when the source was already
 * transparent.
 */
fun CutOutcome.CutOut.platePicture(sourceMediaType: String): InspectedImage? =
    plate?.let { inspectImage(if (sourceMediaType == "image/png") encodePng(it) else encodeJpeg(it)) }
