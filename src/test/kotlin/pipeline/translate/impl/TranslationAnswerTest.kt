package io.github.clacy44.creative.pipeline.translate.impl

import io.github.clacy44.creative.pipeline.translate.CopyField
import io.github.clacy44.creative.pipeline.translate.FieldFailed
import io.github.clacy44.creative.pipeline.translate.FieldWritten
import io.github.clacy44.creative.pipeline.translate.TranslationRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The strict reading of a model's answer, field by field: no network is touched. */
class TranslationAnswerTest {
    private fun request(
        vararg source: Pair<CopyField, List<String>>,
        names: List<String> = listOf("MigaSol"),
        avoid: List<String> = emptyList()
    ) = TranslationRequest(
        source = linkedMapOf(*source),
        sourceLocale = "en",
        targetLocale = "es-MX",
        region = "Mexico",
        audience = "Adults",
        tone = "",
        namesToKeep = names,
        wordsToAvoid = avoid
    )

    private val standard = request(
        CopyField.HEADLINE to listOf("Make mornings golden"),
        CopyField.CTA to listOf("Find a store"),
        CopyField.BADGE to listOf("New", "In stores now")
    )

    private fun fields(text: String, request: TranslationRequest = standard) =
        assertIs<AnswerReading.Fields>(readTranslation(text, request), text).fields

    private fun unusable(text: String, request: TranslationRequest = standard) = assertIs<AnswerReading.Unusable>(
        readTranslation(text, request),
        text
    ).sentence

    @Test
    fun `an answer in shape gives each asked field its lines, in the order of the fields`() {
        val read = fields("""{"badge": ["Nuevo", "Ya en tiendas"], "cta": "Busca tu tienda", "headline": "Dale un toque dorado a tus mañanas"}""")
        assertEquals(listOf(CopyField.HEADLINE, CopyField.CTA, CopyField.BADGE), read.keys.toList())
        assertEquals(FieldWritten(listOf("Dale un toque dorado a tus mañanas")), read.getValue(CopyField.HEADLINE))
        assertEquals(FieldWritten(listOf("Busca tu tienda")), read.getValue(CopyField.CTA))
        assertEquals(FieldWritten(listOf("Nuevo", "Ya en tiendas")), read.getValue(CopyField.BADGE))
    }

    @Test
    fun `a refusal is read as the model's own sentence`() {
        val read = readTranslation("""{"refusal": "The legal line makes a medical claim."}""", standard)
        assertEquals(AnswerReading.Refused("The legal line makes a medical claim."), read)
    }

    @Test
    fun `a refusal beside words, or one that is not a sentence, is not the shape that was asked for`() {
        assertEquals("The answer refused and also held words.", unusable("""{"refusal": "No", "headline": "Hola"}"""))
        assertEquals("The refusal was not a sentence.", unusable("""{"refusal": 3}"""))
        assertEquals("The refusal was not a sentence.", unusable("""{"refusal": ["No"]}"""))
    }

    @Test
    fun `an answer that is empty, not JSON, not an object, too long, too deep or with a key twice is unusable`() {
        assertEquals("The answer was empty.", unusable("  "))
        assertEquals("The answer was not JSON.", unusable("Aquí está: hola"))
        assertEquals("The answer was not one JSON object.", unusable("""["Hola"]"""))
        assertEquals("The answer was not one JSON object.", unusable(""""Hola""""))
        assertEquals(NOT_EXPECTED, unusable("""{"headline": "Hola", "headline": "Adios"}"""))
        assertEquals(NOT_EXPECTED, unusable("{\"headline\": \"" + "x".repeat(5000) + "\"}"))
        assertEquals(
            NOT_EXPECTED,
            unusable("""{"headline": {"a": {"b": {"c": {"d": {"e": {"f": {"g": {"h": 1}}}}}}}}}""")
        )
    }

    @Test
    fun `a key that names no field is an unusable answer, and a field that was not asked for is ignored`() {
        assertEquals(
            "The answer had a field that was not asked for.",
            unusable("""{"headline": "Hola", "slogan": "Más"}""")
        )
        val read = fields("""{"headline": "Hola", "cta": "Ir", "badge": ["Uno"], "eyebrow": "Nuevo"}""")
        assertEquals(listOf(CopyField.HEADLINE, CopyField.CTA, CopyField.BADGE), read.keys.toList())
    }

    @Test
    fun `a field the answer leaves out fails alone and the others are kept`() {
        val read = fields("""{"headline": "Hola", "badge": ["Nuevo"]}""")
        assertEquals(FieldWritten(listOf("Hola")), read.getValue(CopyField.HEADLINE))
        assertEquals(FieldFailed("The answer had nothing for this field."), read.getValue(CopyField.CTA))
        assertEquals(FieldWritten(listOf("Nuevo")), read.getValue(CopyField.BADGE))
    }

    @Test
    fun `a value that is not text, or a badge that is not a list of text, fails its field`() {
        val read = fields("""{"headline": 7, "cta": ["Ir"], "badge": "Nuevo"}""")
        assertEquals(FieldFailed("It was not text."), read.getValue(CopyField.HEADLINE))
        assertEquals(FieldFailed("It was not text."), read.getValue(CopyField.CTA))
        assertEquals(FieldFailed("It was not a list of lines."), read.getValue(CopyField.BADGE))
        assertEquals(
            FieldFailed("It was not a list of lines."),
            fields("""{"headline": "Hola", "cta": "Ir", "badge": ["Uno", 2]}""").getValue(CopyField.BADGE)
        )
        assertEquals(
            FieldFailed("It was not text."),
            fields("""{"headline": null, "cta": "Ir", "badge": ["Uno"]}""").getValue(CopyField.HEADLINE)
        )
    }

    @Test
    fun `an empty field fails, and blank lines of a badge are left out`() {
        val read = fields("""{"headline": "   ", "cta": "Ir", "badge": ["", "  Nuevo  ", " "]}""")
        assertEquals(FieldFailed("It was empty."), read.getValue(CopyField.HEADLINE))
        assertEquals(FieldWritten(listOf("Nuevo")), read.getValue(CopyField.BADGE))
        assertEquals(
            FieldFailed("It was empty."),
            fields("""{"headline": "Hola", "cta": "Ir", "badge": []}""").getValue(CopyField.BADGE)
        )
    }

    @Test
    fun `a line over its limit fails with its length and the limit, at the limit it passes`() {
        val atLimit = "a".repeat(CopyField.HEADLINE.limit)
        assertEquals(
            FieldWritten(listOf(atLimit)),
            fields("""{"headline": "${atLimit}", "cta": "Ir", "badge": ["Uno"]}""").getValue(CopyField.HEADLINE)
        )
        val over = "a".repeat(CopyField.HEADLINE.limit + 1)
        assertEquals(FieldFailed("It had 41 characters, and the limit is 40."), fields("""{"headline": "${over}", "cta": "Ir", "badge": ["Uno"]}""").getValue(CopyField.HEADLINE))
        val cta = fields("""{"headline": "Hola", "cta": "Encuentra tu tienda más cercana", "badge": ["Uno"]}""").getValue(CopyField.CTA)
        assertEquals(FieldFailed("It had 31 characters, and the limit is 18."), cta)
    }

    @Test
    fun `a badge has at most three lines, each within its limit`() {
        val four = fields("""{"headline": "Hola", "cta": "Ir", "badge": ["a", "b", "c", "d"]}""").getValue(
            CopyField.BADGE
        )
        assertEquals(FieldFailed("It had 4 lines, and at most 3 fit."), four)
        val long = fields("""{"headline": "Hola", "cta": "Ir", "badge": ["Nuevo", "${"x".repeat(25)}"]}""").getValue(
            CopyField.BADGE
        )
        assertEquals(FieldFailed("It had 25 characters, and the limit is 24."), long)
    }

    @Test
    fun `a line break or a control character inside a line fails its field`() {
        val read = fields("{\"headline\": \"Hola\\nmundo\", \"cta\": \"Ir\\u0007\", \"badge\": [\"Uno\"]}")
        assertEquals(FieldFailed("It ran over more than one line."), read.getValue(CopyField.HEADLINE))
        assertEquals(FieldFailed("It held a control character."), read.getValue(CopyField.CTA))
    }

    @Test
    fun `a name that the source holds must stay as written, whatever its letter case, and a name the source lacks is not asked for`() {
        val named = request(
            CopyField.HEADLINE to listOf("MigaSol makes mornings golden"),
            CopyField.CTA to listOf("Find a store")
        )
        assertEquals(
            FieldWritten(listOf("MigaSol dora tus mañanas")),
            fields("""{"headline": "MigaSol dora tus mañanas", "cta": "Ir"}""", named).getValue(CopyField.HEADLINE)
        )
        assertEquals(
            FieldWritten(listOf("migasol dora tus mañanas")),
            fields("""{"headline": "migasol dora tus mañanas", "cta": "Ir"}""", named).getValue(CopyField.HEADLINE)
        )
        val changed = fields("""{"headline": "Miga Sol dora tus mañanas", "cta": "Ir"}""", named)
        assertEquals(
            FieldFailed("It changed the name \"MigaSol\", which has to stay as it is."),
            changed.getValue(CopyField.HEADLINE)
        )
        assertTrue(changed.getValue(CopyField.CTA) is FieldWritten, "the call to action never held the name")
    }

    @Test
    fun `a word to avoid fails its field, whatever its letter case, and a longer word that holds it does not`() {
        val avoiding = request(
            CopyField.HEADLINE to listOf("Make mornings golden"),
            CopyField.CTA to listOf("Find a store"),
            avoid = listOf("ofertón", "best deal")
        )
        val read = fields("""{"headline": "Un OFERTÓN de mañana", "cta": "Ir a ofertónica"}""", avoiding)
        assertEquals(
            FieldFailed("It used \"ofertón\", which the brand kit asks to avoid."),
            read.getValue(CopyField.HEADLINE)
        )
        assertEquals(FieldWritten(listOf("Ir a ofertónica")), read.getValue(CopyField.CTA))
        assertEquals(
            FieldWritten(listOf("The best dealer")),
            fields("""{"headline": "The best dealer", "cta": "Ir"}""", avoiding).getValue(CopyField.HEADLINE)
        )
        assertEquals(
            FieldFailed("It used \"best deal\", which the brand kit asks to avoid."),
            fields("""{"headline": "Our best deal, now", "cta": "Ir"}""", avoiding).getValue(CopyField.HEADLINE)
        )
    }
}

private const val NOT_EXPECTED = "The answer was not the expected form."
