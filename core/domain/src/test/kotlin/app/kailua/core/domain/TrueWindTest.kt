package app.kailua.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TrueWindTest {

    private val aws = 6.2 * 3600 / 1852

    @Test
    fun `caso de a bordo por estribor`() {
        val wind = trueWind(awaDeg = 45.0, awsKnots = aws, sogKnots = 5.0, cogDeg = 90.0)
        assertEquals(9.22, wind.speedKnots, 0.01)
        assertEquals(67.5, wind.angleDeg!!, 0.1)
        assertEquals(157.5, wind.directionDeg!!, 0.1)
        assertEquals(1.91, wind.vmgKnots!!, 0.01)
    }

    @Test
    fun `caso de a bordo por babor`() {
        val wind = trueWind(awaDeg = -45.0, awsKnots = aws, sogKnots = 5.0, cogDeg = 90.0)
        assertEquals(-67.5, wind.angleDeg!!, 0.1)
        assertEquals(22.5, wind.directionDeg!!, 0.1)
    }

    @Test
    fun `la direccion cruza el norte`() {
        assertEquals(17.5, trueWind(45.0, aws, 5.0, 310.0).directionDeg!!, 0.1)
        assertEquals(302.5, trueWind(-45.0, aws, 5.0, 10.0).directionDeg!!, 0.1)
    }

    @Test
    fun `en popa cerrada el angulo es 180 y el VMG negativo`() {
        val wind = trueWind(180.0, 5.0, 5.0, 0.0)
        assertEquals(10.0, wind.speedKnots, 1e-9)
        assertEquals(180.0, wind.angleDeg!!, 1e-6)
        assertEquals(180.0, wind.directionDeg!!, 1e-6)
        assertEquals(-5.0, wind.vmgKnots!!, 1e-9)
    }

    @Test
    fun `el viento aparente de proa puede ser real de popa`() {
        // 4 nudos en la proa yendo a 6: el aire se mueve a 2 en el mismo sentido que el barco.
        assertEquals(180.0, trueWind(0.0, 4.0, 6.0, 0.0).angleDeg!!, 1e-6)
    }

    @Test
    fun `despacio o sin COG no hay direccion, pero si angulo`() {
        assertNull(trueWind(45.0, 10.0, 1.49, 90.0).directionDeg)
        assertNotNull(trueWind(45.0, 10.0, 1.5, 90.0).directionDeg)
        val noCog = trueWind(45.0, 10.0, 5.0, null)
        assertNull(noCog.directionDeg)
        assertNotNull(noCog.angleDeg)
    }

    @Test
    fun `en calma no hay angulo ni VMG`() {
        assertEquals(TrueWind(0.0, null, null, null), trueWind(0.0, 5.0, 5.0, 90.0))
    }
}
