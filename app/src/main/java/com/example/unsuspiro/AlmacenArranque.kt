package com.example.unsuspiro

import android.content.Context
import android.content.SharedPreferences
import android.os.UserManager

/**
 * Copia mínima de la agenda en el almacenamiento "protegido por dispositivo" (Direct Boot).
 *
 * Tras reiniciar, Android no deja leer DataStore hasta que la persona desbloquea el
 * teléfono por primera vez. Si el celular se reinicia de madrugada (por ejemplo, por una
 * actualización) y tiene PIN, sin esta copia la alarma de la mañana no sonaría hasta
 * que alguien lo desbloqueara. Con ella:
 * - Las alarmas se reprograman apenas enciende el teléfono, antes del desbloqueo.
 * - La alarma suena y muestra su pantalla sobre el bloqueo.
 * - "Ya la tomé" antes del desbloqueo se guarda aquí como pendiente y pasa a DataStore
 *   (y al historial) en cuanto se desbloquea.
 *
 * DataStore sigue siendo la fuente de verdad; esto es solo un espejo para el arranque.
 */
object AlmacenArranque {

    private const val PREFS = "agenda_arranque"
    private const val K_MEDICAMENTOS = "medicamentos_json"
    private const val K_TOMADAS = "tomadas"
    private const val K_PENDIENTES = "tomadas_pendientes"
    private const val K_NOMBRE = "nombre"
    private const val K_TRATAMIENTO = "tratamiento"
    private const val K_VOZ = "voz_activa"
    private const val K_SUS_ACTIVA = "suscripcion_activa"
    private const val K_SUS_VERIFICADA = "suscripcion_verificada_ms"
    /** Prueba gratuita de 24 h ([DatosPrueba]): también rige antes del primer desbloqueo. */
    private const val K_PRUEBA_INICIO = "prueba_inicio_ms"
    private const val K_PRUEBA_SERVIDOR = "prueba_servidor_ms"
    private const val K_PRUEBA_LOCAL = "prueba_local_ms"

    /** SharedPreferences legibles aunque el teléfono no se haya desbloqueado desde el arranque. */
    fun prefs(context: Context, nombre: String = PREFS): SharedPreferences =
        context.applicationContext.createDeviceProtectedStorageContext()
            .getSharedPreferences(nombre, Context.MODE_PRIVATE)

    /** false entre el encendido y el primer desbloqueo: DataStore todavía no se puede leer. */
    fun desbloqueado(context: Context): Boolean =
        context.getSystemService(UserManager::class.java)?.isUserUnlocked ?: true

    /** Se llama cada vez que cambia la sesión (desde el ViewModel y los receptores). */
    fun guardarCopia(context: Context, s: Sesion) {
        prefs(context).edit()
            .putString(K_MEDICAMENTOS, Medicamento.listaAJson(s.medicamentos))
            .putStringSet(K_TOMADAS, s.tomadas)
            .putString(K_NOMBRE, s.nombre)
            .putString(K_TRATAMIENTO, s.tratamiento.name)
            .putBoolean(K_VOZ, s.vozActiva)
            // La regla de suscripción también rige antes del primer desbloqueo.
            .putBoolean(K_SUS_ACTIVA, s.suscripcionActiva)
            .apply {
                if (s.suscripcionVerificadaMs != null) putLong(K_SUS_VERIFICADA, s.suscripcionVerificadaMs)
                else remove(K_SUS_VERIFICADA)
            }
            .apply {
                val prueba = s.prueba
                if (prueba != null) {
                    putLong(K_PRUEBA_INICIO, prueba.inicioMs)
                    putLong(K_PRUEBA_SERVIDOR, prueba.servidorMs)
                    putLong(K_PRUEBA_LOCAL, prueba.localMs)
                } else {
                    remove(K_PRUEBA_INICIO); remove(K_PRUEBA_SERVIDOR); remove(K_PRUEBA_LOCAL)
                }
            }
            .apply()
    }

    /** La sesión según la copia (solo lo que necesitan las alarmas). */
    fun leerCopia(context: Context): Sesion {
        val p = prefs(context)
        val pendientes = p.getStringSet(K_PENDIENTES, emptySet()).orEmpty()
        return Sesion(
            nombre = p.getString(K_NOMBRE, null),
            correo = null,
            // Copias de versiones anteriores no traen la suscripción: se respetan las alarmas
            // hasta que la app la guarde (al abrirse o al sonar la próxima alarma desbloqueado).
            suscripcionActiva = p.getBoolean(K_SUS_ACTIVA, true),
            suscripcionVerificadaMs = if (p.contains(K_SUS_VERIFICADA)) p.getLong(K_SUS_VERIFICADA, 0L)
                else if (p.contains(K_SUS_ACTIVA)) null else System.currentTimeMillis(),
            medicamentos = Medicamento.listaDesdeJson(p.getString(K_MEDICAMENTOS, null)),
            tomadas = p.getStringSet(K_TOMADAS, emptySet()).orEmpty() + pendientes.map { it.substringBefore(SEP_HORA) },
            vozActiva = p.getBoolean(K_VOZ, true),
            tratamiento = Tratamiento.desde(p.getString(K_TRATAMIENTO, null)),
            prueba = if (p.contains(K_PRUEBA_INICIO) && p.contains(K_PRUEBA_SERVIDOR) && p.contains(K_PRUEBA_LOCAL)) {
                DatosPrueba(
                    inicioMs = p.getLong(K_PRUEBA_INICIO, 0L),
                    servidorMs = p.getLong(K_PRUEBA_SERVIDOR, 0L),
                    localMs = p.getLong(K_PRUEBA_LOCAL, 0L)
                )
            } else null
        )
    }

    /**
     * La sesión real si ya se puede leer DataStore; si no (antes del primer desbloqueo o si
     * la lectura falla en segundo plano), la copia de arranque. Con un fallo la copia no se
     * toca: así nunca se pisa con una sesión vacía.
     */
    suspend fun sesionActual(context: Context): Sesion {
        if (!desbloqueado(context)) return leerCopia(context)
        val real = SessionManager(context).leerOrNull() ?: return leerCopia(context)
        guardarCopia(context, real)
        return real
    }

    /** Separa la clave de la hora de confirmación en las pendientes: "medId@instante#confirmada". */
    private const val SEP_HORA = '#'

    /**
     * Marca una toma como tomada: en DataStore si ya se puede, y si no, como pendiente
     * en la copia (se pasa a DataStore con [sincronizarPendientes] al desbloquear).
     * La próxima toma se cuenta desde [confirmadaMs] (ver [Agenda.reanclar]).
     */
    suspend fun marcarTomada(context: Context, clave: String, confirmadaMs: Long = System.currentTimeMillis()) {
        if (desbloqueado(context)) {
            SessionManager(context).marcarTomada(clave, confirmadaMs)
        } else {
            val p = prefs(context)
            val copia = leerCopia(context)
            val editor = p.edit()
            if (clave !in copia.tomadas) {
                // La copia también se recalcula, para que la próxima alarma suene a la hora nueva
                // aunque el teléfono siga sin desbloquearse.
                Agenda.reanclarLista(copia.medicamentos, clave, confirmadaMs)?.let {
                    editor.putString(K_MEDICAMENTOS, Medicamento.listaAJson(it))
                }
            }
            val pendientes = p.getStringSet(K_PENDIENTES, emptySet()).orEmpty()
                .filterNot { it.substringBefore(SEP_HORA) == clave }.toSet() + "$clave$SEP_HORA$confirmadaMs"
            editor.putStringSet(K_PENDIENTES, pendientes).apply()
        }
    }

    /** Pasa a DataStore lo marcado antes del desbloqueo. Seguro de llamar varias veces. */
    suspend fun sincronizarPendientes(context: Context) {
        if (!desbloqueado(context)) return
        val p = prefs(context)
        val pendientes = p.getStringSet(K_PENDIENTES, emptySet()).orEmpty()
        if (pendientes.isEmpty()) return
        val sm = SessionManager(context)
        // Con la hora real de confirmación (las guardadas antes de esta versión no la traen).
        pendientes.forEach { sm.marcarTomada(it.substringBefore(SEP_HORA), it.substringAfter(SEP_HORA, "").toLongOrNull() ?: System.currentTimeMillis()) }
        p.edit().remove(K_PENDIENTES).apply()
    }
}
