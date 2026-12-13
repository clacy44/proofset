package io.github.clacy44.creative.pipeline.document

import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.HeroSubject
import kotlinx.serialization.EncodeDefault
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
    // true: the headline's accent word asked for a second face that cannot set it, so it kept the headline's face (the
    // mend ACCENT_FACE_DROPPED). Never written when false, so every stored document keeps its bytes.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val accentFaceDropped: Boolean = false,
    // the sentence that says why a directed plan's wash was left out of this size, where the contrast of the copy on it
    // decided so (layout/seam/WashLayers.kt); the plan's proof carries it as a note. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val washNote: String? = null,
    // the px that a directed plan's words had their gaps spread by in an upright size (layout/WordsSpread.kt): the height of the words
    // that a reading of the stack takes off, so that the plan's decisions see the stack as it was fitted. Never written when 0.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val wordsSpread: Double = 0.0,
    // the sentence that says a strip set its headline in the family's case because the set's case did not fit its words (LayoutStacks.kt);
    // the proof carries it as a note. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val stripNote: String? = null,
    // the box a cut-out's product was let stand in when it crosses the seam's edge onto the ground (product/ProductBreakout.kt): the window grown past
    // the seam's edges, on the artboard. The picture rules read the product against it and not against the window. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val productReach: Box? = null,
    // the sentence that says a swath's stroke slid along an edge of its corner and enters the frame by it (layout/seam/CornerSlide.kt); the plan's proof
    // carries it as a note. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val slideNote: String? = null,
    // the sentence that says a seam's outline was not drawn at this size because the product stands over most of it (layout/OutlineUnderProduct.kt); the proof
    // carries it as a note, as it does washNote. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val outlineNote: String? = null,
    // the sentence that says the words began further from the seam so that the product could stand across it (layout/SeamRoom.kt); the proof carries it as a note.
    // Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val roomNote: String? = null,
    // the sentence that says a seam's ghost was not drawn at this size because the product stands over most of it (layout/GhostUnderProduct.kt); the proof carries it as a note.
    // Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val ghostNote: String? = null,
    // the sentence that says a line, a dot or a stroke of a seam's rider was left out of a story because it would lie over the words, the button, the legal line, the logo or the badge
    // (layout/StoryRiderClear.kt); the proof carries it as a note. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val ringNote: String? = null,
    // the sentences that say why a device of a seam's rider (an outline, an echo, a fan of dots, or a frame laid inside the photograph) was left out whole: it could not be shown to read on what it lies on,
    // or the product would have cut it (layout/DeviceStrength.kt); the proof carries it as a note. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val deviceNote: String? = null,
    // the sentence that says why a directed plan's headline stayed level in this size though its template asked for an angle: which condition
    // of the build-level test (layout/LayoutTilt.kt) the build with the angle failed, and by how much. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val tiltNote: String? = null,
    // the sentence that says the logo was set further from the frame's edge so that its plate stands whole, and the words further from the plate
    // (layout/PlateRoom.kt): the plate's padding is kept where that costs the words and the picture nothing. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val plateNote: String? = null,
    // the sentences that say the finishing build moved the legal line or the button, or set the subheadline in a narrower box (layout/FinishDecided.kt).
    // Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val polishNote: String? = null,
    // the zoom a single photograph is drawn at where its window was drawn closer on a small located product (layout/seam/ProductCloser.kt). No rule reads it: a replay counts the sizes that have it.
    // Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val closerZoom: Double? = null,
    // where the product is in the single photograph this document was built with, when the build knew it (the content's located subject), so that a rule that reads the document alone
    // can find the product as it is drawn (layout/PlateRoom.kt productBoxesOf). Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val heroSubject: HeroSubject? = null,
    // the sentence that says a strip's words stand beside the logo and not under it, because the column under the logo was too low for them (layout/LayoutEngine.kt). The plan's proof carries it
    // as a note. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val besideNote: String? = null,
    // the sentence that says the plan asked for a plate under the logo and the build left it out, because the logo can be read on the flat color it stands on (layout/LogoTreatment.kt);
    // the plan's proof carries it as a note. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val logoNote: String? = null,
    // the sentence that says a headline that fell on one line has its accent on its first or last word and not on the line it asked for (layout/AccentOneLine.kt); the plan's proof carries it
    // as a note. Never written when null.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val accentNote: String? = null,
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
