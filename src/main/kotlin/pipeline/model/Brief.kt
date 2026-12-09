package io.github.clacy44.creative.pipeline.model

import java.nio.file.Path
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The market a campaign runs in: a region for the prompt and a locale for the language. */
@Serializable
data class Market(
    val region: String,
    val locale: String
)

/** One product to make ads for. Its id becomes a folder name. */
@Serializable
data class Product(
    val id: String,
    val name: String,
    val description: String
)

/** One campaign: what to say, to whom, where, and for which products and shapes. */
@Serializable
data class Brief(
    val campaignId: String,
    val market: Market,
    val audience: String,
    val message: String,
    val translations: Map<String, String> = emptyMap(),
    val products: List<Product>,
    val aspectRatios: List<AspectRatio> = AspectRatio.entries
)

// A locale is a segment of every creative's path, so it must be a language tag: letters and digits joined by hyphens,
// which cannot hold a separator, a dot segment or a drive colon.
private val localePattern = Regex("[A-Za-z]{2,3}(-[A-Za-z0-9]{1,8})*")

/**
 * Decodes and validates a brief, rejecting unknown keys so a typo is caught. Throws [InvalidInputException] listing
 * every problem.
 */
fun parseBrief(json: String): Brief {
    val brief = try {
        Json.decodeFromString<Brief>(json)
    } catch (e: SerializationException) {
        throw invalidInput("brief", listOf(jsonIssue(e)))
    }

    val issues = briefIssues(brief)
    if (issues.isNotEmpty()) throw invalidInput("brief", issues)

    return brief
}

/** Reads a brief file as UTF-8 and parses it. */
fun loadBrief(file: Path): Brief = parseBrief(readInputFile("brief", file))

/** Returns every rule the brief breaks, each naming the field and the offending value; empty means valid. */
fun validateBrief(brief: Brief): List<String> = briefIssues(brief).map { it.message }

/**
 * Every rule the brief breaks, each as one sentence together with the field and kind the studio shows it by.
 * Each sentence is made here, once, with its field: nothing reads a sentence back to find out what it is about.
 */
fun briefIssues(brief: Brief): List<InputProblem> = buildList {
    // [label] is how the sentence names the value; [field] is the brief field it belongs to, [key] a map key, [index] a
    // list position.
    fun reportIfBlank(label: String, value: String, field: String, key: String? = null, index: Int? = null) {
        if (value.isBlank()) {
            val problem = InputProblem(
                field = field,
                kind = ProblemKind.BLANK,
                message = "$label must not be blank, but is \"$value\"",
                key = key,
                index = index
            )
            add(problem)
        }
    }

    fun reportIfBadId(label: String, value: String, field: String, index: Int? = null) {
        if (!slugPattern.matches(value)) {
            val problem = InputProblem(
                field = field,
                kind = ProblemKind.INVALID,
                message = "$label must be lowercase letters, digits and single hyphens, but is \"$value\"",
                index = index
            )
            add(problem)
        } else if (isWindowsDeviceName(value)) {
            val problem = InputProblem(
                field = field,
                kind = ProblemKind.RESERVED,
                message = "$label \"$value\" is a name Windows reserves for a device, so it cannot be a folder name: " +
                    "choose another",
                index = index
            )
            add(problem)
        }
    }

    fun reportIfBadLocale(label: String, value: String, field: String, key: String? = null) {
        if (!localePattern.matches(value)) {
            val problem = InputProblem(
                field = field,
                kind = ProblemKind.INVALID,
                message = "$label must be a language tag such as es-MX, but is \"$value\"",
                key = key
            )
            add(problem)
        } else if (isWindowsDeviceName(value)) {
            // The locale becomes the file name "<locale>.png", and Windows reserves a device name as a base name, with
            // or without an extension. Only the whole locale can be one: "con-EC" is a real language tag and a legal
            // file name.
            val problem = InputProblem(
                field = field,
                kind = ProblemKind.RESERVED,
                message = "$label \"$value\" is a name Windows reserves for a device, and the locale becomes " +
                    "the file name \"$value.png\": choose another",
                key = key
            )
            add(problem)
        }
    }

    reportIfBadId("campaignId", brief.campaignId, "campaignId")
    reportIfBlank("market.region", brief.market.region, "market.region")
    reportIfBlank("market.locale", brief.market.locale, "market.locale")
    if (brief.market.locale.isNotBlank()) reportIfBadLocale("market.locale", brief.market.locale, "market.locale")
    reportIfBlank("audience", brief.audience, "audience")
    reportIfBlank("message", brief.message, "message")
    brief.translations.forEach { (locale, text) ->
        reportIfBadLocale(label = "translations key", value = locale, field = "translations", key = locale)
        reportIfBlank(label = "translations[$locale]", value = text, field = "translations", key = locale)
    }

    if (brief.products.size < 2) {
        val problem = InputProblem(
            field = "products",
            kind = ProblemKind.TOO_FEW,
            message = "at least two products are required, but the brief has ${brief.products.size}",
            limit = 2,
            actual = brief.products.size
        )
        add(problem)
    }
    brief.products.forEachIndexed { index, product ->
        reportIfBadId(label = "product id", value = product.id, field = "products.id", index = index)
        reportIfBlank(
            label = "product \"${product.id}\" name",
            value = product.name,
            field = "products.name",
            index = index
        )
        reportIfBlank(
            label = "product \"${product.id}\" description",
            value = product.description,
            field = "products.description",
            index = index
        )
    }
    // One sentence per repeated id, in the order the ids first appear; the position is the second product that has the
    // id.
    val repeatedIds = brief.products
        .groupBy { it.id }
        .filterValues { it.size > 1 }
        .keys
    repeatedIds.forEach { id ->
        val sameId = brief.products
            .withIndex()
            .filter { it.value.id == id }
        val second = sameId[1].index
        val problem = InputProblem(
            field = "products.id",
            kind = ProblemKind.DUPLICATE,
            message = "product id \"$id\" is used more than once",
            index = second
        )
        add(problem)
    }

    if (brief.aspectRatios.isEmpty()) {
        val problem = InputProblem(
            field = "aspectRatios",
            kind = ProblemKind.TOO_FEW,
            message = "aspectRatios must not be empty",
            limit = 1,
            actual = 0
        )
        add(problem)
    }
}
