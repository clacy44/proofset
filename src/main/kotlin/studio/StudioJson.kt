package io.github.clacy44.creative.studio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The one Json for the studio's own files and API bodies (documents use documentJson). */
val studioJson = Json {
    encodeDefaults = true // the browser always receives every field
    explicitNulls = false // a null field is omitted
    ignoreUnknownKeys = false // a typo in a request is a 400, as for the brief
}

/** This element with every string in it passed through [f]; numbers, booleans and nulls are left as they are. */
fun JsonElement.mapStrings(f: (String) -> String): JsonElement = when (this) {
    is JsonPrimitive -> if (isString) JsonPrimitive(f(content)) else this
    is JsonObject -> mapStrings(f)
    is JsonArray -> JsonArray(map { it.mapStrings(f) })
}

/** This object with every string in it passed through [f]. */
fun JsonObject.mapStrings(f: (String) -> String): JsonObject = JsonObject(mapValues { it.value.mapStrings(f) })
