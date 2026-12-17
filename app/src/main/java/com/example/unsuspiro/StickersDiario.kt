package com.example.unsuspiro

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ════════════════════════ Stickers de Journaling ════════════════════════
// Todos dibujados en código (Canvas), en fracciones de su caja: no hay imágenes en el APK y se
// ven nítidos en cualquier tamaño. Los emojis convertidos en sticker se dibujan como texto.

private val Contorno = Color(0xFF5B4A42)
private val Mejilla = Color(0x66FF8FA3)
private val TintaPanel = Color(0xFF2B2B2B)

/** Punto en fracciones de la caja del sticker. */
private fun DrawScope.p(x: Float, y: Float) = Offset(x * size.width, y * size.height)

/** Rectángulo en fracciones de la caja (izquierda, arriba, derecha, abajo). */
private fun DrawScope.r(l: Float, t: Float, rr: Float, b: Float) = Rect(l * size.width, t * size.height, rr * size.width, b * size.height)

private val DrawScope.grosor: Float get() = (size.minDimension * 0.028f).coerceAtLeast(1f)

/** Óvalo con relleno y contorno. */
private fun DrawScope.ovalo(color: Color, rect: Rect, contorno: Boolean = true) {
    drawOval(color, rect.topLeft, rect.size)
    if (contorno) drawOval(Contorno, rect.topLeft, rect.size, style = Stroke(grosor))
}

/** Camino con relleno y contorno. */
private fun DrawScope.relleno(camino: Path, color: Color, contorno: Boolean = true) {
    drawPath(camino, color)
    if (contorno) drawPath(camino, Contorno, style = Stroke(grosor, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

/** Ojitos (con brillo) y mejillas, en [y], separados [sep] del centro. */
private fun DrawScope.carita(y: Float, sep: Float, mejillas: Boolean = true, ojo: Color = Contorno) {
    val u = size.minDimension
    for (lado in listOf(-1f, 1f)) {
        val c = p(0.5f + lado * sep, y)
        drawCircle(ojo, u * 0.045f, c)
        drawCircle(Color.White, u * 0.015f, c + Offset(-u * 0.012f, -u * 0.014f))
        if (mejillas) drawCircle(Mejilla, u * 0.05f, p(0.5f + lado * (sep + 0.07f), y + 0.1f))
    }
}

/** Boquita sonriente centrada en [x], [y]. */
private fun DrawScope.sonrisa(x: Float, y: Float, ancho: Float) {
    val a = p(x - ancho / 2f, y)
    val b = p(x + ancho / 2f, y)
    drawPath(Path().apply {
        moveTo(a.x, a.y)
        quadraticTo((a.x + b.x) / 2f, a.y + size.height * ancho * 0.6f, b.x, b.y)
    }, Contorno, style = Stroke(grosor * 0.8f, cap = StrokeCap.Round))
}

/** Hoja verde (de flor), óvalo girado [giro] grados alrededor de su centro. */
private fun DrawScope.hojita(rect: Rect, giro: Float) {
    rotate(giro, rect.center) { ovalo(Color(0xFF8CC084), rect) }
}

/** Tallo de [arriba] a [abajo] (fracciones) en el centro x. */
private fun DrawScope.tallo(x: Float, arriba: Float, abajo: Float, x2: Float = x) {
    drawLine(Color(0xFF6FA56A), p(x, arriba), p(x2, abajo), size.minDimension * 0.045f, cap = StrokeCap.Round)
}

/** Polígono por puntos en fracciones. */
private fun DrawScope.poligono(vararg pts: Pair<Float, Float>): Path = Path().apply {
    pts.forEachIndexed { i, (x, y) -> val q = p(x, y); if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }
    close()
}

/** Estrella de [puntas] puntas centrada en [c], de radio [radio] (interior [interior] × radio). */
private fun estrellaDe(c: Offset, radio: Float, puntas: Int = 5, interior: Float = 0.45f): Path = Path().apply {
    for (k in 0 until puntas * 2) {
        val rr = if (k % 2 == 0) radio else radio * interior
        val a = (-90f + k * 180f / puntas) * PI.toFloat() / 180f
        val q = Offset(c.x + cos(a) * rr, c.y + sin(a) * rr)
        if (k == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y)
    }
    close()
}

/** Rosa vista de frente: pétalos alrededor, centro más oscuro y espiral; con tallo y hojas. */
private fun DrawScope.rosa(cx: Float, cy: Float, radio: Float, petalo: Color, centro: Color) {
    val u = size.minDimension
    val c = p(cx, cy)
    for (k in 0 until 5) {
        val a = (k * 72f - 90f) * PI.toFloat() / 180f
        val q = c + Offset(cos(a), sin(a)) * (u * radio * 0.45f)
        drawCircle(petalo, u * radio * 0.58f, q)
        drawCircle(Contorno, u * radio * 0.58f, q, style = Stroke(grosor * 0.8f))
    }
    drawCircle(centro, u * radio * 0.62f, c)
    drawCircle(Contorno, u * radio * 0.62f, c, style = Stroke(grosor * 0.8f))
    // Espiral de pétalos cerrados.
    listOf(0.42f to 200f, 0.28f to 20f, 0.14f to 200f).forEach { (rr, inicio) ->
        val radioArco = u * radio * rr
        drawArc(
            Contorno.copy(alpha = 0.7f), inicio, 230f, false,
            Offset(c.x - radioArco, c.y - radioArco), Size(radioArco * 2, radioArco * 2),
            style = Stroke(grosor * 0.7f, cap = StrokeCap.Round)
        )
    }
}

/** Dibuja el sticker [s] en toda la caja del DrawScope. */
internal fun DrawScope.dibujarSticker(s: StickerNativo) {
    val u = size.minDimension
    when (s) {
        StickerNativo.GATO -> {
            val piel = Color(0xFFF5B278)
            relleno(poligono(0.16f to 0.45f, 0.22f to 0.08f, 0.46f to 0.3f), piel)
            relleno(poligono(0.84f to 0.45f, 0.78f to 0.08f, 0.54f to 0.3f), piel)
            drawPath(poligono(0.23f to 0.36f, 0.25f to 0.17f, 0.38f to 0.3f), Color(0xFFFFB3BF))
            drawPath(poligono(0.77f to 0.36f, 0.75f to 0.17f, 0.62f to 0.3f), Color(0xFFFFB3BF))
            ovalo(piel, r(0.1f, 0.22f, 0.9f, 0.9f))
            // Rayitas en la frente.
            listOf(0.44f, 0.5f, 0.56f).forEach { x -> drawLine(Color(0xFFD9883F), p(x, 0.26f), p(x, 0.34f), grosor, cap = StrokeCap.Round) }
            carita(0.54f, 0.15f)
            drawPath(poligono(0.46f to 0.64f, 0.54f to 0.64f, 0.5f to 0.69f), Color(0xFFFF8FA3))
            sonrisa(0.45f, 0.72f, 0.1f); sonrisa(0.55f, 0.72f, 0.1f)
            for (lado in listOf(-1f, 1f)) {
                drawLine(Contorno, p(0.5f + lado * 0.2f, 0.66f), p(0.5f + lado * 0.42f, 0.62f), grosor * 0.6f, cap = StrokeCap.Round)
                drawLine(Contorno, p(0.5f + lado * 0.2f, 0.7f), p(0.5f + lado * 0.42f, 0.72f), grosor * 0.6f, cap = StrokeCap.Round)
            }
        }
        StickerNativo.PERRO -> {
            val oreja = Color(0xFFA9744F)
            rotate(18f, p(0.2f, 0.45f)) { ovalo(oreja, r(0.06f, 0.2f, 0.32f, 0.72f)) }
            rotate(-18f, p(0.8f, 0.45f)) { ovalo(oreja, r(0.68f, 0.2f, 0.94f, 0.72f)) }
            ovalo(Color(0xFFF1D7B5), r(0.18f, 0.16f, 0.82f, 0.88f))
            ovalo(Color(0xFFFFF6EA), r(0.33f, 0.55f, 0.67f, 0.84f))
            carita(0.46f, 0.14f)
            ovalo(Contorno, r(0.43f, 0.56f, 0.57f, 0.65f), contorno = false)
            ovalo(Color(0xFFFF8FA3), r(0.45f, 0.72f, 0.55f, 0.86f))
            drawLine(Contorno, p(0.5f, 0.65f), p(0.5f, 0.72f), grosor * 0.8f)
        }
        StickerNativo.CONEJO -> {
            for (x in listOf(0.35f, 0.65f)) {
                ovalo(Color.White, r(x - 0.08f, 0.02f, x + 0.08f, 0.5f))
                drawOval(Color(0xFFFFC2CC), r(x - 0.035f, 0.08f, x + 0.035f, 0.42f).topLeft, r(x - 0.035f, 0.08f, x + 0.035f, 0.42f).size)
            }
            ovalo(Color.White, r(0.16f, 0.34f, 0.84f, 0.94f))
            carita(0.6f, 0.14f)
            drawPath(poligono(0.46f to 0.69f, 0.54f to 0.69f, 0.5f to 0.74f), Color(0xFFFF8FA3))
            sonrisa(0.45f, 0.77f, 0.1f); sonrisa(0.55f, 0.77f, 0.1f)
        }
        StickerNativo.OSO -> {
            val piel = Color(0xFFB98257)
            for (x in listOf(0.22f, 0.78f)) {
                drawCircle(piel, u * 0.13f, p(x, 0.24f)); drawCircle(Contorno, u * 0.13f, p(x, 0.24f), style = Stroke(grosor))
                drawCircle(Color(0xFFE6C3A0), u * 0.065f, p(x, 0.24f))
            }
            ovalo(piel, r(0.12f, 0.18f, 0.88f, 0.9f))
            ovalo(Color(0xFFE6C3A0), r(0.32f, 0.54f, 0.68f, 0.84f))
            carita(0.46f, 0.15f)
            ovalo(Contorno, r(0.43f, 0.57f, 0.57f, 0.66f), contorno = false)
            sonrisa(0.5f, 0.72f, 0.12f)
        }
        StickerNativo.PANDA -> {
            for (x in listOf(0.22f, 0.78f)) drawCircle(Color(0xFF2F2A2A), u * 0.13f, p(x, 0.24f))
            ovalo(Color.White, r(0.12f, 0.18f, 0.88f, 0.9f))
            rotate(-20f, p(0.36f, 0.5f)) { drawOval(Color(0xFF2F2A2A), r(0.27f, 0.4f, 0.45f, 0.6f).topLeft, r(0.27f, 0.4f, 0.45f, 0.6f).size) }
            rotate(20f, p(0.64f, 0.5f)) { drawOval(Color(0xFF2F2A2A), r(0.55f, 0.4f, 0.73f, 0.6f).topLeft, r(0.55f, 0.4f, 0.73f, 0.6f).size) }
            for (x in listOf(0.37f, 0.63f)) {
                drawCircle(Color.White, u * 0.035f, p(x, 0.5f))
                drawCircle(Contorno, u * 0.018f, p(x, 0.5f))
            }
            ovalo(Contorno, r(0.45f, 0.6f, 0.55f, 0.67f), contorno = false)
            sonrisa(0.5f, 0.72f, 0.1f)
            for (x in listOf(0.25f, 0.75f)) drawCircle(Mejilla, u * 0.05f, p(x, 0.66f))
        }
        StickerNativo.POLLITO -> {
            listOf(-0.04f, 0f, 0.04f).forEach { dx ->
                drawLine(Color(0xFFF2B705), p(0.5f, 0.2f), p(0.5f + dx * 2f, 0.08f), grosor * 1.4f, cap = StrokeCap.Round)
            }
            drawCircle(Color(0xFFFFD84D), u * 0.37f, p(0.5f, 0.55f))
            drawCircle(Contorno, u * 0.37f, p(0.5f, 0.55f), style = Stroke(grosor))
            rotate(-25f, p(0.24f, 0.62f)) { ovalo(Color(0xFFF7C631), r(0.14f, 0.54f, 0.32f, 0.72f)) }
            carita(0.48f, 0.12f)
            relleno(poligono(0.44f to 0.56f, 0.56f to 0.56f, 0.5f to 0.65f), Color(0xFFFF9F43))
            for (x in listOf(0.42f, 0.58f)) drawLine(Color(0xFFFF9F43), p(x, 0.9f), p(x, 0.98f), grosor * 1.4f, cap = StrokeCap.Round)
        }
        StickerNativo.MARIQUITA -> {
            for (lado in listOf(-1f, 1f)) {
                drawLine(Contorno, p(0.5f + lado * 0.05f, 0.18f), p(0.5f + lado * 0.16f, 0.04f), grosor, cap = StrokeCap.Round)
                drawCircle(Contorno, u * 0.025f, p(0.5f + lado * 0.16f, 0.04f))
            }
            drawCircle(Color(0xFF2F2A2A), u * 0.14f, p(0.5f, 0.24f))
            ovalo(Color(0xFFE84545), r(0.14f, 0.26f, 0.86f, 0.95f))
            drawLine(Contorno, p(0.5f, 0.3f), p(0.5f, 0.95f), grosor)
            listOf(0.32f to 0.45f, 0.68f to 0.45f, 0.28f to 0.68f, 0.72f to 0.68f, 0.4f to 0.84f, 0.6f to 0.84f).forEach { (x, y) ->
                drawCircle(Color(0xFF2F2A2A), u * 0.06f, p(x, y))
            }
            for (x in listOf(0.44f, 0.56f)) drawCircle(Color.White, u * 0.025f, p(x, 0.22f))
        }
        StickerNativo.MARIPOSA -> {
            rotate(-20f, p(0.3f, 0.32f)) { ovalo(Color(0xFFFFA9C0), r(0.06f, 0.1f, 0.5f, 0.52f)) }
            rotate(20f, p(0.7f, 0.32f)) { ovalo(Color(0xFFFFA9C0), r(0.5f, 0.1f, 0.94f, 0.52f)) }
            rotate(20f, p(0.33f, 0.68f)) { ovalo(Color(0xFFC9B6F2), r(0.14f, 0.5f, 0.5f, 0.86f)) }
            rotate(-20f, p(0.67f, 0.68f)) { ovalo(Color(0xFFC9B6F2), r(0.5f, 0.5f, 0.86f, 0.86f)) }
            listOf(0.26f to 0.3f, 0.74f to 0.3f).forEach { (x, y) -> drawCircle(Color.White.copy(alpha = 0.8f), u * 0.05f, p(x, y)) }
            drawRoundRect(Contorno, p(0.46f, 0.2f), Size(u * 0.08f, size.height * 0.66f), androidx.compose.ui.geometry.CornerRadius(u * 0.04f))
            for (lado in listOf(-1f, 1f)) {
                drawLine(Contorno, p(0.5f, 0.22f), p(0.5f + lado * 0.14f, 0.05f), grosor, cap = StrokeCap.Round)
                drawCircle(Contorno, u * 0.022f, p(0.5f + lado * 0.14f, 0.05f))
            }
        }
        StickerNativo.ROSA_ROJA, StickerNativo.ROSA_ROSADA -> {
            val (petalo, centro) = if (s == StickerNativo.ROSA_ROJA) Color(0xFFE5484D) to Color(0xFFC1272D) else Color(0xFFFFA3B8) to Color(0xFFF07A98)
            tallo(0.5f, 0.55f, 0.98f)
            hojita(r(0.24f, 0.66f, 0.48f, 0.78f), -25f)
            hojita(r(0.52f, 0.76f, 0.76f, 0.88f), 25f)
            rosa(0.5f, 0.34f, 0.3f, petalo, centro)
        }
        StickerNativo.RAMO -> {
            tallo(0.5f, 0.4f, 0.8f); tallo(0.4f, 0.4f, 0.8f, 0.47f); tallo(0.6f, 0.4f, 0.8f, 0.53f)
            hojita(r(0.18f, 0.36f, 0.38f, 0.46f), -30f)
            hojita(r(0.62f, 0.36f, 0.82f, 0.46f), 30f)
            rosa(0.3f, 0.3f, 0.17f, Color(0xFFFFA3B8), Color(0xFFF07A98))
            rosa(0.7f, 0.3f, 0.17f, Color(0xFFFFC58A), Color(0xFFF59E4C))
            rosa(0.5f, 0.2f, 0.19f, Color(0xFFE5484D), Color(0xFFC1272D))
            relleno(poligono(0.22f to 0.46f, 0.78f to 0.46f, 0.56f to 0.98f, 0.44f to 0.98f), Color(0xFFE8C9A0))
            drawLine(Color(0xFFD3AE80), p(0.36f, 0.5f), p(0.47f, 0.95f), grosor * 0.6f)
            drawLine(Color(0xFFD3AE80), p(0.64f, 0.5f), p(0.53f, 0.95f), grosor * 0.6f)
            // Moño.
            relleno(poligono(0.5f to 0.72f, 0.34f to 0.64f, 0.34f to 0.8f), Color(0xFFFF8FA3))
            relleno(poligono(0.5f to 0.72f, 0.66f to 0.64f, 0.66f to 0.8f), Color(0xFFFF8FA3))
            drawCircle(Color(0xFFF26D8A), u * 0.04f, p(0.5f, 0.72f))
        }
        StickerNativo.TULIPAN -> {
            tallo(0.5f, 0.5f, 0.98f)
            hojita(r(0.24f, 0.6f, 0.44f, 0.92f), -20f)
            hojita(r(0.56f, 0.56f, 0.76f, 0.88f), 22f)
            val copa = Path().apply {
                val a = p(0.26f, 0.12f); moveTo(a.x, a.y)
                p(0.38f, 0.3f).let { lineTo(it.x, it.y) }
                p(0.5f, 0.08f).let { lineTo(it.x, it.y) }
                p(0.62f, 0.3f).let { lineTo(it.x, it.y) }
                p(0.74f, 0.12f).let { lineTo(it.x, it.y) }
                val c1 = p(0.8f, 0.5f); val f1 = p(0.5f, 0.56f); quadraticTo(c1.x, c1.y, f1.x, f1.y)
                val c2 = p(0.2f, 0.5f); quadraticTo(c2.x, c2.y, a.x, a.y)
                close()
            }
            relleno(copa, Color(0xFFFF6F91))
            drawLine(Color(0xFFE0507A), p(0.5f, 0.2f), p(0.5f, 0.5f), grosor * 0.7f, cap = StrokeCap.Round)
        }
        StickerNativo.MARGARITA, StickerNativo.GIRASOL -> {
            val girasol = s == StickerNativo.GIRASOL
            tallo(0.5f, 0.55f, 0.98f)
            hojita(r(0.24f, 0.68f, 0.48f, 0.8f), -25f)
            hojita(r(0.52f, 0.78f, 0.76f, 0.9f), 25f)
            val c = p(0.5f, 0.36f)
            val n = if (girasol) 14 else 12
            for (k in 0 until n) {
                rotate(k * 360f / n, c) {
                    val pet = Rect(c.x - u * 0.06f, c.y - u * 0.32f, c.x + u * 0.06f, c.y - u * 0.06f)
                    drawOval(if (girasol) Color(0xFFFFC93C) else Color.White, pet.topLeft, pet.size)
                    drawOval(Contorno.copy(alpha = 0.6f), pet.topLeft, pet.size, style = Stroke(grosor * 0.6f))
                }
            }
            val centro = if (girasol) Color(0xFF8B5A2B) else Color(0xFFFFD84D)
            drawCircle(centro, u * (if (girasol) 0.14f else 0.1f), c)
            drawCircle(Contorno, u * (if (girasol) 0.14f else 0.1f), c, style = Stroke(grosor * 0.8f))
            if (girasol) for (k in 0 until 7) {
                val a = k * 2f * PI.toFloat() / 7f
                drawCircle(Color(0xFF5E3B1A), u * 0.015f, c + Offset(cos(a), sin(a)) * (u * 0.07f))
            }
        }
        StickerNativo.CORAZON -> {
            val corazon = Path().apply {
                val a = p(0.5f, 0.9f); moveTo(a.x, a.y)
                val c1 = p(0.0f, 0.58f); val c2 = p(0.12f, 0.06f); val m = p(0.5f, 0.28f)
                cubicTo(c1.x, c1.y, c2.x, c2.y, m.x, m.y)
                val c3 = p(0.88f, 0.06f); val c4 = p(1f, 0.58f)
                cubicTo(c3.x, c3.y, c4.x, c4.y, a.x, a.y)
                close()
            }
            relleno(corazon, Color(0xFFFF6B8A))
            rotate(-30f, p(0.3f, 0.32f)) { drawOval(Color.White.copy(alpha = 0.7f), r(0.24f, 0.26f, 0.36f, 0.4f).topLeft, r(0.24f, 0.26f, 0.36f, 0.4f).size) }
        }
        StickerNativo.ESTRELLA -> {
            relleno(estrellaDe(p(0.5f, 0.54f), u * 0.47f, interior = 0.5f), Color(0xFFFFD84D))
            carita(0.56f, 0.1f)
            sonrisa(0.5f, 0.66f, 0.1f)
        }
        StickerNativo.NUBE -> {
            val nube = Path().apply {
                addOval(r(0.04f, 0.38f, 0.44f, 0.92f))
                addOval(r(0.22f, 0.08f, 0.66f, 0.78f))
                addOval(r(0.5f, 0.26f, 0.96f, 0.92f))
            }
            val unida = Path().apply { op(nube, Path().apply { addRect(r(0.2f, 0.6f, 0.8f, 0.92f)) }, PathOperation.Union) }
            relleno(unida, Color.White)
            drawOval(Color(0x2276B4E8), r(0.1f, 0.62f, 0.9f, 0.9f).topLeft, r(0.1f, 0.62f, 0.9f, 0.9f).size)
            carita(0.56f, 0.1f)
        }
        StickerNativo.ARCOIRIS -> {
            val colores = listOf(0xFFFF6B6B, 0xFFFFA94D, 0xFFFFD84D, 0xFF8CD98C, 0xFF74C0FC, 0xFFB197FC)
            val ancho = size.width
            val bandas = ancho * 0.065f
            colores.forEachIndexed { k, col ->
                val radio = ancho * 0.44f - k * bandas
                val c = Offset(ancho / 2f, size.height * 0.95f)
                drawArc(Color(col), 180f, 180f, false, Offset(c.x - radio, c.y - radio), Size(radio * 2, radio * 2), style = Stroke(bandas * 1.02f))
            }
            for (x in listOf(0.14f, 0.86f)) {
                drawCircle(Color.White, u * 0.13f, p(x, 0.88f))
                drawCircle(Color.White, u * 0.1f, p(x + (if (x < 0.5f) 0.1f else -0.1f), 0.9f))
                drawCircle(Contorno.copy(alpha = 0.3f), u * 0.13f, p(x, 0.88f), style = Stroke(grosor * 0.6f))
            }
        }
        StickerNativo.LUNA -> {
            val luna = Path().apply { addOval(r(0.1f, 0.1f, 0.86f, 0.86f)) }
            val corte = Path().apply { addOval(r(0.32f, 0.02f, 1.0f, 0.7f)) }
            relleno(Path().apply { op(luna, corte, PathOperation.Difference) }, Color(0xFFFFD84D))
            drawPath(estrellaDe(p(0.76f, 0.78f), u * 0.08f), Color(0xFFFFD84D))
            drawPath(estrellaDe(p(0.86f, 0.5f), u * 0.05f), Color(0xFFFFE58A))
        }
        StickerNativo.SOL -> {
            val c = p(0.5f, 0.5f)
            for (k in 0 until 12) {
                rotate(k * 30f, c) { relleno(poligono(0.46f to 0.16f, 0.54f to 0.16f, 0.5f to 0.02f), Color(0xFFFFB627)) }
            }
            drawCircle(Color(0xFFFFD84D), u * 0.3f, c)
            drawCircle(Contorno, u * 0.3f, c, style = Stroke(grosor))
            carita(0.47f, 0.1f)
            sonrisa(0.5f, 0.6f, 0.14f)
        }
        StickerNativo.DESTELLO -> {
            fun destello(cx: Float, cy: Float, radio: Float, color: Color) {
                val c = p(cx, cy)
                val rr = u * radio
                relleno(Path().apply {
                    moveTo(c.x, c.y - rr)
                    quadraticTo(c.x, c.y, c.x + rr, c.y)
                    quadraticTo(c.x, c.y, c.x, c.y + rr)
                    quadraticTo(c.x, c.y, c.x - rr, c.y)
                    quadraticTo(c.x, c.y, c.x, c.y - rr)
                    close()
                }, color)
            }
            destello(0.42f, 0.56f, 0.4f, Color(0xFFFFD84D))
            destello(0.8f, 0.2f, 0.16f, Color(0xFFFFA9C0))
            destello(0.82f, 0.78f, 0.1f, Color(0xFFB197FC))
        }
        StickerNativo.RAYO -> relleno(
            poligono(0.6f to 0.02f, 0.18f to 0.56f, 0.46f to 0.56f, 0.36f to 0.98f, 0.84f to 0.4f, 0.54f to 0.4f, 0.7f to 0.02f),
            Color(0xFFFFD84D)
        )
    }
}

@StringRes
private fun nombreSticker(s: StickerNativo): Int = when (s) {
    StickerNativo.GATO -> R.string.diario_st_gato
    StickerNativo.PERRO -> R.string.diario_st_perro
    StickerNativo.CONEJO -> R.string.diario_st_conejo
    StickerNativo.OSO -> R.string.diario_st_oso
    StickerNativo.PANDA -> R.string.diario_st_panda
    StickerNativo.POLLITO -> R.string.diario_st_pollito
    StickerNativo.MARIQUITA -> R.string.diario_st_mariquita
    StickerNativo.MARIPOSA -> R.string.diario_st_mariposa
    StickerNativo.ROSA_ROJA -> R.string.diario_st_rosa_roja
    StickerNativo.ROSA_ROSADA -> R.string.diario_st_rosa_rosada
    StickerNativo.RAMO -> R.string.diario_st_ramo
    StickerNativo.TULIPAN -> R.string.diario_st_tulipan
    StickerNativo.MARGARITA -> R.string.diario_st_margarita
    StickerNativo.GIRASOL -> R.string.diario_st_girasol
    StickerNativo.CORAZON -> R.string.diario_st_corazon
    StickerNativo.ESTRELLA -> R.string.diario_st_estrella
    StickerNativo.NUBE -> R.string.diario_st_nube
    StickerNativo.ARCOIRIS -> R.string.diario_st_arcoiris
    StickerNativo.LUNA -> R.string.diario_st_luna
    StickerNativo.SOL -> R.string.diario_st_sol
    StickerNativo.DESTELLO -> R.string.diario_st_destello
    StickerNativo.RAYO -> R.string.diario_st_rayo
}

@StringRes
private fun nombreCategoria(c: CategoriaSticker): Int = when (c) {
    CategoriaSticker.ANIMALES -> R.string.diario_st_animales
    CategoriaSticker.ROSAS -> R.string.diario_st_rosas
    CategoriaSticker.FIGURAS -> R.string.diario_st_figuras
}

/**
 * Un sticker en la hoja, a lo ancho de su caja (alto = ancho × proporción) y girado
 * [ElementoHoja.giro] grados. Los de la app se dibujan; los emojis, como texto grande.
 */
@Composable
internal fun StickerHoja(el: ElementoHoja, modifier: Modifier = Modifier) {
    val codigo = el.sticker ?: return
    val emoji = codigo.takeIf { it.startsWith(Diario.PREFIJO_EMOJI) }?.removePrefix(Diario.PREFIJO_EMOJI)
    val nativo = if (emoji == null) StickerNativo.deId(codigo) ?: return else null
    val descripcion = if (nativo != null) stringResource(R.string.diario_st_desc, stringResource(nombreSticker(nativo)))
    else stringResource(R.string.diario_st_desc, emoji.orEmpty())
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // El ancho medido se toma aquí, en el alcance de BoxWithConstraints: dentro del Box y de
        // with(densidad) ya no se puede leer maxWidth sin receptor explícito.
        val ancho: Dp = maxWidth
        val densidad = LocalDensity.current
        // El emoji llena la caja (la letra mide un poco menos que su renglón).
        val letra = with(densidad) { (ancho.toPx() * 0.78f).toSp() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(ancho * el.proporcion)
                .graphicsLayer { rotationZ = el.giro }
                .alpha(el.opacidad)
                .semantics { contentDescription = descripcion }
        ) {
            if (emoji != null) {
                Text(
                    emoji,
                    style = TextStyle(fontSize = letra, lineHeight = letra, textAlign = TextAlign.Center),
                    maxLines = 1,
                    softWrap = false
                )
            } else if (nativo != null) {
                Canvas(Modifier.fillMaxSize()) { dibujarSticker(nativo) }
            }
        }
    }
}

/**
 * Panel "Stickers" (hoja inferior blanca): pestañas Animales, Rosas y Figuras, y la cuadrícula
 * de stickers de la pestaña elegida. Tocar uno lo pone en la hoja ([onElegir]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HojaStickers(onElegir: (StickerNativo) -> Unit, onCerrar: () -> Unit) {
    var categoria by rememberSaveable { mutableStateOf(CategoriaSticker.ANIMALES) }
    ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        contentColor = TintaPanel
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                stringResource(R.string.diario_stickers), color = TintaPanel, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Text(stringResource(R.string.diario_st_ayuda), color = Color(0xFF8A8A86), fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            // Pestañas.
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF3F2EE), RoundedCornerShape(50))
                    .padding(4.dp)
            ) {
                CategoriaSticker.entries.forEach { c ->
                    val elegida = c == categoria
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (elegida) Color.White else Color.Transparent)
                            .clickable(role = Role.Tab) { categoria = c }
                            .semantics { selected = elegida }
                    ) {
                        Text(
                            stringResource(nombreCategoria(c)),
                            color = TintaPanel, fontSize = 14.sp,
                            fontWeight = if (elegida) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            StickerNativo.entries.filter { it.categoria == categoria }.chunked(4).forEach { fila ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    fila.forEach { s ->
                        val nombre = stringResource(nombreSticker(s))
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button, onClickLabel = nombre) { onElegir(s) }
                                .padding(vertical = 6.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(68.dp).background(Color(0xFFF7F5F0), RoundedCornerShape(14.dp))
                            ) {
                                Canvas(Modifier.size(width = 52.dp, height = 52.dp * s.proporcion)) { dibujarSticker(s) }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(nombre, color = TintaPanel, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                    repeat(4 - fila.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}
