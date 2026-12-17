package com.example.unsuspiro

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.Tipografia
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

// "Toma de agua" (Journaling, desde el +): una botella con su escala en litros y, al lado, una
// barra para subir o bajar lo tomado hoy. Se guarda con el diario de la cuenta (archivo local de
// Journaling); solo se conserva lo del día: al cambiar de día vuelve a 0 (la meta y el vaso quedan).

// ════════════════════════ Modelo (sin Android) ════════════════════════

data class AguaDiario(
    val metaMl: Int = META_INICIAL,
    /** Lo que suman/restan los botones + y −. */
    val vasoMl: Int = VASO_INICIAL,
    /** Día de [tomadoMl] ("aaaaMMdd", hora local); vacío = nunca se registró. */
    val dia: String = "",
    val tomadoMl: Int = 0
) {
    /**
     * El día al que va lo que se registre: [hoy], salvo que lo guardado sea de un día POSTERIOR
     * (el reloj se atrasó a mano o se viajó a una zona horaria con fecha anterior). En ese caso
     * se sigue con lo guardado: así volver la fecha atrás no borra lo tomado ese día.
     */
    fun diaEfectivo(hoy: String): String = if (dia.length == 8 && dia > hoy) dia else hoy

    /** Lo de [hoy]: si lo guardado es de un día anterior, empieza en 0 (meta y vaso se conservan). */
    fun deHoy(hoy: String): AguaDiario = diaEfectivo(hoy).let { d -> if (dia == d) this else copy(dia = d, tomadoMl = 0) }

    fun conTomado(ml: Int, hoy: String): AguaDiario = copy(dia = diaEfectivo(hoy), tomadoMl = ml.coerceIn(0, MAX_TOMADO))

    /** Suma (o resta, si [ml] es negativo) a lo de hoy, sin bajar de 0. */
    fun sumar(ml: Int, hoy: String): AguaDiario = deHoy(hoy).let { it.conTomado(it.tomadoMl + ml, hoy) }

    /** 0..1 respecto de la meta (pasarse de la meta cuenta como 1). */
    val progreso: Float get() = if (metaMl <= 0) 0f else (tomadoMl.toFloat() / metaMl).coerceIn(0f, 1f)

    fun limitada(): AguaDiario = copy(
        metaMl = metaMl.coerceIn(META_MIN, META_MAX),
        vasoMl = vasoMl.coerceIn(VASO_MIN, VASO_MAX),
        tomadoMl = tomadoMl.coerceIn(0, MAX_TOMADO)
    )

    companion object {
        const val META_INICIAL = 2000
        const val META_MIN = 500
        const val META_MAX = 6000
        const val PASO_META = 250
        const val VASO_INICIAL = 250
        const val VASO_MIN = 50
        const val VASO_MAX = 1000
        const val MAX_TOMADO = 10_000
        /** Al arrastrar la barra o tocar la botella, de 50 en 50 ml. */
        const val PASO_ARRASTRE = 50
        val METAS = listOf(1500, 2000, 2500, 3000)
        val VASOS = listOf(150, 200, 250, 330, 500)

        fun diaDe(ms: Long): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(ms))

        /** Lo que marca la barra al tocarla a la altura [fraccion] (0 abajo, 1 arriba). */
        fun mlEnFraccion(fraccion: Float, metaMl: Int): Int =
            ((fraccion.coerceIn(0f, 1f) * metaMl / PASO_ARRASTRE).roundToInt() * PASO_ARRASTRE)

        fun aJson(a: AguaDiario): JSONObject =
            JSONObject().put("meta", a.metaMl).put("vaso", a.vasoMl).put("dia", a.dia).put("tomado", a.tomadoMl)

        /** Los diarios anteriores no lo traen (= valores iniciales). */
        fun leer(o: JSONObject?): AguaDiario =
            if (o == null) AguaDiario()
            else AguaDiario(
                metaMl = o.optInt("meta", META_INICIAL),
                vasoMl = o.optInt("vaso", VASO_INICIAL),
                dia = o.optString("dia").filter { it.isDigit() }.take(8),
                tomadoMl = o.optInt("tomado", 0)
            ).limitada()
    }
}

/** "1,25 L" / "2 L" según el idioma del teléfono. */
internal fun litrosTexto(ml: Int): String {
    val f = NumberFormat.getNumberInstance(Locale.getDefault()).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 2
    }
    return f.format(ml / 1000.0) + " L"
}

private val AguaClara = Color(0xFF81D4FA)
private val AguaOscura = Color(0xFF0288D1)

// ════════════════════════ Pantalla ════════════════════════

@Composable
internal fun PantallaAguaDiario(vm: DiarioViewModel, onVolver: () -> Unit) {
    BackHandler(onBack = onVolver)
    val app = LocalContext.current.applicationContext
    var hoy by remember { mutableStateOf(AguaDiario.diaDe(System.currentTimeMillis())) }
    // La fecha de este momento (y la deja al día en pantalla). Se usa en cada toque, así un vaso
    // tomado pasada la medianoche nunca se suma al día anterior.
    val hoyAhora: () -> String = {
        AguaDiario.diaDe(System.currentTimeMillis()).also { if (it != hoy) hoy = it }
    }
    // Si la pantalla queda abierta a medianoche, el día cambia solo (como mucho en un minuto)...
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            hoyAhora()
        }
    }
    // ...y al volver a la app (o tras cambiar la fecha u hora del teléfono) se revisa enseguida.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hoyAhora() }
    // Mientras la pantalla está abierta manda este estado; se guarda poco después de cada cambio
    // (al arrastrar, solo cuando se deja quieto) y, si quedó algo, al salir.
    var agua by remember { mutableStateOf(vm.aguaActual) }
    val avisar: (Boolean) -> Unit = { bien ->
        if (!bien) Toast.makeText(app, R.string.diario_error_guardar, Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(agua) {
        delay(400)
        if (agua != vm.aguaActual) vm.guardarAgua(agua, avisar)
    }
    val ultimo by rememberUpdatedState(agua)
    DisposableEffect(Unit) {
        onDispose { if (ultimo != vm.aguaActual) vm.guardarAgua(ultimo, avisar) }
    }
    var configurando by rememberSaveable { mutableStateOf(false) }

    val actual = agua.deHoy(hoy)
    val visible by animateFloatAsState(actual.progreso, tween(450), label = "agua")
    val faltan = (actual.metaMl - actual.tomadoMl).coerceAtLeast(0)

    Column(Modifier.fillMaxSize().padding(horizontal = Espacios.xl, vertical = Espacios.m)) {
        EncabezadoDiario(stringResource(R.string.diario_agua_titulo), onVolver) {
            IconButton(onClick = { configurando = true }) {
                Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.diario_agua_configurar), tint = LocalAcentoDiario.current)
            }
        }
        Spacer(Modifier.height(Espacios.l))
        Text(
            stringResource(R.string.diario_agua_de_meta, litrosTexto(actual.tomadoMl), litrosTexto(actual.metaMl)),
            color = Oscuro.texto, fontSize = Tipografia.tituloDialogo, fontWeight = FontWeight.Black,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
        )
        Text(
            if (faltan == 0) stringResource(R.string.diario_agua_cumplida)
            else stringResource(R.string.diario_agua_faltan, litrosTexto(faltan)),
            color = if (faltan == 0) AguaClara else Oscuro.textoSecundario, fontSize = Tipografia.apoyo,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(Espacios.l))

        Row(
            Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BotellaAgua(
                metaMl = actual.metaMl,
                progreso = visible,
                // Tocar o arrastrar sobre la botella hace lo mismo que la barra.
                onFraccion = { f -> agua = agua.conTomado(AguaDiario.mlEnFraccion(f, actual.metaMl), hoyAhora()) },
                modifier = Modifier.fillMaxHeight().aspectRatio(0.46f, matchHeightConstraintsFirst = true)
            )
            Spacer(Modifier.width(Espacios.xxl))
            BarraLitros(
                tomadoMl = actual.tomadoMl,
                metaMl = actual.metaMl,
                vasoMl = actual.vasoMl,
                onFraccion = { f -> agua = agua.conTomado(AguaDiario.mlEnFraccion(f, actual.metaMl), hoyAhora()) },
                onSumar = { ml -> agua = agua.sumar(ml, hoyAhora()) },
                modifier = Modifier.fillMaxHeight()
            )
        }

        Spacer(Modifier.height(Espacios.l))
        BotonPrincipalJit(
            texto = stringResource(R.string.diario_agua_vaso, actual.vasoMl),
            onClick = { agua = agua.sumar(actual.vasoMl, hoyAhora()) },
            icono = Icons.Rounded.LocalDrink,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(Espacios.s))
        Text(
            stringResource(R.string.diario_agua_ayuda),
            color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (configurando) {
        DialogoAgua(
            inicial = actual,
            onCerrar = { configurando = false },
            onListo = { meta, vaso, reiniciar ->
                configurando = false
                val d = hoyAhora()
                var nuevo = agua.deHoy(d).copy(metaMl = meta, vasoMl = vaso).limitada()
                if (reiniciar) nuevo = nuevo.conTomado(0, d)
                agua = nuevo
            }
        )
    }
}

// ════════════════════════ Botella ════════════════════════

/** Silueta de la botella dentro de [w]×[h]: tapa aparte, cuello y cuerpo redondeado. */
private fun siluetaBotella(w: Float, h: Float): Path = Path().apply {
    val izq = w * 0.30f
    val der = w * 0.70f
    val r = w * 0.16f
    moveTo(izq, h * 0.08f)
    lineTo(der, h * 0.08f)
    lineTo(der, h * 0.15f)
    cubicTo(der, h * 0.21f, w, h * 0.20f, w, h * 0.28f)
    lineTo(w, h - r)
    cubicTo(w, h, w, h, w - r, h)
    lineTo(r, h)
    cubicTo(0f, h, 0f, h, 0f, h - r)
    lineTo(0f, h * 0.28f)
    cubicTo(0f, h * 0.20f, izq, h * 0.21f, izq, h * 0.15f)
    close()
}

/** Desde dónde (fracción del alto, de arriba) empieza la escala: el agua llena el cuerpo. */
private const val TOPE_ESCALA = 0.30f

@Composable
private fun BotellaAgua(metaMl: Int, progreso: Float, onFraccion: (Float) -> Unit, modifier: Modifier = Modifier) {
    val medidor = rememberTextMeasurer()
    val ola = rememberInfiniteTransition(label = "ola")
    val fase by ola.animateFloat(
        0f, (2 * PI).toFloat(),
        infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "fase"
    )
    val alFraccion by rememberUpdatedState(onFraccion)
    val descripcion = stringResource(R.string.diario_agua_botella, (progreso * 100).roundToInt())
    Canvas(
        modifier
            .semantics { contentDescription = descripcion }
            .pointerInput(Unit) {
                val borde = 3.dp.toPx()
                fun fraccion(y: Float): Float {
                    val alto = size.height - 2 * borde
                    val abajo = borde + alto
                    val arriba = borde + alto * TOPE_ESCALA
                    return ((abajo - y) / (abajo - arriba)).coerceIn(0f, 1f)
                }
                awaitEachGesture {
                    val toque = awaitFirstDown()
                    toque.consume()
                    alFraccion(fraccion(toque.position.y))
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == toque.id } ?: break
                        if (!c.pressed) break
                        c.consume()
                        alFraccion(fraccion(c.position.y))
                    }
                }
            }
    ) {
        val trazo = 3.dp.toPx()
        inset(trazo) {
            val w = size.width
            val h = size.height
            val silueta = siluetaBotella(w, h)
            // Tapa.
            drawRoundRect(
                AguaOscura, topLeft = Offset(w * 0.27f, 0f), size = Size(w * 0.46f, h * 0.07f),
                cornerRadius = CornerRadius(w * 0.05f)
            )
            // Vidrio.
            drawPath(silueta, Color.White.copy(alpha = 0.06f))
            val arriba = h * TOPE_ESCALA
            val nivel = h - (h - arriba) * progreso
            if (progreso > 0f) {
                clipPath(silueta) {
                    val agua = Path().apply {
                        val amplitud = if (progreso >= 1f) 0f else h * 0.012f
                        moveTo(0f, nivel)
                        var x = 0f
                        while (x <= w) {
                            lineTo(x, nivel + amplitud * sin(fase + x / w * 2f * PI.toFloat()))
                            x += w / 24f
                        }
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(agua, Brush.verticalGradient(listOf(AguaClara, AguaOscura), startY = nivel, endY = h))
                    // Brillo del vidrio sobre el agua.
                    drawRect(Color.White.copy(alpha = 0.18f), topLeft = Offset(w * 0.12f, arriba), size = Size(w * 0.07f, h - arriba - w * 0.1f))
                }
            }
            // Escala: una marca cada 250 ml; con número cada 500 ml (cada litro si la meta es grande).
            val paso = 250
            val cadaNumero = if (metaMl > 3000) 1000 else 500
            val estilo = TextStyle(color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            var ml = paso
            while (ml < metaMl) {
                val y = h - (h - arriba) * (ml.toFloat() / metaMl)
                val conNumero = ml % cadaNumero == 0
                drawLine(
                    Color.White.copy(alpha = if (conNumero) 0.8f else 0.45f),
                    Offset(w - (if (conNumero) w * 0.22f else w * 0.12f), y), Offset(w - trazo, y),
                    strokeWidth = if (conNumero) 2.dp.toPx() else 1.dp.toPx()
                )
                if (conNumero) {
                    val t = medidor.measure(litrosTexto(ml), estilo)
                    drawText(t, topLeft = Offset(w - w * 0.25f - t.size.width, y - t.size.height / 2f))
                }
                ml += paso
            }
            // La meta, arriba de la escala.
            drawLine(
                AguaClara, Offset(0f, arriba), Offset(w, arriba), strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            )
            val tMeta = medidor.measure(litrosTexto(metaMl), estilo.copy(color = AguaClara))
            drawText(tMeta, topLeft = Offset(w - w * 0.25f - tMeta.size.width, arriba + 4.dp.toPx()))
            drawPath(silueta, Color.White.copy(alpha = 0.6f), style = Stroke(width = trazo))
        }
    }
}

// ════════════════════════ Barra de litros ════════════════════════

/** + arriba, barra vertical (tocar o arrastrar fija lo tomado) y − abajo. */
@Composable
private fun BarraLitros(
    tomadoMl: Int,
    metaMl: Int,
    vasoMl: Int,
    onFraccion: (Float) -> Unit,
    onSumar: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val alFraccion by rememberUpdatedState(onFraccion)
    val progreso = if (metaMl <= 0) 0f else (tomadoMl.toFloat() / metaMl).coerceIn(0f, 1f)
    val descripcion = stringResource(R.string.diario_agua_barra)
    val valor = litrosTexto(tomadoMl)
    Column(modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BotonRedondoAgua(Icons.Rounded.Add, stringResource(R.string.diario_agua_sumar, vasoMl)) { onSumar(vasoMl) }
        Spacer(Modifier.height(Espacios.s))
        Box(
            Modifier
                .weight(1f)
                .width(46.dp)
                .clip(RoundedCornerShape(23.dp))
                .background(Oscuro.campo)
                .border(1.dp, Oscuro.bordeCampo, RoundedCornerShape(23.dp))
                .semantics {
                    contentDescription = "$descripcion: $valor"
                    progressBarRangeInfo = ProgressBarRangeInfo(tomadoMl.toFloat(), 0f..metaMl.toFloat())
                    setProgress { v -> alFraccion(if (metaMl <= 0) 0f else v / metaMl); true }
                }
                .pointerInput(Unit) {
                    fun fraccion(y: Float) = (1f - y / size.height).coerceIn(0f, 1f)
                    awaitEachGesture {
                        val toque = awaitFirstDown()
                        toque.consume()
                        alFraccion(fraccion(toque.position.y))
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == toque.id } ?: break
                            if (!c.pressed) break
                            c.consume()
                            alFraccion(fraccion(c.position.y))
                        }
                    }
                }
        ) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(progreso)
                    .background(Brush.verticalGradient(listOf(AguaClara, AguaOscura)))
            )
            // Perilla: marca dónde está lo tomado.
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val y = maxHeight * (1f - progreso)
                Box(
                    Modifier
                        .offset(y = (y - 4.dp).coerceIn(0.dp, maxHeight - 8.dp))
                        .padding(horizontal = 6.dp)
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(Color.White, CircleShape)
                )
            }
        }
        Spacer(Modifier.height(Espacios.s))
        BotonRedondoAgua(Icons.Rounded.Remove, stringResource(R.string.diario_agua_restar, vasoMl)) { onSumar(-vasoMl) }
    }
}

@Composable
private fun BotonRedondoAgua(icono: androidx.compose.ui.graphics.vector.ImageVector, descripcion: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(52.dp)
            .background(Oscuro.tarjeta, CircleShape)
            .border(1.dp, Oscuro.borde, CircleShape)
    ) {
        Icon(icono, contentDescription = descripcion, tint = AguaClara, modifier = Modifier.size(28.dp))
    }
}

// ════════════════════════ Meta y vaso ════════════════════════

@Composable
private fun DialogoAgua(inicial: AguaDiario, onCerrar: () -> Unit, onListo: (meta: Int, vaso: Int, reiniciar: Boolean) -> Unit) {
    var meta by rememberSaveable { mutableIntStateOf(inicial.metaMl) }
    var vaso by rememberSaveable { mutableIntStateOf(inicial.vasoMl) }
    var reiniciar by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(R.string.diario_agua_configurar)) },
        text = {
            Column {
                Text(stringResource(R.string.diario_agua_meta_diaria), color = Oscuro.textoSecundario, fontSize = Tipografia.apoyo)
                Spacer(Modifier.height(Espacios.s))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { meta = (meta - AguaDiario.PASO_META).coerceAtLeast(AguaDiario.META_MIN) },
                        enabled = meta > AguaDiario.META_MIN
                    ) { Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.diario_agua_meta_menos)) }
                    Text(
                        litrosTexto(meta), color = Oscuro.texto, fontSize = Tipografia.valorCampo, fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { meta = (meta + AguaDiario.PASO_META).coerceAtMost(AguaDiario.META_MAX) },
                        enabled = meta < AguaDiario.META_MAX
                    ) { Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.diario_agua_meta_mas)) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Espacios.s)) {
                    AguaDiario.METAS.forEach { m -> OpcionJournal(litrosTexto(m), meta == m) { meta = m } }
                }
                Spacer(Modifier.height(Espacios.l))
                Text(stringResource(R.string.diario_agua_tamano_vaso), color = Oscuro.textoSecundario, fontSize = Tipografia.apoyo)
                Spacer(Modifier.height(Espacios.s))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Espacios.s)) {
                    AguaDiario.VASOS.forEach { v -> OpcionJournal("$v ml", vaso == v) { vaso = v } }
                }
                Spacer(Modifier.height(Espacios.l))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Checkbox) { reiniciar = !reiniciar },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = reiniciar, onCheckedChange = null)
                    Spacer(Modifier.width(Espacios.s))
                    Text(stringResource(R.string.diario_agua_reiniciar), color = Oscuro.texto, fontSize = Tipografia.apoyo)
                }
            }
        },
        confirmButton = {
            BotonTextoVivo(onClick = { onListo(meta, vaso, reiniciar) }) {
                Text(stringResource(R.string.diario_agua_listo), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.diario_cancelar_nombre)) } }
    )
}

/** Píldora elegible de las pantallas de agua y ahorros (solo Journaling). */
@Composable
internal fun OpcionJournal(texto: String, elegida: Boolean, onClick: () -> Unit) {
    val acento = LocalAcentoDiario.current
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (elegida) acento else Oscuro.campo)
            .border(1.dp, if (elegida) acento else Oscuro.bordeCampo, CircleShape)
            .semantics { selected = elegida }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            texto, fontSize = Tipografia.apoyo, fontWeight = FontWeight.Bold,
            color = if (elegida) Oscuro.sobreAcento else Oscuro.texto
        )
    }
}
