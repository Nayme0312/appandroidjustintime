package com.example.unsuspiro.asistente

import android.content.Context
import com.example.unsuspiro.Medicamento
import com.example.unsuspiro.RecordatorioCita
import com.example.unsuspiro.RecordatoriosCita
import com.example.unsuspiro.RegistroDosis
import com.example.unsuspiro.Sesion

/**
 * Foto de los datos reales de JUST IN TIME en un instante, para responder consultas.
 *
 * Es una copia inmutable: las consultas trabajan sobre ella y no tienen cómo escribir en
 * DataStore, en las preferencias ni en las alarmas.
 */
data class Instantanea(
    val medicamentos: List<Medicamento>,
    /** Claves "medId@instante" de las tomas marcadas como tomadas (igual que Sesion.tomadas). */
    val tomadas: Set<String>,
    val historial: List<RegistroDosis>,
    val recordatorios: List<RecordatorioCita>,
    val ahoraMs: Long
)

/**
 * De dónde salen los datos. Solo tiene una función, y es para LEER: el asistente no recibe
 * ninguna forma de guardar, borrar ni programar alarmas.
 */
fun interface FuenteDatos {
    /** null si los datos todavía no están cargados (DataStore aún no respondió). */
    fun leer(ahoraMs: Long): Instantanea?
}

/**
 * La fuente real: la sesión que ya tiene cargada SesionViewModel (en memoria, sin leer el
 * disco) y la lista de recordatorios con [RecordatoriosCita.leer], que solo lee las preferencias.
 *
 * @param sesion normalmente `{ sesionViewModel.sesion.value }`.
 */
class FuenteDatosApp(context: Context, private val sesion: () -> Sesion?) : FuenteDatos {

    private val app = context.applicationContext

    override fun leer(ahoraMs: Long): Instantanea? {
        val s = sesion() ?: return null
        return Instantanea(
            medicamentos = s.medicamentos.toList(),
            tomadas = s.tomadas.toSet(),
            historial = s.historial.toList(),
            recordatorios = RecordatoriosCita.leer(app).toList(),
            ahoraMs = ahoraMs
        )
    }
}
