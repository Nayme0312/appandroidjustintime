package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Regla: con la suscripción vencida o bloqueada (30 días sin conexión) no suena ninguna alarma. */
class AlarmasSuscripcionTest {

    private val dia = 24L * 60 * 60 * 1000

    /** Lunes 6 de enero de 2025 a la hora indicada. */
    private fun lunes(h: Int, m: Int = 0): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.JANUARY, 6, h, m, 0)
    }.timeInMillis

    private val aspirina = Medicamento(1, "Aspirina", "100 mg", 9 * 60, 8, TODOS_LOS_DIAS)
    private val losartan = Medicamento(2, "Losartán", "50 mg", 20 * 60, 24, TODOS_LOS_DIAS)
    private val meds = listOf(aspirina, losartan)

    private fun sesion(activa: Boolean, verificadaMs: Long?) = Sesion(
        nombre = "María", correo = null, suscripcionActiva = activa,
        suscripcionVerificadaMs = verificadaMs, medicamentos = meds, tomadas = emptySet()
    )

    private fun tomas(s: Sesion, ahora: Long) =
        AlarmScheduler.tomasAProgramar(s.medicamentos, s.tomadas, ahora, ReglaSuscripcion.acceso(s, ahora))

    @Test
    fun soloElAccesoCompletoPermiteAlarmas() {
        assertTrue(ReglaSuscripcion.alarmasPermitidas(AccesoPremium.COMPLETO))
        assertFalse(ReglaSuscripcion.alarmasPermitidas(AccesoPremium.VERIFICACION_REQUERIDA))
        assertFalse(ReglaSuscripcion.alarmasPermitidas(AccesoPremium.SIN_SUSCRIPCION))
    }

    @Test
    fun conAccesoCompleto_seProgramanTodas() {
        val ahora = lunes(10)
        assertEquals(2, tomas(sesion(true, ahora - 5 * dia), ahora).size)
    }

    @Test
    fun dia29SinConexion_siguenSonando() {
        val ahora = lunes(10)
        assertEquals(2, tomas(sesion(true, ahora - 29 * dia), ahora).size)
    }

    @Test
    fun alCumplir30DiasSinConexion_seCancelanTodas() {
        val ahora = lunes(10)
        assertTrue(tomas(sesion(true, ahora - 30 * dia), ahora).isEmpty())
        assertTrue(tomas(sesion(true, ahora - 45 * dia), ahora).isEmpty())
    }

    @Test
    fun suscripcionVencida_noSuenaNinguna() {
        val ahora = lunes(10)
        assertTrue(tomas(sesion(false, ahora), ahora).isEmpty())
    }

    @Test
    fun relojAtrasado_noSuenaNinguna() {
        val ahora = lunes(10)
        assertTrue(tomas(sesion(true, ahora + 3 * dia), ahora).isEmpty())
    }

    @Test
    fun justoPasado30Dias_bloqueaYCancela() {
        val ahora = lunes(10)
        val simulada = sesion(true, ahora - ReglaSuscripcion.PLAZO_OFFLINE_MS - 60_000)
        assertEquals(AccesoPremium.VERIFICACION_REQUERIDA, ReglaSuscripcion.acceso(simulada, ahora))
        assertTrue(tomas(simulada, ahora).isEmpty())
    }

    @Test
    fun alVerificarDeNuevo_vuelvenLasMismasAlarmas() {
        val ahora = lunes(10)
        val bloqueada = sesion(true, ahora - 31 * dia)
        assertTrue(tomas(bloqueada, ahora).isEmpty())
        // Verificación exitosa con Google Play: la fecha pasa a "ahora" y se reprograman.
        val verificada = bloqueada.copy(suscripcionVerificadaMs = ahora)
        val reprogramadas = tomas(verificada, ahora)
        assertEquals(mapOf(1L to lunes(17), 2L to lunes(20)), reprogramadas.associate { it.medicamento.id to it.instanteMs })
    }
}
