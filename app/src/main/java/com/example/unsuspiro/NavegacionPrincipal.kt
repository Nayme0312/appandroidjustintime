package com.example.unsuspiro

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.unsuspiro.ui.theme.ColoresJit
import com.example.unsuspiro.ui.theme.FondoDashboard
import com.example.unsuspiro.ui.theme.NeonVerde
import kotlinx.coroutines.withTimeoutOrNull

/** Secciones de la barra inferior. */
enum class Pestaña { Inicio, Medicinas, Recordatorio, Ajustes }

// ── Medidas de la barra (las usa también el Dashboard para dejarle espacio) ──
internal val ALTO_BARRA = 76.dp
internal val MARGEN_BARRA = 6.dp       // margen de la barra con el borde de la pantalla
private val PADDING_ITEM = 6.dp        // margen interior arriba y abajo de cada botón
private val ESPACIO_ICONO = 36.dp      // franja del ícono; debajo queda la del texto
private val TAM_MIC = 64.dp
private val ANCHO_MAX_BARRA = 600.dp
// Cuánto sobresale el micrófono por encima de la barra. Su borde inferior queda en
// TAM_MIC - SOBRESALE_MIC = 40 dp, justo por encima de la franja del texto (42 dp).
internal val SOBRESALE_MIC = 24.dp
/** Lo que ocupa la barra (con el micrófono que sobresale) sobre la barra de gestos. */
internal val RESERVA_BARRA = ALTO_BARRA + MARGEN_BARRA + SOBRESALE_MIC

/**
 * Espacio que cada pantalla debe dejar libre abajo para que la barra no tape su último
 * elemento (0 si la pantalla se muestra sin barra).
 */
val LocalReservaBarra = staticCompositionLocalOf { 0.dp }

/** Fondo de la barra: casi negro, contraste > 15:1 con el blanco y > 10:1 con el neón. */
private val FondoBarra = ColoresJit.fondoBarra

/** Con desenfoque real (Android 12+) la barra puede ser más transparente sin perder contraste. */
private val HAY_DESENFOQUE = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
private val ALFA_TRANSLUCIDA = if (HAY_DESENFOQUE) 0.84f else 0.92f
private val RADIO_DESENFOQUE = 22.dp

/**
 * Marco de las pantallas principales: el contenido arriba y la barra inferior encima,
 * siempre visible al cambiar de sección.
 *
 * - Al hacer scroll hacia abajo la barra se vuelve semitransparente con desenfoque del
 *   contenido que pasa por detrás (glassmorphism). Al volver arriba recupera el fondo sólido.
 *
 * @param pantalla cambia al navegar: la barra vuelve a ser sólida en la pantalla nueva.
 * @param onMicPulsar / [onMicSoltar]: mantener presionado el micrófono central (o la etiqueta
 *   "Asistente") para hablar con el asistente de voz; soltar para enviar la pregunta.
 * @param barraVisible false = la barra (con su micrófono) se oculta deslizándose hacia abajo y
 *   [LocalReservaBarra] pasa a 0, así la pantalla usa ese espacio sin dejar hueco. Hoy solo se
 *   oculta dentro de Journaling; al volver a true reaparece igual que siempre.
 */
@Composable
fun MarcoNavegacion(
    activa: Pestaña,
    pantalla: Any,
    onPestaña: (Pestaña) -> Unit,
    onMicPulsar: () -> Unit,
    onMicSoltar: () -> Unit,
    barraVisible: Boolean = true,
    contenido: @Composable () -> Unit
) {
    // ── Scroll: cuánto bajó el contenido de la pantalla actual ──
    var desplazado by remember(pantalla) { mutableFloatStateOf(0f) }
    val conexion = remember(pantalla) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // consumed.y < 0: el contenido sube (la persona baja por la pantalla).
                desplazado = (desplazado - consumed.y).coerceAtLeast(0f)
                return Offset.Zero
            }
        }
    }
    val translucida = desplazado > 4f

    // ── Captura del contenido para desenfocarlo detrás de la barra ──
    val capaContenido = rememberGraphicsLayer()
    // Cambia cada vez que se redibuja el contenido: la barra lo lee y se redibuja con él.
    val versionContenido = remember { mutableIntStateOf(0) }
    var origenContenido by remember { mutableStateOf(Offset.Zero) }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalReservaBarra provides if (barraVisible) RESERVA_BARRA else 0.dp) {
            Box(
                Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { origenContenido = it.positionInRoot() }
                    .nestedScroll(conexion)
                    .drawWithContent {
                        capaContenido.record { this@drawWithContent.drawContent() }
                        drawLayer(capaContenido)
                        if (translucida) versionContenido.intValue++
                    }
            ) { contenido() }
        }

        AnimatedVisibility(
            visible = barraVisible,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
        BarraNavegacion(
            activa = activa,
            translucida = translucida,
            fondoDetras = { origenBarra ->
                versionContenido.intValue // suscribe el dibujo de la barra a los cambios del contenido
                translate(origenContenido.x - origenBarra.x, origenContenido.y - origenBarra.y) {
                    drawLayer(capaContenido)
                }
            },
            onPestaña = onPestaña,
            onMicPulsar = onMicPulsar,
            onMicSoltar = onMicSoltar,
            modifier = Modifier
                .windowInsetsPadding(
                    WindowInsets.systemBars.union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                )
        )
        } // AnimatedVisibility
    }
}

/**
 * Barra flotante. Cada botón tiene dos espacios fijos: ícono arriba y texto abajo, así
 * todos los textos quedan en la misma línea aunque la letra del sistema sea grande. El
 * micrófono flota sobre el espacio del ícono del botón central ("Asistente").
 * Los pesos son simétricos (1 + 1 · 1.1 · 1 + 1): el micrófono queda en el centro exacto.
 */
@Composable
private fun BarraNavegacion(
    activa: Pestaña,
    translucida: Boolean,
    fondoDetras: androidx.compose.ui.graphics.drawscope.DrawScope.(origenBarra: Offset) -> Unit,
    onPestaña: (Pestaña) -> Unit,
    onMicPulsar: () -> Unit,
    onMicSoltar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val forma = RoundedCornerShape(28.dp)
    val alfa by animateFloatAsState(if (translucida) ALFA_TRANSLUCIDA else 1f, tween(350), label = "AlfaBarra")
    val radio by animateDpAsState(if (translucida) RADIO_DESENFOQUE else 0.dp, tween(350), label = "Desenfoque")
    val capaDesenfoque = rememberGraphicsLayer()
    var origenBarra by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .widthIn(max = ANCHO_MAX_BARRA)
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = MARGEN_BARRA)
            .height(ALTO_BARRA)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { origenBarra = it.positionInRoot() }
                .shadow(if (translucida) 3.dp else 8.dp, forma)
                .clip(forma)
                .drawBehind {
                    val radioPx = radio.toPx()
                    if (HAY_DESENFOQUE && alfa < 0.999f && radioPx > 0.5f) {
                        // Vidrio esmerilado: lo que pasa detrás, desenfocado.
                        capaDesenfoque.renderEffect = BlurEffect(radioPx, radioPx, TileMode.Clamp)
                        capaDesenfoque.record(IntSize(size.width.toInt(), size.height.toInt())) {
                            fondoDetras(origenBarra)
                        }
                        drawLayer(capaDesenfoque)
                    }
                    drawRect(FondoBarra.copy(alpha = alfa))
                    // Brillo superior suave del vidrio.
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.10f * (1f - alfa) / (1f - ALFA_TRANSLUCIDA)), Color.Transparent),
                            endY = size.height * 0.6f
                        )
                    )
                }
                .border(1.dp, Color.White.copy(alpha = if (translucida) 0.16f else 0.08f), forma)
        ) {
            // El micrófono queda en el centro exacto: cada lado ocupa 2 partes.
            // Izquierda: Inicio y Medicinas (1 + 1). Derecha: Recordatorio y Ajustes (1 + 1).
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                ItemNav(Icons.Rounded.Home, stringResource(R.string.hojas_nav_inicio), activa == Pestaña.Inicio, Modifier.weight(1f)) {
                    onPestaña(Pestaña.Inicio)
                }
                ItemNav(Icons.Rounded.Medication, stringResource(R.string.hojas_nav_medicinas), activa == Pestaña.Medicinas, Modifier.weight(1f)) {
                    onPestaña(Pestaña.Medicinas)
                }
                // Sin ícono: su lugar lo ocupa el micrófono flotante. Mantener la etiqueta
                // presionada hace lo mismo que mantener el micrófono.
                ItemNav(
                    null, stringResource(R.string.hojas_nav_asistente), false,
                    Modifier.weight(1.1f).mantenerParaHablar(onMicPulsar, onMicSoltar),
                    onClick = null
                )
                // Recordatorio de cita o vacuna (motivo, fecha y hora), a la derecha del Asistente.
                ItemNav(Icons.Rounded.EventAvailable, stringResource(R.string.hojas_nav_recordatorio), activa == Pestaña.Recordatorio, Modifier.weight(1f)) {
                    onPestaña(Pestaña.Recordatorio)
                }
                ItemNav(Icons.Rounded.Settings, stringResource(R.string.hojas_nav_ajustes), activa == Pestaña.Ajustes, Modifier.weight(1f)) {
                    onPestaña(Pestaña.Ajustes)
                }
            }
        }

        BotonMicrofono(
            onPulsar = onMicPulsar,
            onSoltar = onMicSoltar,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = -SOBRESALE_MIC)
        )
    }
}

/**
 * Botón de la barra. La pestaña activa lleva una "píldora" verde neón detrás del ícono
 * (ícono negro encima: contraste máximo) y el texto en neón y negrita.
 */
@Composable
private fun ItemNav(
    icono: ImageVector?,
    texto: String,
    activo: Boolean,
    modifier: Modifier = Modifier,
    /** null = el botón solo se muestra: recibe el toque sin hacer nada. */
    onClick: (() -> Unit)?
) {
    val colorTexto by animateColorAsState(if (activo) NeonVerde else Color.White.copy(alpha = 0.78f), tween(250), label = "TextoNav")
    val fondoIndicador by animateColorAsState(if (activo) NeonVerde.copy(alpha = 0.18f) else Color.Transparent, tween(250), label = "Indicador")
    val colorIcono by animateColorAsState(if (activo) NeonVerde else Color.White.copy(alpha = 0.78f), tween(250), label = "IconoNav")
    val anchoIndicador by animateDpAsState(if (activo) 58.dp else 34.dp, tween(300), label = "AnchoIndicador")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxHeight()
            .then(if (onClick != null) Modifier.clicVivo(role = Role.Tab, onClick = onClick) else Modifier.inerte())
            .semantics { selected = activo }
            .padding(horizontal = 2.dp, vertical = PADDING_ITEM)
    ) {
        Box(Modifier.fillMaxWidth().height(ESPACIO_ICONO), contentAlignment = Alignment.Center) {
            if (icono != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(anchoIndicador)
                        .height(32.dp)
                        .background(fondoIndicador, CircleShape)
                ) {
                    Icon(icono, contentDescription = null, tint = colorIcono, modifier = Modifier.size(26.dp))
                }
            }
        }
        // Alto fijo: si la letra del sistema es muy grande, el texto se achica en vez de subir.
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            TextoAjustable(
                texto, colorTexto, 13f,
                modifier = Modifier.fillMaxWidth(),
                fontWeight = if (activo) FontWeight.Bold else FontWeight.Medium,
                textAlign = TextAlign.Center, tamañoMin = 9f
            )
        }
    }
}

/**
 * Micrófono flotante del Asistente: mantener presionado para hablar, soltar para preguntar
 * (ver PantallaAsistenteVoz). Mismo tamaño, color, borde e ícono de siempre.
 */
@Composable
private fun BotonMicrofono(onPulsar: () -> Unit, onSoltar: () -> Unit, modifier: Modifier = Modifier) {
    val descripcionMic = stringResource(R.string.asistente_microfono_descripcion)
    val hapticos = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(TAM_MIC)
            .shadow(8.dp, CircleShape)
            .background(NeonVerde, CircleShape)
            .border(3.dp, FondoDashboard.copy(alpha = 0.6f), CircleShape)
            .semantics { contentDescription = descripcionMic }
            .mantenerParaHablar(
                onPulsar = {
                    hapticos.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    onPulsar()
                },
                onSoltar = onSoltar
            )
    ) {
        Icon(
            Icons.Rounded.Mic, contentDescription = null,
            tint = FondoDashboard,
            modifier = Modifier.size(34.dp)
        )
    }
}

/** Recibe el toque sin hacer nada, para que no llegue a la pantalla que está detrás. */
private fun Modifier.inerte(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val dedo = awaitFirstDown(requireUnconsumed = false)
        dedo.consume()
        esperarQueLevante(dedo.id)
    }
}

/**
 * Espera a que se levante el dedo [id]. A diferencia de waitForUpOrCancellation, NO termina
 * si el dedo se desliza fuera del botón o si otro elemento consume el movimiento: solo
 * termina al levantar el dedo (o si el sistema cancela el toque).
 * Devuelve true si se levantó sobre el botón.
 */
private suspend fun AwaitPointerEventScope.esperarQueLevante(id: PointerId): Boolean {
    while (true) {
        val evento = awaitPointerEvent()
        val cambio = evento.changes.firstOrNull { it.id == id }
        // Consumir para que la pantalla de atrás no robe el gesto.
        evento.changes.forEach { it.consume() }
        if (cambio == null || !cambio.pressed) {
            return cambio != null && !cambio.isOutOfBounds(size, extendedTouchPadding)
        }
    }
}
