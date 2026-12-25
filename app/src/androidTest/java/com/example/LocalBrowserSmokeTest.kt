package com.example

import android.graphics.Bitmap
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
        ui.waitUntil(30_000) { currentWebView(url) != null }
        return requireNotNull(currentWebView(url))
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
                js(regular, "document.querySelector('a').click()")
                page(second)
                ui.onNodeWithTag("nav_back_button").performClick()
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
                ui.onNodeWithTag("toolbar_tabs_button").performClick()
                ui.onNodeWithTag("tab_switcher_screen").assertIsDisplayed()
                ui.onNodeWithTag("tabs_new_tab_fab").performClick()
                ui.onNodeWithTag("start_page_search_card").assertIsDisplayed()
                ui.waitUntil(10_000) { runBlocking { db.browserTabDao().getAll().size >= 2 } }
                ui.onNodeWithTag("browser_menu_button").performClick()
                ui.onNodeWithTag("menu_new_incognito_tab_item").performClick()
                ui.onNodeWithTag("incognito_start_page").assertIsDisplayed()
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
                ui.onNodeWithTag("toolbar_tabs_button").performClick()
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
