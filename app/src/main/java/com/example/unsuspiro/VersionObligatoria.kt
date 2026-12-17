package com.example.unsuspiro

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Actualización obligatoria: si la versión instalada (versionCode) es menor que
 * `min_required_version_code` de Firebase Remote Config, la app queda bloqueada con
 * [PantallaActualizacionObligatoria] hasta que se actualice desde Google Play.
 *
 * - El último valor recibido se guarda: sin internet el bloqueo se mantiene.
 * - Sin Firebase configurado (falta app/google-services.json) o si nunca se pudo leer el
 *   valor, NO se bloquea: un fallo de red nunca deja a nadie sin su app de medicinas.
 * - Remote Config manda: si se baja el mínimo (por ejemplo, por un error), se desbloquea.
 * - Las alarmas de las medicinas siguen sonando aunque la app esté bloqueada.
 */
object VersionObligatoria {

    /** Clave en Firebase Remote Config (número entero, ej. 5). 0 o ausente = sin mínimo. */
    const val CLAVE_REMOTA = "min_required_version_code"

    private const val TAG = "VersionObligatoria"
    private const val PREFS = "version_obligatoria"
    private const val K_MINIMA = "minima"
    private const val ESPERA_MAXIMA_MS = 10_000L

    // ---------- Lógica pura (VersionObligatoriaTest) ----------

    /** true si [actual] es menor que la versión mínima. null o ≤ 0 = sin mínimo. */
    fun requiereActualizar(actual: Long, minima: Long?): Boolean =
        minima != null && minima > 0 && actual < minima

    /**
     * Mínimo que se aplica: el remoto si se pudo leer (aunque haya bajado); si no, el último
     * guardado. null = no se sabe nada (no se bloquea).
     */
    fun minimaEfectiva(remota: Long?, guardada: Long?): Long? = when {
        remota != null && remota >= 0 -> remota
        guardada != null && guardada >= 0 -> guardada
        else -> null
    }

    /**
     * Interpreta el valor de Remote Config (texto). Admite "5", " 5 " y "5.0"; cualquier otra
     * cosa (vacío, "abc", negativos) se ignora.
     */
    fun interpretar(valor: String?): Long? {
        val t = valor?.trim().orEmpty()
        val n = t.toLongOrNull() ?: t.toDoubleOrNull()?.takeIf { it == Math.floor(it) && !it.isInfinite() }?.toLong()
        return n?.takeIf { it >= 0 }
    }

    /** Ficha de la app en Play Store: primero la app de la tienda, si no, el navegador. */
    fun urlsTienda(paquete: String): List<String> = listOf(
        "market://details?id=$paquete",
        "https://play.google.com/store/apps/details?id=$paquete"
    )

    // ---------- Estado ----------

    private val _bloqueada = MutableStateFlow(false)
    /** true mientras la app debe mostrar solo la pantalla de actualización. */
    val bloqueada: StateFlow<Boolean> = _bloqueada.asStateFlow()

    private val versionActual: Long get() = BuildConfig.VERSION_CODE.toLong()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun guardada(context: Context): Long? =
        prefs(context).getLong(K_MINIMA, -1L).takeIf { it >= 0 }

    private fun recalcular(minima: Long?) {
        _bloqueada.value = requiereActualizar(versionActual, minima)
    }

    /** Al abrir: decide con lo guardado (sin red), para que no se vea la app ni un instante. */
    fun cargar(context: Context) = recalcular(guardada(context))

    /** Pide el mínimo a Remote Config, lo guarda y actualiza [bloqueada]. Nunca lanza. */
    suspend fun verificar(context: Context) {
        val remota = try {
            leerRemota(context.applicationContext)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo leer Remote Config", e)
            null
        }
        if (remota != null) prefs(context).edit().putLong(K_MINIMA, remota).apply()
        recalcular(minimaEfectiva(remota, guardada(context)))
    }

    /** Abre la ficha de la app en Google Play. */
    fun abrirTienda(context: Context) {
        for (url in urlsTienda(context.packageName)) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                // Sin Play Store: se intenta con el navegador.
            }
        }
    }

    // ---------- Firebase Remote Config ----------

    /**
     * Normalmente Firebase ya viene iniciado por [RegistroFallos] (recursos del plugin
     * google-services) y se reutiliza. Si no, se inicia con los datos de
     * app/google-services.json que Gradle copia a BuildConfig. Sin ellos devuelve null.
     */
    private fun firebase(context: Context): FirebaseApp? {
        FirebaseApp.getApps(context).firstOrNull()?.let { return it }
        if (BuildConfig.FIREBASE_APP_ID.isBlank()) return null
        val opciones = FirebaseOptions.Builder()
            .setApplicationId(BuildConfig.FIREBASE_APP_ID)
            .setApiKey(BuildConfig.FIREBASE_API_KEY)
            .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
            .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
            .build()
        return FirebaseApp.initializeApp(context, opciones)
    }

    /** El mínimo publicado en Remote Config, o null si no hay Firebase o nunca llegó. */
    private suspend fun leerRemota(context: Context): Long? {
        val app = firebase(context) ?: return null
        val rc = FirebaseRemoteConfig.getInstance(app)
        // Debug: siempre pide el valor nuevo. Release: como mucho cada 15 min.
        val intervalo = if (ModoPruebas.activo) 0L else 15 * 60L
        rc.setConfigSettingsAsync(
            FirebaseRemoteConfigSettings.Builder().setMinimumFetchIntervalInSeconds(intervalo).build()
        ).esperar()
        withTimeoutOrNull(ESPERA_MAXIMA_MS) { rc.fetchAndActivate().esperar() }
        // Sin red se usa lo último activado; si nunca llegó nada, la fuente no es REMOTE.
        val valor = rc.getValue(CLAVE_REMOTA)
        if (valor.source != FirebaseRemoteConfig.VALUE_SOURCE_REMOTE) return null
        return interpretar(valor.asString())
    }

    private suspend fun <T> Task<T>.esperar(): Boolean = suspendCancellableCoroutine { c ->
        addOnCompleteListener { if (c.isActive) c.resume(it.isSuccessful) }
    }
}
