package com.example.unsuspiro

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Notificación de "Hora de tu medicina", pensada para adultos mayores. */
object Notificaciones {

    /** Cambiar el sufijo si se modifica el sonido o la vibración: Android no deja editar un canal ya creado. */
    const val CANAL_TOMAS = "tomas_medicina_v1"
    /** La misma toma, sin sonido: la pantalla de alarma ya maneja el tono (ver [silenciarToma]). */
    private const val CANAL_TOMAS_SILENCIO = "tomas_medicina_silencio_v1"

    const val ACCION_YA_LA_TOME = "com.example.unsuspiro.action.YA_LA_TOME"
    const val EXTRA_NOMBRE = "nombre"
    const val EXTRA_DOSIS = "dosis"
    /** Cuándo empezó a sonar esta vez (una toma pospuesta suena después de su hora). */
    const val EXTRA_SONO_MS = "sono_ms"

    /** Vibración fuerte y fácil de notar: tres pulsos largos. */
    private val VIBRACION = longArrayOf(0, 900, 400, 900, 400, 900)
    private const val COLOR_VERDE = 0xFF1F6B33.toInt()

    /** Sonido de alarma del teléfono (más audible que el de notificación). */
    private fun sonido(): Uri =
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

    fun crearCanales(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        // Nombre y descripción salen del idioma actual; volver a crear el canal los actualiza
        // si el teléfono cambia de idioma (sonido y vibración no cambian).
        val canal = NotificationChannel(
            CANAL_TOMAS, context.getString(R.string.alarma_canal_tomas_nombre), NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.alarma_canal_tomas_descripcion)
            enableVibration(true)
            vibrationPattern = VIBRACION
            // USAGE_ALARM: usa el volumen de alarma, que suele estar alto aunque el de
            // notificaciones esté bajo o en vibración.
            setSound(
                sonido(),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableLights(true)
            lightColor = COLOR_VERDE
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            setShowBadge(true)
        }
        nm.createNotificationChannel(canal)
        nm.createNotificationChannel(
            NotificationChannel(
                CANAL_TOMAS_SILENCIO, context.getString(R.string.alarma_canal_silencio_nombre), NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.alarma_canal_silencio_descripcion)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(true)
            }
        )
    }

    fun idNotificacion(medId: Long): Int = AlarmScheduler.codigo(medId)

    fun mostrarToma(context: Context, med: Medicamento, instanteMs: Long, sonoMs: Long = instanteMs) =
        publicar(context, med.id, med.nombre, med.dosis, instanteMs, conSonido = true, sonoMs = sonoMs)

    /**
     * Cambia la notificación de la toma por una igual pero muda. El tono de la notificación
     * suena una vez, lo reproduce Android y no se puede bajar ni pausar: si seguía sonando,
     * se oía encima del micrófono. Cancelarla lo corta al instante; se vuelve a publicar
     * sin sonido para que el botón "YA LA TOMÉ" siga en la barra. No hace nada si la
     * notificación ya no está (por ejemplo, se marcó desde otro lado).
     */
    fun silenciarToma(context: Context, medId: Long, nombre: String, dosis: String, instanteMs: Long) {
        val ctx = context.applicationContext
        val id = idNotificacion(medId)
        val activa = ctx.getSystemService(NotificationManager::class.java)
            ?.activeNotifications?.any { it.id == id } == true
        if (!activa) return
        NotificationManagerCompat.from(ctx).cancel(id)
        publicar(ctx, medId, nombre, dosis, instanteMs, conSonido = false)
    }

    private fun publicar(
        context: Context,
        medId: Long,
        nombre: String,
        dosis: String,
        instanteMs: Long,
        conSonido: Boolean,
        sonoMs: Long = instanteMs
    ) {
        val ctx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        crearCanales(ctx)

        val codigo = idNotificacion(medId)
        val datos = Uri.parse("unsuspiro://toma/${medId}/$instanteMs")

        // Pantalla completa: se enciende la pantalla y aparece sobre el bloqueo.
        val pantalla = PendingIntent.getActivity(
            ctx, codigo,
            Intent(ctx, AlarmaActivity::class.java)
                .setData(datos)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtras(medId, nombre, dosis, instanteMs)
                .putExtra(EXTRA_SONO_MS, sonoMs),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val yaLaTome = PendingIntent.getBroadcast(
            ctx, codigo,
            Intent(ctx, AlarmaReceiver::class.java)
                .setAction(ACCION_YA_LA_TOME)
                .setData(datos)
                .putExtras(medId, nombre, dosis, instanteMs),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hora = Agenda.formatearHora(minutoDelDia(instanteMs))
        val titulo = ctx.getString(R.string.alarma_notif_titulo)
        val detalle = buildString {
            append(nombre)
            if (dosis.isNotBlank()) append(" — ").append(dosis)
        }

        val n = NotificationCompat.Builder(ctx, if (conSonido) CANAL_TOMAS else CANAL_TOMAS_SILENCIO)
            .setSmallIcon(R.drawable.ic_notificacion_pildora)
            .setLargeIcon(iconoGrande(ctx))
            .setColor(COLOR_VERDE)
            .setContentTitle(titulo)
            .setContentText(detalle)
            .setSubText(hora)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(titulo)
                    .bigText(ctx.getString(R.string.alarma_notif_texto_largo, detalle, hora))
            )
            .setWhen(instanteMs)
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pantalla)
            .addAction(R.drawable.ic_notificacion_pildora, ctx.getString(R.string.alarma_notif_accion_ya_la_tome), yaLaTome)
            .setAutoCancel(true)
            .apply {
                if (conSonido) {
                    // Para Android 7 (en 8+ lo define el canal).
                    setPriority(NotificationCompat.PRIORITY_MAX)
                    setSound(sonido(), AudioManager.STREAM_ALARM)
                    setVibrate(VIBRACION)
                    setLights(COLOR_VERDE, 1000, 1000)
                    setFullScreenIntent(pantalla, true)
                } else {
                    // La pantalla de alarma ya está abierta: ni sonido ni pantalla completa otra vez.
                    setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    setSilent(true)
                }
            }
            .build()

        try {
            // Android solo lanza la pantalla completa con una notificación NUEVA. Si la toma
            // anterior de esta medicina seguía en la barra (no se marcó), la de ahora era una
            // simple actualización: no encendía la pantalla ni abría la alarma hasta desbloquear.
            // Solo al sonar: la versión muda de silenciarToma ya cancela antes por su cuenta.
            if (conSonido) NotificationManagerCompat.from(ctx).cancel(codigo)
            NotificationManagerCompat.from(ctx).notify(codigo, n)
        } catch (e: SecurityException) {
            // Permiso de notificaciones retirado: no hay nada más que hacer.
        }
    }

    /** Quita la notificación de la toma y calla la voz si estaba leyéndola. */
    fun cancelar(context: Context, medId: Long) {
        NotificationManagerCompat.from(context).cancel(idNotificacion(medId))
        AsistenteVoz.detener(context)
    }

    private fun Intent.putExtras(medId: Long, nombre: String, dosis: String, instanteMs: Long): Intent = this
        .putExtra(AlarmScheduler.EXTRA_MED_ID, medId)
        .putExtra(AlarmScheduler.EXTRA_INSTANTE, instanteMs)
        .putExtra(EXTRA_NOMBRE, nombre)
        .putExtra(EXTRA_DOSIS, dosis)

    private fun minutoDelDia(ms: Long): Int {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        return c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE)
    }

    private var iconoCache: Bitmap? = null

    /** La píldora de la app, reducida (el PNG original es grande para una notificación). */
    private fun iconoGrande(ctx: Context): Bitmap? = iconoCache ?: try {
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(ctx.resources, R.drawable.pildora, limites)
        var muestra = 1
        while (limites.outWidth / (muestra * 2) >= 256) muestra *= 2
        BitmapFactory.decodeResource(ctx.resources, R.drawable.pildora, BitmapFactory.Options().apply { inSampleSize = muestra })
            ?.also { iconoCache = it }
    } catch (e: Exception) {
        null
    }
}
