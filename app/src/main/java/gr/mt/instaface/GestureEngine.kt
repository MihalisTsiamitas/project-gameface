package gr.mt.instaface

import kotlin.math.abs
import kotlin.math.max

/**
 * Μετατρέπει τη ροή από Signals σε διακριτές κινήσεις.
 * Καθαρή λογική χωρίς Android: δοκιμάζεται με unit tests.
 *
 * Κανόνες αξιοπιστίας:
 *  - Βαθμονόμηση: τα πρώτα CAL_FRAMES καρέ ορίζουν την «ουδέτερη» θέση του κεφαλιού.
 *  - Κεφάλι: πυροδοτεί ΜΙΑ φορά όταν περάσει το όριο και ξαναοπλίζεται μόνο όταν επιστρέψει στο κέντρο.
 *  - Μάτια/πρόσωπο: η συνθήκη πρέπει να κρατήσει holdMs (φιλτράρει γρήγορες ματιές και κανονικά βλεφαρίσματα).
 *  - Τα μάτια αγνοούνται όσο το κεφάλι είναι γυρισμένο (τα μάτια αντισταθμίζουν την περιστροφή).
 *  - Τα μάτια αγνοούνται όσο είναι μισόκλειστα (το βλεφάρισμα μοιάζει με «κάτω»).
 *  - Cooldown μετά από κάθε κίνηση.
 *  - Μικρή αργή διόρθωση της ουδέτερης θέσης όσο το κεφάλι είναι κοντά στο κέντρο.
 */
class GestureEngine(var tuning: Tuning = Tuning()) {

    companion object {
        const val CAL_FRAMES = 12
        const val LONG_BLINK_MS = 450L
        const val DRIFT = 0.01f
        const val EYES_CLOSED_MAX = 0.35f
    }

    private var calibN = 0
    private var sumYaw = 0f
    private var sumPitch = 0f
    var neutralYaw = 0f; private set
    var neutralPitch = 0f; private set

    private var headArmed = true
    private val since = HashMap<Gesture, Long>()
    private val fired = HashSet<Gesture>()
    private var lastFire = Long.MIN_VALUE / 2

    // Για προβολή στο debug.
    var dx = 0f; private set
    var dy = 0f; private set
    var gx = 0f; private set
    var gy = 0f; private set

    val calibrating: Boolean get() = calibN < CAL_FRAMES

    fun recalibrate() {
        calibN = 0; sumYaw = 0f; sumPitch = 0f
        headArmed = true
        since.clear(); fired.clear()
    }

    /** Όταν χάνεται το πρόσωπο ή κλείνει η κάμερα: τίποτα δεν μένει «μισό». */
    fun reset() {
        since.clear(); fired.clear()
        headArmed = false // χρειάζεται επιστροφή στο κέντρο πριν την επόμενη κίνηση κεφαλιού
    }

    fun update(t: Long, s: Signals?): Gesture? {
        if (s == null) { reset(); return null }
        if (!s.isFinite()) return null

        if (calibN < CAL_FRAMES) {
            sumYaw += s.yaw; sumPitch += s.pitch; calibN++
            if (calibN == CAL_FRAMES) {
                neutralYaw = sumYaw / CAL_FRAMES
                neutralPitch = sumPitch / CAL_FRAMES
                headArmed = true
            }
            return null
        }

        val tu = tuning
        val th = tu.headDeg
        dx = (s.yaw - neutralYaw) * (if (tu.invertHeadX) -1f else 1f)
        dy = (s.pitch - neutralPitch) * (if (tu.invertHeadY) -1f else 1f)
        gx = s.gazeX * (if (tu.invertEyesX) -1f else 1f)
        gy = s.gazeY

        // Αργή διόρθωση της ουδέτερης θέσης (στάση σώματος που αλλάζει σιγά-σιγά).
        if (abs(dx) < th * 0.3f && abs(dy) < th * 0.3f) {
            neutralYaw += DRIFT * (s.yaw - neutralYaw)
            neutralPitch += DRIFT * (s.pitch - neutralPitch)
        }

        val headNeutral = abs(dx) < th * 0.4f && abs(dy) < th * 0.4f
        if (headNeutral) headArmed = true
        val cooling = t - lastFire < tu.cooldownMs

        var out: Gesture? = null

        // 1) Κεφάλι (προτεραιότητα).
        if (headArmed && !cooling) {
            val g = when {
                abs(dx) >= abs(dy) && dx > th -> Gesture.HEAD_RIGHT
                abs(dx) >= abs(dy) && dx < -th -> Gesture.HEAD_LEFT
                abs(dy) > abs(dx) && dy > th -> Gesture.HEAD_DOWN
                abs(dy) > abs(dx) && dy < -th -> Gesture.HEAD_UP
                else -> null
            }
            if (g != null) {
                headArmed = false
                if (g in tu.enabled) out = g
            }
        }

        // 2) Κινήσεις που πρέπει να «κρατήσουν».
        val eyesOpen = (s.blinkL + s.blinkR) / 2f < EYES_CLOSED_MAX
        val eyesUsable = headNeutral && eyesOpen
        for (g in HELD) {
            val active = g in tu.enabled && when (g) {
                Gesture.EYES_RIGHT -> eyesUsable && gx > tu.gaze
                Gesture.EYES_LEFT -> eyesUsable && gx < -tu.gaze
                Gesture.EYES_UP -> eyesUsable && gy > tu.gaze
                Gesture.EYES_DOWN -> eyesUsable && gy < -tu.gaze
                Gesture.LONG_BLINK -> s.blinkL > 0.5f && s.blinkR > 0.5f
                Gesture.WINK_LEFT -> s.blinkL > 0.6f && s.blinkR < 0.25f
                Gesture.WINK_RIGHT -> s.blinkR > 0.6f && s.blinkL < 0.25f
                Gesture.MOUTH_OPEN -> s.jaw > 0.45f
                Gesture.SMILE -> s.smile > 0.6f
                else -> false
            }
            if (!active) { since.remove(g); fired.remove(g); continue }
            val start = since.getOrPut(g) { t }
            val need = if (g == Gesture.LONG_BLINK) max(LONG_BLINK_MS, tu.holdMs) else tu.holdMs
            if (out == null && !cooling && g !in fired && t - start >= need) {
                out = g
                fired += g
            }
        }

        if (out != null) lastFire = t
        return out
    }

    private val HELD = listOf(
        Gesture.LONG_BLINK, Gesture.WINK_LEFT, Gesture.WINK_RIGHT,
        Gesture.EYES_RIGHT, Gesture.EYES_LEFT, Gesture.EYES_DOWN, Gesture.EYES_UP,
        Gesture.MOUTH_OPEN, Gesture.SMILE,
    )

    private fun Signals.isFinite() = listOf(yaw, pitch, gazeX, gazeY, blinkL, blinkR, jaw, smile).all { it.isFinite() }
}
