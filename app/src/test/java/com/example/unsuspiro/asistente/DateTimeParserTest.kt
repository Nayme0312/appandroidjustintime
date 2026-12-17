package com.example.unsuspiro.asistente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** "Ahora" es el martes 24/11/2026 a las 10:00 (Bogotá). */
class DateTimeParserTest : PruebaAsistente() {

    private fun a(t: String, respuesta: Boolean = false) =
        DateTimeParser.analizar(LanguageProcessor.procesar(t).preparado, ahora, respuesta)

    private fun m(t: String) = a(t).momento!!

    @Test
    fun horaSinMananaNiTardeQuedaConDosOpciones() {
        val x = m("mañana a las 8")
        assertEquals(manana, x.diaMs)
        assertNull(x.minuto)
        assertEquals(listOf(hm(8), hm(20)), x.opcionesMinuto)
    }

    @Test
    fun ahoritaEligeLaFranjaMasCercana() {
        // A las 10:00: las 8:30 de la mañana ya pasaron → 8:30 de la noche, hoy.
        val x = m("ahorita a las 8:30")
        assertEquals(hoy, x.diaMs)
        assertEquals(hm(20, 30), x.minuto)
        assertTrue(x.opcionesMinuto.isEmpty())
        // A las 7:00 de la mañana: las 8:30 de la mañana es lo próximo.
        ahora = ms(2026, 11, 24, 7, 0)
        assertEquals(hm(8, 30), m("ahorita a las 8:30").minuto)
        // A las 9 de la noche ya pasaron las dos: la más reciente (luego se avisa que ya pasó).
        ahora = ms(2026, 11, 24, 21, 0)
        assertEquals(hm(20, 30), m("ahorita a las 8:30").minuto)
    }

    @Test
    fun sinAhoritaLaHoraSigueAmbigua() {
        assertEquals(listOf(hm(8, 30), hm(20, 30)), m("a las 8:30").opcionesMinuto)
        // Con la parte del día dicha, manda la parte del día.
        assertEquals(hm(8, 30), m("ahorita a las 8:30 de la mañana").minuto)
    }

    @Test
    fun horaConParteDelDia() {
        assertEquals(hm(20), m("mañana a las 8 de la noche").minuto)
        assertEquals(hm(15, 30), m("a las 3 y media de la tarde").minuto)
        assertEquals(hm(20, 30), m("a las 8:30 pm").minuto)
        assertEquals(hm(7), m("a las 7 de la mañana").minuto)
        assertEquals(hm(13), m("a la una de la tarde").minuto)
        assertEquals(hm(6, 45), m("a las 7 menos cuarto de la mañana").minuto)
        assertEquals(hm(12), m("al mediodía").minuto)
        assertEquals(hm(5), m("a las 5 de la madrugada").minuto)
    }

    @Test
    fun horaDeVeinticuatroHorasNoEsAmbigua() {
        assertEquals(hm(15, 30), m("a las 15:30").minuto)
        assertEquals(hm(0), m("a medianoche").minuto)
    }

    @Test
    fun laDeMananaNoSeConfundeConElDia() {
        val x = m("a las 9 de la mañana")
        assertNull(x.diaMs)
        assertEquals(hm(9), x.minuto)
        val y = m("mañana a las 9 de la mañana")
        assertEquals(manana, y.diaMs)
        assertEquals(hm(9), y.minuto)
    }

    @Test
    fun partesDelDiaSinHora() {
        val noche = m("esta noche a las 9")
        assertEquals(hoy, noche.diaMs)
        assertEquals(hm(21), noche.minuto)
        val tarde = m("mañana en la tarde")
        assertEquals(manana, tarde.diaMs)
        assertEquals(ParteDelDia.TARDE, tarde.parteDelDia)
        assertNull(tarde.minuto)
    }

    @Test
    fun duracionesRelativas() {
        assertEquals(hm(12), m("en 2 horas").minuto)
        assertEquals(hoy, m("en 2 horas").diaMs)
        assertEquals(hm(10, 30), m("dentro de media hora").minuto)
        assertEquals(hm(10, 20), m("en 20 minutos").minuto)
        val dias = m("en 3 días")
        assertEquals(dia(27), dias.diaMs)
        assertNull(dias.minuto)
    }

    @Test
    fun fechasConNombre() {
        assertEquals(dia(27), m("el viernes").diaMs)
        assertEquals(dia(30), m("el lunes").diaMs)
        assertEquals(dia(15, 12), m("el 15 de diciembre").diaMs)
        assertEquals(dia(26), m("pasado mañana").diaMs)
        // Una fecha sin año que ya pasó es la del año siguiente.
        assertEquals(dia(10, 11, 2027), m("el 10 de noviembre").diaMs)
        assertEquals(dia(30), m("el día 30").diaMs)
        assertEquals(dia(5, 12), m("el día 5").diaMs)
    }

    @Test
    fun elMartesDichoUnMartesEsAmbiguo() {
        val x = m("el martes")
        assertNull(x.diaMs)
        assertEquals(listOf(hoy, dia(1, 12)), x.opcionesDia)
        // "El próximo martes" o "el martes de la próxima semana" no dejan duda.
        assertEquals(dia(1, 12), m("el próximo martes").diaMs)
        assertEquals(dia(1, 12), m("el martes de la próxima semana").diaMs)
    }

    @Test
    fun rangosParaConsultas() {
        val semana = a("la próxima semana")
        assertEquals(Rango(dia(30), dia(7, 12), TipoRango.SEMANA), semana.rango)
        assertTrue(semana.semanaSinDia)
        assertNull(semana.momento)
        assertEquals(Rango(dia(28), dia(30), TipoRango.FIN_DE_SEMANA), a("este fin de semana").rango)
        assertEquals(Rango(hoy, dia(30), TipoRango.SEMANA), a("esta semana").rango)
        assertEquals(Rango(manana, dia(26), TipoRango.DIA), a("mañana").rango)
    }

    @Test
    fun repeticiones() {
        assertEquals(Repeticion.Diaria, a("todos los días").repeticion)
        assertEquals(Repeticion.CadaHoras(8), a("cada 8 horas").repeticion)
        assertEquals(Repeticion.Semanal((1..5).toSet()), a("de lunes a viernes").repeticion)
        assertEquals(Repeticion.Semanal(setOf(2, 4)), a("los martes y jueves").repeticion)
        assertEquals(Repeticion.CadaDias(2), a("día de por medio").repeticion)
        assertEquals(Repeticion.Semanal(setOf(6, 7)), a("los fines de semana").repeticion)
        assertEquals(3, a("tres veces al día").vecesAlDia)
    }

    @Test
    fun desplazamientos() {
        assertEquals(60, a("atrásalo una hora").desplazamientoMin)
        assertEquals(-30, a("adelántalo media hora").desplazamientoMin)
        assertEquals(15, a("pospónlo 15 minutos").desplazamientoMin)
        assertEquals(90, a("córrelo una hora y media").desplazamientoMin)
        // Sin un verbo de mover, "una hora" no es un desplazamiento.
        assertNull(a("una hora").desplazamientoMin)
    }

    @Test
    fun elRestoNoTieneLaFechaNiLaHora() {
        assertEquals("recuérdame llamar a juan", a("Recuérdame llamar a Juan mañana a las 8").resto)
        assertEquals("tengo cita con el dentista", a("El viernes 27 de noviembre tengo cita con el dentista a las 3 de la tarde").resto)
    }

    @Test
    fun horaSueltaSoloEnUnaRespuesta() {
        assertNull(a("8").momento)
        assertEquals(listOf(hm(8), hm(20)), a("8", respuesta = true).momento!!.opcionesMinuto)
        assertEquals(listOf(hm(8, 30), hm(20, 30)), a("las 8 y media", respuesta = true).momento!!.opcionesMinuto)
        assertEquals(hm(20), a("8 de la noche", respuesta = true).momento!!.minuto)
    }

    @Test
    fun variasHorasEnOrden() {
        val h = a("a las 8 de la mañana y a las 8 de la noche").horas
        assertEquals(listOf(hm(8), hm(20)), h.map { it.minuto })
    }

    @Test
    fun elegirLaHoraSegunLaParteDelDia() {
        val o = DateTimeParser.opciones(8, 0)
        assertEquals(hm(8), DateTimeParser.elegir(o, ParteDelDia.MANANA))
        assertEquals(hm(20), DateTimeParser.elegir(o, ParteDelDia.NOCHE))
        assertEquals(hm(12), DateTimeParser.elegir(DateTimeParser.opciones(12, 0), ParteDelDia.TARDE))
        assertEquals(listOf(hm(12), hm(0)), DateTimeParser.opciones(12, 0))
    }
}

/** Zona con horario de verano: "mañana a las 8" son las 8 locales aunque esa noche cambie la hora. */
class DateTimeParserHorarioDeVeranoTest : PruebaAsistente() {

    override fun zona() = "America/New_York"

    @Test
    fun mananaALas8RespetaElCambioDeHora() {
        // Sábado 31/10/2026 10:00 (EDT); el domingo 1/11 a las 2:00 vuelve la hora estándar (EST).
        val sabado = ms(2026, 10, 31, 10, 0)
        val p = LanguageProcessor.procesar("mañana a las 8 de la mañana").preparado
        val momento = DateTimeParser.analizar(p, sabado).momento!!
        val instante = momento.instanteMs()!!
        val cal = Calendar.getInstance().apply { timeInMillis = instante }
        assertEquals(1, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(8, cal.get(Calendar.HOUR_OF_DAY))
        // 23 horas reales (no 22 ni 24): el día del cambio tiene 25.
        assertEquals(23L * 60 * 60 * 1000, instante - sabado)
    }
}
