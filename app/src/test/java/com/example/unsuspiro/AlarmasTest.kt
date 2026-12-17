package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AlarmasTest {

    /** Lunes 6 de enero de 2025 a la hora indicada. */
    private fun lunes(h: Int, m: Int = 0): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.JANUARY, 6, h, m, 0)
    }.timeInMillis

    private val aspirina = Medicamento(1, "Aspirina", "100 mg", 9 * 60, 8, TODOS_LOS_DIAS) // 1, 9, 17 h
    private val losartan = Medicamento(2, "Losartán", "50 mg", 20 * 60, 24, TODOS_LOS_DIAS)

    @Test
    fun unaAlarmaPorMedicina_enSuSiguienteToma() {
        val tomas = AlarmScheduler.tomasAProgramar(listOf(aspirina, losartan), emptySet(), lunes(10))
        assertEquals(mapOf(1L to lunes(17), 2L to lunes(20)), tomas.associate { it.medicamento.id to it.instanteMs })
    }

    @Test
    fun alSonar_seProgramaLaSiguiente() {
        // El receptor reprograma justo a la hora de la toma: debe agendar la de las 17:00, no repetir la de las 9:00.
        val t = AlarmScheduler.tomasAProgramar(listOf(aspirina), emptySet(), lunes(9)).single()
        assertEquals(lunes(17), t.instanteMs)
    }

    @Test
    fun tomadaAntesDeTiempo_noSuena() {
        val clave9 = "1@${lunes(9)}"
        val t = AlarmScheduler.tomasAProgramar(listOf(aspirina), setOf(clave9), lunes(8)).single()
        assertEquals(lunes(17), t.instanteMs)
    }

    @Test
    fun edicion_cambiaLaHoraProgramada() {
        val editada = aspirina.copy(horaInicioMin = 11 * 60, frecuenciaHoras = 24)
        val t = AlarmScheduler.tomasAProgramar(listOf(editada), emptySet(), lunes(10)).single()
        assertEquals(lunes(11), t.instanteMs)
    }

    @Test
    fun sinMedicinas_noHayAlarmas() {
        assertTrue(AlarmScheduler.tomasAProgramar(emptyList(), emptySet(), lunes(10)).isEmpty())
    }

    // ── Horarios flexibles ──

    @Test
    fun intervaloQueNoDivide24_reiniciaCadaDia() {
        // Cada 5 h desde las 9:00 → 0:00, 5:00, 9:00, 14:00, 19:00
        val m = Medicamento(3, "X", "", 9 * 60, 5, TODOS_LOS_DIAS)
        assertEquals(listOf(0, 5 * 60, 9 * 60, 14 * 60, 19 * 60), m.horariosDelDia)
        assertEquals(5, m.tomasPorDia)
    }

    @Test
    fun horasFijas_mandanSobreElIntervalo() {
        val m = Medicamento(4, "X", "", 9 * 60, 8, TODOS_LOS_DIAS, horasFijas = listOf(21 * 60 + 30, 7 * 60 + 15))
        assertEquals(listOf(7 * 60 + 15, 21 * 60 + 30), m.horariosDelDia)
        assertEquals("2 horas fijas", m.descripcionFrecuencia)
        // La alarma y el contador usan esas horas exactas.
        val t = AlarmScheduler.tomasAProgramar(listOf(m), emptySet(), lunes(10)).single()
        assertEquals(lunes(21, 30), t.instanteMs)
    }

    @Test
    fun horasFijas_seGuardanYLeenDelJson() {
        val m = Medicamento(5, "X", "1", 8 * 60, 8, setOf(1, 3), horasFijas = listOf(8 * 60, 13 * 60 + 45))
        val leido = Medicamento.listaDesdeJson(Medicamento.listaAJson(listOf(m))).single()
        assertEquals(m, leido)
    }

    @Test
    fun jsonAntiguo_sinHorasFijas_siguePorIntervalo() {
        val viejo = """[{"id":1,"nombre":"A","dosis":"","horaInicioMin":540,"frecuenciaHoras":8,"dias":[1,2]}]"""
        val m = Medicamento.listaDesdeJson(viejo).single()
        assertTrue(!m.usaHorasFijas)
        assertEquals(listOf(60, 540, 1020), m.horariosDelDia)
    }

    @Test
    fun intervaloPersonalizado_seConservaAlLeer() {
        val m = Medicamento(6, "X", "", 9 * 60, 5, TODOS_LOS_DIAS)
        assertEquals(5, Medicamento.listaDesdeJson(Medicamento.listaAJson(listOf(m))).single().frecuenciaHoras)
    }

    // ── Modo de prueba en minutos ──

    @Test
    fun pruebaCadaMinuto_alarmaEnElSiguienteMinuto() {
        val m = Medicamento(7, "Prueba", "", 9 * 60, 8, TODOS_LOS_DIAS, intervaloMinutos = 1)
        assertEquals(1440, m.tomasPorDia)
        val ahora = lunes(10, 15) + 20_000 // 10:15:20
        val t = AlarmScheduler.tomasAProgramar(listOf(m), emptySet(), ahora).single()
        assertEquals(lunes(10, 16), t.instanteMs)
        // Al sonar, la siguiente queda un minuto después.
        assertEquals(lunes(10, 17), AlarmScheduler.tomasAProgramar(listOf(m), emptySet(), t.instanteMs).single().instanteMs)
    }

    @Test
    fun pruebaCada5Minutos_alineadoConLaPrimeraToma() {
        val m = Medicamento(8, "Prueba", "", 9 * 60 + 2, 8, TODOS_LOS_DIAS, intervaloMinutos = 5)
        val t = AlarmScheduler.tomasAProgramar(listOf(m), emptySet(), lunes(10, 0)).single()
        assertEquals(lunes(10, 2), t.instanteMs)
        assertEquals("Cada 5 min (prueba)", m.descripcionFrecuencia)
    }

    @Test
    fun pruebaEnMinutos_seGuardaEnJson() {
        val m = Medicamento(9, "Prueba", "", 9 * 60, 8, TODOS_LOS_DIAS, intervaloMinutos = 2)
        assertEquals(m, Medicamento.listaDesdeJson(Medicamento.listaAJson(listOf(m))).single())
    }
}
