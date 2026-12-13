package io.github.clacy44.creative.studio

import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.workspace.S3_BUCKET_SETTING
import io.github.clacy44.creative.studio.workspace.S3_PREFIX_SETTING
import io.github.clacy44.creative.studio.workspace.openWorkspace
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.jupiter.api.io.TempDir

/** What openStudio hands the workspace as settings, with and without localOnly. No network and no AWS client. */
class OpenStudioTest {
    @TempDir
    lateinit var dir: Path

    private val start = mapOf(S3_BUCKET_SETTING to "my-bucket", S3_PREFIX_SETTING to "proofset", "GEMINI_API_KEY" to "a-key")

    @Test
    fun `a named bucket is ignored under localOnly and the other settings stay`() {
        val settings = settingsFor(start, localOnly = true)
        val root = dir.resolve("ws")
        val workspace = openWorkspace(root, settings, openStore = { error("no store may be made") })

        assertNull(workspace.mirror)
        assertEquals(root, workspace.root)
        assertEquals(mapOf("GEMINI_API_KEY" to "a-key"), settings)
    }

    @Test
    fun `a named bucket is honored without localOnly`() {
        val opened = mutableListOf<String>()
        val workspace = openWorkspace(
            dir.resolve("ws"),
            settingsFor(start, localOnly = false),
            openStore = { bucket ->
                opened += bucket
                MemoryObjectStore()
            }
        )

        assertNotNull(workspace.mirror)
        assertEquals(listOf("my-bucket"), opened)
        assertEquals(start, settingsFor(start, localOnly = false))
    }
}
