package io.github.clacy44.creative.pipeline.model

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

private val exampleJson = Files.readString(Path.of("examples/larkwell/brief.json"))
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
        assertOneProblem(
            example.copy(products = listOf(example.products[0].copy(id = "a b"), example.products[1])),
            "\"a b\""
        )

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
        assertOneProblem(
            example.copy(products = listOf(example.products[0].copy(name = ""), example.products[1])),
            "name"
        )

    @Test
    fun `a blank product description is rejected`() =
        assertOneProblem(
            example.copy(products = listOf(example.products[0].copy(description = ""), example.products[1])),
            "description"
        )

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
            e.message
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

    @Test
    fun `a locale that is not a language tag is rejected, whatever makes it so`() {
        listOf(
            "es/MX",
            "es-MX/../x",
            "..",
            "es:MX",
            "C:",
            "es\\MX",
            "es_MX",
            "e",
            "es-",
            "es--MX",
            "es-MX-abcdefghi",
            "é"
        ).forEach { locale ->
            assertOneProblem(
                example.copy(market = example.market.copy(locale = locale)),
                "market.locale must be a language tag such as es-MX, but is \"$locale\""
            )
        }
    }

    @Test
    fun `a locale that is blank gets the blank message only`() {
        assertOneProblem(example.copy(market = example.market.copy(locale = " ")), "market.locale must not be blank")
    }

    @Test
    fun `language tags are accepted`() {
        listOf("en", "es-MX", "zh-Hant-TW", "spa", "en-US-x1").forEach { locale ->
            assertEquals(
                emptyList(),
                validateBrief(example.copy(market = example.market.copy(locale = locale))),
                locale
            )
        }
    }

    @Test
    fun `a translations key that is not a language tag is rejected`() {
        assertOneProblem(
            example.copy(translations = mapOf("../es" to "Hola")),
            "translations key must be a language tag such as es-MX, but is \"../es\""
        )
        assertOneProblem(example.copy(translations = mapOf("es/MX" to "Hola")), "\"es/MX\"")
    }

    @Test
    fun `a campaign or product id that is a Windows device name is refused, saying why`() {
        listOf("con", "prn", "aux", "nul", "com1", "com9", "lpt1", "lpt9").forEach { name ->
            val campaign = validateBrief(example.copy(campaignId = name))
            assertEquals(1, campaign.size, campaign.toString())
            assertTrue(
                "campaignId \"$name\" is a name Windows reserves for a device" in campaign.single(),
                campaign.single()
            )
            val product = validateBrief(
                example.copy(products = listOf(example.products[0].copy(id = name), example.products[1]))
            )
            assertTrue(
                product.single().startsWith("product id \"$name\" is a name Windows reserves"),
                product.toString()
            )
        }
    }

    @Test
    fun `ids that merely contain a device name are fine`() {
        listOf("console", "com10", "my-con", "nul-1", "lpt0").forEach { name ->
            assertEquals(emptyList(), validateBrief(example.copy(campaignId = name)), name)
        }
    }

    @Test
    fun `a locale that is a Windows device name is refused, whatever its case, saying why`() {
        listOf("con", "NUL", "Aux", "prn").forEach { locale ->
            val problems = validateBrief(example.copy(market = example.market.copy(locale = locale)))
            assertEquals(1, problems.size, problems.toString())
            assertTrue(problems.single().startsWith("market.locale \"$locale\" is a name Windows reserves for a device, and the locale becomes the file name"), problems.single())
        }
        val key = validateBrief(example.copy(translations = mapOf("aux" to "Hola"))).single()
        assertTrue(key.startsWith("translations key \"aux\" is a name Windows reserves for a device"), key)
    }

    @Test
    fun `a real language tag that begins with a device name is accepted`() {
        // con is the ISO 639-3 code for Cofan; only a file whose whole base name is a device name is reserved.
        listOf("con-EC", "prn-MX", "es-con", "en-nul", "es-MX-aux").forEach { locale ->
            assertEquals(
                emptyList(),
                validateBrief(example.copy(market = example.market.copy(locale = locale))),
                locale
            )
            assertEquals(emptyList(), validateBrief(example.copy(translations = mapOf(locale to "Hola"))), locale)
        }
    }
}

/**
 * Every sentence of the brief has its field and kind attached where it is made; nothing reads a sentence to find them.
 */
class BriefIssuesTest {
    private fun issuesOf(brief: Brief) = briefIssues(brief)

    private fun single(brief: Brief): InputProblem = issuesOf(brief)
        .also { assertEquals(1, it.size, it.toString()) }
        .single()

    @Test
    fun `the example brief has no issues`() = assertEquals(emptyList(), issuesOf(example))

    @Test
    fun `a bad campaign id is invalid and a device name is reserved`() {
        assertEquals(
            "campaignId" to ProblemKind.INVALID,
            single(example.copy(campaignId = "Summer")).let { it.field to it.kind }
        )
        assertEquals(ProblemKind.RESERVED, single(example.copy(campaignId = "con")).kind)
        assertEquals("campaignId", single(example.copy(campaignId = "con")).field)
    }

    @Test
    fun `a blank region, audience and message are blank, each with its own field`() {
        assertEquals(
            "market.region" to ProblemKind.BLANK,
            single(example.copy(market = example.market.copy(region = " "))).let { it.field to it.kind }
        )
        assertEquals("audience" to ProblemKind.BLANK, single(example.copy(audience = "")).let { it.field to it.kind })
        assertEquals("message" to ProblemKind.BLANK, single(example.copy(message = "  ")).let { it.field to it.kind })
    }

    @Test
    fun `a market locale is blank, or not a language tag, or a device name`() {
        assertEquals(
            "market.locale" to ProblemKind.BLANK,
            single(example.copy(market = example.market.copy(locale = ""))).let { it.field to it.kind }
        )
        assertEquals(
            "market.locale" to ProblemKind.INVALID,
            single(example.copy(market = example.market.copy(locale = "../es"))).let { it.field to it.kind }
        )
        assertEquals(
            "market.locale" to ProblemKind.RESERVED,
            single(example.copy(market = example.market.copy(locale = "con"))).let { it.field to it.kind }
        )
    }

    @Test
    fun `a translation locale or text names its locale as the key`() {
        val badKey = single(example.copy(translations = mapOf("es MX" to "Hola")))
        assertEquals(
            Triple("translations", ProblemKind.INVALID, "es MX"),
            Triple(badKey.field, badKey.kind, badKey.key)
        )
        val blank = single(example.copy(translations = mapOf("es-MX" to " ")))
        assertEquals(Triple("translations", ProblemKind.BLANK, "es-MX"), Triple(blank.field, blank.kind, blank.key))
        assertEquals(ProblemKind.RESERVED, single(example.copy(translations = mapOf("aux" to "Hola"))).kind)
    }

    @Test
    fun `one product is too few with the limit and the count, and no product has a count of zero`() {
        val one = single(example.copy(products = listOf(example.products[0])))
        assertEquals(listOf("products", ProblemKind.TOO_FEW, 2, 1), listOf(one.field, one.kind, one.limit, one.actual))
        val none = issuesOf(example.copy(products = emptyList())).single()
        assertEquals(
            listOf("products", ProblemKind.TOO_FEW, 2, 0),
            listOf(none.field, none.kind, none.limit, none.actual)
        )
    }

    @Test
    fun `a product id, name and description are addressed by their position in the list`() {
        val products = listOf(example.products[0], example.products[1].copy(id = "a b", name = " ", description = ""))
        val found = issuesOf(example.copy(products = products))
        assertEquals(
            listOf(
                Triple("products.id", ProblemKind.INVALID, 1),
                Triple("products.name", ProblemKind.BLANK, 1),
                Triple("products.description", ProblemKind.BLANK, 1)
            ),
            found.map { Triple(it.field, it.kind, it.index) }
        )
        assertEquals(
            ProblemKind.RESERVED,
            single(example.copy(products = listOf(example.products[0], example.products[1].copy(id = "nul")))).kind
        )
    }

    @Test
    fun `a repeated product id is reported once, at the second product that has it`() {
        val first = example.products[0]
        val repeated = issuesOf(example.copy(products = listOf(first, example.products[1], first, first)))
        val found = repeated.single()
        assertEquals(Triple("products.id", ProblemKind.DUPLICATE, 2), Triple(found.field, found.kind, found.index))
    }

    @Test
    fun `no aspect ratio is too few with a limit of one and a count of zero`() {
        val found = single(example.copy(aspectRatios = emptyList()))
        assertEquals(
            listOf("aspectRatios", ProblemKind.TOO_FEW, 1, 0),
            listOf(found.field, found.kind, found.limit, found.actual)
        )
    }

    @Test
    fun `the sentences of validateBrief are the messages of the issues, for a brief that breaks every rule at once`() {
        val broken = Brief(
            campaignId = "Bad Id",
            market = Market(" ", ""),
            audience = "",
            message = " ",
            translations = mapOf("es MX" to " "),
            products = listOf(Product("A b", "", ""), Product("A b", " ", " ")),
            aspectRatios = emptyList()
        )
        val issues = briefIssues(broken)
        assertTrue(issues.size >= 12, issues.toString())
        assertEquals(validateBrief(broken), issues.map { it.message })
        assertTrue(issues.all { it.field.isNotBlank() }, "every issue has a field")
        assertTrue(
            issues
                .map { it.kind }
                .containsAll(listOf(ProblemKind.BLANK, ProblemKind.INVALID, ProblemKind.DUPLICATE, ProblemKind.TOO_FEW))
        )
    }

    @Test
    fun `a brief that does not parse carries one issue for the file as a whole`() {
        val e = assertFailsWith<InvalidInputException> { parseBrief("{") }
        assertEquals(e.problems, e.issues.map { it.message })
        assertEquals("" to ProblemKind.INVALID, e.issues.single().let { it.field to it.kind })
    }

    @Test
    fun `parseBrief throws the issues beside the problems, in the same order`() {
        val e = assertFailsWith<InvalidInputException> { parseBrief(Json.encodeToString(example.copy(audience = "", message = " "))) }
        assertEquals(e.problems, e.issues.map { it.message })
        assertEquals(listOf("audience", "message"), e.issues.map { it.field })
    }
}
