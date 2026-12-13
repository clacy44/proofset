package io.github.clacy44.creative.studio.design.store

import io.github.clacy44.creative.studio.design.model.LayoutProofRecord
import io.github.clacy44.creative.studio.design.model.LayoutProofView
import io.github.clacy44.creative.studio.design.model.LayoutProvenance
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.LayoutSystemView
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.design.model.MadeLayoutView
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.Workspace
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir

/** What a stored layout says of who cast its system: nothing at all unless a cast was asked, as before the cast existed. */
class LayoutProvenanceStoredTest {
    @TempDir
    lateinit var dir: Path

    private fun layoutOf(id: String, cast: String?, castReason: String? = null, arrangementNote: String? = null) = MadeLayout(
        id = id,
        name = "A test name",
        idea = "A test idea",
        status = LayoutStatus.CANDIDATE,
        plan = JsonObject(emptyMap()),
        source = LayoutSource.MODEL,
        provenance = LayoutProvenance(
            provider = "gemini",
            model = "a-model",
            promptVersion = 20,
            jobId = "job-1",
            campaignId = "a-campaign",
            brandId = "a-brand",
            attempts = 1,
            createdAt = "2026-12-11T00:00:00Z",
            path = "directed",
            cast = cast,
            castReason = castReason,
            arrangementNote = arrangementNote
        ),
        proof = LayoutProofRecord(sizes = 1, locales = 1, builds = 1, dropped = 0, squeezed = 0)
    )

    private fun storedProvenance(workspace: Workspace, id: String): JsonObject {
        val text = Files.readString(workspace.root.resolve("layouts").resolve("$id.json"))

        return studioJson.parseToJsonElement(text).jsonObject.getValue("provenance").jsonObject
    }

    @Test
    fun `a layout saved with no cast has no cast key in its file, and one saved with a cast has it`() {
        val workspace = Workspace(dir.resolve("workspace"))
        val store = LayoutStore(workspace)
        val plain = store.newId()
        store.write(layoutOf(plain, cast = null))
        val cast = store.newId()
        store.write(layoutOf(cast, cast = "model"))

        val without = storedProvenance(workspace, plain)

        assertFalse("cast" in without.keys, without.keys.toString())
        assertFalse("cast" in Files.readString(workspace.root.resolve("layouts").resolve("$plain.json")))
        assertTrue("path" in without.keys, "the keys that were there before are still written")
        assertEquals("model", storedProvenance(workspace, cast).getValue("cast").jsonPrimitive.content)
    }

    @Test
    fun `the model's reason is written only when there is one, and a file with no reason is read`() {
        val workspace = Workspace(dir.resolve("workspace"))
        val store = LayoutStore(workspace)
        val studio = store.newId()
        store.write(layoutOf(studio, cast = "studio"))
        val model = store.newId()
        store.write(layoutOf(model, cast = "model", castReason = "Flame energy on a steep cut."))

        val chosenByStudio = storedProvenance(workspace, studio)

        assertEquals("studio", chosenByStudio.getValue("cast").jsonPrimitive.content)
        assertFalse("castReason" in chosenByStudio.keys, "no reason is written for a place the studio chose")
        assertEquals("Flame energy on a steep cut.", storedProvenance(workspace, model).getValue("castReason").jsonPrimitive.content)

        val old = studioJson.encodeToString(MadeLayout.serializer(), layoutOf("made-abcd1234", cast = "model"))
        assertFalse("castReason" in old)
        assertNull(studioJson.decodeFromString(MadeLayout.serializer(), old).provenance.castReason)
    }

    @Test
    fun `the view of a made layout sends nothing for a cast, a reason or a system that it has not`() {
        val view = MadeLayoutView(
            id = "made-abcd1234",
            name = "A test name",
            idea = "A test idea",
            status = LayoutStatus.CANDIDATE,
            source = LayoutSource.MODEL,
            campaignId = "a-campaign",
            createdAt = "2026-12-11T00:00:00Z",
            attempts = 1,
            proof = LayoutProofView(sizes = 1, notes = emptyList())
        )
        val bare = studioJson.parseToJsonElement(studioJson.encodeToString(MadeLayoutView.serializer(), view)).jsonObject
        val full = studioJson.parseToJsonElement(
            studioJson.encodeToString(
                MadeLayoutView.serializer(),
                view.copy(cast = "model", castReason = "Loud.", system = LayoutSystemView("bold", mapOf("skeleton" to "a split with a straight edge")))
            )
        ).jsonObject

        assertEquals(emptySet(), bare.keys.intersect(setOf("cast", "castReason", "system")))
        assertEquals("model", full.getValue("cast").jsonPrimitive.content)
        assertEquals("Loud.", full.getValue("castReason").jsonPrimitive.content)
        assertEquals("bold", full.getValue("system").jsonObject.getValue("style").jsonPrimitive.content)
        assertEquals(
            "a split with a straight edge",
            full.getValue("system").jsonObject.getValue("cell").jsonObject.getValue("skeleton").jsonPrimitive.content
        )
    }

    @Test
    fun `the sentence for a card is written only when there is one, and a file written before it is read with none`() {
        val workspace = Workspace(dir.resolve("workspace"))
        val store = LayoutStore(workspace)
        val plain = store.newId()
        store.write(layoutOf(plain, cast = "model"))
        val alike = store.newId()
        val sentence = "Warm Arc has the same arrangement as Deep Scrim at 10 of the 17 sizes: the photograph and the words stand in the same places there."
        store.write(layoutOf(alike, cast = "model", arrangementNote = sentence))

        assertFalse("arrangementNote" in storedProvenance(workspace, plain).keys, "a design that is not alike has no key")
        assertEquals(sentence, storedProvenance(workspace, alike).getValue("arrangementNote").jsonPrimitive.content)

        val old = studioJson.encodeToString(MadeLayout.serializer(), layoutOf("made-abcd1234", cast = "model"))

        assertFalse("arrangementNote" in old)
        assertNull(studioJson.decodeFromString(MadeLayout.serializer(), old).provenance.arrangementNote)
        val written = studioJson.encodeToString(MadeLayout.serializer(), layoutOf(alike, cast = "model", arrangementNote = sentence))

        assertEquals(sentence, studioJson.decodeFromString(MadeLayout.serializer(), written).provenance.arrangementNote)
    }

    @Test
    fun `the view of a made layout sends the sentence for its card when it has one and no key when it has not`() {
        val view = MadeLayoutView(
            id = "made-abcd1234",
            name = "A test name",
            idea = "A test idea",
            status = LayoutStatus.CANDIDATE,
            source = LayoutSource.MODEL,
            campaignId = "a-campaign",
            createdAt = "2026-12-11T00:00:00Z",
            attempts = 1,
            proof = LayoutProofView(sizes = 1, notes = emptyList())
        )
        val bare = studioJson.parseToJsonElement(studioJson.encodeToString(MadeLayoutView.serializer(), view)).jsonObject
        val told = studioJson.parseToJsonElement(
            studioJson.encodeToString(MadeLayoutView.serializer(), view.copy(arrangementNote = "A has the same arrangement as B at 9 of the 17 sizes: the photograph and the words stand in the same places there."))
        ).jsonObject

        assertFalse("arrangementNote" in bare.keys)
        assertEquals(
            "A has the same arrangement as B at 9 of the 17 sizes: the photograph and the words stand in the same places there.",
            told.getValue("arrangementNote").jsonPrimitive.content
        )
    }

    @Test
    fun `a layout file written before the cast existed is read, and has no cast`() {
        val old = studioJson.encodeToString(MadeLayout.serializer(), layoutOf("made-abcd1234", cast = null))

        assertFalse("cast" in old)
        assertNull(studioJson.decodeFromString(MadeLayout.serializer(), old).provenance.cast)
    }
}
