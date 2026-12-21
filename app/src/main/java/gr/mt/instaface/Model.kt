package gr.mt.instaface

/** Κινήσεις που αναγνωρίζει η εφαρμογή. */
enum class Gesture(val label: String) {
    HEAD_RIGHT("Κεφάλι δεξιά"),
    HEAD_LEFT("Κεφάλι αριστερά"),
    HEAD_DOWN("Κεφάλι κάτω"),
    HEAD_UP("Κεφάλι πάνω"),
    EYES_RIGHT("Μάτια δεξιά"),
    EYES_LEFT("Μάτια αριστερά"),
    EYES_DOWN("Μάτια κάτω"),
    EYES_UP("Μάτια πάνω"),
    LONG_BLINK("Κλείσιμο ματιών (παρατεταμένο)"),
    WINK_LEFT("Κλείσιμο αριστερού ματιού"),
    WINK_RIGHT("Κλείσιμο δεξιού ματιού"),
    MOUTH_OPEN("Άνοιγμα στόματος"),
    SMILE("Χαμόγελο");
}

/** Ενέργειες μέσα στο Instagram. */
enum class Action(val label: String) {
    NONE("— τίποτα —"),
    STORY_NEXT("Επόμενο story"),
    STORY_PREV("Προηγούμενο story"),
    SCROLL_DOWN("Scroll κάτω / επόμενο reel"),
    SCROLL_UP("Scroll πάνω / προηγούμενο reel"),
    LIKE("Like (διπλό πάτημα)"),
    TAP_CENTER("Πάτημα στο κέντρο (παύση reel)"),
    BACK("Πίσω"),
    TOGGLE_PAUSE("Παύση/συνέχεια ελέγχου");
}

/** Προεπιλεγμένη αντιστοίχιση κινήσεων → ενεργειών. */
val DEFAULT_MAPPING: Map<Gesture, Action> = mapOf(
    Gesture.HEAD_RIGHT to Action.STORY_NEXT,
    Gesture.HEAD_LEFT to Action.STORY_PREV,
    Gesture.HEAD_DOWN to Action.SCROLL_DOWN,
    Gesture.HEAD_UP to Action.SCROLL_UP,
    Gesture.EYES_RIGHT to Action.STORY_NEXT,
    Gesture.EYES_LEFT to Action.STORY_PREV,
    Gesture.EYES_DOWN to Action.SCROLL_DOWN,
    Gesture.EYES_UP to Action.NONE,
    Gesture.LONG_BLINK to Action.LIKE,
    Gesture.WINK_LEFT to Action.NONE,
    Gesture.WINK_RIGHT to Action.NONE,
    Gesture.MOUTH_OPEN to Action.BACK,
    Gesture.SMILE to Action.NONE,
)

/**
 * Ένα καρέ από το πρόσωπο.
 * yaw/pitch σε μοίρες. gazeX: + = μάτια δεξιά. gazeY: + = μάτια πάνω.
 * blink/jaw/smile: 0..1 (blendshapes του MediaPipe).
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
)

data class Tuning(
    val headDeg: Float = 14f,
    val gaze: Float = 0.45f,
    val holdMs: Long = 250L,
    val cooldownMs: Long = 450L,
    val invertHeadX: Boolean = false,
    val invertHeadY: Boolean = false,
    val invertEyesX: Boolean = false,
    val enabled: Set<Gesture> = Gesture.values().toSet(),
)
