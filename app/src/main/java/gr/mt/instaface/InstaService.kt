package gr.mt.instaface

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.util.Locale

class InstaService : AccessibilityService(), LifecycleOwner,
    SharedPreferences.OnSharedPreferenceChangeListener {

    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    private val main = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var tracker: FaceTracker
    private val engine = GestureEngine()
    private var mapping: Map<Gesture, Action> = DEFAULT_MAPPING

    private var bubble: TextView? = null
    private var bubbleShown = false
    private var active = false
    private var paused = false
    private var haptic = true
    private var faceSeen = false
    private var faceSmall = false
    private var lastText = ""
    private var lastBubbleAt = 0L
    private var lastActionText = ""
    private var lastActionAt = 0L
    private var lastEventPkg: CharSequence? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        registry.currentState = Lifecycle.State.STARTED
        prefs = Prefs.of(this)
        prefs.registerOnSharedPreferenceChangeListener(this)
        reload()
        tracker = FaceTracker(this, this) { s, _ -> main.post { onFrame(s) } }
        tracker.init()
        createBubble()
        scheduleCheck()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) lastEventPkg = e.packageName
        scheduleCheck()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (::tracker.isInitialized) tracker.release()
        if (::prefs.isInitialized) prefs.unregisterOnSharedPreferenceChangeListener(this)
        hideBubble()
        registry.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
        if (key == Prefs.K_RECAL) { engine.recalibrate(); return }
        reload()
        scheduleCheck()
    }

    private fun reload() {
        mapping = Prefs.mapping(prefs)
        engine.tuning = Prefs.tuning(prefs, mapping)
        paused = prefs.getBoolean(Prefs.K_PAUSED, false)
        haptic = prefs.getBoolean(Prefs.K_HAPTIC, true)
    }

    // ---------- Μόνο Instagram ----------

    private val checkRunnable = Runnable { checkForeground() }
    private fun scheduleCheck() {
        main.removeCallbacks(checkRunnable)
        main.postDelayed(checkRunnable, 120)
    }

    private fun currentWindows(): List<AppGate.Win> {
        val list = try { windows } catch (_: Throwable) { emptyList<AccessibilityWindowInfo>() }
        val out = list.map { w ->
            val pkg = try { w.root?.packageName?.toString() } catch (_: Throwable) { null }
            AppGate.Win(
                pkg = pkg,
                isApp = w.type == AccessibilityWindowInfo.TYPE_APPLICATION,
                focused = w.isFocused || w.isActive,
                isIme = w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD,
            )
        }
        if (out.none { it.isApp && it.pkg != null }) {
            val pkg = rootInActiveWindow?.packageName?.toString() ?: lastEventPkg?.toString()
            return out + AppGate.Win(pkg, isApp = true, focused = true)
        }
        return out
    }

    private fun checkForeground() {
        val wins = currentWindows()
        val inInstagram = AppGate.isInstagram(AppGate.foreground(wins))
        val camOk = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        val canResumeByGesture = mapping.values.contains(Action.TOGGLE_PAUSE)
        val want = camOk && AppGate.shouldTrack(wins, paused = paused && !canResumeByGesture)

        if (want && !active) {
            active = true
            engine.recalibrate()
            tracker.minIntervalMs = 0
            tracker.start()
        } else if (!want && active) {
            active = false
            tracker.stop()
            engine.reset()
            faceSeen = false
        }

        if (inInstagram) showBubble() else hideBubble()
        updateBubble(force = true, camOk = camOk)
    }

    // ---------- Καρέ → κίνηση → ενέργεια ----------

    private fun onFrame(s: Signals?) {
        if (!active) return
        faceSeen = s != null
        faceSmall = s != null && s.faceSize in 0.01f..0.18f
        val now = SystemClock.uptimeMillis()
        val g = engine.update(now, s)
        // Μπαταρία: 15 fps όταν είσαι ακίνητος για >4s, πλήρη ταχύτητα με την πρώτη κίνηση.
        tracker.minIntervalMs = if (s != null && engine.idleMs(now) > 4000) 66L else 0L
        if (g != null) {
            val a = mapping[g] ?: Action.NONE
            if (!paused || a == Action.TOGGLE_PAUSE) perform(g, a)
        }
        updateBubble(force = g != null)
    }

    private fun perform(g: Gesture, requested: Action) {
        // Δεύτερος έλεγχος: ποτέ άγγιγμα εκτός Instagram.
        val root = rootInActiveWindow
        if (!AppGate.mayDispatch(root?.packageName)) { scheduleCheck(); return }

        val (w, h) = screenSize()
        val tree = if (IgScreen.needsTree(requested)) snapshot(root) else null
        val screen = if (tree != null) IgScreen.detect(tree) else IgScreen.Screen.OTHER
        val a = IgScreen.resolveSmart(requested, screen)

        var ok = true
        if (IgScreen.needsTree(a)) {
            val pt = IgScreen.target(a, tree, screen, w, h)
            if (pt == null) ok = false else tap(pt.first, pt.second)
        } else when (val plan = TouchPlan.forAction(a, w, h)) {
            is Plan.Nothing -> return
            is Plan.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
            is Plan.TogglePause -> prefs.edit().putBoolean(Prefs.K_PAUSED, !paused).apply()
            is Plan.Touch -> dispatch(plan.strokes)
        }
        lastActionText = if (ok) "${g.label} → ${a.label}" else "${a.label}: δεν βρέθηκε εδώ"
        lastActionAt = SystemClock.uptimeMillis()
        if (ok) buzz()
    }

    private fun tap(x: Float, y: Float) = dispatch(listOf(Stroke(x, y, x, y, 0, 40)))

    private fun dispatch(strokes: List<Stroke>) {
        val b = GestureDescription.Builder()
        for (st in strokes) {
            val path = Path().apply { moveTo(st.x1, st.y1); lineTo(st.x2, st.y2) }
            b.addStroke(GestureDescription.StrokeDescription(path, st.startMs, st.durMs))
        }
        dispatchGesture(b.build(), null, null)
    }

    /** Αντίγραφο του δέντρου του Instagram (με όριο για ταχύτητα). */
    private fun snapshot(root: AccessibilityNodeInfo?): UiNode? {
        if (root == null) return null
        var budget = 1500
        val rect = Rect()
        fun conv(n: AccessibilityNodeInfo?, depth: Int): UiNode? {
            if (n == null || budget-- <= 0 || depth > 40) return null
            n.getBoundsInScreen(rect)
            val kids = ArrayList<UiNode>()
            for (i in 0 until n.childCount) conv(n.getChild(i), depth + 1)?.let { kids += it }
            return UiNode(
                id = n.viewIdResourceName, desc = n.contentDescription?.toString(), text = n.text?.toString(),
                clickable = n.isClickable, l = rect.left, t = rect.top, r = rect.right, b = rect.bottom, children = kids,
            )
        }
        return try { conv(root, 0) } catch (_: Throwable) { null }
    }

    private fun buzz() {
        if (!haptic) return
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31)
                (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else legacyVibrator()
            v.vibrate(VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Throwable) {}
    }

    @Suppress("DEPRECATION")
    private fun legacyVibrator() = getSystemService(VIBRATOR_SERVICE) as Vibrator

    private fun screenSize(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds; b.width() to b.height()
        } else {
            val dm = resources.displayMetrics; dm.widthPixels to dm.heightPixels
        }
    }

    // ---------- Μικρή ένδειξη πάνω από το Instagram ----------

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun createBubble() {
        bubble = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat(); setColor(0xB0000000.toInt())
            }
            setOnClickListener { prefs.edit().putBoolean(Prefs.K_PAUSED, !paused).apply() }
        }
    }

    private fun showBubble() {
        val v = bubble ?: return
        if (bubbleShown) return
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.BOTTOM or Gravity.START; x = dp(10); y = dp(140) }
        try { (getSystemService(WINDOW_SERVICE) as WindowManager).addView(v, lp); bubbleShown = true } catch (_: Throwable) {}
    }

    private fun hideBubble() {
        val v = bubble ?: return
        if (!bubbleShown) return
        try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(v) } catch (_: Throwable) {}
        bubbleShown = false
    }

    private fun updateBubble(force: Boolean, camOk: Boolean = true) {
        val v = bubble ?: return
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastBubbleAt < 200) return
        lastBubbleAt = now
        val recent = now - lastActionAt < 2500 && lastActionText.isNotEmpty()
        val state = when {
            !camOk -> "χρειάζεται άδεια κάμερας"
            paused -> "⏸ σε παύση (πάτα εδώ)"
            !active -> "εκτός (πληκτρολόγιο;)"
            engine.calibrating -> "κοίτα ίσια…"
            !faceSeen -> "δεν βλέπω πρόσωπο"
            recent -> "● $lastActionText"
            faceSmall -> "● πλησίασε λίγο"
            !engine.tuning.profile.calibrated -> "● έτοιμο (κάνε βαθμονόμηση για καλύτερη ακρίβεια)"
            else -> "● έτοιμο"
        }
        val dbg = if (prefs.getBoolean(Prefs.K_DEBUG, false))
            String.format(Locale.US, "\nκεφ %+.0f/%+.0f  μάτια %+.2f/%+.2f  %s%s",
                engine.dx, engine.dy, engine.gx, engine.gy,
                if (tracker.usingGpu) "GPU" else "CPU", if (tracker.minIntervalMs > 0) " eco" else "")
        else ""
        val text = "👁 $state$dbg"
        if (text != lastText) { v.text = text; lastText = text }
    }
}
