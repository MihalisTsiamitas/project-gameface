package gr.mt.instaface

/**
 * Προσωπικό προφίλ από τη βαθμονόμηση: πρόσημα αξόνων, όριο ανά κίνηση και ποια πηγή
 * για τα μάτια (ίριδα ή blendshapes) ξεχωρίζει καλύτερα στο συγκεκριμένο πρόσωπο.
 */
data class Profile(
    val signYaw: Float = 1f,
    val signPitch: Float = 1f,
    val signRoll: Float = 1f,
    val signEyeX: Float = 1f,
    val signEyeY: Float = 1f,
    val useIris: Boolean = false,
    val thresholds: Map<Gesture, Float> = DEFAULT_THRESHOLDS,
    val calibrated: Boolean = false,
) {
    fun threshold(g: Gesture) = thresholds[g] ?: DEFAULT_THRESHOLDS.getValue(g)

    fun serialize(): String = buildString {
        append("v1;").append(signYaw).append(';').append(signPitch).append(';').append(signRoll).append(';')
        append(signEyeX).append(';').append(signEyeY).append(';').append(useIris).append(';').append(calibrated)
        for ((g, v) in thresholds) append(';').append(g.name).append('=').append(v)
    }

    companion object {
        val DEFAULT_THRESHOLDS: Map<Gesture, Float> = mapOf(
            Gesture.HEAD_RIGHT to 14f, Gesture.HEAD_LEFT to 14f,
            Gesture.HEAD_DOWN to 14f, Gesture.HEAD_UP to 14f,
            Gesture.TILT_RIGHT to 14f, Gesture.TILT_LEFT to 14f,
            Gesture.EYES_RIGHT to 0.45f, Gesture.EYES_LEFT to 0.45f,
            Gesture.EYES_DOWN to 0.45f, Gesture.EYES_UP to 0.45f,
            Gesture.LONG_BLINK to 0.5f,
            Gesture.WINK_LEFT to 0.45f, Gesture.WINK_RIGHT to 0.45f,
            Gesture.MOUTH_OPEN to 0.45f, Gesture.SMILE to 0.6f,
            Gesture.BROWS_UP to 0.5f, Gesture.CHEEK_PUFF to 0.5f,
        )
        val DEFAULT = Profile()

        fun parse(s: String?): Profile {
            if (s.isNullOrBlank() || !s.startsWith("v1;")) return DEFAULT
            return try {
                val p = s.split(';')
                val th = HashMap(DEFAULT_THRESHOLDS)
                for (kv in p.drop(8)) {
                    val (k, v) = kv.split('=')
                    val g = Gesture.values().firstOrNull { it.name == k } ?: continue
                    val f = v.toFloat()
                    if (f.isFinite() && f > 0f) th[g] = f
                }
                Profile(
                    signYaw = sign(p[1]), signPitch = sign(p[2]), signRoll = sign(p[3]),
                    signEyeX = sign(p[4]), signEyeY = sign(p[5]),
                    useIris = p[6].toBoolean(), calibrated = p[7].toBoolean(), thresholds = th,
                )
            } catch (_: Exception) { DEFAULT }
        }

        private fun sign(x: String) = if (x.toFloat() < 0f) -1f else 1f
    }
}

/** Ουδέτερη θέση (μετριέται σε κάθε είσοδο στο Instagram). */
data class Neutral(
    val yaw: Float = 0f, val pitch: Float = 0f, val roll: Float = 0f,
    val eyeX: Float = 0f, val eyeY: Float = 0f,
)

/** Υπολογισμός «πόσο έντονη» είναι κάθε κίνηση: ένα νούμερο, θετικό προς την κατεύθυνση της κίνησης. */
object Features {
    // Δεν ανακατεύουμε πηγές: αν το προφίλ λέει ίριδα και λείπει, το καρέ δεν έχει «μάτια» (NaN).
    fun eyeX(s: Signals, p: Profile) = if (p.useIris) s.irisX else s.gazeX
    fun eyeY(s: Signals, p: Profile) = if (p.useIris) s.irisY else s.gazeY

    fun value(g: Gesture, s: Signals, n: Neutral, p: Profile): Float {
        val dYaw = (s.yaw - n.yaw) * p.signYaw
        val dPitch = (s.pitch - n.pitch) * p.signPitch
        val dRoll = (s.roll - n.roll) * p.signRoll
        val dEx = (eyeX(s, p) - n.eyeX) * p.signEyeX
        val dEy = (eyeY(s, p) - n.eyeY) * p.signEyeY
        return when (g) {
            Gesture.HEAD_RIGHT -> dYaw
            Gesture.HEAD_LEFT -> -dYaw
            Gesture.HEAD_DOWN -> dPitch
            Gesture.HEAD_UP -> -dPitch
            Gesture.TILT_RIGHT -> dRoll
            Gesture.TILT_LEFT -> -dRoll
            Gesture.EYES_RIGHT -> dEx
            Gesture.EYES_LEFT -> -dEx
            Gesture.EYES_UP -> dEy
            Gesture.EYES_DOWN -> -dEy
            Gesture.LONG_BLINK -> minOf(s.blinkL, s.blinkR)
            Gesture.WINK_LEFT -> s.blinkL - s.blinkR
            Gesture.WINK_RIGHT -> s.blinkR - s.blinkL
            Gesture.MOUTH_OPEN -> s.jaw
            Gesture.SMILE -> s.smile
            Gesture.BROWS_UP -> s.brows
            Gesture.CHEEK_PUFF -> s.puff
        }
    }
}
