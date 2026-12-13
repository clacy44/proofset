package io.github.clacy44.creative.pipeline.template.plan.direct.codec

import io.github.clacy44.creative.pipeline.generate.gemini.geminiSchema
import io.github.clacy44.creative.pipeline.generate.gemini.withoutItemBounds
import io.github.clacy44.creative.pipeline.generate.openai.openAiPlanSchema
import io.github.clacy44.creative.pipeline.generate.openai.openAiStrictSchema
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.planSchema
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MAX_RIDERS
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The schema of the direction answer, read off its types, in the plain form and in the strict form OpenAI takes. */
class DirectionSchemaTest {
    private val allowedKeywords = setOf("type", "properties", "required", "enum", "items", "minItems", "maxItems", "nullable")

    private fun JsonObject.path(vararg keys: String): JsonObject = keys.fold(this) { node, key -> node.getValue("properties").jsonObject.getValue(key).jsonObject }

    private fun JsonObject.required(): List<String> = getValue("required").jsonArray.map { it.jsonPrimitive.content }

    private fun JsonObject.words(): List<String> = getValue("enum").jsonArray.map { it.jsonPrimitive.content }

    /** Every schema node of the tree, including the ones under properties and items. */
    private fun nodes(schema: JsonObject): List<JsonObject> = buildList {
        add(schema)
        schema["properties"]?.jsonObject?.values?.forEach { addAll(nodes(it.jsonObject)) }
        schema["items"]?.let { addAll(nodes(it.jsonObject)) }
    }

    /** The one rule set the schema states, applied by hand to a value: kind, required keys, no other keys, enum, list length, null. */
    private fun problems(value: JsonElement, schema: JsonObject, where: String = "answer"): List<String> {
        if (value is JsonNull) return if (schema["nullable"]?.jsonPrimitive?.booleanOrNull == true) emptyList() else listOf("$where: null")

        return when (schema.getValue("type").jsonPrimitive.content) {
            "object" -> {
                if (value !is JsonObject)
                    return listOf("$where: not an object")

                val properties = schema.getValue("properties").jsonObject
                schema.required().filter { it !in value }.map { "$where: missing $it" } +
                    value.keys.filter { it !in properties }.map { "$where: unexpected $it" } +
                    value.entries.filter { it.key in properties }.flatMap { (key, child) -> problems(child, properties.getValue(key).jsonObject, "$where.$key") }
            }
            "array" -> {
                if (value !is JsonArray)
                    return listOf("$where: not an array")

                val most = schema["maxItems"]?.jsonPrimitive?.intOrNull
                (if (most != null && value.size > most) listOf("$where: more than $most") else emptyList()) +
                    value.flatMapIndexed { i, child -> problems(child, schema.getValue("items").jsonObject, "$where[$i]") }
            }
            "string" -> {
                val words = schema["enum"]?.jsonArray?.map { it.jsonPrimitive.content }

                if (value !is JsonPrimitive || !value.isString)
                    listOf("$where: not a string")
                else if (words != null && value.content !in words)
                    listOf("$where: ${value.content} is not one of $words")
                else
                    emptyList()
            }
            "integer" -> if (value is JsonPrimitive && !value.isString && value.intOrNull != null) emptyList() else listOf("$where: not an integer")
            else -> listOf("$where: unknown type")
        }
    }

    @Test
    fun `the schema is an object with the three keys of the answer, all required, and the direction's keys all optional`() {
        assertEquals("object", directionSchema.getValue("type").jsonPrimitive.content)
        assertEquals(listOf("name", "idea", "direction"), directionSchema.required())
        assertEquals(
            listOf("arrangement", "photo", "seam", "riders", "ground", "type", "button", "logo", "badge", "system", "style", "density"),
            directionSchema.path("direction").getValue("properties").jsonObject.keys.toList()
        )
        assertEquals(emptyList(), directionSchema.path("direction").required())
        assertEquals(listOf("shape"), directionSchema.path("direction", "seam").required())
        assertEquals(listOf("kind", "color"), directionSchema.path("direction", "riders").getValue("items").jsonObject.required())
        assertEquals(listOf("shape", "color"), directionSchema.path("direction", "badge").required())
    }

    @Test
    fun `the tilt of the headline is a word of two, a property that is not required, and the OpenAI and Gemini spellings of the schema list the same two words`() {
        assertEquals(emptyList(), directionSchema.path("direction", "type").required())
        assertEquals(listOf("level", "tilted"), withoutItemBounds(geminiSchema(directionSchema)).path("direction", "type", "tilt").words())

        val strictType = openAiStrictSchema(directionSchema).path("direction", "type")
        assertEquals(listOf("level", "tilted"), strictType.path("tilt").words())
        assertTrue("tilt" in strictType.required(), "OpenAI's strict form requires every key, so every answer of it carries the tilt")
    }

    @Test
    fun `the schema uses only the keywords the design allows`() {
        for (node in nodes(directionSchema))
            assertEquals(emptySet(), node.keys - allowedKeywords, node.toString().take(120))
    }

    @Test
    fun `the words of each list are the words the reader takes`() {
        val direction = directionSchema.path("direction")
        assertEquals(listOf("split", "full", "inset"), direction.path("arrangement").words())
        assertEquals(listOf("start", "end"), direction.path("photo", "end").words())
        assertEquals(listOf("start", "end", "top"), direction.path("photo", "square").words())
        assertEquals(listOf("start", "end", "middle"), direction.path("photo", "strip").words())
        assertEquals(listOf("top", "bottom"), direction.path("photo", "upright").words())
        assertEquals(listOf("compact", "regular", "generous"), direction.path("photo", "share").words())
        assertEquals(listOf("none", "mono", "tinted", "deep"), direction.path("photo", "tone").words())
        assertEquals(listOf("none", "ellipse", "arch", "archOutlined", "circle", "circleOutlined", "framed"), direction.path("photo", "mask").words())
        assertEquals(listOf("straight", "diagonal", "arc"), direction.path("seam", "shape").words())
        assertEquals(listOf("start", "end"), direction.path("seam", "rise").words())
        assertEquals(listOf("in", "out"), direction.path("seam", "bulge").words())
        assertEquals(listOf("shallow", "regular", "deep"), direction.path("seam", "depth").words())
        val rider = direction.path("riders").getValue("items").jsonObject
        assertEquals(listOf("band", "ghost", "outline", "echo", "swath", "dots"), rider.path("kind").words())
        assertEquals(listOf("photo", "ground", "across", "corner"), rider.path("side").words())
        assertEquals(listOf("thin", "regular", "wide"), rider.path("weight").words())
        assertEquals(listOf("primary", "secondary", "accent", "surface", "ink"), direction.path("ground").words())
        assertEquals(listOf("classic", "poster", "editorial", "kicker", "caps", "script"), direction.path("type", "set").words())
        assertEquals(listOf("start", "center", "end"), direction.path("type", "align").words())
        assertEquals(listOf("none", "firstWord", "lastWord", "firstLine", "middleLine", "lastLine"), direction.path("type", "accent").words())
        assertEquals(listOf("same", "text", "script"), direction.path("type", "accentFace").words())
        assertEquals(listOf("small", "regular", "large"), direction.path("type", "size").words())
        assertEquals(listOf("upper", "asWritten"), direction.path("type", "eyebrow").words())
        assertEquals(listOf("level", "tilted"), direction.path("type", "tilt").words())
        assertEquals(listOf("column", "own", "seam"), direction.path("button", "place").words())
        assertEquals(listOf("pill", "rounded", "square", "circle"), direction.path("button", "shape").words())
        assertEquals(listOf("arrow", "chevron", "none"), direction.path("button", "icon").words())
        assertEquals(listOf("primary", "accent"), direction.path("button", "color").words())
        assertEquals(listOf("small", "regular", "large"), direction.path("logo", "size").words())
        assertEquals(listOf("circle", "burst", "pill", "ribbon"), direction.path("badge", "shape").words())
        assertEquals(listOf("minimal", "editorial", "geometric", "organic", "bold", "photoLed"), direction.path("style").words())
        assertEquals(listOf("quiet", "balanced", "rich"), direction.path("density").words())
    }

    @Test
    fun `the seam, a strip's side, a rider's side and opacity, the badge, the system, the style and the density may be null, nothing else may, and riders hold at most three`() {
        val direction = directionSchema.path("direction")
        val nullable = nodes(directionSchema).count { it["nullable"] != null }
        assertEquals(8, nullable)
        assertEquals(true, direction.path("seam")["nullable"]?.jsonPrimitive?.booleanOrNull)
        assertEquals(true, direction.path("photo", "strip")["nullable"]?.jsonPrimitive?.booleanOrNull)
        assertEquals(true, direction.path("badge")["nullable"]?.jsonPrimitive?.booleanOrNull)
        assertEquals(true, direction.path("system")["nullable"]?.jsonPrimitive?.booleanOrNull)
        assertEquals(true, direction.path("style")["nullable"]?.jsonPrimitive?.booleanOrNull)
        assertEquals(true, direction.path("density")["nullable"]?.jsonPrimitive?.booleanOrNull)
        assertEquals(MAX_RIDERS, direction.path("riders")["maxItems"]?.jsonPrimitive?.intOrNull)
        assertEquals(0, direction.path("riders")["minItems"]?.jsonPrimitive?.intOrNull)
    }

    @Test
    fun `every reference direction satisfies the schema, and an answer with something the schema forbids does not`() {
        for (reference in referenceDirections)
            assertEquals(emptyList(), problems(Json.parseToJsonElement(reference.text), directionSchema), reference.file)

        val answer = Json.parseToJsonElement(referenceDirections.first().text).jsonObject
        assertTrue(problems(JsonObject(answer + ("extra" to JsonPrimitive(1))), directionSchema).isNotEmpty())
        assertTrue(problems(JsonObject(answer - "name"), directionSchema).isNotEmpty())
        val direction = answer.getValue("direction").jsonObject
        assertTrue(problems(JsonObject(answer + ("direction" to JsonObject(direction + ("arrangement" to JsonPrimitive("wide"))))), directionSchema).isNotEmpty())
        val riders = direction.getValue("riders").jsonArray
        assertTrue(problems(JsonObject(answer + ("direction" to JsonObject(direction + ("riders" to JsonArray(riders + riders))))), directionSchema).isNotEmpty())
    }

    @Test
    fun `the schema text is the schema, written once and without spaces, and the plan's own schema does not state the direction`() {
        assertEquals(directionSchema.toString(), directionSchemaText)
        assertFalse(directionSchemaText.contains("\n"))
        assertFalse("direction" in planSchema.getValue("properties").jsonObject)
    }

    @Test
    fun `the Gemini spelling of the schema holds the same properties, with the bounds taken out`() {
        val spelled = withoutItemBounds(geminiSchema(directionSchema))
        assertFalse("\"nullable\"" in spelled.toString())
        assertFalse("maxItems" in spelled.toString())
        assertEquals(nodes(directionSchema).size, nodes(spelled).size)
    }

    // The OpenAI strict form: the same shaping the plan's schema gets.

    private val strict = openAiStrictSchema(directionSchema)

    @Test
    fun `in OpenAI's strict form every object lists all of its properties as required and takes no others, and no property is optional`() {
        val objects = nodes(strict).filter { it["properties"] != null }
        assertTrue(objects.size >= 9, "the direction has many objects")

        for (node in objects) {
            assertEquals(node.getValue("properties").jsonObject.keys, node.required().toSet())
            assertEquals(JsonPrimitive(false), node["additionalProperties"])
        }

        val open = nodes(strict).filter { node -> node["type"].let { it == JsonPrimitive("object") || (it is JsonArray && JsonPrimitive("object") in it) } }
        assertTrue(open.isNotEmpty())

        for (node in open) {
            assertTrue(node["properties"] != null, "an object with no properties is open: " + node)
            assertEquals(JsonPrimitive(false), node["additionalProperties"])
        }
    }

    @Test
    fun `in OpenAI's strict form no node uses a keyword it lacks, and a value that may be null says so with a type array`() {
        val keys = nodes(strict).flatMap { it.keys }

        for (keyword in listOf("nullable", "minItems", "maxItems"))
            assertTrue(keyword !in keys, keyword)

        val direction = strict.path("direction")
        assertEquals(JsonArray(listOf(JsonPrimitive("object"), JsonPrimitive("null"))), direction.path("seam")["type"])
        assertEquals(JsonArray(listOf(JsonPrimitive("integer"), JsonPrimitive("null"))), direction.path("riders").getValue("items").jsonObject.path("opacity")["type"])
        assertEquals(JsonArray(listOf(JsonPrimitive("string"), JsonPrimitive("null"))), direction.path("system")["type"])
    }

    @Test
    fun `in OpenAI's strict form a list of words that may be null ends with null, so the studio's style and density can be left unwritten`() {
        val direction = strict.path("direction")

        for (key in listOf("style", "density")) {
            val node = direction.path(key)
            assertEquals(JsonNull, node.getValue("enum").jsonArray.last(), key)
            assertEquals(JsonArray(listOf(JsonPrimitive("string"), JsonPrimitive("null"))), node["type"], key)
        }

        assertEquals(JsonNull, direction.path("photo", "strip").getValue("enum").jsonArray.last())
        assertFalse(JsonNull in direction.path("arrangement").getValue("enum").jsonArray, "a list that may not be null does not end with null")
    }

    @Test
    fun `the plan's strict form is as it was, and an answer with every key written is read as the same answer`() {
        assertFalse("direction" in openAiPlanSchema().getValue("properties").jsonObject)

        val everyKey = Json {
            encodeDefaults = true
            explicitNulls = true
        }

        for (reference in referenceDirections) {
            val answer = reference.answer
            val written = Json.parseToJsonElement(everyKey.encodeToString(DirectedAnswer.serializer(), answer))
            assertEquals(emptyList(), sameKeys(written, strict), reference.file)
            assertEquals(answer, assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(written.toString())).value, reference.file)
        }

        val defaults = Json.parseToJsonElement(everyKey.encodeToString(DirectedAnswer.serializer(), DirectedAnswer("Plain", "", ArtDirection())))
        assertEquals(DirectedAnswer("Plain", "", ArtDirection()), assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(defaults.toString())).value)
        assertEquals(emptyList(), sameKeys(defaults, strict))
    }

    /** The keys of [value] against the properties of the strict [node], object by object: what each lacks or adds. */
    private fun sameKeys(value: JsonElement, node: JsonObject, where: String = "answer"): List<String> = when {
        value is JsonObject && node["properties"] != null -> {
            val properties = node.getValue("properties").jsonObject
            (value.keys - properties.keys).map { "$where: unexpected $it" } +
                (properties.keys - value.keys).map { "$where: lacks $it" } +
                value.entries.filter { it.key in properties }.flatMap { (key, child) -> sameKeys(child, properties.getValue(key).jsonObject, "$where.$key") }
        }
        value is JsonArray && node["items"] != null -> value.flatMapIndexed { i, child -> sameKeys(child, node.getValue("items").jsonObject, "$where[$i]") }
        else -> emptyList()
    }
}
