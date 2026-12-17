package com.example.unsuspiro

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * [Altavoz] con TextToSpeech para las respuestas del asistente.
 *
 * - Canal del asistente (USAGE_ASSISTANT, volumen multimedia), no el de alarma: es una
 *   conversación, no un aviso que deba saltarse el modo silencio.
 * - Misma velocidad que el resto de la app ([VELOCIDAD_VOZ]), siempre con voz en español
 *   ([localeEspanol]): las respuestas del asistente están en español.
 * - Baja la música de otras apps mientras habla ([FocoEscucha]).
 * - Nunca se queda colgado: plazo de seguridad [PlazosVoz] por respuesta.
 * Si TextToSpeech no arranca, no dice nada (la respuesta sigue en pantalla).
 */
class LectorRespuestas(context: Context) : Altavoz {
    private val app = context.applicationContext
    private val foco = FocoEscucha(app)
    private var motor: TextToSpeech? = null
    private var listo: CompletableDeferred<Boolean>? = null

    /** Lectura en curso: se completa al terminar, al fallar o al callar. */
    @Volatile private var fin: CompletableDeferred<Unit>? = null
    private var ultimoId: String? = null
    private var contador = 0

    /** Arranca TextToSpeech por adelantado (al abrir la pantalla) para no esperar al responder. */
    fun preparar() {
        if (listo != null) return
        val arranque = CompletableDeferred<Boolean>()
        listo = arranque
        motor = TextToSpeech(app) { estado ->
            val m = motor
            val ok = estado == TextToSpeech.SUCCESS && m != null && runCatching {
                elegirVoz(m, localeEspanol()) != null
            }.getOrDefault(false)
            if (ok && m != null) {
                m.setSpeechRate(VELOCIDAD_VOZ)
                m.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                m.setOnUtteranceProgressListener(oyente)
            } else {
                Log.w(TAG, "TextToSpeech no disponible (estado $estado)")
            }
            arranque.complete(ok)
        }
    }

    override suspend fun hablar(texto: String) {
        preparar()
        val ok = withTimeoutOrNull(PlazosVoz.ARRANQUE_TTS_MS) { listo?.await() } == true
        val m = motor
        if (!ok || m == null || texto.isBlank()) return

        val trozos = TextoHablado.trozos(texto, runCatching { TextToSpeech.getMaxSpeechInputLength() }.getOrDefault(3_900) - 100)
        val terminado = CompletableDeferred<Unit>()
        fin = terminado
        foco.pedir()
        try {
            var aceptado = false
            trozos.forEachIndexed { i, t ->
                val id = "asistente-${++contador}"
                if (i == trozos.lastIndex) ultimoId = id
                val modo = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                if (m.speak(t, modo, null, id) == TextToSpeech.SUCCESS) aceptado = true
            }
            if (!aceptado) return
            withTimeoutOrNull(PlazosVoz.estimarMs(texto)) { terminado.await() }
        } finally {
            // Al terminar, al cancelar (nueva pregunta, salir) o por el plazo de seguridad.
            if (!terminado.isCompleted) runCatching { m.stop() }
            terminado.complete(Unit)
            if (fin === terminado) fin = null
            foco.soltar()
        }
    }

    override suspend fun hablarEnIdiomaApp(texto: String, enEspanol: String) {
        if (Idioma.lengua() == Lengua.ES) return hablar(enEspanol)
        preparar()
        val ok = withTimeoutOrNull(PlazosVoz.ARRANQUE_TTS_MS) { listo?.await() } == true
        val m = motor
        if (!ok || m == null) return
        // Sin voz instalada en ese idioma, [elegirVoz] deja una en español: se dice en español.
        val puesta = runCatching { elegirVoz(m, Locale.getDefault()) }.getOrNull()
        try {
            hablar(if (puesta?.language == Locale.getDefault().language) texto else enEspanol)
        } finally {
            // Las respuestas del asistente siguen siempre en español.
            runCatching { elegirVoz(m, localeEspanol()) }
        }
    }

    override fun callar() {
        runCatching { motor?.stop() }
        fin?.complete(Unit)
    }

    /** Apaga TextToSpeech (al cerrar la pantalla). */
    fun liberar() {
        callar()
        runCatching { motor?.shutdown() }
        motor = null
        listo = null
    }

    private val oyente = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {}
        override fun onDone(utteranceId: String?) {
            if (utteranceId == ultimoId) fin?.complete(Unit)
        }
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            fin?.complete(Unit)
        }
        override fun onError(utteranceId: String?, errorCode: Int) {
            fin?.complete(Unit)
        }
        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            fin?.complete(Unit)
        }
    }

    private companion object {
        const val TAG = "LectorRespuestas"
    }
}
