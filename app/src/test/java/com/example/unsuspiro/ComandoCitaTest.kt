package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ComandoCitaTest {

    /** Martes 24 de noviembre de 2026, 10:00 (hora local). */
    private val ahora: Long = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.NOVEMBER, 24, 10, 0, 0)
    }.timeInMillis

    private fun fecha(anio: Int, mes: Int, dia: Int, hora: Int, minuto: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(anio, mes, dia, hora, minuto, 0) }.timeInMillis

    private fun entendida(texto: String): ComandoCita.Entendida =
        ComandoCitaVoz.interpretar(texto, ahora) as ComandoCita.Entendida

    @Test
    fun diaDeLaSemanaConHoraYMotivo() {
        val c = entendida("agrega alarma para el jueves, cita control general a las 8 am")
        assertEquals(fecha(2026, Calendar.NOVEMBER, 26, 8), c.instanteMs)
        assertEquals("cita médica de control general", c.motivo)
        assertFalse(c.horaSupuesta)
    }

    @Test
    fun fechaConMesConHoraYMotivo() {
        val c = entendida("agrega alarma para el 14 de diciembre, cita control general a las 8 am")
        assertEquals(fecha(2026, Calendar.DECEMBER, 14, 8), c.instanteMs)
        assertEquals("cita médica de control general", c.motivo)
    }

    @Test
    fun fechaNumericaYHoraConDosPuntos() {
        val c = entendida("recuérdame el 14/12 a las 3:30 pm la vacuna de la influenza")
        assertEquals(fecha(2026, Calendar.DECEMBER, 14, 15, 30), c.instanteMs)
        assertEquals("vacuna de la influenza", c.motivo)
    }

    @Test
    fun sinHoraQuedaALasOcho() {
        val c = entendida("agrega recordatorio el viernes cita con el dentista")
        assertEquals(fecha(2026, Calendar.NOVEMBER, 27, 8), c.instanteMs)
        assertEquals("cita con el dentista", c.motivo)
        assertTrue(c.horaSupuesta)
    }

    @Test
    fun deLaTardeYMismoDiaYaPasadoEsLaProximaSemana() {
        val c = entendida("agrega alarma para el martes a las 9 de la mañana control general")
        assertEquals(fecha(2026, Calendar.DECEMBER, 1, 9), c.instanteMs)
        val t = entendida("pon una alarma el lunes a las 3 de la tarde cita médica")
        assertEquals(fecha(2026, Calendar.NOVEMBER, 30, 15), t.instanteMs)
        assertEquals("cita médica", t.motivo)
    }

    @Test
    fun fechaPasadaEsDelAnioSiguienteYHoyPasadoNoSeGuarda() {
        val c = entendida("agrega alarma para el 3 de marzo cita control general a las 8 am")
        assertEquals(fecha(2027, Calendar.MARCH, 3, 8), c.instanteMs)
        assertTrue(ComandoCitaVoz.interpretar("agrega alarma para hoy a las 7 am cita médica", ahora) is ComandoCita.YaPaso)
    }

    @Test
    fun lasOrdenesDeMedicinasNoSonCitas() {
        assertNull(ComandoCitaVoz.interpretar("agrega acetaminofén cada 8 horas", ahora))
        assertNull(ComandoCitaVoz.interpretar("agrega ibuprofeno el jueves a las 8 am", ahora))
        assertNull(ComandoCitaVoz.interpretar("agrega alarma para el jueves cada 8 horas", ahora))
        assertNull(ComandoCitaVoz.interpretar("agrega alarma para el jueves, cita control general", ahora, Lengua.EN))
    }

    @Test
    fun agregarCitaConFechaEnEspanol() {
        val c = entendida("agregar cita el 26 de noviembre a las 8 am")
        assertEquals(fecha(2026, Calendar.NOVEMBER, 26, 8), c.instanteMs)
        assertEquals("cita médica", c.motivo)
    }

    @Test
    fun ingles() {
        val c = ComandoCitaVoz.interpretar("Add an appointment on November 26 at 8 a.m.", ahora, Lengua.EN) as ComandoCita.Entendida
        assertEquals(fecha(2026, Calendar.NOVEMBER, 26, 8), c.instanteMs)
        assertEquals("a doctor's appointment", c.motivo)
        val d = ComandoCitaVoz.interpretar("set a reminder for Thursday, doctor appointment at 3:30 pm", ahora, Lengua.EN) as ComandoCita.Entendida
        assertEquals(fecha(2026, Calendar.NOVEMBER, 26, 15, 30), d.instanteMs)
        assertEquals("a doctor appointment", d.motivo)
        val v = ComandoCitaVoz.interpretar("remind me on December 14th about my flu shot", ahora, Lengua.EN) as ComandoCita.Entendida
        assertEquals(fecha(2026, Calendar.DECEMBER, 14, 8), v.instanteMs)
        assertEquals("a flu shot", v.motivo)
        assertTrue(v.horaSupuesta)
        assertNull(ComandoCitaVoz.interpretar("add ibuprofen every 8 hours", ahora, Lengua.EN))
    }

    @Test
    fun portugues() {
        val c = ComandoCitaVoz.interpretar("adicionar consulta no dia 26 de novembro às 8 da manhã", ahora, Lengua.PT) as ComandoCita.Entendida
        assertEquals(fecha(2026, Calendar.NOVEMBER, 26, 8), c.instanteMs)
        assertEquals("uma consulta médica", c.motivo)
        val v = ComandoCitaVoz.interpretar("lembre-me na quinta às 3 da tarde da vacina da gripe", ahora, Lengua.PT) as ComandoCita.Entendida
        assertEquals(fecha(2026, Calendar.NOVEMBER, 26, 15), v.instanteMs)
        assertEquals("a vacina da gripe", v.motivo)
        assertNull(ComandoCitaVoz.interpretar("adicionar dipirona a cada 8 horas", ahora, Lengua.PT))
    }

    @Test
    fun citaSinDiaPideLaFechaYNoEsMedicina() {
        assertTrue(ComandoCitaVoz.interpretar("agrega una cita a las 8", ahora) is ComandoCita.FaltaFecha)
        assertTrue(ComandoCitaVoz.interpretar("add an appointment at 8 am", ahora, Lengua.EN) is ComandoCita.FaltaFecha)
        assertTrue(ComandoCitaVoz.interpretar("agendar consulta às 9", ahora, Lengua.PT) is ComandoCita.FaltaFecha)
    }

    @Test
    fun confirmaciones() {
        listOf("okay", "OK.", "gracias", "entiendo", "vale", "perfecto", "muchas gracias").forEach {
            assertTrue(it, ComandoCitaVoz.esConfirmacion(it))
        }
        assertFalse(ComandoCitaVoz.esConfirmacion("recuerda que hoy tienes cita médica"))
        assertFalse(ComandoCitaVoz.esConfirmacion(""))
    }

    @Test
    fun planDeProgramacion() {
        val futura = RecordatorioCita(1, "control", ahora + 60_000)
        val atrasadaHoy = RecordatorioCita(2, "vacuna", ahora - 60_000)
        val vieja = RecordatorioCita(3, "cita", ahora - 2 * 24 * 60 * 60_000L)
        val sonada = RecordatorioCita(4, "cita", ahora - 60_000, sonoMs = ahora - 30_000)
        val planes = RecordatoriosCita.planificar(listOf(futura, atrasadaHoy, vieja, sonada), ahora)
        assertEquals(RecordatoriosCita.Plan.Programar(futura, futura.instanteMs), planes[0])
        assertTrue((planes[1] as RecordatoriosCita.Plan.Programar).disparoMs > ahora)
        assertTrue(planes[2] is RecordatoriosCita.Plan.Descartar)
        assertTrue(planes[3] is RecordatoriosCita.Plan.Esperando)
    }

    @Test
    fun jsonIdaYVuelta() {
        val lista = listOf(RecordatorioCita(1, "cita médica de control general", ahora, 0), RecordatorioCita(2, "vacuna", ahora, 5))
        assertEquals(lista, RecordatoriosCita.desdeJson(RecordatoriosCita.aJson(lista)))
    }
}
