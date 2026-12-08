package io.github.clacy44.creative.studio

import io.github.clacy44.creative.studio.store.seedIfNeeded
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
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
 * A studio over a workspace seeded from the repository's examples, with the real renderer, templates and brand tokens
 * (no stubs).
 */
fun realApp(dir: Path, settings: Map<String, String> = emptyMap()): StudioApp =
    StudioApp(StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder), settings).also { runBlocking { seedIfNeeded(it) } }

/** The seeded MigaSol campaign (template arch) and the creative most tests work on. */
const val GOLDEN = "migasol-golden-mornings"
const val SQUARE_ES = "hot-cake-mix/social-square/es-MX"
const val SQUARE_ES_PATH = "/api/campaigns/$GOLDEN/documents/$SQUARE_ES"

suspend fun HttpClient.build(campaignId: String, keys: List<String>?, mode: String = "missing"): HttpResponse {
    val body = buildJsonObject {
        if (keys != null) put("keys", buildJsonArray { keys.forEach { add(JsonPrimitive(it)) } })
        put("mode", mode)
    }
    return postJson("/api/campaigns/$campaignId/documents/build", body.toString())
}

suspend fun HttpClient.getJson(url: String): JsonObject {
    val response = get(url)
    val text = response.bodyAsText()
    assertEquals(HttpStatusCode.OK, response.status, "GET $url: $text")
    return text.obj()
}

/** Builds [SQUARE_ES] and returns the document view as the editor would load it. */
suspend fun HttpClient.builtSquare(): JsonObject {
    val response = build(GOLDEN, listOf(SQUARE_ES))
    assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
    return getJson(SQUARE_ES_PATH)
}

fun JsonObject.document(): JsonObject = getValue("document").jsonObject
fun JsonObject.layers(): List<JsonObject> = getValue("layers").jsonArray.map { it.jsonObject }
fun JsonObject.layer(id: String): JsonObject = layers().first { it.getValue("id").jsonPrimitive.content == id }
fun JsonObject.layerOrNull(id: String): JsonObject? = layers().firstOrNull { it.getValue("id").jsonPrimitive.content == id }
fun JsonObject.str(name: String): String = getValue(name).jsonPrimitive.content
fun JsonObject.num(name: String): Double = getValue(name).jsonPrimitive.content.toDouble()
fun JsonObject.long(name: String): Long = getValue(name).jsonPrimitive.content.toLong()
fun JsonObject.strings(name: String): List<String> = (this[name] as? JsonArray)?.map { it.jsonPrimitive.content } ?: emptyList()

fun JsonObject.with(vararg changes: Pair<String, JsonElement>): JsonObject = JsonObject(this + changes)
fun JsonObject.withNumber(name: String, value: Double): JsonObject = with(name to JsonPrimitive(value))
fun JsonObject.withText(name: String, value: String): JsonObject = with(name to JsonPrimitive(value))

/** The document with the layer [id] replaced by [change] of it. */
fun JsonObject.changingLayer(id: String, change: (JsonObject) -> JsonObject): JsonObject =
    with("layers" to JsonArray(layers().map { if (it.str("id") == id) change(it) else it }))

fun JsonObject.withLayers(layers: List<JsonObject>): JsonObject = with("layers" to JsonArray(layers))

/** The body of PUT: the document as loaded (with its revision) and what to reset. */
fun saveBody(view: JsonObject, document: JsonObject = view.document(), reset: JsonElement? = null): String =
    buildJsonObject {
        put("baseRevision", view.document().long("revision"))
        put("document", document)
        if (reset != null) put("reset", reset)
    }.toString()

suspend fun HttpClient.save(
    path: String,
    view: JsonObject,
    document: JsonObject = view.document(),
    reset: JsonElement? = null
): HttpResponse =
    putJson(path, saveBody(view, document, reset))

fun resetOf(layerId: String, vararg properties: String): JsonElement = buildJsonArray {
    add(buildJsonObject { put("layerId", layerId); put("properties", buildJsonArray { properties.forEach { add(JsonPrimitive(it)) } }) })
}

fun decodePng(bytes: ByteArray): BufferedImage = ImageIO.read(ByteArrayInputStream(bytes)) ?: error("not an image")

val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)

fun ByteArray.isPng() = size > 4 && copyOfRange(0, 4).contentEquals(PNG_SIGNATURE)

suspend fun HttpClient.getBytes(url: String, ifNoneMatch: String? = null): Pair<HttpResponse, ByteArray> {
    val response = get(url) { if (ifNoneMatch != null) header("If-None-Match", ifNoneMatch) }
    return response to response.bodyAsBytes()
}

suspend fun HttpClient.deleteOk(url: String): HttpResponse = delete(url)
