package com.example.unsuspiro

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.unsuspiro.ui.theme.FondoDashboard
import com.example.unsuspiro.ui.theme.NeonVerde
import com.example.unsuspiro.ui.theme.TextoSecundarioDash

/** Origen de los planes Premium al pulsar el asistente sin plan (Analytics). */
const val ORIGEN_ASISTENTE = "asistente"

/** Aviso en pantalla: ámbar suave sobre el fondo oscuro. */
private val ColorAviso = Color(0xFFFFC970)

/** Lo que envían los botones de confirmación (el asistente entiende español). */
private const val RESPUESTA_SI = "sí"
private const val RESPUESTA_NO = "no"

/** Tarjeta flotante del asistente: esquinas redondeadas. */
private val FormaTarjeta = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)

/** Velo sobre la app mientras la tarjeta está abierta (suave: el fondo se sigue viendo). */
private const val ALFA_VELO = 0.25f

/** Mientras habla: tocar y soltar antes de este tiempo solo calla la voz. */
private const val TOQUE_MS = 350L

/**
 * Gesto "mantener para hablar": [onPulsar] al apoyar el dedo, [onSoltar] al levantarlo (o si
 * el sistema cancela el toque). El dedo puede deslizarse fuera sin cortar la escucha.
 */
@Composable
fun Modifier.mantenerParaHablar(onPulsar: () -> Unit, onSoltar: () -> Unit): Modifier {
    // Las lambdas cambian en cada recomposición: el gesto en curso no debe reiniciarse.
    val pulsar by rememberUpdatedState(onPulsar)
    val soltar by rememberUpdatedState(onSoltar)
    return this.then(
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val dedo = awaitFirstDown(requireUnconsumed = false)
                dedo.consume()
                pulsar()
                // finally: si el gesto se corta (pantalla que se cierra), la escucha también.
                try { esperarQueSuelte(dedo.id) } finally { soltar() }
            }
        }
    )
}

private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.esperarQueSuelte(
    id: androidx.compose.ui.input.pointer.PointerId
) {
    while (true) {
        val evento = awaitPointerEvent(PointerEventPass.Main)
        val cambio = evento.changes.firstOrNull { it.id == id }
        evento.changes.forEach { it.consume() }
        if (cambio == null || !cambio.pressed) return
    }
}

// ───────────────────────── Permiso del micrófono ─────────────────────────

/** Comprueba el permiso del micrófono y lo pide (o abre Ajustes si ya se negó para siempre). */
class PermisoMicrofono internal constructor(
    private val contexto: Context,
    private val pedir: () -> Unit
) {
    fun concedido(): Boolean =
        ContextCompat.checkSelfPermission(contexto, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** true si ya se puede escuchar; si no, lo pide y devuelve false (esa pulsación no graba). */
    fun asegurar(): Boolean {
        if (concedido()) return true
        pedir()
        return false
    }
}

@Composable
fun rememberPermisoMicrofono(): PermisoMicrofono {
    val contexto = LocalContext.current
    var pedidoAntes by rememberSaveable { mutableStateOf(false) }
    val lanzador = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val texto = if (ok) R.string.asistente_permiso_concedido else R.string.asistente_aviso_sin_permiso
        Toast.makeText(contexto, texto, Toast.LENGTH_LONG).show()
    }
    val pedidoActual by rememberUpdatedState(pedidoAntes)
    return remember(contexto) {
        PermisoMicrofono(contexto) {
            val actividad = contexto as? Activity
            val negadoParaSiempre = pedidoActual && actividad != null &&
                !actividad.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
            if (negadoParaSiempre) {
                // Android ya no muestra el diálogo: solo queda Ajustes.
                Toast.makeText(contexto, R.string.asistente_permiso_ajustes, Toast.LENGTH_LONG).show()
                runCatching {
                    contexto.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", contexto.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            } else {
                pedidoAntes = true
                lanzador.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
}

// ───────────────────────── Pantalla ─────────────────────────

/**
 * Asistente de voz a pantalla completa, sobre la app. Sin chat: un micrófono grande que
 * muestra si escucha, procesa o habla, y como subtítulo discreto la última frase y
 * respuesta. Si el asistente espera una confirmación, también hay botones "Sí" y "No". La barra inferior sigue debajo: el gesto que abrió la pantalla (mantener el
 * micrófono de la barra) termina allí al soltar.
 */
@Composable
fun PantallaAsistenteVoz(
    estado: EstadoVoz,
    onPulsar: () -> Unit,
    onSoltar: () -> Unit,
    onCallar: () -> Unit,
    onCerrar: () -> Unit,
    onSegundoPlano: () -> Unit,
    /** Botones "Sí" / "No": envían esa palabra por el mismo camino que la voz. */
    onDecir: (String) -> Unit
) {
    BackHandler(onBack = onCerrar)
    // App en segundo plano (o pantalla apagada): se cortan micrófono y voz.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onSegundoPlano() }

    val hapticos = LocalHapticFeedback.current
    val fase = estado.fase
    val faseActual by rememberUpdatedState(fase)
    val pulsarActual by rememberUpdatedState(onPulsar)
    val soltarActual by rememberUpdatedState(onSoltar)
    val callarActual by rememberUpdatedState(onCallar)

    Box(
        Modifier
            .fillMaxSize()
            // Velo suave: la pantalla de fondo se sigue viendo alrededor de la tarjeta.
            .background(Color.Black.copy(alpha = ALFA_VELO))
            // Absorbe los toques: no llegan a la app de atrás.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .safeDrawingPadding()
    ) {
        // Tarjeta flotante compacta, justo encima del micrófono central de la barra.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = RESERVA_BARRA + 12.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .shadow(16.dp, FormaTarjeta)
                .background(FondoDashboard.copy(alpha = 0.97f), FormaTarjeta)
                .border(1.dp, NeonVerde.copy(alpha = 0.35f), FormaTarjeta)
        ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                // En pantallas bajas (o con letra grande) el contenido se desplaza dentro de la tarjeta.
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp)
        ) {
            Text(
                stringResource(R.string.hojas_asistente_voz),
                color = TextoSecundarioDash, fontSize = 14.sp, fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(8.dp))
            AnimatedContent(
                targetState = fase,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                label = "EstadoAsistente"
            ) { f ->
                Text(
                    stringResource(
                        when (f) {
                            FaseVoz.LISTO -> R.string.asistente_estado_listo
                            FaseVoz.ESCUCHANDO -> R.string.asistente_estado_escuchando
                            FaseVoz.PROCESANDO -> R.string.asistente_estado_procesando
                            FaseVoz.HABLANDO -> R.string.asistente_estado_hablando
                        }
                    ),
                    color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            Spacer(Modifier.height(12.dp))

            val descripcion = stringResource(R.string.asistente_microfono_descripcion)
            BotonVoz(
                fase = fase,
                modifier = Modifier
                    .semantics { contentDescription = descripcion }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val dedo = awaitFirstDown(requireUnconsumed = false)
                            dedo.consume()
                            hapticos.performHapticFeedback(HapticFeedbackType.LongPress)
                            var pulsado = false
                            try {
                                if (faseActual == FaseVoz.HABLANDO) {
                                    // Hablando: un toque calla; mantener hace otra pregunta.
                                    callarActual()
                                    val solto = withTimeoutOrNull(TOQUE_MS) { esperarQueSuelte(dedo.id); true } ?: false
                                    if (!solto) {
                                        pulsarActual(); pulsado = true
                                        esperarQueSuelte(dedo.id)
                                    }
                                } else {
                                    pulsarActual(); pulsado = true
                                    esperarQueSuelte(dedo.id)
                                }
                            } finally {
                                if (pulsado) soltarActual()
                            }
                        }
                    }
            )

            Spacer(Modifier.height(12.dp))

            Subtitulos(estado)

            // Confirmación pendiente: "Sí" y "No" también con botones (mismo camino que la voz).
            if (estado.esperaConfirmacion && (fase == FaseVoz.LISTO || fase == FaseVoz.HABLANDO)) {
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    BotonSecundarioJit(
                        stringResource(R.string.asistente_no), { onDecir(RESPUESTA_NO) },
                        superficie = Superficie.Oscura, unaLinea = true,
                        modifier = Modifier.widthIn(min = 120.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    BotonPrincipalJit(
                        stringResource(R.string.asistente_si), { onDecir(RESPUESTA_SI) },
                        superficie = Superficie.Oscura, unaLinea = true,
                        modifier = Modifier.widthIn(min = 120.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(
                    when {
                        fase == FaseVoz.HABLANDO -> R.string.asistente_ayuda_hablando
                        estado.esperaConfirmacion -> R.string.asistente_ayuda_confirmar
                        else -> R.string.asistente_ayuda_listo
                    }
                ),
                color = TextoSecundarioDash, fontSize = 14.sp, textAlign = TextAlign.Center
            )

            // Mientras habla, también se puede detener con un botón visible.
            if (fase == FaseVoz.HABLANDO) {
                IconButton(onClick = onCallar, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(Icons.Rounded.Stop, stringResource(R.string.asistente_detener), tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }
        }

        // La "X" va después del contenido: queda encima y siempre recibe el toque (la columna
        // con desplazamiento ya no la tapa). Cierra y limpia el asistente en cualquier estado.
        IconButton(onClick = onCerrar, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
            Icon(Icons.Rounded.Close, stringResource(R.string.asistente_cerrar), tint = Color.White, modifier = Modifier.size(26.dp))
        }
        }
    }

}

/** Micrófono grande. Escuchando: ondas. Pensando: arco que gira. Hablando: pulso suave. */
@Composable
private fun BotonVoz(fase: FaseVoz, modifier: Modifier = Modifier) {
    val infinita = rememberInfiniteTransition(label = "Voz")
    val onda by infinita.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "Onda"
    )
    val giro by infinita.animateFloat(
        0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "Giro"
    )
    val pulso by infinita.animateFloat(
        1f, 1.06f, infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "Pulso"
    )
    val escala by animateFloatAsState(
        when (fase) {
            FaseVoz.ESCUCHANDO -> 1.12f
            FaseVoz.HABLANDO -> pulso
            else -> 1f
        },
        tween(180), label = "Escala"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(140.dp)
            .drawBehind {
                val radio = size.minDimension / 2
                val base = radio * 0.62f
                when (fase) {
                    FaseVoz.ESCUCHANDO -> for (i in 0 until 3) {
                        val t = (onda + i / 3f) % 1f
                        drawCircle(NeonVerde.copy(alpha = 0.35f * (1f - t)), radius = base + (radio - base) * t)
                    }
                    FaseVoz.PROCESANDO -> drawArc(
                        NeonVerde, startAngle = giro, sweepAngle = 90f, useCenter = false,
                        topLeft = Offset(center.x - base * 1.22f, center.y - base * 1.22f),
                        size = androidx.compose.ui.geometry.Size(base * 2.44f, base * 2.44f),
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                    FaseVoz.HABLANDO -> drawCircle(NeonVerde.copy(alpha = 0.18f), radius = base * 1.25f * pulso)
                    FaseVoz.LISTO -> drawCircle(NeonVerde.copy(alpha = 0.10f), radius = base * 1.18f)
                }
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(88.dp)
                .scale(escala)
                .shadow(10.dp, CircleShape)
                .background(if (fase == FaseVoz.PROCESANDO) NeonVerde.copy(alpha = 0.75f) else NeonVerde, CircleShape)
                .border(3.dp, FondoDashboard.copy(alpha = 0.6f), CircleShape)
        ) {
            Icon(
                if (fase == FaseVoz.HABLANDO) Icons.Rounded.Stop else Icons.Rounded.Mic,
                contentDescription = null, tint = FondoDashboard, modifier = Modifier.size(38.dp)
            )
        }
    }
}

/** Última frase y respuesta (o el aviso), discretas y sin burbujas. */
@Composable
private fun Subtitulos(estado: EstadoVoz) {
    val aviso = estado.aviso
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .heightIn(max = 180.dp)
            .verticalScroll(rememberScrollState())
    ) {
        estado.pregunta?.takeIf { it.isNotBlank() }?.let {
            Text(
                "“$it”", color = TextoSecundarioDash, fontSize = 15.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
        }
        when {
            aviso != null -> Text(
                stringResource(recursoAviso(aviso)), color = ColorAviso, fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
            )
            estado.respuesta != null -> Text(
                estado.respuesta, color = Color.White, fontSize = 18.sp, lineHeight = 25.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
