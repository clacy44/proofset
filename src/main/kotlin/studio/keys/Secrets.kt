package io.github.clacy44.creative.studio.keys

/**
 * A known key prefix followed by anything up to white space or a quote, whatever its length: a provider that answers a
 * wrong key echoes it whole, shortened ("sk-ab"), or masked ("sk-proj-****abcd", "AIza...wxyz", "sk-xxxxxxxx1234"), and
 * the mask characters and the last four characters cannot be told from key characters.
 */
private val keyPrefixRun = Regex("(?<![0-9A-Za-z])(?:AIza|sk-)[^\\s\"'`]*")

private val prefixShapes = listOf(keyPrefixRun, Regex("(?i)bearer\\s+[0-9A-Za-z._~+/=-]{8,}"))

/**
 * The same shapes for a text that is refused outright, so that they must not refuse ordinary English ("a standard
 * bearer carrying the brand colors", "sk-etchy hand drawn lines"): what follows "sk-" and the token after "bearer"
 * must hold a digit. A key prefix "AIza" is as before.
 */
private val refusingShapes = listOf(
    Regex("(?<![0-9A-Za-z])AIza[^\\s\"'`]*"),
    Regex("(?<![0-9A-Za-z])sk-(?=[^\\s\"'`]*[0-9])[^\\s\"'`]*"),
    Regex("(?i)bearer\\s+(?=[0-9A-Za-z._~+/=-]*[0-9])[0-9A-Za-z._~+/=-]{8,}")
)

/**
 * Any run of 32 or more letters, digits, underscores and hyphens: what a key looks like when it has no prefix of a
 * provider's.
 */
private val longRun = Regex("[0-9A-Za-z_-]{32,}")

/** The shortest piece of a configured key that is removed from a message when it is found in it. */
private const val MIN_FRAGMENT = 8

/**
 * [text] with every one of [secrets] (the configured key values), anything shaped like a provider key (the whole token,
 * up to white space or a quote), and then every fragment of a secret of at least [MIN_FRAGMENT] characters, replaced by
 * "[key removed]". The fragments are found by comparing the text with the key in memory (a key cut in two by a space,
 * or shortened by the provider, leaves pieces of it); the key is never written anywhere to do it.
 */
fun redactSecrets(text: String, secrets: Collection<String>): String = redact(text, secrets, refusing = false)

/**
 * True when [text] holds a key: one of [secrets] or a piece of one of eight characters or more, "AIza" with what
 * follows it, "sk-" with what follows it when that has a digit, a bearer token that has a digit, or a run of 32 or more
 * letters, digits, underscores and hyphens that has both a letter and a digit in it. Without a digit (an ordinary
 * hyphenated phrase, a name of 32 characters, "sk-etchy", "a standard bearer carrying") a word is not taken for a key
 * here, though [redactSecrets] still removes it from what is shown: this is for a text that is refused outright and so
 * must not refuse what the rules allow.
 */
fun holdsKey(text: String, secrets: Collection<String>): Boolean =
    redact(text, secrets, refusing = true) != text ||
        longRun.findAll(text).any { run -> run.value.any(Char::isDigit) && run.value.any(Char::isLetter) }

/**
 * [text] with only the configured values removed: every one of [secrets] whole, and every piece of one of
 * [MIN_FRAGMENT] characters or more, replaced by "[key removed]". There is no rule about what a key looks like, so an
 * id or a digest in a text is never changed. It is for the places where everything that leaves the server passes (the
 * job's events and file, the error answers), which do not depend on each caller having cleaned its text.
 */
fun redactConfigured(text: String, secrets: Collection<String>): String {
    val keys = secrets.map { it.trim() }.filter { it.length >= 4 }
    return removeFragments(removeValues(text, keys), keys)
}

private fun redact(text: String, secrets: Collection<String>, refusing: Boolean): String {
    val keys = secrets.map { it.trim() }.filter { it.length >= 4 }
    var cleaned = removeValues(text, keys)

    // Shapes BEFORE fragments: a provider that shows the configured key masked ("AIzaSy...wxyz") leaves a prefix that
    // the shape rule removes together with the mask and the last four characters; a fragment pass that ran first would
    // take the prefix away and leave the rest.
    val shapes = if (refusing) refusingShapes else prefixShapes

    for (shape in shapes)
        cleaned = shape.replace(cleaned, "[key removed]")

    if (!refusing)
        cleaned = longRun.replace(cleaned, "[key removed]")

    return removeFragments(cleaned, keys)
}

/**
 * [text] with each of [keys], whole, replaced by "[key removed]"; the longest first, so that a key that holds another
 * is removed whole.
 */
private fun removeValues(text: String, keys: List<String>): String =
    keys.sortedByDescending { it.length }.fold(text) { cleaned, secret -> cleaned.replace(secret, "[key removed]") }

/** [text] with the pieces of [MIN_FRAGMENT] or more characters of each of [keys] removed. */
private fun removeFragments(text: String, keys: List<String>): String =
    keys.filter { it.length >= MIN_FRAGMENT }.fold(text) { cleaned, secret -> removeFragments(cleaned, secret) }

/**
 * [text] with each stretch of [MIN_FRAGMENT] or more characters that is also a piece of [secret] replaced by "[key
 * removed]".
 */
private fun removeFragments(text: String, secret: String): String {
    val removed = BooleanArray(text.length)
    var start = 0

    while (start + MIN_FRAGMENT <= text.length) {
        if (!secret.contains(text.substring(start, start + MIN_FRAGMENT))) {
            start++
            continue
        }

        var end = start + MIN_FRAGMENT

        while (end < text.length && secret.contains(text.substring(start, end + 1)))
            end++

        for (i in start until end)
            removed[i] = true

        start = end
    }

    if (removed.none { it })
        return text

    val out = StringBuilder()
    var i = 0

    while (i < text.length) {
        if (removed[i]) {
            while (i < text.length && removed[i])
                i++

            out.append("[key removed]")
        } else
            out.append(text[i++])
    }

    return out.toString()
}
