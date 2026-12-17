package com.example.unsuspiro

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Lo que devuelve una sesión de escucha. */
sealed interface ResultadoEscucha {
    /** Lo que se entendió (vacío si hubo silencio). */
    data class Oido(val alternativas: List<String>) : ResultadoEscucha
    data object SinPermiso : ResultadoEscucha
    data class Fallo(val codigo: Int) : ResultadoEscucha
}

/**
 * Envoltura de SpeechRecognizer con corrutinas: [escucharUnaVez] escucha una frase.
 * La pantalla de alarma la llama en bucle para tener el micrófono siempre atento.
 * Debe usarse desde el hilo principal.
 */
class EscuchaVoz(private val context: Context) {

    private var reconocedor: SpeechRecognizer? = null
    private val foco = FocoEscucha(context)
    private val handler = Handler(Looper.getMainLooper())

    /**
     * La escucha anterior terminó por cancelación, plazo o error: el reconocedor puede seguir
     * ocupado o entregar avisos atrasados a la escucha nueva (ERROR_RECOGNIZER_BUSY, un
     * NO_MATCH al instante). Antes de volver a escuchar se destruye y se crea uno nuevo.
     */
    private var sucio = false

    fun disponible(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    /**
     * Respuestas cortas ("ya", "listo", "yes", "done"): se piden resultados parciales para reaccionar
     * con la primera palabra clave, y varias alternativas para tolerar el ruido de fondo.
     */
    private fun intentReconocer(): Intent = intentVozBase(context)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 10)
        // Una palabra suelta basta: no esperar silencios largos para cerrar.
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)

    /**
     * Escucha hasta que la persona termina de hablar (o hay silencio). Si un resultado
     * parcial ya cumple [confirma], responde de inmediato sin esperar al final.
     *
     * [pedirFoco] = false mientras la propia app habla (barge-in): pedir el foco de audio
     * ahí podría pausar o bajar su propia voz.
     */
    suspend fun escucharUnaVez(
        confirma: (List<String>) -> Boolean = RespuestaVoz::decideConParcial,
        pedirFoco: Boolean = true
    ): ResultadoEscucha = suspendCancellableCoroutine { cont ->
        if (sucio) descartarReconocedor()
        val r = reconocedor ?: SpeechRecognizer.createSpeechRecognizer(context).also { reconocedor = it }
        val inicio = SystemClock.elapsedRealtime()
        var listoParaHablar = false
        var terminada = false

        /** Corta esta escucha desde la app (plazos): el reconocedor queda sucio. */
        lateinit var sinArranque: Runnable
        lateinit var tope: Runnable

        fun responder(res: ResultadoEscucha, limpia: Boolean) {
            if (terminada) return
            terminada = true
            handler.removeCallbacks(sinArranque)
            handler.removeCallbacks(tope)
            if (!limpia) sucio = true
            foco.soltar()
            if (cont.isActive) cont.resume(res)
        }

        fun cortar(motivo: String) {
            if (terminada) return
            Log.w("EscuchaVoz", "Escucha cortada: $motivo")
            runCatching { r.cancel() }
            responder(ResultadoEscucha.Fallo(SpeechRecognizer.ERROR_CLIENT), limpia = false)
        }
        sinArranque = Runnable { if (!listoParaHablar) cortar("el micrófono no se abrió en ${ErroresEscucha.SIN_ARRANQUE_MS} ms") }
        tope = Runnable { cortar("la escucha pasó de ${ErroresEscucha.SESION_MAXIMA_MS} ms") }

        r.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(partialResults: Bundle?) {
                // Incluye el texto "inestable" (lo que el motor aún no fija): "ya" suele aparecer ahí primero.
                val alts = partialResults.textos() + partialResults.textoInestable()
                // El reconocedor sigue abierto: queda sucio para la próxima escucha.
                if (confirma(alts)) responder(ResultadoEscucha.Oido(alts), limpia = false)
            }

            override fun onResults(results: Bundle?) = responder(ResultadoEscucha.Oido(results.textos()), limpia = true)

            override fun onError(error: Int) {
                val ms = SystemClock.elapsedRealtime() - inicio
                val res = ErroresEscucha.clasificar(error, ms, listoParaHablar)
                if (res !is ResultadoEscucha.Oido) {
                    Log.w("EscuchaVoz", "Error del reconocedor $error a los $ms ms (micrófono abierto: $listoParaHablar)")
                }
                // Un silencio real deja el reconocedor reutilizable; cualquier otro error, no.
                responder(res, limpia = res is ResultadoEscucha.Oido)
            }

            override fun onReadyForSpeech(params: Bundle?) {
                listoParaHablar = true
                handler.removeCallbacks(sinArranque)
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        try {
            // Baja la música u otros sonidos de otras apps mientras el micrófono escucha.
            if (pedirFoco) foco.pedir()
            handler.postDelayed(sinArranque, ErroresEscucha.SIN_ARRANQUE_MS)
            handler.postDelayed(tope, ErroresEscucha.SESION_MAXIMA_MS)
            r.startListening(intentReconocer())
        } catch (e: Exception) {
            Log.w("EscuchaVoz", "No se pudo escuchar", e)
            responder(ResultadoEscucha.Fallo(SpeechRecognizer.ERROR_CLIENT), limpia = false)
        }
        cont.invokeOnCancellation {
            // Corre en el hilo principal (la pantalla de alarma usa lifecycleScope).
            terminada = true
            handler.removeCallbacks(sinArranque)
            handler.removeCallbacks(tope)
            sucio = true
            runCatching { r.cancel() }
            foco.soltar()
        }
    }

    private fun descartarReconocedor() {
        reconocedor?.let { runCatching { it.cancel(); it.destroy() } }
        reconocedor = null
        sucio = false
    }

    /** Libera el reconocedor (la siguiente escucha crea uno nuevo). */
    fun liberar() {
        descartarReconocedor()
        foco.soltar()
    }
}

/**
 * Cómo se interpreta cada error del reconocedor (funciones puras: ErroresEscuchaTest).
 */
internal object ErroresEscucha {
    /** Un "sin coincidencias" antes de esto, sin haber abierto el micrófono, es un arranque falso. */
    const val ARRANQUE_FALSO_MS = 500L
    /** Si el micrófono no se abre (onReadyForSpeech) en este tiempo, se corta y se recrea. */
    const val SIN_ARRANQUE_MS = 3_000L
    /** Ninguna escucha dura más que esto (la escucha durante la voz no tenía otro límite). */
    const val SESION_MAXIMA_MS = 12_000L

    /**
     * - Permiso negado → [ResultadoEscucha.SinPermiso].
     * - Silencio o "no entendí" con el micrófono abierto → [ResultadoEscucha.Oido] vacío (se reintenta).
     * - Ese mismo error al instante y sin micrófono abierto: aviso atrasado o reconocedor
     *   trabado → [ResultadoEscucha.Fallo], para que se cree un reconocedor nuevo.
     * - Cualquier otro (ocupado, red, servidor…) → [ResultadoEscucha.Fallo].
     */
    fun clasificar(error: Int, msDesdeInicio: Long, microfonoAbierto: Boolean): ResultadoEscucha = when (error) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> ResultadoEscucha.SinPermiso
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            if (!microfonoAbierto && msDesdeInicio < ARRANQUE_FALSO_MS) ResultadoEscucha.Fallo(error)
            else ResultadoEscucha.Oido(emptyList())
        else -> ResultadoEscucha.Fallo(error)
    }
}

/**
 * Parámetros comunes del reconocedor (alarma y dictado): idioma del teléfono (inglés o
 * español, ver [Idioma.etiquetaReconocimiento]), texto libre y resultados parciales.
 */
internal fun intentVozBase(context: Context): Intent {
    val idioma = Idioma.etiquetaReconocimiento()
    return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, idioma)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, idioma)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        // El reconocedor en línea es más tolerante al ruido que el modelo sin conexión.
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
}

internal fun Bundle?.textos(): List<String> =
    this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }

/** Texto aún no fijado de un resultado parcial (lo envía el reconocedor de Google). */
internal fun Bundle?.textoInestable(): List<String> =
    this?.getStringArrayList("android.speech.extra.UNSTABLE_TEXT").orEmpty().filter { it.isNotBlank() }

/**
 * Foco de audio "transitorio con atenuación" mientras se escucha: Android baja el volumen
 * de lo que suene en otras apps (radio, música, videos) para que no tape la voz.
 */
internal class FocoEscucha(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var solicitud: AudioFocusRequest? = null
    private var activo = false
    private val oyente = AudioManager.OnAudioFocusChangeListener { }

    fun pedir() {
        val am = audio ?: return
        if (activo) return
        activo = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val s = solicitud ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(oyente)
                .build()
                .also { solicitud = it }
            runCatching { am.requestAudioFocus(s) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.requestAudioFocus(oyente, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK) }
        }
    }

    fun soltar() {
        val am = audio ?: return
        if (!activo) return
        activo = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            solicitud?.let { runCatching { am.abandonAudioFocusRequest(it) } }
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.abandonAudioFocus(oyente) }
        }
    }
}

/**
 * Tono de alarma en bucle y vibración repetida, con tres niveles (estilo asistente de voz):
 * - [silenciarParaEscuchar]: volumen 0 y sin vibración, al instante, mientras el micrófono
 *   escucha. Nada suena de fondo que tape la voz de la persona.
 * - [bajarParaVoz]: al [VOLUMEN_VOZ] mientras habla la app, para que se entienda.
 * - [subirGradual]: vuelve poco a poco (fade in) a pleno volumen para llamar la atención.
 * [detener] lo apaga todo de inmediato al confirmar la toma.
 */
class SonidoAlarma(private val context: Context) {

    companion object {
        /** 15 % del volumen mientras habla la app: se oye de fondo sin tapar la voz. */
        const val VOLUMEN_VOZ = 0.15f
        /** Sin micrófono (o voz apagada) el tono suena fuerte: es la única forma de avisar. */
        const val VOLUMEN_PLENO = 1.0f
        /** Cada cuánto se sube un poco el volumen durante el fade in. */
        private const val PASO_FADE_MS = 50L
    }

    private var reproductor: MediaPlayer? = null
    private var activo = false
    private var volumenNormal = VOLUMEN_PLENO
    private var volumenActual = 0f
    private var vibrando = false
    private val patron = longArrayOf(0, 900, 600)
    private val handler = Handler(Looper.getMainLooper())
    private var fade: Runnable? = null
    /** Volumen de alarma que tenía el teléfono antes de subirlo (null = no se tocó). */
    private var volumenOriginal: Int? = null
    private val audio: AudioManager? by lazy { context.getSystemService(AudioManager::class.java) }

    /**
     * Si el volumen de alarma está en 0 o muy bajo, no se oiría nada aunque el sonido
     * pase el modo Silencio y No Molestar. Se sube al 60 % mientras suena y se
     * devuelve a como estaba al detener.
     */
    private fun asegurarVolumenMinimo() {
        val am = audio ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val actual = am.getStreamVolume(AudioManager.STREAM_ALARM)
        val minimo = (max * 0.6f).toInt().coerceAtLeast(1)
        if (actual < minimo) {
            try {
                am.setStreamVolume(AudioManager.STREAM_ALARM, minimo, 0)
                volumenOriginal = actual
            } catch (e: SecurityException) {
                // Algunos modos (No Molestar total) no dejan cambiarlo: se deja como está.
            }
        }
    }

    private fun restaurarVolumen() {
        val original = volumenOriginal ?: return
        runCatching { audio?.setStreamVolume(AudioManager.STREAM_ALARM, original, 0) }
        volumenOriginal = null
    }

    val sonando: Boolean get() = reproductor != null

    private val vibrador: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    /**
     * Micrófono abierto: tono a 0 % y vibración apagada, sin transición. La vibración
     * también se corta porque su zumbido (y el celular golpeteando la mesa) se cuela
     * en el micrófono.
     */
    fun silenciarParaEscuchar() {
        cancelarFade()
        fijarVolumen(0f)
        pararVibracion()
    }

    /** La app va a hablar: tono bajito de fondo. */
    fun bajarParaVoz() {
        cancelarFade()
        fijarVolumen(minOf(VOLUMEN_VOZ, volumenNormal))
        vibrar()
    }

    /** Vuelve a pleno volumen de golpe (sin micrófono no hay por qué esperar). */
    fun subirYa() {
        cancelarFade()
        fijarVolumen(volumenNormal)
        vibrar()
    }

    /**
     * Fade in desde el volumen actual hasta pleno en [duracionMs]. Curva cuadrática: el
     * oído percibe el volumen de forma logarítmica, así la subida se siente pareja.
     */
    fun subirGradual(duracionMs: Long) {
        cancelarFade()
        if (!activo) return
        vibrar()
        val desde = volumenActual
        val hasta = volumenNormal
        val inicio = System.currentTimeMillis()
        val paso = object : Runnable {
            override fun run() {
                val f = ((System.currentTimeMillis() - inicio).toFloat() / duracionMs).coerceIn(0f, 1f)
                fijarVolumen(desde + (hasta - desde) * f * f)
                if (f < 1f) handler.postDelayed(this, PASO_FADE_MS) else fade = null
            }
        }
        fade = paso
        handler.post(paso)
    }

    private fun cancelarFade() {
        fade?.let { handler.removeCallbacks(it) }
        fade = null
    }

    private fun fijarVolumen(v: Float) {
        volumenActual = v.coerceIn(0f, 1f)
        reproductor?.let { runCatching { it.setVolume(volumenActual, volumenActual) } }
    }

    fun iniciar(volumen: Float, atenuadoAlInicio: Boolean = false) {
        if (activo) return
        activo = true
        volumenNormal = volumen.coerceIn(0f, 1f)
        volumenActual = if (atenuadoAlInicio) minOf(VOLUMEN_VOZ, volumenNormal) else volumenNormal
        asegurarVolumenMinimo()
        reproductor = try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                setVolume(volumenActual, volumenActual)
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.w("SonidoAlarma", "No se pudo reproducir el tono", e)
            null
        }
        vibrar()
    }

    private fun vibrar() {
        if (!activo || vibrando) return
        val v = vibrador ?: return
        vibrando = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(
                VibrationEffect.createWaveform(patron, 0),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            v.vibrate(
                VibrationEffect.createWaveform(patron, 0),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            )
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(patron, 0)
        }
    }

    private fun pararVibracion() {
        if (!vibrando) return
        vibrando = false
        vibrador?.cancel()
    }

    fun detener() {
        cancelarFade()
        activo = false
        reproductor?.let { runCatching { it.stop() }; it.release() }
        reproductor = null
        vibrando = false
        vibrador?.cancel()
        restaurarVolumen()
    }
}

/** Marca una toma como tomada desde cualquier lugar, sin depender de que siga abierta una pantalla. */
object RegistroToma {

    // Ámbito propio: la escritura termina aunque la pantalla de alarma se cierre enseguida.
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Quita la notificación (y con ella su sonido y vibración), guarda en DataStore y
     * reprograma. La próxima toma se cuenta desde este momento: la hora de confirmación.
     */
    fun marcar(context: Context, medId: Long, instanteMs: Long) {
        val confirmadaMs = System.currentTimeMillis()
        val app = context.applicationContext
        NotificationManagerCompat.from(app).cancel(Notificaciones.idNotificacion(medId))
        ambito.launch {
            if (medId != -1L && instanteMs != -1L) AlmacenArranque.marcarTomada(app, "$medId@$instanteMs", confirmadaMs)
            AlarmScheduler.reprogramar(app, AlmacenArranque.sesionActual(app))
        }
    }
}
