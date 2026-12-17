package com.example.unsuspiro

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HistoryEdu
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.IdentityHashMap
import java.util.UUID
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

// Modo Dibujar y Formas de las hojas de Journaling. No usa ni cambia el tema global de la app.

private val TintaDibujo = Color(0xFF242424)
private val ActivoDibujo = Color(0xFFFFF1B8)

/** Lo elegido en la barra de dibujo. [grosor] es la posición en [Diario.GROSORES_DIBUJO]. */
internal data class AjustesDibujo(
    val punta: PuntaDibujo,
    val grosor: Int,
    val color: Long,
    val borrador: Boolean
)

/** Colores rápidos de la barra de dibujo (el resto, con el botón de paleta). */
internal val COLORES_RAPIDOS: List<Long> = listOf(
    0xFF242424, 0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFFFDD835, 0xFF8E24AA
)

// ════════════════════════ Dibujo de trazos ════════════════════════

/** Ancho real y transparencia de cada punta. */
private fun anchoDe(punta: PuntaDibujo, base: Float): Float = base * punta.factorAncho

private fun colorDe(punta: PuntaDibujo, color: Long): Color = when (punta) {
    PuntaDibujo.LAPIZ -> Color(color).copy(alpha = 0.9f)
    PuntaDibujo.MARCADOR -> Color(color).copy(alpha = 0.38f)
    else -> Color(color)
}

/** Camino suavizado (curvas entre los puntos medios) para que el trazo no se vea quebrado. */
private fun caminoDe(puntos: List<Offset>): Path = Path().apply {
    if (puntos.isEmpty()) return@apply
    moveTo(puntos[0].x, puntos[0].y)
    if (puntos.size == 1) {
        lineTo(puntos[0].x + 0.1f, puntos[0].y) // un toque deja un punto
        return@apply
    }
    for (i in 1 until puntos.size - 1) {
        val medio = (puntos[i] + puntos[i + 1]) / 2f
        quadraticTo(puntos[i].x, puntos[i].y, medio.x, medio.y)
    }
    lineTo(puntos.last().x, puntos.last().y)
}

private fun DrawScope.pintarCamino(camino: Path, punta: PuntaDibujo, color: Long, grosorPx: Float) {
    val marcador = punta == PuntaDibujo.MARCADOR
    drawPath(
        camino,
        colorDe(punta, color),
        style = Stroke(
            width = anchoDe(punta, grosorPx),
            cap = if (marcador) StrokeCap.Square else StrokeCap.Round,
            join = StrokeJoin.Round
        ),
        // El marcador tiñe lo de abajo sin taparlo, como un resaltador.
        blendMode = if (marcador) BlendMode.Multiply else BlendMode.SrcOver
    )
}

private fun puntosEnPx(t: TrazoHoja, ancho: Float, alto: Float): List<Offset> =
    (0 until t.puntos.size / 2).map { Offset(t.puntos[2 * it] * ancho, t.puntos[2 * it + 1] * alto) }

/** Los trazos guardados de una hoja, encima de sus elementos. No recibe toques. */
@Composable
internal fun CapaTrazos(trazos: List<TrazoHoja>, modifier: Modifier = Modifier) {
    // Camino ya armado de cada trazo (por instancia: un trazo no cambia; al borrar una parte,
    // el pedazo que queda es un trazo nuevo) y el tamaño de hoja para el que se armó.
    val armados = remember { IdentityHashMap<TrazoHoja, Path>() }
    val tamanoArmado = remember { floatArrayOf(-1f, -1f) }
    if (trazos.isEmpty()) {
        armados.clear()
        return
    }
    Box(
        modifier.drawWithCache {
            // Los caminos se arman solo cuando cambian los trazos o el tamaño, no en cada cuadro;
            // y al agregar un trazo solo se arma ese (los demás se reutilizan).
            if (tamanoArmado[0] != size.width || tamanoArmado[1] != size.height) {
                armados.clear()
                tamanoArmado[0] = size.width
                tamanoArmado[1] = size.height
            }
            val usados = IdentityHashMap<TrazoHoja, Path>(trazos.size)
            val caminos = trazos.map { t ->
                val c = armados[t] ?: caminoDe(puntosEnPx(t, size.width, size.height))
                usados[t] = c
                t to c
            }
            // Se olvidan los de trazos que ya no están (borrados o deshechos).
            armados.clear()
            armados.putAll(usados)
            onDrawBehind {
                caminos.forEach { (t, c) -> pintarCamino(c, t.punta, t.color, t.grosor * size.width) }
            }
        }
    )
}

/**
 * Radio del borrador para el grosor [grosor] (posición en [Diario.GROSORES_DIBUJO]) en una hoja
 * de [anchoPx]: crece con el grosor elegido, con un mínimo cómodo para el dedo.
 */
internal fun radioBorrador(grosor: Int, anchoPx: Float, minimoPx: Float): Float =
    (Diario.GROSORES_DIBUJO[grosor.coerceIn(0, Diario.GROSORES_DIBUJO.lastIndex)] * anchoPx * 1.6f).coerceAtLeast(minimoPx)

/**
 * Para el modo Dibujar: toma (consume) todos los toques en la pasada inicial, antes de que lleguen
 * a las capas de la hoja (plantilla, campos, elementos) y a sus contenedores con scroll. La capa
 * de dibujo los sigue recibiendo porque no exige toques sin tomar ([CapaDibujo]).
 */
internal suspend fun PointerInputScope.tomarTodoAntes() {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}

/**
 * Capa que recibe el dedo en modo Dibujar: dibuja el trazo en vivo y al soltar lo entrega en
 * fracciones de la hoja. Con el borrador borra solo la zona por donde pasa (del tamaño del
 * grosor elegido), partiendo o acortando los trazos. Consume todos los toques: la hoja no pasa
 * de página ni se desplaza mientras se dibuja.
 */
@Composable
internal fun CapaDibujo(
    ajustes: AjustesDibujo,
    trazos: List<TrazoHoja>,
    onTrazo: (TrazoHoja) -> Unit,
    onBorrar: (centros: List<Float>, radioPx: Float, anchoPx: Float, altoPx: Float, pasada: String) -> Unit,
    modifier: Modifier = Modifier
) {
    // Trazo en vivo: sus puntos (para guardarlo al soltar) y su camino, que crece con cada punto
    // en vez de rearmarse entero en cada cuadro. [versionVivo] avisa que hay que volver a pintar.
    val vivo = remember { ArrayList<Offset>() }
    val caminoVivo = remember { Path() }
    val paraPintar = remember { Path() }
    var versionVivo by remember { mutableIntStateOf(0) }
    fun empezarVivo(p: Offset) {
        vivo.clear()
        vivo.add(p)
        caminoVivo.reset()
        caminoVivo.moveTo(p.x, p.y)
        versionVivo++
    }
    // Igual que [caminoDe]: curva hasta el punto medio entre el penúltimo y el nuevo.
    fun sumarVivo(p: Offset) {
        vivo.add(p)
        val n = vivo.size
        if (n >= 3) {
            val a = vivo[n - 2]
            caminoVivo.quadraticTo(a.x, a.y, (a.x + p.x) / 2f, (a.y + p.y) / 2f)
        }
        versionVivo++
    }
    fun terminarVivo() {
        vivo.clear()
        caminoVivo.reset()
        versionVivo++
    }
    var borradorEn by remember { mutableStateOf<Offset?>(null) }
    val ajustesActuales by rememberUpdatedState(ajustes)
    val radioMinimo = with(LocalDensity.current) { 6.dp.toPx() }
    val distanciaMinima = with(LocalDensity.current) { 1.5.dp.toPx() }
    val descripcion = stringResource(R.string.diario_dibujo_lienzo)

    Canvas(
        modifier
            .semantics { contentDescription = descripcion }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val primero = awaitFirstDown(requireUnconsumed = false)
                    primero.consume()
                    val a = ajustesActuales
                    val ancho = size.width.toFloat().coerceAtLeast(1f)
                    val alto = size.height.toFloat().coerceAtLeast(1f)
                    val pasada = UUID.randomUUID().toString()
                    val radio = radioBorrador(a.grosor, ancho, radioMinimo)
                    var anterior: Offset? = null
                    // Borra a lo largo del camino del dedo: entre dos posiciones se agregan
                    // centros intermedios (cada medio radio) para no dejar huecos si va rápido.
                    val borrarHasta: (List<Offset>) -> Unit = { posiciones ->
                        val centros = ArrayList<Float>()
                        posiciones.forEach { p ->
                            val desde = anterior
                            if (desde != null) {
                                val pasos = ((p - desde).getDistance() / (radio / 2f)).toInt().coerceAtMost(200)
                                for (k in 1..pasos) {
                                    val q = desde + (p - desde) * (k.toFloat() / (pasos + 1))
                                    centros += q.x; centros += q.y
                                }
                            }
                            centros += p.x; centros += p.y
                            anterior = p
                        }
                        borradorEn = posiciones.lastOrNull() ?: borradorEn
                        onBorrar(centros, radio, ancho, alto, pasada)
                    }
                    if (a.borrador) borrarHasta(listOf(primero.position)) else empezarVivo(primero.position)
                    while (true) {
                        val evento = awaitPointerEvent()
                        // Todos los dedos se consumen; solo el primero dibuja.
                        evento.changes.forEach { it.consume() }
                        val c = evento.changes.firstOrNull { it.id == primero.id } ?: break
                        if (!c.pressed) break
                        val nuevos = c.historical.map { it.position } + c.position
                        if (a.borrador) {
                            borrarHasta(nuevos)
                        } else {
                            nuevos.forEach { p ->
                                if (vivo.size < TrazoHoja.MAX_PUNTOS && (p - vivo.last()).getDistance() >= distanciaMinima) sumarVivo(p)
                            }
                        }
                    }
                    if (a.borrador) {
                        borradorEn = null
                    } else if (vivo.isNotEmpty()) {
                        // Al soltar: se quitan los puntos que no cambian la forma (en px, tolerancia
                        // suave) y queda en el tope de los trazos nuevos. Se guarda igual que antes.
                        val enPx = ArrayList<Float>(vivo.size * 2)
                        vivo.forEach { enPx += it.x; enPx += it.y }
                        val simples = Diario.simplificarTrazo(enPx, TrazoHoja.TOLERANCIA_PX, TrazoHoja.MAX_PUNTOS_NUEVO)
                        val puntos = simples.mapIndexed { k, v -> (if (k % 2 == 0) v / ancho else v / alto).coerceIn(-0.05f, 1.05f) }
                        // Un solo toque: punto (se repite para que el trazo tenga dos puntos).
                        val completos = if (puntos.size == 2) puntos + puntos else puntos
                        onTrazo(
                            TrazoHoja(
                                UUID.randomUUID().toString(), a.punta, a.color,
                                Diario.GROSORES_DIBUJO[a.grosor.coerceIn(0, Diario.GROSORES_DIBUJO.lastIndex)], completos
                            )
                        )
                        terminarVivo()
                    }
                }
            }
    ) {
        versionVivo // se lee para volver a pintar al llegar cada punto
        if (vivo.isNotEmpty()) {
            val a = ajustesActuales
            // Lo ya armado más el último tramo recto hasta el dedo (como el final de [caminoDe]).
            paraPintar.reset()
            paraPintar.addPath(caminoVivo)
            val ultimo = vivo.last()
            if (vivo.size == 1) paraPintar.lineTo(ultimo.x + 0.1f, ultimo.y) else paraPintar.lineTo(ultimo.x, ultimo.y)
            pintarCamino(paraPintar, a.punta, a.color, Diario.GROSORES_DIBUJO[a.grosor] * size.width)
        }
        borradorEn?.let {
            // El círculo muestra exactamente la zona que se borra.
            val r = radioBorrador(ajustesActuales.grosor, size.width, radioMinimo)
            drawCircle(Color.White.copy(alpha = 0.55f), r, it)
            drawCircle(TintaDibujo.copy(alpha = 0.5f), r, it, style = Stroke(1.dp.toPx()))
        }
    }
}

// ════════════════════════ Barra de dibujo ════════════════════════

/**
 * Barra del modo Dibujar. Arriba: los 5 grosores (círculos), colores rápidos y paleta. Abajo:
 * lápiz, trazo fino, pluma, marcador, borrador y "Alejar" (sale del modo dibujo).
 */
@Composable
internal fun BarraDibujo(
    ajustes: AjustesDibujo,
    onCambiar: (AjustesDibujo) -> Unit,
    onPaleta: () -> Unit,
    onAlejar: () -> Unit
) {
    Column(Modifier.fillMaxWidth().background(Color.White)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp)
        ) {
            Diario.GROSORES_DIBUJO.indices.forEach { i ->
                val elegido = i == ajustes.grosor
                val descripcion = stringResource(R.string.diario_dibujo_grosor, i + 1)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .border(if (elegido) 2.dp else 0.dp, if (elegido) TintaDibujo else Color.Transparent, CircleShape)
                        // Con el borrador activo, el grosor elige su tamaño (sigue borrando).
                        .clickable(role = Role.Button, onClickLabel = descripcion) { onCambiar(ajustes.copy(grosor = i)) }
                        .semantics {
                            contentDescription = descripcion
                            selected = elegido
                        }
                ) {
                    Box(
                        Modifier
                            .size((5 + i * 4).dp)
                            .background(if (ajustes.borrador) Color(0xFFBDBDBD) else Color(ajustes.color), CircleShape)
                    )
                }
            }
            VerticalDivider(color = Color(0xFFEDEDED), modifier = Modifier.height(28.dp).padding(horizontal = 6.dp))
            COLORES_RAPIDOS.forEach { c ->
                val elegido = c == ajustes.color
                val hex = "#%06X".format(c and 0xFFFFFF)
                Box(
                    Modifier
                        .padding(horizontal = 4.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(c))
                        .border(if (elegido) 3.dp else 1.dp, if (elegido) ActivoDibujo else Color.Black.copy(alpha = 0.12f), CircleShape)
                        .clickable(role = Role.Button, onClickLabel = hex) { onCambiar(ajustes.copy(color = c, borrador = false)) }
                        .semantics {
                            contentDescription = hex
                            selected = elegido
                        }
                )
            }
            IconButton(onClick = onPaleta) {
                Icon(Icons.Outlined.Palette, contentDescription = stringResource(R.string.diario_dibujo_paleta), tint = TintaDibujo)
            }
        }
        HorizontalDivider(color = Color(0xFFEDEDED))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(58.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)
            ) {
                PuntaDibujo.entries.forEach { p ->
                    Punta(
                        icono = when (p) {
                            PuntaDibujo.LAPIZ -> Icons.Outlined.Edit
                            PuntaDibujo.FINO -> Icons.Outlined.DriveFileRenameOutline
                            PuntaDibujo.PLUMA -> Icons.Outlined.HistoryEdu
                            PuntaDibujo.MARCADOR -> Icons.Outlined.BorderColor
                        },
                        texto = stringResource(
                            when (p) {
                                PuntaDibujo.LAPIZ -> R.string.diario_dibujo_lapiz
                                PuntaDibujo.FINO -> R.string.diario_dibujo_fino
                                PuntaDibujo.PLUMA -> R.string.diario_dibujo_pluma
                                PuntaDibujo.MARCADOR -> R.string.diario_dibujo_marcador
                            }
                        ),
                        colorPunta = Color(ajustes.color),
                        activo = !ajustes.borrador && ajustes.punta == p
                    ) { onCambiar(ajustes.copy(punta = p, borrador = false)) }
                }
                Punta(
                    icono = null,
                    texto = stringResource(R.string.diario_dibujo_borrador),
                    colorPunta = Color.Unspecified,
                    activo = ajustes.borrador
                ) { onCambiar(ajustes.copy(borrador = true)) }
            }
            VerticalDivider(color = Color(0xFFEDEDED), modifier = Modifier.height(36.dp))
            // "Alejar": sale del modo dibujo y vuelve a la hoja completa con sus herramientas.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onAlejar)
                    .padding(horizontal = 10.dp)
            ) {
                Icon(Icons.Rounded.ZoomOut, contentDescription = null, tint = TintaDibujo, modifier = Modifier.size(24.dp))
                Text(stringResource(R.string.diario_dibujo_alejar), color = TintaDibujo, fontSize = 10.sp, lineHeight = 12.sp)
            }
        }
    }
}

/** Una punta de la barra de dibujo; [icono] null = borrador (se dibuja aquí mismo). */
@Composable
private fun Punta(icono: ImageVector?, texto: String, colorPunta: Color, activo: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .widthIn(min = 58.dp)
            .height(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (activo) ActivoDibujo else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = activo }
            .padding(horizontal = 6.dp)
    ) {
        if (icono != null) {
            Icon(icono, contentDescription = null, tint = TintaDibujo, modifier = Modifier.size(22.dp))
            // Rayita con el color actual debajo de la punta.
            Box(Modifier.padding(top = 2.dp).width(16.dp).height(3.dp).background(colorPunta, RoundedCornerShape(2.dp)))
        } else {
            IconoBorrador(Modifier.size(22.dp))
            Spacer(Modifier.height(5.dp))
        }
        Text(texto, color = TintaDibujo, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1)
    }
}

/** Borrador dibujado (goma en diagonal, mitad rosada). */
@Composable
private fun IconoBorrador(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        rotate(-40f) {
            val ancho = w * 0.9f
            val alto = h * 0.42f
            val izq = (w - ancho) / 2f
            val arriba = (h - alto) / 2f
            drawRoundRect(Color(0xFFF48FB1), Offset(izq, arriba), Size(ancho / 2f, alto), CornerRadius(3f))
            drawRoundRect(
                TintaDibujo, Offset(izq, arriba), Size(ancho, alto), CornerRadius(3f),
                style = Stroke(1.6.dp.toPx())
            )
        }
    }
}

// ════════════════════════ Formas ════════════════════════

/** Rellenos rápidos del panel de Formas (además de "sin relleno" y la paleta completa). */
private val RELLENOS_RAPIDOS: List<Long> = listOf(
    0xFFFFFFFF, 0xFFF8B4B4, 0xFFFDE8A6, 0xFFB5E8C8, 0xFFAED4F5, 0xFFD3B8F0, 0xFF242424, 0xFFE53935
)

/** Contorno (y, si [relleno] no es null, interior) de la figura, ocupando todo el lienzo. */
internal fun DrawScope.dibujarForma(forma: FormaDiario, relleno: Color?, trazo: Color, grosor: Float) {
    val m = grosor / 2f
    val w = size.width
    val h = size.height
    val linea = Stroke(grosor, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Figuras cerradas: primero el relleno y encima el contorno.
    val pintar: (Path) -> Unit = { p ->
        if (relleno != null) drawPath(p, relleno)
        drawPath(p, trazo, style = linea)
    }
    when (forma) {
        FormaDiario.RECTANGULO -> pintar(Path().apply { addRect(Rect(m, m, w - m, h - m)) })
        FormaDiario.CIRCULO -> pintar(Path().apply { addOval(Rect(m, m, w - m, h - m)) })
        FormaDiario.TRIANGULO -> pintar(Path().apply {
            moveTo(w / 2f, m)
            lineTo(w - m, h - m)
            lineTo(m, h - m)
            close()
        })
        FormaDiario.ROMBO -> pintar(Path().apply {
            moveTo(w / 2f, m)
            lineTo(w - m, h / 2f)
            lineTo(w / 2f, h - m)
            lineTo(m, h / 2f)
            close()
        })
        FormaDiario.ESTRELLA -> pintar(Path().apply {
            val cx = w / 2f
            val cy = h / 2f
            val rx = w / 2f - m
            val ry = h / 2f - m
            for (i in 0 until 10) {
                val angulo = Math.toRadians(-90.0 + i * 36.0)
                val f = if (i % 2 == 0) 1f else 0.42f // puntas y entrantes
                val x = cx + (cos(angulo) * rx * f).toFloat()
                val y = cy + (sin(angulo) * ry * f).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        })
        FormaDiario.BURBUJA -> {
            // Cuerpo redondeado y punta abajo a la izquierda, unidos en una sola figura.
            val abajo = h * 0.78f
            val radio = min(w, abajo) * 0.2f
            val cuerpo = Path().apply { addRoundRect(RoundRect(m, m, w - m, abajo, CornerRadius(radio))) }
            val punta = Path().apply {
                moveTo(w * 0.22f, abajo - m)
                lineTo(w * 0.16f, h - m)
                lineTo(w * 0.42f, abajo - m)
                close()
            }
            pintar(Path().apply { op(cuerpo, punta, PathOperation.Union) })
        }
        FormaDiario.GLOBO -> {
            val abajo = h * 0.76f
            val cuerpo = Path().apply { addOval(Rect(m, m, w - m, abajo)) }
            val nudo = Path().apply {
                moveTo(w / 2f, abajo - m)
                lineTo(w / 2f + w * 0.06f, abajo + h * 0.04f)
                lineTo(w / 2f - w * 0.06f, abajo + h * 0.04f)
                close()
            }
            pintar(Path().apply { op(cuerpo, nudo, PathOperation.Union) })
            // Hilo ondulado (solo contorno, más fino).
            val hilo = Path().apply {
                moveTo(w / 2f, abajo + h * 0.04f)
                quadraticTo(w / 2f + w * 0.08f, abajo + h * 0.12f, w / 2f, abajo + h * 0.17f)
                quadraticTo(w / 2f - w * 0.08f, abajo + h * 0.21f, w / 2f, h - m)
            }
            drawPath(hilo, trazo, style = Stroke((grosor * 0.6f).coerceAtLeast(1f), cap = StrokeCap.Round))
        }
        FormaDiario.LINEA -> drawLine(trazo, Offset(m, h / 2f), Offset(w - m, h / 2f), grosor, StrokeCap.Round)
        FormaDiario.FLECHA -> {
            val punta = Offset(w - m, h / 2f)
            val cabeza = min(h / 2f - m, w * 0.3f).coerceAtLeast(grosor)
            drawLine(trazo, Offset(m, h / 2f), punta, grosor, StrokeCap.Round)
            drawLine(trazo, punta, Offset(punta.x - cabeza, h / 2f - cabeza), grosor, StrokeCap.Round)
            drawLine(trazo, punta, Offset(punta.x - cabeza, h / 2f + cabeza), grosor, StrokeCap.Round)
        }
    }
}

/** Una figura sobre la hoja, del alto que le toca según su proporción. */
@Composable
internal fun FiguraHoja(el: ElementoHoja, modifier: Modifier = Modifier) {
    val forma = el.forma ?: return
    val descripcion = stringResource(R.string.diario_forma_desc, stringResource(nombreForma(forma)))
    BoxWithConstraints(modifier.fillMaxWidth()) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(maxWidth * el.proporcion)
                .alpha(el.opacidad)
                .semantics { contentDescription = descripcion }
        ) {
            dibujarForma(
                forma,
                relleno = if (forma.tieneRelleno) el.relleno?.let { Color(it) } else null,
                trazo = Color(el.color),
                grosor = el.grosorTrazo.dp.toPx()
            )
        }
    }
}

internal fun nombreForma(f: FormaDiario): Int = when (f) {
    FormaDiario.RECTANGULO -> R.string.diario_forma_rectangulo
    FormaDiario.CIRCULO -> R.string.diario_forma_circulo
    FormaDiario.TRIANGULO -> R.string.diario_forma_triangulo
    FormaDiario.ESTRELLA -> R.string.diario_forma_estrella
    FormaDiario.ROMBO -> R.string.diario_forma_rombo
    FormaDiario.BURBUJA -> R.string.diario_forma_burbuja
    FormaDiario.GLOBO -> R.string.diario_forma_globo
    FormaDiario.LINEA -> R.string.diario_forma_linea
    FormaDiario.FLECHA -> R.string.diario_forma_flecha
}

/**
 * Panel de Formas. Arriba las figuras; abajo **Relleno** (sin relleno, colores rápidos y paleta
 * completa) y **Trazo** (grosor de muy fino a grueso y su propia paleta de colores).
 * - Con [actual] null (desde la barra de la hoja): tocar una figura la inserta con este estilo.
 * - Con [actual] (una forma seleccionada): tocar una figura cambia la suya y el relleno y el
 *   trazo se le aplican al instante.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HojaFormas(
    actual: FormaDiario?,
    estilo: EstiloForma,
    onElegir: (FormaDiario) -> Unit,
    onEstilo: (EstiloForma, clave: String) -> Unit,
    onPaleta: (deRelleno: Boolean) -> Unit,
    onCerrar: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        contentColor = TintaDibujo
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                stringResource(R.string.diario_formas), color = TintaDibujo, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(if (actual == null) R.string.diario_formas_ayuda_insertar else R.string.diario_formas_ayuda_cambiar),
                color = Color(0xFF8A8A86), fontSize = 13.sp
            )
            Spacer(Modifier.height(12.dp))

            // ── Figuras (vista previa con el relleno y el trazo actuales) ──
            FormaDiario.entries.chunked(5).forEach { fila ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    fila.forEach { f ->
                        val nombre = stringResource(nombreForma(f))
                        val elegida = f == actual
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (elegida) ActivoDibujo else Color.Transparent)
                                .clickable(role = Role.Button, onClickLabel = nombre) { onElegir(f) }
                                .semantics { selected = elegida }
                                .padding(vertical = 6.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(50.dp).background(Color(0xFFF3F2EE), RoundedCornerShape(10.dp))
                            ) {
                                val alto = 34.dp * f.proporcionInicial.coerceIn(0.35f, 1f)
                                val ancho = if (f.proporcionInicial > 1f) 34.dp / f.proporcionInicial else 34.dp
                                Canvas(Modifier.size(width = ancho, height = alto)) {
                                    dibujarForma(
                                        f,
                                        relleno = if (f.tieneRelleno) estilo.relleno?.let { Color(it) } else null,
                                        trazo = Color(estilo.trazo),
                                        grosor = estilo.grosor.coerceIn(1f, 4f).dp.toPx()
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(nombre, color = TintaDibujo, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                    // Completa la última fila para que las celdas no se estiren.
                    repeat(5 - fila.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(6.dp))
            }

            // ── Relleno ──
            val sinInterior = actual != null && !actual.tieneRelleno
            TituloFormas(stringResource(R.string.diario_formas_relleno))
            if (sinInterior) {
                Text(stringResource(R.string.diario_formas_sin_interior), color = Color(0xFF8A8A86), fontSize = 13.sp)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (sinInterior) 0.4f else 1f)
                    .horizontalScroll(rememberScrollState())
            ) {
                // Sin relleno: blanco con una raya roja.
                val sinRelleno = stringResource(R.string.diario_formas_sin_relleno)
                Box(
                    Modifier
                        .padding(end = 8.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(if (estilo.relleno == null) 3.dp else 1.dp, if (estilo.relleno == null) TintaDibujo else Color.Black.copy(alpha = 0.15f), CircleShape)
                        .drawWithCache {
                            onDrawBehind {
                                drawLine(Color(0xFFE53935), Offset(size.width * 0.2f, size.height * 0.8f), Offset(size.width * 0.8f, size.height * 0.2f), 2.dp.toPx())
                            }
                        }
                        .clickable(enabled = !sinInterior, role = Role.Button, onClickLabel = sinRelleno) {
                            onEstilo(estilo.copy(relleno = null), "relleno")
                        }
                        .semantics {
                            contentDescription = sinRelleno
                            selected = estilo.relleno == null
                        }
                )
                val rellenos = (RELLENOS_RAPIDOS + listOfNotNull(estilo.relleno)).distinct()
                rellenos.forEach { c ->
                    MuestraForma(c, c == estilo.relleno, habilitada = !sinInterior) { onEstilo(estilo.copy(relleno = c), "relleno") }
                }
                IconButton(onClick = { onPaleta(true) }, enabled = !sinInterior) {
                    Icon(Icons.Outlined.Palette, contentDescription = stringResource(R.string.diario_formas_paleta_relleno), tint = TintaDibujo)
                }
            }

            // ── Trazo ──
            TituloFormas(stringResource(R.string.diario_formas_trazo))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.diario_formas_grosor, "%.1f".format(estilo.grosor)),
                    color = TintaDibujo, fontSize = 13.sp, modifier = Modifier.width(96.dp)
                )
                Slider(
                    value = estilo.grosor,
                    onValueChange = { onEstilo(estilo.copy(grosor = it), "grosor") },
                    valueRange = ElementoHoja.GROSOR_TRAZO_MIN..ElementoHoja.GROSOR_TRAZO_MAX,
                    colors = SliderDefaults.colors(thumbColor = TintaDibujo, activeTrackColor = TintaDibujo),
                    modifier = Modifier.weight(1f)
                )
            }
            // Muestra del grosor elegido.
            Canvas(Modifier.fillMaxWidth().height(20.dp)) {
                val g = estilo.grosor.dp.toPx()
                drawLine(Color(estilo.trazo), Offset(g, size.height / 2f), Offset(size.width - g, size.height / 2f), g, StrokeCap.Round)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                (COLORES_RAPIDOS + estilo.trazo).distinct().forEach { c ->
                    MuestraForma(c, c == estilo.trazo) { onEstilo(estilo.copy(trazo = c), "trazo") }
                }
                IconButton(onClick = { onPaleta(false) }) {
                    Icon(Icons.Outlined.Palette, contentDescription = stringResource(R.string.diario_formas_paleta_trazo), tint = TintaDibujo)
                }
            }
        }
    }
}

@Composable
private fun TituloFormas(texto: String) {
    Spacer(Modifier.height(14.dp))
    Text(texto, color = TintaDibujo, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun MuestraForma(color: Long, elegido: Boolean, habilitada: Boolean = true, onClick: () -> Unit) {
    val hex = "#%06X".format(color and 0xFFFFFF)
    Box(
        Modifier
            .padding(end = 8.dp)
            .size(32.dp)
            .clip(CircleShape)
            .background(Color(color))
            .border(if (elegido) 3.dp else 1.dp, if (elegido) TintaDibujo else Color.Black.copy(alpha = 0.15f), CircleShape)
            .clickable(enabled = habilitada, role = Role.Button, onClickLabel = hex, onClick = onClick)
            .semantics {
                contentDescription = hex
                selected = elegido
            }
    )
}
