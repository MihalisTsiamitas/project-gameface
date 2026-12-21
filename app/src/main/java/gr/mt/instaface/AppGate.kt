package gr.mt.instaface

/**
 * Αποφασίζει αν η εφαρμογή επιτρέπεται να δουλεύει: ΜΟΝΟ όταν μπροστά είναι το Instagram.
 * Καθαρή λογική, δοκιμάζεται με unit tests.
 */
object AppGate {
    val INSTAGRAM = setOf("com.instagram.android", "com.instagram.lite")

    /** Παράθυρα που μπορεί να εμφανιστούν πάνω από το Instagram χωρίς να «φύγουμε» από αυτό. */
    private val TRANSIENT = setOf("com.android.systemui", "gr.mt.instaface")

    data class Win(val pkg: String?, val isApp: Boolean, val focused: Boolean, val isIme: Boolean = false)

    /** Ποιο πακέτο είναι πραγματικά μπροστά, από τη λίστα παραθύρων (πρώτο = πάνω-πάνω). */
    fun foreground(windows: List<Win>): String? {
        val apps = windows.filter { it.isApp && it.pkg != null && it.pkg !in TRANSIENT }
        return (apps.firstOrNull { it.focused } ?: apps.firstOrNull())?.pkg
    }

    fun imeVisible(windows: List<Win>) = windows.any { it.isIme }

    /** Ενεργό μόνο αν μπροστά είναι Instagram και δεν γράφει (πληκτρολόγιο ανοιχτό). */
    fun shouldTrack(windows: List<Win>, paused: Boolean): Boolean =
        isInstagram(foreground(windows)) && !imeVisible(windows) && !paused

    fun isInstagram(pkg: CharSequence?): Boolean = pkg != null && pkg.toString() in INSTAGRAM

    /** Δεύτερος έλεγχος ακριβώς πριν από κάθε άγγιγμα: το ενεργό παράθυρο πρέπει να είναι Instagram. */
    fun mayDispatch(activeWindowPkg: CharSequence?): Boolean = isInstagram(activeWindowPkg)
}
