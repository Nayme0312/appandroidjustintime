package com.example.unsuspiro

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.unsuspiro.asistente.Asistente
import com.example.unsuspiro.asistente.EjecutorApp
import com.example.unsuspiro.asistente.FuenteDatosApp
import com.example.unsuspiro.ui.theme.FondoGrisVerdoso
import com.example.unsuspiro.ui.theme.NeonVerde
import com.example.unsuspiro.ui.theme.TarjetaDashboard
import com.example.unsuspiro.ui.theme.TextoSecundarioDash
import com.example.unsuspiro.ui.theme.UnsuspiroTheme
import com.example.unsuspiro.ui.theme.TemaOscuroJit

/** Valor de [MainActivity] `formulario`: formulario cerrado. */
private const val SIN_FORMULARIO = -1L
/** Valor de `formulario`: formulario abierto para un medicamento nuevo. */
private const val NUEVO = 0L

class MainActivity : ComponentActivity() {

    private val vm: SesionViewModel by viewModels()
    // Asistente de voz (motor por reglas, fases 1-3): mantener presionado el micrófono central.
    private val asistente: AsistenteViewModel by viewModels()
    // Journaling: entradas guardadas solo en este teléfono, aparte de todo lo demás.
    private val diario: DiarioViewModel by viewModels()
    // PIN propio de Journaling: no tiene que ver con el inicio de sesión de la app.
    private val pinDiario: PinDiarioViewModel by viewModels()

    override fun onStart() {
        super.onStart()
        // Cada vez que la app vuelve al frente: ¿sigue permitida esta versión? (Remote Config)
        lifecycleScope.launch { VersionObligatoria.verificar(applicationContext) }
        // Al volver a la app: verificar la suscripción con Google Play si toca (regla de 30 días).
        vm.verificarSuscripcion()
    }

    override fun onResume() {
        super.onResume()
        // Al arrancar y al volver al frente: ¿la cuenta sigue existiendo en Firebase?
        vm.comprobarUsuarioFirebase()
        // Al abrir o volver a la app: quita los recordatorios de días anteriores (no toca los de
        // hoy ni arma alarmas). Rápido y nunca lanza.
        RecordatoriosCita.limpiarDiasPasados(applicationContext)
        // ¿Llegó el recordatorio nocturno mientras la app no se veía? Íconos flotantes, una vez.
        AvisoNocturno.efectoAlVolver(applicationContext)
        // Reseña de Google Play: solo si ya hay 3 tomas confirmadas y nunca se pidió
        // (por ejemplo, confirmadas desde la pantalla de alarma, que se cierra sola).
        InAppReviewHelper.intentarSolicitar(this)
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // ¿Se abrió tocando el recordatorio nocturno? (Al girar la pantalla no se repite.)
        if (savedInstanceState == null) AvisoNocturno.efectoAlAbrir(this, intent)
        val desdeAvisoNocturno = savedInstanceState == null && AvisoNocturno.abiertaDesdeAviso(intent)
        // Con lo último guardado: una versión bloqueada no llega a mostrar la app ni un instante.
        VersionObligatoria.cargar(this)
        // Acento elegido en Ajustes (solo colores de resalte; los fondos oscuros no cambian).
        com.example.unsuspiro.ui.theme.AcentoApp.cargar(this)
        // El asistente lee y escribe solo con las funciones que ya usan las pantallas.
        // (sesionVm: las funciones no guardan la Activity, solo el ViewModel.)
        val sesionVm = vm
        asistente.conectar(
            Asistente(
                FuenteDatosApp(this) { sesionVm.sesion.value },
                EjecutorApp(this, sesionVm) { sesionVm.acceso.value == AccesoPremium.COMPLETO }
            )
        )
        // Barras transparentes con íconos oscuros: las pantallas son claras aunque el
        // sistema esté en modo oscuro. Suscripción (fondo negro) los cambia a claros.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        setContent {
            UnsuspiroTheme {
                // Contenedor raíz: la app y, encima, la nieve navideña (solo en temporada).
                Box(Modifier.fillMaxSize()) {
                // Actualización obligatoria: si la versión instalada ya no se permite, solo se
                // ve la pantalla de "Actualizar ahora" (sin Atrás ni Cerrar).
                val bloqueada by VersionObligatoria.bloqueada.collectAsStateWithLifecycle()
                if (bloqueada) {
                    PantallaActualizacionObligatoria()
                } else {
                // StateFlow del ViewModel: toda escritura en DataStore (agregar, editar,
                // eliminar, marcar) se refleja aquí sola y el Dashboard se recalcula.
                val sesion by vm.sesion.collectAsStateWithLifecycle()
                // Suscripción + regla de 30 días sin conexión (ver ReglaSuscripcion).
                // En modo pruebas (APK debug) [acceso] siempre es COMPLETO.
                val acceso by vm.acceso.collectAsStateWithLifecycle()
                val accesoReal by vm.accesoReal.collectAsStateWithLifecycle()
                val verificando by vm.verificando.collectAsStateWithLifecycle()
                // Prueba gratuita de 24 h (Firestore): consulta en curso.
                val verificandoPrueba by vm.verificandoPrueba.collectAsStateWithLifecycle()
                // Avisos del ViewModel (por ejemplo, una eliminación que no se pudo guardar).
                LaunchedEffect(Unit) {
                    vm.avisos.collect {
                        android.widget.Toast.makeText(this@MainActivity, it, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                // SIN_FORMULARIO, NUEVO, o el id del medicamento que se está editando.
                // rememberSaveable: sobrevive a la rotación de pantalla.
                var formulario by rememberSaveable { mutableLongStateOf(SIN_FORMULARIO) }
                var historialAbierto by rememberSaveable { mutableStateOf(false) }
                // Recordatorio de cita o vacuna creado a mano (botón "Recordatorio" de la barra).
                var citaAbierta by rememberSaveable { mutableStateOf(false) }
                // Se tocó el recordatorio nocturno: falta abrir la pantalla de crear recordatorios.
                var programarManana by rememberSaveable { mutableStateOf(desdeAvisoNocturno) }
                // Hoja o diálogo del Dashboard; la barra inferior también los abre.
                var dialogo by rememberSaveable { mutableStateOf(Dialogo.Ninguno) }
                // Planes Premium flotando sobre la app (paywall contextual).
                var planesAbiertos by rememberSaveable { mutableStateOf(false) }
                // Analytics: desde dónde se abrieron los planes y si ya se contó esta apertura
                // (rememberSaveable: girar el teléfono no repite paywall_view).
                var origenPlanes by rememberSaveable { mutableStateOf("") }
                var paywallContado by rememberSaveable { mutableStateOf(false) }
                // El aviso de "alarmas pausadas" sale una sola vez por apertura de la app.
                var avisoPausadasVisto by rememberSaveable { mutableStateOf(false) }
                // Pantalla del asistente de voz, sobre la app (la barra sigue debajo).
                var asistenteAbierto by rememberSaveable { mutableStateOf(false) }
                // Otra cuenta (o sesión cerrada): el asistente olvida la conversación y se cierra.
                val cuentaAsistente = sesion?.takeIf { it.sesionIniciada }?.uid
                LaunchedEffect(cuentaAsistente) {
                    if (asistente.usarCuenta(cuentaAsistente)) asistenteAbierto = false
                }

                // Pantalla de Journaling (tarjeta del Dashboard).
                var diarioAbierto by rememberSaveable { mutableStateOf(false) }
                // Cada cuenta tiene su propio diario: al cambiar (o cerrar sesión) se cierra.
                val sesionLeida = sesion != null
                val cuentaDiario = sesion?.takeIf { it.sesionIniciada }?.let {
                    it.correo?.trim()?.lowercase(java.util.Locale.ROOT)?.ifEmpty { null } ?: it.uid ?: "local"
                }
                LaunchedEffect(sesionLeida, cuentaDiario) {
                    if (sesionLeida) {
                        pinDiario.usarCuenta(cuentaDiario)
                        if (diario.usarCuenta(cuentaDiario)) diarioAbierto = false
                    }
                }
                // Al salir de Journaling (Atrás u otra pestaña) se vuelve a pedir el PIN.
                LaunchedEffect(diarioAbierto) { if (!diarioAbierto) pinDiario.bloquear() }
                // Pagó pero hay que volver a verificar con Google Play: esa pantalla tapa toda la
                // app. Se cierra Journaling (y con eso su PIN) para que, al verificar, no vuelva
                // a aparecer abierto sin pedir el PIN.
                LaunchedEffect(acceso) {
                    if (acceso == AccesoPremium.VERIFICACION_REQUERIDA) {
                        diarioAbierto = false
                        pinDiario.bloquear()
                    }
                }

                val s = sesion
                // Recordatorios que aún no suenan: necesitan los mismos permisos que las tomas.
                val versionCitas by RecordatoriosCita.version.collectAsStateWithLifecycle()
                val hayRecordatorios = remember(versionCitas) {
                    RecordatoriosCita.leer(applicationContext).any { it.sonoMs == 0L }
                }
                // Pide los permisos de la alarma solo en el Dashboard y si ya hay medicinas o
                // recordatorios. Antes, quien solo tenía recordatorios nunca los daba y sus avisos
                // pasaban en silencio.
                AvisoPermisosAlarmas(
                    mostrar = s != null && s.sesionIniciada && acceso == AccesoPremium.COMPLETO &&
                        formulario == SIN_FORMULARIO && !historialAbierto &&
                        (s.medicamentos.isNotEmpty() || hayRecordatorios),
                    // El micrófono solo se pide si el asistente de voz está activo, y para
                    // apagar la alarma de una medicina ("ya me la tomé").
                    pedirMicrofono = s?.vozActiva == true && s.medicamentos.isNotEmpty()
                )
                when {
                    s == null || (s.sesionIniciada && acceso == null) -> {
                        IconosBarrasSistema(oscuros = true)
                        Box(Modifier.fillMaxSize().background(FondoGrisVerdoso))
                    }

                    // Sesión cerrada: Login, pero los datos siguen guardados (ver SessionManager.cerrarSesion).
                    !s.sesionIniciada || s.nombre.isNullOrBlank() -> LoginScreen(onLoginExitoso = vm::iniciarSesion)

                    // Primer acceso sin nombre real (correo → "Campeón"): se pide una sola vez
                    // para que la voz lo use en los avisos. "Ahora no" no vuelve a preguntar.
                    MensajeVoz.primerNombre(s.nombre) == null && !s.nombrePreguntado -> PantallaPedirNombre(
                        onGuardar = { vm.responderNombreInicial(it) },
                        onAhoraNo = { vm.responderNombreInicial(null) }
                    )

                    // Pagó, pero lleva 30 días o más sin verificar con Google Play (sin internet):
                    // las funciones premium quedan bloqueadas hasta reconectar.
                    acceso == AccesoPremium.VERIFICACION_REQUERIDA -> PantallaVerificarSuscripcion(
                        verificando = verificando,
                        onVerificar = { vm.verificarSuscripcion(forzar = true) }
                    )

                    else -> {
                        // Freemium: sin Premium se entra al Dashboard igual, pero las funciones
                        // protegidas (Medicinas, Recordatorios, Asistente, dictado, voz, Journaling) abren los planes.
                        // En modo pruebas nunca se bloquea (acceso es COMPLETO).
                        val bloqueado = acceso == AccesoPremium.SIN_SUSCRIPCION
                        // Sin plan: dentro de la prueba gratuita de 24 h el acceso ya es COMPLETO.
                        // Pasadas las 24 h (o sin poder verificarla nunca) se abren los planes
                        // con el aviso de pausa. Mientras se consulta Firestore por primera vez
                        // no se abren los planes: se avisa que se está verificando.
                        fun bloqueadoAhora(origen: String) {
                            if (verificandoPrueba && s.prueba == null) {
                                android.widget.Toast.makeText(
                                    this@MainActivity, R.string.prueba_verificando, android.widget.Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                origenPlanes = origen
                                planesAbiertos = true
                                vm.reintentarPrueba()
                            }
                        }
                        fun protegido(origen: String, accion: () -> Unit) {
                            if (bloqueado) bloqueadoAhora(origen) else accion()
                        }
                        // Pantallas principales: la barra inferior queda fija y solo cambia el contenido.
                        val activa = when {
                            formulario != SIN_FORMULARIO -> Pestaña.Medicinas
                            citaAbierta -> Pestaña.Recordatorio
                            historialAbierto || dialogo == Dialogo.Ajustes -> Pestaña.Ajustes
                            else -> Pestaña.Inicio
                        }
                        fun irAInicio() {
                            formulario = SIN_FORMULARIO
                            historialAbierto = false
                            citaAbierta = false
                            diarioAbierto = false
                        }
                        // Desde el recordatorio nocturno: igual que tocar la pestaña Recordatorio,
                        // con la misma regla Premium. Una sola vez.
                        LaunchedEffect(programarManana) {
                            if (programarManana) {
                                programarManana = false
                                protegido(Metricas.ORIGEN_RECORDATORIO) { irAInicio(); dialogo = Dialogo.Ninguno; citaAbierta = true }
                            }
                        }
                        // Journaling es Premium: sin plan y fuera de la prueba de 24 h no se entra.
                        // Si vence (o se pierde el acceso) estando dentro, se cierra el módulo
                        // (y su PIN) y se abren los planes. Lo guardado no se toca.
                        LaunchedEffect(bloqueado, diarioAbierto) {
                            if (bloqueado && diarioAbierto) {
                                diarioAbierto = false
                                bloqueadoAhora(Metricas.ORIGEN_DIARIO)
                            }
                        }
                        val permisoMicrofono = rememberPermisoMicrofono()
                        // Journaling se ve solo si ninguna de las pantallas que van antes en el
                        // `when` de abajo está abierta: mismo orden, para no ocultar la barra en otra.
                        val enDiario = diarioAbierto && !historialAbierto && formulario == SIN_FORMULARIO &&
                            !citaAbierta && dialogo != Dialogo.Ajustes
                        MarcoNavegacion(
                            activa = activa,
                            // Dentro de Journaling (PIN, galería, crear diario, editor) no hay barra
                            // inferior; al salir (Atrás, flecha o cambio de cuenta) vuelve sola.
                            barraVisible = !enDiario,
                            pantalla = when {
                                formulario != SIN_FORMULARIO -> "formulario"
                                citaAbierta -> "recordatorio"
                                historialAbierto -> "historial"
                                dialogo == Dialogo.Ajustes -> "ajustes"
                                diarioAbierto -> "diario"
                                else -> "inicio"
                            },
                            onPestaña = { p ->
                                when (p) {
                                    Pestaña.Inicio -> { irAInicio(); dialogo = Dialogo.Ninguno }
                                    Pestaña.Medicinas -> protegido(Metricas.ORIGEN_MEDICINAS) {
                                        if (formulario == SIN_FORMULARIO) {
                                            citaAbierta = false
                                            historialAbierto = false
                                            diarioAbierto = false
                                            dialogo = Dialogo.Ninguno
                                            formulario = NUEVO
                                        }
                                    }
                                    // Recordatorio de cita/vacuna: pantalla propia, aparte de las medicinas.
                                    // Premium, igual que Medicinas: sin plan activo abre los planes.
                                    Pestaña.Recordatorio -> protegido(Metricas.ORIGEN_RECORDATORIO) { irAInicio(); dialogo = Dialogo.Ninguno; citaAbierta = true }
                                    Pestaña.Ajustes -> { irAInicio(); dialogo = Dialogo.Ajustes }
                                }
                            },
                            // Asistente de voz (Premium): mantener presionado para hablar, soltar
                            // para enviar. Sin permiso del micrófono se abre la pantalla y se
                            // pide; esa pulsación no graba.
                            onMicPulsar = {
                                protegido(ORIGEN_ASISTENTE) {
                                    if (!asistenteAbierto) asistente.preparar()
                                    asistenteAbierto = true
                                    if (permisoMicrofono.asegurar()) asistente.pulsar()
                                }
                            },
                            onMicSoltar = asistente::soltar
                        ) {
                            when {
                                historialAbierto -> {
                                    BackHandler { historialAbierto = false }
                                    PantallaHistorial(
                                        historial = s.historial,
                                        medicamentos = s.medicamentos,
                                        onVolver = { historialAbierto = false },
                                        onAbrir = vm::revisarHistorial
                                    )
                                }

                                formulario != SIN_FORMULARIO -> {
                                    val editando = s.medicamentos.firstOrNull { it.id == formulario }
                                    BackHandler { formulario = SIN_FORMULARIO }
                                    // key: si se pasa de editar uno a otro, el formulario arranca limpio.
                                    key(formulario) {
                                        // Tema oscuro con el acento elegido en Ajustes.
                                        TemaOscuroJit {
                                        PantallaAgregarMedicamento(
                                            medicamentoInicial = editando,
                                            onVolver = { formulario = SIN_FORMULARIO },
                                            onMedicamentoGuardado = { med ->
                                                vm.guardarMedicamento(med)
                                                formulario = SIN_FORMULARIO
                                            }
                                        )
                                        }
                                    }
                                }

                                citaAbierta -> {
                                    BackHandler { citaAbierta = false }
                                    TemaOscuroJit { PantallaRecordatorioCita(onVolver = { citaAbierta = false }) }
                                }

                                // Ajustes a pantalla completa. Se queda abierto debajo del
                                // Historial: al volver de él se regresa aquí.
                                dialogo == Dialogo.Ajustes -> {
                                    BackHandler { dialogo = Dialogo.Ninguno }
                                    PantallaAjustes(
                                        nombrePaciente = s.nombre,
                                        correo = s.correo,
                                        vozActiva = s.vozActiva,
                                        onCambiarNombre = vm::cambiarNombre,
                                        // Encender el asistente de voz es Premium; apagarlo, no.
                                        onCambiarVoz = { activa ->
                                            if (activa) protegido(Metricas.ORIGEN_VOZ_AJUSTES) { vm.cambiarVoz(true) } else vm.cambiarVoz(false)
                                        },
                                        onProbarVoz = { protegido(Metricas.ORIGEN_VOZ_AJUSTES, vm::probarVoz) },
                                        onAbrirHistorial = { historialAbierto = true },
                                        historialActivo = s.historialActivo,
                                        onCambiarHistorial = vm::cambiarHistorialActivo,
                                        onCerrarSesion = vm::cerrarSesion,
                                        onVolver = { dialogo = Dialogo.Ninguno },
                                        // Sin Premium se ofrece ver los planes; en modo pruebas
                                        // siempre, para poder revisar la pantalla de planes.
                                        onVerPlanes = if (vm.modoPruebas || accesoReal == AccesoPremium.SIN_SUSCRIPCION) {
                                            { origenPlanes = Metricas.ORIGEN_AJUSTES; planesAbiertos = true }
                                        } else null,
                                        planesEnModoPruebas = vm.modoPruebas,
                                        // Copia de Journaling: misma cuenta que su diario y su PIN.
                                        // Libre aunque no haya plan (solo pide el PIN): siempre se
                                        // pueden sacar los diarios.
                                        cuentaDiario = cuentaDiario,
                                        onExportarDiario = diario::exportarCopia,
                                        onImportarDiario = diario::importarCopia
                                    )
                                }

                                // Journaling: se abre desde su tarjeta; Atrás vuelve al Dashboard.
                                diarioAbierto -> {
                                    BackHandler { diarioAbierto = false }
                                    TemaOscuroJit {
                                        PuertaDiario(pinDiario, onVolver = { diarioAbierto = false }) {
                                            PantallaDiario(diario, pinDiario, onVolver = { diarioAbierto = false }, nombreUsuario = sesion?.nombre)
                                        }
                                    }
                                }

                                else -> PantallaInicio(
                                    nombrePaciente = s.nombre,
                                    medicamentos = s.medicamentos,
                                    tomadas = s.tomadas,
                                    onMarcarTomada = { clave ->
                                        vm.marcarTomada(clave)
                                        // Solo cuenta si la toma de verdad se podía marcar (misma regla del ViewModel).
                                        val instante = clave.substringAfter('@').toLongOrNull()
                                        if (instante == null || ListaHoy.sePuedeMarcar(instante, System.currentTimeMillis())) {
                                            InAppReviewHelper.registrarConfirmacion(this@MainActivity)
                                            InAppReviewHelper.intentarSolicitar(this@MainActivity)
                                        }
                                    },
                                    onDesmarcarTomada = vm::desmarcarTomada,
                                    onIrAgregarMedicamento = { protegido(Metricas.ORIGEN_MEDICINAS) { dialogo = Dialogo.Ninguno; formulario = NUEVO } },
                                    onEditarMedicamento = { id -> protegido(Metricas.ORIGEN_MEDICINAS) { formulario = id } },
                                    onEliminarMedicamento = vm::eliminarMedicamento,
                                    historial = s.historial,
                                    dialogo = dialogo,
                                    onDialogo = { d -> dialogo = d },
                                    mascotaVisible = !asistenteAbierto && !planesAbiertos,
                                    // Premium: el plan se revisa antes de entrar y antes del PIN.
                                    onAbrirDiario = { protegido(Metricas.ORIGEN_DIARIO) { diarioAbierto = true } }
                                )
                            }
                        }

                        CierreAutomaticoAsistente(asistente, asistenteAbierto) { asistenteAbierto = false }
                        if (asistenteAbierto) {
                            val estadoVoz by asistente.estado.collectAsStateWithLifecycle()
                            PantallaAsistenteVoz(
                                estado = estadoVoz,
                                onPulsar = {
                                    protegido(ORIGEN_ASISTENTE) {
                                        if (permisoMicrofono.asegurar()) asistente.pulsar()
                                    }
                                },
                                onSoltar = asistente::soltar,
                                onCallar = asistente::callar,
                                // Primero se quita el panel; luego se corta y limpia todo (escucha, voz y propuesta).
                                onCerrar = { asistenteAbierto = false; asistente.cerrar() },
                                onSegundoPlano = asistente::detenerTodo,
                                onDecir = { texto -> protegido(ORIGEN_ASISTENTE) { asistente.decir(texto) } }
                            )
                        }

                        // Tenía medicinas pero ya no hay Premium: avisar que las alarmas no suenan.
                        if (bloqueado && s.medicamentos.isNotEmpty() && !avisoPausadasVisto && !planesAbiertos) {
                            AvisoAlarmasPausadas(
                                onVerPlanes = { avisoPausadasVisto = true; origenPlanes = Metricas.ORIGEN_AVISO_PAUSA; planesAbiertos = true },
                                onCerrar = { avisoPausadasVisto = true }
                            )
                        }

                        // paywall_view: una vez por apertura de los planes, con su origen.
                        LaunchedEffect(planesAbiertos) {
                            if (planesAbiertos && !paywallContado) {
                                paywallContado = true
                                Metricas.evento(
                                    this@MainActivity, Metricas.PAYWALL_VIEW,
                                    mapOf(Metricas.P_ORIGEN to origenPlanes.ifBlank { null })
                                )
                            } else if (!planesAbiertos) {
                                paywallContado = false
                            }
                        }

                        if (planesAbiertos) {
                            BackHandler { planesAbiertos = false }
                            Dialog(
                                onDismissRequest = { planesAbiertos = false },
                                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
                            ) {
                                PantallaSuscripcion(
                                    nombrePaciente = s.nombre,
                                    onPagoExitoso = {
                                        vm.activarSuscripcion()
                                        planesAbiertos = false
                                    },
                                    onCerrar = { planesAbiertos = false },
                                    // Sin plan y fuera de la prueba de 24 h: aviso de pausa arriba de los planes.
                                    avisoPausa = if (bloqueado) stringResource(R.string.prueba_pausa_mensaje) else null
                                )
                            }
                        }
                    }
                }
                }
                // Capa superior que no recibe toques (ver EfectoNieveNavidad). Se evalúa al
                // abrir la app: tras el 7 de enero de 2027 deja de aparecer sola.
                if (remember { esTemporadaNavidenaHoy() }) EfectoNieveNavidad()
                // Íconos flotantes: solo con el recordatorio nocturno. Tampoco recibe toques.
                EfectoIconosNocturno()
                }
            }
        }
    }
}

/**
 * Al agregar un medicamento o crear un recordatorio con el asistente, su ventana se cierra en
 * ese instante ([onCerrarVentana]) y la voz termina de confirmar. Cuando acaba de hablar se
 * libera todo, igual que con la "X". Si no entendió, falló o pregunta algo, no se cierra.
 *
 * Sin conexión a internet, la ventana sigue abierta mientras dice el aviso y se cierra al terminar.
 */
@Composable
private fun CierreAutomaticoAsistente(asistente: AsistenteViewModel, abierto: Boolean, onCerrarVentana: () -> Unit) {
    val estado by asistente.estado.collectAsStateWithLifecycle()
    LaunchedEffect(estado.agregado) { if (estado.agregado) onCerrarVentana() }
    LaunchedEffect(estado.cerrar) {
        if (estado.cerrar) {
            onCerrarVentana()
            asistente.cerrar()
        }
    }
    // Sin la ventana, al salir de la app también se corta la voz (con ella lo hace la ventana).
    if (!abierto && estado.agregado) {
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { asistente.cerrar() }
    }
}

/** Aviso Dark Neon: hay medicinas guardadas pero sin Premium sus alarmas no suenan. */
@Composable
private fun AvisoAlarmasPausadas(onVerPlanes: () -> Unit, onCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = TarjetaDashboard,
        titleContentColor = Color.White,
        textContentColor = TextoSecundarioDash,
        title = { Text(stringResource(R.string.sus_alarmas_pausadas_titulo), fontWeight = FontWeight.Bold) },
        text = { Text(stringResource(R.string.sus_alarmas_pausadas_mensaje), fontSize = 17.sp) },
        confirmButton = {
            BotonTextoVivo(onClick = onVerPlanes) {
                Text(stringResource(R.string.sus_ver_planes), color = NeonVerde, fontWeight = FontWeight.Black, fontSize = 17.sp)
            }
        },
        dismissButton = {
            BotonTextoVivo(onClick = onCerrar) {
                Text(stringResource(R.string.sus_ahora_no), color = TextoSecundarioDash, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        }
    )
}
