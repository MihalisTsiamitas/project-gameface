package gr.mt.instaface

import kotlin.math.asin
import kotlin.math.atan2

/** Μετατροπή αποτελεσμάτων MediaPipe σε Signals. Καθαρή λογική για tests. */
object FaceMath {
    private const val RAD = 57.29578f

    /** Πίνακας 4x4 (16 τιμές). Επιστρέφει (yaw, pitch) σε μοίρες. */
    fun yawPitch(m: FloatArray): Pair<Float, Float> {
        require(m.size >= 16)
        val yaw = asin((-m[2]).coerceIn(-1f, 1f)) * RAD
        val pitch = atan2(m[6], m[10]) * RAD
        return yaw to pitch
    }

    fun signals(blend: Map<String, Float>, matrix: FloatArray?): Signals? {
        if (matrix == null || matrix.size < 16 || blend.isEmpty()) return null
        fun b(n: String) = blend[n] ?: 0f
        val (yaw, pitch) = yawPitch(matrix)
        // Ονόματα ARKit: «Out» = προς τα έξω από τη μύτη. Μάτια δεξιά = δεξί μάτι έξω + αριστερό μέσα.
        val gazeX = ((b("eyeLookOutRight") + b("eyeLookInLeft")) - (b("eyeLookOutLeft") + b("eyeLookInRight"))) / 2f
        val gazeY = (b("eyeLookUpLeft") + b("eyeLookUpRight")) / 2f - (b("eyeLookDownLeft") + b("eyeLookDownRight")) / 2f
        return Signals(
            yaw = yaw, pitch = pitch, gazeX = gazeX, gazeY = gazeY,
            blinkL = b("eyeBlinkLeft"), blinkR = b("eyeBlinkRight"),
            jaw = b("jawOpen"), smile = (b("mouthSmileLeft") + b("mouthSmileRight")) / 2f,
        )
    }
}
