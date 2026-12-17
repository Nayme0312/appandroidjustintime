package com.example.unsuspiro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Duración total del confeti (finita): al terminar se desmonta el Canvas. */
private const val DURACION_CONFETI_MS = 1_500
/** Número moderado de partículas para no cargar la GPU. */
private const val PARTICULAS_CONFETI = 36

private val ColoresConfeti = listOf(
    Color(0xFF2E7D32), Color(0xFF66BB6A), Color(0xFFFFC107),
    Color(0xFF29B6F6), Color(0xFFEF5350), Color(0xFFAB47BC)
)

/** Datos fijos de cada partícula; velocidades en fracción del ancho por unidad de progreso. */
private class ParticulaConfeti(
    val vx: Float, val vy: Float, val giro: Float, val giroInicial: Float,
    val ancho: Float, val alto: Float, val color: Color
)

/**
 * Estallido corto de confeti (≈1,5 s) dibujado en un único Canvas sobre su propia capa
 * (graphicsLayer). Solo la fase de dibujo se invalida en cada fotograma: no hay
 * recomposiciones. La animación es finita y, al terminar, el Canvas deja de componerse; si
 * la pantalla se cierra antes, el LaunchedEffect se cancela con la composición.
 *
 * [centroY] es la altura relativa (0..1) desde la que sale el estallido.
 */
@Composable
fun ConfetiConfirmacion(modifier: Modifier = Modifier, centroY: Float = 0.42f) {
    var terminado by remember { mutableStateOf(false) }
    if (terminado) return

    val progreso = remember { Animatable(0f) }
    val particulas = remember {
        val r = Random(7)
        List(PARTICULAS_CONFETI) {
            // Abanico hacia arriba (entre ~200° y ~340°) con algo de dispersión.
            val angulo = Math.toRadians(200.0 + r.nextDouble() * 140.0)
            val fuerza = 0.35f + r.nextFloat() * 0.45f
            ParticulaConfeti(
                vx = (cos(angulo) * fuerza).toFloat(),
                vy = (sin(angulo) * fuerza).toFloat(),
                giro = (r.nextFloat() - 0.5f) * 720f,
                giroInicial = r.nextFloat() * 360f,
                ancho = 6f + r.nextFloat() * 6f,
                alto = 10f + r.nextFloat() * 8f,
                color = ColoresConfeti[it % ColoresConfeti.size]
            )
        }
    }

    LaunchedEffect(Unit) {
        progreso.animateTo(1f, tween(DURACION_CONFETI_MS, easing = LinearEasing))
        terminado = true
    }

    Canvas(modifier.graphicsLayer()) {
        val t = progreso.value
        val origen = Offset(size.width / 2f, size.height * centroY)
        val escala = size.width
        val densidadPx = density
        // Gravedad en fracción del ancho; desvanecimiento en el último 35 %.
        val gravedad = 1.1f
        val alfa = if (t < 0.65f) 1f else ((1f - t) / 0.35f).coerceIn(0f, 1f)
        particulas.forEach { p ->
            val x = origen.x + p.vx * escala * t
            val y = origen.y + (p.vy * t + 0.5f * gravedad * t * t) * escala
            val w = p.ancho * densidadPx * 0.6f
            val h = p.alto * densidadPx * 0.6f
            rotate(p.giroInicial + p.giro * t, pivot = Offset(x, y)) {
                drawRect(
                    color = p.color,
                    topLeft = Offset(x - w / 2f, y - h / 2f),
                    size = Size(w, h),
                    alpha = alfa
                )
            }
        }
    }
}
