package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class AgendaTest {

    private val treintaMin = 30 * 60 * 1000L

    private fun med(inicioMin: Int, freq: Int, dias: Set<Int> = TODOS_LOS_DIAS) =
        Medicamento(1, "Aspirina", "100 mg", inicioMin, freq, dias)

    /** Lunes 6 de enero de 2025 a la hora indicada. */
    private fun lunes(h: Int, m: Int = 0): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.JANUARY, 6, h, m, 0)
    }.timeInMillis

    @Test
    fun horarios_cada8h_desde9am() {
        assertEquals(listOf(1 * 60, 9 * 60, 17 * 60), med(9 * 60, 8).horariosDelDia)
        assertEquals(3, med(9 * 60, 8).tomasPorDia)
    }

    @Test
    fun horarios_cruzanMedianoche() {
        // 10:00 PM cada 6 h → 4:00, 10:00, 16:00, 22:00
        assertEquals(listOf(4 * 60, 10 * 60, 16 * 60, 22 * 60), med(22 * 60, 6).horariosDelDia)
    }

    @Test
    fun diaSemana_lunesEsUno() {
        val c = Calendar.getInstance().apply { timeInMillis = lunes(10) }
        assertEquals(1, Agenda.diaSemana(c))
        c.add(Calendar.DAY_OF_MONTH, 6)
        assertEquals(7, Agenda.diaSemana(c))
    }

    @Test
    fun proximaToma_mismoDia() {
        val p = Agenda.proximaToma(listOf(med(9 * 60, 8)), lunes(10))!!
        assertEquals(17 * 60, p.minutoDelDia)
        assertEquals(0, p.diasDesdeHoy)
        assertEquals(lunes(17), p.instanteMs)
    }

    @Test
    fun proximaToma_saltaDiasNoSeleccionados() {
        // Solo miércoles (3) a las 8:00; ahora es lunes 10:00 → miércoles, 2 días después.
        val p = Agenda.proximaToma(listOf(med(8 * 60, 24, setOf(3))), lunes(10))!!
        assertEquals(2, p.diasDesdeHoy)
        assertEquals(8 * 60, p.minutoDelDia)
    }

    @Test
    fun proximaToma_sinMedicinas() {
        assertNull(Agenda.proximaToma(emptyList(), lunes(10)))
    }

    @Test
    fun tomasDeHoy_respetaDias() {
        val soloMartes = med(9 * 60, 12, setOf(2))
        assertEquals(0, Agenda.tomasDeHoy(listOf(soloMartes), lunes(8)).size)
        assertEquals(3, Agenda.tomasDeHoy(listOf(med(9 * 60, 8)), lunes(8)).size)
    }

    @Test
    fun siguiente_saltaLaTomada() {
        val m = med(9 * 60, 8) // 1:00, 9:00, 17:00
        val primera = Agenda.siguienteDe(m, lunes(8))!!
        assertEquals(9 * 60, primera.minutoDelDia)
        // Marcada como tomada → aparece la siguiente (17:00), aunque aún no sean las 9.
        val despues = Agenda.siguienteDe(m, lunes(8), setOf(primera.clave))!!
        assertEquals(17 * 60, despues.minutoDelDia)
    }

    @Test
    fun siguiente_respetaMargen() {
        val m = med(9 * 60, 8)
        // 9:20 sin marcar: dentro del margen de 30 min sigue siendo la de las 9:00.
        assertEquals(9 * 60, Agenda.siguienteDe(m, lunes(9, 20), margenMs = treintaMin)!!.minutoDelDia)
        // 9:31: pasó el margen → ya se muestra la de las 17:00.
        assertEquals(17 * 60, Agenda.siguienteDe(m, lunes(9, 31), margenMs = treintaMin)!!.minutoDelDia)
    }

    @Test
    fun siguiente_margenCruzaMedianoche() {
        // Toma diaria a las 11:50 PM; el martes a las 12:10 AM sigue visible la del lunes.
        val m = med(23 * 60 + 50, 24)
        val t = Agenda.siguienteDe(m, lunes(24, 10), margenMs = treintaMin)!!
        assertEquals(-1, t.diasDesdeHoy)
        assertEquals("Ayer", Agenda.etiquetaDia(t))
    }

    @Test
    fun unaTomaPorMedicamento_ordenadas() {
        val a = Medicamento(1, "A", "", 10 * 60, 24, TODOS_LOS_DIAS)
        val b = Medicamento(2, "B", "", 9 * 60, 12, TODOS_LOS_DIAS)
        val lista = Agenda.siguientePorMedicamento(listOf(a, b), lunes(8))
        assertEquals(listOf(2L, 1L), lista.map { it.medicamento.id })
    }

    @Test
    fun diferenciaReal_hacia316am() {
        // Lunes 9:16:00 PM; la toma es a las 3:16 AM (del martes) → faltan exactamente 6 h.
        val ahora = lunes(21, 16)
        val p = Agenda.proximaToma(listOf(med(3 * 60 + 16, 24)), ahora)!!
        assertEquals(1, p.diasDesdeHoy)
        assertEquals("06:00:00", Agenda.formatearCuentaRegresiva(p.instanteMs - ahora))
        // 37 s después el contador baja de verdad, no es un número fijo.
        assertEquals("05:59:23", Agenda.formatearCuentaRegresiva(p.instanteMs - (ahora + 37_000)))
    }

    @Test
    fun variasMedicinas_eligeLaMasProxima() {
        val a = Medicamento(1, "A", "", 3 * 60 + 16, 24, TODOS_LOS_DIAS) // 3:16 AM
        val b = Medicamento(2, "B", "", 23 * 60, 24, TODOS_LOS_DIAS)     // 11:00 PM
        val c = Medicamento(3, "C", "", 22 * 60, 12, TODOS_LOS_DIAS)     // 10:00 AM / 10:00 PM
        val p = Agenda.proximaToma(listOf(a, b, c), lunes(21, 16))!!
        assertEquals(3L, p.medicamento.id) // 10:00 PM de hoy es la más cercana
        assertEquals("00:44:00", Agenda.formatearCuentaRegresiva(p.instanteMs - lunes(21, 16)))
    }

    @Test
    fun alCumplirseLaHora_saltaALaSiguienteDeOtraMedicina() {
        // A: 3:16 AM. B: 5:00 AM. Con el margen de la app (0):
        val a = Medicamento(1, "A", "", 3 * 60 + 16, 24, TODOS_LOS_DIAS)
        val b = Medicamento(2, "B", "", 5 * 60, 24, TODOS_LOS_DIAS)
        val meds = listOf(a, b)
        val horaA = lunes(3, 16)
        // Un milisegundo antes: el conteo apunta a A y le falta 1 s (redondeo hacia arriba).
        val antes = Agenda.proximaToma(meds, horaA - 1, margenMs = MARGEN_TOMA_MS)!!
        assertEquals(1L, antes.medicamento.id)
        assertEquals("00:00:01", Agenda.formatearCuentaRegresiva(antes.instanteMs - (horaA - 1)))
        // Justo al cumplirse: A queda completada y el conteo salta a B (1 h 44 min).
        val despues = Agenda.proximaToma(meds, horaA, margenMs = MARGEN_TOMA_MS)!!
        assertEquals(2L, despues.medicamento.id)
        assertEquals("01:44:00", Agenda.formatearCuentaRegresiva(despues.instanteMs - horaA))
    }

    @Test
    fun alTomarse_saltaALaSiguienteDeLaMismaMedicina() {
        // A cada 6 h desde las 3:16 AM; son las 2:00 AM y el paciente la toma antes.
        val a = Medicamento(1, "A", "", 3 * 60 + 16, 6, TODOS_LOS_DIAS)
        val ahora = lunes(2)
        val primera = Agenda.proximaToma(listOf(a), ahora)!!
        assertEquals(3 * 60 + 16, primera.minutoDelDia)
        val siguiente = Agenda.proximaToma(listOf(a), ahora, tomadas = setOf(primera.clave))!!
        assertEquals(9 * 60 + 16, siguiente.minutoDelDia)
        assertEquals("07:16:00", Agenda.formatearCuentaRegresiva(siguiente.instanteMs - ahora))
    }

    @Test
    fun editar_reemplazaHorario() {
        // Mismo id, otro horario: el cálculo usa solo el nuevo.
        val original = Medicamento(7, "A", "", 9 * 60, 24, TODOS_LOS_DIAS)
        val editado = original.copy(horaInicioMin = 4 * 60)
        val lista = (listOf(original).filterNot { it.id == editado.id } + editado)
        assertEquals(1, lista.size)
        assertEquals(4 * 60, Agenda.proximaToma(lista, lunes(2))!!.minutoDelDia)
    }

    @Test
    fun podarTomadas_descartaViejas() {
        val ahora = lunes(12)
        val vieja = "1@${ahora - 4L * 24 * 3600 * 1000}"
        val reciente = "1@${ahora - 3600 * 1000}"
        assertEquals(setOf(reciente), Agenda.podarTomadas(setOf(vieja, reciente), ahora))
    }

    @Test
    fun formatos() {
        assertEquals("Faltan 1 hora y 5 minutos", Agenda.describirRestante((65 * 60) * 1000L))
        assertEquals("Faltan 1 minuto", Agenda.describirRestante(30_000))
        assertEquals("12:05 AM", Agenda.formatearHora(5))
        assertEquals("1:30 PM", Agenda.formatearHora(13 * 60 + 30))
        assertEquals("01:23:45", Agenda.formatearCuentaRegresiva((1 * 3600 + 23 * 60 + 45) * 1000L))
        assertEquals("00:00:00", Agenda.formatearCuentaRegresiva(-500))
    }

    @Test
    fun formatos_enIngles() {
        assertEquals("1 hour and 5 minutes left", Agenda.describirRestante((65 * 60) * 1000L, ingles = true))
        assertEquals("1 minute left", Agenda.describirRestante(30_000, ingles = true))
        assertEquals("2 hours left", Agenda.describirRestante(2 * 3600 * 1000L, ingles = true))
        // Sin el parámetro sigue en español.
        assertEquals("Faltan 2 horas", Agenda.describirRestante(2 * 3600 * 1000L))
    }

    @Test
    fun etiquetaDia_enIngles() {
        val m = med(9 * 60, 8)
        assertEquals("Yesterday", Agenda.etiquetaDia(Toma(m, lunes(9), 9 * 60, -1), ingles = true))
        assertEquals("Today", Agenda.etiquetaDia(Toma(m, lunes(9), 9 * 60, 0), ingles = true))
        assertEquals("Tomorrow", Agenda.etiquetaDia(Toma(m, lunes(9), 9 * 60, 1), ingles = true))
        assertEquals("Monday", Agenda.etiquetaDia(Toma(m, lunes(9), 9 * 60, 3), ingles = true))
        assertEquals("Lunes", Agenda.etiquetaDia(Toma(m, lunes(9), 9 * 60, 3)))
    }

    @Test
    fun describirDias_enAmbosIdiomas() {
        assertEquals("Todos los días", Agenda.describirDias(TODOS_LOS_DIAS))
        assertEquals("Every day", Agenda.describirDias(TODOS_LOS_DIAS, ingles = true))
        assertEquals("Monday to Friday", Agenda.describirDias(setOf(1, 2, 3, 4, 5), ingles = true))
        assertEquals("Weekends", Agenda.describirDias(setOf(6, 7), ingles = true))
        assertEquals("Lunes, Miércoles", Agenda.describirDias(setOf(3, 1)))
        assertEquals("Monday, Wednesday", Agenda.describirDias(setOf(3, 1), ingles = true))
        assertEquals(listOf("M", "T", "W", "T", "F", "S", "S"), inicialesDias(ingles = true))
        assertEquals(INICIALES_DIAS, inicialesDias())
    }

    @Test
    fun descripcionFrecuencia_enIngles() {
        assertEquals("Cada 8 h", med(9 * 60, 8).descripcionFrecuencia)
        assertEquals("Every 8 h", med(9 * 60, 8).descripcionFrecuencia(ingles = true))
        assertEquals("Every hour", med(9 * 60, 1).descripcionFrecuencia(ingles = true))
        val fijas = Medicamento(4, "X", "", 9 * 60, 8, TODOS_LOS_DIAS, horasFijas = listOf(7 * 60, 21 * 60))
        assertEquals("2 fixed times", fijas.descripcionFrecuencia(ingles = true))
        val prueba = Medicamento(5, "X", "", 9 * 60, 8, TODOS_LOS_DIAS, intervaloMinutos = 5)
        assertEquals("Every 5 min (test)", prueba.descripcionFrecuencia(ingles = true))
    }
}
