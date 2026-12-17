package com.example.unsuspiro

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min
import kotlin.math.roundToInt

// Plantillas de la app para las hojas de Journaling, dibujadas en código (sin imágenes, no
// pesan en el APK). Cada plantilla es un fondo decorativo + campos en fracciones de la hoja
// (x del ancho, y y alto del alto), así se ven igual en cualquier pantalla y los campos quedan
// exactamente sobre sus renglones. No usa ni cambia el tema global de la app.

// Pasteles de las plantillas.
private val Rosa = Color(0xFFF9D5DC)
private val Amarillo = Color(0xFFFFF1C1)
private val Menta = Color(0xFFD4F0E2)
private val Celeste = Color(0xFFD6E6F7)
private val Lila = Color(0xFFE6DDF5)
private val Durazno = Color(0xFFFDE2CF)
private val ColorRenglon = Color(0xFFE0DBD2)
private val TintaPlantilla = Color(0xFF2B2B2B)
private val TintaEtiqueta = Color(0xFF5E5A55)

/** Tipos de campo de una plantilla. */
internal enum class TipoCampo {
    /**
     * Uno o varios renglones para escribir, como un cuaderno: el texto baja solo al renglón
     * siguiente al llegar al borde (o con Enter) y no pasa del último.
     */
    BLOQUE,
    /** Casilla que se marca con un toque, con su renglón para escribir al lado. */
    CASILLA,
    /** Caritas de ánimo: se elige una con un toque (otro toque la quita). */
    ANIMO,
    /** Texto fijo de la plantilla (títulos y secciones). */
    ETIQUETA,
    /** Cinco estrellitas (productividad): un toque elige cuántas; otro toque en la misma las quita. */
    ESTRELLAS,
    /**
     * Marco para una foto (polaroid, postal): un toque elige una foto de la galería, que se
     * guarda en el campo como [Diario.PREFIJO_FOTO_CAMPO] + el nombre del archivo.
     */
    FOTO
}

/**
 * Un campo de la plantilla. [alto] es el de UN renglón (la distancia entre líneas); el campo
 * ocupa [lineas] renglones. [fuente], [alineacion], [grande] y [cursiva] son su formato inicial.
 * [renglon] dibuja las líneas; [tenue] las hace más suaves (poemas, cartas).
 */
internal data class CampoPlantilla(
    val id: String,
    val tipo: TipoCampo,
    val x: Float,
    val y: Float,
    val ancho: Float,
    val alto: Float,
    val lineas: Int = 1,
    @StringRes val texto: Int = 0,
    val grande: Boolean = false,
    val cursiva: Boolean = false,
    val fuente: FuenteDiario? = null,
    val alineacion: AlineacionTexto = AlineacionTexto.IZQUIERDA,
    val renglon: Boolean = true,
    val tenue: Boolean = false
)

/**
 * Un bloque de una plantilla (cajita pastel con su título y sus renglones, una lista, las nubes
 * de sueño…): se mueve y se quita entero. [campos] y [dibujo] van en fracciones de la hoja, en
 * su lugar original; [x], [y], [ancho], [alto] es la caja que lo contiene (para elegirlo con el
 * dedo y dibujar su marco).
 */
internal class BloquePlantilla(
    val id: String,
    val x: Float,
    val y: Float,
    val ancho: Float,
    val alto: Float,
    val campos: List<CampoPlantilla>,
    val dibujo: DrawScope.() -> Unit
) {
    /** El bloque corrido [dx], [dy] (fracciones de la hoja): campos, dibujo y caja. */
    fun corrido(dx: Float, dy: Float): BloquePlantilla =
        if (dx == 0f && dy == 0f) this
        else BloquePlantilla(
            id, x + dx, y + dy, ancho, alto,
            campos.map { it.copy(x = it.x + dx, y = it.y + dy) }
        ) { translate(dx * size.width, dy * size.height) { dibujo() } }

    fun contiene(fx: Float, fy: Float): Boolean = fx in x..(x + ancho) && fy in y..(y + alto)
}

/**
 * Una plantilla: lo [fijo] (papel, anillos, márgenes: no se mueve) y sus [bloques], dibujados
 * sobre el tamaño de la hoja.
 */
internal class DisenoPlantilla(val bloques: List<BloquePlantilla>, val fijo: DrawScope.() -> Unit = {}) {
    /** Los bloques como quedaron en la hoja: sin los quitados y con los movidos en su lugar nuevo. */
    fun colocado(ajustes: Map<String, AjusteBloque>): List<BloquePlantilla> =
        if (ajustes.isEmpty()) bloques
        else bloques.mapNotNull { b ->
            val a = ajustes[b.id] ?: return@mapNotNull b
            if (a.quitado) null else b.corrido(a.dx, a.dy)
        }
}

/** Arma los bloques de una plantilla. */
private class Armador {
    val bloques = mutableListOf<BloquePlantilla>()

    /**
     * Agrega un bloque con sus [campos] y su [dibujo]. Su caja es la de [caja] (x, y, ancho, alto;
     * p. ej. la cajita pastel) unida a la de sus campos.
     */
    fun bloque(id: String, campos: List<CampoPlantilla>, caja: FloatArray? = null, dibujo: DrawScope.() -> Unit = {}) {
        var x0 = caja?.get(0) ?: Float.MAX_VALUE
        var y0 = caja?.get(1) ?: Float.MAX_VALUE
        var x1 = caja?.let { it[0] + it[2] } ?: -Float.MAX_VALUE
        var y1 = caja?.let { it[1] + it[3] } ?: -Float.MAX_VALUE
        campos.forEach { c ->
            x0 = min(x0, c.x); y0 = min(y0, c.y)
            x1 = maxOf(x1, c.x + c.ancho); y1 = maxOf(y1, c.y + c.alto * c.lineas)
        }
        if (x0 > x1) return // bloque vacío
        bloques += BloquePlantilla(id, x0, y0, x1 - x0, y1 - y0, campos, dibujo)
    }
}

private fun diseno(fijo: DrawScope.() -> Unit = {}, armar: Armador.() -> Unit): DisenoPlantilla =
    DisenoPlantilla(Armador().apply(armar).bloques, fijo)

private fun rect(x: Float, y: Float, ancho: Float, alto: Float) = floatArrayOf(x, y, ancho, alto)

private fun renglones(
    id: String, x: Float, y: Float, ancho: Float, paso: Float, n: Int,
    fuente: FuenteDiario? = null, tenue: Boolean = false
) = listOf(CampoPlantilla(id, TipoCampo.BLOQUE, x, y, ancho, paso, lineas = n, fuente = fuente, tenue = tenue))

private fun linea(
    id: String, x: Float, y: Float, ancho: Float, alto: Float, grande: Boolean = false,
    fuente: FuenteDiario? = null, alineacion: AlineacionTexto = AlineacionTexto.IZQUIERDA,
    renglon: Boolean = true, cursiva: Boolean = false, tenue: Boolean = false
) = CampoPlantilla(
    id, TipoCampo.BLOQUE, x, y, ancho, alto, 1, grande = grande, cursiva = cursiva, fuente = fuente,
    alineacion = alineacion, renglon = renglon, tenue = tenue
)

private fun casillas(prefijo: String, x: Float, y: Float, ancho: Float, paso: Float, n: Int) =
    (0 until n).map { CampoPlantilla("${prefijo}_$it", TipoCampo.CASILLA, x, y + it * paso, ancho, paso) }

private fun etiqueta(id: String, @StringRes texto: Int, x: Float, y: Float, ancho: Float, alto: Float = 0.035f, grande: Boolean = false) =
    CampoPlantilla(id, TipoCampo.ETIQUETA, x, y, ancho, alto, texto = texto, grande = grande)

private fun animo(id: String, x: Float, y: Float, ancho: Float, alto: Float) =
    CampoPlantilla(id, TipoCampo.ANIMO, x, y, ancho, alto)

private fun estrellas(id: String, x: Float, y: Float, ancho: Float, alto: Float) =
    CampoPlantilla(id, TipoCampo.ESTRELLAS, x, y, ancho, alto)

private fun foto(id: String, x: Float, y: Float, ancho: Float, alto: Float) =
    CampoPlantilla(id, TipoCampo.FOTO, x, y, ancho, alto)

/** Rectángulo redondeado en fracciones de la hoja. */
private fun DrawScope.caja(color: Color, x: Float, y: Float, ancho: Float, alto: Float, radio: Float = 0.03f) {
    drawRoundRect(
        color,
        Offset(x * size.width, y * size.height),
        Size(ancho * size.width, alto * size.height),
        CornerRadius(radio * size.minDimension)
    )
}

/** Puntitos decorativos (encabezados). */
private fun DrawScope.chispas(color: Color, xs: List<Float>, y: Float) {
    xs.forEachIndexed { i, x ->
        drawCircle(color, size.minDimension * (if (i % 2 == 0) 0.012f else 0.008f), Offset(x * size.width, y * size.height))
    }
}

/** Rombito decorativo centrado en [cx], [cy] (fracciones). */
private fun DrawScope.rombito(color: Color, cx: Float, cy: Float) {
    val r = size.minDimension * 0.012f
    val c = Offset(cx * size.width, cy * size.height)
    drawPath(Path().apply {
        moveTo(c.x, c.y - r); lineTo(c.x + r, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r, c.y); close()
    }, color)
}

/** Cinta adhesiva decorativa centrada en [cx], [cy] (fracciones). */
private fun DrawScope.cinta(cx: Float, cy: Float, giro: Float) {
    val w = size.minDimension * 0.14f
    val h = size.minDimension * 0.045f
    val centro = Offset(cx * size.width, cy * size.height)
    rotate(giro, centro) {
        drawRect(Color.White.copy(alpha = 0.65f), Offset(centro.x - w / 2f, centro.y - h / 2f), Size(w, h))
        drawRect(Color(0x22000000), Offset(centro.x - w / 2f, centro.y - h / 2f), Size(w, h), style = Stroke(1f))
    }
}

/** Nube (horas de sueño) que ocupa la caja x, y, ancho, alto (fracciones), con contorno suave. */
private fun DrawScope.nube(x: Float, y: Float, ancho: Float, alto: Float) {
    val w = ancho * size.width
    val h = alto * size.height
    val o = Offset(x * size.width, y * size.height)
    val forma = Path().apply {
        addOval(androidx.compose.ui.geometry.Rect(o.x, o.y + h * 0.35f, o.x + w * 0.45f, o.y + h))
        addOval(androidx.compose.ui.geometry.Rect(o.x + w * 0.2f, o.y, o.x + w * 0.7f, o.y + h * 0.8f))
        addOval(androidx.compose.ui.geometry.Rect(o.x + w * 0.5f, o.y + h * 0.25f, o.x + w, o.y + h))
        addRoundRect(androidx.compose.ui.geometry.RoundRect(o.x + w * 0.15f, o.y + h * 0.5f, o.x + w * 0.85f, o.y + h, h * 0.25f, h * 0.25f))
    }
    drawPath(forma, Color.White)
    drawPath(forma, Color(0xFF9C968E), style = Stroke((size.minDimension * 0.004f).coerceAtLeast(1f)))
}

/** Lunita junto a "Horas de sueño". */
private fun DrawScope.lunita(cx: Float, cy: Float) {
    val r = size.minDimension * 0.018f
    val c = Offset(cx * size.width, cy * size.height)
    val luna = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    val sombra = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(c.x + r * 0.5f, c.y - r * 0.3f), r * 0.9f)) }
    drawPath(Path().apply { op(luna, sombra, PathOperation.Difference) }, Color(0xFFF2C94C))
}

/** Puntito de viñeta a la izquierda de cada renglón de [n] renglones (listas de tareas). */
private fun DrawScope.vinetas(x: Float, y: Float, paso: Float, n: Int) {
    for (k in 0 until n) {
        drawCircle(Celeste, size.minDimension * 0.011f, Offset(x * size.width, (y + paso * (k + 0.72f)) * size.height))
    }
}

/** Estrella de 5 puntas centrada en [c], de radio [r]. */
private fun estrellaCamino(c: Offset, r: Float): Path = Path().apply {
    for (k in 0 until 10) {
        val radio = if (k % 2 == 0) r else r * 0.45f
        val a = (-90f + k * 36f) * kotlin.math.PI.toFloat() / 180f
        val p = Offset(c.x + kotlin.math.cos(a) * radio, c.y + kotlin.math.sin(a) * radio)
        if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

private val PapelCuaderno = Color(0xFFFCF8F0)
private val TapaCuaderno = Color(0xFFD9CCE6)

/**
 * Cuaderno con anillos: tapa lila detrás, papel crema y anillos metálicos en el borde de arriba
 * (con sus agujeros). Se mide con el lado corto de la hoja, así se ve igual en vertical y en
 * horizontal. Es la parte fija de las plantillas de cuaderno.
 */
private fun DrawScope.cuadernoAnillos() {
    val u = size.minDimension
    val r = u * 0.028f
    val arribaPapel = r * 2.3f
    drawRect(TapaCuaderno)
    drawRoundRect(
        PapelCuaderno, Offset(u * 0.012f, arribaPapel), Size(size.width - u * 0.012f, size.height - arribaPapel),
        CornerRadius(u * 0.01f)
    )
    val n = (size.width / (r * 3.6f)).toInt().coerceAtLeast(4)
    val paso = size.width / n
    val grosor = r * 0.42f
    for (k in 0 until n) {
        val x = paso * (k + 0.5f)
        val agujero = Offset(x, arribaPapel + r * 1.05f)
        drawOval(Color(0xFF6F6A75), Offset(agujero.x - r * 0.32f, agujero.y - r * 0.24f), Size(r * 0.64f, r * 0.48f))
        // Anillo: una "C" que sale del agujero, pasa por encima del borde y vuelve.
        val ovalo = androidx.compose.ui.geometry.Rect(x - r * 0.75f, arribaPapel - r * 1.7f, x + r * 0.75f, agujero.y)
        drawArc(Color(0xFF85808A), 80f, 280f, false, ovalo.topLeft, ovalo.size, style = Stroke(grosor, cap = StrokeCap.Round))
        drawArc(Color(0xFFE4E1E8), 150f, 110f, false, ovalo.topLeft, ovalo.size, style = Stroke(grosor * 0.3f, cap = StrokeCap.Round))
    }
}

/** Encabezado centrado de las plantillas de cuaderno (título grande). */
private fun Armador.tituloCuaderno(@StringRes texto: Int, y: Float, alto: Float) {
    bloque("titulo", listOf(etiqueta("t", texto, 0.25f, y, 0.5f, alto, grande = true)))
}

/** Cajita pastel con su título y sus renglones (o casillas). */
private fun Armador.cajita(
    id: String, @StringRes titulo: Int, color: Color, x: Float, y: Float, ancho: Float, alto: Float,
    tituloAlto: Float, paso: Float, n: Int, casillasEn: Boolean = false, conCinta: Boolean = false, tenue: Boolean = true
) {
    val margen = ancho * 0.06f
    val inicio = y + tituloAlto * 1.25f
    bloque(
        id,
        listOf(etiqueta("e_$id", titulo, x + margen, y + tituloAlto * 0.2f, ancho - 2 * margen, tituloAlto)) +
            if (casillasEn) casillas(id, x + margen, inicio, ancho - 2 * margen, paso, n)
            else renglones(id, x + margen, inicio, ancho - 2 * margen, paso, n, tenue = tenue),
        caja = rect(x, y, ancho, alto)
    ) {
        caja(color, x, y, ancho, alto, 0.02f)
        if (conCinta) cinta(x + ancho * 0.85f, y + 0.005f, 35f)
    }
}

/**
 * Título y tres nubes de horas de sueño, cada una con su renglón para escribir. Con [fondo], una
 * cajita de ese color detrás (caja [cajaFondo]).
 */
private fun Armador.sueno(
    x: Float, y: Float, ancho: Float, tituloAlto: Float, altoNube: Float,
    fondo: Color? = null, cajaFondo: FloatArray? = null
) {
    val anchoNube = ancho / 3.4f
    val yNube = y + tituloAlto * 1.3f
    val campos = listOf(etiqueta("e_sueno", R.string.diario_pl_sueno, x, y, ancho * 0.8f, tituloAlto)) +
        (0 until 3).map { k ->
            val nx = x + k * (anchoNube * 1.15f)
            linea("sueno_$k", nx + anchoNube * 0.15f, yNube + altoNube * 0.4f, anchoNube * 0.7f, altoNube * 0.5f,
                alineacion = AlineacionTexto.CENTRO, renglon = false)
        }
    bloque("sueno", campos, caja = cajaFondo ?: rect(x, y, ancho, yNube + altoNube - y)) {
        if (fondo != null && cajaFondo != null) caja(fondo, cajaFondo[0], cajaFondo[1], cajaFondo[2], cajaFondo[3], 0.02f)
        lunita(x + ancho * 0.86f, y + tituloAlto * 0.5f)
        for (k in 0 until 3) nube(x + k * (anchoNube * 1.15f), yNube, anchoNube, altoNube)
    }
}

/** Título y cinco estrellitas de productividad. Con [fondo], una cajita detrás (caja [cajaFondo]). */
private fun Armador.productividad(
    x: Float, y: Float, ancho: Float, tituloAlto: Float, altoEstrellas: Float,
    fondo: Color? = null, cajaFondo: FloatArray? = null
) {
    bloque(
        "productividad",
        listOf(
            etiqueta("e_productividad", R.string.diario_pl_productividad, x, y, ancho, tituloAlto),
            estrellas("productividad", x, y + tituloAlto * 1.2f, ancho, altoEstrellas)
        ),
        caja = cajaFondo
    ) { if (fondo != null && cajaFondo != null) caja(fondo, cajaFondo[0], cajaFondo[1], cajaFondo[2], cajaFondo[3], 0.02f) }
}

/** Ánimo en una cajita: título y las caritas. */
private fun Armador.animoCaja(color: Color, x: Float, y: Float, ancho: Float, alto: Float, tituloAlto: Float) {
    bloque(
        "animo",
        listOf(
            etiqueta("e_animo", R.string.diario_pl_mi_animo, x + ancho * 0.05f, y + tituloAlto * 0.2f, ancho * 0.9f, tituloAlto),
            animo("animo", x + ancho * 0.04f, y + tituloAlto * 1.3f, ancho * 0.92f, alto - tituloAlto * 1.5f)
        ),
        caja = rect(x, y, ancho, alto)
    ) { caja(color, x, y, ancho, alto, 0.02f) }
}

/** Lista de tareas con viñetas. */
private fun Armador.listaTareas(x: Float, y: Float, ancho: Float, tituloAlto: Float, paso: Float, n: Int) {
    val inicio = y + tituloAlto * 1.2f
    val sangria = ancho * 0.1f
    bloque(
        "tareas",
        listOf(etiqueta("e_tareas", R.string.diario_pl_tareas, x, y, ancho, tituloAlto)) +
            renglones("tareas", x + sangria, inicio, ancho - sangria, paso, n)
    ) { vinetas(x + sangria * 0.4f, inicio, paso, n) }
}

/** Fecha en una cajita: "Fecha:" y su renglón (se llena con la fecha de hoy). */
private fun Armador.fechaCaja(color: Color, x: Float, y: Float, ancho: Float, alto: Float) {
    bloque(
        "fecha",
        listOf(
            etiqueta("e_fecha", R.string.diario_pl_fecha, x + ancho * 0.05f, y + alto * 0.2f, ancho * 0.3f, alto * 0.6f),
            linea(Diario.CAMPO_FECHA, x + ancho * 0.36f, y + alto * 0.12f, ancho * 0.6f, alto * 0.76f, renglon = false)
        ),
        caja = rect(x, y, ancho, alto)
    ) { caja(color, x, y, ancho, alto, 0.02f) }
}

// ───── Metas del año: piezas ─────

/**
 * Meta tachable: casilla que se marca con un toque (su texto queda tachado y más suave) y su
 * renglón para escribir, centrado y sin línea (va sobre un escalón o una cajita).
 */
private fun meta(id: String, x: Float, y: Float, ancho: Float, alto: Float, alineacion: AlineacionTexto = AlineacionTexto.CENTRO) =
    CampoPlantilla(id, TipoCampo.CASILLA, x, y, ancho, alto, alineacion = alineacion, renglon = false)

private val CieloCalido = Color(0xFFF8EBD6)
private val SolCalido = Color(0xFFF6C65B)
private val HuellaEscalon = Color(0xFFF2E9DB)
private val FrenteEscalon = Color(0xFFE6D9C5)
private val BordeEscalon = Color(0xFFB7A68C)
private val MuroEscalera = Color(0xFFE9DECE)
private val HojaVerde = Color(0xFF9DB98A)

/** Sol con rayos alternados, centrado en [cx], [cy]; [r] es el radio en fracción del ancho. */
private fun DrawScope.sol(cx: Float, cy: Float, r: Float) {
    val c = Offset(cx * size.width, cy * size.height)
    val radio = r * size.width
    for (k in 0 until 18) {
        val a = (k * 20f) * kotlin.math.PI.toFloat() / 180f
        val largo = radio * (if (k % 2 == 0) 1.9f else 1.5f)
        val dir = Offset(kotlin.math.cos(a), kotlin.math.sin(a))
        drawLine(
            SolCalido.copy(alpha = 0.75f), c + dir * (radio * 1.18f), c + dir * largo,
            (size.minDimension * 0.006f).coerceAtLeast(1.5f), cap = StrokeCap.Round
        )
    }
    drawCircle(SolCalido.copy(alpha = 0.25f), radio * 1.12f, c)
    drawCircle(SolCalido, radio, c)
}

/** Pajarito lejano (dos arcos), centrado en [cx], [cy]. */
private fun DrawScope.pajaro(cx: Float, cy: Float) {
    val w = size.minDimension * 0.028f
    val c = Offset(cx * size.width, cy * size.height)
    drawPath(Path().apply {
        moveTo(c.x - w, c.y)
        quadraticTo(c.x - w * 0.5f, c.y - w * 0.55f, c.x, c.y)
        quadraticTo(c.x + w * 0.5f, c.y - w * 0.55f, c.x + w, c.y)
    }, TintaEtiqueta.copy(alpha = 0.7f), style = Stroke(size.minDimension * 0.004f, cap = StrokeCap.Round))
}

/** Matita con hojas y florcitas, apoyada en [cx], [cy] (abajo a los lados de la escalera). */
private fun DrawScope.matita(cx: Float, cy: Float, flor: Color) {
    val u = size.minDimension
    val base = Offset(cx * size.width, cy * size.height)
    for (k in -2..2) {
        rotate(k * 22f, base) {
            drawOval(HojaVerde, Offset(base.x - u * 0.018f, base.y - u * 0.11f), Size(u * 0.036f, u * 0.1f))
        }
    }
    listOf(-0.05f to -0.1f, 0.04f to -0.12f, 0f to -0.15f).forEach { (dx, dy) ->
        val c = Offset(base.x + dx * u, base.y + dy * u)
        for (k in 0 until 5) {
            val a = k * 72f * kotlin.math.PI.toFloat() / 180f
            drawCircle(flor, u * 0.011f, c + Offset(kotlin.math.cos(a), kotlin.math.sin(a)) * (u * 0.011f))
        }
        drawCircle(Amarillo, u * 0.007f, c)
    }
}

/** Escalones de la escalera, de abajo hacia arriba: (arriba, abajo, medio ancho arriba, medio ancho abajo). */
private val ESCALONES: List<FloatArray> = run {
    val n = 8
    val alto0 = 0.105f
    val razon = 0.88f
    val abajo0 = 0.965f
    val altos = (0 until n).map { alto0 * Math.pow(razon.toDouble(), it.toDouble()).toFloat() }
    val cima = abajo0 - altos.sum()
    // Perspectiva: el medio ancho va de 0.45 (abajo) a 0.15 (en la cima).
    fun medio(y: Float) = 0.15f + 0.3f * (y - cima) / (abajo0 - cima)
    var abajo = abajo0
    altos.map { h ->
        val arriba = abajo - h
        floatArrayOf(arriba, abajo, medio(arriba), medio(abajo)).also { abajo = arriba }
    }
}

/** Parte de la huella (lo pisado) en cada escalón; el resto es el frente, donde va la meta. */
private const val HUELLA = 0.3f

/** Un escalón (huella en perspectiva y frente), con sus bordes. */
private fun DrawScope.escalon(e: FloatArray) {
    val (arriba, abajo, mArriba, mAbajo) = e.toList()
    val w = size.width
    val h = size.height
    val yHuella = arriba + (abajo - arriba) * HUELLA
    val huella = Path().apply {
        moveTo((0.5f - mArriba) * w, arriba * h); lineTo((0.5f + mArriba) * w, arriba * h)
        lineTo((0.5f + mAbajo) * w, yHuella * h); lineTo((0.5f - mAbajo) * w, yHuella * h); close()
    }
    drawPath(huella, HuellaEscalon)
    drawRect(FrenteEscalon, Offset((0.5f - mAbajo) * w, yHuella * h), Size(2 * mAbajo * w, (abajo - yHuella) * h))
    val g = (size.minDimension * 0.0035f).coerceAtLeast(1f)
    drawPath(huella, BordeEscalon.copy(alpha = 0.5f), style = Stroke(g))
    drawLine(BordeEscalon, Offset((0.5f - mAbajo) * w, yHuella * h), Offset((0.5f + mAbajo) * w, yHuella * h), g * 1.4f)
    drawLine(BordeEscalon.copy(alpha = 0.6f), Offset((0.5f - mAbajo) * w, abajo * h), Offset((0.5f + mAbajo) * w, abajo * h), g)
}

/** Cielo cálido, nubes, pajaritos, destellos, muros y matitas de la escalera (parte fija). */
private fun DrawScope.paisajeEscalera() {
    drawRect(CieloCalido)
    nube(0.05f, 0.15f, 0.24f, 0.045f)
    nube(0.7f, 0.13f, 0.26f, 0.05f)
    pajaro(0.3f, 0.22f); pajaro(0.36f, 0.205f); pajaro(0.74f, 0.235f)
    listOf(0.12f to 0.26f, 0.88f to 0.27f, 0.62f to 0.2f, 0.22f to 0.31f).forEach { (x, y) -> rombito(SolCalido, x, y) }
    // Muros a los lados, siguiendo la perspectiva de la escalera.
    val cima = ESCALONES.last()[0]
    val w = size.width
    val h = size.height
    for (lado in listOf(-1f, 1f)) {
        val muro = Path().apply {
            moveTo((0.5f + lado * 0.45f) * w, 1f * h)
            lineTo((0.5f + lado * 0.15f) * w, cima * h)
            lineTo((0.5f + lado * 0.175f) * w, (cima - 0.012f) * h)
            lineTo((0.5f + lado * 0.53f) * w, (1f - 0.03f) * h)
            lineTo((0.5f + lado * 0.53f) * w, 1f * h)
            close()
        }
        drawPath(muro, MuroEscalera)
        drawPath(muro, BordeEscalon.copy(alpha = 0.5f), style = Stroke((size.minDimension * 0.0035f).coerceAtLeast(1f)))
    }
    matita(0.04f, 0.99f, Rosa.copy(alpha = 1f))
    matita(0.96f, 0.985f, Durazno)
}

/** Bandera de un hito del sendero, con su mástil apoyado en [cx], [cy]. */
private fun DrawScope.bandera(cx: Float, cy: Float, color: Color) {
    val u = size.minDimension
    val base = Offset(cx * size.width, cy * size.height)
    drawCircle(color.copy(alpha = 0.55f), u * 0.035f, base)
    drawCircle(Color.White, u * 0.022f, base)
    val tope = base - Offset(0f, u * 0.11f)
    drawLine(TintaEtiqueta, base, tope, u * 0.006f, cap = StrokeCap.Round)
    drawPath(Path().apply {
        moveTo(tope.x, tope.y); lineTo(tope.x + u * 0.07f, tope.y + u * 0.022f); lineTo(tope.x, tope.y + u * 0.045f); close()
    }, color)
}

/** Centros de los seis hitos del sendero (zigzag suave en la columna izquierda). */
private val HITOS: List<Offset> = (0 until 6).map { k -> Offset(if (k % 2 == 0) 0.11f else 0.19f, 0.215f + k * 0.112f) }

/** Sendero punteado que une el inicio, los hitos y la gran meta (parte fija). */
private fun DrawScope.sendero() {
    drawRect(Color(0xFFF6F3EA))
    val puntos = listOf(Offset(0.15f, 0.13f)) + HITOS + Offset(0.14f, 0.915f)
    val camino = Path().apply {
        puntos.forEachIndexed { k, p ->
            val q = Offset(p.x * size.width, p.y * size.height)
            if (k == 0) moveTo(q.x, q.y)
            else {
                val a = puntos[k - 1]
                val medioY = (a.y + p.y) / 2f * size.height
                cubicTo(a.x * size.width, medioY, q.x, medioY, q.x, q.y)
            }
        }
    }
    drawPath(
        camino, Color(0xFFCDBB9E),
        style = Stroke(
            size.minDimension * 0.012f, cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(size.minDimension * 0.025f, size.minDimension * 0.02f))
        )
    )
}

/** Plantillas de cada orientación, en el orden del catálogo. */

// ───── Viajes: piezas ─────

private val Kraft = Color(0xFFF3E7D3)
private val TintaViaje = Color(0xFF3B4A6B)
private val AzulViaje = Color(0xFFBFD8EC)
private val CoralViaje = Color(0xFFF4A99B)
private val VerdeViaje = Color(0xFFCFE3C3)
private val GrisFoto = Color(0xFFE9E5DF)

/** Marco polaroid (blanco, con sombra suave) y el hueco gris de la foto. */
private fun DrawScope.polaroid(x: Float, y: Float, ancho: Float, alto: Float, foto: FloatArray) {
    val w = size.width
    val h = size.height
    drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(x * w + 3f, y * h + 5f), Size(ancho * w, alto * h), CornerRadius(4f))
    drawRoundRect(Color.White, Offset(x * w, y * h), Size(ancho * w, alto * h), CornerRadius(4f))
    drawRect(GrisFoto, Offset(foto[0] * w, foto[1] * h), Size(foto[2] * w, foto[3] * h))
}

/** Papel con bordes rasgados arriba y abajo (notas tipo scrapbook). */
private fun DrawScope.papelRasgado(color: Color, x: Float, y: Float, ancho: Float, alto: Float, semilla: Int = 1) {
    val w = size.width
    val h = size.height
    val x0 = x * w
    val x1 = (x + ancho) * w
    val y0 = y * h
    val y1 = (y + alto) * h
    val dientes = 18
    val paso = (x1 - x0) / dientes
    val salto = h * 0.006f
    val azar = java.util.Random(semilla.toLong())
    val camino = Path().apply {
        moveTo(x0, y0)
        for (k in 1..dientes) lineTo(x0 + k * paso, y0 + (azar.nextFloat() - 0.3f) * salto)
        lineTo(x1, y1)
        for (k in dientes - 1 downTo 0) lineTo(x0 + k * paso, y1 + (azar.nextFloat() - 0.7f) * salto)
        close()
    }
    translate(2f, 4f) { drawPath(camino, Color.Black.copy(alpha = 0.06f)) }
    drawPath(camino, color)
}

/** Avioncito de papel con su estela punteada (de [desde] hasta el avión). */
private fun DrawScope.avion(cx: Float, cy: Float, lado: Float, desde: Offset? = null) {
    val w = size.width
    val h = size.height
    val c = Offset(cx * w, cy * h)
    val s = lado * w
    desde?.let { d ->
        drawLine(
            TintaViaje.copy(alpha = 0.4f), Offset(d.x * w, d.y * h), Offset(c.x - s * 0.5f, c.y + s * 0.15f), 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)), cap = StrokeCap.Round
        )
    }
    val ala = Path().apply {
        moveTo(c.x + s * 0.5f, c.y - s * 0.2f)
        lineTo(c.x - s * 0.5f, c.y)
        lineTo(c.x - s * 0.1f, c.y + s * 0.08f)
        close()
    }
    val cola = Path().apply {
        moveTo(c.x + s * 0.5f, c.y - s * 0.2f)
        lineTo(c.x - s * 0.1f, c.y + s * 0.08f)
        lineTo(c.x - s * 0.02f, c.y + s * 0.3f)
        close()
    }
    drawPath(ala, Color.White)
    drawPath(cola, Color(0xFFDCE6F2))
    drawPath(ala, TintaViaje, style = Stroke(1.6f, join = StrokeJoin.Round))
    drawPath(cola, TintaViaje, style = Stroke(1.6f, join = StrokeJoin.Round))
}

/** Pasaporte azul con su globito dorado. */
private fun DrawScope.pasaporte(cx: Float, cy: Float, ancho: Float) {
    val w = size.width
    val s = ancho * w
    val c = Offset(cx * w, cy * size.height)
    rotate(-12f, c) {
        drawRoundRect(Color(0xFF2F4F7F), Offset(c.x - s / 2f, c.y - s * 0.7f), Size(s, s * 1.4f), CornerRadius(s * 0.08f))
        val oro = Color(0xFFE8C46A)
        drawCircle(oro, s * 0.24f, Offset(c.x, c.y - s * 0.1f), style = Stroke(s * 0.04f))
        drawLine(oro, Offset(c.x - s * 0.24f, c.y - s * 0.1f), Offset(c.x + s * 0.24f, c.y - s * 0.1f), s * 0.03f)
        drawOval(oro, Offset(c.x - s * 0.11f, c.y - s * 0.34f), Size(s * 0.22f, s * 0.48f), style = Stroke(s * 0.03f))
        drawRoundRect(oro, Offset(c.x - s * 0.25f, c.y + s * 0.3f), Size(s * 0.5f, s * 0.05f), CornerRadius(s * 0.02f))
    }
}

/** Brújula: aro, marcas y aguja roja y azul. */
private fun DrawScope.brujula(cx: Float, cy: Float, radio: Float) {
    val c = Offset(cx * size.width, cy * size.height)
    val r = radio * size.width
    drawCircle(Color(0xFFF7EFE1), r, c)
    drawCircle(Color(0xFFB08D57), r, c, style = Stroke(r * 0.12f))
    for (k in 0 until 4) rotate(k * 90f, c) { drawLine(Color(0xFFB08D57), Offset(c.x, c.y - r * 0.82f), Offset(c.x, c.y - r * 0.62f), r * 0.07f) }
    rotate(30f, c) {
        drawPath(Path().apply { moveTo(c.x, c.y - r * 0.6f); lineTo(c.x + r * 0.15f, c.y); lineTo(c.x - r * 0.15f, c.y); close() }, Color(0xFFE5675A))
        drawPath(Path().apply { moveTo(c.x, c.y + r * 0.6f); lineTo(c.x + r * 0.15f, c.y); lineTo(c.x - r * 0.15f, c.y); close() }, TintaViaje)
    }
    drawCircle(Color.White, r * 0.08f, c)
}

/** Globo aerostático con franjas y su canasta. */
private fun DrawScope.globo(cx: Float, cy: Float, radio: Float) {
    val c = Offset(cx * size.width, cy * size.height)
    val r = radio * size.width
    val colores = listOf(CoralViaje, Color(0xFFFFE08A), AzulViaje)
    // Tres franjas verticales (de afuera hacia adentro).
    for (k in 0 until 3) {
        val ancho = r * (1f - k * 0.33f)
        drawOval(colores[k], Offset(c.x - ancho, c.y - r), Size(ancho * 2f, r * 2.1f))
    }
    drawOval(TintaViaje.copy(alpha = 0.5f), Offset(c.x - r, c.y - r), Size(r * 2f, r * 2.1f), style = Stroke(1.5f))
    val abajo = c.y + r * 1.05f
    drawLine(TintaViaje.copy(alpha = 0.6f), Offset(c.x - r * 0.5f, abajo), Offset(c.x - r * 0.22f, abajo + r * 0.5f), 1.5f)
    drawLine(TintaViaje.copy(alpha = 0.6f), Offset(c.x + r * 0.5f, abajo), Offset(c.x + r * 0.22f, abajo + r * 0.5f), 1.5f)
    drawRoundRect(Color(0xFFB08D57), Offset(c.x - r * 0.25f, abajo + r * 0.5f), Size(r * 0.5f, r * 0.35f), CornerRadius(r * 0.06f))
}

/** Maleta con asa, correas y etiqueta. */
private fun DrawScope.maleta(cx: Float, cy: Float, ancho: Float) {
    val w = size.width
    val s = ancho * w
    val c = Offset(cx * w, cy * size.height)
    drawRoundRect(TintaViaje, Offset(c.x - s * 0.18f, c.y - s * 0.52f), Size(s * 0.36f, s * 0.2f), CornerRadius(s * 0.06f), style = Stroke(s * 0.06f))
    drawRoundRect(CoralViaje, Offset(c.x - s / 2f, c.y - s * 0.36f), Size(s, s * 0.72f), CornerRadius(s * 0.1f))
    drawRoundRect(TintaViaje, Offset(c.x - s / 2f, c.y - s * 0.36f), Size(s, s * 0.72f), CornerRadius(s * 0.1f), style = Stroke(s * 0.04f))
    for (k in listOf(-0.25f, 0.25f)) drawLine(Color(0xFF8C5A3C), Offset(c.x + s * k, c.y - s * 0.36f), Offset(c.x + s * k, c.y + s * 0.36f), s * 0.07f)
    drawRoundRect(Color(0xFFFFF4D6), Offset(c.x + s * 0.32f, c.y - s * 0.1f), Size(s * 0.26f, s * 0.18f), CornerRadius(s * 0.03f))
}

/** Sello de correo con borde dentado y una montañita con sol. */
private fun DrawScope.sello(x: Float, y: Float, ancho: Float, alto: Float) {
    val w = size.width
    val h = size.height
    val r = Size(ancho * w, alto * h)
    val o = Offset(x * w, y * h)
    drawRect(Color.White, o, r)
    val diente = r.width / 10f
    for (k in 0..10) {
        drawCircle(Kraft, diente * 0.32f, Offset(o.x + k * diente, o.y))
        drawCircle(Kraft, diente * 0.32f, Offset(o.x + k * diente, o.y + r.height))
    }
    val adentro = Offset(o.x + r.width * 0.1f, o.y + r.height * 0.1f)
    val tam = Size(r.width * 0.8f, r.height * 0.8f)
    drawRect(AzulViaje, adentro, tam)
    drawCircle(Color(0xFFFFD66B), tam.width * 0.12f, Offset(adentro.x + tam.width * 0.72f, adentro.y + tam.height * 0.3f))
    drawPath(
        Path().apply {
            moveTo(adentro.x, adentro.y + tam.height)
            lineTo(adentro.x + tam.width * 0.35f, adentro.y + tam.height * 0.4f)
            lineTo(adentro.x + tam.width * 0.6f, adentro.y + tam.height * 0.75f)
            lineTo(adentro.x + tam.width * 0.75f, adentro.y + tam.height * 0.55f)
            lineTo(adentro.x + tam.width, adentro.y + tam.height)
            close()
        },
        Color(0xFF8DB596)
    )
    // Matasellos: ondas encima, un poco corridas.
    val onda = Color(0xFF5E5A55).copy(alpha = 0.45f)
    for (k in 0 until 3) {
        val yy = o.y + r.height * (0.3f + k * 0.18f)
        val camino = Path().apply {
            moveTo(o.x - r.width * 0.55f, yy)
            var px = o.x - r.width * 0.55f
            var arriba = true
            while (px < o.x + r.width * 0.3f) {
                quadraticTo(px + r.width * 0.08f, yy + if (arriba) -r.height * 0.06f else r.height * 0.06f, px + r.width * 0.16f, yy)
                px += r.width * 0.16f
                arriba = !arriba
            }
        }
        drawPath(camino, onda, style = Stroke(1.6f))
    }
    drawCircle(onda, r.width * 0.32f, Offset(o.x - r.width * 0.2f, o.y + r.height * 0.5f), style = Stroke(1.6f))
}

/** Pin de mapa (gota con un punto blanco). */
private fun DrawScope.pin(cx: Float, cy: Float, radio: Float, color: Color) {
    val c = Offset(cx * size.width, cy * size.height)
    val r = radio * size.width
    drawPath(
        Path().apply {
            moveTo(c.x, c.y + r * 2.1f)
            lineTo(c.x - r * 0.85f, c.y + r * 0.5f)
            lineTo(c.x + r * 0.85f, c.y + r * 0.5f)
            close()
        },
        color
    )
    drawCircle(color, r, c)
    drawCircle(Color.White, r * 0.4f, c)
}

/** Monedita (gastos). */
private fun DrawScope.moneda(cx: Float, cy: Float, radio: Float) {
    val c = Offset(cx * size.width, cy * size.height)
    val r = radio * size.width
    drawCircle(Color(0xFFFFD66B), r, c)
    drawCircle(Color(0xFFE5A92E), r, c, style = Stroke(r * 0.15f))
    drawCircle(Color(0xFFE5A92E), r * 0.55f, c, style = Stroke(r * 0.1f))
}

/** Polaroid con su foto y un renglón para el lugar, y su cinta adhesiva arriba. */
private fun Armador.polaroidConLugar(id: String, x: Float, y: Float, ancho: Float, alto: Float, giroCinta: Float = -8f) {
    val borde = ancho * 0.07f
    val hueco = rect(x + borde, y + borde * 0.6f, ancho - 2 * borde, alto * 0.74f)
    bloque(
        id,
        listOf(
            foto("foto_$id", hueco[0], hueco[1], hueco[2], hueco[3]),
            linea("lugar_$id", x + borde, y + alto * 0.8f, ancho - 2 * borde, alto * 0.15f, alineacion = AlineacionTexto.CENTRO, renglon = false, fuente = FuenteDiario.MANUSCRITA)
        ),
        caja = rect(x, y, ancho, alto)
    ) {
        polaroid(x, y, ancho, alto, hueco)
        cinta(x + ancho / 2f, y - 0.004f, giroCinta)
    }
}

/** Nota de papel rasgado con un título y casillas (deseos por destino). */
private fun Armador.notaRasgada(
    id: String, @StringRes titulo: Int, color: Color, x: Float, y: Float, ancho: Float, alto: Float,
    paso: Float, n: Int, casillasEn: Boolean, semilla: Int
) {
    val margen = ancho * 0.07f
    val tituloAlto = 0.035f
    val inicio = y + tituloAlto * 1.35f
    bloque(
        id,
        listOf(etiqueta("e_$id", titulo, x + margen, y + 0.008f, ancho - 2 * margen, tituloAlto)) +
            if (casillasEn) casillas(id, x + margen, inicio, ancho - 2 * margen, paso, n)
            else renglones(id, x + margen, inicio, ancho - 2 * margen, paso, n, tenue = true),
        caja = rect(x, y, ancho, alto)
    ) { papelRasgado(color, x, y, ancho, alto, semilla) }
}

/** Un día del itinerario: "Día n" y tres momentos (mañana, tarde, noche) con su renglón. */
private fun Armador.diaItinerario(n: Int, @StringRes dia: Int, color: Color, y: Float) {
    val momentos = listOf(R.string.diario_pl_v_manana, R.string.diario_pl_v_tarde, R.string.diario_pl_v_noche)
    val paso = 0.037f
    bloque(
        "dia_$n",
        listOf(etiqueta("e_dia_$n", dia, 0.08f, y + 0.01f, 0.4f, 0.035f)) +
            momentos.flatMapIndexed { k, m ->
                val yy = y + 0.05f + k * paso
                listOf(
                    etiqueta("e_dia_${n}_$k", m, 0.09f, yy, 0.16f, paso),
                    linea("dia_${n}_$k", 0.26f, yy, 0.66f, paso)
                )
            },
        caja = rect(0.05f, y, 0.9f, 0.165f)
    ) {
        caja(color, 0.05f, y, 0.9f, 0.165f, 0.02f)
        drawLine(Color.White, Offset(size.width * 0.245f, (y + 0.05f) * size.height), Offset(size.width * 0.245f, (y + 0.155f) * size.height), 2f)
    }
}

/** Un rubro de gastos: título, renglones (concepto y valor) y su total. */
private fun Armador.rubroGasto(id: String, @StringRes titulo: Int, color: Color, x: Float, y: Float) {
    val ancho = 0.43f
    val alto = 0.33f
    val margen = 0.03f
    bloque(
        id,
        listOf(etiqueta("e_$id", titulo, x + margen, y + 0.008f, ancho * 0.7f, 0.035f)) +
            renglones(id, x + margen, y + 0.05f, ancho - 2 * margen, 0.045f, 5, tenue = true) +
            listOf(
                etiqueta("e_total_$id", R.string.diario_pl_v_total, x + margen, y + 0.285f, 0.12f, 0.038f),
                linea("total_$id", x + 0.15f, y + 0.282f, ancho - 0.15f - margen, 0.04f)
            ),
        caja = rect(x, y, ancho, alto)
    ) {
        caja(color, x, y, ancho, alto, 0.02f)
        moneda(x + ancho - 0.05f, y + 0.026f, 0.022f)
        drawLine(Color.White, Offset((x + margen) * size.width, (y + 0.278f) * size.height), Offset((x + ancho - margen) * size.width, (y + 0.278f) * size.height), 3f)
    }
}

/** Una parada de la bitácora: su pin, el lugar y dos renglones de lo vivido. */
private fun Armador.parada(k: Int, y: Float) {
    val colores = listOf(CoralViaje, Color(0xFFF6C65B), Color(0xFF8DB596), Color(0xFF8FB3DE), Color(0xFFC3A6E0))
    bloque(
        "parada_$k",
        listOf(linea("parada_$k", 0.2f, y, 0.72f, 0.045f, fuente = FuenteDiario.MANUSCRITA)) +
            renglones("parada_${k}_n", 0.2f, y + 0.05f, 0.72f, 0.035f, 2, tenue = true),
        caja = rect(0.07f, y - 0.01f, 0.87f, 0.13f)
    ) { pin(0.115f, y + 0.012f, 0.022f, colores[k % colores.size]) }
}

/** Camino punteado que baja zigzagueando por la izquierda (bitácora de ruta). */
private fun DrawScope.ruta(ys: List<Float>) {
    val w = size.width
    val h = size.height
    val camino = Path().apply {
        moveTo(0.115f * w, ys.first() * h)
        ys.zipWithNext { a, b ->
            val medio = (a + b) / 2f
            cubicTo(0.03f * w, medio * h, 0.2f * w, medio * h, 0.115f * w, b * h)
        }
    }
    drawPath(camino, TintaViaje.copy(alpha = 0.35f), style = Stroke(3f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))))
}

internal fun disenoDe(p: PlantillaNativa): DisenoPlantilla = when (p) {
    PlantillaNativa.RUTINA_DIARIA -> diseno {
        bloque("encabezado", listOf(etiqueta("t", R.string.diario_pl_rutina_titulo, 0.08f, 0.028f, 0.84f, 0.05f, grande = true)), rect(0.03f, 0.012f, 0.94f, 0.085f)) {
            caja(Rosa, 0.03f, 0.012f, 0.94f, 0.085f)
            chispas(Color.White, listOf(0.07f, 0.11f, 0.89f, 0.93f), 0.055f)
        }
        bloque("fecha", listOf(etiqueta("e_fecha", R.string.diario_pl_fecha, 0.06f, 0.122f, 0.18f), linea(Diario.CAMPO_FECHA, 0.25f, 0.112f, 0.69f, 0.045f)))
        bloque(
            "animo",
            listOf(etiqueta("e_animo", R.string.diario_pl_animo, 0.06f, 0.172f, 0.88f), animo("animo", 0.06f, 0.207f, 0.88f, 0.06f)),
            rect(0.04f, 0.2f, 0.92f, 0.074f)
        ) { caja(Celeste.copy(alpha = 0.5f), 0.04f, 0.2f, 0.92f, 0.074f, 0.02f) }
        bloque("tareas", listOf(etiqueta("e_tareas", R.string.diario_pl_tareas, 0.06f, 0.282f, 0.88f)) + renglones("tareas", 0.06f, 0.317f, 0.88f, 0.042f, 6))
        bloque("manana", listOf(etiqueta("e_manana", R.string.diario_pl_manana, 0.06f, 0.582f, 0.88f)) + casillas("manana", 0.06f, 0.617f, 0.88f, 0.045f, 5))
        bloque(
            "gracias",
            listOf(etiqueta("e_gracias", R.string.diario_pl_agradezco, 0.09f, 0.862f, 0.82f, 0.032f)) + renglones("gracias", 0.09f, 0.892f, 0.82f, 0.04f, 2),
            rect(0.05f, 0.852f, 0.9f, 0.128f)
        ) { caja(Menta, 0.05f, 0.852f, 0.9f, 0.128f) }
    }

    // Margen izquierdo rosado, como en los cuadernos (fijo).
    PlantillaNativa.NOTAS_RAYADAS -> diseno(fijo = {
        drawLine(Rosa, Offset(size.width * 0.035f, size.height * 0.09f), Offset(size.width * 0.035f, size.height), 2f)
    }) {
        bloque(
            "encabezado",
            listOf(
                etiqueta("t", R.string.diario_pl_notas_titulo, 0.05f, 0.022f, 0.42f, 0.045f, grande = true),
                linea(Diario.CAMPO_FECHA, 0.55f, 0.02f, 0.4f, 0.05f)
            ),
            rect(0f, 0f, 1f, 0.085f)
        ) { caja(Amarillo, 0f, 0f, 1f, 0.085f, 0f) }
        bloque("notas", renglones("notas", 0.05f, 0.11f, 0.91f, 0.0475f, 18))
    }

    PlantillaNativa.PLANIFICADOR -> diseno {
        bloque("titulo", listOf(etiqueta("t", R.string.diario_pl_planificador_titulo, 0.05f, 0.025f, 0.9f, 0.05f, grande = true)))
        val tarjetas = listOf(0.05f to 0.1f, 0.52f to 0.1f, 0.05f to 0.545f, 0.52f to 0.545f)
        val colores = listOf(Rosa, Amarillo, Menta, Celeste)
        tarjetas.forEachIndexed { k, (cx, cy) ->
            bloque(
                "b$k",
                listOf(linea("b${k}_titulo", cx + 0.03f, cy + 0.04f, 0.37f, 0.05f, grande = true)) +
                    renglones("b$k", cx + 0.03f, cy + 0.105f, 0.37f, 0.045f, 6),
                rect(cx, cy, 0.43f, 0.425f)
            ) {
                caja(colores[k], cx, cy, 0.43f, 0.425f, 0.035f)
                cinta(cx + 0.215f, cy + 0.008f, if (k % 2 == 0) -6f else 5f)
            }
        }
    }

    PlantillaNativa.REFLEXION -> diseno {
        bloque("titulo", listOf(etiqueta("t", R.string.diario_pl_reflexion_titulo, 0.06f, 0.022f, 0.88f, 0.05f, grande = true)), rect(0f, 0f, 1f, 0.09f)) {
            caja(Lila, 0f, 0f, 1f, 0.09f, 0f)
            chispas(Color.White, listOf(0.85f, 0.9f, 0.95f), 0.045f)
        }
        listOf(
            Triple("aprendi", R.string.diario_pl_aprendi, Lila),
            Triple("gracias", R.string.diario_pl_agradezco, Durazno),
            Triple("manana", R.string.diario_pl_quiero, Menta)
        ).forEachIndexed { k, (id, texto, color) ->
            val y0 = 0.12f + k * 0.28f
            bloque(id, listOf(etiqueta("e_$id", texto, 0.08f, y0, 0.84f)) + renglones(id, 0.08f, y0 + 0.04f, 0.84f, 0.048f, 4), rect(0.04f, y0 - 0.012f, 0.92f, 0.25f)) {
                caja(color.copy(alpha = 0.45f), 0.04f, y0 - 0.012f, 0.92f, 0.25f)
            }
        }
    }

    // Solo la trama de puntos (fija): no tiene bloques.
    PlantillaNativa.PUNTEADA -> DisenoPlantilla(emptyList()) {
        val paso = size.width * 0.05f
        val radio = size.width * 0.0035f
        var y = paso
        while (y < size.height) {
            var x = paso
            while (x < size.width) {
                drawCircle(Color(0xFFC9C3BA), radio, Offset(x, y))
                x += paso
            }
            y += paso
        }
    }

    // Poema / Rima: título grande y expresivo arriba; debajo, estrofas de 4 versos con letra
    // serif, buen interlineado y márgenes amplios de página de libro.
    PlantillaNativa.POEMA -> diseno {
        bloque(
            "titulo",
            listOf(
                linea("titulo", 0.08f, 0.045f, 0.84f, 0.09f, grande = true, fuente = FuenteDiario.CAVEAT, alineacion = AlineacionTexto.CENTRO, renglon = false),
                linea("autor", 0.2f, 0.14f, 0.6f, 0.036f, fuente = FuenteDiario.SERIF, alineacion = AlineacionTexto.CENTRO, renglon = false, cursiva = true)
            ),
            rect(0.04f, 0.02f, 0.92f, 0.195f)
        ) {
            // Sin recuadro de color alrededor del título: acabado limpio. Doble filete bajo el título.
            val y = size.height * 0.205f
            drawLine(Color(0xFFD9B9A2), Offset(size.width * 0.3f, y), Offset(size.width * 0.7f, y), 1.5f)
            drawLine(Color(0xFFD9B9A2), Offset(size.width * 0.36f, y + 5f), Offset(size.width * 0.64f, y + 5f), 1f)
        }
        for (k in 0 until 4) {
            val y0 = 0.24f + k * 0.18f
            bloque("estrofa_$k", renglones("estrofa_$k", 0.14f, y0, 0.72f, 0.038f, 4, fuente = FuenteDiario.SERIF, tenue = true)) {
                // Adorno sobre cada estrofa (menos la primera).
                if (k > 0) rombito(Color(0xFFE8C9B4), 0.5f, y0 - 0.014f)
            }
        }
    }

    // Carta / Diario libre: título, fecha discreta y cuerpo continuo de página completa.
    PlantillaNativa.CARTA -> diseno {
        bloque(
            "encabezado",
            listOf(
                linea("titulo", 0.08f, 0.035f, 0.84f, 0.06f, grande = true, fuente = FuenteDiario.SERIF),
                linea(Diario.CAMPO_FECHA, 0.56f, 0.1f, 0.36f, 0.03f, alineacion = AlineacionTexto.DERECHA, renglon = false, cursiva = true)
            ),
            rect(0.08f, 0.005f, 0.88f, 0.125f)
        ) {
            drawLine(Rosa, Offset(size.width * 0.08f, size.height * 0.012f), Offset(size.width * 0.92f, size.height * 0.012f), 4f)
            chispas(Rosa, listOf(0.93f, 0.96f), 0.03f)
        }
        bloque("cuerpo", renglones("cuerpo", 0.08f, 0.15f, 0.84f, 0.042f, 19, tenue = true))
    }

    // ───── Cuaderno con anillos (vertical) ─────

    // Mi día: fecha, ánimo, tareas, rutina de mañana, productividad, sueño, gratitud y afirmaciones.
    PlantillaNativa.MI_DIA -> diseno(fijo = { cuadernoAnillos() }) {
        tituloCuaderno(R.string.diario_pl_mi_dia_titulo, 0.07f, 0.05f)
        fechaCaja(Menta, 0.05f, 0.14f, 0.42f, 0.05f)
        animoCaja(Lila, 0.53f, 0.135f, 0.42f, 0.1f, 0.03f)
        listaTareas(0.05f, 0.215f, 0.42f, 0.032f, 0.042f, 9)
        cajita("manana", R.string.diario_pl_manana, Durazno, 0.53f, 0.26f, 0.42f, 0.3f, 0.032f, 0.048f, 5, casillasEn = true)
        productividad(0.53f, 0.585f, 0.42f, 0.032f, 0.05f)
        sueno(0.05f, 0.64f, 0.42f, 0.032f, 0.06f)
        cajita("gracias", R.string.diario_pl_agradezco, Celeste, 0.53f, 0.7f, 0.42f, 0.27f, 0.032f, 0.042f, 5, conCinta = true)
        cajita("afirmaciones", R.string.diario_pl_afirmaciones, Lila, 0.05f, 0.77f, 0.42f, 0.2f, 0.032f, 0.042f, 3)
    }

    // Listas pastel: cuatro cajitas con título propio y casillas.
    PlantillaNativa.LISTAS_PASTEL -> diseno(fijo = { cuadernoAnillos() }) {
        tituloCuaderno(R.string.diario_pl_listas_titulo, 0.07f, 0.05f)
        val colores = listOf(Rosa, Amarillo, Menta, Celeste)
        listOf(0.05f to 0.15f, 0.52f to 0.15f, 0.05f to 0.57f, 0.52f to 0.57f).forEachIndexed { k, (x, y) ->
            bloque(
                "lista_$k",
                listOf(linea("lista_${k}_titulo", x + 0.025f, y + 0.02f, 0.38f, 0.045f, grande = true)) +
                    casillas("lista_$k", x + 0.025f, y + 0.08f, 0.38f, 0.048f, 6),
                rect(x, y, 0.43f, 0.39f)
            ) {
                caja(colores[k], x, y, 0.43f, 0.39f, 0.025f)
                cinta(x + 0.215f, y + 0.004f, if (k % 2 == 0) -5f else 6f)
            }
        }
    }

    // Bienestar: ánimo, sueño, productividad, autocuidado, pensamientos y gratitud.
    PlantillaNativa.BIENESTAR -> diseno(fijo = { cuadernoAnillos() }) {
        tituloCuaderno(R.string.diario_pl_bienestar_titulo, 0.07f, 0.05f)
        animoCaja(Amarillo, 0.05f, 0.14f, 0.9f, 0.1f, 0.03f)
        sueno(0.07f, 0.28f, 0.39f, 0.03f, 0.08f, Celeste, rect(0.05f, 0.265f, 0.43f, 0.18f))
        productividad(0.54f, 0.28f, 0.39f, 0.03f, 0.07f, Rosa, rect(0.52f, 0.265f, 0.43f, 0.18f))
        cajita("cuide", R.string.diario_pl_cuide, Menta, 0.05f, 0.47f, 0.43f, 0.3f, 0.032f, 0.05f, 4, casillasEn = true)
        cajita("pensamientos", R.string.diario_pl_pensamientos, Lila, 0.52f, 0.47f, 0.43f, 0.3f, 0.032f, 0.045f, 5)
        cajita("gracias", R.string.diario_pl_agradezco, Durazno, 0.05f, 0.795f, 0.9f, 0.175f, 0.032f, 0.042f, 3, conCinta = true)
    }

    // ───── Cuaderno con anillos (horizontal, 16:9) ─────

    // Rutina diaria en cuatro columnas, como la imagen de referencia.
    PlantillaNativa.RUTINA_HORIZONTAL -> diseno(fijo = { cuadernoAnillos() }) {
        tituloCuaderno(R.string.diario_pl_rutina_titulo, 0.1f, 0.075f)
        // Columna 1: ánimo y lista de tareas.
        animoCaja(Lila, 0.03f, 0.2f, 0.215f, 0.16f, 0.05f)
        listaTareas(0.03f, 0.39f, 0.215f, 0.05f, 0.065f, 8)
        // Columna 2: fecha, rutina de mañana y productividad.
        fechaCaja(Menta, 0.265f, 0.2f, 0.225f, 0.08f)
        cajita("manana", R.string.diario_pl_manana, Durazno, 0.265f, 0.31f, 0.225f, 0.42f, 0.05f, 0.08f, 4, casillasEn = true)
        productividad(0.265f, 0.76f, 0.225f, 0.05f, 0.1f)
        // Columna 3: metas y horas de sueño.
        cajita("metas", R.string.diario_pl_metas, Color(0xFFE9EED8), 0.51f, 0.2f, 0.235f, 0.5f, 0.05f, 0.065f, 6, conCinta = true)
        sueno(0.51f, 0.74f, 0.235f, 0.05f, 0.12f)
        // Columna 4: gratitud y afirmaciones.
        cajita("gracias", R.string.diario_pl_agradezco, Celeste, 0.765f, 0.2f, 0.205f, 0.42f, 0.05f, 0.065f, 5, conCinta = true)
        cajita("afirmaciones", R.string.diario_pl_afirmaciones, Lila, 0.765f, 0.65f, 0.205f, 0.32f, 0.05f, 0.065f, 3)
    }

    // Semana: los siete días y pendientes, en dos filas de cuatro cajitas.
    PlantillaNativa.SEMANA_HORIZONTAL -> diseno(fijo = { cuadernoAnillos() }) {
        tituloCuaderno(R.string.diario_pl_semana_titulo, 0.1f, 0.075f)
        val dias = listOf(
            R.string.diario_pl_dia_1, R.string.diario_pl_dia_2, R.string.diario_pl_dia_3, R.string.diario_pl_dia_4,
            R.string.diario_pl_dia_5, R.string.diario_pl_dia_6, R.string.diario_pl_dia_7
        )
        val colores = listOf(Rosa, Amarillo, Menta, Celeste, Lila, Durazno, Rosa)
        for (k in 0 until 8) {
            val x = 0.03f + (k % 4) * 0.2375f
            val y = if (k < 4) 0.2f else 0.6f
            if (k < 7) cajita("dia_$k", dias[k], colores[k], x, y, 0.2225f, 0.37f, 0.05f, 0.06f, 4)
            else cajita("pendientes", R.string.diario_pl_pendientes, Color(0xFFE9EED8), x, y, 0.2225f, 0.37f, 0.05f, 0.06f, 4, casillasEn = true, conCinta = true)
        }
    }

    // Metas y hábitos: metas del mes, prioridades, productividad, sueño, notas y recompensa.
    PlantillaNativa.METAS_HORIZONTAL -> diseno(fijo = { cuadernoAnillos() }) {
        tituloCuaderno(R.string.diario_pl_metas_titulo, 0.1f, 0.075f)
        cajita("metas_mes", R.string.diario_pl_metas_mes, Menta, 0.03f, 0.2f, 0.3f, 0.77f, 0.05f, 0.075f, 8, casillasEn = true, conCinta = true)
        cajita("prioridades", R.string.diario_pl_prioridades, Durazno, 0.36f, 0.2f, 0.28f, 0.33f, 0.05f, 0.075f, 3, casillasEn = true)
        productividad(0.36f, 0.57f, 0.28f, 0.05f, 0.1f)
        sueno(0.36f, 0.75f, 0.28f, 0.05f, 0.12f)
        cajita("notas", R.string.diario_pl_notas_titulo, Celeste, 0.67f, 0.2f, 0.3f, 0.5f, 0.05f, 0.065f, 6, conCinta = true)
        cajita("recompensa", R.string.diario_pl_recompensa, Rosa, 0.67f, 0.73f, 0.3f, 0.24f, 0.05f, 0.065f, 2)
    }

    // ───── Metas del año ─────

    // Escalera de metas: una escalera que sube hacia el sol; en el frente de cada escalón se
    // escribe una meta y se tacha con su casilla al cumplirla. Cada escalón es un bloque.
    PlantillaNativa.ESCALERA_METAS -> diseno(fijo = { paisajeEscalera() }) {
        bloque(
            "titulo",
            listOf(
                etiqueta("t", R.string.diario_pl_escalera_titulo, 0.15f, 0.03f, 0.7f, 0.05f, grande = true),
                linea("anio", 0.38f, 0.085f, 0.24f, 0.035f, alineacion = AlineacionTexto.CENTRO, renglon = false)
            )
        )
        // El sol, detrás de la cima (va antes que los escalones).
        bloque("sol", emptyList(), caja = rect(0.3f, 0.2f, 0.4f, 0.2f)) { sol(0.5f, 0.32f, 0.11f) }
        ESCALONES.forEachIndexed { k, e ->
            val (arriba, abajo, _, mAbajo) = e.toList()
            val frente = (abajo - arriba) * (1f - HUELLA)
            val yFrente = arriba + (abajo - arriba) * HUELLA
            bloque(
                "escalon_$k",
                listOf(meta("meta_$k", 0.5f - mAbajo + 0.02f, yFrente + frente * 0.1f, 2 * mAbajo - 0.04f, frente * 0.8f)),
                caja = rect(0.5f - mAbajo, arriba, 2 * mAbajo, abajo - arriba)
            ) { escalon(e) }
        }
    }

    // Sendero de hitos: un camino punteado con seis banderas; junto a cada una, la meta (tachable)
    // y para cuándo. Al final, la gran meta del año con su estrella.
    PlantillaNativa.SENDERO_METAS -> diseno(fijo = { sendero() }) {
        bloque(
            "titulo",
            listOf(
                etiqueta("t", R.string.diario_pl_sendero_titulo, 0.1f, 0.03f, 0.8f, 0.05f, grande = true),
                linea("anio", 0.38f, 0.085f, 0.24f, 0.035f, alineacion = AlineacionTexto.CENTRO, renglon = false)
            )
        )
        val colores = listOf(Rosa, Amarillo, Menta, Celeste, Lila, Durazno)
        HITOS.forEachIndexed { k, c ->
            bloque(
                "hito_$k",
                listOf(
                    meta("hito_$k", 0.28f, c.y - 0.04f, 0.66f, 0.05f, alineacion = AlineacionTexto.IZQUIERDA),
                    linea("hito_${k}_cuando", 0.37f, c.y + 0.012f, 0.4f, 0.032f, cursiva = true, tenue = true)
                ),
                caja = rect(c.x - 0.06f, c.y - 0.07f, 0.94f - (c.x - 0.06f), 0.12f)
            ) {
                bandera(c.x, c.y, colores[k].copy(alpha = 1f))
                // Línea suave bajo la meta.
                val y = (c.y + 0.01f) * size.height
                drawLine(ColorRenglon, Offset(0.32f * size.width, y), Offset(0.94f * size.width, y), 1.5f)
            }
        }
        bloque(
            "gran_meta",
            listOf(
                etiqueta("e_gran_meta", R.string.diario_pl_gran_meta, 0.27f, 0.87f, 0.6f, 0.032f),
                meta("gran_meta", 0.25f, 0.905f, 0.71f, 0.055f, alineacion = AlineacionTexto.IZQUIERDA)
            ),
            caja = rect(0.05f, 0.86f, 0.92f, 0.11f)
        ) {
            caja(Amarillo.copy(alpha = 0.6f), 0.05f, 0.86f, 0.92f, 0.11f, 0.02f)
            val c = Offset(0.14f * size.width, 0.915f * size.height)
            drawPath(estrellaCamino(c, size.minDimension * 0.06f), SolCalido)
            drawPath(estrellaCamino(c, size.minDimension * 0.06f), Color(0xFFE5A92E), style = Stroke(size.minDimension * 0.005f))
        }
    }

    // Metas por áreas: seis cajitas pastel (salud, dinero, estudio y trabajo, relaciones,
    // crecimiento personal, viajes y diversión), cada una con sus metas tachables.
    PlantillaNativa.METAS_AREAS -> diseno {
        bloque(
            "titulo",
            listOf(
                etiqueta("t", R.string.diario_pl_areas_titulo, 0.1f, 0.025f, 0.8f, 0.05f, grande = true),
                linea("anio", 0.38f, 0.078f, 0.24f, 0.032f, alineacion = AlineacionTexto.CENTRO, renglon = false)
            )
        ) { chispas(SolCalido, listOf(0.08f, 0.12f, 0.88f, 0.92f), 0.05f) }
        val areas = listOf(
            R.string.diario_pl_area_salud, R.string.diario_pl_area_dinero, R.string.diario_pl_area_estudio,
            R.string.diario_pl_area_relaciones, R.string.diario_pl_area_crecimiento, R.string.diario_pl_area_viajes
        )
        val ids = listOf("salud", "dinero", "estudio", "relaciones", "crecimiento", "viajes")
        val colores = listOf(Menta, Amarillo, Celeste, Rosa, Lila, Durazno)
        for (k in 0 until 6) {
            val x = if (k % 2 == 0) 0.05f else 0.52f
            val y = 0.125f + (k / 2) * 0.29f
            cajita(ids[k], areas[k], colores[k], x, y, 0.43f, 0.27f, 0.032f, 0.05f, 4, casillasEn = true, conCinta = k == 1)
        }
    }

    // Lista de metas tachables: encabezado con un solcito y una lista larga de metas con casilla.
    PlantillaNativa.LISTA_METAS -> diseno(fijo = {
        drawLine(Rosa, Offset(size.width * 0.05f, size.height * 0.13f), Offset(size.width * 0.05f, size.height), 2f)
    }) {
        bloque(
            "titulo",
            listOf(
                etiqueta("t", R.string.diario_pl_lista_metas_titulo, 0.08f, 0.028f, 0.66f, 0.05f, grande = true),
                linea("anio", 0.3f, 0.08f, 0.24f, 0.032f, alineacion = AlineacionTexto.CENTRO, renglon = false)
            ),
            caja = rect(0.03f, 0.012f, 0.94f, 0.105f)
        ) {
            caja(Amarillo, 0.03f, 0.012f, 0.94f, 0.105f)
            sol(0.84f, 0.064f, 0.045f)
        }
        bloque("metas", casillas("meta", 0.08f, 0.145f, 0.86f, 0.05f, 16))
    }

    // ───── Viajes ─────

    PlantillaNativa.DESTINOS_SONADOS -> diseno(fijo = {
        drawRect(Kraft.copy(alpha = 0.45f))
        avion(0.86f, 0.115f, 0.08f, desde = Offset(0.6f, 0.16f))
        globo(0.88f, 0.76f, 0.045f)
        brujula(0.74f, 0.9f, 0.045f)
        pasaporte(0.89f, 0.91f, 0.075f)
    }) {
        bloque("titulo", listOf(etiqueta("t", R.string.diario_pl_v_destinos_titulo, 0.14f, 0.035f, 0.6f, 0.05f, grande = true)), caja = rect(0.1f, 0.025f, 0.68f, 0.07f)) {
            papelRasgado(Durazno, 0.1f, 0.025f, 0.68f, 0.07f, 3)
        }
        polaroidConLugar("a", 0.06f, 0.12f, 0.4f, 0.28f, -8f)
        notaRasgada("deseos_a", R.string.diario_pl_v_quiero, Celeste, 0.52f, 0.16f, 0.42f, 0.24f, 0.045f, 4, true, 5)
        polaroidConLugar("b", 0.54f, 0.43f, 0.4f, 0.28f, 10f)
        notaRasgada("deseos_b", R.string.diario_pl_v_quiero, Menta, 0.06f, 0.44f, 0.42f, 0.24f, 0.045f, 4, true, 7)
        notaRasgada("notas", R.string.diario_pl_notas_titulo, Amarillo, 0.06f, 0.73f, 0.58f, 0.22f, 0.045f, 3, false, 9)
    }

    PlantillaNativa.ITINERARIO -> diseno(fijo = { avion(0.86f, 0.06f, 0.07f, desde = Offset(0.7f, 0.09f)) }) {
        bloque(
            "titulo",
            listOf(
                etiqueta("t", R.string.diario_pl_v_itinerario_titulo, 0.08f, 0.03f, 0.6f, 0.05f, grande = true),
                etiqueta("e_destino", R.string.diario_pl_v_destino, 0.08f, 0.085f, 0.2f, 0.035f),
                linea("destino", 0.28f, 0.08f, 0.5f, 0.04f, fuente = FuenteDiario.MANUSCRITA)
            ),
            caja = rect(0.05f, 0.02f, 0.9f, 0.11f)
        )
        diaItinerario(1, R.string.diario_pl_v_dia_1, Celeste, 0.14f)
        diaItinerario(2, R.string.diario_pl_v_dia_2, Durazno, 0.32f)
        diaItinerario(3, R.string.diario_pl_v_dia_3, Menta, 0.5f)
        cajita("traslados", R.string.diario_pl_v_traslados, Lila, 0.05f, 0.685f, 0.43f, 0.14f, 0.032f, 0.032f, 3)
        cajita("alojamiento", R.string.diario_pl_v_alojamiento, Amarillo, 0.52f, 0.685f, 0.43f, 0.14f, 0.032f, 0.032f, 3)
        cajita("notas", R.string.diario_pl_notas_titulo, Rosa, 0.05f, 0.84f, 0.9f, 0.14f, 0.032f, 0.032f, 3)
    }

    PlantillaNativa.BITACORA_RUTA -> diseno(fijo = {
        ruta(listOf(0.162f, 0.297f, 0.432f, 0.567f, 0.702f))
        brujula(0.88f, 0.06f, 0.045f)
    }) {
        bloque(
            "titulo",
            listOf(
                etiqueta("t", R.string.diario_pl_v_bitacora_titulo, 0.06f, 0.03f, 0.7f, 0.05f, grande = true),
                linea("ruta", 0.12f, 0.085f, 0.62f, 0.04f, alineacion = AlineacionTexto.CENTRO, fuente = FuenteDiario.MANUSCRITA)
            ),
            caja = rect(0.05f, 0.02f, 0.75f, 0.11f)
        )
        for (k in 0 until 5) parada(k, 0.15f + k * 0.135f)
        cajita("recomendados", R.string.diario_pl_v_recomendados, Menta, 0.05f, 0.82f, 0.43f, 0.16f, 0.032f, 0.038f, 3, casillasEn = true)
        cajita("momentos", R.string.diario_pl_v_momentos, Durazno, 0.52f, 0.82f, 0.43f, 0.16f, 0.032f, 0.038f, 3, conCinta = true)
    }

    PlantillaNativa.LISTA_MALETA -> diseno {
        bloque("titulo", listOf(etiqueta("t", R.string.diario_pl_v_maleta_titulo, 0.2f, 0.035f, 0.6f, 0.05f, grande = true))) {
            maleta(0.86f, 0.065f, 0.1f)
            avion(0.13f, 0.06f, 0.07f)
        }
        cajita("ropa", R.string.diario_pl_v_ropa, Celeste, 0.05f, 0.13f, 0.43f, 0.43f, 0.035f, 0.045f, 8, casillasEn = true, conCinta = true)
        cajita("documentos", R.string.diario_pl_v_documentos, Amarillo, 0.52f, 0.13f, 0.43f, 0.21f, 0.035f, 0.042f, 4, casillasEn = true)
        cajita("aseo", R.string.diario_pl_v_aseo, Menta, 0.52f, 0.36f, 0.43f, 0.2f, 0.035f, 0.042f, 3, casillasEn = true)
        cajita("esenciales", R.string.diario_pl_v_esenciales, Rosa, 0.05f, 0.59f, 0.43f, 0.28f, 0.035f, 0.045f, 5, casillasEn = true)
        cajita("tecnologia", R.string.diario_pl_v_tecnologia, Lila, 0.52f, 0.59f, 0.43f, 0.28f, 0.035f, 0.045f, 5, casillasEn = true)
        bloque(
            "no_olvidar",
            listOf(
                etiqueta("e_no_olvidar", R.string.diario_pl_v_no_olvidar, 0.08f, 0.905f, 0.26f, 0.04f),
                linea("no_olvidar", 0.34f, 0.9f, 0.58f, 0.045f)
            ),
            caja = rect(0.05f, 0.89f, 0.9f, 0.07f)
        ) { caja(Durazno, 0.05f, 0.89f, 0.9f, 0.07f, 0.02f) }
    }

    PlantillaNativa.GASTOS_VIAJE -> diseno {
        bloque(
            "titulo",
            listOf(
                etiqueta("t", R.string.diario_pl_v_gastos_titulo, 0.08f, 0.03f, 0.6f, 0.05f, grande = true),
                etiqueta("e_presupuesto", R.string.diario_pl_v_presupuesto, 0.08f, 0.1f, 0.3f, 0.035f),
                linea("presupuesto", 0.38f, 0.095f, 0.5f, 0.04f)
            ),
            caja = rect(0.05f, 0.02f, 0.9f, 0.13f)
        ) {
            moneda(0.84f, 0.05f, 0.03f)
            moneda(0.9f, 0.065f, 0.025f)
        }
        rubroGasto("transporte", R.string.diario_pl_v_transporte, Celeste, 0.05f, 0.17f)
        rubroGasto("comida", R.string.diario_pl_v_comida, Durazno, 0.52f, 0.17f)
        rubroGasto("estadia", R.string.diario_pl_v_estadia, Menta, 0.05f, 0.52f)
        rubroGasto("extras", R.string.diario_pl_v_extras, Lila, 0.52f, 0.52f)
        bloque(
            "resumen",
            listOf(
                etiqueta("e_total_viaje", R.string.diario_pl_v_total_viaje, 0.08f, 0.885f, 0.26f, 0.04f),
                linea("total_viaje", 0.34f, 0.88f, 0.58f, 0.045f),
                etiqueta("e_sobro", R.string.diario_pl_v_sobro, 0.08f, 0.93f, 0.26f, 0.04f),
                linea("sobro", 0.34f, 0.925f, 0.58f, 0.045f)
            ),
            caja = rect(0.05f, 0.87f, 0.9f, 0.11f)
        ) { caja(Amarillo, 0.05f, 0.87f, 0.9f, 0.11f, 0.02f) }
    }

    PlantillaNativa.POSTAL_RECUERDO -> diseno(fijo = {
        drawRect(Kraft.copy(alpha = 0.55f))
        // Lado de la postal: línea que separa la reflexión de la dirección.
        drawLine(TintaEtiqueta.copy(alpha = 0.35f), Offset(size.width * 0.64f, size.height * 0.6f), Offset(size.width * 0.64f, size.height * 0.96f), 2f)
    }) {
        val hueco = rect(0.1f, 0.055f, 0.8f, 0.36f)
        bloque(
            "foto",
            listOf(
                foto("foto", hueco[0], hueco[1], hueco[2], hueco[3]),
                linea("lugar", 0.1f, 0.425f, 0.8f, 0.055f, grande = true, alineacion = AlineacionTexto.CENTRO, renglon = false, fuente = FuenteDiario.MANUSCRITA)
            ),
            caja = rect(0.07f, 0.035f, 0.86f, 0.46f)
        ) {
            polaroid(0.07f, 0.035f, 0.86f, 0.46f, hueco)
            cinta(0.15f, 0.04f, -30f)
            cinta(0.85f, 0.04f, 30f)
        }
        bloque(
            "fecha",
            listOf(
                etiqueta("e_fecha", R.string.diario_pl_fecha, 0.07f, 0.53f, 0.18f, 0.035f),
                linea(Diario.CAMPO_FECHA, 0.25f, 0.525f, 0.36f, 0.04f, renglon = false)
            )
        )
        bloque(
            "reflexion",
            listOf(etiqueta("e_reflexion", R.string.diario_pl_v_me_llevo, 0.07f, 0.6f, 0.55f, 0.035f)) +
                renglones("reflexion", 0.07f, 0.64f, 0.55f, 0.045f, 7, tenue = true)
        )
        bloque("sello", listOf(etiqueta("e_sello", R.string.diario_pl_v_postal_de, 0.68f, 0.775f, 0.27f, 0.03f)), caja = rect(0.72f, 0.6f, 0.2f, 0.2f)) {
            sello(0.74f, 0.61f, 0.18f, 0.13f)
        }
        bloque(
            "para",
            listOf(etiqueta("e_para", R.string.diario_pl_v_para, 0.68f, 0.81f, 0.27f, 0.035f)) +
                renglones("para", 0.68f, 0.845f, 0.27f, 0.04f, 3)
        )
    }
}

/** Renglones (bajo cada línea de los campos y de las casillas), en la posición exacta de sus campos. */
private fun DrawScope.renglonesDe(campos: List<CampoPlantilla>) {
    campos.forEach { c ->
        val color = if (c.tenue) ColorRenglon.copy(alpha = 0.6f) else ColorRenglon
        when (c.tipo) {
            TipoCampo.BLOQUE -> if (c.renglon) {
                for (k in 1..c.lineas) {
                    val y = (c.y + c.alto * k) * size.height
                    drawLine(color, Offset(c.x * size.width, y), Offset((c.x + c.ancho) * size.width, y), 1.5f)
                }
            }
            TipoCampo.CASILLA -> if (c.renglon) {
                val y = (c.y + c.alto) * size.height
                drawLine(color, Offset(c.x * size.width + inicioTextoCasilla(c.alto * size.height), y), Offset((c.x + c.ancho) * size.width, y), 1.5f)
            }
            else -> Unit
        }
    }
}

/** Dónde empieza el texto de una casilla (px), después del cuadrito. */
private fun inicioTextoCasilla(altoPx: Float): Float = altoPx * 0.85f

/** Letra automática de un campo: la mitad de su renglón (un poco más en los títulos). */
private fun letraAutomaticaPx(c: CampoPlantilla, altoPx: Float): Float = c.alto * altoPx * (if (c.grande) 0.55f else 0.5f)

/**
 * El formato inicial del campo, como cuadro de texto (para la barra de edición y para dibujarlo
 * si la persona no lo cambió).
 */
internal fun estiloBaseCampo(c: CampoPlantilla, id: String, altoPx: Float, densidad: Density): ElementoHoja {
    // Las etiquetas (títulos y secciones) conservan su aspecto: negrita, su tamaño y, los
    // títulos, centrados; las de sección en tinta más suave.
    val etiqueta = c.tipo == TipoCampo.ETIQUETA
    val letraPx = if (etiqueta) c.alto * altoPx * (if (c.grande) 0.62f else 0.6f) else letraAutomaticaPx(c, altoPx)
    return ElementoHoja(
        id, TipoElemento.TEXTO, 0f, 0f, 1f,
        tamano = with(densidad) { letraPx.toSp().value },
        color = (if (etiqueta && !c.grande) TintaEtiqueta else TintaPlantilla).toArgb().toLong() and 0xFFFFFFFFL,
        fuente = c.fuente ?: FuenteDiario.PREDETERMINADA,
        negrita = c.grande || etiqueta,
        cursiva = c.cursiva,
        alineacion = if (etiqueta && c.grande) AlineacionTexto.CENTRO else c.alineacion
    ).limitado()
}

/** true si [clave] es una etiqueta (título o sección) de alguna plantilla de la hoja [p]. */
internal fun esEtiquetaDe(p: PaginaDiario, clave: String): Boolean = p.plantillas.any { pl ->
    val prefijo = pl.clave("")
    clave.startsWith(prefijo) && disenoDe(pl.tipo).bloques.any { b ->
        b.campos.any { it.tipo == TipoCampo.ETIQUETA && prefijo + it.id == clave }
    }
}

// ════════════════════════ En la hoja ════════════════════════

/**
 * Ocupa [escala] × ([anchoPx] × [altoPx]) en la hoja, pero arma su contenido a tamaño completo
 * ([anchoPx] × [altoPx]) y lo achica entero desde la esquina de arriba a la izquierda. Así todo
 * (títulos, fecha, renglones, cajas, letras, resaltados) conserva sus proporciones exactas al
 * achicar la plantilla, y los toques y el cursor siguen cayendo en su lugar.
 */
internal fun Modifier.escalaPareja(escala: Float, anchoPx: Int, altoPx: Int): Modifier = layout { medible, _ ->
    val ancho = anchoPx.coerceAtLeast(1)
    val alto = altoPx.coerceAtLeast(1)
    val contenido = medible.measure(Constraints.fixed(ancho, alto))
    layout((ancho * escala).roundToInt(), (alto * escala).roundToInt()) {
        contenido.placeWithLayer(0, 0) {
            scaleX = escala
            scaleY = escala
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

/**
 * Lo que se escribió o marcó en un campo: su [id] (clave en la hoja), el [valor], el formato
 * [pendiente] para lo nuevo, dónde quedó el [cursor] (-1 = no se sabe) y el formato [base] de la
 * plantilla (por si el campo aún no tiene uno propio).
 */
internal data class EscrituraCampo(
    val id: String,
    val valor: String,
    val pendiente: FormatoTramo? = null,
    val cursor: Int = -1,
    val base: ElementoHoja? = null
)

/**
 * Una plantilla en la hoja: su parte fija y sus bloques (cajitas, listas, nubes…) con sus
 * renglones y campos tocables, en su caja ([anchoPx] × [altoPx] es el de la hoja completa;
 * achicada, la achica [escalaPareja]). Va debajo de los elementos, los dibujos y las formas.
 * Tocar donde no hay campo funciona como tocar la hoja ([onTocarFondo], en px de la plantilla).
 * Mantener presionado un bloque (también sobre un renglón sin foco) lo elige para moverlo o
 * quitarlo ([onMantenerBloque]); fuera de los bloques, elige la plantilla entera ([onMantener]).
 * [bloqueElegido]: el bloque con marco (se arrastra con [onMoverBloque], en fracciones de la
 * hoja; la ✕ lo quita con [onQuitarBloque]). [prefijo] va delante del id de cada campo (la
 * clave en la hoja). [campoActivo] es el campo en edición; [pedidoFoco] le pide el foco.
 */
@Composable
internal fun CapaPlantilla(
    plantilla: PlantillaEnHoja,
    prefijo: String,
    campos: Map<String, String>,
    estilos: Map<String, ElementoHoja>,
    anchoPx: Float,
    altoPx: Float,
    campoActivo: String?,
    pedidoFoco: Int,
    editor: EditorTexto,
    onCampo: (EscrituraCampo) -> Unit,
    onEnfocar: (id: String, base: ElementoHoja) -> Unit,
    onMantener: () -> Unit,
    onMantenerBloque: (bloque: String) -> Unit,
    bloqueElegido: String?,
    onMoverBloque: (bloque: String, dx: Float, dy: Float) -> Unit,
    onQuitarBloque: (bloque: String) -> Unit,
    onTocarFondo: (Offset) -> Unit,
    modifier: Modifier = Modifier,
    /** Toque en un marco de foto ([TipoCampo.FOTO]): [clave] completa del campo. */
    onFoto: (clave: String) -> Unit = {},
    /** Dibuja la foto guardada [nombre] en su marco (la carga la pantalla, que sabe dónde está). */
    fotoDe: @Composable (nombre: String, alto: Dp, modifier: Modifier) -> Unit = { _, _, _ -> }
) {
    val diseno = remember(plantilla.tipo) { disenoDe(plantilla.tipo) }
    val bloques = remember(diseno, plantilla.bloques) { diseno.colocado(plantilla.bloques) }
    val bloquesVivos by rememberUpdatedState(bloques)
    val mantener by rememberUpdatedState(onMantener)
    val mantenerBloque by rememberUpdatedState(onMantenerBloque)
    val tocar by rememberUpdatedState(onTocarFondo)
    val ajustar = stringResource(R.string.diario_pl_ajustar)
    Box(
        modifier
            .pointerInput(anchoPx, altoPx) {
                detectTapGestures(
                    onTap = { tocar(it) },
                    onLongPress = { p ->
                        // El bloque de más arriba bajo el dedo; fuera de los bloques, la plantilla entera.
                        val b = bloquesVivos.lastOrNull { it.contiene(p.x / anchoPx, p.y / altoPx) }
                        if (b != null) mantenerBloque(b.id) else mantener()
                    }
                )
            }
            .semantics { onLongClick(label = ajustar) { mantener(); true } }
    ) {
        // Papel, cajitas, polaroids, dibujos y renglones: en su propia capa y con un dibujo
        // recordado, así escribir o marcar casillas (que recompone esta capa) no los vuelve a
        // dibujar; solo se redibujan si cambian los bloques o el tamaño de la hoja.
        val dibujoFijo = remember(diseno, bloques) {
            Modifier.graphicsLayer().drawBehind {
                diseno.fijo(this)
                bloques.forEach { b ->
                    b.dibujo(this)
                    renglonesDe(b.campos)
                }
            }
        }
        Box(Modifier.matchParentSize().then(dibujoFijo))
        bloques.forEach { b ->
            val alMantener = { mantenerBloque(b.id) }
            b.campos.forEach { c ->
                key(c.id) {
                    CampoEnHoja(c, prefijo, campos, estilos, anchoPx, altoPx, campoActivo, pedidoFoco, editor, onCampo, onEnfocar, alMantener, onFoto, fotoDe)
                }
            }
        }
        bloques.firstOrNull { it.id == bloqueElegido }?.let { b ->
            MarcoBloque(b, anchoPx, altoPx, onMover = { dx, dy -> onMoverBloque(b.id, dx, dy) }, onQuitar = { onQuitarBloque(b.id) })
        }
    }
}

/**
 * Marco del bloque elegido: se arrastra para moverlo y la ✕ de su esquina lo quita. Un toque
 * dentro no llega a la hoja.
 */
@Composable
private fun MarcoBloque(b: BloquePlantilla, anchoPx: Float, altoPx: Float, onMover: (Float, Float) -> Unit, onQuitar: () -> Unit) {
    val densidad = LocalDensity.current
    val mover by rememberUpdatedState(onMover)
    val margen = with(densidad) { 4.dp.toPx() }
    val accionMover = stringResource(R.string.diario_pl_mover_bloque)
    Box(
        Modifier
            .offset { IntOffset((b.x * anchoPx - margen).roundToInt(), (b.y * altoPx - margen).roundToInt()) }
            .size(with(densidad) { (b.ancho * anchoPx + margen * 2).toDp() }, with(densidad) { (b.alto * altoPx + margen * 2).toDp() })
            .background(ColorMarcoBloque.copy(alpha = 0.07f), RoundedCornerShape(6.dp))
            .border(2.dp, ColorMarcoBloque, RoundedCornerShape(6.dp))
            .pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(anchoPx, altoPx) {
                detectDragGestures { cambio, arrastre ->
                    cambio.consume()
                    mover(arrastre.x / anchoPx, arrastre.y / altoPx)
                }
            }
            .semantics { contentDescription = accionMover }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(40.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.diario_pl_quitar_bloque), onClick = onQuitar)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(26.dp).background(Color(0xFFE5484D), CircleShape)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.diario_pl_quitar_bloque), tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

private val ColorMarcoBloque = Color(0xFF3D7BF4)

// combinedClickable: mantener presionada una casilla, carita o estrella elige su bloque.
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CampoEnHoja(
    c: CampoPlantilla,
    prefijo: String,
    campos: Map<String, String>,
    estilos: Map<String, ElementoHoja>,
    anchoPx: Float,
    altoPx: Float,
    campoActivo: String?,
    pedidoFoco: Int,
    editor: EditorTexto,
    onCampo: (EscrituraCampo) -> Unit,
    onEnfocar: (String, ElementoHoja) -> Unit,
    onMantener: () -> Unit,
    onFoto: (String) -> Unit,
    fotoDe: @Composable (String, Dp, Modifier) -> Unit
) {
    val densidad = LocalDensity.current
    val pasoPx = c.alto * altoPx
    val clave = prefijo + c.id
    val lugar = Modifier
        .offset { IntOffset((c.x * anchoPx).roundToInt(), (c.y * altoPx).roundToInt()) }
        .size(with(densidad) { (c.ancho * anchoPx).toDp() }, with(densidad) { (pasoPx * c.lineas).toDp() })
    when (c.tipo) {
        // Títulos, subtítulos y nombres de sección: se escriben como un renglón más. Sin editar,
        // muestran el texto de la plantilla; lo escrito (o borrado del todo) queda en la hoja.
        TipoCampo.ETIQUETA -> {
            val original = stringResource(c.texto)
            // La base lleva el texto original: la barra (copiar, pegar) lo ve aunque no se haya editado.
            val base = estiloBaseCampo(c, clave, altoPx, densidad).copy(texto = original)
            val guardado = campos[clave]
            val valor = when (guardado) {
                null -> original
                Diario.ETIQUETA_VACIA -> ""
                else -> guardado
            }
            BloqueRenglones(
                id = clave, valor = valor, lineas = 1, pasoPx = pasoPx,
                estilo = estilos[clave] ?: base, base = base,
                activo = campoActivo == clave, pedidoFoco = pedidoFoco, editor = editor,
                onCampo = onCampo, onEnfocar = onEnfocar, onMantener = onMantener,
                modifier = lugar.semantics { if (c.grande) heading() },
                unaLinea = true
            )
        }
        TipoCampo.BLOQUE -> {
            val base = estiloBaseCampo(c, clave, altoPx, densidad)
            BloqueRenglones(
                id = clave, valor = campos[clave].orEmpty(), lineas = c.lineas, pasoPx = pasoPx,
                estilo = estilos[clave] ?: base, base = base,
                activo = campoActivo == clave, pedidoFoco = pedidoFoco, editor = editor,
                onCampo = onCampo, onEnfocar = onEnfocar, onMantener = onMantener, modifier = lugar
            )
        }
        TipoCampo.CASILLA -> {
            val marcada = campos[clave] == "1"
            val inicio = with(densidad) { inicioTextoCasilla(pasoPx).toDp() }
            val lado = with(densidad) { (pasoPx * 0.55f).toDp() }
            val estado = stringResource(if (marcada) R.string.diario_pl_marcada else R.string.diario_pl_sin_marcar)
            val accion = stringResource(R.string.diario_pl_casilla)
            val idTexto = clave + "_t"
            val base = estiloBaseCampo(c, idTexto, altoPx, densidad)
            Box(lugar) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(with(densidad) { pasoPx.toDp() } * 0.8f)
                        .clip(RoundedCornerShape(6.dp))
                        .combinedClickable(role = Role.Checkbox, onClickLabel = accion, onLongClick = onMantener) { onCampo(EscrituraCampo(clave, if (marcada) "" else "1")) }
                        .semantics { stateDescription = estado }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(lado)
                            .background(if (marcada) Color(0xFF8FD3B0) else Color.White, RoundedCornerShape(4.dp))
                            .border(1.5.dp, if (marcada) Color(0xFF5DB88A) else Color(0xFFBDB6AC), RoundedCornerShape(4.dp))
                    ) {
                        if (marcada) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(lado * 0.8f))
                    }
                }
                val propio = estilos[idTexto] ?: base
                BloqueRenglones(
                    id = idTexto, valor = campos[idTexto].orEmpty(), lineas = 1, pasoPx = pasoPx,
                    // Marcada: su texto se ve tachado y más suave.
                    estilo = if (marcada) propio.copy(tachado = true, color = 0xFF9C968E) else propio, base = base,
                    activo = campoActivo == idTexto, pedidoFoco = pedidoFoco, editor = editor,
                    onCampo = onCampo, onEnfocar = onEnfocar, onMantener = onMantener,
                    modifier = Modifier.padding(start = inicio).fillMaxSize()
                )
            }
        }
        TipoCampo.ANIMO -> {
            val elegido = AnimoDiario.deId(campos[clave])
            Row(lugar, verticalAlignment = Alignment.CenterVertically) {
                // Solo los 5 de siempre: el renglón de la plantilla tiene lugar justo para ellos.
                AnimoDiario.DE_PLANTILLA.forEach { a ->
                    val es = a == elegido
                    val nombre = stringResource(a.texto)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(if (es) Amarillo else Color.Transparent)
                            .combinedClickable(role = Role.RadioButton, onClickLabel = nombre, onLongClick = onMantener) { onCampo(EscrituraCampo(clave, if (es) "" else a.id)) }
                            .semantics {
                                contentDescription = nombre
                                selected = es
                            }
                    ) {
                        Text(a.emoji, fontSize = with(densidad) { (pasoPx * 0.5f).toSp() })
                    }
                }
            }
        }
        TipoCampo.FOTO -> {
            val nombre = campos[clave]?.takeIf { it.startsWith(Diario.PREFIJO_FOTO_CAMPO) }
                ?.removePrefix(Diario.PREFIJO_FOTO_CAMPO)?.ifEmpty { null }
            val alto = with(densidad) { (pasoPx * c.lineas).toDp() }
            val accion = stringResource(if (nombre == null) R.string.diario_pl_v_poner_foto else R.string.diario_pl_v_cambiar_foto)
            Box(
                contentAlignment = Alignment.Center,
                modifier = lugar
                    .clip(RoundedCornerShape(2.dp))
                    .combinedClickable(role = Role.Button, onClickLabel = accion, onLongClick = onMantener) { onFoto(clave) }
            ) {
                if (nombre != null) {
                    fotoDe(nombre, alto, Modifier.fillMaxSize())
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Outlined.AddPhotoAlternate, contentDescription = accion,
                            tint = TintaEtiqueta.copy(alpha = 0.55f), modifier = Modifier.size(min(alto.value * 0.35f, 40f).dp)
                        )
                    }
                }
            }
        }
        TipoCampo.ESTRELLAS -> {
            val elegidas = campos[clave]?.toIntOrNull()?.coerceIn(0, 5) ?: 0
            Row(lugar, verticalAlignment = Alignment.CenterVertically) {
                for (k in 1..5) {
                    val llena = k <= elegidas
                    val nombre = stringResource(R.string.diario_pl_estrellas, k)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            // Tocar la última elegida las quita todas.
                            .combinedClickable(role = Role.RadioButton, onClickLabel = nombre, onLongClick = onMantener) {
                                onCampo(EscrituraCampo(clave, if (k == elegidas) "" else k.toString()))
                            }
                            .semantics {
                                contentDescription = nombre
                                selected = k == elegidas
                            }
                    ) {
                        Canvas(Modifier.fillMaxSize(0.8f)) {
                            val c = Offset(size.width / 2f, size.height / 2f)
                            val camino = estrellaCamino(c, size.minDimension / 2f)
                            if (llena) drawPath(camino, Color(0xFFFFC94D))
                            drawPath(camino, if (llena) Color(0xFFE5A92E) else Color(0xFFB8B2A9), style = Stroke(size.minDimension * 0.06f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Renglones para escribir como en un cuaderno: el interlineado es exactamente la distancia entre
 * las líneas dibujadas, el texto se apoya sobre ellas, baja solo al renglón siguiente al llegar
 * al borde derecho (o con Enter) y no pasa del último renglón (lo que no cabe no se acepta).
 *
 * Sin foco, una capa encima recibe los toques: tocar deja el cursor donde se tocó (o en el
 * renglón vacío tocado) y mantener presionado elige la plantilla para ajustarla. Con foco, el
 * campo recibe todo (elegir letras, mover el cursor) y el formato de la barra va a lo elegido.
 */
@Composable
private fun BloqueRenglones(
    id: String,
    valor: String,
    lineas: Int,
    pasoPx: Float,
    estilo: ElementoHoja,
    base: ElementoHoja,
    activo: Boolean,
    pedidoFoco: Int,
    editor: EditorTexto,
    onCampo: (EscrituraCampo) -> Unit,
    onEnfocar: (String, ElementoHoja) -> Unit,
    onMantener: () -> Unit,
    modifier: Modifier,
    /** Títulos y secciones: un solo renglón que no salta de línea (lo largo se corre de lado). */
    unaLinea: Boolean = false
) {
    val densidad = LocalDensity.current
    val teclado = LocalSoftwareKeyboardController.current
    var campo by remember { mutableStateOf(TextFieldValue(valor, TextRange(valor.length))) }
    // Lo escrito puede cambiar desde fuera (Deshacer, Pegar, Horario): se sigue sin perder el cursor.
    if (campo.text != valor) {
        campo = TextFieldValue(valor, TextRange(min(campo.selection.end, valor.length)))
    }
    // Último texto que cupo en los renglones (para devolver lo que se pase).
    val ultimoQueCabe = remember { arrayOf(valor) }
    var lineasUsadas by remember { mutableIntStateOf(1) }
    var disposicion by remember { mutableStateOf<TextLayoutResult?>(null) }
    var enfocado by remember { mutableStateOf(false) }
    val pedirFoco = remember { FocusRequester() }
    LaunchedEffect(pedidoFoco) { if (activo && pedidoFoco > 0) pedirFoco.requestFocus() }

    val pasoSp = with(densidad) { pasoPx.toSp() }
    // La letra no puede ser más alta que el renglón.
    val letraMax = with(densidad) { (pasoPx * 0.8f).toSp() }
    val estiloTexto = estiloTextoDe(estilo).copy(
        fontSize = min(estilo.tamano, letraMax.value).sp,
        lineHeight = pasoSp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Bottom, LineHeightStyle.Trim.None)
    )
    // Con la letra apoyada abajo del renglón, se baja apenas para que la base quede sobre la línea.
    val ajustePx = pasoPx * 0.08f
    val ajuste = with(densidad) { ajustePx.toDp() }
    val transformacion = remember(estilo) { TransformacionTexto(estilo) }
    // Máquina de escribir: sonido por tecla y cursor para el riel y la lámpara.
    val campoMaquina = rememberCampoMaquina("campo:$id")
    campoMaquina.Cursor(campo.selection.end, transformacion, campo.text)

    /** Deja el cursor en [texto] en [posicion] y le da el foco al campo. */
    fun escribirDesde(texto: String, posicion: Int) {
        campo = TextFieldValue(texto, TextRange(posicion.coerceIn(0, texto.length)))
        if (texto != valor) onCampo(EscrituraCampo(id, texto, cursor = posicion, base = base))
        pedirFoco.requestFocus()
        teclado?.show()
    }

    /** Toque en el renglón [k] (desde arriba): baja el cursor hasta ahí agregando saltos de línea. */
    fun bajarA(k: Int) {
        val texto = campo.text + "\n".repeat((k - lineasUsadas + 1).coerceAtLeast(0))
        escribirDesde(texto, texto.length)
    }

    Box(modifier) {
        BasicTextField(
            value = campo,
            onValueChange = { nuevo ->
                val texto = nuevo.text.take(Diario.MAX_CAMPO)
                val cambio = texto != campo.text
                campo = nuevo.copy(text = texto)
                if (cambio) {
                    campoMaquina.teclear()
                    val pendiente = editor.tomarPendiente(id)
                    if (texto != valor) onCampo(EscrituraCampo(id, texto, pendiente, nuevo.selection.end, base))
                }
                if (enfocado) editor.informar(id, nuevo.selection, cambio)
            },
            textStyle = estiloTexto,
            cursorBrush = SolidColor(Color(estilo.color)),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            singleLine = unaLinea,
            visualTransformation = transformacion,
            onTextLayout = { r ->
                disposicion = r
                campoMaquina.alDisenar(r)
                if (r.lineCount > lineas) {
                    // No cabe en los renglones: vuelve a lo último que cabía.
                    val previo = ultimoQueCabe[0]
                    if (campo.text != previo) {
                        campo = TextFieldValue(previo, TextRange(previo.length))
                        onCampo(EscrituraCampo(id, previo, cursor = previo.length, base = base))
                    }
                } else {
                    ultimoQueCabe[0] = campo.text
                    lineasUsadas = r.lineCount
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .offset(y = ajuste)
                .focusRequester(pedirFoco)
                .onFocusChanged {
                    enfocado = it.isFocused
                    campoMaquina.alFoco(it.isFocused)
                    if (it.isFocused) {
                        editor.informar(id, campo.selection, false)
                        onEnfocar(id, base)
                    }
                }
                .then(campoMaquina.modifier)
        )
        val pasoDp = with(densidad) { pasoPx.toDp() }
        if (!enfocado) {
            // Sin foco: tocar deja el cursor donde se tocó; mantener presionado ajusta la plantilla.
            Box(
                Modifier
                    .matchParentSize()
                    // Con las claves, el gesto usa siempre lo escrito y el formato actuales.
                    .pointerInput(lineas, pasoPx, valor, estilo, lineasUsadas, onMantener) {
                        detectTapGestures(
                            onLongPress = { onMantener() },
                            onTap = { pos ->
                                val k = (pos.y / pasoPx).toInt().coerceIn(0, lineas - 1)
                                val r = disposicion
                                if (k >= lineasUsadas || r == null) {
                                    bajarA(k)
                                } else {
                                    val visual = r.getOffsetForPosition(Offset(pos.x, pos.y - ajustePx))
                                    val enTexto = transformacion.filter(AnnotatedString(campo.text)).offsetMapping.transformedToOriginal(visual)
                                    escribirDesde(campo.text, enTexto)
                                }
                            }
                        )
                    }
            )
        } else {
            // Con foco: tocar un renglón vacío debajo del texto baja el cursor hasta ahí.
            for (k in lineasUsadas until lineas) {
                Box(
                    Modifier
                        .offset { IntOffset(0, (k * pasoPx).roundToInt()) }
                        .fillMaxWidth()
                        .height(pasoDp)
                        .pointerInput(k, lineasUsadas, valor) { detectTapGestures { bajarA(k) } }
                )
            }
        }
    }
}

// ════════════════════════ Catálogo ════════════════════════

private val FondoCatalogo = Color(0xFF1F1F22)
private val TextoCatalogo = Color(0xFFF2F2F2)
private val TextoCatalogoSuave = Color(0xFFA8A8AC)

@StringRes
private fun nombreDe(p: PlantillaNativa): Int = when (p) {
    PlantillaNativa.RUTINA_DIARIA -> R.string.diario_pl_rutina
    PlantillaNativa.NOTAS_RAYADAS -> R.string.diario_pl_notas
    PlantillaNativa.PLANIFICADOR -> R.string.diario_pl_planificador
    PlantillaNativa.REFLEXION -> R.string.diario_pl_reflexion
    PlantillaNativa.PUNTEADA -> R.string.diario_pl_punteada
    PlantillaNativa.POEMA -> R.string.diario_pl_poema
    PlantillaNativa.CARTA -> R.string.diario_pl_carta
    PlantillaNativa.MI_DIA -> R.string.diario_pl_mi_dia
    PlantillaNativa.LISTAS_PASTEL -> R.string.diario_pl_listas
    PlantillaNativa.BIENESTAR -> R.string.diario_pl_bienestar
    PlantillaNativa.RUTINA_HORIZONTAL -> R.string.diario_pl_rutina_horizontal
    PlantillaNativa.SEMANA_HORIZONTAL -> R.string.diario_pl_semana
    PlantillaNativa.METAS_HORIZONTAL -> R.string.diario_pl_metas_habitos
    PlantillaNativa.ESCALERA_METAS -> R.string.diario_pl_escalera
    PlantillaNativa.SENDERO_METAS -> R.string.diario_pl_sendero
    PlantillaNativa.METAS_AREAS -> R.string.diario_pl_areas
    PlantillaNativa.LISTA_METAS -> R.string.diario_pl_lista_metas
    PlantillaNativa.DESTINOS_SONADOS -> R.string.diario_pl_v_destinos
    PlantillaNativa.ITINERARIO -> R.string.diario_pl_v_itinerario
    PlantillaNativa.BITACORA_RUTA -> R.string.diario_pl_v_bitacora
    PlantillaNativa.LISTA_MALETA -> R.string.diario_pl_v_maleta
    PlantillaNativa.GASTOS_VIAJE -> R.string.diario_pl_v_gastos
    PlantillaNativa.POSTAL_RECUERDO -> R.string.diario_pl_v_postal
}

/**
 * Categorías del catálogo y sus plantillas. Cada orientación muestra solo las suyas (y se
 * omiten las categorías que quedan vacías).
 */
private val CATEGORIAS: List<Pair<Int, List<PlantillaNativa>>> = listOf(
    // Escritura, siempre de primera.
    R.string.diario_pl_cat_escritura to listOf(PlantillaNativa.POEMA, PlantillaNativa.CARTA),
    R.string.diario_pl_cat_cuaderno to listOf(
        PlantillaNativa.MI_DIA, PlantillaNativa.LISTAS_PASTEL, PlantillaNativa.BIENESTAR,
        PlantillaNativa.RUTINA_HORIZONTAL, PlantillaNativa.SEMANA_HORIZONTAL, PlantillaNativa.METAS_HORIZONTAL
    ),
    R.string.diario_pl_cat_metas_anio to listOf(
        PlantillaNativa.ESCALERA_METAS, PlantillaNativa.SENDERO_METAS, PlantillaNativa.METAS_AREAS, PlantillaNativa.LISTA_METAS
    ),
    R.string.diario_pl_cat_viajes to listOf(
        PlantillaNativa.DESTINOS_SONADOS, PlantillaNativa.ITINERARIO, PlantillaNativa.BITACORA_RUTA,
        PlantillaNativa.LISTA_MALETA, PlantillaNativa.GASTOS_VIAJE, PlantillaNativa.POSTAL_RECUERDO
    ),
    R.string.diario_pl_cat_rutina to listOf(PlantillaNativa.RUTINA_DIARIA, PlantillaNativa.PLANIFICADOR),
    R.string.diario_pl_cat_notas to listOf(PlantillaNativa.NOTAS_RAYADAS, PlantillaNativa.PUNTEADA),
    R.string.diario_pl_cat_reflexion to listOf(PlantillaNativa.REFLEXION)
)

/** Una plantilla de la app en miniatura (con todos sus bloques). */
private fun DrawScope.disenoEnMiniatura(d: DisenoPlantilla, bloques: List<BloquePlantilla> = d.bloques) {
    d.fijo(this)
    bloques.forEach { b ->
        b.dibujo(this)
        renglonesDe(b.campos)
        extrasMini(b.campos)
    }
}

/**
 * Catálogo de plantillas (hoja inferior oscura). Arriba se elige la orientación: Vertical 9:16
 * o Horizontal (empieza en la de la hoja actual, [hojaHorizontal]) y se ven las plantillas de
 * esa orientación. [onNativa] recibe la plantilla (null = hoja en blanco) y la orientación
 * elegida: si no es la de la hoja actual, quien llama crea una hoja nueva. "Mis plantillas"
 * trae "Guardar hoja como plantilla" ([onGuardarHoja]) y las de la persona: tocarla la pone en
 * la hoja ([onPropia]); su menú la usa en una hoja nueva, la renombra o la elimina.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogoPlantillas(
    actual: PlantillaNativa?,
    hojaHorizontal: Boolean,
    propias: List<PlantillaHoja>,
    onNativa: (PlantillaNativa?, horizontal: Boolean) -> Unit,
    onPropia: (PlantillaHoja) -> Unit,
    onPropiaHojaNueva: (PlantillaHoja) -> Unit,
    onRenombrarPropia: (PlantillaHoja) -> Unit,
    onEliminarPropia: (PlantillaHoja) -> Unit,
    onGuardarHoja: () -> Unit,
    onCerrar: () -> Unit
) {
    var porEliminar by remember { mutableStateOf<PlantillaHoja?>(null) }
    var horizontal by rememberSaveable { mutableStateOf(hojaHorizontal) }
    ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = FondoCatalogo,
        contentColor = TextoCatalogo
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp)
        ) {
            Text(
                stringResource(R.string.diario_plantillas), color = TextoCatalogo, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() }
            )
            Text(
                stringResource(R.string.diario_pl_ayuda), color = TextoCatalogoSuave, fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )

            // ── Orientación: Vertical 9:16 u Horizontal ──
            SelectorOrientacion(horizontal, onCambiar = { horizontal = it })
            if (horizontal != hojaHorizontal) {
                Text(
                    stringResource(R.string.diario_pl_orientacion_nueva), color = Color(0xFFFFE08A), fontSize = 13.sp,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp)
                )
            }

            // ── Mis plantillas: primero, con su acción ──
            TituloCatalogo(stringResource(R.string.diario_pl_cat_mias))
            Text(
                stringResource(if (propias.isEmpty()) R.string.diario_pl_mias_vacio else R.string.diario_plantillas_ayuda),
                color = TextoCatalogoSuave, fontSize = 13.sp,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            ) {
                AccionCatalogo(stringResource(R.string.diario_arm_guardar_hoja), Icons.Outlined.Save, onGuardarHoja)
                propias.asReversed().forEach { p ->
                    key(p.id) {
                        MiniaturaPropia(
                            p,
                            onClick = { onPropia(p) },
                            onHojaNueva = { onPropiaHojaNueva(p) },
                            onRenombrar = { onRenombrarPropia(p) },
                            onEliminar = { porEliminar = p }
                        )
                    }
                }
            }

            CATEGORIAS.forEach { (titulo, todas) ->
                val lista = todas.filter { it.horizontal == horizontal }
                if (lista.isEmpty()) return@forEach
                TituloCatalogo(stringResource(titulo))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                ) {
                    lista.forEach { p ->
                        Miniatura(
                            stringResource(nombreDe(p)), elegida = p == actual && horizontal == hojaHorizontal,
                            horizontal = horizontal, onClick = { onNativa(p, horizontal) }
                        ) { disenoEnMiniatura(disenoDe(p)) }
                    }
                }
            }
            TituloCatalogo(stringResource(R.string.diario_pl_cat_otras))
            Row(Modifier.padding(horizontal = 20.dp)) {
                Miniatura(
                    stringResource(R.string.diario_pl_blanco), elegida = actual == null && horizontal == hojaHorizontal,
                    horizontal = horizontal, onClick = { onNativa(null, horizontal) }
                ) { }
            }
        }
    }
    porEliminar?.let { p ->
        AlertDialog(
            onDismissRequest = { porEliminar = null },
            title = { Text(stringResource(R.string.diario_plantilla_eliminar, p.nombre)) },
            text = { Text(stringResource(R.string.diario_pl_eliminar_mensaje)) },
            confirmButton = {
                BotonTextoVivo(onClick = { porEliminar = null; onEliminarPropia(p) }) {
                    Text(stringResource(R.string.diario_pl_eliminar), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { BotonTextoVivo(onClick = { porEliminar = null }) { Text(stringResource(R.string.inicio_cancelar)) } }
        )
    }
}

/** Tarjeta de acción del catálogo ("Crear plantilla", "Guardar hoja como plantilla"), del tamaño de una miniatura. */
@Composable
private fun AccionCatalogo(nombre: String, icono: ImageVector, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(104.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(96.dp)
                .height(150.dp)
                .clip(RoundedCornerShape(6.dp))
                .border(1.5.dp, TextoCatalogoSuave, RoundedCornerShape(6.dp))
        ) {
            Icon(icono, contentDescription = null, tint = TextoCatalogo, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(nombre, color = TextoCatalogo, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 14.sp)
    }
}

/** Una plantilla de la persona en el catálogo: su miniatura y un menú (hoja nueva, renombrar, eliminar). */
@Composable
private fun MiniaturaPropia(
    p: PlantillaHoja,
    onClick: () -> Unit,
    onHojaNueva: () -> Unit,
    onRenombrar: () -> Unit,
    onEliminar: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Miniatura(p.nombre, elegida = false, horizontal = p.hoja.horizontal, onClick = onClick) { hojaEnMiniatura(p.hoja) }
        Box(Modifier.align(Alignment.TopEnd)) {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(26.dp).clip(CircleShape).background(Color(0xCC1F1F22))
                ) {
                    Icon(
                        Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.diario_pl_opciones, p.nombre),
                        tint = TextoCatalogo, modifier = Modifier.size(18.dp)
                    )
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.diario_pl_hoja_nueva)) }, onClick = { menu = false; onHojaNueva() })
                DropdownMenuItem(text = { Text(stringResource(R.string.diario_pl_renombrar)) }, onClick = { menu = false; onRenombrar() })
                DropdownMenuItem(text = { Text(stringResource(R.string.diario_pl_eliminar)) }, onClick = { menu = false; onEliminar() })
            }
        }
    }
}

/**
 * Una hoja (la de una plantilla propia) en miniatura: fondo dibujado, plantillas en su lugar y
 * tamaño, textos como barritas, formas y dibujos.
 */
private fun DrawScope.hojaEnMiniatura(h: PaginaDiario) {
    val fondo = h.fondo
    val tipoFondo = fondo?.tipo
    if (fondo != null && tipoFondo != null) {
        dibujarFondo(tipoFondo, fondo.mono)
        // La opacidad del fondo es sobre papel blanco.
        if (fondo.opacidad < 1f) drawRect(Color.White.copy(alpha = 1f - fondo.opacidad))
    }
    h.plantillas.forEach { pl ->
        val d = disenoDe(pl.tipo)
        withTransform({
            translate(pl.x * size.width, pl.y * size.height)
            scale(pl.escala, pl.escala, pivot = Offset.Zero)
        }) { disenoEnMiniatura(d, d.colocado(pl.bloques)) }
    }
    h.elementos.forEach { el ->
        val x = el.x * size.width
        val y = el.y * size.height
        val w = el.ancho * size.width
        when (el.tipo) {
            TipoElemento.TEXTO -> {
                val alto = (el.tamano / 160f * size.width).coerceIn(2f, size.height * 0.05f)
                drawRoundRect(
                    Color(el.color).copy(alpha = 0.45f), Offset(x, y + alto * 0.3f),
                    Size(w * 0.85f, alto), CornerRadius(alto / 2f)
                )
            }
            TipoElemento.FORMA -> el.forma?.let { f ->
                val alto = w * el.proporcion
                inset(x, y, size.width - x - w, size.height - y - alto) {
                    dibujarForma(f, el.relleno?.let { Color(it) }, Color(el.color), 1.5f)
                }
            }
            TipoElemento.STICKER -> StickerNativo.deId(el.sticker)?.let { st ->
                val alto = w * el.proporcion
                rotate(el.giro, Offset(x + w / 2f, y + alto / 2f)) {
                    inset(x, y, size.width - x - w, size.height - y - alto) { dibujarSticker(st) }
                }
            } // (los emojis no se ven en la miniatura)
            TipoElemento.IMAGEN -> Unit // las plantillas no guardan fotos
            TipoElemento.MUSICA -> miniaturaMusica(el, x, y, w)
            TipoElemento.AUDIO -> Unit // las plantillas no guardan notas de voz
        }
    }
    h.trazos.forEach { t ->
        val camino = Path()
        for (k in 0 until t.puntos.size / 2) {
            val px = t.puntos[2 * k] * size.width
            val py = t.puntos[2 * k + 1] * size.height
            if (k == 0) camino.moveTo(px, py) else camino.lineTo(px, py)
        }
        drawPath(camino, Color(t.color), style = Stroke((t.grosor * size.width).coerceAtLeast(1f), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Vertical 9:16 | Horizontal, como dos pestañas. */
@Composable
private fun SelectorOrientacion(horizontal: Boolean, onCambiar: (Boolean) -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF2C2C30))
            .padding(4.dp)
    ) {
        listOf(false to R.string.diario_pl_vertical, true to R.string.diario_pl_horizontal).forEach { (h, texto) ->
            val elegido = h == horizontal
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (elegido) Color(0xFFFFE08A) else Color.Transparent)
                    .clickable(role = Role.Tab) { onCambiar(h) }
                    .semantics { selected = elegido }
            ) {
                // Iconito de la hoja en su orientación.
                Box(
                    Modifier
                        .size(if (h) 18.dp else 11.dp, if (h) 11.dp else 18.dp)
                        .border(1.5.dp, if (elegido) Color(0xFF2B2B2B) else TextoCatalogo, RoundedCornerShape(2.dp))
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(texto), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = if (elegido) Color(0xFF2B2B2B) else TextoCatalogo
                )
            }
        }
    }
}

@Composable
private fun TituloCatalogo(texto: String) {
    Text(
        texto, color = TextoCatalogo, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp).semantics { heading() }
    )
}

/** Tarjeta del catálogo: la hoja en miniatura (papel blanco, vertical u horizontal) y su nombre. */
@Composable
private fun Miniatura(nombre: String, elegida: Boolean, onClick: () -> Unit, horizontal: Boolean = false, dibujo: DrawScope.() -> Unit) {
    // Horizontal: 16:9 del mismo alto aproximado de lectura (más ancha).
    val ancho = if (horizontal) 168.dp else 96.dp
    val alto = if (horizontal) 94.5.dp else 150.dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(ancho + 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = nombre, onClick = onClick)
            .semantics { selected = elegida }
            .padding(4.dp)
    ) {
        Canvas(
            Modifier
                .width(ancho)
                .height(alto)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White)
                .border(if (elegida) 3.dp else 0.dp, if (elegida) Color(0xFFFFE08A) else Color.Transparent, RoundedCornerShape(6.dp))
        ) { dibujo() }
        Spacer(Modifier.height(6.dp))
        Text(nombre, color = TextoCatalogo, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 14.sp)
    }
}

/** En miniatura, las etiquetas, casillas y caritas se insinúan con formas simples. */
private fun DrawScope.extrasMini(campos: List<CampoPlantilla>) {
    campos.forEach { c ->
        val x = c.x * size.width
        val y = c.y * size.height
        val h = c.alto * size.height
        when (c.tipo) {
            TipoCampo.ETIQUETA -> {
                val w = c.ancho * size.width * (if (c.grande) 0.5f else 0.35f)
                val x0 = if (c.grande) x + (c.ancho * size.width - w) / 2f else x
                drawRoundRect(TintaEtiqueta.copy(alpha = 0.55f), Offset(x0, y + h * 0.3f), Size(w, h * 0.4f), CornerRadius(h * 0.2f))
            }
            TipoCampo.CASILLA -> drawRoundRect(
                Color(0xFFBDB6AC), Offset(x + h * 0.15f, y + h * 0.25f), Size(h * 0.5f, h * 0.5f), CornerRadius(1.5f), style = Stroke(1.2f)
            )
            TipoCampo.ANIMO -> repeat(5) { i ->
                val paso = c.ancho * size.width / 5f
                drawCircle(Color(0xFFFFD66B), min(h * 0.28f, paso * 0.4f), Offset(x + paso * (i + 0.5f), y + h / 2f))
            }
            TipoCampo.ESTRELLAS -> repeat(5) { i ->
                val paso = c.ancho * size.width / 5f
                drawPath(estrellaCamino(Offset(x + paso * (i + 0.5f), y + h / 2f), min(h * 0.4f, paso * 0.4f)), Color(0xFFB8B2A9), style = Stroke(1f))
            }
            // Marco de foto: ya se ve gris en el dibujo del bloque.
            TipoCampo.FOTO -> Unit
            // Títulos sin renglón (poema, carta): una barrita donde iría el texto.
            TipoCampo.BLOQUE -> if (c.grande && !c.renglon) {
                val w = c.ancho * size.width * 0.6f
                val x0 = if (c.alineacion == AlineacionTexto.CENTRO) x + (c.ancho * size.width - w) / 2f else x
                drawRoundRect(TintaEtiqueta.copy(alpha = 0.55f), Offset(x0, y + h * 0.35f), Size(w, h * 0.3f), CornerRadius(h * 0.15f))
            }
        }
    }
}
