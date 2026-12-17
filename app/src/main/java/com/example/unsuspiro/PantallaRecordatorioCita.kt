package com.example.unsuspiro

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Tipografia
import java.util.Calendar
import java.util.TimeZone
import com.example.unsuspiro.ui.theme.Oscuro

/**
 * Recordatorio de cita o vacuna creado a mano (botón "Recordatorio" de la barra inferior):
 * motivo, fecha y hora. Usa el mismo sistema que los recordatorios por voz
 * ([RecordatoriosCita]): aviso tranquilo sin tono de alarma, la voz lo repite hasta 10 minutos
 * o hasta que se confirme con el botón o la voz, y nunca entra a las medicinas ni al historial.
 * Desde aquí también se ven y eliminan los guardados (la misma hoja de "ESTADO GENERAL").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaRecordatorioCita(onVolver: () -> Unit) {
    val context = LocalContext.current
    IconosBarrasSistema(oscuros = false) // fondo oscuro: íconos claros

    // Por defecto: hoy a las 8:00 AM si aún no son las 8; si no, mañana a esa hora.
    val inicial = remember {
        Calendar.getInstance().apply {
            if (get(Calendar.HOUR_OF_DAY) * 60 + get(Calendar.MINUTE) >= ComandoCitaVoz.HORA_POR_DEFECTO_MIN) {
                add(Calendar.DAY_OF_MONTH, 1)
            }
        }
    }
    var motivo by rememberSaveable { mutableStateOf("") }
    var anio by rememberSaveable { mutableIntStateOf(inicial.get(Calendar.YEAR)) }
    var mes by rememberSaveable { mutableIntStateOf(inicial.get(Calendar.MONTH)) }
    var dia by rememberSaveable { mutableIntStateOf(inicial.get(Calendar.DAY_OF_MONTH)) }
    var minutoDelDia by rememberSaveable { mutableIntStateOf(ComandoCitaVoz.HORA_POR_DEFECTO_MIN) }
    var calendarioAbierto by rememberSaveable { mutableStateOf(false) }
    var relojAbierto by rememberSaveable { mutableStateOf(false) }
    var listaAbierta by rememberSaveable { mutableStateOf(false) }
    var intentoGuardar by rememberSaveable { mutableStateOf(false) }

    val versionCitas by RecordatoriosCita.version.collectAsState()
    val citas = remember(versionCitas) { RecordatoriosCita.leer(context).sortedBy { it.instanteMs } }

    fun instante(): Long = Calendar.getInstance().apply {
        clear()
        set(anio, mes, dia, minutoDelDia / 60, minutoDelDia % 60, 0)
    }.timeInMillis

    val errorMotivo = intentoGuardar && motivo.isBlank()
    val errorPasado = intentoGuardar && instante() <= System.currentTimeMillis()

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

    // El contenido ocupa al menos todo el alto visible: así los botones finales bajan hasta
    // justo encima de la barra inferior (sin hueco grande). Si no cabe (letra grande, teclado),
    // se desplaza como siempre. La reserva de la barra ya incluye el micrófono que sobresale.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Oscuro.fondo)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val altoVisible = maxHeight
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .heightIn(min = altoVisible)
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .padding(bottom = LocalReservaBarra.current)
        ) {
            // Encabezado
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconButton(
                    onClick = onVolver,
                    modifier = Modifier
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
                Spacer(Modifier.width(14.dp))
                Text(
                    stringResource(R.string.cita_manual_titulo),
                    color = Oscuro.texto,
                    fontSize = Tipografia.tituloPantalla,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
                )
            }
            Spacer(Modifier.height(20.dp))

            // Motivo
            EtiquetaCita(stringResource(R.string.cita_manual_motivo))
            OutlinedTextField(
                value = motivo,
                onValueChange = { motivo = it.take(60) },
                placeholder = { Text(stringResource(R.string.cita_manual_motivo_ejemplo)) },
                isError = errorMotivo,
                supportingText = if (errorMotivo) {
                    { Text(stringResource(R.string.cita_manual_error_motivo), color = Oscuro.error, fontSize = 15.sp) }
                } else null,
                textStyle = LocalTextStyle.current.copy(fontSize = 19.sp, color = Oscuro.texto),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = coloresCampo,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done)
            )

            Spacer(Modifier.height(Espacios.xl))

            // Fecha
            EtiquetaCita(stringResource(R.string.cita_manual_fecha))
            val textoFecha = remember(anio, mes, dia) {
                val (patron, idioma) = when (Idioma.lengua()) {
                    Lengua.ES -> "EEEE d 'de' MMMM 'de' yyyy" to "es"
                    Lengua.EN -> "EEEE, MMMM d, yyyy" to "en"
                    Lengua.PT -> "EEEE, d 'de' MMMM 'de' yyyy" to "pt-BR"
                }
                val c = Calendar.getInstance().apply { clear(); set(anio, mes, dia) }
                java.text.SimpleDateFormat(patron, java.util.Locale.forLanguageTag(idioma)).format(c.time)
                    .replaceFirstChar { it.uppercase() }
            }
            CampoTocable(
                icono = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(30.dp)) },
                texto = textoFecha,
                error = errorPasado,
                onClick = { calendarioAbierto = true }
            )

            Spacer(Modifier.height(Espacios.xl))

            // Hora
            EtiquetaCita(stringResource(R.string.cita_manual_hora))
            CampoTocable(
                icono = { Icon(Icons.Rounded.AccessTime, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(30.dp)) },
                texto = Agenda.formatearHora(minutoDelDia),
                error = errorPasado,
                onClick = { relojAbierto = true }
            )
            if (errorPasado) {
                Text(
                    stringResource(R.string.voz_cita_ya_paso),
                    color = Oscuro.error, fontSize = 15.sp,
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp)
                )
            }

            // Espacio mínimo bajo "Hora"; el resto del alto libre empuja los botones hacia abajo.
            Spacer(Modifier.height(Espacios.xxl))
            Spacer(Modifier.weight(1f))

            // Botones finales uno debajo del otro, centrados, de ancho moderado y más bajos;
            // solo texto (sin íconos). Si la letra del sistema es grande, crecen en alto.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Guardar
                BotonPrincipalJit(
                    texto = stringResource(R.string.cita_manual_guardar),
                    tamTexto = 16.sp,
                    altoMinimo = 48.dp,
                    modifier = Modifier.fillMaxWidth(0.8f),
                    onClick = {
                        intentoGuardar = true
                        val cuando = instante()
                        if (motivo.isNotBlank() && cuando > System.currentTimeMillis()) {
                            // Mismo texto que dirá la voz que los recordatorios dictados
                            // ("cita control general" → "cita médica de control general").
                            val escrito = motivo.trim().replaceFirstChar { it.lowercase() }
                            val paraDecir = ComandoCitaVoz.normalizarMotivo(escrito, Idioma.lengua()).ifBlank { escrito }
                            RecordatoriosCita.agregar(context, paraDecir, cuando)
                            Toast.makeText(context, context.getString(R.string.voz_cita_guardada_titulo), Toast.LENGTH_SHORT).show()
                            onVolver()
                        }
                    }
                )

                // Gestionar los guardados: la misma hoja (ver y eliminar) de "ESTADO GENERAL".
                BotonSecundarioJit(
                    texto = stringResource(R.string.cita_manual_ver_guardados),
                    onClick = { listaAbierta = true },
                    tamTexto = 16.sp,
                    altoMinimo = 48.dp,
                    modifier = Modifier.fillMaxWidth(0.8f)
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (calendarioAbierto) {
        // El DatePicker trabaja en UTC: el día elegido se pasa y se lee en UTC.
        val utc = TimeZone.getTimeZone("UTC")
        val inicialUtc = remember(anio, mes, dia) {
            Calendar.getInstance(utc).apply { clear(); set(anio, mes, dia) }.timeInMillis
        }
        val hoyUtc = remember {
            val hoy = Calendar.getInstance()
            Calendar.getInstance(utc).apply {
                clear(); set(hoy.get(Calendar.YEAR), hoy.get(Calendar.MONTH), hoy.get(Calendar.DAY_OF_MONTH))
            }.timeInMillis
        }
        val seleccionables = remember(hoyUtc) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= hoyUtc
            }
        }
        val estado = rememberDatePickerState(
            initialSelectedDateMillis = inicialUtc,
            selectableDates = seleccionables
        )
        DatePickerDialog(
            onDismissRequest = { calendarioAbierto = false },
            confirmButton = {
                BotonTextoVivo(onClick = {
                    estado.selectedDateMillis?.let { ms ->
                        val c = Calendar.getInstance(utc).apply { timeInMillis = ms }
                        anio = c.get(Calendar.YEAR)
                        mes = c.get(Calendar.MONTH)
                        dia = c.get(Calendar.DAY_OF_MONTH)
                    }
                    calendarioAbierto = false
                }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.med_aceptar), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Oscuro.acento)
                }
            },
            dismissButton = {
                BotonTextoVivo(onClick = { calendarioAbierto = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.med_cancelar), fontSize = 19.sp, color = Oscuro.texto)
                }
            }
        ) {
            DatePicker(state = estado, showModeToggle = false)
        }
    }

    if (relojAbierto) {
        DialogoHoraRueda(
            titulo = stringResource(R.string.cita_manual_hora),
            minutoInicial = minutoDelDia,
            onAceptar = {
                minutoDelDia = it
                relojAbierto = false
            },
            onCancelar = { relojAbierto = false },
            textoAceptar = stringResource(R.string.med_aceptar),
            textoCancelar = stringResource(R.string.med_cancelar)
        )
    }

    if (listaAbierta) {
        HojaCitas(
            citas = citas,
            onEliminar = { id -> RecordatoriosCita.eliminar(context, id) },
            onEditar = { c -> RecordatoriosCita.actualizar(context, c.id, c.motivo, c.instanteMs, c.general) },
            onCerrar = { listaAbierta = false }
        )
    }
}

@Composable
private fun EtiquetaCita(texto: String) {
    Text(
        text = texto,
        color = Oscuro.texto,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

/** Campo grande que muestra la fecha o la hora; al tocarlo se abre el calendario o el reloj. */
@Composable
private fun CampoTocable(icono: @Composable () -> Unit, texto: String, error: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = Oscuro.tarjeta,
        border = BorderStroke(1.5.dp, if (error) Oscuro.error else Oscuro.acento),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics { contentDescription = texto }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icono()
            Spacer(Modifier.width(12.dp))
            Text(
                text = texto,
                color = Oscuro.texto,
                fontSize = Tipografia.valorCampo,
                fontWeight = Tipografia.pesoTitulo,
                modifier = Modifier.weight(1f)
            )
            Text(stringResource(R.string.med_cambiar), color = Oscuro.acento, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}
