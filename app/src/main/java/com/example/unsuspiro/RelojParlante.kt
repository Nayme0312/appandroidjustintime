package com.example.unsuspiro

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Calendar
import kotlin.math.ceil

/**
 * Reloj parlante (accesibilidad, Ajustes): dice la hora en punto ("Son las ocho en punto
 * de la mañana") cada hora, solo dentro del rango elegido y solo si está activado.
 *
 * @param inicioHora primera hora que se anuncia (0..23).
 * @param finHora última hora que se anuncia (0..23), incluida. Si es menor que [inicioHora]
 *   el rango cruza la medianoche (ej. 22 → 6).
 */
data class ConfigReloj(
    val activo: Boolean = false,
    val inicioHora: Int = RelojParlante.INICIO_POR_DEFECTO,
    val finHora: Int = RelojParlante.FIN_POR_DEFECTO
)

/**
 * Lógica del reloj parlante. Las funciones de cálculo son puras (se prueban en
 * RelojParlanteTest); [programar] y [guardar] usan AlarmManager y preferencias.
 *
 * Usa AlarmManager (no WorkManager): WorkManager no garantiza la hora exacta y el anuncio
 * debe sonar en punto. Es independiente de las alarmas de medicinas: tiene su propio
 * PendingIntent y su propio receptor, así nunca cancela ni reemplaza una toma.
 */
object RelojParlante {

    const val INICIO_POR_DEFECTO = 6   // 6:00 AM
    const val FIN_POR_DEFECTO = 20     // 8:00 PM

    /** Si el anuncio llega con más retraso que esto (Doze, celular apagado), ya no se dice. */
    const val RETRASO_MAXIMO_MS = 5L * 60 * 1000

    private const val TAG = "RelojParlante"
    private const val PREFS = "reloj_parlante"
    private const val K_ACTIVO = "activo"
    private const val K_INICIO = "inicio_hora"
    private const val K_FIN = "fin_hora"
    const val ACCION_ANUNCIO = "com.example.unsuspiro.action.RELOJ_PARLANTE"
    /** Alarma vigilante: no habla, solo vuelve a programar la cadena si se perdió. */
    const val ACCION_VIGILANTE = "com.example.unsuspiro.action.RELOJ_VIGILANTE"
    const val EXTRA_OBJETIVO = "objetivo_ms"
    private const val CODIGO = 0x52454C4F // "RELO": no choca con los códigos de las medicinas
    private const val CODIGO_VIGILANTE = 0x52454C56 // "RELV"

    /**
     * La vigilante se corre otra vez cada vez que se programa el reloj: mientras la cadena
     * funciona (cada hora) nunca llega a sonar. Solo dispara si pasaron 3 h sin programar.
     */
    const val INTERVALO_VIGILANTE_MS = 3L * 60 * 60 * 1000

    // ---------- Cálculo (funciones puras) ----------

    /** ¿Se anuncia la [hora] (0..23)? Rango incluido en ambos extremos; admite cruzar medianoche. */
    fun enRango(hora: Int, inicio: Int, fin: Int): Boolean {
        val h = hora.mod(24)
        val i = inicio.mod(24)
        val f = fin.mod(24)
        return if (i <= f) h in i..f else h >= i || h <= f
    }

    /**
     * Instante (epoch ms) del próximo anuncio: la siguiente hora EN PUNTO, estrictamente
     * posterior a [ahoraMs], cuya hora está en el rango. null si está desactivado.
     */
    fun proximoAnuncio(config: ConfigReloj, ahoraMs: Long): Long? {
        if (!config.activo) return null
        val c = Calendar.getInstance().apply {
            timeInMillis = ahoraMs
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        // 25 pasos: cubre un día completo aunque haya cambio de horario (día de 23/25 h).
        repeat(25) {
            c.add(Calendar.HOUR_OF_DAY, 1)
            if (c.timeInMillis > ahoraMs && enRango(c.get(Calendar.HOUR_OF_DAY), config.inicioHora, config.finHora)) {
                return c.timeInMillis
            }
        }
        return null
    }

    /**
     * ¿Se debe hablar ahora el anuncio programado para [objetivoMs]? Solo si sigue activo,
     * su hora sigue en el rango (el usuario pudo cambiarlo) y no llegó demasiado tarde.
     */
    fun debeAnunciar(config: ConfigReloj, objetivoMs: Long, ahoraMs: Long): Boolean {
        if (!config.activo) return false
        if (ahoraMs - objetivoMs > RETRASO_MAXIMO_MS || objetivoMs - ahoraMs > RETRASO_MAXIMO_MS) return false
        val hora = Calendar.getInstance().apply { timeInMillis = objetivoMs }.get(Calendar.HOUR_OF_DAY)
        return enRango(hora, config.inicioHora, config.finHora)
    }

    /**
     * Para el registro: por qué NO se dice la hora de [objetivoMs], o null si sí se dice.
     * Equivale a `debeAnunciar(...) && !alarmaEnPantalla`.
     */
    fun motivoOmision(config: ConfigReloj, objetivoMs: Long, ahoraMs: Long, alarmaEnPantalla: Boolean): String? = when {
        !config.activo -> "reloj desactivado"
        ahoraMs - objetivoMs > RETRASO_MAXIMO_MS -> "llegó tarde (${(ahoraMs - objetivoMs) / 1000} s)"
        objetivoMs - ahoraMs > RETRASO_MAXIMO_MS -> "llegó antes de tiempo (${(objetivoMs - ahoraMs) / 1000} s)"
        !debeAnunciar(config, objetivoMs, ahoraMs) -> "fuera del rango de horas"
        alarmaEnPantalla -> "alarma de medicina en pantalla"
        else -> null
    }

    /** Volumen mínimo del canal de ALARMA mientras se dice la hora (fracción del máximo). */
    const val VOLUMEN_MINIMO_FRACCION = 0.5f

    /**
     * Volumen de ALARMA con el que se dice la hora: el actual si ya es audible; si está más
     * bajo (o en 0), sube al [VOLUMEN_MINIMO_FRACCION] del máximo. Nunca lo baja.
     */
    fun volumenAudible(actual: Int, maximo: Int, fraccion: Float = VOLUMEN_MINIMO_FRACCION): Int {
        if (maximo <= 0) return actual
        val minimo = ceil(maximo * fraccion.coerceIn(0f, 1f)).toInt().coerceIn(1, maximo)
        return actual.coerceIn(0, maximo).coerceAtLeast(minimo)
    }

    /** Lo que Ajustes debe pedir para que la hora suene en punto con la pantalla apagada. */
    enum class Aviso { PermisoExacto }

    /** Función pura: avisos pendientes, en el orden en que se muestran. Nada si está apagado. */
    fun avisos(activo: Boolean, exactasPermitidas: Boolean): List<Aviso> {
        if (!activo) return emptyList()
        return buildList {
            if (!exactasPermitidas) add(Aviso.PermisoExacto)
        }
    }

    /** "Son las ocho en punto de la mañana" / "It's eight o'clock in the morning" / "São oito horas da manhã". */
    fun mensaje(hora: Int, ingles: Boolean = false): String = mensaje(hora, Lengua.de(ingles))

    fun mensaje(hora: Int, lengua: Lengua): String =
        MensajeVoz.fraseHora(hora.mod(24) * 60, lengua) + "."

    // ---------- Preferencias ----------

    /** Almacenamiento de arranque: se puede leer y reprogramar antes del primer desbloqueo. */
    private fun prefs(context: Context) = AlmacenArranque.prefs(context, PREFS)

    fun leer(context: Context): ConfigReloj {
        val p = prefs(context)
        return ConfigReloj(
            activo = p.getBoolean(K_ACTIVO, false),
            inicioHora = p.getInt(K_INICIO, INICIO_POR_DEFECTO).coerceIn(0, 23),
            finHora = p.getInt(K_FIN, FIN_POR_DEFECTO).coerceIn(0, 23)
        )
    }

    /** Guarda la configuración y deja programado (o cancelado) el próximo anuncio. */
    fun guardar(context: Context, config: ConfigReloj) {
        prefs(context).edit()
            .putBoolean(K_ACTIVO, config.activo)
            .putInt(K_INICIO, config.inicioHora.coerceIn(0, 23))
            .putInt(K_FIN, config.finHora.coerceIn(0, 23))
            .apply()
        programar(context, config)
    }

    // ---------- AlarmManager ----------

    private fun intentAnuncio(ctx: Context) = Intent(ctx, RelojParlanteReceiver::class.java)
        .setAction(ACCION_ANUNCIO)

    private fun intentVigilante(ctx: Context) = Intent(ctx, RelojParlanteReceiver::class.java)
        .setAction(ACCION_VIGILANTE)

    /**
     * Agenda (o cancela) la vigilante. Inexacta y SIN despertar el celular: si está en reposo
     * se entrega cuando despierte, sin gastar batería. Nunca lanza.
     */
    private fun programarVigilante(ctx: Context, am: AlarmManager, activa: Boolean) {
        try {
            if (!activa) {
                PendingIntent.getBroadcast(ctx, CODIGO_VIGILANTE, intentVigilante(ctx), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
                    ?.let { am.cancel(it); it.cancel() }
                return
            }
            val pi = PendingIntent.getBroadcast(
                ctx, CODIGO_VIGILANTE, intentVigilante(ctx),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + INTERVALO_VIGILANTE_MS, pi)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo programar la vigilante del reloj", e)
        }
    }

    /** Cómo se agenda el próximo anuncio. */
    enum class TipoAlarma {
        /** setExactAndAllowWhileIdle: en punto, aunque el celular esté en reposo (Doze) o bloqueado. */
        EXACTA,
        /** Sin el permiso de alarmas exactas: Android puede retrasarla y callar la voz. */
        APROXIMADA
    }

    /** Qué alarma programar: instante RTC (en punto) y tipo. */
    data class PlanAlarma(val instanteMs: Long, val tipo: TipoAlarma)

    /**
     * Función pura: la alarma que debe quedar programada. null = desactivado (se cancela).
     * Siempre en punto (minuto, segundo y milisegundo en 0) y dentro del rango.
     */
    fun planificar(config: ConfigReloj, ahoraMs: Long, exactasPermitidas: Boolean): PlanAlarma? {
        val instante = proximoAnuncio(config, ahoraMs) ?: return null
        return PlanAlarma(instante, if (exactasPermitidas) TipoAlarma.EXACTA else TipoAlarma.APROXIMADA)
    }

    /**
     * true si el reloj está activo pero falta el permiso de alarmas exactas: con la pantalla
     * apagada no sonaría en punto (y Android puede no dejar hablar a la voz). Ajustes lo avisa.
     */
    fun faltaPermisoExacto(context: Context, config: ConfigReloj = leer(context)): Boolean =
        config.activo && !AlarmScheduler.puedeProgramarExactas(context)

    /** Programa el próximo anuncio, o cancela el pendiente si está desactivado. Nunca lanza. */
    fun programar(context: Context, config: ConfigReloj = leer(context), ahoraMs: Long = System.currentTimeMillis()) {
        val ctx = context.applicationContext
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val plan = planificar(config, ahoraMs, AlarmScheduler.puedeProgramarExactas(ctx))
        // La vigilante va primero y aparte: si lo de abajo falla, igual queda quien repare la cadena.
        programarVigilante(ctx, am, activa = plan != null)
        if (plan == null) {
            PendingIntent.getBroadcast(ctx, CODIGO, intentAnuncio(ctx), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
                ?.let { am.cancel(it); it.cancel() }
            return
        }
        val pi = PendingIntent.getBroadcast(
            ctx, CODIGO, intentAnuncio(ctx).putExtra(EXTRA_OBJETIVO, plan.instanteMs),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            when (plan.tipo) {
                // RTC_WAKEUP + setExactAndAllowWhileIdle: despierta el celular en reposo profundo
                // (Doze) o bloqueado, a la hora EXACTA. Además, una alarma exacta le permite a la
                // app arrancar el servicio de voz desde segundo plano. No se usa setAlarmClock
                // para no ocupar el ícono de "próxima alarma" de las tomas de medicinas.
                TipoAlarma.EXACTA -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, plan.instanteMs, pi)
                TipoAlarma.APROXIMADA -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, plan.instanteMs, pi)
            }
            Log.i(TAG, "Próximo anuncio: ${java.util.Date(plan.instanteMs)} (${plan.tipo})")
        } catch (e: SecurityException) {
            // El permiso se retiró justo ahora: mejor aproximada que ninguna.
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, plan.instanteMs, pi) }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo programar el reloj parlante", e)
        }
    }
}

/**
 * Recibe el anuncio de cada hora: primero deja programado el siguiente (así la cadena nunca
 * se rompe) y luego dice la hora. No es exportado: solo la app puede enviarle intents.
 */
class RelojParlanteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (intent.action == RelojParlante.ACCION_VIGILANTE) {
            // La cadena llevaba 3 h sin programarse: se repara (y la vigilante se corre otra vez).
            Log.w("RelojParlante", "Vigilante: la cadena del reloj se vuelve a programar")
            RelojParlante.programar(app)
            return
        }
        if (intent.action != RelojParlante.ACCION_ANUNCIO) return
        val config = RelojParlante.leer(app)
        val ahora = System.currentTimeMillis()
        val objetivo = intent.getLongExtra(RelojParlante.EXTRA_OBJETIVO, ahora)
        // 1) La alarma de la próxima hora, antes que nada.
        RelojParlante.programar(app, config, maxOf(ahora, objetivo))

        // Con la alarma de una medicina en pantalla no se habla: el micrófono escucha "ya me la tomé".
        val motivo = RelojParlante.motivoOmision(config, objetivo, ahora, AlarmaActivity.visible)
        if (motivo != null) {
            Log.i("RelojParlante", "Anuncio de ${java.util.Date(objetivo)} omitido: $motivo")
            return
        }
        val hora = Calendar.getInstance().apply { timeInMillis = objetivo }.get(Calendar.HOUR_OF_DAY)
        val texto = RelojParlante.mensaje(hora, Idioma.lengua())
        // 2) Servicio corto en primer plano: toma su WakeLock, pide el enfoque de audio, sube el
        //    volumen de ALARMA si está muy bajo y habla por ese canal (suena con la pantalla
        //    apagada, bloqueado y en modo Silencio).
        if (AsistenteVoz.hablar(app, texto, repeticiones = 1, volumenMinimo = true)) {
            Log.i("RelojParlante", "Anuncio de las $hora h por el servicio de voz")
            return
        }
        // 3) Android no dejó arrancar el servicio (sin permiso de alarmas exactas o app con
        //    batería restringida): se habla aquí mismo, alargando la vida del receptor.
        Log.w("RelojParlante", "Sin servicio de voz: se habla desde el receptor")
        val pendiente = goAsync()
        VozSinServicio.decir(app, texto) { runCatching { pendiente.finish() } }
    }
}

/**
 * Plan B del reloj parlante cuando no se puede arrancar [AsistenteVoz]: habla con un
 * TextToSpeech propio dentro del receptor ([BroadcastReceiver.goAsync]), con WakeLock,
 * enfoque de audio y volumen audible. Se corta solo a los [LIMITE_MS] (antes del límite
 * que Android da a un receptor en segundo plano).
 */
internal object VozSinServicio {
    private const val LIMITE_MS = 25_000L

    fun decir(context: Context, texto: String, alTerminar: () -> Unit) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val wl = app.getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "unsuspiro:reloj")
            ?.apply { setReferenceCounted(false); acquire(LIMITE_MS + 5_000) }
        val audio = AudioAnuncio(app)
        var tts: TextToSpeech? = null
        var cerrado = false
        fun cerrar() {
            if (cerrado) return
            cerrado = true
            main.removeCallbacksAndMessages(null)
            tts?.run { runCatching { stop(); shutdown() } }
            tts = null
            audio.liberar()
            wl?.takeIf { it.isHeld }?.let { runCatching { it.release() } }
            alTerminar()
        }
        main.postDelayed({
            if (!cerrado) Log.w("RelojParlante", "Plan B: la voz no terminó en $LIMITE_MS ms, se corta")
            cerrar()
        }, LIMITE_MS)
        try {
            tts = TextToSpeech(app) { status ->
                main.post {
                    val motor = tts
                    if (cerrado || motor == null) return@post
                    if (status != TextToSpeech.SUCCESS || elegirVoz(motor) == null) {
                        cerrar()
                        return@post
                    }
                    motor.setAudioAttributes(atributosVozAlarma())
                    motor.setSpeechRate(VELOCIDAD_VOZ)
                    motor.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) { main.post { cerrar() } }
                        @Deprecated("Requerido por versiones antiguas")
                        override fun onError(utteranceId: String?) { main.post { cerrar() } }
                    })
                    audio.preparar(subirVolumen = true)
                    val r = motor.speak(texto, TextToSpeech.QUEUE_FLUSH, parametrosVozAlarma(), "reloj")
                    if (r != TextToSpeech.SUCCESS) cerrar()
                }
            }
        } catch (e: Exception) {
            Log.w("RelojParlante", "No se pudo crear TextToSpeech", e)
            cerrar()
        }
    }
}

/**
 * Audio de un anuncio: pide el enfoque (pausa la música u otras apps mientras habla) y, si
 * se pide, sube el volumen de ALARMA a uno audible ([RelojParlante.volumenAudible]). [liberar]
 * suelta el enfoque y deja el volumen como estaba.
 */
internal class AudioAnuncio(context: Context) {
    private val am = context.getSystemService(AudioManager::class.java)
    private var foco: AudioFocusRequest? = null
    private var conFoco = false
    private var volumenAnterior: Int? = null

    fun preparar(subirVolumen: Boolean) {
        val am = am ?: return
        if (subirVolumen && volumenAnterior == null) runCatching {
            val actual = am.getStreamVolume(AudioManager.STREAM_ALARM)
            val nuevo = RelojParlante.volumenAudible(actual, am.getStreamMaxVolume(AudioManager.STREAM_ALARM))
            if (nuevo != actual) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, nuevo, 0)
                volumenAnterior = actual
            }
        }
        if (conFoco) return
        conFoco = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(atributosVozAlarma())
                .build()
            foco = req
            runCatching { am.requestAudioFocus(req) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) }
        }
    }

    fun liberar() {
        val am = am ?: return
        volumenAnterior?.let { runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) } }
        volumenAnterior = null
        if (!conFoco) return
        conFoco = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            foco?.let { runCatching { am.abandonAudioFocusRequest(it) } }
            foco = null
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.abandonAudioFocus(null) }
        }
    }
}
