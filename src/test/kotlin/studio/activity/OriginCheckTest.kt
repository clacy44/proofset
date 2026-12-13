package io.github.clacy44.creative.studio.activity

import io.github.clacy44.creative.studio.activity.model.JobOrigin
import io.github.clacy44.creative.studio.activity.model.JobSurface
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class OriginCheckTest {
    private val campaign = "alpha-camp"

    private fun problem(origin: JobOrigin) = originProblem(origin, campaign)

    private fun creatives(path: String) = JobOrigin(JobSurface.CAMPAIGN_CREATIVES, path)

    private fun sheet(path: String, well: String) = JobOrigin(JobSurface.PICTURES_SHEET, path, purpose = "product", well = well)

    @Test
    fun `each surface with the fields it uses is accepted`() {
        val own = "/campaigns/$campaign"
        val editor = "$own/editor/hot-cake-mix/social-square/es-MX"
        listOf(
            JobOrigin(JobSurface.CAMPAIGN_CREATIVES, own),
            JobOrigin(JobSurface.BRIEF_DESIGN, "$own?focus=design"),
            JobOrigin(JobSurface.MATRIX_DESIGN, own),
            JobOrigin(JobSurface.EDITOR_DESIGN, editor),
            JobOrigin(JobSurface.PICTURES_SHEET, "$own/generate?product=alpha&well=product", purpose = "product", well = "product"),
            JobOrigin(JobSurface.PICTURES_SHEET, "$own/generate?product=alpha&well=backdrop", purpose = "background", well = "backdrop"),
            JobOrigin(JobSurface.EDITOR_REPLACE, "$editor?layer=hero_1", layerId = "hero_1", purpose = "hero"),
            JobOrigin(JobSurface.EDITOR_ADD, editor, purpose = "product"),
            JobOrigin(JobSurface.EXPORT_PAGE, "$own/export")
        ).forEach { assertNull(problem(it), it.toString()) }
    }

    @Test
    fun `a path must be 1 to 512 characters, with no scheme, no double slash, no dots and a campaign of its own`() {
        val own = "/campaigns/$campaign"
        val exactly512 = own + "/" + "a".repeat(512 - own.length - 1)

        assertNull(problem(creatives(exactly512)), "512 characters is the longest")
        listOf(
            "",
            exactly512 + "a",
            "/campaigns/another-camp",
            "/campaigns/another-camp/alpha-camp",
            "/campaigns/alpha-campaign",
            "/campaigns/alpha-camp-two/brief",
            "/campaigns/",
            "/",
            "campaigns/alpha-camp",
            "https://example.com/campaigns/alpha-camp",
            "javascript:alert(1)",
            "//example.com/campaigns/alpha-camp",
            "/campaigns/alpha-camp//brief",
            "/campaigns/alpha-camp/../another-camp",
            "/campaigns/alpha-camp/a..b",
            "/campaigns/alpha-camp#top",
            "/campaigns/alpha-camp/a b",
            "/campaigns/alpha-camp/<script>",
            "/campaigns/alpha-camp\\brief"
        ).forEach { assertNotNull(problem(creatives(it)), "<$it>") }
    }

    @Test
    fun `a path holds no percent sign, neither an encoded dot segment nor an encoded separator nor a plain one`() {
        val own = "/campaigns/$campaign"

        listOf(
            "$own/%2e%2e/another-camp",
            "$own/%2E%2E/another-camp",
            "$own/.%2e/another-camp",
            "$own/a%2fb",
            "$own/a%2Fb",
            "$own/a%5cb",
            "$own?layer=a%3Ab",
            "$own/100%"
        ).forEach { assertNotNull(problem(creatives(it)), "<$it>") }
    }

    @Test
    fun `a replaced picture layer needs its layerId and no other surface may have one`() {
        val path = "/campaigns/$campaign/editor/alpha/square"

        assertNotNull(problem(JobOrigin(JobSurface.EDITOR_REPLACE, path, purpose = "hero")), "no layerId")
        assertNotNull(problem(JobOrigin(JobSurface.EDITOR_REPLACE, path, layerId = "", purpose = "hero")), "an empty layerId")
        assertNotNull(problem(JobOrigin(JobSurface.EDITOR_REPLACE, path, layerId = "a/b", purpose = "hero")), "a slash")
        assertNotNull(problem(JobOrigin(JobSurface.EDITOR_REPLACE, path, layerId = "a b", purpose = "hero")), "a space")
        assertNotNull(problem(JobOrigin(JobSurface.EDITOR_REPLACE, path, layerId = "a".repeat(101), purpose = "hero")), "101 characters")
        assertNull(problem(JobOrigin(JobSurface.EDITOR_REPLACE, path, layerId = "a".repeat(100), purpose = "hero")), "100 characters")
        assertNull(problem(JobOrigin(JobSurface.EDITOR_REPLACE, path, layerId = "a.b:c_d-e", purpose = "hero")))
        assertNotNull(problem(JobOrigin(JobSurface.EDITOR_ADD, path, layerId = "hero", purpose = "hero")), "editorAdd has none")
        assertNotNull(problem(JobOrigin(JobSurface.CAMPAIGN_CREATIVES, path, layerId = "hero")), "campaignCreatives has none")
    }

    @Test
    fun `a purpose is needed by the picture surfaces, refused elsewhere, and must be one of three`() {
        val own = "/campaigns/$campaign"

        assertNotNull(problem(JobOrigin(JobSurface.EDITOR_ADD, own)), "editorAdd without a purpose")
        assertNotNull(problem(JobOrigin(JobSurface.PICTURES_SHEET, own, well = "product")), "picturesSheet without a purpose")
        assertNotNull(problem(JobOrigin(JobSurface.CAMPAIGN_CREATIVES, own, purpose = "hero")), "campaignCreatives with a purpose")
        assertNotNull(problem(JobOrigin(JobSurface.EXPORT_PAGE, own, purpose = "product")), "exportPage with a purpose")
        assertNotNull(problem(JobOrigin(JobSurface.EDITOR_ADD, own, purpose = "logo")), "an unknown purpose")
        assertNotNull(problem(JobOrigin(JobSurface.EDITOR_ADD, own, purpose = "Hero")), "case counts")
        listOf("hero", "product", "background").forEach { assertNull(problem(JobOrigin(JobSurface.EDITOR_ADD, own, purpose = it)), it) }
    }

    @Test
    fun `a well is needed by the product pictures sheet, refused elsewhere, and must be product or backdrop`() {
        val own = "/campaigns/$campaign"

        assertNotNull(problem(JobOrigin(JobSurface.PICTURES_SHEET, own, purpose = "product")), "picturesSheet without a well")
        assertNotNull(problem(JobOrigin(JobSurface.EDITOR_ADD, own, purpose = "product", well = "product")), "editorAdd with a well")
        val replaceWithWell = JobOrigin(JobSurface.EDITOR_REPLACE, own, layerId = "l", purpose = "product", well = "product")
        assertNotNull(problem(replaceWithWell), "editorReplace with a well")
        assertNotNull(problem(JobOrigin(JobSurface.EXPORT_PAGE, own, well = "backdrop")), "exportPage with a well")
        assertNotNull(problem(sheet(own, "background")), "background is not a well")
        listOf("product", "backdrop").forEach { assertNull(problem(sheet(own, it)), it) }
    }
}
