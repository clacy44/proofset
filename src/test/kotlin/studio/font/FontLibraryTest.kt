package io.github.clacy44.creative.studio.font

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.check.of
import io.github.clacy44.creative.pipeline.check.review
import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.font.inspect.FontRefusal
import io.github.clacy44.creative.studio.font.inspect.parseFont
import io.github.clacy44.creative.studio.font.model.AddedFont
import io.github.clacy44.creative.studio.font.model.FontImpact
import io.github.clacy44.creative.studio.font.model.FontScope
import io.github.clacy44.creative.studio.font.model.FontState
import io.github.clacy44.creative.studio.font.store.FontStore
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.replaceFile
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

private const val UNREADABLE = "That font file could not be read; it may be damaged or incomplete."

private fun documentSetIn(font: FontRef) = CreativeDocument(
    artboard = Artboard(1080, 1080, null, Insets(64.8, 64.8, 64.8, 64.8)),
    layers = listOf(
        Layer.Text(
            id = "headline",
            name = "Headline",
            x = 100.0,
            y = 100.0,
            width = 800.0,
            height = 300.0,
            text = "Fresh and bold",
            font = font,
            fontSize = 96.0,
            color = "#000000"
        )
    )
)

class FontLibraryTest {
    @TempDir
    lateinit var dir: Path

    private fun sourcesOf(app: StudioApp, brandId: String?) = bundledFonts()
        .also { app.fontLibrary.registerInto(it, brandId) }
        .families()
        .associate { it.family to it.source }

    @Test
    fun `fonts come out as bundled, studio and kit, and a font of one kit reaches only that kit`() = runBlocking {
        val app = realApp(dir)
        app.fontLibrary.add(FontScope.Studio, marble())
        app.fontLibrary.add(FontScope.Kit("larkwell"), quartz())

        val larkwell = sourcesOf(app, "larkwell")
        assertEquals(listOf("bundled", "studio", "kit"), listOf(larkwell["Inter"], larkwell["Marble"], larkwell["Quartz"]))

        val migasol = sourcesOf(app, "migasol")
        assertEquals("studio", migasol["Marble"])
        assertFalse("Quartz" in migasol)

        val none = sourcesOf(app, null)
        assertEquals("studio", none["Marble"])
        assertFalse("Quartz" in none)

        assertEquals(listOf("Marble" to "studio", "Quartz" to "kit"), app.fontLibrary.families("larkwell").map { it.family to it.source })
        assertEquals(listOf("Marble"), app.fontLibrary.families("migasol").map { it.family })
        assertEquals(listOf(500), app.fontLibrary.families(null).single().weights)
    }

    @Test
    fun `the families a kit may name are the bundled ones but the script face, then the added ones`() = runBlocking {
        val app = realApp(dir)
        app.fontLibrary.add(FontScope.Kit("larkwell"), quartz())

        assertEquals(listOf("Inter", "Outfit", "Oswald", "Playfair Display"), app.fontLibrary.brandFamilies("migasol").map { it.family })
        assertEquals(
            listOf("Inter", "Outfit", "Oswald", "Playfair Display", "Quartz"),
            app.fontLibrary.brandFamilies("larkwell").map { it.family }
        )
    }

    @Test
    fun `the generation moves on a publish and not on a read`() = runBlocking {
        val app = realApp(dir)
        val library = app.fontLibrary
        val start = library.generation

        library.views(FontScope.Studio)
        library.families("larkwell")
        library.registerInto(bundledFonts(), "larkwell")
        assertEquals(start, library.generation)

        val added = library.add(FontScope.Studio, marble())
        assertEquals(start + 1, library.generation)

        library.remove(FontScope.Studio, added.id, { null })
        assertEquals(start + 2, library.generation)
    }

    @Test
    fun `a file is parsed once however many registries hold it`() = runBlocking {
        val app = realApp(dir)
        app.fontLibrary.add(FontScope.Studio, marble())
        val first = bundledFonts().also { app.fontLibrary.registerInto(it, "larkwell") }.resolveNamed("Marble", 500, false)
        val second = bundledFonts().also { app.fontLibrary.registerInto(it, "migasol") }.resolveNamed("Marble", 500, false)

        assertFalse(first.fallback)
        assertSame(first.font, second.font)
    }

    @Test
    fun `a file that is gone or has changed shows as missing, is not drawn, and is told once in the log`() = runBlocking {
        val app = realApp(dir)
        val gone = app.fontLibrary.add(FontScope.Studio, marble())
        val changed = app.fontLibrary.add(FontScope.Kit("larkwell"), quartz())
        val store = FontStore(app.workspace)
        Files.delete(store.fileOf(FontScope.Studio, gone.id))
        Files.write(store.fileOf(FontScope.Kit("larkwell"), changed.id), ByteArray(17))

        StudioLog().use { log ->
            assertEquals(FontState.MISSING, app.fontLibrary.views(FontScope.Studio).single().state)
            assertEquals(FontState.MISSING, app.fontLibrary.views(FontScope.Kit("larkwell")).single().state)
            assertEquals(emptyList(), app.fontLibrary.families("larkwell"))

            val registry = bundledFonts().also { app.fontLibrary.registerInto(it, "larkwell") }
            assertTrue(registry.resolveNamed("Marble", 500, false).fallback)
            assertTrue(registry.resolveNamed("Quartz", 500, false).fallback)
            assertEquals(
                listOf(
                    "WARN The added font Marble 500 (${gone.id}) is missing its file or its file has changed; it is not drawn.",
                    "WARN The added font Quartz 500 (${changed.id}) is missing its file or its file has changed; it is not drawn."
                ),
                log.messages.filter { it.startsWith("WARN") }
            )
        }
    }

    @Test
    fun `a creative that names a font whose file was lost is drawn in Inter and reviewed with font_fallback`() = runBlocking {
        val first = realApp(dir)
        val added = first.fontLibrary.add(FontScope.Studio, marble())
        val document = documentSetIn(FontRef("Marble", 500))
        val intact = first.renderContexts.forBrand("migasol")
        val kept = review(document, intact.context("en"), intact.kit).of("font_fallback").single()
        assertEquals(Status.PASS, kept.status)

        // The file goes while the studio is not running, and the studio starts again.
        Files.delete(FontStore(first.workspace).fileOf(FontScope.Studio, added.id))
        val second = StudioApp(StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder), emptyMap())
        val lost = second.renderContexts.forBrand("migasol")
        val outcome = review(document, lost.context("en"), lost.kit).of("font_fallback").single()

        assertEquals(Status.WARNING, outcome.status)
        assertEquals("headline", outcome.layerId)
        val sentence = " is not installed, so Inter was used instead: choose one of the brand's fonts."
        assertTrue(outcome.message.endsWith(sentence), outcome.message)
        assertTrue(lost.fonts.resolveNamed("Marble", 500, false).fallback)
    }

    @Test
    fun `a file is refused for what it says of itself before the JDK's font reader is given it, and nothing is stored`() = runBlocking {
        val app = realApp(dir)
        val parsed = mutableListOf<String>()
        val library = FontLibrary(FontStore(app.workspace), app.brands) { bytes, family ->
            parsed += family
            parseFont(bytes, family)
        }
        val inter = bundledBytes("Inter", 400)
        val italic = marble().let { it.withU16(it.tableOf("OS/2").offset + 62, 1) }
        val refused = listOf(
            ByteArray(0),
            inter.copyOf(inter.size / 2),
            italic,
            marble().withTag("post", "fvar"),
            bundledBytes("Outfit", 500).withWeight(1001)
        )

        for (bytes in refused)
            assertFailsWith<ApiException> { library.add(FontScope.Studio, bytes) }

        assertEquals(emptyList(), parsed)
        assertFalse(Files.exists(app.workspace.resolve("fonts")))
        assertEquals("Marble", library.add(FontScope.Studio, marble()).family)
        assertEquals(listOf("Marble"), parsed)
    }

    /** The copies the JDK's font reader left of [bytes] in the system's temporary folder, found by their size and their content. */
    private fun copiesOf(bytes: ByteArray): Long {
        val folder = Path.of(System.getProperty("java.io.tmpdir"))

        return Files.list(folder).use { names ->
            names
                .filter { Files.isRegularFile(it) && Files.size(it) == bytes.size.toLong() }
                .filter { runCatching { Files.readAllBytes(it).contentEquals(bytes) }.getOrDefault(false) }
                .count()
        }
    }

    @Test
    fun `a file with no usable glyph is refused before the font reader is given it, and leaves no copy in the temporary folder`() =
        runBlocking {
            val app = realApp(dir)
            var parsed = 0
            val library = FontLibrary(FontStore(app.workspace), app.brands) { bytes, family ->
                parsed++
                parseFont(bytes, family)
            }
            val empty = marble().let { it.withU16(it.tableOf("maxp").offset + 4, 1) }

            assertFailsWith<FontRefusal> { parseFont(empty, "Marble") }
            assertTrue(copiesOf(empty) >= 1, "control: the font reader does leave a copy of a file it takes")
            val before = copiesOf(empty)

            val error = assertFailsWith<ApiException> { library.add(FontScope.Studio, empty) }

            assertEquals(HttpStatusCode.UnprocessableEntity to UNREADABLE, error.status to error.message)
            assertEquals(0, parsed)
            assertEquals(before, copiesOf(empty))
            assertFalse(Files.exists(app.workspace.resolve("fonts")))
        }

    @Test
    fun `a file whose glyph count its loca table does not bear out is refused before the font reader is given it, and leaves no copy`() =
        runBlocking {
            val app = realApp(dir)
            var parsed = 0
            val library = FontLibrary(FontStore(app.workspace), app.brands) { bytes, family ->
                parsed++
                parseFont(bytes, family)
            }
            val lying = marble().let { it.withU16(it.tableOf("maxp").offset + 4, 65535) }

            assertEquals(65535, parseFont(lying, "Marble").numGlyphs)
            assertTrue(copiesOf(lying) >= 1, "control: the font reader takes the count of the maxp table at its word and leaves a copy")
            val before = copiesOf(lying)

            val error = assertFailsWith<ApiException> { library.add(FontScope.Studio, lying) }

            assertEquals(HttpStatusCode.UnprocessableEntity to UNREADABLE, error.status to error.message)
            assertEquals(0, parsed)
            assertEquals(before, copiesOf(lying))
            assertFalse(Files.exists(app.workspace.resolve("fonts")))
            assertEquals("Marble", library.add(FontScope.Studio, marble()).family)
            assertEquals(1, parsed)
        }

    @Test
    fun `an add cancelled as its work returns lets go of its font, and the next settling takes it up`() = runBlocking {
        val app = realApp(dir)
        val library = app.fontLibrary
        val store = FontStore(app.workspace)
        val settled = mutableListOf<Int>()
        val impact: suspend (FontChange) -> List<FontImpact> = { listOf(FontImpact("migasol", "MigaSol", 1)) }
        val settle: suspend (List<FontImpact>, Map<String, Long>) -> Unit = { impacts, _ -> settled += impacts.size }

        val cancelling: suspend (FontChange) -> List<FontImpact> = {
            currentCoroutineContext().job.cancel()
            emptyList()
        }
        val add = launch { library.add(FontScope.Studio, marble(), cancelling, settle) }
        add.join()

        assertTrue(add.isCancelled)
        assertEquals(listOf(true), store.index(FontScope.Studio).map { it.pending })

        library.settlePending(impact, settle)

        assertEquals(listOf(1), settled)
        assertEquals(listOf(false), store.index(FontScope.Studio).map { it.pending })
    }

    @Test
    fun `a font is claimed as settling before the index names it, so a settling that starts at that moment leaves it to the add`() =
        runBlocking {
            val app = realApp(dir)
            val settled = AtomicInteger()
            val impact: suspend (FontChange) -> List<FontImpact> = { listOf(FontImpact("migasol", "MigaSol", 1)) }
            val settle: suspend (List<FontImpact>, Map<String, Long>) -> Unit = { _, _ -> settled.incrementAndGet() }
            lateinit var library: FontLibrary
            val others = mutableListOf<Thread>()
            val workspace = Workspace(dir.resolve("fonts-only")) { from, to ->
                replaceFile(from, to)

                if (to.fileName.toString() == "fonts.json" && others.isEmpty()) {
                    val other = thread { runBlocking { library.settlePending(impact, settle) } }
                    others += other
                    val giveUp = System.nanoTime() + 10_000_000_000L

                    while (settled.get() == 0 && other.isAlive && System.nanoTime() < giveUp)
                        Thread.sleep(10)
                }
            }
            library = FontLibrary(FontStore(workspace), app.brands)

            library.add(FontScope.Studio, marble(), impact, settle)
            others.single().join(10_000)

            assertEquals(1, settled.get())
            assertEquals(listOf(false), FontStore(workspace).index(FontScope.Studio).map { it.pending })
        }

    @Test
    fun `the font reader gets the file on a thread of its own and not on the caller's`() = runBlocking {
        val app = realApp(dir)
        val readers = mutableListOf<Thread>()
        val library = FontLibrary(FontStore(app.workspace), app.brands) { bytes, family ->
            readers += Thread.currentThread()
            parseFont(bytes, family)
        }

        library.add(FontScope.Studio, marble())

        assertEquals(1, readers.size)
        assertNotSame(Thread.currentThread(), readers.single())
    }

    @Test
    fun `a file that passes the check and cannot be read by the font reader is refused as unreadable, and nothing is stored`() =
        runBlocking {
            val app = realApp(dir)
            val error = assertFailsWith<ApiException> { app.fontLibrary.add(FontScope.Studio, syntheticFont(windowsNames("Plain"))) }

            assertEquals(HttpStatusCode.UnprocessableEntity to UNREADABLE, error.status to error.message)
            assertFalse(Files.exists(app.workspace.resolve("fonts")))
        }

    private suspend fun refusedWith(app: StudioApp, scope: FontScope, bytes: ByteArray): String {
        val error = assertFailsWith<ApiException> { app.fontLibrary.add(scope, bytes) }
        assertEquals(HttpStatusCode.Conflict, error.status)
        assertEquals("conflict", error.code)

        return error.message.orEmpty()
    }

    @Test
    fun `the name of a bundled family and the name brand cannot be added`() = runBlocking {
        val app = realApp(dir)
        assertEquals(
            "Inter is one of the studio's own fonts, so a font with that name cannot be added.",
            refusedWith(app, FontScope.Studio, bundledBytes("Inter", 400))
        )
        assertEquals(
            "Kaushan Script is one of the studio's own fonts, so a font with that name cannot be added.",
            refusedWith(app, FontScope.Kit("larkwell"), bundledBytes("Kaushan Script", 400))
        )
        assertEquals(
            "Outfit is one of the studio's own fonts, so a font with that name cannot be added.",
            refusedWith(app, FontScope.Studio, bundledBytes("Outfit", 500).withWeight(300))
        )
        assertEquals(
            "\"brand\" is a name the studio keeps for a brand kit's own font file, so a font with that name cannot be added.",
            refusedWith(app, FontScope.Studio, bundledBytes("Inter", 400).renamed("brand"))
        )
    }

    @Test
    fun `a family lives in one scope only, and two kits may each have a family of the same name`() = runBlocking {
        val app = realApp(dir)
        val library = app.fontLibrary
        library.add(FontScope.Studio, marble())
        library.add(FontScope.Kit("larkwell"), quartz())

        assertEquals(
            "Marble is one of the studio's added fonts; every brand kit can use it already.",
            refusedWith(app, FontScope.Kit("migasol"), marble(700))
        )

        val name = app.brands.readMeta("larkwell")!!.name
        assertEquals(
            "$name has its own font named Quartz. Remove it there first, or add this font to a brand kit instead.",
            refusedWith(app, FontScope.Studio, quartz(700))
        )

        assertEquals("Quartz", library.add(FontScope.Kit("migasol"), quartz(700)).family)
        val both = listOf("larkwell", "migasol").map { app.brands.readMeta(it)!!.name }
        assertEquals(
            "${both[0]} and ${both[1]} have their own font named Quartz. Remove it there first, or add this font to a brand kit instead.",
            refusedWith(app, FontScope.Studio, quartz(300))
        )
    }

    @Test
    fun `the same file, or the same family in the same weight, is added once in a scope, and a family keeps its first spelling`() =
        runBlocking {
            val app = realApp(dir)
            val library = app.fontLibrary
            library.add(FontScope.Studio, marble())

            assertEquals("This file is already added, as Marble, weight 500.", refusedWith(app, FontScope.Studio, marble()))
            val other = marble().let { it.withU16(it.tableOf("head").offset + 20, 1) }
            assertEquals("Marble, weight 500, is already added. Remove it first to replace it.", refusedWith(app, FontScope.Studio, other))

            val shouting = bundledBytes("Outfit", 500).renamed("MARBLE").withWeight(700)
            assertEquals("Marble", library.add(FontScope.Studio, shouting).family)
            assertEquals(listOf(500, 700), library.families(null).single().weights)
        }

    @Test
    fun `a scope keeps at most 100 added fonts`() = runBlocking {
        val app = realApp(dir)
        val store = FontStore(app.workspace)
        val filler = AddedFont("font_aaaaaaaaaaaa", "Filler", 400, false, "f".repeat(64), 1, "2026-01-01T00:00:00Z", true)
        val full = (1..100).map {
            filler.copy(id = "font_${it.toString().padStart(12, '0')}", weight = it, sha256 = "%064d".format(it))
        }
        store.writeIndex(FontScope.Studio, full)

        assertEquals(
            "There are 100 added fonts here, the most the studio keeps. Remove one before adding another.",
            refusedWith(app, FontScope.Studio, marble())
        )
        assertEquals(100, store.index(FontScope.Studio).size)
        assertEquals("Marble", app.fontLibrary.add(FontScope.Kit("larkwell"), marble()).family)
    }

    @Test
    fun `two adds of one file at the same time store it once`() = runBlocking {
        val app = realApp(dir)
        val bytes = marble()
        val results = (1..2).map { async(Dispatchers.Default) { runCatching { app.fontLibrary.add(FontScope.Studio, bytes) } } }.awaitAll()

        assertEquals(1, results.count { it.isSuccess })
        val error = results.single { it.isFailure }.exceptionOrNull() as ApiException
        assertEquals("This file is already added, as Marble, weight 500.", error.message)
        assertEquals(1, FontStore(app.workspace).index(FontScope.Studio).size)
    }

    @Test
    fun `a removal looks, calls its checkpoint, changes, and looks again, and puts the font back when the second look refuses`() =
        runBlocking {
            val app = realApp(dir)
            val library = app.fontLibrary
            val added = library.add(FontScope.Studio, marble())
            val afterAdd = library.generation
            val steps = mutableListOf<String>()
            val seen = mutableListOf<Pair<Boolean, Boolean>>()

            val error = assertFailsWith<ApiException> {
                library.remove(
                    FontScope.Studio,
                    added.id,
                    refusal = { change ->
                        steps += "look"
                        val was = !change.before("larkwell").resolveNamed("Marble", 500, false).fallback
                        val now = !change.after("larkwell").resolveNamed("Marble", 500, false).fallback
                        seen += was to now

                        if (steps.count { it == "look" } == 2) conflict("font_in_use", "A creative now uses it.") else null
                    },
                    checked = { steps += "checkpoint" }
                )
            }

            assertEquals(listOf("look", "checkpoint", "look"), steps)
            assertEquals(listOf(true to false, true to false), seen)
            assertEquals("font_in_use", error.code)
            assertEquals(FontState.READY, library.views(FontScope.Studio).single().state)
            assertEquals(afterAdd + 2, library.generation)
            assertTrue(Files.isRegularFile(FontStore(app.workspace).fileOf(FontScope.Studio, added.id)))
            assertFalse(bundledFonts().also { library.registerInto(it, null) }.resolveNamed("Marble", 500, false).fallback)
        }

    @Test
    fun `a first look that refuses changes nothing, and a removal that is let through deletes the file`() = runBlocking {
        val app = realApp(dir)
        val library = app.fontLibrary
        val added = library.add(FontScope.Studio, marble())
        val generation = library.generation
        var checkpoints = 0

        assertFailsWith<ApiException> {
            library.remove(FontScope.Studio, added.id, { conflict("font_in_use", "In use.") }, { checkpoints++ })
        }
        assertEquals(0, checkpoints)
        assertEquals(generation, library.generation)
        assertEquals(1, library.views(FontScope.Studio).size)

        library.remove(FontScope.Studio, added.id, { null })
        assertEquals(emptyList(), library.views(FontScope.Studio))
        assertFalse(Files.exists(FontStore(app.workspace).fileOf(FontScope.Studio, added.id)))

        val missing = assertFailsWith<ApiException> { library.remove(FontScope.Studio, added.id, { null }) }
        assertEquals(HttpStatusCode.NotFound to "There is no added font ${added.id}.", missing.status to missing.message)
    }

    @Test
    fun `the added font is logged by family, weight, size and the start of its digest, never by the name it came with`() = runBlocking {
        val app = realApp(dir)

        StudioLog().use { log ->
            val added = app.fontLibrary.add(FontScope.Kit("larkwell"), marble())
            val logged = "INFO Added the font Marble 500 (${added.bytes} bytes, sha256 ${added.sha256.take(16)}) to brand kit larkwell."
            assertTrue(log.messages.contains(logged), log.messages.toString())

            assertFailsWith<ApiException> { app.fontLibrary.add(FontScope.Studio, bundledBytes("Inter", 400).copyOf(5000)) }
            assertTrue(log.messages.any { it.startsWith("INFO Refused a font file (5000 bytes): ") }, log.messages.toString())
        }
    }

    @Test
    fun `a failure of the second look puts the font back, publishes again, and is thrown as it is`() = runBlocking {
        val app = realApp(dir)
        val library = app.fontLibrary
        val added = library.add(FontScope.Studio, marble())
        val afterAdd = library.generation
        var looks = 0

        val failure = assertFailsWith<NoSuchFileException> {
            library.remove(
                FontScope.Studio,
                added.id,
                refusal = {
                    looks++

                    if (looks == 2)
                        throw NoSuchFileException("a creative was deleted")
                    else
                        null
                }
            )
        }

        assertEquals("a creative was deleted", failure.file)
        assertEquals(FontState.READY, library.views(FontScope.Studio).single().state)
        assertEquals(afterAdd + 2, library.generation)
        assertTrue(Files.isRegularFile(FontStore(app.workspace).fileOf(FontScope.Studio, added.id)))
        assertFalse(bundledFonts().also { library.registerInto(it, null) }.resolveNamed("Marble", 500, false).fallback)
    }

    @Test
    fun `a file refused for its name, its digest or its weight never reaches the font reader`() = runBlocking {
        val app = realApp(dir)
        var parsed = 0
        val library = FontLibrary(FontStore(app.workspace), app.brands) { bytes, family ->
            parsed++
            parseFont(bytes, family)
        }
        library.add(FontScope.Studio, marble())
        library.add(FontScope.Kit("larkwell"), quartz())
        val sameWeight = marble().let { it.withU16(it.tableOf("head").offset + 20, 1) }
        val refused = listOf(
            FontScope.Studio to marble(),
            FontScope.Studio to sameWeight,
            FontScope.Studio to bundledBytes("Inter", 400),
            FontScope.Studio to bundledBytes("Inter", 400).renamed("brand"),
            FontScope.Studio to quartz(700),
            FontScope.Kit("migasol") to marble(700)
        )

        for ((scope, bytes) in refused)
            assertFailsWith<ApiException> { library.add(scope, bytes) }

        assertEquals(2, parsed)
    }

    @Test
    fun `a kit deleted while its font is read is answered as a kit that is not there, and nothing is stored`() = runBlocking {
        val app = realApp(dir)
        val library = FontLibrary(FontStore(app.workspace), app.brands) { bytes, family ->
            app.brands.delete("migasol")
            parseFont(bytes, family)
        }

        val error = assertFailsWith<ApiException> { library.add(FontScope.Kit("migasol"), marble()) }

        assertEquals(HttpStatusCode.NotFound to "There is no brand kit migasol.", error.status to error.message)
        assertFalse(Files.exists(app.workspace.resolve("brands", "migasol")))
    }

    @Test
    fun `fonts left in the folder of a kit that is gone do not hold a family against the studio`() = runBlocking {
        val app = realApp(dir)
        val left = AddedFont("font_aaaaaaaaaaaa", "Marble", 500, false, "a".repeat(64), 1, "2026-01-01T00:00:00Z", true)
        FontStore(app.workspace).writeIndex(FontScope.Kit("ghost"), listOf(left))

        assertEquals("Marble", app.fontLibrary.add(FontScope.Studio, marble()).family)
    }

    @Test
    fun `a rewrite of the same size is found when the modification time moves and is not found when the file keeps its time`() =
        runBlocking {
            val app = realApp(dir)
            val added = app.fontLibrary.add(FontScope.Studio, marble())
            val file = FontStore(app.workspace).fileOf(FontScope.Studio, added.id)

            assertEquals(FontState.READY, app.fontLibrary.views(FontScope.Studio).single().state)

            val kept = Files.getLastModifiedTime(file)
            Files.write(file, ByteArray(added.bytes))
            Files.setLastModifiedTime(file, kept)
            val limit = "the limit of the check: size and time only"
            assertEquals(FontState.READY, app.fontLibrary.views(FontScope.Studio).single().state, limit)

            Files.setLastModifiedTime(file, FileTime.fromMillis(kept.toMillis() + 5_000))
            assertEquals(FontState.MISSING, app.fontLibrary.views(FontScope.Studio).single().state)
        }
}
