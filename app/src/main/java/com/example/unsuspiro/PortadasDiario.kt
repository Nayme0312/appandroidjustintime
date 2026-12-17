package com.example.unsuspiro

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate as rotarDibujo
import androidx.compose.ui.unit.Constraints
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// Dibujos de Journaling hechos con Canvas: no usan imágenes ni ocupan memoria extra.
// Las medidas son fracciones del ancho (w) y del alto (h), así se ven igual en cualquier tamaño.

private const val DISENOS = 4

/** Libreta con espiral. El diseño sale del [id] de la entrada: siempre es el mismo para ella. */
@Composable
fun PortadaLibreta(id: Long, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val izquierda = w * 0.05f
        val radio = CornerRadius(w * 0.05f)
        // Hojas que asoman detrás de la portada.
        drawRoundRect(
            Color(0xFFD9D6CF), Offset(izquierda + w * 0.02f, h * 0.012f),
            Size(w * 0.93f, h * 0.988f), radio
        )
        val portada = Rect(izquierda, 0f, w * 0.975f, h * 0.985f)
        val forma = Path().apply { addRoundRect(RoundRect(portada, radio)) }
        val diseno = id.mod(DISENOS)
        clipPath(forma) {
            when (diseno) {
                0 -> disenoArcoiris()
                1 -> disenoCuadros()
                2 -> disenoHojas()
                else -> disenoNoche()
            }
            // Pliegue junto a la espiral.
            drawRect(Color.Black.copy(alpha = 0.07f), Offset(izquierda, 0f), Size(w * 0.075f, h))
        }
        espiral(if (diseno == 2) Color(0xFF6E4A3C) else Color(0xFF3A3A3D))
    }
}

private fun DrawScope.espiral(color: Color) {
    val w = size.width
    val anillos = 15
    val paso = size.height * 0.94f / anillos
    repeat(anillos) { i ->
        val y = size.height * 0.03f + paso * (i + 0.5f)
        drawCircle(Color(0xFF1B1B1D), w * 0.017f, Offset(w * 0.1f, y))
        drawLine(color, Offset(w * 0.015f, y), Offset(w * 0.1f, y), strokeWidth = w * 0.022f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.disenoArcoiris() {
    val w = size.width
    val h = size.height
    drawRect(Color(0xFFFFFDF5))
    val arriba = listOf(Color(0xFFFADADD), Color(0xFFFDE7C8), Color(0xFFFFF4CF))
    val abajo = listOf(Color(0xFFC9D3F5), Color(0xFFCFEBDD), Color(0xFFFFF1C4), Color(0xFFFBD9DC))
    arriba.forEachIndexed { i, c -> drawCircle(c, w * (0.62f - i * 0.12f), Offset(w * 1.02f, -h * 0.06f)) }
    drawCircle(Color(0xFFFFFDF5), w * 0.26f, Offset(w * 1.02f, -h * 0.06f))
    abajo.forEachIndexed { i, c -> drawCircle(c, w * (0.72f - i * 0.12f), Offset(w * 0.12f, h * 1.08f)) }
    estrella(Offset(w * 0.34f, h * 0.2f), w * 0.07f, Color(0xFFF3A96B))
    estrella(Offset(w * 0.52f, h * 0.36f), w * 0.04f, Color(0xFFA9D6A5))
    estrella(Offset(w * 0.8f, h * 0.55f), w * 0.035f, Color(0xFFF5B5C0))
    estrella(Offset(w * 0.68f, h * 0.74f), w * 0.06f, Color(0xFFAEBBEF))
}

private fun DrawScope.disenoCuadros() {
    val w = size.width
    val h = size.height
    val lado = w / 6f
    drawRect(Color(0xFFFFFAF3))
    var fila = 0
    while (fila * lado < h) {
        for (col in 0 until 6) {
            if ((fila + col) % 2 == 0) {
                drawRect(
                    if (fila % 2 == 0) Color(0xFFFFBFD3) else Color(0xFFDDBEE3),
                    Offset(col * lado, fila * lado), Size(lado, lado)
                )
            }
        }
        fila++
    }
    // Etiqueta con renglones y broche.
    val etiqueta = Offset(w * 0.26f, h * 0.3f)
    val tam = Size(w * 0.52f, h * 0.17f)
    drawRoundRect(Color.White, etiqueta, tam, CornerRadius(w * 0.03f))
    drawRoundRect(Color(0xFFE39AB5), etiqueta, tam, CornerRadius(w * 0.03f), style = Stroke(w * 0.01f))
    listOf(0.36f, 0.41f).forEach { y ->
        drawLine(Color(0xFFCDB4C6), Offset(w * 0.34f, h * y), Offset(w * 0.7f, h * y), w * 0.012f, StrokeCap.Round)
    }
    drawRoundRect(Color(0xFFEE6F97), Offset(w * 0.78f, h * 0.52f), Size(w * 0.25f, h * 0.11f), CornerRadius(w * 0.03f))
    drawCircle(Color(0xFF8E2348), w * 0.035f, Offset(w * 0.87f, h * 0.575f))
}

private fun DrawScope.disenoHojas() {
    val w = size.width
    val h = size.height
    drawRect(Color(0xFFD3C8B8))
    drawCircle(Color(0xFFC6B8A5), w * 0.42f, Offset(w * 0.95f, h * 0.02f))
    drawCircle(Color(0xFFC6B8A5), w * 0.45f, Offset(w * 0.12f, h * 1.0f))
    rama(Offset(w * 0.6f, h * 0.27f), w * 0.4f, 38f, Color(0xFF8B7B69))
    rama(Offset(w * 0.27f, h * 0.96f), w * 0.5f, 12f, Color(0xFF84725F))
    rama(Offset(w * 0.74f, h * 0.66f), w * 0.26f, -14f, Color(0xFFA39280))
}

private fun DrawScope.disenoNoche() {
    val w = size.width
    val h = size.height
    drawRect(Color(0xFF2F3B63))
    drawCircle(Color(0xFFF7E3A1), w * 0.15f, Offset(w * 0.7f, h * 0.24f))
    drawCircle(Color(0xFF2F3B63), w * 0.13f, Offset(w * 0.64f, h * 0.22f))
    drawCircle(Color(0xFF46558A), w * 0.6f, Offset(w * 0.2f, h * 1.12f))
    drawCircle(Color(0xFF3B4877), w * 0.6f, Offset(w * 0.9f, h * 1.16f))
    estrella(Offset(w * 0.34f, h * 0.3f), w * 0.045f, Color(0xFFF7E3A1))
    estrella(Offset(w * 0.5f, h * 0.48f), w * 0.03f, Color.White)
    estrella(Offset(w * 0.82f, h * 0.5f), w * 0.04f, Color(0xFFF2C7D5))
    estrella(Offset(w * 0.28f, h * 0.62f), w * 0.03f, Color(0xFFF2C7D5))
}

private fun DrawScope.estrella(centro: Offset, radio: Float, color: Color) {
    val forma = Path()
    repeat(10) { i ->
        val r = if (i % 2 == 0) radio else radio * 0.48f
        val angulo = -PI / 2 + i * PI / 5
        val x = centro.x + r * cos(angulo).toFloat()
        val y = centro.y + r * sin(angulo).toFloat()
        if (i == 0) forma.moveTo(x, y) else forma.lineTo(x, y)
    }
    forma.close()
    drawPath(forma, color)
}

/** Tallo recto hacia arriba desde [base], girado [grados], con hojas a ambos lados. */
private fun DrawScope.rama(base: Offset, largo: Float, grados: Float, color: Color) {
    rotarDibujo(grados, base) {
        drawLine(color, base, Offset(base.x, base.y - largo), largo * 0.02f, StrokeCap.Round)
        val hoja = Size(largo * 0.12f, largo * 0.28f)
        repeat(4) { i ->
            val union = Offset(base.x, base.y - largo * (0.25f + i * 0.2f))
            listOf(-48f, 48f).forEach { giro ->
                rotarDibujo(giro, union) {
                    drawOval(color, Offset(union.x - hoja.width / 2, union.y - hoja.height), hoja)
                }
            }
        }
    }
}

/** Cuaderno con "+" de la tarjeta "Nuevo Diario", en el [color] de acento. */
@Composable
fun IconoCuadernoNuevo(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val trazo = Stroke(w * 0.035f)
        val radio = CornerRadius(w * 0.08f)
        val origen = Offset(w * 0.1f, h * 0.03f)
        val tam = Size(w * 0.86f, h * 0.86f)
        drawRoundRect(color.copy(alpha = 0.55f), origen, tam, radio)
        // Canto de las hojas, abajo.
        drawRect(color, Offset(w * 0.12f, h * 0.78f), Size(w * 0.82f, h * 0.09f))
        drawRoundRect(color, origen, tam, radio, style = trazo)
        drawLine(color, Offset(w * 0.24f, h * 0.04f), Offset(w * 0.24f, h * 0.78f), trazo.width)
        listOf(0.2f, 0.4f, 0.6f).forEach { y ->
            drawLine(color, Offset(w * 0.03f, h * y), Offset(w * 0.2f, h * y), w * 0.05f, StrokeCap.Round)
        }
        // Separador.
        drawRect(Color.White, Offset(w * 0.32f, h * 0.84f), Size(w * 0.1f, h * 0.14f))
        // Círculo blanco con el "+".
        val centro = Offset(w * 0.57f, h * 0.42f)
        val brazo = w * 0.1f
        drawCircle(Color.White, w * 0.21f, centro)
        drawLine(Color.Black, centro - Offset(brazo, 0f), centro + Offset(brazo, 0f), w * 0.035f, StrokeCap.Round)
        drawLine(Color.Black, centro - Offset(0f, brazo), centro + Offset(0f, brazo), w * 0.035f, StrokeCap.Round)
    }
}

/** Esquina superior derecha doblada de la tarjeta "Nuevo Diario". */
@Composable
fun EsquinaDoblada(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val r = w * 0.3f
        drawPath(
            Path().apply {
                moveTo(0f, 0f)
                lineTo(w, h)
                lineTo(r, h)
                quadraticTo(0f, h, 0f, h - r)
                close()
            },
            color
        )
    }
}

// ════════════════════════ Portadas personalizadas ("Crear nuevo diario") ════════════════════════

/** Estilo de letra de cada opción. Solo familias de Android: nada se descarga. */
fun estiloDe(fuente: FuenteDiario): TextStyle = when (fuente) {
    FuenteDiario.PREDETERMINADA -> TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium)
    FuenteDiario.NEGRITA -> TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.ExtraBold)
    FuenteDiario.CURSIVA -> TextStyle(fontFamily = FontFamily.Default, fontStyle = FontStyle.Italic)
    FuenteDiario.SERIF -> TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold)
    FuenteDiario.MONO -> TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
    FuenteDiario.MANUSCRITA -> TextStyle(fontFamily = FontFamily.Cursive)
    FuenteDiario.BEBAS_NEUE -> TextStyle(fontFamily = FamiliasDiario.bebasNeue)
    FuenteDiario.BLACK_OPS_ONE -> TextStyle(fontFamily = FamiliasDiario.blackOpsOne)
    FuenteDiario.BLAKA_INK -> TextStyle(fontFamily = FamiliasDiario.blakaInk)
    FuenteDiario.BUNGEE_INLINE -> TextStyle(fontFamily = FamiliasDiario.bungeeInline)
    FuenteDiario.BUNGEE -> TextStyle(fontFamily = FamiliasDiario.bungee)
    FuenteDiario.CARROIS_GOTHIC_SC -> TextStyle(fontFamily = FamiliasDiario.carroisGothicSc)
    FuenteDiario.CAVEAT -> TextStyle(fontFamily = FamiliasDiario.caveat)
    FuenteDiario.CHEWY -> TextStyle(fontFamily = FamiliasDiario.chewy)
    FuenteDiario.CHICLE -> TextStyle(fontFamily = FamiliasDiario.chicle)
}

/**
 * Fuentes propias del diario (res/font/diario_*.ttf), creadas una sola vez. Son solo de
 * Journaling: el tema de la app no las usa. Blaka Ink es de color (COLRv1): en Android 13+ se ve
 * a color y en versiones anteriores con su contorno simple.
 */
private object FamiliasDiario {
    val bebasNeue = FontFamily(Font(R.font.diario_bebas_neue))
    val blackOpsOne = FontFamily(Font(R.font.diario_black_ops_one))
    val blakaInk = FontFamily(Font(R.font.diario_blaka_ink))
    val bungeeInline = FontFamily(Font(R.font.diario_bungee_inline))
    val bungee = FontFamily(Font(R.font.diario_bungee))
    val carroisGothicSc = FontFamily(Font(R.font.diario_carrois_gothic_sc))
    // Variable (peso 200-700); en Android 7 se ve con su peso normal.
    val caveat = FontFamily(Font(R.font.diario_caveat))
    val chewy = FontFamily(Font(R.font.diario_chewy))
    val chicle = FontFamily(Font(R.font.diario_chicle))
}

/** Texto oscuro sobre pastas claras y claro sobre las oscuras. */
fun tintaSobre(fondo: Color): Color = if (fondo.luminance() > 0.45f) Color(0xFF1F1F22) else Color(0xFFFFFBF2)

/**
 * Portada elegida al crear un diario: la pasta según [portada], el [titulo] con su letra, en la
 * posición, giro y tamaño guardados y, arriba a la derecha, el emoji del [animo]. Sirve para la
 * vista previa grande y para la miniatura de la cuadrícula: todo se mide en fracciones del
 * tamaño, así se ve igual en ambas. Los tamaños de letra van en dp: la letra grande del sistema
 * no cambia la portada.
 *
 * El título puede tener varios renglones (Enter) y va en un área fija de la pasta
 * ([ANCHO_TITULO] × [ALTO_TITULO]), centrado. Un renglón largo pasa solo al siguiente entre
 * palabras; si una palabra no cabe a lo ancho o los renglones no caben a lo alto, la letra se
 * achica (ver [ajusteTitulo]) en vez de salirse por los lados.
 *
 * [tituloApagado] lo muestra tenue (nombre de ejemplo). Con [editorTitulo] el título se
 * reemplaza por un campo de texto en el mismo lugar, con el mismo estilo y giro.
 */
@Composable
fun PortadaPersonalizada(
    portada: PortadaDiario,
    titulo: String,
    animo: AnimoDiario?,
    modifier: Modifier = Modifier,
    mostrarAnimo: Boolean = true,
    tituloApagado: Boolean = false,
    editorTitulo: (@Composable (estilo: TextStyle, modifier: Modifier) -> Unit)? = null
) {
    val colorPasta = Color(portada.color)
    val tinta = tintaSobre(colorPasta)
    BoxWithConstraints(modifier.clipToBounds()) {
        val ancho = maxWidth
        val alto = maxHeight
        val densidad = LocalDensity.current
        Canvas(Modifier.fillMaxSize()) { pasta(portada.estilo, colorPasta, tinta) }
        val anchoTitulo = ancho * ANCHO_TITULO
        val estiloBase = estiloDe(portada.fuente).copy(
            color = if (tituloApagado) tinta.copy(alpha = 0.45f) else tinta,
            fontSize = with(densidad) { (ancho * 0.13f * portada.escala).toSp() },
            lineHeight = with(densidad) { (ancho * 0.16f * portada.escala).toSp() },
            textAlign = TextAlign.Center
        )
        val medidor = rememberTextMeasurer()
        val factor = remember(titulo, estiloBase, ancho, alto, densidad) {
            with(densidad) {
                ajusteTitulo(medidor, titulo, estiloBase, anchoTitulo.roundToPx(), (alto * ALTO_TITULO).roundToPx())
            }
        }
        val estilo = if (factor >= 1f) estiloBase else estiloBase.copy(
            fontSize = estiloBase.fontSize * factor,
            lineHeight = estiloBase.lineHeight * factor
        )
        // Centro del título en su posición, con el ancho fijo del área del título (el editor y
        // el texto guardado parten los renglones igual). El giro se aplica alrededor de su centro.
        val centro = Modifier
            .align(Alignment.Center)
            .offset(x = ancho * portada.tituloX, y = alto * portada.tituloY)
            .wrapContentSize(unbounded = true)
            .width(anchoTitulo)
        if (editorTitulo != null) {
            editorTitulo(estilo, centro.rotate(portada.giro))
        } else {
            Text(
                titulo, style = estilo, softWrap = true, overflow = TextOverflow.Visible,
                modifier = centro.rotate(portada.giro)
            )
        }
        if (mostrarAnimo && animo != null) {
            val descripcionAnimo = stringResource(R.string.diario_animo_desc, stringResource(animo.texto))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = ancho * 0.06f, end = ancho * (if (portada.estilo == EstiloPortada.CLASICO) 0.22f else 0.07f))
                    .size(ancho * 0.2f)
                    .background(Color.White.copy(alpha = 0.88f), CircleShape)
                    .clearAndSetSemantics { contentDescription = descripcionAnimo }
            ) {
                // Emoji o mascota; la mascota es alta y delgada, por eso va más grande.
                IconoAnimo(animo, ancho * if (animo.conImagen) 0.17f else 0.14f)
            }
        }
    }
}

/** Área del título, en fracciones de la pasta: deja margen a los lados (lomo, correa, borde). */
private const val ANCHO_TITULO = 0.76f
private const val ALTO_TITULO = 0.8f
/** Nunca se achica a menos de esto (un título larguísimo con la letra muy grande). */
private const val FACTOR_MINIMO = 0.15f

/**
 * Cuánto hay que achicar la letra del [titulo] (1 = nada) para que quepa en [anchoMax] ×
 * [altoMax] px: primero, que la palabra más ancha quepa en un renglón (así nunca se parte una
 * palabra ni se sale por los lados); después, que todos los renglones quepan a lo alto.
 */
private fun ajusteTitulo(medidor: TextMeasurer, titulo: String, estilo: TextStyle, anchoMax: Int, altoMax: Int): Float {
    if (titulo.isBlank() || anchoMax <= 0 || altoMax <= 0) return 1f
    // El ancho de una palabra crece parejo con el tamaño de letra: basta medirla una vez.
    val palabraMasAncha = titulo.split(Regex("\\s+")).filter { it.isNotEmpty() }
        .maxOfOrNull { medidor.measure(it, estilo, softWrap = false, maxLines = 1).size.width } ?: 0
    var factor = if (palabraMasAncha > anchoMax) anchoMax * 0.97f / palabraMasAncha else 1f
    while (factor > FACTOR_MINIMO) {
        val e = if (factor >= 1f) estilo
        else estilo.copy(fontSize = estilo.fontSize * factor, lineHeight = estilo.lineHeight * factor)
        val altoTexto = medidor.measure(titulo, e, constraints = Constraints(maxWidth = anchoMax)).size.height
        if (altoTexto <= altoMax) break
        factor *= 0.92f
    }
    return factor.coerceAtLeast(FACTOR_MINIMO)
}

/** La pasta sin título: pliegue, hojas que asoman y el adorno de cada diseño. */
private fun DrawScope.pasta(estilo: EstiloPortada, color: Color, tinta: Color) {
    val w = size.width
    val h = size.height
    val radio = CornerRadius(w * if (estilo == EstiloPortada.MINIMALISTA) 0.03f else 0.06f)
    val izquierda = if (estilo == EstiloPortada.ESPIRAL) w * 0.05f else 0f
    // Hojas que asoman por la derecha y abajo.
    drawRoundRect(Color(0xFFE9E4DA), Offset(izquierda + w * 0.02f, h * 0.012f), Size(w - izquierda - w * 0.02f, h * 0.988f), radio)
    val portada = Rect(izquierda, 0f, w * 0.975f, h * 0.985f)
    val forma = Path().apply { addRoundRect(RoundRect(portada, radio)) }
    val sombra = Color.Black.copy(alpha = 0.18f)
    clipPath(forma) {
        drawRect(color)
        when (estilo) {
            EstiloPortada.CLASICO -> {
                // Lomo más oscuro y costura.
                drawRect(sombra, Offset(0f, 0f), Size(w * 0.1f, h))
                drawLine(tinta.copy(alpha = 0.35f), Offset(w * 0.13f, h * 0.03f), Offset(w * 0.13f, h * 0.96f),
                    w * 0.008f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 0.03f, w * 0.02f)))
                // Elástico vertical.
                drawRect(Color.Black.copy(alpha = 0.28f), Offset(w * 0.83f, 0f), Size(w * 0.06f, h))
            }
            EstiloPortada.MINIMALISTA -> {
                drawRoundRect(tinta.copy(alpha = 0.4f), Offset(w * 0.07f, h * 0.05f), Size(w * 0.84f, h * 0.885f),
                    CornerRadius(w * 0.02f), style = Stroke(w * 0.006f))
                drawLine(tinta.copy(alpha = 0.4f), Offset(w * 0.36f, h * 0.84f), Offset(w * 0.62f, h * 0.84f), w * 0.008f, StrokeCap.Round)
            }
            EstiloPortada.ESPIRAL -> {
                drawRect(Color.Black.copy(alpha = 0.07f), Offset(izquierda, 0f), Size(w * 0.075f, h))
                // Renglones discretos.
                for (i in 1..3) {
                    val y = h * (0.82f + i * 0.04f)
                    drawLine(tinta.copy(alpha = 0.22f), Offset(w * 0.2f, y), Offset(w * 0.9f, y), w * 0.005f)
                }
            }
            EstiloPortada.EDITORIAL -> {
                // Patrón de rayas diagonales y una franja con puntos abajo.
                val paso = w * 0.11f
                var x = -h
                while (x < w) {
                    drawLine(tinta.copy(alpha = 0.1f), Offset(x, h), Offset(x + h, 0f), w * 0.03f)
                    x += paso
                }
                drawRect(tinta.copy(alpha = 0.85f), Offset(0f, h * 0.8f), Size(w, h * 0.07f))
                val puntos = 9
                repeat(puntos) { i ->
                    drawCircle(color, w * 0.012f, Offset(w * (i + 0.5f) / puntos, h * 0.835f))
                }
            }
            EstiloPortada.CUERO -> cuero(color)
            EstiloPortada.TAPA_DURA -> tapaDura(color)
            EstiloPortada.TELA -> tela(color)
        }
    }
    when (estilo) {
        EstiloPortada.CLASICO -> broche(color)
        EstiloPortada.ESPIRAL -> espiral(Color(0xFF3A3A3D))
        EstiloPortada.CUERO -> correaCuero(color)
        else -> Unit
    }
}

/** Puntos de grano fijos (misma semilla siempre): la textura no "baila" al redibujar. */
private fun DrawScope.grano(cantidad: Int, semilla: Int, radioMax: Float, alfa: Float) {
    val azar = Random(semilla)
    repeat(cantidad) { i ->
        val claro = i % 3 == 0
        drawCircle(
            (if (claro) Color.White else Color.Black).copy(alpha = alfa * (0.4f + azar.nextFloat() * 0.6f)),
            radioMax * (0.3f + azar.nextFloat() * 0.7f),
            Offset(azar.nextFloat() * size.width, azar.nextFloat() * size.height)
        )
    }
}

/** Oscurece los bordes, como el cuero o la tela gastados por el uso. */
private fun DrawScope.vineta(alfa: Float) {
    drawRect(
        Brush.radialGradient(
            0f to Color.Transparent, 0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = alfa),
            center = Offset(size.width * 0.52f, size.height * 0.48f),
            radius = size.height * 0.62f
        )
    )
}

/** Cuero: grano, brillo suave arriba, esquinas gastadas, lomo y costura alrededor. */
private fun DrawScope.cuero(color: Color) {
    val w = size.width
    val h = size.height
    grano(cantidad = 420, semilla = 17, radioMax = w * 0.012f, alfa = 0.09f)
    // Brillo del cuero arriba a la izquierda.
    drawRect(
        Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
            start = Offset(0f, 0f), end = Offset(w * 0.7f, h * 0.45f)
        )
    )
    vineta(0.38f)
    // Lomo con su propia costura.
    drawRect(Color.Black.copy(alpha = 0.22f), Offset(0f, 0f), Size(w * 0.09f, h))
    val hilo = Color(0xFFF4E7CF).copy(alpha = 0.7f)
    val puntada = PathEffect.dashPathEffect(floatArrayOf(w * 0.028f, w * 0.018f))
    drawLine(hilo, Offset(w * 0.115f, h * 0.035f), Offset(w * 0.115f, h * 0.95f), w * 0.007f, pathEffect = puntada)
    // Costura alrededor de la pasta.
    drawRoundRect(
        hilo, Offset(w * 0.15f, h * 0.035f), Size(w * 0.79f, h * 0.915f), CornerRadius(w * 0.05f),
        style = Stroke(w * 0.007f, pathEffect = puntada)
    )
}

/** Correa de cuero con costura y broche dorado de presión, a media altura del borde derecho. */
private fun DrawScope.correaCuero(color: Color) {
    val w = size.width
    val h = size.height
    val correa = Color.Black.copy(alpha = 0.3f).compositeOver(color)
    val arriba = Offset(w * 0.7f, h * 0.44f)
    val tam = Size(w * 0.3f, h * 0.12f)
    drawRoundRect(Color.Black.copy(alpha = 0.25f), arriba + Offset(0f, h * 0.008f), tam, CornerRadius(w * 0.05f))
    drawRoundRect(correa, arriba, tam, CornerRadius(w * 0.05f))
    drawRoundRect(
        Color(0xFFF4E7CF).copy(alpha = 0.6f), arriba + Offset(w * 0.025f, h * 0.014f),
        Size(tam.width, tam.height - h * 0.028f), CornerRadius(w * 0.035f),
        style = Stroke(w * 0.006f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 0.022f, w * 0.014f)))
    )
    val centro = Offset(w * 0.79f, h * 0.5f)
    drawCircle(Color(0xFF8E7434), w * 0.05f, centro)
    drawCircle(Color(0xFFE2C27A), w * 0.04f, centro)
    drawCircle(Color(0xFFB08F45), w * 0.018f, centro)
}

/** Tapa dura clásica: lomo con nervios dorados, canto y marco dorado doble con esquinas. */
private fun DrawScope.tapaDura(color: Color) {
    val w = size.width
    val h = size.height
    val oro = Color(0xFFD9B86A)
    vineta(0.22f)
    // Lomo de otro tono, con la bisagra marcada.
    drawRect(Color.Black.copy(alpha = 0.26f), Offset(0f, 0f), Size(w * 0.13f, h))
    drawLine(Color.Black.copy(alpha = 0.35f), Offset(w * 0.135f, 0f), Offset(w * 0.135f, h), w * 0.008f)
    drawLine(Color.White.copy(alpha = 0.12f), Offset(w * 0.145f, 0f), Offset(w * 0.145f, h), w * 0.004f)
    listOf(0.12f, 0.16f, 0.84f, 0.88f).forEach { y ->
        drawLine(oro.copy(alpha = 0.85f), Offset(w * 0.015f, h * y), Offset(w * 0.115f, h * y), w * 0.012f)
    }
    // Canto superior iluminado.
    drawRect(Color.White.copy(alpha = 0.1f), Offset(0f, 0f), Size(w, h * 0.012f))
    // Marco dorado doble.
    val izq = w * 0.21f
    val der = w * 0.9f
    val sup = h * 0.06f
    val inf = h * 0.925f
    drawRect(oro, Offset(izq, sup), Size(der - izq, inf - sup), style = Stroke(w * 0.009f))
    val m = w * 0.025f
    drawRect(oro.copy(alpha = 0.7f), Offset(izq + m, sup + m), Size(der - izq - 2 * m, inf - sup - 2 * m), style = Stroke(w * 0.004f))
    // Rombos en las esquinas.
    listOf(Offset(izq, sup), Offset(der, sup), Offset(izq, inf), Offset(der, inf)).forEach { c ->
        val r = w * 0.03f
        drawPath(
            Path().apply {
                moveTo(c.x, c.y - r); lineTo(c.x + r, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r, c.y); close()
            },
            oro
        )
    }
}

/** Tela/lino: trama de hilos finos cruzados, cinta de tela en el lomo con pespunte. */
private fun DrawScope.tela(color: Color) {
    val w = size.width
    val h = size.height
    val paso = w * 0.018f
    var y = 0f
    var i = 0
    while (y < h) {
        drawLine((if (i % 2 == 0) Color.White else Color.Black).copy(alpha = 0.06f), Offset(0f, y), Offset(w, y), paso * 0.45f)
        y += paso; i++
    }
    var x = 0f
    i = 0
    while (x < w) {
        drawLine((if (i % 2 == 0) Color.Black else Color.White).copy(alpha = 0.05f), Offset(x, 0f), Offset(x, h), paso * 0.45f)
        x += paso; i++
    }
    grano(cantidad = 160, semilla = 29, radioMax = w * 0.006f, alfa = 0.08f)
    vineta(0.2f)
    // Cinta de tela más oscura en el lomo, con pespunte a los dos lados.
    drawRect(Color.Black.copy(alpha = 0.2f), Offset(0f, 0f), Size(w * 0.16f, h))
    val hilo = tintaSobre(color).copy(alpha = 0.45f)
    val puntada = PathEffect.dashPathEffect(floatArrayOf(w * 0.02f, w * 0.014f))
    listOf(w * 0.03f, w * 0.14f).forEach { xp ->
        drawLine(hilo, Offset(xp, h * 0.02f), Offset(xp, h * 0.97f), w * 0.006f, pathEffect = puntada)
    }
}

/** Correa con broche que cruza el borde derecho de la pasta clásica. */
private fun DrawScope.broche(color: Color) {
    val w = size.width
    val h = size.height
    val correa = Color.Black.copy(alpha = 0.35f).compositeOver(color)
    drawRoundRect(correa, Offset(w * 0.74f, h * 0.45f), Size(w * 0.26f, h * 0.1f), CornerRadius(w * 0.03f))
    drawCircle(Color(0xFFD9B86A), w * 0.045f, Offset(w * 0.82f, h * 0.5f))
    drawCircle(Color(0xFF8E7434), w * 0.02f, Offset(w * 0.82f, h * 0.5f))
}

/** Miniatura del diseño para el selector: la pasta en el [color] elegido, sin título. */
@Composable
fun MiniaturaEstilo(estilo: EstiloPortada, color: Long, modifier: Modifier = Modifier) {
    val colorPasta = Color(color)
    val tinta = tintaSobre(colorPasta)
    Canvas(modifier) { pasta(estilo, colorPasta, tinta) }
}
