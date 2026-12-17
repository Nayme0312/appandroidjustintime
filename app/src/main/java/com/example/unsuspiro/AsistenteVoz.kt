package com.example.unsuspiro

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Asistente de voz: lee en voz alta el recordatorio cuando suena la alarma.
 *
 * Es un servicio corto en primer plano porque un BroadcastReceiver solo vive unos segundos,
 * y TextToSpeech tarda en arrancar y en hablar. Así la voz suena completa aunque la app esté
 * cerrada o el celular bloqueado, sin abrir ninguna pantalla.
 *
 * - Alarma: habla exactamente [RETRASO_ANUNCIO_MS] después de que empieza a sonar (la
 *   espera cuenta desde la llamada, no desde que arranca TextToSpeech) y UNA sola vez.
 * - Si suenan dos medicinas a la vez, se anuncian juntas en un solo mensaje ([anunciarToma]).
 * - Se detiene solo al terminar, al tocar "YA LA TOMÉ", o tras [LIMITE_MS] como seguridad.
 */
class AsistenteVoz : Service(), TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "AsistenteVoz"
        private const val EXTRA_TEXTO = "texto"
        private const val EXTRA_REPETICIONES = "repeticiones"
        /** Hora (epoch ms) a la que debe empezar a hablar. */
        private const val EXTRA_OBJETIVO = "objetivo_ms"
        private const val EXTRA_VOLUMEN_MINIMO = "volumen_minimo"
        private const val CANAL_VOZ = "asistente_voz_v1"
        private const val ID_NOTIFICACION = 7311

        /** La alarma suena y, exactamente 1 s después, empieza a hablar la voz. */
        const val RETRASO_ANUNCIO_MS = 1000L
        private const val PAUSA_ENTRE_REPETICIONES_MS = 1200L
        private const val REPETICIONES = 1
        private const val LIMITE_MS = 90_000L

        private val _hablando = MutableStateFlow(false)

        /**
         * true mientras la voz tiene algo por decir. La pantalla de alarma lo usa para
         * pausar el micrófono: si no, escucharía a la propia app decir "ya me la tomé".
         */
        val hablando: StateFlow<Boolean> = _hablando.asStateFlow()

        /**
         * Con la pantalla apagada (Doze) un servicio en primer plano NO impide que el
         * procesador se duerma: sin esto, la pausa inicial y el arranque de TextToSpeech
         * nunca terminaban y la voz no sonaba. Se toma antes de arrancar el servicio, porque
         * la alarma solo mantiene despierto el celular mientras dura el receptor.
         */
        private var despierto: PowerManager.WakeLock? = null

        @Synchronized
        private fun mantenerDespierto(context: Context) {
            val wl = despierto ?: context.applicationContext.getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "unsuspiro:voz")
                ?.apply { setReferenceCounted(false) }
                ?.also { despierto = it }
            // Con tiempo límite: nunca queda tomado por error.
            wl?.acquire(LIMITE_MS + 10_000)
        }

        @Synchronized
        private fun dejarDormir() {
            despierto?.takeIf { it.isHeld }?.let { runCatching { it.release() } }
        }

        /** Instantes de alarma ya anunciados (para no anunciar dos veces la misma hora). */
        private val anunciados = ArrayDeque<Long>()

        /**
         * Anuncio de la alarma, una sola vez por hora de toma: si dos medicinas suenan a la
         * vez, la primera alarma que llega anuncia ambas y la segunda no repite nada.
         */
        fun anunciarToma(context: Context, instanteMs: Long, texto: String): Boolean {
            synchronized(anunciados) {
                if (instanteMs in anunciados) return true
                anunciados.addLast(instanteMs)
                while (anunciados.size > 20) anunciados.removeFirst()
            }
            return hablar(context, texto, repeticiones = 1, retrasoMs = RETRASO_ANUNCIO_MS)
        }

        /**
         * Lee [texto] en voz alta, una vez, a los [retrasoMs] de esta llamada. Devuelve false
         * si Android no dejó arrancar el servicio (puede pasar en segundo plano si falta el
         * permiso de alarmas exactas).
         *
         * @param volumenMinimo sube el volumen de ALARMA a uno audible mientras habla
         *   ([RelojParlante.volumenAudible]) y luego lo deja como estaba.
         */
        fun hablar(
            context: Context,
            texto: String,
            repeticiones: Int = REPETICIONES,
            retrasoMs: Long = 0L,
            volumenMinimo: Boolean = false
        ): Boolean = try {
            // Se marca antes de arrancar el servicio para que nadie empiece a escuchar
            // en el instante entre esta llamada y el inicio real de la voz.
            _hablando.value = true
            mantenerDespierto(context)
            ContextCompat.startForegroundService(
                context,
                Intent(context, AsistenteVoz::class.java)
                    .putExtra(EXTRA_TEXTO, texto)
                    .putExtra(EXTRA_REPETICIONES, repeticiones)
                    .putExtra(EXTRA_VOLUMEN_MINIMO, volumenMinimo)
                    .putExtra(EXTRA_OBJETIVO, System.currentTimeMillis() + retrasoMs.coerceAtLeast(0))
            )
            true
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException (Android 12+) o IllegalStateException.
            Log.w(TAG, "No se pudo iniciar la voz", e)
            _hablando.value = false
            dejarDormir()
            false
        }

        /** Calla la voz (por ejemplo, al tocar "YA LA TOMÉ"). */
        fun detener(context: Context) {
            context.stopService(Intent(context, AsistenteVoz::class.java))
            _hablando.value = false
            dejarDormir()
        }
    }

    private class Mensaje(val texto: String, val repeticiones: Int)

    private val handler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var listo = false
    /** Cuándo hablar lo pendiente una vez que TextToSpeech termine de arrancar. */
    private var objetivoAlIniciar = 0L
    private val pendientes = ArrayDeque<Mensaje>()
    private var ultimoId: String? = null
    private var contador = 0
    /** Enfoque de audio y volumen audible mientras habla (se suelta en [terminar]). */
    private val audio by lazy { AudioAnuncio(this) }
    private var subirVolumen = false
    private val limite = Runnable { terminar() }
    private val hablarPendientes = Runnable { hablarPendientes() }
    /** Cuándo debería haber terminado de hablar todo lo que está en cola (0 = nada). */
    private var finEstimadoMs = 0L

    /** El motor nunca avisó que terminó (murió o se colgó): se cierra para no dejar [hablando] pegado. */
    private val vigilanteVoz = Runnable {
        Log.w(TAG, "La voz no avisó que terminó dentro del tiempo estimado: se cierra")
        terminar()
    }

    /** TextToSpeech no terminó de arrancar a tiempo. */
    private val arranqueFallido = Runnable {
        if (!listo) {
            Log.w(TAG, "TextToSpeech no arrancó en ${PlazosVoz.ARRANQUE_TTS_MS} ms: se cierra")
            terminar()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        entrarEnPrimerPlano()
        val texto = intent?.getStringExtra(EXTRA_TEXTO)
        if (texto.isNullOrBlank()) {
            if (pendientes.isEmpty() && ultimoId == null) terminar()
            return START_NOT_STICKY
        }
        val objetivo = intent.getLongExtra(EXTRA_OBJETIVO, System.currentTimeMillis())
        if (intent.getBooleanExtra(EXTRA_VOLUMEN_MINIMO, false)) subirVolumen = true
        pendientes.addLast(Mensaje(texto, intent.getIntExtra(EXTRA_REPETICIONES, REPETICIONES).coerceIn(1, 3)))
        _hablando.value = true
        handler.removeCallbacks(limite)
        handler.postDelayed(limite, LIMITE_MS)

        when {
            tts == null -> {
                // TextToSpeech arranca durante la espera: así no se suman los dos tiempos.
                objetivoAlIniciar = objetivo
                handler.postDelayed(arranqueFallido, faltaPara(objetivo) + PlazosVoz.ARRANQUE_TTS_MS)
                tts = TextToSpeech(applicationContext, this)
            }
            listo -> {
                handler.removeCallbacks(hablarPendientes)
                handler.postDelayed(hablarPendientes, faltaPara(objetivo))
            }
            // Si aún está iniciando, onInit leerá lo pendiente.
            else -> objetivoAlIniciar = minOf(objetivoAlIniciar, objetivo)
        }
        return START_NOT_STICKY
    }

    override fun onInit(status: Int) {
        val motor = tts
        if (status != TextToSpeech.SUCCESS || motor == null || elegirVoz(motor) == null) {
            Log.w(TAG, "TextToSpeech sin voz en el idioma del teléfono ni en español (status=$status)")
            terminar()
            return
        }
        motor.setAudioAttributes(atributosVozAlarma())
        motor.setSpeechRate(VELOCIDAD_VOZ)
        motor.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = alTerminar(utteranceId)
            @Deprecated("Requerido por versiones antiguas")
            override fun onError(utteranceId: String?) = alTerminar(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = alTerminar(utteranceId)
        })
        listo = true
        handler.removeCallbacks(arranqueFallido)
        handler.postDelayed(hablarPendientes, faltaPara(objetivoAlIniciar))
    }

    private fun faltaPara(objetivoMs: Long): Long = (objetivoMs - System.currentTimeMillis()).coerceAtLeast(0)

    private fun hablarPendientes() {
        val motor = tts ?: return
        if (pendientes.isEmpty()) return
        pedirFoco()
        var estimadoMs = 0L
        while (pendientes.isNotEmpty()) {
            val mensaje = pendientes.removeFirst()
            repeat(mensaje.repeticiones) { i ->
                if (i > 0) motor.playSilentUtterance(PAUSA_ENTRE_REPETICIONES_MS, TextToSpeech.QUEUE_ADD, "pausa${contador++}")
                val id = "voz${contador++}"
                // Si speak falla, onDone nunca llegará para este id: no se espera por él.
                if (motor.speak(mensaje.texto, TextToSpeech.QUEUE_ADD, parametrosVozAlarma(), id) == TextToSpeech.SUCCESS) {
                    ultimoId = id
                } else {
                    Log.w(TAG, "TextToSpeech rechazó el mensaje $id")
                }
            }
            estimadoMs += PlazosVoz.estimarMs(mensaje.texto, mensaje.repeticiones, PAUSA_ENTRE_REPETICIONES_MS)
        }
        if (ultimoId == null) {
            // Nada quedó en cola: no hay ningún onDone que esperar.
            terminar()
            return
        }
        // Se suma a lo que ya estaba en cola (QUEUE_ADD) y se reinicia el vigilante.
        val ahora = System.currentTimeMillis()
        finEstimadoMs = maxOf(ahora, finEstimadoMs) + estimadoMs
        handler.removeCallbacks(vigilanteVoz)
        handler.postDelayed(vigilanteVoz, finEstimadoMs - ahora)
    }

    private fun alTerminar(utteranceId: String?) {
        handler.post {
            if (utteranceId != null && utteranceId == ultimoId && pendientes.isEmpty()) terminar()
        }
    }

    /** Pausa la música u otras apps mientras habla (sin pausar el tono de la alarma). */
    private fun pedirFoco() = audio.preparar(subirVolumen)

    private fun soltarFoco() {
        audio.liberar()
        subirVolumen = false
    }

    private fun entrarEnPrimerPlano() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CANAL_VOZ, getString(R.string.voz_canal_nombre), NotificationManager.IMPORTANCE_LOW).apply {
                    description = getString(R.string.voz_canal_descripcion)
                    setSound(null, null)
                    enableVibration(false)
                    // "Leyendo…" dura segundos: no debe sumar al numerito del ícono.
                    setShowBadge(false)
                }
            )
        }
        val n = NotificationCompat.Builder(this, CANAL_VOZ)
            .setSmallIcon(R.drawable.ic_notificacion_pildora)
            .setContentTitle(getString(R.string.voz_notificacion_leyendo))
            .setSilent(true)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(ID_NOTIFICACION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
            } else {
                startForeground(ID_NOTIFICACION, n)
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo pasar a primer plano", e)
            stopSelf()
        }
    }

    /** Android 14+: el servicio corto llegó a su límite de tiempo. */
    override fun onTimeout(startId: Int) = terminar()
    override fun onTimeout(startId: Int, fgsType: Int) = terminar()

    private fun terminar() {
        handler.removeCallbacksAndMessages(null)
        pendientes.clear()
        ultimoId = null
        finEstimadoMs = 0L
        soltarFoco()
        tts?.run {
            stop()
            shutdown()
        }
        tts = null
        listo = false
        _hablando.value = false
        dejarDormir()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        soltarFoco()
        tts?.run {
            stop()
            shutdown()
        }
        tts = null
        _hablando.value = false
        dejarDormir()
        super.onDestroy()
    }
}

/** Un poco más despacio de lo normal: más fácil de entender. */
internal const val VELOCIDAD_VOZ = 0.9f

/**
 * Plazos de seguridad de la voz (funciones puras: PlazosVozTest). Si TextToSpeech se cuelga,
 * muere o nunca avisa onDone, [AsistenteVoz] se cierra a tiempo y [AsistenteVoz.hablando]
 * no queda pegado (la pantalla de alarma dejaría de escuchar).
 */
internal object PlazosVoz {
    /** Tiempo máximo para que TextToSpeech termine de arrancar. */
    const val ARRANQUE_TTS_MS = 8_000L
    /** Generoso a propósito: a velocidad 0.9 una voz normal tarda ~70 ms por carácter. */
    const val MS_POR_CARACTER = 150L
    /** Margen fijo por mensaje (arranque del audio, latencia del motor). */
    const val MARGEN_MS = 4_000L
    /** Nunca más que el límite total del servicio. */
    const val MAXIMO_MS = 90_000L

    /** Cuánto puede tardar en decirse [texto] [repeticiones] veces, con [pausaMs] entre una y otra. */
    fun estimarMs(texto: String, repeticiones: Int = 1, pausaMs: Long = 0L): Long {
        val veces = repeticiones.coerceAtLeast(1)
        val total = texto.length * MS_POR_CARACTER * veces + pausaMs.coerceAtLeast(0) * (veces - 1) + MARGEN_MS
        return total.coerceAtMost(MAXIMO_MS)
    }
}

/**
 * Elige la voz según el idioma del teléfono ([Idioma.candidatosVoz]): inglés o portugués si
 * el teléfono está en ese idioma; si no, español. Si no hay voz instalada en inglés o en
 * portugués, usa una voz en español (mejor que quedarse callado).
 *
 * Devuelve el idioma que quedó puesto en [motor] (null si no hay ninguna voz útil). Quien
 * arma el texto puede mirar `resultado.language == "en"` para saber en qué idioma se habla.
 */
internal fun elegirVoz(motor: TextToSpeech, locale: Locale = Locale.getDefault()): Locale? {
    val candidatos = Idioma.candidatosVoz(locale).let {
        if (Idioma.lengua(locale) != Lengua.ES) it + Idioma.candidatosVoz(Locale.forLanguageTag("es-CO")) else it
    }
    for (idioma in candidatos) {
        if (motor.isLanguageAvailable(idioma) < TextToSpeech.LANG_AVAILABLE) continue
        if (motor.setLanguage(idioma) >= TextToSpeech.LANG_AVAILABLE) {
            if (Idioma.esIngles(locale) && idioma.language != "en") {
                Log.w("AsistenteVoz", "Sin voz en inglés instalada: se usa $idioma")
            }
            if (Idioma.esPortugues(locale) && idioma.language != "pt") {
                Log.w("AsistenteVoz", "Sin voz en portugués instalada: se usa $idioma")
            }
            return idioma
        }
    }
    return null
}

/**
 * USAGE_ALARM: la voz suena por el canal de alarma, que no se apaga con el modo Silencio
 * ni con No Molestar (si este deja pasar alarmas, que es lo predeterminado).
 */
/**
 * Refuerzo para motores de voz que ignoran [atributosVozAlarma]: el canal de ALARMA también
 * va en cada mensaje, con el volumen completo de ese canal (lo regula el volumen de alarma
 * del celular). Así suena con la pantalla apagada o bloqueado aunque multimedia esté en 0.
 */
internal fun parametrosVozAlarma(): Bundle = Bundle().apply {
    putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_ALARM)
    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f)
}

internal fun atributosVozAlarma(): AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_ALARM)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
    .build()
