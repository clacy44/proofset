package io.github.clacy44.creative.studio.design.picture

import io.github.clacy44.creative.pipeline.generate.SubjectFound
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.locatedAt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.render.encodePng
import java.awt.image.BufferedImage

/**
 * Where the product is in a single photograph, as the layout builder needs to know it to draw the document the picture
 * rules measured: the same facts the designer was shown ([DesignPictures.designLook]). A pack shot's is measured from
 * its pixels; a scene's is the box the locator answered for the very bytes the model was sent, when the store holds one
 * ([SubjectStore]). It never asks the locator: a photograph nobody has located has no subject here, and a document
 * built before the designer looked at it is drawn as it always was.
 */
class HeroSubjects(
    private val assets: AssetStore,
    private val subjects: SubjectStore
) {

    /**
     * The subject of the photograph held by asset [assetId], read through [images]; null for no asset, a stand-in (the
     * designer is never shown one), a picture that cannot be read, and a scene whose product was not located.
     */
    fun of(images: ImageSource, assetId: String?): HeroSubject? {
        val asset = assetId?.let(assets::get)?.takeIf { !it.provenance.placeholder } ?: return null

        return of(images.image(asset.id) ?: return null)
    }

    /**
     * The subject of [image], a photograph that is not a stand-in: a pack shot's is measured, a scene's is the stored
     * answer for the bytes the model is sent, and any other picture has none.
     */
    fun of(image: BufferedImage): HeroSubject? {
        val measured = measurePicture(image)

        val box = if (measured.kind == PictureKind.SCENE) {
            (subjects.read(encodePng(scaledForPrompt(image))) as? SubjectFound)?.box
        } else {
            null
        }

        return (box?.let { measured.locatedAt(it) } ?: measured).heroSubject()
    }
}
