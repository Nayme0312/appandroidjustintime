package com.example.unsuspiro

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.unsuspiro.asistente.Asistente
import com.example.unsuspiro.asistente.ConversationContext
import com.example.unsuspiro.asistente.Etapa
import com.example.unsuspiro.asistente.Operacion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** En qué está el asistente de voz. */
enum class FaseVoz { LISTO, ESCUCHANDO, PROCESANDO, HABLANDO }

/** Avisos propios de la voz (no son respuestas del asistente): se muestran y se dicen. */
enum class AvisoVoz { NO_SE_ESCUCHO, PULSACION_CORTA, SIN_PERMISO, NO_DISPONIBLE, SIN_CONEXION, ERROR }

data class EstadoVoz(
    val fase: FaseVoz = FaseVoz.LISTO,
    /** Lo que se va entendiendo y, al soltar, la frase completa. */
    val pregunta: String? = null,
    /** Respuesta del asistente (texto de pantalla). */
    val respuesta: String? = null,
    val aviso: AvisoVoz? = null,
    /** El asistente espera un "sí" o un "no" a una propuesta: se muestran los botones. */
    val esperaConfirmacion: Boolean = false,
    /**
     * Se completó con éxito agregar un medicamento o crear un recordatorio/cita y ya se dijo la
     * respuesta, o no hay conexión para escuchar y ya se avisó: la pantalla se cierra sola.
     * Nunca si no entendió, hubo otro fallo o espera un "sí"/"no".
     */
    val cerrar: Boolean = false,
    /**
     * Igual que [cerrar], pero desde el instante en que se guardó, cuando la respuesta apenas
     * empieza a decirse: la ventana se quita ya y la voz termina la frase.
     */
    val agregado: Boolean = false
)

/** Lo que entregó el micrófono. */
sealed interface ResultadoMicrofono {
    data class Texto(val texto: String) : ResultadoMicrofono
    data object SinPermiso : ResultadoMicrofono
    /** El reconocedor del teléfono necesitaba conexión y no la tuvo. */
    data object SinConexion : ResultadoMicrofono
    data object NoDisponible : ResultadoMicrofono
}

/** Micrófono del asistente (en Android: [EscuchaPulsada] con SpeechRecognizer). */
interface Microfono {
    /**
     * Escucha hasta que se llama [terminar] (el usuario soltó). Las pausas no cortan la
     * frase. [alParcial] recibe el texto que se va entendiendo. Cancelable.
     */
    suspend fun escuchar(alParcial: (String) -> Unit): ResultadoMicrofono

    /** El usuario soltó el botón: cerrar y entregar el texto. */
    fun terminar()
}

/** Voz del asistente (en Android: [LectorRespuestas] con TextToSpeech). */
interface Altavoz {
    /** Lee [texto] y vuelve cuando termina (o si se calla). Cancelable. */
    suspend fun hablar(texto: String)

    /**
     * Como [hablar], pero en el idioma de la app ([texto]) y no siempre en español. Si el
     * teléfono no tiene voz en ese idioma se dice [enEspanol].
     */
    suspend fun hablarEnIdiomaApp(texto: String, enEspanol: String) = hablar(texto)

    fun callar()
}

/**
 * Lógica de la voz del asistente, sin Android (ControlVozTest):
 * mantener pulsado → escuchar; soltar → [Asistente.responder] (motor por reglas, en el
 * teléfono) → mostrar y leer la respuesta.
 *
 * - Una frase a la vez: mientras escucha o procesa, pulsar no hace nada.
 * - Pulsar mientras habla corta la voz y empieza a escuchar otra frase.
 * - Si no se entendió nada, no se envía nada al asistente.
 * - El contexto de la conversación vive solo en memoria y caduca solo
 *   ([ConversationContext.DURACION_MS]). [olvidar] lo borra, con su propuesta pendiente.
 * - Las confirmaciones las decide el [Asistente] (fase 3): aquí solo se pasa la frase.
 *
 * Se usa desde el hilo principal (viewModelScope).
 */
class ControlVoz(
    private val alcance: CoroutineScope,
    private val microfono: Microfono,
    private val altavoz: Altavoz,
    private val asistente: () -> Asistente?,
    private val frase: (AvisoVoz) -> String,
    private val reloj: () -> Long = System::currentTimeMillis,
    /** Solo se consulta cuando la escucha falló o no dio texto, para decir la causa real. */
    private val hayInternet: () -> Boolean = { true },
    /** Se consulta al pulsar, antes de escuchar: false = el teléfono no tiene ninguna red. */
    private val hayRed: () -> Boolean = { true },
    /** Texto del aviso en el idioma de la app ([frase] siempre es en español). */
    private val fraseIdiomaApp: (AvisoVoz) -> String = frase
) {
    private val _estado = MutableStateFlow(EstadoVoz())
    val estado: StateFlow<EstadoVoz> = _estado.asStateFlow()

    /** Contexto de la conversación (solo en memoria). */
    var contexto: ConversationContext = ConversationContext.VACIO
        private set

    private var trabajo: Job? = null
    /** La respuesta que se está diciendo es de una creación exitosa: al terminar (o callarla) se cierra. */
    private var cerrarAlTerminar = false
    private var inicioPulsacion = 0L
    private var finPulsacion: Long? = null

    private val ocupado get() = _estado.value.fase.let { it == FaseVoz.ESCUCHANDO || it == FaseVoz.PROCESANDO }

    /**
     * El usuario empezó a mantener pulsado. Devuelve false si no se puede escuchar ahora
     * (ya escucha o está procesando una frase).
     */
    fun pulsar(): Boolean {
        if (ocupado) return false
        // Hablando: se corta la voz para escuchar la nueva frase (la persona sigue: no se cierra).
        cerrarAlTerminar = false
        trabajo?.cancel()
        altavoz.callar()

        // Sin red se avisa ya: no se abre el micrófono ni se espera a que falle.
        if (!hayRed()) {
            _estado.update { EstadoVoz(esperaConfirmacion = it.esperaConfirmacion) }
            trabajo = alcance.launch { avisarSinConexion() }
            return true
        }

        inicioPulsacion = reloj()
        finPulsacion = null
        _estado.update { EstadoVoz(fase = FaseVoz.ESCUCHANDO, pregunta = "", esperaConfirmacion = it.esperaConfirmacion) }
        trabajo = alcance.launch { escucharYResponder() }
        return true
    }

    /** El usuario soltó el botón: termina la escucha y se procesa lo que dijo. */
    fun soltar() {
        if (_estado.value.fase != FaseVoz.ESCUCHANDO || finPulsacion != null) return
        finPulsacion = reloj()
        microfono.terminar()
    }

    /**
     * Botones "Sí" / "No" de la pantalla: envían [texto] por el mismo camino que la voz.
     * Devuelve false si está escuchando o procesando.
     */
    fun decir(texto: String): Boolean {
        if (ocupado) return false
        cerrarAlTerminar = false
        trabajo?.cancel()
        altavoz.callar()
        trabajo = alcance.launch { responder(texto) }
        return true
    }

    /** Detiene la voz (botón "detener" o toque mientras habla). Conserva lo que hay en pantalla. */
    fun callar() {
        if (_estado.value.fase != FaseVoz.HABLANDO) return
        trabajo?.cancel()
        altavoz.callar()
        // Callar el "Paracetamol programado" también termina: se cierra igual.
        val cerrar = cerrarAlTerminar
        cerrarAlTerminar = false
        _estado.update { it.copy(fase = FaseVoz.LISTO, cerrar = cerrar) }
    }

    /** App en segundo plano, pantalla apagada o una alarma encima: corta escucha y voz. */
    fun detenerTodo() {
        cerrarAlTerminar = false
        trabajo?.cancel()
        trabajo = null
        altavoz.callar()
        // Cortado a mitad del aviso de "sin conexión": la ventana tampoco se queda abierta.
        _estado.update { it.copy(fase = FaseVoz.LISTO, cerrar = it.aviso == AvisoVoz.SIN_CONEXION) }
    }

    /**
     * Cerrar el asistente: corta todo y olvida la conversación, con cualquier propuesta
     * pendiente. Un "sí" posterior nunca confirma algo de antes.
     */
    fun olvidar() {
        detenerTodo()
        contexto = ConversationContext.VACIO
        _estado.value = EstadoVoz()
    }

    private suspend fun escucharYResponder() {
        val oido = microfono.escuchar { parcial ->
            _estado.update { if (it.fase == FaseVoz.ESCUCHANDO) it.copy(pregunta = parcial) else it }
        }
        when (oido) {
            ResultadoMicrofono.SinPermiso -> return avisar(AvisoVoz.SIN_PERMISO)
            // Sin internet, algunos teléfonos responden "no disponible" en vez de "sin conexión".
            ResultadoMicrofono.NoDisponible ->
                return if (hayInternet()) avisar(AvisoVoz.NO_DISPONIBLE) else avisarSinConexion()
            ResultadoMicrofono.SinConexion -> return avisarSinConexion()
            is ResultadoMicrofono.Texto -> Unit
        }
        val texto = oido.texto.trim()
        if (texto.isEmpty()) {
            val duracion = (finPulsacion ?: reloj()) - inicioPulsacion
            return when {
                duracion < PULSACION_MINIMA_MS -> avisar(AvisoVoz.PULSACION_CORTA)
                !hayInternet() -> avisarSinConexion()
                else -> avisar(AvisoVoz.NO_SE_ESCUCHO)
            }
        }
        responder(texto)
    }

    /** Pasa [texto] al asistente, muestra la respuesta y la lee. */
    private suspend fun responder(texto: String) {
        _estado.value = EstadoVoz(fase = FaseVoz.PROCESANDO, pregunta = texto)
        val a = asistente() ?: return avisar(AvisoVoz.ERROR)
        val turno = try {
            a.responder(texto, reloj(), contexto)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // El asistente no debería fallar, pero nunca se queda "procesando" ni conserva
            // una propuesta que ya no se puede confirmar con seguridad.
            contexto = contexto.copy(propuesta = null, pendiente = null)
            return avisar(AvisoVoz.ERROR)
        }
        contexto = turno.contexto
        val confirmar = turno.contexto.propuesta?.etapa.let { it == Etapa.CONFIRMAR || it == Etapa.CONFIRMAR_OTRA_VEZ }
        // Solo agregar/crear completado con éxito (el asistente solo marca [Asistente.Turno.ejecutada] si se hizo).
        val creo = !confirmar && turno.ejecutada.let { it is Operacion.AgregarMedicamento || it is Operacion.CrearRecordatorio }
        cerrarAlTerminar = creo
        _estado.update { it.copy(fase = FaseVoz.HABLANDO, respuesta = turno.texto, aviso = null, esperaConfirmacion = confirmar, agregado = creo) }
        altavoz.hablar(TextoHablado.paraVoz(turno.texto))
        cerrarAlTerminar = false
        _estado.update { it.copy(fase = FaseVoz.LISTO, cerrar = creo) }
    }

    /**
     * Sin internet: muestra y dice el aviso en el idioma de la app con la ventana abierta, y la
     * cierra justo al terminar de hablar (o si la persona lo calla).
     *
     * Plan B: si el motor de voz nunca avisa que terminó, se cierra a los [SIN_CONEXION_MAXIMO_MS];
     * si no hay voz, queda en pantalla [SIN_CONEXION_MINIMO_MS] para poder leerlo.
     */
    private suspend fun avisarSinConexion() {
        val aviso = AvisoVoz.SIN_CONEXION
        cerrarAlTerminar = true
        _estado.update { it.copy(fase = FaseVoz.HABLANDO, aviso = aviso, respuesta = null) }
        val inicio = reloj()
        withTimeoutOrNull(SIN_CONEXION_MAXIMO_MS) { altavoz.hablarEnIdiomaApp(fraseIdiomaApp(aviso), frase(aviso)) }
        val falta = SIN_CONEXION_MINIMO_MS - (reloj() - inicio)
        if (falta > 0) delay(falta.coerceAtMost(SIN_CONEXION_MINIMO_MS))
        cerrarAlTerminar = false
        _estado.update { it.copy(fase = FaseVoz.LISTO, cerrar = true) }
    }

    /** Muestra el aviso y lo dice en voz alta; queda en pantalla hasta la próxima frase. */
    private suspend fun avisar(aviso: AvisoVoz) {
        _estado.update { it.copy(fase = FaseVoz.HABLANDO, aviso = aviso, respuesta = null) }
        altavoz.hablar(frase(aviso))
        _estado.update { it.copy(fase = FaseVoz.LISTO) }
    }

    companion object {
        /** Menos que esto entre pulsar y soltar, sin texto, es un toque: "mantén presionado". */
        const val PULSACION_MINIMA_MS = 600L
        /** Aviso de "sin conexión": nunca más que esto, aunque el motor de voz no responda. */
        const val SIN_CONEXION_MAXIMO_MS = 10_000L
        /** Y nunca menos, para alcanzar a leerlo si el teléfono no tiene voz. */
        const val SIN_CONEXION_MINIMO_MS = 3_000L
    }
}

/** Texto (pantalla) de cada aviso. */
@StringRes
fun recursoAviso(aviso: AvisoVoz): Int = when (aviso) {
    AvisoVoz.NO_SE_ESCUCHO -> R.string.asistente_aviso_no_escuche
    AvisoVoz.PULSACION_CORTA -> R.string.asistente_aviso_pulsacion_corta
    AvisoVoz.SIN_PERMISO -> R.string.asistente_aviso_sin_permiso
    AvisoVoz.NO_DISPONIBLE -> R.string.asistente_aviso_microfono
    AvisoVoz.SIN_CONEXION -> R.string.asistente_aviso_sin_conexion
    AvisoVoz.ERROR -> R.string.asistente_aviso_error
}

/**
 * ¿El teléfono tiene alguna red con salida a internet? Respuesta inmediata del sistema, sin
 * conectarse a nada. No exige que Android ya la haya validado: recién conectado, o en redes que
 * bloquean esa comprobación, el asistente sí puede funcionar.
 */
private fun hayRed(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
    val red = cm.activeNetwork ?: return false
    return cm.getNetworkCapabilities(red)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}

/**
 * ViewModel del asistente de voz. El [Asistente] (con los datos y las funciones reales de la
 * app) lo conecta MainActivity con [conectar]: así este ViewModel no guarda la Activity.
 */
class AsistenteViewModel(app: Application) : AndroidViewModel(app) {

    private val escucha = EscuchaPulsada(app)
    private val lector = LectorRespuestas(app)
    private var asistente: Asistente? = null

    /** Los avisos se dicen en español, como las respuestas (la voz del asistente es en español). */
    private val textosEspanol = app.createConfigurationContext(
        Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag("es")) }
    )

    private val control = ControlVoz(
        alcance = viewModelScope,
        microfono = escucha,
        altavoz = lector,
        asistente = { asistente },
        frase = { textosEspanol.getString(recursoAviso(it)) },
        hayInternet = { VerificadorSuscripcion.hayInternet(app) },
        hayRed = { hayRed(app) },
        fraseIdiomaApp = { app.getString(recursoAviso(it)) }
    )

    val estado: StateFlow<EstadoVoz> = control.estado

    fun conectar(a: Asistente) {
        asistente = a
    }

    private var cuenta: String? = null
    private var cuentaVista = false

    /**
     * Cuenta con la que se usa el asistente. Si cambia (otra persona o sesión cerrada), se
     * olvida la conversación: nunca se mezcla con la de otra cuenta. Devuelve true si cambió.
     */
    fun usarCuenta(uid: String?): Boolean {
        if (cuentaVista && uid == cuenta) return false
        val habiaOtra = cuentaVista
        cuentaVista = true
        cuenta = uid
        cerrar()
        return habiaOtra
    }

    /** Arranca TextToSpeech al abrir la pantalla, para no esperar al responder. */
    fun preparar() = lector.preparar()

    fun pulsar(): Boolean = control.pulsar()

    fun soltar() = control.soltar()

    fun decir(texto: String) = control.decir(texto)

    fun callar() = control.callar()

    fun detenerTodo() = control.detenerTodo()

    /** Cerrar la pantalla: olvida la conversación y libera micrófono y voz. */
    fun cerrar() {
        control.olvidar()
        escucha.liberar()
        lector.liberar()
    }

    override fun onCleared() {
        control.olvidar()
        escucha.liberar()
        lector.liberar()
    }
}
