package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The deepest nesting that is read; the plan's own values lie at most six levels down. */
private const val MAX_NESTING = 16

/** The most characters of a word or number from the answer that a sentence repeats. */
private const val MAX_SHOWN = 24

/** The text of a whole number as JSON writes it: no plus sign, no fraction, no exponent, no leading zero. */
private val intText = Regex("-?(0|[1-9][0-9]*)")

private val offsetPattern = Regex("offset ([0-9]+)")

private val plainKeyPattern = Regex("[A-Za-z_][A-Za-z0-9_]*")

/**
 * The sentence for the first fault that the strict pass of [decodePlan] finds in [text], or null when the decoder may
 * read it. The pass runs before the decoder reads the text. The decoder keeps the last of a key given twice and reads a
 * number or true or false written as a string, so this pass refuses what it would let through: a key given twice in one
 * object, nesting deeper than [MAX_NESTING], and then, walking the parsed text against the plan's own type, an unknown
 * or missing key, a word outside its list, a value of the wrong kind (a string where a number or true or false goes, a
 * non-string where text or a word goes), a whole number not written as `-?(0|[1-9][0-9]*)` or too large for an Int, and a decimal
 * that is text, true or false, or not a finite number (the plan's decimals are the story's logo scale, its crop's two anchors and the picture anchors' x and y).
 * Every sentence names the JSON path and no type. The scan is iterative, so no answer can exhaust the stack. A key
 * whose property has a default in the plan's types may be left out; today that is headlineAccent, typeSet, banners, angle,
 * direction, storyRows, storyAtFoot, storyAtTop, storyCrop with its anchorX and anchorY, storyLogoScale and pictureAnchors (each class's anchor with its x and y), the wide and the strip of layouts,
 * each shape's seam and riders (and, inside banners, the look of a shape's devices), and a test holds it so. A plan of the [form] ANSWER
 * does not know the keys the form withholds (the direction, the story rows, the story's foot, crop and logo scale of the plan, its picture anchors, the wide
 * and strip of its layouts, the seam and riders of a shape): each is refused as an unknown key where it stands, and the sentence does
 * not list it.
 */
internal fun strictProblem(text: String, form: PlanForm = PlanForm.ANSWER): String? =
    strictProblem(text, LayoutPlan.serializer().descriptor, form.withheld)

/**
 * [strictProblem] for a text that is read as the type [descriptor] describes, not as a plan: the same pass, and the same
 * sentences, with the keys, words and kinds of [descriptor] in place of the plan's. The keys in [withheld], by the simple name
 * of the class that holds them, are refused as unknown at any depth, and the sentences leave them out of the list of keys.
 */
internal fun strictProblem(text: String, descriptor: SerialDescriptor, withheld: Map<String, Set<String>> = emptyMap()): String? {
    scanProblem(text)?.let { return it }

    val tree = try {
        Json.parseToJsonElement(text)
    } catch (e: IllegalArgumentException) {
        val at = offsetPattern.find(e.message.orEmpty())?.groupValues?.get(1)
        val goesWrong = if (at != null) "; it goes wrong at character $at" else ""
        return notLayoutData("the text is not JSON that can be read" + goesWrong)
    }

    return misfit(tree, descriptor, "$", withheld)?.let { notLayoutData(it) }
}

internal fun notLayoutData(detail: String): String = "Not valid layout data: $detail."

/**
 * The sentence an answer is refused with when it is nested deeper than the plan may be; it is what [strictProblem] says
 * without the position.
 */
val PLAN_NESTING_PROBLEM: String = notLayoutData("the text is nested more than $MAX_NESTING levels deep")

/**
 * True when objects and lists open in [text] more than [limit] levels deep at once. It reads [text] once, from left to
 * right, with a counter, and skips strings, so no text can exhaust the stack, and nothing needs to be decoded for it to
 * answer. Text that is not JSON is not its business: an unfinished string ends the count, and the parser's refusal is
 * left to whoever parses it. For a caller that is about to hand text to a recursive reader (a stored file, a request
 * body) and must not let a deeply nested one reach it.
 */
fun jsonNestingExceeds(text: String, limit: Int): Boolean {
    var depth = 0
    var i = 0

    while (i < text.length) {
        when (text[i]) {
            '"' -> i = stringEnd(text, i) ?: return false
            '{', '[' -> if (++depth > limit) return true
            '}', ']' -> if (depth > 0) depth--
        }

        i++
    }

    return false
}

/** One object or list that is open while [scanProblem] reads. */
private class Level(val isObject: Boolean) {
    val keys = HashSet<String>()
    var key: String? = null
    var index = 0
    var expectKey = isObject
}

/**
 * Reads [text] once from left to right with a list of the objects and lists that are open, and gives the sentence for
 * the first key given twice in one object or for nesting past [MAX_NESTING]. Text that is not JSON is not its business:
 * it stops reading it and leaves the refusal to the parser.
 */
internal fun scanProblem(text: String): String? {
    val levels = ArrayList<Level>()
    var i = 0

    while (i < text.length) {
        when (text[i]) {
            '"' -> {
                val end = stringEnd(text, i) ?: return null
                val top = levels.lastOrNull()

                if (top != null && top.isObject && top.expectKey) {
                    val key = unescaped(text, i + 1, end) ?: return null

                    if (!top.keys.add(key))
                        return notLayoutData("the key ${shown(key)} is given twice, at ${pathOf(levels, key)}")

                    top.key = key
                    top.expectKey = false
                }

                i = end
            }
            '{', '[' -> {
                levels += Level(text[i] == '{')

                if (levels.size > MAX_NESTING)
                    return notLayoutData("the text is nested more than $MAX_NESTING levels deep, at character $i")
            }
            '}', ']' -> if (levels.isEmpty()) return null else levels.removeAt(levels.lastIndex)
            ',' -> levels.lastOrNull()?.let { if (it.isObject) it.expectKey = true else it.index++ }
        }

        i++
    }

    return null
}

/** The index of the quote that closes the string opened at [open]; null when it does not close. */
private fun stringEnd(text: String, open: Int): Int? {
    var j = open + 1

    while (j < text.length) {
        when (text[j]) {
            '\\' -> j++
            '"' -> return j
        }

        j++
    }

    return null
}

/** The characters from [from] up to [to] with their escapes read; null when an escape is not one JSON has. */
private fun unescaped(text: String, from: Int, to: Int): String? {
    val out = StringBuilder()
    var j = from

    while (j < to) {
        val c = text[j]

        if (c != '\\') {
            out.append(c)
            j++
            continue
        }

        if (j + 1 >= to)
            return null

        when (val e = text[j + 1]) {
            '"', '\\', '/' -> out.append(e)
            'b' -> out.append('\b')
            'f' -> out.append('\u000C')
            'n' -> out.append('\n')
            'r' -> out.append('\r')
            't' -> out.append('\t')
            'u' -> {
                val code = if (j + 6 <= to) text.substring(j + 2, j + 6).toIntOrNull(16) else null

                if (code == null)
                    return null

                out.append(code.toChar())
                j += 4
            }
            else -> return null
        }

        j += 2
    }

    return out.toString()
}

/** The path of [key] in the innermost open object: the key or index of every level above it, then the key. */
private fun pathOf(levels: List<Level>, key: String): String = buildString {
    append('$')

    for (level in levels.dropLast(1))
        append(if (level.isObject) segment(level.key.orEmpty()) else "[${level.index}]")

    append(segment(key))
}

private fun segment(key: String): String = if (key.matches(plainKeyPattern)) ".$key" else "[${shown(key)}]"

/** A word or number of the answer as a sentence repeats it: in quotes, cut short, with no control characters. */
private fun shown(text: String): String {
    val plain = text.filterNot { it.isISOControl() }

    return "\"" + (if (plain.length > MAX_SHOWN) plain.take(MAX_SHOWN - 3) + "..." else plain) + "\""
}

private fun where(path: String): String = if (path == "$") "the top level" else path

private fun JsonElement.described(): String = when (this) {
    is JsonNull -> "null"
    is JsonObject -> "an object"
    is JsonArray -> "a list"
    is JsonPrimitive if isString -> "text"
    is JsonPrimitive if content in listOf("true", "false") -> "true or false"
    else -> "a number"
}

/** What a value of `descriptor` is called in a sentence. */
private fun SerialDescriptor.called(): String = when (kind) {
    StructureKind.CLASS -> "an object"
    StructureKind.LIST -> "a list"
    SerialKind.ENUM -> "one of the words " + words()
    PrimitiveKind.STRING -> "text"
    PrimitiveKind.INT -> "a whole number"
    PrimitiveKind.DOUBLE -> "a number"
    PrimitiveKind.BOOLEAN -> "true or false"
    else -> "a value of another kind"
}

private fun SerialDescriptor.words(): String = (0 until elementsCount).joinToString(", ") { getElementName(it) }

/** The keys of a class that [withheld] holds back from it, by the simple name of the class. */
private fun SerialDescriptor.withheldFrom(withheld: Map<String, Set<String>>): Set<String> =
    withheld[serialName.removeSuffix("?").substringAfterLast('.')].orEmpty()

/** The keys of a class as a sentence names them: its keys without those [withheld] from it. */
private fun SerialDescriptor.keyWords(withheld: Map<String, Set<String>>): String {
    val held = withheldFrom(withheld)

    return (0 until elementsCount).map { getElementName(it) }.filter { it !in held }.joinToString(", ")
}

/**
 * The first way [element] does not fit [descriptor], as a clause that names [path]; null when it fits. [withheld] names
 * the keys, by class, that are refused as unknown wherever an object of that class stands.
 */
private fun misfit(
    element: JsonElement,
    descriptor: SerialDescriptor,
    path: String,
    withheld: Map<String, Set<String>> = emptyMap()
): String? {
    val wrong = "${where(path)} must be ${descriptor.called()}, not ${element.described()}"

    if (element is JsonNull) return if (descriptor.isNullable) null else wrong

    return when (descriptor.kind) {
        StructureKind.CLASS -> if (element is JsonObject) objectMisfit(element, descriptor, path, withheld) else wrong
        StructureKind.LIST -> if (element is JsonArray) {
            element.indices.firstNotNullOfOrNull {
                misfit(element[it], descriptor.getElementDescriptor(0), "$path[$it]", withheld)
            }
        } else wrong
        SerialKind.ENUM -> when {
            element !is JsonPrimitive || !element.isString -> wrong
            (0 until descriptor.elementsCount).none { descriptor.getElementName(it) == element.content } ->
                "${where(path)} is ${shown(element.content)}, which is not one of: ${descriptor.words()}"
            else -> null
        }
        PrimitiveKind.STRING -> if (element is JsonPrimitive && element.isString) null else wrong
        PrimitiveKind.INT -> when {
            element !is JsonPrimitive || element.isString || element.content in listOf("true", "false") -> wrong
            !intText.matches(element.content) ->
                "${where(path)} is ${shown(element.content)}; write a whole number in digits only, with no fraction, exponent, plus sign or leading zero"
            element.content.toIntOrNull() == null -> "${where(path)} is outside the range of a whole number"
            else -> null
        }
        PrimitiveKind.DOUBLE -> when {
            element !is JsonPrimitive || element.isString || element.content in listOf("true", "false") -> wrong
            element.content.toDoubleOrNull()?.isFinite() != true -> "${where(path)} is ${shown(element.content)}; write a finite number"
            else -> null
        }
        PrimitiveKind.BOOLEAN -> {
            val isBoolean = element is JsonPrimitive && !element.isString && element.content in listOf("true", "false")

            if (isBoolean)
                null
            else
                wrong
        }
        else -> null
    }
}

private fun objectMisfit(
    element: JsonObject,
    descriptor: SerialDescriptor,
    path: String,
    withheld: Map<String, Set<String>>
): String? {
    val names = (0 until descriptor.elementsCount).map { descriptor.getElementName(it) }
    val held = descriptor.withheldFrom(withheld)
    val known = names.filter { it !in held }
    val unknown = element.keys.firstOrNull { it !in known }

    if (unknown != null)
        return "${where(path)} has the key ${shown(unknown)}, which is not one of: ${descriptor.keyWords(withheld)}"

    for (i in names.indices) {
        if (names[i] in element || descriptor.isElementOptional(i))
            continue

        val none = if (descriptor.getElementDescriptor(i).isNullable) "; write null when there is none" else ""
        return "${where(path)} is missing the key ${shown(names[i])}$none"
    }

    return names.indices.firstNotNullOfOrNull { i ->
        element[names[i]]?.let { misfit(it, descriptor.getElementDescriptor(i), path + segment(names[i]), withheld) }
    }
}
