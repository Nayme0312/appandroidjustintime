package com.example.unsuspiro

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast

/**
 * "Compartir con amigos" y "Puntuar aplicación" de Ajustes. El enlace sale del paquete de la
 * app ([Context.getPackageName]): es la ficha de Google Play que tendrá al publicarse.
 * Nada aquí lanza: si no hay con qué abrir, se avisa con un Toast.
 */
internal object CompartirApp {
    private const val TAG = "CompartirApp"

    /** Ficha web de la app en Google Play (sirve también en el navegador). */
    fun enlaceWeb(paquete: String): String = "https://play.google.com/store/apps/details?id=$paquete"

    /** Ficha en la app de Play Store (la que deja puntuar con estrellas). */
    fun enlaceTienda(paquete: String): String = "market://details?id=$paquete"

    /** Menú del sistema para compartir un texto amigable con el enlace de la app. */
    fun compartir(context: Context) {
        val texto = context.getString(R.string.ajustes_compartir_mensaje, enlaceWeb(context.packageName))
        val enviar = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.app_name))
            putExtra(Intent.EXTRA_TEXT, texto)
        }
        val menu = Intent.createChooser(enviar, context.getString(R.string.ajustes_compartir_elegir))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(menu)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo abrir compartir: ${e.javaClass.simpleName}")
            Toast.makeText(context, R.string.ajustes_compartir_error, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Abre la ficha para calificar: primero en la app de Play Store; si no está o falla, la
     * ficha web en el navegador; si tampoco hay navegador, avisa.
     */
    fun puntuar(context: Context) {
        val paquete = context.packageName
        val tienda = Intent(Intent.ACTION_VIEW, Uri.parse(enlaceTienda(paquete)))
            .setPackage("com.android.vending") // directo a Play Store, sin preguntar con qué abrir
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY)
        val web = Intent(Intent.ACTION_VIEW, Uri.parse(enlaceWeb(paquete))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        for (intento in listOf(tienda, web)) {
            try {
                context.startActivity(intento)
                return
            } catch (_: ActivityNotFoundException) {
                // Sin Play Store (o sin navegador): se prueba lo siguiente.
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo abrir la tienda: ${e.javaClass.simpleName}")
            }
        }
        Toast.makeText(context, R.string.ajustes_puntuar_error, Toast.LENGTH_SHORT).show()
    }
}
