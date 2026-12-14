package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.generate.gemini.listGeminiModels
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/** How long each page of the slow listing waits: under the time a request may take, over half of the time the listing may take. */
private val SLOW_PAGE = 6.seconds

@Tag("slow")
class GeminiListingBoundTest {
    @Test
    fun `a listing whose pages each answer in time but together take longer than the time allowed ends as a time-out`() {
        val first = HttpReply(200, """{"models":[{"name":"models/a"}],"nextPageToken":"t"}""")
        val last = HttpReply(200, """{"models":[{"name":"models/b"}]}""")
        val replies = listOf(first, last).iterator()
        val provider = FakeProvider.of {
            delay(SLOW_PAGE)
            synchronized(replies) { replies.next() }
        }

        assertFailsWith<SocketTimeoutException> { runBlocking { listGeminiModels(TEST_KEY, provider.baseUrl) } }
    }
}
