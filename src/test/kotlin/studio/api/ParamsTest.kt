package io.github.clacy44.creative.studio.api

import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ParamsTest {
    private fun rejected(block: () -> Unit) {
        val e = assertFailsWith<ApiException> { block() }
        assertEquals(HttpStatusCode.BadRequest, e.status)
        assertEquals("bad_request", e.code)
    }

    @Test
    fun `slugs accept lowercase words joined by single hyphens`() {
        listOf("golden-mornings", "a", "hot-cake-mix", "story", "a1-b2", "x".repeat(64)).forEach { assertEquals(it, requireSlug("id", it)) }
    }

    @Test
    fun `slugs reject everything else, including Windows device names, and name the parameter`() {
        listOf(
            "",
            "Upper",
            "-a",
            "a-",
            "a--b",
            "a_b",
            "a b",
            "a.b",
            "../x",
            "a/b",
            "con",
            "nul",
            "prn",
            "aux",
            "com1",
            "lpt9",
            "x".repeat(65)
        )
            .forEach { rejected { requireSlug("campaignId", it) } }
        rejected { requireSlug("campaignId", null) }
        assertEquals(
            "The \"campaignId\" parameter is not valid.",
            assertFailsWith<ApiException> { requireSlug("campaignId", "Bad") }.message
        )
    }

    @Test
    fun `prefixed ids need the right prefix and twelve lowercase letters or digits`() {
        assertEquals("ast_k2m9q4x1c8p7", requireAssetId("ast_k2m9q4x1c8p7"))
        assertEquals("job_abcdefghij12", requireJobId("job_abcdefghij12"))
        assertEquals("exp_abcdefghij12", requireExportId("exp_abcdefghij12"))
        assertEquals("run_abcdefghij12", requireRunId("run_abcdefghij12"))
        rejected { requireAssetId("job_abcdefghij12") }
        rejected { requireAssetId("ast_short") }
        rejected { requireAssetId("ast_ABCDEFGHIJ12") }
        rejected { requireAssetId("ast_abcdefghij123") }
        rejected { requireAssetId("../ast_abcdefghij12") }
        rejected { requireAssetId(null) }
    }

    @Test
    fun `locales and layer ids follow the id rules`() {
        listOf("en", "es-MX", "zh-Hans-CN", "fil").forEach { assertEquals(it, requireLocale(it)) }
        listOf("e", "english", "es_MX", "es-", "en-US-x-y-z", "../en", "").forEach { rejected { requireLocale(it) } }
        listOf("headline", "orbit-disc", "Layer_1").forEach { assertEquals(it, requireLayerId(it)) }
        listOf("", "a b", "a/b", "x".repeat(65)).forEach { rejected { requireLayerId(it) } }
    }

    @Test
    fun `render scale is one of four values and defaults to 1`() {
        assertEquals(1.0, requireScale(null))
        assertEquals(0.25, requireScale("0.25"))
        assertEquals(0.5, requireScale("0.5"))
        assertEquals(1.0, requireScale("1"))
        assertEquals(2.0, requireScale("2.0"))
        listOf("3", "0", "-1", "abc", "0.3", "").forEach { rejected { requireScale(it) } }
    }
}
