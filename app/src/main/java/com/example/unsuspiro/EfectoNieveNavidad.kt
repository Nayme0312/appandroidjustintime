package com.example.unsuspiro

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private const val CANTIDAD_COPOS = 40

/** Un copo: posiciones y velocidades relativas al tamaño de la pantalla (0..1). */
private class Copo(
    val x: Float,
    val y: Float,
    val radioDp: Float,
    /** Fracción de la altura de pantalla que baja por segundo. */
    val velocidad: Float,
    /** Oscilación horizontal, en fracción del ancho. */
    val amplitud: Float,
    val frecuencia: Float,
    val fase: Float,
    val alfa: Float
)

/**
 * Nieve navideña sutil: ~40 círculos blancos translúcidos que caen despacio con un leve
 * vaivén. Es solo dibujo (Canvas sin pointerInput ni clickable): no recibe toques, clics ni
 * scroll, así que todo lo de debajo sigue funcionando igual.
 *
 * Batería: el reloj de la animación solo avanza con la app en RESUMED (en segundo plano o
 * con la pantalla apagada no se pide ningún fotograma). Si el sistema tiene las animaciones
 * desactivadas (accesibilidad / opciones de desarrollador) no se dibuja nada.
 */
@Composable
fun EfectoNieveNavidad(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val animacionesActivas = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    if (!animacionesActivas) return

    val copos = remember {
        val r = Random(2026)
        List(CANTIDAD_COPOS) {
            Copo(
                x = r.nextFloat(),
                y = r.nextFloat(),
                radioDp = 1.5f + r.nextFloat() * 2.5f,          // 1.5–4 dp
                velocidad = 0.025f + r.nextFloat() * 0.035f,    // 17–40 s en cruzar la pantalla
                amplitud = 0.01f + r.nextFloat() * 0.025f,
                frecuencia = 0.2f + r.nextFloat() * 0.3f,       // vueltas del vaivén por segundo
                fase = r.nextFloat() * 2f * PI.toFloat(),
                alfa = 0.25f + r.nextFloat() * 0.40f            // 0.25–0.65
            )
        }
    }

    // Segundos de animación acumulados (solo cuentan mientras la app está en primer plano).
    val segundos = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var anterior = withFrameNanos { it }
            while (true) {
                withFrameNanos { ahora ->
                    // Tope de 0.1 s por fotograma: sin saltos tras una pausa larga.
                    segundos.floatValue += ((ahora - anterior) / 1e9f).coerceAtMost(0.1f)
                    anterior = ahora
                }
            }
        }
    }

    Canvas(modifier.fillMaxSize()) {
        // Se lee el tiempo solo aquí (fase de dibujo): cada fotograma redibuja sin recomponer.
        val t = segundos.floatValue
        val margen = 8.dp.toPx()
        val alto = size.height + 2 * margen
        copos.forEach { c ->
            val y = ((c.y + c.velocidad * t) % 1f) * alto - margen
            val vaiven = sin(t * c.frecuencia * 2f * PI.toFloat() + c.fase) * c.amplitud
            val x = ((c.x + vaiven) % 1f + 1f) % 1f * size.width
            drawCircle(
                color = Color.White.copy(alpha = c.alfa),
                radius = c.radioDp.dp.toPx(),
                center = Offset(x, y)
            )
        }
    }
}
