package io.github.clacy44.creative.pipeline.document

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OverridesTest {
    private val format = builtInFormats().first { it.id == "social-square" }
    private val brand: ExampleBrand = migasol
    private val product = brand.products[0]

    private fun build(
        template: String,
        headline: String = "Good mornings start here",
        subheadline: String? = null
    ): CreativeDocument {
        val base = brand.content(product, "en")
        val content = base.copy(headline = headline, subheadline = subheadline ?: base.subheadline)
        return (buildDocument(builtInTemplate(template)!!, format, content, brand.tokens, exampleFonts) as BuildResult.Built).document
    }

    private fun CreativeDocument.layer(id: String) = layers.first { it.id == id }

    private fun CreativeDocument.map(id: String, change: (Layer) -> Layer) = copy(layers = layers.map { if (it.id == id) change(it) else it })

    private fun Layer.Text.moved(dx: Double) = copy(x = x + dx)

    @Test
    fun `a save records every changed top-level property of a slot layer, once, as an override`() {
        val old = build("arch")
        val edited = old.map("headline") { (it as Layer.Text).copy(x = it.x + 10, color = "#FF0000", name = "Renamed", locked = true) }
        val tracked = trackOverrides(old, edited)
        assertEquals(setOf("x", "color"), tracked.layer("headline").overrides, "name and locked never count")
        // A nested object counts as one name.
        val cropped = old.map("hero") { (it as Layer.Image).copy(crop = Crop(0.4, 0.6, 1.5)) }
        assertEquals(setOf("crop"), trackOverrides(old, cropped).layer("hero").overrides)
        // Nothing changed, nothing recorded; recorded overrides are kept by the next save.
        assertEquals(emptySet(), trackOverrides(old, old).layer("headline").overrides)
        val again = trackOverrides(tracked, tracked.map("headline") { (it as Layer.Text).copy(overrides = emptySet()) })
        assertEquals(setOf("x", "color"), again.layer("headline").overrides)
    }

    @Test
    fun `a moved headline survives a copy change and the rest of the layout follows the template`() {
        val original = build("arch")
        val moved = trackOverrides(original, original.map("headline") { (it as Layer.Text).moved(40.0) })
        val fresh = build("arch", headline = "Dale un toque dorado a tus mañanas")
        val merged = mergeRebuild(fresh, moved)
        val headline = merged.layer("headline") as Layer.Text
        assertEquals((original.layer("headline") as Layer.Text).x + 40.0, headline.x, 1e-9)
        assertEquals(
            "Dale un toque dorado a tus mañanas",
            headline.text,
            "text is not overridden, so the new copy shows"
        )
        assertEquals((fresh.layer("headline") as Layer.Text).y, headline.y, 1e-9)
        assertEquals(setOf("x"), headline.overrides)
        assertEquals(fresh.layer("cta"), merged.layer("cta"))
        assertEquals(validateDocument(merged), emptyList())
    }

    @Test
    fun `an edited text stays while the campaign copy changes and returns after a reset`() {
        val original = build("arch")
        val edited = trackOverrides(
            original,
            original.map("headline") { (it as Layer.Text).copy(text = "My own words") }
        )
        assertEquals(setOf("text"), edited.layer("headline").overrides)
        val fresh = build("arch", headline = "New campaign headline")
        val kept = mergeRebuild(fresh, edited)
        assertEquals("My own words", (kept.layer("headline") as Layer.Text).text)
        // Use campaign copy: the reset takes "text" out of the overrides, and the next rebuild brings the campaign text
        // back.
        val reset = kept.map("headline") { it as Layer.Text; it.copyWithOverrides(it.overrides - "text") }
        assertEquals("New campaign headline", (mergeRebuild(fresh, reset).layer("headline") as Layer.Text).text)
    }

    private fun Layer.Text.copyWithOverrides(overrides: Set<String>) = copy(overrides = overrides)

    @Test
    fun `a deleted slot stays deleted across rebuilds until it is restored`() {
        val original = build("arch")
        assertTrue(original.layers.any { it.id == "badge" })
        val without = trackOverrides(original, original.copy(layers = original.layers.filter { it.id != "badge" }))
        assertEquals(setOf("badge"), without.removedSlots)
        val rebuilt = mergeRebuild(build("arch", headline = "Another headline"), without)
        assertFalse(rebuilt.layers.any { it.id == "badge" }, "the badge must not come back by itself")
        assertEquals(setOf("badge"), rebuilt.removedSlots)
        val restored = mergeRebuild(build("arch"), without.copy(removedSlots = emptySet()))
        assertTrue(restored.layers.any { it.id == "badge" })
        assertEquals(
            build("arch").layers.map { it.id },
            restored.layers.map { it.id },
            "the badge returns above the layer that precedes it"
        )
    }

    @Test
    fun `a layer the user added keeps its place and content through a rebuild`() {
        val original = build("arch")
        val sticker = Layer.Shape(
            id = "sticker",
            name = "Sticker",
            x = 10.0,
            y = 20.0,
            width = 30.0,
            height = 40.0,
            shape = ShapeKind.ELLIPSE,
            fill = Fill.Solid("#FF00FF")
        )
        val index = original.layers.indexOfFirst { it.id == "headline" } + 1
        val current = original.copy(layers = original.layers.toMutableList().also { it.add(index, sticker) })
        val merged = mergeRebuild(build("arch", headline = "Different words"), current)
        assertEquals(sticker, merged.layer("sticker"))
        assertEquals(current.layers.map { it.id }, merged.layers.map { it.id })
    }

    @Test
    fun `a template change swaps the decoration and keeps overridden copy`() {
        val arch = build("arch")
        val edited = trackOverrides(
            arch,
            arch.map("headline") { (it as Layer.Text).copy(text = "Hand-written headline") }
        )
        val orbit = build("orbit")
        val merged = mergeRebuild(orbit, edited)
        assertEquals(
            orbit.layers.map { it.id },
            merged.layers.map { it.id },
            "the arch's sun and halo are gone, the orbit's ring and disc are in"
        )
        assertTrue(merged.layers.none { it.id == "sun" || it.id == "sun-halo" })
        assertEquals("Hand-written headline", (merged.layer("headline") as Layer.Text).text)
        assertEquals(
            (orbit.layer("headline") as Layer.Text).fontSize,
            (merged.layer("headline") as Layer.Text).fontSize,
            1e-9
        )
        assertEquals(orbit.origin, merged.origin)
        assertEquals(validateDocument(merged), emptyList())
    }

    @Test
    fun `rebuilding with nothing edited gives the fresh document with the current revision`() {
        val current = build("arch").copy(revision = 7)
        val merged = mergeRebuild(build("arch"), current)
        assertEquals(build("arch").copy(revision = 7), merged)
    }

    @Test
    fun `a slot layer inserted after a grouped layer goes after the whole group`() {
        val original = build("arch")
        val headline = original.layer("headline") as Layer.Text
        val sticker = Layer.Shape(
            id = "sticker",
            name = "Sticker",
            groupId = "grp",
            x = 10.0,
            y = 20.0,
            width = 30.0,
            height = 40.0,
            shape = ShapeKind.ELLIPSE,
            fill = Fill.Solid("#FF00FF")
        )
        val group = Layer.Group(
            id = "grp",
            name = "Group",
            x = headline.x,
            y = headline.y,
            width = headline.width,
            height = headline.height
        )
        val layers = original.layers.filter { it.id != "subheadline" }.toMutableList()
        val at = layers.indexOfFirst { it.id == "headline" }
        layers[at] = headline.copy(groupId = "grp")
        layers.add(at, group)
        layers.add(at + 2, sticker)
        val current = original.copy(layers = layers)
        assertEquals(emptyList(), validateDocument(current))
        val merged = mergeRebuild(original, current)
        assertEquals(emptyList(), validateDocument(merged))
        val ids = merged.layers.map { it.id }
        assertEquals(
            listOf("grp", "headline", "sticker", "subheadline"),
            ids.subList(ids.indexOf("grp"), ids.indexOf("grp") + 4)
        )
    }
}
