package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlazosVozTest {

    @Test
    fun textoVacio_soloElMargen() {
        assertEquals(PlazosVoz.MARGEN_MS, PlazosVoz.estimarMs(""))
    }

    @Test
    fun estimacionGenerosa_frenteAUnaVozReal() {
        // "Son las ocho en punto de la mañana." a ~70 ms por carácter tarda unos 2,5 s.
        val texto = "Son las ocho en punto de la mañana."
        val real = texto.length * 70L
        assertTrue(PlazosVoz.estimarMs(texto) >= real * 2)
    }

    @Test
    fun repeticiones_sumanTextoYPausas() {
        val texto = "Hola"
        val una = PlazosVoz.estimarMs(texto)
        val dos = PlazosVoz.estimarMs(texto, repeticiones = 2, pausaMs = 1200)
        assertEquals(una + texto.length * PlazosVoz.MS_POR_CARACTER + 1200, dos)
    }

    @Test
    fun repeticionesInvalidas_cuentanComoUna() {
        assertEquals(PlazosVoz.estimarMs("abc"), PlazosVoz.estimarMs("abc", repeticiones = 0))
    }

    @Test
    fun nuncaPasaDelLimiteTotal() {
        assertEquals(PlazosVoz.MAXIMO_MS, PlazosVoz.estimarMs("x".repeat(10_000)))
    }

    @Test
    fun anuncioDeVariasMedicinas_cabeEnElPlazo() {
        val texto = "Es hora de tomar Losartán, Metformina, Atorvastatina y Omeprazol. Recuerde decir: ya me la tomé."
        val estimado = PlazosVoz.estimarMs(texto)
        assertTrue(estimado > texto.length * 70L)
        assertTrue(estimado < PlazosVoz.MAXIMO_MS)
    }
}
