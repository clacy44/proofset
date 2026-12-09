package io.github.clacy44.creative.studio.asset.routes

import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.asset.image.MAX_UPLOAD_BYTES
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.AssetPage
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.Dependent
import io.github.clacy44.creative.studio.asset.model.UsageRole
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.documentReferencing
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.jpegBytes
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApp
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.transparentPng
import io.github.clacy44.creative.studio.upload
import io.github.clacy44.creative.studio.uploadMeta
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.utils.io.ByteReadChannel
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class AssetRoutesTest {
    @TempDir
    lateinit var dir: Path

    private suspend fun HttpClient.uploadOk(
        bytes: ByteArray,
        name: String,
        meta: String = uploadMeta()
    ): Asset {
        val response = upload(bytes, name, meta)
        val text = response.bodyAsText()
        assertEquals(HttpStatusCode.Created, response.status, text)
        return studioJson.decodeFromString(text)
    }

    @Test
    fun `a GIF is refused with 415 and nothing is stored`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val gif = "GIF89a".toByteArray() + ByteArray(40)
        assertError(
            client.upload(gif, "party.gif", uploadMeta(), "image/gif"),
            HttpStatusCode.UnsupportedMediaType,
            "unsupported_media"
        )
        assertTrue(app.assets.all().isEmpty())
        assertFalse(withContext(Dispatchers.IO) { Files.exists(app.workspace.root.resolve("assets")) && Files.list(app.workspace.root.resolve("assets")).use { it.findAny().isPresent } })
    }

    @Test
    fun `SVG and WebP are refused with 415`() = testApplication {
        application { studioModule(testApp(dir)) }
        assertError(
            client.upload(
                "<svg xmlns='http://www.w3.org/2000/svg'/>".toByteArray(),
                "logo.svg",
                uploadMeta(),
                "image/svg+xml"
            ),
            HttpStatusCode.UnsupportedMediaType,
            "unsupported_media"
        )
        assertError(
            client.upload(
                "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray(),
                "photo.webp",
                uploadMeta(),
                "image/webp"
            ),
            HttpStatusCode.UnsupportedMediaType,
            "unsupported_media"
        )
    }

    @Test
    fun `a 30 MB file is refused with 413`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val big = pngBytes(8, 8).copyOf(30 * 1024 * 1024) // a valid PNG start padded to 30 MB
        assertError(
            client.upload(big, "huge.png", uploadMeta(), "image/png"),
            HttpStatusCode.PayloadTooLarge,
            "too_large"
        )
        assertTrue(app.assets.all().isEmpty())
    }

    @Test
    fun `a file that declares no length is stopped by the reader once it passes 25 MB`() = runTest {
        val thirtyMb = ByteArray(30 * 1024 * 1024)
        val e = assertFailsWith<ApiException> { readLimited(ByteReadChannel(thirtyMb), MAX_UPLOAD_BYTES) }
        assertEquals(HttpStatusCode.PayloadTooLarge, e.status)
        assertEquals(
            25 * 1024 * 1024,
            readLimited(
                ByteReadChannel(ByteArray(25 * 1024 * 1024)),
                MAX_UPLOAD_BYTES
            ).size
        )
    }

    @Test
    fun `a PNG named jpg is accepted as a PNG, because the bytes decide`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val asset = client.uploadOk(pngBytes(64, 32), "photo.jpg")
        assertEquals("image/png", asset.file.mediaType)
        assertEquals("photo.jpg", asset.file.name)
        assertEquals(64, asset.file.width)
        assertEquals(32, asset.file.height)
        assertEquals(AssetOrigin.UPLOADED, asset.provenance.origin)
        assertTrue(Files.isRegularFile(app.workspace.root.resolve("assets/${asset.id}/original.png")))
        assertFalse(Files.exists(app.workspace.root.resolve("assets/${asset.id}/original.jpg")))
        assertTrue(asset.id.matches(Regex("ast_[a-z0-9]{12}")))
    }

    @Test
    fun `a JPEG named png is accepted as a JPEG`() = testApplication {
        application { studioModule(testApp(dir)) }
        val asset = client.uploadOk(jpegBytes(40, 40), "shot.png")
        assertEquals("image/jpeg", asset.file.mediaType)
        assertFalse(asset.file.hasAlpha)
    }

    @Test
    fun `text inside a file named png is refused with 415`() = testApplication {
        application { studioModule(testApp(dir)) }
        assertError(
            client.upload("this is not a picture".toByteArray(), "fake.png", uploadMeta(), "image/png"),
            HttpStatusCode.UnsupportedMediaType,
            "unsupported_media"
        )
    }

    @Test
    fun `a PNG start with nothing after it is 422, not a crash`() = testApplication {
        application { studioModule(testApp(dir)) }
        val truncated = pngBytes(50, 50).copyOf(30)
        assertError(
            client.upload(truncated, "cut.png", uploadMeta(), "image/png"),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
    }

    @Test
    fun `a picture 10000 px wide is refused with 422 and the limit in the message`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val error = assertError(
            client.upload(pngBytes(10000, 10), "wide.png", uploadMeta(), "image/png"),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertTrue(error["message"]!!.jsonPrimitive.content.contains("10000 x 10"))
        assertEquals(1, error["details"]!!.jsonObject["problems"]!!.jsonArray.size)
        assertTrue(app.assets.all().isEmpty())
    }

    @Test
    fun `more than 40 megapixels is refused with 422 though each side is within 8192`() = testApplication {
        application { studioModule(testApp(dir)) }
        val gray = pngBytes(8000, 5200, 0x808080, BufferedImage.TYPE_BYTE_GRAY) // 41.6 MP
        assertError(
            client.upload(gray, "mega.png", uploadMeta(), "image/png"),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
    }

    @Test
    fun `an upload needs a meta field with a valid kind and a brand id, and is multipart`() = testApplication {
        application { studioModule(testApp(dir)) }
        val png = pngBytes(10, 10)
        assertError(
            client.upload(png, "a.png", """{"brandId":"larkwell","kind":"selfie"}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(client.upload(png, "a.png", """{"kind":"hero"}"""), HttpStatusCode.BadRequest, "bad_request")
        assertError(
            client.upload(png, "a.png", """{"brandId":"Larkwell","kind":"hero"}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.upload(png, "a.png", """{"brandId":"larkwell","kind":"hero","surprise":1}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(client.postJson("/api/assets", "{}"), HttpStatusCode.BadRequest, "bad_request")
    }

    @Test
    fun `the name is the file name without its extension unless given, and a display name never carries a path`() = testApplication {
        application { studioModule(testApp(dir)) }
        val plain = client.uploadOk(pngBytes(10, 10), "some/dir/Pack Shot.png")
        assertEquals("Pack Shot", plain.name)
        assertEquals("Pack Shot.png", plain.file.name)
        val named = client.uploadOk(pngBytes(10, 10), "../../evil.png", uploadMeta(extra = ",'name':'Hero A','tags':[' sun ','sun','','warm'],'description':'  nice  ','productId':'alpha','campaignId':'spring'"))
        assertEquals("Hero A", named.name)
        assertEquals("evil.png", named.file.name)
        assertEquals(listOf("sun", "warm"), named.tags)
        assertEquals("nice", named.description)
        assertEquals("alpha", named.productId)
        assertEquals("spring", named.campaignId)
    }

    @Test
    fun `the thumbnail is a JPEG of at most 320 px with a year of immutable caching`() = testApplication {
        application { studioModule(testApp(dir)) }
        val asset = client.uploadOk(pngBytes(1000, 500), "wide.png")
        val response = client.get("/api/assets/${asset.id}/thumbnail")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("image/jpeg", response.contentType()?.withoutParameters()?.toString())
        assertEquals("public, max-age=31536000, immutable", response.headers[HttpHeaders.CacheControl])
        val image = withContext(Dispatchers.IO) { ImageIO.read(ByteArrayInputStream(response.bodyAsBytes())) }
        assertEquals(320, image.width)
        assertEquals(160, image.height)
        val small = client.uploadOk(pngBytes(100, 60), "small.png")
        val smallImage = withContext(Dispatchers.IO) {
            ImageIO.read(ByteArrayInputStream(client.get("/api/assets/${small.id}/thumbnail").bodyAsBytes()))
        }
        assertEquals(100, smallImage.width, "a small picture is not enlarged")
    }

    @Test
    fun `a transparent picture's thumbnail shows a checkerboard, not black`() = testApplication {
        application { studioModule(testApp(dir)) }
        val asset = client.uploadOk(transparentPng(100, 100), "mark.png")
        val image = withContext(Dispatchers.IO) { ImageIO.read(ByteArrayInputStream(client.get("/api/assets/${asset.id}/thumbnail").bodyAsBytes())) }
        val corner = image.getRGB(1, 1) and 0xFFFFFF
        assertTrue(corner > 0xB0B0B0, "corner pixel was #${corner.toString(16)}")
    }

    @Test
    fun `the original comes back byte for byte as a download with nosniff`() = testApplication {
        application { studioModule(testApp(dir)) }
        val png = pngBytes(20, 20)
        val asset = client.uploadOk(png, "pack.png")
        val response = client.get("/api/assets/${asset.id}/original")
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(png.contentEquals(response.bodyAsBytes()))
        assertEquals("image/png", response.contentType()?.toString())
        assertEquals("nosniff", response.headers["X-Content-Type-Options"])
        assertTrue(response.headers[HttpHeaders.ContentDisposition]!!.startsWith("attachment"))
        assertTrue(response.headers[HttpHeaders.ContentDisposition]!!.contains("pack.png"))
    }

    @Test
    fun `ids that break the rules of G3 are 400 on every asset route, and unknown ones are 404`() = testApplication {
        application { studioModule(testApp(dir)) }
        for (bad in listOf("ast_SHORT", "x", "ast_ABCDEFGHIJKL", "ast_k2m9q4x1c8p7z", "job_k2m9q4x1c8p7", "con")) {
            assertError(client.get("/api/assets/$bad"), HttpStatusCode.BadRequest, "bad_request")
            assertError(client.get("/api/assets/$bad/thumbnail"), HttpStatusCode.BadRequest, "bad_request")
            assertError(client.get("/api/assets/$bad/original"), HttpStatusCode.BadRequest, "bad_request")
            assertError(client.delete("/api/assets/$bad"), HttpStatusCode.BadRequest, "bad_request")
            assertError(client.get("/api/assets/$bad/usage"), HttpStatusCode.BadRequest, "bad_request")
        }
        assertError(client.get("/api/assets/ast_k2m9q4x1c8p7"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("/api/assets?brandId=Bad_Brand"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/assets?brandId=nul"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/assets"), HttpStatusCode.BadRequest, "bad_request")
        assertError(
            client.get("/api/assets?brandId=larkwell&campaignId=..%2Fx"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(client.get("/api/assets?brandId=larkwell&productId=A"), HttpStatusCode.BadRequest, "bad_request")
    }

    @Test
    fun `the library lists by brand with filters, search, sort and pages`() = testApplication {
        application { studioModule(testApp(dir)) }
        val a = client.uploadOk(
            pngBytes(10, 10),
            "b.png",
            uploadMeta(kind = "hero", extra = ",'name':'Banana','tags':['fruit'],'productId':'alpha'")
        )
        val b = client.uploadOk(
            pngBytes(10, 10),
            "a.png",
            uploadMeta(kind = "logo", extra = ",'name':'Apple','description':'red fruit'")
        )
        val c = client.uploadOk(
            pngBytes(10, 10),
            "c.png",
            uploadMeta(kind = "hero", extra = ",'name':'Cherry','campaignId':'spring'")
        )
        client.uploadOk(
            pngBytes(10, 10),
            "d.png",
            uploadMeta(brandId = "other", kind = "hero", extra = ",'name':'Date'")
        )
        suspend fun names(query: String): List<String> = studioJson.decodeFromString<AssetPage>(
            client.getText("/api/assets?brandId=larkwell$query")
        ).items.map { it.name }

        assertEquals(setOf("Banana", "Apple", "Cherry"), names("").toSet())
        assertEquals(listOf("Apple", "Banana", "Cherry"), names("&sort=name"))
        assertEquals(listOf("Banana", "Cherry"), names("&kind=hero&sort=name"))
        assertEquals(listOf("Banana"), names("&productId=alpha"))
        assertEquals(listOf("Cherry"), names("&campaignId=spring"))
        assertEquals(listOf("Apple", "Banana"), names("&q=FRUIT&sort=name"))
        assertEquals(emptyList(), names("&q=zzz"))
        val first = studioJson.decodeFromString<AssetPage>(
            client.getText("/api/assets?brandId=larkwell&sort=name&limit=2")
        )
        assertEquals(listOf("Apple", "Banana"), first.items.map { it.name })
        val second = studioJson.decodeFromString<AssetPage>(
            client.getText("/api/assets?brandId=larkwell&sort=name&limit=2&cursor=${first.nextCursor}")
        )
        assertEquals(listOf("Cherry"), second.items.map { it.name })
        assertNull(second.nextCursor)
        // newest first by default
        assertEquals(
            c.id,
            studioJson.decodeFromString<AssetPage>(client.getText("/api/assets?brandId=larkwell")).items.first().id
        )

        assertError(client.get("/api/assets?brandId=larkwell&limit=101"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/assets?brandId=larkwell&limit=0"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/assets?brandId=larkwell&kind=selfie"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/assets?brandId=larkwell&status=maybe"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/assets?brandId=larkwell&sort=size"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/assets?brandId=larkwell&cursor=!!!"), HttpStatusCode.BadRequest, "bad_request")
        assertNotEquals(b.id, a.id)
    }

    @Test
    fun `search finds the prompt of a generated asset, and rejected assets are hidden unless asked for`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val generated = app.assets.all().first { it.provenance.pipelineKey?.startsWith("maple") == true }
        app.assets.update(
            generated.copy(
                provenance = generated.provenance.copy(prompt = "a bottle of treacle syrup on a wooden table")
            )
        )
        val hits = studioJson.decodeFromString<AssetPage>(client.getText("/api/assets?brandId=migasol&q=TREACLE+syrup")).items
        assertEquals(listOf(generated.id), hits.map { it.id })

        assertEquals(HttpStatusCode.OK, client.post("/api/assets/${generated.id}/reject").status)
        assertEquals(
            emptyList(),
            studioJson.decodeFromString<AssetPage>(client.getText("/api/assets?brandId=migasol&q=treacle")).items
        )
        val all = studioJson
            .decodeFromString<AssetPage>(client.getText("/api/assets?brandId=migasol&q=treacle&status=all"))
            .items
        assertEquals(listOf(AssetStatus.REJECTED), all.map { it.status })
        val rejected = studioJson
            .decodeFromString<AssetPage>(client.getText("/api/assets?brandId=migasol&status=rejected"))
            .items
        assertEquals(listOf(generated.id), rejected.map { it.id })
    }

    @Test
    fun `patch changes only what it names and an empty product or campaign clears it`() = testApplication {
        application { studioModule(testApp(dir)) }
        val asset = client.uploadOk(
            pngBytes(10, 10),
            "a.png",
            uploadMeta(extra = ",'productId':'alpha','campaignId':'spring','tags':['x']")
        )
        val patched = studioJson.decodeFromString<Asset>(client.patch("/api/assets/${asset.id}") {
            contentType(ContentType.Application.Json)
            setBody(
                """{"name":"  New name ","kind":"packshot","tags":["b","a","b"],"description":"d","productId":""}"""
            )
        }.bodyAsText())
        assertEquals("New name", patched.name)
        assertEquals(AssetKind.PACKSHOT, patched.kind)
        assertEquals(listOf("b", "a"), patched.tags)
        assertEquals("d", patched.description)
        assertNull(patched.productId)
        assertEquals("spring", patched.campaignId)
        assertEquals(asset.file, patched.file)
        assertEquals(asset.brandId, patched.brandId)
        assertError(client.patch("/api/assets/${asset.id}") { contentType(ContentType.Application.Json); setBody("""{"brandId":"x"}""") }, HttpStatusCode.BadRequest, "bad_request")
        assertError(client.patch("/api/assets/${asset.id}") { contentType(ContentType.Application.Json); setBody("""{"productId":"Not Valid"}""") }, HttpStatusCode.BadRequest, "bad_request")
        assertError(client.patch("/api/assets/${asset.id}") { contentType(ContentType.Application.Json); setBody("""{"name":"   "}""") }, HttpStatusCode.BadRequest, "bad_request")
    }

    @Test
    fun `a duplicate is a new file with derived provenance, and the original is untouched`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val png = pngBytes(30, 30)
        val asset = client.uploadOk(png, "pack.png", uploadMeta(kind = "packshot", extra = ",'tags':['t']"))
        val response = client.post("/api/assets/${asset.id}/duplicate")
        assertEquals(HttpStatusCode.Created, response.status)
        val copy = studioJson.decodeFromString<Asset>(response.bodyAsText())
        assertNotEquals(asset.id, copy.id)
        assertEquals(AssetOrigin.DERIVED, copy.provenance.origin)
        assertEquals(listOf(asset.id), copy.provenance.derivedFrom)
        assertEquals("pack copy", copy.name)
        assertEquals(asset.file.sha256, copy.file.sha256)
        assertEquals(asset.tags, copy.tags)
        assertTrue(png.contentEquals(withContext(Dispatchers.IO) { Files.readAllBytes(app.workspace.root.resolve("assets/${copy.id}/original.png")) }))
        assertEquals(2, app.assets.all().size)
    }

    @Test
    fun `deleting an asset a campaign uses is 409 with the dependents, and the files stay`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val hero = app.campaigns.require("summer-refresh").media.getValue("citrus-sparkling-water").heroAssetId!!
        val error = assertError(client.delete("/api/assets/$hero"), HttpStatusCode.Conflict, "asset_in_use")
        val dependents = error["details"]!!.jsonObject["dependents"]!!.jsonArray.map { studioJson.decodeFromJsonElement<Dependent>(it) }
        assertEquals(1, dependents.size)
        assertEquals("campaignHero", dependents[0].type)
        assertEquals("summer-refresh", dependents[0].campaignId)
        assertTrue(Files.isDirectory(app.workspace.root.resolve("assets/$hero")))
        assertEquals(
            dependents,
            studioJson.decodeFromString<List<Dependent>>(client.getText("/api/assets/$hero/usage"))
        )
    }

    @Test
    fun `a brand logo, a campaign reference and a document that draws an asset each block its deletion`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val logo = app.brands.readMeta("larkwell")!!.logoAssets.values.first()
        val logoDeps = studioJson.decodeFromString<List<Dependent>>(client.getText("/api/assets/$logo/usage"))
        assertEquals(listOf("brandLogo"), logoDeps.map { it.type })
        assertEquals("larkwell", logoDeps[0].brandId)
        assertError(client.delete("/api/assets/$logo"), HttpStatusCode.Conflict, "asset_in_use")

        val pack = app.campaigns.require("migasol-golden-mornings").media.getValue("hot-cake-mix")
        val packDeps = studioJson.decodeFromString<List<Dependent>>(
            client.getText("/api/assets/${pack.heroAssetId}/usage")
        )
        assertEquals(setOf("campaignHero", "campaignReference"), packDeps.map { it.type }.toSet())

        val loose = client.uploadOk(pngBytes(10, 10), "loose.png")
        assertEquals(
            emptyList(),
            studioJson.decodeFromString<List<Dependent>>(client.getText("/api/assets/${loose.id}/usage"))
        )
        val key = DocKey("citrus-sparkling-water", "social-square", "en")
        val document = documentReferencing(loose.id)
        app.documents.write("summer-refresh", key, document)
        val docDeps = studioJson.decodeFromString<List<Dependent>>(client.getText("/api/assets/${loose.id}/usage"))
        assertEquals(listOf("document"), docDeps.map { it.type })
        assertEquals("citrus-sparkling-water/social-square/en", docDeps[0].key)
        assertError(client.delete("/api/assets/${loose.id}"), HttpStatusCode.Conflict, "asset_in_use")
    }

    @Test
    fun `every dependent says in fields where the asset is used and in what role, and the 409 carries the same rows as the usage route`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val summer = app.campaigns.require("summer-refresh")
        val productId = "citrus-sparkling-water"
        val productName = summer.brief.products.first { it.id == productId }.name
        val hero = summer.media.getValue(productId).heroAssetId!!
        // The same asset is also drawn by one creative, a hero in the campaign and a creative in the same list.
        app.documents.write(summer.id, DocKey(productId, "social-square", "en"), documentReferencing(hero))
        val rows = studioJson.decodeFromString<List<Dependent>>(client.getText("/api/assets/$hero/usage"))
        val heroRow = rows.single { it.type == "campaignHero" }
        assertEquals(UsageRole.HERO, heroRow.role)
        assertEquals(summer.id, heroRow.campaignId)
        assertEquals(summer.name, heroRow.campaignName)
        assertEquals(productId to productName, heroRow.productId to heroRow.productName)
        assertNull(heroRow.key)
        assertEquals("Hero picture of $productName in the campaign \"${summer.name}\"", heroRow.label)
        val creative = rows.single { it.type == "document" }
        assertEquals(UsageRole.CREATIVE, creative.role)
        assertEquals("citrus-sparkling-water/social-square/en", creative.key)
        assertEquals("social-square", creative.formatId)
        assertEquals(app.formats.all().first { it.id == "social-square" }.name, creative.formatName)
        assertEquals("en", creative.locale)
        assertEquals(
            DocKey(creative.productId!!, creative.formatId!!, creative.locale!!).toString(),
            creative.key,
            "the key is the three fields joined"
        )
        assertEquals(productName, creative.productName)
        assertEquals(summer.name, creative.campaignName)
        // Every row of the 409 is the row of the usage route.
        val error = assertError(client.delete("/api/assets/$hero"), HttpStatusCode.Conflict, "asset_in_use")
        assertEquals(rows, error.getValue("details").jsonObject.getValue("dependents").jsonArray.map { studioJson.decodeFromJsonElement<Dependent>(it) })

        // A reference photo of a product is its own role.
        val pack = app.campaigns.require("migasol-golden-mornings").media.getValue("hot-cake-mix")
        val packRows = studioJson.decodeFromString<List<Dependent>>(
            client.getText("/api/assets/${pack.referenceAssetId}/usage")
        )
        assertEquals(UsageRole.REFERENCE, packRows.first { it.type == "campaignReference" }.role)

        // A brand's logo says which brand, by name; its reference photos are role other.
        val logo = app.brands.readMeta("larkwell")!!.logoAssets.values.first()
        val logoRow = studioJson.decodeFromString<List<Dependent>>(client.getText("/api/assets/$logo/usage")).single()
        assertEquals(UsageRole.BRAND_LOGO, logoRow.role)
        assertEquals("larkwell" to app.brands.readMeta("larkwell")!!.name, logoRow.brandId to logoRow.brandName)
        assertNull(logoRow.campaignId)
        val reference = client.uploadOk(pngBytes(10, 10), "pack.png")
        val meta = app.brands.readMeta("larkwell")!!
        app.brands.write(
            "larkwell",
            app.brands.readBrand("larkwell")!!,
            meta.copy(packagingReferences = listOf(reference.id))
        )
        val brandRef = studioJson.decodeFromString<List<Dependent>>(client.getText("/api/assets/${reference.id}/usage")).single()
        assertEquals("brandReference" to UsageRole.OTHER, brandRef.type to brandRef.role)
        assertEquals(meta.name, brandRef.brandName)
    }

    @Test
    fun `a name that has gone is left out of the row, and the label still reads`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val summer = app.campaigns.require("summer-refresh")
        val productId = "citrus-sparkling-water"
        val loose = client.uploadOk(pngBytes(10, 10), "loose.png")
        // A creative of a size that is not in the list any more, of a product that has left the brief.
        app.documents.write(summer.id, DocKey(productId, "custom-gone", "en"), documentReferencing(loose.id))
        app.campaigns.write(
            summer.copy(brief = summer.brief.copy(products = summer.brief.products.filter { it.id != productId }))
        )
        val row = studioJson.decodeFromString<List<Dependent>>(client.getText("/api/assets/${loose.id}/usage")).single()
        assertEquals(UsageRole.CREATIVE, row.role)
        assertEquals(productId, row.productId)
        assertNull(row.productName, "the product left the brief")
        assertEquals("custom-gone", row.formatId)
        assertNull(row.formatName, "the size is gone")
        assertTrue(row.label.contains("custom-gone"), row.label)
        // The wire omits an absent name.
        val raw = client.getText("/api/assets/${loose.id}/usage")
        assertFalse(raw.contains("productName") || raw.contains("formatName"), raw)
    }

    @Test
    fun `an unused asset is deleted with its folder`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val asset = client.uploadOk(pngBytes(10, 10), "a.png")
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/assets/${asset.id}").status)
        assertFalse(Files.exists(app.workspace.root.resolve("assets/${asset.id}")))
        assertError(client.get("/api/assets/${asset.id}"), HttpStatusCode.NotFound, "not_found")
        assertError(client.delete("/api/assets/${asset.id}"), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `accepting makes a candidate active, and with useAsHeroFor it sets the campaign hero and tells the run lane`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val saved = mutableListOf<Pair<Campaign?, Campaign>>()
        app.hooks.campaignSaved = { before, after -> saved += before to after }
        val candidate = studioJson.decodeFromString<Asset>(
            client.upload(pngBytes(10, 10), "new-hero.png", uploadMeta(extra = ",'name':'Candidate'")).bodyAsText()
        )
        app.assets.update(app.assets.require(candidate.id).copy(status = AssetStatus.CANDIDATE))

        val plain = studioJson.decodeFromString<Asset>(client.post("/api/assets/${candidate.id}/accept").bodyAsText())
        assertEquals(AssetStatus.ACTIVE, plain.status)
        assertTrue(saved.isEmpty())

        val response = client.postJson(
            "/api/assets/${candidate.id}/accept",
            """{"campaignId":"summer-refresh","useAsHeroFor":"citrus-sparkling-water"}"""
        )
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val campaign = app.campaigns.require("summer-refresh")
        assertEquals(candidate.id, campaign.media.getValue("citrus-sparkling-water").heroAssetId)
        assertEquals(1L, campaign.revision)
        assertEquals(1, saved.size)
        assertEquals(0L, saved[0].first!!.revision)
        assertEquals(candidate.id, saved[0].second.media.getValue("citrus-sparkling-water").heroAssetId)

        assertError(
            client.postJson(
                "/api/assets/${candidate.id}/accept",
                """{"campaignId":"summer-refresh","useAsHeroFor":"nope"}"""
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/assets/${candidate.id}/accept", """{"useAsHeroFor":"citrus-sparkling-water"}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson(
                "/api/assets/${candidate.id}/accept",
                """{"campaignId":"migasol-golden-mornings","useAsHeroFor":"hot-cake-mix"}"""
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/assets/${candidate.id}/accept", """{"campaignId":"ghost","useAsHeroFor":"x"}"""),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertError(
            client.postJson("/api/assets/${candidate.id}/accept", """{"surprise":true}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
    }

    @Test
    fun `reject keeps the files and hides the asset`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val asset = client.uploadOk(pngBytes(10, 10), "a.png")
        val rejected = studioJson.decodeFromString<Asset>(client.post("/api/assets/${asset.id}/reject").bodyAsText())
        assertEquals(AssetStatus.REJECTED, rejected.status)
        assertTrue(Files.isRegularFile(app.workspace.root.resolve("assets/${asset.id}/original.png")))
    }

    @Test
    fun `the thumbnail is rebuilt from the original when it has gone missing`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val asset = client.uploadOk(pngBytes(500, 400), "a.png")
        withContext(Dispatchers.IO) { Files.delete(app.assets.thumbnailPath(asset)) }
        assertEquals(HttpStatusCode.OK, client.get("/api/assets/${asset.id}/thumbnail").status)
        assertTrue(Files.isRegularFile(app.assets.thumbnailPath(asset)))
    }

    @Test
    fun `assets survive a restart, a new store over the same folder reads them back`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val asset = client.uploadOk(pngBytes(10, 10), "a.png")
        assertEquals(asset, testApp(dir).assets.get(asset.id))
    }

    @Test
    fun `a JSON body over 2 MB is 413 on any route`() = testApplication {
        application { studioModule(testApp(dir)) }
        val huge = """{"name":"${"x".repeat(3 * 1024 * 1024)}"}"""
        assertError(client.postJson("/api/formats", huge), HttpStatusCode.PayloadTooLarge, "too_large")
        assertError(client.putJson("/api/assets/ast_k2m9q4x1c8p7", huge), HttpStatusCode.PayloadTooLarge, "too_large")
    }
}
