package com.example.unsuspiro

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import android.view.View
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.unsuspiro.ui.theme.ColoresJit
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.FondoGrisVerdoso
import com.example.unsuspiro.ui.theme.Formas
import com.example.unsuspiro.ui.theme.TarjetaOscura
import com.example.unsuspiro.ui.theme.Tipografia
import com.example.unsuspiro.ui.theme.VerdeNeon
import com.example.unsuspiro.ui.theme.VerdePrincipal
import com.example.unsuspiro.ui.theme.VerdeTexto
import com.example.unsuspiro.ui.theme.VerdeTextoProfundo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Qué hace la voz en el aviso (solo para mostrarlo; la lógica vive en CitaActivity). */
enum class VozAviso { Hablando, Escuchando, Esperando }

/**
 * Vista del aviso de un recordatorio (cita, vacuna o recordatorio general) cuando llega su hora.
 * Mismo estilo que la pantalla de medicinas: contenido centrado sobre el fondo verde grisáceo,
 * franja oscura que dice si la app habla o escucha, y un botón grande para confirmar.
 *
 * SOLO dibuja: no abre, programa, escucha ni cierra nada. [onEntendido] es la misma acción de
 * siempre (CitaActivity.atender).
 */
@Composable
fun PantallaAvisoRecordatorio(
    motivo: String,
    general: Boolean,
    voz: VozAviso,
    onEntendido: () -> Unit
) {
    val textoMotivo = motivo.ifBlank { stringResource(R.string.cita_motivo_generico) }
        .replaceFirstChar { it.uppercase() }

    // Centrado vertical como la pantalla de medicinas; con letra muy grande, se desplaza.
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(FondoGrisVerdoso)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacios.xxl, vertical = 28.dp)
        ) {
            Text(
                stringResource(R.string.cita_pantalla_titulo),
                color = VerdeTexto,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                fontWeight = Tipografia.pesoTitulo,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )

            Spacer(Modifier.height(Espacios.xxl))
            IconoAviso(general = general, hablando = voz == VozAviso.Hablando)
            Spacer(Modifier.height(Espacios.xxl))

            // El motivo es lo principal: grande, centrado y en el verde profundo de la app.
            Text(
                textoMotivo,
                color = VerdeTextoProfundo,
                fontSize = 36.sp,
                lineHeight = 42.sp,
                fontWeight = Tipografia.pesoTitulo,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(28.dp))
            FranjaVoz(voz)
            Spacer(Modifier.height(Espacios.xl))

            BotonVivo(
                onClick = onEntendido,
                colors = ButtonDefaults.buttonColors(containerColor = VerdePrincipal, contentColor = Color.White),
                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp)
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(34.dp))
                Spacer(Modifier.width(Espacios.m))
                Text(
                    stringResource(R.string.cita_boton_entendido),
                    fontSize = 30.sp,
                    fontWeight = Tipografia.pesoTitulo,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** Icono grande en un círculo verde suave; "respira" despacio mientras la voz habla. */
@Composable
private fun IconoAviso(general: Boolean, hablando: Boolean) {
    val pulso = rememberInfiniteTransition(label = "PulsoAviso")
    val escala by pulso.animateFloat(
        initialValue = 1f,
        targetValue = if (hablando) 1.06f else 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "EscalaAviso"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(156.dp)
            .scale(escala)
            .background(ColoresJit.mentaResaltada, CircleShape)
    ) {
        if (general) {
            CampanaAnimada(Modifier.size(132.dp))
        } else {
            Icon(
                Icons.Rounded.EventAvailable,
                contentDescription = null,
                tint = VerdePrincipal,
                modifier = Modifier.size(84.dp)
            )
        }
    }
}

/** Cómo va la carga de la campana: [Fallo] = se muestra el ícono quieto de siempre. */
private sealed interface CargaCampana {
    data object Cargando : CargaCampana
    data object Fallo : CargaCampana
    class Lista(val dibujo: Drawable) : CargaCampana
}

/**
 * Campana animada en bucle: res/raw/gif_campana.webp (WebP animado con fondo transparente,
 * hecho a partir de "gif campana"; un GIF o un MP4 dejarían un recuadro blanco).
 *
 * - La reproduce Android (AnimatedImageDrawable, Android 9+), sin librerías extra. No tiene
 *   sonido ni recibe toques.
 * - En Android 7–8, o si no se puede cargar, queda la campana quieta de siempre.
 * - Se detiene cuando la pantalla deja de verse y al cerrarse.
 */
@Composable
private fun CampanaAnimada(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    // Se decodifica fuera del hilo principal: no retrasa la voz ni la pantalla.
    val carga by produceState<CargaCampana>(CargaCampana.Cargando) {
        value = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            withContext(Dispatchers.IO) { cargarCampana(context) }
        } else {
            CargaCampana.Fallo
        }
    }

    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        when (val c = carga) {
            CargaCampana.Cargando -> Unit // un instante: solo se ve el círculo
            CargaCampana.Fallo -> Icon(
                Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = VerdePrincipal,
                modifier = Modifier.size(84.dp)
            )
            is CargaCampana.Lista -> {
                DisposableEffect(c, ciclo) {
                    val animacion = c.dibujo as? Animatable
                    val observador = LifecycleEventObserver { _, evento ->
                        when (evento) {
                            Lifecycle.Event.ON_START -> animacion?.start()
                            Lifecycle.Event.ON_STOP -> animacion?.stop()
                            else -> Unit
                        }
                    }
                    // Si la pantalla ya se ve, al agregarlo recibe ON_START enseguida.
                    ciclo.addObserver(observador)
                    onDispose {
                        ciclo.removeObserver(observador)
                        animacion?.stop()
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        }
                    },
                    update = { if (it.drawable !== c.dibujo) it.setImageDrawable(c.dibujo) },
                    onRelease = { it.setImageDrawable(null) },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private fun cargarCampana(context: Context): CargaCampana = try {
    val dibujo = ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.resources, R.raw.gif_campana))
    if (dibujo is AnimatedImageDrawable) {
        dibujo.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        CargaCampana.Lista(dibujo)
    } else {
        CargaCampana.Fallo
    }
} catch (e: Exception) {
    Log.w("CampanaAnimada", "No se pudo cargar la animación", e)
    CargaCampana.Fallo
}

/**
 * Franja oscura que dice si la app está leyendo el aviso o escuchando la respuesta
 * (mismo estilo que la de la pantalla de medicinas). Se anuncia con TalkBack al cambiar.
 */
@Composable
private fun FranjaVoz(voz: VozAviso) {
    val (icono, idTexto) = when (voz) {
        VozAviso.Hablando -> Icons.AutoMirrored.Rounded.VolumeUp to R.string.cita_estado_hablando
        VozAviso.Escuchando -> Icons.Rounded.Mic to R.string.cita_estado_escuchando
        VozAviso.Esperando -> Icons.Rounded.Mic to R.string.cita_pantalla_ayuda
    }
    val pulso = rememberInfiniteTransition(label = "PulsoVoz")
    val escala by pulso.animateFloat(
        initialValue = 1f,
        targetValue = if (voz == VozAviso.Escuchando) 1.15f else 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "EscalaVoz"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(TarjetaOscura, Formas.tarjeta)
            .padding(horizontal = Espacios.l, vertical = 14.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .scale(escala)
                .background(VerdeNeon.copy(alpha = 0.18f), CircleShape)
        ) {
            Icon(icono, contentDescription = null, tint = VerdeNeon, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(
            stringResource(idTexto),
            color = VerdeNeon,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
    }
}
