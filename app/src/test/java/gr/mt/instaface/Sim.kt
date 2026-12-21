package gr.mt.instaface

/** Βοηθός προσομοίωσης: τρέχει καρέ στα 30fps και μαζεύει τις κινήσεις. */
class Sim(val engine: GestureEngine = GestureEngine()) {
    var t = 0L
    val fired = mutableListOf<Gesture>()

    fun neutral(yaw: Float = 0f, pitch: Float = 0f) =
        Signals(yaw, pitch, 0f, 0f, 0.05f, 0.05f, 0.02f, 0.05f)

    fun frame(s: Signals?): Gesture? {
        t += 33
        val g = engine.update(t, s)
        if (g != null) fired += g
        return g
    }

    fun run(ms: Long, f: (Long) -> Signals?) {
        val end = t + ms
        while (t < end) frame(f(t))
    }

    fun calibrate(yaw: Float = 0f, pitch: Float = 0f) {
        repeat(GestureEngine.CAL_FRAMES) { frame(neutral(yaw, pitch)) }
        fired.clear()
    }
}
