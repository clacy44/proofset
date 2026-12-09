package io.github.clacy44.creative.pipeline.document

import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * mergeRebuild for a document that another design made than the saved one was (a switch), and for the same design (not
 * one).
 */
class SwitchRebuildTest {
    private val artboard = Artboard(1080, 1080, null, Insets(0.0, 0.0, 0.0, 0.0))

    private fun origin(templateId: String) = Origin(templateId, "social-square", "p", "en")

    private fun shape(slot: String, x: Double = 0.0, fill: String = "#112233", groupId: String? = null) = Layer.Shape(
        id = slot,
        name = slot,
        slot = slot,
        groupId = groupId,
        x = x,
        y = 0.0,
        width = 100.0,
        height = 100.0,
        shape = ShapeKind.ELLIPSE,
        fill = Fill.Solid(fill)
    )

    private fun hero(x: Double = 0.0, asset: String = "assets/first") = Layer.Image(
        id = "hero",
        name = "hero",
        slot = "hero",
        x = x,
        y = 0.0,
        width = 300.0,
        height = 300.0,
        asset = asset
    )

    private fun headline(x: Double = 0.0, text: String = "Words", groupId: String? = null) = Layer.Text(
        id = "headline",
        name = "headline",
        slot = "headline",
        groupId = groupId,
        x = x,
        y = 500.0,
        width = 400.0,
        height = 100.0,
        text = text,
        font = FontRef("Inter", 800),
        fontSize = 40.0,
        color = "#000000"
    )

    private fun badge() = Layer.Badge(
        id = "badge",
        name = "badge",
        slot = "badge",
        x = 900.0,
        y = 0.0,
        width = 100.0,
        height = 100.0,
        shape = BadgeShape.CIRCLE,
        lines = listOf("NEW"),
        font = FontRef("Inter", 800),
        fontSize = 20.0,
        textColor = "#FFFFFF",
        fill = Fill.Solid("#FF0000")
    )

    private fun own(id: String, groupId: String? = null) = Layer.Shape(
        id = id,
        name = id,
        groupId = groupId,
        x = 10.0,
        y = 10.0,
        width = 20.0,
        height = 20.0,
        shape = ShapeKind.RECT,
        fill = Fill.Solid("#FF00FF")
    )

    private fun group(id: String) = Layer.Group(id = id, name = id, x = 0.0, y = 0.0, width = 100.0, height = 100.0)

    private fun document(templateId: String, vararg layers: Layer, removed: Set<String> = emptySet()) =
        CreativeDocument(
            artboard = artboard,
            layers = layers.toList(),
            origin = origin(templateId),
            removedSlots = removed,
            revision = 4
        )

    /** One design: the panels under the picture. */
    private fun under(templateId: String = "design-a") = document(
        templateId,
        shape("background"),
        shape("panel-1"),
        shape("panel-2"),
        hero(),
        headline(),
        badge()
    )

    /** Another design: panel-2 over the picture, the headline moved and other colors. */
    private fun over(templateId: String = "design-b") = document(
        templateId,
        shape("background", fill = "#AAAAAA"),
        shape("panel-1", x = 50.0),
        hero(x = 60.0, asset = "assets/made"),
        shape("panel-2", x = 70.0),
        headline(x = 90.0, text = "Fresh"),
        badge()
    )

    private fun CreativeDocument.ids() = layers.map { it.id }

    private fun CreativeDocument.layer(id: String) = layers.first { it.id == id }

    private fun CreativeDocument.with(id: String, change: (Layer) -> Layer) = copy(layers = layers.map { if (it.id == id) change(it) else it })

    private fun Layer.asText(): Layer.Text = this as Layer.Text

    private fun assertValid(document: CreativeDocument) = assertEquals(emptyList(), validateDocument(document))

    @Test
    fun `a switch gives the stacking of the fresh document and the same design keeps the stacking of the saved one`() {
        val current = under()
        assertEquals(listOf("background", "panel-1", "panel-2", "hero", "headline", "badge"), current.ids())
        val switched = mergeRebuild(over(), current)
        assertEquals(
            listOf("background", "panel-1", "hero", "panel-2", "headline", "badge"),
            switched.ids(),
            "panel-2 is over the picture in the new design"
        )
        assertValid(switched)
        assertEquals(over().origin, switched.origin)
        assertEquals(4, switched.revision)
        // The same design (the same templateId) remade with another stacking: today's merge, the saved order stays.
        val same = mergeRebuild(over("design-a"), current)
        assertEquals(current.ids(), same.ids())
        assertValid(same)
    }

    @Test
    fun `a document without an origin on either side is not a switch`() {
        val noOrigin = under().copy(origin = null)
        assertEquals(noOrigin.ids(), mergeRebuild(over(), noOrigin).ids())
        assertEquals(under().ids(), mergeRebuild(over().copy(origin = null), under()).ids())
    }

    @Test
    fun `a hand-moved headline keeps its words but not its position on a switch, and keeps both when all is asked for`() {
        val moved = under().with("headline") { (it as Layer.Text).copy(x = 333.0, text = "My own words", overrides = setOf("x", "text")) }
        val switched = mergeRebuild(over(), moved)
        assertEquals("My own words", switched.layer("headline").asText().text)
        assertEquals(90.0, switched.layer("headline").asText().x, 1e-9, "the position of the new design")
        assertEquals(
            setOf("text"),
            switched.layer("headline").overrides,
            "only the content stays recorded as overridden"
        )
        assertValid(switched)

        val all = mergeRebuild(over(), moved, keepAll = true)
        assertEquals(333.0, all.layer("headline").asText().x, 1e-9)
        assertEquals(setOf("x", "text"), all.layer("headline").overrides)
        assertEquals(
            listOf("background", "panel-1", "hero", "panel-2", "headline", "badge"),
            all.ids(),
            "keeping every property still takes the fresh order"
        )
        assertValid(all)

        // The same design keeps both, as before.
        val same = mergeRebuild(over("design-a"), moved)
        assertEquals(333.0, same.layer("headline").asText().x, 1e-9)
        assertEquals(setOf("x", "text"), same.layer("headline").overrides)
    }

    @Test
    fun `a picture and the other content overrides carry over a switch, a position of the picture does not, and a slot that changed type takes the fresh layer`() {
        val edited = under().with("hero") { (it as Layer.Image).copy(x = 12.0, asset = "assets/mine", overrides = setOf("x", "asset")) }
            .with("badge") { (it as Layer.Badge).copy(lines = listOf("SALE"), overrides = setOf("lines")) }
            .with("panel-1") { (it as Layer.Shape).copy(x = 5.0, overrides = setOf("x")) }
        val switched = mergeRebuild(over(), edited)
        assertEquals("assets/mine", (switched.layer("hero") as Layer.Image).asset)
        assertEquals(60.0, switched.layer("hero").x, 1e-9)
        assertEquals(listOf("SALE"), (switched.layer("badge") as Layer.Badge).lines)
        assertEquals(50.0, switched.layer("panel-1").x, 1e-9)
        assertEquals(emptySet(), switched.layer("panel-1").overrides)
        assertValid(switched)

        val retyped = over().copy(layers = over().layers.map { if (it.id == "panel-2") hero().copy(id = "panel-2", name = "panel-2", slot = "panel-2") else it })
        assertEquals(retyped.layer("panel-2"), mergeRebuild(retyped, edited.with("panel-2") { (it as Layer.Shape).copy(x = 9.0, overrides = setOf("x")) }).layer("panel-2"))
    }

    @Test
    fun `a layer of the person goes directly above the slot layer that was below it, or above the background, and keeps its order among its neighbors`() {
        val first = own("sticker-1")
        val second = own("sticker-2")
        val third = own("sticker-3")
        val bottom = own("under-everything")
        val current = document(
            "design-a",
            bottom,
            shape("background"),
            shape("panel-1"),
            first,
            shape("panel-2"),
            hero(),
            second,
            third,
            headline(),
            badge()
        )
        assertValid(current)
        val switched = mergeRebuild(over(), current)
        assertEquals(
            listOf(
                "background",
                "under-everything",
                "panel-1",
                "sticker-1",
                "hero",
                "sticker-2",
                "sticker-3",
                "panel-2",
                "headline",
                "badge"
            ),
            switched.ids(),
            "sticker-1 stays above panel-1, the two above the picture follow the picture, and the one under everything goes above the background"
        )
        assertEquals(own("sticker-1"), switched.layer("sticker-1"))
        assertValid(switched)
    }

    @Test
    fun `a layer of the person above the picture follows the picture into its new place`() {
        val sticker = own("sticker")
        val current = document(
            "design-a",
            shape("background"),
            shape("panel-1"),
            shape("panel-2"),
            hero(),
            sticker,
            headline(),
            badge()
        )
        val switched = mergeRebuild(over(), current)
        assertEquals(listOf("background", "panel-1", "hero", "sticker", "panel-2", "headline", "badge"), switched.ids())
        assertEquals(sticker, switched.layer("sticker"))
        assertValid(switched)
    }

    @Test
    fun `a layer of the person with no slot layer of the new design below it goes just above the background, or first when there is no background`() {
        val current = document("design-a", own("low"), hero(), shape("old-sun"), own("mine"), shape("panel-2"))
        assertValid(current)
        val switched = mergeRebuild(over(), current)
        assertEquals(
            listOf("background", "low", "panel-1", "hero", "mine", "panel-2", "headline", "badge"),
            switched.ids(),
            "mine follows the picture: old-sun is not in the new design"
        )
        assertValid(switched)
        val without = over().let { it.copy(layers = it.layers.filter { layer -> layer.id != "background" }) }
        val noBackground = mergeRebuild(without, current)
        assertEquals(listOf("low", "panel-1", "hero", "mine", "panel-2", "headline", "badge"), noBackground.ids())
        assertValid(noBackground)
    }

    @Test
    fun `a group of the person's own layers survives a switch whole, above the slot layer it was above`() {
        val current = document(
            "design-a",
            shape("background"),
            shape("panel-1"),
            shape("panel-2"),
            hero(),
            group("grp"),
            own("a", "grp"),
            own("b", "grp"),
            headline(),
            badge()
        )
        assertValid(current)
        val switched = mergeRebuild(over(), current)
        assertEquals(
            listOf("background", "panel-1", "hero", "grp", "a", "b", "panel-2", "headline", "badge"),
            switched.ids()
        )
        assertValid(switched)
    }

    @Test
    fun `a group that holds a slot layer stays whole when the new order keeps its slot layers together, with its own layers after them`() {
        val current = document(
            "design-a",
            shape("background"),
            shape("panel-1"),
            shape("panel-2"),
            hero(),
            group("grp"),
            headline(groupId = "grp"),
            own("note", "grp"),
            badge()
        )
        assertValid(current)
        val switched = mergeRebuild(over(), current)
        assertEquals(
            listOf("background", "panel-1", "hero", "panel-2", "grp", "headline", "note", "badge"),
            switched.ids()
        )
        assertEquals("grp", switched.layer("headline").groupId)
        assertEquals("grp", switched.layer("note").groupId)
        assertValid(switched)
    }

    @Test
    fun `a slot layer leaves its group when the new order puts another slot layer between the group's slot layers, and a group left with no member goes`() {
        // hero and headline are together in the saved document; in the new one panel-2 is between them.
        val current = document(
            "design-a",
            shape("background"),
            shape("panel-1"),
            shape("panel-2"),
            group("grp"),
            hero().copy(groupId = "grp"),
            headline(groupId = "grp"),
            badge()
        )
        assertValid(current)
        val switched = mergeRebuild(over(), current)
        assertEquals(
            listOf("background", "panel-1", "hero", "panel-2", "headline", "badge"),
            switched.ids(),
            "the group had nothing else in it, so it is gone"
        )
        assertNull(switched.layer("hero").groupId)
        assertNull(switched.layer("headline").groupId)
        assertValid(switched)

        // With a layer of the person in it the group stays, with that layer alone, where the group was.
        val withNote = document(
            "design-a",
            shape("background"),
            shape("panel-1"),
            shape("panel-2"),
            group("grp"),
            hero().copy(groupId = "grp"),
            headline(groupId = "grp"),
            own("note", "grp"),
            badge()
        )
        assertValid(withNote)
        val kept = mergeRebuild(over(), withNote)
        assertEquals(
            listOf("background", "panel-1", "hero", "panel-2", "grp", "note", "headline", "badge"),
            kept.ids(),
            "the group goes above panel-2, which was below it"
        )
        assertNull(kept.layer("hero").groupId)
        assertEquals("grp", kept.layer("note").groupId)
        assertValid(kept)
    }

    @Test
    fun `a group whose only slot layer the new design dropped is gone, and a group of the person's own layers beside it stays`() {
        val current = document(
            "design-a",
            shape("background"),
            shape("panel-1"),
            group("g1"),
            shape("old-sun", groupId = "g1"),
            group("g2"),
            own("keeper", "g2"),
            shape("panel-2"),
            hero(),
            headline(),
            badge()
        )
        assertValid(current)
        val switched = mergeRebuild(over(), current)
        assertTrue("g1" !in switched.ids())
        assertTrue("old-sun" !in switched.ids(), "the new design has no old-sun")
        assertEquals(
            listOf("background", "panel-1", "g2", "keeper", "hero", "panel-2", "headline", "badge"),
            switched.ids()
        )
        assertEquals("g2", switched.layer("keeper").groupId)
        assertValid(switched)
    }

    @Test
    fun `a removed badge stays removed on a switch and a removed panel comes back`() {
        val removed = under().let { it.copy(layers = it.layers.filter { layer -> layer.id != "badge" && layer.id != "panel-2" }, removedSlots = setOf("badge", "panel-2")) }
        val switched = mergeRebuild(over(), removed)
        assertFalse("badge" in switched.ids(), "a badge is the person's to remove")
        assertTrue("panel-2" in switched.ids(), "decoration belongs to the design")
        assertEquals(setOf("badge"), switched.removedSlots, "the panel that came back is no longer a removed slot")
        assertEquals(over().layer("panel-2"), switched.layer("panel-2"))
        assertEquals(listOf("background", "panel-1", "hero", "panel-2", "headline"), switched.ids())
        assertValid(switched)

        // The same design: nothing comes back, as before.
        val same = mergeRebuild(over("design-a"), removed)
        assertEquals(setOf("badge", "panel-2"), same.removedSlots)
        assertFalse("panel-2" in same.ids())
    }

    @Test
    fun `a layer of the person whose id the new design takes for a slot layer is renamed and the group that holds it follows`() {
        val clash = own("panel-3")
        val current = document(
            "design-a",
            shape("background"),
            shape("panel-1"),
            group("grp"),
            clash.copy(groupId = "grp"),
            hero(),
            headline(),
            badge()
        )
        assertValid(current)
        val fresh = over().let { it.copy(layers = it.layers + shape("panel-3")) }
        val switched = mergeRebuild(fresh, current)
        assertValid(switched)
        assertEquals(1, switched.layers.count { it.id == "panel-3" })
        assertEquals("panel-3", switched.layers.first { it.id == "panel-3" }.slot)
        assertEquals("panel-3-2", switched.layers.first { it.slot == null && it !is Layer.Group }.id)
    }

    @Test
    fun `a layer of the person inside a group stays under the slot layer of the group that was above it`() {
        val current = document(
            "design-a",
            shape("background"),
            shape("panel-1"),
            shape("panel-2"),
            hero(),
            group("grp"),
            own("rect", "grp"),
            headline(groupId = "grp"),
            badge()
        )
        assertValid(current)
        val switched = mergeRebuild(over(), current)
        assertEquals(
            listOf("background", "panel-1", "hero", "panel-2", "grp", "rect", "headline", "badge"),
            switched.ids(),
            "the box is still under the words"
        )
        assertEquals("grp", switched.layer("rect").groupId)
        assertEquals("grp", switched.layer("headline").groupId)
        assertValid(switched)
    }

    @Test
    fun `a slot layer the person hid stays hidden on a switch, and a hidden panel comes back with the design`() {
        val hidden = under()
            .with("headline") { (it as Layer.Text).copy(visible = false, x = 5.0, overrides = setOf("visible", "x")) }
            .with("panel-1") { (it as Layer.Shape).copy(visible = false, overrides = setOf("visible")) }
        val switched = mergeRebuild(over(), hidden)
        assertFalse(switched.layer("headline").visible)
        assertEquals(90.0, switched.layer("headline").asText().x, 1e-9, "the position is the new design's")
        assertEquals(setOf("visible"), switched.layer("headline").overrides)
        assertTrue(switched.layer("panel-1").visible, "decoration follows the design")
        assertEquals(emptySet(), switched.layer("panel-1").overrides)
        assertValid(switched)
    }

    @Test
    fun `keeping every override on a switch keeps the other hand edits and takes the fresh order`() {
        val moved = under()
            .with("headline") { (it as Layer.Text).copy(x = 333.0, overrides = setOf("x")) }
            .with("badge") { (it as Layer.Badge).copy(fill = Fill.Solid("#00FF00"), overrides = setOf("fill")) }
        val reset = moved.with("badge") { (it as Layer.Badge).copy(overrides = emptySet()) }
        val merged = mergeRebuild(over(), reset, keepAll = true)
        assertEquals(333.0, merged.layer("headline").asText().x, 1e-9)
        assertEquals(
            Fill.Solid("#FF0000"),
            (merged.layer("badge") as Layer.Badge).fill,
            "the badge color is the design's once its override is cleared"
        )
        assertEquals(listOf("background", "panel-1", "hero", "panel-2", "headline", "badge"), merged.ids())
        assertValid(merged)
    }
}
