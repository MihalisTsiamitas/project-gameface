package gr.mt.instaface

import org.junit.Assert.*
import org.junit.Test
import gr.mt.instaface.IgScreen.Screen

class IgScreenTest {
    private val w = 1080; private val h = 2400
    private fun n(id: String? = null, desc: String? = null, text: String? = null, t: Int = 0, b: Int = 100, l: Int = 0, r: Int = 200) =
        UiNode(id = id?.let { "com.instagram.android:id/$it" }, desc = desc, text = text, l = l, t = t, r = r, b = b)
    private fun root(vararg kids: UiNode) = UiNode(l = 0, t = 0, r = w, b = h, children = kids.toList())

    @Test fun detects_screens() {
        assertEquals(Screen.STORY, IgScreen.detect(root(n("reel_viewer_root"))))
        assertEquals(Screen.REELS, IgScreen.detect(root(n("clips_viewer_view_pager"))))
        assertEquals(Screen.FEED, IgScreen.detect(root(n("row_feed_photo_profile_name"))))
        assertEquals(Screen.OTHER, IgScreen.detect(root(n("search_bar"))))
        assertEquals(Screen.OTHER, IgScreen.detect(null))
    }

    @Test fun nested_nodes_are_found() {
        val deep = UiNode(children = listOf(UiNode(children = listOf(n("reel_viewer_title")))))
        assertEquals(Screen.STORY, IgScreen.detect(root(deep)))
    }

    @Test fun smart_actions_follow_screen() {
        assertEquals(Action.STORY_NEXT, IgScreen.resolveSmart(Action.SMART_NEXT, Screen.STORY))
        assertEquals(Action.SCROLL_DOWN, IgScreen.resolveSmart(Action.SMART_NEXT, Screen.REELS))
        assertEquals(Action.SCROLL_DOWN, IgScreen.resolveSmart(Action.SMART_NEXT, Screen.FEED))
        assertEquals(Action.STORY_PREV, IgScreen.resolveSmart(Action.SMART_PREV, Screen.STORY))
        assertEquals(Action.SCROLL_UP, IgScreen.resolveSmart(Action.SMART_PREV, Screen.OTHER))
        assertEquals(Action.LIKE, IgScreen.resolveSmart(Action.LIKE, Screen.STORY))
    }

    @Test fun profile_in_feed_picks_post_nearest_center() {
        val top = n("row_feed_photo_profile_name", t = 100, b = 160)
        val mid = n("row_feed_photo_profile_name", t = 1000, b = 1060)
        val pt = IgScreen.target(Action.OPEN_PROFILE, root(top, mid), Screen.FEED, w, h)!!
        assertEquals(1030f, pt.second, 0.5f)
    }

    @Test fun profile_by_greek_description() {
        val pic = n(desc = "Φωτογραφία προφίλ του χρήστη", t = 500, b = 600)
        assertNotNull(IgScreen.target(Action.OPEN_PROFILE, root(pic), Screen.OTHER, w, h))
    }

    @Test fun story_profile_fallback() {
        val pt = IgScreen.target(Action.OPEN_PROFILE, root(n("reel_viewer_root")), Screen.STORY, w, h)!!
        assertTrue(pt.first < w * 0.5f && pt.second < h * 0.2f)
        assertNull(IgScreen.target(Action.OPEN_PROFILE, root(), Screen.FEED, w, h))
    }

    @Test fun comments_save_share_in_both_languages() {
        for ((a, d) in listOf(Action.COMMENTS to "Comment", Action.COMMENTS to "Σχόλιο",
                Action.SAVE to "Save", Action.SAVE to "Αποθήκευση",
                Action.SHARE to "Share Post", Action.SHARE to "Κοινοποίηση")) {
            assertNotNull("$a $d", IgScreen.target(a, root(n(desc = d, t = 900, b = 950)), Screen.FEED, w, h))
        }
    }

    @Test fun follow_matches_exact_text_only() {
        assertNotNull(IgScreen.target(Action.FOLLOW, root(n(text = "Follow", t = 300, b = 350)), Screen.FEED, w, h))
        assertNotNull(IgScreen.target(Action.FOLLOW, root(n(text = "Ακολούθηση", t = 300, b = 350)), Screen.FEED, w, h))
        assertNull(IgScreen.target(Action.FOLLOW, root(n(text = "Following", t = 300, b = 350)), Screen.FEED, w, h))
        assertNull(IgScreen.target(Action.FOLLOW, root(n(text = "Followers 1.2k", t = 300, b = 350)), Screen.FEED, w, h))
    }

    @Test fun mute_does_not_hit_song_name() {
        val song = n("clips_audio_attribution", desc = "Original audio · artist", t = 2000, b = 2050)
        assertNull(IgScreen.target(Action.MUTE, root(song), Screen.REELS, w, h))
        val btn = n(desc = "Audio is muted", t = 1900, b = 1950)
        assertNotNull(IgScreen.target(Action.MUTE, root(song, btn), Screen.REELS, w, h))
    }

    @Test fun home_tab() {
        assertNotNull(IgScreen.target(Action.HOME, root(n("feed_tab", t = 2300, b = 2400)), Screen.OTHER, w, h))
        assertNotNull(IgScreen.target(Action.HOME, root(n(desc = "Αρχική", t = 2300, b = 2400)), Screen.OTHER, w, h))
    }

    @Test fun offscreen_and_empty_nodes_ignored() {
        val off = n(desc = "Comment", t = 3000, b = 3100)
        val empty = n(desc = "Comment", t = 500, b = 500)
        assertNull(IgScreen.target(Action.COMMENTS, root(off, empty), Screen.FEED, w, h))
    }

    @Test fun target_point_inside_screen() {
        val big = UiNode(desc = "Comment", l = -50, t = -50, r = w + 50, b = 40)
        val pt = IgScreen.target(Action.COMMENTS, root(big), Screen.FEED, w, h)!!
        assertTrue(pt.first in 1f..(w - 1f) && pt.second in 1f..(h - 1f))
    }

    @Test fun needs_tree() {
        assertTrue(IgScreen.needsTree(Action.OPEN_PROFILE))
        assertTrue(IgScreen.needsTree(Action.SMART_NEXT))
        assertFalse(IgScreen.needsTree(Action.SCROLL_DOWN))
        assertFalse(IgScreen.needsTree(Action.LIKE))
    }

    @Test fun large_tree_is_fast() {
        var node = n("row_feed_photo_profile_name", t = 1000, b = 1060)
        repeat(1000) { node = UiNode(children = listOf(node, n("x$it"))) }
        val t0 = System.nanoTime()
        assertNotNull(IgScreen.target(Action.OPEN_PROFILE, root(node), Screen.FEED, w, h))
        assertTrue((System.nanoTime() - t0) / 1e6 < 200)
    }
}
