package com.example.unsuspiro

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

// ════════════════════════ Pasar hoja: animación y sonido ════════════════════════

/** Giro máximo (grados) de una hoja que se va o llega. */
private const val GIRO_HOJA = 48f

/** Cuánto se achica la hoja en pleno giro (se aleja un poco). */
private const val ACHIQUE_HOJA = 0.05f

/**
 * Cuánto falta para que la hoja [pagina] quede centrada: 0 = es la que se ve; 0 a 1 = se va
 * hacia la izquierda; -1 a 0 = llega desde la derecha. Se lee mientras se dibuja (no recompone).
 */
private fun PagerState.avanceDe(pagina: Int): Float =
    ((currentPage - pagina) + currentPageOffsetFraction).coerceIn(-1f, 1f)

/**
 * Efecto de pasar hoja, siguiendo el dedo (y las flechas ‹ ›): la hoja que se va gira con
 * perspectiva sobre su borde izquierdo, como doblándose sobre el lomo, y la que llega se abre
 * desde su borde derecho. Una sombra crece hacia el borde de giro y un brillo suave marca el
 * borde que se levanta. Solo cambia cómo se dibuja (no la hoja ni sus toques) y sirve igual
 * para hojas verticales y horizontales y con el celular girado.
 */
internal fun Modifier.efectoPasarHoja(pager: PagerState, pagina: Int): Modifier = this
    .graphicsLayer {
        val avance = pager.avanceDe(pagina)
        val a = abs(avance)
        if (a > 0.001f) {
            // Perspectiva: con la cámara lejos, el giro no deforma de más la hoja.
            cameraDistance = 14f * density
            transformOrigin = if (avance > 0f) TransformOrigin(0f, 0.5f) else TransformOrigin(1f, 0.5f)
            rotationY = -GIRO_HOJA * avance
            val escala = 1f - ACHIQUE_HOJA * a
            scaleX = escala
            scaleY = escala
        } else {
            rotationY = 0f
            scaleX = 1f
            scaleY = 1f
        }
    }
    .drawWithContent {
        drawContent()
        val avance = pager.avanceDe(pagina)
        val a = abs(avance)
        if (a <= 0.001f) return@drawWithContent
        // Sombra pareja: la hoja que gira recibe menos luz.
        drawRect(Color.Black.copy(alpha = 0.18f * a))
        // Sombra proyectada junto al borde de giro (el lomo).
        val franja = size.width * 0.4f
        val sombra = Color.Black.copy(alpha = 0.32f * a)
        if (avance > 0f) {
            drawRect(
                Brush.horizontalGradient(listOf(sombra, Color.Transparent), startX = 0f, endX = franja),
                size = Size(franja, size.height)
            )
        } else {
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, sombra), startX = size.width - franja, endX = size.width),
                topLeft = Offset(size.width - franja, 0f),
                size = Size(franja, size.height)
            )
        }
        // Brillo en el borde que se levanta (la curva del papel).
        val brillo = size.width * 0.12f
        val luz = Color.White.copy(alpha = 0.22f * a)
        if (avance > 0f) {
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, luz), startX = size.width - brillo, endX = size.width),
                topLeft = Offset(size.width - brillo, 0f),
                size = Size(brillo, size.height)
            )
        } else {
            drawRect(
                Brush.horizontalGradient(listOf(luz, Color.Transparent), startX = 0f, endX = brillo),
                size = Size(brillo, size.height)
            )
        }
    }

/**
 * Corta los pedidos de "mostrar en pantalla" (bringIntoView) que suben desde la hoja: al enfocar
 * un renglón o una casilla de una plantilla (p. ej. "Quiero hacer allí", junto al borde) el
 * campo pide verse entero, y el paginador lo resolvía pasando a la hoja de al lado. La hoja ya
 * se desplaza sola hacia arriba y abajo (su propio scroll está adentro y atiende el pedido antes
 * de que llegue aquí); hacia los lados la hoja nunca cambia por un toque.
 */
internal fun Modifier.sinSaltoDeHoja(): Modifier = this then SinSaltoDeHoja

private object SinSaltoDeHoja : ModifierNodeElement<SinSaltoDeHojaNodo>() {
    override fun create() = SinSaltoDeHojaNodo()
    override fun update(node: SinSaltoDeHojaNodo) = Unit
    override fun hashCode(): Int = 0x5A17
    override fun equals(other: Any?): Boolean = other === this
}

private class SinSaltoDeHojaNodo : Modifier.Node(), BringIntoViewModifierNode {
    // No se pasa al paginador: el pedido termina aquí.
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) = Unit
}

// ───── Sonido de papel ─────

/** Preferencia "Sonido al pasar hoja" (encendido por defecto), solo de Journaling. */
internal object PreferenciaSonidoHoja {
    private const val ARCHIVO = "diario_preferencias"
    private const val CLAVE = "sonido_pasar_hoja"

    fun activo(context: Context): Boolean =
        context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE).getBoolean(CLAVE, true)

    fun guardar(context: Context, activo: Boolean) {
        context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE).edit().putBoolean(CLAVE, activo).apply()
    }
}

/**
 * Sonido corto y suave de hoja de papel (≈ 0,25 s), generado en código una sola vez: ruido
 * filtrado con "crujidos" y una caída rápida. No hay archivo de audio en el APK. Suena como
 * sonido de la interfaz (no como música) y no suena con el celular en silencio o vibración.
 * [liberar] suelta el reproductor al salir del libro.
 */
internal class SonidoPasarHoja(private val context: Context) {
    @Volatile private var pista: AudioTrack? = null
    @Volatile private var liberado = false

    /** Arma el sonido (en segundo plano). */
    suspend fun preparar() {
        val nueva = withContext(Dispatchers.Default) {
            try {
                crearPista()
            } catch (e: Exception) { // sin audio disponible: se sigue sin sonido
                Log.w(TAG, "No se pudo preparar el sonido de pasar hoja", e)
                null
            }
        }
        synchronized(this) {
            if (liberado) nueva?.release() else pista = nueva
        }
    }

    fun sonar() {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio != null && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val p = pista ?: return
        try {
            if (p.playState == AudioTrack.PLAYSTATE_PLAYING) p.stop()
            p.reloadStaticData()
            p.play()
        } catch (_: IllegalStateException) {
            // Se liberó justo ahora: no pasa nada.
        }
    }

    fun liberar() {
        synchronized(this) {
            liberado = true
            pista?.release()
            pista = null
        }
    }

    private fun crearPista(): AudioTrack? {
        val muestras = sonidoPapel()
        val pista = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(FRECUENCIA)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(muestras.size * 2)
            .build()
        if (pista.state != AudioTrack.STATE_INITIALIZED) {
            pista.release()
            return null
        }
        pista.write(muestras, 0, muestras.size)
        return pista
    }

    companion object {
        private const val TAG = "SonidoPasarHoja"
        private const val FRECUENCIA = 22050
        private const val DURACION = 0.26f

        /**
         * Roce de papel: ruido sin graves (paso alto) y sin agudos ásperos (paso bajo), con un
         * leve "crujido" irregular, subida de 15 ms y caída rápida. Volumen bajo (sutil).
         */
        internal fun sonidoPapel(): ShortArray {
            val n = (FRECUENCIA * DURACION).toInt()
            val azar = java.util.Random(11)
            val datos = FloatArray(n)
            var anterior = 0f
            var bajo = 0f
            var crujido = 1f
            var meta = 1f
            for (k in 0 until n) {
                val t = k.toFloat() / FRECUENCIA
                val ruido = azar.nextFloat() * 2f - 1f
                val alto = ruido - anterior // quita graves
                anterior = ruido
                bajo += 0.45f * (alto - bajo) // suaviza agudos
                // Crujido: cada ~10 ms cambia un poco la intensidad.
                if (k % (FRECUENCIA / 100) == 0) meta = 0.45f + azar.nextFloat() * 0.55f
                crujido += 0.02f * (meta - crujido)
                val subida = (t / 0.015f).coerceAtMost(1f)
                val caida = if (t < 0.015f) 1f else exp(-(t - 0.015f) / 0.075f)
                // Un segundo roce más leve al final (la hoja que se asienta).
                val asiento = 0.35f * exp(-((t - 0.17f) * (t - 0.17f)) / 0.0006f)
                datos[k] = bajo * crujido * (subida * caida + asiento) * (1f + 0.15f * sin(2f * PI.toFloat() * 3f * t))
            }
            val pico = datos.maxOf { abs(it) }.coerceAtLeast(1e-6f)
            val volumen = 0.22f / pico
            return ShortArray(n) { (datos[it] * volumen * Short.MAX_VALUE).toInt().toShort() }
        }
    }
}

/** El sonido de pasar hoja de esta pantalla: se arma al entrar y se libera al salir. */
@Composable
internal fun rememberSonidoPasarHoja(): SonidoPasarHoja {
    val context = LocalContext.current.applicationContext
    val sonido = remember(context) { SonidoPasarHoja(context) }
    LaunchedEffect(sonido) { sonido.preparar() }
    DisposableEffect(sonido) { onDispose { sonido.liberar() } }
    return sonido
}
