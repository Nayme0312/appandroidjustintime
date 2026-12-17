package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuedaHoraTest {

    @Test
    fun medianocheYMediodia() {
        assertEquals(12, HoraRueda.hora12(0))
        assertFalse(HoraRueda.esPm(0))
        assertEquals(12, HoraRueda.hora12(12 * 60))
        assertTrue(HoraRueda.esPm(12 * 60))
        assertEquals(0, HoraRueda.aMinutoDelDia(12, 0, pm = false))
        assertEquals(12 * 60, HoraRueda.aMinutoDelDia(12, 0, pm = true))
    }

    @Test
    fun idaYVueltaTodosLosMinutosDelDia() {
        for (m in 0 until 24 * 60) {
            val vuelta = HoraRueda.aMinutoDelDia(HoraRueda.hora12(m), HoraRueda.minuto(m), HoraRueda.esPm(m))
            assertEquals(m, vuelta)
        }
    }

    @Test
    fun horasEnPuntoDelRelojParlante() {
        for (h in 0..23) {
            val m = HoraRueda.aMinutoDelDia(HoraRueda.hora12(h * 60), 0, HoraRueda.esPm(h * 60))
            assertEquals(h, m / 60)
        }
    }
}
