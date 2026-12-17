package com.example.unsuspiro

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.Tipografia
import kotlinx.coroutines.delay
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// Las 6 páginas fijas del libro por defecto (ver LibroFijoDiario.kt). Ninguna tiene opción de
// quitarse: solo se llenan (textos), se marcan (casillas, estados, estrellas) o se colorean.

// ════════════════════════ Niveles y colores ════════════════════════

/** Un nivel de una leyenda: su nombre, su color y, en "Calificar mi día", sus estrellas. */
internal data class NivelFijo(@StringRes val texto: Int, val color: Long, val estrellas: Int = 0)

internal val NIVELES_CALIFICAR = listOf(
    NivelFijo(R.string.libro_fijo_estrellas, 0xFFE57373, 1),
    NivelFijo(R.string.libro_fijo_estrellas, 0xFFFFB74D, 2),
    NivelFijo(R.string.libro_fijo_estrellas, 0xFFFFE082, 3),
    NivelFijo(R.string.libro_fijo_estrellas, 0xFFAED581, 4),
    NivelFijo(R.string.libro_fijo_estrellas, 0xFF4DB6AC, 5)
)

internal val NIVELES_ANSIEDAD = listOf(
    NivelFijo(R.string.libro_fijo_ansiedad_nada, 0xFFA5D6A7),
    NivelFijo(R.string.libro_fijo_ansiedad_poca, 0xFFFFF59D),
    NivelFijo(R.string.libro_fijo_ansiedad_media, 0xFFFFCC80),
    NivelFijo(R.string.libro_fijo_ansiedad_alta, 0xFFFF8A65),
    NivelFijo(R.string.libro_fijo_ansiedad_severa, 0xFFD84343)
)

internal val NIVELES_TIBURON = listOf(
    NivelFijo(R.string.libro_fijo_tiburon_nada, 0xFFF3E5F5),
    NivelFijo(R.string.libro_fijo_tiburon_gotas, 0xFFF8BBD0),
    NivelFijo(R.string.libro_fijo_tiburon_poco, 0xFFF48FB1),
    NivelFijo(R.string.libro_fijo_tiburon_regular, 0xFFEC407A),
    NivelFijo(R.string.libro_fijo_tiburon_mucho, 0xFFAD1457)
)

internal val NIVELES_DESCANSO = listOf(
    NivelFijo(R.string.libro_fijo_descanso_dormi, 0xFF5C6BC0),
    NivelFijo(R.string.libro_fijo_descanso_siesta, 0xFF4FC3F7),
    NivelFijo(R.string.libro_fijo_descanso_desvelo, 0xFFFFB74D)
)

/** Columnas del registro de descanso: la fila empieza a las 6 p. m. y sigue hasta las 5 p. m. */
private val ORDEN_HORAS = (18..23).toList() + (0..17).toList()

private val SinDia = Color(0x14000000)

// ════════════════════════ Piezas comunes ════════════════════════

private fun diasDelMes(anio: Int, mes0: Int): Int =
    Calendar.getInstance().apply { clear(); set(anio, mes0, 1) }.getActualMaximum(Calendar.DAY_OF_MONTH)

private fun nombreMes(anio: Int, mes0: Int): String {
    val c = Calendar.getInstance().apply { clear(); set(anio, mes0, 1) }
    return SimpleDateFormat("LLLL yyyy", Locale.getDefault()).format(c.time)
        .replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

private fun hoyFecha(): String {
    val c = Calendar.getInstance()
    return LibroFijo.fecha(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
}

/** Hoy ("aaaa-MM-dd"); si la página queda abierta pasada la medianoche, cambia sola. */
@Composable
private fun rememberHoy(): String {
    var hoy by remember { mutableStateOf(hoyFecha()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            hoy = hoyFecha()
        }
    }
    return hoy
}

/** Los días posteriores a hoy aún no se pueden llenar ("aaaa-MM-dd" se compara como texto). */
internal fun esDiaFuturo(fecha: String, hoy: String): Boolean = fecha > hoy

/** Día de hoy si [anio]/[mes0] es el mes actual; si no, null. */
private fun diaDeHoyEn(hoy: String, anio: Int, mes0: Int): Int? =
    if (hoy.startsWith(LibroFijo.fecha(anio, mes0, 1).dropLast(2))) hoy.takeLast(2).toIntOrNull() else null

/** Aviso corto al tocar un día que todavía no llega. */
@Composable
private fun avisoDiaFuturo(): () -> Unit {
    val context = LocalContext.current
    return remember(context) { { Toast.makeText(context, R.string.libro_fijo_dia_futuro, Toast.LENGTH_SHORT).show() } }
}

/** La primera vez que se sabe dónde está la fila de hoy, la página baja hasta dejarla a la vista. */
@Composable
private fun DesplazarAHoy(scroll: ScrollState, yHoy: Float?) {
    var hecho by remember { mutableStateOf(false) }
    val margen = with(LocalDensity.current) { 160.dp.toPx() }
    LaunchedEffect(yHoy) {
        if (!hecho && yHoy != null) {
            hecho = true
            scroll.scrollTo((yHoy - margen).toInt().coerceAtLeast(0))
        }
    }
}

/** Velo sobre los días que aún no llegan (se ven, pero apagados). */
private val VeloFuturo = Color(0xB3EDECE6)

@Composable
private fun TituloPagina(texto: String, ayuda: String) {
    Text(
        texto,
        style = estiloDe(FuenteDiario.CAVEAT).copy(color = TintaFija, fontSize = 34.sp, fontWeight = FontWeight.Bold),
        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
    )
    Text(
        ayuda, color = TintaFija.copy(alpha = 0.7f), fontSize = Tipografia.etiqueta,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SelectorPeriodo(texto: String, onAnterior: () -> Unit, onSiguiente: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onAnterior) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = stringResource(R.string.libro_fijo_anterior), tint = TintaFija)
        }
        Text(
            texto, color = TintaFija, fontSize = Tipografia.tituloSeccion, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onSiguiente) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = stringResource(R.string.libro_fijo_siguiente), tint = TintaFija)
        }
    }
}

/** Selector de mes (‹ Diciembre 2026 ›); [mes0] de 0 a 11. */
@Composable
private fun SelectorMes(anio: Int, mes0: Int, onCambio: (anio: Int, mes0: Int) -> Unit) {
    SelectorPeriodo(
        nombreMes(anio, mes0),
        onAnterior = { if (mes0 == 0) onCambio(anio - 1, 11) else onCambio(anio, mes0 - 1) },
        onSiguiente = { if (mes0 == 11) onCambio(anio + 1, 0) else onCambio(anio, mes0 + 1) }
    )
}

/** Texto del nivel: estrellas en "Calificar mi día"; si no, su nombre. */
@Composable
private fun textoNivel(n: NivelFijo): String =
    if (n.estrellas > 0) "★".repeat(n.estrellas) else stringResource(n.texto)

/**
 * Leyenda para colorear: un nivel elegido a la vez (con cuántos días lleva) y "Borrar".
 * [elegido] 0 = borrar; 1.. = nivel.
 */
@Composable
private fun LeyendaFija(niveles: List<NivelFijo>, elegido: Int, conteos: List<Int>?, onElegir: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        niveles.forEachIndexed { i, n ->
            val valor = i + 1
            val descripcion = if (n.estrellas > 0) stringResource(R.string.libro_fijo_estrellas, n.estrellas) else stringResource(n.texto)
            ChipNivel(
                texto = textoNivel(n) + (conteos?.getOrNull(i)?.takeIf { it > 0 }?.let { " · $it" } ?: ""),
                color = Color(n.color),
                elegido = elegido == valor,
                descripcion = descripcion,
                onClick = { onElegir(valor) }
            )
        }
        ChipNivel(
            texto = stringResource(R.string.libro_fijo_borrar_marca),
            color = null,
            elegido = elegido == 0,
            descripcion = stringResource(R.string.libro_fijo_borrar_marca),
            onClick = { onElegir(0) }
        )
    }
}

@Composable
private fun ChipNivel(texto: String, color: Color?, elegido: Boolean, descripcion: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (elegido) TintaFija else Color.White.copy(alpha = 0.7f))
            .border(1.dp, if (elegido) TintaFija else LineaFija, CircleShape)
            .semantics { selected = elegido; contentDescription = descripcion }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        if (color != null) {
            Box(Modifier.size(16.dp).background(color, CircleShape).border(1.dp, TintaFija.copy(alpha = 0.3f), CircleShape))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            texto, fontSize = Tipografia.etiqueta, fontWeight = FontWeight.Bold,
            color = if (elegido) Color.White else TintaFija, maxLines = 1
        )
    }
}

/**
 * Toque corto = [onTocar] en la casilla. Mantener presionado y arrastrar = [onPintar] en cada
 * casilla que se pasa ([primera] solo en la del inicio). Un arrastre sin mantener deja desplazar
 * la página (no se consume).
 */
private suspend fun <T> PointerInputScope.tocarOPintar(
    celdaEn: (Offset) -> T?,
    onTocar: (T) -> Unit,
    onPintar: (celda: T, primera: Boolean) -> Unit
) {
    awaitEachGesture {
        val toque = awaitFirstDown(requireUnconsumed = false)
        val inicio = celdaEn(toque.position)
        // null = se cumplió el tiempo del toque largo: se pinta arrastrando.
        val corto = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var fin: Boolean? = null
            while (fin == null) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == toque.id }
                fin = when {
                    c == null -> false
                    !c.pressed -> {
                        if (inicio != null && !c.isConsumed) onTocar(inicio)
                        true
                    }
                    c.isConsumed || (c.position - toque.position).getDistance() > viewConfiguration.touchSlop -> false
                    else -> null
                }
            }
            fin
        }
        if (corto == null && inicio != null) {
            onPintar(inicio, true)
            var ultima: T = inicio
            while (true) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == toque.id } ?: break
                if (!c.pressed) break
                c.consume()
                val celda = celdaEn(c.position)
                if (celda != null && celda != ultima) {
                    onPintar(celda, false)
                    ultima = celda
                }
            }
        }
    }
}

private data class Celda(val a: Int, val b: Int)

// ════════════════════════ 1. Lo mejor del día ════════════════════════

@Composable
internal fun PaginaMejorDia(libro: LibroFijo, cambiar: ((LibroFijo) -> LibroFijo) -> Unit) {
    val hoy = remember { Calendar.getInstance() }
    var anio by rememberSaveable { mutableIntStateOf(hoy.get(Calendar.YEAR)) }
    var mes by rememberSaveable { mutableIntStateOf(hoy.get(Calendar.MONTH)) }
    val hoyClave = rememberHoy()
    val acento = LocalAcentoDiario.current
    val avisar = avisoDiaFuturo()
    val scroll = rememberScrollState()
    var yHoy by remember { mutableStateOf<Float?>(null) }
    DesplazarAHoy(scroll, yHoy)
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(Espacios.l)) {
        TituloPagina(stringResource(R.string.libro_fijo_mejor_dia), stringResource(R.string.libro_fijo_mejor_dia_ayuda))
        SelectorMes(anio, mes) { a, m -> anio = a; mes = m }
        for (d in 1..diasDelMes(anio, mes)) {
            val fecha = LibroFijo.fecha(anio, mes, d)
            val esHoy = fecha == hoyClave
            // Después de hoy: se ve apagado, con candado, y no deja escribir.
            val futuro = esDiaFuturo(fecha, hoyClave)
            val descripcion = stringResource(if (futuro) R.string.libro_fijo_dia_bloqueado else R.string.libro_fijo_dia_n, d)
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .then(if (esHoy) Modifier.onPlaced { yHoy = it.positionInParent().y } else Modifier)
                    // Hoy: sombreado del acento y una barra a la izquierda.
                    .background(if (esHoy) acento.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
                    .drawBehind {
                        drawLine(LineaFija, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), strokeWidth = 1.dp.toPx())
                        if (esHoy) drawRect(acento, Offset.Zero, Size(4.dp.toPx(), size.height))
                    }
                    .clickable(enabled = futuro, onClick = avisar)
            ) {
                Column(Modifier.width(44.dp).padding(start = 8.dp, top = 11.dp)) {
                    Text(
                        "$d.", fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        color = when {
                            esHoy -> acento
                            futuro -> TintaFija.copy(alpha = 0.3f)
                            else -> TintaFija
                        }
                    )
                    if (esHoy) Text(stringResource(R.string.libro_fijo_hoy), color = acento, fontSize = 10.sp, fontWeight = FontWeight.Black)
                }
                BasicTextField(
                    value = libro.mejor(fecha),
                    onValueChange = { t -> cambiar { it.conMejor(fecha, t) } },
                    enabled = !futuro,
                    textStyle = TextStyle(color = if (futuro) TintaFija.copy(alpha = 0.3f) else TintaFija, fontSize = 17.sp),
                    cursorBrush = SolidColor(TintaFija),
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 11.dp)
                        .semantics { contentDescription = descripcion }
                )
                if (futuro) {
                    Icon(
                        Icons.Rounded.Lock, contentDescription = null, tint = TintaFija.copy(alpha = 0.25f),
                        modifier = Modifier.padding(top = 12.dp, end = 4.dp).size(16.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(Espacios.xl))
    }
}

// ════════════════════════ 2. Registro de descanso ════════════════════════

@Composable
internal fun PaginaDescanso(libro: LibroFijo, cambiar: ((LibroFijo) -> LibroFijo) -> Unit) {
    val hoy = remember { Calendar.getInstance() }
    var anio by rememberSaveable { mutableIntStateOf(hoy.get(Calendar.YEAR)) }
    var mes by rememberSaveable { mutableIntStateOf(hoy.get(Calendar.MONTH)) }
    var elegido by rememberSaveable { mutableIntStateOf(1) }
    // Al pintar arrastrando: lo que se pone en todas las casillas (decidido en la primera).
    var modoPintar by remember { mutableIntStateOf(1) }
    val dias = diasDelMes(anio, mes)
    val hoyClave = rememberHoy()
    val diaHoy = diaDeHoyEn(hoyClave, anio, mes)
    val acento = LocalAcentoDiario.current
    val medidor = rememberTextMeasurer()
    val vibrar = LocalHapticFeedback.current
    val avisar = avisoDiaFuturo()
    val actual by rememberUpdatedState(libro)
    val scroll = rememberScrollState()
    var yCanvas by remember { mutableStateOf<Float?>(null) }

    val anchoDia = 28.dp
    val anchoTotal = 34.dp
    val altoCabecera = 22.dp
    val altoFila = 26.dp
    val densidad = LocalDensity.current
    DesplazarAHoy(scroll, diaHoy?.let { d -> yCanvas?.let { it + with(densidad) { (altoCabecera + altoFila * (d - 1)).toPx() } } })

    fun alTocar(c: Celda) {
        val fecha = LibroFijo.fecha(anio, mes, c.a)
        if (esDiaFuturo(fecha, hoyClave)) return avisar()
        val ya = actual.horaDescanso(fecha, c.b)
        cambiar { it.conHora(fecha, c.b, if (elegido == 0 || ya == elegido) 0 else elegido) }
    }
    fun alPintar(c: Celda, primera: Boolean) {
        val fecha = LibroFijo.fecha(anio, mes, c.a)
        val futuro = esDiaFuturo(fecha, hoyClave)
        if (primera) {
            // Empezar en un día que aún no llega no pinta nada (-1) en todo el arrastre.
            if (futuro) {
                modoPintar = -1
                return avisar()
            }
            vibrar.performHapticFeedback(HapticFeedbackType.LongPress)
            modoPintar = if (elegido != 0 && actual.horaDescanso(fecha, c.b) == elegido) 0 else elegido
        }
        if (futuro || modoPintar < 0) return
        cambiar { it.conHora(fecha, c.b, modoPintar) }
    }
    val tocar by rememberUpdatedState(::alTocar)
    val pintar by rememberUpdatedState(::alPintar)

    val totalMes = (1..dias).sumOf { libro.horasMarcadas(LibroFijo.fecha(anio, mes, it)) }
    val descripcion = stringResource(R.string.libro_fijo_descanso_resumen, totalMes)

    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(Espacios.l)) {
        TituloPagina(stringResource(R.string.libro_fijo_descanso), stringResource(R.string.libro_fijo_descanso_ayuda))
        SelectorMes(anio, mes) { a, m -> anio = a; mes = m }
        LeyendaFija(NIVELES_DESCANSO, elegido, null) { elegido = it }
        Spacer(Modifier.height(Espacios.m))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(altoCabecera + altoFila * dias)
                .onPlaced { yCanvas = it.positionInParent().y }
                .semantics { contentDescription = descripcion }
                .pointerInput(anio, mes, dias) {
                    val xDia = anchoDia.toPx()
                    val ancho = (size.width - xDia - anchoTotal.toPx()) / 24f
                    val yCab = altoCabecera.toPx()
                    val alto = altoFila.toPx()
                    tocarOPintar(
                        celdaEn = { p ->
                            val col = ((p.x - xDia) / ancho).toInt()
                            val fila = ((p.y - yCab) / alto).toInt()
                            if (p.x < xDia || p.y < yCab || col !in 0..23 || fila !in 0 until dias) null
                            else Celda(fila + 1, ORDEN_HORAS[col])
                        },
                        onTocar = { tocar(it) },
                        onPintar = { c, primera -> pintar(c, primera) }
                    )
                }
        ) {
            val xDia = anchoDia.toPx()
            val ancho = (size.width - xDia - anchoTotal.toPx()) / 24f
            val yCab = altoCabecera.toPx()
            val alto = altoFila.toPx()
            val chico = TextStyle(color = TintaFija.copy(alpha = 0.75f), fontSize = 9.sp, fontWeight = FontWeight.Bold)
            // Cabecera: la hora cada 3 columnas.
            ORDEN_HORAS.forEachIndexed { col, h ->
                if (h % 3 == 0) {
                    val t = medidor.measure(h.toString(), chico)
                    drawText(t, topLeft = Offset(xDia + col * ancho + ancho / 2f - t.size.width / 2f, (yCab - t.size.height) / 2f))
                }
            }
            for (fila in 0 until dias) {
                val dia = fila + 1
                val fecha = LibroFijo.fecha(anio, mes, dia)
                val y = yCab + fila * alto
                val esHoy = fecha == hoyClave
                val futuro = esDiaFuturo(fecha, hoyClave)
                if (esHoy) drawRect(acento.copy(alpha = 0.18f), Offset(0f, y), Size(size.width, alto))
                val tDia = medidor.measure(
                    dia.toString(),
                    chico.copy(fontSize = 11.sp, color = if (esHoy) acento else TintaFija, fontWeight = if (esHoy) FontWeight.Black else FontWeight.Bold)
                )
                drawText(tDia, topLeft = Offset((xDia - tDia.size.width) / 2f, y + (alto - tDia.size.height) / 2f))
                val horas = libro.horas(fecha)
                ORDEN_HORAS.forEachIndexed { col, h ->
                    val x = xDia + col * ancho
                    val tipo = horas[h] - '0'
                    if (tipo > 0) {
                        drawRect(Color(NIVELES_DESCANSO[tipo - 1].color), Offset(x + 1f, y + 1f), Size(ancho - 2f, alto - 2f))
                    }
                    drawRect(LineaFija, Offset(x, y), Size(ancho, alto), style = Stroke(1f))
                }
                // Separación entre la noche (hasta las 23) y la madrugada (desde las 0).
                drawLine(TintaFija.copy(alpha = 0.5f), Offset(xDia + 6 * ancho, y), Offset(xDia + 6 * ancho, y + alto), strokeWidth = 1.5f)
                val marcadas = horas.count { it != '0' }
                if (marcadas > 0) {
                    val tTot = medidor.measure("${marcadas}h", chico.copy(fontSize = 10.sp, color = TintaFija))
                    drawText(tTot, topLeft = Offset(size.width - tTot.size.width - 2f, y + (alto - tTot.size.height) / 2f))
                }
                // Días que aún no llegan: velo encima (se ven, pero apagados).
                if (futuro) drawRect(VeloFuturo, Offset(0f, y), Size(size.width, alto))
                // Hoy: borde del acento alrededor de toda la fila.
                if (esHoy) {
                    drawRoundRect(
                        acento, Offset(1f, y + 1f), Size(size.width - 2f, alto - 2f),
                        cornerRadius = CornerRadius(4.dp.toPx()), style = Stroke(2.dp.toPx())
                    )
                }
            }
        }
        Spacer(Modifier.height(Espacios.s))
        Text(descripcion, color = TintaFija, fontSize = Tipografia.etiqueta)
        Spacer(Modifier.height(Espacios.xl))
    }
}

// ════════════════════════ 3-5. Calificar mi día, Ansiedad, Semana de tiburón ════════════════════════

/** Un año en casillas: 12 columnas (meses) × 31 filas (días); se colorea con el nivel elegido. */
@Composable
internal fun PaginaRegistroAnual(
    pagina: PaginaFija,
    registro: String,
    niveles: List<NivelFijo>,
    libro: LibroFijo,
    cambiar: ((LibroFijo) -> LibroFijo) -> Unit
) {
    var anio by rememberSaveable(registro) { mutableIntStateOf(Calendar.getInstance().get(Calendar.YEAR)) }
    var elegido by rememberSaveable(registro) { mutableIntStateOf(1) }
    var modoPintar by remember { mutableIntStateOf(1) }
    val hoyClave = rememberHoy()
    val acento = LocalAcentoDiario.current
    val medidor = rememberTextMeasurer()
    val vibrar = LocalHapticFeedback.current
    val avisar = avisoDiaFuturo()
    val actual by rememberUpdatedState(libro)
    val scroll = rememberScrollState()
    var yCanvas by remember { mutableStateOf<Float?>(null) }
    // Mes (0..11) y día de hoy, si se está viendo el año actual.
    val mesHoy = hoyClave.substring(5, 7).toInt() - 1
    val diaHoy = hoyClave.takeLast(2).toInt()
    val esAnioActual = hoyClave.startsWith("$anio-")
    val iniciales = remember { DateFormatSymbols.getInstance(Locale.getDefault()).shortMonths.take(12).map { it.take(1).uppercase() } }
    val diasPorMes = remember(anio) { (0..11).map { diasDelMes(anio, it) } }

    val anchoDia = 26.dp
    val altoCabecera = 22.dp
    val altoFila = 22.dp
    val densidad = LocalDensity.current
    DesplazarAHoy(
        scroll,
        if (esAnioActual) yCanvas?.let { it + with(densidad) { (altoCabecera + altoFila * (diaHoy - 1)).toPx() } } else null
    )

    fun alTocar(c: Celda) {
        val fecha = LibroFijo.fecha(anio, c.a, c.b)
        if (esDiaFuturo(fecha, hoyClave)) return avisar()
        val ya = actual.nivel(registro, fecha)
        cambiar { it.conNivel(registro, fecha, if (elegido == 0 || ya == elegido) 0 else elegido) }
    }
    fun alPintar(c: Celda, primera: Boolean) {
        val fecha = LibroFijo.fecha(anio, c.a, c.b)
        val futuro = esDiaFuturo(fecha, hoyClave)
        if (primera) {
            // Empezar en un día que aún no llega no pinta nada (-1) en todo el arrastre.
            if (futuro) {
                modoPintar = -1
                return avisar()
            }
            vibrar.performHapticFeedback(HapticFeedbackType.LongPress)
            modoPintar = if (elegido != 0 && actual.nivel(registro, fecha) == elegido) 0 else elegido
        }
        if (futuro || modoPintar < 0) return
        cambiar { it.conNivel(registro, fecha, modoPintar) }
    }
    val tocar by rememberUpdatedState(::alTocar)
    val pintar by rememberUpdatedState(::alPintar)

    val delAnio = libro.registros[registro].orEmpty().filterKeys { it.startsWith("$anio-") }
    val conteos = niveles.indices.map { i -> delAnio.values.count { it == i + 1 } }
    val descripcion = stringResource(R.string.libro_fijo_anual_resumen, anio, delAnio.size)
    val ayuda = stringResource(
        when (pagina) {
            PaginaFija.CALIFICAR -> R.string.libro_fijo_calificar_ayuda
            PaginaFija.ANSIEDAD -> R.string.libro_fijo_ansiedad_ayuda
            else -> R.string.libro_fijo_tiburon_ayuda
        }
    )

    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(Espacios.l)) {
        TituloPagina(stringResource(pagina.titulo), ayuda)
        SelectorPeriodo(anio.toString(), onAnterior = { anio-- }, onSiguiente = { anio++ })
        LeyendaFija(niveles, elegido, conteos) { elegido = it }
        Spacer(Modifier.height(Espacios.m))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(altoCabecera + altoFila * 31)
                .onPlaced { yCanvas = it.positionInParent().y }
                .semantics { contentDescription = descripcion }
                .pointerInput(anio) {
                    val xDia = anchoDia.toPx()
                    val ancho = (size.width - xDia) / 12f
                    val yCab = altoCabecera.toPx()
                    val alto = altoFila.toPx()
                    tocarOPintar(
                        celdaEn = { p ->
                            val mes = ((p.x - xDia) / ancho).toInt()
                            val dia = ((p.y - yCab) / alto).toInt() + 1
                            if (p.x < xDia || p.y < yCab || mes !in 0..11 || dia !in 1..diasPorMes[mes]) null
                            else Celda(mes, dia)
                        },
                        onTocar = { tocar(it) },
                        onPintar = { c, primera -> pintar(c, primera) }
                    )
                }
        ) {
            val xDia = anchoDia.toPx()
            val ancho = (size.width - xDia) / 12f
            val yCab = altoCabecera.toPx()
            val alto = altoFila.toPx()
            val estilo = TextStyle(color = TintaFija, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            iniciales.forEachIndexed { m, ini ->
                val t = medidor.measure(ini, if (esAnioActual && m == mesHoy) estilo.copy(color = acento, fontWeight = FontWeight.Black) else estilo)
                // Mes actual: círculo suave detrás de su inicial.
                if (esAnioActual && m == mesHoy) {
                    drawCircle(acento.copy(alpha = 0.2f), radius = yCab / 2f, center = Offset(xDia + m * ancho + ancho / 2f, yCab / 2f))
                }
                drawText(t, topLeft = Offset(xDia + m * ancho + (ancho - t.size.width) / 2f, (yCab - t.size.height) / 2f))
            }
            for (dia in 1..31) {
                val y = yCab + (dia - 1) * alto
                val filaHoy = esAnioActual && dia == diaHoy
                // Fila del día de hoy: sombreada de lado a lado.
                if (filaHoy) drawRect(acento.copy(alpha = 0.14f), Offset(0f, y), Size(size.width, alto))
                val tDia = medidor.measure(
                    dia.toString(),
                    if (filaHoy) estilo.copy(fontSize = 10.sp, color = acento, fontWeight = FontWeight.Black) else estilo.copy(fontSize = 10.sp)
                )
                drawText(tDia, topLeft = Offset((xDia - tDia.size.width) / 2f, y + (alto - tDia.size.height) / 2f))
                for (mes in 0..11) {
                    val x = xDia + mes * ancho
                    if (dia > diasPorMes[mes]) {
                        drawRect(SinDia, Offset(x, y), Size(ancho, alto))
                        continue
                    }
                    val fecha = LibroFijo.fecha(anio, mes, dia)
                    val nivel = libro.nivel(registro, fecha)
                    if (nivel > 0) {
                        drawRect(Color(niveles[nivel - 1].color), Offset(x + 1f, y + 1f), Size(ancho - 2f, alto - 2f))
                    }
                    drawRect(LineaFija, Offset(x, y), Size(ancho, alto), style = Stroke(1f))
                    // Días que aún no llegan: velo encima.
                    if (esDiaFuturo(fecha, hoyClave)) drawRect(VeloFuturo, Offset(x, y), Size(ancho, alto))
                    if (fecha == hoyClave) {
                        drawRoundRect(
                            acento, Offset(x + 1.5f, y + 1.5f), Size(ancho - 3f, alto - 3f),
                            cornerRadius = CornerRadius(3f), style = Stroke(2.dp.toPx())
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(Espacios.s))
        Text(descripcion, color = TintaFija, fontSize = Tipografia.etiqueta)
        Spacer(Modifier.height(Espacios.xl))
    }
}

// ════════════════════════ 6. Lectura o series/películas ════════════════════════

private fun iconoTipo(t: TipoLectura): ImageVector = when (t) {
    TipoLectura.LIBRO -> Icons.AutoMirrored.Rounded.MenuBook
    TipoLectura.SERIE -> Icons.Rounded.Tv
    TipoLectura.PELICULA -> Icons.Rounded.Movie
}

private fun colorEstado(e: EstadoLectura): Color = when (e) {
    EstadoLectura.PENDIENTE -> Color(0xFFB0BEC5)
    EstadoLectura.EN_CURSO -> Color(0xFFFFCA28)
    EstadoLectura.TERMINADO -> Color(0xFF66BB6A)
}

@Composable
internal fun PaginaLectura(libro: LibroFijo, cambiar: ((LibroFijo) -> LibroFijo) -> Unit) {
    // null = todos.
    var filtro by rememberSaveable { mutableStateOf<String?>(null) }
    var editando by rememberSaveable { mutableStateOf<Long?>(null) }
    var agregando by rememberSaveable { mutableStateOf(false) }
    val lista = libro.lecturas.filter { filtro == null || it.tipo.id == filtro }.asReversed()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Espacios.l), verticalArrangement = Arrangement.spacedBy(Espacios.s)) {
        item(key = "cabecera") {
            Column {
                TituloPagina(stringResource(R.string.libro_fijo_lectura), stringResource(R.string.libro_fijo_lectura_ayuda))
                Spacer(Modifier.height(Espacios.m))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChipNivel(stringResource(R.string.libro_fijo_todos), null, filtro == null, stringResource(R.string.libro_fijo_todos)) { filtro = null }
                    TipoLectura.entries.forEach { t ->
                        val n = libro.lecturas.count { it.tipo == t }
                        val nombre = stringResource(t.texto)
                        ChipNivel(if (n > 0) "$nombre · $n" else nombre, null, filtro == t.id, nombre) { filtro = t.id }
                    }
                }
                Spacer(Modifier.height(Espacios.m))
                BotonPrincipalJit(
                    texto = stringResource(R.string.libro_fijo_agregar_lectura),
                    onClick = { agregando = true },
                    icono = Icons.Rounded.Add,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (lista.isEmpty()) {
            item(key = "vacio") {
                Text(
                    stringResource(R.string.libro_fijo_lectura_vacia), color = TintaFija.copy(alpha = 0.7f),
                    fontSize = Tipografia.apoyo, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = Espacios.xl)
                )
            }
        }
        items(lista, key = { it.id }) { item ->
            TarjetaLectura(
                item = item,
                onCambio = { f -> cambiar { it.cambiarLectura(item.id, f) } },
                onEditar = { editando = item.id }
            )
        }
    }

    if (agregando) {
        DialogoLectura(
            inicial = null,
            tipoInicial = TipoLectura.entries.firstOrNull { it.id == filtro } ?: TipoLectura.LIBRO,
            onCerrar = { agregando = false },
            onGuardar = { nuevo ->
                agregando = false
                // Con capítulos ya leídos entra "En curso" (o "Terminado" si llegó al total).
                cambiar { it.agregarLectura(nuevo.copy(id = System.currentTimeMillis()).avanzar(0)) }
            },
            onQuitar = null
        )
    }
    editando?.let { id ->
        val item = libro.lecturas.firstOrNull { it.id == id }
        if (item == null) {
            LaunchedEffect(id) { editando = null }
        } else {
            DialogoLectura(
                inicial = item,
                tipoInicial = item.tipo,
                onCerrar = { editando = null },
                onGuardar = { cambiado ->
                    editando = null
                    // El estado solo se recalcula si cambió el avance o el total.
                    val ajustado = cambiado.copy(id = id).let {
                        if (it.avance != item.avance || it.total != item.total) it.avanzar(0) else it
                    }
                    cambiar { l -> l.cambiarLectura(id) { ajustado } }
                },
                onQuitar = {
                    editando = null
                    cambiar { it.quitarLectura(id) }
                }
            )
        }
    }
}

@Composable
private fun TarjetaLectura(item: ItemLectura, onCambio: ((ItemLectura) -> ItemLectura) -> Unit, onEditar: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.75f))
            .border(1.dp, LineaFija, RoundedCornerShape(14.dp))
            .padding(Espacios.m)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(iconoTipo(item.tipo), contentDescription = stringResource(item.tipo.texto), tint = TintaFija, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(Espacios.s))
            Text(
                item.titulo, color = TintaFija, fontSize = Tipografia.cuerpo, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).clickable(role = Role.Button, onClick = onEditar).padding(vertical = 6.dp)
            )
            // Estado: tocar pasa al siguiente (Pendiente → En curso → Terminado).
            val estado = stringResource(item.estado.texto)
            val cambiarEstado = stringResource(R.string.libro_fijo_cambiar_estado, estado)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .clip(CircleShape)
                    .background(colorEstado(item.estado))
                    .semantics { contentDescription = cambiarEstado }
                    .clickable(role = Role.Button) { onCambio { it.siguienteEstado() } }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                if (item.estado == EstadoLectura.TERMINADO) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = TintaFija, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(estado, color = TintaFija, fontSize = Tipografia.etiqueta, fontWeight = FontWeight.Bold)
            }
        }
        if (item.tipo != TipoLectura.PELICULA) {
            Spacer(Modifier.height(Espacios.xs))
            val unidad = if (item.tipo == TipoLectura.LIBRO) R.string.libro_fijo_capitulos else R.string.libro_fijo_episodios
            val unidadTotal = if (item.tipo == TipoLectura.LIBRO) R.string.libro_fijo_capitulos_de else R.string.libro_fijo_episodios_de
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onCambio { it.avanzar(-1) } }, enabled = item.avance > 0) {
                    Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.libro_fijo_menos_uno), tint = TintaFija)
                }
                Text(
                    if (item.total > 0) stringResource(unidadTotal, item.avance, item.total) else stringResource(unidad, item.avance),
                    color = TintaFija, fontSize = Tipografia.apoyo, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onCambio { it.avanzar(1) } }, enabled = item.total == 0 || item.avance < item.total) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.libro_fijo_mas_uno), tint = TintaFija)
                }
            }
            if (item.total > 0) {
                LinearProgressIndicator(
                    progress = { item.avance.toFloat() / item.total },
                    color = colorEstado(EstadoLectura.TERMINADO),
                    trackColor = LineaFija,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                )
            }
        }
        Spacer(Modifier.height(Espacios.xs))
        Estrellas(item.estrellas) { n -> onCambio { it.copy(estrellas = n) } }
    }
}

/** 5 estrellas; tocar la que ya está marcada quita la calificación. */
@Composable
private fun Estrellas(valor: Int, onCambio: (Int) -> Unit) {
    Row {
        for (n in 1..5) {
            IconButton(onClick = { onCambio(if (valor == n) 0 else n) }, modifier = Modifier.size(40.dp)) {
                Icon(
                    if (n <= valor) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = stringResource(R.string.libro_fijo_estrellas, n),
                    tint = if (n <= valor) Color(0xFFF9A825) else TintaFija.copy(alpha = 0.5f),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

/** Agregar o editar un libro/serie/película. [onQuitar] solo al editar (quita la fila, no la página). */
@Composable
private fun DialogoLectura(
    inicial: ItemLectura?,
    tipoInicial: TipoLectura,
    onCerrar: () -> Unit,
    onGuardar: (ItemLectura) -> Unit,
    onQuitar: (() -> Unit)?
) {
    var tipo by rememberSaveable { mutableStateOf(tipoInicial.id) }
    var titulo by rememberSaveable { mutableStateOf(inicial?.titulo.orEmpty()) }
    var total by rememberSaveable { mutableStateOf(inicial?.total?.takeIf { it > 0 }?.toString().orEmpty()) }
    var avance by rememberSaveable { mutableStateOf(inicial?.avance?.takeIf { it > 0 }?.toString().orEmpty()) }
    val tipoElegido = TipoLectura.deId(tipo)
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(if (inicial == null) R.string.libro_fijo_agregar_lectura else R.string.libro_fijo_editar_lectura)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Espacios.s)) {
                    TipoLectura.entries.forEach { t -> OpcionJournal(stringResource(t.texto), tipo == t.id) { tipo = t.id } }
                }
                Spacer(Modifier.height(Espacios.m))
                OutlinedTextField(
                    value = titulo,
                    onValueChange = { titulo = it.replace("\n", " ").take(LibroFijo.MAX_TITULO_LECTURA) },
                    label = { Text(stringResource(R.string.libro_fijo_titulo_lectura)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )
                if (tipoElegido != TipoLectura.PELICULA) {
                    Spacer(Modifier.height(Espacios.m))
                    Row(horizontalArrangement = Arrangement.spacedBy(Espacios.s)) {
                        OutlinedTextField(
                            value = avance,
                            onValueChange = { avance = it.filter(Char::isDigit).take(4) },
                            label = {
                                Text(stringResource(if (tipoElegido == TipoLectura.LIBRO) R.string.libro_fijo_leidos else R.string.libro_fijo_vistos))
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = total,
                            onValueChange = { total = it.filter(Char::isDigit).take(4) },
                            label = { Text(stringResource(R.string.libro_fijo_total)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (onQuitar != null) {
                    Spacer(Modifier.height(Espacios.m))
                    BotonTextoVivo(onClick = onQuitar) {
                        Text(stringResource(R.string.libro_fijo_quitar_lectura), color = Oscuro.error)
                    }
                }
            }
        },
        confirmButton = {
            BotonTextoVivo(
                onClick = {
                    val esPeli = tipoElegido == TipoLectura.PELICULA
                    onGuardar(
                        (inicial ?: ItemLectura(0, tipoElegido, "")).copy(
                            tipo = tipoElegido,
                            titulo = titulo.trim(),
                            avance = if (esPeli) 0 else avance.toIntOrNull() ?: 0,
                            total = if (esPeli) 0 else total.toIntOrNull() ?: 0
                        ).limitado()
                    )
                },
                enabled = titulo.isNotBlank()
            ) { Text(stringResource(R.string.diario_agua_listo), fontWeight = FontWeight.Bold) }
        },
        dismissButton = { BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.diario_cancelar_nombre)) } }
    )
}
