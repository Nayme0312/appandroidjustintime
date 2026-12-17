package com.example.unsuspiro

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * Reseña dentro de la app (Google Play In-App Review), ligera y aislada.
 *
 * - Usa su propio SharedPreferences (`review_prefs`), independiente del DataStore de la app.
 * - [registrarConfirmacion] solo suma al contador (con `apply()`, asíncrono). Se puede llamar
 *   desde la pantalla de alarma, que se cierra sola, porque no lanza nada.
 * - [intentarSolicitar] se llama solo con una Activity que se queda abierta (MainActivity).
 *   El ReviewManager se crea únicamente cuando se cumple la condición, nunca al arrancar.
 * - Se pide una sola vez: la bandera se marca antes de lanzar el flujo. Cualquier fallo (sin
 *   Google Play, sin red, etc.) se ignora en silencio.
 */
object InAppReviewHelper {

    private const val PREFS = "review_prefs"
    private const val CLAVE_CONTADOR = "confirmaciones"
    private const val CLAVE_SOLICITADA = "ya_solicitada"
    /** Tomas confirmadas necesarias antes de pedir la reseña. */
    const val UMBRAL = 3
    private const val TAG = "InAppReview"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Suma una toma/recordatorio confirmado. No lanza la reseña. */
    fun registrarConfirmacion(context: Context) {
        try {
            val p = prefs(context)
            if (p.getBoolean(CLAVE_SOLICITADA, false)) return
            p.edit().putInt(CLAVE_CONTADOR, p.getInt(CLAVE_CONTADOR, 0) + 1).apply()
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo registrar la confirmación", e)
        }
    }

    /** Si ya hay [UMBRAL] confirmaciones y nunca se pidió, lanza el flujo de reseña de Google Play. */
    fun intentarSolicitar(activity: Activity) {
        try {
            if (activity.isFinishing || activity.isDestroyed) return
            val p = prefs(activity)
            if (p.getBoolean(CLAVE_SOLICITADA, false)) return
            if (p.getInt(CLAVE_CONTADOR, 0) < UMBRAL) return
            // Se marca antes de lanzar: aunque falle, no se vuelve a insistir.
            p.edit().putBoolean(CLAVE_SOLICITADA, true).apply()

            val manager = ReviewManagerFactory.create(activity)
            manager.requestReviewFlow().addOnCompleteListener { solicitud ->
                try {
                    if (!solicitud.isSuccessful) return@addOnCompleteListener
                    if (activity.isFinishing || activity.isDestroyed) return@addOnCompleteListener
                    manager.launchReviewFlow(activity, solicitud.result)
                        .addOnFailureListener { Log.w(TAG, "launchReviewFlow falló", it) }
                } catch (e: Exception) {
                    Log.w(TAG, "No se pudo lanzar la reseña", e)
                }
            }.addOnFailureListener { Log.w(TAG, "requestReviewFlow falló", it) }
        } catch (e: Exception) {
            Log.w(TAG, "In-App Review no disponible", e)
        }
    }
}
