package com.example.unsuspiro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material3.CircularProgressIndicator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.unsuspiro.ui.theme.AcentoApp
import com.example.unsuspiro.ui.theme.OpcionAcento
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarRate
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Tipografia
import com.example.unsuspiro.ui.theme.BordeDashboard
import com.example.unsuspiro.ui.theme.FilaDashboard
import com.example.unsuspiro.ui.theme.FondoDashboard
import com.example.unsuspiro.ui.theme.NeonVerde
import com.example.unsuspiro.ui.theme.RojoErrorNeon
import com.example.unsuspiro.ui.theme.TarjetaDashboard
import com.example.unsuspiro.ui.theme.TextoSecundarioDash

private val FormaSeccion = RoundedCornerShape(20.dp)

/**
 * Ajustes a pantalla completa, en lista vertical "Dark Neon": cuenta, historial, asistente
 * de voz (interruptor y probarla) y cerrar sesión.
 */
@Composable
fun PantallaAjustes(
    nombrePaciente: String,
    correo: String?,
    vozActiva: Boolean,
    onCambiarNombre: (String) -> Unit,
    onCambiarVoz: (Boolean) -> Unit,
    onProbarVoz: () -> Unit,
    onAbrirHistorial: () -> Unit,
    /** Interruptor "Guardar historial" (apagado por defecto). */
    historialActivo: Boolean,
    onCambiarHistorial: (Boolean) -> Unit,
    onCerrarSesion: () -> Unit,
    onVolver: () -> Unit,
    /** Abre los planes Premium; null = la fila no se muestra (ya tiene Premium). */
    onVerPlanes: (() -> Unit)? = null,
    /** La fila de planes es solo una vista previa del modo pruebas. */
    planesEnModoPruebas: Boolean = false,
    /** Cuenta de Journaling (la misma que usa su PIN); null = sin sesión: no se muestra la copia. */
    cuentaDiario: String? = null,
    /** Escribe la copia de Journaling en el archivo elegido ([DiarioViewModel.exportarCopia]). */
    onExportarDiario: (Uri, (ResultadoCopia) -> Unit) -> Unit = { _, alTerminar -> alTerminar(ResultadoCopia.Error) },
    /** Importa la copia del archivo elegido ([DiarioViewModel.importarCopia]). */
    onImportarDiario: (Uri, (ResultadoCopia) -> Unit) -> Unit = { _, alTerminar -> alTerminar(ResultadoCopia.Error) }
) {
    IconosBarrasSistema(oscuros = false) // fondo oscuro: íconos claros
    var confirmarCierre by rememberSaveable { mutableStateOf(false) }
    var editandoNombre by rememberSaveable { mutableStateOf(false) }

    // Foto de perfil (de la cuenta): se elige aquí y también la muestran las Notas rápidas.
    val contextoFoto = LocalContext.current
    val alcanceFoto = rememberCoroutineScope()
    val fotoPerfil = recordarFotoPerfil(cuentaDiario)
    val elegirFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val de = cuentaDiario
        if (uri != null && de != null) alcanceFoto.launch {
            val bien = withContext(Dispatchers.IO) { runCatching { FotoPerfil.guardar(contextoFoto, de, uri) }.isSuccess }
            FotoPerfil.avisarCambio()
            if (!bien) Toast.makeText(contextoFoto, R.string.ajustes_foto_error, Toast.LENGTH_LONG).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FondoDashboard)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // ── Barra superior ──
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 8.dp)
        ) {
            IconButton(onClick = onVolver, modifier = Modifier.size(56.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.ajustes_volver), tint = Color.White, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(R.string.ajustes_titulo),
                color = Color.White, fontSize = Tipografia.tituloPantalla, fontWeight = Tipografia.pesoTitulo,
                modifier = Modifier.semantics { heading() }
            )
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 24.dp + LocalReservaBarra.current) // la barra inferior no tapa nada
        ) {
            // Primero la tarjeta de cuenta (foto, nombre con su botón de editar).
            TarjetaCuenta(
                nombrePaciente, correo, onEditar = { editandoNombre = true },
                foto = fotoPerfil,
                // Sin sesión no hay de quién guardar la foto: se muestra solo la inicial.
                onElegirFoto = if (cuentaDiario != null) {
                    { elegirFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                } else null,
                onQuitarFoto = {
                    val de = cuentaDiario
                    if (de != null) alcanceFoto.launch {
                        withContext(Dispatchers.IO) { FotoPerfil.borrar(contextoFoto, de) }
                        FotoPerfil.avisarCambio()
                    }
                }
            )

            // ── Plan Premium: segundo, justo debajo de la cuenta, si todavía no ha escogido un plan (o en modo pruebas) ──
            if (onVerPlanes != null) {
                TituloSeccionAjustes(stringResource(R.string.ajustes_seccion_plan))
                Seccion {
                    FilaAjuste(
                        icono = Icons.Rounded.Star,
                        titulo = stringResource(R.string.ajustes_planes_titulo),
                        subtitulo = stringResource(R.string.ajustes_planes_subtitulo),
                        onClick = onVerPlanes
                    ) { Flecha() }
                }
            }

            // ── Actividad ──
            TituloSeccionAjustes(stringResource(R.string.ajustes_seccion_actividad))
            Seccion {
                FilaAjuste(
                    icono = Icons.Rounded.History,
                    titulo = stringResource(R.string.ajustes_historial_titulo),
                    subtitulo = stringResource(R.string.ajustes_historial_subtitulo),
                    onClick = onAbrirHistorial
                ) { Flecha() }
                Separador()
                // Guardar historial: apagado por defecto (no llena el teléfono). Toda la fila
                // activa el interruptor.
                FilaAjuste(
                    icono = Icons.Rounded.Save,
                    titulo = stringResource(R.string.ajustes_guardar_historial_titulo),
                    subtitulo = stringResource(
                        if (historialActivo) R.string.ajustes_guardar_historial_si else R.string.ajustes_guardar_historial_no
                    ),
                    modificadorFila = Modifier.toggleable(value = historialActivo, role = Role.Switch, onValueChange = onCambiarHistorial)
                ) {
                    Switch(
                        checked = historialActivo,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = FondoDashboard,
                            checkedTrackColor = NeonVerde,
                            checkedBorderColor = NeonVerde,
                            uncheckedThumbColor = TextoSecundarioDash,
                            uncheckedTrackColor = FilaDashboard,
                            uncheckedBorderColor = BordeDashboard
                        )
                    )
                }
            }

            // ── Copia de Journaling (debajo del historial) ──
            if (cuentaDiario != null) {
                TituloSeccionAjustes(stringResource(R.string.ajustes_seccion_journaling))
                SeccionCopiaJournaling(cuentaDiario, onExportarDiario, onImportarDiario)
            }

            // ── Funciones inteligentes (tarjeta desplegable) ──
            // Agrupa asistente de voz, recordatorio nocturno y reloj parlante. Solo cambia dónde
            // se muestran: cada opción conserva su estado, su guardado y su lógica.
            TarjetaFuncionesInteligentes {
                // Asistente de voz (y "Probar la voz")
                SubtituloGrupo(stringResource(R.string.ajustes_seccion_voz))
                FilaAjuste(
                    icono = Icons.Rounded.RecordVoiceOver,
                    titulo = stringResource(R.string.ajustes_voz_titulo),
                    subtitulo = stringResource(R.string.ajustes_voz_subtitulo),
                    // Toda la fila activa el interruptor (objetivo grande).
                    modificadorFila = Modifier.toggleable(value = vozActiva, role = Role.Switch, onValueChange = onCambiarVoz)
                ) {
                    Switch(
                        checked = vozActiva,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = FondoDashboard,
                            checkedTrackColor = NeonVerde,
                            checkedBorderColor = NeonVerde,
                            uncheckedThumbColor = TextoSecundarioDash,
                            uncheckedTrackColor = FilaDashboard,
                            uncheckedBorderColor = BordeDashboard
                        )
                    )
                }
                AnimatedVisibility(
                    visible = vozActiva,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column {
                        Separador()
                        FilaAjuste(
                            icono = Icons.AutoMirrored.Rounded.VolumeUp,
                            titulo = stringResource(R.string.ajustes_probar_voz_titulo),
                            subtitulo = stringResource(R.string.ajustes_probar_voz_subtitulo),
                            onClick = onProbarVoz
                        ) {
                            Icon(Icons.Rounded.PlayCircle, contentDescription = null, tint = NeonVerde, modifier = Modifier.size(32.dp))
                        }
                    }
                }

                // Recordatorio nocturno
                SeparadorGrupo()
                SubtituloGrupo(stringResource(R.string.ajustes_seccion_avisos))
                SeccionAvisoNocturno()

                // Anunciar hora cada hora (reloj parlante) y sus horas
                SeparadorGrupo()
                SubtituloGrupo(stringResource(R.string.ajustes_seccion_accesibilidad))
                SeccionRelojParlante()
            }

            // ── Apariencia: color de acento (los fondos oscuros no cambian) ──
            TituloSeccionAjustes(stringResource(R.string.ajustes_seccion_apariencia))
            Seccion { SelectorAcento() }

            // ── Cuenta ──
            // ── Compartir con amigos y Puntuar aplicación ──
            SeccionCompartirYPuntuar()

            // ── Cuenta: Cerrar sesión, de último ──
            TituloSeccionAjustes(stringResource(R.string.ajustes_seccion_cuenta))
            BotonCerrarSesion(onClick = { confirmarCierre = true })
        }
    }

    if (editandoNombre) {
        DialogoEditarNombre(
            nombreActual = nombrePaciente,
            onGuardar = { nuevo ->
                onCambiarNombre(nuevo)
                editandoNombre = false
            },
            onCancelar = { editandoNombre = false }
        )
    }

    if (confirmarCierre) {
        AlertDialog(
            onDismissRequest = { confirmarCierre = false },
            containerColor = TarjetaDashboard,
            titleContentColor = Color.White,
            textContentColor = TextoSecundarioDash,
            title = { Text(stringResource(R.string.ajustes_cerrar_sesion_pregunta), fontWeight = FontWeight.Bold) },
            confirmButton = {
                BotonTextoVivo(onClick = {
                    confirmarCierre = false
                    onCerrarSesion()
                }) { Text(stringResource(R.string.ajustes_cerrar_sesion_si), color = RojoErrorNeon, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                BotonTextoVivo(onClick = { confirmarCierre = false }) { Text(stringResource(R.string.ajustes_no), color = NeonVerde, fontWeight = FontWeight.Bold) }
            }
        )
    }
}

// ───────── Copia de Journaling ─────────

private const val COPIA_EXPORTAR = "exportar"
private const val COPIA_IMPORTAR = "importar"

/**
 * Exportar / Importar el módulo Journaling. Antes de elegir el archivo se pide el PIN de
 * Journaling si está activo ([DialogoPinCopiaDiario], misma comprobación que el módulo). Al
 * importar, después de elegir el archivo se confirma, porque los diarios repetidos se reemplazan.
 */
@Composable
private fun SeccionCopiaJournaling(
    cuenta: String,
    onExportar: (Uri, (ResultadoCopia) -> Unit) -> Unit,
    onImportar: (Uri, (ResultadoCopia) -> Unit) -> Unit
) {
    val app = LocalContext.current.applicationContext
    val alcance = rememberCoroutineScope()
    /** Acción esperando el PIN (COPIA_EXPORTAR / COPIA_IMPORTAR); null = ninguna. */
    var pidiendoPin by rememberSaveable { mutableStateOf<String?>(null) }
    /** Archivo elegido para importar, esperando la confirmación. */
    var porImportar by rememberSaveable { mutableStateOf<Uri?>(null) }
    var trabajando by remember { mutableStateOf(false) }
    var resultado by remember { mutableStateOf<ResultadoCopia?>(null) }

    val terminar: (ResultadoCopia) -> Unit = { r ->
        trabajando = false
        resultado = r
    }
    val exportador = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(CopiaDiario.TIPO_MIME)) { uri ->
        if (uri != null) {
            trabajando = true
            onExportar(uri, terminar)
        }
    }
    val importador = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) porImportar = uri
    }
    val continuar: (String) -> Unit = { accion ->
        // El selector de archivos de Android puede faltar en algunos teléfonos.
        runCatching {
            if (accion == COPIA_EXPORTAR) exportador.launch(CopiaDiario.nombreSugerido())
            else importador.launch(CopiaDiario.TIPOS_AL_ABRIR)
        }.onFailure { resultado = ResultadoCopia.Error }
    }
    // Con PIN activo se pide primero; sin PIN (nunca creado o desactivado) se sigue directo.
    val empezar: (String) -> Unit = { accion ->
        if (!trabajando) {
            alcance.launch {
                val estado = withContext(Dispatchers.IO) { AlmacenPinDiario.estado(app, cuenta) }
                if (estado == EstadoPin.ACTIVO) pidiendoPin = accion else continuar(accion)
            }
        }
    }

    Seccion {
        FilaAjuste(
            icono = Icons.Rounded.FileUpload,
            titulo = stringResource(R.string.ajustes_journaling_exportar),
            subtitulo = stringResource(R.string.ajustes_journaling_exportar_sub),
            onClick = { empezar(COPIA_EXPORTAR) }
        ) { Flecha() }
        Separador()
        FilaAjuste(
            icono = Icons.Rounded.FileDownload,
            titulo = stringResource(R.string.ajustes_journaling_importar),
            subtitulo = stringResource(R.string.ajustes_journaling_importar_sub),
            onClick = { empezar(COPIA_IMPORTAR) }
        ) { Flecha() }
    }

    pidiendoPin?.let { accion ->
        DialogoPinCopiaDiario(
            cuenta = cuenta,
            detalle = if (accion == COPIA_EXPORTAR) R.string.ajustes_journaling_pin_exportar else R.string.ajustes_journaling_pin_importar,
            onCorrecto = {
                pidiendoPin = null
                continuar(accion)
            },
            onCancelar = { pidiendoPin = null }
        )
    }

    porImportar?.let { uri ->
        AlertDialog(
            onDismissRequest = { porImportar = null },
            containerColor = TarjetaDashboard,
            titleContentColor = Color.White,
            textContentColor = TextoSecundarioDash,
            title = { Text(stringResource(R.string.ajustes_journaling_importar_pregunta), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.ajustes_journaling_importar_detalle)) },
            confirmButton = {
                BotonTextoVivo(onClick = {
                    porImportar = null
                    trabajando = true
                    onImportar(uri, terminar)
                }) { Text(stringResource(R.string.ajustes_journaling_importar_si), color = NeonVerde, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                BotonTextoVivo(onClick = { porImportar = null }) { Text(stringResource(R.string.ajustes_no), color = NeonVerde, fontWeight = FontWeight.Bold) }
            }
        )
    }

    if (trabajando) {
        // Sin botones: se cierra solo al terminar (una copia con muchas fotos tarda unos segundos).
        AlertDialog(
            onDismissRequest = {},
            containerColor = TarjetaDashboard,
            textContentColor = TextoSecundarioDash,
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = NeonVerde, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(R.string.ajustes_journaling_trabajando))
                }
            },
            confirmButton = {}
        )
    }

    resultado?.let { r ->
        val texto = when (r) {
            is ResultadoCopia.Exportada -> stringResource(R.string.ajustes_journaling_exportado, r.diarios, r.fotos)
            is ResultadoCopia.Importada -> stringResource(R.string.ajustes_journaling_importado, r.diarios, r.fotos)
            ResultadoCopia.NoValida -> stringResource(R.string.ajustes_journaling_no_valida)
            ResultadoCopia.Error -> stringResource(R.string.ajustes_journaling_error)
        }
        AlertDialog(
            onDismissRequest = { resultado = null },
            containerColor = TarjetaDashboard,
            textContentColor = TextoSecundarioDash,
            text = { Text(texto, fontSize = 16.sp) },
            confirmButton = {
                BotonTextoVivo(onClick = { resultado = null }) { Text(stringResource(R.string.diario_listo), color = NeonVerde, fontWeight = FontWeight.Bold) }
            }
        )
    }
}

// ───────── Color de acento ─────────

/**
 * Tres bolitas de color (naranja neón, verde, rojo). La elegida lleva aro blanco y una palomita;
 * se aplica al instante en toda la app y se guarda en el teléfono ([AcentoApp]).
 * Solo cambia los acentos: fondos y tarjetas siguen negros/oscuros.
 */
@Composable
private fun SelectorAcento() {
    val context = LocalContext.current
    val actual = AcentoApp.actual
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconoAjuste(Icons.Rounded.Palette)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.ajustes_acento_titulo), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.ajustes_acento_subtitulo), color = TextoSecundarioDash, fontSize = 14.sp, lineHeight = 18.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth().selectableGroup()
        ) {
            OpcionAcento.entries.forEach { opcion ->
                BolitaAcento(
                    opcion = opcion,
                    nombre = stringResource(
                        when (opcion) {
                            OpcionAcento.NARANJA -> R.string.ajustes_acento_naranja
                            OpcionAcento.VERDE -> R.string.ajustes_acento_verde
                            OpcionAcento.ROJO -> R.string.ajustes_acento_rojo
                        }
                    ),
                    elegida = opcion == actual,
                    onElegir = { AcentoApp.elegir(context, opcion) }
                )
            }
        }
    }
}

@Composable
private fun BolitaAcento(opcion: OpcionAcento, nombre: String, elegida: Boolean, onElegir: () -> Unit) {
    val aro by animateColorAsState(if (elegida) Color.White else BordeDashboard, label = "aroAcento")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .selectable(selected = elegida, role = Role.RadioButton, onClick = onElegir)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .border(if (elegida) 2.5.dp else 1.dp, aro, CircleShape)
                .padding(4.dp)
                .background(opcion.principal, CircleShape)
        ) {
            if (elegida) {
                // Negro sobre el acento: contraste ≥ 6:1 con los tres colores.
                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            nombre,
            color = if (elegida) Color.White else TextoSecundarioDash,
            fontSize = 13.sp,
            fontWeight = if (elegida) FontWeight.Bold else FontWeight.Medium
        )
    }
}

// ───────── Reloj parlante ─────────

/**
 * "Anunciar hora cada hora": interruptor y, si está activo, la hora de inicio y de fin.
 * Se guarda en sus propias preferencias ([RelojParlante]) y reprograma el anuncio al instante.
 */
@Composable
private fun SeccionRelojParlante() {
    val context = LocalContext.current
    var config by remember { mutableStateOf(RelojParlante.leer(context)) }
    /** "inicio" o "fin" mientras se elige una hora; null = sin diálogo. */
    var eligiendo by rememberSaveable { mutableStateOf<String?>(null) }
    /** Sin alarmas exactas no suena en punto con la pantalla apagada: se avisa. */
    var avisos by remember { mutableStateOf(emptyList<RelojParlante.Aviso>()) }
    // Al volver de los ajustes de Android se revisan los permisos y se reprograma.
    androidx.lifecycle.compose.LifecycleResumeEffect(config) {
        avisos = RelojParlante.avisos(
            activo = config.activo,
            exactasPermitidas = AlarmScheduler.puedeProgramarExactas(context)
        )
        if (config.activo) RelojParlante.programar(context, config)
        onPauseOrDispose { }
    }

    fun cambiar(nueva: ConfigReloj) {
        config = nueva
        RelojParlante.guardar(context, nueva)
    }

    // Va dentro de "Funciones inteligentes": filas sin caja propia.
    Column {
        FilaAjuste(
            icono = Icons.Rounded.Schedule,
            titulo = stringResource(R.string.ajustes_reloj_titulo),
            subtitulo = stringResource(R.string.ajustes_reloj_subtitulo),
            modificadorFila = Modifier.toggleable(
                value = config.activo, role = Role.Switch,
                onValueChange = { cambiar(config.copy(activo = it)) }
            )
        ) {
            Switch(
                checked = config.activo,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = FondoDashboard,
                    checkedTrackColor = NeonVerde,
                    checkedBorderColor = NeonVerde,
                    uncheckedThumbColor = TextoSecundarioDash,
                    uncheckedTrackColor = FilaDashboard,
                    uncheckedBorderColor = BordeDashboard
                )
            )
        }
        AnimatedVisibility(
            visible = config.activo,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column {
                if (RelojParlante.Aviso.PermisoExacto in avisos) {
                    Separador()
                    FilaAjuste(
                        icono = Icons.Rounded.Schedule,
                        titulo = stringResource(R.string.ajustes_reloj_permiso_titulo),
                        subtitulo = stringResource(R.string.ajustes_reloj_permiso_subtitulo),
                        onClick = {
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                                abrirAjustes(context, android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                            }
                        }
                    ) { Flecha() }
                }
                Separador()
                FilaAjuste(
                    icono = Icons.Rounded.WbSunny,
                    titulo = stringResource(R.string.ajustes_reloj_inicio),
                    subtitulo = Agenda.formatearHora(config.inicioHora * 60),
                    onClick = { eligiendo = "inicio" }
                ) { Flecha() }
                Separador()
                FilaAjuste(
                    icono = Icons.Rounded.Bedtime,
                    titulo = stringResource(R.string.ajustes_reloj_fin),
                    subtitulo = Agenda.formatearHora(config.finHora * 60),
                    onClick = { eligiendo = "fin" }
                ) { Flecha() }
            }
        }
    }

    when (eligiendo) {
        "inicio" -> DialogoElegirHora(
            titulo = stringResource(R.string.ajustes_reloj_inicio),
            actual = config.inicioHora,
            onElegir = { cambiar(config.copy(inicioHora = it)); eligiendo = null },
            onCancelar = { eligiendo = null }
        )
        "fin" -> DialogoElegirHora(
            titulo = stringResource(R.string.ajustes_reloj_fin),
            actual = config.finHora,
            onElegir = { cambiar(config.copy(finHora = it)); eligiendo = null },
            onCancelar = { eligiendo = null }
        )
    }
}

// ───────── Recordatorio nocturno ─────────

/**
 * "Recordatorio nocturno": interruptor y, si está activo, la hora del aviso. Se guarda en sus
 * propias preferencias ([AvisoNocturno]) y reprograma el aviso al instante. No toca las
 * alarmas de medicinas, las citas ni el reloj parlante.
 */
@Composable
private fun SeccionAvisoNocturno() {
    val context = LocalContext.current
    var config by remember { mutableStateOf(AvisoNocturno.leer(context)) }
    var eligiendoHora by rememberSaveable { mutableStateOf(false) }
    /** Con las notificaciones de la app apagadas, el aviso no se vería: se avisa. */
    var sinNotificaciones by remember { mutableStateOf(false) }
    // Al volver de los ajustes de Android se revisa el permiso.
    androidx.lifecycle.compose.LifecycleResumeEffect(config) {
        sinNotificaciones = config.activo &&
            !androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose { }
    }

    fun cambiar(nueva: ConfigAvisoNocturno) {
        config = nueva
        AvisoNocturno.guardar(context, nueva)
    }

    // Va dentro de "Funciones inteligentes": filas sin caja propia.
    Column {
        FilaAjuste(
            icono = Icons.Rounded.Bedtime,
            titulo = stringResource(R.string.ajustes_nocturno_titulo),
            subtitulo = stringResource(R.string.ajustes_nocturno_subtitulo),
            modificadorFila = Modifier.toggleable(
                value = config.activo, role = Role.Switch,
                onValueChange = { cambiar(config.copy(activo = it)) }
            )
        ) {
            Switch(
                checked = config.activo,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = FondoDashboard,
                    checkedTrackColor = NeonVerde,
                    checkedBorderColor = NeonVerde,
                    uncheckedThumbColor = TextoSecundarioDash,
                    uncheckedTrackColor = FilaDashboard,
                    uncheckedBorderColor = BordeDashboard
                )
            )
        }
        AnimatedVisibility(
            visible = config.activo,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column {
                if (sinNotificaciones) {
                    Separador()
                    FilaAjuste(
                        icono = Icons.Rounded.Schedule,
                        titulo = stringResource(R.string.ajustes_nocturno_permiso_titulo),
                        subtitulo = stringResource(R.string.ajustes_nocturno_permiso_subtitulo),
                        onClick = {
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                abrirAjustes(context, android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            }
                        }
                    ) { Flecha() }
                }
                Separador()
                FilaAjuste(
                    icono = Icons.Rounded.Schedule,
                    titulo = stringResource(R.string.ajustes_nocturno_hora),
                    subtitulo = Agenda.formatearHora(config.minutoDelDia),
                    onClick = { eligiendoHora = true }
                ) { Flecha() }
            }
        }
    }

    if (eligiendoHora) {
        DialogoHoraRueda(
            titulo = stringResource(R.string.ajustes_nocturno_hora),
            minutoInicial = config.minutoDelDia,
            onAceptar = { cambiar(config.copy(minutoDelDia = it)); eligiendoHora = false },
            onCancelar = { eligiendoHora = false },
            textoAceptar = stringResource(R.string.med_aceptar),
            textoCancelar = stringResource(R.string.ajustes_cancelar),
            colores = ColoresRueda.oscuro(),
            // De 5 en 5 minutos: más fácil de girar (8:30, 8:35…).
            minutos = (0..55 step 5).toList()
        )
    }
}

/**
 * Rueda deslizante (hora · minutos · a.m./p.m.) en colores Dark Neon. El reloj parlante
 * anuncia solo horas en punto: los minutos quedan fijos en "00" y se devuelve la hora 0..23,
 * el mismo dato que antes.
 */
@Composable
private fun DialogoElegirHora(titulo: String, actual: Int, onElegir: (Int) -> Unit, onCancelar: () -> Unit) {
    DialogoHoraRueda(
        titulo = titulo,
        minutoInicial = actual.coerceIn(0, 23) * 60,
        onAceptar = { onElegir((it / 60).coerceIn(0, 23)) },
        onCancelar = onCancelar,
        textoAceptar = stringResource(R.string.med_aceptar),
        textoCancelar = stringResource(R.string.ajustes_cancelar),
        colores = ColoresRueda.oscuro(),
        minutos = listOf(0)
    )
}

// ───────── Piezas de la lista ─────────

/**
 * Quién tiene la sesión abierta: foto de perfil (o inicial) en un círculo neón, nombre, correo y
 * lápiz para editar el nombre. Tocar la foto la elige o cambia ([onElegirFoto] null = no se puede).
 */
@Composable
private fun TarjetaCuenta(
    nombrePaciente: String,
    correo: String?,
    onEditar: () -> Unit,
    foto: ImageBitmap? = null,
    onElegirFoto: (() -> Unit)? = null,
    onQuitarFoto: () -> Unit = {}
) {
    var menuFoto by remember { mutableStateOf(false) }
    val nombre = MensajeVoz.primerNombre(nombrePaciente)
    // Nombre genérico guardado ("Campeón"): se muestra traducido; el valor guardado no cambia.
    val nombreVisible = if (nombre == null && nombrePaciente.isNotBlank()) stringResource(R.string.ajustes_nombre_generico) else nombrePaciente
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(FormaSeccion)
            .background(TarjetaDashboard)
            .border(1.dp, BordeDashboard, FormaSeccion)
            // Toda la tarjeta abre la edición (objetivo grande); el lápiz lo indica.
            .clickable(onClickLabel = stringResource(R.string.ajustes_editar_nombre), role = Role.Button, onClick = onEditar)
            .padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 8.dp)
    ) {
        val descripcionFoto = stringResource(if (foto != null) R.string.ajustes_foto_cambiar else R.string.ajustes_foto_elegir)
        Box {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(NeonVerde.copy(alpha = 0.12f))
                    .border(2.dp, NeonVerde, CircleShape)
                    .then(
                        if (onElegirFoto != null) Modifier
                            // Su propio toque (no abre la edición del nombre): sin foto, la galería;
                            // con foto, Cambiar / Quitar.
                            .clickable(onClickLabel = descripcionFoto, role = Role.Button) {
                                if (foto == null) onElegirFoto() else menuFoto = true
                            }
                        else Modifier
                    )
            ) {
                if (foto != null) {
                    Image(foto, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(
                        (nombre ?: nombreVisible).firstOrNull()?.uppercase() ?: "?",
                        color = NeonVerde, fontSize = 24.sp, fontWeight = FontWeight.Black
                    )
                }
            }
            if (onElegirFoto != null) {
                // Camarita: indica que la foto se puede cambiar.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(22.dp)
                        .background(NeonVerde, CircleShape)
                        .border(2.dp, TarjetaDashboard, CircleShape)
                ) {
                    Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = Color.Black, modifier = Modifier.size(12.dp))
                }
                DropdownMenu(expanded = menuFoto, onDismissRequest = { menuFoto = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.ajustes_foto_cambiar)) },
                        leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null) },
                        onClick = { menuFoto = false; onElegirFoto() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.ajustes_foto_quitar), color = RojoErrorNeon) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = RojoErrorNeon) },
                        onClick = { menuFoto = false; onQuitarFoto() }
                    )
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.ajustes_sesion_iniciada_como), color = TextoSecundarioDash, fontSize = 14.sp)
            Text(nombreVisible, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (!correo.isNullOrBlank()) {
                Text(correo, color = TextoSecundarioDash, fontSize = 15.sp)
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .background(NeonVerde.copy(alpha = 0.12f), CircleShape)
        ) {
            Icon(Icons.Rounded.Edit, contentDescription = null, tint = NeonVerde, modifier = Modifier.size(24.dp))
        }
    }
}

/** Diálogo Dark Neon para cambiar el nombre. "Guardar" solo se activa con un nombre válido y distinto. */
@Composable
private fun DialogoEditarNombre(nombreActual: String, onGuardar: (String) -> Unit, onCancelar: () -> Unit) {
    // Si el nombre es el genérico ("Campeón"), el campo empieza vacío para escribir el real.
    var texto by rememberSaveable {
        mutableStateOf(if (MensajeVoz.primerNombre(nombreActual) == null) "" else nombreActual)
    }
    val limpio = NombreUsuario.limpiar(texto)
    val puedeGuardar = limpio != null && limpio != nombreActual
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }

    AlertDialog(
        onDismissRequest = onCancelar,
        containerColor = TarjetaDashboard,
        titleContentColor = Color.White,
        textContentColor = TextoSecundarioDash,
        title = { Text(stringResource(R.string.ajustes_editar_nombre), fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(stringResource(R.string.ajustes_editar_nombre_ayuda), fontSize = 16.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it.replace("\n", "").take(NombreUsuario.LARGO_MAX) },
                    label = { Text(stringResource(R.string.ajustes_campo_nombre)) },
                    placeholder = { Text(stringResource(R.string.ajustes_campo_nombre_ejemplo)) },
                    singleLine = true,
                    isError = texto.isNotEmpty() && limpio == null,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (puedeGuardar) onGuardar(limpio!!) }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = FondoDashboard,
                        unfocusedContainerColor = FondoDashboard,
                        focusedBorderColor = NeonVerde,
                        unfocusedBorderColor = BordeDashboard,
                        focusedLabelColor = NeonVerde,
                        unfocusedLabelColor = TextoSecundarioDash,
                        focusedPlaceholderColor = TextoSecundarioDash,
                        unfocusedPlaceholderColor = TextoSecundarioDash,
                        cursorColor = NeonVerde
                    ),
                    shape = RoundedCornerShape(14.dp),
                    textStyle = LocalTextStyle.current.copy(fontSize = 18.sp),
                    modifier = Modifier.fillMaxWidth().focusRequester(foco)
                )
            }
        },
        confirmButton = {
            BotonTextoVivo(onClick = { if (puedeGuardar) onGuardar(limpio!!) }) {
                Text(
                    stringResource(R.string.ajustes_guardar),
                    color = if (puedeGuardar) NeonVerde else TextoSecundarioDash.copy(alpha = 0.5f),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            BotonTextoVivo(onClick = onCancelar) { Text(stringResource(R.string.ajustes_cancelar), color = Color.White) }
        }
    )
}

@Composable
private fun TituloSeccionAjustes(texto: String) {
    Text(
        texto.uppercase(),
        color = NeonVerde, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
        modifier = Modifier
            .padding(start = 6.dp, top = 14.dp, bottom = 2.dp)
            .semantics { heading() }
    )
}

/**
 * "Funciones inteligentes": tarjeta desplegable. Empieza plegada (Ajustes queda corto y limpio);
 * al tocar la cabecera se despliega con animación. El estado se recuerda al girar la pantalla.
 */
@Composable
private fun TarjetaFuncionesInteligentes(contenido: @Composable ColumnScope.() -> Unit) {
    var abierta by rememberSaveable { mutableStateOf(false) }
    val giro by animateFloatAsState(if (abierta) 180f else 0f, label = "flechaFunciones")
    val estado = stringResource(if (abierta) R.string.ajustes_desplegado else R.string.ajustes_plegado)
    Seccion {
        FilaAjuste(
            icono = Icons.Rounded.AutoAwesome,
            titulo = stringResource(R.string.ajustes_funciones_titulo),
            subtitulo = stringResource(R.string.ajustes_funciones_subtitulo),
            modificadorFila = Modifier
                .clickable(role = Role.Button, onClick = { abierta = !abierta })
                .semantics { stateDescription = estado }
        ) {
            Icon(
                Icons.Rounded.ExpandMore, contentDescription = null, tint = NeonVerde,
                modifier = Modifier.size(32.dp).rotate(giro)
            )
        }
        AnimatedVisibility(
            visible = abierta,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(content = contenido)
        }
    }
}

/** Nombre pequeño de cada grupo dentro de "Funciones inteligentes". */
@Composable
private fun SubtituloGrupo(texto: String) {
    HorizontalDivider(color = BordeDashboard)
    Text(
        texto.uppercase(),
        color = NeonVerde.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = Modifier
            .padding(start = 16.dp, top = 12.dp, bottom = 0.dp)
            .semantics { heading() }
    )
}

/** Espacio entre grupos (la línea la pone [SubtituloGrupo]). */
@Composable
private fun SeparadorGrupo() = Spacer(Modifier.height(4.dp))

/** Tarjeta oscura sutil que agrupa filas. */
@Composable
private fun Seccion(contenido: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FormaSeccion)
            .background(TarjetaDashboard)
            .border(1.dp, BordeDashboard, FormaSeccion),
        content = contenido
    )
}

@Composable
private fun Separador() = HorizontalDivider(color = BordeDashboard, modifier = Modifier.padding(start = 72.dp))

@Composable
private fun Flecha() = Icon(
    Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null,
    tint = TextoSecundarioDash, modifier = Modifier.size(28.dp)
)

/** Ícono en un cuadro neón suave. */
@Composable
private fun IconoAjuste(icono: ImageVector, color: Color = NeonVerde) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(42.dp)
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
    ) {
        Icon(icono, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
    }
}

/**
 * Fila de ajustes: ícono a la izquierda, título y subtítulo, y [final] a la derecha
 * (flecha, interruptor…). Con [onClick] toda la fila se puede tocar.
 */
@Composable
private fun FilaAjuste(
    icono: ImageVector,
    titulo: String,
    subtitulo: String? = null,
    onClick: (() -> Unit)? = null,
    modificadorFila: Modifier = Modifier,
    final: @Composable () -> Unit = {}
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .then(modificadorFila)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        IconoAjuste(icono)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (subtitulo != null) {
                Text(subtitulo, color = TextoSecundarioDash, fontSize = 14.sp, lineHeight = 18.sp)
            }
        }
        Spacer(Modifier.width(10.dp))
        final()
    }
}

/** Compartir con amigos y, de última, Puntuar aplicación (abre Google Play). */
@Composable
private fun SeccionCompartirYPuntuar() {
    val context = LocalContext.current
    TituloSeccionAjustes(stringResource(R.string.ajustes_seccion_compartir))
    Seccion {
        FilaAjuste(
            icono = Icons.Rounded.Share,
            titulo = stringResource(R.string.ajustes_compartir_titulo),
            subtitulo = stringResource(R.string.ajustes_compartir_subtitulo),
            onClick = { CompartirApp.compartir(context) }
        ) { Flecha() }
        Separador()
        FilaAjuste(
            icono = Icons.Rounded.StarRate,
            titulo = stringResource(R.string.ajustes_puntuar_titulo),
            subtitulo = stringResource(R.string.ajustes_puntuar_subtitulo),
            onClick = { CompartirApp.puntuar(context) }
        ) { Flecha() }
    }
}

/** Al final y aparte: texto e ícono rojo neón, borde rojo suave. */
@Composable
private fun BotonCerrarSesion(onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(FormaSeccion)
            .background(RojoErrorNeon.copy(alpha = 0.10f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        IconoAjuste(Icons.AutoMirrored.Rounded.Logout, color = RojoErrorNeon)
        Spacer(Modifier.width(14.dp))
        Text(stringResource(R.string.ajustes_cerrar_sesion), color = RojoErrorNeon, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
    }
}
