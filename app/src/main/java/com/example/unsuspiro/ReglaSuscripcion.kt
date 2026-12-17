package com.example.unsuspiro

/** Qué puede usar la persona según su suscripción. */
enum class AccesoPremium {
    /** Suscripción activa y verificada con Google Play hace menos de [ReglaSuscripcion.DIAS_OFFLINE] días. */
    COMPLETO,

    /**
     * Pagó, pero lleva [ReglaSuscripcion.DIAS_OFFLINE] días o más sin poder verificar con
     * Google Play (sin internet). Las funciones premium quedan bloqueadas hasta reconectar.
     */
    VERIFICACION_REQUERIDA,

    /** Sin suscripción: se muestra la pantalla de pago. */
    SIN_SUSCRIPCION
}

/**
 * Regla de acceso sin conexión. Función pura: se prueba en ReglaSuscripcionTest.
 *
 * - Cada verificación exitosa con Google Play guarda el estado y la hora (DataStore).
 * - Sin internet se permite el acceso completo hasta [DIAS_OFFLINE] días desde la última
 *   verificación. Al cumplirse, se restringe hasta volver a verificar.
 * - Si el reloj del teléfono quedó ANTES de la última verificación (se atrasó a mano para
 *   alargar el plazo), se exige verificar de nuevo.
 */
object ReglaSuscripcion {
    const val DIAS_OFFLINE = 30
    const val PLAZO_OFFLINE_MS = DIAS_OFFLINE * 24L * 60 * 60 * 1000

    /** Tolerancia para pequeños ajustes automáticos del reloj (sincronización de red). */
    private const val TOLERANCIA_RELOJ_MS = 60L * 60 * 1000

    /**
     * @param activa último estado conocido de la suscripción.
     * @param verificadaMs hora (epoch ms) de la última verificación exitosa con Google Play;
     *   null si nunca se verificó (instalaciones anteriores a esta regla).
     */
    fun acceso(activa: Boolean, verificadaMs: Long?, ahoraMs: Long): AccesoPremium {
        if (!activa) return AccesoPremium.SIN_SUSCRIPCION
        if (verificadaMs == null) return AccesoPremium.VERIFICACION_REQUERIDA
        if (ahoraMs < verificadaMs - TOLERANCIA_RELOJ_MS) return AccesoPremium.VERIFICACION_REQUERIDA
        return if (ahoraMs - verificadaMs < PLAZO_OFFLINE_MS) AccesoPremium.COMPLETO
        else AccesoPremium.VERIFICACION_REQUERIDA
    }

    /**
     * Acceso de la sesión: el del plan pagado y, si no hay plan, la prueba gratuita de 24 h
     * de la cuenta ([ReglaPrueba]). Lo usan la pantalla, las alarmas y los receptores.
     */
    fun acceso(s: Sesion, ahoraMs: Long): AccesoPremium =
        ReglaPrueba.aplicar(acceso(s.suscripcionActiva, s.suscripcionVerificadaMs, ahoraMs), s.prueba, ahoraMs)

    /**
     * Acceso que de verdad se aplica. En modo pruebas (APK debug instalado desde Android
     * Studio) todo queda desbloqueado: pantalla, alarmas y voz, sin pagar. En la versión de
     * Google Play (release) se aplica la regla normal.
     */
    fun efectivo(acceso: AccesoPremium, modoPruebas: Boolean): AccesoPremium =
        if (modoPruebas) AccesoPremium.COMPLETO else acceso

    /** [acceso] de la sesión con el modo pruebas ya aplicado. */
    fun accesoEfectivo(s: Sesion, ahoraMs: Long, modoPruebas: Boolean): AccesoPremium =
        efectivo(acceso(s, ahoraMs), modoPruebas)

    /**
     * Las alarmas y notificaciones de medicamentos solo funcionan con acceso completo. Con la
     * suscripción vencida o bloqueada por los 30 días sin conexión no suena ninguna; vuelven
     * a programarse solas al verificar con Google Play.
     */
    fun alarmasPermitidas(acceso: AccesoPremium): Boolean = acceso == AccesoPremium.COMPLETO

    /** Días que quedan sin conexión (0 si ya se cumplió el plazo). Para mostrar avisos. */
    fun diasRestantes(verificadaMs: Long?, ahoraMs: Long): Int {
        if (verificadaMs == null || ahoraMs < verificadaMs - TOLERANCIA_RELOJ_MS) return 0
        val restante = PLAZO_OFFLINE_MS - (ahoraMs - verificadaMs)
        if (restante <= 0) return 0
        return ((restante + DIA_MS - 1) / DIA_MS).toInt()
    }

    /**
     * Cuánto tiempo debe repetirse "Google Play no encontró la compra" antes de quitar
     * Premium. Una sola respuesta vacía no basta: Play puede devolverla por un momento
     * (caché aún sin actualizar, otra cuenta activa en Play Store, servicio reiniciándose)
     * y eso no debe cobrarle de nuevo a quien ya pagó.
     */
    const val MARGEN_INACTIVA_MS = 24L * 60 * 60 * 1000

    /**
     * ¿Ya se puede dar por vencida la suscripción?
     * @param inactivaDesdeMs primera vez que Play respondió "sin compra" (sin una
     *   respuesta "activa" en medio); null si no ha pasado.
     * Si el reloj quedó antes de esa hora (se atrasó a mano), se confirma de una vez.
     */
    fun confirmarInactiva(inactivaDesdeMs: Long?, ahoraMs: Long): Boolean {
        if (inactivaDesdeMs == null) return false
        if (ahoraMs < inactivaDesdeMs - TOLERANCIA_RELOJ_MS) return true
        return ahoraMs - inactivaDesdeMs >= MARGEN_INACTIVA_MS
    }

    private const val DIA_MS = 24L * 60 * 60 * 1000
}
