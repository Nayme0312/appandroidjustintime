package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** El calendario muestra hoy los recordatorios pendientes Y los cumplidos, hasta las 00:00. */
class CalendarioCumplidosTest {

    private fun ms(dia: Int, h: Int, m: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, dia, h, m, 0) }.timeInMillis

    /** Hoy: viernes 11 de diciembre de 2026, 6:00 p. m. */
    private val ahora = ms(11, 18)

    // Hoy se programaron 4: dos ya cumplidos (atendidos con "Entendido") y dos pendientes.
    private val cumplido1 = RecordatorioCita(1, "reunión de ecommerce", ms(11, 9), sonoMs = ms(11, 9))
    private val cumplido2 = RecordatorioCita(2, "ir por los zapatos", ms(11, 12), sonoMs = ms(11, 12), general = true)
    private val pendiente3 = RecordatorioCita(3, "llamar a mamá", ms(11, 20), general = true)
    private val pendiente4 = RecordatorioCita(4, "cita control", ms(11, 21))
    private val manana = RecordatorioCita(5, "vacuna", ms(12, 8))
    private val cumplidoAyer = RecordatorioCita(6, "pagar el recibo", ms(10, 10), sonoMs = ms(10, 10), general = true)

    private val guardados = listOf(pendiente3, pendiente4, manana)
    private val atendidos = listOf(cumplido1, cumplido2, cumplidoAyer)

    @Test
    fun hoyMuestraPendientesYCumplidos() {
        val visibles = CalendarioRecordatorios.visiblesEnCalendario(guardados, atendidos, ahora)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), visibles.map { it.id })
        val hoy = CalendarioRecordatorios.porDiaDelMes(visibles, 2026, Calendar.DECEMBER)[11].orEmpty()
        assertEquals(4, hoy.size)
    }

    @Test
    fun aMedianocheLosCumplidosDelDiaQueTerminoYaNoSeMuestran() {
        val pasadaMedianoche = ms(12, 0, 1)
        val visibles = CalendarioRecordatorios.visiblesEnCalendario(guardados, atendidos, pasadaMedianoche)
        // Ni los cumplidos de ayer ni los pendientes de ayer: solo hoy (12) en adelante.
        assertEquals(listOf(5L), visibles.map { it.id })
        assertTrue(CalendarioRecordatorios.cumplidosDeHoy(atendidos, pasadaMedianoche).isEmpty())
    }

    @Test
    fun noDuplicaNiMuestraCumplidosDeOtrosDias() {
        val cumplidos = CalendarioRecordatorios.cumplidosDeHoy(atendidos, ahora)
        assertEquals(listOf(1L, 2L), cumplidos.map { it.id })
        val visibles = CalendarioRecordatorios.visiblesEnCalendario(guardados + cumplido1, atendidos, ahora)
        assertEquals(1, visibles.count { it.id == 1L })
    }

    @Test
    fun laCeldaPrefierePendientesSobreCumplidos() {
        val hoy = listOf(cumplido1, cumplido2, pendiente3, pendiente4)
        val ids = setOf(1L, 2L)
        assertEquals(3L, CalendarioRecordatorios.principalDelDia(hoy, ahora, ids)?.id)
        // Si todo el día ya se cumplió, muestra el más reciente.
        assertEquals(2L, CalendarioRecordatorios.principalDelDia(listOf(cumplido1, cumplido2), ahora, ids)?.id)
    }
}
