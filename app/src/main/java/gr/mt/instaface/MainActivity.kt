package gr.mt.instaface

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var calib: TextView
    private val prefs by lazy { Prefs.of(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }

        root.addView(TextView(this).apply {
            text = "InstaFace"; textSize = 26f; setTypeface(typeface, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Έλεγχος του Instagram με κεφάλι, μάτια και εκφράσεις. Δουλεύει ΜΟΝΟ μέσα στο Instagram: " +
                "η κάμερα ανοίγει όταν μπαίνεις και κλείνει όταν βγαίνεις. Όλα γίνονται τοπικά στο κινητό."
        })
        status = TextView(this).apply { setPadding(0, pad, 0, pad); textSize = 15f }
        root.addView(status)

        root.addView(button("1. Άδεια κάμερας") {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        })
        root.addView(button("2. Ενεργοποίηση στην Προσβασιμότητα") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(button("Άδεια για «περιορισμένες ρυθμίσεις»") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(android.net.Uri.parse("package:$packageName")))
            Toast.makeText(this, "Πάτα ⋮ πάνω δεξιά → «Να επιτρέπονται οι περιορισμένες ρυθμίσεις»", Toast.LENGTH_LONG).show()
        })
        root.addView(button("3. Άνοιγμα Instagram") { openInstagram() })
        calib = TextView(this).apply { setPadding(0, pad / 2, 0, 0) }
        root.addView(calib)
        root.addView(button("⭐ Βαθμονόμηση (45″) – προσαρμόζεται σε σένα") {
            startActivity(Intent(this, CalibrationActivity::class.java))
        })
        root.addView(button("Επανακέντρωση (κοίτα ίσια την οθόνη)") {
            prefs.edit().putLong(Prefs.K_RECAL, System.currentTimeMillis()).apply()
            Toast.makeText(this, "Έγινε – ισχύει στο Instagram", Toast.LENGTH_SHORT).show()
        })

        root.addView(header("Κινήσεις → ενέργειες", pad))
        val actions = Action.values()
        val current = Prefs.mapping(prefs)
        for (g in Gesture.values()) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(TextView(this).apply { text = g.label }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            val sp = Spinner(this)
            sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, actions.map { it.label })
            sp.setSelection(actions.indexOf(current[g] ?: Action.NONE))
            sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    prefs.edit().putString(Prefs.mapKey(g), actions[pos].name).apply()
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            row.addView(sp, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.3f))
            root.addView(row)
        }
        root.addView(button("Επαναφορά προεπιλογών") {
            prefs.edit().apply { Gesture.values().forEach { remove(Prefs.mapKey(it)) } }.apply()
            recreate()
        })

        root.addView(header("Ρυθμίσεις", pad))
        root.addView(slider("Ευαισθησία (%) – μεγαλύτερο = πιάνει πιο εύκολα", Prefs.K_SENS, 100, 50, 200))
        root.addView(slider("Χρόνος κράτησης ματιών/προσώπου (ms)", Prefs.K_HOLD, 250, 100, 800))
        root.addView(toggle("Δόνηση σε κάθε κίνηση", Prefs.K_HAPTIC, true))
        root.addView(toggle("Εμφάνιση τιμών (debug)", Prefs.K_DEBUG))
        root.addView(toggle("Παύση", Prefs.K_PAUSED))
        root.addView(button("Διαγραφή βαθμονόμησης") {
            prefs.edit().remove(Prefs.K_PROFILE).apply(); refreshStatus()
        })

        setContentView(ScrollView(this).apply { addView(root, MATCH_PARENT, WRAP_CONTENT) })
    }

    override fun onResume() { super.onResume(); refreshStatus() }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r); refreshStatus()
    }

    private fun refreshStatus() {
        val cam = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val svc = serviceEnabled()
        val ig = instagramInstalled()
        status.text = buildString {
            append(if (cam) "✅ Κάμερα\n" else "❌ Κάμερα – πάτα το 1\n")
            append(if (svc) "✅ Προσβασιμότητα\n" else "❌ Προσβασιμότητα – πάτα το 2\n")
            append(if (ig) "✅ Instagram εγκατεστημένο" else "⚠️ Δεν βρέθηκε το Instagram")
        }
        val prof = Prefs.profile(prefs)
        calib.text = if (prof.calibrated) "✅ Βαθμονομημένο για σένα" + (if (prof.useIris) " (μάτια: ίριδα)" else "")
        else "⚠️ Χωρίς βαθμονόμηση – κάν' την για καλύτερη ακρίβεια"
    }

    private fun serviceEnabled(): Boolean {
        val me = ComponentName(this, InstaService::class.java).flattenToString()
        val list = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return list.split(':').any { it.equals(me, ignoreCase = true) }
    }

    private fun instagramInstalled() = AppGate.INSTAGRAM.any {
        try { packageManager.getPackageInfo(it, 0); true } catch (_: Exception) { false }
    }

    private fun openInstagram() {
        val i = AppGate.INSTAGRAM.firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
        if (i != null) startActivity(i) else Toast.makeText(this, "Δεν βρέθηκε το Instagram", Toast.LENGTH_SHORT).show()
    }

    private fun button(t: String, onClick: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setOnClickListener { onClick() } }

    private fun header(t: String, pad: Int) = TextView(this).apply {
        text = t; textSize = 18f; setTypeface(typeface, Typeface.BOLD); setPadding(0, pad, 0, pad / 2)
    }

    private fun toggle(t: String, key: String, def: Boolean = false) = Switch(this).apply {
        text = t; isChecked = prefs.getBoolean(key, def)
        setOnCheckedChangeListener { _, c -> prefs.edit().putBoolean(key, c).apply() }
    }

    private fun slider(t: String, key: String, def: Int, min: Int, max: Int): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val label = TextView(this)
        val v0 = prefs.getInt(key, def)
        label.text = "$t: $v0"
        val sb = SeekBar(this).apply {
            this.max = max - min; progress = v0 - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    label.text = "$t: ${p + min}"
                    if (fromUser) prefs.edit().putInt(key, p + min).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        box.addView(label); box.addView(sb)
        return box
    }
}
