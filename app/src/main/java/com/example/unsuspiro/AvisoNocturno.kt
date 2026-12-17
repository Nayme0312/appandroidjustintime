package com.example.unsuspiro

import android.Manifest
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Recordatorio nocturno (Ajustes): una notificación corta cada noche invitando a programar
 * las actividades de mañana. Opcional y apagado por defecto.
 *
 * @param minutoDelDia hora del aviso, en minutos desde la medianoche (0..1439).
 */
data class ConfigAvisoNocturno(
    val activo: Boolean = false,
    val minutoDelDia: Int = AvisoNocturno.MINUTO_POR_DEFECTO
)

/**
 * Totalmente aparte de las medicinas, las citas y el reloj parlante: sus propias
 * preferencias, su propio receptor ([AvisoNocturnoReceiver]), su propio PendingIntent y su
 * propio canal de notificación. Nunca cancela ni reemplaza otra alarma o aviso.
 *
 * A la hora exacta si la app tiene el permiso de alarmas exactas (el mismo que usan las
 * tomas): setExactAndAllowWhileIdle, que despierta el celular en reposo (Doze). Sin el
 * permiso, aproximada (setAndAllowWhileIdle): Android puede atrasarla varios minutos.
 * No usa setAlarmClock, para no ocupar el ícono de "próxima alarma" de las tomas.
 * Las funciones de cálculo son puras y se prueban en AvisoNocturnoTest.
 */
object AvisoNocturno {

    /** 8:30 p. m. */
    const val MINUTO_POR_DEFECTO = 20 * 60 + 30

    /** Si llega con más retraso que esto (celular apagado, Doze), ya no se muestra. */
    const val RETRASO_MAXIMO_MS = 2L * 60 * 60 * 1000

    private const val TAG = "AvisoNocturno"
    private const val PREFS = "aviso_nocturno"
    private const val K_ACTIVO = "activo"
    private const val K_MINUTO = "minuto_del_dia"
    /** Cuándo llegó un aviso cuyos íconos flotantes aún no se han visto. */
    private const val K_EFECTO_PENDIENTE = "efecto_pendiente_ms"
    const val ACCION_AVISO = "com.example.unsuspiro.action.AVISO_NOCTURNO"
    const val EXTRA_OBJETIVO = "objetivo_ms"
    /** La app se abrió tocando este aviso: se muestran los íconos flotantes ([EfectoNocturno]). */
    private const val EXTRA_EFECTO = "efecto_nocturno"
    private const val CODIGO = 0x4E4F4348 // "NOCH": código propio del PendingIntent
    /** Etiqueta + id fijos: no choca con las notificaciones de tomas ni de citas. */
    private const val TAG_NOTIF = "aviso_nocturno"
    private const val ID_NOTIF = 1
    /**
     * v3: importancia alta, necesaria para encender la pantalla. Android no deja subir la
     * importancia ni cambiar el sonido de un canal ya creado: por eso un ID nuevo, y se borran
     * los anteriores (solo eran de este aviso).
     */
    const val CANAL = "aviso_nocturno_v3"
    private val CANALES_ANTERIORES = listOf("aviso_nocturno_v1", "aviso_nocturno_v2")
    /** Con una medicina o cita tan próxima no se ocupa la pantalla (el aviso dura 20 s). */
    internal const val MARGEN_ALARMA_MS = 45_000L
    /** Verde de la marca (NeonVerde): tiñe el ícono pequeño y el nombre de la app en la barra. */
    private const val COLOR_MARCA = 0xFF3DD68C.toInt()
    /** Vibración corta y suave: dos toques (no la vibración larga de las tomas). */
    private val VIBRACION = longArrayOf(0, 120, 90, 120)

    // ---------- Cálculo (funciones puras) ----------

    /** Próximo aviso (epoch ms), estrictamente después de [ahoraMs]. null si está apagado. */
    fun proximo(config: ConfigAvisoNocturno, ahoraMs: Long): Long? {
        if (!config.activo) return null
        val minuto = config.minutoDelDia.coerceIn(0, 24 * 60 - 1)
        val c = Calendar.getInstance().apply {
            timeInMillis = ahoraMs
            set(Calendar.HOUR_OF_DAY, minuto / 60)
            set(Calendar.MINUTE, minuto % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (c.timeInMillis <= ahoraMs) c.add(Calendar.DAY_OF_MONTH, 1)
        return c.timeInMillis
    }

    /** ¿Se muestra el aviso programado para [objetivoMs]? Solo si sigue activo y no llegó muy tarde. */
    fun debeMostrar(config: ConfigAvisoNocturno, objetivoMs: Long, ahoraMs: Long): Boolean =
        config.activo && ahoraMs - objetivoMs in -RETRASO_MAXIMO_MS..RETRASO_MAXIMO_MS

    /** ¿Hay una alarma a punto de sonar? Las tomas, las pospuestas y las citas usan setAlarmClock. */
    internal fun alarmaCercana(proximaMs: Long?, ahoraMs: Long): Boolean =
        proximaMs != null && proximaMs - ahoraMs in 0..MARGEN_ALARMA_MS

    /** ¿El efecto de un aviso llegado en [llegoMs] (0 = ninguno) todavía tiene sentido? */
    internal fun efectoVigente(llegoMs: Long, ahoraMs: Long): Boolean =
        llegoMs > 0L && ahoraMs - llegoMs in 0..RETRASO_MAXIMO_MS

    // ---------- Preferencias ----------

    /** Almacenamiento de arranque: se puede reprogramar antes del primer desbloqueo. */
    private fun prefs(context: Context) = AlmacenArranque.prefs(context, PREFS)

    fun leer(context: Context): ConfigAvisoNocturno {
        val p = prefs(context)
        return ConfigAvisoNocturno(
            activo = p.getBoolean(K_ACTIVO, false),
            minutoDelDia = p.getInt(K_MINUTO, MINUTO_POR_DEFECTO).coerceIn(0, 24 * 60 - 1)
        )
    }

    /** Guarda y deja programado (o cancelado) el próximo aviso. */
    fun guardar(context: Context, config: ConfigAvisoNocturno) {
        prefs(context).edit()
            .putBoolean(K_ACTIVO, config.activo)
            .putInt(K_MINUTO, config.minutoDelDia.coerceIn(0, 24 * 60 - 1))
            .apply()
        programar(context, config)
        // Apagado: si el aviso de hoy sigue en la barra, se quita.
        if (!config.activo) {
            quitar(context)
            efectoVisto(context)
        }
    }

    /** Quita el aviso de la barra. */
    fun quitar(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(TAG_NOTIF, ID_NOTIF) }
    }

    // ---------- AlarmManager ----------

    private fun intentAviso(ctx: Context) = Intent(ctx, AvisoNocturnoReceiver::class.java).setAction(ACCION_AVISO)

    /** Programa el próximo aviso, o cancela el pendiente si está apagado. Nunca lanza. */
    fun programar(context: Context, config: ConfigAvisoNocturno = leer(context), ahoraMs: Long = System.currentTimeMillis()) {
        val ctx = context.applicationContext
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val instante = proximo(config, ahoraMs)
        try {
            if (instante == null) {
                PendingIntent.getBroadcast(ctx, CODIGO, intentAviso(ctx), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
                    ?.let { am.cancel(it); it.cancel() }
                return
            }
            val pi = PendingIntent.getBroadcast(
                ctx, CODIGO, intentAviso(ctx).putExtra(EXTRA_OBJETIVO, instante),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val exacta = AlarmScheduler.puedeProgramarExactas(ctx)
            try {
                if (exacta) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, instante, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, instante, pi)
            } catch (e: SecurityException) {
                // El permiso se retiró justo ahora: mejor aproximada que ninguna.
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, instante, pi)
            }
            Log.i(TAG, "Próximo aviso nocturno: ${java.util.Date(instante)} (${if (exacta) "exacta" else "aproximada"})")
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo programar el aviso nocturno", e)
        }
    }

    // ---------- Notificación ----------

    /**
     * Campanita propia (res/raw/aviso_nocturno_campanita.wav), distinta del tono de las tomas.
     * Por nombre: el canal guarda esta Uri y el número puede cambiar al actualizar la app.
     */
    private fun sonido(ctx: Context): Uri =
        Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${ctx.packageName}/raw/${ctx.resources.getResourceEntryName(R.raw.aviso_nocturno_campanita)}")

    private fun crearCanal(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        // Los canales viejos se quitan; los de tomas y citas no se tocan.
        CANALES_ANTERIORES.forEach { runCatching { nm.deleteNotificationChannel(it) } }
        // Importancia alta: puede encender la pantalla. El sonido sigue siendo el de una
        // notificación, no el volumen de alarma (eso es solo para las tomas).
        nm.createNotificationChannel(
            NotificationChannel(CANAL, ctx.getString(R.string.aviso_nocturno_canal_nombre), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    description = ctx.getString(R.string.aviso_nocturno_canal_descripcion)
                    // USAGE_NOTIFICATION_EVENT: volumen de notificaciones (respeta silencio y No molestar).
                    setSound(
                        sonido(ctx),
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    enableVibration(true)
                    vibrationPattern = VIBRACION
                    enableLights(true)
                    lightColor = COLOR_MARCA
                    setShowBadge(true)
                }
        )
    }

    private var iconoCache: Bitmap? = null

    /**
     * Imagen grande: el ícono de la app (el mismo de instalación) tal como se ve en el teléfono.
     * Se dibuja desde el ícono adaptativo; BitmapFactory no sabe leerlo. null si falla.
     */
    internal fun iconoGrande(ctx: Context): Bitmap? = iconoCache ?: runCatching {
        val tam = ctx.resources.getDimensionPixelSize(android.R.dimen.notification_large_icon_width).coerceAtLeast(96)
        ResourcesCompat.getDrawable(ctx.resources, R.mipmap.ic_launcher, ctx.theme)?.toBitmap(tam, tam)
    }.getOrNull()?.also { iconoCache = it }

    /**
     * ¿El aviso debe ocupar la pantalla? Solo apagada o bloqueada: si el celular se está usando
     * no se interrumpe. Nunca con una medicina o una cita en pantalla o a punto de sonar.
     */
    private fun conPantallaCompleta(ctx: Context): Boolean {
        if (AlarmaActivity.visible || CitaActivity.visible) return false
        val proxima = ctx.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
        if (alarmaCercana(proxima, System.currentTimeMillis())) return false
        val apagada = ctx.getSystemService(PowerManager::class.java)?.isInteractive == false
        val bloqueada = ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        return apagada || bloqueada
    }

    /** Publica el aviso. Devuelve true si pidió encender la pantalla con [AvisoNocturnoActivity]. */
    fun mostrar(context: Context): Boolean {
        val ctx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Aviso sin mostrar: falta el permiso de notificaciones")
            return false
        }
        crearCanal(ctx)
        val completa = conPantallaCompleta(ctx)
        // Tocarla abre la app en la pantalla de crear recordatorios ([abiertaDesdeAviso]).
        val abrir = PendingIntent.getActivity(
            ctx, CODIGO,
            Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_EFECTO, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val titulo = ctx.getString(R.string.aviso_nocturno_notif_titulo)
        val texto = ctx.getString(R.string.aviso_nocturno_notif_texto)
        val n = NotificationCompat.Builder(ctx, CANAL)
            // Silueta "Just in Time" (reloj + cápsula), teñida con el verde de la marca.
            .setSmallIcon(R.drawable.ic_notificacion_jit)
            .setLargeIcon(iconoGrande(ctx))
            .setColor(COLOR_MARCA)
            .setColorized(false)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().setBigContentTitle(titulo).bigText(texto))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            // Cuenta 1 en el numerito del ícono (launchers que muestran número, como Samsung o MIUI).
            .setNumber(1)
            .setBadgeIconType(NotificationCompat.BADGE_ICON_SMALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // Android 7 (en 8+ lo define el canal).
            .setSound(sonido(ctx))
            .setVibrate(VIBRACION)
            .setLights(COLOR_MARCA, 800, 2000)
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .apply {
                if (completa) setFullScreenIntent(
                    PendingIntent.getActivity(
                        ctx, CODIGO,
                        Intent(ctx, AvisoNocturnoActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    ),
                    true
                )
            }
            .build()
        return try {
            // Antes de publicar: la pantalla del aviso lo marca como visto al mostrarlo.
            prefs(ctx).edit().putLong(K_EFECTO_PENDIENTE, System.currentTimeMillis()).apply()
            NotificationManagerCompat.from(ctx).notify(TAG_NOTIF, ID_NOTIF, n)
            Log.i(TAG, "Aviso publicado (pantalla completa: $completa)")
            // Con la app abierta los íconos salen ya; si no, al abrirla ([efectoAlVolver]).
            EfectoNocturno.pedir()
            completa
        } catch (e: SecurityException) {
            // Permiso de notificaciones retirado: no hay nada más que hacer.
            false
        }
    }

    /** Los íconos flotantes ya se mostraron: no se repiten al volver a la app. */
    fun efectoVisto(context: Context) {
        prefs(context).edit().remove(K_EFECTO_PENDIENTE).apply()
    }

    /**
     * Al abrir o volver a la app por cualquier camino (ícono, Recientes, desbloquear): si llegó
     * un aviso hace poco y sus íconos no se han visto, se piden ahora. Una sola vez por aviso.
     */
    fun efectoAlVolver(context: Context) {
        val llego = prefs(context).getLong(K_EFECTO_PENDIENTE, 0L)
        if (llego == 0L) return
        if (leer(context).activo && efectoVigente(llego, System.currentTimeMillis())) EfectoNocturno.pedir()
        else efectoVisto(context)
    }

    /**
     * Se llama al crear MainActivity: pide el efecto si se abrió tocando este aviso y sigue
     * activo en Ajustes. Desde "Recientes" Android repite el mismo intent: ahí no se repite.
     */
    fun efectoAlAbrir(context: Context, intent: Intent?) {
        if (abiertaDesdeAviso(intent) && leer(context).activo) EfectoNocturno.pedir()
    }

    /** ¿La app se abrió tocando este aviso? Desde "Recientes" Android repite el intent: no cuenta. */
    fun abiertaDesdeAviso(intent: Intent?): Boolean =
        intent != null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 &&
            intent.getBooleanExtra(EXTRA_EFECTO, false)
}

/**
 * Recibe el aviso de cada noche: primero deja programado el de mañana (la cadena nunca se
 * rompe) y luego muestra la notificación, solo si hay una sesión iniciada.
 * No es exportado: solo la app puede enviarle intents.
 */
class AvisoNocturnoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AvisoNocturno.ACCION_AVISO) return
        val app = context.applicationContext
        val config = AvisoNocturno.leer(app)
        val ahora = System.currentTimeMillis()
        val objetivo = intent.getLongExtra(AvisoNocturno.EXTRA_OBJETIVO, ahora)
        AvisoNocturno.programar(app, config, maxOf(ahora, objetivo))
        if (!AvisoNocturno.debeMostrar(config, objetivo, ahora)) {
            Log.i("AvisoNocturno", "Aviso de ${java.util.Date(objetivo)} omitido (apagado o llegó tarde)")
            return
        }
        val pendiente = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // Con la sesión cerrada no se invita a programar nada.
                val conSesion = runCatching { AlmacenArranque.sesionActual(app).sesionIniciada }.getOrDefault(false)
                if (!conSesion) return@launch
                // Si el aviso anterior sigue en la barra, se quita ya: Android solo abre la pantalla
                // completa con una notificación nueva, no al actualizar una que ya estaba.
                AvisoNocturno.quitar(app)
                // A la misma hora puede sonar una medicina o una cita: se les da tiempo de ocupar
                // la pantalla para no taparlas (ver conPantallaCompleta).
                delay(ESPERA_ALARMAS_MS)
                if (!AvisoNocturno.mostrar(app)) return@launch
                // Plan B: algunas marcas (vivo, Xiaomi, Oppo…) no dejan abrir la pantalla completa.
                // Se enciende la pantalla para que se vea la notificación sobre el bloqueo.
                delay(ESPERA_PANTALLA_MS)
                if (!AvisoNocturnoActivity.visible) encenderPantalla(app)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // El aviso es un extra: un fallo aquí nunca debe cerrar la app.
                Log.w("AvisoNocturno", "No se pudo mostrar el aviso nocturno", e)
            } finally {
                pendiente.finish()
            }
        }
    }

    private fun encenderPantalla(app: Context) {
        val pm = app.getSystemService(PowerManager::class.java) ?: return
        if (pm.isInteractive) return
        Log.i("AvisoNocturno", "La pantalla completa no apareció: se enciende la pantalla")
        @Suppress("DEPRECATION")
        runCatching {
            pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "unsuspiro:pantalla_nocturno"
            ).acquire(PANTALLA_ENCENDIDA_MS)
        }
    }

    private companion object {
        const val ESPERA_ALARMAS_MS = 3_000L
        const val ESPERA_PANTALLA_MS = 2_000L
        const val PANTALLA_ENCENDIDA_MS = 6_000L
    }
}
