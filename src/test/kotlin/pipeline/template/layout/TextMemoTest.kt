package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentPlate
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontKey
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.BrokenLine
import io.github.clacy44.creative.pipeline.render.text.LaidOutText
import io.github.clacy44.creative.pipeline.render.text.LineBreaks
import io.github.clacy44.creative.pipeline.render.text.SCRIPT_FAMILY
import io.github.clacy44.creative.pipeline.render.text.TextExtent
import io.github.clacy44.creative.pipeline.render.text.TextLine
import io.github.clacy44.creative.pipeline.render.text.TextMemo
import io.github.clacy44.creative.pipeline.render.text.WordRun
import io.github.clacy44.creative.pipeline.render.text.fitText
import io.github.clacy44.creative.pipeline.render.text.layoutText
import io.github.clacy44.creative.pipeline.render.text.measureText
import io.github.clacy44.creative.pipeline.render.text.toBreaks
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fit.WordsCase
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import java.awt.Color
import java.awt.Font
import java.lang.reflect.GenericArrayType
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One case to build: the template as the plan compiles it, the brand's tokens and the words of every language with their limit copy. */
internal class Built(
    val name: String,
    val template: Template,
    val tokens: BrandTokens,
    val contents: List<CreativeContent>
)

internal fun flashBuilt(): Built {
    val case = WordsCase(referenceDirections.first { it.file == "ref-3-flash" }, exampleBrands.first(), cutout = true)
    val contents = case.copy.values.flatMap { listOf(it, limitCopy(it)) }

    return Built("ref-3-flash with the cut-out", case.given.template, case.brand.tokens, contents)
}

internal fun strideonBuilt(): Built {
    val stored = Files.readString(Path.of("src/test/resources/layout-live/live-strideon-diagonal-surge.json"))
    val live = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
    val brand = galleryBrands.first { it.id == "strideon" }
    val subject = strideon.first().facts.heroSubject()
    val contents = brand.locales
        .map { brand.content(brand.productIds.first(), it).copy(heroSubject = subject) }
        .flatMap { listOf(it, limitCopy(it)) }
    val template = assertIs<PlanResult.Ok<Template>>(compilePlan(live, "memo-strideon")).value

    return Built("the live Strideon plan", template, brand.tokens, contents)
}

private val formats = builtInFormats()

private fun documentsOf(built: Built, fonts: FontRegistry): List<BuildResult> =
    formats.flatMap { format -> built.contents.map { buildDocument(built.template, format, it, built.tokens, fonts) } }

/** Everything of a laid-out text that a caller reads as one string: the size, the flags, and each line's start, characters, width and layout answers. */
private fun describe(laid: LaidOutText?): String =
    laid?.let {
        "${it.size} ${it.wordTooWide} ${it.inset} " + it.lines.joinToString(";") { line ->
            "${line.start},${line.length},${line.width},${line.layout.characterCount},${line.layout.advance},${line.layout.bounds}"
        }
    } ?: "null"

/**
 * The memory of a job's text measurements ([TextMemo]): the documents of two designs at every size with the campaign's copy and the limit
 * copy are the same with a memo and without; every input of the measure changes the key; a font is compared by identity; the memo holds
 * numbers and strings and never a JDK text object; the bound stops the memo and not the answer; threads that share a memo give the same
 * documents.
 */
class TextMemoTest {
    @Test
    fun `the documents of both designs at every size, with the campaign's copy and the limit copy, are the same with a memo and without`() {
        for (built in listOf(flashBuilt(), strideonBuilt())) {
            val plain = documentsOf(built, exampleFonts)
            val memo = TextMemo()
            val remembered = exampleFonts.withTextMemo(memo)
            val first = documentsOf(built, remembered)
            val warm = documentsOf(built, remembered)

            assertEquals(formats.size * built.contents.size, plain.size)
            assertEquals(plain, first, built.name + ": a cold memo")
            assertEquals(plain, warm, built.name + ": a warm memo")
            assertTrue(plain.any { it is BuildResult.Built }, built.name + ": the documents are built")
            assertTrue(memo.extentHitCount > 0 && memo.breaksHitCount > 0, built.name + ": the memo was used")
            val extentStats = "extents ${memo.extentEntries} distinct, ${memo.extentHitCount} hits, ${memo.extentMissCount} misses"
            val breakStats = "breaks ${memo.breaksEntries} distinct, ${memo.breaksHitCount} hits, ${memo.breaksMissCount} misses"

            println("${built.name}: ${plain.size} documents equal; $extentStats; $breakStats")
        }
    }

    @Test
    fun `no memo handed down remembers nothing, and the registry that carries one shares the families of the one it came from`() {
        assertNull(exampleFonts.textMemo)

        val remembered = exampleFonts.withTextMemo(TextMemo())

        assertEquals(exampleFonts.families(), remembered.families())
        assertTrue(remembered.textMemo != null)
    }

    @Test
    fun `every input of the measure is in the key, and a grid of texts, sizes, columns, spacings, line limits, transforms, plates, accents, faces and locales gives the answers it gives without a memo`() {
        val tokens = exampleBrands.first().tokens
        val memo = TextMemo()
        val remembered = exampleFonts.withTextMemo(memo)
        val accents = listOf(
            null,
            TextAccent(AccentLine.LAST, "#FF0000"),
            TextAccent(AccentLine.FIRST, "#FF0000", AccentTarget.LINE, null, AccentPlate("#00FF00")),
            TextAccent(AccentLine.LAST, "#FF0000", AccentTarget.LINE, null, AccentPlate("#00FF00")),
            TextAccent(AccentLine.FIRST, "#FF0000", AccentTarget.FIRST_WORD, FontRef("brand:text", 400)),
            TextAccent(AccentLine.FIRST, "#0000FF", AccentTarget.FIRST_WORD, FontRef(SCRIPT_FAMILY, 400)),
            TextAccent(AccentLine.LAST, "#0000FF", AccentTarget.LAST_WORD, FontRef("brand:text", 400), AccentPlate("#00FF00"))
        )
        var compared = 0

        for (locale in listOf(Locale.ROOT, Locale.forLanguageTag("tr")))
            for (text in listOf("Good mornings start here", "Straße über alles, in Istanbul"))
                for (face in listOf(FontRef("brand:display", 700), FontRef("brand:text", 400)))
                    for (size in listOf(24.0, 31.5))
                        for (width in listOf(180.0, 420.0))
                            for (lineHeight in listOf(1.0, 1.2))
                                for (spacing in listOf(0.0, 0.05))
                                    for (limit in listOf(null, 2))
                                        for (transform in TextTransform.entries)
                                            for (accent in accents) {
                                                val plain = RenderContext(tokens, exampleFonts, { null }, locale)
                                                val kept = RenderContext(tokens, remembered, { null }, locale)
                                                val measured = { context: RenderContext ->
                                                    measureText(text, face, size, width, context, lineHeight, spacing, limit, transform, accent)
                                                }
                                                val expected = measured(plain)
                                                val cold = measured(kept)
                                                val warm = measured(kept)

                                                assertEquals(expected, cold, "cold: $text $face $size $width $lineHeight $spacing $limit $transform $accent $locale")
                                                assertEquals(expected, warm, "warm")
                                                compared++
                                            }

        assertTrue(compared > 2000, "positive control: $compared combinations")
        assertTrue(memo.extentHitCount >= compared, "every warm answer is a hit")
    }

    @Test
    fun `layoutText and fitText with a memo give the lines they give without one, for every run, color, scale, plate pad and accent line`() {
        val tokens = exampleBrands.first().tokens
        val memo = TextMemo()
        val plainFonts = exampleFonts
        val faces = listOf(FontRef("brand:display", 700), FontRef("brand:text", 400)).map { plainFonts.resolve(it, tokens).font }
        val runs = listOf(
            null,
            WordRun(0, 4, faces[1], null, 1.0),
            WordRun(0, 4, null, Color.RED, 1.0),
            WordRun(0, 4, null, Color.BLUE, 1.0),
            WordRun(5, 14, faces[1], Color.BLUE, 1.3),
            WordRun(5, 14, faces[1], Color.BLUE, 0.8)
        )
        var compared = 0

        for (font in faces)
            for (text in listOf("Good mornings start here", "Good\nmornings\n\nstart here"))
                for (size in listOf(24.0, 31.5))
                    for (width in listOf(160.0, 420.0))
                        for (spacing in listOf(0.0, 0.05))
                            for (limit in listOf(null, 2))
                                for (run in runs)
                                    for (inset in listOf(0.0, 0.3))
                                        for (line in listOf(null, AccentLine.FIRST, AccentLine.LAST)) {
                                            val laid = { memo: TextMemo? ->
                                                describe(layoutText(text, font, size, width, spacing, limit, Locale.ROOT, run, inset, line, memo))
                                            }
                                            val expected = laid(null)
                                            val cold = laid(memo)
                                            val warm = laid(memo)

                                            assertEquals(expected, cold, "cold $text $size $width $spacing $limit $inset $line")
                                            assertEquals(expected, warm, "warm $text $size $width $spacing $limit $inset $line")
                                            compared++
                                        }

        for (font in faces)
            for (run in runs)
                for (inset in listOf(0.0, 0.3))
                    for (line in listOf(null, AccentLine.LAST)) {
                        val text = "Good mornings start here"
                        val fitted = { memo: TextMemo? ->
                            describe(fitText(text, font, 60.0, 14.0, 300.0, 3, 160.0, 1.15, 0.0, Locale.ROOT, run, inset, line, memo))
                        }
                        val expected = fitted(null)
                        val cold = fitted(memo)
                        val warm = fitted(memo)

                        assertEquals(expected, cold, "fit cold $run $inset $line")
                        assertEquals(expected, warm, "fit warm")
                        compared++
                    }

        assertTrue(compared > 1500, "positive control: $compared combinations")
        assertTrue(memo.breaksHitCount >= compared, "every warm answer is a hit: ${memo.breaksHitCount} for $compared")
    }

    @Test
    fun `a hit makes a new laid-out text whose layouts are its own, and the break records are plain numbers`() {
        val tokens = exampleBrands.first().tokens
        val memo = TextMemo()
        val font = exampleFonts.resolve(FontRef("brand:display", 700), tokens).font
        val first = checkNotNull(layoutText("Good mornings start here", font, 40.0, 300.0, memo = memo))
        val second = checkNotNull(layoutText("Good mornings start here", font, 40.0, 300.0, memo = memo))
        val third = checkNotNull(layoutText("Good mornings start here", font, 40.0, 300.0, memo = memo))

        assertEquals(2, memo.breaksHitCount, "the second and third are hits")
        assertNotSame(second, third)
        assertNotSame(second.lines.first(), third.lines.first())
        assertNotSame(second.lines.first().layout, third.lines.first().layout)
        assertNotSame(first.lines.first().layout, second.lines.first().layout)

        val breaks = first.toBreaks()

        val rebuiltLines = breaks.lines.map { BrokenLine(it.start, it.length, it.width) }
        val rebuilt = LineBreaks(breaks.size, breaks.wordTooWide, breaks.inset, rebuiltLines)

        assertEquals(breaks, rebuilt, "the breaks equal a copy rebuilt from their primitives")
        assertEquals(breaks, second.toBreaks())
    }

    @Test
    fun `nothing the maps store can reach a JDK text object, a font is held only by the font key, and the walk would see a laid-out text`() {
        val stored = reached(TextMemo::class.java.declaredFields.flatMap { namedBy(it.genericType) })
        val names = stored.keys.map { it.simpleName }
        val expectedNames = listOf("Kept", "ExtentKey", "LayoutKey", "RunKey", "FontKey", "LineBreaks", "BrokenLine", "TextExtent")

        assertTrue(names.containsAll(expectedNames), "positive control: $names")

        for ((type, named) in stored) {
            val held = named.filter { it.name.startsWith("java.awt.font") || it == TextLine::class.java || it == LaidOutText::class.java }

            assertTrue(held.isEmpty(), "${type.simpleName} reaches $held")
        }

        val holdingFonts = stored.filter { (_, named) -> Font::class.java in named }.keys.map { it.simpleName }

        assertEquals(listOf("FontKey"), holdingFonts, "the font is held only by the font key")

        // The control of the walk: it finds what a stored laid-out text would hold.
        val ofLaidOutText = reached(listOf(LaidOutText::class.java)).values.flatten()

        assertTrue(TextLine::class.java in ofLaidOutText, "negative control: $ofLaidOutText")
        assertTrue(ofLaidOutText.any { it.name == "java.awt.font.TextLayout" }, "negative control: $ofLaidOutText")
    }

    @Test
    fun `the last-resort face is one object for a registry and for the ones handed down from it, and a text set in it is remembered`() {
        val tokens = exampleBrands.first().tokens
        val memo = TextMemo()
        val empty = FontRegistry()
        val handedDown = empty.withTextMemo(memo)
        val missing = FontRef("a family nobody registered", 400)
        val first = handedDown.resolve(missing, tokens)
        val other = handedDown.resolve(FontRef("another family nobody registered", 700, italic = true), tokens)

        assertTrue(first.fallback)
        assertSame(first.font, other.font)
        assertSame(first.font, empty.resolve(missing, tokens).font)
        assertNotSame(first.font, FontRegistry().resolve(missing, tokens).font, "another registry has its own face, not a global")

        val context = RenderContext(tokens, handedDown, { null }, Locale.ROOT)
        val one = measureText("Good mornings start here", missing, 40.0, 300.0, context)
        val again = measureText("Good mornings start here", missing, 40.0, 300.0, context)

        assertEquals(one, again)
        assertTrue(one != null, "positive control: the text is measured")
        assertEquals(1, memo.extentMissCount)
        assertEquals(1, memo.extentHitCount)
        assertEquals(1, memo.extentEntries, "one entry, not a dead one for each call")
    }

    @Test
    fun `a font in a key is compared by identity, so two fonts that are equal to Font equals do not share a key, and each gets its own entry and the same answer`() {
        val tokens = exampleBrands.first().tokens
        val one = exampleFonts.resolve(FontRef("brand:display", 700), tokens).font
        val another = one.deriveFont(one.size2D)

        assertEquals(one, another, "Font equals cannot tell them apart")
        assertNotEquals(FontKey(one), FontKey(another))
        assertEquals(FontKey(one), FontKey(one))
        assertEquals(FontKey(one).hashCode(), FontKey(one).hashCode())
        assertTrue(one !== another)

        val memo = TextMemo()
        val first = describe(layoutText("Good mornings start here", one, 40.0, 300.0, memo = memo))
        val second = describe(layoutText("Good mornings start here", another, 40.0, 300.0, memo = memo))

        assertEquals(2, memo.breaksEntries, "two keys")
        assertEquals(first, second)

        // The registry hands out one object for a face for as long as the job runs, so a key made of it hits.
        val registry = exampleFonts.withTextMemo(TextMemo())
        val again = registry.resolve(FontRef("brand:display", 700), tokens).font

        assertTrue(again === one, "the same object every time")
        assertFalse(FontKey(one) == FontKey(Font(Font.SANS_SERIF, Font.PLAIN, 1)))
    }

    @Test
    fun `a memo that holds its limit stops adding and still answers as without it, and the two maps count their skipped answers apart`() {
        val built = flashBuilt()
        val plain = documentsOf(built, exampleFonts)
        val memo = TextMemo(extentLimit = 5, breaksLimit = 2)

        assertEquals(plain, documentsOf(built, exampleFonts.withTextMemo(memo)))
        assertTrue(memo.extentEntries <= 5 && memo.breaksEntries <= 2, "the limits hold: ${memo.extentEntries} and ${memo.breaksEntries}")
        val skipped = "${memo.extentSkippedCount} and ${memo.breaksSkippedCount}"

        assertTrue(memo.extentSkippedCount > 0 && memo.breaksSkippedCount > 0, "positive control: answers were not stored: $skipped")
    }

    @Test
    fun `threads that share one memo build the documents they build alone`() {
        val built = strideonBuilt()
        val plain = documentsOf(built, exampleFonts)
        val remembered = exampleFonts.withTextMemo(TextMemo())
        val pool = Executors.newFixedThreadPool(4)

        try {
            val answers = (1..4).map { pool.submit(Callable { documentsOf(built, remembered) }) }.map { it.get() }

            for (answer in answers)
                assertEquals(plain, answer)
        } finally {
            pool.shutdown()
        }
    }
}

private const val OWN_PACKAGE = "io.github.clacy44.creative"

/** The classes [type] names, through type arguments, bounds and arrays. */
private fun namedBy(type: Type): List<Class<*>> = when (type) {
    is Class<*> -> if (type.isArray) namedBy(type.componentType) else listOf(type)
    is ParameterizedType -> namedBy(type.rawType) + type.actualTypeArguments.flatMap { namedBy(it) }
    is WildcardType -> (type.upperBounds + type.lowerBounds).flatMap { namedBy(it) }
    is GenericArrayType -> namedBy(type.genericComponentType)
    else -> emptyList()
}

/** The classes of this project reachable from [roots] through the fields of their values, each with every class its fields name. */
private fun reached(roots: List<Class<*>>): Map<Class<*>, List<Class<*>>> {
    val found = LinkedHashMap<Class<*>, List<Class<*>>>()
    val todo = ArrayDeque(roots)

    while (todo.isNotEmpty()) {
        val type = todo.removeFirst()

        if (type in found || !type.name.startsWith(OWN_PACKAGE))
            continue

        val named = type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }.flatMap { namedBy(it.genericType) }
        found[type] = named
        todo.addAll(named)
    }

    return found
}
