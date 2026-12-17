package com.example.unsuspiro

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.getValue
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Búsqueda binaria del tamaño de letra más grande que cabe en el espacio dado. */
private fun tamañoQueCabe(
    medidor: TextMeasurer,
    texto: String,
    estilo: TextStyle,
    tamañoMax: Float,
    tamañoMin: Float,
    maxLines: Int,
    anchoMax: Int,
    altoMax: Int
): Float {
    if (anchoMax == Constraints.Infinity) return tamañoMax
    fun cabe(t: Float): Boolean {
        val r = medidor.measure(
            text = texto,
            style = estilo.copy(fontSize = t.sp, lineHeight = (t * 1.18f).sp),
            maxLines = maxLines,
            constraints = Constraints(maxWidth = anchoMax)
        )
        return !r.hasVisualOverflow && (altoMax == Constraints.Infinity || r.size.height <= altoMax)
    }
    if (cabe(tamañoMax)) return tamañoMax
    var bajo = tamañoMin.coerceAtMost(tamañoMax)
    var alto = tamañoMax
    repeat(7) {
        val medio = (bajo + alto) / 2f
        if (cabe(medio)) bajo = medio else alto = medio
    }
    return bajo
}

/**
 * Texto que se reduce solo lo necesario para caber en su espacio.
 *
 * Calcula el tamaño en una sola pasada (búsqueda binaria con TextMeasurer) según el
 * ancho y alto reales. Los tamaños están en sp, así que respetan el tamaño de letra
 * del sistema; solo se reducen cuando el texto ya no cabe, y nunca bajo [tamañoMin].
 */
@Composable
fun TextoAjustable(
    texto: String,
    color: Color,
    tamañoMax: Float,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = 1,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    tamañoMin: Float = 10f
) {
    val medidor = rememberTextMeasurer()
    BoxWithConstraints(modifier, propagateMinConstraints = true) {
        val anchoMax = constraints.maxWidth
        val altoMax = constraints.maxHeight
        val estilo = TextStyle(color = color, fontWeight = fontWeight, textAlign = textAlign, letterSpacing = letterSpacing)
        val tamaño = remember(texto, estilo, tamañoMax, tamañoMin, maxLines, anchoMax, altoMax) {
            tamañoQueCabe(medidor, texto, estilo, tamañoMax, tamañoMin, maxLines, anchoMax, altoMax)
        }
        Text(
            text = texto,
            style = estilo.copy(fontSize = tamaño.sp, lineHeight = (tamaño * 1.18f).sp),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Cuenta regresiva fluida.
 *
 * - Cifras tabulares ("tnum"): todos los dígitos miden lo mismo, así el número no "baila".
 * - El tamaño se calcula con una plantilla ("00:00:00"), no con el texto de cada segundo:
 *   antes se re-medía 8 veces por segundo y la letra podía cambiar de tamaño entre segundos.
 * - Cada dígito se anima por separado: solo se deslizan los que cambian.
 */
@Composable
fun ContadorAnimado(
    texto: String,
    descripcion: String,
    color: Color,
    tamañoMax: Float,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Black,
    tamañoMin: Float = 14f
) {
    val medidor = rememberTextMeasurer()
    val plantilla = texto.map { if (it.isDigit()) '0' else it }.joinToString("")
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val anchoMax = constraints.maxWidth
        val altoMax = constraints.maxHeight
        val estilo = TextStyle(color = color, fontWeight = fontWeight, fontFeatureSettings = "tnum")
        val tamaño = remember(plantilla, tamañoMax, tamañoMin, anchoMax, altoMax) {
            tamañoQueCabe(medidor, plantilla, estilo, tamañoMax, tamañoMin, 1, anchoMax, altoMax)
        }
        val estiloFinal = estilo.copy(fontSize = tamaño.sp, lineHeight = (tamaño * 1.18f).sp)
        Row(Modifier.clearAndSetSemantics { contentDescription = descripcion }) {
            texto.forEachIndexed { i, c ->
                key(i) {
                    AnimatedContent(
                        targetState = c,
                        transitionSpec = {
                            (slideInVertically(tween(260)) { -it / 2 } + fadeIn(tween(260)))
                                .togetherWith(slideOutVertically(tween(260)) { it / 2 } + fadeOut(tween(200)))
                        },
                        label = "Digito$i"
                    ) { ch ->
                        Text(ch.toString(), style = estiloFinal, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/**
 * Reloj que avanza justo en cada cambio de segundo. Se detiene cuando la app no está
 * visible (ahorra batería) y al volver se pone al día de inmediato.
 */
@Composable
fun rememberRelojSegundos(): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(System.currentTimeMillis(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                // +15 ms: despertar justo después del cambio de segundo, nunca justo antes.
                delay(1000L - value % 1000L + 15L)
            }
        }
    }
}

/**
 * Ajusta el color de los íconos de la barra de estado y navegación.
 * Con edge-to-edge la app dibuja detrás de ellas, así que cada pantalla elige:
 * íconos oscuros sobre fondo claro, o claros sobre fondo negro (Suscripción).
 */
@Composable
fun IconosBarrasSistema(oscuros: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = oscuros
            isAppearanceLightNavigationBars = oscuros
        }
    }
}

// ───────── Microinteracciones: "se hunde" al presionar ─────────

/** Escala al presionar: 0.96x, como un botón físico que se hunde. */
const val ESCALA_PRESIONADO = 0.96f

/**
 * Reduce levemente la escala mientras [interaccion] está presionada y vuelve con un
 * resorte suave al soltar. Va al inicio de la cadena (antes de clip/background) para
 * que se hunda la tarjeta entera.
 */
fun Modifier.hundirAlPresionar(interaccion: InteractionSource, escala: Float = ESCALA_PRESIONADO): Modifier = composed {
    val presionado by interaccion.collectIsPressedAsState()
    val s by animateFloatAsState(
        targetValue = if (presionado) escala else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "Hundir"
    )
    graphicsLayer { scaleX = s; scaleY = s }
}

/**
 * clickable + efecto de hundirse. Para tarjetas sin recorte propio; si la tarjeta
 * recorta (clip), usar [hundirAlPresionar] antes del clip y clickable con la misma fuente.
 */
fun Modifier.clicVivo(
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    onClick: () -> Unit
): Modifier = composed {
    val fuente = remember { MutableInteractionSource() }
    hundirAlPresionar(fuente).clickable(
        interactionSource = fuente,
        indication = ripple(),
        enabled = enabled,
        onClickLabel = onClickLabel,
        role = role,
        onClick = onClick
    )
}

/** [Button] de Material con el efecto de hundirse al presionar. */
@Composable
fun BotonVivo(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val fuente = remember { MutableInteractionSource() }
    Button(
        onClick = onClick, modifier = modifier.hundirAlPresionar(fuente), enabled = enabled, shape = shape,
        colors = colors, elevation = elevation, border = border, contentPadding = contentPadding,
        interactionSource = fuente, content = content
    )
}

/** [OutlinedButton] con el efecto de hundirse al presionar. */
@Composable
fun BotonContornoVivo(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val fuente = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick, modifier = modifier.hundirAlPresionar(fuente), enabled = enabled, shape = shape,
        colors = colors, border = border, contentPadding = contentPadding,
        interactionSource = fuente, content = content
    )
}

/** [TextButton] con el efecto de hundirse al presionar. */
@Composable
fun BotonTextoVivo(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    content: @Composable RowScope.() -> Unit
) {
    val fuente = remember { MutableInteractionSource() }
    TextButton(
        onClick = onClick, modifier = modifier.hundirAlPresionar(fuente), enabled = enabled,
        colors = colors, interactionSource = fuente, content = content
    )
}
