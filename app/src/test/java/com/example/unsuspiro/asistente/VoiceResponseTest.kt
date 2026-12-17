package com.example.unsuspiro.asistente

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceResponseTest : PruebaAsistente() {

    @Test
    fun horas() {
        assertEquals("a las 8 de la mañana", VoiceResponse.aLas(hm(8)))
        assertEquals("a la 1 de la tarde", VoiceResponse.aLas(hm(13)))
        assertEquals("a las 7:30 de la noche", VoiceResponse.aLas(hm(19, 30)))
        assertEquals("a las 12 del mediodía", VoiceResponse.aLas(hm(12)))
        assertEquals("a las 12 de la noche", VoiceResponse.aLas(hm(0)))
        assertEquals("a las 3:05 de la madrugada", VoiceResponse.aLas(hm(3, 5)))
    }

    @Test
    fun dias() {
        assertEquals("hoy", VoiceResponse.dia(ms(2026, 11, 24, 18, 0), ahora))
        assertEquals("mañana", VoiceResponse.dia(ms(2026, 11, 25, 8, 0), ahora))
        assertEquals("pasado mañana", VoiceResponse.dia(ms(2026, 11, 26, 8, 0), ahora))
        assertEquals("ayer", VoiceResponse.dia(ms(2026, 11, 23, 8, 0), ahora))
        assertEquals("el viernes", VoiceResponse.dia(ms(2026, 11, 27, 8, 0), ahora))
        assertEquals("el viernes pasado", VoiceResponse.dia(ms(2026, 11, 20, 8, 0), ahora))
        assertEquals("el 2 de diciembre", VoiceResponse.dia(ms(2026, 12, 2, 8, 0), ahora))
        assertEquals("el 5 de enero de 2027", VoiceResponse.dia(ms(2027, 1, 5, 8, 0), ahora))
    }

    @Test
    fun diasDeLaSemanaDeUnMedicamento() {
        assertEquals("todos los días", VoiceResponse.dias((1..7).toSet()))
        assertEquals("de lunes a viernes", VoiceResponse.dias((1..5).toSet()))
        assertEquals("los fines de semana", VoiceResponse.dias(setOf(6, 7)))
        assertEquals("los lunes, miércoles y viernes", VoiceResponse.dias(setOf(5, 1, 3)))
    }

    @Test
    fun enumeraciones() {
        assertEquals("", VoiceResponse.enumerar(emptyList()))
        assertEquals("a", VoiceResponse.enumerar(listOf("a")))
        assertEquals("a, b y c", VoiceResponse.enumerar(listOf("a", "b", "c")))
        assertEquals("Losartán e Ibuprofeno", VoiceResponse.enumerar(listOf("Losartán", "Ibuprofeno")))
        assertEquals("pan y hielo", VoiceResponse.enumerar(listOf("pan", "hielo")))
        assertEquals("Losartán u Omeprazol", VoiceResponse.enumerar(listOf("Losartán", "Omeprazol"), "o"))
    }

    @Test
    fun horarioDeUnMedicamento() {
        val cada8 = MedicamentoVista(1, "X", "", false, listOf(hm(6), hm(14), hm(22)), 8, null, (1..7).toSet())
        assertEquals("cada 8 horas (6 de la mañana, 2 de la tarde y 10 de la noche)", VoiceResponse.horario(cada8))
        val cadaHora = cada8.copy(horarios = (0..23).map { hm(it) }, cadaHoras = 1)
        assertEquals("cada hora", VoiceResponse.horario(cadaHora))
        val prueba = cada8.copy(horarios = emptyList(), cadaHoras = null, cadaMinutos = 1)
        assertEquals("cada minuto (modo de prueba)", VoiceResponse.horario(prueba))
    }

    @Test
    fun listasVaciasDicenQueNoHay() {
        val vacia = Pagina<TomaVista>(emptyList())
        assertEquals("No te quedan tomas pendientes para hoy.", VoiceResponse.resultado(ResultadoConsulta.PendientesHoy(vacia, emptyList()), ahora))
        assertEquals("No tienes medicamentos registrados.", VoiceResponse.resultado(ResultadoConsulta.Medicamentos(Pagina(emptyList())), ahora))
        assertEquals("No tienes próximas tomas programadas.", VoiceResponse.resultado(ResultadoConsulta.Proximas(null, vacia), ahora))
        assertEquals("No tienes recordatorios atrasados.", VoiceResponse.resultado(ResultadoConsulta.RecordatoriosAtrasados(Pagina(emptyList())), ahora))
    }

    @Test
    fun singularYPlural() {
        val t = TomaVista(1, "Losartán", "50 mg", ms(2026, 11, 24, 20, 0), EstadoToma.PENDIENTE)
        assertEquals(
            "Te queda una toma para hoy: Losartán 50 mg a las 8 de la noche.",
            VoiceResponse.resultado(ResultadoConsulta.PendientesHoy(Pagina(listOf(t)), emptyList()), ahora)
        )
        val m = MedicamentoVista(1, "Losartán", "50 mg", true, listOf(hm(8)), null, null, (1..7).toSet())
        assertEquals("Tienes un medicamento registrado: Losartán 50 mg.", VoiceResponse.resultado(ResultadoConsulta.Medicamentos(Pagina(listOf(m))), ahora))
    }
}
