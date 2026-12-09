package io.github.clacy44.creative.studio.render

import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.realApp
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

class StudioRenderContextTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `a brand draws with its own logo asset, the bundled fonts and its own font as family brand`() = runBlocking {
        val app = realApp(dir)
        val brand = app.renderContexts.forBrand("migasol")
        val logoAsset = app.brands.readMeta("migasol")!!.logoAssets.getValue(LogoVariant.PRIMARY)
        assertEquals(
            logoAsset,
            brand.tokens.logos.getValue(LogoVariant.PRIMARY),
            "the tokens name the logo by its asset id"
        )
        assertNotNull(brand.images.image(logoAsset))
        assertSame(
            brand.images.image(logoAsset),
            brand.images.image("logo/primary"),
            "the pipeline's default logo reference reaches the same picture"
        )
        assertNull(brand.images.image("ast_000000000000"))
        assertNull(brand.images.image("not even an id"))
        val families = brand.fonts.families().associateBy { it.family }
        assertEquals("brand", families.getValue("brand").source)
        assertTrue(families.keys.containsAll(listOf("Inter", "Outfit", "Oswald", "Playfair Display")))
        assertEquals("en", brand.context("en").locale.language)
        assertEquals("MX", brand.context("es-MX").locale.country)
    }

    @Test
    fun `a brand's context is kept until its kit changes revision`() = runBlocking {
        val app = realApp(dir)
        val first = app.renderContexts.forBrand("larkwell")
        assertSame(first, app.renderContexts.forBrand("larkwell"))
        val meta = app.brands.readMeta("larkwell")!!
        app.brands.write(
            "larkwell",
            app.brands.readBrand("larkwell")!!,
            meta.copy(revision = meta.revision + 1, sealRevision = meta.seal + 1)
        )
        val second = app.renderContexts.forBrand("larkwell")
        assertNotSame(first, second)
        assertEquals(meta.revision + 1, second.revision)
        assertEquals(meta.revision + 1, second.tokens.revision)
        app.renderContexts.invalidate("larkwell")
        assertNotSame(second, app.renderContexts.forBrand("larkwell"))
    }

    @Test
    fun `a save that changes only what nothing draws gives a new context with an equal stamp, and a drawn change gives a new stamp`() = runBlocking {
        val app = realApp(dir)
        val first = app.renderContexts.forBrand("larkwell")
        val meta = app.brands.readMeta("larkwell")!!
        // Meta only: the revision moves, the seal does not, and the kit text of the new object is the one saved.
        app.brands.write(
            "larkwell",
            app.brands.readBrand("larkwell")!!.copy(imageStyle = "moody evening light"),
            meta.copy(revision = meta.revision + 1)
        )
        val second = app.renderContexts.forBrand("larkwell")
        assertNotSame(first, second, "the saved kit text changed, so the cached context is replaced")
        assertEquals(first.stamp, second.stamp)
        assertEquals("moody evening light", second.kit.brand.imageStyle)
        assertEquals(meta.revision + 1, second.revision)
        assertEquals(meta.seal, second.seal)
        assertEquals(meta.seal, second.tokens.revision)
        // A drawn change: the seal moves with the revision, and the stamp is another.
        app.brands.write(
            "larkwell",
            app.brands.readBrand("larkwell")!!.copy(accentColor = "#00AA55"),
            meta.copy(revision = meta.revision + 2, sealRevision = meta.seal + 1)
        )
        val third = app.renderContexts.forBrand("larkwell")
        assertNotEquals(third.stamp, second.stamp)
        assertEquals(meta.seal + 1, third.tokens.revision)
    }

    @Test
    fun `a brand kit that is gone is 409 brand_kit_missing and a kit that does not load is 422 with the pipeline's problems`() = runBlocking {
        val app = realApp(dir)
        val gone = assertFailsWith<ApiException> { app.renderContexts.forBrand("nobody") }
        assertEquals(HttpStatusCode.Conflict to "brand_kit_missing", gone.status to gone.code)
        withContext(Dispatchers.IO) { Files.delete(app.brands.fontFile("larkwell")) }
        val error = assertFailsWith<ApiException> { app.renderContexts.forBrand("larkwell") }
        assertEquals(HttpStatusCode.UnprocessableEntity, error.status)
        assertTrue(error.details.toString().contains("font"), error.details.toString())
    }
}
