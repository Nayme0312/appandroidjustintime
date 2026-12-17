package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Test

class ReglaSuscripcionTest {

    private val dia = 24L * 60 * 60 * 1000
    private val base = 1_800_000_000_000L

    @Test
    fun unaRespuestaVaciaNoQuitaPremium() {
        assertEquals(false, ReglaSuscripcion.confirmarInactiva(null, base))
        assertEquals(false, ReglaSuscripcion.confirmarInactiva(base, base))
        assertEquals(false, ReglaSuscripcion.confirmarInactiva(base, base + dia - 1))
    }

    @Test
    fun vacioRepetidoTrasElMargenQuitaPremium() {
        assertEquals(true, ReglaSuscripcion.confirmarInactiva(base, base + dia))
        assertEquals(true, ReglaSuscripcion.confirmarInactiva(base, base + 10 * dia))
    }

    @Test
    fun relojAtrasadoConfirmaInactiva() {
        assertEquals(true, ReglaSuscripcion.confirmarInactiva(base, base - 2 * 60 * 60 * 1000))
    }

    @Test
    fun sinSuscripcion() {
        assertEquals(AccesoPremium.SIN_SUSCRIPCION, ReglaSuscripcion.acceso(false, base, base))
        assertEquals(AccesoPremium.SIN_SUSCRIPCION, ReglaSuscripcion.acceso(false, null, base))
    }

    @Test
    fun recienVerificadaEsCompleto() {
        assertEquals(AccesoPremium.COMPLETO, ReglaSuscripcion.acceso(true, base, base))
    }

    @Test
    fun sinInternetHasta30Dias() {
        assertEquals(AccesoPremium.COMPLETO, ReglaSuscripcion.acceso(true, base, base + 29 * dia))
        assertEquals(AccesoPremium.COMPLETO, ReglaSuscripcion.acceso(true, base, base + 30 * dia - 1))
    }

    @Test
    fun alCumplir30DiasSeRestringe() {
        assertEquals(AccesoPremium.VERIFICACION_REQUERIDA, ReglaSuscripcion.acceso(true, base, base + 30 * dia))
        assertEquals(AccesoPremium.VERIFICACION_REQUERIDA, ReglaSuscripcion.acceso(true, base, base + 90 * dia))
    }

    @Test
    fun nuncaVerificadaExigeVerificar() {
        assertEquals(AccesoPremium.VERIFICACION_REQUERIDA, ReglaSuscripcion.acceso(true, null, base))
    }

    @Test
    fun relojAtrasadoExigeVerificar() {
        assertEquals(AccesoPremium.VERIFICACION_REQUERIDA, ReglaSuscripcion.acceso(true, base, base - 2 * dia))
        // Ajuste pequeño del reloj (menos de 1 h): se tolera.
        assertEquals(AccesoPremium.COMPLETO, ReglaSuscripcion.acceso(true, base, base - 60_000))
    }

    @Test
    fun diasRestantes() {
        assertEquals(30, ReglaSuscripcion.diasRestantes(base, base))
        assertEquals(1, ReglaSuscripcion.diasRestantes(base, base + 29 * dia + 1))
        assertEquals(0, ReglaSuscripcion.diasRestantes(base, base + 30 * dia))
        assertEquals(0, ReglaSuscripcion.diasRestantes(null, base))
    }
}
