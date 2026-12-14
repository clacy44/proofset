package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.gemini.GeminiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.gemini.GeminiSubjectLocator
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanStance
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.prompt.PROMPT_VERSION
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.design.DesignDue
import io.github.clacy44.creative.studio.design.model.LayoutProofRecord
import io.github.clacy44.creative.studio.design.model.LayoutProvenance
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobEvent
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.photographExamples
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.replaceFile
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsText
import java.nio.file.Path
import java.time.Instant
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The text of a recorded answer of src/test/resources/layout-answers/, with the placeholder {{key}} replaced by [key].
 */
fun recordedAnswer(name: String, key: String = ""): String =
    (object {}.javaClass.getResourceAsStream("/layout-answers/$name.json") ?: error("there is no recorded answer $name")).use { String(it.readAllBytes(), Charsets.UTF_8) }
        .replace("{{key}}", key)

/** What a recorded answer says as the plan: the text of its answer, which is a plan or not. */
fun recordedText(name: String, key: String = ""): String {
    val reply = Json.parseToJsonElement(recordedAnswer(name, key)).jsonObject

    return reply
        .getValue("steps")
        .jsonArray
        .map { it.jsonObject }
        .filter { it["type"]?.jsonPrimitive?.content == "model_output" }
        .flatMap { it.getValue("content").jsonArray }
        .joinToString("") { it.jsonObject.getValue("text").jsonPrimitive.content }
}

/**
 * The text of a layout file as a person could write it by hand: [plan] is the text of its plan, and the proof it
 * carries says [templateDigest] was checked (nothing was, by default). The campaign and brand are the seeded Golden
 * Mornings and MigaSol.
 */
fun madeLayoutFile(
    id: String,
    status: String,
    plan: String,
    name: String = "Hand Made",
    templateDigest: String? = null
): String =
    "{\"id\":\"$id\",\"name\":\"$name\",\"idea\":\"\",\"status\":\"$status\",\"plan\":$plan,\"source\":\"file\",\"provenance\":{\"promptVersion\":1,\"campaignId\":\"migasol-golden-mornings\",\"brandId\":\"migasol\",\"attempts\":0,\"createdAt\":\"2026-12-05T00:00:00Z\"},\"proof\":{\"sizes\":17,\"locales\":1,\"builds\":68,\"dropped\":0,\"squeezed\":0" +
        (templateDigest?.let { ",\"templateDigest\":\"$it\"" } ?: "") + "}}"

/** A production's timer that never stops a candidate, for a test where the clock is not the subject. */
internal val timerNeverFires: suspend (DesignDue) -> Unit = { awaitCancellation() }

/** A recorded answer's plan as the import route takes it. */
fun recordedPlan(name: String): JsonObject = Json.parseToJsonElement(recordedText(name)).jsonObject

/**
 * One picture of a request, as the scripted provider read it: its type and the bytes decoded from the request's text.
 */
class ScriptedPicture(
    val mimeType: String,
    val bytes: ByteArray
)

/**
 * The text of a request's "input": the string itself, or the text blocks of a list, joined (the pictures of a list are
 * read by [ScriptedGemini]).
 */
private fun inputText(input: JsonElement?): String = when (input) {
    is JsonArray -> input
        .map { it.jsonObject }
        .filter { it["type"]?.jsonPrimitive?.content == "text" }
        .joinToString("") { it.getValue("text").jsonPrimitive.content }
    is JsonPrimitive -> input.content
    else -> ""
}

/** The picture blocks of a request's "input", in the order the request holds them. */
private fun pictureBlocks(input: JsonElement?): List<JsonObject> = (input as? JsonArray)
    .orEmpty()
    .map { it.jsonObject }
    .filter { it["type"]?.jsonPrimitive?.content == "image" }

/** A picture as requests carry it: the text of its "data" field, and what that text decodes to. */
private class PooledPicture(
    val data: String,
    val picture: ScriptedPicture
)

/**
 * One request as [ScriptedGemini] keeps it: the text of the request cut at its pictures' data ([segments], one more
 * than [carried]), and the pictures, which every request that carries the same one shares. [text] is the request as it
 * came in; [pictures] are the pictures it carried.
 */
private class KeptRequest(
    private val segments: List<String>,
    private val carried: List<String>,
    val pictures: List<ScriptedPicture>
) {

    fun text(): String = buildString {
        segments.forEachIndexed { index, segment ->
            append(segment)
            carried.getOrNull(index)?.let(::append)
        }
    }
}

/**
 * A stand-in for the provider's server: every request the layout writer sends comes here, and [answer] says what comes
 * back, with the number of the call (from 1), the "input" text of the request (the text blocks, when the input is a
 * list with pictures in it) and the request itself. It counts calls, remembers what was sent and how many were in
 * flight at once, keeps the pictures of each request, and records for each call whether a reply with status 429 had
 * already been returned when the call began ([beganAfterRateLimit]).
 */
class ScriptedGemini(private val answer: suspend (call: Int, input: String, body: JsonObject) -> HttpReply) {
    val calls = AtomicInteger()

    // A layout request carries the campaign's pictures again with every call, about three megabytes of text each, and a
    // test of dozens of calls once kept them all (and the same pictures decoded again, once per request): enough, with
    // the fixtures of the other classes, to run a 512 MB test JVM out of heap. So each distinct picture is kept once,
    // in [pool], and a request is kept as the text around its pictures; [bodies] puts one together when it is read.
    private val requests = CopyOnWriteArrayList<KeptRequest>()
    private val pool = HashMap<String, PooledPicture>()

    /**
     * The text of every request, in the order they came in, each as it was sent. A request is put together when it is
     * read, so read one at a time (map, filter, get), not all at once.
     */
    val bodies: List<String> = object : AbstractList<String>() {
        override val size: Int get() = requests.size
        override fun get(index: Int): String = requests[index].text()
    }

    /**
     * The pictures of each request, in the order of the calls as they came in (an empty list for a request with none).
     */
    val pictures: List<List<ScriptedPicture>> = object : AbstractList<List<ScriptedPicture>>() {
        override val size: Int get() = requests.size
        override fun get(index: Int): List<ScriptedPicture> = requests[index].pictures
    }
    private val inFlight = AtomicInteger()
    @Volatile var mostInFlight = 0

    /**
     * For each call, in the order they came in: true when a reply with status 429 had been returned before the call
     * began.
     */
    val beganAfterRateLimit = CopyOnWriteArrayList<Boolean>()
    private val rateLimitReturned = AtomicBoolean(false)

    suspend fun send(body: String): HttpReply {
        beganAfterRateLimit += rateLimitReturned.get()
        val number = calls.incrementAndGet()
        val now = inFlight.incrementAndGet()
        synchronized(this) { if (now > mostInFlight) mostInFlight = now }

        try {
            val parsed = try {
                Json.parseToJsonElement(body).jsonObject
            } catch (e: RuntimeException) {
                requests += KeptRequest(listOf(body), emptyList(), emptyList())
                throw e
            }

            requests += keep(body, parsed["input"])
            return answer(number, inputText(parsed["input"]), parsed).also { if (it.status == 429) rateLimitReturned.set(true) }
        } finally {
            inFlight.decrementAndGet()
        }
    }

    /**
     * The request cut at its pictures, with each picture taken from the pool (or put in it); a picture whose text the
     * request does not hold as it is keeps the request whole.
     */
    private fun keep(body: String, input: JsonElement?): KeptRequest {
        val pooled = pictureBlocks(input).map { block ->
            val mime = block.getValue("mime_type").jsonPrimitive.content
            val data = block.getValue("data").jsonPrimitive.content
            val shared = synchronized(pool) { pool.getOrPut(data) { PooledPicture(data, ScriptedPicture(mime, Base64.getDecoder().decode(data))) } }
            PooledPicture(shared.data, shared.picture.takeIf { it.mimeType == mime } ?: ScriptedPicture(mime, shared.picture.bytes))
        }
        val pictures = pooled.map { it.picture }
        val segments = mutableListOf<String>()
        var from = 0

        for (picture in pooled) {
            val at = body.indexOf(picture.data, from)

            if (at < 0)
                return KeptRequest(listOf(body), emptyList(), pictures)

            segments += body.substring(from, at)
            from = at + picture.data.length
        }

        segments += body.substring(from)
        return KeptRequest(segments, pooled.map { it.data }, pictures)
    }

    /** The "input" text of every request, in the order they were sent. */
    val inputs: List<String> get() = bodies.map { inputText(Json.parseToJsonElement(it).jsonObject["input"]) }
}

fun ok(body: String) = HttpReply(200, body)

/** The recorded answer [name] as a 200 reply. */
fun okRecorded(name: String, key: String = "") = ok(recordedAnswer(name, key))

/** Which candidate a request is for, read from its line "CANDIDATE n OF m". */
fun candidateOf(input: String): Int = Regex("CANDIDATE (\\d+) OF").find(input)?.groupValues?.get(1)?.toInt() ?: error("no candidate in the request")

/** The family a request asks for, read from the line under YOUR CONCEPT: family: "arch": write "type": "arch". */
fun conceptOf(input: String): String = Regex("family: \"(\\w+)\": write").find(input)?.groupValues?.get(1) ?: error("no concept in the request")

/**
 * The recorded answer that fits the concept of a request: a plan of the family it names, with the words on the color
 * that family is given for the seeded campaign (src/test/resources/layout-answers/good-<family>-golden.json; each is
 * proved by LayoutGoldenAnswersTest).
 */
fun goodAnswerFor(input: String): HttpReply = okRecorded("good-" + conceptOf(input) + "-golden")

/**
 * The recorded reply [name] with the plan in it replaced by the plan that fits the concept of [input] (a reply to a
 * request with no concept is the recorded reply as it is): the reply's status and usage are kept, so a test about those
 * keeps its subject whatever family is asked for.
 */
fun recordedAnsweringConcept(name: String, input: String): HttpReply {
    if (!hasConcept(input))
        return okRecorded(name)

    val plan = recordedText("good-" + conceptOf(input) + "-golden")
    val reply = Json.parseToJsonElement(recordedAnswer(name)).jsonObject
    val steps = reply.getValue("steps").jsonArray.map { step ->
        val object0 = step.jsonObject

        if (object0["type"]?.jsonPrimitive?.content != "model_output") object0
        else JsonObject(
            object0 + ("content" to JsonArray(listOf(buildJsonObject { put("type", "text"); put("text", plan) })))
        )
    }
    return ok(JsonObject(reply + ("steps" to JsonArray(steps))).toString())
}

/** True for a request that asks for a new design, which holds a concept; a revision and a repair of one hold none. */
fun hasConcept(input: String) = "YOUR CONCEPT" in input

/**
 * The recorded answer [name] to a request that has no concept (a revision), or the answer that fits the concept of one
 * that has.
 */
fun recordedFor(input: String, name: String): HttpReply = if (hasConcept(input)) goodAnswerFor(input) else okRecorded(name)

/**
 * True for the second call of a candidate, whose input holds the answer that was refused and the reasons ("Your
 * previous answer:", or "Your previous answer, as the studio corrected it:" for an answer that was a plan).
 */
fun isRepair(input: String) = "Your previous answer" in input

/**
 * A studio on a workspace seeded from the repository's examples (no seed production), whose Gemini key is `key` and
 * whose writer of layouts is the real [GeminiLayoutWriter] over `gemini`, so that nothing can call out. Without `key`
 * no provider has one.
 */
/**
 * The fill and the airy check (PlanFill.kt) switched off. The answers the tests of the loop replay were recorded before
 * the fill rail, and most leave a good share of the grid in no area, so a test that is about something else asks for
 * the loop as it was; LayoutFillTest runs the rail itself.
 */
internal val noFill: (AcceptedPlan, WordsMeter?) -> FilledPlan = { accepted, _ -> FilledPlan(accepted, emptyList(), emptyList(), emptyList()) }

internal val noAiry: (LayoutPlan) -> List<String> = { emptyList() }

/**
 * The small-headline check (HeadlineReach.kt) switched off, for the same reason: the recorded answers divide the
 * frame as they like, and the check measures every size of every shape.
 */
internal val noSmallHeadline: (AcceptedPlan, WordsMeter?) -> List<String> = { _, _ -> emptyList() }

/** These corrections with the fill, the airy check and the small-headline check switched off. */
internal fun Corrections.withoutFill() = Corrections(plan, pictures, noFill, noAiry, noSmallHeadline, stance)

/** These corrections with only the small-headline check switched off. */
internal fun Corrections.withoutSmallHeadline() = Corrections(plan, pictures, fill, airy, noSmallHeadline, stance)

/**
 * No stance for any candidate: the recorded answers were made before the stances, so
 * they put the picture where the family's own design does whatever position the candidate has, and are judged as for a
 * candidate that has none.
 */
internal val noStance: (PlanConcept) -> PlanStance? = { null }

/** These corrections with no candidate held to a stance. */
internal fun Corrections.withoutStances() = Corrections(plan, pictures, fill, airy, smallHeadline, noStance)

/**
 * The settings that keep a studio on the path the recorded answers were made for: a plan from every candidate, with no
 * cast. The default of a job is the directed path with the model's cast, so a test that is about the plain path says so
 * here, and a test that is about another one names it in its own settings, which come after these.
 */
val plainPath: Map<String, String> = mapOf(LAYOUT_PATH_SETTING to "plain", LAYOUT_CAST_SETTING to "studio")

fun layoutApp(
    dir: Path,
    gemini: ScriptedGemini,
    key: String? = FAKE_KEY,
    extra: Map<String, String> = emptyMap(),
    timeout: Duration = LAYOUT_CALL_TIMEOUT,
    folder: String = "workspace",
    // The recorded answers were made before systems (prompt 12 and earlier), so a studio asks for none unless a test
    // says which it offers.
    designSystems: List<String> = emptyList(),
    // The designer's tests judge one photograph for each product unless one asks for the repository's examples, which
    // show a product and a backdrop where they have a cut-out.
    examples: Path = photographExamples,
    // The recorded answers were made before the stances: they put the picture where the
    // family's own design does, whatever position the candidate has, so a studio does not gate by the stances unless a
    // test says so (VarietyGateTest).
    stances: Boolean = false,
    // A studio is on the plain path unless a test says it is not (see [plainPath]); only a test of what a job does with
    // no setting at all asks for the studio's own defaults.
    pinned: Boolean = true,
    // How a finished temporary file replaces its target in the studio's folder; a test that watches the writes replaces it.
    move: (from: Path, to: Path) -> Unit = ::replaceFile
): StudioApp {
    // The scripted answers were written for a request that names no density, so a pinned studio does not stamp the richest one on each
    // candidate ([LAYOUT_DEFAULT_DENSITY_SETTING]) or give one a toned backdrop ([LAYOUT_TONED_BACKDROP_SETTING]); a test that asks for the studio's own defaults has it.
    val settings = (if (pinned) plainPath + (LAYOUT_DEFAULT_DENSITY_SETTING to "off") + (LAYOUT_TONED_BACKDROP_SETTING to "off") else emptyMap()) + (if (key == null) emptyMap() else mapOf("GEMINI_API_KEY" to key)) + extra
    val app = StudioApp(
        StudioConfig(dir.resolve(folder), DEFAULT_PORT, null, examples), settings,
        workspace = Workspace(dir.resolve(folder), move),
        // recorded before systems (prompt 12 and earlier)
        designSystems = designSystems,
        layoutWriterFactory = { _, model, thinking -> GeminiLayoutWriter(model, timeout = timeout, thinking = thinking, client = FakeProvider.of { body -> gemini.send(body) }.textClient()) }
    )
    app.layoutDesign.corrections = Corrections().withoutFill().let { if (stances) it else it.withoutStances() }
    runBlocking { seedIfNeeded(app) }
    return app
}

/**
 * Gives [campaignId] one more size of its own, a custom format of [width] by [height] pixels, and returns its id: every
 * layout made or imported for the campaign is proved on that size as well as on the presets.
 */
fun StudioApp.addCustomSize(campaignId: String, width: Int, height: Int): String {
    val format = customFormat(width, height)
    formats.add(format)
    campaigns.write(campaigns.require(campaignId).let { it.copy(formatIds = it.formatIds + format.id) })
    return format.id
}

/** The reverse of [addCustomSize]: the size leaves the campaign and the formats of the workspace. */
fun StudioApp.removeCustomSize(campaignId: String, formatId: String) {
    campaigns.write(campaigns.require(campaignId).let { it.copy(formatIds = it.formatIds - formatId) })
    formats.remove(formatId)
}

/** Asks for layouts of [campaignId] and returns the id of the job. */
suspend fun HttpClient.startLayouts(campaignId: String, body: String = "{}"): String {
    val response = postJson("/api/campaigns/$campaignId/layouts/generate", body)
    check(response.status.value == 202) { "layouts were not started: " + response.status + " " + response.bodyAsText() }
    return response.bodyAsText().obj().str("jobId")
}

fun Job.events(type: String): List<JobEvent> = events.filter { it.type == type }

fun JobEvent.problems(): List<String> = (data?.get("problems") as? JsonArray)?.map { it.jsonPrimitive.content } ?: emptyList()

fun JobEvent.number(name: String): Int = data?.get(name)?.jsonPrimitive?.content?.toInt() ?: error("no $name in $data")


// ---- the subject locator, over scripted replies ----

/**
 * The text of a reply as the provider sends it, to the writer or the locator: one model_output step with [text], the
 * status [status] and, when [usage] is given, its usage object.
 */
fun modelReply(text: String, status: String = "completed", usage: JsonObject? = null): HttpReply = ok(
    buildJsonObject {
        put("id", "int_locate")
        put("status", status)
        put("steps", buildJsonArray {
            add(buildJsonObject {
                put("type", "model_output")
                put("content", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", text) }) })
            })
        })
        usage?.let { put("usage", it) }
    }.toString()
)

/**
 * The reply that says the product is in the box [ymin], [xmin], [ymax], [xmax] (thousandths of the photograph's height
 * and width, the provider's box_2d).
 */
fun locateFound(ymin: Int, xmin: Int, ymax: Int, xmax: Int, usage: JsonObject? = null): HttpReply =
    modelReply("{\"found\": true, \"box_2d\": [$ymin, $xmin, $ymax, $xmax]}", usage = usage)

/** The reply that says the product is not clearly in the photograph. */
fun locateNotFound(): HttpReply = modelReply("{\"found\": false}")

/**
 * The reply of a locating call to the seeded Larkwell campaign: the can for its first product, and for the second (the
 * chocolate bar) the box in [bar].
 */
fun seededLocate(bar: HttpReply = locateFound(340, 370, 670, 620)): ScriptedGemini = ScriptedGemini { _, input, _ -> if ("Citrus Sparkling Water" in input) seededCanBox() else bar }

/**
 * Where the can is in the seeded photograph of the Larkwell campaign's first product, as a model would box it: the
 * tightest box with a little room, in thousandths.
 */
fun seededCanBox(): HttpReply = locateFound(320, 415, 755, 585)

/**
 * [layoutApp] with a locator of products in photographs over [locate]'s scripted replies (so nothing can call out),
 * whose every build is counted in [built]. [layoutApp] itself builds none: a studio made with no locator factory never
 * locates.
 */
fun locateApp(
    dir: Path,
    gemini: ScriptedGemini,
    locate: ScriptedGemini,
    key: String? = FAKE_KEY,
    extra: Map<String, String> = emptyMap(),
    timeout: Duration = LAYOUT_CALL_TIMEOUT,
    folder: String = "workspace",
    built: AtomicInteger = AtomicInteger()
): StudioApp {
    val settings = plainPath + (if (key == null) emptyMap() else mapOf("GEMINI_API_KEY" to key)) + extra
    val app = StudioApp(
        StudioConfig(dir.resolve(folder), DEFAULT_PORT, null, photographExamples), settings,
        // recorded before systems (prompt 12 and earlier)
        designSystems = emptyList(),
        layoutWriterFactory = { _, model, thinking -> GeminiLayoutWriter(model, timeout = timeout, thinking = thinking, client = FakeProvider.of { body -> gemini.send(body) }.textClient()) },
        subjectLocatorFactory = { _, model, holdsKey ->
            built.incrementAndGet()
            GeminiSubjectLocator(model, holdsKey, client = FakeProvider.of { body -> locate.send(body) }.textClient())
        }
    )
    app.layoutDesign.corrections = Corrections().withoutFill().withoutStances()
    runBlocking { seedIfNeeded(app) }
    return app
}

private val storedPlan by lazy { recordedPlan("good-split-window") }

/** The time of the [n]th stored design: a second after the one before it, from the start of 2026. */
fun designTime(n: Int): String = Instant.parse("2026-01-01T00:00:00Z").plusSeconds(n.toLong()).toString()

/**
 * Writes one made design straight into the store and returns its id: no plan is proved and no digest recorded, so the
 * file is stored but is not one a lookup finds usable. That is all a choice of which design to remove reads. It was
 * made for [campaignId] of [brandId], by the job [jobId] when one is given.
 */
fun StudioApp.storeDesign(
    name: String,
    status: LayoutStatus,
    createdAt: String,
    jobId: String? = null,
    brandId: String = "migasol",
    campaignId: String = GOLDEN
): String {
    val id = layouts.newId()
    layouts.write(
        MadeLayout(
            id = id,
            name = name,
            idea = "x",
            status = status,
            plan = storedPlan,
            source = LayoutSource.FILE,
            provenance = LayoutProvenance(
                promptVersion = PROMPT_VERSION,
                jobId = jobId,
                campaignId = campaignId,
                brandId = brandId,
                attempts = 0,
                createdAt = createdAt
            ),
            proof = LayoutProofRecord(0, 0, 0, 0, 0)
        )
    )
    return id
}

/**
 * Makes a campaign of its own (a copy of the seeded Golden Mornings) use the design [id], so that the design is used
 * and is never removed to make room. Returns the campaign's id.
 */
fun StudioApp.useDesign(id: String): String {
    val campaignId = "uses-" + id.removePrefix("made-")
    campaigns.write(campaigns.require(GOLDEN).copy(id = campaignId, name = "Uses $id", templateId = id))
    return campaignId
}

/**
 * Stores [count] accepted designs, each used by a campaign of its own, and returns their ids: a store that cannot make
 * room.
 */
fun StudioApp.storeUsedDesigns(count: Int): List<String> = (1..count).map { n -> storeDesign(
    "Used $n",
    LayoutStatus.ACCEPTED,
    designTime(n)
).also { useDesign(it) } }
