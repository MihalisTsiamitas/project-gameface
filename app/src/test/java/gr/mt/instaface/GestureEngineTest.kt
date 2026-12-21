package gr.mt.instaface

import org.junit.Assert.*
import org.junit.Test

class GestureEngineTest {

    private fun sim(tuning: Tuning = Tuning()) = Sim(GestureEngine(tuning)).apply { calibrate() }

    @Test fun calibration_produces_no_gestures() {
        val s = Sim()
        repeat(GestureEngine.CAL_FRAMES) { assertNull(s.frame(s.neutral(30f, 0f))) }
        assertFalse(s.engine.calibrating)
        assertEquals(30f, s.engine.neutral.yaw, 0.01f)
    }

    @Test fun head_right_fires_once_while_held() {
        val s = sim()
        s.run(1000) { s.neutral(yaw = 25f) }
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun head_rearms_only_after_returning_to_center() {
        val s = sim()
        s.run(300) { s.neutral(yaw = 25f) }
        s.run(600) { s.neutral(yaw = 0f) }
        s.run(300) { s.neutral(yaw = 25f) }
        assertEquals(listOf(Gesture.HEAD_RIGHT, Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun head_partial_return_does_not_rearm() {
        val s = sim()
        s.run(300) { s.neutral(yaw = 25f) }
        s.run(600) { s.neutral(yaw = 10f) } // ακόμα εκτός κέντρου (όριο επανόπλισης = 0.4*14)
        s.run(300) { s.neutral(yaw = 25f) }
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun all_four_head_directions() {
        for ((yaw, pitch, exp) in listOf(
            Triple(25f, 0f, Gesture.HEAD_RIGHT), Triple(-25f, 0f, Gesture.HEAD_LEFT),
            Triple(0f, 25f, Gesture.HEAD_DOWN), Triple(0f, -25f, Gesture.HEAD_UP),
        )) {
            val s = sim()
            s.run(300) { s.neutral(yaw, pitch) }
            assertEquals(listOf(exp), s.fired)
        }
    }

    @Test fun diagonal_picks_dominant_axis() {
        val s = sim()
        s.run(300) { s.neutral(yaw = 25f, pitch = 18f) }
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun invert_head_x_swaps_left_and_right() {
        val s = sim(Tuning(profile = Profile(signYaw = -1f)))
        s.run(300) { s.neutral(yaw = 25f) }
        assertEquals(listOf(Gesture.HEAD_LEFT), s.fired)
    }

    @Test fun invert_head_y_swaps_up_and_down() {
        val s = sim(Tuning(profile = Profile(signPitch = -1f)))
        s.run(300) { s.neutral(pitch = 25f) }
        assertEquals(listOf(Gesture.HEAD_UP), s.fired)
    }

    @Test fun calibration_offset_is_respected() {
        val s = Sim(); s.calibrate(yaw = 20f, pitch = -10f)
        s.run(1000) { s.neutral(yaw = 22f, pitch = -8f) } // κοντά στο δικό του κέντρο
        assertTrue(s.fired.isEmpty())
        s.run(300) { s.neutral(yaw = 40f, pitch = -10f) }
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun small_head_movement_below_threshold_is_ignored() {
        val s = sim()
        s.run(2000) { s.neutral(yaw = 12f) }
        assertTrue(s.fired.isEmpty())
    }

    @Test fun eyes_right_needs_hold_time() {
        val s = sim()
        s.run(150) { s.neutral().copy(gazeX = 0.7f) } // γρήγορη ματιά
        assertTrue(s.fired.isEmpty())
        s.run(300) { s.neutral() }
        s.run(400) { s.neutral().copy(gazeX = 0.7f) }
        assertEquals(listOf(Gesture.EYES_RIGHT), s.fired)
    }

    @Test fun eyes_fire_once_until_released() {
        val s = sim()
        s.run(2000) { s.neutral().copy(gazeX = -0.7f) }
        assertEquals(listOf(Gesture.EYES_LEFT), s.fired)
        s.run(300) { s.neutral() }
        s.run(400) { s.neutral().copy(gazeX = -0.7f) }
        assertEquals(listOf(Gesture.EYES_LEFT, Gesture.EYES_LEFT), s.fired)
    }

    @Test fun eyes_up_and_down() {
        val s = sim()
        s.run(400) { s.neutral().copy(gazeY = -0.7f) }
        s.run(300) { s.neutral() }
        s.run(400) { s.neutral().copy(gazeY = 0.7f) }
        assertEquals(listOf(Gesture.EYES_DOWN, Gesture.EYES_UP), s.fired)
    }

    @Test fun eyes_ignored_while_head_turned() {
        // Γυρνάς το κεφάλι δεξιά, τα μάτια μένουν στην οθόνη => φαίνονται «αριστερά».
        val s = sim()
        s.run(800) { s.neutral(yaw = 25f).copy(gazeX = -0.8f) }
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun eyes_down_ignored_while_blinking() {
        val s = sim()
        s.run(600) { s.neutral().copy(gazeY = -0.8f, blinkL = 0.45f, blinkR = 0.45f) }
        assertTrue(s.fired.isEmpty())
    }

    @Test fun normal_blinks_do_not_trigger_long_blink() {
        val s = sim()
        repeat(20) {
            s.run(150) { s.neutral().copy(blinkL = 0.9f, blinkR = 0.9f) }
            s.run(2000) { s.neutral() }
        }
        assertTrue(s.fired.toString(), s.fired.isEmpty())
    }

    @Test fun long_blink_fires() {
        val s = sim()
        s.run(700) { s.neutral().copy(blinkL = 0.9f, blinkR = 0.9f) }
        assertEquals(listOf(Gesture.LONG_BLINK), s.fired)
    }

    @Test fun long_blink_respects_longer_hold_setting() {
        val s = sim(Tuning(holdMs = 700))
        s.run(550) { s.neutral().copy(blinkL = 0.9f, blinkR = 0.9f) }
        assertTrue(s.fired.isEmpty())
    }

    @Test fun winks() {
        val s = sim()
        s.run(400) { s.neutral().copy(blinkL = 0.9f, blinkR = 0.1f) }
        s.run(300) { s.neutral() }
        s.run(400) { s.neutral().copy(blinkL = 0.1f, blinkR = 0.9f) }
        assertEquals(listOf(Gesture.WINK_LEFT, Gesture.WINK_RIGHT), s.fired)
    }

    @Test fun mouth_and_smile() {
        val s = sim()
        s.run(400) { s.neutral().copy(jaw = 0.7f) }
        s.run(300) { s.neutral() }
        s.run(400) { s.neutral().copy(smile = 0.8f) }
        assertEquals(listOf(Gesture.MOUTH_OPEN, Gesture.SMILE), s.fired)
    }

    @Test fun disabled_gestures_never_fire() {
        val s = sim(Tuning(enabled = setOf(Gesture.HEAD_DOWN)))
        s.run(400) { s.neutral(yaw = 25f) }
        s.run(400) { s.neutral() }
        s.run(400) { s.neutral().copy(gazeX = 0.8f) }
        s.run(800) { s.neutral().copy(blinkL = 0.9f, blinkR = 0.9f) }
        s.run(400) { s.neutral() }
        s.run(300) { s.neutral(pitch = 25f) }
        assertEquals(listOf(Gesture.HEAD_DOWN), s.fired)
    }

    @Test fun cooldown_blocks_rapid_second_gesture() {
        val s = sim()
        s.frame(s.neutral(yaw = 25f))             // HEAD_RIGHT
        s.run(200) { s.neutral().copy(jaw = 0.8f) } // μέσα στο cooldown (και < hold)
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun face_lost_resets_and_requires_center() {
        val s = sim()
        s.run(300) { s.neutral(yaw = 25f) }
        s.run(500) { null }
        s.run(300) { s.neutral(yaw = 25f) } // επιστρέφει ήδη γυρισμένο: όχι νέα κίνηση
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
        s.run(300) { s.neutral() }
        s.run(300) { s.neutral(yaw = 25f) }
        assertEquals(2, s.fired.size)
    }

    @Test fun face_lost_cancels_pending_hold() {
        val s = sim()
        s.run(200) { s.neutral().copy(gazeX = 0.8f) }
        s.frame(null)
        s.run(200) { s.neutral().copy(gazeX = 0.8f) }
        assertTrue(s.fired.isEmpty())
    }

    @Test fun nan_frames_are_ignored() {
        val s = sim()
        s.run(500) { s.neutral(yaw = Float.NaN) }
        assertTrue(s.fired.isEmpty())
        s.run(300) { s.neutral(yaw = 25f) }
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun recalibrate_uses_new_center() {
        val s = sim()
        s.engine.recalibrate()
        repeat(GestureEngine.CAL_FRAMES) { s.frame(s.neutral(yaw = 20f)) }
        s.run(1000) { s.neutral(yaw = 20f) }
        assertTrue(s.fired.isEmpty())
    }

    @Test fun slow_posture_drift_does_not_trigger() {
        // Το κεφάλι γέρνει πολύ αργά 0→12° σε 60s (αλλαγή στάσης, όχι κίνηση).
        val s = sim()
        s.run(60_000) { t -> s.neutral(yaw = 12f * (t / 60_000f)) }
        assertTrue(s.fired.toString(), s.fired.isEmpty())
    }
}
