package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/** La serie de tomas parte SIEMPRE de la hora de la primera toma y suma el intervalo. */
class PrimeraTomaTest {

    /** 20 oct 2026 a la hora dada. */
    private fun a(hora: Int, minuto: Int = 0, dia: Int = 20): Long = Calendar.getInstance().apply {
        set(2026, Calendar.OCTOBER, dia, hora, minuto, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun med(horaInicio: Int, cada: Int, ahora: Long) = Medicamento(
        id = ahora, nombre = "X", dosis = "", horaInicioMin = horaInicio * 60, frecuenciaHoras = cada,
        dias = TODOS_LOS_DIAS, inicioMs = Medicamento.anclaDeHoy(horaInicio * 60, ahora)
    )

    @Test
    fun nadaAntesDeLaPrimeraToma() {
        // Registrada a la 1:00 AM, primera toma 12:00 PM cada 4 h: la próxima es 12:00 PM,
        // no 4:00 AM ni 8:00 AM (antes salían por repetir el patrón desde la medianoche).
        val ahora = a(1)
        val m = med(12, 4, ahora)
        assertEquals(a(12), Agenda.siguienteDe(m, ahora)!!.instanteMs)
        assertEquals(
            listOf(a(12), a(16), a(20)),
            Agenda.tomasDeHoy(listOf(m), ahora).map { it.instanteMs }
        )
    }

    @Test
    fun siguienteDeLaSerieEnTiempoReal() {
        // Primera toma 12:00 PM cada 4 h: a las 1:30 PM la próxima es 4:00 PM; a las 9 PM, 12:00 AM.
        val m = med(12, 4, a(11))
        assertEquals(a(16), Agenda.siguienteDe(m, a(13, 30))!!.instanteMs)
        assertEquals(a(0, dia = 21), Agenda.siguienteDe(m, a(21))!!.instanteMs)
        // El conteo regresivo son los milisegundos exactos hasta esa toma.
        assertEquals(2L * 60 * 60 * 1000 + 30 * 60 * 1000, a(16) - a(13, 30))
    }

    @Test
    fun primeraTomaYaPasadaHoyContinuaLaSerie() {
        // Registrada a las 10:00 AM con primera toma 8:00 AM cada 4 h: la próxima es 12:00 PM.
        val m = med(8, 4, a(10))
        assertEquals(a(12), Agenda.siguienteDe(m, a(10))!!.instanteMs)
    }

    @Test
    fun intervaloQueNoDivide24SigueSumando() {
        // Cada 5 h desde las 12:00 PM: 12, 5 PM, 10 PM, 3 AM, 8 AM, 1 PM…
        val m = med(12, 5, a(11))
        val tomas = Agenda.tomasEntre(listOf(m), a(0), a(14, dia = 21)).map { it.instanteMs }
        assertEquals(listOf(a(12), a(17), a(22), a(3, dia = 21), a(8, dia = 21), a(13, dia = 21)), tomas)
    }

    @Test
    fun seGuardaEnJson() {
        val m = med(12, 4, a(1))
        assertEquals(m.inicioMs, Medicamento.desdeJson(m.aJson())!!.inicioMs)
    }
}
