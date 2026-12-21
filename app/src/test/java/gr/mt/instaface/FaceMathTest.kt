package gr.mt.instaface

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class FaceMathTest {
    private fun identity() = floatArrayOf(1f,0f,0f,0f, 0f,1f,0f,0f, 0f,0f,1f,0f, 0f,0f,0f,1f)

    /** Περιστροφή γύρω από Y (yaw), column-major. */
    private fun yawMatrix(deg: Float): FloatArray {
        val r = Math.toRadians(deg.toDouble()); val c = cos(r).toFloat(); val s = sin(r).toFloat()
        return floatArrayOf(c,0f,-s,0f, 0f,1f,0f,0f, s,0f,c,0f, 0f,0f,0f,1f)
    }

    /** Περιστροφή γύρω από X (pitch), column-major. */
    private fun pitchMatrix(deg: Float): FloatArray {
        val r = Math.toRadians(deg.toDouble()); val c = cos(r).toFloat(); val s = sin(r).toFloat()
        return floatArrayOf(1f,0f,0f,0f, 0f,c,s,0f, 0f,-s,c,0f, 0f,0f,0f,1f)
    }

    @Test fun identity_is_zero() {
        val (y, p) = FaceMath.yawPitch(identity()); assertEquals(0f, y, 1e-3f); assertEquals(0f, p, 1e-3f)
    }

    @Test fun yaw_magnitude_is_correct() {
        for (d in listOf(-40f, -15f, 10f, 30f)) {
            val (y, p) = FaceMath.yawPitch(yawMatrix(d))
            assertEquals(d, y, 0.1f); assertEquals(0f, p, 0.1f)
        }
    }

    @Test fun pitch_magnitude_is_correct() {
        for (d in listOf(-30f, 20f)) {
            val (y, p) = FaceMath.yawPitch(pitchMatrix(d))
            assertEquals(d, p, 0.1f); assertEquals(0f, y, 0.1f)
        }
    }

    @Test fun bad_matrix_values_do_not_crash() {
        val m = identity(); m[2] = 5f
        assertTrue(FaceMath.yawPitch(m).first.isFinite())
    }

    @Test fun missing_data_gives_null() {
        assertNull(FaceMath.signals(emptyMap(), identity()))
        assertNull(FaceMath.signals(mapOf("jawOpen" to 1f), null))
        assertNull(FaceMath.signals(mapOf("jawOpen" to 1f), FloatArray(4)))
    }

    @Test fun gaze_right_and_left() {
        val right = FaceMath.signals(mapOf("eyeLookOutRight" to 0.8f, "eyeLookInLeft" to 0.8f), identity())!!
        assertTrue(right.gazeX > 0.7f)
        val left = FaceMath.signals(mapOf("eyeLookOutLeft" to 0.8f, "eyeLookInRight" to 0.8f), identity())!!
        assertTrue(left.gazeX < -0.7f)
    }

    @Test fun gaze_up_and_down() {
        val down = FaceMath.signals(mapOf("eyeLookDownLeft" to 0.7f, "eyeLookDownRight" to 0.7f), identity())!!
        assertTrue(down.gazeY < -0.6f)
        val up = FaceMath.signals(mapOf("eyeLookUpLeft" to 0.7f, "eyeLookUpRight" to 0.7f), identity())!!
        assertTrue(up.gazeY > 0.6f)
    }

    @Test fun blink_jaw_smile_are_passed_through() {
        val s = FaceMath.signals(mapOf("eyeBlinkLeft" to 0.9f, "eyeBlinkRight" to 0.1f, "jawOpen" to 0.5f,
            "mouthSmileLeft" to 0.6f, "mouthSmileRight" to 0.8f), identity())!!
        assertEquals(0.9f, s.blinkL, 0f); assertEquals(0.1f, s.blinkR, 0f)
        assertEquals(0.5f, s.jaw, 0f); assertEquals(0.7f, s.smile, 1e-4f)
    }

    @Test fun pipeline_from_mediapipe_to_gesture() {
        val s = Sim(); s.calibrate()
        repeat(10) { s.frame(FaceMath.signals(mapOf("eyeBlinkLeft" to 0.05f), yawMatrix(25f))) }
        assertEquals(listOf(Gesture.HEAD_RIGHT), s.fired)
    }
}
