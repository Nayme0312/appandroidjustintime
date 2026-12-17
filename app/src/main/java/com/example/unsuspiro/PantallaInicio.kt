package com.example.unsuspiro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.ColoresJit
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.TemaOscuroJit
import com.example.unsuspiro.ui.theme.AmarilloHora
import com.example.unsuspiro.ui.theme.BordeDashboard
import com.example.unsuspiro.ui.theme.CurvaVerdeClara
import com.example.unsuspiro.ui.theme.CurvaVerdeOscura
import com.example.unsuspiro.ui.theme.FilaDashboard
import com.example.unsuspiro.ui.theme.FondoDashboard
import com.example.unsuspiro.ui.theme.LavandaDosis
import com.example.unsuspiro.ui.theme.NeonVerde
import com.example.unsuspiro.ui.theme.NeonVerdeClaro
import com.example.unsuspiro.ui.theme.RojoErrorNeon
import com.example.unsuspiro.ui.theme.TarjetaDashboard
import com.example.unsuspiro.ui.theme.TarjetaDashboardAlta
import com.example.unsuspiro.ui.theme.TextoSecundarioDash

// ── Geometría del Dashboard (proporciones de la referencia de diseño) ──
// Todo sale de estas fracciones del alto/ancho disponible, así las tarjetas encajan
// con el recorte (notch) de la tarjeta principal en cualquier pantalla.
private const val CARD_FRAC = 0.43f       // alto de la tarjeta principal
private const val NOTCH_FRAC = 0.69f      // dónde empieza el recorte, en fracción del alto de la tarjeta
private const val LEFT_FRAC = 0.555f      // ancho de la parte izquierda de la tarjeta
private const val LISTA_FIN_FRAC = 0.56f  // fin de "Journaling" (columna derecha)
private const val MEDIO_FIN_FRAC = 0.785f // fin de la fila del medio
private const val RESUMEN_FRAC = 0.42f    // ancho de "Resumen semanal" en la fila inferior
private val MARGEN = 12.dp
private val SEPARACION = 10.dp
private val MARGEN_SUPERIOR = 6.dp
private val ALTO_MIN_DISEÑO = 640.dp  // por debajo de esto (horizontal, pantallas chicas) se hace scroll
private val ANCHO_MAX_DISEÑO = 600.dp // en tablets no se estira de más
/** Filas que muestra "Lista de hoy". */
private const val FILAS_LISTA = 4

/** Hoja o diálogo abierto sobre el Dashboard (lo guarda MainActivity: la barra también los abre). */
enum class Dialogo { Ninguno, Lista, Recordatorios, Resumen, Ajustes, Citas, Medicinas, Calendario }

/**
 * Recorte de la tarjeta principal. Los radios se limitan al tamaño real para que la
 * figura no se cruce a sí misma en tarjetas bajas. Con [inset] > 0 dibuja la línea
 * del borde neón por dentro.
 */
private fun notchPath(
    w: Float, h: Float,
    r: Float, cr: Float,
    leftFrac: Float, notchFrac: Float,
    inset: Float = 0f
): Path {
    val x0 = inset
    val y0 = inset
    val x1 = w - inset
    val y1 = h - inset
    val lx = w * leftFrac - inset
    val ny = h * notchFrac - inset
    val rr = (r - inset).coerceAtLeast(0f)
        .coerceAtMost(minOf((ny - y0) / 2f, (y1 - ny) / 2f, (x1 - lx) / 2f, (lx - x0) / 2f))
        .coerceAtLeast(0f)
    val cc = (cr + inset)
        .coerceAtMost(minOf(x1 - rr - lx, y1 - rr - ny))
        .coerceAtLeast(0f)
    return Path().apply {
        moveTo(x0 + rr, y0)
        lineTo(x1 - rr, y0)
        quadraticTo(x1, y0, x1, y0 + rr)
        lineTo(x1, ny - rr)
        quadraticTo(x1, ny, x1 - rr, ny)
        lineTo(lx + cc, ny)
        quadraticTo(lx, ny, lx, ny + cc)
        lineTo(lx, y1 - rr)
        quadraticTo(lx, y1, lx - rr, y1)
        lineTo(x0 + rr, y1)
        quadraticTo(x0, y1, x0, y1 - rr)
        lineTo(x0, y0 + rr)
        quadraticTo(x0, y0, x0 + rr, y0)
        close()
    }
}

private val TarjetaPrincipalShape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { 26.dp.toPx() }
        val cr = with(density) { 30.dp.toPx() }
        return Outline.Generic(notchPath(size.width, size.height, r, cr, LEFT_FRAC, NOTCH_FRAC))
    }
}

/**
 * Inicio del intervalo que termina en [t]: la toma anterior de la misma medicina, o la hora
 * en que se confirmó si [t] se recalculó desde esa confirmación (el círculo arranca lleno).
 */
private fun inicioIntervalo(t: Toma): Long {
    val paso = t.medicamento.pasoMinutos * 60_000L
    t.medicamento.reajustes
        .lastOrNull { it.anclaMs < t.instanteMs && t.instanteMs - it.anclaMs <= paso }
        ?.let { return it.anclaMs }
    val dia = 24L * 60 * 60 * 1000
    return Agenda.tomasEntre(listOf(t.medicamento), t.instanteMs - dia, t.instanteMs - 1).lastOrNull()?.instanteMs
        ?: (t.instanteMs - dia)
}

@Composable
fun PantallaInicio(
    nombrePaciente: String,
    medicamentos: List<Medicamento>,
    tomadas: Set<String>,
    onMarcarTomada: (String) -> Unit,
    onDesmarcarTomada: (String) -> Unit,
    onIrAgregarMedicamento: () -> Unit,
    onEditarMedicamento: (Long) -> Unit,
    onEliminarMedicamento: (Long) -> Unit,
    /** Para la constancia y la racha del "Resumen semanal" (solo lectura). */
    historial: List<RegistroDosis> = emptyList(),
    dialogo: Dialogo = Dialogo.Ninguno,
    onDialogo: (Dialogo) -> Unit = {},
    /** false mientras otra ventana tapa el Dashboard: la animación de la mascota espera. */
    mascotaVisible: Boolean = true,
    /** Tarjeta JOURNALING: abre su pantalla propia (PantallaDiario). */
    onAbrirDiario: () -> Unit = {}
) {
    IconosBarrasSistema(oscuros = false) // fondo oscuro: íconos claros

    var idAEliminar by rememberSaveable { mutableStateOf<Long?>(null) }

    // Reloj por segundos que se pausa en segundo plano. Solo el conteo lo lee directamente;
    // lo demás usa derivedStateOf y se recompone únicamente cuando su resultado cambia
    // (al pasar una hora de toma o al marcarla como tomada).
    val reloj = rememberRelojSegundos()

    // La siguiente dosis de cada medicina: ni tomadas, ni vencidas hace más del margen.
    val siguientes by remember(medicamentos, tomadas) {
        derivedStateOf { Agenda.siguientePorMedicamento(medicamentos, reloj.value, tomadas, MARGEN_TOMA_MS) }
    }
    val proxima = siguientes.firstOrNull()
    // Las que coinciden con la más inmediata (dos medicinas a la misma hora).
    val inmediatas = siguientes.filter { it.instanteMs == proxima?.instanteMs }
    val esHora by remember(proxima) { derivedStateOf { proxima != null && proxima.instanteMs <= reloj.value } }
    // Para las hojas con el botón "Ya la tomé": incluye la toma que ya pasó su hora y aún
    // no se marca (con retraso permitido), para poder registrarla. Ver ListaHoy.siguientesParaMarcar.
    val paraMarcar by remember(medicamentos, tomadas) {
        derivedStateOf { ListaHoy.siguientesParaMarcar(medicamentos, reloj.value, tomadas) }
    }
    val inmediatasParaMarcar = paraMarcar.filter { it.instanteMs == paraMarcar.firstOrNull()?.instanteMs }
    // Sin las tomas anteriores al registro de cada medicina (ver ListaHoy.tomasDeHoy).
    val tomasHoy by remember(medicamentos) { derivedStateOf { ListaHoy.tomasDeHoy(medicamentos, reloj.value) } }
    // Para que "Lista de hoy" siga con mañana cuando hoy ya no queda nada pendiente.
    val tomasManana by remember(medicamentos) { derivedStateOf { ListaHoy.tomasDeManana(medicamentos, reloj.value) } }
    val pendientesHoy by remember(medicamentos, tomadas) {
        derivedStateOf { ListaHoy.pendientesDeHoy(tomasHoy, tomadas, reloj.value) }
    }
    val itinerario by remember(medicamentos, tomadas) {
        derivedStateOf { ListaHoy.itinerario(tomasHoy, tomasManana, tomadas, reloj.value, FILAS_LISTA) }
    }
    // Estado de cada fila; cambia solo al pasar una hora de toma o al marcarla.
    val estados by remember(medicamentos, tomadas) {
        derivedStateOf { itinerario.associate { it.clave to ListaHoy.estadoDe(it, tomadas, reloj.value) } }
    }
    val tomasSemana = medicamentos.sumOf { it.tomasPorDia * it.dias.size }
    // Recordatorios de citas y vacunas (lista propia, aparte de las medicinas): se vuelve a
    // leer cada vez que cambia (agregar por voz, "Entendido", eliminar).
    val contexto = androidx.compose.ui.platform.LocalContext.current
    val versionCitas by RecordatoriosCita.version.collectAsState()
    val citas = remember(versionCitas) { RecordatoriosCita.leer(contexto).sortedBy { it.instanteMs } }
    // Limpieza de recordatorios de días anteriores: al entrar al Dashboard y cada vez que cambia
    // el día (medianoche con la pantalla abierta o al volver de segundo plano). Los de HOY se
    // conservan aunque ya hayan sonado, para poder editarlos. Solo limpia: no arma alarmas.
    val diaActual by remember { derivedStateOf { CalendarioRecordatorios.inicioDelDia(reloj.value) } }
    LaunchedEffect(diaActual) { RecordatoriosCita.limpiarDiasPasados(contexto) }
    // Tarjeta CALENDARIO: recordatorios de hoy (desde las 00:00) en adelante y avance del mes.
    val proximosCalendario = remember(citas) { CalendarioRecordatorios.desdeHoy(citas, System.currentTimeMillis()).size }
    // Sin medicinas activas: el contador de la tarjeta principal sigue el recordatorio más
    // próximo (en vez de quedar en --:--:--). Solo cambia al pasar su hora o al editar la lista.
    val citaProxima by remember(medicamentos, citas) {
        derivedStateOf {
            if (medicamentos.isEmpty()) CalendarioRecordatorios.proximoPendiente(citas, reloj.value) else null
        }
    }
    val progresoMes = remember {
        val c = java.util.Calendar.getInstance()
        c.get(java.util.Calendar.DAY_OF_MONTH).toFloat() / c.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    }
    // "Resumen semanal": constancia de los últimos 7 días y racha. Se recalcula con el historial
    // y al cambiar de día (diaActual), para que "hoy" sea siempre el último punto.
    val constancia = remember(historial, diaActual) { Historial.constancia(historial, System.currentTimeMillis()) }
    // Vista del "Resumen semanal": false = días cumplidos (por defecto), true = racha.
    var resumenEnRacha by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FondoDashboard)
    ) {
        // safeDrawing: nada queda debajo de la barra de estado, el notch de la cámara
        // ni la barra de gestos.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            val W = min(maxWidth, ANCHO_MAX_DISEÑO)
            val altoVisible = (maxHeight - RESERVA_BARRA).coerceAtLeast(0.dp)
            val altoDiseño = max(altoVisible, ALTO_MIN_DISEÑO)
            val H = altoDiseño - MARGEN_SUPERIOR
            // Escala tipográfica moderada según el espacio real (alto y ancho).
            val k = minOf(H.value / 720f, W.value / 400f).coerceIn(0.85f, 1.2f)

            // Geometría compartida
            val cardW = W - MARGEN * 2
            val cardH = H * CARD_FRAC
            val izqW = cardW * LEFT_FRAC
            val notchY = MARGEN_SUPERIOR + cardH * NOTCH_FRAC
            val colX = MARGEN + izqW + SEPARACION
            val colW = W - MARGEN - colX
            val colTop = notchY + SEPARACION
            val listaFin = MARGEN_SUPERIOR + H * LISTA_FIN_FRAC
            val medioTop = MARGEN_SUPERIOR + cardH + SEPARACION
            val medioFin = MARGEN_SUPERIOR + H * MEDIO_FIN_FRAC
            val abajoTop = medioFin + SEPARACION
            val abajoH = MARGEN_SUPERIOR + H - abajoTop
            val resumenW = cardW * RESUMEN_FRAC

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .width(W)
                    .height(altoVisible)
                    .verticalScroll(rememberScrollState())
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(altoDiseño)
                ) {
                    // ───────── 1. TARJETA PRINCIPAL: PRÓXIMA MEDICINA ─────────
                    TarjetaProxima(
                        proxima = proxima,
                        citaProxima = citaProxima,
                        esHora = esHora,
                        reloj = reloj,
                        k = k,
                        anchoIzquierda = izqW,
                        mascotaVisible = mascotaVisible && dialogo == Dialogo.Ninguno,
                        onClick = {
                            if (medicamentos.isEmpty()) onIrAgregarMedicamento() else onDialogo(Dialogo.Recordatorios)
                        },
                        modifier = Modifier
                            .offset(x = MARGEN, y = MARGEN_SUPERIOR)
                            .size(cardW, cardH)
                    )

                    // ───────── 2. JOURNALING (dentro del recorte) ─────────
                    // Las tomas de hoy se siguen viendo y marcando desde "Lista de hoy".
                    TarjetaJournaling(
                        k = k,
                        onClick = onAbrirDiario,
                        modifier = Modifier
                            .offset(x = colX, y = colTop)
                            .size(colW, listaFin - colTop)
                    )

                    // ───────── 3. LISTA DE HOY: LÍNEA DE TIEMPO ─────────
                    TarjetaLineaTiempo(
                        tomas = itinerario,
                        estados = estados,
                        destacada = proxima?.clave,
                        hayMedicinas = medicamentos.isNotEmpty(),
                        hayTomasHoy = tomasHoy.isNotEmpty(),
                        // El contador de la tarjeta principal cuenta hacia una toma o un recordatorio.
                        contadorActivo = proxima != null || citaProxima != null,
                        k = k,
                        onClick = { onDialogo(Dialogo.Lista) },
                        modifier = Modifier
                            .offset(x = MARGEN, y = medioTop)
                            .size(izqW, medioFin - medioTop)
                    )

                    // ───────── 4. CALENDARIO ─────────
                    // Mismo anillo y contador; ahora cuenta los recordatorios de hoy en adelante
                    // y el anillo muestra cuánto va del mes. Al tocarla abre el calendario.
                    TarjetaCalendario(
                        proximos = proximosCalendario,
                        progreso = progresoMes,
                        k = k,
                        onClick = { onDialogo(Dialogo.Calendario) },
                        modifier = Modifier
                            .offset(x = colX, y = listaFin + SEPARACION)
                            .size(colW, medioFin - listaFin - SEPARACION)
                    )

                    // ───────── 5. RESUMEN SEMANAL (constancia y racha) ─────────
                    TarjetaResumenSemanal(
                        constancia = constancia,
                        enRacha = resumenEnRacha,
                        k = k,
                        onClick = { resumenEnRacha = !resumenEnRacha },
                        modifier = Modifier
                            .offset(x = MARGEN, y = abajoTop)
                            .size(resumenW, abajoH)
                    )

                    // ───────── 6. ESTADO GENERAL ─────────
                    TarjetaEstadoGeneral(
                        medicinasActivas = medicamentos.size,
                        recordatorios = citas.size,
                        k = k,
                        onMedicinas = { onDialogo(Dialogo.Medicinas) },
                        onRecordatorios = { onDialogo(Dialogo.Citas) },
                        modifier = Modifier
                            .offset(x = MARGEN + resumenW + SEPARACION, y = abajoTop)
                            .size(cardW - resumenW - SEPARACION, abajoH)
                    )
                }
            }
        }
    }

    // ───────── DIÁLOGOS ─────────
    // Hojas y diálogos en tema oscuro (como el Dashboard) con el acento elegido en Ajustes.
    TemaOscuroJit {
    when (dialogo) {
        Dialogo.Ninguno -> Unit

        Dialogo.Lista -> HojaLista(
            siguientes = paraMarcar,
            hayMedicinas = medicamentos.isNotEmpty(),
            reloj = reloj,
            onMarcarTomada = onMarcarTomada,
            onDesmarcarTomada = onDesmarcarTomada,
            onEditar = { id ->
                onDialogo(Dialogo.Ninguno)
                onEditarMedicamento(id)
            },
            onEliminar = { id -> idAEliminar = id },
            onAgregar = onIrAgregarMedicamento,
            onCerrar = { onDialogo(Dialogo.Ninguno) }
        )

        Dialogo.Recordatorios -> HojaRecordatorios(
            inmediatas = inmediatasParaMarcar,
            restantesHoy = pendientesHoy.size,
            hayMedicinas = medicamentos.isNotEmpty(),
            reloj = reloj,
            onMarcarTomada = onMarcarTomada,
            onDesmarcarTomada = onDesmarcarTomada,
            onAgregar = onIrAgregarMedicamento,
            onCerrar = { onDialogo(Dialogo.Ninguno) }
        )

        Dialogo.Resumen -> HojaResumen(
            medicamentos = medicamentos,
            tomasSemana = tomasSemana,
            onCerrar = { onDialogo(Dialogo.Ninguno) }
        )

        // "Medicinas activas" de ESTADO GENERAL: editar abre el formulario de siempre y
        // eliminar usa la misma confirmación del panel (idAEliminar).
        Dialogo.Medicinas -> HojaMedicinasActivas(
            medicamentos = medicamentos,
            proximas = paraMarcar.associateBy { it.medicamento.id },
            onEditar = { id ->
                onDialogo(Dialogo.Ninguno)
                onEditarMedicamento(id)
            },
            onEliminar = { id -> idAEliminar = id },
            onAgregar = onIrAgregarMedicamento,
            onCerrar = { onDialogo(Dialogo.Ninguno) },
            porPagina = PaginasLista.POR_PAGINA
        )

        Dialogo.Citas -> HojaCitas(
            citas = citas,
            onEliminar = { id -> RecordatoriosCita.eliminar(contexto, id) },
            onEditar = { c -> RecordatoriosCita.actualizar(contexto, c.id, c.motivo, c.instanteMs, c.general) },
            onCerrar = { onDialogo(Dialogo.Ninguno) },
            porPagina = PaginasLista.POR_PAGINA
        )

        Dialogo.Calendario -> HojaCalendario(
            citas = citas,
            onEliminar = { id -> RecordatoriosCita.eliminar(contexto, id) },
            onEditar = { c -> RecordatoriosCita.actualizar(contexto, c.id, c.motivo, c.instanteMs, c.general) },
            onCerrar = { onDialogo(Dialogo.Ninguno) },
            // Solo lectura: barra "Progreso del día".
            medicamentos = medicamentos,
            tomadas = tomadas,
            historial = historial
        )

        // Ajustes es una pantalla completa propia (PantallaAjustes, desde MainActivity).
        Dialogo.Ajustes -> Unit
    }

    val medAEliminar = medicamentos.firstOrNull { it.id == idAEliminar }
    if (medAEliminar != null) {
        AlertDialog(
            onDismissRequest = { idAEliminar = null },
            title = { Text(stringResource(R.string.inicio_eliminar_titulo, medAEliminar.nombre)) },
            text = { Text(stringResource(R.string.inicio_eliminar_mensaje)) },
            confirmButton = {
                BotonTextoVivo(onClick = {
                    onEliminarMedicamento(medAEliminar.id)
                    idAEliminar = null
                }) { Text(stringResource(R.string.inicio_eliminar), color = Oscuro.error) }
            },
            dismissButton = {
                BotonTextoVivo(onClick = { idAEliminar = null }) { Text(stringResource(R.string.inicio_cancelar)) }
            }
        )
    }
    } // TemaOscuroJit
}

// ════════════════════════ Componentes del Dashboard ════════════════════════

private val FormaTarjeta = com.example.unsuspiro.ui.theme.Formas.tarjeta

/** Tarjeta oscura con borde fino, título y efecto de hundirse al tocarla. */
@Composable
private fun TarjetaDash(
    modifier: Modifier = Modifier,
    titulo: String? = null,
    k: Float,
    tituloCentrado: Boolean = false,
    onClick: (() -> Unit)? = null,
    contenido: @Composable ColumnScope.() -> Unit
) {
    val fuente = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .hundirAlPresionar(fuente)
            .clip(FormaTarjeta)
            .background(TarjetaDashboard)
            .border(1.dp, BordeDashboard, FormaTarjeta)
            .then(if (onClick != null) Modifier.clickable(fuente, ripple(), role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        if (titulo != null) {
            TextoAjustable(
                titulo, TextoSecundarioDash, 14f * k,
                modifier = Modifier.fillMaxWidth().padding(start = 2.dp, bottom = 8.dp),
                fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                textAlign = if (tituloCentrado) TextAlign.Center else TextAlign.Start, maxLines = 2
            )
        }
        contenido()
    }
}

// ───────── 1. Tarjeta principal ─────────

@Composable
private fun TarjetaProxima(
    proxima: Toma?,
    /** Recordatorio más próximo; solo llega cuando no hay medicinas activas. */
    citaProxima: RecordatorioCita?,
    esHora: Boolean,
    reloj: State<Long>,
    k: Float,
    anchoIzquierda: Dp,
    mascotaVisible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fuente = remember { MutableInteractionSource() }
    // Sin medicina pero con recordatorio, el contador cuenta hacia ese recordatorio.
    val cita = if (proxima == null) citaProxima else null
    val inicio = remember(proxima, cita) {
        proxima?.let(::inicioIntervalo) ?: cita?.let { it.instanteMs - DIA_MS }
    }
    Box(
        modifier = modifier
            .hundirAlPresionar(fuente)
            .shadow(6.dp, TarjetaPrincipalShape)
            .clip(TarjetaPrincipalShape)
            .background(Brush.linearGradient(listOf(TarjetaDashboardAlta, TarjetaDashboard)))
            .drawBehind {
                val w = size.width
                val ny = size.height * NOTCH_FRAC
                // Curva verde detrás de la píldora.
                val curva = Path().apply {
                    moveTo(w * 0.70f, 0f)
                    lineTo(w, 0f)
                    lineTo(w, ny)
                    lineTo(w * (LEFT_FRAC + 0.06f), ny)
                    cubicTo(w * 0.50f, ny, w * 0.50f, ny * 0.62f, w * 0.58f, ny * 0.45f)
                    cubicTo(w * 0.65f, ny * 0.30f, w * 0.62f, ny * 0.06f, w * 0.70f, 0f)
                    close()
                }
                drawPath(
                    curva,
                    Brush.radialGradient(
                        listOf(CurvaVerdeClara, CurvaVerdeOscura),
                        center = Offset(w * 0.86f, ny * 0.30f),
                        radius = w * 0.48f
                    )
                )
                // Borde neón por dentro del recorte.
                val borde = notchPath(
                    w, size.height, r = 26.dp.toPx(), cr = 30.dp.toPx(),
                    leftFrac = LEFT_FRAC, notchFrac = NOTCH_FRAC, inset = 1.dp.toPx()
                )
                drawPath(borde, NeonVerde.copy(alpha = 0.55f), style = Stroke(1.dp.toPx()))
            }
            .clickable(fuente, ripple(), role = Role.Button, onClick = onClick)
    ) {
        // Parada sobre la línea inferior del recuadro curvo y quieta; al agregar un recordatorio
        // o una medicina se anima una vez. Los 2 dp de abajo dejan ver la línea del borde.
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth(0.40f)
                .fillMaxHeight(NOTCH_FRAC)
                .padding(top = 14.dp, end = 6.dp, bottom = 2.dp)
        ) {
            MascotaDash(
                visible = mascotaVisible,
                modifier = Modifier.aspectRatio(PROPORCION_MASCOTA, matchHeightConstraintsFirst = true)
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(start = 18.dp, top = 14.dp, bottom = 14.dp)
        ) {
            // Encabezado: puede llegar hasta donde empieza la curva.
            Column(Modifier.fillMaxWidth(0.62f)) {
                TextoAjustable(
                    when {
                        proxima == null && cita != null -> stringResource(R.string.inicio_tu_proxima_medicina)
                        proxima == null -> stringResource(R.string.inicio_sin_medicinas_mayus)
                        esHora -> stringResource(R.string.inicio_es_hora_medicina)
                        else -> stringResource(R.string.inicio_tu_proxima_medicina)
                    },
                    if (esHora) NeonVerde else TextoSecundarioDash, 13.5f * k,
                    modifier = Modifier.fillMaxWidth(),
                    fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp
                )
                Spacer(Modifier.height(2.dp))
                TextoAjustable(
                    // Título: la medicina o el recordatorio más próximo; si no hay nada programado,
                    // la invitación a agregar el próximo recordatorio.
                    proxima?.medicamento?.nombre
                        ?: cita?.motivo?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.inicio_agrega_recordatorio),
                    Color.White, 28f * k,
                    modifier = Modifier.fillMaxWidth(),
                    fontWeight = FontWeight.ExtraBold, maxLines = 2, tamañoMin = 14f
                )
                val dosis = proxima?.medicamento?.dosis.orEmpty()
                if (dosis.isNotBlank()) {
                    TextoAjustable(
                        dosis, LavandaDosis, 19f * k,
                        modifier = Modifier.fillMaxWidth(),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Círculo de progreso con la cuenta regresiva.
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .width(anchoIzquierda - 30.dp)
                    .weight(1f)
                    .padding(vertical = 8.dp)
            ) {
                CirculoConteo(
                    reloj = reloj,
                    objetivoMs = proxima?.instanteMs ?: cita?.instanteMs,
                    inicioMs = inicio,
                    k = k,
                    esRecordatorio = cita != null,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .fillMaxHeight()
                        .aspectRatio(1f, matchHeightConstraintsFirst = true)
                )
            }

            Column(Modifier.width(anchoIzquierda - 26.dp)) {
                TextoAjustable(
                    when {
                        proxima == null && cita != null -> stringResource(
                            R.string.inicio_dia_a_las,
                            remember(cita) { etiquetaDiaRecordatorio(cita.instanteMs, System.currentTimeMillis(), Idioma.lengua()) },
                            Agenda.formatearHora(minutoDelDia(cita.instanteMs))
                        )
                        proxima == null -> stringResource(R.string.inicio_toca_para_empezar)
                        esHora -> stringResource(R.string.inicio_tomala_ahora, Agenda.formatearHora(proxima.minutoDelDia))
                        else -> stringResource(
                            R.string.inicio_dia_a_las,
                            Agenda.etiquetaDia(proxima, Idioma.lengua()),
                            Agenda.formatearHora(proxima.minutoDelDia)
                        )
                    },
                    Color.White, 19f * k,
                    modifier = Modifier.fillMaxWidth(),
                    fontWeight = FontWeight.Bold
                )
                if (proxima != null) {
                    val m = proxima.medicamento
                    TextoAjustable(
                        stringResource(R.string.inicio_frecuencia_al_dia, m.descripcionFrecuencia(Idioma.lengua()), m.tomasPorDia),
                        TextoSecundarioDash, 15f * k,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/**
 * Anillo de progreso: un único CircularProgressIndicator nativo (sin halos ni capas
 * superpuestas). [progreso] de 0 a 1; entre un segundo y el siguiente avanza de forma
 * lineal, así se mueve fluido y llega exacto al 100 % al terminar la cuenta.
 */
@Composable
private fun AnilloNeon(
    progreso: Float,
    modifier: Modifier = Modifier,
    grosorFrac: Float = 0.085f,
    contenido: @Composable BoxScope.() -> Unit
) {
    val animado by animateFloatAsState(
        progreso.coerceIn(0f, 1f), tween(1000, easing = LinearEasing), label = "Anillo"
    )
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val grosor = minOf(maxWidth, maxHeight) * grosorFrac
        CircularProgressIndicator(
            progress = { animado },
            modifier = Modifier.fillMaxSize().padding(grosor / 2),
            color = NeonVerde,
            strokeWidth = grosor,
            trackColor = ColoresJit.pistaAnillo,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp
        )
        contenido()
    }
}

private const val DIA_MS = 24L * 60 * 60 * 1000

/** Minuto del día (0..1439) de [instanteMs] en la zona horaria local. */
private fun minutoDelDia(instanteMs: Long): Int {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = instanteMs }
    return c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE)
}

/** "Hoy" / "Mañana" / nombre del día (esta semana) / fecha corta, para un recordatorio. */
private fun etiquetaDiaRecordatorio(instanteMs: Long, ahoraMs: Long, lengua: Lengua): String {
    fun t(es: String, en: String, pt: String) = when (lengua) {
        Lengua.ES -> es
        Lengua.EN -> en
        Lengua.PT -> pt
    }
    val dias = Math.round(
        (CalendarioRecordatorios.inicioDelDia(instanteMs) - CalendarioRecordatorios.inicioDelDia(ahoraMs)) / DIA_MS.toDouble()
    ).toInt()
    return when (dias) {
        0 -> t("Hoy", "Today", "Hoje")
        1 -> t("Mañana", "Tomorrow", "Amanhã")
        in 2..6 -> {
            val c = java.util.Calendar.getInstance().apply { timeInMillis = instanteMs }
            nombresDias(lengua)[Agenda.diaSemana(c) - 1]
        }
        else -> java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, java.util.Locale.getDefault())
            .format(java.util.Date(instanteMs))
    }
}

/** Cuenta regresiva dentro del anillo; el anillo se llena a medida que se acerca la toma. */
@Composable
private fun CirculoConteo(
    reloj: State<Long>,
    objetivoMs: Long?,
    inicioMs: Long?,
    k: Float,
    /** true = cuenta hacia un recordatorio (no hay medicinas): cambia la descripción hablada. */
    esRecordatorio: Boolean = false,
    modifier: Modifier = Modifier
) {
    val restante = objetivoMs?.let { it - reloj.value }
    val progreso = when {
        objetivoMs == null || inicioMs == null -> 0f
        restante!! <= 0 -> 1f // cuenta terminada: 100 % exacto
        else -> (1f - restante.toFloat() / (objetivoMs - inicioMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
    }
    AnilloNeon(progreso = progreso, modifier = modifier) {
        val ancho = Modifier.fillMaxWidth(0.72f)
        when {
            restante == null -> TextoAjustable(
                "--:--:--", Color.White, 24f * k,
                modifier = ancho, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, tamañoMin = 12f
            )
            restante <= 0 -> TextoAjustable(
                stringResource(R.string.inicio_es_hora), NeonVerde, 22f * k,
                modifier = ancho, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, tamañoMin = 12f
            )
            else -> ContadorAnimado(
                texto = Agenda.formatearCuentaRegresiva(restante),
                descripcion = stringResource(
                    if (esRecordatorio) R.string.inicio_para_proximo_recordatorio else R.string.inicio_para_proxima_toma,
                    Agenda.describirRestante(restante, Idioma.lengua())
                ),
                color = Color.White,
                tamañoMax = 26f * k,
                tamañoMin = 12f,
                modifier = ancho
            )
        }
    }
}

// ───────── 2. Journaling ─────────

@Composable
private fun TarjetaJournaling(k: Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TarjetaDash(modifier, titulo = stringResource(R.string.inicio_journaling), k = k, onClick = onClick) {
        Image(
            painter = painterResource(R.drawable.escribiendojust_transparente),
            contentDescription = null, // el título ya dice qué abre la tarjeta
            // PNG sin fondo: se ve completo, sin recortes, directo sobre la tarjeta.
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().weight(1f)
        )
    }
}

/** ✓ verde neón si ya se tomó; círculo vacío si está pendiente. */
@Composable
private fun MarcaEstado(tomada: Boolean, tam: Dp) {
    if (tomada) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(tam).background(NeonVerde, CircleShape)
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(tam * 0.72f))
        }
    } else {
        Box(Modifier.size(tam).border(2.dp, Color.White.copy(alpha = 0.9f), CircleShape))
    }
}

@Composable
private fun ColumnScope.MensajeVacio(texto: String, k: Float) {
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        TextoAjustable(texto, TextoSecundarioDash, 15f * k, textAlign = TextAlign.Center, maxLines = 2)
    }
}

// ───────── 3. Lista de hoy: línea de tiempo ─────────

@Composable
private fun TarjetaLineaTiempo(
    tomas: List<Toma>,
    estados: Map<String, EstadoItinerario>,
    destacada: String?,
    hayMedicinas: Boolean,
    hayTomasHoy: Boolean,
    contadorActivo: Boolean,
    k: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TarjetaDash(modifier, titulo = stringResource(R.string.inicio_lista_de_hoy), k = k, onClick = onClick) {
        // Sin medicinas ni nada que contar: la pastilla duerme. Al agregar una medicina o un
        // recordatorio cambian estos datos y desaparece sola.
        if (!hayMedicinas && !contadorActivo) {
            PastillaDurmiendo(
                descripcion = stringResource(R.string.inicio_agrega_primera),
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
            return@TarjetaDash
        }
        if (tomas.isEmpty()) {
            MensajeVacio(
                when {
                    !hayTomasHoy -> stringResource(R.string.inicio_no_hay_tomas_hoy)
                    else -> stringResource(R.string.inicio_no_quedan_pendientes)
                },
                k
            )
            return@TarjetaDash
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val anchoHora = maxWidth * 0.29f
            val anchoLinea = 16.dp
            // Panel oscuro detrás de las horas
            Box(
                Modifier
                    .width(anchoHora)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(FondoDashboard)
            )
            // Línea vertical continua
            Canvas(
                Modifier
                    .offset(x = anchoHora)
                    .width(anchoLinea)
                    .fillMaxHeight()
            ) {
                drawLine(
                    Brush.verticalGradient(listOf(NeonVerde, NeonVerde.copy(alpha = 0.55f))),
                    Offset(size.width / 2, 0f), Offset(size.width / 2, size.height),
                    strokeWidth = 2.5.dp.toPx()
                )
            }
            Column(Modifier.fillMaxSize()) {
                tomas.forEach { t ->
                    val estado = estados[t.clave] ?: EstadoItinerario.Pendiente
                    val tomada = estado == EstadoItinerario.Tomada
                    val esLaProxima = t.clave == destacada && !tomada
                    // Lo ya pasado queda atenuado; lo que falta, a pleno brillo.
                    val alfa = if (estado == EstadoItinerario.Pendiente) 1f else 0.5f
                    val etiqueta = when (estado) {
                        EstadoItinerario.Tomada -> stringResource(R.string.inicio_estado_tomada)
                        // Las filas sobrantes siguen con mañana: "Mañana" va primero para
                        // que se lea aunque el texto se recorte (si no, 1:00 AM parece de hoy).
                        EstadoItinerario.Pendiente -> when {
                            t.diasDesdeHoy == 1 ->
                                if (esLaProxima) stringResource(R.string.inicio_estado_manana_siguiente)
                                else stringResource(R.string.inicio_estado_manana)
                            esLaProxima -> stringResource(R.string.inicio_estado_siguiente)
                            else -> stringResource(R.string.inicio_estado_pendiente)
                        }
                        EstadoItinerario.SinConfirmar -> stringResource(R.string.inicio_estado_sin_confirmar)
                    }
                    val descripcionFila = stringResource(
                        R.string.inicio_fila_lista_desc,
                        Agenda.formatearHora(t.minutoDelDia), t.medicamento.nombre, t.medicamento.dosis,
                        etiqueta.lowercase()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clearAndSetSemantics {
                                contentDescription = descripcionFila
                            }
                    ) {
                        TextoAjustable(
                            Agenda.formatearHora(t.minutoDelDia),
                            if (esLaProxima) AmarilloHora else Color.White.copy(alpha = alfa), 12.5f * k,
                            modifier = Modifier.width(anchoHora).padding(horizontal = 6.dp),
                            fontWeight = if (esLaProxima) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center, tamañoMin = 8f
                        )
                        // Punto sobre la línea: relleno = tomada, hueco = por tomar.
                        Box(Modifier.width(anchoLinea), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier
                                    .size(if (esLaProxima) 12.dp else 10.dp)
                                    .background(if (tomada) NeonVerde else TarjetaDashboard, CircleShape)
                                    .then(
                                        if (tomada) Modifier
                                        else Modifier.border(2.dp, if (esLaProxima) NeonVerdeClaro else Color.White.copy(alpha = alfa), CircleShape)
                                    )
                            )
                        }
                        // Tarjetita de la toma
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (esLaProxima) NeonVerde.copy(alpha = 0.12f) else FilaDashboard)
                                .then(
                                    if (esLaProxima) Modifier.border(1.dp, NeonVerde.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    else Modifier
                                )
                                .padding(horizontal = 8.dp)
                        ) {
                            IconoCapsula(Color.White.copy(alpha = alfa), Modifier.size((22 * k).dp))
                            Spacer(Modifier.width(7.dp))
                            Column(Modifier.weight(1f)) {
                                TextoAjustable(
                                    t.medicamento.nombre, Color.White.copy(alpha = alfa), 13.5f * k,
                                    modifier = Modifier.fillMaxWidth(), fontWeight = FontWeight.SemiBold, tamañoMin = 8f
                                )
                                // El estado también en palabras, no solo con color.
                                TextoAjustable(
                                    if (t.medicamento.dosis.isNotBlank()) "$etiqueta · ${t.medicamento.dosis}" else etiqueta,
                                    when (estado) {
                                        EstadoItinerario.Tomada -> NeonVerde.copy(alpha = 0.8f)
                                        EstadoItinerario.SinConfirmar -> AmarilloHora.copy(alpha = 0.8f)
                                        EstadoItinerario.Pendiente -> if (esLaProxima) AmarilloHora else TextoSecundarioDash
                                    },
                                    12f * k,
                                    modifier = Modifier.fillMaxWidth(), tamañoMin = 8f
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            MarcaEstado(tomada, (17 * k).dp)
                        }
                    }
                }
                repeat(FILAS_LISTA - tomas.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Ícono de cápsula dibujado (contorno, inclinado 45°). */
@Composable
private fun IconoCapsula(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val trazo = size.minDimension * 0.09f
        val largo = size.minDimension * 0.92f
        val ancho = size.minDimension * 0.42f
        rotate(-45f) {
            val tl = Offset(center.x - ancho / 2, center.y - largo / 2)
            drawRoundRect(color, tl, Size(ancho, largo), CornerRadius(ancho / 2), style = Stroke(trazo))
            drawLine(color, Offset(tl.x, center.y), Offset(tl.x + ancho, center.y), trazo)
        }
    }
}

// ───────── 4. Calendario ─────────

@Composable
private fun TarjetaCalendario(
    proximos: Int,
    progreso: Float,
    k: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TarjetaDash(modifier, titulo = stringResource(R.string.inicio_calendario), k = k, tituloCentrado = true, onClick = onClick) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            AnilloNeon(
                progreso = progreso,
                grosorFrac = 0.1f,
                modifier = Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true)
            ) {
                TextoAjustable(
                    "$proximos", Color.White, 46f * k,
                    modifier = Modifier.fillMaxWidth(0.6f),
                    fontWeight = FontWeight.Black, textAlign = TextAlign.Center, tamañoMin = 14f
                )
            }
        }
        TextoAjustable(
            pluralStringResource(R.plurals.inicio_calendario_proximos, proximos),
            LavandaDosis, 15f * k,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            textAlign = TextAlign.Center, fontWeight = FontWeight.Medium, tamañoMin = 9f
        )
    }
}

// ───────── 5. Resumen semanal (constancia) ─────────

/**
 * "Resumen semanal" con enfoque de constancia: cuántos de los últimos 7 días se cumplieron
 * todas las tomas, un punto por día y una frase corta. Al tocarla alterna con la racha (días
 * seguidos cumplidos). Solo lee el historial: nunca escribe nada.
 */
@Composable
private fun TarjetaResumenSemanal(
    constancia: Constancia,
    /** false = días cumplidos de la semana (por defecto); true = racha. */
    enRacha: Boolean,
    k: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sinDatos = constancia.conTomas == 0
    val frase = stringResource(fraseConstancia(constancia, enRacha))
    // Para el lector de pantalla, la frase como oración ("Buen ritmo." antes de "Toca para…").
    val oracion = if (frase.lastOrNull() in setOf('.', '!', '?')) frase else "$frase."
    val descripcion = when {
        sinDatos -> stringResource(R.string.inicio_resumen_sin_datos_desc) + ". " + oracion
        enRacha -> pluralStringResource(R.plurals.inicio_racha_desc, constancia.racha, constancia.racha, oracion)
        else -> stringResource(R.string.inicio_constancia_desc, constancia.cumplidos, constancia.conTomas, oracion)
    }
    // Indicador principal en UNA línea corta: "3/5 días", "4 días seguidos" o "Aún sin datos".
    val indicador = when {
        sinDatos -> stringResource(R.string.inicio_aun_sin_datos)
        enRacha -> pluralStringResource(R.plurals.inicio_racha_cifra, constancia.racha, constancia.racha)
        else -> stringResource(R.string.inicio_constancia_cifra, constancia.cumplidos, constancia.conTomas)
    }
    TarjetaDash(
        modifier.semantics { contentDescription = descripcion },
        // Título de una sola palabra: cabe en una línea y deja más alto para el contenido.
        titulo = stringResource(R.string.inicio_constancia_titulo), k = k, onClick = onClick
    ) {
        // Lo visible ya está en la descripción de la tarjeta: no se lee dos veces.
        // Tres filas apiladas sin columnas lado a lado (eso era lo que apretaba el texto):
        // indicador arriba, puntos en el medio (ocupan lo que sobra) y la frase abajo.
        Column(
            Modifier.fillMaxWidth().weight(1f).clearAndSetSemantics {},
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            TextoAjustable(
                indicador, if (sinDatos) TextoSecundarioDash else NeonVerde, 22f * k,
                modifier = Modifier.fillMaxWidth().padding(start = 2.dp),
                fontWeight = FontWeight.Black, maxLines = 1, tamañoMin = 11f
            )
            // Un punto por día (el último es hoy). Si falta alto, se ocultan las iniciales
            // en vez de encimarse; nunca baja de un tamaño legible.
            PuntosSemana(
                dias = constancia.dias,
                k = k,
                modifier = Modifier.fillMaxWidth().weight(1f).heightIn(max = (34f * k).dp).padding(vertical = 3.dp)
            )
            // Frase corta en una sola línea.
            TextoAjustable(
                frase, TextoSecundarioDash, 11.5f * k,
                modifier = Modifier.fillMaxWidth(),
                fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1, tamañoMin = 8f
            )
        }
    }
}

/** La frase según cómo va la semana (o la racha). */
private fun fraseConstancia(c: Constancia, enRacha: Boolean): Int = when {
    c.conTomas == 0 -> R.string.inicio_constancia_frase_sin_datos
    enRacha -> when {
        c.racha == 0 -> R.string.inicio_racha_frase_cero
        c.racha >= 7 -> R.string.inicio_racha_frase_larga
        else -> R.string.inicio_racha_frase
    }
    c.cumplidos == c.conTomas -> R.string.inicio_constancia_frase_perfecta
    c.cumplidos * 10 >= c.conTomas * 7 -> R.string.inicio_constancia_frase_buena
    c.cumplidos * 10 >= c.conTomas * 4 -> R.string.inicio_constancia_frase_media
    else -> R.string.inicio_constancia_frase_baja
}

/**
 * Siete puntos con la inicial del día debajo. No depende solo del color:
 * cumplido = lleno, parcial = medio lleno, omitido = anillo, sin tomas = punto pequeño.
 * Hoy lleva la inicial en blanco y negrita.
 */
@Composable
private fun PuntosSemana(dias: List<DiaConstancia>, k: Float, modifier: Modifier = Modifier) {
    val medidor = rememberTextMeasurer()
    val locale = java.util.Locale.getDefault()
    // Calendar + SimpleDateFormat ("EEEEE" = inicial del día): java.time no existe en API 24-25.
    val iniciales = remember(locale) {
        val formato = java.text.SimpleDateFormat("EEEEE", locale)
        (6 downTo 0).map { atras ->
            val dia = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_MONTH, -atras) }
            formato.format(dia.time).uppercase(locale)
        }
    }
    val estilo = TextStyle(color = TextoSecundarioDash, fontSize = (9f * k).sp)
    val estiloHoy = estilo.copy(color = Color.White, fontWeight = FontWeight.Bold)
    Canvas(modifier.clipToBounds()) {
        val altoTexto = medidor.measure("M", estilo).size.height.toFloat()
        val separacion = 2.dp.toPx()
        val paso = size.width / 7f
        val radioMax = minOf(paso * 0.28f, 6.dp.toPx() * k)
        val radioMin = 3.dp.toPx()
        // Iniciales solo si caben debajo de los puntos sin encimarse.
        val conIniciales = size.height >= altoTexto + separacion + radioMin * 2
        val altoPuntos = if (conIniciales) size.height - altoTexto - separacion else size.height
        val radio = minOf(radioMax, altoPuntos / 2f).coerceAtLeast(radioMin)
        val cy = altoPuntos / 2f
        val trazo = (radio * 0.28f).coerceIn(1.5.dp.toPx(), 2.5.dp.toPx())
        dias.forEachIndexed { i, d ->
            val centro = Offset(paso * i + paso / 2f, cy)
            when (d) {
                DiaConstancia.COMPLETO -> drawCircle(NeonVerde, radio, centro)
                DiaConstancia.PARCIAL -> {
                    drawCircle(AmarilloHora, radio - trazo / 2f, centro, style = Stroke(trazo))
                    drawArc(
                        AmarilloHora, startAngle = 90f, sweepAngle = 180f, useCenter = true,
                        topLeft = Offset(centro.x - radio, centro.y - radio), size = Size(radio * 2, radio * 2)
                    )
                }
                DiaConstancia.OMITIDO -> drawCircle(RojoErrorNeon, radio - trazo / 2f, centro, style = Stroke(trazo))
                DiaConstancia.SIN_TOMAS -> drawCircle(Color.White.copy(alpha = 0.22f), radio * 0.35f, centro)
            }
            if (conIniciales) {
                val t = medidor.measure(iniciales.getOrElse(i) { "" }, if (i == dias.lastIndex) estiloHoy else estilo)
                drawText(t, topLeft = Offset(centro.x - t.size.width / 2f, size.height - t.size.height))
            }
        }
    }
}

// ───────── 6. Estado general ─────────

@Composable
private fun TarjetaEstadoGeneral(
    medicinasActivas: Int,
    /** Recordatorios de citas y vacunas guardados. */
    recordatorios: Int,
    k: Float,
    onMedicinas: () -> Unit,
    onRecordatorios: () -> Unit,
    modifier: Modifier = Modifier
) {
    TarjetaDash(modifier, titulo = stringResource(R.string.inicio_estado_general), k = k) {
        Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilaEstado(
                icono = { IconoCapsula(Color.White, Modifier.size((24 * k).dp)) },
                texto = stringResource(R.string.inicio_medicinas_activas) + " ", valor = "$medicinasActivas", k = k, onClick = onMedicinas,
                modifier = Modifier.weight(1f)
            )
            FilaEstado(
                icono = {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = Color.White, modifier = Modifier.size((24 * k).dp))
                },
                texto = stringResource(R.string.inicio_recordatorios_citas) + " ", valor = "$recordatorios", k = k, onClick = onRecordatorios,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun FilaEstado(
    icono: @Composable () -> Unit,
    texto: String,
    valor: String,
    k: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val forma = RoundedCornerShape(50)
    val fuente = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 64.dp)
            .hundirAlPresionar(fuente)
            .clip(forma)
            .background(FilaDashboard)
            .clickable(fuente, ripple(), role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        icono()
        Spacer(Modifier.width(10.dp))
        BasicText(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Medium)) { append(texto) }
                withStyle(SpanStyle(color = NeonVerde, fontWeight = FontWeight.ExtraBold)) { append(valor) }
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = (15 * k).sp),
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null,
            tint = TextoSecundarioDash, modifier = Modifier.size(22.dp)
        )
    }
}
