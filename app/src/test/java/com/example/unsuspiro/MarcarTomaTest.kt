package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * "Marcar como tomada" / "Ya la tomé": nunca antes de la hora de la toma; pasada la hora
 * se puede marcar con retraso (hasta 2 h, o el intervalo si es más corto).
 */
class MarcarTomaTest {

    private fun dia(d: Int, h: Int, m: Int = 0): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.JANUARY, d, h, m, 0)
    }.timeInMillis

    /** Registrada el día 5 a medianoche: todas las tomas del día 6 ya existían. */
    private fun med(horaMin: Int, cadaHoras: Int) = Medicamento(
        dia(5, 0), "Losartán", "1 pastilla", horaMin, cadaHoras, TODOS_LOS_DIAS,
        inicioMs = Medicamento.anclaDeHoy(horaMin, dia(5, 0))
    )

    @Test
    fun antesDeLaHora_noSePuedeMarcar() {
        assertFalse(ListaHoy.sePuedeMarcar(dia(6, 23, 6), dia(6, 22, 0)))
        assertFalse(ListaHoy.sePuedeMarcar(dia(6, 23, 6), dia(6, 23, 5)))
        assertTrue(ListaHoy.sePuedeMarcar(dia(6, 23, 6), dia(6, 23, 6)))
        assertTrue(ListaHoy.sePuedeMarcar(dia(6, 23, 6), dia(6, 23, 40)))
    }

    @Test
    fun antesDeLaHora_laListaMuestraLaProximaToma() {
        // 7 AM cada 8 h (7 AM, 3 PM, 11 PM). A las 4 PM ya se marcó la de las 3 PM.
        val m = med(7 * 60, 8)
        val tomadas = setOf("${m.id}@${dia(6, 15)}")
        val t = ListaHoy.siguientesParaMarcar(listOf(m), dia(6, 16), tomadas).single()
        assertEquals(dia(6, 23), t.instanteMs)
        assertFalse(ListaHoy.sePuedeMarcar(t.instanteMs, dia(6, 16)))
    }

    @Test
    fun pasadaLaHora_laTomaSigueParaMarcarlaConRetraso() {
        // La de las 3 PM no se marcó: a las 4:30 PM sigue en la lista y se puede marcar.
        val m = med(7 * 60, 8)
        val t = ListaHoy.siguientesParaMarcar(listOf(m), dia(6, 16, 30), emptySet()).single()
        assertEquals(dia(6, 15), t.instanteMs)
        assertTrue(ListaHoy.sePuedeMarcar(t.instanteMs, dia(6, 16, 30)))
        // Pasadas 2 h ya no: la lista muestra la siguiente (11 PM), aún no marcable.
        val luego = ListaHoy.siguientesParaMarcar(listOf(m), dia(6, 17, 1), emptySet()).single()
        assertEquals(dia(6, 23), luego.instanteMs)
    }

    @Test
    fun intervaloCorto_elRetrasoNoPasaDelIntervalo() {
        // Cada 1 h: la ventana es 1 h, así nunca esperan dos tomas de la misma medicina.
        val m = med(8 * 60, 1)
        assertEquals(60 * 60 * 1000L, ListaHoy.ventanaMarcar(m))
        assertEquals(ListaHoy.RETRASO_MAX_MARCAR_MS, ListaHoy.ventanaMarcar(med(8 * 60, 8)))
        val t = ListaHoy.siguientesParaMarcar(listOf(m), dia(6, 10, 30), emptySet()).single()
        assertEquals(dia(6, 10), t.instanteMs)
    }

    @Test
    fun tomasAnterioresAlRegistro_noAparecenParaMarcar() {
        // Registrada a las 10:22 PM con primera toma 9 PM de hoy: la de 9 PM no existió.
        val registro = dia(6, 22, 22)
        val m = Medicamento(
            registro, "Losartán", "1 pastilla", 21 * 60, 8, TODOS_LOS_DIAS,
            inicioMs = Medicamento.anclaDeHoy(21 * 60, registro)
        )
        val t = ListaHoy.siguientesParaMarcar(listOf(m), dia(6, 22, 30), emptySet()).single()
        assertTrue(t.instanteMs > dia(6, 22, 30))
    }

    @Test
    fun marcadaConRetraso_elHistorialLaCorrigeATomada() {
        // Ya se había registrado como omitida (pasó el margen): al marcarla queda "Tomada".
        val m = med(7 * 60, 8)
        val clave = "${m.id}@${dia(6, 15)}"
        val omitidas = Historial.omitidasNuevas(listOf(m), emptyList(), emptySet(), dia(6, 14), dia(6, 16), dia(6, 16))
        assertEquals(EstadoDosis.OMITIDA, omitidas.single { it.clave == clave }.estado)
        val corregida = Historial.registrarTomada(omitidas, listOf(m), clave, dia(6, 16, 30))
        assertEquals(EstadoDosis.TOMADA, corregida.single { it.clave == clave }.estado)
    }
}
