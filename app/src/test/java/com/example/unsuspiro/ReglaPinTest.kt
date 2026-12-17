package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReglaPinTest {
    @Test
    fun soloCuatroDigitos() {
        assertTrue(ReglaPin.valido("0420"))
        listOf("", "123", "12345", "12a4", "١٢٣٤").forEach { assertFalse(it, ReglaPin.valido(it)) }
    }

    @Test
    fun laEsperaEmpiezaEnElQuintoFalloYCrece() {
        assertEquals(0L, ReglaPin.esperaMs(4))
        assertEquals(listOf(30_000L, 60_000L, 300_000L, 900_000L, 900_000L), (5..9).map(ReglaPin::esperaMs))
    }

    @Test
    fun atrasarElRelojNoAlargaLaEspera() {
        assertEquals(1_030_000L, ReglaPin.finEspera(1_030_000L, 5, 1_010_000L))
        assertEquals(40_000L, ReglaPin.finEspera(1_030_000L, 5, 10_000L))
    }
}
