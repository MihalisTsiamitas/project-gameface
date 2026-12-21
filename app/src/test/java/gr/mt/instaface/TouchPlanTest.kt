package gr.mt.instaface

import org.junit.Assert.*
import org.junit.Test

class TouchPlanTest {
    private val w = 1080; private val h = 2400

    private fun strokes(a: Action) = (TouchPlan.forAction(a, w, h) as Plan.Touch).strokes

    @Test fun every_action_has_a_plan() {
        for (a in Action.values()) assertNotNull(TouchPlan.forAction(a, w, h))
    }

    @Test fun all_points_are_inside_the_screen() {
        for (a in Action.values()) {
            val p = TouchPlan.forAction(a, w, h)
            if (p is Plan.Touch) for (s in p.strokes) {
                for ((x, y) in listOf(s.x1 to s.y1, s.x2 to s.y2)) {
                    assertTrue("$a x=$x", x in 0f..w.toFloat()); assertTrue("$a y=$y", y in 0f..h.toFloat())
                }
                assertTrue(s.durMs in 1..1000)
            }
        }
    }

    @Test fun story_next_is_right_edge_prev_is_left_edge() {
        assertTrue(strokes(Action.STORY_NEXT).single().x1 > w * 0.8f)
        assertTrue(strokes(Action.STORY_PREV).single().x1 < w * 0.2f)
    }

    @Test fun taps_do_not_move() {
        for (a in listOf(Action.STORY_NEXT, Action.STORY_PREV, Action.TAP_CENTER, Action.LIKE))
            for (s in strokes(a)) { assertEquals(s.x1, s.x2, 0f); assertEquals(s.y1, s.y2, 0f) }
    }

    @Test fun scroll_down_moves_finger_up() {
        val s = strokes(Action.SCROLL_DOWN).single()
        assertTrue(s.y2 < s.y1); assertTrue(s.y1 - s.y2 > h * 0.3f)
    }

    @Test fun scroll_up_moves_finger_down() {
        val s = strokes(Action.SCROLL_UP).single(); assertTrue(s.y2 > s.y1)
    }

    @Test fun like_is_two_non_overlapping_taps_in_double_tap_window() {
        val (a, b) = strokes(Action.LIKE)
        assertTrue(b.startMs >= a.startMs + a.durMs)
        assertTrue(b.startMs - a.startMs <= 250)
    }

    @Test fun non_touch_actions() {
        assertSame(Plan.Back, TouchPlan.forAction(Action.BACK, w, h))
        assertSame(Plan.Nothing, TouchPlan.forAction(Action.NONE, w, h))
        assertSame(Plan.TogglePause, TouchPlan.forAction(Action.TOGGLE_PAUSE, w, h))
    }

    @Test fun works_on_small_and_landscape_screens() {
        for ((ww, hh) in listOf(720 to 1280, 2400 to 1080, 1 to 1)) {
            val p = TouchPlan.forAction(Action.SCROLL_DOWN, ww, hh) as Plan.Touch
            assertTrue(p.strokes.single().y1 <= hh)
        }
    }

    @Test fun default_mapping_covers_every_gesture_and_matches_request() {
        for (g in Gesture.values()) assertTrue(g.name, DEFAULT_MAPPING.containsKey(g))
        assertEquals(Action.SMART_NEXT, DEFAULT_MAPPING[Gesture.HEAD_RIGHT])
        assertEquals(Action.SCROLL_DOWN, DEFAULT_MAPPING[Gesture.HEAD_DOWN])
    }
}

class MappingTest {
    @Test fun every_gesture_has_default_and_requested_ones_exist() {
        for (g in Gesture.values()) org.junit.Assert.assertTrue(g.name, DEFAULT_MAPPING.containsKey(g))
        org.junit.Assert.assertEquals(Action.SMART_NEXT, DEFAULT_MAPPING[Gesture.HEAD_RIGHT])
        org.junit.Assert.assertEquals(Action.OPEN_PROFILE, DEFAULT_MAPPING[Gesture.BROWS_UP])
    }

    @Test fun no_two_gestures_share_a_label() {
        org.junit.Assert.assertEquals(Gesture.values().size, Gesture.values().map { it.label }.toSet().size)
        org.junit.Assert.assertEquals(Action.values().size, Action.values().map { it.label }.toSet().size)
    }

    @Test fun every_calibrated_gesture_has_a_step() {
        val stepped = Calibrator.Step.values().mapNotNull { it.gesture }.toSet()
        for (g in Gesture.values()) if (g != Gesture.WINK_LEFT && g != Gesture.WINK_RIGHT)
            org.junit.Assert.assertTrue(g.name, g in stepped)
    }
}
