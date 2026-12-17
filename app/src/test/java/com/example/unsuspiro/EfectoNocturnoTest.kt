package com.example.unsuspiro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EfectoNocturnoTest {

    @Test
    fun cadaPedidoSeMuestraUnaSolaVez() {
        EfectoNocturno.pedir(ahoraMs = 5_000L)
        assertTrue(EfectoNocturno.consumir(5_000L, ahoraMs = 5_100L))
        assertFalse(EfectoNocturno.consumir(5_000L, ahoraMs = 5_200L))
    }

    @Test
    fun unPedidoViejoSeDescarta() {
        EfectoNocturno.pedir(ahoraMs = 5_000L)
        assertFalse(EfectoNocturno.consumir(5_000L, ahoraMs = 5_001L + EfectoNocturno.VIGENCIA_MS))
        // Y no queda pendiente para después.
        assertFalse(EfectoNocturno.consumir(5_000L, ahoraMs = 5_100L))
    }

    @Test
    fun sinPedidoNoHayEfecto() = assertFalse(EfectoNocturno.consumir(0L, ahoraMs = 100L))
}
