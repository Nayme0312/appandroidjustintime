package com.example.unsuspiro.asistente

import android.content.Context
import com.example.unsuspiro.Medicamento
import com.example.unsuspiro.RecordatorioCita
import com.example.unsuspiro.RecordatoriosCita
import com.example.unsuspiro.SesionViewModel

/**
 * Lo único que el asistente puede cambiar. Cada función es una de las que ya usan las pantallas,
 * así los datos, el historial y las alarmas se actualizan exactamente igual que al tocar los
 * botones. Eliminar un medicamento usa la misma función que la papelera de la pantalla (siempre
 * después de un "sí"). No hay forma de cambiar tratamientos ni desmarcar tomas.
 */
interface Ejecutor {
    /** Mismo criterio que `protegido()` de las pantallas: crear recordatorios y agregar medicamentos es Premium. */
    fun premiumActivo(): Boolean
    fun crearRecordatorio(motivo: String, instanteMs: Long, general: Boolean, ahoraMs: Long): RecordatorioCita
    fun actualizarRecordatorio(id: Long, motivo: String, instanteMs: Long, general: Boolean, ahoraMs: Long): RecordatorioCita?
    fun eliminarRecordatorio(id: Long)
    fun restaurarRecordatorio(r: RecordatorioCita, ahoraMs: Long)
    fun guardarMedicamento(m: Medicamento)
    /** Igual que la papelera de la pantalla: quita el medicamento y cancela sus alarmas; el historial se conserva. */
    fun eliminarMedicamento(id: Long)
    fun marcarTomada(clave: String)
}

/**
 * Las funciones reales de la app. Todavía no se usa en ninguna parte: se conectará junto con el
 * botón del asistente, en una fase posterior.
 *
 * - Recordatorios: [RecordatoriosCita] guarda y programa, cancela o reprograma su alarma y aviso.
 * - Medicamentos y tomas: [SesionViewModel] guarda en DataStore; al cambiar la sesión, el
 *   ViewModel reprograma solo todas las alarmas. Marcar una toma también quita su notificación
 *   y la registra en el historial.
 */
class EjecutorApp(
    context: Context,
    private val sesion: SesionViewModel,
    private val premium: () -> Boolean
) : Ejecutor {

    private val app = context.applicationContext

    override fun premiumActivo(): Boolean = premium()

    override fun crearRecordatorio(motivo: String, instanteMs: Long, general: Boolean, ahoraMs: Long): RecordatorioCita =
        RecordatoriosCita.agregar(app, motivo, instanteMs, ahoraMs, general)

    override fun actualizarRecordatorio(id: Long, motivo: String, instanteMs: Long, general: Boolean, ahoraMs: Long): RecordatorioCita? =
        RecordatoriosCita.actualizar(app, id, motivo, instanteMs, general, ahoraMs)

    override fun eliminarRecordatorio(id: Long) = RecordatoriosCita.eliminar(app, id)

    override fun restaurarRecordatorio(r: RecordatorioCita, ahoraMs: Long) = RecordatoriosCita.restaurar(app, listOf(r), ahoraMs)

    override fun guardarMedicamento(m: Medicamento) = sesion.guardarMedicamento(m)

    override fun eliminarMedicamento(id: Long) = sesion.eliminarMedicamento(id)

    override fun marcarTomada(clave: String) = sesion.marcarTomada(clave)
}
