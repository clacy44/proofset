package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.studio.export.model.ExportFormat
import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.export.model.ExportSkipped
import io.github.clacy44.creative.studio.keys.KEY_ONE
import io.github.clacy44.creative.studio.keys.assertNoPiece
import io.github.clacy44.creative.studio.keys.redactConfigured
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class ExportFinishedCleanTest {
    private val record = ExportRecord(
        id = "exp_0123456789ab",
        campaignId = "spring-tea",
        createdAt = "2026-12-11T10:00:00Z",
        format = ExportFormat.JPEG,
        items = emptyList(),
        zip = "spring-tea.zip",
        skipped = listOf(ExportSkipped("jasmine-green/story/en", "It was left out and said so with $KEY_ONE in it."))
    )

    @Test
    fun `a skipped reason that holds a secret leaves the machine without it once the summary is cleaned, and with it when it is not`() {
        val raw = exportFinished(record, sent = 0, held = 0).toJson()
        assertFailsWith<AssertionError>("control: the raw body holds the key") { assertNoPiece(raw, "the raw body", KEY_ONE) }

        val clean = exportFinished(record, sent = 0, held = 0) { redactConfigured(it, listOf(KEY_ONE)) }.toJson()

        assertNoPiece(clean, "the cleaned body", KEY_ONE)
        assertContains(clean, "jasmine-green/story/en")
        assertContains(clean, "It was left out and said so with")
    }
}
