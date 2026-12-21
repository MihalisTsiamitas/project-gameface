package gr.mt.instaface

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val NAME = "insta_face"
    const val K_SENS = "sensitivity"
    const val K_HOLD = "hold_ms"
    const val K_DEBUG = "debug"
    const val K_HAPTIC = "haptic"
    const val K_PAUSED = "paused"
    const val K_RECAL = "recalibrate"
    const val K_PROFILE = "profile"

    fun of(c: Context): SharedPreferences = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun mapKey(g: Gesture) = "map_${g.name}"

    fun mapping(p: SharedPreferences): Map<Gesture, Action> = Gesture.values().associateWith { g ->
        val v = p.getString(mapKey(g), null)
        Action.values().firstOrNull { it.name == v } ?: DEFAULT_MAPPING[g] ?: Action.NONE
    }

    fun profile(p: SharedPreferences) = Profile.parse(p.getString(K_PROFILE, null))

    fun tuning(p: SharedPreferences, mapping: Map<Gesture, Action>) = Tuning(
        holdMs = p.getInt(K_HOLD, 250).toLong(),
        sensitivity = p.getInt(K_SENS, 100),
        enabled = mapping.filterValues { it != Action.NONE }.keys,
        profile = profile(p),
    )
}
