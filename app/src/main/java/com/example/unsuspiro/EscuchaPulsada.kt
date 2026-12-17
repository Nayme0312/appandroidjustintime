package com.example.unsuspiro

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Decisiones de la escucha "mantener para hablar" (funciones puras: EscuchaPulsadaTest).
 *
 * El reconocedor de Android da la frase por terminada tras una pausa, aunque el dedo siga en
 * el botón. Aquí manda el dedo: mientras sigue pulsado, cada cierre por pausa o silencio
 * reabre la escucha y el texto se va uniendo. Solo al soltar se entrega la frase.
 */
internal object FragmentosVoz {
    /** Tope de seguridad: una frase no dura más (se entrega como si hubiera soltado). */
    const val SESION_MAXIMA_MS = 60_000L
    /** Tras soltar, cuánto se espera el texto final del reconocedor antes de usar el parcial. */
    const val ESPERA_FINAL_MS = 2_500L
    /** Máximo de reaperturas por frase (evita un bucle si el reconocedor falla en el acto). */
    const val MAX_REAPERTURAS = 40

    /** Qué hacer tras un error del reconocedor. */
    sealed interface Decision {
        /** Sigue pulsado: abrir otra escucha y seguir uniendo texto. */
        data object Reabrir : Decision
        /** Entregar el texto reunido (puede estar vacío). */
        data object Entregar : Decision
        data class Fallar(val resultado: ResultadoMicrofono) : Decision
    }

    /** Une los trozos de una misma pregunta. */
    fun unir(trozos: List<String>): String =
        trozos.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")

    fun trasError(codigo: Int, pulsado: Boolean, hayTexto: Boolean, reaperturas: Int): Decision {
        val puedeReabrir = pulsado && reaperturas < MAX_REAPERTURAS
        return when (codigo) {
            // Silencio o pausa: normal mientras se piensa la frase.
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                if (puedeReabrir) Decision.Reabrir else Decision.Entregar
            // El reconocedor seguía ocupado o se cerró desde la app (p. ej. tras stopListening).
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT ->
                if (puedeReabrir) Decision.Reabrir else Decision.Entregar
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> Decision.Fallar(ResultadoMicrofono.SinPermiso)
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED ->
                if (hayTexto) Decision.Entregar else Decision.Fallar(ResultadoMicrofono.SinConexion)
            else -> if (hayTexto) Decision.Entregar else Decision.Fallar(ResultadoMicrofono.NoDisponible)
        }
    }
}

/**
 * [Microfono] con SpeechRecognizer: escucha mientras el usuario mantiene pulsado el botón,
 * tolera pausas (ver [FragmentosVoz]) y entrega todo lo dicho al soltar.
 * Debe usarse desde el hilo principal.
 */
class EscuchaPulsada(context: Context) : Microfono {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var sesion: Sesion? = null

    override suspend fun escuchar(alParcial: (String) -> Unit): ResultadoMicrofono {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return ResultadoMicrofono.SinPermiso
        }
        if (!SpeechRecognizer.isRecognitionAvailable(app)) return ResultadoMicrofono.NoDisponible
        return suspendCancellableCoroutine { cont ->
            val s = Sesion(cont, alParcial)
            sesion = s
            s.iniciar()
            // Puede llamarse desde otro hilo: el reconocedor solo se toca en el principal.
            cont.invokeOnCancellation { handler.post { s.cancelar() } }
        }
    }

    override fun terminar() {
        sesion?.soltar()
    }

    /** Libera el micrófono (al cerrar la pantalla). */
    fun liberar() {
        sesion?.cancelar()
        sesion = null
    }

    private fun intent() = intentVozEspanol(app)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        // Pistas para que el reconocedor espere más en las pausas (muchos motores las ignoran:
        // por eso además se reabre la escucha mientras sigue pulsado).
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 10_000L)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 8_000L)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 60_000L)

    /** Una frase: de pulsar a soltar, con todas sus reaperturas. */
    private inner class Sesion(
        private val cont: CancellableContinuation<ResultadoMicrofono>,
        private val alParcial: (String) -> Unit
    ) {
        private val foco = FocoEscucha(app)
        private var reconocedor: SpeechRecognizer? = null
        private val trozos = mutableListOf<String>()
        private var parcial = ""
        private var pulsado = true
        private var terminada = false
        private var reaperturas = 0

        private val tope = Runnable { soltar() }
        private val esperaFinal = Runnable { entregar() }

        private fun texto() = FragmentosVoz.unir(trozos + parcial)

        fun iniciar() {
            foco.pedir()
            handler.postDelayed(tope, FragmentosVoz.SESION_MAXIMA_MS)
            abrir(nuevo = true)
        }

        private fun abrir(nuevo: Boolean) {
            if (terminada) return
            try {
                if (nuevo || reconocedor == null) {
                    reconocedor?.let { runCatching { it.destroy() } }
                    reconocedor = SpeechRecognizer.createSpeechRecognizer(app).also { it.setRecognitionListener(oyente) }
                }
                reconocedor!!.startListening(intent())
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo abrir el micrófono: ${e.javaClass.simpleName}")
                responder(if (texto().isNotEmpty()) ResultadoMicrofono.Texto(texto()) else ResultadoMicrofono.NoDisponible)
            }
        }

        private fun reabrir(nuevo: Boolean) {
            reaperturas++
            // Pequeña pausa: algunos reconocedores dan ERROR_RECOGNIZER_BUSY si se reabre en el acto.
            handler.postDelayed({ if (pulsado) abrir(nuevo) else entregar() }, if (nuevo) 120L else 0L)
        }

        fun soltar() {
            if (terminada || !pulsado) return
            pulsado = false
            handler.removeCallbacks(tope)
            runCatching { reconocedor?.stopListening() }
            // Si el texto final no llega (o el reconocedor ya estaba cerrado), se usa el parcial.
            handler.postDelayed(esperaFinal, FragmentosVoz.ESPERA_FINAL_MS)
        }

        private fun entregar() = responder(ResultadoMicrofono.Texto(texto()))

        private fun responder(resultado: ResultadoMicrofono) {
            if (terminada) return
            terminada = true
            limpiar()
            if (cont.isActive) cont.resume(resultado)
        }

        fun cancelar() {
            if (terminada) return
            terminada = true
            limpiar()
        }

        private fun limpiar() {
            handler.removeCallbacks(tope)
            handler.removeCallbacks(esperaFinal)
            reconocedor?.let { runCatching { it.cancel(); it.destroy() } }
            reconocedor = null
            foco.soltar()
            if (sesion === this) sesion = null
        }

        private val oyente = object : RecognitionListener {
            override fun onPartialResults(partialResults: Bundle?) {
                if (terminada) return
                partialResults.textos().firstOrNull()?.let { parcial = it }
                alParcial(texto())
            }

            override fun onResults(results: Bundle?) {
                if (terminada) return
                val final = results.textos().firstOrNull().orEmpty()
                // Algunos motores no repiten en el final lo que ya dieron como parcial.
                trozos += final.ifBlank { parcial }
                parcial = ""
                alParcial(texto())
                if (pulsado && reaperturas < FragmentosVoz.MAX_REAPERTURAS) reabrir(nuevo = false) else entregar()
            }

            override fun onError(error: Int) {
                if (terminada) return
                if (parcial.isNotBlank()) {
                    trozos += parcial
                    parcial = ""
                }
                when (val d = FragmentosVoz.trasError(error, pulsado, texto().isNotEmpty(), reaperturas)) {
                    FragmentosVoz.Decision.Reabrir -> reabrir(nuevo = true)
                    FragmentosVoz.Decision.Entregar -> entregar()
                    is FragmentosVoz.Decision.Fallar -> {
                        Log.w(TAG, "Error del reconocedor $error")
                        responder(d.resultado)
                    }
                }
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    private companion object {
        const val TAG = "EscuchaPulsada"
    }
}

/**
 * Como [intentVozBase], pero siempre en español: el asistente solo entiende español. Si el
 * teléfono está en español se usa su variante (es-MX, es-CO…); si no, español de Colombia.
 */
internal fun intentVozEspanol(context: Context): android.content.Intent {
    val idioma = Idioma.etiquetaReconocimiento(localeEspanol())
    return intentVozBase(context)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, idioma)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, idioma)
}

/** El idioma del teléfono si es español; si no, español de Colombia. */
internal fun localeEspanol(actual: java.util.Locale = java.util.Locale.getDefault()): java.util.Locale =
    if (actual.language == "es") actual else java.util.Locale.forLanguageTag("es-CO")
