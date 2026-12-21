package gr.mt.instaface

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class FaceMathV2Test {
    private fun rollMatrix(deg: Float): FloatArray {
        val r = Math.toRadians(deg.toDouble()); val c = cos(r).toFloat(); val s = sin(r).toFloat()
        return floatArrayOf(c,s,0f,0f, -s,c,0f,0f, 0f,0f,1f,0f, 0f,0f,0f,1f)
    }

    @Test fun roll_magnitude() {
        for (d in listOf(-25f, 0f, 18f)) assertEquals(d, FaceMath.roll(rollMatrix(d)), 0.1f)
    }

    /** Ψεύτικα 478 σημεία με τα μάτια σε γνωστές θέσεις. */
    private fun landmarks(irisShiftX: Float, irisShiftY: Float = 0f): Pair<FloatArray, FloatArray> {
        val x = FloatArray(478) { 0.5f }; val y = FloatArray(478) { 0.5f }
        x[FaceMath.EYE_A_OUT] = 0.30f; x[FaceMath.EYE_A_IN] = 0.40f
        y[FaceMath.EYE_A_TOP] = 0.40f; y[FaceMath.EYE_A_BOT] = 0.44f
        x[FaceMath.EYE_B_IN] = 0.60f; x[FaceMath.EYE_B_OUT] = 0.70f
        y[FaceMath.EYE_B_TOP] = 0.40f; y[FaceMath.EYE_B_BOT] = 0.44f
        x[FaceMath.IRIS_A] = 0.35f + irisShiftX; y[FaceMath.IRIS_A] = 0.42f + irisShiftY
        x[FaceMath.IRIS_B] = 0.65f + irisShiftX; y[FaceMath.IRIS_B] = 0.42f + irisShiftY
        x[0] = 0.2f; x[1] = 0.8f
        return x to y
    }

    @Test fun iris_centered_is_zero() {
        val (x, y) = landmarks(0f)
        val (ix, iy) = FaceMath.iris({ x[it] }, { y[it] }, 478)!!
        assertEquals(0f, ix, 1e-4f); assertEquals(0f, iy, 1e-4f)
    }

    @Test fun iris_shift_changes_sign_consistently() {
        val (x, y) = landmarks(0.02f, 0.01f)
        val (ix, iy) = FaceMath.iris({ x[it] }, { y[it] }, 478)!!
        assertTrue(ix > 0.15f); assertTrue(iy > 0.2f)
        val (x2, y2) = landmarks(-0.02f)
        assertTrue(FaceMath.iris({ x2[it] }, { y2[it] }, 478)!!.first < -0.15f)
    }

    @Test fun iris_needs_478_points_and_valid_eyes() {
        val (x, y) = landmarks(0f)
        assertNull(FaceMath.iris({ x[it] }, { y[it] }, 468))
        x[FaceMath.EYE_A_IN] = x[FaceMath.EYE_A_OUT]
        assertNull(FaceMath.iris({ x[it] }, { y[it] }, 478))
    }

    @Test fun face_size() {
        val (x, _) = landmarks(0f)
        assertEquals(0.6f, FaceMath.faceSize({ x[it] }, 478), 1e-4f)
        assertEquals(0f, FaceMath.faceSize({ 0f }, 0), 0f)
    }

    @Test fun signals_carry_new_fields() {
        val id = floatArrayOf(1f,0f,0f,0f, 0f,1f,0f,0f, 0f,0f,1f,0f, 0f,0f,0f,1f)
        val s = FaceMath.signals(mapOf("browInnerUp" to 0.7f, "cheekPuff" to 0.6f), id, 0.1f to -0.05f, 0.3f)!!
        assertEquals(0.7f, s.brows, 0f); assertEquals(0.6f, s.puff, 0f)
        assertEquals(0.1f, s.irisX, 0f); assertEquals(-0.05f, s.irisY, 0f); assertEquals(0.3f, s.faceSize, 0f)
        val s2 = FaceMath.signals(mapOf("jawOpen" to 0.1f), id)!!
        assertTrue(s2.irisX.isNaN())
    }
}
