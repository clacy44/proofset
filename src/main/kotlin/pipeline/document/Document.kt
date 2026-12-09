package io.github.clacy44.creative.pipeline.document

import io.github.clacy44.creative.pipeline.document.style.ColorRef
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Bump only for an incompatible change, with a migration in decodeDocument. */
const val DOCUMENT_SCHEMA = 1

@Serializable
data class CreativeDocument(
    val schema: Int = DOCUMENT_SCHEMA,
    val revision: Long = 0, // owned by the store: +1 on every save; the client never sets it
    val artboard: Artboard,
    val layers: List<Layer>, // draw order: index 0 is drawn first (bottom)
    val origin: Origin? = null, // how it was built; null for a document started blank
    val removedSlots: Set<String> = emptySet(), // template slots the user deleted; rebuilds do not bring them back
)

@Serializable
data class Artboard(
    val width: Int, // export pixels, 16..4096
    val height: Int,
    val background: ColorRef? = null, // null = transparent; template documents use a "background" shape layer instead
    val safeArea: Insets, // distance in pixels from each edge
)

@Serializable
data class Insets(
    val top: Double,
    val right: Double,
    val bottom: Double,
    val left: Double
)

@Serializable
data class Point(
    val x: Double,
    val y: Double
)

@Serializable
data class Origin(
    val templateId: String,
    val formatId: String,
    val productId: String,
    val locale: String,
    val dropped: List<DroppedSlot> = emptyList(), // optional slots the layout left out, and why
    // true: this document's template was chosen for it alone; a campaign template change rebuilds it with its own
    // template
    val templateOverridden: Boolean = false,
    // required slots the layout set below the layout's own minimum size to make them fit
    val squeezed: List<SqueezedSlot> = emptyList(),
    // true: the brief marks the legal line required. The layout engine keeps it then; the review blocks a creative that
    // no longer shows it (a document stored before the field reads false)
    val legalRequired: Boolean = false,
)

/**
 * Why a slot is not shown in a creative. A layout writes every kind but [DELETED]; that one is the person's own choice
 * (see [CreativeDocument.removedSlots]) and is only ever said by the studio's view.
 */
@Serializable
enum class DropKind {
    @SerialName("deleted") DELETED,
    @SerialName("noRoom") NO_ROOM,
    @SerialName("notInLayout") NOT_IN_LAYOUT,
    @SerialName("noHero") NO_HERO,
    @SerialName("tooLong") TOO_LONG,
}

/**
 * An optional slot the layout left out: [reason] is the sentence (the review and the report print it), [kind] is the
 * same fact for a program. Every layout writes [kind]; it is absent only in a document saved before it existed (see
 * [legacyDropKind]).
 */
@Serializable
data class DroppedSlot(
    val slot: String,
    val reason: String,
    val kind: DropKind? = null
)

/**
 * The kind of drop recorded without one, from the layout's own sentence. Only documents saved before [DroppedSlot.kind]
 * existed need this; every producer now writes its kind where it writes the sentence, and a test pins this mapping to
 * what the producers write. Anything it does not know is "noRoom".
 */
fun legacyDropKind(reason: String): DropKind = when {
    reason == "no hero image yet" -> DropKind.NO_HERO
    reason == "a badge line is longer than 24 characters" -> DropKind.TOO_LONG
    reason.startsWith("this layout has no place for ") -> DropKind.NOT_IN_LAYOUT
    else -> DropKind.NO_ROOM
}

private val slotSentenceNames = mapOf(
    "eyebrow" to "the eyebrow",
    "headline" to "the headline",
    "subheadline" to "the subheadline",
    "cta" to "the button label",
    "legal" to "the legal line",
    "badge" to "the badge",
    "hero" to "the hero image",
    "logo" to "the logo",
    "backdrop" to "the backdrop",
    "product" to "the product picture"
)

/**
 * The one place that owns the plain words for a slot id, with its article ("the legal line"): the layout's own reasons,
 * the review's sentences and the report's lines use it, so a slot id is never printed as if it were a word. A slot
 * without an entry (a decoration of a template) is named as a layer.
 */
fun slotSentenceName(slot: String): String = slotSentenceNames[slot] ?: "the $slot layer"

/**
 * The slots whose picture is the window a template cuts for the photograph: the hero of one photograph, or the backdrop
 * when the product stands alone above it.
 */
val PICTURE_WINDOW_SLOTS = setOf("hero", "backdrop")

/**
 * The document with the kind that [legacyDropKind] gives filled in on every dropped slot that has none. A rebuild takes
 * its origin from a fresh build, which always writes kinds, so a document saved before kinds existed is compared with a
 * rebuild of itself through this: the two are the same creative, and a rebuild that changes nothing visible must not
 * take an approval away.
 */
fun CreativeDocument.withLegacyDropKinds(): CreativeDocument {
    val dropped = origin?.dropped ?: return this

    if (dropped.none { it.kind == null })
        return this

    val withKinds = dropped.map { it.copy(kind = it.kind ?: legacyDropKind(it.reason)) }

    return copy(origin = origin.copy(dropped = withKinds))
}

/**
 * A required slot (the headline, the call to action) that stays in the creative but at [size] px, where its layout asks
 * for at least [minimum] px.
 */
@Serializable
data class SqueezedSlot(
    val slot: String,
    val size: Double,
    val minimum: Double
)
