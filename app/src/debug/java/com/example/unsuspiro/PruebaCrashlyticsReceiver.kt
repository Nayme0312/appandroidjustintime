package com.example.unsuspiro

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * SOLO en el APK debug (src/debug): comprueba que Crashlytics recibe los fallos. No existe
 * en la versión de Google Play. Solo se puede disparar por adb (permiso DUMP):
 *
 *   No fatal (la app sigue):
 *     adb shell am broadcast -a com.example.unsuspiro.PRUEBA_CRASHLYTICS -p com.justintime.medapp
 *   Cierre real (se envía al volver a abrir la app):
 *     adb shell am broadcast -a com.example.unsuspiro.PRUEBA_CRASHLYTICS -p com.justintime.medapp --es tipo fatal
 */
class PruebaCrashlyticsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        RegistroFallos.iniciar(context)
        if (intent.getStringExtra("tipo") == "fatal") {
            Log.w("RegistroFallos", "Prueba: cierre forzado para Crashlytics")
            throw RuntimeException("Prueba de Crashlytics (fatal, APK debug)")
        }
        RegistroFallos.registrar(RuntimeException("Prueba de Crashlytics (no fatal, APK debug)"), "Prueba manual por adb")
        Log.i("RegistroFallos", "Prueba: error no fatal enviado a Crashlytics")
    }
}
