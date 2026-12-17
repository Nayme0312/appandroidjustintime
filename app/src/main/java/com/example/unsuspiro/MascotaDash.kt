package com.example.unsuspiro

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable2
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pedido de la animación de la mascota del Dashboard. Solo se hace al AGREGAR un recordatorio
 * ([RecordatoriosCita.agregar]) o una medicina nueva ([SesionViewModel.guardarMedicamento]),
 * a mano o con el asistente. Editar, eliminar o marcar tomas no la piden.
 */
object AnimacionMascota {

    /** Si el Dashboard no se ve en este tiempo, el pedido se descarta. */
    const val VIGENCIA_MS = 60_000L

    private val _pedidoMs = MutableStateFlow(0L)

    /** Cuándo se pidió (reloj desde el encendido); 0 = nada pendiente. */
    val pedidoMs: StateFlow<Long> = _pedidoMs.asStateFlow()

    fun pedir(ahoraMs: Long = SystemClock.elapsedRealtime()) {
        _pedidoMs.value = ahoraMs
    }

    /** Retira el pedido [pedido]. true si todavía se debe mostrar; cada pedido sirve una sola vez. */
    fun consumir(pedido: Long, ahoraMs: Long = SystemClock.elapsedRealtime()): Boolean =
        pedido > 0L && _pedidoMs.compareAndSet(pedido, 0L) && ahoraMs - pedido in 0..VIGENCIA_MS
}

/**
 * Ancho / alto de las dos imágenes. Están recortadas justo en la suela de los zapatos: el borde
 * de abajo de la vista es donde pisa la mascota.
 */
const val PROPORCION_MASCOTA = 1440f / 2190f

/** La animación dura unos 2,8 s; si Android no avisa que terminó, se corta aquí. */
private const val DURACION_MAXIMA_MS = 4_000L

/**
 * Mascota de la tarjeta principal: quieta (res/drawable-nodpi/mascota_dash.webp, que es el primer
 * cuadro de la animación) y, al agregar algo, una pasada de res/raw/animaciondas.webp.
 *
 * - WebP animado con transparencia y sin sonido, reproducido por Android
 *   (AnimatedImageDrawable, Android 9+), sin librerías extra. En Android 7–8, con las
 *   animaciones del sistema desactivadas o si falla la carga, queda quieta.
 * - Batería y memoria: se carga solo cuando hace falta y se suelta al terminar o al salir.
 *
 * [visible]: false mientras algo tapa el Dashboard (el asistente); el pedido espera.
 */
@Composable
fun MascotaDash(visible: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    // null = en reposo.
    var animacion by remember { mutableStateOf<Drawable?>(null) }

    if (visible && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        LaunchedEffect(ciclo) {
            ciclo.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                AnimacionMascota.pedidoMs.collect { pedido ->
                    if (!AnimacionMascota.consumir(pedido)) return@collect
                    val activas = Settings.Global.getFloat(
                        context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
                    ) > 0f
                    if (!activas) return@collect
                    val dibujo = withContext(Dispatchers.IO) { cargarAnimacion(context) } ?: return@collect
                    try {
                        animacion = dibujo
                        reproducirUnaVez(dibujo)
                    } finally {
                        dibujo.stop()
                        animacion = null
                    }
                }
            }
        }
    }

    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        val dibujo = animacion
        if (dibujo == null) {
            Image(
                painter = painterResource(id = R.drawable.mascota_dash),
                contentDescription = null, // decorativa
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

/** Arranca [dibujo] y espera a que termine su única pasada. */
@RequiresApi(Build.VERSION_CODES.P)
private suspend fun reproducirUnaVez(dibujo: AnimatedImageDrawable) {
    val fin = CompletableDeferred<Unit>()
    dibujo.registerAnimationCallback(object : Animatable2.AnimationCallback() {
        override fun onAnimationEnd(drawable: Drawable?) {
            fin.complete(Unit)
        }
    })
    try {
        dibujo.start()
        withTimeoutOrNull(DURACION_MAXIMA_MS) { fin.await() }
    } finally {
        dibujo.clearAnimationCallbacks()
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private fun cargarAnimacion(context: Context): AnimatedImageDrawable? = try {
    (ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.resources, R.raw.animaciondas)) as? AnimatedImageDrawable)
        ?.apply { repeatCount = 0 } // una sola pasada
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("MascotaDash", "No se pudo cargar la animación", e)
    null
}
