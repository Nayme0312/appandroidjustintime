package com.example.unsuspiro

import android.graphics.Bitmap
import android.graphics.Canvas as LienzoAndroid
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pedido del efecto de íconos flotantes. Solo lo hace el recordatorio nocturno
 * ([AvisoNocturno]): al publicar su notificación y al abrir la app tocándola. Las tomas, las
 * citas y el reloj parlante no lo usan.
 */
object EfectoNocturno {

    /** Un pedido más viejo que esto se descarta: con la app cerrada no queda nada pendiente. */
    const val VIGENCIA_MS = 10_000L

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

private const val DURACION_EFECTO_MS = 2_800
private const val CANTIDAD_ICONOS = 10
/** Los íconos no salen todos a la vez: el último empieza en esta fracción de la animación. */
private const val RETRASO_MAXIMO = 0.35f
/** Grosor del borde claro, en fracción del lado del ícono. */
private const val BORDE = 0.05f

/** La pantalla ya va fluida tras tantos fotogramas seguidos sin trabones… */
private const val FOTOGRAMAS_FLUIDOS = 8
private const val FOTOGRAMA_LENTO_NS = 50_000_000L
/** …y, pase lo que pase, no se espera más que esto. */
private const val ESPERA_MAXIMA_NS = 3_000_000_000L

/**
 * El ícono de la app con un borde claro que sigue su misma forma (círculo, cuadrado
 * redondeado… según el celular). El ícono es azul muy oscuro: sin borde casi no se distingue
 * sobre los fondos oscuros de la app. No cambia el ícono de la notificación ni el de instalación.
 */
private fun conBordeClaro(icono: Bitmap): Bitmap {
    val lado = icono.width
    val borde = (lado * BORDE).roundToInt().coerceAtLeast(2)
    val total = lado + 2 * borde
    val salida = Bitmap.createBitmap(total, total, Bitmap.Config.ARGB_8888)
    val lienzo = LienzoAndroid(salida)
    val silueta = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(android.graphics.Color.WHITE, PorterDuff.Mode.SRC_IN)
    }
    lienzo.drawBitmap(icono, null, Rect(0, 0, total, total), silueta)
    lienzo.drawBitmap(icono, borde.toFloat(), borde.toFloat(), null)
    return salida
}

private const val REVISION_MS = 50L
/** Sin el foco (un diálogo o el panel de notificaciones encima) no se espera más que esto. */
private const val ESPERA_FOCO_MS = 3_000L

/**
 * Espera a que la vista se vea de verdad: pantalla del celular encendida (el aviso nocturno
 * puede abrirse mientras todavía se está encendiendo) y ventana en primer plano. Si se sale
 * antes, se cancela sola y el efecto sigue pendiente.
 */
private suspend fun esperarVistaVisible(vista: View) {
    val energia = vista.context.getSystemService(PowerManager::class.java)
    var sinFocoMs = 0L
    while (true) {
        val encendida = energia?.isInteractive != false
        if (encendida && vista.isShown && (vista.hasWindowFocus() || sinFocoMs >= ESPERA_FOCO_MS)) return
        delay(REVISION_MS)
        if (encendida) sinFocoMs += REVISION_MS
    }
}

/**
 * Espera a que la pantalla se dibuje con fluidez. Al abrir la app desde cero los primeros
 * fotogramas se saltan, y la animación avanzaría sin llegar a verse.
 */
private suspend fun esperarPantallaFluida() {
    val inicio = withFrameNanos { it }
    var anterior = inicio
    var fluidos = 0
    while (fluidos < FOTOGRAMAS_FLUIDOS && anterior - inicio < ESPERA_MAXIMA_NS) {
        val ahora = withFrameNanos { it }
        fluidos = if (ahora - anterior < FOTOGRAMA_LENTO_NS) fluidos + 1 else 0
        anterior = ahora
    }
}

/** Datos fijos de cada ícono; posiciones relativas al tamaño de la pantalla (0..1). */
private class IconoFlotante(
    val x: Float,
    val retraso: Float,
    val tamanoDp: Float,
    /** Cuánto sube, en fracción de la altura. */
    val alcance: Float,
    val amplitud: Float,
    val fase: Float
)

/**
 * Unos pocos íconos de la app suben flotando y se desvanecen (≈2,8 s, una sola vez por aviso).
 *
 * - Se dibuja DENTRO de la app: no usa ni necesita "Mostrar sobre otras apps".
 * - Es solo dibujo (Canvas sin pointerInput ni clickable): no bloquea toques.
 * - Batería: sin aviso no hay Canvas ni fotogramas; al salir de la app se corta. Con las
 *   animaciones del sistema desactivadas no se muestra.
 */
@Composable
fun EfectoIconosNocturno(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vista = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // null = nada que mostrar (el Canvas ni siquiera existe).
    var icono by remember { mutableStateOf<ImageBitmap?>(null) }
    val progreso = remember { Animatable(0f) }

    LaunchedEffect(lifecycle, vista) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                EfectoNocturno.pedidoMs.collect { pedido ->
                    if (!EfectoNocturno.consumir(pedido)) return@collect
                    val animaciones = Settings.Global.getFloat(
                        context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
                    ) > 0f
                    if (!animaciones) {
                        Log.i("EfectoNocturno", "Animaciones del sistema desactivadas: sin íconos flotantes")
                        AvisoNocturno.efectoVisto(context)
                        return@collect
                    }
                    // Si el ícono no se pudo dibujar, simplemente no hay efecto.
                    val imagen = withContext(Dispatchers.Default) {
                        AvisoNocturno.iconoGrande(context)?.let { runCatching { conBordeClaro(it) }.getOrDefault(it) }
                    }?.asImageBitmap()
                    if (imagen == null) {
                        Log.w("EfectoNocturno", "Sin ícono: no se muestra el efecto")
                        AvisoNocturno.efectoVisto(context)
                        return@collect
                    }
                    esperarVistaVisible(vista)
                    esperarPantallaFluida()
                    Log.i("EfectoNocturno", "Íconos flotantes: empiezan")
                    progreso.snapTo(0f)
                    icono = imagen
                    progreso.animateTo(1f, tween(DURACION_EFECTO_MS, easing = LinearEasing))
                    icono = null
                    // Solo ahora cuenta como visto: si se salió antes, se repite al volver a la app.
                    AvisoNocturno.efectoVisto(context)
                    Log.i("EfectoNocturno", "Íconos flotantes: terminaron")
                }
            } finally {
                icono = null // se salió de la app a mitad de la animación
            }
        }
    }

    val imagen = icono ?: return
    val iconos = remember {
        val r = Random(2030)
        List(CANTIDAD_ICONOS) { i ->
            IconoFlotante(
                // Repartidos a lo ancho, con algo de desorden.
                x = (i + 0.2f + r.nextFloat() * 0.6f) / CANTIDAD_ICONOS,
                retraso = r.nextFloat() * RETRASO_MAXIMO,
                tamanoDp = 36f + r.nextFloat() * 24f,
                alcance = 0.45f + r.nextFloat() * 0.45f,
                amplitud = 0.015f + r.nextFloat() * 0.025f,
                fase = r.nextFloat() * 2f * PI.toFloat()
            )
        }
    }

    Canvas(modifier.fillMaxSize()) {
        // Se lee el avance solo aquí (fase de dibujo): cada fotograma redibuja sin recomponer.
        val t = progreso.value
        iconos.forEach { ic ->
            val p = ((t - ic.retraso) / (1f - RETRASO_MAXIMO)).coerceIn(0f, 1f)
            if (p <= 0f || p >= 1f) return@forEach
            val subida = 1f - (1f - p) * (1f - p) // rápido al salir, suave al final
            val aparicion = (p / 0.15f).coerceAtMost(1f)
            val alfa = 0.9f * aparicion * ((1f - p) / 0.4f).coerceAtMost(1f)
            val lado = (ic.tamanoDp.dp.toPx() * (0.6f + 0.4f * aparicion)).roundToInt()
            val vaiven = sin(p * 2f * PI.toFloat() + ic.fase) * ic.amplitud
            val x = (ic.x + vaiven) * size.width - lado / 2f
            val y = size.height * (1f - ic.alcance * subida) - lado / 2f
            drawImage(
                image = imagen,
                dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
                dstSize = IntSize(lado, lado),
                alpha = alfa
            )
        }
    }
}
