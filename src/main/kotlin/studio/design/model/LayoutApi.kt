package io.github.clacy44.creative.studio.design.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * Where a made layout stands: a candidate is previewed and not yet usable; an accepted one is on the catalog; a
 * rejected one is kept and hidden.
 */
@Serializable
enum class LayoutStatus {
    @SerialName("candidate") CANDIDATE,
    @SerialName("accepted") ACCEPTED,
    @SerialName("rejected") REJECTED,
}

/** Who wrote the plan: a model, or a person who imported a plan file. */
@Serializable
enum class LayoutSource {
    @SerialName("model") MODEL,
    @SerialName("file") FILE,
}

/**
 * How a layout came to be. [provider] and [model] are absent for a file, and [jobId] too. A design taken into another
 * brand's campaign is a file whose [fromLayoutId] is the design it was taken from, and which keeps the provider and
 * model of the design it was taken from.
 */
@Serializable
data class LayoutProvenance(
    val provider: String? = null,
    val model: String? = null,
    val promptVersion: Int,
    val jobId: String? = null,
    val campaignId: String,
    val brandId: String,
    val direction: String? = null,
    val fromLayoutId: String? = null,
    val emphasis: String? = null,
    val attempts: Int,
    val createdAt: String,
    /**
     * What the look at the finished design came to; absent when no look was due, and in every file written before the
     * look was made.
     */
    val look: LayoutLookRecord? = null,
    /** The style the design was asked for (minimal, editorial, geometric, organic, bold or photoLed); absent for any style. */
    val style: String? = null,
    /** The density the design was asked for (quiet, balanced or rich); absent for none. */
    val density: String? = null,
    /** "directed" for a design the studio expanded from an art direction; absent for a plan the model wrote. */
    val path: String? = null,
    /**
     * Who chose the system of a design asked for as an art direction: "model" when the model's cast chose it, "studio" when
     * the studio did; absent when no cast was asked.
     */
    val cast: String? = null,
    /**
     * The model's reason for the system of a design that its cast chose, as the layoutsCast event told it (cut short and
     * with no key in it); absent when the studio chose the system, and when no cast was asked. It is shown, never asked.
     */
    val castReason: String? = null,
    /**
     * The one true sentence for the design's card when its arrangement is still the same as another design's at many sizes
     * after the studio did what it may about it; absent for every other design, and in every file written before it.
     */
    val arrangementNote: String? = null
)

/**
 * What looking at a design that passed every check came to: [outcome] is clean (no fault seen), recorded (faults seen
 * and only recorded), mended (a mended layout replaced the one that passed), kept (faults seen, and the layout that
 * passed was kept; [reason] says why), notLooked (the look could not be made; [reason] says why) or stopped (the job
 * was cancelled during the look). [faults] are those the look named, [model] the model that looked, when a look was
 * sent.
 */
@Serializable
data class LayoutLookRecord(
    val outcome: String,
    val faults: List<LookFaultRecord> = emptyList(),
    val reason: String? = null,
    val model: String? = null
)

/**
 * One fault the look named: its word (overProduct, pictureNotched, sliver or emptyEnd) and the shape of the picture it
 * was seen in (tall, portrait or square).
 */
@Serializable
data class LookFaultRecord(
    val fault: String,
    val shape: String
)

/**
 * What the proof found of a layout when it was made: the numbers and at most ten notes. The [templateDigest] is the
 * SHA-256 of the template that was proved; a layout whose plan no longer compiles to the template of that digest (or
 * has none) is not the one that was checked and is not used.
 */
@Serializable
data class LayoutProofRecord(
    val sizes: Int,
    val locales: Int,
    val builds: Int,
    val dropped: Int,
    val squeezed: Int,
    val notes: List<String> = emptyList(),
    val templateDigest: String? = null
)

/**
 * A made layout as it is kept in layouts/<id>.json. The [id] is the server's own and is the file's name. The [plan] is
 * the plan as the strict reader decoded it, written out again; it is read, checked and compiled afresh whenever the
 * layout is looked up, so nothing here is trusted.
 */
@Serializable
data class MadeLayout(
    val id: String, // "made-" + 8 lowercase letters or digits
    val name: String,
    val idea: String,
    val status: LayoutStatus,
    val plan: JsonObject,
    val planVersion: Int = 1,
    val source: LayoutSource,
    val provenance: LayoutProvenance,
    val proof: LayoutProofRecord,
    val decidedAt: String? = null
)

/** What the page is told of a layout's proof. */
@Serializable
data class LayoutProofView(
    val sizes: Int,
    val notes: List<String>
)

/**
 * One made layout as the API gives it. [problem] is present only for a file that can no longer be read, and says why in
 * a sentence.
 */
@Serializable
data class MadeLayoutView(
    val id: String,
    val name: String,
    val idea: String,
    val status: LayoutStatus,
    val source: LayoutSource,
    val provider: String? = null,
    val model: String? = null,
    val campaignId: String,
    val createdAt: String,
    val attempts: Int,
    val proof: LayoutProofView,
    val problem: String? = null,
    /** "directed" for a design the studio expanded from an art direction; omitted for a plan the model wrote. */
    val path: String? = null,
    /** The style the design was asked for; omitted for any style and for a design made before styles. */
    val style: String? = null,
    /** The density the design was asked for; omitted when none was. */
    val density: String? = null,
    /** "model" or "studio": who chose the system of a design asked for as an art direction; omitted when no cast was asked. */
    val cast: String? = null,
    /** The model's reason for the system, when its cast chose it; omitted otherwise. */
    val castReason: String? = null,
    /** The style and the cell of the design's own art direction; omitted for a plan that carries none. */
    val system: LayoutSystemView? = null,
    /** The sentence for the design's card when its arrangement is the same as another design's at many sizes; omitted otherwise. */
    val arrangementNote: String? = null
)

@Serializable
data class MadeLayoutPage(val items: List<MadeLayoutView>)

/**
 * An accepted made design of another brand, as GET /api/campaigns/{cid}/layouts/reusable lists it: nothing of its plan
 * beyond the [name] and the [idea]. [brandName] is the brand it was made for; [provider] and [model] say who wrote it,
 * when that is known.
 */
@Serializable
data class ReusableLayoutView(
    val id: String,
    val name: String,
    val idea: String,
    val brandName: String,
    val createdAt: String,
    val provider: String? = null,
    val model: String? = null
)

@Serializable
data class ReusableLayoutPage(val items: List<ReusableLayoutView>)

/**
 * POST /api/campaigns/{cid}/layouts/generate. A [count] that is not sent is 3, and 1 when [fromLayoutId] says which
 * layout to revise (the [direction] is then required and says what to change). The [style] (minimal, editorial,
 * geometric, organic, bold or photoLed) and the [density] (quiet, balanced or rich) are left out for any style and for
 * no band, and are never sent with a revision, which keeps the style of the design it changes. The [provider] is the one
 * that writes this request's designs, gemini or openai; a request that names none is written by the provider that the
 * setting LAYOUT_PROVIDER names.
 */
@Serializable
data class GenerateLayoutsRequest(
    val count: Int? = null,
    val direction: String? = null,
    val provider: String? = null,
    val fromLayoutId: String? = null,
    val style: String? = null,
    val density: String? = null
)

/** POST /api/campaigns/{cid}/layouts: a layout plan as the model would have written it. */
@Serializable
data class ImportLayoutRequest(val plan: JsonObject)

/** The file kept for every call that was answered: what was asked, what came back and what was made of it. */
@Serializable
data class LayoutAnswerFile(
    val promptVersion: Int,
    val provider: String,
    val model: String,
    val userPrompt: String,
    val answer: String,
    val outcome: String,
    val problems: List<String> = emptyList(),
    val schemaMode: String = "schema",
    val schemaRefusal: String? = null,
    /**
     * compose, or repair when the call asked again with the reasons a first answer was refused for, or cast for the call that
     * casts a request.
     */
    val kind: String = "compose",
    /** The labels of the pictures sent with the call, in order; never the pictures themselves. */
    val pictures: List<String> = emptyList(),
    /** The thinking level the call was made at, when its writer has one. */
    val thinkingLevel: String? = null,
    /**
     * The shapes (skyscraper, tall, portrait, square, landscape) whose zoom or focus the studio fitted before it judged
     * the answer; the answer's own text is as the model wrote it.
     */
    val fitted: List<String> = emptyList(),
    /**
     * "direction" for a call that asked for an art direction, "cast" for one that asked for the cast of a request; absent
     * for a call that asked for a plan.
     */
    val answerKind: String? = null
)
