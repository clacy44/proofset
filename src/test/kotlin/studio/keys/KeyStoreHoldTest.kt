package io.github.clacy44.creative.studio.keys

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class KeyStoreHoldTest {
    @TempDir
    lateinit var dir: Path

    private fun store() = KeyStore(KeyFile(dir.resolve(".env")), emptyMap(), null)

    @Test
    fun `a held value is kept with the provider keys, once, and a blank one is not held`() {
        val store = store()
        assertTrue(store.held().isEmpty())

        store.hold("a-secret-that-is-not-a-provider-key")
        store.hold("a-secret-that-is-not-a-provider-key")
        store.hold("   ")
        store.hold("")

        assertEquals(listOf("a-secret-that-is-not-a-provider-key"), store.held())
        assertFalse(store.current().containsValue("a-secret-that-is-not-a-provider-key"), "holding is not a setting")
    }
}
