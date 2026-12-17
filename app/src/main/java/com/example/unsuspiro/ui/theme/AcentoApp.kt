package com.example.unsuspiro.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * Color de acento elegido en Ajustes (bolitas de color).
 *
 * - Solo cambia los ACENTOS de las superficies oscuras (anillos de progreso, micrófono central,
 *   íconos y controles activos, bordes y títulos resaltados). Los fondos y tarjetas negros/oscuros
 *   no cambian nunca.
 * - Las pantallas no leen esto directamente: los colores [NeonVerde], [NeonVerdeClaro],
 *   [CurvaVerdeClara] y [CurvaVerdeOscura] de Color.kt se calculan desde aquí. Como la elección es
 *   un estado de Compose, todo lo que esté en pantalla se vuelve a pintar al cambiarla.
 * - No toca alarmas, suscripción, aviso de cita ni la pantalla de actualización: esas usan
 *   [VerdeNeon], que sigue fijo.
 * - Se guarda en sus propias preferencias locales ("preferencias_acento"); cerrar sesión no las
 *   borra (es un gusto del teléfono, no de la cuenta). Con allowBackup="false" no sale del equipo.
 */
enum class OpcionAcento(
    val clave: String,
    /** Acento principal: contraste ≥ 4.5:1 sobre FondoDashboard y con texto negro encima. */
    val principal: Color,
    /** Versión clara (borde de "la próxima toma"). */
    val claro: Color,
    /** Degradado de la curva del Dashboard (parte clara y parte oscura). */
    val curvaClara: Color,
    val curvaOscura: Color
) {
    NARANJA("naranja", Color(0xFFFF8C1A), Color(0xFFFFC58A), Color(0xFFE0700A), Color(0xFF5A2A05)),
    /** El de siempre (valores originales de Color.kt). */
    VERDE("verde", Color(0xFF3DD68C), Color(0xFF9CE8BF), Color(0xFF2FB872), Color(0xFF0E4A2B)),
    ROJO("rojo", Color(0xFFFF4D5A), Color(0xFFFF9AA2), Color(0xFFE5383F), Color(0xFF5C0F14));

    companion object {
        val PREDETERMINADO = VERDE
        fun desdeClave(clave: String?): OpcionAcento = entries.firstOrNull { it.clave == clave } ?: PREDETERMINADO
    }
}

object AcentoApp {
    private const val PREFS = "preferencias_acento"
    private const val CLAVE = "acento"

    /** Acento actual. Por defecto verde, hasta que [cargar] lea lo guardado. */
    var actual by mutableStateOf(OpcionAcento.PREDETERMINADO)
        private set

    /** Lee lo guardado. Nunca lanza: si algo falla, queda el verde de siempre. */
    fun cargar(context: Context) {
        actual = runCatching {
            OpcionAcento.desdeClave(
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(CLAVE, null)
            )
        }.getOrDefault(OpcionAcento.PREDETERMINADO)
    }

    /** Aplica el acento al instante y lo guarda en el teléfono. */
    fun elegir(context: Context, opcion: OpcionAcento) {
        actual = opcion
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(CLAVE, opcion.clave).apply()
        }
    }
}
