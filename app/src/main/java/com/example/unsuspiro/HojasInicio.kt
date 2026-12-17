package com.example.unsuspiro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import android.widget.Toast
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Tipografia
import com.example.unsuspiro.ui.theme.Formas
import com.example.unsuspiro.ui.theme.NeonVerdeClaro
import kotlinx.coroutines.launch
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale
import com.example.unsuspiro.ui.theme.Oscuro

// ───────────────────────────────────────────────────────────────
//  Hojas inferiores (bottom sheets) del Dashboard.
// ───────────────────────────────────────────────────────────────

// Tema oscuro (como Inicio) con el acento elegido en Ajustes: ver TemaOscuro.kt.
private val VerdeMenta get() = Oscuro.acentoSuave
private val VerdeSecundario = Oscuro.textoSecundario // dosis y datos secundarios
private val GrisApagado = Oscuro.textoApagado
private val FormaHoja = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** Estado visual de una toma en las tarjetas. */
enum class EstadoToma { EsHora, Proxima, Siguiente }

/** EsHora: su hora ya llegó (dentro del margen). Proxima: la más cercana. Siguiente: otra medicina, más tarde. */
fun estadoDe(t: Toma, proxima: Toma?, ahoraMs: Long): EstadoToma = when {
    t.instanteMs <= ahoraMs -> EstadoToma.EsHora
    proxima != null && t.instanteMs == proxima.instanteMs -> EstadoToma.Proxima
    else -> EstadoToma.Siguiente
}

// ───────── Textos que dependen del idioma ─────────

/** Nombre del día de la semana (1 = lunes … 7 = domingo) en el idioma del teléfono. */
private fun nombreDiaSemanaHoja(dia: Int, mayuscula: Boolean): String {
    val locale = Locale.getDefault()
    // DateFormatSymbols usa los índices de Calendar: domingo = 1, lunes = 2…
    val nombre = DateFormatSymbols.getInstance(locale).weekdays[(dia % 7) + 1]
    return if (mayuscula) nombre.replaceFirstChar { it.titlecase(locale) } else nombre
}

/**
 * "Hoy", "Mañana" o el nombre del día de la toma.
 * @param mayuscula false para usarlo a mitad de frase ("hoy", "lunes"; en inglés "Monday").
 */
@Composable
private fun etiquetaDiaHoja(toma: Toma, mayuscula: Boolean = true): String = when (toma.diasDesdeHoy) {
    -1 -> stringResource(if (mayuscula) R.string.hojas_dia_ayer else R.string.hojas_dia_ayer_frase)
    0 -> stringResource(if (mayuscula) R.string.hojas_dia_hoy else R.string.hojas_dia_hoy_frase)
    1 -> stringResource(if (mayuscula) R.string.hojas_dia_manana else R.string.hojas_dia_manana_frase)
    else -> {
        val c = Calendar.getInstance().apply { timeInMillis = toma.instanteMs }
        nombreDiaSemanaHoja(Agenda.diaSemana(c), mayuscula)
    }
}

/** "Todos los días", "Lunes a viernes"… para lectores de pantalla. */
@Composable
private fun describirDiasHoja(dias: Set<Int>): String = when {
    dias.size == 7 -> stringResource(R.string.hojas_dias_todos)
    dias == setOf(1, 2, 3, 4, 5) -> stringResource(R.string.hojas_dias_lunes_viernes)
    dias == setOf(6, 7) -> stringResource(R.string.hojas_dias_fines_semana)
    else -> dias.sorted().joinToString(", ") { nombreDiaSemanaHoja(it, mayuscula = true) }
}

/** "Cada 8 h", "3 horas fijas"… */
@Composable
private fun frecuenciaHoja(m: Medicamento): String = when {
    m.esPrueba -> pluralStringResource(R.plurals.hojas_frecuencia_prueba, m.intervaloMinutos, m.intervaloMinutos)
    !m.usaHorasFijas -> pluralStringResource(R.plurals.hojas_frecuencia_cada_horas, m.frecuenciaHoras, m.frecuenciaHoras)
    else -> pluralStringResource(R.plurals.hojas_frecuencia_horas_fijas, m.tomasPorDia, m.tomasPorDia)
}

/**
 * Estructura común de todas las hojas: encabezado, contenido desplazable y botones fijos.
 * Los botones cierran con animación y, después de cerrar, ejecutan su acción.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HojaModal(
    icono: ImageVector,
    titulo: String,
    subtitulo: String?,
    onCerrar: () -> Unit,
    textoBoton: String = stringResource(R.string.hojas_entendido),
    accionSecundaria: Pair<String, () -> Unit>? = null,
    /** false: sin la franja verde de arriba (la hoja pone su propio encabezado, p. ej. Calendario). */
    conEncabezado: Boolean = true,
    contenido: @Composable ColumnScope.() -> Unit
) {
    val estado = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val cerrarYLuego: (() -> Unit) -> Unit = { despues ->
        scope.launch { estado.hide() }.invokeOnCompletion {
            onCerrar()
            despues()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = estado,
        shape = FormaHoja,
        containerColor = Oscuro.fondo,
        contentColor = Oscuro.texto,
        dragHandle = null
    ) {
        if (conEncabezado) {
            EncabezadoHoja(icono, titulo, subtitulo)
        } else {
            // Solo la manija, sobre el fondo oscuro.
            Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width = 44.dp, height = 5.dp).background(Oscuro.bordeCampo, CircleShape))
            }
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacios.xl, vertical = Espacios.l),
            verticalArrangement = Arrangement.spacedBy(Espacios.m),
            content = contenido
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Espacios.xl, end = Espacios.xl, top = Espacios.xs, bottom = Espacios.l),
            verticalArrangement = Arrangement.spacedBy(Espacios.s)
        ) {
            BotonPrincipal(textoBoton, Icons.Rounded.Check) { cerrarYLuego {} }
            accionSecundaria?.let { (texto, accion) ->
                BotonSecundario(texto, Icons.Rounded.Add) { cerrarYLuego(accion) }
            }
        }
    }
}

@Composable
private fun EncabezadoHoja(icono: ImageVector, titulo: String, subtitulo: String?) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Oscuro.tarjeta)
    ) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
                .size(width = 44.dp, height = 5.dp)
                .background(Color.White.copy(alpha = 0.45f), CircleShape)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 22.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .background(Oscuro.acentoSuave, CircleShape)
                    .border(1.5.dp, Oscuro.acento, CircleShape)
            ) {
                Icon(icono, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    text = titulo,
                    color = Color.White,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
                )
                if (subtitulo != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(subtitulo, color = Oscuro.textoSecundario, fontSize = 17.sp, lineHeight = 22.sp)
                }
            }
        }
    }
}

@Composable
private fun BotonPrincipal(texto: String, icono: ImageVector, onClick: () -> Unit) {
    BotonPrincipalJit(texto = texto, onClick = onClick, icono = icono, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun BotonSecundario(texto: String, icono: ImageVector, onClick: () -> Unit) {
    BotonSecundarioJit(texto = texto, onClick = onClick, icono = icono, modifier = Modifier.fillMaxWidth(), tamTexto = 17.sp)
}

// ───────── Piezas reutilizables ─────────

@Composable
private fun TituloSeccion(texto: String) {
    Text(
        text = texto,
        color = Oscuro.acento,
        fontSize = Tipografia.tituloSeccion,
        fontWeight = Tipografia.pesoTitulo,
        modifier = Modifier
            .padding(top = 2.dp)
            .semantics { heading() }
    )
}

/**
 * Indicador de estado: círculo con degradado y anillo neón.
 * "¡Es hora!" late suavemente para llamar la atención.
 */
@Composable
private fun IndicadorEstado(estado: EstadoToma) {
    val icono = when (estado) {
        EstadoToma.EsHora -> Icons.Rounded.Alarm
        EstadoToma.Proxima -> Icons.Rounded.NotificationsActive
        EstadoToma.Siguiente -> Icons.Rounded.Schedule
    }
    val latido = if (estado == EstadoToma.EsHora) {
        val t = rememberInfiniteTransition(label = "Latido")
        t.animateFloat(1f, 1.18f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "Escala").value
    } else 1f

    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(60.dp)) {
        if (estado != EstadoToma.Siguiente) {
            Box(
                Modifier
                    .size(60.dp)
                    .scale(latido)
                    .alpha(if (estado == EstadoToma.EsHora) 0.35f else 0.22f)
                    .background(Oscuro.acento, CircleShape)
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .background(
                    if (estado == EstadoToma.Siguiente) Brush.verticalGradient(listOf(Oscuro.campo, Oscuro.tarjeta))
                    else Brush.verticalGradient(listOf(NeonVerdeClaro, Oscuro.acento)),
                    CircleShape
                )
                .border(
                    2.dp,
                    if (estado == EstadoToma.Siguiente) Oscuro.bordeCampo else Oscuro.acento,
                    CircleShape
                )
        ) {
            Icon(
                icono,
                contentDescription = null,
                tint = if (estado == EstadoToma.Siguiente) Oscuro.acento else Oscuro.sobreAcento,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun EtiquetaEstado(estado: EstadoToma, toma: Toma) {
    val dia = if (toma.diasDesdeHoy == 0) "" else " · ${etiquetaDiaHoja(toma).uppercase(Locale.getDefault())}"
    val (texto, fondo, colorTexto) = when (estado) {
        EstadoToma.EsHora -> Triple(stringResource(R.string.hojas_estado_es_hora), Oscuro.acento, Oscuro.sobreAcento)
        EstadoToma.Proxima -> Triple(stringResource(R.string.hojas_estado_proxima) + dia, Oscuro.acentoSuave, Oscuro.acento)
        EstadoToma.Siguiente -> Triple(stringResource(R.string.hojas_estado_siguiente) + dia, Oscuro.campo, Oscuro.textoSecundario)
    }
    Text(
        text = texto,
        color = colorTexto,
        fontSize = Tipografia.etiqueta,
        fontWeight = Tipografia.pesoTitulo,
        letterSpacing = 0.8.sp,
        maxLines = 1,
        modifier = Modifier
            .background(fondo, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/** Hora destacada con ícono de reloj. */
@Composable
private fun ChipHora(toma: Toma, fuerte: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(if (fuerte) Oscuro.acento else Oscuro.campo, RoundedCornerShape(14.dp))
            .border(1.5.dp, if (fuerte) Oscuro.acento else Oscuro.borde, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(
            Icons.Rounded.Schedule,
            contentDescription = null,
            tint = if (fuerte) Oscuro.sobreAcento else Oscuro.acento,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = Agenda.formatearHora(toma.minutoDelDia),
            color = if (fuerte) Oscuro.sobreAcento else Oscuro.texto,
            fontSize = 20.sp,
            fontWeight = Tipografia.pesoTitulo,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Tarjeta premium de la siguiente dosis de una medicina.
 * Muestra solo esa toma: las horas futuras no se listan.
 */
@Composable
private fun TarjetaDosis(
    toma: Toma,
    estado: EstadoToma,
    onTomada: () -> Unit,
    onEditar: (() -> Unit)? = null,
    onEliminar: (() -> Unit)? = null
) {
    val m = toma.medicamento
    val destacado = estado != EstadoToma.Siguiente
    val forma = RoundedCornerShape(26.dp)
    val inicio = stringResource(
        when (estado) {
            EstadoToma.EsHora -> R.string.hojas_desc_es_hora
            EstadoToma.Proxima -> R.string.hojas_desc_proxima
            EstadoToma.Siguiente -> R.string.hojas_desc_siguiente
        },
        m.nombre
    )
    val cuando = stringResource(
        R.string.hojas_dia_a_las,
        etiquetaDiaHoja(toma, mayuscula = false),
        Agenda.formatearHora(toma.minutoDelDia)
    )
    val descripcion = buildString {
        append(inicio)
        if (m.dosis.isNotBlank()) append(", ${m.dosis}")
        append(", ").append(cuando)
    }
    val frecuencia = frecuenciaHoja(m)

    Card(
        shape = forma,
        colors = CardDefaults.cardColors(containerColor = Oscuro.tarjeta),
        elevation = CardDefaults.cardElevation(defaultElevation = if (destacado) 6.dp else 2.dp),
        border = BorderStroke(if (destacado) 2.dp else 1.dp, if (destacado) Oscuro.acento else Oscuro.borde),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                // Superficie plana: acento suave si es la hora, oscura si no (sin degradado).
                .background(if (estado == EstadoToma.EsHora) Oscuro.acentoSuave else Oscuro.tarjeta)
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = descripcion }
            ) {
                IndicadorEstado(estado)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    EtiquetaEstado(estado, toma)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = m.nombre,
                        color = Oscuro.texto,
                        fontSize = Tipografia.tituloDialogo,
                        lineHeight = 27.sp,
                        fontWeight = Tipografia.pesoTitulo,
                        letterSpacing = (-0.2).sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (m.dosis.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = m.dosis,
                            color = VerdeSecundario,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.2.sp
                        )
                    }
                }
                if (onEditar != null) {
                    IconButton(onClick = onEditar, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.hojas_editar_medicina, m.nombre), tint = Oscuro.acento)
                    }
                }
                if (onEliminar != null) {
                    IconButton(onClick = onEliminar, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.hojas_eliminar_medicina, m.nombre), tint = GrisApagado)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = Oscuro.borde)
            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                ChipHora(toma, fuerte = destacado)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = frecuencia,
                    color = VerdeSecundario,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))
            if (estado == EstadoToma.EsHora) {
                BotonVivo(
                    onClick = onTomada,
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Oscuro.acento, contentColor = Oscuro.sobreAcento),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.hojas_ya_la_tome), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                // Su hora aún no llega: el botón queda desactivado y dice desde cuándo se
                // podrá marcar. Así no se registran dosis anticipadas por error.
                BotonContornoVivo(
                    onClick = {},
                    enabled = false,
                    shape = RoundedCornerShape(28.dp),
                    border = BorderStroke(1.5.dp, Oscuro.bordeCampo),
                    colors = ButtonDefaults.outlinedButtonColors(disabledContentColor = GrisApagado),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.hojas_marcar_disponible, cuando),
                        fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/** Confirmación de toma registrada con opción de deshacer (por si se tocó sin querer). */
@Composable
private fun AvisoRegistrada(texto: String?, onDeshacer: () -> Unit) {
    AnimatedVisibility(
        visible = texto != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(Oscuro.acentoSuave, RoundedCornerShape(18.dp))
                .border(1.dp, Oscuro.acento, RoundedCornerShape(18.dp))
                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
        ) {
            Icon(Icons.Rounded.TaskAlt, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text(texto.orEmpty(), color = Color.White, fontSize = 16.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f))
            BotonTextoVivo(onClick = onDeshacer, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.hojas_deshacer), color = Oscuro.acento, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FilaDias(dias: Set<Int>) {
    val descripcionDias = describirDiasHoja(dias)
    val iniciales = stringArrayResource(R.array.hojas_iniciales_dias)
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = descripcionDias
        }
    ) {
        iniciales.forEachIndexed { i, inicial ->
            val activo = (i + 1) in dias
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .background(if (activo) Oscuro.acento else Oscuro.campo, CircleShape)
                    .border(1.5.dp, if (activo) Oscuro.acento else Oscuro.bordeCampo, CircleShape)
            ) {
                // Abreviaturas de 3 letras (portugués: "Seg") en letra algo menor para caber en el círculo.
                Text(
                    inicial, color = if (activo) Oscuro.sobreAcento else GrisApagado,
                    fontSize = if (inicial.length > 1) 10.sp else 14.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
            }
        }
    }
}

/** Tarjeta de medicina activa para el resumen semanal (mismo estilo premium). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TarjetaMedicinaSemana(m: Medicamento) {
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Oscuro.tarjeta),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, Oscuro.borde),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .background(Brush.linearGradient(listOf(Oscuro.tarjetaAlta, Oscuro.tarjeta)))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .background(Oscuro.acentoSuave, CircleShape)
                        .border(2.dp, Oscuro.acento, CircleShape)
                ) {
                    Icon(Icons.Rounded.Medication, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.nombre, color = Oscuro.texto, fontSize = Tipografia.tituloTarjeta, lineHeight = 25.sp, fontWeight = Tipografia.pesoTitulo)
                    if (m.dosis.isNotBlank()) {
                        Text(m.dosis, color = VerdeSecundario, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${m.tomasPorDia * m.dias.size}", color = Oscuro.acento, fontSize = 26.sp, fontWeight = FontWeight.Black)
                    Text(stringResource(R.string.hojas_por_semana), color = VerdeSecundario, fontSize = 13.sp)
                }
            }
            HorizontalDivider(color = Oscuro.borde)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    frecuenciaHoja(m),
                    stringResource(R.string.hojas_al_dia, m.tomasPorDia),
                    if (m.usaHorasFijas) m.horariosDelDia.joinToString(" · ") { Agenda.formatearHora(it) }
                    else stringResource(R.string.hojas_desde_hora, Agenda.formatearHora(m.horaInicioMin))
                ).forEach { dato ->
                    Text(
                        dato,
                        color = Oscuro.texto,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .background(Oscuro.campo, RoundedCornerShape(12.dp))
                            .border(1.dp, Oscuro.borde, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            FilaDias(m.dias)
        }
    }
}

@Composable
internal fun EstadoVacio(icono: ImageVector, titulo: String, texto: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(84.dp)
                .background(Oscuro.acentoSuave, CircleShape)
        ) {
            Icon(icono, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(titulo, color = Oscuro.texto, fontSize = Tipografia.tituloDialogo, fontWeight = Tipografia.pesoTitulo, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(texto, color = Oscuro.textoSecundario, fontSize = 17.sp, lineHeight = 23.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun TarjetaEstadistica(valor: String, etiqueta: String, icono: ImageVector, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(Brush.verticalGradient(listOf(Oscuro.tarjetaAlta, Oscuro.tarjeta)), Formas.tarjeta)
            .border(1.dp, Oscuro.borde, Formas.tarjeta)
            .padding(16.dp)
            .semantics(mergeDescendants = true) {}
    ) {
        Icon(icono, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(valor, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black)
        Text(etiqueta, color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun NotaInformativa(texto: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(Oscuro.tarjeta, RoundedCornerShape(16.dp))
            .border(1.dp, Oscuro.borde, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Icon(Icons.Rounded.Info, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Text(texto, color = Oscuro.texto, fontSize = 16.sp, lineHeight = 22.sp)
    }
}

/**
 * Marca la toma y guarda la última para el aviso con "Deshacer".
 * El texto del aviso se arma al dibujar (no dentro del clic) para que salga en el idioma actual.
 */
@Composable
private fun rememberRegistro(
    onMarcar: (String) -> Unit,
    onDesmarcar: (String) -> Unit
): Triple<String?, (Toma) -> Unit, () -> Unit> {
    var ultima by remember { mutableStateOf<Toma?>(null) }
    val marcar: (Toma) -> Unit = { t ->
        onMarcar(t.clave)
        ultima = t
    }
    val deshacer: () -> Unit = {
        ultima?.let { onDesmarcar(it.clave) }
        ultima = null
    }
    val texto = ultima?.let {
        stringResource(R.string.hojas_toma_registrada, it.medicamento.nombre, Agenda.formatearHora(it.minutoDelDia))
    }
    return Triple(texto, marcar, deshacer)
}

// ───────── Las cuatro hojas ─────────

/** Solo la toma inmediata (o las que coinciden a la misma hora). */
@Composable
fun HojaRecordatorios(
    inmediatas: List<Toma>,
    restantesHoy: Int,
    hayMedicinas: Boolean,
    reloj: State<Long>,
    onMarcarTomada: (String) -> Unit,
    onDesmarcarTomada: (String) -> Unit,
    onAgregar: () -> Unit,
    onCerrar: () -> Unit
) {
    val (aviso, marcar, deshacer) = rememberRegistro(onMarcarTomada, onDesmarcarTomada)
    val primera = inmediatas.firstOrNull()
    // derivedStateOf: la hoja solo se recompone cuando la toma pasa a "¡Es hora!",
    // no en cada segundo del reloj.
    val esHora by remember(primera) { derivedStateOf { primera != null && primera.instanteMs <= reloj.value } }

    HojaModal(
        icono = Icons.Rounded.NotificationsActive,
        titulo = stringResource(R.string.hojas_recordatorios_titulo),
        subtitulo = when {
            !hayMedicinas -> stringResource(R.string.hojas_sin_medicinas_programadas)
            primera == null -> stringResource(R.string.hojas_todo_al_dia_sub)
            esHora -> stringResource(R.string.hojas_es_hora_sub)
            else -> stringResource(
                R.string.hojas_dia_coma_a_las,
                etiquetaDiaHoja(primera),
                Agenda.formatearHora(primera.minutoDelDia)
            )
        },
        onCerrar = onCerrar,
        accionSecundaria = if (!hayMedicinas) stringResource(R.string.hojas_agregar_medicina) to onAgregar else null
    ) {
        AvisoRegistrada(aviso, deshacer)
        when {
            !hayMedicinas -> EstadoVacio(
                Icons.Rounded.Medication,
                stringResource(R.string.hojas_aun_no_medicinas),
                stringResource(R.string.hojas_vacio_recordatorios)
            )
            primera == null -> EstadoVacio(
                Icons.Rounded.TaskAlt,
                stringResource(R.string.hojas_todo_al_dia_titulo),
                stringResource(R.string.hojas_sin_pendientes)
            )
            else -> {
                TituloSeccion(stringResource(if (esHora) R.string.hojas_tomala_ahora else R.string.hojas_tu_proxima_toma))
                inmediatas.forEach { t ->
                    // Todas las inmediatas comparten la misma hora, así que comparten estado.
                    TarjetaDosis(t, if (esHora) EstadoToma.EsHora else EstadoToma.Proxima, onTomada = { marcar(t) })
                }
                val despues = (restantesHoy - inmediatas.count { it.diasDesdeHoy == 0 }).coerceAtLeast(0)
                NotaInformativa(
                    if (despues == 0) stringResource(R.string.hojas_nota_sin_mas)
                    else pluralStringResource(R.plurals.hojas_nota_quedan, despues, despues)
                )
            }
        }
    }
}

/** Una tarjeta por medicina con solo su siguiente dosis. */
@Composable
fun HojaLista(
    siguientes: List<Toma>,
    hayMedicinas: Boolean,
    reloj: State<Long>,
    onMarcarTomada: (String) -> Unit,
    onDesmarcarTomada: (String) -> Unit,
    onEditar: (Long) -> Unit,
    onEliminar: (Long) -> Unit,
    onAgregar: () -> Unit,
    onCerrar: () -> Unit
) {
    val (aviso, marcar, deshacer) = rememberRegistro(onMarcarTomada, onDesmarcarTomada)
    // Estados calculados a partir del reloj, pero la lista solo se recompone si alguno cambia.
    val estados by remember(siguientes) {
        derivedStateOf {
            val ahora = reloj.value
            val proxima = siguientes.firstOrNull()
            siguientes.map { estadoDe(it, proxima, ahora) }
        }
    }
    HojaModal(
        icono = Icons.AutoMirrored.Rounded.EventNote,
        titulo = stringResource(R.string.hojas_lista_titulo),
        subtitulo = stringResource(
            if (!hayMedicinas) R.string.hojas_sin_medicinas_programadas else R.string.hojas_lista_sub
        ),
        onCerrar = onCerrar,
        textoBoton = stringResource(R.string.hojas_cerrar),
        accionSecundaria = stringResource(R.string.hojas_agregar_medicina) to onAgregar
    ) {
        AvisoRegistrada(aviso, deshacer)
        if (!hayMedicinas) {
            EstadoVacio(
                Icons.Rounded.Medication,
                stringResource(R.string.hojas_aun_no_medicinas),
                stringResource(R.string.hojas_vacio_lista)
            )
            return@HojaModal
        }
        siguientes.forEachIndexed { i, t ->
            TarjetaDosis(
                toma = t,
                estado = estados.getOrElse(i) { EstadoToma.Siguiente },
                onTomada = { marcar(t) },
                onEditar = { onEditar(t.medicamento.id) },
                onEliminar = { onEliminar(t.medicamento.id) }
            )
        }
    }
}

@Composable
fun HojaResumen(medicamentos: List<Medicamento>, tomasSemana: Int, onCerrar: () -> Unit) {
    HojaModal(
        icono = Icons.Rounded.Analytics,
        titulo = stringResource(R.string.hojas_resumen_titulo),
        subtitulo = stringResource(R.string.hojas_resumen_sub),
        onCerrar = onCerrar,
        textoBoton = stringResource(R.string.hojas_cerrar)
    ) {
        if (medicamentos.isEmpty()) {
            EstadoVacio(
                Icons.Rounded.Analytics,
                stringResource(R.string.hojas_sin_datos),
                stringResource(R.string.hojas_vacio_resumen)
            )
            return@HojaModal
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            TarjetaEstadistica(
                "${medicamentos.size}",
                pluralStringResource(R.plurals.hojas_medicinas_activas_conteo, medicamentos.size),
                Icons.Rounded.Medication,
                Modifier.weight(1f)
            )
            TarjetaEstadistica(
                "$tomasSemana",
                pluralStringResource(R.plurals.hojas_tomas_semana, tomasSemana),
                Icons.Rounded.CalendarMonth,
                Modifier.weight(1f)
            )
        }
        TituloSeccion(stringResource(R.string.hojas_medicinas_activas))
        medicamentos.forEach { TarjetaMedicinaSemana(it) }
    }
}

/**
 * Medicinas activas (desde "ESTADO GENERAL"), con el mismo estilo de la hoja de citas: una
 * tarjeta por medicina con nombre, dosis, cada cuánto, la próxima toma y "Niño / Bebé" si
 * aplica. Tocar la tarjeta (o el lápiz) abre el formulario de edición de siempre; la papelera
 * usa la misma confirmación de eliminar del panel. Solo muestra datos: no calcula ni marca tomas.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HojaMedicinasActivas(
    medicamentos: List<Medicamento>,
    /** La siguiente toma de cada medicina (la misma de la "Lista de hoy"), por id. */
    proximas: Map<Long, Toma>,
    onEditar: (Long) -> Unit,
    onEliminar: (Long) -> Unit,
    onAgregar: () -> Unit,
    onCerrar: () -> Unit,
    /** Máximo de medicinas por página (Dashboard: 4); null = todas sin paginar. */
    porPagina: Int? = null
) {
    var pagina by rememberSaveable { mutableIntStateOf(0) }
    val por = porPagina ?: medicamentos.size.coerceAtLeast(1)
    val paginaVisible = PaginasLista.ajustar(pagina, medicamentos.size, por)
    val totalPaginas = PaginasLista.totalPaginas(medicamentos.size, por)
    HojaModal(
        icono = Icons.Rounded.Medication,
        titulo = stringResource(R.string.hojas_medicinas_activas),
        subtitulo = if (medicamentos.isEmpty()) stringResource(R.string.hojas_sin_medicinas_programadas)
        else "${medicamentos.size} " + pluralStringResource(R.plurals.hojas_medicinas_activas_conteo, medicamentos.size),
        onCerrar = onCerrar,
        textoBoton = stringResource(R.string.hojas_cerrar),
        accionSecundaria = stringResource(R.string.hojas_agregar_medicina) to onAgregar
    ) {
        if (medicamentos.isEmpty()) {
            EstadoVacio(
                Icons.Rounded.Medication,
                stringResource(R.string.hojas_aun_no_medicinas),
                stringResource(R.string.hojas_vacio_lista)
            )
            return@HojaModal
        }
        NotaInformativa(stringResource(R.string.hojas_med_toque_editar))
        if (totalPaginas > 1) {
            ControlPaginas(
                pagina = paginaVisible,
                total = totalPaginas,
                onAnterior = { pagina = paginaVisible - 1 },
                onSiguiente = { pagina = paginaVisible + 1 }
            )
        }
        PaginasLista.deLaPagina(medicamentos, paginaVisible, por).forEach { m ->
            val proxima = proximas[m.id]
            val detalle = listOfNotNull(
                m.dosis.takeIf { it.isNotBlank() },
                frecuenciaHoja(m),
                if (m.paciente == Paciente.NINO) stringResource(R.string.med_paciente_nino) else null
            ).joinToString(" · ")
            val textoProxima = proxima?.let {
                stringResource(
                    R.string.hojas_med_proxima,
                    stringResource(R.string.hojas_dia_coma_a_las, etiquetaDiaHoja(it, mayuscula = false), Agenda.formatearHora(it.minutoDelDia))
                )
            }
            val editar = stringResource(R.string.hojas_editar_medicina, m.nombre)
            Card(
                onClick = { onEditar(m.id) },
                shape = Formas.tarjeta,
                colors = CardDefaults.cardColors(containerColor = Oscuro.tarjeta),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                border = BorderStroke(1.dp, Oscuro.borde),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)
                ) {
                    Icon(Icons.Rounded.Medication, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.nombre, color = Oscuro.texto, fontSize = Tipografia.tituloTarjeta, lineHeight = 25.sp, fontWeight = Tipografia.pesoTitulo)
                        Text(detalle, color = Oscuro.textoSecundario, fontSize = 16.sp, lineHeight = 21.sp)
                        if (textoProxima != null) {
                            Text(textoProxima, color = Oscuro.acento, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(onClick = { onEditar(m.id) }, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Rounded.Edit, contentDescription = editar, tint = Oscuro.acento, modifier = Modifier.size(26.dp))
                    }
                    IconButton(onClick = { onEliminar(m.id) }, modifier = Modifier.size(52.dp)) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = stringResource(R.string.hojas_eliminar_medicina, m.nombre),
                            tint = Oscuro.error,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }
    }
}

/** "Jueves 26 de noviembre · 8:00 AM" en el idioma del teléfono. */
internal fun fechaCita(instanteMs: Long): String {
    val (patron, idioma) = when (Idioma.lengua()) {
        Lengua.ES -> "EEEE d 'de' MMMM" to "es"
        Lengua.EN -> "EEEE, MMMM d" to "en"
        Lengua.PT -> "EEEE, d 'de' MMMM" to "pt-BR"
    }
    val c = Calendar.getInstance().apply { timeInMillis = instanteMs }
    val dia = java.text.SimpleDateFormat(patron, Locale.forLanguageTag(idioma)).format(java.util.Date(instanteMs))
        .replaceFirstChar { it.uppercase() }
    return "$dia · " + Agenda.formatearHora(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE))
}

/**
 * Recordatorios de citas y vacunas guardados por voz (desde "ESTADO GENERAL"): motivo,
 * fecha y hora, y un botón para eliminar cada uno (pide confirmación). Va aparte de las
 * medicinas: no muestra ni toca tomas, dosis ni historial.
 */
@Composable
fun HojaCitas(
    citas: List<RecordatorioCita>,
    onEliminar: (Long) -> Unit,
    onEditar: (RecordatorioCita) -> Unit,
    onCerrar: () -> Unit,
    /** Máximo de recordatorios por página (Dashboard: 4); null = todos sin paginar. */
    porPagina: Int? = null
) {
    var pagina by rememberSaveable { mutableIntStateOf(0) }
    val por = porPagina ?: citas.size.coerceAtLeast(1)
    val paginaVisible = PaginasLista.ajustar(pagina, citas.size, por)
    val totalPaginas = PaginasLista.totalPaginas(citas.size, por)
    var aEliminar by remember { mutableStateOf<RecordatorioCita?>(null) }
    var aEditar by remember { mutableStateOf<RecordatorioCita?>(null) }
    val generico = stringResource(R.string.cita_motivo_generico)
    val contexto = LocalContext.current
    HojaModal(
        icono = Icons.Rounded.NotificationsActive,
        titulo = stringResource(R.string.hojas_citas_titulo),
        subtitulo = if (citas.isEmpty()) stringResource(R.string.hojas_citas_sin)
        else pluralStringResource(R.plurals.hojas_citas_conteo, citas.size, citas.size),
        onCerrar = onCerrar,
        textoBoton = stringResource(R.string.hojas_cerrar)
    ) {
        if (citas.isEmpty()) {
            EstadoVacio(
                Icons.Rounded.EventAvailable,
                stringResource(R.string.hojas_citas_sin),
                stringResource(R.string.hojas_citas_vacio)
            )
            return@HojaModal
        }
        if (totalPaginas > 1) {
            ControlPaginas(
                pagina = paginaVisible,
                total = totalPaginas,
                onAnterior = { pagina = paginaVisible - 1 },
                onSiguiente = { pagina = paginaVisible + 1 }
            )
        }
        PaginasLista.deLaPagina(citas, paginaVisible, por).forEach { cita ->
            val motivo = cita.motivo.ifBlank { generico }.replaceFirstChar { it.uppercase() }
            val cuando = fechaCita(cita.instanteMs)
            Card(
                shape = Formas.tarjeta,
                colors = CardDefaults.cardColors(containerColor = Oscuro.tarjeta),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                border = BorderStroke(1.dp, Oscuro.borde),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(46.dp)
                            .background(VerdeMenta, CircleShape)
                    ) {
                        Icon(
                            if (cita.general) Icons.Rounded.NotificationsActive else Icons.Rounded.EventAvailable,
                            contentDescription = null,
                            tint = Oscuro.acento,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(motivo, color = Oscuro.texto, fontSize = Tipografia.tituloTarjeta, lineHeight = 25.sp, fontWeight = Tipografia.pesoTitulo)
                        Text(cuando, color = Oscuro.textoSecundario, fontSize = 16.sp, lineHeight = 21.sp)
                        if (CalendarioRecordatorios.noConfirmado(cita, System.currentTimeMillis())) {
                            Spacer(Modifier.height(6.dp))
                            EtiquetaNoConfirmado()
                        }
                    }
                    IconButton(
                        onClick = { aEditar = cita },
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.hojas_citas_editar_desc, motivo),
                            tint = Oscuro.acento,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    IconButton(
                        onClick = { aEliminar = cita },
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.hojas_citas_eliminar_desc, motivo),
                            tint = Oscuro.error,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }
    }

    aEditar?.let { cita ->
        val actualizado = stringResource(R.string.hojas_citas_editado)
        DialogoEditarCita(
            cita = cita,
            onGuardar = { editada ->
                onEditar(editada)
                aEditar = null
                Toast.makeText(contexto, actualizado, Toast.LENGTH_SHORT).show()
            },
            onCancelar = { aEditar = null }
        )
    }

    aEliminar?.let { cita ->
        val motivo = cita.motivo.ifBlank { generico }
        AlertDialog(
            onDismissRequest = { aEliminar = null },
            title = { Text(stringResource(R.string.hojas_citas_eliminar_titulo)) },
            text = { Text(stringResource(R.string.hojas_citas_eliminar_mensaje, motivo, fechaCita(cita.instanteMs))) },
            confirmButton = {
                BotonTextoVivo(onClick = {
                    onEliminar(cita.id)
                    aEliminar = null
                }) { Text(stringResource(R.string.inicio_eliminar), color = Oscuro.error) }
            },
            dismissButton = {
                BotonTextoVivo(onClick = { aEliminar = null }) { Text(stringResource(R.string.inicio_cancelar)) }
            }
        )
    }
}

/**
 * Editar un recordatorio guardado: motivo, tipo (cita/vacuna o general), fecha y hora.
 * Devuelve la copia editada (mismo id); quien la recibe la guarda y reprograma el aviso.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DialogoEditarCita(
    cita: RecordatorioCita,
    onGuardar: (RecordatorioCita) -> Unit,
    onCancelar: () -> Unit,
    /** true: abre con la fecha de mañana y la misma hora ("Programar para mañana" del calendario). */
    iniciarEnManana: Boolean = false
) {
    val original = remember(cita.id) { Calendar.getInstance().apply { timeInMillis = cita.instanteMs } }
    // Ya sonó sin confirmar: se ofrece el atajo "Programar para mañana" a la misma hora.
    val noConfirmado = remember(cita.id) { CalendarioRecordatorios.noConfirmado(cita, System.currentTimeMillis()) }
    val manana = remember(cita.id) {
        Calendar.getInstance().apply {
            timeInMillis = CalendarioRecordatorios.mananaMismaHora(cita.instanteMs, System.currentTimeMillis())
        }
    }
    val inicioFecha = if (iniciarEnManana) manana else original
    val textoInicial = remember(cita.id) { cita.motivo.replaceFirstChar { it.uppercase() } }
    var motivo by rememberSaveable(cita.id) { mutableStateOf(textoInicial) }
    // El tipo (cita/vacuna o general) no se edita aquí: se conserva el que ya tenía.
    val general = cita.general
    var anio by rememberSaveable(cita.id) { mutableIntStateOf(inicioFecha.get(Calendar.YEAR)) }
    var mes by rememberSaveable(cita.id) { mutableIntStateOf(inicioFecha.get(Calendar.MONTH)) }
    var dia by rememberSaveable(cita.id) { mutableIntStateOf(inicioFecha.get(Calendar.DAY_OF_MONTH)) }
    var minutoDelDia by rememberSaveable(cita.id) {
        mutableIntStateOf(original.get(Calendar.HOUR_OF_DAY) * 60 + original.get(Calendar.MINUTE))
    }
    var calendarioAbierto by rememberSaveable(cita.id) { mutableStateOf(false) }
    var relojAbierto by rememberSaveable(cita.id) { mutableStateOf(false) }
    var intentoGuardar by rememberSaveable(cita.id) { mutableStateOf(false) }

    fun instante(): Long = Calendar.getInstance().apply {
        clear()
        set(anio, mes, dia, minutoDelDia / 60, minutoDelDia % 60, 0)
    }.timeInMillis

    val errorMotivo = intentoGuardar && motivo.isBlank()
    val errorPasado = intentoGuardar && instante() <= System.currentTimeMillis()

    val textoFecha = remember(anio, mes, dia) {
        val (patron, idioma) = when (Idioma.lengua()) {
            Lengua.ES -> "EEEE d 'de' MMMM 'de' yyyy" to "es"
            Lengua.EN -> "EEEE, MMMM d, yyyy" to "en"
            Lengua.PT -> "EEEE, d 'de' MMMM 'de' yyyy" to "pt-BR"
        }
        val c = Calendar.getInstance().apply { clear(); set(anio, mes, dia) }
        java.text.SimpleDateFormat(patron, Locale.forLanguageTag(idioma)).format(c.time)
            .replaceFirstChar { it.uppercase() }
    }

    AlertDialog(
        onDismissRequest = onCancelar,
        containerColor = Oscuro.tarjeta,
        icon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = Oscuro.acento) },
        title = {
            Text(
                stringResource(R.string.hojas_citas_editar_titulo),
                color = Oscuro.texto, fontWeight = FontWeight.Bold, fontSize = 22.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it.take(60) },
                    label = { Text(stringResource(R.string.cita_manual_motivo)) },
                    placeholder = { Text(stringResource(R.string.cita_manual_motivo_ejemplo)) },
                    isError = errorMotivo,
                    supportingText = if (errorMotivo) {
                        { Text(stringResource(R.string.cita_manual_error_motivo), color = Oscuro.error) }
                    } else null,
                    textStyle = LocalTextStyle.current.copy(fontSize = 18.sp, color = Oscuro.texto),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Oscuro.acento,
                        unfocusedBorderColor = Oscuro.bordeCampo,
                        focusedLabelColor = Oscuro.acento,
                        unfocusedLabelColor = Oscuro.textoApagado,
                        focusedPlaceholderColor = Oscuro.textoApagado,
                        unfocusedPlaceholderColor = Oscuro.textoApagado,
                        focusedContainerColor = Oscuro.campo,
                        unfocusedContainerColor = Oscuro.campo,
                        errorContainerColor = Oscuro.campo,
                        cursorColor = Oscuro.acento
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // ¿La fecha elegida es mañana? Resalta el botón y el campo de fecha.
                val esManana = anio == manana.get(Calendar.YEAR) &&
                    mes == manana.get(Calendar.MONTH) && dia == manana.get(Calendar.DAY_OF_MONTH)

                if (noConfirmado) {
                    EtiquetaNoConfirmado()
                    val programarManana: () -> Unit = {
                        // Solo rellena la fecha (mañana) y la hora original: se guarda con "Guardar".
                        anio = manana.get(Calendar.YEAR)
                        mes = manana.get(Calendar.MONTH)
                        dia = manana.get(Calendar.DAY_OF_MONTH)
                        minutoDelDia = original.get(Calendar.HOUR_OF_DAY) * 60 + original.get(Calendar.MINUTE)
                    }
                    // Seleccionado: relleno verde con check. Si se elige otro día, vuelve a contorno.
                    Crossfade(targetState = esManana, label = "ProgramarManana") { activo ->
                        val m = Modifier.fillMaxWidth().semantics { selected = activo }
                        if (activo) {
                            BotonPrincipalJit(
                                texto = stringResource(R.string.recordatorio_programar_manana),
                                icono = Icons.Rounded.Check,
                                onClick = programarManana,
                                tamTexto = 16.sp,
                                modifier = m
                            )
                        } else {
                            BotonSecundarioJit(
                                texto = stringResource(R.string.recordatorio_programar_manana),
                                icono = Icons.Rounded.Update,
                                onClick = programarManana,
                                tamTexto = 16.sp,
                                modifier = m
                            )
                        }
                    }
                }
                CampoEditarCita(
                    icono = Icons.Rounded.CalendarMonth,
                    etiqueta = stringResource(R.string.cita_manual_fecha),
                    texto = textoFecha,
                    error = errorPasado,
                    onClick = { calendarioAbierto = true },
                    insignia = if (esManana) stringResource(R.string.hojas_dia_manana) else null
                )
                CampoEditarCita(
                    icono = Icons.Rounded.Schedule,
                    etiqueta = stringResource(R.string.cita_manual_hora),
                    texto = Agenda.formatearHora(minutoDelDia),
                    error = errorPasado,
                    onClick = { relojAbierto = true }
                )
                if (errorPasado) {
                    Text(stringResource(R.string.voz_cita_ya_paso), color = Oscuro.error, fontSize = 15.sp)
                }
            }
        },
        confirmButton = {
            BotonTextoVivo(onClick = {
                intentoGuardar = true
                val cuando = instante()
                if (motivo.isNotBlank() && cuando > System.currentTimeMillis()) {
                    val escrito = motivo.trim()
                    val nuevoMotivo = when {
                        // Sin cambios en el texto: se conserva tal cual se guardó.
                        escrito.equals(textoInicial.trim(), ignoreCase = true) -> cita.motivo
                        general -> escrito.replaceFirstChar { it.lowercase() }
                        else -> {
                            // Igual que al crear a mano: "cita control general" → "cita médica de control general".
                            val minuscula = escrito.replaceFirstChar { it.lowercase() }
                            ComandoCitaVoz.normalizarMotivo(minuscula, Idioma.lengua()).ifBlank { minuscula }
                        }
                    }
                    onGuardar(cita.copy(motivo = nuevoMotivo, instanteMs = cuando, general = general))
                }
            }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.hojas_citas_guardar_cambios), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Oscuro.acento)
            }
        },
        dismissButton = {
            BotonTextoVivo(onClick = onCancelar, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.med_cancelar), fontSize = 18.sp, color = Oscuro.texto)
            }
        }
    )

    if (calendarioAbierto) {
        // El DatePicker trabaja en UTC: el día elegido se pasa y se lee en UTC.
        val utc = java.util.TimeZone.getTimeZone("UTC")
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
        val estado = rememberDatePickerState(initialSelectedDateMillis = inicialUtc, selectableDates = seleccionables)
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
}

/** Campo tocable de fecha u hora del diálogo de edición. */
@Composable
private fun CampoEditarCita(
    icono: ImageVector,
    etiqueta: String,
    texto: String,
    error: Boolean,
    onClick: () -> Unit,
    /** Si no es null, el campo se resalta y muestra esta insignia (p. ej. "Mañana"). */
    insignia: String? = null
) {
    val destacado = insignia != null && !error
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (destacado) Oscuro.acentoSuave else Oscuro.campo,
        border = BorderStroke(if (destacado) 2.dp else 1.5.dp, if (error) Oscuro.error else Oscuro.acento),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .semantics { contentDescription = "$etiqueta: $texto" }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Icon(icono, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(etiqueta, color = GrisApagado, fontSize = 13.sp)
                    if (insignia != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            insignia,
                            color = Oscuro.sobreAcento, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                            modifier = Modifier
                                .background(Oscuro.acento, RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(texto, color = Oscuro.texto, fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp)
            }
            Text(stringResource(R.string.med_cambiar), color = Oscuro.acento, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}
