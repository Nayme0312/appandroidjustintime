package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Almacenamiento de citas y recordatorios: "Deshacer" tras borrar y compatibilidad del JSON.
 * (Antes vivían en las pruebas del intérprete local de voz.)
 */
class RecordatoriosCitaAlmacenTest {

    private val dentista = RecordatorioCita(100, "cita con el dentista", 1_000L)
    private val vacuna = RecordatorioCita(101, "vacuna de la influenza", 2_000L)
    private val recibo = RecordatorioCita(102, "pagar el recibo", 3_000L, general = true)
    private val mama = RecordatorioCita(103, "llamar a mamá", 4_000L, general = true)

    @Test
    fun deshacerDevuelveLosRecordatoriosSinDuplicar() {
        val quedan = listOf(vacuna, mama)
        val vuelven = RecordatoriosCita.conRestaurados(quedan, listOf(dentista, recibo))
        assertEquals(setOf(100L, 101L, 102L, 103L), vuelven.map { it.id }.toSet())
        assertEquals(4, vuelven.size)
        // Vuelven idénticos (mismo motivo, hora y tipo general).
        assertEquals(recibo, vuelven.first { it.id == 102L })
        // Deshacer dos veces no duplica.
        assertEquals(vuelven, RecordatoriosCita.conRestaurados(vuelven, listOf(dentista, recibo)))
    }

    @Test
    fun jsonAnteriorQuedaComoCita() {
        val viejo = """[{"id":1,"motivo":"cita médica","instante":123,"sono":0}]"""
        val lista = RecordatoriosCita.desdeJson(viejo)
        assertEquals(1, lista.size)
        assertFalse(lista.single().general)
    }

    @Test
    fun jsonGuardaYLeeGeneral() {
        val lista = listOf(
            RecordatorioCita(1, "cita médica", 100L),
            RecordatorioCita(2, "pagar el recibo", 200L, general = true)
        )
        assertEquals(lista, RecordatoriosCita.desdeJson(RecordatoriosCita.aJson(lista)))
    }
}
