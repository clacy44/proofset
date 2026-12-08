package io.github.clacy44.creative.studio.run

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** F5: a provider that echoes the key masked, shortened or in pieces; every value here is made up. */
class RedactSecretsTest {
    private val geminiKey = "AIzaSyD4-madeupmadeup-0123456789abcdef"
    private val otherKey = "zz-made-up-key-4f8a91c2d7e6b035"

    private fun cleaned(message: String, vararg secrets: String) = redactSecrets(message, secrets.toList())

    @Test
    fun `a known prefix followed by mask characters and the last four is removed whole, whatever the mask is`() {
        for (message in listOf(
            "Incorrect API key provided: sk-proj-********************wxyz. You can find your key elsewhere.",
            "API key not valid: AIza••••••••••••••••••••••••Q1w2 (please pass a valid key)",
            "Invalid key AIza.......................Q1w2.",
            "Invalid key sk-xxxxxxxxxxxxxxxxxxxxxxxx9f3a, try again",
            "The key 'sk-****wxyz' is wrong"
        )) {
            val out = cleaned(message)
            assertFalse(
                Regex("wxyz|Q1w2|9f3a|\\*\\*|•|\\.\\.\\.|xxxx").containsMatchIn(out.replace("[key removed]", "")),
                "$message -> $out"
            )
            assertTrue(out.contains("[key removed]"), out)
        }
    }

    @Test
    fun `a prefix with fewer than ten characters after it is removed, however short`() {
        assertEquals("Invalid key [key removed] for this project", cleaned("Invalid key sk-ab12 for this project"))
        assertEquals("Invalid key [key removed] for this project", cleaned("Invalid key AIzaSy for this project"))
        assertEquals("The word risk-based stays", cleaned("The word risk-based stays"))
    }

    @Test
    fun `a piece of the configured key of eight characters or more is removed wherever it is found, as is the key cut in two`() {
        val split = cleaned("Key AIzaSyD4-madeu pmadeup-0123456789abcdef is invalid", geminiKey)
        assertEquals("Key [key removed] [key removed] is invalid", split)
        val noPrefix = cleaned("Rejected: made-up-key-4f8a and then 2d7e6b035 were not accepted", otherKey)
        assertFalse(noPrefix.contains("made-up-key"), noPrefix)
        assertFalse(noPrefix.contains("2d7e6b035"), noPrefix)
        assertTrue(noPrefix.startsWith("Rejected: [key removed]"), noPrefix)
        // Seven characters is not enough to be a piece, and an ordinary sentence is left as it is.
        assertEquals(
            "The model is busy, try again in a moment",
            cleaned("The model is busy, try again in a moment", geminiKey, otherKey)
        )
    }

    private val openAiKey = "sk-proj-madeUpMadeUp0123456789abcdefWXYZ7890"

    @Test
    fun `the configured key shown masked, dotted or shortened is removed whole, with its mask and its last four characters, for both providers' shapes`() {
        val cases = listOf(
            geminiKey to listOf(
                "API key not valid: AIzaSyD4-madeup********************cdef. Please pass a valid key",
                "Invalid key AIzaSyD4-madeup...cdef.",
                "Invalid key AIzaSyD4-madeup••••••••••••cdef (check it)",
                "Invalid key AIzaSyD4-madeupmade",
                "Invalid key 'AIzaSyD4-ma******cdef'"
            ),
            openAiKey to listOf(
                "Incorrect API key provided: sk-proj-madeUpMad********************7890. You can find your key elsewhere.",
                "Incorrect API key provided: sk-proj-madeUpMadeUp0123...7890",
                "Invalid key sk-proj-madeUpMadeUp0123456789abc••••7890 here",
                "Invalid key sk-proj-madeUpMadeUp"
            )
        )
        for ((key, messages) in cases) for (message in messages) {
            val out = cleaned(message, key)
            val rest = out.replace("[key removed]", "")
            assertFalse(
                Regex("cdef|7890|\\*|•|\\.\\.\\.|madeup|madeUp", RegexOption.IGNORE_CASE).containsMatchIn(rest),
                "$message -> $out"
            )
            assertTrue(out.contains("[key removed]"), out)
        }
    }

    @Test
    fun `the whole key, with and without a mask, is removed from a message that also carries ordinary words`() {
        val out = cleaned(
            "The server said: key AIzaSyD4-madeup***cdef was refused for model gemini-2.5-flash-image",
            geminiKey
        )
        assertEquals("The server said: key [key removed] was refused for model gemini-2.5-flash-image", out)
    }

    @Test
    fun `a run of letters and hyphens with no digit is not taken for a key to refuse, but is still removed from what is shown`() {
        val phrase = "Edge-to-edge-window-over-the-sun"
        assertEquals(32, phrase.length)
        assertFalse(holdsKey(phrase, listOf(geminiKey)))
        assertFalse(holdsKey("a picture-led-edge-to-edge-composition-with-a-calm-panel", emptyList()))
        assertEquals("[key removed]", cleaned(phrase))
    }

    @Test
    fun `only the configured values and their pieces of eight characters or more are removed by the redaction of the sinks, and no shape of a key is`() {
        val key = "ledger-Q7x9-notashape"
        fun sink(text: String) = redactConfigured(text, listOf(key))
        assertEquals("said [key removed] twice: [key removed]", sink("said $key twice: $key"))
        assertEquals("cut [key removed] [key removed]", sink("cut ledger-Q7x9 -notashape"))
        assertEquals(
            "seven ledger- is left",
            sink("seven ledger- is left"),
            "a piece of fewer than eight characters is not one"
        )
        // What the callers' own cleaning removes by its shape, the sink leaves alone: ids, digests and words of a
        // message are not changed.
        val digest = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        for (text in listOf("made-abcd1234", "job_abcdefghijkl")) assertEquals(text, sink(text))
        for (text in listOf(digest, "sk-ab12 AIzaSy Bearer abcdEFGH12345678", "Edge-to-edge-window-over-the-sun")) {
            assertEquals(text, sink(text))
            assertTrue(redactSecrets(text, listOf(key)) != text, "the control: the shape rules do change $text")
        }
        assertEquals(
            "nothing configured, nothing removed: $key",
            redactConfigured("nothing configured, nothing removed: $key", emptyList())
        )
        assertEquals("a blank is no key", redactConfigured("a blank is no key", listOf("  ", "")))
    }

    @Test
    fun `the word bearer before a long word, and a word that begins sk-, are not held as keys unless they hold a digit`() {
        assertFalse(holdsKey("a standard bearer carrying the brand colours", emptyList()))
        assertFalse(holdsKey("sk-etchy hand drawn lines", emptyList()))
        assertFalse(holdsKey("a bearer of good news", emptyList()))
        assertFalse(holdsKey("risk-based task-list desk-top", emptyList()))
        // A token with a digit is still one, and so is the configured key whatever its shape.
        assertTrue(holdsKey("Bearer abcdEFGH12345678", emptyList()))
        assertTrue(holdsKey("a standard bearer carrying2 the brand colours", emptyList()))
        assertTrue(holdsKey("sk-ab12", emptyList()))
        assertTrue(holdsKey("sk-proj-****wxyz9", emptyList()))
        assertTrue(holdsKey("the bearer carrying the ledger-Q7x9-notashape key", listOf("ledger-Q7x9-notashape")))
        assertTrue(
            holdsKey("sk-etchy and made-up-key-4f8a", listOf(otherKey)),
            "a piece of the configured key is held wherever the words around it are ordinary"
        )
    }

    @Test
    fun `what is shown has the same words removed as before, digit or none, and only what is refused outright is narrowed`() {
        assertEquals(
            "a standard [key removed] the brand colours",
            cleaned("a standard bearer carrying the brand colours")
        )
        assertEquals("[key removed] hand drawn lines", cleaned("sk-etchy hand drawn lines"))
    }

    @Test
    fun `a key is held by a configured value or a piece of it, a key prefix, a bearer token, or a long run with letters and digits`() {
        assertTrue(holdsKey("use $geminiKey here", listOf(geminiKey)))
        assertTrue(holdsKey("a piece made-up-key-4f8a of it", listOf(otherKey)))
        assertTrue(holdsKey("key AIzaSyD4 shortened", emptyList()))
        assertTrue(holdsKey("risk sk-ab12 here", emptyList()))
        assertTrue(holdsKey("Authorization: Bearer abcdEFGH12345678", emptyList()))
        assertTrue(holdsKey("token 0123456789abcdefghij0123456789abcdef", emptyList()))
        assertFalse(holdsKey("The word risk-based stays, and so do ordinary sentences.", listOf(geminiKey)))
        assertFalse(holdsKey("", listOf(geminiKey)))
    }
}
