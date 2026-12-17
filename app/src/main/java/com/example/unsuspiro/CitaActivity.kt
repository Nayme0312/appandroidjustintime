package com.example.unsuspiro

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Pausa tranquila entre repeticiones del recordatorio (el micrófono escucha mientras tanto). */
private const val PAUSA_ENTRE_REPETICIONES_MS = 7_000L
/** Si la voz no avisa que terminó, se sigue igual pasado esto. */
private const val ESPERA_VOZ_MAX_MS = 20_000L
private const val ARRANQUE_VOZ_MAX_MS = 8_000L
/** Tras callarse la voz, para que su eco no entre al micrófono. */
private const val ECO_CITA_MS = 300L
/**
 * Tiempo máximo repitiendo sin confirmación: pasado esto, la pantalla se cierra sola y el
 * recordatorio queda como "ya sonó" (visible y editable el resto del día; queda la notificación).
 */
private const val DURACION_MAXIMA_CITA_MS = 10L * 60 * 1000
/** La campanita de la notificación dura 1,6 s: la primera frase espera a que termine. */
private const val ESPERA_CAMPANITA_MS = 1_700L
private const val ID_CITA = "cita"
private const val TAG_CITA = "CitaActivity"

private enum class EstadoCita { Hablando, Escuchando, Esperando, Pausado }

/**
 * Aviso de una cita médica o vacuna, sin tono de alarma: la voz dice "Recuerda que hoy
 * tienes …", espera unos segundos escuchando y lo repite, hasta que la persona toque
 * ENTENDIDO o diga "ok", "gracias", "entiendo", "vale", "perfecto"…
 *
 * Android solo deja usar el micrófono con una pantalla visible: el bucle corre mientras
 * esta pantalla se ve y se retoma al volver a ella.
 */
class CitaActivity : ComponentActivity() {

    companion object {
        /** true mientras el aviso está en pantalla (CitaReceiver lo usa para su plan B). */
        @Volatile
        var visible = false
            private set
    }

    private val datos = mutableStateOf<Intent?>(null)
    private val estado = mutableStateOf(EstadoCita.Esperando)

    private lateinit var escucha: EscuchaVoz
    private lateinit var audio: AudioAnuncio
    private var voz: TextToSpeech? = null
    private val vozLista = CompletableDeferred<Boolean>()
    private var finVoz: CompletableDeferred<Unit>? = null
    private var bucle: Job? = null
    private var atendido = false
    private val inicioMs = System.currentTimeMillis()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mostrarSobreBloqueo()
        escucha = EscuchaVoz(this)
        audio = AudioAnuncio(applicationContext)
        prepararVoz()
        datos.value = intent
        setContent {
            UnsuspiroTheme {
                IconosBarrasSistema(oscuros = true)
                // Solo cambia el dibujo (PantallaAvisoRecordatorio.kt); la voz, la escucha y
                // "Entendido" (atender) siguen exactamente igual.
                PantallaAvisoRecordatorio(
                    motivo = FraseRecordatorio.segundaPersona(motivo(), Idioma.lengua()),
                    general = general(),
                    voz = when (estado.value) {
                        EstadoCita.Hablando -> VozAviso.Hablando
                        EstadoCita.Escuchando -> VozAviso.Escuchando
                        EstadoCita.Esperando, EstadoCita.Pausado -> VozAviso.Esperando
                    },
                    onEntendido = ::atender
                )
            }
        }
    }

    /** Otro recordatorio llegó con esta pantalla abierta: se muestra y se repite el nuevo. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        datos.value = intent
        atendido = false
        if (visible) iniciarBucle()
    }

    override fun onStart() {
        super.onStart()
        visible = true
        // Si el asistente ya lo estaba diciendo desde el receptor, aquí sigue la voz propia.
        AsistenteVoz.detener(applicationContext)
        if (!atendido) iniciarBucle()
    }

    override fun onStop() {
        visible = false
        bucle?.cancel()
        voz?.stop()
        escucha.liberar()
        audio.liberar()
        super.onStop()
    }

    override fun onDestroy() {
        bucle?.cancel()
        escucha.liberar()
        audio.liberar()
        voz?.run { stop(); shutdown() }
        voz = null
        super.onDestroy()
    }

    private fun idCita(): Long = datos.value?.getLongExtra(RecordatoriosCita.EXTRA_ID, -1L) ?: -1L

    private fun motivo(): String = datos.value?.getStringExtra(RecordatoriosCita.EXTRA_MOTIVO).orEmpty()

    private fun general(): Boolean = datos.value?.getBooleanExtra(RecordatoriosCita.EXTRA_GENERAL, false) ?: false

    /** Hora programada (la que dice la voz); si el aviso no la trae, se busca por id; null = hora actual. */
    private fun instanteCita(): Long? =
        datos.value?.getLongExtra(RecordatoriosCita.EXTRA_INSTANTE, -1L)?.takeIf { it > 0L }
            ?: RecordatoriosCita.buscar(applicationContext, idCita())?.instanteMs

    private fun prepararVoz() {
        var motor: TextToSpeech? = null
        motor = TextToSpeech(applicationContext) { status ->
            val m = motor
            if (m == null || status != TextToSpeech.SUCCESS || elegirVoz(m) == null) {
                vozLista.complete(false)
                return@TextToSpeech
            }
            m.setAudioAttributes(atributosVozAlarma())
            m.setSpeechRate(VELOCIDAD_VOZ)
            m.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { finVoz?.complete(Unit) }
                @Deprecated("Requerido por versiones antiguas")
                override fun onError(utteranceId: String?) { finVoz?.complete(Unit) }
                override fun onError(utteranceId: String?, errorCode: Int) { finVoz?.complete(Unit) }
            })
            vozLista.complete(true)
        }
        voz = motor
    }

    private fun micPermitido(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Dice el recordatorio una vez y espera a que termine. */
    private suspend fun decirRecordatorio() {
        val frase = RecordatoriosCita.fraseHablada(
            applicationContext, motivo(), instanteCita(), nombre = RecordatoriosCita.nombreParaVoz(applicationContext)
        )
        estado.value = EstadoCita.Hablando
        val lista = withTimeoutOrNull(ARRANQUE_VOZ_MAX_MS) { vozLista.await() } == true
        val m = voz
        if (lista && m != null) {
            val fin = CompletableDeferred<Unit>()
            finVoz = fin
            audio.preparar(subirVolumen = true)
            if (m.speak(frase, TextToSpeech.QUEUE_FLUSH, parametrosVozAlarma(), ID_CITA) == TextToSpeech.SUCCESS) {
                if (withTimeoutOrNull(ESPERA_VOZ_MAX_MS) { fin.await() } == null) m.stop()
                audio.liberar()
                return
            }
            audio.liberar()
        }
        // Sin voz propia: lo dice el servicio del asistente.
        if (AsistenteVoz.hablar(applicationContext, frase, repeticiones = 1, volumenMinimo = true)) {
            delay(300)
            if (withTimeoutOrNull(ESPERA_VOZ_MAX_MS) { AsistenteVoz.hablando.first { !it } } == null) {
                AsistenteVoz.detener(applicationContext)
            }
        }
    }

    /** Escucha durante la pausa. true si dijo "ok", "gracias", "entiendo"… */
    private suspend fun escucharConfirmacion(): Boolean {
        if (!micPermitido() || !escucha.disponible()) {
            estado.value = EstadoCita.Esperando
            delay(PAUSA_ENTRE_REPETICIONES_MS)
            return false
        }
        estado.value = EstadoCita.Escuchando
        delay(ECO_CITA_MS)
        return withTimeoutOrNull(PAUSA_ENTRE_REPETICIONES_MS) {
            while (isActive) {
                when (val r = escucha.escucharUnaVez(confirma = ComandoCitaVoz::algunaConfirma)) {
                    is ResultadoEscucha.Oido -> if (ComandoCitaVoz.algunaConfirma(r.alternativas)) return@withTimeoutOrNull true
                    ResultadoEscucha.SinPermiso -> { delay(PAUSA_ENTRE_REPETICIONES_MS); return@withTimeoutOrNull false }
                    is ResultadoEscucha.Fallo -> delay(400)
                }
            }
            false
        }.also { escucha.liberar() } == true
    }

    /** Recordatorio → pausa escuchando → recordatorio… hasta que se confirme. */
    private fun iniciarBucle() {
        bucle?.cancel()
        bucle = lifecycleScope.launch {
            delay((inicioMs + ESPERA_CAMPANITA_MS - System.currentTimeMillis()).coerceIn(0L, ESPERA_CAMPANITA_MS))
            while (isActive && !atendido && System.currentTimeMillis() - inicioMs < DURACION_MAXIMA_CITA_MS) {
                decirRecordatorio()
                if (atendido) break
                if (escucharConfirmacion()) {
                    atender()
                    break
                }
            }
            // Solo se llega aquí si se agotó el tiempo (si la pantalla se oculta, el bucle se
            // cancela antes y esto no corre).
            if (!atendido) {
                Log.i(TAG_CITA, "El recordatorio dejó de repetirse sin confirmar")
                estado.value = EstadoCita.Pausado
                cerrarSinConfirmar()
            }
        }
    }

    /**
     * Tiempo agotado sin confirmación: el recordatorio NO se borra, queda como "ya sonó" (sigue
     * en el Dashboard y el Calendario, editable, hasta la limpieza del día siguiente). Se quita
     * lo de mantener la pantalla encendida y se cierra el aviso. La voz y la escucha ya
     * terminaron con el bucle; onStop/onDestroy liberan lo demás como siempre.
     */
    private fun cerrarSinConfirmar() {
        val id = idCita()
        // Normalmente ya lo marcó CitaReceiver al sonar; si es así, no hace nada.
        if (id != -1L) RecordatoriosCita.marcarSonado(applicationContext, id)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setTurnScreenOn(false)
            setShowWhenLocked(false)
        } else {
            @Suppress("DEPRECATION")
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        finish()
    }

    /** Botón ENTENDIDO o confirmación por voz: se calla, se marca como atendido y se cierra. */
    private fun atender() {
        if (atendido) return
        atendido = true
        bucle?.cancel()
        voz?.stop()
        escucha.liberar()
        audio.liberar()
        AsistenteVoz.detener(applicationContext)
        val id = idCita()
        if (id != -1L) RecordatoriosCita.atender(applicationContext, id)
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
