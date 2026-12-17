package com.example.unsuspiro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Foto de perfil del usuario, una por cuenta. Se elige en Ajustes (tarjeta de la cuenta) y la
 * muestran Ajustes y las Notas rápidas de Journaling. Se guarda en la memoria interna privada de
 * la app (files/perfil/), recortada en cuadrado y reducida a [LADO] px. No se sube a ningún lado
 * ni cambia la sesión ni el inicio de sesión.
 */
object FotoPerfil {
    /** Lado de la foto (cuadrada): liviana y nítida en un círculo de hasta 56 dp. */
    const val LADO = 256

    /** Cambia al elegir o quitar la foto: quien la muestra la vuelve a leer. */
    var version by mutableIntStateOf(0)
        private set

    /** Archivo de la foto de [cuenta] (la misma clave que el diario: correo o uid). */
    fun archivo(context: Context, cuenta: String): File =
        File(File(context.filesDir, "perfil"), "foto-${AlmacenDiario.resumenCuenta(cuenta)}.jpg")

    /**
     * Guarda [uri] como foto de [cuenta]: recorte central cuadrado, [LADO] px, JPEG. La anterior
     * solo se reemplaza si todo salió bien. Llamar fuera del hilo principal.
     * @throws IOException si no se pudo leer o guardar.
     */
    fun guardar(context: Context, cuenta: String, uri: Uri) {
        val imagen = AlmacenDiario.decodificar(context, uri) ?: throw IOException("Imagen ilegible")
        val lado = minOf(imagen.width, imagen.height)
        val cuadrada = Bitmap.createBitmap(imagen, (imagen.width - lado) / 2, (imagen.height - lado) / 2, lado, lado)
        val final = Bitmap.createScaledBitmap(cuadrada, LADO, LADO, true)
        val destino = archivo(context, cuenta)
        destino.parentFile?.mkdirs()
        val temporal = File(destino.parentFile, destino.name + ".tmp")
        try {
            temporal.outputStream().use {
                if (!final.compress(Bitmap.CompressFormat.JPEG, 88, it)) throw IOException("No se pudo comprimir")
            }
            if (!temporal.renameTo(destino)) {
                destino.delete()
                if (!temporal.renameTo(destino)) throw IOException("No se pudo guardar")
            }
        } finally {
            temporal.delete()
            if (final !== cuadrada) final.recycle()
            if (cuadrada !== imagen) cuadrada.recycle()
            imagen.recycle()
        }
    }

    fun borrar(context: Context, cuenta: String) {
        archivo(context, cuenta).delete()
    }

    /** Avisar (en el hilo principal) que la foto cambió. */
    fun avisarCambio() {
        version++
    }
}

/**
 * La foto de perfil de [cuenta] para mostrar, o null si no eligió una (se muestra la inicial).
 * Se lee fuera del hilo principal y se vuelve a leer al cambiar la foto o la cuenta.
 */
@Composable
fun recordarFotoPerfil(cuenta: String?): ImageBitmap? {
    val context = LocalContext.current
    val version = FotoPerfil.version
    val foto by produceState<ImageBitmap?>(null, cuenta, version) {
        value = if (cuenta == null) null else withContext(Dispatchers.IO) {
            runCatching {
                FotoPerfil.archivo(context, cuenta).takeIf { it.isFile }
                    ?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
            }.getOrNull()
        }
    }
    return foto
}
