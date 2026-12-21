package gr.mt.instaface

/** Τύπος κίνησης: «κεφάλι» = μία φορά & επιστροφή στο κέντρο, «κράτημα» = πρέπει να κρατήσει. */
enum class Kind { HEAD, EYES, FACE }

/** Κινήσεις που αναγνωρίζει η εφαρμογή. */
enum class Gesture(val label: String, val kind: Kind) {
    HEAD_RIGHT("Κεφάλι δεξιά", Kind.HEAD),
    HEAD_LEFT("Κεφάλι αριστερά", Kind.HEAD),
    HEAD_DOWN("Κεφάλι κάτω", Kind.HEAD),
    HEAD_UP("Κεφάλι πάνω", Kind.HEAD),
    TILT_RIGHT("Κλίση κεφαλιού δεξιά (αυτί στον ώμο)", Kind.HEAD),
    TILT_LEFT("Κλίση κεφαλιού αριστερά", Kind.HEAD),
    EYES_RIGHT("Μάτια δεξιά", Kind.EYES),
    EYES_LEFT("Μάτια αριστερά", Kind.EYES),
    EYES_DOWN("Μάτια κάτω", Kind.EYES),
    EYES_UP("Μάτια πάνω", Kind.EYES),
    LONG_BLINK("Κλείσιμο ματιών (½ δευτ.)", Kind.FACE),
    WINK_LEFT("Κλείσιμο αριστερού ματιού", Kind.FACE),
    WINK_RIGHT("Κλείσιμο δεξιού ματιού", Kind.FACE),
    MOUTH_OPEN("Άνοιγμα στόματος", Kind.FACE),
    SMILE("Χαμόγελο", Kind.FACE),
    BROWS_UP("Σήκωμα φρυδιών", Kind.FACE),
    CHEEK_PUFF("Φούσκωμα μάγουλων", Kind.FACE);
}

/** Ενέργειες μέσα στο Instagram. */
enum class Action(val label: String) {
    NONE("— τίποτα —"),
    SMART_NEXT("Επόμενο (story/reel/post – αυτόματα)"),
    SMART_PREV("Προηγούμενο (story/reel/post – αυτόματα)"),
    STORY_NEXT("Επόμενο story"),
    STORY_PREV("Προηγούμενο story"),
    SCROLL_DOWN("Scroll κάτω"),
    SCROLL_UP("Scroll πάνω"),
    LIKE("Like"),
    OPEN_PROFILE("Άνοιγμα προφίλ"),
    COMMENTS("Σχόλια"),
    SAVE("Αποθήκευση"),
    SHARE("Κοινοποίηση"),
    FOLLOW("Follow"),
    MUTE("Ήχος on/off"),
    TAP_CENTER("Πάτημα στο κέντρο (παύση)"),
    HOME("Αρχική"),
    BACK("Πίσω"),
    TOGGLE_PAUSE("Παύση/συνέχεια ελέγχου");
}

/** Προεπιλεγμένη αντιστοίχιση κινήσεων → ενεργειών. */
val DEFAULT_MAPPING: Map<Gesture, Action> = mapOf(
    Gesture.HEAD_RIGHT to Action.SMART_NEXT,
    Gesture.HEAD_LEFT to Action.SMART_PREV,
    Gesture.HEAD_DOWN to Action.SCROLL_DOWN,
    Gesture.HEAD_UP to Action.SCROLL_UP,
    Gesture.TILT_RIGHT to Action.COMMENTS,
    Gesture.TILT_LEFT to Action.NONE,
    Gesture.EYES_RIGHT to Action.SMART_NEXT,
    Gesture.EYES_LEFT to Action.SMART_PREV,
    Gesture.EYES_DOWN to Action.SCROLL_DOWN,
    Gesture.EYES_UP to Action.NONE,
    Gesture.LONG_BLINK to Action.LIKE,
    Gesture.WINK_LEFT to Action.NONE,
    Gesture.WINK_RIGHT to Action.NONE,
    Gesture.MOUTH_OPEN to Action.BACK,
    Gesture.SMILE to Action.NONE,
    Gesture.BROWS_UP to Action.OPEN_PROFILE,
    Gesture.CHEEK_PUFF to Action.SAVE,
)

/**
 * Ένα καρέ από το πρόσωπο.
 * yaw/pitch/roll σε μοίρες. gazeX/gazeY από blendshapes (+ = δεξιά/πάνω).
 * irisX/irisY: θέση ίριδας μέσα στο μάτι (NaN αν δεν υπάρχει). Τα πρόσημα τα μαθαίνει η βαθμονόμηση.
 * Τα υπόλοιπα 0..1 (blendshapes MediaPipe). faceSize: πλάτος προσώπου ως ποσοστό της εικόνας.
 */
data class Signals(
    val yaw: Float,
    val pitch: Float,
    val gazeX: Float,
    val gazeY: Float,
    val blinkL: Float,
    val blinkR: Float,
    val jaw: Float,
    val smile: Float,
    val roll: Float = 0f,
    val brows: Float = 0f,
    val puff: Float = 0f,
    val irisX: Float = Float.NaN,
    val irisY: Float = Float.NaN,
    val faceSize: Float = 0.4f,
)

data class Tuning(
    val holdMs: Long = 250L,
    val cooldownMs: Long = 450L,
    /** 100 = κανονικό. Μεγαλύτερο = πιο ευαίσθητο (χαμηλότερα όρια). */
    val sensitivity: Int = 100,
    val enabled: Set<Gesture> = Gesture.values().toSet(),
    val profile: Profile = Profile.DEFAULT,
)
