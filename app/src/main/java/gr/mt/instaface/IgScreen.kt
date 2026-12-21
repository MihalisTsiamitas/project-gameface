package gr.mt.instaface

/** Απλό αντίγραφο του δέντρου προσβασιμότητας (για να δοκιμάζεται χωρίς Android). */
data class UiNode(
    val id: String? = null,
    val desc: String? = null,
    val text: String? = null,
    val clickable: Boolean = false,
    val l: Int = 0, val t: Int = 0, val r: Int = 0, val b: Int = 0,
    val children: List<UiNode> = emptyList(),
) {
    val shortId: String get() = id?.substringAfter(":id/") ?: ""
    val cx get() = (l + r) / 2f
    val cy get() = (t + b) / 2f
}

/**
 * Καταλαβαίνει σε ποια οθόνη του Instagram είσαι και βρίσκει κουμπιά (προφίλ, σχόλια κ.λπ.)
 * από ids/περιγραφές προσβασιμότητας, στα ελληνικά και στα αγγλικά.
 */
object IgScreen {
    enum class Screen { STORY, REELS, FEED, OTHER }

    fun walk(root: UiNode?, out: MutableList<UiNode> = ArrayList()): List<UiNode> {
        if (root == null) return out
        val stack = ArrayDeque<UiNode>(); stack.add(root)
        while (stack.isNotEmpty()) {
            val n = stack.removeLast(); out += n
            for (c in n.children.asReversed()) stack.add(c)
        }
        return out
    }

    fun detect(root: UiNode?): Screen {
        val ids = walk(root).map { it.shortId }
        return when {
            ids.any { it.startsWith("reel_viewer") || it.startsWith("story_viewer") } -> Screen.STORY
            ids.any { it.startsWith("clips_viewer") || it.startsWith("clips_video") || it.startsWith("clips_item") } -> Screen.REELS
            ids.any { it.startsWith("row_feed") } -> Screen.FEED
            else -> Screen.OTHER
        }
    }

    /** Πώς γίνεται κάθε «έξυπνη» ενέργεια ανάλογα με την οθόνη. */
    fun resolveSmart(a: Action, screen: Screen): Action = when (a) {
        Action.SMART_NEXT -> if (screen == Screen.STORY) Action.STORY_NEXT else Action.SCROLL_DOWN
        Action.SMART_PREV -> if (screen == Screen.STORY) Action.STORY_PREV else Action.SCROLL_UP
        else -> a
    }

    private fun String?.norm() = this?.trim()?.lowercase() ?: ""

    private class Rule(val ids: List<String>, val desc: List<String>, val exactText: List<String> = emptyList())

    private val RULES = mapOf(
        Action.OPEN_PROFILE to Rule(
            ids = listOf("row_feed_photo_profile_name", "reel_viewer_title", "clips_author_username",
                "row_feed_photo_profile_imageview", "reel_viewer_profile_picture", "clips_author_profile_pic",
                "profile_name", "author_username", "username"),
            desc = listOf("profile picture", "φωτογραφία προφίλ"),
        ),
        Action.COMMENTS to Rule(
            ids = listOf("row_feed_button_comment", "comment_button", "clips_comment"),
            desc = listOf("comment", "σχόλι"),
        ),
        Action.SAVE to Rule(
            ids = listOf("row_feed_button_save", "save_button", "clips_save"),
            desc = listOf("save", "add to saved", "αποθήκευ"),
        ),
        Action.SHARE to Rule(
            ids = listOf("row_feed_button_share", "direct_share_button", "share_button", "clips_share"),
            desc = listOf("share", "send post", "κοινοποί", "αποστολή"),
        ),
        Action.FOLLOW to Rule(
            ids = listOf("follow_button", "inline_follow_button", "clips_follow"),
            desc = emptyList(),
            exactText = listOf("follow", "follow back", "ακολούθηση", "ακολουθήστε"),
        ),
        Action.MUTE to Rule(
            ids = listOf("audio_toggle", "volume_button", "mute_button", "clips_audio_toggle"),
            desc = listOf("audio is", "mute", "unmute", "turn sound", "σίγαση", "ήχος ενεργ", "ήχος απενεργ"),
        ),
        Action.HOME to Rule(
            ids = listOf("feed_tab"),
            desc = listOf("home", "αρχική"),
        ),
    )

    fun needsTree(a: Action) = a in RULES || a == Action.SMART_NEXT || a == Action.SMART_PREV

    private fun matches(n: UiNode, rule: Rule): Boolean {
        val sid = n.shortId.lowercase()
        if (sid.isNotEmpty() && rule.ids.any { sid == it || sid.contains(it) }) return true
        val d = n.desc.norm()
        if (d.isNotEmpty() && rule.desc.any { d.startsWith(it) }) return true
        val t = n.text.norm()
        if (t.isNotEmpty() && rule.exactText.any { t == it }) return true
        if (d.isNotEmpty() && rule.exactText.any { d == it }) return true
        return false
    }

    /** Σημείο για άγγιγμα, ή null αν δεν βρέθηκε. Προτιμά ό,τι είναι πιο κοντά στο κέντρο της οθόνης. */
    fun target(a: Action, root: UiNode?, screen: Screen, w: Int, h: Int): Pair<Float, Float>? {
        val rule = RULES[a]
        if (rule != null) {
            val best = walk(root)
                .filter { it.r > it.l && it.b > it.t && it.r > 0 && it.b > 0 && it.l < w && it.t < h }
                .filter { matches(it, rule) }
                .minByOrNull { kotlin.math.abs(it.cy - h * 0.45f) }
            if (best != null) return best.cx.coerceIn(1f, w - 1f) to best.cy.coerceIn(1f, h - 1f)
        }
        // Εφεδρεία: στο story το όνομα είναι πάνω αριστερά.
        if (a == Action.OPEN_PROFILE && screen == Screen.STORY) return w * 0.22f to h * 0.075f
        return null
    }
}
