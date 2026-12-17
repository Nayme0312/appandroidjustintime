package com.example.unsuspiro

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.AmarilloHora
import com.example.unsuspiro.ui.theme.FondoDashboard
import com.example.unsuspiro.ui.theme.NeonVerde
import com.example.unsuspiro.ui.theme.RojoErrorNeon
import com.example.unsuspiro.ui.theme.TarjetaDashboard
import com.example.unsuspiro.ui.theme.VerdeEstadoTomada
import com.example.unsuspiro.ui.theme.TextoSecundarioDash

/** Borde de controles sin seleccionar: contraste 3:1 sobre el fondo (visible, no decorativo). */
private val BordeControl = Color(0xFF5B6B7D)

/**
 * Historial de Dosis (desde Ajustes). Lee el historial real guardado en DataStore
 * (cada "Ya la tomé" y cada toma que pasó sin marcarse); se actualiza solo cuando cambia.
 * Pestañas Todas / Tomadas / Omitidas y páginas de [Historial.TAM_PAGINA] registros,
 * así solo se dibujan unas pocas tarjetas aunque haya miles de dosis.
 */
@Composable
fun PantallaHistorial(
    historial: List<RegistroDosis>,
    medicamentos: List<Medicamento>,
    onVolver: () -> Unit,
    onAbrir: () -> Unit = {}
) {
    IconosBarrasSistema(oscuros = false)
    // Al entrar se registran las omitidas y se borra lo de más de 35 días (30 + 5 de gracia).
    LaunchedEffect(Unit) { onAbrir() }

    val context = LocalContext.current
    // El aviso de borrado se recalcula si la pantalla queda abierta horas (cambia cada hora).
    val reloj = rememberRelojSegundos()
    val hora by remember { derivedStateOf { reloj.value / (60L * 60 * 1000) } }
    val idsActivos = remember(medicamentos) { medicamentos.map { it.id }.toSet() }

    var filtroNombre by rememberSaveable { mutableStateOf(Historial.Filtro.TODAS.name) }
    val filtro = Historial.Filtro.valueOf(filtroNombre)
    var indicePagina by rememberSaveable { mutableIntStateOf(0) }

    val tomadas = remember(historial) { historial.count { it.estado == EstadoDosis.TOMADA } }
    val conteos = mapOf(
        Historial.Filtro.TODAS to historial.size,
        Historial.Filtro.TOMADAS to tomadas,
        Historial.Filtro.OMITIDAS to historial.size - tomadas
    )
    val filtrada = remember(historial, filtro) { Historial.filtrar(historial, filtro) }
    val pagina = remember(filtrada, indicePagina) { Historial.pagina(filtrada, indicePagina) }

    // Cada página nueva empieza arriba.
    val estadoLista = rememberLazyListState()
    LaunchedEffect(pagina.indice, filtro) { estadoLista.scrollToItem(0) }

    // Exportación en dos pasos: 1) fechas Desde/Hasta (o atajo), 2) PDF o Excel.
    // Se exportan todas las dosis del rango, sin importar la pestaña abierta.
    var pasoExportar by rememberSaveable { mutableIntStateOf(PASO_NINGUNO) }
    var desdeExportar by rememberSaveable { mutableLongStateOf(0L) }
    var hastaExportar by rememberSaveable { mutableLongStateOf(0L) }
    val exportar = { pasoExportar = PASO_FECHAS }
    when (pasoExportar) {
        PASO_FECHAS -> DialogoRangoFechas(
            historial = historial,
            onConfirmar = { desde, hasta ->
                desdeExportar = desde
                hastaExportar = hasta
                pasoExportar = PASO_FORMATO
            },
            onCerrar = { pasoExportar = PASO_NINGUNO }
        )
        PASO_FORMATO -> {
            val periodo = Historial.descripcionPeriodo(desdeExportar, hastaExportar, Idioma.lengua())
            val enRango = Historial.enRango(historial, desdeExportar, hastaExportar)
            DialogoFormato(
                periodo = periodo,
                cantidad = enRango.size,
                onElegir = { formato ->
                    pasoExportar = PASO_NINGUNO
                    ExportarHistorial.compartir(context, enRango, idsActivos, formato, periodo)
                },
                onCerrar = { pasoExportar = PASO_FECHAS } // vuelve a las fechas
            )
        }
    }

    val hayProximosABorrar = remember(historial, hora) {
        Historial.hayProximosABorrar(historial, System.currentTimeMillis())
    }
    var avisoCerrado by rememberSaveable { mutableStateOf(false) }
    val mostrarAviso = hayProximosABorrar && !avisoCerrado

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FondoDashboard)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp)
    ) {
        // Encabezado: volver · título · exportar
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) {
            IconButton(
                onClick = onVolver,
                modifier = Modifier
                    .size(52.dp)
                    .background(TarjetaDashboard, CircleShape)
                    .border(2.dp, NeonVerde, CircleShape)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.historial_volver), tint = NeonVerde, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.width(12.dp))
            TextoAjustable(
                stringResource(R.string.historial_titulo), Color.White, 24f,
                fontWeight = FontWeight.Black, maxLines = 2, tamañoMin = 17f,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            Spacer(Modifier.width(8.dp))
            BotonExportar(habilitado = historial.isNotEmpty(), onClick = exportar)
        }

        // Pestañas de filtro
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().selectableGroup()
        ) {
            Historial.Filtro.entries.forEach { f ->
                Pestana(
                    texto = stringResource(
                        when (f) {
                            Historial.Filtro.TODAS -> R.string.historial_filtro_todas
                            Historial.Filtro.TOMADAS -> R.string.historial_filtro_tomadas
                            Historial.Filtro.OMITIDAS -> R.string.historial_filtro_omitidas
                        }
                    ),
                    conteo = conteos.getValue(f),
                    color = when (f) {
                        Historial.Filtro.TODAS -> NeonVerde
                        Historial.Filtro.TOMADAS -> VerdeEstadoTomada // fijo: no se confunde con "omitidas"
                        Historial.Filtro.OMITIDAS -> RojoErrorNeon
                    },
                    seleccionada = f == filtro,
                    modifier = Modifier.weight(1f)
                ) {
                    if (f != filtro) {
                        filtroNombre = f.name
                        indicePagina = 0
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Lista + aviso flotante encima
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (pagina.registros.isEmpty()) {
                ListaVacia(filtro, hayRegistros = historial.isNotEmpty())
            } else {
                LazyColumn(
                    state = estadoLista,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    // Con el aviso visible se deja espacio para que no tape las últimas tarjetas.
                    contentPadding = PaddingValues(bottom = if (mostrarAviso) 150.dp else 8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(pagina.registros, key = { it.clave }, contentType = { "dosis" }) {
                        TarjetaDosis(it, activa = it.medId in idsActivos)
                    }
                }
            }

            if (mostrarAviso) {
                AvisoBorrado(
                    onExportar = exportar,
                    onCerrar = { avisoCerrado = true },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                )
            }
        }

        if (pagina.total > 1) {
            ControlPaginas(
                pagina = pagina,
                onAnterior = { indicePagina = pagina.indice - 1 },
                onSiguiente = { indicePagina = pagina.indice + 1 }
            )
        }
        // Espacio de la barra de navegación inferior, que flota sobre la pantalla.
        Spacer(Modifier.height(8.dp + LocalReservaBarra.current))
    }
}

// ───────── Encabezado y pestañas ─────────

/**
 * Botón "📥 Exportar" compacto de la cabecera: elige formato y abre el menú de compartir.
 * Se ve como una píldora de 40 dp con borde fino, pero el área táctil sigue siendo de 48 dp
 * (minimumInteractiveComponentSize). El lector de pantalla dice "Exportar historial".
 */
@Composable
private fun BotonExportar(habilitado: Boolean, onClick: () -> Unit) {
    val forma = RoundedCornerShape(20.dp)
    val fuente = remember { MutableInteractionSource() }
    val color = if (habilitado) NeonVerde else BordeControl
    val etiqueta = stringResource(R.string.historial_exportar_titulo)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .widthIn(max = 130.dp)
            .heightIn(min = 40.dp)
            .hundirAlPresionar(fuente)
            .clip(forma)
            .background(TarjetaDashboard, forma)
            .border(1.5.dp, color, forma)
            .clickable(
                enabled = habilitado, interactionSource = fuente, indication = ripple(),
                role = Role.Button, onClickLabel = etiqueta, onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = etiqueta }
    ) {
        Icon(Icons.Default.Download, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        TextoAjustable(
            stringResource(R.string.historial_boton_exportar), if (habilitado) Color.White else TextoSecundarioDash, 14f,
            fontWeight = FontWeight.SemiBold, maxLines = 1, tamañoMin = 11f
        )
    }
}

/** Pestaña tipo chip: "Tomadas" con su conteo debajo. */
@Composable
private fun Pestana(
    texto: String,
    conteo: Int,
    color: Color,
    seleccionada: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val forma = RoundedCornerShape(14.dp)
    val fuente = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 52.dp)
            .hundirAlPresionar(fuente)
            .clip(forma)
            .background(if (seleccionada) color else TarjetaDashboard, forma)
            .border(2.dp, if (seleccionada) color else BordeControl, forma)
            .selectable(
                selected = seleccionada, interactionSource = fuente, indication = ripple(),
                role = Role.Tab, onClick = onClick
            )
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$texto, $conteo" }
    ) {
        val tinta = if (seleccionada) Color.Black else Color.White
        TextoAjustable(texto, tinta, 16f, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, tamañoMin = 12f)
        Text("$conteo", color = if (seleccionada) Color.Black else color, fontSize = 14.sp, fontWeight = FontWeight.Black, lineHeight = 16.sp)
    }
}

// ───────── Tarjeta de dosis ─────────

/** Tarjeta compacta: barra de color a la izquierda, nombre y fecha, cápsula de estado a la derecha. */
@Composable
private fun TarjetaDosis(r: RegistroDosis, activa: Boolean) {
    val tomada = r.estado == EstadoDosis.TOMADA
    val color = if (tomada) VerdeEstadoTomada else RojoErrorNeon // fijo: estado, no acento
    val estado = stringResource(if (tomada) R.string.historial_estado_tomada else R.string.historial_estado_omitida)
    val fecha = Historial.fechaTarjeta(r.instanteMs, Idioma.lengua())
    val txtEliminadaVoz = stringResource(R.string.historial_tarjeta_eliminada_voz)
    val fechaEliminada = stringResource(R.string.historial_tarjeta_fecha_eliminada, fecha)
    val forma = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(forma)
            .background(TarjetaDashboard)
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append(r.nombre)
                    if (r.dosis.isNotBlank()) append(", ").append(r.dosis)
                    append(", ").append(fecha.replace(" - ", ", ")).append(", ").append(estado)
                    if (!activa) append(", ").append(txtEliminadaVoz)
                }
            }
    ) {
        // Barra indicadora del estado
        Box(Modifier.width(5.dp).fillMaxHeight().background(color))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (r.dosis.isNotBlank()) "${r.nombre} · ${r.dosis}" else r.nombre,
                    color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Schedule, contentDescription = null, tint = TextoSecundarioDash, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (activa) fecha else fechaEliminada,
                        color = TextoSecundarioDash, fontSize = 14.sp, lineHeight = 17.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            // Cápsula de estado
            Text(
                estado,
                color = color, fontSize = 13.sp, fontWeight = FontWeight.Black,
                modifier = Modifier
                    .background(color.copy(alpha = 0.14f), CircleShape)
                    .border(1.dp, color, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun ListaVacia(filtro: Historial.Filtro, hayRegistros: Boolean) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(top = 40.dp)
    ) {
        Icon(Icons.Default.History, contentDescription = null, tint = TextoSecundarioDash, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                !hayRegistros -> stringResource(R.string.historial_vacio_sin_registros)
                filtro == Historial.Filtro.OMITIDAS -> stringResource(R.string.historial_vacio_omitidas)
                else -> stringResource(R.string.historial_vacio_tomadas)
            },
            color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
        )
        if (!hayRegistros) {
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.historial_vacio_explicacion),
                color = TextoSecundarioDash, fontSize = 16.sp, textAlign = TextAlign.Center, lineHeight = 22.sp
            )
        }
    }
}

// ───────── Paginación ─────────

private val PildoraFondo = Brush.horizontalGradient(
    listOf(Color(0xFF171D1B), Color(0xFF242C29), Color(0xFF1B2621))
)
private val PildoraBorde = Color(0xFF3A4A42).copy(alpha = 0.75f)
private val GlowVerde = Color(0xFF22C55E)
private val BotonApagadoFondo = Color(0xFF2C3331)
private val BotonApagadoIcono = Color(0xFF68706E)
private val BotonActivoFondo = Brush.linearGradient(listOf(Color(0xFF2ECC71), Color(0xFF24B85B)))
private val BotonActivoBorde = Color(0xFF86EFAC)

/**
 * Píldora oscura "Página X de Y" con botones circulares. Solo cambia la apariencia: la
 * lógica de páginas y los callbacks son los de siempre. El resplandor verde de la píldora
 * se carga hacia el lado que tiene botón activo.
 */
@Composable
private fun ControlPaginas(pagina: Historial.Pagina, onAnterior: () -> Unit, onSiguiente: () -> Unit) {
    val hayAnterior = pagina.indice > 0
    val haySiguiente = pagina.indice < pagina.total - 1
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 6.dp)
            .height(58.dp)
            // Halo verde suave detrás de la píldora, más intenso hacia el lado activo.
            .drawBehind {
                val r = size.height / 2
                fun halo(x: Float) = drawCircle(
                    Brush.radialGradient(
                        listOf(GlowVerde.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(x, r), radius = size.height * 1.1f
                    ),
                    radius = size.height * 1.1f, center = Offset(x, r)
                )
                if (hayAnterior) halo(r)
                if (haySiguiente) halo(size.width - r)
            }
            .shadow(8.dp, CircleShape, ambientColor = GlowVerde.copy(alpha = 0.25f), spotColor = GlowVerde.copy(alpha = 0.35f))
            .clip(CircleShape)
            .background(PildoraFondo, CircleShape)
            .border(1.dp, PildoraBorde, CircleShape)
            .padding(horizontal = 5.dp)
    ) {
        BotonPagina(
            stringResource(R.string.historial_pagina_anterior), Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
            habilitado = hayAnterior, onClick = onAnterior
        )
        Text(
            stringResource(R.string.historial_pagina_de, pagina.indice + 1, pagina.total),
            color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }
        )
        BotonPagina(
            stringResource(R.string.historial_pagina_siguiente), Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            habilitado = haySiguiente, onClick = onSiguiente
        )
    }
}

/**
 * Botón circular de 42 dp dentro de una zona táctil de 48 dp. Activo: verde con degradado,
 * borde verde claro y halo; apagado: gris oscuro con flecha gris.
 */
@Composable
private fun BotonPagina(texto: String, icono: ImageVector, habilitado: Boolean, onClick: () -> Unit) {
    val fuente = remember { MutableInteractionSource() }
    // Para TalkBack se lee "Anterior" / "Siguiente", sin las flechas del texto.
    val descripcion = texto.filterNot { it == '◀' || it == '▶' }.trim()
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .hundirAlPresionar(fuente)
            .clip(CircleShape)
            .clickable(
                enabled = habilitado, interactionSource = fuente, indication = ripple(),
                role = Role.Button, onClick = onClick
            )
            .semantics { contentDescription = descripcion }
    ) {
        val circulo = if (habilitado) {
            Modifier
                .drawBehind {
                    drawCircle(
                        Brush.radialGradient(listOf(GlowVerde.copy(alpha = 0.45f), Color.Transparent)),
                        radius = size.minDimension * 0.62f
                    )
                }
                .clip(CircleShape)
                .background(BotonActivoFondo, CircleShape)
                .border(1.dp, BotonActivoBorde, CircleShape)
        } else {
            Modifier.clip(CircleShape).background(BotonApagadoFondo, CircleShape)
        }
        Box(Modifier.size(42.dp).then(circulo), contentAlignment = Alignment.Center) {
            Icon(
                icono, contentDescription = null,
                tint = if (habilitado) Color.White else BotonApagadoIcono,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

// ───────── Exportar y aviso de 30 días ─────────

private const val PASO_NINGUNO = 0
private const val PASO_FECHAS = 1
private const val PASO_FORMATO = 2

/** Atajos rápidos: últimos 7, 15 y 30 días. */
private val ATAJOS_DIAS = listOf(7, 15, Historial.DIAS_RETENCION)

private const val CAMPO_NINGUNO = 0
private const val CAMPO_DESDE = 1
private const val CAMPO_HASTA = 2

/**
 * Elegir qué días exportar: "Desde [fecha]" y "Hasta [fecha]", cada uno abre el calendario,
 * más los atajos de 7, 15 y 30 días. Deja elegir todo lo que todavía se guarda (los 35 días
 * con el periodo de gracia, hasta hoy). Entrega el rango local [desde, hasta) en milisegundos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DialogoRangoFechas(
    historial: List<RegistroDosis>,
    onConfirmar: (desdeMs: Long, hastaMs: Long) -> Unit,
    onCerrar: () -> Unit
) {
    val ahora = remember { System.currentTimeMillis() }
    // Las fechas se guardan como medianoche UTC (lo que usa el calendario de Material).
    val hoyUtc = remember { Historial.utcDesdeDiaLocal(ahora) }
    fun inicioUtcDe(dias: Int) = Historial.utcDesdeDiaLocal(Historial.rangoUltimosDias(dias, ahora).first)
    val minUtc = remember { inicioUtcDe(Historial.DIAS_GUARDADOS) }

    // Por defecto: los últimos 30 días.
    var desdeUtc by rememberSaveable { mutableLongStateOf(inicioUtcDe(Historial.DIAS_RETENCION)) }
    var hastaUtc by rememberSaveable { mutableLongStateOf(hoyUtc) }
    var campoAbierto by rememberSaveable { mutableIntStateOf(CAMPO_NINGUNO) }

    val rango = Historial.rangoDesdeSelector(desdeUtc, hastaUtc)
    val cantidad = remember(rango, historial) { Historial.enRango(historial, rango.first, rango.second).size }
    val dias = Historial.diasEnRango(rango.first, rango.second)
    val lengua = Idioma.lengua()

    when (campoAbierto) {
        CAMPO_DESDE -> DialogoUnaFecha(
            titulo = stringResource(R.string.historial_fechas_elegir_desde),
            inicialUtc = desdeUtc, minUtc = minUtc, maxUtc = hoyUtc,
            onElegir = {
                desdeUtc = it
                if (hastaUtc < it) hastaUtc = it // "Hasta" nunca queda antes de "Desde"
                campoAbierto = CAMPO_NINGUNO
            },
            onCerrar = { campoAbierto = CAMPO_NINGUNO }
        )
        CAMPO_HASTA -> DialogoUnaFecha(
            titulo = stringResource(R.string.historial_fechas_elegir_hasta),
            inicialUtc = hastaUtc, minUtc = minUtc, maxUtc = hoyUtc,
            onElegir = {
                hastaUtc = it
                if (desdeUtc > it) desdeUtc = it
                campoAbierto = CAMPO_NINGUNO
            },
            onCerrar = { campoAbierto = CAMPO_NINGUNO }
        )
    }

    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = TarjetaDashboard,
        titleContentColor = Color.White,
        textContentColor = TextoSecundarioDash,
        title = { Text(stringResource(R.string.historial_fechas_pregunta), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Atajos: un toque marca los últimos 7, 15 o 30 días.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.selectableGroup()) {
                    ATAJOS_DIAS.forEach { d ->
                        val marcado = desdeUtc == inicioUtcDe(d) && hastaUtc == hoyUtc
                        ChipAtajo(pluralStringResource(R.plurals.historial_n_dias, d, d), marcado) {
                            desdeUtc = inicioUtcDe(d)
                            hastaUtc = hoyUtc
                        }
                    }
                }
                CampoFecha(
                    etiqueta = stringResource(R.string.historial_fechas_desde),
                    fecha = Historial.fechaCorta(Historial.diaLocalDesdeUtc(desdeUtc), lengua),
                    onClick = { campoAbierto = CAMPO_DESDE }
                )
                CampoFecha(
                    etiqueta = stringResource(R.string.historial_fechas_hasta),
                    fecha = Historial.fechaCorta(Historial.diaLocalDesdeUtc(hastaUtc), lengua),
                    onClick = { campoAbierto = CAMPO_HASTA }
                )
                Text(
                    if (cantidad == 0) stringResource(R.string.historial_fechas_sin_dosis)
                    else stringResource(
                        R.string.historial_dias_y_dosis,
                        pluralStringResource(R.plurals.historial_n_dias, dias, dias),
                        pluralStringResource(R.plurals.historial_n_dosis, cantidad, cantidad)
                    ),
                    color = if (cantidad == 0) AmarilloHora else Color.White,
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        },
        confirmButton = {
            BotonTextoVivo(onClick = { onConfirmar(rango.first, rango.second) }, enabled = cantidad > 0) {
                Text(
                    stringResource(R.string.historial_siguiente),
                    color = if (cantidad > 0) NeonVerde else BordeControl,
                    fontWeight = FontWeight.Black, fontSize = 17.sp
                )
            }
        },
        dismissButton = {
            BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.historial_cancelar), color = TextoSecundarioDash, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        }
    )
}

/** Botón grande "Desde  15/10/2026  📅": al tocarlo abre el calendario. */
@Composable
private fun CampoFecha(etiqueta: String, fecha: String, onClick: () -> Unit) {
    val forma = RoundedCornerShape(14.dp)
    val fuente = remember { MutableInteractionSource() }
    val accion = stringResource(R.string.historial_fechas_cambiar)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .hundirAlPresionar(fuente)
            .clip(forma)
            .background(FondoDashboard, forma)
            .border(2.dp, NeonVerde, forma)
            .clickable(interactionSource = fuente, indication = ripple(), role = Role.Button, onClickLabel = accion, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$etiqueta, $fecha" }
    ) {
        Column(Modifier.weight(1f)) {
            Text(etiqueta, color = TextoSecundarioDash, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(fecha, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black)
        }
        Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = NeonVerde, modifier = Modifier.size(26.dp))
    }
}

/** Calendario de un solo día, limitado a [minUtc]..[maxUtc] (medianoches UTC). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DialogoUnaFecha(
    titulo: String,
    inicialUtc: Long,
    minUtc: Long,
    maxUtc: Long,
    onElegir: (Long) -> Unit,
    onCerrar: () -> Unit
) {
    val años = remember(minUtc, maxUtc) {
        val u = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        u.timeInMillis = minUtc
        val desde = u.get(java.util.Calendar.YEAR)
        u.timeInMillis = maxUtc
        desde..u.get(java.util.Calendar.YEAR)
    }
    val seleccionables = remember(minUtc, maxUtc, años) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis in minUtc..maxUtc
            override fun isSelectableYear(year: Int) = year in años
        }
    }
    val estado = rememberDatePickerState(
        initialSelectedDateMillis = inicialUtc,
        initialDisplayedMonthMillis = inicialUtc,
        yearRange = años,
        initialDisplayMode = DisplayMode.Picker,
        selectableDates = seleccionables
    )
    val elegido = estado.selectedDateMillis
    val colores = coloresCalendario()
    DatePickerDialog(
        onDismissRequest = onCerrar,
        colors = colores,
        confirmButton = {
            BotonTextoVivo(onClick = { elegido?.let(onElegir) }, enabled = elegido != null) {
                Text(
                    stringResource(R.string.historial_aceptar),
                    color = if (elegido != null) NeonVerde else BordeControl,
                    fontWeight = FontWeight.Black, fontSize = 17.sp
                )
            }
        },
        dismissButton = {
            BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.historial_cancelar), color = TextoSecundarioDash, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        }
    ) {
        DatePicker(
            state = estado,
            colors = colores,
            showModeToggle = false,
            title = {
                Text(
                    titulo, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                )
            },
            headline = {
                Text(
                    elegido?.let { Historial.fechaCorta(Historial.diaLocalDesdeUtc(it), Idioma.lengua()) } ?: "",
                    color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 8.dp)
                )
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun coloresCalendario() = DatePickerDefaults.colors(
    containerColor = TarjetaDashboard,
    titleContentColor = Color.White,
    headlineContentColor = Color.White,
    weekdayContentColor = TextoSecundarioDash,
    subheadContentColor = NeonVerde,
    navigationContentColor = NeonVerde,
    yearContentColor = Color.White,
    currentYearContentColor = NeonVerde,
    selectedYearContentColor = Color.Black,
    selectedYearContainerColor = NeonVerde,
    dayContentColor = Color.White,
    disabledDayContentColor = BordeControl,
    selectedDayContentColor = Color.Black,
    selectedDayContainerColor = NeonVerde,
    todayContentColor = NeonVerde,
    todayDateBorderColor = NeonVerde,
    dayInSelectionRangeContainerColor = NeonVerde.copy(alpha = 0.22f),
    dayInSelectionRangeContentColor = Color.White,
    dividerColor = BordeControl
)

@Composable
private fun ChipAtajo(texto: String, marcado: Boolean, onClick: () -> Unit) {
    val forma = RoundedCornerShape(20.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(forma)
            .background(if (marcado) NeonVerde else FondoDashboard, forma)
            .border(1.5.dp, if (marcado) NeonVerde else BordeControl, forma)
            .selectable(selected = marcado, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        Text(texto, color = if (marcado) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** Elegir PDF (para imprimir o llevar al médico) o Excel (tabla para ordenar y filtrar). */
@Composable
private fun DialogoFormato(
    periodo: String,
    cantidad: Int,
    onElegir: (ExportarHistorial.Formato) -> Unit,
    onCerrar: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = TarjetaDashboard,
        titleContentColor = Color.White,
        textContentColor = TextoSecundarioDash,
        title = { Text(stringResource(R.string.historial_exportar_titulo), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(
                        R.string.historial_periodo_y_dosis, periodo,
                        pluralStringResource(R.plurals.historial_n_dosis, cantidad, cantidad)
                    ),
                    color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.historial_formato_pregunta), fontSize = 17.sp)
                OpcionFormato(stringResource(R.string.historial_formato_pdf), stringResource(R.string.historial_formato_pdf_detalle), destacada = true) {
                    onElegir(ExportarHistorial.Formato.PDF)
                }
                OpcionFormato(stringResource(R.string.historial_formato_excel), stringResource(R.string.historial_formato_excel_detalle), destacada = false) {
                    onElegir(ExportarHistorial.Formato.EXCEL)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.historial_atras), color = NeonVerde, fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun OpcionFormato(titulo: String, detalle: String, destacada: Boolean, onClick: () -> Unit) {
    val forma = RoundedCornerShape(14.dp)
    val fuente = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .hundirAlPresionar(fuente)
            .clip(forma)
            .background(if (destacada) NeonVerde else TarjetaDashboard, forma)
            .border(2.dp, if (destacada) NeonVerde else BordeControl, forma)
            .clickable(interactionSource = fuente, indication = ripple(), role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) {}
    ) {
        val texto = if (destacada) Color.Black else Color.White
        Icon(Icons.Default.Download, contentDescription = null, tint = texto, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(titulo, color = texto, fontSize = 18.sp, fontWeight = FontWeight.Black)
            Text(detalle, color = if (destacada) Color.Black else TextoSecundarioDash, fontSize = 14.sp)
        }
    }
}

/** Tarjeta flotante: hay registros de más de 25 días que la limpieza (día 35) borrará pronto. */
@Composable
private fun AvisoBorrado(onExportar: () -> Unit, onCerrar: () -> Unit, modifier: Modifier = Modifier) {
    val forma = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(TarjetaDashboard, forma)
            .border(2.dp, AmarilloHora, forma)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                stringResource(R.string.historial_aviso_borrado),
                color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp,
                modifier = Modifier.weight(1f).padding(top = 8.dp)
            )
            IconButton(onClick = onCerrar, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.historial_aviso_cerrar), tint = TextoSecundarioDash)
            }
        }
        Spacer(Modifier.height(6.dp))
        val fuente = remember { MutableInteractionSource() }
        val formaBoton = RoundedCornerShape(14.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(end = 8.dp)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .hundirAlPresionar(fuente)
                .clip(formaBoton)
                .background(NeonVerde, formaBoton)
                .clickable(interactionSource = fuente, indication = ripple(), role = Role.Button, onClick = onExportar)
        ) {
            Icon(Icons.Default.Download, contentDescription = null, tint = Color.Black, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.historial_aviso_exportar_ahora), color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.Black)
        }
    }
}
