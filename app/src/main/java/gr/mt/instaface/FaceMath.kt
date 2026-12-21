package gr.mt.instaface

import kotlin.math.asin
import kotlin.math.atan2

/** Μετατροπή αποτελεσμάτων MediaPipe σε Signals. Καθαρή λογική για tests. */
object FaceMath {
    private const val RAD = 57.29578f

    // Σημεία του MediaPipe Face Mesh (478 με ίριδα).
    const val EYE_A_OUT = 33; const val EYE_A_IN = 133; const val EYE_A_TOP = 159; const val EYE_A_BOT = 145; const val IRIS_A = 468
    const val EYE_B_IN = 362; const val EYE_B_OUT = 263; const val EYE_B_TOP = 386; const val EYE_B_BOT = 374; const val IRIS_B = 473

    /** Πίνακας 4x4 (16 τιμές). Επιστρέφει (yaw, pitch). */
    fun yawPitch(m: FloatArray): Pair<Float, Float> {
        require(m.size >= 16)
        val yaw = asin((-m[2]).coerceIn(-1f, 1f)) * RAD
        val pitch = atan2(m[6], m[10]) * RAD
        return yaw to pitch
    }

    fun roll(m: FloatArray): Float = atan2(m[1], m[0]) * RAD

    /**
     * Θέση ίριδας μέσα στο μάτι, -0.5..0.5 περίπου, μέσος όρος δύο ματιών.
     * x/y: συντεταγμένες σημείων (κανονικοποιημένες). Null αν λείπουν σημεία ή είναι εκφυλισμένα.
     */
    fun iris(x: (Int) -> Float, y: (Int) -> Float, count: Int): Pair<Float, Float>? {
        if (count < 478) return null
        fun ratio(v: Float, a: Float, b: Float): Float? {
            val d = b - a
            if (kotlin.math.abs(d) < 1e-4f) return null
            return (v - a) / d - 0.5f
        }
        val ax = ratio(x(IRIS_A), x(EYE_A_OUT), x(EYE_A_IN)) ?: return null
        val bx = ratio(x(IRIS_B), x(EYE_B_IN), x(EYE_B_OUT)) ?: return null
        val ay = ratio(y(IRIS_A), y(EYE_A_TOP), y(EYE_A_BOT)) ?: return null
        val by = ratio(y(IRIS_B), y(EYE_B_TOP), y(EYE_B_BOT)) ?: return null
        val rx = (ax + bx) / 2f
        val ry = (ay + by) / 2f
        if (!rx.isFinite() || !ry.isFinite() || kotlin.math.abs(rx) > 2f || kotlin.math.abs(ry) > 2f) return null
        return rx to ry
    }

    fun faceSize(x: (Int) -> Float, count: Int): Float {
        if (count == 0) return 0f
        var mn = Float.MAX_VALUE; var mx = -Float.MAX_VALUE
        for (i in 0 until count) { val v = x(i); if (v < mn) mn = v; if (v > mx) mx = v }
        return (mx - mn).coerceIn(0f, 1f)
    }

    fun signals(
        blend: Map<String, Float>,
        matrix: FloatArray?,
        iris: Pair<Float, Float>? = null,
        faceSize: Float = 0.4f,
    ): Signals? {
        if (matrix == null || matrix.size < 16 || blend.isEmpty()) return null
        fun b(n: String) = blend[n] ?: 0f
        val (yaw, pitch) = yawPitch(matrix)
        // Ονόματα ARKit: «Out» = προς τα έξω από τη μύτη.
        val gazeX = ((b("eyeLookOutRight") + b("eyeLookInLeft")) - (b("eyeLookOutLeft") + b("eyeLookInRight"))) / 2f
        val gazeY = (b("eyeLookUpLeft") + b("eyeLookUpRight")) / 2f - (b("eyeLookDownLeft") + b("eyeLookDownRight")) / 2f
        val brows = maxOf(b("browInnerUp"), (b("browOuterUpLeft") + b("browOuterUpRight")) / 2f)
        return Signals(
            yaw = yaw, pitch = pitch, gazeX = gazeX, gazeY = gazeY,
            blinkL = b("eyeBlinkLeft"), blinkR = b("eyeBlinkRight"),
            jaw = b("jawOpen"), smile = (b("mouthSmileLeft") + b("mouthSmileRight")) / 2f,
            roll = roll(matrix), brows = brows, puff = b("cheekPuff"),
            irisX = iris?.first ?: Float.NaN, irisY = iris?.second ?: Float.NaN,
            faceSize = faceSize,
        )
    }
}
