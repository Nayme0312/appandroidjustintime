package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Reloj parlante: solo en punto, solo dentro del rango y solo si está activo. */
class RelojParlanteTest {

    private fun a(h: Int, m: Int = 0, s: Int = 0, dia: Int = 6): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.JANUARY, dia, h, m, s)
    }.timeInMillis

    private val de6a20 = ConfigReloj(activo = true, inicioHora = 6, finHora = 20)

    @Test
    fun rangoNormal_incluyeAmbosExtremos() {
        assertTrue(RelojParlante.enRango(6, 6, 20))
        assertTrue(RelojParlante.enRango(13, 6, 20))
        assertTrue(RelojParlante.enRango(20, 6, 20))
        assertFalse(RelojParlante.enRango(5, 6, 20))
        assertFalse(RelojParlante.enRango(21, 6, 20))
        assertFalse(RelojParlante.enRango(0, 6, 20))
    }

    @Test
    fun rangoQueCruzaLaMedianoche() {
        assertTrue(RelojParlante.enRango(22, 22, 6))
        assertTrue(RelojParlante.enRango(0, 22, 6))
        assertTrue(RelojParlante.enRango(6, 22, 6))
        assertFalse(RelojParlante.enRango(12, 22, 6))
    }

    @Test
    fun mismaHoraDeInicioYFin_soloEsaHora() {
        assertTrue(RelojParlante.enRango(9, 9, 9))
        assertFalse(RelojParlante.enRango(10, 9, 9))
    }

    @Test
    fun desactivado_noProgramaNada() {
        assertNull(RelojParlante.proximoAnuncio(de6a20.copy(activo = false), a(10, 15)))
    }

    @Test
    fun proximoAnuncio_esLaSiguienteHoraEnPunto() {
        assertEquals(a(11), RelojParlante.proximoAnuncio(de6a20, a(10, 15, 30)))
        // Justo en punto: la de ahora ya se dijo, sigue la próxima.
        assertEquals(a(11), RelojParlante.proximoAnuncio(de6a20, a(10)))
        assertEquals(a(11), RelojParlante.proximoAnuncio(de6a20, a(10, 59, 59)))
    }

    @Test
    fun fueraDelRango_esperaAlInicioDelDiaSiguiente() {
        // A las 8:30 PM (fin 8:00 PM) → mañana 6:00 AM.
        assertEquals(a(6, dia = 7), RelojParlante.proximoAnuncio(de6a20, a(20, 30)))
        // De madrugada → hoy 6:00 AM.
        assertEquals(a(6), RelojParlante.proximoAnuncio(de6a20, a(3, 10)))
        // La última del día (8:00 PM) sí se anuncia.
        assertEquals(a(20), RelojParlante.proximoAnuncio(de6a20, a(19, 1)))
    }

    @Test
    fun todasLasHorasDeUnDia_soloDentroDelRango() {
        var t = a(0)
        val anunciadas = mutableListOf<Int>()
        while (true) {
            t = RelojParlante.proximoAnuncio(de6a20, t)!!
            if (t >= a(0, dia = 7)) break
            anunciadas += Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.HOUR_OF_DAY)
        }
        assertEquals((6..20).toList(), anunciadas)
    }

    @Test
    fun debeAnunciar_respetaRangoActivoYRetraso() {
        assertTrue(RelojParlante.debeAnunciar(de6a20, a(9), a(9, 0, 1)))
        assertFalse(RelojParlante.debeAnunciar(de6a20.copy(activo = false), a(9), a(9, 0, 1)))
        // El usuario cambió el rango después de programarse.
        assertFalse(RelojParlante.debeAnunciar(de6a20.copy(inicioHora = 10), a(9), a(9, 0, 1)))
        // Llegó muy tarde (celular apagado, Doze): no se dice una hora vieja.
        assertFalse(RelojParlante.debeAnunciar(de6a20, a(9), a(9, 10)))
    }

    // ---------- Programación exacta (AlarmManager) ----------

    private val de6a22 = ConfigReloj(activo = true, inicioHora = 6, finHora = 22)

    private fun campos(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.let {
        listOf(it.get(Calendar.MINUTE), it.get(Calendar.SECOND), it.get(Calendar.MILLISECOND))
    }

    @Test
    fun conPermiso_seProgramaExactaYEnPunto() {
        val plan = RelojParlante.planificar(de6a22, a(14, 37, 12) + 345, exactasPermitidas = true)!!
        assertEquals(RelojParlante.TipoAlarma.EXACTA, plan.tipo)
        assertEquals(a(15), plan.instanteMs)
        assertEquals(listOf(0, 0, 0), campos(plan.instanteMs)) // 3:00:00.000 exacto
    }

    @Test
    fun sinPermiso_quedaAproximada_yDesactivado_nada() {
        assertEquals(
            RelojParlante.TipoAlarma.APROXIMADA,
            RelojParlante.planificar(de6a22, a(14, 37), exactasPermitidas = false)!!.tipo
        )
        assertNull(RelojParlante.planificar(de6a22.copy(activo = false), a(14, 37), exactasPermitidas = true))
    }

    @Test
    fun cadenaDeUnDia_conRango6a22_cadaAlarmaEnPuntoYSinHuecos() {
        // Simula al receptor: cada alarma, al sonar, programa la siguiente desde su hora objetivo.
        var plan = RelojParlante.planificar(de6a22, a(5, 30), exactasPermitidas = true)!!
        val horas = mutableListOf<Int>()
        while (plan.instanteMs < a(0, dia = 7)) {
            assertEquals(RelojParlante.TipoAlarma.EXACTA, plan.tipo)
            assertEquals(listOf(0, 0, 0), campos(plan.instanteMs))
            assertTrue(RelojParlante.debeAnunciar(de6a22, plan.instanteMs, plan.instanteMs + 200))
            horas += Calendar.getInstance().apply { timeInMillis = plan.instanteMs }.get(Calendar.HOUR_OF_DAY)
            plan = RelojParlante.planificar(de6a22, plan.instanteMs, exactasPermitidas = true)!!
        }
        assertEquals((6..22).toList(), horas) // 6 AM … 10 PM, una vez cada una
        assertEquals(a(6, dia = 7), plan.instanteMs) // y sigue mañana a las 6:00 AM
    }

    @Test
    fun alarmaQueLlegaUnosSegundosTarde_laSiguienteSigueEnPunto() {
        // La de las 9:00 se entrega a las 9:00:03 (reposo profundo): se dice y la próxima es 10:00:00.
        assertTrue(RelojParlante.debeAnunciar(de6a22, a(9), a(9, 0, 3)))
        assertEquals(a(10), RelojParlante.planificar(de6a22, maxOf(a(9, 0, 3), a(9)), true)!!.instanteMs)
    }

    @Test
    fun ultimaHoraDelRango_luegoSaltaAlDiaSiguiente() {
        assertEquals(a(22), RelojParlante.planificar(de6a22, a(21, 0, 0) + 1, true)!!.instanteMs)
        assertEquals(a(6, dia = 7), RelojParlante.planificar(de6a22, a(22), true)!!.instanteMs)
        assertFalse(RelojParlante.debeAnunciar(de6a22, a(23), a(23)))
    }

    @Test
    fun mensaje_diceLaHoraEnPunto() {
        assertEquals("Son las ocho en punto de la mañana.", RelojParlante.mensaje(8))
        assertEquals("Es la una en punto de la tarde.", RelojParlante.mensaje(13))
        assertEquals("Son las doce en punto del mediodía.", RelojParlante.mensaje(12))
        assertEquals("Son las ocho en punto de la noche.", RelojParlante.mensaje(20))
        assertEquals("It's eight o'clock in the morning.", RelojParlante.mensaje(8, ingles = true))
        assertEquals("It's twelve noon.", RelojParlante.mensaje(12, ingles = true))
    }

    // ---------- Volumen audible ----------

    @Test
    fun volumen_enCeroOBajo_subeALaMitadDelMaximo() {
        assertEquals(4, RelojParlante.volumenAudible(0, 7)) // ceil(3.5)
        assertEquals(4, RelojParlante.volumenAudible(2, 7))
        assertEquals(8, RelojParlante.volumenAudible(1, 15))
    }

    @Test
    fun volumen_yaAudible_noSeToca_yNuncaSeBaja() {
        assertEquals(5, RelojParlante.volumenAudible(5, 7))
        assertEquals(7, RelojParlante.volumenAudible(7, 7))
        // Un valor fuera de rango se acota al máximo.
        assertEquals(7, RelojParlante.volumenAudible(99, 7))
    }

    @Test
    fun volumen_casosLimite() {
        // Sin canal de alarma (máximo 0): se deja igual.
        assertEquals(0, RelojParlante.volumenAudible(0, 0))
        // Aun con fracción 0 se garantiza al menos 1 (nunca mudo).
        assertEquals(1, RelojParlante.volumenAudible(0, 7, fraccion = 0f))
        assertEquals(1, RelojParlante.volumenAudible(0, 1))
    }

    // ---------- Avisos de Ajustes (permiso exacto) ----------

    @Test
    fun avisos_soloSiEstaActivo() {
        assertEquals(emptyList<RelojParlante.Aviso>(), RelojParlante.avisos(false, false))
        assertEquals(emptyList<RelojParlante.Aviso>(), RelojParlante.avisos(true, true))
        assertEquals(listOf(RelojParlante.Aviso.PermisoExacto), RelojParlante.avisos(true, exactasPermitidas = false))
    }

    // ---------- Cadena de alarmas: sin huecos varios días ----------

    @Test
    fun cadenaDeUnaSemana_siempreEnPunto_yUnaVezPorHora() {
        // Cada alarma reprograma la siguiente desde su propia hora objetivo (como el receptor).
        var plan = RelojParlante.planificar(de6a22, a(0), exactasPermitidas = true)!!
        var total = 0
        while (plan.instanteMs < a(0, dia = 13)) {
            assertEquals(listOf(0, 0, 0), campos(plan.instanteMs))
            val sig = RelojParlante.planificar(de6a22, plan.instanteMs, true)!!
            assertTrue(sig.instanteMs > plan.instanteMs)
            plan = sig
            total++
        }
        assertEquals(7 * 17, total) // 17 anuncios (6..22) × 7 días
    }

    @Test
    fun alarmaQueLlegaAntesDeTiempo_noRepiteLaMismaHora() {
        // Si Android la entrega 1 s antes, el receptor usa maxOf(ahora, objetivo): sigue la próxima hora.
        assertTrue(RelojParlante.debeAnunciar(de6a22, a(9), a(8, 59, 59)))
        assertEquals(a(10), RelojParlante.planificar(de6a22, maxOf(a(8, 59, 59), a(9)), true)!!.instanteMs)
    }
}
