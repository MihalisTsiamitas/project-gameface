package gr.mt.instaface

import org.junit.Assert.*
import org.junit.Test
import gr.mt.instaface.AppGate.Win

class AppGateTest {
    private val ig = Win("com.instagram.android", isApp = true, focused = true)

    @Test fun tracks_only_in_instagram() {
        assertTrue(AppGate.shouldTrack(listOf(ig), paused = false))
        for (p in listOf("com.whatsapp", "com.android.chrome", "com.facebook.katana",
                "com.instagram.android.fake", "com.google.android.apps.nexuslauncher", "")) {
            assertFalse(p, AppGate.shouldTrack(listOf(Win(p, true, true)), false))
        }
    }

    @Test fun instagram_lite_supported() {
        assertTrue(AppGate.shouldTrack(listOf(Win("com.instagram.lite", true, true)), false))
    }

    @Test fun null_or_empty_windows_never_track() {
        assertFalse(AppGate.shouldTrack(emptyList(), false))
        assertFalse(AppGate.shouldTrack(listOf(Win(null, true, true)), false))
    }

    @Test fun paused_stops_tracking() {
        assertFalse(AppGate.shouldTrack(listOf(ig), paused = true))
    }

    @Test fun keyboard_open_stops_tracking() {
        val ime = Win("com.google.android.inputmethod.latin", isApp = false, focused = false, isIme = true)
        assertFalse(AppGate.shouldTrack(listOf(ime, ig), false))
    }

    @Test fun systemui_overlay_does_not_count_as_leaving() {
        val shade = Win("com.android.systemui", isApp = true, focused = true)
        assertTrue(AppGate.shouldTrack(listOf(shade, ig), false))
    }

    @Test fun own_overlay_does_not_count_as_leaving() {
        val me = Win("gr.mt.instaface", isApp = true, focused = true)
        assertTrue(AppGate.shouldTrack(listOf(me, ig), false))
    }

    @Test fun split_screen_uses_focused_app() {
        val chromeFocused = Win("com.android.chrome", true, true)
        val igBack = Win("com.instagram.android", true, false)
        assertFalse(AppGate.shouldTrack(listOf(igBack, chromeFocused), false))
        assertTrue(AppGate.shouldTrack(listOf(Win("com.android.chrome", true, false), ig), false))
    }

    @Test fun non_app_windows_ignored() {
        val dialog = Win("com.whatsapp", isApp = false, focused = true)
        assertTrue(AppGate.shouldTrack(listOf(dialog, ig), false))
    }

    @Test fun dispatch_guard() {
        assertTrue(AppGate.mayDispatch("com.instagram.android"))
        assertFalse(AppGate.mayDispatch("com.whatsapp"))
        assertFalse(AppGate.mayDispatch(null))
        assertFalse(AppGate.mayDispatch("com.android.systemui"))
    }
}
