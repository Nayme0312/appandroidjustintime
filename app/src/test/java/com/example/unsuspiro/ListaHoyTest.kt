package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Tarjetas "Tomas de hoy" y "Lista de hoy" del Dashboard. */
class ListaHoyTest {

    private fun dia(d: Int, h: Int, m: Int = 0): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.JANUARY, d, h, m, 0)
    }.timeInMillis

    /** Como la crea el formulario: id = hora de registro, serie desde hoy a la hora elegida. */
    private fun nueva(id: Long, horaMin: Int, cadaHoras: Int, registradaMs: Long) = Medicamento(
        id, "Losartán", "1 pastilla", horaMin, cadaHoras, TODOS_LOS_DIAS,
        inicioMs = Medicamento.anclaDeHoy(horaMin, registradaMs)
    ).copy(id = registradaMs)

    @Test
    fun agregadaDeNoche_noTieneTomasSinConfirmarDeEstaManana() {
        // 9:00 AM cada 8 h, registrada a las 10:22 PM: las de 9 AM y 5 PM no existieron.
        val ahora = dia(6, 22, 22)
        val m = nueva(1, 9 * 60, 8, ahora)
        assertTrue(ListaHoy.tomasDeHoy(listOf(m), ahora).isEmpty())
    }

    @Test
    fun agregadaDeNoche_listaDeHoySigueConMañana() {
        val ahora = dia(6, 22, 22)
        val m = nueva(1, 9 * 60, 8, ahora)
        val lista = ListaHoy.itinerario(
            ListaHoy.tomasDeHoy(listOf(m), ahora), ListaHoy.tomasDeManana(listOf(m), ahora), emptySet(), ahora, 4
        )
        // 1:00 AM, 9:00 AM y 5:00 PM de mañana, todas pendientes.
        assertEquals(listOf(dia(7, 1), dia(7, 9), dia(7, 17)), lista.map { it.instanteMs })
        assertTrue(lista.all { ListaHoy.estadoDe(it, emptySet(), ahora) == EstadoItinerario.Pendiente })
        // Y es la misma que muestra la tarjeta principal.
        assertEquals(dia(7, 1), Agenda.proximaToma(listOf(m), ahora)!!.instanteMs)
    }

    @Test
    fun agregadaDeDia_muestraLasDeHoyPendientes_yCompletaConMañana() {
        val ahora = dia(6, 8)
        val m = nueva(1, 9 * 60, 8, ahora)
        val hoy = ListaHoy.tomasDeHoy(listOf(m), ahora)
        assertEquals(listOf(dia(6, 9), dia(6, 17)), hoy.map { it.instanteMs })
        assertEquals(
            listOf(dia(6, 9), dia(6, 17), dia(7, 1), dia(7, 9)),
            ListaHoy.itinerario(hoy, ListaHoy.tomasDeManana(listOf(m), ahora), emptySet(), ahora, 4).map { it.instanteMs }
        )
    }

    @Test
    fun nuevaConTomaMañana_apareceAunqueOtraTengaPendientesHoy() {
        // Losartán pendiente hoy a las 9 AM y 5 PM; Aspirina (1 AM cada 24 h) agregada a las
        // 3:30 AM: su próxima toma es mañana, y aun así debe verse en "Lista de hoy".
        val ahora = dia(6, 3, 30)
        val losartan = nueva(1, 9 * 60, 8, dia(6, 3, 20))
        val aspirina = nueva(2, 1 * 60, 24, ahora).copy(nombre = "Aspirina")
        val meds = listOf(losartan, aspirina)
        val lista = ListaHoy.itinerario(
            ListaHoy.tomasDeHoy(meds, ahora), ListaHoy.tomasDeManana(meds, ahora), emptySet(), ahora, 4
        )
        assertEquals(listOf("Losartán", "Losartán", "Losartán", "Aspirina"), lista.map { it.medicamento.nombre })
        assertEquals(listOf(dia(6, 9), dia(6, 17), dia(7, 1), dia(7, 1)), lista.map { it.instanteMs })
    }

    @Test
    fun conTomasDeHoyYaHechas_laReferenciaEsLaUltimaDeHoy() {
        // Registrada ayer: hoy 9 AM tomada, 5 PM tomada; a las 10 PM sigue con mañana.
        val m = nueva(1, 9 * 60, 8, dia(5, 8))
        val ahora = dia(6, 22)
        val tomadas = setOf("${m.id}@${dia(6, 9)}", "${m.id}@${dia(6, 17)}")
        val hoy = ListaHoy.tomasDeHoy(listOf(m), ahora)
        val lista = ListaHoy.itinerario(hoy, ListaHoy.tomasDeManana(listOf(m), ahora), tomadas, ahora, 4)
        assertEquals(listOf(dia(6, 17), dia(7, 1), dia(7, 9), dia(7, 17)), lista.map { it.instanteMs })
        assertEquals(EstadoItinerario.Tomada, ListaHoy.estadoDe(lista.first(), tomadas, ahora))
        // "Tomas de hoy" solo lleva las confirmadas.
        assertEquals(listOf(dia(6, 9), dia(6, 17)), ListaHoy.confirmadasDeHoy(hoy, tomadas, 4).map { it.instanteMs })
    }

    @Test
    fun registradaAhora_conservaSuPrimeraToma() {
        // Primera toma = ahora (al minuto). No se descarta como "anterior al registro".
        val ahora = dia(6, 15, 40) + 25_000
        val m = Medicamento(
            id = ahora, nombre = "Aspirina", dosis = "1 pastilla",
            horaInicioMin = 15 * 60 + 40, frecuenciaHoras = 8,
            dias = TODOS_LOS_DIAS, inicioMs = dia(6, 15, 40)
        )
        assertEquals(dia(6, 15, 40), ListaHoy.tomasDeHoy(listOf(m), ahora).first().instanteMs)
    }

    @Test
    fun sinNadaHoyNiMañana_listaVacia() {
        assertTrue(ListaHoy.itinerario(emptyList(), emptyList(), emptySet(), dia(6, 12), 4).isEmpty())
    }
}
