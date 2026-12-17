package com.example.unsuspiro

/**
 * Modo pruebas = APK debug (`./gradlew assembleDebug` o "Run" en Android Studio).
 *
 * Usa BuildConfig.DEBUG: true solo en el APK debug. En ese modo no se aplica ningún
 * bloqueo de Premium (ver [ReglaSuscripcion.efectivo]), para probar todo en el celular
 * sin pagar. La versión que se sube a Google Play (bundleRelease) tiene DEBUG = false,
 * así que ahí el paywall y los bloqueos siempre están activos.
 */
object ModoPruebas {
    val activo: Boolean get() = BuildConfig.DEBUG
}
