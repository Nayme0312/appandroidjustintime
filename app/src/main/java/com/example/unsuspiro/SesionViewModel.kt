package com.example.unsuspiro

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * Estado global de la app como StateFlow reactivo.
 *
 * - Cualquier cambio en DataStore (agregar, editar, eliminar, marcar como tomada) llega
 *   solo a todas las pantallas: el Dashboard se recalcula al instante, sin reiniciar.
 * - Sobrevive a la rotación: el último valor se conserva, así no hay un parpadeo en
 *   blanco mientras DataStore vuelve a leer.
 * - Las escrituras usan viewModelScope: no se cancelan si la Activity se recrea a mitad
 *   de un guardado (antes usaban lifecycleScope, que sí se cancela al girar).
 */
class SesionViewModel(app: Application) : AndroidViewModel(app) {

    private val sessionManager = SessionManager(app)

    private val _sesion = MutableStateFlow<Sesion?>(null)

    /**
     * null mientras DataStore carga por primera vez. Es lo guardado en DataStore menos lo
     * que se está eliminando ([ocultos]): así la pantalla cambia al instante, sin esperar
     * la escritura en disco.
     */
    val sesion: StateFlow<Sesion?> = _sesion.asStateFlow()

    /** Último valor real de DataStore (sin la eliminación optimista). */
    private var guardada: Sesion? = null

    /**
     * Medicinas eliminadas en pantalla cuya escritura en DataStore aún no termina.
     * Solo se usa desde el hilo principal.
     */
    private var ocultos: Set<Long> = emptySet()

    private val _avisos = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Mensajes cortos para el usuario (por ejemplo, si no se pudo eliminar). */
    val avisos: SharedFlow<String> = _avisos.asSharedFlow()

    /** Hora actual, cada minuto: el plazo sin conexión vence aunque la sesión no cambie. */
    private val reloj = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000)
        }
    }

    /** APK debug: sin bloqueos de Premium (ver [ModoPruebas]). */
    val modoPruebas: Boolean = ModoPruebas.activo

    /**
     * Lo que dice la suscripción guardada según la regla de 30 días sin conexión
     * ([ReglaSuscripcion]), sin el modo pruebas. null mientras DataStore carga.
     */
    val accesoReal: StateFlow<AccesoPremium?> = combine(_sesion, reloj) { s, ahora ->
        s?.let { ReglaSuscripcion.acceso(it.suscripcionActiva, it.suscripcionVerificadaMs, ahora) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Qué puede usar la persona: [accesoReal], salvo en modo pruebas, donde todo queda
     * desbloqueado. null mientras DataStore carga.
     */
    val acceso: StateFlow<AccesoPremium?> = combine(_sesion, reloj) { s, ahora ->
        s?.let { ReglaSuscripcion.accesoEfectivo(it, ahora, modoPruebas) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * true si Firestore ya dijo que la prueba gratuita de 24 h de esta cuenta terminó (y no
     * hay plan): los planes se abren con el aviso "Tus medicamentos y recordatorios están
     * en pausa...".
     */
    val pruebaVencida: StateFlow<Boolean> = combine(_sesion, reloj) { s, ahora ->
        s != null && ReglaPrueba.vencida(s.prueba, ahora)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _verificandoPrueba = MutableStateFlow(false)

    /** true mientras se consulta la prueba gratuita en Firestore. */
    val verificandoPrueba: StateFlow<Boolean> = _verificandoPrueba.asStateFlow()

    private val _verificando = MutableStateFlow(false)

    /** true mientras se consulta a Google Play (para mostrar un indicador). */
    val verificando: StateFlow<Boolean> = _verificando.asStateFlow()

    /** Última vez que se intentó verificar (con o sin éxito) en esta sesión de la app. */
    private var ultimoIntentoMs = 0L

    /** Al volver la conexión a internet se verifica la suscripción con Google Play. */
    private val alHaberRed = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                viewModelScope.launch { verificarAhora() }
                viewModelScope.launch { verificarPrueba() }
            }
        }
    }

    private fun sinOcultos(s: Sesion): Sesion =
        if (ocultos.isEmpty()) s
        else s.copy(
            medicamentos = s.medicamentos.filterNot { it.id in ocultos },
            tomadas = s.tomadas.filterNot { it.substringBefore('@').toLongOrNull() in ocultos }.toSet()
        )

    init {
        // Leer y convertir el JSON fuera del hilo principal; el estado se publica en él.
        viewModelScope.launch {
            sessionManager.sesion.flowOn(Dispatchers.Default).collect { s ->
                guardada = s
                // Lo que DataStore ya borró deja de necesitar ocultarse.
                ocultos = ocultos.filterTo(mutableSetOf()) { id -> s.medicamentos.any { it.id == id } }
                _sesion.value = sinOcultos(s)
            }
        }
        Notificaciones.crearCanales(app)
        // Suscripción: plazo inicial para instalaciones anteriores, verificación al abrir
        // y cada vez que vuelve internet.
        viewModelScope.launch {
            sessionManager.iniciarPlazoSiFalta()
            _sesion.filterNotNull().first() // esperar la primera lectura de DataStore
            verificarAhora()
        }
        // Analytics: tipo de build y estado de acceso (prueba / premium / sin plan) como
        // propiedades de usuario, y trial_expired una vez por cuenta. Sin uid ni datos personales.
        Metricas.propiedad(app, Metricas.PROP_TIPO_BUILD, BuildConfig.BUILD_TYPE)
        viewModelScope.launch {
            combine(_sesion, reloj) { s, ahora ->
                s?.takeIf { it.sesionIniciada }?.let {
                    Triple(
                        Metricas.estadoAcceso(
                            ReglaSuscripcion.acceso(it.suscripcionActiva, it.suscripcionVerificadaMs, ahora),
                            ReglaSuscripcion.acceso(it, ahora)
                        ),
                        it.uid,
                        ReglaPrueba.vencida(it.prueba, ahora) &&
                            ReglaSuscripcion.acceso(it.suscripcionActiva, it.suscripcionVerificadaMs, ahora) == AccesoPremium.SIN_SUSCRIPCION
                    )
                }
            }.distinctUntilChanged().collect { t ->
                val (estado, uid, vencida) = t ?: return@collect
                Metricas.propiedad(app, Metricas.PROP_ESTADO_ACCESO, estado)
                if (vencida && uid != null) Metricas.pruebaVencida(app, uid)
            }
        }
        // Prueba gratuita de 24 h: al abrir la app se confirma con la hora del servidor.
        viewModelScope.launch {
            _sesion.filterNotNull().first()
            verificarPrueba()
        }
        runCatching {
            app.getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(alHaberRed)
        }
        // Al abrir la app se registran las dosis que pasaron sin marcarse.
        lanzar { revisarHistorial() }
        // Reloj parlante: al abrir la app se confirma su próximo anuncio (por si se perdió).
        runCatching { RelojParlante.programar(app) }
        // Recordatorio nocturno: igual, se confirma su próximo aviso.
        runCatching { AvisoNocturno.programar(app) }
        // Sesión de correo + contraseña atada a Firebase Auth: si Firebase ya no tiene a ese
        // usuario (cuenta borrada o deshabilitada, o cerró sesión), la app vuelve al Login.
        // Solo se marca la sesión como cerrada: medicinas, historial y tomas no se tocan.
        // Las sesiones sin uid (Google o el antiguo PIN) no dependen de Firebase.
        viewModelScope.launch {
            combine(sessionManager.sesion, AuthCorreo.uidActual(app)) { s, uid -> s to uid }
                .collect { (s, uid) ->
                    if (s.sesionIniciada && s.uid != null && s.uid != uid) sessionManager.cerrarSesion()
                }
        }
        // El acceso con PIN se retiró: se borran sus restos (no son medicinas ni historial).
        viewModelScope.launch(Dispatchers.IO) { AuthCorreo.limpiarPinAntiguo(app) }
        // Lo marcado como tomado antes del primer desbloqueo tras un reinicio.
        viewModelScope.launch { AlmacenArranque.sincronizarPendientes(app) }
        // Copia de la agenda para poder reprogramar y sonar tras un reinicio aún bloqueado.
        viewModelScope.launch(Dispatchers.IO) {
            sessionManager.sesion.collect { AlmacenArranque.guardarCopia(app, it) }
        }
        // Recálculo automático de alarmas: cada vez que cambian las medicinas (agregar,
        // editar, eliminar) o las tomas marcadas, se reprograman todas de forma limpia.
        // También corre al abrir la app, por si alguna alarma se perdió.
        // Suscripción: al vencer o bloquearse por 30 días sin conexión (el reloj lo detecta
        // aunque nada más cambie) se cancelan todas; al verificar con Google Play vuelven solas.
        viewModelScope.launch(Dispatchers.Default) {
            combine(sessionManager.sesion, reloj) { s, ahora ->
                Triple(s.medicamentos, s.tomadas, ReglaSuscripcion.accesoEfectivo(s, ahora, modoPruebas))
            }
                .distinctUntilChanged()
                .collect { (meds, tomadas, acceso) ->
                    AlarmScheduler.reprogramar(app, meds, tomadas, acceso)
                    // Recordatorios de citas: en pausa sin acceso (CitaReceiver no los hace
                    // sonar); al recuperar el acceso se vuelven a armar los que sigan vigentes.
                    if (ReglaSuscripcion.alarmasPermitidas(acceso)) RecordatoriosCita.reprogramar(app)
                }
        }
    }

    private fun lanzar(bloque: suspend SessionManager.() -> Unit) {
        viewModelScope.launch { sessionManager.bloque() }
    }

    /** [uid]: el de Firebase Auth al entrar con correo + contraseña; null con Google. */
    fun iniciarSesion(nombre: String, correo: String, uid: String?) {
        viewModelScope.launch {
            sessionManager.guardarSesion(nombre, correo, uid)
            // Al entrar o registrarse se crea (si falta) fechaInicioPrueba en Firestore.
            if (uid != null) verificarPrueba(uidSesion = uid, forzar = true)
        }
    }

    /** Último intento de consultar la prueba en Firestore (con o sin éxito). */
    private var ultimoIntentoPruebaMs = 0L

    /**
     * Consulta la prueba gratuita de la cuenta en Firestore ([PruebaGratis]) y guarda la
     * respuesta. Sin internet o con error no cambia nada: rige lo último guardado y, si
     * nunca se pudo verificar, no hay prueba (la app no queda abierta gratis).
     * [uidSesion]: el uid recién guardado al iniciar sesión (DataStore aún puede no haberlo
     * publicado en [sesion]).
     */
    private suspend fun verificarPrueba(uidSesion: String? = null, forzar: Boolean = false) {
        val uid = uidSesion ?: (_sesion.value ?: guardada)?.takeIf { it.sesionIniciada }?.uid ?: return
        if (_verificandoPrueba.value) return
        val ahora = System.currentTimeMillis()
        if (!forzar && ahora - ultimoIntentoPruebaMs < 60_000) return
        ultimoIntentoPruebaMs = ahora
        _verificandoPrueba.value = true
        try {
            PruebaGratis.verificar(getApplication(), uid)?.let { sessionManager.guardarPrueba(uid, it) }
        } finally {
            _verificandoPrueba.value = false
        }
    }

    /** Desde la pantalla, al tocar una función protegida sin acceso: reintentar la consulta. */
    fun reintentarPrueba() {
        viewModelScope.launch { verificarPrueba() }
    }
    fun activarSuscripcion() = lanzar { activarSuscripcion() }

    /**
     * Consulta a Google Play si la suscripción mensual sigue activa y guarda el resultado
     * (estado + hora) en DataStore. Sin internet no cambia nada: rige la regla de 30 días.
     *
     * @param forzar true desde el botón "Verificar ahora"; si no, como mucho una vez cada
     *   [INTERVALO_VERIFICACION_MS] mientras el acceso esté completo.
     */
    fun verificarSuscripcion(forzar: Boolean = false) {
        viewModelScope.launch { verificarAhora(forzar) }
    }

    private suspend fun verificarAhora(forzar: Boolean = false) {
        val s = _sesion.value ?: guardada
        // Sin sesión no se consulta. Sin Premium guardado SÍ se consulta: así una compra
        // hecha antes (reinstalación, datos borrados o un "vencida" por error) vuelve sola
        // al abrir la app, sin que la persona tenga que abrir los planes.
        if (s == null || !s.sesionIniciada) return
        if (_verificando.value) return
        val ahora = System.currentTimeMillis()
        val desdeUltimo = ahora - ultimoIntentoMs
        // Los avisos de red llegan seguidos: como mucho un intento por minuto si no es forzado.
        if (!forzar && desdeUltimo < 60_000) return
        if (!forzar && desdeUltimo < INTERVALO_VERIFICACION_MS && acceso.value == AccesoPremium.COMPLETO) return
        ultimoIntentoMs = ahora
        _verificando.value = true
        try {
            when (VerificadorSuscripcion.verificar(getApplication())) {
                ResultadoVerificacion.Activa -> sessionManager.guardarVerificacion(activa = true)
                // No se quita Premium por una sola respuesta vacía (ver registrarInactiva).
                ResultadoVerificacion.Inactiva -> sessionManager.registrarInactiva()
                ResultadoVerificacion.NoVerificable ->
                    if (forzar) _avisos.tryEmit(getApplication<Application>().getString(R.string.sus_verificar_sin_conexion))
            }
        } finally {
            _verificando.value = false
        }
    }

    override fun onCleared() {
        runCatching {
            getApplication<Application>().getSystemService(ConnectivityManager::class.java)
                ?.unregisterNetworkCallback(alHaberRed)
        }
        super.onCleared()
    }

    /** Agrega uno nuevo o reemplaza el que tenga el mismo id (edición). */
    fun guardarMedicamento(med: Medicamento) {
        // Analytics: nueva o editada (pantalla o voz). Solo el tipo, nunca el nombre de la medicina.
        val nueva = guardada?.medicamentos?.none { it.id == med.id } ?: true
        Metricas.evento(getApplication(), Metricas.MEDICINE_SAVED, mapOf(Metricas.P_TIPO to if (nueva) "nueva" else "editada"))
        lanzar {
            guardarMedicamento(med)
            if (nueva) AnimacionMascota.pedir() // ya guardada: la mascota del Dashboard lo celebra
        }
    }
    fun eliminarMedicamento(id: Long) = eliminarMedicamentos(setOf(id))

    /**
     * Eliminación optimista: la medicina desaparece de la pantalla en el mismo instante y
     * la escritura en DataStore sigue en segundo plano. Si falla, vuelve a aparecer y se
     * avisa. Sus alarmas se cancelan solas cuando DataStore confirma el cambio (el
     * recálculo automático del init lee DataStore, no esta vista optimista).
     */
    fun eliminarMedicamentos(ids: Set<Long>) {
        if (ids.isEmpty()) return
        val nombres = _sesion.value?.medicamentos?.filter { it.id in ids }?.map { it.nombre }.orEmpty()
        ocultos = ocultos + ids
        _sesion.value = guardada?.let(::sinOcultos)
        ids.forEach { Notificaciones.cancelar(getApplication(), it) }
        viewModelScope.launch {
            try {
                sessionManager.eliminarMedicamentos(ids)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Revertir: se muestran de nuevo y se avisa.
                ocultos = ocultos - ids
                _sesion.value = guardada?.let(::sinOcultos)
                val app = getApplication<Application>()
                _avisos.tryEmit(
                    if (nombres.size == 1) app.getString(R.string.sesion_error_eliminar_una, nombres.first())
                    else app.getString(R.string.sesion_error_eliminar_varias)
                )
            }
        }
    }

    fun restaurarMedicamentos(meds: List<Medicamento>, tomadas: Set<String>) =
        lanzar { restaurarMedicamentos(meds, tomadas) }

    /**
     * Marcarla desde la app también quita su notificación si estaba sonando. Una toma cuya
     * hora aún no llega no se marca (ver [ListaHoy.sePuedeMarcar]): así no se descuadran
     * los horarios ni el historial con dosis anticipadas.
     */
    fun marcarTomada(clave: String) {
        val instante = clave.substringAfter('@').toLongOrNull()
        if (instante != null && !ListaHoy.sePuedeMarcar(instante, System.currentTimeMillis())) return
        clave.substringBefore('@').toLongOrNull()?.let { Notificaciones.cancelar(getApplication(), it) }
        Metricas.evento(getApplication(), Metricas.DOSE_CONFIRMED)
        lanzar { marcarTomada(clave) }
    }
    fun desmarcarTomada(clave: String) = lanzar { desmarcarTomada(clave) }
    fun revisarHistorial() = lanzar { revisarHistorial() }
    fun cambiarNombre(nombre: String) = lanzar { cambiarNombre(nombre) }
    /** "¿Cómo te llamas?" del primer acceso: [nombre] null = "Ahora no". */
    fun responderNombreInicial(nombre: String?) = lanzar { responderNombreInicial(nombre) }
    fun cambiarHistorialActivo(activo: Boolean) = lanzar { cambiarHistorialActivo(activo) }
    fun cambiarVoz(activa: Boolean) = lanzar { cambiarVoz(activa) }
    fun cambiarTratamiento(t: Tratamiento) = lanzar { cambiarTratamiento(t) }

    /** Lee un ejemplo con la configuración actual, para escuchar cómo suena. */
    fun probarVoz() {
        val s = sesion.value ?: return
        val med = s.medicamentos.firstOrNull()?.nombre
            ?: getApplication<Application>().getString(R.string.sesion_medicina_generica)
        AsistenteVoz.hablar(getApplication(), MensajeVoz.mensajeAlarma(listOf(med), Idioma.lengua()))
    }

    /**
     * Cierra la sesión de Firebase y marca la sesión como cerrada, sin borrar medicinas,
     * historial, tomas ni preferencias. [borrarIdentidad]: también olvida nombre, correo y uid.
     */
    fun cerrarSesion(borrarIdentidad: Boolean = false) {
        AuthCorreo.cerrarSesion(getApplication())
        lanzar { cerrarSesion(borrarIdentidad) }
    }

    private var comprobandoUsuario = false

    /**
     * Al abrir la app o volver al frente: si hay un firebase_uid guardado y hay internet,
     * se pregunta a Firebase (reload) si la cuenta sigue existiendo. Solo si fue borrada o
     * deshabilitada se cierra la sesión; sin red o con un error temporal no se toca nada.
     */
    fun comprobarUsuarioFirebase() {
        if (comprobandoUsuario) return
        comprobandoUsuario = true
        viewModelScope.launch {
            try {
                val s = _sesion.filterNotNull().first()
                if (!s.sesionIniciada || s.uid.isNullOrBlank() || !hayInternet()) return@launch
                if (AuthCorreo.comprobarUsuario(getApplication()) == EstadoUsuarioFirebase.INVALIDO) {
                    cerrarSesion(borrarIdentidad = true)
                }
            } finally {
                comprobandoUsuario = false
            }
        }
    }

    private fun hayInternet(): Boolean = runCatching {
        val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        cm?.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(false)

    private companion object {
        /** Con acceso completo, verificar con Google Play como mucho cada 6 horas. */
        const val INTERVALO_VERIFICACION_MS = 6L * 60 * 60 * 1000
    }
}
