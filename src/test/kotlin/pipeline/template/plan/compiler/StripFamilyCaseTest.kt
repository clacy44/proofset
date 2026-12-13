package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.STRIP_FAMILY_NOTE
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The headline of a strip is in the type set's case where the words fit in it, and in the family's own type, as before the strip took the
 * set's case, where they do not (the longest copy the interface allows at 320x50 on the diagonal and the orbit): the build says so.
 */
class StripFamilyCaseTest {
    private val brand = exampleBrands.first()
    private val formats = builtInFormats()
    private val mobile = formats.first { it.id == "mobile-banner" }
    private val leaderboard = formats.first { it.id == "large-leaderboard" }

    private fun built(family: String, typeSet: TypeSet, format: Format, limit: Boolean): Pair<TextTransform, String?> {
        val template = compiled(checkNotNull(builtInPlan(family)).copy(typeSet = typeSet))
        val content = brand.content(brand.products[0], "en").let { if (limit) limitCopy(it) else it }
        val result = buildDocument(template, format, content, brand.tokens, exampleFonts)
        val document = (result as? BuildResult.Built)?.document ?: error("$family ${format.id} does not build: ${(result as BuildResult.Failed).failure.reason}")
        val headline = document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }

        return headline.transform to document.origin?.stripNote
    }

    @Test
    fun `words that fit in the set's case are set in it, and the build says nothing`() {
        val (case, note) = built("diagonal", TypeSet.POSTER, leaderboard, limit = false)

        assertEquals(TextTransform.UPPERCASE, case)
        assertNull(note)
    }

    @Test
    fun `the longest copy at 320x50 on the diagonal and the orbit is set in the family's case, and the build says so`() {
        for (family in listOf("diagonal", "orbit")) {
            val (case, note) = built(family, TypeSet.POSTER, mobile, limit = true)

            assertNotEquals(TextTransform.UPPERCASE, case, family)
            assertEquals(STRIP_FAMILY_NOTE, note, family)
        }
    }

    @Test
    fun `a template with no type set carries no family type, and the strip's note is never written for it`() {
        val (_, note) = built("diagonal", TypeSet.CLASSIC, mobile, limit = true)

        assertNull(note)
        assertTrue(compiled(checkNotNull(builtInPlan("diagonal"))).layouts.values.flatMap { it.stacks }.flatMap { it.items }.all { it.familyType == null })
    }
}
