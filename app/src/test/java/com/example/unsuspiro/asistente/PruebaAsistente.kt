package com.example.unsuspiro.asistente

import org.junit.After
import org.junit.Before
import java.util.Calendar
import java.util.TimeZone

/**
 * Base de las pruebas del asistente: "ahora" es el martes 24/11/2026 a las 10:00 en Bogotá
 * (la zona se restaura al terminar cada prueba).
 */
abstract class PruebaAsistente {

    private lateinit var zonaAnterior: TimeZone
    protected var ahora = 0L

    @Before
    fun prepararZona() {
        zonaAnterior = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zona()))
        ahora = ms(2026, 11, 24, 10, 0)
    }

    @After
    fun restaurarZona() {
        TimeZone.setDefault(zonaAnterior)
    }

    protected open fun zona(): String = "America/Bogota"

    protected fun ms(anio: Int, mes: Int, dia: Int, h: Int = 0, min: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(anio, mes - 1, dia, h, min, 0) }.timeInMillis

    /** Día de noviembre/diciembre de 2026 a las 00:00. */
    protected fun dia(d: Int, mes: Int = 11, anio: Int = 2026): Long = ms(anio, mes, d)

    protected val hoy: Long get() = dia(24)
    protected val manana: Long get() = dia(25)

    protected fun hm(h: Int, m: Int = 0) = h * 60 + m

    protected fun procesar(texto: String, ctx: ConversationContext = ConversationContext.VACIO, en: Long = ahora): Respuesta =
        AssistantEngine.procesar(texto, en, ctx)

    /** Intención de un resultado, para las tablas de frases. */
    protected fun intencionDe(r: Respuesta): Intencion = when (val c = r.comprension) {
        is Comprension.Ejecutar -> c.accion.intencion
        is Comprension.Confirmar -> c.accion.intencion
        is Comprension.Preguntar -> c.borrador?.intencion ?: Intencion.DESCONOCIDA
        is Comprension.Rechazar -> Intencion.NO_PERMITIDA
        Comprension.Cancelada -> Intencion.NEGAR
        Comprension.Ayuda -> Intencion.AYUDA
        Comprension.NoEntendida -> Intencion.DESCONOCIDA
    }

    /** Contexto con un recordatorio recién mencionado ("estudiar", mañana a las 7 p. m.). */
    protected fun ctxConRecordatorio(descripcion: String = "estudiar"): ConversationContext = ConversationContext(
        ultimaMencion = Mencion(TipoElemento.RECORDATORIO, descripcion, id = 7L, instanteMs = ms(2026, 11, 25, 19, 0)),
        instanteMs = ahora
    )
}
