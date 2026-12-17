package com.example.unsuspiro

/**
 * Lo último que respondió Firestore sobre la prueba gratuita de la cuenta (ver [PruebaGratis]).
 * Las dos primeras horas son del SERVIDOR de Firebase; la tercera es la del teléfono en ese
 * mismo momento, para poder seguir contando sin conexión.
 */
data class DatosPrueba(
    /** fechaInicioPrueba (serverTimestamp), epoch ms. No cambia nunca para esa cuenta. */
    val inicioMs: Long,
    /** ultimaVerificacion (serverTimestamp) de la última consulta exitosa, epoch ms. */
    val servidorMs: Long,
    /** Hora del teléfono cuando llegó esa respuesta, epoch ms. */
    val localMs: Long
)

/**
 * Prueba gratuita de 24 horas atada a la cuenta. Función pura: se prueba en ReglaPruebaTest.
 *
 * - La hora "de ahora" se estima desde la última hora de servidor conocida más lo que avanzó el
 *   reloj del teléfono desde entonces. Adelantar el reloj solo acorta la prueba.
 * - Si el reloj quedó ANTES de la última verificación (se atrasó a mano), la prueba no cuenta.
 * - Sin ninguna verificación con el servidor ([DatosPrueba] null) no hay prueba: la app no
 *   queda abierta gratis por no poder consultar Firestore.
 */
object ReglaPrueba {
    const val HORAS_PRUEBA = 24
    const val DURACION_MS = HORAS_PRUEBA * 60L * 60 * 1000

    /** Tolerancia para pequeños ajustes automáticos del reloj (sincronización de red). */
    private const val TOLERANCIA_RELOJ_MS = 5L * 60 * 1000

    /** Hora de servidor estimada para [ahoraLocalMs]; null si el reloj se atrasó. */
    fun ahoraServidor(datos: DatosPrueba, ahoraLocalMs: Long): Long? {
        if (ahoraLocalMs < datos.localMs - TOLERANCIA_RELOJ_MS) return null
        return datos.servidorMs + maxOf(0L, ahoraLocalMs - datos.localMs)
    }

    /** true mientras no se hayan cumplido las 24 horas desde fechaInicioPrueba. */
    fun vigente(datos: DatosPrueba?, ahoraLocalMs: Long): Boolean {
        if (datos == null) return false
        val ahora = ahoraServidor(datos, ahoraLocalMs) ?: return false
        return ahora - datos.inicioMs < DURACION_MS
    }

    /** true si se sabe (por el servidor) que la prueba de esta cuenta ya terminó. */
    fun vencida(datos: DatosPrueba?, ahoraLocalMs: Long): Boolean =
        datos != null && !vigente(datos, ahoraLocalMs)

    /**
     * Acceso con la prueba aplicada: sin plan ([AccesoPremium.SIN_SUSCRIPCION]) y dentro de
     * las 24 horas, acceso completo. Con plan (o pago pendiente de verificar) no cambia nada.
     */
    fun aplicar(acceso: AccesoPremium, datos: DatosPrueba?, ahoraLocalMs: Long): AccesoPremium =
        if (acceso == AccesoPremium.SIN_SUSCRIPCION && vigente(datos, ahoraLocalMs)) AccesoPremium.COMPLETO
        else acceso
}
