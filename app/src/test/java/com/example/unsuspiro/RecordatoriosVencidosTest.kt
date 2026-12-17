package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Recordatorios no confirmados: se editan durante su día y se limpian al día siguiente. */
class RecordatoriosVencidosTest {

    private fun ms(anio: Int, mes: Int, dia: Int, h: Int, m: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(anio, mes, dia, h, m, 0) }.timeInMillis

    /** Miércoles 2 de diciembre de 2026, 6:00 p. m. */
    private val ahora = ms(2026, Calendar.DECEMBER, 2, 18)

    private val sonoHoy = RecordatorioCita(1, "reunión", ms(2026, Calendar.DECEMBER, 2, 16), sonoMs = ms(2026, Calendar.DECEMBER, 2, 16))
    private val pendienteHoy = RecordatorioCita(2, "pagar el recibo", ms(2026, Calendar.DECEMBER, 2, 21), general = true)
    private val ayer = RecordatorioCita(3, "cita control", ms(2026, Calendar.DECEMBER, 1, 23, 59), sonoMs = ms(2026, Calendar.DECEMBER, 1, 23, 59))
    private val ayerSinSonar = RecordatorioCita(4, "vacuna", ms(2026, Calendar.DECEMBER, 1, 8))
    private val manana = RecordatorioCita(5, "dentista", ms(2026, Calendar.DECEMBER, 3, 9))

    // ---- 1. Durante el día: se conservan y se pueden editar ---------------------------------

    @Test
    fun losDeHoySeConservanAunqueYaHayanSonado() {
        val vencidos = RecordatoriosCita.deDiasPasados(listOf(sonoHoy, pendienteHoy, manana), ahora)
        assertTrue(vencidos.isEmpty())
        // Justo antes de medianoche sigue siendo "hoy".
        assertTrue(RecordatoriosCita.deDiasPasados(listOf(sonoHoy), ms(2026, Calendar.DECEMBER, 2, 23, 59)).isEmpty())
    }

    @Test
    fun editarUnoQueYaSonoReiniciaYaSonoYVuelveAProgramarse() {
        val nuevaHora = ms(2026, Calendar.DECEMBER, 3, 16) // mañana a la misma hora
        val lista = RecordatoriosCita.conEdicion(listOf(sonoHoy, pendienteHoy), 1, "reunión", nuevaHora, general = true)!!
        val editado = lista.first { it.id == 1L }
        assertEquals(nuevaHora, editado.instanteMs)
        assertEquals(0L, editado.sonoMs)
        assertEquals(1L, editado.id) // mismo id: mismo aviso y misma alarma
        assertTrue(editado.general)
        // Los demás no cambian.
        assertEquals(pendienteHoy, lista.first { it.id == 2L })
        // Con "ya sonó" en 0 y hora futura, la programación lo vuelve a armar a su nueva hora.
        val planes = RecordatoriosCita.planificar(lista, ahora)
        assertTrue(RecordatoriosCita.Plan.Programar(editado, nuevaHora) in planes)
    }

    @Test
    fun soloCambiarLaHoraDeHoyTambienReinicia() {
        val masTarde = ms(2026, Calendar.DECEMBER, 2, 20)
        val editado = RecordatoriosCita.conEdicion(listOf(sonoHoy), 1, "reunión", masTarde, general = false)!!.single()
        assertEquals(0L, editado.sonoMs)
        assertEquals(RecordatoriosCita.Plan.Programar(editado, masTarde), RecordatoriosCita.planificar(listOf(editado), ahora).single())
    }

    @Test
    fun editarUnoQueNoExisteNoCambiaNada() {
        assertNull(RecordatoriosCita.conEdicion(listOf(sonoHoy), 99, "x", ahora, general = false))
    }

    // ---- 2. Al pasar la medianoche: los de días anteriores se limpian -------------------------

    @Test
    fun losDeDiasAnterioresSonVencidos() {
        val vencidos = RecordatoriosCita.deDiasPasados(listOf(sonoHoy, ayer, pendienteHoy, ayerSinSonar, manana), ahora)
        assertEquals(setOf(3L, 4L), vencidos.map { it.id }.toSet())
    }

    @Test
    fun elDeHoyNoEditadoVenceAlDiaSiguiente() {
        val pasadaMedianoche = ms(2026, Calendar.DECEMBER, 3, 0, 1)
        assertEquals(listOf(1L), RecordatoriosCita.deDiasPasados(listOf(sonoHoy, manana), pasadaMedianoche).map { it.id })
    }
}
