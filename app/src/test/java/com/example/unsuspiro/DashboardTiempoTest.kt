package com.example.unsuspiro

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Contador "Tu próxima medicina" y conteos de hoy del Dashboard, con la hora de Colombia
 * (UTC-5) y con la de un teléfono mal configurado en GMT.
 */
class DashboardTiempoTest {

    private lateinit var zonaOriginal: TimeZone

    @Before fun guardarZona() {
        zonaOriginal = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Bogota"))
    }

    @After fun restaurarZona() = TimeZone.setDefault(zonaOriginal)

    /** 22 de octubre de 2026 a la hora local indicada. */
    private fun hoy(h: Int, m: Int, s: Int = 0): Long = Calendar.getInstance().apply {
        clear(); set(2026, Calendar.OCTOBER, 22, h, m, s)
    }.timeInMillis

    /** Como la guarda el formulario al tocar "Guardar". */
    private fun registrada(horaMin: Int, cadaHoras: Int, registradaMs: Long, pruebaMin: Int = 0) = Medicamento(
        registradaMs, "Omega 3", "1 cápsula", horaMin, cadaHoras, TODOS_LOS_DIAS,
        intervaloMinutos = pruebaMin,
        inicioMs = Medicamento.anclaDeHoy(horaMin, registradaMs)
    )

    private fun contador(meds: List<Medicamento>, ahora: Long, tomadas: Set<String> = emptySet()): String {
        val proxima = Agenda.proximaToma(meds, ahora, tomadas, MARGEN_TOMA_MS)!!
        return Agenda.formatearCuentaRegresiva(proxima.instanteMs - ahora)
    }

    @Test
    fun ejemploDelReporte_faltanDosMinutos_marca00_01_59() {
        // Programada a las 2:36 PM para las 2:38 PM. El reloj del Dashboard avanza justo
        // después de cada segundo: a las 2:36:01 PM faltan 1 min 59 s.
        val m = registrada(14 * 60 + 38, 8, hoy(14, 36))
        assertEquals("00:01:59", contador(listOf(m), hoy(14, 36, 1)))
        assertEquals("00:00:01", contador(listOf(m), hoy(14, 37, 59)))
    }

    @Test
    fun modoPrueba_primeraTomaHaceUnMinuto_laSiguienteEnMenosDeDos() {
        // El caso del emulador: primera toma 9:35 PM, cada 2 min, registrada a las 9:36 PM.
        val m = registrada(21 * 60 + 35, 8, hoy(21, 36), pruebaMin = 2)
        assertEquals("00:00:59", contador(listOf(m), hoy(21, 36, 1)))
    }

    @Test
    fun telefonoEnGmt_laMismaHoraElegidaQuedaA19Horas() {
        // Mismo instante real (9:36 PM en Colombia = 2:36 AM GMT del día siguiente), pero
        // con el teléfono en GMT "hoy a las 9:35 PM" es dentro de 19 horas: así se vio el error.
        val instante = hoy(21, 36)
        TimeZone.setDefault(TimeZone.getTimeZone("GMT"))
        val m = registrada(21 * 60 + 35, 8, instante, pruebaMin = 2)
        assertEquals("18:58:59", contador(listOf(m), instante + 1000))
    }

    @Test
    fun alMarcarLaProxima_elContadorPasaALaSiguiente() {
        val m = registrada(14 * 60 + 38, 8, hoy(9, 0))
        val ahora = hoy(14, 36, 1)
        val proxima = Agenda.proximaToma(listOf(m), ahora)!!
        assertEquals(hoy(14, 38), proxima.instanteMs)
        // Marcada (sin reajuste de horario): la siguiente es la de las 10:38 PM.
        assertEquals("08:01:59", contador(listOf(m), ahora, setOf(proxima.clave)))
    }

    @Test
    fun tomasDeHoy_soloDe00_00a23_59_59() {
        // Cada hora desde las 12:00 AM: hoy son 24 tomas, de 12:00 AM a 11:00 PM.
        val m = registrada(0, 1, hoy(0, 0))
        for (ahora in listOf(hoy(0, 0), hoy(12, 0), hoy(23, 59, 59))) {
            val tomas = ListaHoy.tomasDeHoy(listOf(m), ahora)
            assertEquals(24, tomas.size)
            assertEquals(hoy(0, 0), tomas.first().instanteMs)
            assertEquals(hoy(23, 0), tomas.last().instanteMs)
        }
        // Un segundo después de medianoche ya es el día siguiente.
        val manana = ListaHoy.tomasDeHoy(listOf(m), hoy(23, 59, 59) + 1000)
        assertTrue(manana.all { it.instanteMs >= hoy(23, 59, 59) + 1000 })
    }

    @Test
    fun pendientesHoy_bajanAlMarcarYAlPasarLaHora() {
        // Cada 4 h desde las 6 AM: 6 AM, 10 AM, 2 PM, 6 PM, 10 PM.
        val m = registrada(6 * 60, 4, hoy(5, 0))
        val ahora = hoy(9, 0)
        val tomasHoy = ListaHoy.tomasDeHoy(listOf(m), ahora)
        assertEquals(5, tomasHoy.size)
        // A las 9 AM: la de las 6 AM ya pasó → quedan 4.
        assertEquals(4, ListaHoy.pendientesDeHoy(tomasHoy, emptySet(), ahora).size)
        // Marcada la de las 10 AM → 3.
        val diez = tomasHoy.first { it.instanteMs == hoy(10, 0) }.clave
        assertEquals(3, ListaHoy.pendientesDeHoy(tomasHoy, setOf(diez), ahora).size)
        // A las 2:00:01 PM, sin marcar nada: 6 PM y 10 PM → 2.
        assertEquals(2, ListaHoy.pendientesDeHoy(tomasHoy, emptySet(), hoy(14, 0, 1)).size)
        // Y coincide con lo que muestra "Lista de hoy" como pendiente.
        val estados = tomasHoy.map { ListaHoy.estadoDe(it, setOf(diez), ahora) }
        assertEquals(3, estados.count { it == EstadoItinerario.Pendiente })
    }
}
