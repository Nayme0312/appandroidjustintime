package com.example.unsuspiro

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

/**
 * Pastilla durmiendo: "Lista de hoy" sin medicinas y con el contador apagado. Ver
 * TarjetaLineaTiempo en PantallaInicio, que decide cuándo se muestra.
 *
 * - res/drawable-nodpi/pastilla_durmiendo.webp: WebP animado transparente, en bucle,
 *   reproducido por Android (AnimatedImageDrawable, Android 9+), sin librerías extra.
 * - Mientras carga, en Android 7–8, con las animaciones del sistema desactivadas o si falla,
 *   se ve quieta (pastilla_durmiendo_quieta.webp, su primer cuadro).
 * - Batería y memoria: solo se mueve con la app a la vista; al salir se detiene y se suelta, y
 *   al dejar de mostrarse desaparece del todo.
 *
 * [descripcion]: lo que lee TalkBack en lugar de la imagen.
 */
@Composable
fun PastillaDurmiendo(descripcion: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    // null = se ve la imagen quieta.
    var animacion by remember { mutableStateOf<Drawable?>(null) }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        LaunchedEffect(ciclo) {
            ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val activas = Settings.Global.getFloat(
                    context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
                ) > 0f
                if (!activas) return@repeatOnLifecycle
                val dibujo = withContext(Dispatchers.IO) { cargarPastilla(context) } ?: return@repeatOnLifecycle
                try {
                    animacion = dibujo
                    dibujo.start()
                    awaitCancellation()
                } finally {
                    dibujo.stop()
                    animacion = null
                }
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.clearAndSetSemantics { contentDescription = descripcion }
    ) {
        val dibujo = animacion
        if (dibujo == null) {
            Image(
                painter = painterResource(id = R.drawable.pastilla_durmiendo_quieta),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }
                },
                update = { if (it.drawable !== dibujo) it.setImageDrawable(dibujo) },
                onRelease = { it.setImageDrawable(null) },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private fun cargarPastilla(context: Context): AnimatedImageDrawable? = try {
    (ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.resources, R.drawable.pastilla_durmiendo)) as? AnimatedImageDrawable)
        ?.apply { repeatCount = AnimatedImageDrawable.REPEAT_INFINITE }
} catch (e: Exception) {
    Log.w("PastillaDurmiendo", "No se pudo cargar la animación", e)
    null
}
