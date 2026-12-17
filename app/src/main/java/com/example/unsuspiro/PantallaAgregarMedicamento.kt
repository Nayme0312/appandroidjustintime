package com.example.unsuspiro

import android.content.Context
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Tipografia
import com.example.unsuspiro.ui.theme.Alturas
import com.example.unsuspiro.ui.theme.Formas
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import com.example.unsuspiro.ui.theme.Oscuro

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaAgregarMedicamento(
    /** null = medicamento nuevo; si no, se edita este (mismo id → reemplaza al guardar). */
    medicamentoInicial: Medicamento? = null,
    onVolver: () -> Unit,
    onMedicamentoGuardado: (Medicamento) -> Unit
) {
    val context = LocalContext.current
    IconosBarrasSistema(oscuros = false) // fondo oscuro: íconos claros

    // rememberSaveable: lo escrito no se pierde al girar la pantalla.
    val inicial = medicamentoInicial
    val editando = inicial != null
    var nombreMedicamento by rememberSaveable { mutableStateOf(inicial?.nombre.orEmpty()) }
    // Textos de días y frecuencia de Medicamento.kt (lógica pura) en el idioma del teléfono.
    val lengua = Idioma.lengua()
    // Dosis: una opción rápida o "Personalizado…" con texto libre.
    // Nueva medicina → "1 pastilla". Al editar, si la dosis no es una de las opciones
    // (por ejemplo "10 ml" de una versión anterior), se abre en "Personalizado…" con su texto.
    val dosisRapidas = IDS_DOSIS_RAPIDAS.map { stringResource(it) }
    // Las opciones en ambos idiomas: una dosis guardada con el teléfono en el otro idioma
    // ("1 pastilla" / "1 pill") se sigue reconociendo como opción rápida y no se reescribe.
    val dosisRapidasTodas = remember(context) { textosEnTodosLosIdiomas(context, IDS_DOSIS_RAPIDAS) }
    val indiceDosis: (String) -> Int = { texto ->
        dosisRapidasTodas.firstNotNullOfOrNull { lista -> lista.indexOf(texto).takeIf { it >= 0 } } ?: -1
    }
    var dosisPersonalizada by rememberSaveable {
        mutableStateOf(inicial != null && indiceDosis(inicial.dosis) < 0)
    }
    var dosis by rememberSaveable { mutableStateOf(inicial?.dosis ?: dosisRapidas.first()) }
    // true mientras está abierta la rueda de mililitros (solo en la dosis de niño/bebé).
    var ruedaMlAbierta by rememberSaveable { mutableStateOf(false) }

    // Paciente: con "Niño / Bebé" la dosis es cantidad + unidad (gotas, ml, cucharaditas)
    // o un texto libre. Se guarda como texto ("5 gotas"), igual que la de adulto.
    var paciente by rememberSaveable { mutableStateOf(inicial?.paciente ?: Paciente.ADULTO) }
    val inicialNino = inicial?.takeIf { it.paciente == Paciente.NINO }
    val separadaNino = remember { inicialNino?.let { DosisPediatrica.separar(it.dosis) } }
    var cantidadNino by rememberSaveable { mutableStateOf(separadaNino?.first.orEmpty()) }
    var unidadNino by rememberSaveable {
        mutableStateOf(
            separadaNino?.second
                ?: if (inicialNino != null) DosisPediatrica.Unidad.PERSONALIZADA else DosisPediatrica.Unidad.GOTAS
        )
    }
    var dosisLibreNino by rememberSaveable {
        mutableStateOf(if (inicialNino != null && separadaNino == null) inicialNino.dosis else "")
    }
    val dosisNino: String? =
        if (unidadNino == DosisPediatrica.Unidad.PERSONALIZADA) dosisLibreNino.trim()
        else DosisPediatrica.componer(cantidadNino, unidadNino, lengua)
    val enfoqueDosis = remember { FocusRequester() }
    // Solo se abre el teclado cuando se toca "Personalizado…", no al abrir la pantalla para editar.
    var enfocarDosis by remember { mutableStateOf(false) }
    // Minuto en que se abrió el formulario: si se deja esa hora, es la primera toma.
    val abiertaMs = rememberSaveable { System.currentTimeMillis().let { it - it % 60_000L } }
    // Nueva medicina: la hora actual del teléfono. Al editar se conserva la que tenía.
    var horaInicioMin by rememberSaveable {
        mutableIntStateOf(
            inicial?.horaInicioMin ?: java.util.Calendar.getInstance().let {
                it.timeInMillis = abiertaMs
                it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE)
            }
        )
    }
    var frecuenciaHoras by rememberSaveable { mutableIntStateOf(inicial?.frecuenciaHoras ?: 8) }
    // bit i = día i+1
    var diasMask by rememberSaveable {
        mutableIntStateOf(inicial?.dias?.fold(0) { acc, d -> acc or (1 shl (d - 1)) } ?: 0b1111111)
    }
    // true mientras está abierto el reloj de la hora de la primera toma.
    var relojAbierto by rememberSaveable { mutableStateOf(false) }
    var intentoGuardar by rememberSaveable { mutableStateOf(false) }

    val dias = (1..7).filter { diasMask and (1 shl (it - 1)) != 0 }.toSet()
    val errorNombre = intentoGuardar && nombreMedicamento.isBlank()
    val errorDias = intentoGuardar && dias.isEmpty()
    // Niño con gotas/ml/cucharaditas: hace falta una cantidad válida.
    val errorCantidad = intentoGuardar && paciente == Paciente.NINO && dosisNino == null

    // Primera toma de la serie. Al editar sin cambiar hora ni intervalo se conserva la
    // original; si cambian, la serie vuelve a empezar hoy a la hora elegida.
    val sinCambiosDeHorario = inicial != null && !inicial.usaHorasFijas &&
        inicial.horaInicioMin == horaInicioMin && inicial.frecuenciaHoras == frecuenciaHoras &&
        inicial.intervaloMinutos == 0 // una medicina vieja en minutos pasa a horas: serie nueva
    fun inicioDeSerie(ahora: Long): Long = when {
        sinCambiosDeHorario -> inicial!!.anclaMs
        editando -> Medicamento.anclaDeHoy(horaInicioMin, ahora)
        else -> Medicamento.inicioDeNueva(horaInicioMin, abiertaMs, ahora)
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1.0f,
        label = "ButtonPress"
    )

    val coloresCampo = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Oscuro.tarjeta,
        unfocusedContainerColor = Oscuro.tarjeta,
        errorContainerColor = Oscuro.tarjeta,
        focusedBorderColor = Oscuro.acento,
        unfocusedBorderColor = Oscuro.bordeCampo,
        focusedTextColor = Oscuro.texto,
        unfocusedTextColor = Oscuro.texto,
        cursorColor = Oscuro.acento,
        focusedPlaceholderColor = Oscuro.textoApagado,
        unfocusedPlaceholderColor = Oscuro.textoApagado
    )
    val estiloCampo = LocalTextStyle.current.copy(fontSize = 19.sp, color = Oscuro.texto)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Oscuro.fondo)
            .windowInsetsPadding(WindowInsets.safeDrawing) // barras del sistema + teclado
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .padding(bottom = LocalReservaBarra.current) // que la barra inferior no tape "Guardar"
    ) {
        // 1. ENCABEZADO
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(
                onClick = onVolver,
                modifier = Modifier
                    .size(52.dp)
                    .background(Oscuro.tarjeta, CircleShape)
                    .border(1.dp, Oscuro.borde, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.med_volver),
                    tint = Oscuro.acento,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Text(
                text = stringResource(if (editando) R.string.med_titulo_editar else R.string.med_titulo_programar),
                color = Oscuro.texto,
                fontSize = Tipografia.tituloPantalla,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
        }

        Spacer(Modifier.height(24.dp))

        // 2. NOMBRE
        Etiqueta(stringResource(R.string.med_etiqueta_nombre))
        OutlinedTextField(
            value = nombreMedicamento,
            onValueChange = { nombreMedicamento = it.take(40) },
            placeholder = { Text(stringResource(R.string.med_placeholder_nombre)) },
            leadingIcon = { Icon(Icons.Rounded.Medication, contentDescription = null, tint = Oscuro.acento) },
            isError = errorNombre,
            supportingText = if (errorNombre) {
                { Text(stringResource(R.string.med_error_nombre), color = Oscuro.error, fontSize = 15.sp) }
            } else null,
            textStyle = estiloCampo,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = coloresCampo,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next
            )
        )

        Spacer(Modifier.height(Espacios.xl))

        // 3a. PACIENTE: adulto o niño/bebé (cambia las opciones de dosis).
        Etiqueta(stringResource(R.string.med_etiqueta_paciente))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().selectableGroup()
        ) {
            listOf(Paciente.ADULTO to R.string.med_paciente_adulto, Paciente.NINO to R.string.med_paciente_nino)
                .forEach { (opcion, texto) ->
                    BotonNeon(
                        texto = stringResource(texto),
                        seleccionado = paciente == opcion,
                        role = Role.RadioButton,
                        tamañoTexto = 19f,
                        altoMin = 56.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        // La rueda de ml es de la dosis de niño/bebé: al cambiar de paciente
                        // nunca queda abierta encima de la otra pantalla de dosis.
                        if (paciente != opcion) ruedaMlAbierta = false
                        paciente = opcion
                    }
                }
        }

        Spacer(Modifier.height(Espacios.xl))

        if (paciente == Paciente.NINO) {
            DosisNino(
                cantidad = cantidadNino,
                onCantidad = { cantidadNino = DosisPediatrica.limpiarCantidad(it) },
                unidad = unidadNino,
                onUnidad = { u ->
                    unidadNino = u
                    if (u == DosisPediatrica.Unidad.PERSONALIZADA) enfocarDosis = true
                    // "ml": la cantidad se elige con la rueda de mililitros.
                    if (u == DosisPediatrica.Unidad.ML) ruedaMlAbierta = true
                },
                onAbrirRuedaMl = { ruedaMlAbierta = true },
                dosisLibre = dosisLibreNino,
                onDosisLibre = { dosisLibreNino = it.take(30) },
                dosisArmada = dosisNino,
                error = errorCantidad,
                enfoque = enfoqueDosis,
                enfocar = enfocarDosis,
                onEnfocado = { enfocarDosis = false },
                coloresCampo = coloresCampo,
                estiloCampo = estiloCampo
            )
        } else {
        // 3. DOSIS: un toque, sin teclado. El teclado solo aparece con "Personalizado…".
        Etiqueta(stringResource(R.string.med_etiqueta_dosis))
        // La última opción es "Personalizado…" (se reconoce por su posición, no por el texto).
        val opcionesDosis = dosisRapidas + stringResource(R.string.med_dosis_personalizada)
        val descripcionOtraDosis = stringResource(R.string.med_desc_dosis_otra)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            opcionesDosis.withIndex().chunked(2).forEach { fila ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    fila.forEach { (indice, opcion) ->
                        val esPersonalizado = indice == dosisRapidas.size
                        BotonNeon(
                            texto = opcion,
                            seleccionado = when {
                                esPersonalizado -> dosisPersonalizada
                                else -> !dosisPersonalizada && indiceDosis(dosis) == indice
                            },
                            role = Role.RadioButton,
                            descripcion = if (esPersonalizado) descripcionOtraDosis else stringResource(R.string.med_desc_dosis, opcion),
                            tamañoTexto = 20f,
                            altoMin = 60.dp,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (esPersonalizado) {
                                if (!dosisPersonalizada) {
                                    dosisPersonalizada = true
                                    dosis = "" // se escribe desde cero
                                }
                                enfocarDosis = true
                            } else {
                                dosisPersonalizada = false
                                dosis = opcion
                            }
                        }
                    }
                }
            }
        }
        if (dosisPersonalizada) {
            // Al tocar "Personalizado…" el campo recibe el foco y se abre el teclado.
            LaunchedEffect(enfocarDosis) {
                if (enfocarDosis) {
                    enfoqueDosis.requestFocus()
                    enfocarDosis = false
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = dosis,
                onValueChange = { dosis = it.take(30) },
                placeholder = { Text(stringResource(R.string.med_placeholder_dosis)) },
                textStyle = estiloCampo,
                modifier = Modifier.fillMaxWidth().focusRequester(enfoqueDosis),
                shape = RoundedCornerShape(16.dp),
                colors = coloresCampo,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
            )
        }
        } // fin dosis de adulto

        Spacer(Modifier.height(Espacios.xl))

        // 4. HORARIO: hora de la primera toma + cada cuántas horas. Todas las tomas
        // salen de esa hora sumando el intervalo.
        Etiqueta(stringResource(R.string.med_etiqueta_primera_toma))
        CampoHora(
            minutos = horaInicioMin,
            descripcion = stringResource(R.string.med_desc_primera_toma, Agenda.formatearHora(horaInicioMin)),
            onClick = { relojAbierto = true }
        )

        Spacer(Modifier.height(Espacios.xl))

        Etiqueta(stringResource(R.string.med_etiqueta_cada_cuantas))
        // Rueda dentro de la misma tarjeta (sin ventana aparte), estilo la de mililitros.
        // Cambia el mismo frecuenciaHoras de siempre: el cálculo de tomas y alarmas no cambia.
        // (El resumen "X tomas al día / horas / próxima toma" ya no se muestra aquí.)
        RuedaHoras(
            horas = frecuenciaHoras,
            onHoras = { frecuenciaHoras = it.coerceIn(RANGO_FRECUENCIA) }
        )

        Spacer(Modifier.height(Espacios.xl))

        // 6. DÍAS DE LA SEMANA
        Etiqueta(stringResource(R.string.med_etiqueta_dias))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val espacio = 6.dp
            val lado = ((maxWidth - espacio * 6) / 7).coerceIn(36.dp, 56.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val nombresDeDias = nombresDias(lengua)
                inicialesDias(lengua).forEachIndexed { i, inicial ->
                    val bit = 1 shl i
                    val sel = diasMask and bit != 0
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(lado)
                            .background(if (sel) Oscuro.acento else Oscuro.tarjeta, CircleShape)
                            .border(1.5.dp, if (sel) Oscuro.acento else Oscuro.bordeCampo, CircleShape)
                            .toggleable(value = sel, role = Role.Checkbox) { diasMask = diasMask xor bit }
                            .semantics { contentDescription = nombresDeDias[i] }
                    ) {
                        Text(
                            text = inicial,
                            color = if (sel) Oscuro.sobreAcento else Oscuro.texto,
                            // Abreviaturas de 3 letras (portugués: "Seg") en letra algo menor para caber en el círculo.
                            fontSize = if (inicial.length > 1) 13.sp else 17.sp,
                            maxLines = 1,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (errorDias) stringResource(R.string.med_error_dias) else Agenda.describirDias(dias, lengua),
            color = if (errorDias) Oscuro.error else Oscuro.texto,
            fontSize = 16.sp
        )

        Spacer(Modifier.height(Espacios.xxl))

        // 7. GUARDAR (alto mínimo en vez de fijo: el texto puede crecer sin cortarse)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Alturas.botonPrincipal)
                .scale(buttonScale)
                .background(Oscuro.acento, Formas.boton)
                .clip(Formas.boton)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button
                ) {
                    intentoGuardar = true
                    val dosisFinal = if (paciente == Paciente.NINO) dosisNino else dosis.trim()
                    if (nombreMedicamento.isNotBlank() && dias.isNotEmpty() && dosisFinal != null) {
                        // Al guardarse en DataStore, el ViewModel reprograma las alarmas y el
                        // Dashboard recalcula el contador solo: ambos parten de inicioMs.
                        val ahora = System.currentTimeMillis()
                        val inicioSerie = inicioDeSerie(ahora)
                        onMedicamentoGuardado(
                            Medicamento(
                                id = inicial?.id ?: Medicamento.idDeNueva(inicioSerie, abiertaMs, ahora),
                                nombre = nombreMedicamento.trim(),
                                dosis = dosisFinal,
                                horaInicioMin = horaInicioMin,
                                frecuenciaHoras = frecuenciaHoras,
                                dias = dias,
                                inicioMs = inicioSerie,
                                // Sin cambios de horario se conservan los recálculos por confirmación.
                                reajustes = if (sinCambiosDeHorario) inicial!!.reajustes else emptyList(),
                                paciente = paciente
                            )
                        )
                        Toast.makeText(
                            context,
                            context.getString(if (editando) R.string.med_toast_cambios else R.string.med_toast_programada),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Text(
                text = stringResource(if (editando) R.string.med_guardar_cambios else R.string.med_guardar_medicamento),
                color = Oscuro.sobreAcento,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    // Rueda deslizante (hora · minutos · a.m./p.m.) para la hora de la primera toma.
    // Devuelve el mismo minuto del día que antes: el cálculo de tomas y alarmas no cambia.
    if (relojAbierto) {
        DialogoHoraRueda(
            titulo = stringResource(R.string.med_etiqueta_primera_toma),
            minutoInicial = horaInicioMin,
            onAceptar = {
                horaInicioMin = it
                relojAbierto = false
            },
            onCancelar = { relojAbierto = false },
            textoAceptar = stringResource(R.string.med_aceptar),
            textoCancelar = stringResource(R.string.med_cancelar)
        )
    }

    // Rueda de mililitros de la dosis de niño/bebé: fija la cantidad ("2,5") con la unidad ml.
    // No toca la dosis de adulto: al volver a "Adulto" sigue elegida la opción que tenía.
    if (ruedaMlAbierta && paciente == Paciente.NINO) {
        DialogoRuedaMl(
            mediosIniciales = mediosDeMl("$cantidadNino ml") ?: MEDIOS_ML_PREDETERMINADO,
            lengua = lengua,
            onAceptar = { medios ->
                unidadNino = DosisPediatrica.Unidad.ML
                cantidadNino = textoMl(medios, lengua).removeSuffix(" ml")
                ruedaMlAbierta = false
            },
            onCancelar = { ruedaMlAbierta = false }
        )
    }
}

/** La rueda (dosis de niño/bebé) va de 0,5 ml a 15 ml, de 0,5 en 0,5: se cuenta en medios ml. */
private const val MEDIOS_ML_MAX = 30
/** 5 ml: el valor en que abre la rueda si todavía no hay una cantidad de la rueda. */
private const val MEDIOS_ML_PREDETERMINADO = 10
private val ALTO_FILA_ML = 52.dp
private const val FILAS_VISIBLES_ML = 5

private val DOSIS_ML = Regex("""(\d{1,2})(?:[.,](\d))?\s*ml""", RegexOption.IGNORE_CASE)

/** "2,5 ml" o "2.5 ml" → 5 medios. null si no es un valor de la rueda ("20 ml", "1 pastilla"). */
private fun mediosDeMl(dosis: String): Int? {
    val m = DOSIS_ML.matchEntire(dosis.trim()) ?: return null
    val medio = when (m.groupValues[2]) {
        "", "0" -> 0
        "5" -> 1
        else -> return null
    }
    return (m.groupValues[1].toInt() * 2 + medio).takeIf { it in 1..MEDIOS_ML_MAX }
}

/** 5 medios → "2,5 ml" ("2.5 ml" en inglés): el mismo formato de la dosis de niño/bebé. */
private fun textoMl(medios: Int, lengua: Lengua): String {
    val decimal = if (lengua == Lengua.EN) "." else ","
    val cantidad = if (medios % 2 == 0) "${medios / 2}" else "${medios / 2}${decimal}5"
    return "$cantidad ml"
}

/** Rueda vertical tipo tambor: el valor que queda en la franja central es el elegido. */
@Composable
private fun DialogoRuedaMl(
    mediosIniciales: Int,
    lengua: Lengua,
    onAceptar: (Int) -> Unit,
    onCancelar: () -> Unit
) {
    val estado = rememberLazyListState(initialFirstVisibleItemIndex = mediosIniciales - 1)
    val ambito = rememberCoroutineScope()
    val indiceCentral by remember(estado) {
        derivedStateOf {
            val info = estado.layoutInfo
            val centro = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - centro) }?.index
                ?: (mediosIniciales - 1)
        }
    }
    val altoRueda = ALTO_FILA_ML * FILAS_VISIBLES_ML
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(stringResource(R.string.med_rueda_ml_titulo), fontSize = 22.sp, fontWeight = FontWeight.Bold) },
        text = {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().height(altoRueda)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(ALTO_FILA_ML)
                        .background(Oscuro.acentoSuave, RoundedCornerShape(12.dp))
                        .border(2.dp, Oscuro.acento, RoundedCornerShape(12.dp))
                )
                LazyColumn(
                    state = estado,
                    flingBehavior = rememberSnapFlingBehavior(estado),
                    contentPadding = PaddingValues(vertical = (altoRueda - ALTO_FILA_ML) / 2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().selectableGroup()
                ) {
                    items(MEDIOS_ML_MAX) { i ->
                        val elegido = i == indiceCentral
                        // Tocar un valor lo lleva al centro (también sirve con TalkBack).
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(ALTO_FILA_ML)
                                .selectable(
                                    selected = elegido,
                                    role = Role.RadioButton,
                                    onClick = { ambito.launch { estado.animateScrollToItem(i) } }
                                )
                        ) {
                            Text(
                                textoMl(i + 1, lengua),
                                color = if (elegido) Oscuro.texto else Oscuro.textoApagado,
                                fontSize = if (elegido) 28.sp else 22.sp,
                                fontWeight = if (elegido) FontWeight.Black else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            BotonTextoVivo(onClick = { onAceptar(indiceCentral + 1) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.med_aceptar), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Oscuro.acento)
            }
        },
        dismissButton = {
            BotonTextoVivo(onClick = onCancelar, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.med_cancelar), fontSize = 19.sp, color = Oscuro.texto)
            }
        }
    )
}

/** Unidades de la dosis de niño/bebé, en el orden en que se muestran. */
private val UNIDADES_NINO = listOf(
    DosisPediatrica.Unidad.GOTAS to R.string.med_unidad_gotas,
    DosisPediatrica.Unidad.ML to R.string.med_unidad_ml,
    DosisPediatrica.Unidad.CUCHARADITAS to R.string.med_unidad_cucharaditas,
    DosisPediatrica.Unidad.PERSONALIZADA to R.string.med_unidad_personalizada
)

/**
 * Dosis de niño/bebé: la unidad con un toque (Gotas, ml, Cucharaditas, Personalizada…) y
 * la cantidad con teclado numérico. Debajo se ve cómo quedará guardada ("5 gotas").
 */
@Composable
private fun DosisNino(
    cantidad: String,
    onCantidad: (String) -> Unit,
    unidad: DosisPediatrica.Unidad,
    onUnidad: (DosisPediatrica.Unidad) -> Unit,
    /** Vuelve a abrir la rueda de mililitros (unidad "ml"). */
    onAbrirRuedaMl: () -> Unit,
    dosisLibre: String,
    onDosisLibre: (String) -> Unit,
    dosisArmada: String?,
    error: Boolean,
    enfoque: FocusRequester,
    enfocar: Boolean,
    onEnfocado: () -> Unit,
    coloresCampo: TextFieldColors,
    estiloCampo: androidx.compose.ui.text.TextStyle
) {
    Etiqueta(stringResource(R.string.med_etiqueta_dosis))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.selectableGroup()) {
        UNIDADES_NINO.chunked(2).forEach { fila ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                fila.forEach { (u, id) ->
                    val texto = stringResource(id)
                    BotonNeon(
                        texto = texto,
                        seleccionado = unidad == u,
                        role = Role.RadioButton,
                        descripcion = stringResource(R.string.med_desc_unidad, texto),
                        tamañoTexto = 20f,
                        altoMin = 60.dp,
                        modifier = Modifier.weight(1f)
                    ) { onUnidad(u) }
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    if (unidad == DosisPediatrica.Unidad.PERSONALIZADA) {
        // Al tocar "Personalizada…" el campo recibe el foco y se abre el teclado.
        LaunchedEffect(enfocar) {
            if (enfocar) {
                enfoque.requestFocus()
                onEnfocado()
            }
        }
        OutlinedTextField(
            value = dosisLibre,
            onValueChange = onDosisLibre,
            placeholder = { Text(stringResource(R.string.med_placeholder_dosis_nino)) },
            textStyle = estiloCampo,
            modifier = Modifier.fillMaxWidth().focusRequester(enfoque),
            shape = RoundedCornerShape(16.dp),
            colors = coloresCampo,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
        )
    } else if (unidad == DosisPediatrica.Unidad.ML) {
        // ml: sin teclado. La cantidad sale de la rueda; tocar el campo la vuelve a abrir.
        val textoCampoMl = dosisArmada ?: stringResource(R.string.med_rueda_ml_titulo)
        Surface(
            onClick = onAbrirRuedaMl,
            shape = RoundedCornerShape(16.dp),
            color = Oscuro.tarjeta,
            border = androidx.compose.foundation.BorderStroke(1.5.dp, if (error) Oscuro.error else Oscuro.acento),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .semantics { contentDescription = textoCampoMl }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = textoCampoMl,
                    color = Oscuro.texto,
                    fontSize = Tipografia.valorCampo,
                    fontWeight = Tipografia.pesoTitulo,
                    modifier = Modifier.weight(1f)
                )
                Text(stringResource(R.string.med_cambiar), color = Oscuro.acento, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (error) {
            Text(
                stringResource(R.string.med_error_cantidad),
                color = Oscuro.error,
                fontSize = 15.sp,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp)
            )
        }
    } else {
        val nombreUnidad = stringResource(UNIDADES_NINO.first { it.first == unidad }.second)
        OutlinedTextField(
            value = cantidad,
            onValueChange = onCantidad,
            label = { Text(stringResource(R.string.med_etiqueta_cantidad)) },
            placeholder = { Text(stringResource(R.string.med_placeholder_cantidad)) },
            suffix = { Text(nombreUnidad.lowercase(), fontSize = 18.sp, color = Oscuro.texto) },
            isError = error,
            supportingText = when {
                error -> { { Text(stringResource(R.string.med_error_cantidad), color = Oscuro.error, fontSize = 15.sp) } }
                dosisArmada != null -> { { Text(stringResource(R.string.med_vista_dosis, dosisArmada), color = Oscuro.texto, fontSize = 15.sp) } }
                else -> null
            },
            textStyle = estiloCampo,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = coloresCampo,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done)
        )
    }
}

/** Dosis más comunes; la primera es la predeterminada para una medicina nueva. */
private val IDS_DOSIS_RAPIDAS = listOf(
    R.string.med_dosis_1_pastilla,
    R.string.med_dosis_2_pastillas,
    R.string.med_dosis_media_pastilla,
    R.string.med_dosis_1_capsula
)

/** Los mismos textos en español (idioma base) y en inglés, en ese orden. */
private fun textosEnTodosLosIdiomas(context: Context, ids: List<Int>): List<List<String>> =
    listOf(Locale.forLanguageTag("es"), Locale.ENGLISH).map { idioma ->
        val configuracion = Configuration(context.resources.configuration).apply { setLocale(idioma) }
        val enIdioma = context.createConfigurationContext(configuracion)
        ids.map { enIdioma.getString(it) }
    }

/** Campo grande que muestra una hora; al tocarlo se abre el reloj. */
@Composable
private fun CampoHora(minutos: Int, descripcion: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = Oscuro.tarjeta,
        border = androidx.compose.foundation.BorderStroke(1.5.dp, Oscuro.acento),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics { contentDescription = descripcion }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.AccessTime, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                text = Agenda.formatearHora(minutos),
                color = Oscuro.texto,
                fontSize = Tipografia.valorCampo,
                fontWeight = Tipografia.pesoTitulo,
                modifier = Modifier.weight(1f)
            )
            Text(stringResource(R.string.med_cambiar), color = Oscuro.acento, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Botón de alto contraste estilo Dark Neon: seleccionado = fondo negro con texto y borde
 * verde neón (contraste ~13:1); sin seleccionar = blanco con borde gris.
 */
@Composable
private fun BotonNeon(
    texto: String,
    seleccionado: Boolean,
    modifier: Modifier = Modifier,
    role: Role = Role.Button,
    descripcion: String? = null,
    tamañoTexto: Float = 18f,
    altoMin: Dp = 64.dp,
    onClick: () -> Unit
) {
    val forma = Formas.campo
    val fuente = remember { MutableInteractionSource() }
    val base = modifier
        .heightIn(min = altoMin)
        .hundirAlPresionar(fuente)
        .clip(forma)
        .background(if (seleccionado) Oscuro.acento else Oscuro.tarjeta, forma)
        .border(if (seleccionado) 0.dp else 1.dp, if (seleccionado) Color.Transparent else Oscuro.bordeCampo, forma)
    val pulsable = if (role == Role.RadioButton) {
        base.selectable(selected = seleccionado, interactionSource = fuente, indication = ripple(), role = role, onClick = onClick)
    } else {
        base.clickable(fuente, ripple(), role = role, onClick = onClick)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = pulsable
            .then(if (descripcion != null) Modifier.semantics { contentDescription = descripcion } else Modifier)
            .padding(horizontal = 8.dp, vertical = 10.dp)
    ) {
        TextoAjustable(
            texto, if (seleccionado) Oscuro.sobreAcento else Oscuro.texto, tamañoTexto,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private val ALTO_FILA_HORAS = 56.dp

/**
 * "¿Cada cuántas horas?": selector compacto de UNA sola fila dentro de la misma tarjeta (sin
 * diálogo). Solo se ve el valor elegido ("Cada 5 horas"); deslizar hacia arriba o abajo sube o
 * baja las horas y la rueda se acomoda sola en un valor. Recorre [RANGO_FRECUENCIA] (1 a 24 h).
 * Con TalkBack: acciones "Más horas" / "Menos horas".
 */
@Composable
private fun RuedaHoras(horas: Int, onHoras: (Int) -> Unit) {
    val primero = RANGO_FRECUENCIA.first
    val total = RANGO_FRECUENCIA.last - primero + 1
    val estado = rememberLazyListState(initialFirstVisibleItemIndex = (horas - primero).coerceIn(0, total - 1))
    val ambito = rememberCoroutineScope()
    // Con una sola fila visible, el elegido es el que ocupa más de la mitad de la ventana.
    val indiceCentral by remember(estado) {
        derivedStateOf {
            val info = estado.layoutInfo
            val centro = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - centro) }?.index
                ?: (horas - primero)
        }
    }
    // El valor se guarda cuando la rueda se detiene (no en cada fila que pasa).
    val onHorasActual by rememberUpdatedState(onHoras)
    LaunchedEffect(estado) {
        snapshotFlow { estado.isScrollInProgress to indiceCentral }
            .collect { (moviendo, i) -> if (!moviendo) onHorasActual(i + primero) }
    }
    fun irA(i: Int) {
        ambito.launch { estado.animateScrollToItem(i.coerceIn(0, total - 1)) }
    }
    val textoMas = stringResource(R.string.med_mas_horas)
    val textoMenos = stringResource(R.string.med_menos_horas)
    val textoCada = stringResource(R.string.med_cada)
    val descripcion = textoCada + " " + pluralStringResource(R.plurals.med_horas, indiceCentral + primero, indiceCentral + primero)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(Oscuro.tarjeta, RoundedCornerShape(16.dp))
            .border(1.5.dp, Oscuro.acento, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = descripcion
                customActions = listOf(
                    CustomAccessibilityAction(textoMas) { irA(indiceCentral + 1); true },
                    CustomAccessibilityAction(textoMenos) { irA(indiceCentral - 1); true }
                )
            }
    ) {
        Text(textoCada, color = Oscuro.texto, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(12.dp))
        // Ventana de una fila: las horas vecinas quedan recortadas y no se ven.
        LazyColumn(
            state = estado,
            flingBehavior = rememberSnapFlingBehavior(estado),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f)
                .height(ALTO_FILA_HORAS)
                .clipToBounds()
        ) {
            items(total) { i ->
                val valor = i + primero
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth().height(ALTO_FILA_HORAS)
                ) {
                    Text(
                        pluralStringResource(R.plurals.med_horas, valor, valor),
                        color = Oscuro.texto,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }
            }
        }
        // Pista visual de que se desliza arriba/abajo.
        Icon(
            Icons.Rounded.UnfoldMore,
            contentDescription = null,
            tint = Oscuro.acento,
            modifier = Modifier.size(28.dp)
        )
    }
}

@Composable
private fun Etiqueta(texto: String) {
    Text(
        text = texto,
        color = Oscuro.texto,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}
