package com.example.unsuspiro

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

// ── Modo "Máquina de escribir con lámpara" (solo Journaling) ─────────────────────────────────
//
// Funciona directamente sobre las hojas del libro: al escribir en cualquier texto de la hoja
// (cuadros de texto y renglones de plantilla) aparecen el riel con el carro deslizante y el
// martillito que siguen al cursor, cada tecla suena con un clic real de máquina de escribir
// (res/raw/typewriter_key.ogg, recortado de un video) y encima del teclado va una barra
// redondeada con la Lámpara (hoja a oscuras con un cono de luz cálida sobre lo que se escribe),
// su amplitud e intensidad, y el botón para silenciar las teclas. No cambia lo escrito ni su
// formato: solo se dibuja encima de la hoja.

/** Preferencias del modo (en el mismo archivo privado que las otras del diario). */
internal object PreferenciaMaquinaEscribir {
    private const val ARCHIVO = "diario_preferencias"
    private const val SONIDO = "maquina_sonido_teclas"
    private const val LAMPARA = "maquina_lampara"
    private const val AMPLITUD = "maquina_lampara_amplitud"
    private const val INTENSIDAD = "maquina_lampara_intensidad"

    const val AMPLITUD_MIN = 0.5f
    const val AMPLITUD_MAX = 1.8f
    const val INTENSIDAD_MIN = 0.25f
    const val INTENSIDAD_MAX = 1f

    private fun prefs(context: Context) = context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

    fun sonido(context: Context): Boolean = prefs(context).getBoolean(SONIDO, true)
    fun guardarSonido(context: Context, activo: Boolean) = prefs(context).edit().putBoolean(SONIDO, activo).apply()
    fun lampara(context: Context): Boolean = prefs(context).getBoolean(LAMPARA, false)
    fun guardarLampara(context: Context, activa: Boolean) = prefs(context).edit().putBoolean(LAMPARA, activa).apply()
    fun amplitud(context: Context): Float =
        prefs(context).getFloat(AMPLITUD, 1f).coerceIn(AMPLITUD_MIN, AMPLITUD_MAX)
    fun guardarAmplitud(context: Context, valor: Float) = prefs(context).edit().putFloat(AMPLITUD, valor).apply()
    fun intensidad(context: Context): Float =
        prefs(context).getFloat(INTENSIDAD, 0.85f).coerceIn(INTENSIDAD_MIN, INTENSIDAD_MAX)
    fun guardarIntensidad(context: Context, valor: Float) = prefs(context).edit().putFloat(INTENSIDAD, valor).apply()
}

/**
 * Clic de tecla con [SoundPool] (baja latencia): se carga una vez y [teclear] no bloquea la UI.
 * Suena como sonido de la interfaz. [liberar] suelta el SoundPool al salir del libro.
 */
internal class SonidoTeclaMaquina(context: Context) {
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    @Volatile private var listo = false
    @Volatile private var liberado = false
    private val clic: Int

    init {
        // Hay un solo sonido: cualquier carga terminada bien es la del clic.
        pool.setOnLoadCompleteListener { _, _, estado -> if (estado == 0) listo = true }
        clic = pool.load(context, R.raw.typewriter_key, 1)
    }

    fun teclear() {
        if (!listo || liberado) return
        // Una variación mínima de velocidad para que no suene idéntico en cada letra.
        pool.play(clic, 0.85f, 0.85f, 1, 0, 0.95f + Random.nextFloat() * 0.1f)
    }

    fun liberar() {
        if (liberado) return
        liberado = true
        pool.release()
    }
}

/**
 * Estado del modo en el libro abierto: qué texto tiene el foco y dónde está su cursor (en
 * coordenadas de la ventana), más el sonido de las teclas. Lo informan los campos de la hoja
 * (ver [rememberCampoMaquina]) y lo dibuja [CapaMaquinaEscribir].
 */
internal class MaquinaEnHoja(private val sonido: SonidoTeclaMaquina) {
    /** Clave del campo con el foco; null = no se está escribiendo en la hoja. */
    var dueno by mutableStateOf<String?>(null)
        private set
    var cursorArriba by mutableStateOf(Offset.Zero)
        private set
    var cursorAbajo by mutableStateOf(Offset.Zero)
        private set
    var sonidoActivo by mutableStateOf(true)

    fun publicar(clave: String, arriba: Offset, abajo: Offset) {
        if (dueno != clave) dueno = clave
        if (cursorArriba != arriba) cursorArriba = arriba
        if (cursorAbajo != abajo) cursorAbajo = abajo
    }

    fun soltar(clave: String) {
        if (dueno == clave) dueno = null
    }

    fun teclear() {
        if (sonidoActivo) sonido.teclear()
    }
}

/** El modo del libro abierto (null fuera de los libros del diario: ahí no hace nada). */
internal val LocalMaquinaEnHoja = staticCompositionLocalOf<MaquinaEnHoja?> { null }

/** Crea el modo para el libro abierto y suelta su sonido al salir del libro. */
@Composable
internal fun rememberMaquinaEnHoja(): MaquinaEnHoja {
    val context = LocalContext.current.applicationContext
    val sonido = remember(context) { SonidoTeclaMaquina(context) }
    DisposableEffect(sonido) { onDispose { sonido.liberar() } }
    return remember(sonido) {
        MaquinaEnHoja(sonido).apply { sonidoActivo = PreferenciaMaquinaEscribir.sonido(context) }
    }
}

/**
 * Lo que un campo de texto de la hoja le cuenta al modo: su posición, su diseño y su cursor.
 * Uso: [modifier] en el campo, [alDisenar] en onTextLayout, [alFoco] en onFocusChanged,
 * [teclear] cuando cambia lo escrito y [Cursor] en cada composición.
 */
internal class CampoMaquina(private val maquina: MaquinaEnHoja?, private val clave: String) {
    private var coordenadas: LayoutCoordinates? = null
    private var diseno: TextLayoutResult? = null
    private var cursor = 0
    private var enfocado = false

    val modifier: Modifier =
        if (maquina == null) Modifier else Modifier.onGloballyPositioned { coordenadas = it; publicar() }

    fun alDisenar(r: TextLayoutResult) {
        diseno = r
        publicar()
    }

    fun alFoco(foco: Boolean) {
        enfocado = foco
        if (foco) publicar() else maquina?.soltar(clave)
    }

    fun teclear() {
        maquina?.teclear()
    }

    /** El cursor ([fin] de la selección) en el texto como se ve (con viñetas, etc.). */
    @Composable
    fun Cursor(fin: Int, transformacion: VisualTransformation, texto: String) {
        SideEffect {
            val visto = runCatching {
                transformacion.filter(androidx.compose.ui.text.AnnotatedString(texto)).offsetMapping.originalToTransformed(fin)
            }.getOrDefault(fin)
            if (visto != cursor) {
                cursor = visto
                publicar()
            }
        }
    }

    fun soltar() {
        maquina?.soltar(clave)
    }

    private fun publicar() {
        val m = maquina ?: return
        if (!enfocado) return
        val d = diseno ?: return
        val c = coordenadas?.takeIf { it.isAttached } ?: return
        val n = d.layoutInput.text.length
        val r = runCatching { d.getCursorRect(cursor.coerceIn(0, n)) }.getOrNull() ?: return
        m.publicar(clave, c.localToRoot(Offset(r.left, r.top)), c.localToRoot(Offset(r.left, r.bottom)))
    }
}

@Composable
internal fun rememberCampoMaquina(clave: String): CampoMaquina {
    val maquina = LocalMaquinaEnHoja.current
    val campo = remember(maquina, clave) { CampoMaquina(maquina, clave) }
    DisposableEffect(campo) { onDispose { campo.soltar() } }
    return campo
}

// Colores del modo (solo esta pantalla: no tocan el tema de la app).
private val Penumbra = Color(0xFF1C1B19)
private val LuzCalida = Color(0xFFFFE9B8)
private val CarroGris = Color(0xFFB8BBBF)
private val CarroGrisSombra = Color(0xFF9A9EA3)
private val CarroGrisOscuro = Color(0xFF4A4D51)
private val CarroGrisOscuroSombra = Color(0xFF35383B)
private val RielClaro = Color(0xFF5B6166)
private val RielMedio = Color(0xFF2D3134)
private val RielOscuro = Color(0xFF16191B)
private val Metal = Color(0xFF46494C)
private val PuntoAmarillo = Color(0xFFF2C230)
private val PuntoAzul = Color(0xFF3B7DD8)
private val PuntoRojo = Color(0xFFD5574A)
private val TintaBarra = Color(0xFF2A2824)

private val DEBAJO_RIEL = 18.dp
private val ANCHO_CARRO = 64.dp
private val ALTO_CARRO = 24.dp
private val ALTO_CONO = 170.dp
private val ANCHO_CONO = 190.dp

/**
 * Riel, carro y martillito sobre la hoja, siguiendo el cursor del texto con el foco; con la
 * [lampara], la hoja queda a oscuras salvo el cono de luz. [origen] es la esquina de esta capa
 * en la ventana. No recibe toques (todo llega a la hoja de abajo).
 */
@Composable
internal fun CapaMaquinaEscribir(
    maquina: MaquinaEnHoja,
    visible: Boolean,
    lampara: Boolean,
    amplitud: Float,
    intensidad: Float,
    origen: Offset,
    modifier: Modifier = Modifier
) {
    val activo = visible && maquina.dueno != null
    val aparece by animateFloatAsState(if (activo) 1f else 0f, tween(220), label = "maquina")
    val avance by animateFloatAsState(if (activo && lampara) 1f else 0f, tween(700), label = "lampara")
    val arriba = maquina.cursorArriba - origen
    val abajo = maquina.cursorAbajo - origen
    val carroX by animateFloatAsState(
        abajo.x,
        spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "carro"
    )
    val baseLinea by animateFloatAsState(abajo.y, tween(180), label = "linea")
    if (aparece <= 0.01f) return
    Canvas(
        modifier.graphicsLayer {
            alpha = aparece
            // Capa propia: el cono "abre" la penumbra sin tocar la hoja de abajo.
            compositingStrategy = CompositingStrategy.Offscreen
        }
    ) {
        val rielY = baseLinea + DEBAJO_RIEL.toPx()
        if (avance > 0.01f) dibujarLampara(carroX, rielY, avance, amplitud, intensidad)
        dibujarRielYCarro(carroX, rielY, baseLinea, (abajo.y - arriba.y).coerceAtLeast(1f), avance)
    }
}

/** Hoja a oscuras con un cono de luz cálida que nace del carro y se abre hacia arriba. */
private fun DrawScope.dibujarLampara(carroX: Float, rielY: Float, avance: Float, amplitud: Float, intensidad: Float) {
    drawRect(Penumbra.copy(alpha = 0.9f * avance))
    val origen = Offset(carroX, rielY - ALTO_CARRO.toPx() / 2f)
    val alto = ALTO_CONO.toPx() * amplitud
    val abajo = 24.dp.toPx() * (0.6f + amplitud * 0.4f)
    val arriba = ANCHO_CONO.toPx() * amplitud
    // Tres pasadas, cada una más ancha y tenue: bordes suaves.
    val pasadas = listOf(1.35f to 0.3f, 1.15f to 0.55f, 1f to 1f)
    fun cono(abre: Float) = Path().apply {
        moveTo(origen.x - abajo * abre, origen.y)
        lineTo(origen.x - arriba * abre, origen.y - alto * abre)
        lineTo(origen.x + arriba * abre, origen.y - alto * abre)
        lineTo(origen.x + abajo * abre, origen.y)
        close()
    }
    // 1) La luz quita la penumbra: se ve la hoja tal cual debajo.
    pasadas.forEach { (abre, fuerza) ->
        drawPath(
            cono(abre),
            Brush.radialGradient(
                0f to Color.Black.copy(alpha = fuerza * intensidad),
                0.5f to Color.Black.copy(alpha = fuerza * 0.7f * intensidad),
                1f to Color.Transparent,
                center = origen,
                radius = alto * 1.1f * abre
            ),
            blendMode = BlendMode.DstOut
        )
    }
    drawCircle(
        Brush.radialGradient(listOf(Color.Black.copy(alpha = intensidad), Color.Transparent), center = origen, radius = 44.dp.toPx()),
        radius = 44.dp.toPx(), center = origen, blendMode = BlendMode.DstOut
    )
    // 2) Y la tiñe de luz cálida.
    drawPath(
        cono(1.1f),
        Brush.radialGradient(
            listOf(LuzCalida.copy(alpha = 0.32f * intensidad * avance), Color.Transparent),
            center = origen,
            radius = alto * 1.2f
        )
    )
}

/** Riel horizontal con sus topes, el carro (cápsula gris con 3 puntitos: amarillo, azul y rojo) y el martillito. */
private fun DrawScope.dibujarRielYCarro(carroX: Float, rielY: Float, baseLinea: Float, altoLinea: Float, oscuro: Float) {
    val grueso = 6.dp.toPx()
    drawRect(
        Brush.verticalGradient(listOf(RielClaro, RielMedio, RielOscuro), startY = rielY - grueso / 2f, endY = rielY + grueso / 2f),
        topLeft = Offset(0f, rielY - grueso / 2f),
        size = Size(size.width, grueso)
    )
    val tope = Size(9.dp.toPx(), 13.dp.toPx())
    listOf(6.dp.toPx(), size.width - 6.dp.toPx() - tope.width).forEach { x ->
        drawRoundRect(RielOscuro, Offset(x, rielY - tope.height / 2f), tope, CornerRadius(2.dp.toPx()))
    }

    // Martillito: cabeza justo debajo de la letra y vástago hasta el carro.
    val altoCarro = ALTO_CARRO.toPx()
    val cabeza = Size((altoLinea * 0.55f).coerceIn(8.dp.toPx(), 16.dp.toPx()), 3.dp.toPx())
    val arribaMartillo = baseLinea + 1.dp.toPx()
    drawRect(Metal, Offset(carroX - cabeza.width / 2f, arribaMartillo), cabeza)
    val vastago = 2.5.dp.toPx()
    val largo = (rielY - altoCarro / 2f) - (arribaMartillo + cabeza.height)
    if (largo > 0f) drawRect(Metal, Offset(carroX - vastago / 2f, arribaMartillo + cabeza.height), Size(vastago, largo))

    // Carro: sombra, cápsula y puntitos.
    val anchoCarro = ANCHO_CARRO.toPx()
    val esquina = CornerRadius(altoCarro / 2f)
    drawRoundRect(
        Color.Black.copy(alpha = 0.28f),
        Offset(carroX - anchoCarro / 2f, rielY - altoCarro / 2f + 2.5.dp.toPx()),
        Size(anchoCarro, altoCarro),
        esquina
    )
    drawRoundRect(
        Brush.verticalGradient(
            listOf(lerp(CarroGris, CarroGrisOscuro, oscuro), lerp(CarroGrisSombra, CarroGrisOscuroSombra, oscuro)),
            startY = rielY - altoCarro / 2f,
            endY = rielY + altoCarro / 2f
        ),
        Offset(carroX - anchoCarro / 2f, rielY - altoCarro / 2f),
        Size(anchoCarro, altoCarro),
        esquina
    )
    val radio = 2.6.dp.toPx()
    listOf(PuntoAmarillo, PuntoAzul, PuntoRojo).forEachIndexed { i, c ->
        drawCircle(c, radio, Offset(carroX - 19.dp.toPx() + i * 8.dp.toPx(), rielY))
    }
}

/**
 * Barra compacta y redondeada justo encima del teclado: Lámpara, sonido de las teclas y, con
 * la lámpara encendida, amplitud e intensidad de la luz (cambian en vivo al moverlas).
 */
@Composable
internal fun BarraLamparaMaquina(
    lampara: Boolean,
    onLampara: () -> Unit,
    sonidoActivo: Boolean,
    onSonido: () -> Unit,
    amplitud: Float,
    onAmplitud: (Float) -> Unit,
    intensidad: Float,
    onIntensidad: (Float) -> Unit,
    onSoltarAjuste: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .shadow(3.dp, RoundedCornerShape(50))
            .background(Color(0xFFFBF8F1), RoundedCornerShape(50))
            .padding(horizontal = 6.dp)
    ) {
        BotonBarraMaquina(IconoLampara, stringResource(R.string.diario_maquina_lampara), activo = lampara, onClick = onLampara)
        BotonBarraMaquina(
            if (sonidoActivo) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
            stringResource(if (sonidoActivo) R.string.diario_maquina_silenciar else R.string.diario_maquina_activar_sonido),
            activo = false,
            onClick = onSonido
        )
        if (lampara) {
            AjusteLuz(
                stringResource(R.string.diario_maquina_amplitud), amplitud,
                PreferenciaMaquinaEscribir.AMPLITUD_MIN..PreferenciaMaquinaEscribir.AMPLITUD_MAX,
                onAmplitud, onSoltarAjuste, Modifier.weight(1f)
            )
            AjusteLuz(
                stringResource(R.string.diario_maquina_intensidad), intensidad,
                PreferenciaMaquinaEscribir.INTENSIDAD_MIN..PreferenciaMaquinaEscribir.INTENSIDAD_MAX,
                onIntensidad, onSoltarAjuste, Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun AjusteLuz(
    texto: String,
    valor: Float,
    rango: ClosedFloatingPointRange<Float>,
    onCambio: (Float) -> Unit,
    onSoltar: () -> Unit,
    modifier: Modifier
) {
    Column(modifier.padding(horizontal = 4.dp)) {
        Text(texto, color = TintaBarra, fontSize = 10.sp, lineHeight = 11.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp, top = 4.dp))
        Slider(
            value = valor,
            onValueChange = onCambio,
            valueRange = rango,
            onValueChangeFinished = onSoltar,
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFFE5973A),
                activeTrackColor = Color(0xFFF0B866),
                inactiveTrackColor = Color(0xFFE2DCCD)
            ),
            modifier = Modifier.height(30.dp)
        )
    }
}

@Composable
private fun BotonBarraMaquina(icono: ImageVector, descripcion: String, activo: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .background(if (activo) LuzCalida else Color.Transparent, CircleShape)
        ) {
            Icon(icono, contentDescription = descripcion, tint = TintaBarra, modifier = Modifier.size(22.dp))
        }
    }
}

/** Lámpara de escritorio (base, brazo articulado y pantalla con luz). */
private val IconoLampara: ImageVector by lazy {
    ImageVector.Builder("lampara", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            // Base y brazo.
            moveTo(4.5f, 21f); lineTo(13.5f, 21f)
            moveTo(9f, 21f); lineTo(6.5f, 13.5f); lineTo(12f, 8.5f)
            // Rayos de luz.
            moveTo(17.2f, 13.2f); lineTo(18.2f, 15.2f)
            moveTo(20.2f, 12f); lineTo(21.8f, 13f)
        }
        path(fill = SolidColor(Color.Black)) {
            // Pantalla.
            moveTo(10.6f, 7.2f); lineTo(16.2f, 2.8f); lineTo(20.4f, 9.6f); lineTo(13.6f, 11.2f); close()
            // Articulación.
            moveTo(5.2f, 13.5f); arcTo(1.3f, 1.3f, 0f, true, true, 7.8f, 13.5f); arcTo(1.3f, 1.3f, 0f, true, true, 5.2f, 13.5f); close()
        }
    }.build()
}
