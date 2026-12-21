package gr.mt.instaface

/** Ένα «άγγιγμα» ως σειρά σημείων (pixels) με χρόνους. Καθαρή λογική για tests. */
data class Stroke(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val startMs: Long, val durMs: Long)

sealed class Plan {
    data class Touch(val strokes: List<Stroke>) : Plan()
    object Back : Plan()
    object TogglePause : Plan()
    object Nothing : Plan()
}

object TouchPlan {
    fun forAction(a: Action, w: Int, h: Int): Plan {
        val cx = w * 0.5f
        val cy = h * 0.45f
        return when (a) {
            Action.NONE -> Plan.Nothing
            Action.BACK -> Plan.Back
            Action.TOGGLE_PAUSE -> Plan.TogglePause
            // Στα stories: δεξί άκρο = επόμενο, αριστερό = προηγούμενο.
            Action.STORY_NEXT -> tap(w * 0.90f, cy)
            Action.STORY_PREV -> tap(w * 0.10f, cy)
            Action.TAP_CENTER -> tap(cx, cy)
            Action.LIKE -> Plan.Touch(listOf(Stroke(cx, cy, cx, cy, 0, 40), Stroke(cx, cy, cx, cy, 120, 40)))
            // Το δάχτυλο πάει προς τα πάνω => το περιεχόμενο πάει στο επόμενο.
            Action.SCROLL_DOWN -> Plan.Touch(listOf(Stroke(cx, h * 0.72f, cx, h * 0.28f, 0, 220)))
            Action.SCROLL_UP -> Plan.Touch(listOf(Stroke(cx, h * 0.28f, cx, h * 0.72f, 0, 220)))
            // Χωρίς γνώση της οθόνης: «επόμενο» = scroll.
            Action.SMART_NEXT -> forAction(Action.SCROLL_DOWN, w, h)
            Action.SMART_PREV -> forAction(Action.SCROLL_UP, w, h)
            // Αυτά βρίσκουν το κουμπί στο Instagram (IgScreen).
            Action.OPEN_PROFILE, Action.COMMENTS, Action.SAVE, Action.SHARE,
            Action.FOLLOW, Action.MUTE, Action.HOME -> Plan.Nothing
        }
    }

    private fun tap(x: Float, y: Float) = Plan.Touch(listOf(Stroke(x, y, x, y, 0, 40)))
}
