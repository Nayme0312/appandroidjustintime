package com.example.unsuspiro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.TemaOscuroJit
import com.example.unsuspiro.ui.theme.Tipografia
import androidx.annotation.StringRes
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Puerta de Journaling: [contenido] solo se compone con el PIN validado (o desactivado). Va
 * dentro de TemaOscuroJit.
 */
@Composable
fun PuertaDiario(pin: PinDiarioViewModel, onVolver: () -> Unit, contenido: @Composable () -> Unit) {
    val actividad = LocalContext.current as? android.app.Activity
    // Al mandar la app a segundo plano se vuelve a cerrar (girar el teléfono no cuenta). El
    // borrador que se estuviera escribiendo se conserva en DiarioViewModel.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (actividad?.isChangingConfigurations != true) pin.bloquear()
    }
    val tramite = pin.tramite
    when {
        tramite != null -> PantallaPin(pin, tramite, onSalir = { if (!pin.cancelar()) onVolver() })
        pin.abierto -> contenido()
        else -> Box(Modifier.fillMaxSize().background(Oscuro.fondo)) // leyendo el estado
    }
}

@Composable
private fun PantallaPin(pin: PinDiarioViewModel, tramite: TramitePin, onSalir: () -> Unit) {
    IconosBarrasSistema(oscuros = false)
    BackHandler(onBack = onSalir)

    // Cuenta atrás de la espera por intentos fallidos.
    var restanteMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(pin.esperaHastaMs) {
        while (true) {
            restanteMs = (pin.esperaHastaMs - System.currentTimeMillis()).coerceAtLeast(0L)
            if (restanteMs == 0L) break
            delay(500)
        }
    }
    val esperando = pin.paso == PasoPin.ACTUAL && restanteMs > 0L

    val titulo = when (pin.paso) {
        PasoPin.ACTUAL -> if (tramite == TramitePin.ENTRAR) R.string.diario_pin_ingresa else R.string.diario_pin_actual
        PasoPin.NUEVO -> if (tramite == TramitePin.CAMBIAR) R.string.diario_pin_nuevo else R.string.diario_pin_crea
        PasoPin.CONFIRMAR -> R.string.diario_pin_confirma
    }
    val detalle = when {
        pin.paso == PasoPin.NUEVO -> R.string.diario_pin_crea_detalle
        tramite == TramitePin.DESACTIVAR -> R.string.diario_pin_desactivar_detalle
        else -> null
    }
    val aviso = when {
        esperando -> {
            val s = (restanteMs + 999) / 1000
            stringResource(R.string.diario_pin_espera, "%d:%02d".format(s / 60, s % 60))
        }
        else -> pin.mensaje?.let { stringResource(it) }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Oscuro.fondo)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val altoVisible = maxHeight
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .heightIn(min = altoVisible)
                .padding(horizontal = Espacios.xl, vertical = Espacios.m)
                .padding(bottom = LocalReservaBarra.current)
        ) {
            IconButton(
                onClick = onSalir,
                modifier = Modifier
                    .align(Alignment.Start)
                    .size(52.dp)
                    .background(Oscuro.tarjeta, CircleShape)
                    .border(1.dp, Oscuro.borde, CircleShape)
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.med_volver),
                    tint = Oscuro.acento,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(64.dp).background(Oscuro.acentoSuave, CircleShape)
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.height(Espacios.l))
            Text(
                stringResource(titulo),
                color = Oscuro.texto, fontSize = Tipografia.tituloDialogo, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() }
            )
            if (detalle != null) {
                Spacer(Modifier.height(Espacios.xs))
                Text(
                    stringResource(detalle),
                    color = Oscuro.textoSecundario, fontSize = Tipografia.apoyo, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 340.dp)
                )
            }
            Spacer(Modifier.height(Espacios.xl))
            PuntosPin(pin.digitos.length)
            // Alto reservado: el teclado no salta cuando aparece el aviso.
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                if (aviso != null) {
                    Text(
                        aviso, color = Oscuro.error, fontSize = Tipografia.apoyo, textAlign = TextAlign.Center,
                        // En la espera cambia cada segundo: solo se anuncian los demás avisos.
                        modifier = if (esperando) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
            TecladoPin(activo = !pin.ocupado && !esperando, onDigito = pin::tocar, onBorrar = pin::borrar)
            Spacer(Modifier.weight(1f))
        }
    }
}

/**
 * Pide el PIN de Journaling antes de exportar o importar su copia desde Ajustes. Usa la misma
 * comprobación que la puerta del módulo ([AlmacenPinDiario.verificar]): los intentos fallidos y
 * la espera se suman a los de Journaling. No abre Journaling ni cambia el estado del PIN.
 * Solo se muestra si el PIN está activo (ver [AlmacenPinDiario.estado]).
 */
@Composable
fun DialogoPinCopiaDiario(cuenta: String, @StringRes detalle: Int, onCorrecto: () -> Unit, onCancelar: () -> Unit) {
    val app = LocalContext.current.applicationContext
    val alcance = rememberCoroutineScope()
    var digitos by remember { mutableStateOf("") }
    var mensaje by remember { mutableStateOf<Int?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var esperaHastaMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(cuenta) {
        esperaHastaMs = withContext(Dispatchers.IO) { AlmacenPinDiario.esperaHasta(app, cuenta) }
    }
    var restanteMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(esperaHastaMs) {
        while (true) {
            restanteMs = (esperaHastaMs - System.currentTimeMillis()).coerceAtLeast(0L)
            if (restanteMs == 0L) break
            delay(500)
        }
    }
    val esperando = restanteMs > 0L
    val aviso = when {
        esperando -> {
            val s = (restanteMs + 999) / 1000
            stringResource(R.string.diario_pin_espera, "%d:%02d".format(s / 60, s % 60))
        }
        else -> mensaje?.let { stringResource(it) }
    }
    val tocar: (Int) -> Unit = tocar@{ d ->
        if (ocupado || esperando || digitos.length >= ReglaPin.LARGO) return@tocar
        mensaje = null
        digitos += d
        if (digitos.length < ReglaPin.LARGO) return@tocar
        val pin = digitos
        ocupado = true
        alcance.launch {
            val r = withContext(Dispatchers.IO) { AlmacenPinDiario.verificar(app, cuenta, pin) }
            ocupado = false
            digitos = ""
            when (r) {
                ResultadoPin.Correcto -> onCorrecto()
                is ResultadoPin.Incorrecto -> {
                    esperaHastaMs = r.hastaMs
                    mensaje = R.string.diario_pin_incorrecto
                }
                ResultadoPin.Error -> mensaje = R.string.diario_pin_error
            }
        }
    }

    Dialog(
        onDismissRequest = onCancelar,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        TemaOscuroJit {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Oscuro.fondo)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Espacios.xl, vertical = Espacios.m)
            ) {
                IconButton(
                    onClick = onCancelar,
                    modifier = Modifier
                        .align(Alignment.Start)
                        .size(52.dp)
                        .background(Oscuro.tarjeta, CircleShape)
                        .border(1.dp, Oscuro.borde, CircleShape)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.med_volver),
                        tint = Oscuro.acento,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(Modifier.height(Espacios.xl))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(64.dp).background(Oscuro.acentoSuave, CircleShape)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(Espacios.l))
                Text(
                    stringResource(R.string.diario_pin_ingresa),
                    color = Oscuro.texto, fontSize = Tipografia.tituloDialogo, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() }
                )
                Spacer(Modifier.height(Espacios.xs))
                Text(
                    stringResource(detalle),
                    color = Oscuro.textoSecundario, fontSize = Tipografia.apoyo, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 340.dp)
                )
                Spacer(Modifier.height(Espacios.xl))
                PuntosPin(digitos.length)
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    if (aviso != null) {
                        Text(
                            aviso, color = Oscuro.error, fontSize = Tipografia.apoyo, textAlign = TextAlign.Center,
                            modifier = if (esperando) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }
                TecladoPin(
                    activo = !ocupado && !esperando,
                    onDigito = tocar,
                    onBorrar = { if (!ocupado) digitos = digitos.dropLast(1) }
                )
                Spacer(Modifier.height(Espacios.xl))
            }
        }
    }
}

@Composable
private fun PuntosPin(escritos: Int) {
    val descripcion = stringResource(R.string.diario_pin_progreso, escritos, ReglaPin.LARGO)
    Row(
        horizontalArrangement = Arrangement.spacedBy(Espacios.xl),
        modifier = Modifier.clearAndSetSemantics { contentDescription = descripcion }
    ) {
        repeat(ReglaPin.LARGO) { i ->
            Box(
                Modifier
                    .size(18.dp)
                    .background(if (i < escritos) Oscuro.acento else Oscuro.fondo, CircleShape)
                    .border(2.dp, if (i < escritos) Oscuro.acento else Oscuro.bordeCampo, CircleShape)
            )
        }
    }
}

@Composable
private fun TecladoPin(activo: Boolean, onDigito: (Int) -> Unit, onBorrar: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacios.m)) {
        listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9)).forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(Espacios.xl)) {
                fila.forEach { TeclaPin(it, activo, onDigito) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Espacios.xl), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(TAM_TECLA))
            TeclaPin(0, activo, onDigito)
            IconButton(onClick = onBorrar, enabled = activo, modifier = Modifier.size(TAM_TECLA)) {
                Icon(
                    Icons.AutoMirrored.Rounded.Backspace,
                    contentDescription = stringResource(R.string.diario_pin_borrar),
                    tint = if (activo) Oscuro.texto else Oscuro.textoDeshabilitado,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

private val TAM_TECLA = 68.dp

@Composable
private fun TeclaPin(numero: Int, activo: Boolean, onDigito: (Int) -> Unit) {
    val fuente = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(TAM_TECLA)
            .hundirAlPresionar(fuente)
            .clip(CircleShape)
            .background(Oscuro.tarjeta)
            .border(1.dp, Oscuro.borde, CircleShape)
            .clickable(fuente, ripple(), enabled = activo, role = Role.Button) { onDigito(numero) }
    ) {
        Text(
            numero.toString(),
            color = if (activo) Oscuro.texto else Oscuro.textoDeshabilitado,
            fontSize = 26.sp, fontWeight = FontWeight.SemiBold
        )
    }
}

/** Candado del encabezado de Journaling: activar, cambiar o desactivar el PIN. */
@Composable
fun BotonSeguridadDiario(pin: PinDiarioViewModel) {
    var menuAbierto by remember { mutableStateOf(false) }
    val activo = pin.estado == EstadoPin.ACTIVO
    Box {
        IconButton(onClick = { menuAbierto = true }, modifier = Modifier.size(48.dp)) {
            Icon(
                if (activo) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                contentDescription = stringResource(R.string.diario_pin_opciones),
                tint = if (activo) Oscuro.acento else Oscuro.textoSecundario,
                modifier = Modifier.size(26.dp)
            )
        }
        DropdownMenu(expanded = menuAbierto, onDismissRequest = { menuAbierto = false }) {
            @Composable
            fun opcion(texto: Int, accion: () -> Unit) = DropdownMenuItem(
                text = { Text(stringResource(texto), fontSize = Tipografia.cuerpo) },
                onClick = {
                    menuAbierto = false
                    accion()
                }
            )
            if (activo) {
                opcion(R.string.diario_pin_cambiar) { pin.cambiar() }
                opcion(R.string.diario_pin_desactivar) { pin.desactivar() }
            } else {
                opcion(R.string.diario_pin_activar) { pin.activar() }
            }
        }
    }
}
