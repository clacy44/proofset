package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplateIds
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The keys a plan and a template gained for the seam, the riders and the art direction: none is written when unset. */
private val seamKeys = setOf("seam", "riders", "direction")

/**
 * The plan files of the product: the example, the four built-in plans, the four system plans and the worked plans. The
 * reference directions under layouts/directions are art directions, not plans, and are held by DirectionRulesTest.
 */
private fun resourcePlans(): List<String> = Files.walk(Path.of("src/main/resources/layouts")).use { files ->
    files
        .map { it.toString().replace('\\', '/') }
        .filter { it.endsWith(".json") && "/layouts/directions/" !in it }
        .sorted()
        .toList()
}

/** Every key of [element], at any depth. */
private fun keysOf(element: JsonElement): Set<String> = when (element) {
    is JsonObject -> element.keys + element.values.flatMap { keysOf(it) }
    is JsonArray -> element.flatMap { keysOf(it) }.toSet()
    else -> emptySet()
}

/**
 * True when every key of [written] is in [file] with a value that [isWithin] it in turn: the text a plan is written as
 * has left out values its file spells out (a tone of none, say), and has written nothing the file does not hold.
 */
private fun isWithin(written: JsonElement, file: JsonElement): Boolean = when {
    written is JsonObject && file is JsonObject -> written.all { (key, value) -> file[key]?.let { isWithin(value, it) } == true }
    written is JsonArray && file is JsonArray -> written.size == file.size && written.indices.all { isWithin(written[it], file[it]) }
    else -> written == file
}

/**
 * The plan language gained a seam and riders on each shape, a wide and a strip layout and a template seam, all optional
 * and none written when it holds its default. A stored plan is read again against the digest of its compiled template
 * (LayoutStore.kt), so a plan on file must encode to what it always did: its own JSON when it is written again, and, once
 * compiled, a template without any seam key. PlanDigestGoldenTest pins the template bytes of the plans of the tests;
 * this holds the plans and templates under src/main/resources.
 */
class DigestStabilityTest {
    @Test
    fun `every plan under the resources is written again with nothing its file does not have, and with no seam, rider or wide or strip layout`() {
        val files = resourcePlans()
        assertTrue(files.size >= 13, files.toString())

        for (file in files) {
            val text = Files.readString(Path.of(file))
            val plan = readPlan(file)

            val written = Json.parseToJsonElement(encodePlan(plan))
            assertTrue(isWithin(written, Json.parseToJsonElement(text)), "$file writes a key or a value its file does not have")
            assertEquals(plan, (decodePlan(encodePlan(plan)) as PlanResult.Ok).value, file)
            assertEquals(emptySet(), keysOf(Json.parseToJsonElement(encodePlan(plan))).intersect(seamKeys), file)
            assertEquals(null, plan.layouts.wide, file)
            assertEquals(null, plan.layouts.strip, file)
        }
    }

    @Test
    fun `every plan under the resources compiles to a template with no seam key, and every template under them has none`() {
        for (file in resourcePlans())
            assertEquals(emptySet(), keysOf(Json.parseToJsonElement(encodeTemplate(compiled(readPlan(file))))).intersect(seamKeys), file)

        assertTrue(builtInTemplateIds.size >= 12, builtInTemplateIds.toString())

        for (id in builtInTemplateIds) {
            val template = checkNotNull(builtInTemplate(id))
            assertEquals(emptySet(), keysOf(Json.parseToJsonElement(encodeTemplate(template))).intersect(seamKeys), id)
            assertTrue(template.layouts.values.all { it.seam == null }, id)
        }
    }
}
