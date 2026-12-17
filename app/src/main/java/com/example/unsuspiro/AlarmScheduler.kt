package com.example.unsuspiro

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

/**
 * Programa una alarma exacta por medicina: la de su siguiente toma.
 *
 * - Solo se programa la siguiente toma de cada medicina. Cuando suena, [AlarmaReceiver]
 *   muestra la notificación y vuelve a llamar a [reprogramar], que agenda la que sigue.
 * - [reprogramar] es idempotente: se llama con la lista completa cada vez que cambia algo
 *   (agregar, editar, eliminar, marcar como tomada, reinicio del celular, cambio de hora)
 *   y deja exactamente las alarmas que corresponden, sin duplicados.
 * - Una toma marcada como "Ya la tomé" antes de su hora ya no suena.
 */
object AlarmScheduler {

    const val ACCION_TOMA = "com.example.unsuspiro.action.ALARMA_TOMA"
    const val EXTRA_MED_ID = "med_id"
    const val EXTRA_INSTANTE = "instante_ms"

    /** Alarma repetida tras decir "ya voy". Va aparte de la de la siguiente toma. */
    const val ACCION_POSPUESTA = "com.example.unsuspiro.action.ALARMA_POSPUESTA"
    const val POSPONER_MS = 2L * 60 * 1000

    private const val PREFS = "alarmas_programadas"
    private const val KEY_IDS = "ids"
    /** Pospuestas activas: id de la medicina → "instanteDeLaToma:horaDeSonar". */
    private const val PREFS_POSPUESTAS = "alarmas_pospuestas"

    /** En Android 12+ las alarmas exactas requieren permiso; antes siempre se podía. */
    fun puedeProgramarExactas(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    /**
     * La toma que debe sonar para cada medicina (función pura, se prueba en AlarmasTest).
     * Con la suscripción vencida o bloqueada sin conexión ([ReglaSuscripcion.alarmasPermitidas])
     * no se programa ninguna.
     */
    fun tomasAProgramar(
        meds: List<Medicamento>,
        tomadas: Set<String>,
        ahoraMs: Long,
        acceso: AccesoPremium = AccesoPremium.COMPLETO
    ): List<Toma> =
        if (!ReglaSuscripcion.alarmasPermitidas(acceso)) emptyList()
        else meds.mapNotNull { Agenda.siguienteDe(it, ahoraMs, tomadas) }

    /** Reprograma según la sesión completa, aplicando la regla de suscripción. */
    fun reprogramar(context: Context, s: Sesion, ahoraMs: Long = System.currentTimeMillis()) =
        reprogramar(
            context, s.medicamentos, s.tomadas,
            ReglaSuscripcion.accesoEfectivo(s, ahoraMs, ModoPruebas.activo), ahoraMs
        )

    @Synchronized
    fun reprogramar(
        context: Context,
        meds: List<Medicamento>,
        tomadas: Set<String>,
        acceso: AccesoPremium,
        ahoraMs: Long = System.currentTimeMillis()
    ) {
        val ctx = context.applicationContext
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        // Almacenamiento de arranque: se puede leer antes del primer desbloqueo tras reiniciar.
        val prefs = AlmacenArranque.prefs(ctx, PREFS)

        val tomas = tomasAProgramar(meds, tomadas, ahoraMs, acceso)
        val idsNuevos = tomas.map { it.medicamento.id }.toSet()

        // Cancelar las alarmas de medicinas eliminadas (o sin próxima toma).
        val idsAnteriores = prefs.getStringSet(KEY_IDS, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }
        (idsAnteriores + meds.map { it.id })
            .filter { it !in idsNuevos }
            .forEach { cancelar(ctx, am, it) }

        // Programar (o reemplazar: mismo PendingIntent) la siguiente toma de cada medicina.
        val exactas = puedeProgramarExactas(ctx)
        tomas.forEach { programar(ctx, am, it, exactas) }
        revisarPospuestas(ctx, am, meds, tomadas, acceso, ahoraMs, exactas)

        prefs.edit().putStringSet(KEY_IDS, idsNuevos.map { it.toString() }.toSet()).apply()

        // Suscripción vencida o bloqueada: además de las alarmas, se quitan las notificaciones
        // de tomas que estuvieran en pantalla y se calla la voz.
        if (!ReglaSuscripcion.alarmasPermitidas(acceso)) {
            (idsAnteriores + meds.map { it.id }).toSet().forEach { Notificaciones.cancelar(ctx, it) }
            AsistenteVoz.detener(ctx)
        }
    }

    /** Quita todas las alarmas (por ejemplo, al cerrar sesión). */
    fun cancelarTodas(context: Context) =
        reprogramar(context, emptyList(), emptySet(), AccesoPremium.SIN_SUSCRIPCION)

    /** Las medicinas con esta misma toma pendiente: las que suenan juntas a esa hora. */
    internal fun medsDeLaHora(meds: List<Medicamento>, tomadas: Set<String>, instanteMs: Long): List<Medicamento> =
        meds.filter { Agenda.siguienteDe(it, instanteMs - 1, tomadas)?.instanteMs == instanteMs }

    /**
     * "Ya voy": programa UNA alarma por medicina a los [POSPONER_MS], todas a la misma hora,
     * sin marcarlas ni mover el horario. Repetirlo reemplaza las anteriores. false si ya
     * pasó el plazo de la toma.
     */
    @Synchronized
    fun posponer(context: Context, medIds: Collection<Long>, instanteMs: Long, ahoraMs: Long = System.currentTimeMillis()): Boolean {
        val ids = medIds.filter { it != -1L }
        if (ids.isEmpty() || instanteMs == -1L) return false
        val disparoMs = ahoraMs + POSPONER_MS
        if (disparoMs - instanteMs >= RETRASO_MAXIMO_MS) return false
        val ctx = context.applicationContext
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return false
        val editor = AlmacenArranque.prefs(ctx, PREFS_POSPUESTAS).edit()
        ids.forEach { editor.putString(it.toString(), "$instanteMs:$disparoMs") }
        editor.apply()
        val exactas = puedeProgramarExactas(ctx)
        ids.forEach { armarPospuesta(ctx, am, it, instanteMs, disparoMs, exactas) }
        return true
    }

    /**
     * La pospuesta llegó: la retira y devuelve su hora de sonar, igual para todas las
     * medicinas pospuestas juntas. null si no era la vigente: así, aunque Android la entregue
     * dos veces, la alarma suena una sola.
     */
    @Synchronized
    fun tomarPospuesta(context: Context, medId: Long, instanteMs: Long): Long? {
        val ctx = context.applicationContext
        val prefs = AlmacenArranque.prefs(ctx, PREFS_POSPUESTAS)
        val guardada = prefs.getString(medId.toString(), null) ?: return null
        if (guardada.substringBefore(':').toLongOrNull() != instanteMs) return null
        prefs.edit().remove(medId.toString()).apply()
        ctx.getSystemService(AlarmManager::class.java)?.let { cancelarPospuesta(ctx, it, medId) }
        return guardada.substringAfter(':').toLongOrNull() ?: System.currentTimeMillis()
    }

    /**
     * ¿Sigue teniendo sentido repetir esta toma? No si la medicina ya no existe, se marcó, su
     * horario cambió, pasó el plazo máximo o ya llegó la hora de la toma siguiente.
     */
    internal fun pospuestaVigente(med: Medicamento?, instanteMs: Long, tomadas: Set<String>, ahoraMs: Long): Boolean {
        if (med == null || ahoraMs - instanteMs >= RETRASO_MAXIMO_MS) return false
        if (Agenda.siguienteDe(med, instanteMs - 1, tomadas)?.instanteMs != instanteMs) return false
        val siguienteMs = Agenda.siguienteDe(med, instanteMs)?.instanteMs
        return siguienteMs == null || siguienteMs > ahoraMs
    }

    /**
     * Mantiene las pospuestas dentro del recálculo general: las vigentes se vuelven a armar
     * (Android las borra al reiniciar) y las demás se cancelan.
     */
    private fun revisarPospuestas(
        ctx: Context,
        am: AlarmManager,
        meds: List<Medicamento>,
        tomadas: Set<String>,
        acceso: AccesoPremium,
        ahoraMs: Long,
        exactas: Boolean
    ) {
        val prefs = AlmacenArranque.prefs(ctx, PREFS_POSPUESTAS)
        val permitidas = ReglaSuscripcion.alarmasPermitidas(acceso)
        prefs.all.forEach { (clave, valor) ->
            val medId = clave.toLongOrNull()
            val partes = (valor as? String)?.split(':')
            val instanteMs = partes?.getOrNull(0)?.toLongOrNull()
            val disparoMs = partes?.getOrNull(1)?.toLongOrNull()
            val med = meds.firstOrNull { it.id == medId }
            if (medId != null && instanteMs != null && disparoMs != null && permitidas &&
                pospuestaVigente(med, instanteMs, tomadas, ahoraMs)
            ) {
                // Si su hora pasó con el celular apagado, suena enseguida.
                armarPospuesta(ctx, am, medId, instanteMs, maxOf(disparoMs, ahoraMs + 1000), exactas)
            } else {
                prefs.edit().remove(clave).apply()
                medId?.let { cancelarPospuesta(ctx, am, it) }
            }
        }
    }

    private fun armarPospuesta(ctx: Context, am: AlarmManager, medId: Long, instanteMs: Long, disparoMs: Long, exactas: Boolean) {
        val pi = PendingIntent.getBroadcast(
            ctx,
            codigo(medId),
            intentPospuesta(ctx, medId).putExtra(EXTRA_INSTANTE, instanteMs),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        armar(ctx, am, medId, disparoMs, pi, exactas)
    }

    private fun cancelarPospuesta(ctx: Context, am: AlarmManager, medId: Long) {
        PendingIntent.getBroadcast(
            ctx,
            codigo(medId),
            intentPospuesta(ctx, medId),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let {
            am.cancel(it)
            it.cancel()
        }
    }

    /** Uri propio: el recálculo de la siguiente toma nunca reemplaza ni cancela la pospuesta. */
    private fun intentPospuesta(ctx: Context, medId: Long) = Intent(ctx, AlarmaReceiver::class.java)
        .setAction(ACCION_POSPUESTA)
        .setData(Uri.parse("unsuspiro://pospuesta/$medId"))
        .putExtra(EXTRA_MED_ID, medId)

    private fun programar(ctx: Context, am: AlarmManager, toma: Toma, exactas: Boolean) {
        val pi = PendingIntent.getBroadcast(
            ctx,
            codigo(toma.medicamento.id),
            intentAlarma(ctx, toma.medicamento.id).putExtra(EXTRA_INSTANTE, toma.instanteMs),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        armar(ctx, am, toma.medicamento.id, toma.instanteMs, pi, exactas)
    }

    private fun armar(ctx: Context, am: AlarmManager, medId: Long, horaMs: Long, pi: PendingIntent, exactas: Boolean) {
        try {
            if (exactas) {
                // setAlarmClock: la alarma más fiable de Android. El sistema sale de Doze
                // antes de la hora y nunca la retrasa (setExactAndAllowWhileIdle sí puede,
                // si suenan varias seguidas). Al tocar el reloj de la barra se abre la app.
                val alAbrir = PendingIntent.getActivity(
                    ctx,
                    codigo(medId),
                    Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(horaMs, alAbrir), pi)
            } else {
                // Sin permiso de alarmas exactas: Android puede retrasarla algunos minutos.
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, horaMs, pi)
            }
        } catch (e: SecurityException) {
            // El permiso se retiró justo ahora: mejor una alarma aproximada que ninguna.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, horaMs, pi)
        }
    }

    private fun cancelar(ctx: Context, am: AlarmManager, medId: Long) {
        PendingIntent.getBroadcast(
            ctx,
            codigo(medId),
            intentAlarma(ctx, medId),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let {
            am.cancel(it)
            it.cancel()
        }
    }

    /**
     * El Uri hace único el Intent de cada medicina (los extras no cuentan para Android al
     * comparar PendingIntents), así cancelar una nunca afecta a otra.
     */
    private fun intentAlarma(ctx: Context, medId: Long) = Intent(ctx, AlarmaReceiver::class.java)
        .setAction(ACCION_TOMA)
        .setData(Uri.parse("unsuspiro://toma/$medId"))
        .putExtra(EXTRA_MED_ID, medId)

    fun codigo(medId: Long): Int = medId.hashCode()
}
