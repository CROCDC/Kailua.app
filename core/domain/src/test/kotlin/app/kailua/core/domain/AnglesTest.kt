package app.kailua.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnglesTest {

    @Test
    fun `normaliza hacia los dos lados`() {
        assertEquals(350.0, normalize360(-10.0), 1e-9)
        assertEquals(10.0, normalize360(730.0), 1e-9)
        assertEquals(-10.0, normalize180(350.0), 1e-9)
        assertEquals(180.0, normalize180(180.0), 0.0)
        assertEquals(180.0, normalize180(-180.0), 0.0)
        assertEquals(-179.0, normalize180(181.0), 1e-9)
    }

    @Test
    fun `la diferencia va por el camino corto`() {
        assertEquals(20.0, angleBetween(350.0, 10.0), 1e-9)
        assertEquals(20.0, angleBetween(-170.0, 170.0), 1e-9)
    }

    @Test
    fun `el promedio cruza el 0 y el 180`() {
        assertEquals(0.0, angleBetween(0.0, meanAngle(listOf(350.0, 10.0))!!), 1e-6)
        assertEquals(180.0, meanAngle(listOf(170.0, -170.0))!!, 1e-6)
        assertEquals(20.0, meanAngle(listOf(10.0, 20.0, 30.0))!!, 1e-6)
    }

    @Test
    fun `sin angulos, o si se anulan, no hay promedio`() {
        assertNull(meanAngle(emptyList()))
        assertNull(meanAngle(listOf(0.0, 180.0)))
    }
}
