package gr.mt.instaface

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Μετατρέπει τη ροή από Signals σε διακριτές κινήσεις. Καθαρή λογική, χωρίς Android.
 *
 *  - Ουδέτερη θέση: τα πρώτα CAL_FRAMES καρέ σε κάθε είσοδο, με αργή αυτόματη διόρθωση μετά.
 *  - Όρια: από το προσωπικό Profile (βαθμονόμηση), επί την ευαισθησία.
 *  - Αυτόματη προσαρμογή: μετρά τον θόρυβο κάθε σήματος όταν δεν κάνεις τίποτα
 *    και ανεβάζει το όριο (έως +50%) αν η κάμερα/το φως είναι «θορυβώδη».
 *  - One Euro filter στις γωνίες και στο βλέμμα.
 *  - Κεφάλι: μία φορά, επανόπλιση μόνο στο κέντρο. Μάτια/πρόσωπο: κράτημα holdMs.
 *  - Τα μάτια αγνοούνται όταν το κεφάλι είναι γυρισμένο ή τα μάτια μισόκλειστα.
 */
class GestureEngine(tuning: Tuning = Tuning()) {

    companion object {
        const val CAL_FRAMES = 12
        const val LONG_BLINK_MS = 450L
        const val DRIFT = 0.01f
        const val EYES_CLOSED_MAX = 0.35f
        const val REARM = 0.4f
        const val NOISE_ALPHA = 0.01f
        const val NOISE_K = 3f
        const val MAX_ADAPT = 1.5f
        private val HEAD = Gesture.values().filter { it.kind == Kind.HEAD }
        private val EYES = Gesture.values().filter { it.kind == Kind.EYES }
        private val HELD = listOf(
            Gesture.LONG_BLINK, Gesture.WINK_LEFT, Gesture.WINK_RIGHT,
            Gesture.EYES_RIGHT, Gesture.EYES_LEFT, Gesture.EYES_DOWN, Gesture.EYES_UP,
            Gesture.MOUTH_OPEN, Gesture.SMILE, Gesture.BROWS_UP, Gesture.CHEEK_PUFF,
        )
    }

    var tuning: Tuning = tuning
        set(v) {
            val profileChanged = v.profile != field.profile
            field = v
            if (profileChanged) recalibrate()
        }

    private val fYaw = OneEuro(1f, 0.05f)
    private val fPitch = OneEuro(1f, 0.05f)
    private val fRoll = OneEuro(1f, 0.05f)
    private val fGx = OneEuro(1.5f, 0.6f)
    private val fGy = OneEuro(1.5f, 0.6f)
    private val fIx = OneEuro(1.5f, 2f)
    private val fIy = OneEuro(1.5f, 2f)

    private var calibN = 0
    private var eyeN = 0
    private var sum = FloatArray(5)
    var neutral = Neutral(); private set

    private var headArmed = true
    private val since = HashMap<Gesture, Long>()
    private val fired = HashSet<Gesture>()
    private val noise = HashMap<Gesture, Float>()
    private var lastFire = Long.MIN_VALUE / 2
    private var lastActive = 0L
    private val f = HashMap<Gesture, Float>()

    // Για debug.
    var dx = 0f; private set
    var dy = 0f; private set
    var gx = 0f; private set
    var gy = 0f; private set
    var lastSignals: Signals? = null; private set

    val calibrating: Boolean get() = calibN < CAL_FRAMES

    fun recalibrate() {
        calibN = 0; eyeN = 0; sum = FloatArray(5)
        headArmed = true
        since.clear(); fired.clear()
        listOf(fYaw, fPitch, fRoll, fGx, fGy, fIx, fIy).forEach { it.reset() }
    }

    fun reset() {
        since.clear(); fired.clear()
        headArmed = false
        listOf(fYaw, fPitch, fRoll, fGx, fGy, fIx, fIy).forEach { it.reset() }
    }

    fun idleMs(t: Long) = t - lastActive

    /** Το τρέχον όριο (με ευαισθησία και αυτόματη προσαρμογή). */
    fun threshold(g: Gesture): Float {
        val base = tuning.profile.threshold(g) * 100f / tuning.sensitivity.coerceIn(30, 300)
        val n = noise[g] ?: 0f
        return min(max(base, NOISE_K * n), base * MAX_ADAPT)
    }

    private fun baseThreshold(g: Gesture) = tuning.profile.threshold(g) * 100f / tuning.sensitivity.coerceIn(30, 300)

    fun update(t: Long, raw: Signals?): Gesture? {
        if (raw == null) { reset(); return null }
        if (!raw.finite()) return null
        val p = tuning.profile
        val s = raw.copy(
            yaw = fYaw.filter(raw.yaw, t), pitch = fPitch.filter(raw.pitch, t), roll = fRoll.filter(raw.roll, t),
            gazeX = fGx.filter(raw.gazeX, t), gazeY = fGy.filter(raw.gazeY, t),
            irisX = if (raw.irisX.isFinite()) fIx.filter(raw.irisX, t) else Float.NaN,
            irisY = if (raw.irisY.isFinite()) fIy.filter(raw.irisY, t) else Float.NaN,
        )
        lastSignals = s
        val ex = Features.eyeX(s, p)
        val ey = Features.eyeY(s, p)
        val eyeOk = ex.isFinite() && ey.isFinite()

        // Τα μάτια βαθμονομούνται χωριστά: αν λείπει η ίριδα, το κεφάλι δουλεύει κανονικά.
        if (eyeOk && eyeN < CAL_FRAMES) {
            sum[3] += ex; sum[4] += ey; eyeN++
            if (eyeN == CAL_FRAMES) neutral = neutral.copy(eyeX = sum[3] / CAL_FRAMES, eyeY = sum[4] / CAL_FRAMES)
        }
        if (calibN < CAL_FRAMES) {
            sum[0] += s.yaw; sum[1] += s.pitch; sum[2] += s.roll
            calibN++
            if (calibN == CAL_FRAMES) {
                val k = CAL_FRAMES.toFloat()
                neutral = neutral.copy(yaw = sum[0] / k, pitch = sum[1] / k, roll = sum[2] / k)
                headArmed = true
            }
            lastActive = t
            return null
        }
        val eyesReady = eyeOk && eyeN >= CAL_FRAMES

        for (g in Gesture.values()) f[g] = Features.value(g, s, neutral, p)
        dx = f.getValue(Gesture.HEAD_RIGHT); dy = f.getValue(Gesture.HEAD_DOWN)
        gx = f.getValue(Gesture.EYES_RIGHT); gy = f.getValue(Gesture.EYES_UP)

        val headNeutral = HEAD.all { f.getValue(it) < REARM * baseThreshold(it) }
        val eyesCentered = EYES.all { f.getValue(it) < REARM * baseThreshold(it) }

        // Αργή διόρθωση ουδέτερης θέσης.
        if (HEAD.all { f.getValue(it) < 0.3f * baseThreshold(it) }) {
            neutral = neutral.copy(
                yaw = neutral.yaw + DRIFT * (s.yaw - neutral.yaw),
                pitch = neutral.pitch + DRIFT * (s.pitch - neutral.pitch),
                roll = neutral.roll + DRIFT * (s.roll - neutral.roll),
            )
        }
        if (eyesReady && eyesCentered && headNeutral) {
            neutral = neutral.copy(eyeX = neutral.eyeX + DRIFT * (ex - neutral.eyeX), eyeY = neutral.eyeY + DRIFT * (ey - neutral.eyeY))
        }

        // Θόρυβος ανά σήμα, μόνο όσο δεν γίνεται κίνηση.
        var anyActive = !headNeutral
        for (g in Gesture.values()) {
            val v = f.getValue(g)
            val base = baseThreshold(g)
            if (v > 0.5f * base) anyActive = true
            else if (g.kind != Kind.EYES || eyesReady) {
                val n0 = noise[g] ?: 0f
                noise[g] = n0 + NOISE_ALPHA * (abs(v) - n0)
            }
        }
        if (anyActive) lastActive = t

        if (headNeutral) headArmed = true
        val cooling = t - lastFire < tuning.cooldownMs
        val enabled = tuning.enabled
        var out: Gesture? = null

        // 1) Κεφάλι: η πιο έντονη κατεύθυνση.
        if (headArmed && !cooling) {
            val best = HEAD.filter { f.getValue(it) > threshold(it) }
                .maxByOrNull { f.getValue(it) / threshold(it) }
            if (best != null) {
                headArmed = false
                if (best in enabled) out = best
            }
        }

        // 2) Κινήσεις που κρατάνε.
        val eyesOpen = (s.blinkL + s.blinkR) / 2f < EYES_CLOSED_MAX
        val eyesUsable = headNeutral && eyesOpen && eyesReady
        val bestEye = EYES.maxByOrNull { f.getValue(it) / threshold(it) }
        for (g in HELD) {
            val v = f.getValue(g)
            val active = g in enabled && v > threshold(g) && when (g.kind) {
                Kind.EYES -> eyesUsable && g == bestEye
                else -> if (g == Gesture.BROWS_UP) headNeutral else true
            }
            if (!active) { since.remove(g); fired.remove(g); continue }
            val start = since.getOrPut(g) { t }
            val need = if (g == Gesture.LONG_BLINK) max(LONG_BLINK_MS, tuning.holdMs) else tuning.holdMs
            if (out == null && !cooling && g !in fired && t - start >= need) {
                out = g
                fired += g
            }
        }

        if (out != null) lastFire = t
        return out
    }

    private fun Signals.finite() = listOf(yaw, pitch, roll, gazeX, gazeY, blinkL, blinkR, jaw, smile, brows, puff)
        .all { it.isFinite() }
}
