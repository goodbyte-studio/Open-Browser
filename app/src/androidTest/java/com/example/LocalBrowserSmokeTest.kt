package com.example

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.MotionEvent
import org.json.JSONArray
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import androidx.webkit.WebViewFeature
import com.example.data.db.OpenBrowserDatabase
import com.example.core.url.UrlResolver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Disposable app instance, local fixture only. No third-party destinations or credentials. */
@RunWith(AndroidJUnit4::class)
class LocalBrowserSmokeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun visit(url: String, startCard: String) {
        // The home card is an explicit search action. On a compact window the
        // clickable omnibox parent can merge descendant semantics, so use the
        // unmerged field node once the editing transition has finished.
        ui.onNodeWithTag(startCard).assertIsDisplayed().performClick()
        ui.waitUntil(10_000) {
            ui.onAllNodesWithTag("omnibox_input", useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        ui.onNodeWithTag("omnibox_input", useUnmergedTree = true).assertIsDisplayed().performTextReplacement(url)
        ui.onNodeWithTag("omnibox_input", useUnmergedTree = true).performImeAction()
        ui.waitForIdle()
    }

    private fun webViews(view: View): List<WebView> = when (view) {
        is WebView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { webViews(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun currentWebView(url: String): WebView? {
        var result: WebView? = null
        ui.runOnUiThread {
            result = webViews(ui.activity.window.decorView).firstOrNull {
                it.url == url && it.isShown && it.progress == 100 && it.title == "Synthetic local fixture"
            }
        }
        return result
    }

    private fun page(url: String): WebView {
        try {
            ui.waitUntil(30_000) { currentWebView(url) != null }
            return requireNotNull(currentWebView(url))
        } catch (error: Throwable) {
            var diagnostic = "No visible WebView"
            ui.runOnUiThread {
                diagnostic = webViews(ui.activity.window.decorView).filter { it.isShown }.joinToString("; ") { view ->
                    val history = view.copyBackForwardList()
                    val entries = (0 until minOf(history.size, 8)).map { i ->
                        val item = history.getItemAtIndex(i)
                        // All pages in this isolated test are local synthetic URLs.
                        android.net.Uri.parse(item.url).path
                    }
                    "path=${android.net.Uri.parse(view.url.orEmpty()).path}, progress=${view.progress}, title=${view.title}, canGoBack=${view.canGoBack()}, index=${history.currentIndex}, entries=$entries"
                }
            }
            throw AssertionError("Waiting for local fixture path ${android.net.Uri.parse(url).path}; $diagnostic", error)
        }
    }

    private fun js(view: WebView, expression: String): String {
        val done = CountDownLatch(1)
        var answer: String? = null
        ui.runOnUiThread {
            view.evaluateJavascript(expression) { answer = it; done.countDown() }
        }
        assertTrue("JavaScript callback missing", done.await(10, TimeUnit.SECONDS))
        return requireNotNull(answer)
    }

    /** Tap the visible fixture link, like a person, rather than invoke DOM click().
     * Chromium may treat scripted navigations without user activation differently in its history. */
    private fun tapFixtureLink(view: WebView) {
        val rect = JSONArray(js(view, """
            (() => {
              const a = document.querySelector('a').getBoundingClientRect();
              const v = window.visualViewport;
              return [a.left + a.width / 2 - (v?.offsetLeft || 0),
                      a.top + a.height / 2 - (v?.offsetTop || 0),
                      v?.width || window.innerWidth];
            })()
        """.trimIndent()))
        val screen = IntArray(2)
        var x = 0f
        var y = 0f
        ui.runOnUiThread {
            view.getLocationOnScreen(screen)
            val cssToView = view.width / rect.getDouble(2)
            x = (screen[0] + rect.getDouble(0) * cssToView).toFloat()
            y = (screen[1] + rect.getDouble(1) * cssToView).toFloat()
            assertTrue("Fixture link center outside visible WebView", x >= screen[0] && x < screen[0] + view.width &&
                y >= screen[1] && y < screen[1] + view.height)
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val down = SystemClock.uptimeMillis()
        MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0).also {
            try { instrumentation.sendPointerSync(it) } finally { it.recycle() }
        }
        MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0).also {
            try { instrumentation.sendPointerSync(it) } finally { it.recycle() }
        }
        ui.waitForIdle()
    }

    private fun captureFixtureScreenshot(name: String) {
        runCatching {
            val shot = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            try { File(ui.activity.filesDir, name).outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            finally { shot.recycle() }
        }
    }

    private fun waitForDisplayedTag(tag: String) {
        try {
            ui.waitUntil(10_000) { runCatching { ui.onNodeWithTag(tag).assertIsDisplayed(); true }.getOrDefault(false) }
        } catch (error: Throwable) {
            captureFixtureScreenshot("local-smoke-failure.png")
            val count = ui.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size
            val tags = listOf("toolbar_tabs_button", "tab_switcher_screen", "tabs_new_tab_fab", "bookmark_editor_sheet", "start_page_search_card", "incognito_start_page", "browser_menu_button")
            val counts = tags.joinToString { t ->
                "$t=" + ui.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().size
            }
            throw AssertionError("Expected visible fixture UI tag '$tag' within 10 seconds (unmerged node count=$count); synthetic node counts: $counts", error)
        }
        ui.onNodeWithTag(tag).assertIsDisplayed()
    }

    @Test fun localNavigationBookmarksTabsAndPrivateHistory() {
        val db = OpenBrowserDatabase.getInstance(ui.activity)
        // Loopback only, intentionally no remote pages.
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            val worker = thread(isDaemon = true) {
                while (!server.isClosed) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    runCatching {
                        socket.use {
                            it.soTimeout = 5000
                            val reader = it.getInputStream().bufferedReader()
                            reader.readLine()
                            while (!reader.readLine().isNullOrEmpty()) { }
                            val html = """
                                <!doctype html><html><head><title>Synthetic local fixture</title></head>
                                <body><main style="width:900px"><h1 id="headline">Local browser fixture</h1>
                                <a href="/second">Open second page</a></main></body></html>
                            """.trimIndent().toByteArray(Charsets.UTF_8)
                            val headers = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.size}\r\nConnection: close\r\n\r\n"
                            it.getOutputStream().apply { write(headers.toByteArray()); write(html); flush() }
                        }
                    }
                }
            }
            try {
                val base = "http://127.0.0.1:${server.localPort}"
                val first = "$base/regular"
                val second = "$base/second"
                val privateUrl = "$base/private"
                ui.onNodeWithTag("start_page_search_card").assertIsDisplayed()
                ui.onNodeWithTag("desktop_window_header").assertIsDisplayed()
                // Probe the same tab control before any WebView is loaded or a
                // bookmark sheet opens. If this passes but the later probe fails,
                // the distinction is part of the diagnostic evidence.
                waitForDisplayedTag("toolbar_tabs_button")
                // This fixture uses a compact 720px / 240dpi (480dp) viewport.
                // The navigation row must be below the address/tab-count row,
                // otherwise its controls can intercept real taps on tab count.
                val tabsBounds = ui.onNodeWithTag("toolbar_tabs_button").fetchSemanticsNode().boundsInRoot
                val backBounds = ui.onNodeWithTag("nav_back_button").fetchSemanticsNode().boundsInRoot
                assertTrue("Compact navigation toolbar overlaps tab control: tabs=$tabsBounds, back=$backBounds",
                    backBounds.top >= tabsBounds.bottom - 1f)
                captureFixtureScreenshot("local-smoke-home-before-tabs.png")
                ui.onNodeWithTag("toolbar_tabs_button").assertIsEnabled().performTouchInput { click(center) }
                waitForDisplayedTag("tab_switcher_screen")
                captureFixtureScreenshot("local-smoke-home-tabs.png")
                ui.onNodeWithTag("tabs_back_button").performClick()
                waitForDisplayedTag("start_page_search_card")
                ui.waitUntil(10_000) {
                    ui.onAllNodesWithTag("tab_switcher_screen", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
                }
                visit(first, "start_page_search_card")
                val regular = page(first)
                assertEquals("\"Local browser fixture\"", js(regular, "document.querySelector('#headline').textContent"))
                assertEquals("900", js(regular, "document.querySelector('main').offsetWidth"))
                ui.waitForIdle()
                val shot = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                File(ui.activity.filesDir, "local-smoke.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                shot.recycle()
                ui.runOnUiThread { assertTrue("Wide viewport not enabled", regular.settings.useWideViewPort) }
                js(regular, "localStorage.setItem('fixtureSession','regular'); document.cookie='fixtureSession=regular; path=/'; true")
                assertEquals("\"regular\"", js(regular, "localStorage.getItem('fixtureSession')"))
                tapFixtureLink(regular)
                val secondView = page(second)
                ui.runOnUiThread {
                    val history = secondView.copyBackForwardList()
                    assertTrue("Actual tapped navigation did not create a Back entry (size=${history.size}, index=${history.currentIndex})", secondView.canGoBack())
                }
                ui.onNodeWithTag("nav_back_button").assertIsEnabled().performClick()
                page(first)
                ui.onNodeWithTag("nav_forward_button").performClick()
                page(second)
                ui.onNodeWithTag("toolbar_bookmark_button").performClick()
                ui.onNodeWithTag("bookmark_editor_sheet").assertIsDisplayed()
                ui.onNodeWithTag("bookmark_name_input", useUnmergedTree = true).performTextReplacement("Local synthetic bookmark")
                ui.onNodeWithTag("bookmark_save_button").performClick()
                ui.waitUntil(10_000) {
                    runBlocking { db.bookmarkDao().findByUrl(UrlResolver.normalizeBookmarkUrl(second))?.title == "Local synthetic bookmark" }
                }
                // Do not click through the outgoing bookmark sheet/scrim.
                ui.waitUntil(10_000) {
                    ui.onAllNodesWithTag("bookmark_editor_sheet", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
                }
                waitForDisplayedTag("toolbar_tabs_button")
                captureFixtureScreenshot("local-smoke-before-tabs.png")
                ui.onNodeWithTag("toolbar_tabs_button").assertIsEnabled().performTouchInput { click(center) }
                waitForDisplayedTag("tab_switcher_screen")
                ui.onNodeWithTag("tabs_new_tab_fab").performClick()
                waitForDisplayedTag("start_page_search_card")
                ui.waitUntil(10_000) { runBlocking { db.browserTabDao().getAll().size >= 2 } }
                waitForDisplayedTag("browser_menu_button")
                ui.onNodeWithTag("browser_menu_button").performClick()
                waitForDisplayedTag("menu_new_incognito_tab_item")
                ui.onNodeWithTag("menu_new_incognito_tab_item").performClick()
                waitForDisplayedTag("incognito_start_page")
                visit(privateUrl, "incognito_search_card")
                val privateView = page(privateUrl)
                if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                    assertEquals("null", js(privateView, "localStorage.getItem('fixtureSession')"))
                    assertFalse(js(privateView, "document.cookie").contains("fixtureSession=regular"))
                    println("Multi-profile local cookie and storage isolation verified")
                } else {
                    println("System WebView lacks multi-profile; cookie isolation not verified")
                }
                ui.waitForIdle()
                assertNull(runBlocking { db.historyDao().getLatestForUrl(privateUrl) })
                assertTrue(runBlocking { db.browserTabDao().getAll().none { it.url == privateUrl } })
                assertTrue(runBlocking { db.historyDao().getLatestForUrl(first) != null })
                val regularId = runBlocking { db.browserTabDao().getAll().first { it.url == second }.id }
                waitForDisplayedTag("toolbar_tabs_button")
                ui.onNodeWithTag("toolbar_tabs_button").performClick()
                waitForDisplayedTag("tab_switcher_screen")
                ui.onNodeWithTag("tabs_segment_regular").performClick()
                ui.onNodeWithTag("tab_card_$regularId").performClick()
                val reopened = page(second)
                assertEquals("\"regular\"", js(reopened, "localStorage.getItem('fixtureSession')"))
                println("Local browser smoke: navigation, wide layout, bookmark persistence, tabs and private history passed")
            } finally {
                server.close()
                worker.join(1000)
            }
        }
    }
}
