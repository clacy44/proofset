package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.studio.design.designApp
import io.github.clacy44.creative.studio.run.LayoutDesign
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

/**
 * The rule of [LayoutDesign.stoppable]: a block runs until a signal stops it, and an answer that has come back is kept.
 */
class StoppableTest {
    @TempDir
    lateinit var dir: Path

    private fun design() = designApp(dir, ScriptedGemini { _, _, _ -> error("no provider call is made here") }).layoutDesign

    @Test
    fun `an answer that came back is kept when the signal arrives as it returns`() {
        val signal = CompletableDeferred<Unit>()
        val got = runBlocking(Dispatchers.Default) { design().stoppable(signal) { signal.complete(Unit); Thread.sleep(300); "answer" } }
        assertEquals("answer", got)
    }

    @Test
    fun `a block still running when the signal arrives is stopped`() {
        val signal = CompletableDeferred<Unit>()
        val got = runBlocking {
            launch { delay(50.milliseconds); signal.complete(Unit) }
            design().stoppable<String>(signal) { awaitCancellation() }
        }
        assertNull(got)
    }

    @Test
    fun `a cancelled job passes on even when the signal has also arrived`() {
        val signal = CompletableDeferred<Unit>()
        val returned = AtomicBoolean(false)
        runBlocking {
            val started = CompletableDeferred<Unit>()
            val outer = launch {
                design().stoppable<String>(signal) { started.complete(Unit); awaitCancellation() }
                returned.set(true)
            }
            started.await()
            outer.cancel()
            signal.complete(Unit)
            outer.join()
            assertTrue(outer.isCancelled)
        }
        assertFalse(returned.get())
    }

    @Test
    fun `a failure of the block is passed on as it is`() {
        val signal = CompletableDeferred<Unit>()
        assertFailsWith<IOException> {
            runBlocking { design().stoppable<String>(signal) { throw IOException("refused") } }
        }
    }
}
