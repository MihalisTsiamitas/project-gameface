package gr.mt.instaface

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random
import gr.mt.instaface.Calibrator.Step

class CalibratorTest {

    /** Συνθετικός χρήστης. range = πόσο έντονα κάνει τις κινήσεις. */
    class Person(
        val yawSign: Float = 1f, val pitchSign: Float = 1f, val rollSign: Float = 1f,
        val headRange: Float = 25f, val irisRange: Float = 0.12f, val irisSign: Float = 1f,
        val blendGaze: Float = 0.6f, val canPuff: Boolean = true,
        val noise: Float = 1f, val seed: Int = 1, val restYaw: Float = 4f,
    ) {
        val r = Random(seed)
        fun n(a: Float) = (r.nextFloat() * 2f - 1f) * a
        fun rest() = Signals(
            yaw = restYaw + n(noise), pitch = -3f + n(noise), gazeX = n(0.08f), gazeY = n(0.08f),
            blinkL = 0.08f + n(0.03f), blinkR = 0.08f + n(0.03f), jaw = 0.03f, smile = 0.08f + n(0.03f),
            roll = 1f + n(noise), brows = 0.1f + n(0.03f), puff = 0.02f,
            irisX = n(0.01f), irisY = n(0.01f), faceSize = 0.35f,
        )
        fun pose(step: Step): Signals {
            val s = rest()
            return when (step) {
                Step.NEUTRAL -> s
                Step.HEAD_RIGHT -> s.copy(yaw = s.yaw + yawSign * headRange)
                Step.HEAD_LEFT -> s.copy(yaw = s.yaw - yawSign * headRange)
                Step.HEAD_DOWN -> s.copy(pitch = s.pitch + pitchSign * headRange)
                Step.HEAD_UP -> s.copy(pitch = s.pitch - pitchSign * headRange)
                Step.TILT_RIGHT -> s.copy(roll = s.roll + rollSign * headRange)
                Step.TILT_LEFT -> s.copy(roll = s.roll - rollSign * headRange)
                Step.EYES_RIGHT -> s.copy(irisX = irisSign * irisRange + n(0.01f), gazeX = blendGaze)
                Step.EYES_LEFT -> s.copy(irisX = -irisSign * irisRange + n(0.01f), gazeX = -blendGaze)
                Step.EYES_DOWN -> s.copy(irisY = irisRange + n(0.01f), gazeY = -blendGaze)
                Step.EYES_UP -> s.copy(irisY = -irisRange + n(0.01f), gazeY = blendGaze)
                Step.BLINK -> s.copy(blinkL = 0.9f, blinkR = 0.88f)
                Step.MOUTH -> s.copy(jaw = 0.7f)
                Step.SMILE -> s.copy(smile = 0.85f)
                Step.BROWS -> s.copy(brows = 0.75f)
                Step.PUFF -> if (canPuff) s.copy(puff = 0.7f) else s
            }
        }
        fun session(): Map<Step, List<Signals>> = Step.values().associateWith { st ->
            List(if (st == Step.NEUTRAL) 90 else 50) { pose(st) }
        }
    }

    @Test fun normal_person_all_good() {
        val rep = Calibrator.compute(Person().session())
        assertTrue(rep.ok); assertTrue(rep.profile.calibrated)
        assertTrue(rep.weak.toString(), rep.weak.isEmpty())
        assertEquals(1f, rep.profile.signYaw, 0f)
    }

    @Test fun inverted_axes_are_learned() {
        val rep = Calibrator.compute(Person(yawSign = -1f, pitchSign = -1f, rollSign = -1f).session())
        assertEquals(-1f, rep.profile.signYaw, 0f)
        assertEquals(-1f, rep.profile.signPitch, 0f)
        assertEquals(-1f, rep.profile.signRoll, 0f)
    }

    @Test fun threshold_sits_between_rest_and_motion() {
        val rep = Calibrator.compute(Person(headRange = 20f).session())
        val th = rep.profile.threshold(Gesture.HEAD_RIGHT)
        assertTrue("th=$th", th in 8f..16f)
        val th2 = Calibrator.compute(Person(headRange = 40f).session()).profile.threshold(Gesture.HEAD_RIGHT)
        assertTrue("bigger range => bigger threshold", th2 > th)
    }

    @Test fun small_range_person_gets_low_threshold_and_can_trigger() {
        val person = Person(headRange = 11f)
        val rep = Calibrator.compute(person.session())
        assertFalse(Gesture.HEAD_RIGHT in rep.weak)
        val s = Sim(GestureEngine(Tuning(profile = rep.profile)))
        s.calibrate(yaw = person.restYaw, pitch = -3f)
        s.run(400) { s.neutral(yaw = person.restYaw + 11f, pitch = -3f) }
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun calibrated_inverted_person_works_end_to_end() {
        val person = Person(yawSign = -1f)
        val rep = Calibrator.compute(person.session())
        val s = Sim(GestureEngine(Tuning(profile = rep.profile)))
        s.calibrate(yaw = person.restYaw, pitch = -3f)
        s.run(400) { s.neutral(yaw = person.restYaw - 25f, pitch = -3f) } // ωμό yaw αρνητικό = ΔΕΞΙΑ γι' αυτόν
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }

    @Test fun iris_chosen_when_it_separates_better() {
        val rep = Calibrator.compute(Person(irisRange = 0.15f, blendGaze = 0.12f).session())
        assertTrue(rep.profile.useIris)
        val rep2 = Calibrator.compute(Person(irisRange = 0.015f, blendGaze = 0.7f).session())
        assertFalse(rep2.profile.useIris)
    }

    @Test fun iris_sign_learned() {
        val rep = Calibrator.compute(Person(irisSign = -1f, blendGaze = 0.05f).session())
        assertTrue(rep.profile.useIris)
        assertEquals(-1f, rep.profile.signEyeX, 0f)
    }

    @Test fun missing_gesture_is_weak_and_safe() {
        val rep = Calibrator.compute(Person(canPuff = false).session())
        assertTrue(Gesture.CHEEK_PUFF in rep.weak)
        assertTrue(rep.profile.threshold(Gesture.CHEEK_PUFF) >= Profile.DEFAULT_THRESHOLDS.getValue(Gesture.CHEEK_PUFF))
        assertTrue(rep.message.contains(Gesture.CHEEK_PUFF.label))
    }

    @Test fun thresholds_always_above_noise() {
        val rep = Calibrator.compute(Person(noise = 4f, headRange = 30f).session())
        assertTrue(rep.profile.threshold(Gesture.HEAD_RIGHT) > 12f)
    }

    @Test fun head_thresholds_are_clamped() {
        val rep = Calibrator.compute(Person(headRange = 80f).session())
        assertTrue(rep.profile.threshold(Gesture.HEAD_RIGHT) <= 30f)
    }

    @Test fun not_enough_face_data_fails_cleanly() {
        val rep = Calibrator.compute(mapOf(Step.NEUTRAL to List(3) { Person().rest() }))
        assertFalse(rep.ok); assertFalse(rep.profile.calibrated)
        assertFalse(Calibrator.compute(emptyMap()).ok)
    }

    @Test fun missing_steps_fall_back_safely() {
        val full = Person().session()
        val rep = Calibrator.compute(full.filterKeys { it == Step.NEUTRAL || it == Step.HEAD_RIGHT })
        assertTrue(rep.ok)
        assertTrue(Gesture.MOUTH_OPEN in rep.weak)
        assertEquals(Profile.DEFAULT_THRESHOLDS.getValue(Gesture.MOUTH_OPEN), rep.profile.threshold(Gesture.MOUTH_OPEN), 0.2f)
    }

    @Test fun calibrated_profile_has_no_false_triggers_at_rest() {
        val person = Person(seed = 9)
        val rep = Calibrator.compute(person.session())
        val s = Sim(GestureEngine(Tuning(profile = rep.profile)))
        val p2 = Person(seed = 10)
        repeat(GestureEngine.CAL_FRAMES) { s.frame(p2.rest()) }; s.fired.clear()
        s.run(5 * 60_000L) { p2.rest() }
        assertTrue(s.fired.toString(), s.fired.isEmpty())
    }

    @Test fun calibrated_profile_detects_every_calibrated_gesture() {
        val person = Person(seed = 3)
        val rep = Calibrator.compute(person.session())
        val s = Sim(GestureEngine(Tuning(profile = rep.profile)))
        repeat(GestureEngine.CAL_FRAMES) { s.frame(person.rest()) }; s.fired.clear()
        val expected = ArrayList<Gesture>()
        for (st in Step.values()) {
            val g = st.gesture ?: continue
            s.run(1200) { person.rest() }
            s.run(700) { person.pose(st) }
            expected += g
        }
        assertEquals(expected, s.fired)
    }

    @Test fun profile_roundtrip() {
        val rep = Calibrator.compute(Person(yawSign = -1f, irisRange = 0.15f, blendGaze = 0.1f).session())
        val back = Profile.parse(rep.profile.serialize())
        assertEquals(rep.profile, back)
    }

    @Test fun profile_parse_is_robust() {
        assertEquals(Profile.DEFAULT, Profile.parse(null))
        assertEquals(Profile.DEFAULT, Profile.parse(""))
        assertEquals(Profile.DEFAULT, Profile.parse("garbage"))
        assertEquals(Profile.DEFAULT, Profile.parse("v1;x;y"))
        val p = Profile.parse("v1;1.0;1.0;1.0;1.0;1.0;false;true;HEAD_RIGHT=-5;UNKNOWN=3;SMILE=0.7")
        assertEquals(14f, p.threshold(Gesture.HEAD_RIGHT), 0f) // αρνητικό αγνοείται
        assertEquals(0.7f, p.threshold(Gesture.SMILE), 1e-4f)
    }

    @Test fun stats_helpers() {
        assertEquals(3f, Calibrator.median(listOf(1f, 3f, 5f)), 0f)
        assertTrue(Calibrator.median(emptyList()).isNaN())
        assertEquals(0f, Calibrator.std(listOf(2f)), 0f)
        assertEquals(1f, Calibrator.std(listOf(1f, 2f, 3f)), 1e-4f)
        assertEquals(2f, Calibrator.median(listOf(Float.NaN, 2f)), 0f)
    }
}
