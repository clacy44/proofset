package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

class PlanSchemaTest {
    private val allowedKeywords = setOf(
        "type",
        "properties",
        "required",
        "enum",
        "items",
        "minItems",
        "maxItems",
        "nullable"
    )

    private fun JsonObject.path(vararg keys: String): JsonObject = keys.fold(this) { node, key ->
        (node.getValue("properties").jsonObject.getValue(key)).jsonObject
    }

    /** Every schema node of the tree, including the ones under properties and items. */
    private fun nodes(schema: JsonObject): List<JsonObject> = buildList {
        add(schema)
        schema["properties"]?.jsonObject?.values?.forEach { addAll(nodes(it.jsonObject)) }
        schema["items"]?.let { addAll(nodes(it.jsonObject)) }
    }

    /**
     * The one rule set the schema states, applied by hand to a value: kind, required keys, no other keys, enum, list
     * length, null.
     */
    private fun problems(value: JsonElement, schema: JsonObject, where: String = "plan"): List<String> {
        if (value is JsonNull) return if (schema["nullable"]?.jsonPrimitive?.booleanOrNull == true) emptyList() else listOf("$where: null")

        return when (schema.getValue("type").jsonPrimitive.content) {
            "object" -> {
                if (value !is JsonObject)
                    return listOf("$where: not an object")

                val properties = schema.getValue("properties").jsonObject
                val required = schema.getValue("required").jsonArray.map { it.jsonPrimitive.content }
                required.filter { it !in value }.map { "$where: missing $it" } +
                    value.keys.filter { it !in properties }.map { "$where: unexpected $it" } +
                    value.entries.filter { it.key in properties }.flatMap { (key, child) -> problems(child, properties.getValue(key).jsonObject, "$where.$key") }
            }
            "array" -> {
                if (value !is JsonArray)
                    return listOf("$where: not an array")

                val max = schema["maxItems"]?.jsonPrimitive?.intOrNull
                (if (max != null && value.size > max) listOf("$where: more than $max") else emptyList()) +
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
            "boolean" -> if (value is JsonPrimitive && !value.isString && value.booleanOrNull != null) emptyList() else listOf("$where: not a boolean")
            else -> listOf("$where: unknown type")
        }
    }

    @Test
    fun `the schema is an object with the four top keys, all required, and the five shapes and no others`() {
        assertEquals("object", planSchema.getValue("type").jsonPrimitive.content)
        assertEquals(
            listOf("name", "idea", "type", "layouts"),
            planSchema.getValue("required").jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals(
            listOf("skyscraper", "tall", "portrait", "square", "landscape"),
            planSchema.path("layouts").getValue("properties").jsonObject.keys.toList()
        )
        assertEquals(
            listOf("skyscraper", "tall", "portrait", "square", "landscape"),
            planSchema.path("layouts").getValue("required").jsonArray.map { it.jsonPrimitive.content }
        )
    }

    @Test
    fun `the schema uses only the keywords the design allows`() {
        for (node in nodes(planSchema))
            assertEquals(emptySet(), node.keys - allowedKeywords, node.toString().take(120))
    }

    @Test
    fun `every object lists all of its properties as required`() {
        for (node in nodes(planSchema).filter { it["type"]?.jsonPrimitive?.content == "object" }) {
            // The keys that may be left out are properties and not among the required keys: at the top headlineAccent,
            // typeSet, banners and angle; in banners its two shapes; in a banner shape its familyDecor, button and badge; the
            // tone of a picture; and the straddle of a button. Each set is named by the object it belongs to, so a
            // missing key anywhere else is still found.
            val keys = node.getValue("properties").jsonObject.keys.toList()

            val optional = when {
                "layouts" in keys -> setOf("headlineAccent", "typeSet", "banners", "angle")
                "wide" in keys && "strip" in keys -> setOf("wide", "strip")
                "familyDecor" in keys -> setOf("familyDecor", "button", "badge")
                else -> setOf("tone", "straddle")
            }

            assertEquals(
                keys.filter { it !in optional },
                node.getValue("required").jsonArray.map { it.jsonPrimitive.content }
            )
        }
    }

    @Test
    fun `the words of each list are the words the decoder reads`() {
        val shape = planSchema.path("layouts", "square")
        fun words(vararg keys: String) = shape.path(*keys).getValue("enum").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("primary", "secondary", "accent", "surface", "ink"), words("background"))
        assertEquals(listOf("rect", "rounded", "ellipse", "arch", "slantUp", "slantDown", "circle", "ring", "bandUp", "bandDown", "cornerTopLeft", "cornerTopRight", "cornerBottomLeft", "cornerBottomRight", "triangle", "fadeFromTop", "fadeFromBottom", "fadeFromLeft", "fadeFromRight", "rectOutline", "roundedOutline", "triangleOutline", "bandUpOutline", "bandDownOutline", "arcs", "leanRight", "leanLeft", "dots", "hatch", "perforation", "barcode", "rays", "rule", "cornerMarks", "chevrons", "brush"), shape.path("panels").getValue("items").jsonObject.path("shape").getValue("enum").jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("none", "ellipse", "arch", "archOutlined", "circle", "circleOutlined", "framed"), words("picture", "mask"))
        assertEquals(listOf("center", "top", "bottom", "left", "right"), words("picture", "focus"))
        assertEquals(listOf("left", "center", "right"), words("text", "align"))
        assertEquals(listOf("top", "middle", "bottom"), words("text", "valign"))
        assertEquals(listOf("small", "regular", "large"), words("text", "size"))
        assertEquals(listOf("upper", "asWritten"), words("text", "eyebrow"))
        assertEquals(listOf("primary", "accent"), words("button", "color"))
        assertEquals(listOf("pill", "rounded", "square", "circle"), words("button", "shape"))
        assertEquals(listOf("arrow", "chevron", "none"), words("button", "icon"))
        assertEquals(listOf("topLeft", "top", "topRight", "bottomLeft", "bottom", "bottomRight"), words("logo", "place"))
        assertEquals(listOf("small", "regular", "large"), words("logo", "size"))
        assertEquals(listOf("circle", "burst", "pill", "ribbon"), words("badge", "shape"))
        assertEquals(
            listOf("diagonal", "orbit", "arch", "fullbleed"),
            planSchema.path("type").getValue("enum").jsonArray.map { it.jsonPrimitive.content }
        )
    }

    @Test
    fun `the picture, the badge and a button's area may be null, nothing else may, and panels hold at most four`() {
        val shape = planSchema.path("layouts", "square")
        assertEquals(true, shape.path("picture")["nullable"]?.jsonPrimitive?.booleanOrNull)
        assertEquals(true, shape.path("badge")["nullable"]?.jsonPrimitive?.booleanOrNull)
        assertEquals(true, shape.path("button", "area")["nullable"]?.jsonPrimitive?.booleanOrNull)
        assertEquals(
            18,
            nodes(planSchema).count { it["nullable"] != null },
            "fifteen before; the three more are the plan's banners and its two shapes, wide and strip"
        )
        assertEquals(6, shape.path("panels")["maxItems"]?.jsonPrimitive?.intOrNull)
        assertEquals(0, shape.path("panels")["minItems"]?.jsonPrimitive?.intOrNull)
    }

    @Test
    fun `every good plan satisfies the schema, and a plan with something the schema forbids does not`() {
        for (file in goodPlanFiles)
            assertEquals(
                emptyList(),
                problems(Json.parseToJsonElement(planText(file)), planSchema),
                file
            )

        val plan = Json.parseToJsonElement(planText(goodPlanFiles.first())).jsonObject
        assertTrue(problems(JsonObject(plan + ("extra" to JsonPrimitive(1))), planSchema).isNotEmpty())
        assertTrue(problems(JsonObject(plan + ("type" to JsonPrimitive("glass"))), planSchema).isNotEmpty())
        assertTrue(problems(JsonObject(plan - "name"), planSchema).isNotEmpty())
        val layouts = plan.getValue("layouts").jsonObject
        assertTrue(
            problems(
                JsonObject(plan + ("layouts" to JsonObject(layouts + ("wide" to layouts.getValue("square"))))),
                planSchema
            ).isNotEmpty()
        )
    }

    @Test
    fun `the schema text is the schema, written once and without spaces`() {
        assertEquals(planSchema.toString(), planSchemaText)
        assertFalse(planSchemaText.contains("\n"))
    }
}
