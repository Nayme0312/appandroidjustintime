package com.example.unsuspiro

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore by preferencesDataStore(name = "user_session")

/** Reglas del nombre que el usuario puede editar en Ajustes. Funciones puras: NombreUsuarioTest. */
object NombreUsuario {
    const val LARGO_MAX = 30

    /** Sin espacios de sobra ni saltos de línea; null si queda vacío. */
    fun limpiar(nombre: String): String? =
        nombre.trim().replace(Regex("\\s+"), " ").take(LARGO_MAX).trim().ifEmpty { null }
}

/** Todo el estado persistente de la app en un solo objeto. */
data class Sesion(
    val nombre: String?,
    val correo: String?,
    val suscripcionActiva: Boolean,
    /** Última verificación exitosa con Google Play (epoch ms); null si nunca se verificó. */
    val suscripcionVerificadaMs: Long? = null,
    val medicamentos: List<Medicamento>,
    /** Claves ([Toma.clave]) de las tomas marcadas como tomadas. */
    val tomadas: Set<String>,
    /** Leer el recordatorio en voz alta al sonar la alarma. */
    val vozActiva: Boolean = true,
    /** Cómo se dirige la voz al usuario: "Señor", "Señora" o solo el nombre. */
    val tratamiento: Tratamiento = Tratamiento.NOMBRE,
    /** Historial de dosis tomadas y omitidas (últimos 90 días). */
    val historial: List<RegistroDosis> = emptyList(),
    /**
     * uid de Firebase Authentication de quien entró con correo + contraseña. null si entró
     * con Google o con el antiguo PIN (esas sesiones siguen abiertas tal cual).
     */
    val uid: String? = null,
    /**
     * Si la persona tiene la sesión abierta. Es independiente de [nombre]: al cerrar sesión
     * solo cambia esta marca y TODOS los datos (nombre, correo, ajustes, medicinas,
     * historial, suscripción) siguen guardados en el teléfono.
     */
    val sesionIniciada: Boolean = !nombre.isNullOrBlank(),
    /**
     * Prueba gratuita de 24 h de la cuenta [uid] según la última respuesta de Firestore
     * ([PruebaGratis], [ReglaPrueba]). null si nunca se pudo verificar para esta cuenta.
     */
    val prueba: DatosPrueba? = null,
    /**
     * Guardar el historial de dosis (tomadas y omitidas). APAGADO por defecto para no llenar
     * el teléfono: apagado no se escriben registros nuevos (los ya guardados se conservan y se
     * borran solos a los 35 días, como siempre).
     */
    val historialActivo: Boolean = false,
    /** Ya se le pidió el nombre tras iniciar sesión (lo haya escrito o haya tocado "Ahora no"). */
    val nombrePreguntado: Boolean = false
)

/**
 * Persiste sesión, suscripción y medicamentos en DataStore.
 * Antes la suscripción y la medicina vivían solo en memoria: se perdían al girar
 * el teléfono o al reabrir la app, y había que "pagar" de nuevo cada vez.
 */
class SessionManager(context: Context) {

    // applicationContext: el DataStore vive tanto como el proceso, no debe retener la Activity.
    private val dataStore = context.applicationContext.dataStore

    companion object {
        val PACIENTE_NAME = stringPreferencesKey("paciente_name")
        val FAMILIAR_EMAIL = stringPreferencesKey("familiar_email")
        val SUSCRIPCION_ACTIVA = booleanPreferencesKey("suscripcion_activa")
        /** Cuándo se verificó por última vez la suscripción con Google Play (regla de 30 días). */
        val SUSCRIPCION_VERIFICADA_MS = longPreferencesKey("suscripcion_verificada_ms")
        /** Primera respuesta "sin compra" de Google Play aún sin confirmar ([ReglaSuscripcion.confirmarInactiva]). */
        val SUSCRIPCION_INACTIVA_DESDE_MS = longPreferencesKey("suscripcion_inactiva_desde_ms")
        // Del modo de prueba del APK debug (retirado): se borran si quedaron guardadas.
        private val PRUEBA_SIMULADA_ANTIGUA = booleanPreferencesKey("prueba_suscripcion_simulada")
        private val PRUEBA_SIN_CONEXION_ANTIGUA = booleanPreferencesKey("prueba_sin_conexion")
        val MEDICAMENTOS = stringPreferencesKey("medicamentos_json")
        val TOMAS_TOMADAS = stringSetPreferencesKey("tomas_tomadas")
        val VOZ_ACTIVA = booleanPreferencesKey("voz_activa")
        val TRATAMIENTO = stringPreferencesKey("tratamiento")
        val HISTORIAL = stringPreferencesKey("historial_json")
        // Del módulo de emergencia por SMS (desactivado): se borran si quedaron guardados.
        private val CONTACTO_NOMBRE_ANTIGUO = stringPreferencesKey("contacto_nombre")
        private val CONTACTO_TELEFONO_ANTIGUO = stringPreferencesKey("contacto_telefono")
        /** Hasta qué instante ya se revisaron las tomas para registrar las omitidas. */
        val HISTORIAL_REVISADO_HASTA = longPreferencesKey("historial_revisado_hasta")
        /** Interruptor "Guardar historial" de Ajustes (sin valor = apagado). */
        val HISTORIAL_ACTIVO = booleanPreferencesKey("historial_activo")
        /** Ya se pidió el nombre en el primer acceso de esta identidad. */
        val NOMBRE_PREGUNTADO = booleanPreferencesKey("nombre_preguntado")
        /**
         * Sesión abierta o cerrada. Instalaciones anteriores no la tienen: ahí cuenta como
         * abierta si hay nombre guardado (comportamiento de siempre).
         */
        val SESION_INICIADA = booleanPreferencesKey("sesion_iniciada")
        /** uid de Firebase Auth de la sesión (ver [Sesion.uid]). */
        val FIREBASE_UID = stringPreferencesKey("firebase_uid")
        /** Prueba gratuita (ver [Sesion.prueba]): solo vale si [PRUEBA_UID] es la cuenta abierta. */
        val PRUEBA_UID = stringPreferencesKey("prueba_uid")
        val PRUEBA_INICIO_MS = longPreferencesKey("prueba_inicio_ms")
        val PRUEBA_SERVIDOR_MS = longPreferencesKey("prueba_servidor_ms")
        val PRUEBA_LOCAL_MS = longPreferencesKey("prueba_local_ms")

        /** La prueba guardada, solo si es de la misma cuenta que tiene la sesión. */
        private fun leerPrueba(p: Preferences): DatosPrueba? {
            val uid = p[FIREBASE_UID] ?: return null
            if (p[PRUEBA_UID] != uid) return null
            return DatosPrueba(
                inicioMs = p[PRUEBA_INICIO_MS] ?: return null,
                servidorMs = p[PRUEBA_SERVIDOR_MS] ?: return null,
                localMs = p[PRUEBA_LOCAL_MS] ?: return null
            )
        }
    }

    private fun aSesion(p: Preferences) = Sesion(
        nombre = p[PACIENTE_NAME],
        correo = p[FAMILIAR_EMAIL],
        suscripcionActiva = p[SUSCRIPCION_ACTIVA] ?: false,
        suscripcionVerificadaMs = p[SUSCRIPCION_VERIFICADA_MS],
        medicamentos = Medicamento.listaDesdeJson(p[MEDICAMENTOS]),
        tomadas = p[TOMAS_TOMADAS] ?: emptySet(),
        vozActiva = p[VOZ_ACTIVA] ?: true,
        tratamiento = Tratamiento.desde(p[TRATAMIENTO]),
        historial = Historial.listaDesdeJson(p[HISTORIAL]),
        uid = p[FIREBASE_UID],
        sesionIniciada = p[SESION_INICIADA] ?: !p[PACIENTE_NAME].isNullOrBlank(),
        prueba = leerPrueba(p),
        historialActivo = p[HISTORIAL_ACTIVO] ?: false,
        nombrePreguntado = p[NOMBRE_PREGUNTADO] ?: false
    )

    /** Para la pantalla: si DataStore no se puede leer, se muestra vacío en vez de cerrarse. */
    val sesion: Flow<Sesion> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map(::aSesion)
        .distinctUntilChanged()

    /**
     * Para alarmas y receptores: la sesión guardada, o null si DataStore no se pudo leer.
     * Un fallo de lectura NO debe parecer "sin medicinas y sin suscripción": eso cancelaría
     * todas las alarmas y borraría la copia de arranque hasta que alguien abra la app.
     */
    suspend fun leerOrNull(): Sesion? = try {
        aSesion(dataStore.data.first())
    } catch (e: IOException) {
        Log.w("SessionManager", "No se pudo leer DataStore en segundo plano", e)
        null
    }

    /**
     * Abre la sesión. Si vuelve a entrar la misma cuenta, se conserva el nombre que la
     * persona haya puesto en Ajustes (no se pisa con el de Google).
     * [uid]: el de Firebase Auth (correo + contraseña); null al entrar con Google.
     * Medicinas, historial y tomas no se tocan.
     */
    suspend fun guardarSesion(nombre: String, correo: String, uid: String? = null) {
        dataStore.edit { p ->
            val mismaCuenta = !p[PACIENTE_NAME].isNullOrBlank() &&
                p[FAMILIAR_EMAIL].orEmpty().equals(correo, ignoreCase = true)
            if (!mismaCuenta) {
                p[PACIENTE_NAME] = nombre
                // Otra persona: se le vuelve a pedir el nombre si no trae uno real.
                p.remove(NOMBRE_PREGUNTADO)
            }
            p[FAMILIAR_EMAIL] = correo
            if (uid != null) p[FIREBASE_UID] = uid else p.remove(FIREBASE_UID)
            p[SESION_INICIADA] = true
        }
    }

    /**
     * Cambia el nombre (desde Ajustes). Todo lo que lo muestra lee la sesión y se actualiza
     * solo. Nunca lo deja vacío: sin nombre la app volvería al Login.
     */
    suspend fun cambiarNombre(nombre: String) {
        val limpio = NombreUsuario.limpiar(nombre) ?: return
        dataStore.edit { it[PACIENTE_NAME] = limpio }
    }

    /**
     * Respuesta a "¿Cómo te llamas?" del primer acceso: guarda el nombre (si es válido) y anota
     * que ya se preguntó. [nombre] null = "Ahora no": se queda el genérico y la voz no usa nombre.
     */
    suspend fun responderNombreInicial(nombre: String?) {
        val limpio = nombre?.let { NombreUsuario.limpiar(it) }
        dataStore.edit { p ->
            if (limpio != null) p[PACIENTE_NAME] = limpio
            p[NOMBRE_PREGUNTADO] = true
        }
    }

    /** Interruptor "Guardar historial" de Ajustes. */
    suspend fun cambiarHistorialActivo(activo: Boolean) {
        dataStore.edit { it[HISTORIAL_ACTIVO] = activo }
    }

    /**
     * Guarda la respuesta de Firestore sobre la prueba gratuita de [uid]. Si mientras tanto
     * se abrió otra cuenta, no se guarda (sería la prueba de otra persona).
     */
    suspend fun guardarPrueba(uid: String, datos: DatosPrueba) {
        dataStore.edit { p ->
            if (p[FIREBASE_UID] != uid) return@edit
            p[PRUEBA_UID] = uid
            p[PRUEBA_INICIO_MS] = datos.inicioMs
            p[PRUEBA_SERVIDOR_MS] = datos.servidorMs
            p[PRUEBA_LOCAL_MS] = datos.localMs
        }
    }

    /** Compra confirmada por Google Play en este momento: cuenta como verificación. */
    suspend fun activarSuscripcion() = guardarVerificacion(activa = true)

    /**
     * Resultado de una verificación exitosa con Google Play: guarda el estado y la hora.
     * Desde esa hora corren los [ReglaSuscripcion.DIAS_OFFLINE] días de acceso sin conexión.
     */
    suspend fun guardarVerificacion(activa: Boolean, ahoraMs: Long = System.currentTimeMillis()) {
        dataStore.edit {
            it[SUSCRIPCION_ACTIVA] = activa
            it[SUSCRIPCION_VERIFICADA_MS] = ahoraMs
            it.remove(SUSCRIPCION_INACTIVA_DESDE_MS)
        }
    }

    /**
     * Google Play respondió (con internet) que no hay compra Premium. No se quita Premium
     * de inmediato: solo si la respuesta se repite pasado [ReglaSuscripcion.MARGEN_INACTIVA_MS]
     * sin ninguna respuesta "activa" en medio. Mientras tanto no se toca la hora de la última
     * verificación, así que la regla de 30 días sigue contando desde el último "activa".
     */
    suspend fun registrarInactiva(ahoraMs: Long = System.currentTimeMillis()) {
        dataStore.edit { p ->
            if (p[SUSCRIPCION_ACTIVA] != true) {
                p.remove(SUSCRIPCION_INACTIVA_DESDE_MS)
                return@edit
            }
            val desde = p[SUSCRIPCION_INACTIVA_DESDE_MS]
            when {
                desde == null -> p[SUSCRIPCION_INACTIVA_DESDE_MS] = ahoraMs
                ReglaSuscripcion.confirmarInactiva(desde, ahoraMs) -> {
                    p[SUSCRIPCION_ACTIVA] = false
                    p[SUSCRIPCION_VERIFICADA_MS] = ahoraMs
                    p.remove(SUSCRIPCION_INACTIVA_DESDE_MS)
                }
            }
        }
    }

    /**
     * Instalaciones que ya tenían la suscripción activa antes de la regla de 30 días no
     * tienen fecha de verificación: el plazo empieza a contar ahora, para no bloquearlas
     * de golpe si abren la app sin internet.
     */
    suspend fun iniciarPlazoSiFalta(ahoraMs: Long = System.currentTimeMillis()) {
        dataStore.edit { p ->
            if (p[SUSCRIPCION_ACTIVA] == true && p[SUSCRIPCION_VERIFICADA_MS] == null) {
                p[SUSCRIPCION_VERIFICADA_MS] = ahoraMs
            }
            p.remove(PRUEBA_SIMULADA_ANTIGUA)
            p.remove(PRUEBA_SIN_CONEXION_ANTIGUA)
        }
    }

    /**
     * Registra como omitidas las tomas que pasaron sin marcarse (con [Historial.MARGEN_OMISION_MS]
     * de margen). Va dentro de cada edición que cambia horarios, para usar los horarios
     * vigentes hasta ese momento, y se llama también al abrir la app y al sonar cada alarma.
     */
    private fun revisarOmitidas(p: MutablePreferences, ahoraMs: Long) {
        val hasta = ahoraMs - Historial.MARGEN_OMISION_MS
        // Primera vez: el historial empieza ahora, no se inventan omisiones del pasado.
        val desde = p[HISTORIAL_REVISADO_HASTA] ?: hasta
        // Historial apagado: no se escribe nada, pero se avanza la marca para que al encenderlo
        // no se registren como omitidas las tomas del tiempo en que estuvo apagado.
        if (p[HISTORIAL_ACTIVO] != true) {
            p[HISTORIAL_REVISADO_HASTA] = maxOf(desde, hasta)
            return
        }
        if (hasta > desde) {
            val historial = Historial.listaDesdeJson(p[HISTORIAL])
            val nuevas = Historial.omitidasNuevas(
                Medicamento.listaDesdeJson(p[MEDICAMENTOS]), historial,
                p[TOMAS_TOMADAS] ?: emptySet(), desde, hasta, ahoraMs
            )
            if (nuevas.isNotEmpty()) {
                p[HISTORIAL] = Historial.listaAJson(Historial.podar(historial + nuevas, ahoraMs))
            }
        }
        p[HISTORIAL_REVISADO_HASTA] = maxOf(desde, hasta)
    }

    suspend fun revisarHistorial() {
        dataStore.edit { p ->
            val ahora = System.currentTimeMillis()
            revisarOmitidas(p, ahora)
            // Autolimpieza: al abrir se borran los registros de más de 35 días (30 + 5 de gracia) aunque no haya nuevos.
            val historial = Historial.listaDesdeJson(p[HISTORIAL])
            val podado = Historial.podar(historial, ahora)
            if (podado.size != historial.size) p[HISTORIAL] = Historial.listaAJson(podado)
            p.remove(CONTACTO_NOMBRE_ANTIGUO)
            p.remove(CONTACTO_TELEFONO_ANTIGUO)
        }
    }

    /** Agrega o reemplaza (mismo id) un medicamento. */
    suspend fun guardarMedicamento(med: Medicamento) {
        dataStore.edit { p ->
            // Antes de cambiar horarios, se cierran las omisiones con los horarios anteriores.
            revisarOmitidas(p, System.currentTimeMillis())
            val lista = Medicamento.listaDesdeJson(p[MEDICAMENTOS]).filterNot { it.id == med.id } + med
            p[MEDICAMENTOS] = Medicamento.listaAJson(lista)
        }
    }

    suspend fun eliminarMedicamento(id: Long) {
        dataStore.edit { p ->
            // El historial de la medicina se conserva: aparece con el filtro "Todas".
            revisarOmitidas(p, System.currentTimeMillis())
            val lista = Medicamento.listaDesdeJson(p[MEDICAMENTOS]).filterNot { it.id == id }
            p[MEDICAMENTOS] = Medicamento.listaAJson(lista)
            p[TOMAS_TOMADAS] = (p[TOMAS_TOMADAS] ?: emptySet()).filterNot { it.startsWith("$id@") }.toSet()
        }
    }

    /** Elimina varias medicinas en una sola escritura (por ejemplo, "borra todas"). */
    suspend fun eliminarMedicamentos(ids: Set<Long>) {
        if (ids.isEmpty()) return
        dataStore.edit { p ->
            revisarOmitidas(p, System.currentTimeMillis())
            val lista = Medicamento.listaDesdeJson(p[MEDICAMENTOS]).filterNot { it.id in ids }
            p[MEDICAMENTOS] = Medicamento.listaAJson(lista)
            p[TOMAS_TOMADAS] = (p[TOMAS_TOMADAS] ?: emptySet())
                .filterNot { it.substringBefore('@').toLongOrNull() in ids }.toSet()
        }
    }

    /** "Deshacer" de una eliminación: vuelven las medicinas y sus tomas ya marcadas. */
    suspend fun restaurarMedicamentos(meds: List<Medicamento>, tomadas: Set<String>) {
        if (meds.isEmpty()) return
        dataStore.edit { p ->
            val ids = meds.map { it.id }.toSet()
            val lista = Medicamento.listaDesdeJson(p[MEDICAMENTOS]).filterNot { it.id in ids } + meds
            p[MEDICAMENTOS] = Medicamento.listaAJson(lista)
            p[TOMAS_TOMADAS] = (p[TOMAS_TOMADAS] ?: emptySet()) + tomadas
        }
    }

    /**
     * [confirmadaMs]: cuándo dijo "ya me la tomé". Desde esa hora se cuenta la próxima toma
     * (ver [Agenda.reanclar]); el Dashboard y las alarmas se recalculan al cambiar la sesión.
     */
    suspend fun marcarTomada(clave: String, confirmadaMs: Long = System.currentTimeMillis()) {
        dataStore.edit { p ->
            val ahora = System.currentTimeMillis()
            // Una toma ya marcada (por ejemplo, desde la notificación y la alarma a la vez)
            // no vuelve a mover el horario.
            if (clave !in (p[TOMAS_TOMADAS] ?: emptySet())) {
                Agenda.reanclarLista(Medicamento.listaDesdeJson(p[MEDICAMENTOS]), clave, confirmadaMs)?.let { meds ->
                    // Antes de cambiar horarios, se cierran las omisiones con los anteriores.
                    revisarOmitidas(p, ahora)
                    p[MEDICAMENTOS] = Medicamento.listaAJson(meds)
                }
            }
            val actuales = Agenda.podarTomadas(p[TOMAS_TOMADAS] ?: emptySet(), ahora)
            p[TOMAS_TOMADAS] = actuales + clave
            // Solo con "Guardar historial" encendido (la toma se marca igual: alarmas y Dashboard no cambian).
            if (p[HISTORIAL_ACTIVO] == true) {
                val historial = Historial.registrarTomada(
                    Historial.listaDesdeJson(p[HISTORIAL]), Medicamento.listaDesdeJson(p[MEDICAMENTOS]), clave, ahora
                )
                p[HISTORIAL] = Historial.listaAJson(Historial.podar(historial, ahora))
            }
        }
    }

    suspend fun desmarcarTomada(clave: String) {
        dataStore.edit { p ->
            // El horario vuelve a ser el de antes de confirmar.
            Agenda.quitarReajuste(Medicamento.listaDesdeJson(p[MEDICAMENTOS]), clave)?.let {
                p[MEDICAMENTOS] = Medicamento.listaAJson(it)
            }
            p[TOMAS_TOMADAS] = (p[TOMAS_TOMADAS] ?: emptySet()) - clave
            p[HISTORIAL] = Historial.listaAJson(
                Historial.quitarTomada(Historial.listaDesdeJson(p[HISTORIAL]), clave, System.currentTimeMillis())
            )
        }
    }

    suspend fun cambiarVoz(activa: Boolean) {
        dataStore.edit { it[VOZ_ACTIVA] = activa }
    }

    suspend fun cambiarTratamiento(t: Tratamiento) {
        dataStore.edit { it[TRATAMIENTO] = t.name }
    }

    /**
     * Cierra la sesión SIN BORRAR NADA: solo marca la sesión como cerrada para volver al
     * Login. Nombre, correo, ajustes de voz, medicinas, tomas, historial y suscripción
     * quedan guardados en el teléfono y vuelven tal cual al iniciar sesión otra vez.
     * Nunca usar p.clear() aquí.
     */
    suspend fun cerrarSesion(borrarIdentidad: Boolean = false) {
        dataStore.edit {
            it[SESION_INICIADA] = false
            // Cuenta borrada o deshabilitada en Firebase: se olvida solo la identidad de la
            // sesión (nombre, correo y uid). Medicinas, historial, tomas y ajustes se quedan.
            if (borrarIdentidad) {
                it.remove(PACIENTE_NAME)
                it.remove(NOMBRE_PREGUNTADO)
                it.remove(FAMILIAR_EMAIL)
                it.remove(FIREBASE_UID)
            }
        }
    }
}
