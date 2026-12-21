package gr.mt.instaface

import kotlin.math.PI
import kotlin.math.abs

/**
 * One Euro Filter (Casiez et al., CHI 2012): λίγος θόρυβος όταν είσαι ακίνητος,
 * σχεδόν μηδενική καθυστέρηση στις γρήγορες κινήσεις.
 */
class OneEuro(private val minCutoff: Float, private val beta: Float, private val dCutoff: Float = 1f) {
    private var x = Float.NaN
    private var dx = 0f
    private var lastT = -1L

    fun reset() { x = Float.NaN; dx = 0f; lastT = -1L }

    private fun alpha(cutoff: Float, dt: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoff)
        return 1f / (1f + tau / dt)
    }

    fun filter(v: Float, tMs: Long): Float {
        if (!v.isFinite()) return x
        if (x.isNaN() || lastT < 0 || tMs <= lastT) { x = v; lastT = tMs; dx = 0f; return v }
        val dt = (tMs - lastT) / 1000f
        lastT = tMs
        val rawDx = (v - x) / dt
        dx += alpha(dCutoff, dt) * (rawDx - dx)
        val cutoff = minCutoff + beta * abs(dx)
        x += alpha(cutoff, dt) * (v - x)
        return x
    }
}
