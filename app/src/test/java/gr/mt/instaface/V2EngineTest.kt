package gr.mt.instaface

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class V2EngineTest {
    private fun sim(t: Tuning = Tuning()) = Sim(GestureEngine(t)).apply { calibrate() }

    @Test fun tilt_right_and_left() {
        val s = sim()
        s.run(300) { s.neutral().copy(roll = 22f) }
        s.run(500) { s.neutral() }
        s.run(300) { s.neutral().copy(roll = -22f) }
        assertEquals(listOf(Gesture.TILT_RIGHT, Gesture.TILT_LEFT), s.fired)
    }

    @Test fun turning_head_does_not_fire_tilt() {
        val s = sim()
        s.run(400) { s.neutral(yaw = 25f).copy(roll = 6f) } // λίγη κλίση μαζί με στροφή
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun brows_and_puff() {
        val s = sim()
        s.run(400) { s.neutral().copy(brows = 0.8f) }
        s.run(400) { s.neutral() }
        s.run(400) { s.neutral().copy(puff = 0.8f) }
        assertEquals(listOf(Gesture.BROWS_UP, Gesture.CHEEK_PUFF), s.fired)
    }

    @Test fun brows_ignored_while_head_moves() {
        val s = sim()
        s.run(600) { s.neutral(pitch = -25f).copy(brows = 0.8f) } // κοιτάς πάνω => σηκώνονται φρύδια
        assertEquals(listOf(Gesture.HEAD_UP), s.fired)
    }

    @Test fun sensitivity_changes_threshold() {
        val hi = sim(Tuning(sensitivity = 200))
        hi.run(400) { hi.neutral(yaw = 9f) }
        assertEquals(listOf(Gesture.HEAD_RIGHT), hi.fired)
        val lo = sim(Tuning(sensitivity = 50))
        lo.run(400) { lo.neutral(yaw = 25f) }
        assertTrue(lo.fired.isEmpty())
        lo.run(400) { lo.neutral() }
        lo.run(400) { lo.neutral(yaw = 32f) }
        assertEquals(listOf(Gesture.HEAD_RIGHT), lo.fired)
    }

    @Test fun calibrated_profile_threshold_is_used() {
        val p = Profile(thresholds = Profile.DEFAULT_THRESHOLDS + (Gesture.HEAD_RIGHT to 8f), calibrated = true)
        val s = sim(Tuning(profile = p))
        s.run(400) { s.neutral(yaw = 10f) }
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun iris_is_used_when_profile_says_so() {
        val p = Profile(useIris = true, signEyeX = -1f,
            thresholds = Profile.DEFAULT_THRESHOLDS + (Gesture.EYES_RIGHT to 0.06f) + (Gesture.EYES_LEFT to 0.06f))
        val s = Sim(GestureEngine(Tuning(profile = p)))
        repeat(GestureEngine.CAL_FRAMES) { s.frame(s.neutral().copy(irisX = 0f, irisY = 0f)) }
        s.fired.clear()
        // Η ίριδα πάει προς τα αρνητικά (πρόσημο -1) => μάτια δεξιά. Τα blendshapes μένουν 0.
        s.run(500) { s.neutral().copy(irisX = -0.12f, irisY = 0f) }
        assertEquals(listOf(Gesture.EYES_RIGHT), s.fired)
    }

    @Test fun iris_missing_frames_do_not_break_or_fire() {
        val p = Profile(useIris = true)
        val s = Sim(GestureEngine(Tuning(profile = p)))
        repeat(GestureEngine.CAL_FRAMES) { s.frame(s.neutral().copy(irisX = 0f, irisY = 0f)) }
        s.run(2000) { s.neutral().copy(gazeX = 0.9f) } // ίριδα NaN, blendshape «δεξιά» – αγνοείται
        assertTrue(s.fired.isEmpty())
    }

    @Test fun noise_adaptation_raises_threshold_but_capped() {
        val r = Random(5)
        val p = Profile(thresholds = Profile.DEFAULT_THRESHOLDS + (Gesture.HEAD_RIGHT to 8f) + (Gesture.HEAD_LEFT to 8f), calibrated = true)
        val e = GestureEngine(Tuning(profile = p))
        val s = Sim(e); s.calibrate()
        s.run(30_000) { s.neutral(yaw = r.nextFloat() * 6f - 3f) }
        assertTrue(e.threshold(Gesture.HEAD_RIGHT) >= 8f)
        assertTrue(e.threshold(Gesture.HEAD_RIGHT) <= 12f + 1e-3f)
    }

    @Test fun idle_time_for_battery_saver() {
        val s = sim()
        s.run(5000) { s.neutral() }
        assertTrue(s.engine.idleMs(s.t) > 4000)
        s.frame(s.neutral(yaw = 20f))
        assertTrue(s.engine.idleMs(s.t) < 100)
    }

    @Test fun changing_profile_recalibrates() {
        val e = GestureEngine(); val s = Sim(e); s.calibrate()
        e.tuning = e.tuning.copy(profile = Profile(calibrated = true))
        assertTrue(e.calibrating)
    }

    @Test fun same_profile_does_not_recalibrate() {
        val e = GestureEngine(); val s = Sim(e); s.calibrate()
        e.tuning = e.tuning.copy(holdMs = 300)
        assertFalse(e.calibrating)
    }
}

class EyeCalibrationTest {
    @Test fun head_works_even_if_iris_never_seen() {
        val s = Sim(GestureEngine(Tuning(profile = Profile(useIris = true)))); s.calibrate()
        s.run(400) { s.neutral(yaw = 25f) }
        org.junit.Assert.assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun eye_neutral_learned_later_when_iris_appears() {
        val p = Profile(useIris = true, thresholds = Profile.DEFAULT_THRESHOLDS + (Gesture.EYES_RIGHT to 0.06f))
        val s = Sim(GestureEngine(Tuning(profile = p))); s.calibrate()   // χωρίς ίριδα
        s.run(600) { s.neutral().copy(irisX = 0.05f, irisY = 0f) }       // εμφανίζεται, νέο κέντρο 0.05
        org.junit.Assert.assertTrue(s.fired.isEmpty())
        s.run(500) { s.neutral().copy(irisX = 0.17f, irisY = 0f) }
        org.junit.Assert.assertEquals(listOf(Gesture.EYES_RIGHT), s.fired)
    }
}
