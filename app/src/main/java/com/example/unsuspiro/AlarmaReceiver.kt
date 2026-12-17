package com.example.unsuspiro

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Una alarma que llega con más retraso que esto (celular apagado, etc.) ya no se anuncia. */
internal const val RETRASO_MAXIMO_MS = 2L * 60 * 60 * 1000

/** Tiempo que se le da a la pantalla completa para aparecer antes de encender la pantalla a mano. */
private const val ESPERA_PANTALLA_COMPLETA_MS = 1500L
private const val PANTALLA_ENCENDIDA_MS = 30_000L

private const val TAG_RECEPTOR = "AlarmaReceiver"

/** Último recurso: un error sin atrapar en un receptor nunca debe cerrar el proceso. */
internal val manejadorErrores = CoroutineExceptionHandler { _, e ->
    Log.e(TAG_RECEPTOR, "Error no controlado en un receptor de alarmas", e)
}

/** Tope del candado del procesador de un receptor: se suelta antes al terminar (ver [mantenerDespierto]). */
private const val CPU_DESPIERTA_MAX_MS = 60_000L

/**
 * Candado breve del procesador (PARTIAL_WAKE_LOCK) mientras el receptor lee los datos, publica
 * la notificación y enciende la pantalla. Con la pantalla apagada, algunas marcas (vivo,
 * Xiaomi…) dejan dormir el procesador en cuanto vuelve onReceive, aunque se use goAsync, y el
 * aviso salía al desbloquear. Se suelta en el finally del receptor; el tope es por seguridad.
 */
internal fun mantenerDespierto(context: Context, etiqueta: String): PowerManager.WakeLock? =
    runCatching {
        context.getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "unsuspiro:$etiqueta")
            ?.apply {
                setReferenceCounted(false)
                acquire(CPU_DESPIERTA_MAX_MS)
            }
    }.getOrNull()

internal fun PowerManager.WakeLock?.soltar() {
    runCatching { if (this?.isHeld == true) release() }
}

/** Ejecuta un paso del receptor; si falla se registra y se sigue con el siguiente. */
internal suspend inline fun paso(nombre: String, bloque: () -> Unit) {
    try {
        bloque()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG_RECEPTOR, "Falló el paso '$nombre'", e)
    }
}

/**
 * Recibe las alarmas de [AlarmScheduler] y el botón "YA LA TOMÉ" de la notificación.
 * No es exportado: solo la propia app puede enviarle intents.
 */
class AlarmaReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        // Antes de goAsync y de cualquier lectura: el procesador no se duerme hasta el finally.
        val despierto = mantenerDespierto(app, "alarma_toma")
        val pendiente = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO + manejadorErrores).launch {
            try {
                // Cada paso va aislado: si uno falla (por ejemplo, una escritura de DataStore
                // en segundo plano) el proceso no se cae y la siguiente alarma SIEMPRE se agenda.
                // Antes, cualquier excepción cerraba la app aquí y la cadena de alarmas se
                // cortaba hasta que alguien la abriera.
                // Antes del primer desbloqueo tras reiniciar se usa la copia de arranque.
                paso("sincronizar") { AlmacenArranque.sincronizarPendientes(app) }
                val medId = intent.getLongExtra(AlarmScheduler.EXTRA_MED_ID, -1L)
                val instante = intent.getLongExtra(AlarmScheduler.EXTRA_INSTANTE, -1L)

                paso("accion") { when (intent.action) {
                    AlarmScheduler.ACCION_TOMA -> {
                        val s = AlmacenArranque.sesionActual(app)
                        val med = s.medicamentos.firstOrNull { it.id == medId }
                        // Solo se anuncia si la toma sigue siendo válida: la medicina existe,
                        // ese horario no cambió en una edición y no se marcó ya como tomada.
                        // Con la suscripción vencida o bloqueada (30 días sin conexión) no suena
                        // nada: el reprogramar de abajo cancela todas las alarmas.
                        val permitida = ReglaSuscripcion.alarmasPermitidas(
                            ReglaSuscripcion.accesoEfectivo(s, System.currentTimeMillis(), ModoPruebas.activo)
                        )
                        val vigente = permitida && med != null &&
                            Agenda.siguienteDe(med, instante - 1, s.tomadas)?.instanteMs == instante &&
                            System.currentTimeMillis() - instante < RETRASO_MAXIMO_MS
                        if (vigente) {
                            Notificaciones.mostrarToma(app, med!!, instante)
                            // La voz arranca junto con la notificación, en un servicio aparte,
                            // sin abrir la app ni interrumpir lo que se esté usando.
                            if (s.vozActiva) {
                                // Un solo anuncio con todas las medicinas de esta hora.
                                val nombres = s.medicamentos
                                    .filter { Agenda.siguienteDe(it, instante - 1, s.tomadas)?.instanteMs == instante }
                                    .map { it.nombre }
                                    .ifEmpty { listOf(med.nombre) }
                                AsistenteVoz.anunciarToma(app, instante, MensajeVoz.mensajeAlarma(nombres, Idioma.lengua()))
                            }
                            encenderPantallaSiHaceFalta(app)
                        }
                    }

                    // Dijo "ya voy" hace 2 minutos: suena otra vez la MISMA toma.
                    AlarmScheduler.ACCION_POSPUESTA -> {
                        val s = AlmacenArranque.sesionActual(app)
                        val med = s.medicamentos.firstOrNull { it.id == medId }
                        val ahora = System.currentTimeMillis()
                        val permitida = ReglaSuscripcion.alarmasPermitidas(
                            ReglaSuscripcion.accesoEfectivo(s, ahora, ModoPruebas.activo)
                        )
                        // Primero se retira: el reprogramar de abajo no debe volver a armarla.
                        val disparoMs = AlarmScheduler.tomarPospuesta(app, medId, instante)
                        if (disparoMs != null && permitida && med != null &&
                            AlarmScheduler.pospuestaVigente(med, instante, s.tomadas, ahora)
                        ) {
                            Notificaciones.mostrarToma(app, med, instante, sonoMs = ahora)
                            if (s.vozActiva) {
                                // Un solo anuncio con todas las medicinas pospuestas juntas. Se
                                // identifica por la hora de sonar: la de la toma ya se anunció.
                                val nombres = AlarmScheduler.medsDeLaHora(s.medicamentos, s.tomadas, instante)
                                    .map { it.nombre }
                                    .ifEmpty { listOf(med.nombre) }
                                AsistenteVoz.anunciarToma(app, disparoMs, MensajeVoz.mensajeAlarma(nombres, Idioma.lengua()))
                            }
                            encenderPantallaSiHaceFalta(app)
                        }
                    }

                    Notificaciones.ACCION_YA_LA_TOME -> {
                        if (medId != -1L && instante != -1L) AlmacenArranque.marcarTomada(app, "$medId@$instante")
                        Notificaciones.cancelar(app, medId)
                    }
                } }

                // Registra en el historial las tomas anteriores que quedaron sin marcar.
                paso("historial") { if (AlmacenArranque.desbloqueado(app)) SessionManager(app).revisarHistorial() }
                // Agenda la siguiente toma (o confirma las alarmas si nada cambió).
                paso("reprogramar") { AlarmScheduler.reprogramar(app, AlmacenArranque.sesionActual(app)) }
                // Reloj parlante: cada alarma de medicina también repara su cadena. Va al final y
                // aislado: si falla, las medicinas ya quedaron programadas.
                paso("reloj") { RelojParlante.programar(app) }
            } finally {
                pendiente.finish()
                despierto.soltar()
            }
        }
    }

    /**
     * Plan B si la alarma a pantalla completa no aparece: Android 14+ sin ese permiso, o
     * marcas (Xiaomi, Huawei, Oppo…) que la bloquean. Se enciende la pantalla para que se
     * vea la notificación sobre el bloqueo. Se espera un momento antes: si se encendiera
     * enseguida, en un celular sin bloqueo Android mostraría un aviso pequeño en vez de la
     * pantalla completa. Algunas versiones nuevas de Android ignoran este pedido; ahí la
     * solución es el permiso de pantalla completa que pide la app.
     */
    private suspend fun encenderPantallaSiHaceFalta(app: Context) {
        delay(ESPERA_PANTALLA_COMPLETA_MS)
        if (AlarmaActivity.visible) return
        val pm = app.getSystemService(PowerManager::class.java) ?: return
        if (pm.isInteractive) return // la pantalla ya está encendida
        @Suppress("DEPRECATION")
        runCatching {
            pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                    PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE,
                "unsuspiro:pantalla_alarma"
            ).acquire(PANTALLA_ENCENDIDA_MS)
        }
    }
}

/**
 * Vuelve a programar las alarmas cuando Android las borra o quedan desfasadas:
 * reinicio del celular, actualización de la app, cambio de hora o zona horaria,
 * y cuando el usuario concede el permiso de alarmas exactas.
 *
 * Reinicio en dos pasos:
 * - LOCKED_BOOT_COMPLETED: el teléfono encendió pero nadie lo ha desbloqueado. Se
 *   reprograma con la copia de arranque (DataStore aún no se puede leer).
 * - BOOT_COMPLETED: primer desbloqueo. Se pasa a DataStore lo marcado mientras estaba
 *   bloqueado y se reprograma con los datos reales.
 */
class ReprogramarAlarmasReceiver : BroadcastReceiver() {

    private val accionesValidas = setOf(
        Intent.ACTION_LOCKED_BOOT_COMPLETED,
        Intent.ACTION_BOOT_COMPLETED,
        Intent.ACTION_MY_PACKAGE_REPLACED,
        Intent.ACTION_TIME_CHANGED,
        Intent.ACTION_TIMEZONE_CHANGED,
        AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        "android.intent.action.QUICKBOOT_POWERON" // algunos fabricantes (Xiaomi, HTC)
    )

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in accionesValidas) return
        val app = context.applicationContext
        val pendiente = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO + manejadorErrores).launch {
            try {
                paso("sincronizar") { AlmacenArranque.sincronizarPendientes(app) }
                paso("reprogramar") { AlarmScheduler.reprogramar(app, AlmacenArranque.sesionActual(app)) }
                // Reloj parlante: aparte, para que un fallo de las medicinas no lo deje sin
                // programar (y al revés).
                paso("reloj") { RelojParlante.programar(app) }
                // Recordatorios de citas y vacunas: su propia lista, aparte de las medicinas.
                paso("citas") { RecordatoriosCita.reprogramar(app) }
                // Recordatorio nocturno (Ajustes): aparte de todo lo anterior.
                paso("nocturno") { AvisoNocturno.programar(app) }
            } finally {
                pendiente.finish()
            }
        }
    }
}
