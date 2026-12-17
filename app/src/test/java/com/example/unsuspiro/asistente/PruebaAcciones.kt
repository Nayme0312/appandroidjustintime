package com.example.unsuspiro.asistente

import com.example.unsuspiro.RecordatorioCita
import org.junit.Assert.assertEquals
import org.junit.Before

/** Base de las pruebas de acciones: el asistente conectado a una [AppFalsa] con los datos de ejemplo. */
abstract class PruebaAcciones : PruebaConDatos() {

    protected lateinit var app: AppFalsa

    /** Datos con los que empieza cada prueba (se pueden cambiar en una subclase). */
    protected open fun inicial(): Instantanea = datos()

    @Before
    fun prepararApp() {
        app = AppFalsa(inicial())
    }

    override val asistente: Asistente get() = Asistente(app, app)

    protected val recordatorios: List<RecordatorioCita> get() = app.datos.recordatorios
    protected fun recordatorio(id: Long) = recordatorios.firstOrNull { it.id == id }

    /** Nada se ejecutó. */
    protected fun sinLlamadas() = assertEquals(emptyList<String>(), app.llamadas)

    protected fun clave(medId: Long, instante: Long) = "$medId@$instante"
}
