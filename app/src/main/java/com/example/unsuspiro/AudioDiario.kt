package com.example.unsuspiro

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.sqrt
import kotlin.random.Random

// Notas de voz en las hojas de un libro de Journaling:
// - [HojaGrabarAudio]: panel inferior para grabar (cronómetro, onda en vivo, pausar/continuar,
//   reintentar, descartar y guardar). Graba en la caché; al guardar, el archivo pasa a la carpeta
//   del diario de la cuenta (AlmacenDiario.guardarAudio) y la hoja recibe un ElementoHoja AUDIO.
// - [TarjetaAudio]: cómo se ve en la hoja (se mueve y se agranda como los demás elementos) con
//   reproducir/pausar y avance. Un solo audio suena a la vez ([ReproductorNotaVoz]).
// Nada sale del teléfono: no hay red ni servicios externos.

private const val TAG_AUDIO = "AudioDiario"

/** Color de los controles de audio: se lee bien sobre la hoja blanca y sobre el panel claro. */
internal val AcentoAudio = Color(0xFF5B4BDB)
private val GrabandoRojo = Color(0xFFE5484D)
private val TintaAudio = Color(0xFF26262E)

/** "03:07" (minutos y segundos). */
internal fun tiempoAudio(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(s / 60, s % 60)
}

// ════════════════════════ Grabar ════════════════════════

/** MediaRecorder en AAC/M4A mono. Todos sus métodos aguantan estados raros sin cerrar la app. */
internal class GrabadoraNota(private val context: Context) {
    private var rec: MediaRecorder? = null
    var archivo: File? = null
        private set

    /** Empieza a grabar en [destino] (lo anterior se descarta). false si el micrófono no respondió. */
    fun empezar(destino: File): Boolean {
        descartar()
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(44_100)
            r.setAudioEncodingBitRate(96_000)
            r.setOutputFile(destino.absolutePath)
            r.prepare()
            r.start()
            rec = r
            archivo = destino
            true
        } catch (e: Exception) {
            Log.w(TAG_AUDIO, "No se pudo empezar a grabar: ${e.javaClass.simpleName}")
            r.release()
            destino.delete()
            false
        }
    }

    fun pausar() {
        runCatching { rec?.pause() }
    }

    fun continuar() {
        runCatching { rec?.resume() }
    }

    /** Nivel actual (0..1) para la onda; 0 si no está grabando. */
    fun nivel(): Float {
        val amp = runCatching { rec?.maxAmplitude ?: 0 }.getOrDefault(0)
        // Raíz: las voces bajas también se ven moverse.
        return sqrt((amp / 32767f).coerceIn(0f, 1f))
    }

    /** Termina la grabación y deja el archivo listo. @return el archivo, o null si quedó mal. */
    fun terminar(): File? {
        val r = rec ?: return null
        rec = null
        val bien = runCatching { r.stop() }.isSuccess
        r.release()
        val f = archivo
        archivo = null
        if (!bien || f == null || f.length() == 0L) {
            f?.delete()
            return null
        }
        return f
    }

    /** Detiene sin guardar y borra el archivo a medias. */
    fun descartar() {
        rec?.let { r ->
            runCatching { r.stop() }
            r.release()
        }
        rec = null
        archivo?.delete()
        archivo = null
    }
}

private enum class EstadoGrabacion { GRABANDO, PAUSADA, ERROR }

/**
 * Panel para grabar una nota de voz. Empieza a grabar al abrirse (el permiso ya se pidió).
 * [onGuardar] recibe el archivo temporal y la duración; [onCerrar] cierra sin guardar (lo grabado
 * se borra). Si la app pasa a segundo plano, la grabación se pausa.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HojaGrabarAudio(
    nuevoArchivo: () -> File,
    onGuardar: (archivo: File, duracionMs: Long) -> Unit,
    onCerrar: () -> Unit
) {
    val context = LocalContext.current
    val grabadora = remember { GrabadoraNota(context.applicationContext) }
    var estado by remember { mutableStateOf(EstadoGrabacion.GRABANDO) }
    var tiempoMs by remember { mutableLongStateOf(0L) }
    // Últimos niveles (de más viejo a más nuevo) para la onda en vivo.
    val niveles = remember { mutableStateListOf<Float>() }
    var intento by remember { mutableIntStateOf(0) }
    var guardada by remember { mutableStateOf(false) }
    var confirmarSalida by remember { mutableStateOf(false) }
    val tope = tiempoMs >= Diario.MAX_AUDIO_MS

    // (Re)empieza: al abrir y con cada "Reintentar".
    LaunchedEffect(intento) {
        tiempoMs = 0L
        niveles.clear()
        estado = if (grabadora.empezar(nuevoArchivo())) EstadoGrabacion.GRABANDO else EstadoGrabacion.ERROR
    }
    // Cronómetro y onda, solo mientras graba.
    LaunchedEffect(estado, intento) {
        if (estado != EstadoGrabacion.GRABANDO) return@LaunchedEffect
        var antes = SystemClock.elapsedRealtime()
        while (true) {
            delay(70)
            val ahora = SystemClock.elapsedRealtime()
            tiempoMs += ahora - antes
            antes = ahora
            niveles.add(grabadora.nivel())
            if (niveles.size > MAX_BARRAS_VIVO) niveles.removeAt(0)
            // Tope de duración: queda en pausa, lista para guardar.
            if (tiempoMs >= Diario.MAX_AUDIO_MS) {
                grabadora.pausar()
                estado = EstadoGrabacion.PAUSADA
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (estado == EstadoGrabacion.GRABANDO) {
            grabadora.pausar()
            estado = EstadoGrabacion.PAUSADA
        }
    }
    DisposableEffect(Unit) {
        onDispose { if (!guardada) grabadora.descartar() }
    }

    val descartar: () -> Unit = {
        grabadora.descartar()
        onCerrar()
    }
    // Atrás o tocar fuera: si ya hay algo grabado, pregunta antes de perderlo.
    val intentarCerrar: () -> Unit = { if (tiempoMs >= 2000) confirmarSalida = true else descartar() }
    val guardar: () -> Unit = {
        val duracion = tiempoMs.coerceAtMost(Diario.MAX_AUDIO_MS)
        val f = grabadora.terminar()
        if (f != null) {
            guardada = true
            onGuardar(f, duracion)
        } else {
            estado = EstadoGrabacion.ERROR
        }
    }

    ModalBottomSheet(
        onDismissRequest = intentarCerrar,
        // Deslizar hacia abajo no cierra de golpe: pasa por "¿Descartar?".
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { valor ->
                if (valor == SheetValue.Hidden) {
                    intentarCerrar()
                    false
                } else true
            }
        ),
        containerColor = Color.White,
        contentColor = TintaAudio
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
        ) {
            Text(stringResource(R.string.diario_audio_titulo), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TintaAudio)
            Spacer(Modifier.height(6.dp))
            EstadoEnVivo(estado, tope)
            Spacer(Modifier.height(18.dp))
            // Cronómetro grande, con cifras de ancho fijo (no baila al cambiar).
            Text(
                tiempoAudio(tiempoMs),
                style = TextStyle(fontSize = 52.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum", color = TintaAudio),
                modifier = Modifier.semantics { contentDescription = tiempoAudio(tiempoMs) }
            )
            Text(
                stringResource(R.string.diario_audio_maximo, tiempoAudio(Diario.MAX_AUDIO_MS)),
                fontSize = 12.sp, color = TintaAudio.copy(alpha = 0.5f)
            )
            Spacer(Modifier.height(18.dp))
            OndaEnVivo(niveles, activa = estado == EstadoGrabacion.GRABANDO, modifier = Modifier.fillMaxWidth().height(72.dp))
            Spacer(Modifier.height(26.dp))
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                BotonAudio(
                    icono = Icons.Rounded.Delete,
                    texto = stringResource(R.string.diario_audio_descartar),
                    fondo = Color(0xFFF1F0F5), tinta = TintaAudio,
                    onClick = intentarCerrar
                )
                // Grande, al centro: pausar mientras graba; continuar si está en pausa.
                val grabando = estado == EstadoGrabacion.GRABANDO
                BotonAudio(
                    icono = if (grabando) Icons.Rounded.Pause else Icons.Rounded.Mic,
                    texto = stringResource(if (grabando) R.string.diario_audio_pausar else R.string.diario_audio_continuar),
                    fondo = GrabandoRojo, tinta = Color.White, grande = true,
                    enabled = estado != EstadoGrabacion.ERROR && !tope,
                    onClick = {
                        if (grabando) {
                            grabadora.pausar()
                            estado = EstadoGrabacion.PAUSADA
                        } else {
                            grabadora.continuar()
                            estado = EstadoGrabacion.GRABANDO
                        }
                    }
                )
                BotonAudio(
                    icono = Icons.Rounded.Check,
                    texto = stringResource(R.string.diario_audio_guardar),
                    fondo = AcentoAudio, tinta = Color.White,
                    // Menos de un segundo no vale como nota.
                    enabled = estado != EstadoGrabacion.ERROR && tiempoMs >= 1000,
                    onClick = guardar
                )
            }
            Spacer(Modifier.height(14.dp))
            TextButton(onClick = { intento++ }, enabled = estado != EstadoGrabacion.GRABANDO || tiempoMs > 0) {
                Icon(Icons.Rounded.Replay, contentDescription = null, tint = AcentoAudio, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.diario_audio_reintentar), color = AcentoAudio, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (confirmarSalida) {
        AlertDialog(
            onDismissRequest = { confirmarSalida = false },
            title = { Text(stringResource(R.string.diario_audio_descartar_titulo)) },
            text = { Text(stringResource(R.string.diario_audio_descartar_mensaje)) },
            confirmButton = {
                BotonTextoVivo(onClick = {
                    confirmarSalida = false
                    descartar()
                }) { Text(stringResource(R.string.diario_audio_descartar), color = GrabandoRojo, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                BotonTextoVivo(onClick = { confirmarSalida = false }) { Text(stringResource(R.string.diario_seguir)) }
            }
        )
    }
}

private const val MAX_BARRAS_VIVO = 48

/** "● Grabando" (el punto late), "En pausa", "Llegaste al máximo" o el error del micrófono. */
@Composable
private fun EstadoEnVivo(estado: EstadoGrabacion, tope: Boolean) {
    val latido = rememberInfiniteTransition(label = "latido")
    val alfa by latido.animateFloat(
        1f, 0.25f, infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse), label = "alfa"
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        val (texto, color) = when {
            estado == EstadoGrabacion.ERROR -> stringResource(R.string.diario_audio_error) to GrabandoRojo
            tope -> stringResource(R.string.diario_audio_tope) to TintaAudio.copy(alpha = 0.6f)
            estado == EstadoGrabacion.GRABANDO -> stringResource(R.string.diario_audio_grabando) to GrabandoRojo
            else -> stringResource(R.string.diario_audio_en_pausa) to TintaAudio.copy(alpha = 0.6f)
        }
        if (estado == EstadoGrabacion.GRABANDO) {
            Box(Modifier.size(10.dp).alpha(alfa).background(GrabandoRojo, CircleShape))
            Spacer(Modifier.width(8.dp))
        }
        Text(texto, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = color, textAlign = TextAlign.Center)
    }
}

/** Barras que entran por la derecha con el nivel del micrófono; quietas y apagadas en pausa. */
@Composable
private fun OndaEnVivo(niveles: List<Float>, activa: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFFF6F5FA))) {
        val paso = size.width / MAX_BARRAS_VIVO
        val ancho = paso * 0.55f
        val centro = size.height / 2f
        val color = if (activa) AcentoAudio else AcentoAudio.copy(alpha = 0.35f)
        // Las más nuevas a la derecha; los espacios aún sin datos, como puntitos.
        for (i in 0 until MAX_BARRAS_VIVO) {
            val k = i - (MAX_BARRAS_VIVO - niveles.size)
            val n = if (k >= 0) niveles[k] else 0f
            val alto = (size.height * 0.8f * n).coerceAtLeast(ancho)
            drawRoundRect(
                color = if (k >= 0) color else color.copy(alpha = 0.2f),
                topLeft = Offset(i * paso + (paso - ancho) / 2f, centro - alto / 2f),
                size = Size(ancho, alto),
                cornerRadius = CornerRadius(ancho / 2f)
            )
        }
    }
}

@Composable
private fun BotonAudio(
    icono: ImageVector,
    texto: String,
    fondo: Color,
    tinta: Color,
    onClick: () -> Unit,
    grande: Boolean = false,
    enabled: Boolean = true
) {
    val lado = if (grande) 76.dp else 56.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(lado)
                .alpha(if (enabled) 1f else 0.35f)
                .shadow(if (grande) 8.dp else 0.dp, CircleShape)
                .clip(CircleShape)
                .background(fondo)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = texto }
        ) {
            Icon(icono, contentDescription = null, tint = tinta, modifier = Modifier.size(if (grande) 36.dp else 26.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(texto, fontSize = 12.sp, color = TintaAudio.copy(alpha = 0.7f))
    }
}

// ════════════════════════ Reproducir ════════════════════════

/**
 * Un solo reproductor para todas las notas de voz: al tocar otra, la anterior se detiene. Se
 * suelta al salir del libro ([detener]). Lee el archivo local directo (sin red).
 */
internal object ReproductorNotaVoz {
    private var mp: MediaPlayer? = null

    /** Id del elemento que está cargado (sonando o en pausa); null = ninguno. */
    var actual by mutableStateOf<String?>(null)
        private set
    var sonando by mutableStateOf(false)
        private set

    fun posicionMs(): Long = runCatching { mp?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)

    /** Reproduce o pausa la nota [id]. @return false si el archivo no se pudo abrir. */
    fun alternar(id: String, archivo: File): Boolean {
        val p = mp
        if (actual == id && p != null) {
            if (sonando) {
                runCatching { p.pause() }
                sonando = false
            } else {
                runCatching { p.start() }
                sonando = true
            }
            return true
        }
        detener()
        val nuevo = MediaPlayer()
        return try {
            nuevo.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            nuevo.setDataSource(archivo.path)
            nuevo.setOnCompletionListener { detener() }
            nuevo.prepare()
            nuevo.start()
            mp = nuevo
            actual = id
            sonando = true
            true
        } catch (e: Exception) {
            Log.w(TAG_AUDIO, "No se pudo reproducir: ${e.javaClass.simpleName}")
            nuevo.release()
            false
        }
    }

    fun pausar() {
        if (sonando) {
            runCatching { mp?.pause() }
            sonando = false
        }
    }

    fun detener() {
        mp?.let { p ->
            runCatching { p.stop() }
            p.release()
        }
        mp = null
        actual = null
        sonando = false
    }
}

/**
 * La nota de voz en la hoja: botón reproducir/pausar, onda (lo escuchado en color) y tiempo.
 * Mide [ancho] de ancho y [PROPORCION_AUDIO] de alto; todo (botón, letra, barras) crece o se
 * achica con el ancho, así se agranda con el mismo manejador que las fotos. Arrastrar la tarjeta
 * la mueve (lo hace la hoja); solo el botón redondo reproduce.
 */
@Composable
internal fun TarjetaAudio(el: ElementoHoja, archivo: File?, ancho: Dp, onError: () -> Unit, modifier: Modifier = Modifier) {
    val alto = ancho * PROPORCION_AUDIO
    val densidad = LocalDensity.current
    val esta = ReproductorNotaVoz.actual == el.id
    val sonando = esta && ReproductorNotaVoz.sonando
    var posicion by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sonando) {
        while (sonando) {
            posicion = ReproductorNotaVoz.posicionMs()
            delay(100)
        }
    }
    // Si la tarjeta se quita de la hoja (o la hoja deja de verse) mientras suena, se calla.
    DisposableEffect(el.id) {
        onDispose { if (ReproductorNotaVoz.actual == el.id) ReproductorNotaVoz.detener() }
    }
    val duracion = el.duracionMs.coerceAtLeast(1L)
    val avance = if (esta) (posicion.toFloat() / duracion).coerceIn(0f, 1f) else 0f
    // Barras fijas de cada nota (siempre las mismas para el mismo elemento).
    val barras = remember(el.id) {
        val r = Random(el.id.hashCode())
        List(BARRAS_TARJETA) { 0.25f + r.nextFloat() * 0.75f }
    }
    val disponible = archivo != null
    val descripcion = stringResource(R.string.diario_audio_tarjeta, tiempoAudio(el.duracionMs))
    val textoBoton = stringResource(if (sonando) R.string.diario_audio_pausar else R.string.diario_audio_reproducir)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .width(ancho)
            .height(alto)
            .shadow(alto * 0.08f, RoundedCornerShape(alto / 2f))
            .clip(RoundedCornerShape(alto / 2f))
            .background(Brush.horizontalGradient(listOf(Color(0xFFF4F2FF), Color.White)))
            .border(1.dp, AcentoAudio.copy(alpha = 0.18f), RoundedCornerShape(alto / 2f))
            .semantics { contentDescription = descripcion }
            .padding(horizontal = alto * 0.14f)
    ) {
        val lado = alto * 0.68f
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(lado)
                .scale(if (sonando) 1.04f else 1f)
                .clip(CircleShape)
                .background(if (disponible) AcentoAudio else AcentoAudio.copy(alpha = 0.3f))
                .clickable(enabled = disponible, role = Role.Button) {
                    if (archivo != null && !ReproductorNotaVoz.alternar(el.id, archivo)) onError()
                }
                .semantics { contentDescription = textoBoton }
        ) {
            Icon(
                if (sonando) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null, tint = Color.White, modifier = Modifier.size(lado * 0.6f)
            )
        }
        Spacer(Modifier.width(alto * 0.14f))
        Canvas(Modifier.weight(1f).fillMaxHeight(0.55f)) {
            val paso = size.width / BARRAS_TARJETA
            val a = paso * 0.5f
            barras.forEachIndexed { i, n ->
                val h = size.height * n
                val escuchada = (i + 0.5f) / BARRAS_TARJETA <= avance
                drawRoundRect(
                    color = if (escuchada) AcentoAudio else AcentoAudio.copy(alpha = 0.28f),
                    topLeft = Offset(i * paso + (paso - a) / 2f, (size.height - h) / 2f),
                    size = Size(a, h),
                    cornerRadius = CornerRadius(a / 2f)
                )
            }
        }
        Spacer(Modifier.width(alto * 0.12f))
        Text(
            if (esta) tiempoAudio(posicion) else tiempoAudio(el.duracionMs),
            style = TextStyle(
                fontSize = with(densidad) { (alto * 0.24f).toSp() },
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
                color = if (disponible) TintaAudio else TintaAudio.copy(alpha = 0.4f)
            ),
            maxLines = 1
        )
    }
}

private const val BARRAS_TARJETA = 26
