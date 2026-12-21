package gr.mt.instaface

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** Μεγάλες προσομοιώσεις: ρεαλιστικός θόρυβος χωρίς πρόθεση => 0 ψευδείς κινήσεις. */
class NoiseSimulationTest {

    private fun noisy(r: Random, s: Sim, t: Long): Signals {
        val blinking = (t % 3500) < 140 // κανονικό βλεφάρισμα κάθε 3.5s
        return Signals(
            yaw = r.nextFloat() * 6f - 3f,
            pitch = r.nextFloat() * 6f - 3f,
            gazeX = r.nextFloat() * 0.5f - 0.25f,
            gazeY = r.nextFloat() * 0.5f - 0.25f,
            blinkL = if (blinking) 0.85f else r.nextFloat() * 0.15f,
            blinkR = if (blinking) 0.85f else r.nextFloat() * 0.15f,
            jaw = r.nextFloat() * 0.2f,
            smile = r.nextFloat() * 0.3f,
        )
    }

    @Test fun ten_minutes_of_idle_watching_has_no_false_triggers() {
        for (seed in 1..5) {
            val r = Random(seed)
            val s = Sim(); s.calibrate()
            s.run(10 * 60_000L) { t -> noisy(r, s, t) }
            assertTrue("seed $seed: ${s.fired}", s.fired.isEmpty())
        }
    }

    @Test fun reading_captions_quick_glances_do_not_trigger() {
        // Γρήγορες ματιές δεξιά-αριστερά (διάβασμα) ~120ms η καθεμία.
        val r = Random(7)
        val s = Sim(); s.calibrate()
        s.run(5 * 60_000L) { t ->
            val phase = (t / 120) % 4
            val gx = when (phase) { 0L -> 0.6f; 2L -> -0.6f; else -> 0f }
            noisy(r, s, t).copy(gazeX = gx)
        }
        assertTrue(s.fired.toString(), s.fired.isEmpty())
    }

    @Test fun intentional_gestures_are_detected_in_noise() {
        val r = Random(11)
        val s = Sim(); s.calibrate()
        val plan = listOf(
            Gesture.HEAD_RIGHT, Gesture.HEAD_LEFT, Gesture.HEAD_DOWN, Gesture.HEAD_UP,
            Gesture.EYES_RIGHT, Gesture.EYES_LEFT, Gesture.LONG_BLINK,
        )
        for (g in plan) {
            s.run(1500) { t -> noisy(r, s, t).copy(blinkL = 0.05f, blinkR = 0.05f) }
            s.run(600) { t ->
                val n = noisy(r, s, t).copy(blinkL = 0.05f, blinkR = 0.05f)
                when (g) {
                    Gesture.HEAD_RIGHT -> n.copy(yaw = 25f)
                    Gesture.HEAD_LEFT -> n.copy(yaw = -25f)
                    Gesture.HEAD_DOWN -> n.copy(pitch = 25f)
                    Gesture.HEAD_UP -> n.copy(pitch = -25f)
                    Gesture.EYES_RIGHT -> n.copy(gazeX = 0.75f)
                    Gesture.EYES_LEFT -> n.copy(gazeX = -0.75f)
                    Gesture.LONG_BLINK -> n.copy(blinkL = 0.9f, blinkR = 0.9f)
                    else -> n
                }
            }
        }
        assertEquals(plan, s.fired)
    }

    @Test fun rapid_story_skipping_works() {
        // 10 γρήγορες κινήσεις κεφαλιού δεξιά (κάθε 700ms) => 10 επόμενα stories.
        val s = Sim(); s.calibrate()
        repeat(10) {
            s.run(250) { s.neutral(yaw = 24f) }
            s.run(450) { s.neutral() }
        }
        assertEquals(List(10) { Gesture.HEAD_RIGHT }, s.fired)
    }

    @Test fun jittery_face_detection_dropouts_do_not_trigger() {
        val r = Random(3)
        val s = Sim(); s.calibrate()
        s.run(3 * 60_000L) { t -> if (r.nextFloat() < 0.15f) null else noisy(r, s, t) }
        assertTrue(s.fired.toString(), s.fired.isEmpty())
    }
}
