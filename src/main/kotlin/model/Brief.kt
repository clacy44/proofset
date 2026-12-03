package io.github.clacy44.creative.model

import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The market a campaign runs in: a region for the prompt and a locale for the language. */
@Serializable
data class Market(val region: String, val locale: String)

/** One product to make ads for. Its id becomes a folder name. */
@Serializable
data class Product(val id: String, val name: String, val description: String)

/** One campaign: what to say, to whom, where, and for which products and shapes. */
@Serializable
data class Brief(
    val campaignId: String,
    val market: Market,
    val audience: String,
    val message: String,
    val translations: Map<String, String> = emptyMap(),
    val products: List<Product>,
    val aspectRatios: List<AspectRatio> = AspectRatio.entries,
)

private val idPattern = Regex("[a-z0-9]+(-[a-z0-9]+)*")

/** Decodes and validates a brief, rejecting unknown keys so a typo is caught. Throws [InvalidInputException] listing every problem. */
fun parseBrief(json: String): Brief {
    val brief = try {
        Json.decodeFromString<Brief>(json)
    } catch (e: SerializationException) {
        throw InvalidInputException("brief", listOf(e.message ?: "invalid JSON"))
    }
    val problems = validateBrief(brief)
    if (problems.isNotEmpty()) throw InvalidInputException("brief", problems)
    return brief
}

/** Reads a brief file as UTF-8 and parses it. */
fun loadBrief(file: Path): Brief {
    val text = try {
        Files.readString(file)
    } catch (e: NoSuchFileException) {
        throw InvalidInputException("brief", listOf("file not found: $file"))
    } catch (e: IOException) {
        throw InvalidInputException("brief", listOf("cannot read $file: ${e.message}"))
    }
    return parseBrief(text)
}

/** Returns every rule the brief breaks, each naming the field and the offending value; empty means valid. */
fun validateBrief(brief: Brief): List<String> = buildList {
    fun reportIfBlank(field: String, value: String) {
        if (value.isBlank()) add("$field must not be blank, but is \"$value\"")
    }
    fun reportIfBadId(field: String, value: String) {
        if (!idPattern.matches(value)) add("$field must be lowercase letters, digits and single hyphens, but is \"$value\"")
    }

    reportIfBadId("campaignId", brief.campaignId)
    reportIfBlank("market.region", brief.market.region)
    reportIfBlank("market.locale", brief.market.locale)
    reportIfBlank("audience", brief.audience)
    reportIfBlank("message", brief.message)
    brief.translations.forEach { (locale, text) -> reportIfBlank("translations[$locale]", text) }

    if (brief.products.size < 2) add("at least two products are required, but there are ${brief.products.size}")
    brief.products.forEach { product ->
        reportIfBadId("product id", product.id)
        reportIfBlank("product \"${product.id}\" name", product.name)
        reportIfBlank("product \"${product.id}\" description", product.description)
    }
    brief.products.groupBy { it.id }.filterValues { it.size > 1 }.keys
        .forEach { add("product id \"$it\" is used more than once") }

    if (brief.aspectRatios.isEmpty()) add("aspectRatios must not be empty")
}
