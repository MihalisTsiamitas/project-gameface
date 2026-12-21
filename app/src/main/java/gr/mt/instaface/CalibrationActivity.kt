package gr.mt.instaface

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.camera.view.PreviewView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry

/**
 * Οδηγούμενη βαθμονόμηση ~45 δευτ. Βλέπεις τον εαυτό σου και κάνεις ό,τι λέει η οθόνη.
 * Στο τέλος αποθηκεύεται προσωπικό προφίλ και φαίνεται πόσο καθαρά πιάστηκε κάθε κίνηση.
 */
class CalibrationActivity : Activity(), LifecycleOwner {

    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    private val main = Handler(Looper.getMainLooper())
    private lateinit var tracker: FaceTracker
    private lateinit var titleView: TextView
    private lateinit var sub: TextView
    private lateinit var progress: ProgressBar
    private lateinit var startBtn: Button

    private val steps = Calibrator.Step.values()
    private var stepIdx = -1
    private var stepStart = 0L
    private var collecting = false
    private var faceSeenAt = 0L
    private val samples = HashMap<Calibrator.Step, MutableList<Signals>>()

    companion object {
        const val SETTLE_MS = 900L
        const val HOLD_MS = 1700L
        const val NEUTRAL_MS = 3000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registry.currentState = Lifecycle.State.CREATED
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(this)
        val preview = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        root.addView(preview, MATCH_PARENT, MATCH_PARENT)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xCC000000.toInt())
            setPadding(48, 48, 48, 48)
        }
        titleView = TextView(this).apply { setTextColor(Color.WHITE); textSize = 26f; setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER }
        sub = TextView(this).apply { setTextColor(Color.LTGRAY); textSize = 16f; gravity = Gravity.CENTER }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = steps.size }
        startBtn = Button(this).apply { text = "Ξεκίνα"; isAllCaps = false; setOnClickListener { begin() } }
        panel.addView(titleView); panel.addView(sub); panel.addView(progress); panel.addView(startBtn)
        root.addView(panel, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        setContentView(root)

        titleView.text = "Βαθμονόμηση"
        sub.text = "Κράτα το κινητό όπως όταν βλέπεις Instagram, με καλό φως στο πρόσωπο. " +
            "Θα σου ζητηθούν ${steps.size} κινήσεις (~45 δευτ.). Κάνε τες καθαρά αλλά φυσικά."

        tracker = FaceTracker(this, this) { s, _ -> main.post { onFrame(s) } }
        tracker.preview = preview
        tracker.init()

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        }
    }

    override fun onStart() { super.onStart(); registry.currentState = Lifecycle.State.STARTED; startCam() }
    override fun onResume() { super.onResume(); registry.currentState = Lifecycle.State.RESUMED }
    override fun onPause() { registry.currentState = Lifecycle.State.STARTED; super.onPause() }
    override fun onStop() { registry.currentState = Lifecycle.State.CREATED; tracker.stop(); super.onStop() }
    override fun onDestroy() { main.removeCallbacksAndMessages(null); tracker.release(); registry.currentState = Lifecycle.State.DESTROYED; super.onDestroy() }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r); startCam()
    }

    private fun startCam() {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) tracker.start()
    }

    private fun begin() {
        samples.clear()
        startBtn.isEnabled = false
        startBtn.text = "…"
        stepIdx = -1
        next()
    }

    private fun next() {
        stepIdx++
        if (stepIdx >= steps.size) { finishCalibration(); return }
        val st = steps[stepIdx]
        progress.progress = stepIdx
        titleView.text = st.instruction
        sub.text = "${stepIdx + 1}/${steps.size}"
        stepStart = SystemClock.uptimeMillis()
        collecting = false
        main.postDelayed({ collecting = true }, SETTLE_MS)
        val dur = SETTLE_MS + if (st == Calibrator.Step.NEUTRAL) NEUTRAL_MS else HOLD_MS
        main.postDelayed({
            collecting = false
            // Αν δεν σε έβλεπε η κάμερα, επανάλαβε το βήμα μία φορά.
            if ((samples[st]?.size ?: 0) < 5 && SystemClock.uptimeMillis() - faceSeenAt > 800) {
                titleView.text = "Δεν σε βλέπω – κοίτα την κάμερα"
                stepIdx--
                main.postDelayed({ next() }, 1200)
            } else {
                titleView.text = "✓"
                main.postDelayed({ next() }, 350)
            }
        }, dur)
    }

    private fun onFrame(s: Signals?) {
        if (s != null) faceSeenAt = SystemClock.uptimeMillis()
        if (stepIdx < 0) {
            sub.text = if (s == null) "Δεν βλέπω πρόσωπο ακόμα…" else "✓ Σε βλέπω. Πάτα «Ξεκίνα»." +
                if (s.faceSize < 0.18f) "\n(πλησίασε λίγο το κινητό)" else ""
            return
        }
        if (collecting && s != null && stepIdx in steps.indices) {
            samples.getOrPut(steps[stepIdx]) { ArrayList() } += s
        }
    }

    private fun finishCalibration() {
        tracker.stop()
        val rep = Calibrator.compute(samples)
        if (rep.ok) {
            Prefs.of(this).edit().putString(Prefs.K_PROFILE, rep.profile.serialize()).apply()
        }
        showReport(rep)
    }

    private fun showReport(rep: Calibrator.Report) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 48, 48, 48) }
        box.addView(TextView(this).apply {
            text = if (rep.ok) "Βαθμονόμηση ολοκληρώθηκε" else "Η βαθμονόμηση δεν ολοκληρώθηκε"
            textSize = 22f; setTypeface(typeface, Typeface.BOLD)
        })
        box.addView(TextView(this).apply { text = rep.message; setPadding(0, 24, 0, 24) })
        if (rep.ok) {
            box.addView(TextView(this).apply {
                text = "Μάτια: " + if (rep.profile.useIris) "θέση ίριδας (πιο ακριβές για σένα)" else "εκφράσεις ματιών"
            })
            for (st in Calibrator.Step.values()) {
                val g = st.gesture ?: continue
                val q = rep.quality[g]
                val mark = when {
                    g in rep.weak -> "⚠️"
                    q != null && q > 15 -> "✅"
                    else -> "🟡"
                }
                box.addView(TextView(this).apply { text = "$mark ${g.label}"; textSize = 16f })
            }
            box.addView(TextView(this).apply {
                text = "\n✅ καθαρή  🟡 εντάξει  ⚠️ αδύναμη (κρατάει ασφαλές όριο – δοκίμασε πιο έντονα ή με καλύτερο φως)"
                textSize = 13f
            })
        }
        box.addView(Button(this).apply { text = "Επανάληψη"; isAllCaps = false; setOnClickListener { recreate() } })
        box.addView(Button(this).apply { text = "Τέλος"; isAllCaps = false; setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply { addView(box) })
    }
}
