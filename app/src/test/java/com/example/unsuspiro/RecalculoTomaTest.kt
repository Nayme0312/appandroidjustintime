package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Recálculo de la próxima toma desde la hora real de confirmación ("ya me la tomé"). */
class RecalculoTomaTest {

    private fun dia(d: Int, h: Int, m: Int = 0): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.JANUARY, d, h, m, 0)
    }.timeInMillis

    /** Cada 8 h desde el 6 de enero a las 8:00 AM → 8:00, 16:00, 0:00… */
    private val med = Medicamento(1, "Amoxicilina", "500 mg", 8 * 60, 8, TODOS_LOS_DIAS, inicioMs = dia(6, 8))

    @Test
    fun confirmadaTarde_laProximaSeCuentaDesdeLaConfirmacion() {
        // Programada 8:00 AM, confirmada 8:30 AM → próxima 4:30 PM (no 4:00 PM).
        val m = Agenda.reanclar(med, dia(6, 8), dia(6, 8, 30) + 42_000)!!
        val tomadas = setOf("1@${dia(6, 8)}")
        assertEquals(dia(6, 16, 30), Agenda.siguienteDe(m, dia(6, 8, 31), tomadas)!!.instanteMs)
        assertEquals(dia(6, 16, 30), AlarmScheduler.tomasAProgramar(listOf(m), tomadas, dia(6, 8, 31)).single().instanteMs)
        // Y la serie sigue desde ahí: 4:30 PM, 12:30 AM, 8:30 AM…
        assertEquals(
            listOf(dia(6, 16, 30), dia(7, 0, 30), dia(7, 8, 30)),
            Agenda.tomasEntre(listOf(m), dia(6, 9), dia(7, 9)).map { it.instanteMs }
        )
    }

    @Test
    fun lasTomasPasadasNoCambian() {
        // La de las 8:00 AM sigue en la agenda de hoy (aparece como tomada en "Tomas de hoy").
        val m = Agenda.reanclar(med, dia(6, 8), dia(6, 8, 30))!!
        assertEquals(listOf(dia(6, 8), dia(6, 16, 30)), Agenda.tomasDeHoy(listOf(m), dia(6, 12)).map { it.instanteMs }.filter { it < dia(7, 0) })
    }

    @Test
    fun confirmadaAntes_tambienSeRecalcula() {
        val m = Agenda.reanclar(med, dia(6, 16), dia(6, 15, 30))!!
        assertEquals(dia(6, 23, 30), Agenda.siguienteDe(m, dia(6, 15, 31), setOf("1@${dia(6, 16)}"))!!.instanteMs)
    }

    @Test
    fun variasConfirmaciones_seEncadenan() {
        val m1 = Agenda.reanclar(med, dia(6, 8), dia(6, 8, 30))!!
        val m2 = Agenda.reanclar(m1, dia(6, 16, 30), dia(6, 17, 10))!!
        assertEquals(dia(7, 1, 10), Agenda.siguienteDe(m2, dia(6, 17, 11))!!.instanteMs)
        // Sobrevive a guardarse y leerse de DataStore.
        assertEquals(m2, Medicamento.listaDesdeJson(Medicamento.listaAJson(listOf(m2))).single())
    }

    @Test
    fun deshacer_vuelveAlHorarioAnterior() {
        val m = Agenda.reanclar(med, dia(6, 8), dia(6, 8, 30))!!
        val vuelta = Agenda.quitarReajuste(listOf(m), "1@${dia(6, 8)}")!!.single()
        assertEquals(dia(6, 16), Agenda.siguienteDe(vuelta, dia(6, 9))!!.instanteMs)
    }

    @Test
    fun confirmacionVieja_noMueveElHorario() {
        // La de las 8:00 AM confirmada a las 5:00 PM, cuando ya pasó la de las 4:00 PM.
        assertNull(Agenda.reanclar(med, dia(6, 8), dia(6, 17)))
    }

    @Test
    fun horasFijas_noSeRecalculan() {
        val fijas = Medicamento(2, "Losartán", "50 mg", 8 * 60, 8, TODOS_LOS_DIAS, horasFijas = listOf(8 * 60, 20 * 60))
        assertNull(Agenda.reanclar(fijas, dia(6, 8), dia(6, 8, 30)))
    }

    @Test
    fun reajustesViejos_seFundenSinCambiarElHorario() {
        var m = med
        var t = dia(6, 8)
        repeat(20) { // ~7 días confirmando siempre 10 minutos tarde
            m = Agenda.reanclar(m, t, t + 10 * 60_000)!!
            t = Agenda.siguienteDe(m, t)!!.instanteMs
        }
        assertTrue(m.reajustes.size < 20)
        assertEquals(t, Agenda.siguienteDe(m, t - 1)!!.instanteMs)
        assertEquals(t + 8 * 60 * 60_000, Agenda.siguienteDe(m, t)!!.instanteMs)
    }
}
