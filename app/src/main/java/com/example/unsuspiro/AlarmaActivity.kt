package com.example.unsuspiro

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.unsuspiro.ui.theme.FondoGrisVerdoso
import com.example.unsuspiro.ui.theme.TarjetaOscura
import com.example.unsuspiro.ui.theme.UnsuspiroTheme
import com.example.unsuspiro.ui.theme.VerdeNeon
import com.example.unsuspiro.ui.theme.VerdePrincipal
import com.example.unsuspiro.ui.theme.VerdeTexto
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar

/** Micrófono abierto (tono en 0 %) sin que se confirme: pasado esto, el tono vuelve. */
private const val ESCUCHA_SIN_RESPUESTA_MS = 9_000L
/** Duración del fade in del tono al volver a llamar la atención. */
private const val FADE_IN_MS = 3_000L
/** Cuánto suena el tono (incluido el fade in) antes del recordatorio y la siguiente escucha. */
private const val TONO_ENTRE_ESCUCHAS_MS = 6_000L
/** Al callarse la voz de la app, pausa mínima para que su eco no entre al micrófono. */
private const val ECO_MS = 200L
/** Tras este tiempo la alarma deja de sonar y de escuchar (queda la pantalla y la notificación). */
private const val DURACION_MAXIMA_MS = 10L * 60 * 1000
/**
 * Seguro por si la voz de la app queda "hablando" sin terminar (TextToSpeech colgado): pasado
 * esto se corta y el micrófono vuelve a abrirse. El recordatorio es corto; el anuncio inicial
 * puede nombrar varias medicinas.
 */
private const val ESPERA_RECORDATORIO_MAX_MS = 15_000L
private const val ESPERA_ANUNCIO_MAX_MS = 30_000L
private const val TAG_ALARMA = "AlarmaActivity"

// Las frases habladas ("Recuerde decir: ya me la tomé…", "Toma registrada.") están en
// res/values*/strings_alarma.xml: alarma_voz_recordatorio y alarma_voz_confirmacion.
private const val ID_CONFIRMACION = "confirmacion"
/** Tiempo máximo con la pantalla abierta tras confirmar (por si la voz no avisa que terminó). */
private const val CIERRE_MAXIMO_MS = 4000L
private const val ID_POSPUESTA = "pospuesta"
/** Tiempo máximo con la pantalla abierta tras "ya voy": la frase es más larga que la de confirmar. */
private const val CIERRE_POSPUESTA_MS = 9000L

private enum class EstadoAlarma { Iniciando, Escuchando, Llamando, Hablando, SinMicrofono, Silenciada, Pospuesta, Confirmada }

/**
 * Alarma a pantalla completa: enciende la pantalla y aparece sobre el bloqueo.
 *
 * Escucha estilo asistente de voz, en ciclo:
 * 1. Micrófono abierto: el tono se calla al instante (0 %, sin vibración).
 * 2. 9 s sin confirmar: el tono vuelve poco a poco (fade in de 3 s) y suena 6 s.
 * 3. La voz recuerda qué decir (tono bajito de fondo) y se vuelve al paso 1.
 * Al oír "ya me la tomé", "listo", "ok"… se apaga todo, se dice "Toma registrada" y se
 * marca la dosis. Tocar la franja del micrófono abre la escucha de inmediato. El botón
 * gigante sigue disponible para quien prefiera tocar.
 *
 * Android solo permite usar el micrófono con una pantalla visible, por eso la escucha
 * vive aquí y se pausa si la pantalla pasa a segundo plano.
 */
class AlarmaActivity : ComponentActivity() {

    companion object {
        /** true mientras la alarma está en pantalla (AlarmaReceiver lo usa para su plan B). */
        @Volatile
        var visible = false
            private set
    }

    /**
     * Voz propia, lista desde que se abre la alarma, solo para "Toma registrada": así la
     * respuesta sale al instante. Usar el servicio de voz obligaba a crear un TextToSpeech
     * nuevo al confirmar, y su arranque tardaba entre medio y dos segundos.
     */
    private var vozRapida: TextToSpeech? = null
    private var vozRapidaLista = false
    /** Foco exclusivo mientras se dice "Toma registrada": pausa música y videos de otras apps. */
    private var focoConfirmacion: AudioFocusRequest? = null
    /**
     * true mientras suena el recordatorio, que dice "ya me la tomé" en voz alta: ahí no se
     * escucha, o la app se confirmaría sola con su propia voz.
     */
    private var recordando = false

    private val datos = mutableStateOf<Intent?>(null)
    private val estado = mutableStateOf(EstadoAlarma.Iniciando)

    private lateinit var escucha: EscuchaVoz
    private lateinit var sonido: SonidoAlarma
    private val handler = Handler(Looper.getMainLooper())
    private var bucle: Job? = null
    /** La alarma ya se resolvió: se confirmó o (con [pospuesta]) se pidieron 2 minutos. */
    private var confirmada = false
    /** Dijo "ya voy": la voz responde y la pantalla se cierra. El botón verde sigue valiendo. */
    private var pospuesta = false
    private var esperaVozPospuesta: Job? = null
    private var vozActiva = true
    private val inicioMs = System.currentTimeMillis()

    private val cerrarTrasPosponer = Runnable {
        if (pospuesta && !isFinishing) {
            soltarFocoConfirmacion()
            finish()
        }
    }

    private val silenciar = Runnable {
        sonido.detener()
        bucle?.cancel()
        escucha.liberar()
        if (!confirmada) estado.value = EstadoAlarma.Silenciada
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mostrarSobreBloqueo()
        escucha = EscuchaVoz(this)
        sonido = SonidoAlarma(this)
        prepararVozRapida()
        datos.value = intent
        setContent {
            UnsuspiroTheme {
                IconosBarrasSistema(oscuros = true)
                datos.value?.let {
                    PantallaAlarma(
                        intent = it,
                        estado = estado.value,
                        onYaLaTome = { confirmar() },
                        onEscuchar = ::escucharAhora,
                        onCerrar = ::cerrar
                    )
                }
            }
        }
        // El tono de fondo solo suena si la alarma es reciente (no al abrir la pantalla
        // tocando una notificación vieja). Una toma pospuesta cuenta desde que volvió a sonar.
        val sonoMs = intent?.getLongExtra(Notificaciones.EXTRA_SONO_MS, -1L)?.takeIf { it > 0 } ?: instante()
        if (System.currentTimeMillis() - sonoMs < DURACION_MAXIMA_MS) {
            // A pleno volumen: el primer segundo, antes del anuncio, la alarma se oye fuerte.
            sonido.iniciar(SonidoAlarma.VOLUMEN_PLENO)
            // Desde aquí el tono lo maneja esta pantalla: se corta el de la notificación,
            // que Android no deja bajar y sonaría encima del micrófono.
            intent?.let {
                Notificaciones.silenciarToma(
                    this,
                    it.getLongExtra(AlarmScheduler.EXTRA_MED_ID, -1L),
                    it.getStringExtra(Notificaciones.EXTRA_NOMBRE).orEmpty(),
                    it.getStringExtra(Notificaciones.EXTRA_DOSIS).orEmpty(),
                    it.getLongExtra(AlarmScheduler.EXTRA_INSTANTE, -1L)
                )
            }
        }
        handler.postDelayed(silenciar, DURACION_MAXIMA_MS)

        // Si se marca desde otro lado (botón de la notificación, la app), esta alarma se calla y se cierra.
        lifecycleScope.launch {
            // Antes del primer desbloqueo DataStore no se puede leer: no hay nada que vigilar.
            if (!AlmacenArranque.desbloqueado(applicationContext)) return@launch
            SessionManager(applicationContext).sesion.first { s ->
                val i = datos.value
                val clave = "${i?.getLongExtra(AlarmScheduler.EXTRA_MED_ID, -1L)}@${i?.getLongExtra(AlarmScheduler.EXTRA_INSTANTE, -1L)}"
                clave in s.tomadas
            }
            if (!confirmada || pospuesta) {
                confirmada = true
                bucle?.cancel()
                escucha.liberar()
                sonido.detener()
                finish()
            }
        }
    }

    /** Si suena otra medicina con esta pantalla abierta, se muestra la nueva. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        datos.value = intent
        if (pospuesta) reanudarPorNuevaAlarma()
    }

    /** Sonó otra medicina mientras se respondía "ya voy": esta pantalla no debe cerrarse. */
    private fun reanudarPorNuevaAlarma() {
        pospuesta = false
        confirmada = false
        handler.removeCallbacks(cerrarTrasPosponer)
        esperaVozPospuesta?.cancel()
        vozRapida?.stop()
        soltarFocoConfirmacion()
        estado.value = EstadoAlarma.Iniciando
        sonido.iniciar(SonidoAlarma.VOLUMEN_PLENO)
        if (visible) iniciarEscucha()
    }

    override fun onStart() {
        super.onStart()
        visible = true
        if (!confirmada && estado.value != EstadoAlarma.Silenciada) iniciarEscucha()
    }

    override fun onStop() {
        visible = false
        // Sin pantalla visible Android no deja usar el micrófono: se pausa y se retoma al volver.
        bucle?.cancel()
        escucha.liberar()
        if (!confirmada) sonido.subirYa() // sin micrófono, el tono vuelve a sonar fuerte
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        bucle?.cancel()
        escucha.liberar()
        sonido.detener()
        vozRapida?.run { stop(); shutdown() }
        vozRapida = null
        soltarFocoConfirmacion()
        super.onDestroy()
    }

    private fun prepararVozRapida() {
        var motor: TextToSpeech? = null
        motor = TextToSpeech(applicationContext) { status ->
            val m = motor ?: return@TextToSpeech
            if (status != TextToSpeech.SUCCESS || elegirVoz(m) == null) return@TextToSpeech
            m.setAudioAttributes(atributosVozAlarma())
            m.setSpeechRate(VELOCIDAD_VOZ)
            m.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) = alTerminarConfirmacion(utteranceId)
                @Deprecated("Requerido por versiones antiguas")
                override fun onError(utteranceId: String?) = alTerminarConfirmacion(utteranceId)
                override fun onError(utteranceId: String?, errorCode: Int) = alTerminarConfirmacion(utteranceId)
            })
            vozRapidaLista = true
        }
        vozRapida = motor
    }

    private fun alTerminarConfirmacion(utteranceId: String?) {
        if (utteranceId == ID_CONFIRMACION) handler.post {
            soltarFocoConfirmacion() // la música de otras apps puede seguir
            if (!isFinishing) finish()
        } else if (utteranceId == ID_POSPUESTA) {
            handler.post(cerrarTrasPosponer)
        }
    }

    /** Pausa todo audio de otras apps (música, videos) mientras se confirma la toma. */
    private fun pedirFocoConfirmacion() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val am = getSystemService(AudioManager::class.java) ?: return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(atributosVozAlarma())
            .build()
        focoConfirmacion = req
        runCatching { am.requestAudioFocus(req) }
    }

    private fun soltarFocoConfirmacion() {
        val req = focoConfirmacion ?: return
        focoConfirmacion = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(req) }
        }
    }

    /** Dice "Toma registrada" sin esperas. Devuelve false si la voz rápida no está lista. */
    private fun decirConfirmacionYa(): Boolean {
        val m = vozRapida ?: return false
        if (!vozRapidaLista) return false
        pedirFocoConfirmacion()
        return m.speak(getString(R.string.alarma_voz_confirmacion), TextToSpeech.QUEUE_FLUSH, Bundle(), ID_CONFIRMACION) == TextToSpeech.SUCCESS
    }

    /**
     * "Ya voy": calla la alarma, programa la repetición en 2 minutos de TODAS las medicinas de
     * esa hora y lo dice en voz alta. No marca tomas ni mueve horarios. false si ya no se
     * puede posponer.
     */
    private suspend fun posponer(): Boolean {
        if (confirmada) return false
        val i = datos.value ?: return false
        val medId = i.getLongExtra(AlarmScheduler.EXTRA_MED_ID, -1L)
        val instanteToma = i.getLongExtra(AlarmScheduler.EXTRA_INSTANTE, -1L)
        val s = AlmacenArranque.sesionActual(applicationContext)
        // Mientras se leía la sesión pudo tocar el botón o sonar otra medicina.
        if (confirmada || datos.value !== i) return false
        val ids = AlarmScheduler.medsDeLaHora(s.medicamentos, s.tomadas, instanteToma).map { it.id }.toSet() + medId
        if (!AlarmScheduler.posponer(applicationContext, ids, instanteToma)) return false
        confirmada = true
        pospuesta = true
        bucle?.cancel()
        sonido.detener()
        escucha.liberar()
        estado.value = EstadoAlarma.Pospuesta
        ids.forEach { Notificaciones.cancelar(applicationContext, it) } // también calla el anuncio en curso
        val frase = getString(R.string.alarma_voz_pospuesta)
        val conVozRapida = vozActiva && vozRapidaLista && vozRapida?.let { m ->
            pedirFocoConfirmacion()
            m.speak(frase, TextToSpeech.QUEUE_FLUSH, Bundle(), ID_POSPUESTA) == TextToSpeech.SUCCESS
        } == true
        when {
            conVozRapida -> handler.postDelayed(cerrarTrasPosponer, CIERRE_POSPUESTA_MS)
            vozActiva && AsistenteVoz.hablar(applicationContext, frase, repeticiones = 1, retrasoMs = 0) -> {
                // La voz rápida aún no arrancó: habla el servicio y se cierra cuando termine.
                esperaVozPospuesta = lifecycleScope.launch {
                    withTimeoutOrNull(CIERRE_POSPUESTA_MS) { AsistenteVoz.hablando.first { !it } }
                    cerrarTrasPosponer.run()
                }
            }
            else -> handler.postDelayed(cerrarTrasPosponer, 2500)
        }
        return true
    }

    private fun instante(): Long =
        datos.value?.getLongExtra(AlarmScheduler.EXTRA_INSTANTE, System.currentTimeMillis()) ?: System.currentTimeMillis()

    private fun micPermitido(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Al tocar la franja del micrófono: corta lo que esté sonando y escucha ya. */
    private fun escucharAhora() {
        if (confirmada) return
        when (estado.value) {
            EstadoAlarma.Llamando, EstadoAlarma.Hablando, EstadoAlarma.Silenciada -> Unit
            else -> return // ya está escuchando, o no hay micrófono
        }
        sonido.silenciarParaEscuchar()
        AsistenteVoz.detener(applicationContext) // corta el recordatorio si estaba hablando
        iniciarEscucha(inmediata = true)
    }

    /**
     * Bucle: escuchar (tono mudo) → 9 s sin confirmar → tono con fade in → recordatorio →
     * escuchar… hasta confirmar o cumplir [DURACION_MAXIMA_MS]. Con la alarma ya silenciada,
     * tocar el micrófono abre una sola escucha, sin tono.
     */
    private fun iniciarEscucha(inmediata: Boolean = false) {
        bucle?.cancel()
        val trasSilencio = estado.value == EstadoAlarma.Silenciada
        bucle = lifecycleScope.launch {
            vozActiva = AlmacenArranque.sesionActual(applicationContext).vozActiva
            if (!vozActiva || !micPermitido() || !escucha.disponible()) {
                estado.value = EstadoAlarma.SinMicrofono
                sonido.subirYa()
                return@launch
            }
            if (!inmediata) {
                // La alarma suena a pleno su primer segundo; el micrófono (y el tono mudo)
                // empiezan justo cuando la voz empieza el anuncio.
                val sono = instante().takeIf { inicioMs - it in 0..10_000 } ?: inicioMs
                delay((sono + AsistenteVoz.RETRASO_ANUNCIO_MS - System.currentTimeMillis()).coerceAtLeast(300))
            }
            val ahora = System.currentTimeMillis()
            val fin = if (trasSilencio) ahora + ESCUCHA_SIN_RESPUESTA_MS else inicioMs + DURACION_MAXIMA_MS
            var desde = ahora
            /** Desde cuándo se escucha mientras habla la voz (0 = la voz no está hablando). */
            var vozDesde = 0L

            while (isActive && !confirmada && System.currentTimeMillis() < fin) {
                if (AsistenteVoz.hablando.value) {
                    estado.value = EstadoAlarma.Hablando
                    if (recordando) {
                        // El recordatorio dice la frase clave: micrófono cerrado mientras suena.
                        sonido.bajarParaVoz()
                        escucha.liberar()
                        if (withTimeoutOrNull(ESPERA_RECORDATORIO_MAX_MS) { AsistenteVoz.hablando.first { !it } } == null) {
                            Log.w(TAG_ALARMA, "El recordatorio no terminó en $ESPERA_RECORDATORIO_MAX_MS ms: se corta la voz")
                            AsistenteVoz.detener(applicationContext)
                        }
                        recordando = false
                    } else {
                        if (vozDesde == 0L) vozDesde = System.currentTimeMillis()
                        val restanteVoz = ESPERA_ANUNCIO_MAX_MS - (System.currentTimeMillis() - vozDesde)
                        if (restanteVoz <= 0) {
                            Log.w(TAG_ALARMA, "La voz no terminó en $ESPERA_ANUNCIO_MAX_MS ms: se corta y se vuelve a escuchar")
                            AsistenteVoz.detener(applicationContext)
                        } else {
                            // Barge-in: se escucha MIENTRAS habla. Tono mudo, y solo la frase clave
                            // estricta ("ya me la tomé" / "me la tomé") interrumpe a la voz.
                            sonido.silenciarParaEscuchar()
                            val r = withTimeoutOrNull(restanteVoz) { escucharMientrasHabla() }
                            val dicho = (r as? ResultadoEscucha.Oido)?.alternativas.orEmpty()
                            val intencion = RespuestaVoz.intencionDuranteVoz(dicho)
                            when {
                                intencion == IntencionAlarma.CONFIRMAR -> {
                                    confirmar()
                                    return@launch
                                }
                                intencion == IntencionAlarma.POSPONER && posponer() -> return@launch
                                r is ResultadoEscucha.Fallo -> {
                                    escucha.liberar()
                                    delay(300)
                                }
                            }
                            // La voz sigue: otra vuelta de escucha mientras habla.
                            if (AsistenteVoz.hablando.value) continue
                        }
                    }
                    vozDesde = 0L
                    // Al terminar la voz, el micrófono se abre enseguida (siguiente vuelta).
                    escucha.liberar()
                    delay(ECO_MS)
                    desde = System.currentTimeMillis()
                    continue
                }

                val ahoraVuelta = System.currentTimeMillis()
                if (ahoraVuelta - desde >= ESCUCHA_SIN_RESPUESTA_MS) {
                    // Sin respuesta: el tono vuelve poco a poco para llamar la atención.
                    escucha.liberar()
                    estado.value = EstadoAlarma.Llamando
                    sonido.subirGradual(FADE_IN_MS)
                    delay(TONO_ENTRE_ESCUCHAS_MS)
                    // Recordatorio; si la voz no arranca, se vuelve a escuchar directamente.
                    recordando = true
                    if (!AsistenteVoz.hablar(applicationContext, getString(R.string.alarma_voz_recordatorio), repeticiones = 1, retrasoMs = 0)) {
                        recordando = false
                        desde = System.currentTimeMillis()
                    }
                    continue
                }

                // Micrófono abierto: el tono se calla ANTES de empezar a escuchar.
                sonido.silenciarParaEscuchar()
                estado.value = EstadoAlarma.Escuchando
                val restante = minOf(ESCUCHA_SIN_RESPUESTA_MS - (ahoraVuelta - desde), fin - ahoraVuelta)
                when (val r = withTimeoutOrNull(restante) { escucha.escucharUnaVez() }) {
                    null -> Unit // se cumplió el tiempo: la siguiente vuelta sube el tono
                    is ResultadoEscucha.Oido -> {
                        val intencion = RespuestaVoz.intencion(r.alternativas)
                        if (intencion == IntencionAlarma.CONFIRMAR) {
                            confirmar()
                            return@launch
                        }
                        if (intencion == IntencionAlarma.POSPONER && posponer()) return@launch
                        // Dijo otra cosa (o hay ruido): se sigue escuchando, el tono sigue mudo.
                        delay(150)
                    }
                    ResultadoEscucha.SinPermiso -> {
                        estado.value = EstadoAlarma.SinMicrofono
                        sonido.subirYa()
                        return@launch
                    }
                    is ResultadoEscucha.Fallo -> {
                        // Reconocedor ocupado, sin red, etc.: se recrea y se reintenta.
                        escucha.liberar()
                        delay(1000)
                    }
                }
            }
            if (trasSilencio && !confirmada) {
                escucha.liberar()
                estado.value = EstadoAlarma.Silenciada
            }
        }
    }

    /**
     * Escucha hasta que la voz de la app se calle o se diga la frase clave, lo que pase
     * primero. Sin pedir el foco de audio: eso podría pausar la propia voz.
     */
    private suspend fun escucharMientrasHabla(): ResultadoEscucha? = coroutineScope {
        val termino = async<ResultadoEscucha?> { AsistenteVoz.hablando.first { !it }; null }
        val oido = async<ResultadoEscucha?> {
            escucha.escucharUnaVez(RespuestaVoz::decideDuranteVoz, pedirFoco = false)
        }
        select {
            termino.onAwait { it }
            oido.onAwait { it }
        }.also {
            termino.cancel()
            oido.cancel()
        }
    }

    /** Por voz o con el botón: apaga todo, registra la dosis y lo confirma en voz alta. */
    private fun confirmar() {
        if (confirmada && !pospuesta) return
        // Tocó el botón mientras la voz decía "te recuerdo": vale, y la pospuesta se cancela
        // sola en el recálculo porque la toma queda marcada.
        pospuesta = false
        handler.removeCallbacks(cerrarTrasPosponer)
        esperaVozPospuesta?.cancel()
        confirmada = true
        bucle?.cancel()
        sonido.detener()
        estado.value = EstadoAlarma.Confirmada
        // Primero la respuesta hablada (lo que la persona espera oír), después el resto.
        if (vozActiva) {
            // Corta el recordatorio que estuviera sonando.
            AsistenteVoz.detener(applicationContext)
            if (!decirConfirmacionYa()) {
                // La voz rápida aún no arrancó (alarma recién abierta): se usa el servicio.
                AsistenteVoz.hablar(applicationContext, getString(R.string.alarma_voz_confirmacion), repeticiones = 1, retrasoMs = 0)
            }
        }
        escucha.liberar()
        val i = datos.value
        RegistroToma.marcar(
            this,
            i?.getLongExtra(AlarmScheduler.EXTRA_MED_ID, -1L) ?: -1L,
            i?.getLongExtra(AlarmScheduler.EXTRA_INSTANTE, -1L) ?: -1L
        )
        // Solo suma al contador de la reseña; el diálogo de Google se pide en MainActivity
        // (esta pantalla se cierra sola y lo cortaría).
        InAppReviewHelper.registrarConfirmacion(this)
        // Se cierra al terminar de hablar (alTerminarConfirmacion) o, como mucho, a los 4 s.
        handler.postDelayed({ if (!isFinishing) finish() }, if (vozActiva) CIERRE_MAXIMO_MS else 2500)
    }

    private fun cerrar() {
        sonido.detener()
        AsistenteVoz.detener(applicationContext)
        finish()
    }

    private fun mostrarSobreBloqueo() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

@Composable
private fun PantallaAlarma(
    intent: Intent,
    estado: EstadoAlarma,
    onYaLaTome: () -> Unit,
    onEscuchar: () -> Unit,
    onCerrar: () -> Unit
) {
    val suMedicina = stringResource(R.string.alarma_su_medicina)
    val nombre = intent.getStringExtra(Notificaciones.EXTRA_NOMBRE).orEmpty().ifBlank { suMedicina }
    val dosis = intent.getStringExtra(Notificaciones.EXTRA_DOSIS).orEmpty()
    // Alto del video: lo que sobra tras reservar ~560 dp para textos, voz y botones
    // (entre 170 y 380 dp). El video es vertical 9:16.
    val altoVideo = (LocalConfiguration.current.screenHeightDp - 560).coerceIn(170, 380).dp

    if (estado == EstadoAlarma.Confirmada) {
        // Confirmación centrada (algo bajada para que quede equilibrada) con un confeti corto
        // detrás. El confeti es finito y se desmonta solo; el cierre de la pantalla no cambia.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(FondoGrisVerdoso)
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            ConfetiConfirmacion(Modifier.fillMaxSize(), centroY = 0.45f)
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = 24.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Icon(
                    Icons.Default.CheckCircle, contentDescription = null,
                    tint = VerdePrincipal, modifier = Modifier.size(140.dp)
                )
                Text(
                    stringResource(R.string.alarma_toma_registrada),
                    color = VerdeTexto, fontSize = 36.sp, fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                )
                Text(nombre, color = Color.Black, fontSize = 28.sp, textAlign = TextAlign.Center)
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FondoGrisVerdoso)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            stringResource(R.string.alarma_es_hora),
            color = VerdeTexto, fontSize = 26.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, lineHeight = 32.sp
        )
        // Sin tarjeta ni fondo: el video ya trae el color de la pantalla y bordes difuminados.
        VideoMascotaAlarma(
            modifier = Modifier
                .height(altoVideo)
                .aspectRatio(9f / 16f)
                .clip(RoundedCornerShape(24.dp))
        )
        Text(
            nombre,
            color = Color.Black, fontSize = 40.sp, fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center, lineHeight = 46.sp
        )
        if (dosis.isNotBlank()) {
            Text(dosis, color = Color(0xFF333333), fontSize = 28.sp, textAlign = TextAlign.Center, lineHeight = 34.sp)
        }

        IndicadorEscucha(estado, onEscuchar)

        BotonVivo(
            onClick = onYaLaTome,
            colors = ButtonDefaults.buttonColors(containerColor = VerdePrincipal),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp)
        ) {
            Text(stringResource(R.string.alarma_boton_ya_la_tome), fontSize = 30.sp, fontWeight = FontWeight.Black, color = Color.White)
        }
        BotonContornoVivo(
            onClick = onCerrar,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
        ) {
            Text(stringResource(R.string.alarma_cerrar), fontSize = 22.sp, color = VerdeTexto)
        }
    }
}

/**
 * Video de la mascota (R.raw.toma_registrada1) en bucle y sin sonido. El archivo ya viene sin
 * pantalla verde: fondo #F1F3F1 (= FondoGrisVerdoso) y bordes difuminados, así se funde con la
 * pantalla sin recuadro. Usa MediaPlayer + TextureView (sin dependencias nuevas): prepareAsync no
 * bloquea el hilo principal, no pide foco de audio (no interfiere con la alarma ni con la voz) y
 * la vista no es clicable, así que no intercepta toques. Se libera en onDispose al salir.
 */
@Composable
private fun VideoMascotaAlarma(modifier: Modifier = Modifier) {
    val contexto = LocalContext.current
    val reproductor = remember { MediaPlayer() }
    DisposableEffect(reproductor) {
        onDispose {
            runCatching { reproductor.stop() }
            reproductor.release()
        }
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var superficie: Surface? = null
                    private var fuenteCargada = false

                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        val s = Surface(st).also { superficie = it }
                        if (fuenteCargada) {
                            runCatching { reproductor.setSurface(s) }
                            return
                        }
                        fuenteCargada = true
                        runCatching {
                            contexto.resources.openRawResourceFd(R.raw.toma_registrada1).use { afd ->
                                reproductor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                            }
                            reproductor.setSurface(s)
                            reproductor.isLooping = true // equivalente a repeatMode = REPEAT_MODE_ONE
                            reproductor.setVolume(0f, 0f) // equivalente a volume = 0f
                            reproductor.setOnVideoSizeChangedListener { _, vw, vh ->
                                ajustarVideoCentrado(this@apply, vw, vh)
                            }
                            reproductor.setOnPreparedListener { it.start() }
                            reproductor.prepareAsync()
                        }.onFailure { Log.w("AlarmaVideo", "No se pudo reproducir el video", it) }
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        runCatching { ajustarVideoCentrado(this@apply, reproductor.videoWidth, reproductor.videoHeight) }
                    }

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        runCatching { reproductor.setSurface(null) }
                        superficie?.release()
                        superficie = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        }
    )
}

/** Escala el video para que quepa completo y centrado en la vista, sin deformarse. */
private fun ajustarVideoCentrado(vista: TextureView, anchoVideo: Int, altoVideo: Int) {
    val ancho = vista.width.toFloat()
    val alto = vista.height.toFloat()
    if (anchoVideo <= 0 || altoVideo <= 0 || ancho <= 0f || alto <= 0f) return
    val escala = minOf(ancho / anchoVideo, alto / altoVideo)
    val sx = anchoVideo * escala / ancho
    val sy = altoVideo * escala / alto
    vista.setTransform(Matrix().apply { setScale(sx, sy, ancho / 2f, alto / 2f) })
}

/** Franja Dark Neon que dice si el micrófono está escuchando. */
@Composable
private fun IndicadorEscucha(estado: EstadoAlarma, onEscuchar: () -> Unit) {
    val (icono, idTexto) = when (estado) {
        EstadoAlarma.Escuchando -> Icons.Default.Mic to R.string.alarma_estado_escuchando
        EstadoAlarma.Llamando -> Icons.Default.Mic to R.string.alarma_estado_llamando
        EstadoAlarma.Hablando -> Icons.AutoMirrored.Filled.VolumeUp to R.string.alarma_estado_hablando
        EstadoAlarma.Iniciando -> Icons.Default.Mic to R.string.alarma_estado_iniciando
        EstadoAlarma.SinMicrofono -> Icons.Default.MicOff to R.string.alarma_estado_sin_microfono
        EstadoAlarma.Silenciada -> Icons.Default.Mic to R.string.alarma_estado_silenciada
        EstadoAlarma.Pospuesta -> Icons.AutoMirrored.Filled.VolumeUp to R.string.alarma_estado_pospuesta
        EstadoAlarma.Confirmada -> return
    }
    val texto = stringResource(idTexto)
    val etiquetaHablar = stringResource(R.string.alarma_accion_hablar)
    val pulso = rememberInfiniteTransition(label = "pulso")
    val escala by pulso.animateFloat(
        initialValue = 1f,
        targetValue = if (estado == EstadoAlarma.Escuchando) 1.18f else 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "escala"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(TarjetaOscura)
            .then(
                // Tocar abre el micrófono al instante (y calla el tono).
                if (estado == EstadoAlarma.Llamando || estado == EstadoAlarma.Hablando || estado == EstadoAlarma.Silenciada)
                    Modifier.clickable(role = Role.Button, onClickLabel = etiquetaHablar, onClick = onEscuchar)
                else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .scale(escala)
                .background(VerdeNeon.copy(alpha = 0.18f), CircleShape)
        ) {
            Icon(icono, contentDescription = null, tint = VerdeNeon, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(texto, color = VerdeNeon, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp)
    }
}
