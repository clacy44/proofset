package io.github.clacy44.creative.model

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

private val exampleJson = Files.readString(Path.of("examples/brief.json"))
private val example = parseBrief(exampleJson)

private fun assertOneProblem(brief: Brief, fragment: String) {
    val problems = validateBrief(brief)
    assertEquals(1, problems.size, problems.toString())
    assertTrue(fragment in problems.single(), problems.single())
}

class BriefTest {
    @Test
    fun `the example brief has two products`() = assertEquals(2, example.products.size)

    @Test
    fun `the example brief is for the es-MX locale`() = assertEquals("es-MX", example.market.locale)

    @Test
    fun `the example brief defaults to all three ratios`() = assertEquals(AspectRatio.entries, example.aspectRatios)

    @Test
    fun `a campaign id with capitals is rejected`() =
        assertOneProblem(example.copy(campaignId = "Summer"), "campaignId")

    @Test
    fun `a campaign id with a double hyphen is rejected`() =
        assertOneProblem(example.copy(campaignId = "summer--refresh"), "campaignId")

    @Test
    fun `a product id with a space is rejected`() =
        assertOneProblem(example.copy(products = listOf(example.products[0].copy(id = "a b"), example.products[1])), "\"a b\"")

    @Test
    fun `duplicate product ids are rejected`() =
        assertOneProblem(example.copy(products = listOf(example.products[0], example.products[0])), "more than once")

    @Test
    fun `a single product is rejected`() =
        assertOneProblem(example.copy(products = listOf(example.products[0])), "at least two products")

    @Test
    fun `a blank region is rejected`() =
        assertOneProblem(example.copy(market = example.market.copy(region = " ")), "market.region")

    @Test
    fun `a blank locale is rejected`() =
        assertOneProblem(example.copy(market = example.market.copy(locale = "")), "market.locale")

    @Test
    fun `a blank audience is rejected`() = assertOneProblem(example.copy(audience = ""), "audience")

    @Test
    fun `a blank message is rejected`() = assertOneProblem(example.copy(message = " "), "message")

    @Test
    fun `a blank product name is rejected`() =
        assertOneProblem(example.copy(products = listOf(example.products[0].copy(name = ""), example.products[1])), "name")

    @Test
    fun `a blank product description is rejected`() =
        assertOneProblem(example.copy(products = listOf(example.products[0].copy(description = ""), example.products[1])), "description")

    @Test
    fun `an empty ratio list is rejected`() = assertOneProblem(example.copy(aspectRatios = emptyList()), "aspectRatios")

    @Test
    fun `a blank translation is rejected`() =
        assertOneProblem(example.copy(translations = mapOf("es-MX" to " ")), "translations[es-MX]")

    @Test
    fun `three separate problems are all reported`() {
        val json = Json.encodeToString(example.copy(campaignId = "Bad Id", audience = "", aspectRatios = emptyList()))
        assertEquals(3, assertFailsWith<InvalidInputException> { parseBrief(json) }.problems.size)
    }

    @Test
    fun `an unknown key is rejected`() {
        val json = exampleJson.replace("\"audience\"", "\"mesage\": \"x\", \"audience\"")
        assertTrue("mesage" in assertFailsWith<InvalidInputException> { parseBrief(json) }.problems.single())
    }

    @Test
    fun `a missing field is rejected`() {
        val json = exampleJson.replace("\"message\": \"Refresh your everyday\",", "")
        assertTrue("message" in assertFailsWith<InvalidInputException> { parseBrief(json) }.problems.single())
    }

    @Test
    fun `an unknown ratio is rejected`() {
        val json = exampleJson.replace("\"campaignId\"", "\"aspectRatios\": [\"4:3\"], \"campaignId\"")
        assertTrue("4:3" in assertFailsWith<InvalidInputException> { parseBrief(json) }.problems.single())
    }

    @Test
    fun `the exception message is a heading and one indented line per problem`() {
        val e = assertFailsWith<InvalidInputException> { parseBrief(Json.encodeToString(example.copy(audience = "", message = " "))) }
        assertEquals(
            "The brief is invalid:\n  - audience must not be blank, but is \"\"\n  - message must not be blank, but is \" \"",
            e.message,
        )
    }

    @Test
    fun `a JSON syntax error is one short line`() {
        val problem = assertFailsWith<InvalidInputException> { parseBrief("{") }.problems.single()
        assertTrue(problem.startsWith("not valid JSON: "), problem)
        assertTrue('\n' !in problem, problem)
        assertTrue("JSON input" !in problem && "builder" !in problem, problem)
    }

    @Test
    fun `a missing brief file names the path`() {
        val path = Path.of("no-such-brief.json")
        val e = assertFailsWith<InvalidInputException> { loadBrief(path) }
        assertTrue(path.toString() in e.message.orEmpty())
    }
}
