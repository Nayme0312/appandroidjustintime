package com.example.unsuspiro

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Prueba gratuita de 24 horas guardada en Firestore, en el documento `usuarios/{uid}`:
 *
 * - `fechaInicioPrueba`: se escribe UNA sola vez, con la hora del servidor
 *   (FieldValue.serverTimestamp()), la primera vez que la cuenta entra. Como vive en
 *   Firebase y no en el teléfono, no se reinicia borrando datos, reinstalando ni cambiando
 *   la hora del teléfono.
 * - `ultimaVerificacion`: hora del servidor en cada consulta. Con ella se sabe cuánto tiempo
 *   pasó de verdad, sin depender del reloj del teléfono.
 *
 * Las reglas de seguridad de Firestore deben impedir cambiar `fechaInicioPrueba` una vez
 * escrita (ver el informe de la implementación). La regla de acceso es [ReglaPrueba].
 */
object PruebaGratis {
    private const val TAG = "PruebaGratis"
    const val COLECCION = "usuarios"
    const val CAMPO_INICIO = "fechaInicioPrueba"
    const val CAMPO_VERIFICACION = "ultimaVerificacion"

    private fun firestore(context: Context): FirebaseFirestore? = try {
        AuthCorreo.auth(context)?.app?.let { FirebaseFirestore.getInstance(it) }
    } catch (e: Exception) {
        Log.w(TAG, "Firestore no disponible", e)
        null
    }

    /**
     * Crea `fechaInicioPrueba` si falta, actualiza `ultimaVerificacion` y lee ambas del
     * servidor. Solo para el usuario de Firebase con sesión abierta y con el mismo [uid].
     * null si no se pudo (sin internet, Firestore sin activar, reglas, otra cuenta...):
     * en ese caso se conserva lo último guardado, nunca se da acceso de más.
     */
    suspend fun verificar(context: Context, uid: String): DatosPrueba? {
        val actual = AuthCorreo.auth(context)?.currentUser
        if (actual == null || actual.uid != uid) return null
        val db = firestore(context) ?: return null
        val ref = db.collection(COLECCION).document(uid)
        return try {
            // Transacción: solo una escritura crea la fecha de inicio aunque haya dos
            // teléfonos entrando a la vez con la misma cuenta.
            // true si ESTA transacción creó la fecha de inicio (para Analytics: trial_start).
            val creada = db.runTransaction { tx ->
                val doc = tx.get(ref)
                val datos = mutableMapOf<String, Any>(CAMPO_VERIFICACION to FieldValue.serverTimestamp())
                val falta = doc.getTimestamp(CAMPO_INICIO) == null
                if (falta) datos[CAMPO_INICIO] = FieldValue.serverTimestamp()
                tx.set(ref, datos, SetOptions.merge())
                falta
            }.esperar()
            if (creada) Metricas.evento(context, Metricas.TRIAL_START)
            val doc = ref.get(Source.SERVER).esperar()
            val localMs = System.currentTimeMillis()
            val inicio = doc.getTimestamp(CAMPO_INICIO)?.ms() ?: return null
            val servidor = doc.getTimestamp(CAMPO_VERIFICACION)?.ms() ?: return null
            DatosPrueba(inicioMs = inicio, servidorMs = servidor, localMs = localMs)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo verificar la prueba gratuita", e)
            null
        }
    }

    private fun Timestamp.ms(): Long = seconds * 1000 + nanoseconds / 1_000_000
}

/** Espera una Task de Google Play Services sin bloquear el hilo. */
private suspend fun <T> Task<T>.esperar(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { t ->
        val e = t.exception
        when {
            e != null -> cont.resumeWithException(e)
            t.isCanceled -> cont.cancel()
            else -> cont.resume(t.result)
        }
    }
}
