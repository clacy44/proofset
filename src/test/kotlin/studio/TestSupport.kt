package io.github.clacy44.creative.studio

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.parseHexColor
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontFamilyInfo
import io.github.clacy44.creative.studio.api.STUDIO_REQUEST_HEADER
import io.github.clacy44.creative.studio.catalog.model.TemplateInfo
import io.github.clacy44.creative.studio.catalog.routes.CatalogSources
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.review.brandStampOf
import io.github.clacy44.creative.studio.review.model.Approval
import io.github.clacy44.creative.studio.review.model.ReviewResult
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import io.ktor.client.HttpClient
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.Application
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.runTestApplication
import io.ktor.test.dispatcher.runTestWithRealTime
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Tests read the repository's examples/ folder; the Gradle test task runs in the repository root. */
val examplesFolder: Path = Path.of("examples")

private val studioPictureFiles = setOf("cutout.png", "backdrop.jpg", "pictures.json")

/**
 * The examples with each product's photographs only, without the studio's own pictures (cutout.png, backdrop.jpg,
 * pictures.json): a seed from it gives every product one photograph, and the hot cake mix is separated from its
 * photograph. For the tests whose subject is a campaign of photographs (the designer, the picture rules, the routes
 * that separate a photograph). Read only; one copy for each test JVM, in the build folder.
 */
val photographExamples: Path by lazy {
    val target = Files.createTempDirectory(Files.createDirectories(Path.of("build")), "photograph-examples")
    Files.walk(examplesFolder).use { paths ->
        paths.filter { Files.isDirectory(it) || it.fileName.toString() !in studioPictureFiles }.forEach { source ->
            val copy = target.resolve(examplesFolder.relativize(source).toString())

            if (Files.isDirectory(source)) Files.createDirectories(copy) else Files.copy(source, copy)
        }
    }
    Runtime.getRuntime().addShutdownHook(Thread { Files.walk(target).use { s -> s.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } } })
    target
}

/** The catalogs without the renderer: the studio core must work before the font manifest and the templates exist. */
val testCatalog = CatalogSources(
    templates = {
        listOf("diagonal", "orbit", "arch", "fullbleed").map { TemplateInfo(it, it.replaceFirstChar(Char::uppercase), "The $it family.", listOf("retail promotion")) }
    },
    fonts = { listOf(FontFamilyInfo("Inter", listOf(400, 600, 800), "bundled")) }
)

/**
 * Brand tokens without the renderer: the palette from brand.json where it gives one, else the two colors it always
 * has.
 */
fun stubTokens(kit: BrandKit, revision: Long): BrandTokens {
    val c = kit.brand.colors
    fun color(hex: String?, fallback: Color) = hex?.let(::parseHexColor) ?: fallback
    val colors = mapOf(
        "primary" to color(c?.primary, kit.textColor),
        "secondary" to color(c?.secondary, kit.accentColor),
        "accent" to kit.accentColor,
        "surface" to color(c?.surface, Color.WHITE),
        "ink" to color(c?.ink, Color.BLACK),
        "onPrimary" to kit.textColor,
        "onAccent" to color(c?.onAccent, Color.BLACK)
    )
    val typography = kit.brand.typography

    return BrandTokens(
        colors, typography?.display ?: FontRef("brand", 600), typography?.text ?: FontRef("brand", 600),
        mapOf(LogoVariant.PRIMARY to "logo/primary"), mapOf(LogoVariant.PRIMARY to 1.0), revision
    )
}

/** A studio over an empty workspace folder inside [dir], with the stub catalog and tokens. */
fun testApp(dir: Path, settings: Map<String, String> = emptyMap(), examples: Path = examplesFolder): StudioApp =
    StudioApp(
        StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examples),
        settings,
        catalog = testCatalog,
        tokensFor = ::stubTokens
    )

/** A studio whose workspace has been seeded from the repository's examples. */
fun seededApp(dir: Path, settings: Map<String, String> = emptyMap(), examples: Path = examplesFolder): StudioApp =
    testApp(dir, settings, examples).also { app -> runBlocking { seedIfNeeded(app) } }

/**
 * The seed shows the hot cake mix as a product and a backdrop (two pictures); this makes it one photograph again, as an
 * uploaded photograph is (the hero stays). For a test of the one-photograph path, which stays supported; call it before
 * anything is built.
 */
fun StudioApp.unsplit(campaignId: String = GOLDEN, productId: String = "hot-cake-mix") {
    val c = campaigns.require(campaignId)
    val media = c.media.getValue(productId)
    campaigns.write(c.copy(media = c.media + (productId to media.copy(productAssetId = null, backdropAssetId = null))))
}

fun pngBytes(width: Int, height: Int, rgb: Int = 0x3366CC, type: Int = BufferedImage.TYPE_INT_RGB): ByteArray {
    val image = BufferedImage(width, height, type)
    val g = image.createGraphics()
    g.color = Color(rgb)
    g.fillRect(0, 0, width, height)
    g.dispose()
    return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
}

fun jpegBytes(width: Int, height: Int, rgb: Int = 0xCC6633): ByteArray {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.color = Color(rgb)
    g.fillRect(0, 0, width, height)
    g.dispose()
    return ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
}

/** A transparent picture with one opaque white square, to see the transparency in a thumbnail. */
fun transparentPng(width: Int, height: Int): ByteArray {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.color = Color.WHITE
    g.fillRect(width / 4, height / 4, width / 2, height / 2)
    g.dispose()
    return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
}

fun String.obj(): JsonObject = studioJson.parseToJsonElement(this).jsonObject

/** The error code of an envelope answer, after checking the status. */
suspend fun assertError(response: HttpResponse, status: HttpStatusCode, code: String): JsonObject {
    val text = response.bodyAsText()
    assertEquals(status, response.status, "body: $text")
    val error = text.obj()["error"]!!.jsonObject
    assertEquals(code, error["code"]!!.jsonPrimitive.content, "body: $text")
    return error
}

suspend fun HttpClient.postJson(url: String, body: String): HttpResponse = post(url) {
    contentType(ContentType.Application.Json)
    setBody(body)
}

suspend fun HttpClient.putJson(url: String, body: String): HttpResponse = put(url) {
    contentType(ContentType.Application.Json)
    setBody(body)
}

/** A document with one image layer drawing [assetId], for the tests of what uses an asset. */
fun documentReferencing(assetId: String): CreativeDocument = CreativeDocument(
    artboard = Artboard(1080, 1080, null, Insets(64.8, 64.8, 64.8, 64.8)),
    layers = listOf(
        Layer.Image(id = "hero", name = "Hero", x = 0.0, y = 0.0, width = 1080.0, height = 1080.0, asset = assetId)
    )
)

/** POST /api/assets as the browser sends it: the file part, then the "meta" field holding JSON text. */
suspend fun HttpClient.upload(
    bytes: ByteArray,
    fileName: String,
    meta: String,
    contentType: String = "application/octet-stream",
    url: String = "/api/assets"
): HttpResponse = submitFormWithBinaryData(
    url = url,
    formData = formData {
        append("file", bytes, Headers.build {
            append(HttpHeaders.ContentType, contentType)
            append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
        })
        append("meta", meta)
    }
)

fun uploadMeta(brandId: String = "larkwell", kind: String = "lifestyle", extra: String = ""): String =
    """{"brandId":"$brandId","kind":"$kind"${extra.replace('\'', '"')}}"""

suspend fun HttpClient.getText(url: String): String = get(url).bodyAsText()

/** A complete campaign body for POST /api/campaigns. */
fun campaignJson(id: String, brandId: String = "larkwell", name: String = "Test Campaign", extra: String = ""): String = """
    {"id":"$id","name":"$name","brandId":"$brandId",
     "brief":{"market":{"region":"Mexico","locale":"es-MX"},"audience":"Adults who like tests","message":"Test everything",
              "translations":{"es-MX":"Prueba todo"},
              "products":[{"id":"alpha","name":"Alpha","description":"The first product"},{"id":"beta","name":"Beta","description":"The second product"}]}${extra.replace('\'', '"')}}
""".trimIndent()

/**
 * The test application of this studio: `client` is a page of the studio's own, so it sends [STUDIO_REQUEST_HEADER] on
 * every request; `bare` is a client that sends nothing the page does not (what a request from another origin looks
 * like).
 */
/** Sends Host: localhost unless the request names its own Host (defaultRequest would add a second one beside it). */
private val hostOfThisMachine = createClientPlugin("HostOfThisMachine") {
    onRequest { request, _ -> if (!request.headers.contains(HttpHeaders.Host)) request.headers.append(HttpHeaders.Host, "localhost") }
}

class StudioTestApplication(private val builder: ApplicationTestBuilder) {
    val client: HttpClient by lazy { builder.createClient { install(hostOfThisMachine); defaultRequest { header(STUDIO_REQUEST_HEADER, "1") } } }
    val bare: HttpClient by lazy { builder.createClient { install(hostOfThisMachine) } }
    /** A client that sends no Host header at all, which is what an old or hand-made request looks like. */
    val noHost: HttpClient get() = builder.client
    fun application(block: Application.() -> Unit) = builder.application(block)
}

/**
 * Ktor's own testApplication stops a test after one minute. A test that runs whole productions over the real renderer
 * can take longer than that when the test JVMs share a busy machine, so this one runs the same application under the
 * same real-time runner with a limit of [TEST_LIMIT].
 */
fun testApplication(block: suspend StudioTestApplication.() -> Unit) =
    runTestWithRealTime(timeout = TEST_LIMIT) { runTestApplication { StudioTestApplication(this).block() } }

/** How long one studio test may run before the runner stops it. */
private val TEST_LIMIT = 15.minutes

/**
 * A review result as the studio's own review stores it: bound to the creative as it is now (its saved document and its
 * brand kit). [revision] overrides the revision only, to make a result of an older revision.
 */
fun StudioApp.reviewOf(
    campaignId: String,
    key: DocKey,
    worst: Status,
    outcomes: List<CheckOutcome> = emptyList(),
    revision: Long? = null
): ReviewResult {
    val stamp = documents.stamp(campaignId, key) ?: error("no document for $key")
    val brandStamp = brandStampOf(brands, campaigns.require(campaignId).brandId)!!

    return ReviewResult(
        key.toString(),
        revision ?: stamp.revision,
        "2026-01-01T00:00:00Z",
        worst,
        outcomes,
        documentHash = stamp.sha256,
        brandRevision = brandStamp.revision,
        brandInstance = brandStamp.instance
    )
}

/**
 * An approval as the studio's own approval stores it: bound to the creative as it is now; [revision] overrides the
 * revision only.
 */
fun StudioApp.approvalOf(
    campaignId: String,
    key: DocKey,
    revision: Long? = null,
    note: String = ""
): Approval {
    val stamp = documents.stamp(campaignId, key) ?: error("no document for $key")
    val brandStamp = brandStampOf(brands, campaigns.require(campaignId).brandId)!!

    return Approval(
        key.toString(),
        revision ?: stamp.revision,
        "2026-01-01T00:00:00Z",
        note,
        documentHash = stamp.sha256,
        brandRevision = brandStamp.revision,
        brandInstance = brandStamp.instance
    )
}
