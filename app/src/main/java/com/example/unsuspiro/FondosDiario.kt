package com.example.unsuspiro

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// Fondos de las hojas de Journaling, dibujados en código (no pesan en el APK). Todo se mide en
// proporción a la hoja, así se ven igual en cualquier pantalla y en las miniaturas del panel.
// No usa ni cambia el tema global de la app.

/** Lado máximo (px) con que se carga una foto de fondo. */
private const val LADO_FONDO = AlmacenDiario.LADO_MAX_PANTALLA

// ════════════════════════ En la hoja ════════════════════════

/**
 * El fondo de la hoja, debajo de todo (plantillas, textos, fotos, formas y dibujos), con su
 * opacidad sobre el papel blanco. No recibe toques.
 */
@Composable
internal fun CapaFondo(fondo: FondoHoja, archivoDe: (String) -> File?, modifier: Modifier = Modifier) {
    Box(modifier.graphicsLayer { alpha = fondo.opacidad }) {
        val imagen = fondo.imagen
        if (imagen != null) {
            FotoFondo(archivoDe(imagen), Modifier.fillMaxSize())
        } else {
            val tipo = fondo.tipo ?: return@Box
            val mono = fondo.mono
            // La capa guarda el dibujo: solo se vuelve a dibujar si cambia el tamaño o el fondo.
            Spacer(Modifier.fillMaxSize().graphicsLayer { }.drawBehind { dibujarFondo(tipo, mono) })
        }
    }
}

/** Foto de fondo que cubre la hoja (recortada sin deformarse). Si no se puede leer, no se ve nada. */
@Composable
private fun FotoFondo(archivo: File?, modifier: Modifier) {
    // De la caché si ya se leyó (al volver a la hoja o girar, aparece enseguida).
    val imagen by produceState(archivo?.let { AlmacenDiario.imagenEnCache(it, LADO_FONDO) }?.asImageBitmap(), archivo) {
        value = withContext(Dispatchers.IO) {
            archivo?.let { AlmacenDiario.cargarImagen(it, LADO_FONDO) }?.asImageBitmap()
        }
    }
    imagen?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier) }
}

// ════════════════════════ Dibujos ════════════════════════

internal fun DrawScope.dibujarFondo(tipo: FondoNativo, mono: Float = 1f) {
    when (tipo) {
        FondoNativo.PERGAMINO -> pergamino()
        FondoNativo.ORNAMENTAL -> ornamental()
        FondoNativo.KRAFT -> kraft()
        FondoNativo.ATARDECER -> atardecer()
        FondoNativo.NOCHE -> noche()
        FondoNativo.BOTANICO -> botanico()
        FondoNativo.SEPIA -> sepia()
        FondoNativo.LUNA_SOL -> lunaSol()
        FondoNativo.LLUVIA -> lluvia()
        FondoNativo.CAFE -> cafe()
        FondoNativo.AURORA -> aurora()
        FondoNativo.OSCURO_FILO -> oscuroFilo()
        FondoNativo.PAPEL_VINO -> papelVino(mono)
    }
}

/** Repite [dibujo] (hecho para la esquina de arriba a la izquierda) en las cuatro esquinas, en espejo. */
private fun DrawScope.enCuatroEsquinas(dibujo: DrawScope.() -> Unit) {
    dibujo()
    scale(-1f, 1f, pivot = center) { dibujo() }
    scale(1f, -1f, pivot = center) { dibujo() }
    scale(-1f, -1f, pivot = center) { dibujo() }
}

/** Destello de cuatro puntas (estrellita) centrado en [c]. */
private fun DrawScope.destello(color: Color, c: Offset, r: Float) {
    val k = r * 0.22f
    drawPath(Path().apply {
        moveTo(c.x, c.y - r)
        quadraticTo(c.x + k, c.y - k, c.x + r, c.y)
        quadraticTo(c.x + k, c.y + k, c.x, c.y + r)
        quadraticTo(c.x - k, c.y + k, c.x - r, c.y)
        quadraticTo(c.x - k, c.y - k, c.x, c.y - r)
        close()
    }, color)
}

/**
 * Espiral que empieza afuera (en el ángulo [inicio], radianes) y se enrolla hacia [c] en
 * [vueltas] vueltas. [horaria] = sentido de las agujas del reloj. Devuelve el camino y su punto
 * de partida (para unirle un tallo).
 */
private fun espiral(c: Offset, r: Float, vueltas: Float, horaria: Boolean, inicio: Float): Pair<Path, Offset> {
    val pasos = (vueltas * 48).roundToInt().coerceAtLeast(8)
    val signo = if (horaria) 1f else -1f
    val path = Path()
    var primero = Offset.Zero
    for (i in 0..pasos) {
        val t = i / pasos.toFloat()
        val ang = inicio + signo * t * vueltas * 2f * PI.toFloat()
        val radio = r * (1f - 0.85f * t)
        val p = Offset(c.x + cos(ang) * radio, c.y + sin(ang) * radio)
        if (i == 0) {
            path.moveTo(p.x, p.y)
            primero = p
        } else {
            path.lineTo(p.x, p.y)
        }
    }
    return path to primero
}

/** Manchitas al azar (siempre las mismas: semilla fija) para dar textura de papel. */
private fun DrawScope.motas(semilla: Int, cantidad: Int, color: Color, radioMin: Float, radioMax: Float) {
    val azar = Random(semilla)
    repeat(cantidad) {
        drawCircle(
            color.copy(alpha = color.alpha * (0.4f + azar.nextFloat() * 0.6f)),
            radioMin + azar.nextFloat() * (radioMax - radioMin),
            Offset(azar.nextFloat() * size.width, azar.nextFloat() * size.height)
        )
    }
}

/** Bordes más oscuros, como papel envejecido. */
private fun DrawScope.vineta(borde: Color, fuerza: Float = 0.62f) {
    drawRect(
        Brush.radialGradient(
            0f to Color.Transparent, fuerza to Color.Transparent, 1f to borde,
            center = center, radius = size.maxDimension * 0.72f
        )
    )
}

// ───────── 1) Pergamino con filigranas ─────────

private val TintaPergamino = Color(0xFF6E4A2A)

private fun DrawScope.pergamino() {
    drawRect(Color(0xFFF2E3C4))
    vineta(Color(0x40A0743A))
    motas(11, 180, Color(0x16805A2A), 0.6f, size.minDimension * 0.006f)
    val u = size.minDimension * 0.2f
    val m = size.minDimension * 0.045f
    val grosor = (u * 0.035f).coerceAtLeast(1.5f)
    val trazo = Stroke(grosor, cap = StrokeCap.Round)
    enCuatroEsquinas {
        // Un brazo a lo largo del borde de arriba, terminado en voluta, y su espejo en diagonal
        // (a lo largo del borde izquierdo): la voluta de la esquina queda como un lazo.
        fun p(x: Float, y: Float, girar: Boolean) = if (girar) Offset(m + y * u, m + x * u) else Offset(m + x * u, m + y * u)
        for (girar in listOf(false, true)) {
            val brazo = Path().apply {
                val a = p(0.3f, 0.3f, girar); moveTo(a.x, a.y)
                val b1 = p(0.3f, 0.12f, girar); val b2 = p(0.55f, 0.1f, girar); val b3 = p(0.7f, 0.2f, girar)
                cubicTo(b1.x, b1.y, b2.x, b2.y, b3.x, b3.y)
                val c1 = p(0.85f, 0.3f, girar); val c2 = p(1.0f, 0.3f, girar); val c3 = p(1.15f, 0.22f, girar)
                cubicTo(c1.x, c1.y, c2.x, c2.y, c3.x, c3.y)
                val d1 = p(1.3f, 0.14f, girar); val d2 = p(1.32f, 0.38f, girar); val d3 = p(1.18f, 0.37f, girar)
                cubicTo(d1.x, d1.y, d2.x, d2.y, d3.x, d3.y)
                val e1 = p(1.08f, 0.36f, girar); val e2 = p(1.1f, 0.26f, girar); val e3 = p(1.17f, 0.28f, girar)
                cubicTo(e1.x, e1.y, e2.x, e2.y, e3.x, e3.y)
                // Rulo de la esquina.
                val f0 = p(0.3f, 0.3f, girar); moveTo(f0.x, f0.y)
                val f1 = p(0.15f, 0.3f, girar); val f2 = p(0.12f, 0.12f, girar); val f3 = p(0.24f, 0.1f, girar)
                cubicTo(f1.x, f1.y, f2.x, f2.y, f3.x, f3.y)
                // Rulito hacia adentro.
                val g0 = p(0.42f, 0.42f, girar); moveTo(g0.x, g0.y)
                val g1 = p(0.6f, 0.44f, girar); val g2 = p(0.62f, 0.62f, girar); val g3 = p(0.5f, 0.6f, girar)
                cubicTo(g1.x, g1.y, g2.x, g2.y, g3.x, g3.y)
            }
            drawPath(brazo, TintaPergamino, style = trazo)
        }
        drawCircle(TintaPergamino, grosor * 1.3f, Offset(m + 0.36f * u, m + 0.36f * u))
    }
    // Filetes finos entre las esquinas.
    val linea = Color(0xCC6E4A2A)
    val fino = (grosor * 0.45f).coerceAtLeast(1f)
    val y = m + 0.25f * u
    val x0 = m + 1.42f * u
    drawLine(linea, Offset(x0, y), Offset(size.width - x0, y), fino)
    drawLine(linea, Offset(x0, size.height - y), Offset(size.width - x0, size.height - y), fino)
    val x = m + 0.25f * u
    val y0 = m + 1.42f * u
    drawLine(linea, Offset(x, y0), Offset(x, size.height - y0), fino)
    drawLine(linea, Offset(size.width - x, y0), Offset(size.width - x, size.height - y0), fino)
}

// ───────── 2) Marco ornamental clásico ─────────

private val TintaOrnamento = Color(0xFF2A2A2A)

/** Filigrana de la esquina de arriba a la izquierda (la de abajo a la derecha es la misma girada). */
private fun DrawScope.filigrana() {
    val u = size.width * 0.3f
    val m = size.width * 0.04f
    fun p(x: Float, y: Float) = Offset(m + x * u, m + y * u)
    val tallo = Stroke((u * 0.018f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
    val fino = Stroke((u * 0.011f).coerceAtLeast(1f), cap = StrokeCap.Round)

    // Tallo que baja por la izquierda, ondulado.
    val principal = Path().apply {
        val a = p(0.12f, 0f); moveTo(a.x, a.y)
        val b1 = p(0.2f, 0.35f); val b2 = p(0.0f, 0.55f); val b3 = p(0.06f, 0.85f)
        cubicTo(b1.x, b1.y, b2.x, b2.y, b3.x, b3.y)
        val c1 = p(0.12f, 1.15f); val c2 = p(0.02f, 1.35f); val c3 = p(0.08f, 1.65f)
        cubicTo(c1.x, c1.y, c2.x, c2.y, c3.x, c3.y)
    }
    drawPath(principal, TintaOrnamento, style = tallo)
    // Línea fina que sigue por el borde izquierdo y otra por el de arriba.
    drawLine(TintaOrnamento, p(0.08f, 1.65f), Offset(m + 0.08f * u, size.height * 0.62f), fino.width)
    drawLine(TintaOrnamento, p(0.02f, 0.14f), Offset(size.width * 0.58f, m + 0.14f * u), fino.width)
    destello(TintaOrnamento, Offset(size.width * 0.6f, m + 0.14f * u), u * 0.05f)

    // Volutas unidas al tallo.
    data class Voluta(val desde: Offset, val control: Offset, val centro: Offset, val r: Float, val horaria: Boolean, val inicio: Float)
    listOf(
        Voluta(p(0.14f, 0.2f), p(0.35f, 0.05f), p(0.36f, 0.3f), 0.15f * u, true, -PI.toFloat() / 2f),
        Voluta(p(0.05f, 0.62f), p(0.25f, 0.55f), p(0.32f, 0.82f), 0.11f * u, false, PI.toFloat()),
        Voluta(p(0.07f, 1.2f), p(0.3f, 1.12f), p(0.26f, 1.35f), 0.075f * u, true, -PI.toFloat() / 2f)
    ).forEach { v ->
        val (rulo, inicio) = espiral(v.centro, v.r, 1.6f, v.horaria, v.inicio)
        drawPath(Path().apply {
            moveTo(v.desde.x, v.desde.y)
            quadraticTo(v.control.x, v.control.y, inicio.x, inicio.y)
        }, TintaOrnamento, style = fino)
        drawPath(rulo, TintaOrnamento, style = fino)
    }
    // Espinitas curvas.
    listOf(p(0.04f, 0.98f) to p(-0.03f, 1.05f), p(0.1f, 0.45f) to p(0.2f, 0.47f)).forEach { (a, b) ->
        drawPath(Path().apply {
            moveTo(a.x, a.y)
            quadraticTo((a.x + b.x) / 2f, a.y - u * 0.06f, b.x, b.y)
        }, TintaOrnamento, style = fino)
    }
    destello(TintaOrnamento, p(0.6f, 0.55f), u * 0.05f)
    destello(TintaOrnamento, p(0.22f, 1.85f), u * 0.04f)
}

private fun DrawScope.ornamental() {
    drawRect(Color(0xFFFDFCF9))
    filigrana()
    rotate(180f, pivot = center) { filigrana() }
}

// ───────── 3) Papel kraft natural ─────────

private fun DrawScope.kraft() {
    drawRect(Color(0xFFC9A57B))
    val azar = Random(23)
    val largo = size.minDimension * 0.03f
    repeat(260) { i ->
        val c = Offset(azar.nextFloat() * size.width, azar.nextFloat() * size.height)
        val ang = azar.nextFloat() * PI.toFloat()
        val l = largo * (0.3f + azar.nextFloat())
        val d = Offset(cos(ang) * l / 2f, sin(ang) * l / 2f)
        drawLine(if (i % 2 == 0) Color(0x1FFFFFFF) else Color(0x14000000), c - d, c + d, 1.2f)
    }
    motas(29, 120, Color(0x1A3E2A14), 0.6f, size.minDimension * 0.004f)
    vineta(Color(0x26583A1C), 0.7f)
}

// ───────── 4) Atardecer coral ─────────

private fun DrawScope.atardecer() {
    drawRect(Brush.verticalGradient(listOf(Color(0xFFFFE3CC), Color(0xFFFFC6B5), Color(0xFFF9BCCB))))
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0x66FFE2A8), Color.Transparent),
            center = Offset(size.width * 0.72f, size.height * 0.82f), radius = size.width * 0.45f
        ),
        radius = size.width * 0.45f, center = Offset(size.width * 0.72f, size.height * 0.82f)
    )
    // Dos nubes suaves.
    listOf(0.25f to 0.2f, 0.7f to 0.33f).forEach { (x, y) ->
        val c = Offset(size.width * x, size.height * y)
        val r = size.width * 0.07f
        drawOval(Color(0x40FFFFFF), Offset(c.x - r * 2f, c.y - r * 0.45f), Size(r * 4f, r * 0.9f))
    }
}

// ───────── 5) Noche estrellada ─────────

private fun DrawScope.noche() {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF141A36), Color(0xFF26285A), Color(0xFF34306A))))
    val azar = Random(37)
    val base = size.minDimension * 0.0025f
    repeat(150) {
        drawCircle(
            Color.White.copy(alpha = 0.25f + azar.nextFloat() * 0.6f),
            base * (0.5f + azar.nextFloat() * 1.2f),
            Offset(azar.nextFloat() * size.width, azar.nextFloat() * size.height)
        )
    }
    repeat(7) {
        destello(
            Color(0xFFFFF4D6).copy(alpha = 0.85f),
            Offset(azar.nextFloat() * size.width, azar.nextFloat() * size.height),
            size.minDimension * (0.012f + azar.nextFloat() * 0.012f)
        )
    }
    // Luna creciente arriba a la derecha.
    val r = size.width * 0.06f
    val c = Offset(size.width * 0.82f, size.height * 0.09f)
    val luna = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    val sombra = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(c.x + r * 0.45f, c.y - r * 0.2f), r * 0.95f)) }
    drawPath(Path().apply { op(luna, sombra, PathOperation.Difference) }, Color(0xFFF5EBC8))
}

// ───────── 6) Botánico suave ─────────

/** Ramita: tallo curvo desde [desde] en dirección [angulo] (grados) con hojas alternadas. */
private fun DrawScope.ramita(desde: Offset, angulo: Float, largo: Float, hojas: Int) {
    val rad = angulo * PI.toFloat() / 180f
    val fin = Offset(desde.x + cos(rad) * largo, desde.y + sin(rad) * largo)
    val curva = Offset((desde.x + fin.x) / 2f - sin(rad) * largo * 0.15f, (desde.y + fin.y) / 2f + cos(rad) * largo * 0.15f)
    drawPath(Path().apply {
        moveTo(desde.x, desde.y)
        quadraticTo(curva.x, curva.y, fin.x, fin.y)
    }, Color(0xFF8DA888), style = Stroke((largo * 0.012f).coerceAtLeast(1f), cap = StrokeCap.Round))
    val hoja = largo * 0.16f
    for (i in 1..hojas) {
        val t = i / (hojas + 1f)
        // Punto sobre la curva (Bézier cuadrática).
        val p = Offset(
            (1 - t) * (1 - t) * desde.x + 2 * (1 - t) * t * curva.x + t * t * fin.x,
            (1 - t) * (1 - t) * desde.y + 2 * (1 - t) * t * curva.y + t * t * fin.y
        )
        val lado = if (i % 2 == 0) 55f else -55f
        rotate(angulo + lado, pivot = p) {
            drawOval(Color(0xB3A9C2A0), Offset(p.x, p.y - hoja * 0.22f), Size(hoja, hoja * 0.44f))
        }
    }
    rotate(angulo, pivot = fin) {
        drawOval(Color(0xB3A9C2A0), Offset(fin.x - hoja * 0.1f, fin.y - hoja * 0.22f), Size(hoja, hoja * 0.44f))
    }
}

private fun DrawScope.botanico() {
    drawRect(Color(0xFFF7F2E4))
    val l = size.minDimension * 0.42f
    ramita(Offset(size.width * 1.02f, size.height * 0.02f), 145f, l, 6)
    ramita(Offset(size.width * 0.98f, size.height * -0.01f), 115f, l * 0.6f, 4)
    ramita(Offset(size.width * -0.02f, size.height * 0.99f), -35f, l, 6)
    ramita(Offset(size.width * 0.02f, size.height * 1.01f), -65f, l * 0.6f, 4)
    motas(41, 40, Color(0x1FA9C2A0), size.minDimension * 0.003f, size.minDimension * 0.008f)
}

// ───────── 7) Vintage sepia ─────────

private fun DrawScope.sepia() {
    drawRect(Color(0xFFE8D5AE))
    // Manchas grandes y tenues, como papel de archivo.
    val azar = Random(53)
    repeat(9) {
        val c = Offset(azar.nextFloat() * size.width, azar.nextFloat() * size.height)
        val r = size.minDimension * (0.08f + azar.nextFloat() * 0.18f)
        drawCircle(Brush.radialGradient(listOf(Color(0x1F8B6B43), Color.Transparent), center = c, radius = r), r, c)
    }
    motas(59, 140, Color(0x1A5A3E1E), 0.6f, size.minDimension * 0.005f)
    vineta(Color(0x66704A20), 0.55f)
    // Doble filete.
    val tinta = Color(0x998B6B43)
    val a = size.minDimension * 0.04f
    val b = size.minDimension * 0.052f
    drawRect(tinta, Offset(a, a), Size(size.width - 2 * a, size.height - 2 * a), style = Stroke(2f))
    drawRect(tinta, Offset(b, b), Size(size.width - 2 * b, size.height - 2 * b), style = Stroke(1f))
}

// ───────── 8) Luna y Sol (papel rasgado) ─────────

/** Florcita de 5 pétalos centrada en [c]. */
private fun DrawScope.flor(c: Offset, r: Float, petalo: Color, centro: Color) {
    for (k in 0 until 5) {
        val a = (k * 72f - 90f) * PI.toFloat() / 180f
        drawCircle(petalo, r * 0.52f, Offset(c.x + cos(a) * r * 0.55f, c.y + sin(a) * r * 0.55f))
    }
    drawCircle(centro, r * 0.36f, c)
}

/** Tallo con una hoja, de [base] hacia arriba hasta [alto] px. */
private fun DrawScope.tallo(base: Offset, alto: Float, color: Color) {
    val punta = Offset(base.x + alto * 0.08f, base.y - alto)
    drawPath(Path().apply {
        moveTo(base.x, base.y)
        quadraticTo(base.x - alto * 0.12f, base.y - alto * 0.5f, punta.x, punta.y)
    }, color, style = Stroke((alto * 0.04f).coerceAtLeast(1.5f), cap = StrokeCap.Round))
    val h = Offset(base.x - alto * 0.04f, base.y - alto * 0.45f)
    rotate(-35f, pivot = h) { drawOval(color, Offset(h.x, h.y - alto * 0.06f), Size(alto * 0.3f, alto * 0.12f)) }
}

/**
 * Borde rasgado de arriba abajo cerca de la mitad: x de cada punto (px) cada [paso] px. Zigzag
 * irregular pero siempre igual (semilla fija), así la hoja no cambia al volver a dibujarla.
 */
private fun DrawScope.bordeRasgado(semilla: Int, centro: Float, amplitud: Float, paso: Float): List<Offset> {
    val azar = Random(semilla)
    val puntos = mutableListOf<Offset>()
    var y = -paso
    var deriva = 0f
    var k = 0
    while (y <= size.height + paso) {
        // Deriva lenta (el corte serpentea) + diente corto alternado (fibras del papel).
        deriva = (deriva + (azar.nextFloat() - 0.5f) * amplitud * 0.5f).coerceIn(-amplitud * 2f, amplitud * 2f)
        val diente = (if (k % 2 == 0) 1f else -1f) * amplitud * (0.3f + azar.nextFloat() * 0.7f)
        puntos += Offset(centro + deriva + diente, y)
        y += paso * (0.6f + azar.nextFloat() * 0.8f)
        k++
    }
    return puntos
}

private fun DrawScope.lunaSol() {
    val w = size.width
    val h = size.height
    // ── Día (todo el fondo; la noche lo tapa a la izquierda) ──
    drawRect(Brush.verticalGradient(listOf(Color(0xFFFFF3E2), Color(0xFFFDE3D6), Color(0xFFF8CFD2))))
    val sol = Offset(w * 0.76f, h * 0.16f)
    val rSol = w * 0.085f
    drawCircle(Brush.radialGradient(listOf(Color(0x80FFD27A), Color.Transparent), center = sol, radius = rSol * 2.6f), rSol * 2.6f, sol)
    for (k in 0 until 12) {
        val a = k * 30f * PI.toFloat() / 180f
        drawLine(
            Color(0xB3FFB85C),
            Offset(sol.x + cos(a) * rSol * 1.3f, sol.y + sin(a) * rSol * 1.3f),
            Offset(sol.x + cos(a) * rSol * 1.65f, sol.y + sin(a) * rSol * 1.65f),
            (w * 0.008f).coerceAtLeast(1.5f), StrokeCap.Round
        )
    }
    drawCircle(Color(0xFFFFC46B), rSol, sol)
    // Lomas suaves y flores abajo.
    drawPath(Path().apply {
        moveTo(w * 0.4f, h)
        lineTo(w * 0.4f, h * 0.86f)
        quadraticTo(w * 0.7f, h * 0.8f, w, h * 0.85f)
        lineTo(w, h); close()
    }, Color(0xFFF4C3C6))
    val verde = Color(0xFF9DBF9A)
    val flores = listOf(
        Triple(0.62f, 0.93f, Color(0xFFF28DA6)), Triple(0.72f, 0.9f, Color(0xFFFFB47A)),
        Triple(0.82f, 0.94f, Color(0xFFE98AB8)), Triple(0.92f, 0.9f, Color(0xFFF7A1A1)),
        Triple(0.68f, 0.97f, Color(0xFFFFC98B)), Triple(0.88f, 0.98f, Color(0xFFF28DA6))
    )
    flores.forEach { (x, y, c) ->
        val base = Offset(w * x, h * (y + 0.04f))
        val alto = h * 0.06f
        tallo(base, alto, verde)
        flor(Offset(base.x + alto * 0.08f, base.y - alto), w * 0.03f, c, Color(0xFFFFE08A))
    }
    motas(71, 40, Color(0x26F28DA6), w * 0.003f, w * 0.007f)

    // ── Borde rasgado: fibras blancas + sombra, y la noche a la izquierda ──
    val paso = h * 0.018f
    val corte = bordeRasgado(61, w * 0.47f, w * 0.012f, paso)
    val fibra = bordeRasgado(67, w * 0.47f + w * 0.016f, w * 0.01f, paso)
    // Papel blanco que asoma entre el corte y la fibra (ancho irregular).
    drawPath(Path().apply {
        moveTo(0f, -paso)
        fibra.forEach { lineTo(maxOf(it.x, w * 0.47f), it.y) }
        lineTo(0f, h + paso); close()
    }, Color(0xFFFFFCF5))
    val noche = Path().apply {
        moveTo(0f, -paso)
        corte.forEach { lineTo(it.x, it.y) }
        lineTo(0f, h + paso); close()
    }
    // Sombra del borde sobre el papel.
    translate(left = w * 0.006f) { drawPath(noche, Color(0x22000000)) }
    clipPath(noche) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF141B3D), Color(0xFF233066), Color(0xFF34407A))))
        val azar = Random(73)
        repeat(70) {
            drawCircle(
                Color.White.copy(alpha = 0.3f + azar.nextFloat() * 0.6f),
                w * (0.002f + azar.nextFloat() * 0.003f),
                Offset(azar.nextFloat() * w * 0.55f, azar.nextFloat() * h * 0.7f)
            )
        }
        repeat(5) {
            destello(
                Color(0xFFFFF4D6).copy(alpha = 0.9f),
                Offset(azar.nextFloat() * w * 0.45f, azar.nextFloat() * h * 0.6f),
                w * (0.014f + azar.nextFloat() * 0.012f)
            )
        }
        // Luna creciente con su halo.
        val c = Offset(w * 0.2f, h * 0.15f)
        val r = w * 0.075f
        drawCircle(Brush.radialGradient(listOf(Color(0x40F5EBC8), Color.Transparent), center = c, radius = r * 2.4f), r * 2.4f, c)
        val luna = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
        val sombra = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(c.x + r * 0.45f, c.y - r * 0.2f), r * 0.95f)) }
        drawPath(Path().apply { op(luna, sombra, PathOperation.Difference) }, Color(0xFFF5EBC8))
        // Montañas en dos capas, con nieve en las cumbres de atrás.
        val atras = listOf(0f to 0.84f, 0.12f to 0.72f, 0.24f to 0.8f, 0.36f to 0.68f, 0.5f to 0.8f, 0.6f to 0.76f)
        drawPath(Path().apply {
            moveTo(0f, h)
            atras.forEach { (x, y) -> lineTo(w * x, h * y) }
            lineTo(w * 0.6f, h); close()
        }, Color(0xFF3D4C86))
        listOf(0.12f to 0.72f, 0.36f to 0.68f).forEach { (x, y) ->
            val cima = Offset(w * x, h * y)
            val d = w * 0.035f
            drawPath(Path().apply {
                moveTo(cima.x, cima.y)
                lineTo(cima.x + d, cima.y + d * 1.1f)
                lineTo(cima.x + d * 0.3f, cima.y + d * 0.8f)
                lineTo(cima.x - d * 0.2f, cima.y + d * 1.05f)
                lineTo(cima.x - d * 0.9f, cima.y + d * 1.0f)
                close()
            }, Color(0xCCE8ECF7))
        }
        drawPath(Path().apply {
            moveTo(0f, h)
            lineTo(0f, h * 0.88f)
            lineTo(w * 0.1f, h * 0.83f)
            lineTo(w * 0.22f, h * 0.9f)
            lineTo(w * 0.34f, h * 0.82f)
            lineTo(w * 0.48f, h * 0.9f)
            lineTo(w * 0.6f, h * 0.86f)
            lineTo(w * 0.6f, h); close()
        }, Color(0xFF242E5C))
    }
    // Filo del corte, un poco más oscuro.
    drawPath(Path().apply {
        corte.forEachIndexed { i, pt -> if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y) }
    }, Color(0x33141B3D), style = Stroke(1.2f))
}

// ───────── 9) Lluvia suave ─────────

private fun DrawScope.lluvia() {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFFB9C5D3), Color(0xFFCBD4DF), Color(0xFFE1E6EC))))
    // Bruma: manchas grandes y claras.
    val azar = Random(83)
    repeat(7) {
        val c = Offset(azar.nextFloat() * w, azar.nextFloat() * h)
        val r = size.minDimension * (0.25f + azar.nextFloat() * 0.3f)
        drawCircle(Brush.radialGradient(listOf(Color(0x33FFFFFF), Color.Transparent), center = c, radius = r), r, c)
    }
    // Gotas: rayitas inclinadas, finas y tenues.
    val largo = size.minDimension * 0.035f
    val inclinacion = Offset(-largo * 0.22f, largo)
    repeat(140) {
        val p0 = Offset(azar.nextFloat() * (w + largo) , azar.nextFloat() * h)
        val f = 0.5f + azar.nextFloat() * 0.7f
        drawLine(Color.White.copy(alpha = 0.18f + azar.nextFloat() * 0.25f), p0, p0 + inclinacion * f, 1.3f, StrokeCap.Round)
    }
    // Gotitas apoyadas (como en un vidrio).
    repeat(26) {
        val c = Offset(azar.nextFloat() * w, azar.nextFloat() * h)
        val r = size.minDimension * (0.005f + azar.nextFloat() * 0.008f)
        drawCircle(Color(0x40FFFFFF), r, c)
        drawCircle(Color(0x66FFFFFF), r * 0.35f, Offset(c.x - r * 0.3f, c.y - r * 0.35f))
    }
    repeat(5) {
        destello(Color(0x59FFFFFF), Offset(azar.nextFloat() * w, azar.nextFloat() * h), size.minDimension * 0.012f)
    }
}

// ───────── 10) Café y libreta ─────────

/** Grano de café de largo [l] en [c], girado [giro] grados. */
private fun DrawScope.granoCafe(c: Offset, l: Float, giro: Float) {
    rotate(giro, pivot = c) {
        drawOval(Color(0xB3704A2C), Offset(c.x - l / 2f, c.y - l * 0.33f), Size(l, l * 0.66f))
        drawPath(Path().apply {
            moveTo(c.x - l * 0.42f, c.y)
            cubicTo(c.x - l * 0.15f, c.y - l * 0.12f, c.x + l * 0.15f, c.y + l * 0.12f, c.x + l * 0.42f, c.y)
        }, Color(0x993E2614), style = Stroke((l * 0.06f).coerceAtLeast(1f), cap = StrokeCap.Round))
    }
}

private fun DrawScope.cafe() {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFFF6EBDA), Color(0xFFF0E0C8))))
    motas(89, 120, Color(0x1A6E4A2A), 0.6f, size.minDimension * 0.004f)
    // Renglones muy suaves y margen, como libreta.
    val paso = h * 0.045f
    var y = h * 0.1f
    while (y < h) {
        drawLine(Color(0x1F8B6B43), Offset(w * 0.06f, y), Offset(w * 0.94f, y), 1f)
        y += paso
    }
    drawLine(Color(0x33C0705A), Offset(w * 0.1f, 0f), Offset(w * 0.1f, h), 1.2f)
    // Aros de taza: arcos tenues e incompletos.
    val aro = Offset(w * 0.8f, h * 0.12f)
    val ra = w * 0.13f
    drawArc(Color(0x338B5A2B), 20f, 290f, false, Offset(aro.x - ra, aro.y - ra), Size(ra * 2f, ra * 2f), style = Stroke(w * 0.012f))
    drawArc(Color(0x1F8B5A2B), 200f, 120f, false, Offset(aro.x - ra * 0.92f, aro.y - ra * 0.92f), Size(ra * 1.84f, ra * 1.84f), style = Stroke(w * 0.006f))
    val aro2 = Offset(w * 0.18f, h * 0.9f)
    drawArc(Color(0x268B5A2B), 140f, 250f, false, Offset(aro2.x - ra * 0.8f, aro2.y - ra * 0.8f), Size(ra * 1.6f, ra * 1.6f), style = Stroke(w * 0.01f))
    // Salpicaduras de tinta/café.
    val azar = Random(97)
    repeat(10) {
        val c = Offset(aro.x + (azar.nextFloat() - 0.5f) * ra * 3f, aro.y + ra + azar.nextFloat() * ra)
        drawCircle(Color(0x26704A2C), w * (0.002f + azar.nextFloat() * 0.006f), c)
    }
    // Granos sueltos en las esquinas.
    val l = w * 0.055f
    listOf(
        Triple(0.9f, 0.86f, 30f), Triple(0.82f, 0.93f, -20f), Triple(0.93f, 0.95f, 75f),
        Triple(0.08f, 0.06f, -40f), Triple(0.16f, 0.03f, 15f)
    ).forEach { (x, yy, g) -> granoCafe(Offset(w * x, h * yy), l, g) }
}

// ───────── 11) Cielo pastel / Aurora ─────────

private fun DrawScope.aurora() {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFFE4D6F6), Color(0xFFFBDCCF), Color(0xFFD3E8F8))))
    // Cintas de aurora: ondas anchas y translúcidas.
    val cintas = listOf(
        Triple(0.22f, Color(0x33B79CF0), Color(0x33FFC1D6)),
        Triple(0.38f, Color(0x2EFFC9A8), Color(0x2EA6DDF5)),
        Triple(0.58f, Color(0x2694D9E8), Color(0x26D9B8F5))
    )
    cintas.forEachIndexed { i, (y0, c1, c2) ->
        val alto = h * 0.1f
        val path = Path().apply {
            moveTo(-w * 0.1f, h * y0)
            cubicTo(w * 0.25f, h * (y0 - 0.08f), w * 0.6f, h * (y0 + 0.07f), w * 1.1f, h * (y0 - 0.03f - i * 0.01f))
            lineTo(w * 1.1f, h * (y0 - 0.03f) + alto)
            cubicTo(w * 0.6f, h * (y0 + 0.07f) + alto, w * 0.25f, h * (y0 - 0.08f) + alto, -w * 0.1f, h * y0 + alto)
            close()
        }
        drawPath(path, Brush.horizontalGradient(listOf(c1, c2, c1)))
    }
    val azar = Random(101)
    repeat(40) {
        drawCircle(
            Color.White.copy(alpha = 0.3f + azar.nextFloat() * 0.4f),
            size.minDimension * (0.002f + azar.nextFloat() * 0.003f),
            Offset(azar.nextFloat() * w, azar.nextFloat() * h * 0.75f)
        )
    }
    repeat(6) {
        destello(Color(0x99FFFFFF), Offset(azar.nextFloat() * w, azar.nextFloat() * h * 0.7f), size.minDimension * (0.012f + azar.nextFloat() * 0.01f))
    }
}

// ───────── 12) Cuaderno minimalista oscuro con filo ─────────

private fun DrawScope.oscuroFilo() {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF232327), Color(0xFF1C1C20))))
    motas(107, 160, Color(0x0DFFFFFF), 0.5f, size.minDimension * 0.002f)
    // Filo coral fino a la izquierda, con un hilo más tenue al lado.
    val x = w * 0.055f
    drawLine(Color(0xD9FF8A6B), Offset(x, 0f), Offset(x, h), (w * 0.006f).coerceAtLeast(2f))
    drawLine(Color(0x40FF8A6B), Offset(x + w * 0.014f, 0f), Offset(x + w * 0.014f, h), 1f)
    // Un toque de luz arriba.
    drawRect(Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color.Transparent), endY = h * 0.25f))
}

// ───────── 13) Papel crema rasgado sobre vinotinto, con moño ─────────

private val Vinotinto = Color(0xFF5E0F12)
private val RosaViejo = Color(0xFFC68B87)
private val CremaPapel = Color(0xFFF3EBD8)
private val CintaVino = Color(0xFF6B1014)
private val CintaLuz = Color(0xFF9A2A2E)
private val CintaSombra = Color(0xFF3E070A)

/**
 * Contorno rasgado de un rectángulo (l, t, r, b en px): cada borde avanza en pasos irregulares y
 * se mueve hacia adentro y afuera hasta [amplitud] px, como papel arrancado a mano. Siempre igual
 * (semilla fija), así la hoja no cambia al volver a dibujarla.
 */
private fun rectanguloRasgado(l: Float, t: Float, r: Float, b: Float, amplitud: Float, paso: Float, semilla: Int): Path {
    val azar = Random(semilla)
    fun salto() = (azar.nextFloat() - 0.5f) * 2f * amplitud * (if (azar.nextFloat() < 0.18f) 1.6f else 1f)
    return Path().apply {
        moveTo(l, t)
        var x = l
        while (x < r) { x = (x + paso * (0.5f + azar.nextFloat())).coerceAtMost(r); lineTo(x, t + salto()) }
        var y = t
        while (y < b) { y = (y + paso * (0.5f + azar.nextFloat())).coerceAtMost(b); lineTo(r + salto(), y) }
        x = r
        while (x > l) { x = (x - paso * (0.5f + azar.nextFloat())).coerceAtLeast(l); lineTo(x, b + salto()) }
        y = b
        while (y > t) { y = (y - paso * (0.5f + azar.nextFloat())).coerceAtLeast(t); lineTo(l + salto(), y) }
        close()
    }
}

private fun DrawScope.papelVino(mono: Float) {
    val w = size.width
    val h = size.height
    val u = size.minDimension
    // Marco vinotinto con un poco de profundidad.
    drawRect(Vinotinto)
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color(0x55000000)), center = center, radius = size.maxDimension * 0.75f))
    motas(131, 120, Color(0x14000000), 0.5f, u * 0.004f)
    // Hoja crema, metida un 6 % de cada lado.
    val l = w * 0.06f
    val t = h * 0.045f
    val r = w - l
    val b = h - t
    val amplitud = u * 0.012f
    val paso = u * 0.022f
    // Transición rosa vieja: varias capas rasgadas que se van achicando y aclarando (difuminado).
    for (k in 0 until 4) {
        val extra = u * (0.022f - k * 0.005f)
        drawPath(
            rectanguloRasgado(l - extra, t - extra, r + extra, b + extra, amplitud * 1.2f, paso, 211 + k),
            RosaViejo.copy(alpha = 0.22f + k * 0.12f)
        )
    }
    val papel = rectanguloRasgado(l, t, r, b, amplitud, paso, 223)
    drawPath(papel, CremaPapel)
    clipPath(papel) {
        // Grano fino del papel y un borde apenas más tostado hacia el rasgado.
        motas(227, 900, Color(0x10735A3A), 0.4f, u * 0.0022f)
        motas(229, 260, Color(0x0CFFFFFF), 0.5f, u * 0.003f)
        drawRect(
            Brush.radialGradient(
                0f to Color.Transparent, 0.7f to Color.Transparent, 1f to RosaViejo.copy(alpha = 0.35f),
                center = center, radius = size.maxDimension * 0.62f
            )
        )
    }
    if (mono > 0f) lazo(Offset(r - u * 0.13f * mono, t + u * 0.1f * mono), u * 0.15f * mono)
}

/**
 * Moño de cinta vinotinto: dos orejas, nudo al centro y dos cintas que cuelgan con corte en V.
 * [c] es el centro del nudo y [s] su tamaño (ancho de una oreja).
 */
private fun DrawScope.lazo(c: Offset, s: Float) {
    // Cintas colgantes (detrás de las orejas), con el corte en V invertida en la punta.
    fun cinta(haciaDerecha: Boolean) {
        val lado = if (haciaDerecha) 1f else -1f
        val camino = Path().apply {
            moveTo(c.x - s * 0.1f * lado, c.y + s * 0.1f)
            lineTo(c.x + s * 0.12f * lado, c.y + s * 0.05f)
            lineTo(c.x + s * 0.62f * lado, c.y + s * 1.25f)
            lineTo(c.x + s * 0.4f * lado, c.y + s * 1.1f) // corte en V
            lineTo(c.x + s * 0.3f * lado, c.y + s * 1.38f)
            close()
        }
        translate(s * 0.04f, s * 0.06f) { drawPath(camino, Color(0x40000000)) }
        drawPath(
            camino,
            Brush.linearGradient(listOf(CintaLuz, CintaVino, CintaSombra), Offset(c.x, c.y), Offset(c.x + s * 0.5f * lado, c.y + s * 1.3f))
        )
    }
    cinta(false)
    cinta(true)
    // Orejas: lazos en forma de gota a cada lado del nudo, con su pliegue interior.
    fun oreja(haciaDerecha: Boolean) {
        val lado = if (haciaDerecha) 1f else -1f
        val camino = Path().apply {
            moveTo(c.x, c.y)
            cubicTo(c.x + s * 0.35f * lado, c.y - s * 0.75f, c.x + s * 1.15f * lado, c.y - s * 0.55f, c.x + s * 1.0f * lado, c.y)
            cubicTo(c.x + s * 1.1f * lado, c.y + s * 0.5f, c.x + s * 0.4f * lado, c.y + s * 0.45f, c.x, c.y)
            close()
        }
        translate(s * 0.04f, s * 0.06f) { drawPath(camino, Color(0x40000000)) }
        drawPath(
            camino,
            Brush.radialGradient(
                listOf(CintaLuz, CintaVino, CintaSombra),
                center = Offset(c.x + s * 0.55f * lado, c.y - s * 0.2f), radius = s * 0.9f
            )
        )
        // Pliegue: sombra cerca del nudo y una luz en el borde de arriba.
        drawPath(
            Path().apply {
                moveTo(c.x + s * 0.12f * lado, c.y)
                quadraticTo(c.x + s * 0.5f * lado, c.y - s * 0.1f, c.x + s * 0.8f * lado, c.y + s * 0.02f)
            },
            CintaSombra.copy(alpha = 0.7f), style = Stroke(s * 0.05f, cap = StrokeCap.Round)
        )
        drawPath(
            Path().apply {
                moveTo(c.x + s * 0.25f * lado, c.y - s * 0.32f)
                quadraticTo(c.x + s * 0.6f * lado, c.y - s * 0.55f, c.x + s * 0.9f * lado, c.y - s * 0.3f)
            },
            Color.White.copy(alpha = 0.22f), style = Stroke(s * 0.045f, cap = StrokeCap.Round)
        )
    }
    oreja(false)
    oreja(true)
    // Nudo.
    val nudo = Size(s * 0.36f, s * 0.42f)
    val esquina = Offset(c.x - nudo.width / 2f, c.y - nudo.height / 2f)
    drawRoundRect(Color(0x40000000), esquina + Offset(s * 0.03f, s * 0.05f), nudo, androidx.compose.ui.geometry.CornerRadius(s * 0.12f))
    drawRoundRect(
        Brush.verticalGradient(listOf(CintaLuz, CintaVino, CintaSombra), startY = esquina.y, endY = esquina.y + nudo.height),
        esquina, nudo, androidx.compose.ui.geometry.CornerRadius(s * 0.12f)
    )
    drawLine(Color.White.copy(alpha = 0.25f), esquina + Offset(nudo.width * 0.3f, nudo.height * 0.2f), esquina + Offset(nudo.width * 0.3f, nudo.height * 0.75f), s * 0.03f, cap = StrokeCap.Round)
}

// ════════════════════════ Panel de fondos ════════════════════════

private val FondoPanel = Color(0xFFFAF8F4)
private val TintaPanel = Color(0xFF2B2B2B)
private val TintaPanelSuave = Color(0xFF7A746C)
private val ColorElegido = Color(0xFFFF8A7A)

@StringRes
private fun nombreFondo(f: FondoNativo): Int = when (f) {
    FondoNativo.PERGAMINO -> R.string.diario_fondo_pergamino
    FondoNativo.ORNAMENTAL -> R.string.diario_fondo_ornamental
    FondoNativo.KRAFT -> R.string.diario_fondo_kraft
    FondoNativo.ATARDECER -> R.string.diario_fondo_atardecer
    FondoNativo.NOCHE -> R.string.diario_fondo_noche
    FondoNativo.BOTANICO -> R.string.diario_fondo_botanico
    FondoNativo.SEPIA -> R.string.diario_fondo_sepia
    FondoNativo.LUNA_SOL -> R.string.diario_fondo_luna_sol
    FondoNativo.LLUVIA -> R.string.diario_fondo_lluvia
    FondoNativo.CAFE -> R.string.diario_fondo_cafe
    FondoNativo.AURORA -> R.string.diario_fondo_aurora
    FondoNativo.OSCURO_FILO -> R.string.diario_fondo_oscuro_filo
    FondoNativo.PAPEL_VINO -> R.string.diario_fondo_papel_vino
}

/**
 * Panel de Fondos de la hoja actual: los fondos dibujados, Blanco clásico (sin fondo), una
 * foto de la galería y la opacidad del fondo (10 % a 100 %). Cada elección se ve al instante en
 * la hoja; el panel queda abierto para probar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PanelFondos(
    fondo: FondoHoja?,
    archivoDe: (String) -> File?,
    importando: Boolean,
    onElegir: (FondoNativo?) -> Unit,
    onGaleria: () -> Unit,
    onOpacidad: (Float) -> Unit,
    onCerrar: () -> Unit,
    /** Tamaño del moño del fondo Papel vinotinto (0 = quitado). */
    onMono: (Float) -> Unit = {}
) {
    ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = FondoPanel
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(stringResource(R.string.diario_fondos), color = TintaPanel, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            // 4 por fila: los fondos dibujados, Blanco clásico y la foto de la galería.
            val opciones: List<FondoNativo?> = FondoNativo.entries + listOf(null)
            val filas = (opciones.map { OpcionFondo.Dibujado(it) } + OpcionFondo.Galeria).chunked(4)
            filas.forEach { fila ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    fila.forEach { op ->
                        Box(Modifier.weight(1f)) {
                            when (op) {
                                is OpcionFondo.Dibujado -> {
                                    val t = op.tipo
                                    val elegido = if (t == null) fondo == null else fondo?.tipo == t && fondo?.imagen == null
                                    TarjetaFondo(
                                        nombre = stringResource(if (t == null) R.string.diario_fondo_blanco else nombreFondo(t)),
                                        elegido = elegido,
                                        onClick = { onElegir(t) }
                                    ) {
                                        if (t == null) {
                                            Box(Modifier.fillMaxSize().background(Color.White))
                                        } else {
                                            Canvas(Modifier.fillMaxSize()) { dibujarFondo(t) }
                                        }
                                    }
                                }
                                OpcionFondo.Galeria -> TarjetaFondo(
                                    nombre = stringResource(R.string.diario_fondo_galeria),
                                    elegido = fondo?.imagen != null,
                                    onClick = { if (!importando) onGaleria() }
                                ) {
                                    Box(Modifier.fillMaxSize().background(Color(0xFFEDE8E0)), contentAlignment = Alignment.Center) {
                                        val propia = fondo?.imagen
                                        if (propia != null) FotoFondo(archivoDe(propia), Modifier.fillMaxSize())
                                        if (importando) {
                                            CircularProgressIndicator(color = TintaPanel, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                                        } else if (propia == null) {
                                            Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, tint = TintaPanelSuave, modifier = Modifier.size(28.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // Completa la última fila para que las tarjetas no se estiren.
                    repeat(4 - fila.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(12.dp))
            }

            // Opacidad del fondo (sin fondo no hay nada que atenuar).
            Spacer(Modifier.height(4.dp))
            val hay = fondo != null
            val valor = fondo?.opacidad ?: 1f
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.diario_fondo_opacidad),
                    color = if (hay) TintaPanel else TintaPanelSuave, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    stringResource(R.string.diario_fondo_porcentaje, (valor * 100).roundToInt()),
                    color = if (hay) TintaPanel else TintaPanelSuave, fontSize = 14.sp
                )
            }
            Slider(
                value = valor,
                onValueChange = onOpacidad,
                valueRange = FondoHoja.OPACIDAD_MIN..1f,
                enabled = hay,
                colors = SliderDefaults.colors(
                    thumbColor = ColorElegido,
                    activeTrackColor = ColorElegido,
                    inactiveTrackColor = Color(0xFFE6E0D8)
                )
            )
            if (!hay) {
                Text(stringResource(R.string.diario_fondo_opacidad_ayuda), color = TintaPanelSuave, fontSize = 13.sp)
            }

            // Moño del fondo Papel vinotinto: se quita o se pone, y se achica o agranda.
            if (fondo?.tipo == FondoNativo.PAPEL_VINO && fondo.imagen == null) {
                val conMono = fondo.mono > 0f
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.diario_fondo_mono),
                        color = TintaPanel, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = conMono,
                        onCheckedChange = { onMono(if (it) 1f else 0f) },
                        colors = SwitchDefaults.colors(checkedTrackColor = ColorElegido)
                    )
                }
                if (conMono) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.diario_fondo_mono_tamano), color = TintaPanelSuave, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(stringResource(R.string.diario_fondo_porcentaje, (fondo.mono * 100).roundToInt()), color = TintaPanel, fontSize = 14.sp)
                    }
                    Slider(
                        value = fondo.mono,
                        onValueChange = onMono,
                        valueRange = FondoHoja.MONO_MIN..FondoHoja.MONO_MAX,
                        colors = SliderDefaults.colors(
                            thumbColor = ColorElegido,
                            activeTrackColor = ColorElegido,
                            inactiveTrackColor = Color(0xFFE6E0D8)
                        )
                    )
                }
            }
        }
    }
}

private sealed interface OpcionFondo {
    data class Dibujado(val tipo: FondoNativo?) : OpcionFondo
    data object Galeria : OpcionFondo
}

@Composable
private fun TarjetaFondo(nombre: String, elegido: Boolean, onClick: () -> Unit, vista: @Composable BoxScope.() -> Unit) {
    val forma = RoundedCornerShape(10.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = elegido }
            .padding(2.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(8.dp))
                .border(
                    if (elegido) 3.dp else 1.dp,
                    if (elegido) ColorElegido else Color(0xFFDDD6CC),
                    RoundedCornerShape(8.dp)
                ),
            content = vista
        )
        Spacer(Modifier.height(5.dp))
        Text(
            nombre, color = TintaPanel, fontSize = 11.sp, lineHeight = 13.sp,
            textAlign = TextAlign.Center, maxLines = 2, minLines = 2
        )
    }
}
