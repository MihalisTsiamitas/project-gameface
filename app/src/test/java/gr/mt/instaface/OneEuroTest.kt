package gr.mt.instaface

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class OneEuroTest {
    @Test fun constant_stays_constant() {
        val f = OneEuro(1f, 0.05f); var t = 0L; var y = 0f
        repeat(100) { t += 33; y = f.filter(5f, t) }
        assertEquals(5f, y, 1e-4f)
    }

    @Test fun big_step_is_followed_fast() {
        val f = OneEuro(1f, 0.05f); var t = 0L
        repeat(10) { t += 33; f.filter(0f, t) }
        var y = 0f
        repeat(4) { t += 33; y = f.filter(25f, t) }
        assertTrue("y=$y", y > 20f)
    }

    @Test fun jitter_is_reduced() {
        val r = Random(1); val f = OneEuro(1f, 0.05f); var t = 0L
        val ins = ArrayList<Float>(); val outs = ArrayList<Float>()
        repeat(300) { t += 33; val v = r.nextFloat() * 4f - 2f; ins += v; outs += f.filter(v, t) }
        assertTrue(Calibrator.std(outs.drop(30)) < Calibrator.std(ins.drop(30)) * 0.6f)
    }

    @Test fun nan_input_keeps_last_value_and_reset_works() {
        val f = OneEuro(1f, 0.05f)
        f.filter(3f, 33)
        assertEquals(3f, f.filter(Float.NaN, 66), 1e-4f)
        f.reset()
        assertEquals(9f, f.filter(9f, 99), 1e-4f)
    }

    @Test fun non_increasing_time_does_not_crash() {
        val f = OneEuro(1f, 0.05f)
        f.filter(1f, 100); val y = f.filter(2f, 100)
        assertTrue(y.isFinite())
    }
}
