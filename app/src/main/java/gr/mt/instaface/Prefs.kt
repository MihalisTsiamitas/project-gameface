package gr.mt.instaface

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val NAME = "insta_face"
    const val K_HEAD = "head_deg"
    const val K_GAZE = "gaze_pct"
    const val K_HOLD = "hold_ms"
    const val K_INV_HX = "inv_head_x"
    const val K_INV_HY = "inv_head_y"
    const val K_INV_EX = "inv_eyes_x"
    const val K_DEBUG = "debug"
    const val K_PAUSED = "paused"
    const val K_RECAL = "recalibrate"

    fun of(c: Context): SharedPreferences = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun mapKey(g: Gesture) = "map_${g.name}"

    fun mapping(p: SharedPreferences): Map<Gesture, Action> = Gesture.values().associateWith { g ->
        val v = p.getString(mapKey(g), null)
        Action.values().firstOrNull { it.name == v } ?: DEFAULT_MAPPING[g] ?: Action.NONE
    }

    fun tuning(p: SharedPreferences, mapping: Map<Gesture, Action>) = Tuning(
        headDeg = p.getInt(K_HEAD, 14).toFloat(),
        gaze = p.getInt(K_GAZE, 45) / 100f,
        holdMs = p.getInt(K_HOLD, 250).toLong(),
        invertHeadX = p.getBoolean(K_INV_HX, false),
        invertHeadY = p.getBoolean(K_INV_HY, false),
        invertEyesX = p.getBoolean(K_INV_EX, false),
        enabled = mapping.filterValues { it != Action.NONE }.keys,
    )
}
