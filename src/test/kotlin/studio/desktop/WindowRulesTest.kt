package io.github.clacy44.creative.studio.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowRulesTest {
    private val app = appOrigin(7077)

    private fun assertRoute(expected: Route, address: String) = assertEquals(expected, route(address, app), address)

    private fun assertRefused(address: String) = assertTrue(
        route(address, app) is Route.Refused,
        "$address was not refused: ${route(address, app)}"
    )

    @Test
    fun `the app's own origin, about blank and the app's own blob stay in the window`() {
        listOf(
            "http://127.0.0.1:7077/",
            "http://127.0.0.1:7077",
            "http://127.0.0.1:7077/campaigns/summer-refresh?tab=1#top",
            "HTTP://127.0.0.1:7077/",
            "about:blank",
            "blob:http://127.0.0.1:7077/6f1c0b6e-0d0f-4c5e-9d3a-2f7a4a3c0b11"
        ).forEach { assertRoute(Route.Stay, it) }
    }

    @Test
    fun `another http or https address goes to the default browser`() {
        mapOf(
            "https://other.example/" to "https://other.example/",
            "http://other.example:7077/" to "http://other.example:7077/",
            "http://127.0.0.1:7078/" to "http://127.0.0.1:7078/",
            "http://127.0.0.1/" to "http://127.0.0.1/",
            "http://localhost:7077/" to "http://localhost:7077/",
            "https://127.0.0.1:7077/" to "https://127.0.0.1:7077/",
            "http://127.0.0.1.other.example:7077/" to "http://127.0.0.1.other.example:7077/",
            "http://127.0.0.1:7077@other.example/" to "http://127.0.0.1:7077@other.example/",
            "HTTPS://Other.Example/a/../b?q=1#frag" to "https://Other.Example/b?q=1#frag",
            "https://web.archive.org/web/2024/https://other.example/" to "https://web.archive.org/web/2024/https://other.example/",
            "https://a.example/,https://b.example/" to "https://a.example/,https://b.example/",
            "https://other.example/a//b/./c/../d/.." to "https://other.example/a//b/"
        ).forEach { (address, launched) -> assertRoute(Route.DefaultBrowser(launched), address) }
    }

    @Test
    fun `an address that is not http, https, about blank or the app's blob is refused`() {
        listOf(
            "file:///C:/Windows/win.ini",
            "javascript:alert(1)",
            "data:text/html,<p>x</p>",
            "ms-settings:network",
            "search-ms:query=report",
            "ftp://127.0.0.1:7077/",
            "about:srcdoc",
            "blob:https://other.example/6f1c0b6e",
            "blob:null/6f1c0b6e",
            "blob:",
            "//127.0.0.1:7077/x",
            "no scheme at all",
            "http://127.0.0.1:7077/%zz",
            "http://",
            "http:///only-a-path",
            ""
        ).forEach(::assertRefused)
    }

    @Test
    fun `the app's host and port in front of another host name is not the app`() {
        // The part before the @ is user-info; and a port that runs on into a host name is not a port at all.
        assertEquals(
            Route.DefaultBrowser("http://127.0.0.1:7077@other.example/"),
            route("http://127.0.0.1:7077@other.example/", app)
        )
        assertTrue(route("http://127.0.0.1:7077.other.example/", app) !is Route.Stay)
    }

    @Test
    fun `a new window never stays and its address goes to the default browser or is refused`() {
        assertEquals(
            Route.DefaultBrowser("http://127.0.0.1:7077/full.png"),
            routePopup("http://127.0.0.1:7077/full.png", app)
        )
        assertEquals(Route.DefaultBrowser("https://other.example/"), routePopup("https://other.example/", app))
        listOf(
            "about:blank",
            "blob:http://127.0.0.1:7077/6f1c0b6e",
            "file:///C:/x",
            "javascript:alert(1)",
            "data:text/plain,x",
            "ms-settings:network",
            "not an address"
        ).forEach {
            assertTrue(routePopup(it, app) is Route.Refused, it)
        }
    }

    @Test
    fun `a page title is followed unless it is blank or only an address`() {
        assertEquals("Summer Refresh \u00b7 Proofset", windowTitle("Summer Refresh \u00b7 Proofset"))
        assertEquals("Proofset", windowTitle("  Proofset  "))
        assertEquals("Why http://x.example is slow", windowTitle("Why http://x.example is slow"))
        listOf(
            null,
            "",
            "   ",
            "127.0.0.1:7077/",
            "127.0.0.1:7077/campaigns/x",
            "http://127.0.0.1:7077/",
            "https://other.example/a",
            "localhost:7077",
            "file:///C:/x"
        ).forEach {
            assertNull(windowTitle(it), it)
        }
    }

    @Test
    fun `the window is limited to 90 percent of the screen's usable area`() {
        val wanted = WindowSize(1456, 939)
        assertEquals(wanted, fitToScreen(wanted, 2560, 1400))
        assertEquals(WindowSize(1152, 648), fitToScreen(wanted, 1280, 720))
        assertEquals(WindowSize(1456, 900), fitToScreen(wanted, 1920, 1000))
    }

    @Test
    fun `nothing is asked when the page has no unsaved changes and no job is running`() {
        assertNull(closeQuestion(unsavedPage = false, activeJobs = 0))
    }

    @Test
    fun `unsaved changes and running jobs are each named in plain words`() {
        val unsaved = closeQuestion(unsavedPage = true, activeJobs = 0).orEmpty()
        assertTrue("not saved" in unsaved && "lost" in unsaved, unsaved)
        val one = closeQuestion(unsavedPage = false, activeJobs = 1).orEmpty()
        assertTrue("A job is still running" in one && "failed at the next start" in one, one)
        val three = closeQuestion(unsavedPage = false, activeJobs = 3).orEmpty()
        assertTrue("3 jobs are still running" in three, three)
        val both = closeQuestion(unsavedPage = true, activeJobs = 2).orEmpty()
        assertTrue("not saved" in both && "2 jobs" in both, both)
        assertTrue(both.endsWith("Close Proofset anyway?"), both)
    }
}
