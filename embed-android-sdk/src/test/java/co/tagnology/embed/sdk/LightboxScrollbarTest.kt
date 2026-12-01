package co.tagnology.embed.sdk

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contract tests for the script that removes the scrollbar gutter in the
 * lightbox page. The page's global `::-webkit-scrollbar { width: 5px }` plus an
 * `overflow-y: scroll` container made Android WebView reserve 5 CSS px, leaving
 * a white strip on the right of the video player (91APP 12 月測試回報).
 *
 * WebView JS cannot run under Robolectric, so these tests pin the script's
 * contract; the layout itself was verified on an emulator.
 */
class LightboxScrollbarTest {

    private val script = INJECT_LIGHTBOX_HIDE_SCROLLBAR_JS

    @Test
    fun scriptIsIdempotent() {
        assertTrue(script.contains("__tagnology_android_lb_hide_scrollbar"))
        assertTrue(script.contains("if (document.getElementById(id)) return;"))
    }

    @Test
    fun scriptHidesWebkitAndStandardScrollbars() {
        assertTrue(script.contains("::-webkit-scrollbar { width: 0 !important; height: 0 !important; display: none !important; }"))
        assertTrue(script.contains("scrollbar-width: none !important;"))
    }

    @Test
    fun scriptWorksBeforeHeadExists() {
        // Injected from onPageStarted too, when <head> may not be parsed yet.
        assertTrue(script.contains("document.head || document.documentElement"))
    }
}
