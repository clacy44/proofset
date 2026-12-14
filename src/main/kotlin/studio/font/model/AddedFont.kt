package io.github.clacy44.creative.studio.font.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable

/**
 * One font a person added, as its index (fonts.json) keeps it. The family, the weight and the italic flag are read from
 * the file's own tables; [sha256] is the hex digest of the stored bytes and [bytes] their count; [rightsConfirmed] is the
 * person's confirmation that their license lets them use the font in the ads they make and publish. The stored file is
 * named after [id] and never after the name it was uploaded with. [pending] is true from the moment a font is added until
 * what the addition did to the kits that draw with it has been settled; it is left out of the index while it is false.
 * [sealsRead] keeps, for each kit that the addition changes, the seal the kit had when what the addition changes there
 * was worked out: settling moves a kit's seal to one more than that, and only while the kit's seal has not moved past it,
 * so that a settling that runs again (after a failure, or at the next start) never moves a seal twice. It is left out of
 * the index while it is empty.
 */
@Serializable
data class AddedFont(
    val id: String,
    val family: String,
    val weight: Int,
    val italic: Boolean,
    val sha256: String,
    val bytes: Int,
    val addedAt: String,
    val rightsConfirmed: Boolean,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val pending: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val sealsRead: Map<String, Long> = emptyMap()
)
