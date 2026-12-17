package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

/** Textos y fechas en portugués de Brasil (Lengua.PT). */
class PortuguesFormatoTest {

    private val pt = Lengua.PT

    /** Lunes 6 de enero de 2025 a la hora indicada (hora local). */
    private fun lunes(h: Int, m: Int = 0): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.JANUARY, 6, h, m, 0)
    }.timeInMillis

    private val dia = 24L * 60 * 60 * 1000
    private val aspirina = Medicamento(1, "Aspirina", "100 mg", 9 * 60, 8, TODOS_LOS_DIAS)

    // ── Voz ──

    @Test
    fun mensajeAlarma_unaYVarias() {
        assertEquals("Está na hora de tomar Losartana.", MensajeVoz.mensajeAlarma(listOf("Losartana"), pt))
        assertEquals(
            "Está na hora de tomar Losartana, Metformina e Aspirina.",
            MensajeVoz.mensajeAlarma(listOf("Losartana", "Metformina", "Aspirina"), pt)
        )
        assertEquals("Está na hora de tomar o seu remédio.", MensajeVoz.mensajeAlarma(emptyList(), pt))
    }

    @Test
    fun mensajeToma_conTratamientoYSinNombre() {
        assertEquals(
            "Senhora Maria, está na hora de tomar Losartana. São oito e meia da manhã.",
            MensajeVoz.mensajeToma("Maria Silva", Tratamiento.SENORA, "Losartana", 8 * 60 + 30, pt)
        )
        assertEquals(
            "Olá, está na hora de tomar Losartana. É uma hora da tarde.",
            MensajeVoz.mensajeToma(null, Tratamiento.SENOR, "Losartana", 13 * 60, pt)
        )
        assertEquals("Senhor", Tratamiento.SENOR.etiquetaHablada(pt))
    }

    @Test
    fun fraseHora_variasHoras() {
        assertEquals("São três e quinze da tarde", MensajeVoz.fraseHora(15 * 60 + 15, pt))
        assertEquals("São oito horas da manhã", MensajeVoz.fraseHora(8 * 60, pt))
        assertEquals("É uma hora da tarde", MensajeVoz.fraseHora(13 * 60, pt))
        assertEquals("É uma e meia da madrugada", MensajeVoz.fraseHora(1 * 60 + 30, pt))
        assertEquals("São duas e 24 da tarde", MensajeVoz.fraseHora(14 * 60 + 24, pt))
        assertEquals("São nove e 5 da noite", MensajeVoz.fraseHora(21 * 60 + 5, pt))
        assertEquals("É meio-dia", MensajeVoz.fraseHora(12 * 60, pt))
        assertEquals("É meio-dia e meia", MensajeVoz.fraseHora(12 * 60 + 30, pt))
        assertEquals("É meia-noite", MensajeVoz.fraseHora(0, pt))
        assertEquals("É meia-noite e quinze", MensajeVoz.fraseHora(15, pt))
    }

    @Test
    fun horaDesdeTexto_leeLaTarjeta() {
        assertEquals("uma e 24 da tarde", MensajeVoz.horaHabladaDesdeTexto("1:24 PM", pt))
        assertEquals("meio-dia", MensajeVoz.horaHabladaDesdeTexto("12:00 PM", pt))
        assertEquals("sin hora", MensajeVoz.horaHabladaDesdeTexto("sin hora", pt))
    }

    @Test
    fun relojParlante_mensaje() {
        assertEquals("São oito horas da manhã.", RelojParlante.mensaje(8, pt))
        assertEquals("É meio-dia.", RelojParlante.mensaje(12, pt))
        assertEquals("São seis horas da tarde.", RelojParlante.mensaje(18, pt))
        // El español y el inglés no cambian.
        assertEquals(RelojParlante.mensaje(8, false), RelojParlante.mensaje(8, Lengua.ES))
        assertEquals(RelojParlante.mensaje(8, true), RelojParlante.mensaje(8, Lengua.EN))
    }

    // ── Agenda y medicinas ──

    @Test
    fun etiquetaDia() {
        assertEquals("Ontem", Agenda.etiquetaDia(Toma(aspirina, lunes(9), 9 * 60, -1), pt))
        assertEquals("Hoje", Agenda.etiquetaDia(Toma(aspirina, lunes(9), 9 * 60, 0), pt))
        assertEquals("Amanhã", Agenda.etiquetaDia(Toma(aspirina, lunes(9), 9 * 60, 1), pt))
        assertEquals("Segunda-feira", Agenda.etiquetaDia(Toma(aspirina, lunes(9), 9 * 60, 3), pt))
        assertEquals("Domingo", Agenda.etiquetaDia(Toma(aspirina, lunes(9) - dia, 9 * 60, 3), pt))
    }

    @Test
    fun describirDias() {
        assertEquals("Todos os dias", Agenda.describirDias(TODOS_LOS_DIAS, pt))
        assertEquals("Segunda a sexta", Agenda.describirDias(setOf(1, 2, 3, 4, 5), pt))
        assertEquals("Fins de semana", Agenda.describirDias(setOf(6, 7), pt))
        assertEquals("Segunda-feira, Quarta-feira", Agenda.describirDias(setOf(3, 1), pt))
        assertEquals(listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom"), inicialesDias(pt))
    }

    @Test
    fun describirRestante_singularYPlural() {
        val min = 60_000L
        assertEquals("Faltam 1 hora e 5 minutos", Agenda.describirRestante(65 * min, pt))
        assertEquals("Falta 1 minuto", Agenda.describirRestante(1 * min, pt))
        assertEquals("Falta 1 hora", Agenda.describirRestante(60 * min, pt))
        assertEquals("Faltam 2 horas", Agenda.describirRestante(120 * min, pt))
        assertEquals("Faltam 0 minutos", Agenda.describirRestante(0, pt))
        assertEquals("Faltam 1 hora e 1 minuto", Agenda.describirRestante(61 * min, pt))
    }

    @Test
    fun descripcionFrecuencia() {
        assertEquals("A cada 8 h", aspirina.descripcionFrecuencia(pt))
        assertEquals("A cada hora", aspirina.copy(frecuenciaHoras = 1).descripcionFrecuencia(pt))
        assertEquals("1 horário fixo", aspirina.copy(horasFijas = listOf(9 * 60)).descripcionFrecuencia(pt))
        assertEquals("2 horários fixos", aspirina.copy(horasFijas = listOf(9 * 60, 21 * 60)).descripcionFrecuencia(pt))
        assertEquals("A cada minuto (teste)", aspirina.copy(intervaloMinutos = 1).descripcionFrecuencia(pt))
        // Español intacto.
        assertEquals("Cada 8 h", aspirina.descripcionFrecuencia)
    }

    @Test
    fun dosisPediatrica() {
        assertEquals("1 gota", DosisPediatrica.componer("1", DosisPediatrica.Unidad.GOTAS, pt))
        assertEquals("5 gotas", DosisPediatrica.componer("5", DosisPediatrica.Unidad.GOTAS, pt))
        assertEquals("1 colher de chá", DosisPediatrica.componer("1", DosisPediatrica.Unidad.CUCHARADITAS, pt))
        assertEquals("2,5 colheres de chá", DosisPediatrica.componer("2,5", DosisPediatrica.Unidad.CUCHARADITAS, pt))
        assertEquals("2,5 ml", DosisPediatrica.componer("2,5", DosisPediatrica.Unidad.ML, pt))
        assertNull(DosisPediatrica.componer("0", DosisPediatrica.Unidad.GOTAS, pt))
        // Al editar se reconoce la unidad en portugués.
        assertEquals("2" to DosisPediatrica.Unidad.CUCHARADITAS, DosisPediatrica.separar("2 colheres de chá"))
        assertEquals("1" to DosisPediatrica.Unidad.CUCHARADITAS, DosisPediatrica.separar("1 Colher de chá"))
    }

    // ── Historial ──

    @Test
    fun fechasDelHistorial() {
        assertEquals("06/01/2025", Historial.fechaCorta(lunes(9), pt))
        assertEquals("06/01/2025 a 08/01/2025", Historial.descripcionPeriodo(lunes(0), lunes(0) + 3 * dia, pt))
        assertEquals("06/01/2025", Historial.descripcionPeriodo(lunes(0), lunes(0) + dia, pt))
        assertEquals("Segunda-feira 06/01/2025", Historial.encabezadoReporte(lunes(0), pt))
        assertEquals("6 Jan - 9:00 AM", Historial.fechaTarjeta(lunes(9), pt))
    }

    @Test
    fun etiquetaFecha() {
        assertEquals("Hoje", Historial.etiquetaFecha(lunes(9), lunes(20), pt))
        assertEquals("Ontem", Historial.etiquetaFecha(lunes(9), lunes(9) + dia, pt))
        assertEquals("Segunda-feira, 6 de janeiro", Historial.etiquetaFecha(lunes(9), lunes(9) + 4 * dia, pt))
        val grupos = Historial.agruparPorDia(
            listOf(RegistroDosis("1@${lunes(9)}", 1, "Aspirina", "", lunes(9), EstadoDosis.TOMADA, lunes(9))),
            lunes(10), pt
        )
        assertEquals("Hoje", grupos.single().etiqueta)
    }

    @Test
    fun excel_fechaDiaMesAnio() {
        val textos = ExcelHistorial.Textos("Histórico", "Data", "Hora", "Medicamento", "Status", "Tomada", "Esquecida", "excluída", lengua = pt)
        val xlsx = ExcelHistorial.generar(emptyList(), emptySet(), textos)
        val estilos = java.util.zip.ZipInputStream(xlsx.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.first { it.name == "xl/styles.xml" }
            zip.readBytes().toString(Charsets.UTF_8)
        }
        assertEquals(true, estilos.contains("dd/mm/yyyy"))
    }
}
