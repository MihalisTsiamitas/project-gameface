package gr.mt.instaface

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Οδηγούμενη βαθμονόμηση (ιδέα από WebGazer/GazeTracking/Gameface):
 * για κάθε βήμα μαζεύουμε καρέ, βρίσκουμε πρόσημα αξόνων, διαλέγουμε ίριδα ή blendshapes
 * για τα μάτια (ό,τι ξεχωρίζει καλύτερα) και ορίζουμε όριο στο ~55% της απόστασης
 * ανάμεσα στο «χαλαρό» και στην κίνησή σου, πάντα πάνω από τον θόρυβό σου.
 */
object Calibrator {

    enum class Step(val instruction: String, val gesture: Gesture?) {
        NEUTRAL("Κοίτα ίσια την οθόνη, χαλαρά", null),
        HEAD_RIGHT("Γύρνα το κεφάλι ΔΕΞΙΑ και κράτα", Gesture.HEAD_RIGHT),
        HEAD_LEFT("Γύρνα το κεφάλι ΑΡΙΣΤΕΡΑ και κράτα", Gesture.HEAD_LEFT),
        HEAD_DOWN("Γείρε το κεφάλι ΚΑΤΩ (σαν νεύμα) και κράτα", Gesture.HEAD_DOWN),
        HEAD_UP("Σήκωσε το κεφάλι ΠΑΝΩ και κράτα", Gesture.HEAD_UP),
        TILT_RIGHT("Γείρε το αυτί προς τον ΔΕΞΙ ώμο", Gesture.TILT_RIGHT),
        TILT_LEFT("Γείρε το αυτί προς τον ΑΡΙΣΤΕΡΟ ώμο", Gesture.TILT_LEFT),
        EYES_RIGHT("Κεφάλι ακίνητο – κοίτα με τα μάτια ΔΕΞΙΑ", Gesture.EYES_RIGHT),
        EYES_LEFT("Κεφάλι ακίνητο – κοίτα με τα μάτια ΑΡΙΣΤΕΡΑ", Gesture.EYES_LEFT),
        EYES_DOWN("Κεφάλι ακίνητο – κοίτα με τα μάτια ΚΑΤΩ", Gesture.EYES_DOWN),
        EYES_UP("Κεφάλι ακίνητο – κοίτα με τα μάτια ΠΑΝΩ", Gesture.EYES_UP),
        BLINK("Κλείσε τα μάτια", Gesture.LONG_BLINK),
        MOUTH("Άνοιξε το στόμα", Gesture.MOUTH_OPEN),
        SMILE("Χαμογέλα πλατιά", Gesture.SMILE),
        BROWS("Σήκωσε τα φρύδια", Gesture.BROWS_UP),
        PUFF("Φούσκωσε τα μάγουλα", Gesture.CHEEK_PUFF);
    }

    data class Report(
        val profile: Profile,
        val quality: Map<Gesture, Float>,
        val weak: Set<Gesture>,
        val ok: Boolean,
        val message: String,
    )

    private fun minSep(g: Gesture, iris: Boolean) = when (g.kind) {
        Kind.HEAD -> 6f
        Kind.EYES -> if (iris) 0.04f else 0.15f
        Kind.FACE -> 0.2f
    }

    fun median(v: List<Float>): Float = percentile(v, 0.5f)

    fun percentile(v: List<Float>, q: Float): Float {
        val s = v.filter { it.isFinite() }.sorted()
        if (s.isEmpty()) return Float.NaN
        val i = ((s.size - 1) * q).toInt().coerceIn(0, s.size - 1)
        return s[i]
    }

    fun std(v: List<Float>): Float {
        val s = v.filter { it.isFinite() }
        if (s.size < 2) return 0f
        val m = s.average().toFloat()
        return sqrt(s.sumOf { ((it - m) * (it - m)).toDouble() }.toFloat() / (s.size - 1))
    }

    private fun axisSign(a: List<Signals>?, b: List<Signals>?, sel: (Signals) -> Float, minDiff: Float): Float {
        if (a.isNullOrEmpty() || b.isNullOrEmpty()) return 1f
        val d = median(a.map(sel)) - median(b.map(sel))
        return if (d.isFinite() && d < -minDiff) -1f else 1f
    }

    private fun separation(a: List<Signals>?, b: List<Signals>?, n: List<Signals>, sel: (Signals) -> Float): Float {
        if (a.isNullOrEmpty() || b.isNullOrEmpty()) return 0f
        val ma = median(a.map(sel)); val mb = median(b.map(sel))
        if (!ma.isFinite() || !mb.isFinite()) return 0f
        return abs(ma - mb) / (std(n.map(sel)) + 1e-3f)
    }

    fun compute(samples: Map<Step, List<Signals>>): Report {
        val n = samples[Step.NEUTRAL].orEmpty()
        if (n.size < 10) return Report(Profile.DEFAULT, emptyMap(), Gesture.values().toSet(), false,
            "Δεν σε έβλεπε καλά η κάμερα. Δοκίμασε με περισσότερο φως.")

        val r = samples[Step.HEAD_RIGHT]; val l = samples[Step.HEAD_LEFT]
        val d = samples[Step.HEAD_DOWN]; val u = samples[Step.HEAD_UP]
        val tr = samples[Step.TILT_RIGHT]; val tl = samples[Step.TILT_LEFT]
        val er = samples[Step.EYES_RIGHT]; val el = samples[Step.EYES_LEFT]
        val ed = samples[Step.EYES_DOWN]; val eu = samples[Step.EYES_UP]

        // Ίριδα ή blendshapes: ό,τι ξεχωρίζει καλύτερα δεξιά/αριστερά στο δικό σου πρόσωπο.
        val irisCoverage = n.count { it.irisX.isFinite() } / n.size.toFloat()
        val irisSep = separation(er, el, n) { it.irisX }
        val blendSep = separation(er, el, n) { it.gazeX }
        val useIris = irisCoverage > 0.8f && irisSep > blendSep * 1.2f

        val ex: (Signals) -> Float = if (useIris) Signals::irisX else Signals::gazeX
        val ey: (Signals) -> Float = if (useIris) Signals::irisY else Signals::gazeY
        val base = Profile(
            signYaw = axisSign(r, l, { it.yaw }, 3f),
            signPitch = axisSign(d, u, { it.pitch }, 3f),
            signRoll = axisSign(tr, tl, { it.roll }, 3f),
            signEyeX = axisSign(er, el, ex, 0.01f),
            signEyeY = axisSign(eu, ed, ey, 0.01f),
            useIris = useIris,
        )
        val neutral = Neutral(
            median(n.map { it.yaw }), median(n.map { it.pitch }), median(n.map { it.roll }),
            median(n.map(ex)), median(n.map(ey)),
        )

        val th = HashMap(Profile.DEFAULT_THRESHOLDS)
        val quality = HashMap<Gesture, Float>()
        val weak = HashSet<Gesture>()
        for (step in Step.values()) {
            val g = step.gesture ?: continue
            val fn = n.map { Features.value(g, it, neutral, base) }.filter { it.isFinite() }
            val mean = if (fn.isEmpty()) 0f else fn.average().toFloat()
            val sd = std(fn)
            val fs = samples[step].orEmpty().map { Features.value(g, it, neutral, base) }.filter { it.isFinite() }
            val minS = minSep(g, useIris)
            val floor = mean + max(3f * sd, 0.5f * minS)
            if (fs.size < 5) {
                weak += g
                th[g] = if (g.kind == Kind.EYES && useIris) mean + max(minS, 4f * sd) else max(th.getValue(g), floor)
                continue
            }
            val peak = percentile(fs, 0.6f)
            val sep = peak - mean
            quality[g] = sep / (sd + 1e-3f)
            if (sep >= max(minS, 4f * sd)) {
                var t = max(mean + 0.55f * sep, floor)
                if (g.kind == Kind.HEAD) t = t.coerceIn(7f, 30f)
                th[g] = t
            } else {
                weak += g
                th[g] = if (g.kind == Kind.EYES && useIris) mean + max(minS, 4f * sd) else max(th.getValue(g), floor)
            }
        }
        // Τα κλεισίματα ενός ματιού δεν βαθμονομούνται (πολλοί δεν μπορούν): μένουν στην προεπιλογή.

        val profile = base.copy(thresholds = th, calibrated = true)
        val msg = if (weak.isEmpty()) "Τέλεια! Όλες οι κινήσεις αναγνωρίστηκαν καθαρά."
        else "Έτοιμο. Κάποιες κινήσεις ήταν αδύναμες και κρατούν ασφαλή όρια: " +
            weak.joinToString { it.label }
        return Report(profile, quality, weak, true, msg)
    }
}
