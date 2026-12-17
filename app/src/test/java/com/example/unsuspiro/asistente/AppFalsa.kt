package com.example.unsuspiro.asistente

import com.example.unsuspiro.Agenda
import com.example.unsuspiro.Historial
import com.example.unsuspiro.ListaHoy
import com.example.unsuspiro.Medicamento
import com.example.unsuspiro.RecordatorioCita
import com.example.unsuspiro.RecordatoriosCita

/**
 * La app en memoria para las pruebas: lee y escribe igual que las funciones reales, usando sus
 * mismas partes puras (RecordatoriosCita.conEdicion/conRestaurados, Agenda.reanclarLista,
 * Historial.registrarTomada). Anota cada llamada para comprobar qué se ejecutó y cuántas veces.
 */
class AppFalsa(var datos: Instantanea, var premium: Boolean = true) : FuenteDatos, Ejecutor {

    val llamadas = mutableListOf<String>()
    var fallar = false
    private var ahora = datos.ahoraMs

    override fun leer(ahoraMs: Long): Instantanea {
        ahora = ahoraMs
        return datos.copy(ahoraMs = ahoraMs)
    }

    override fun premiumActivo() = premium

    override fun crearRecordatorio(motivo: String, instanteMs: Long, general: Boolean, ahoraMs: Long): RecordatorioCita {
        check(!fallar) { "falla simulada" }
        val id = maxOf(ahoraMs, (datos.recordatorios.maxOfOrNull { it.id } ?: 0L) + 1)
        val r = RecordatorioCita(id, motivo, instanteMs, general = general)
        datos = datos.copy(recordatorios = datos.recordatorios + r)
        llamadas += "crear:$motivo"
        return r
    }

    override fun actualizarRecordatorio(id: Long, motivo: String, instanteMs: Long, general: Boolean, ahoraMs: Long): RecordatorioCita? {
        check(!fallar) { "falla simulada" }
        val nueva = RecordatoriosCita.conEdicion(datos.recordatorios, id, motivo, instanteMs, general) ?: return null
        datos = datos.copy(recordatorios = nueva)
        llamadas += "actualizar:$id"
        return nueva.first { it.id == id }
    }

    override fun eliminarRecordatorio(id: Long) {
        check(!fallar) { "falla simulada" }
        datos = datos.copy(recordatorios = datos.recordatorios.filterNot { it.id == id })
        llamadas += "eliminar:$id"
    }

    override fun restaurarRecordatorio(r: RecordatorioCita, ahoraMs: Long) {
        datos = datos.copy(recordatorios = RecordatoriosCita.conRestaurados(datos.recordatorios, listOf(r)))
        llamadas += "restaurar:${r.id}"
    }

    override fun guardarMedicamento(m: Medicamento) {
        check(!fallar) { "falla simulada" }
        datos = datos.copy(medicamentos = datos.medicamentos.filterNot { it.id == m.id } + m)
        llamadas += "medicamento:${m.nombre}"
    }

    /** Igual que SessionManager.eliminarMedicamentos: quita el medicamento y sus tomas marcadas; el historial queda. */
    override fun eliminarMedicamento(id: Long) {
        check(!fallar) { "falla simulada" }
        datos = datos.copy(
            medicamentos = datos.medicamentos.filterNot { it.id == id },
            tomadas = datos.tomadas.filterNot { it.substringBefore('@').toLongOrNull() == id }.toSet()
        )
        llamadas += "eliminarMedicamento:$id"
    }

    /** Igual que SesionViewModel.marcarTomada + SessionManager.marcarTomada. */
    override fun marcarTomada(clave: String) {
        llamadas += "toma:$clave"
        val instante = clave.substringAfter('@').toLong()
        if (!ListaHoy.sePuedeMarcar(instante, ahora)) return
        var meds = datos.medicamentos
        if (clave !in datos.tomadas) Agenda.reanclarLista(meds, clave, ahora)?.let { meds = it }
        val tomadas = Agenda.podarTomadas(datos.tomadas, ahora) + clave
        val historial = Historial.podar(Historial.registrarTomada(datos.historial, meds, clave, ahora), ahora)
        datos = datos.copy(medicamentos = meds, tomadas = tomadas, historial = historial)
    }
}
