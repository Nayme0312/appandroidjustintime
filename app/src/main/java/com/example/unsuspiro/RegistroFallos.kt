package com.example.unsuspiro

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Proceso de la app: lo primero que corre, también cuando lo levanta una alarma o el reloj
 * parlante. Solo prepara el registro de fallos; no toca alarmas, voz ni datos.
 */
class AppUnsuspiro : Application() {
    override fun onCreate() {
        super.onCreate()
        RegistroFallos.iniciar(this)
    }
}

/**
 * Firebase Crashlytics: registra los cierres inesperados (y errores no fatales) para verlos
 * en la consola de Firebase.
 *
 * - Nunca lanza: si Firebase falla al iniciar, la app sigue exactamente igual.
 * - Antes del primer desbloqueo tras reiniciar (Direct Boot) no se inicia: el almacenamiento
 *   normal aún no se puede leer. Se inicia solo en cuanto la persona desbloquea.
 * - Firebase arranca con los recursos que genera el plugin google-services; Remote Config
 *   ([VersionObligatoria]) reutiliza esa misma app.
 */
object RegistroFallos {
    private const val TAG = "RegistroFallos"

    @Volatile
    private var iniciado = false

    fun iniciar(context: Context) {
        val app = context.applicationContext
        if (iniciado) return
        if (!desbloqueado(app)) {
            esperarDesbloqueo(app)
            return
        }
        try {
            if (FirebaseApp.getApps(app).isEmpty()) FirebaseApp.initializeApp(app)
            if (FirebaseApp.getApps(app).isEmpty()) {
                Log.w(TAG, "Firebase no configurado: Crashlytics inactivo")
                return
            }
            FirebaseCrashlytics.getInstance().apply {
                isCrashlyticsCollectionEnabled = true
                // Para separar en la consola los fallos de pruebas (APK debug) de los reales.
                setCustomKey("tipo_build", BuildConfig.BUILD_TYPE)
                setCustomKey("modo_pruebas", ModoPruebas.activo)
            }
            iniciado = true
            Log.i(TAG, "Crashlytics activo (${BuildConfig.BUILD_TYPE})")
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo iniciar Crashlytics", e)
        }
    }

    /**
     * Registra un error que la app ya manejó (no cierra nada). Para usar en bloques catch
     * donde convenga enterarse del fallo. Nunca lanza.
     */
    fun registrar(e: Throwable, mensaje: String? = null) {
        if (!iniciado) return
        runCatching {
            FirebaseCrashlytics.getInstance().apply {
                mensaje?.let { log(it) }
                recordException(e)
            }
        }
    }

    private fun desbloqueado(context: Context): Boolean =
        context.getSystemService(UserManager::class.java)?.isUserUnlocked ?: true

    private fun esperarDesbloqueo(app: Context) {
        runCatching {
            ContextCompat.registerReceiver(
                app,
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        runCatching { app.unregisterReceiver(this) }
                        iniciar(app)
                    }
                },
                IntentFilter(Intent.ACTION_USER_UNLOCKED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }
}
