package com.example.unsuspiro

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.Tipografia
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale

// "Mis ahorros" (Journaling, desde el +): una alcancía con forma de marranito sobre su piso y,
// al lado, una escala vertical de escalones (como "Mi cochinito de ahorros" en papel). La persona
// fija la meta y cuántos escalones tiene; lo que va echando rellena el cerdito de abajo hacia
// arriba y cada escalón queda del color que tenía elegido (se puede volver a pintar tocándolo).
// Se guarda con el diario de la cuenta (archivo local de Journaling).

// ════════════════════════ Modelo (sin Android) ════════════════════════

data class AlcanciaDiario(
    /** Nombre propio; vacío = "Mi cochinito de ahorros". */
    val titulo: String = "",
    /** Meta total; 0 = aún sin configurar. */
    val meta: Long = 0,
    val ahorrado: Long = 0,
    /** Escalones (divisiones iguales) de la escala. */
    val niveles: Int = NIVELES_INICIAL,
    /** Color de cada escalón que ya tiene ahorro (0 = el de abajo). */
    val colores: Map<Int, Long> = emptyMap(),
    /** Color con que se pinta lo próximo que se eche. */
    val color: Long = COLORES.first()
) {
    val configurada: Boolean get() = meta > 0

    /** Tope del escalón [i] (0 = el de abajo); el último es exactamente la meta. */
    fun valorNivel(i: Int): Long = if (i >= niveles - 1) meta else meta * (i + 1) / niveles

    fun inicioNivel(i: Int): Long = if (i <= 0) 0 else valorNivel(i - 1)

    /** Escalones que ya tienen algo de ahorro (el último, quizá a medias). */
    val tocados: Int get() = if (!configurada) 0 else (0 until niveles).count { ahorrado > inicioNivel(it) }

    /** Escalones completos. */
    val llenos: Int get() = if (!configurada) 0 else (0 until niveles).count { ahorrado >= valorNivel(it) }

    /** 0..1 respecto de la meta (pasarse cuenta como 1). */
    val progreso: Float get() = if (!configurada) 0f else (ahorrado.toDouble() / meta).coerceIn(0.0, 1.0).toFloat()

    fun colorNivel(i: Int): Long = colores[i] ?: color

    /**
     * Con [nuevo] ahorrado: los escalones que se alcanzan por primera vez toman el color elegido;
     * los que quedan vacíos sueltan el suyo.
     */
    fun conAhorrado(nuevo: Long): AlcanciaDiario {
        val a = copy(ahorrado = nuevo.coerceIn(0, MAX_MONTO))
        return a.copy(colores = (0 until a.tocados).associateWith { colores[it] ?: color })
    }

    fun echar(monto: Long): AlcanciaDiario = conAhorrado(ahorrado + monto.coerceIn(0, MAX_MONTO))

    fun sacar(monto: Long): AlcanciaDiario = conAhorrado(ahorrado - monto.coerceIn(0, MAX_MONTO))

    /**
     * Tocar un escalón que ya tiene ahorro lo pinta del color elegido. Un escalón vacío no hace
     * nada: el ahorro solo cambia con Echar/Sacar (un toque por error no llena el cerdito).
     */
    fun pintarNivel(i: Int): AlcanciaDiario =
        if (!configurada || i !in 0 until tocados) this else copy(colores = colores + (i to color))

    /** Nueva meta / escalones / nombre; lo ahorrado se conserva. Nunca más escalones que la meta. */
    fun configurar(titulo: String, meta: Long, niveles: Int): AlcanciaDiario {
        val m = meta.coerceIn(0, MAX_MONTO)
        val n = niveles.coerceIn(NIVELES_MIN, NIVELES_MAX).let { if (m in NIVELES_MIN until it) m.toInt() else it }
        // Si cambia la cantidad de escalones, los colores viejos ya no coinciden: se repinta todo del elegido.
        val base = copy(titulo = titulo.trim().take(MAX_TITULO), meta = m, niveles = n, colores = if (n == this.niveles) colores else emptyMap())
        return base.conAhorrado(ahorrado)
    }

    fun vaciar(): AlcanciaDiario = copy(ahorrado = 0, colores = emptyMap())

    fun limitada(): AlcanciaDiario {
        val m = meta.coerceIn(0, MAX_MONTO)
        val n = niveles.coerceIn(NIVELES_MIN, NIVELES_MAX)
        return copy(
            titulo = titulo.take(MAX_TITULO),
            meta = m,
            ahorrado = ahorrado.coerceIn(0, MAX_MONTO),
            niveles = n,
            colores = colores.filterKeys { it in 0 until n }
        )
    }

    companion object {
        const val NIVELES_INICIAL = 10
        const val NIVELES_MIN = 2
        const val NIVELES_MAX = 20
        const val MAX_MONTO = 999_999_999_999L
        const val MAX_DIGITOS = 12
        const val MAX_TITULO = 40

        /** Rosa marranito primero; los demás, para colorear los escalones. */
        val COLORES: List<Long> = listOf(
            0xFFF48FB1, 0xFFEC407A, 0xFFFFD54F, 0xFFFFB74D,
            0xFF81C784, 0xFF4FC3F7, 0xFFBA68C8, 0xFFE57373
        )

        /**
         * Lo que queda guardado de un campo de monto: solo dígitos (los puntos de miles son solo
         * de vista, ver [MilesConPuntos]), sin ceros a la izquierda ni más de [MAX_DIGITOS].
         */
        fun montoAlEscribir(texto: String): String =
            texto.filter { it.isDigit() }.trimStart('0').take(MAX_DIGITOS)

        /** "3000000" → "3.000.000" (siempre con puntos, sin importar el idioma). */
        fun conPuntos(digitos: String): String {
            val n = digitos.length
            val sb = StringBuilder(n + n / 3)
            digitos.forEachIndexed { i, c ->
                if (i > 0 && (n - i) % 3 == 0) sb.append('.')
                sb.append(c)
            }
            return sb.toString()
        }

        fun aJson(a: AlcanciaDiario): JSONObject = JSONObject()
            .put("titulo", a.titulo)
            .put("meta", a.meta)
            .put("ahorrado", a.ahorrado)
            .put("niveles", a.niveles)
            .put("color", a.color)
            .put("colores", JSONObject().apply { a.colores.forEach { (i, c) -> put(i.toString(), c) } })

        /** Los diarios anteriores no lo traen (= sin configurar). */
        fun leer(o: JSONObject?): AlcanciaDiario {
            if (o == null) return AlcanciaDiario()
            val colores = o.optJSONObject("colores")?.let { c ->
                c.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to c.optLong(k) } }.toMap()
            }.orEmpty()
            return AlcanciaDiario(
                titulo = o.optString("titulo"),
                meta = o.optLong("meta", 0),
                ahorrado = o.optLong("ahorrado", 0),
                niveles = o.optInt("niveles", NIVELES_INICIAL),
                colores = colores,
                color = o.optLong("color", COLORES.first())
            ).limitada()
        }
    }
}

/** "$ 1.250.000": miles siempre con punto. */
internal fun dineroTexto(v: Long): String =
    (if (v < 0) "-$ " else "$ ") + AlcanciaDiario.conPuntos(kotlin.math.abs(v).toString())

/**
 * Muestra los dígitos del campo con puntos de miles mientras se escribe. El valor del campo sigue
 * siendo solo dígitos (para los cálculos) y el cursor se corre por encima de los puntos.
 */
internal object MilesConPuntos : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digitos = text.text
        val vista = AlcanciaDiario.conPuntos(digitos)
        val n = digitos.length
        val mapa = object : OffsetMapping {
            // Puntos que quedan antes del cursor: los que van antes de los dígitos 1..o-1.
            override fun originalToTransformed(offset: Int): Int {
                val o = offset.coerceIn(0, n)
                return o + (1 until o).count { (n - it) % 3 == 0 }
            }

            override fun transformedToOriginal(offset: Int): Int =
                vista.take(offset.coerceIn(0, vista.length)).count { it != '.' }
        }
        return TransformedText(AnnotatedString(vista), mapa)
    }
}

/** Gesto del cerdito: salta al echar y se inclina hacia abajo al sacar. */
private enum class GestoCochinito { SALTO, CAIDA }

private val Piso = Color(0xFF8D6E63)
private val LineaCerdito = Color(0xFFF8BBD0)
private val Detalle = Color(0xFF3E2A30)

// ════════════════════════ Pantalla ════════════════════════

@Composable
internal fun PantallaAhorrosDiario(vm: DiarioViewModel, onVolver: () -> Unit) {
    BackHandler(onBack = onVolver)
    val app = LocalContext.current.applicationContext
    var alcancia by remember { mutableStateOf(vm.alcanciaActual) }
    val avisar: (Boolean) -> Unit = { bien ->
        if (!bien) Toast.makeText(app, R.string.diario_error_guardar, Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(alcancia) {
        delay(350)
        if (alcancia != vm.alcanciaActual) vm.guardarAlcancia(alcancia, avisar)
    }
    val ultimo by rememberUpdatedState(alcancia)
    DisposableEffect(Unit) {
        onDispose { if (ultimo != vm.alcanciaActual) vm.guardarAlcancia(ultimo, avisar) }
    }
    // La primera vez se abre directo la configuración (sin meta no hay escalones).
    var configurando by rememberSaveable { mutableStateOf(!alcancia.configurada) }
    var monto by rememberSaveable { mutableStateOf("") }
    // Cada Echar/Sacar suma 1 a [veces]: así el mismo gesto se repite aunque se pulse dos veces.
    var gesto by remember { mutableStateOf<GestoCochinito?>(null) }
    var veces by remember { mutableIntStateOf(0) }
    val visible by animateFloatAsState(alcancia.progreso, tween(500), label = "ahorro")
    val a = alcancia

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacios.xl, vertical = Espacios.m)
    ) {
        EncabezadoDiario(a.titulo.ifBlank { stringResource(R.string.diario_ahorros_titulo_def) }, onVolver) {
            IconButton(onClick = { configurando = true }) {
                Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.diario_ahorros_configurar), tint = LocalAcentoDiario.current)
            }
        }
        Spacer(Modifier.height(Espacios.l))
        if (a.configurada) {
            Text(
                stringResource(R.string.diario_ahorros_de_meta, dineroTexto(a.ahorrado), dineroTexto(a.meta)),
                color = Oscuro.texto, fontSize = Tipografia.tituloDialogo, fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            val faltan = (a.meta - a.ahorrado).coerceAtLeast(0)
            Text(
                if (faltan == 0L) stringResource(R.string.diario_ahorros_cumplida)
                else stringResource(R.string.diario_ahorros_faltan, dineroTexto(faltan), (a.progreso * 100).toInt()),
                color = if (faltan == 0L) Color(AlcanciaDiario.COLORES.first()) else Oscuro.textoSecundario,
                fontSize = Tipografia.apoyo, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
        } else {
            Text(
                stringResource(R.string.diario_ahorros_sin_meta),
                color = Oscuro.textoSecundario, fontSize = Tipografia.cuerpo, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(Espacios.m))

        CochinitoAhorros(
            alcancia = a,
            progreso = visible,
            gesto = gesto,
            veces = veces,
            onPintar = { i -> alcancia = alcancia.pintarNivel(i) },
            modifier = Modifier.fillMaxWidth().aspectRatio(1.3f)
        )
        Text(
            stringResource(R.string.diario_ahorros_ayuda),
            color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = Espacios.xs)
        )

        Spacer(Modifier.height(Espacios.l))
        Text(stringResource(R.string.diario_ahorros_color), color = Oscuro.textoSecundario, fontSize = Tipografia.apoyo)
        Spacer(Modifier.height(Espacios.s))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Espacios.s)) {
            AlcanciaDiario.COLORES.forEachIndexed { i, c ->
                val elegido = a.color == c
                val nombre = stringResource(R.string.diario_ahorros_color_n, i + 1)
                Box(
                    Modifier
                        .size(44.dp)
                        .background(Color(c), CircleShape)
                        .border(if (elegido) 3.dp else 1.dp, if (elegido) Color.White else Oscuro.borde, CircleShape)
                        .semantics { selected = elegido; contentDescription = nombre }
                        .clickable(role = Role.RadioButton) { alcancia = alcancia.copy(color = c) },
                    contentAlignment = Alignment.Center
                ) {
                    if (elegido) Icon(Icons.Rounded.Check, contentDescription = null, tint = Detalle, modifier = Modifier.size(22.dp))
                }
            }
        }

        Spacer(Modifier.height(Espacios.l))
        OutlinedTextField(
            value = monto,
            onValueChange = { monto = AlcanciaDiario.montoAlEscribir(it) },
            label = { Text(stringResource(R.string.diario_ahorros_monto)) },
            prefix = { Text("$ ") },
            singleLine = true,
            enabled = a.configurada,
            visualTransformation = MilesConPuntos,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(Espacios.s))
        val valor = monto.toLongOrNull() ?: 0L
        Row(horizontalArrangement = Arrangement.spacedBy(Espacios.s)) {
            BotonPrincipalJit(
                texto = stringResource(R.string.diario_ahorros_echar),
                onClick = {
                    alcancia = alcancia.echar(valor)
                    monto = ""
                    gesto = GestoCochinito.SALTO
                    veces++
                },
                icono = Icons.Rounded.Add,
                enabled = a.configurada && valor > 0,
                modifier = Modifier.weight(1f)
            )
            BotonSecundarioJit(
                texto = stringResource(R.string.diario_ahorros_sacar),
                onClick = {
                    alcancia = alcancia.sacar(valor)
                    monto = ""
                    gesto = GestoCochinito.CAIDA
                    veces++
                },
                icono = Icons.Rounded.Remove,
                enabled = a.configurada && valor > 0 && a.ahorrado > 0,
                modifier = Modifier.weight(1f)
            )
        }
        if (!a.configurada) {
            Spacer(Modifier.height(Espacios.m))
            BotonPrincipalJit(
                texto = stringResource(R.string.diario_ahorros_configurar),
                onClick = { configurando = true },
                icono = Icons.Rounded.Savings,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(Espacios.xl))
    }

    if (configurando) {
        DialogoAlcancia(
            inicial = a,
            onCerrar = { configurando = false },
            onListo = { titulo, meta, niveles ->
                configurando = false
                alcancia = alcancia.configurar(titulo, meta, niveles)
            },
            onVaciar = {
                configurando = false
                alcancia = alcancia.vaciar()
            }
        )
    }
}

// ════════════════════════ El cochinito ════════════════════════

/**
 * Medidas del dibujo: el cerdito va en una caja de 100×84 unidades a la izquierda y la escala de
 * escalones a la derecha ([anchoEscala]). El relleno va de las patas (y = 78) a la oreja (y = 6).
 */
private class GeometriaCochinito(ancho: Float, alto: Float, val anchoEscala: Float) {
    val escala = minOf((ancho - anchoEscala) / 100f, alto / 86f)
    val x0 = (ancho - anchoEscala - 100f * escala) / 2f
    val y0 = (alto - 86f * escala) / 2f

    fun x(u: Float) = x0 + u * escala
    fun y(u: Float) = y0 + u * escala

    /** Alto en pantalla de la fracción [f] del ahorro. */
    fun yDe(f: Float) = y(BASE - (BASE - TOPE) * f)

    /** Fracción (0 abajo, 1 arriba) a la altura [yPx], o null si está fuera del relleno. */
    fun fraccionEn(yPx: Float): Float? {
        val f = (y(BASE) - yPx) / ((BASE - TOPE) * escala)
        return f.takeIf { it in -0.02f..1.02f }?.coerceIn(0f, 0.9999f)
    }

    companion object {
        const val BASE = 78f
        const val TOPE = 6f
    }
}

private fun geometria(ancho: Float, alto: Float, densidad: Density) =
    GeometriaCochinito(ancho, alto, with(densidad) { 92.dp.toPx() })

/** Silueta del marranito: cuerpo, trompa, oreja y cuatro patas, unidas en una sola figura. */
private fun siluetaCochinito(g: GeometriaCochinito): Path {
    fun ovalo(l: Float, t: Float, r: Float, b: Float) = Path().apply { addOval(Rect(g.x(l), g.y(t), g.x(r), g.y(b))) }
    fun redondeado(l: Float, t: Float, r: Float, b: Float, radio: Float) = Path().apply {
        addRoundRect(RoundRect(Rect(g.x(l), g.y(t), g.x(r), g.y(b)), CornerRadius(radio * g.escala)))
    }
    val oreja = Path().apply {
        moveTo(g.x(58f), g.y(22f))
        lineTo(g.x(63f), g.y(6f))
        lineTo(g.x(74f), g.y(21f))
        close()
    }
    val partes = listOf(
        ovalo(12f, 16f, 84f, 66f),
        redondeado(78f, 33f, 95f, 55f, 6f),
        oreja,
        redondeado(22f, 54f, 31f, 78f, 3f),
        redondeado(34f, 56f, 43f, 78f, 3f),
        redondeado(56f, 56f, 65f, 78f, 3f),
        redondeado(68f, 54f, 77f, 78f, 3f)
    )
    return partes.reduce { acc, p -> Path().apply { op(acc, p, PathOperation.Union) } }
}

@Composable
private fun CochinitoAhorros(
    alcancia: AlcanciaDiario,
    progreso: Float,
    gesto: GestoCochinito?,
    veces: Int,
    onPintar: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val medidor = rememberTextMeasurer()
    val alPintar by rememberUpdatedState(onPintar)
    // Salto (unidades del dibujo, negativo = arriba) y giro (grados) del cerdito; el piso no se mueve.
    val salto = remember { Animatable(0f) }
    val giro = remember { Animatable(0f) }
    LaunchedEffect(veces) {
        if (veces == 0 || gesto == null) return@LaunchedEffect
        salto.snapTo(0f)
        giro.snapTo(0f)
        when (gesto) {
            GestoCochinito.SALTO -> {
                salto.animateTo(-9f, tween(150, easing = FastOutSlowInEasing))
                // Cae y rebota un poquito sobre el piso.
                salto.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMediumLow))
            }
            GestoCochinito.CAIDA -> {
                // Se va de trompa hacia abajo (gira sobre la pata delantera, sin hundirse en el
                // piso) y vuelve tambaleando.
                giro.animateTo(9f, tween(160, easing = FastOutSlowInEasing))
                giro.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = Spring.StiffnessMediumLow))
            }
        }
    }
    val niveles = alcancia.niveles
    val descripcion = if (alcancia.configurada)
        stringResource(R.string.diario_ahorros_dibujo, alcancia.llenos, niveles, (alcancia.progreso * 100).toInt())
    else stringResource(R.string.diario_ahorros_sin_meta)
    Canvas(
        modifier
            .semantics { contentDescription = descripcion }
            .pointerInput(alcancia.configurada, niveles) {
                if (!alcancia.configurada) return@pointerInput
                fun nivelEn(yPx: Float): Int? {
                    val g = geometria(size.width.toFloat(), size.height.toFloat(), this)
                    val f = g.fraccionEn(yPx) ?: return null
                    return (f * niveles).toInt().coerceIn(0, niveles - 1)
                }
                // Solo pinta escalones que ya tienen ahorro; no hay toque que llene el cerdito.
                detectTapGestures(onTap = { p -> nivelEn(p.y)?.let(alPintar) })
            }
    ) {
        val g = geometria(size.width, size.height, this)
        val silueta = siluetaCochinito(g)
        val linea = 2.5.dp.toPx()

        // Piso (la base sobre la que está parado).
        drawRoundRect(
            Piso, topLeft = Offset(g.x(2f), g.y(78f)), size = Size(98f * g.escala, 6f * g.escala),
            cornerRadius = CornerRadius(3f * g.escala)
        )
        // Todo el cerdito (contorno, relleno y detalles) se mueve junto; el piso y la escala no.
        withTransform({
            translate(top = salto.value * g.escala)
            rotate(giro.value, pivot = Offset(g.x(72.5f), g.y(78f)))
        }) {
        // Interior vacío.
        drawPath(silueta, LineaCerdito.copy(alpha = 0.10f))

        // Relleno por escalones, de abajo hacia arriba.
        if (alcancia.configurada && progreso > 0f) {
            clipPath(silueta) {
                for (i in 0 until niveles) {
                    val f0 = alcancia.inicioNivel(i).toFloat() / alcancia.meta
                    val f1 = alcancia.valorNivel(i).toFloat() / alcancia.meta
                    if (progreso <= f0) break
                    val arriba = g.yDe(minOf(f1, progreso))
                    val abajo = g.yDe(f0)
                    drawRect(
                        Color(alcancia.colorNivel(i)),
                        topLeft = Offset(0f, arriba), size = Size(size.width, abajo - arriba + 0.5f)
                    )
                }
            }
        }
        // Divisiones de los escalones dentro del cerdito.
        if (alcancia.configurada) {
            clipPath(silueta) {
                for (i in 0 until niveles - 1) {
                    val y = g.yDe(alcancia.valorNivel(i).toFloat() / alcancia.meta)
                    drawLine(
                        Detalle.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )
                }
            }
        }

        // Contorno y detalles.
        drawPath(silueta, LineaCerdito, style = Stroke(width = linea))
        // Ranura de las monedas.
        drawRoundRect(
            Detalle, topLeft = Offset(g.x(40f), g.y(18.5f)), size = Size(16f * g.escala, 3.2f * g.escala),
            cornerRadius = CornerRadius(1.6f * g.escala)
        )
        // Ojo, fosas nasales y colita.
        drawCircle(Detalle, radius = 2.3f * g.escala, center = Offset(g.x(70f), g.y(33f)))
        drawCircle(Detalle, radius = 1.3f * g.escala, center = Offset(g.x(85f), g.y(44f)))
        drawCircle(Detalle, radius = 1.3f * g.escala, center = Offset(g.x(89.5f), g.y(44f)))
        val cola = Path().apply {
            moveTo(g.x(12.5f), g.y(38f))
            cubicTo(g.x(5f), g.y(38f), g.x(4f), g.y(29f), g.x(9f), g.y(29f))
            cubicTo(g.x(13f), g.y(29f), g.x(12f), g.y(35f), g.x(7f), g.y(34f))
        }
        drawPath(cola, LineaCerdito, style = Stroke(width = linea, cap = StrokeCap.Round))
        } // withTransform

        escalaAhorros(g, alcancia, medidor)
    }
}

/** Columna de casillas (una por escalón) con su monto, alineada con el relleno del cerdito. */
private fun DrawScope.escalaAhorros(
    g: GeometriaCochinito,
    a: AlcanciaDiario,
    medidor: androidx.compose.ui.text.TextMeasurer
) {
    val xCasilla = size.width - g.anchoEscala + 6.dp.toPx()
    val anchoCasilla = 14.dp.toPx()
    val separacion = 1.5.dp.toPx()
    if (!a.configurada) {
        drawRoundRect(
            Oscuro.bordeCampo, topLeft = Offset(xCasilla, g.yDe(1f)), size = Size(anchoCasilla, g.yDe(0f) - g.yDe(1f)),
            cornerRadius = CornerRadius(4.dp.toPx()), style = Stroke(1.dp.toPx())
        )
        return
    }
    val tocados = a.tocados
    // Con muchos escalones, número uno sí y uno no (el último siempre).
    val cada = if (a.niveles > 10) 2 else 1
    for (i in 0 until a.niveles) {
        val arriba = g.yDe(a.valorNivel(i).toFloat() / a.meta)
        val abajo = g.yDe(a.inicioNivel(i).toFloat() / a.meta)
        val alto = (abajo - arriba - separacion).coerceAtLeast(1f)
        if (i < tocados) {
            drawRoundRect(
                Color(a.colorNivel(i)), topLeft = Offset(xCasilla, arriba), size = Size(anchoCasilla, alto),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
        } else {
            drawRoundRect(
                Oscuro.bordeCampo, topLeft = Offset(xCasilla, arriba), size = Size(anchoCasilla, alto),
                cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(1.dp.toPx())
            )
        }
        if ((i + 1) % cada == 0 || i == a.niveles - 1) {
            val estilo = TextStyle(
                color = if (a.ahorrado >= a.valorNivel(i)) Oscuro.texto else Oscuro.textoApagado,
                fontSize = 10.sp, fontWeight = FontWeight.Bold
            )
            val t = medidor.measure(montoCorto(a.valorNivel(i)), estilo)
            drawText(t, topLeft = Offset(xCasilla + anchoCasilla + 4.dp.toPx(), arriba - t.size.height / 2f))
        }
    }
}

/** Montos de la escala con puntos de miles (3.000.000); desde 10 millones, corto (12,5 M) para que quepa. */
private fun montoCorto(v: Long): String =
    if (v < 10_000_000) AlcanciaDiario.conPuntos(v.toString())
    else {
        val f = NumberFormat.getNumberInstance(Locale.forLanguageTag("es")).apply { maximumFractionDigits = 1 }
        f.format(v / 1_000_000.0) + " M"
    }

// ════════════════════════ Configurar la alcancía ════════════════════════

@Composable
private fun DialogoAlcancia(
    inicial: AlcanciaDiario,
    onCerrar: () -> Unit,
    onListo: (titulo: String, meta: Long, niveles: Int) -> Unit,
    onVaciar: () -> Unit
) {
    var titulo by rememberSaveable { mutableStateOf(inicial.titulo) }
    var meta by rememberSaveable { mutableStateOf(if (inicial.meta > 0) inicial.meta.toString() else "") }
    var niveles by rememberSaveable { mutableIntStateOf(inicial.niveles) }
    var confirmarVaciar by rememberSaveable { mutableStateOf(false) }
    val metaValor = meta.toLongOrNull() ?: 0L
    val valido = metaValor >= niveles
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(R.string.diario_ahorros_configurar)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = titulo,
                    onValueChange = { titulo = it.take(AlcanciaDiario.MAX_TITULO) },
                    label = { Text(stringResource(R.string.diario_ahorros_nombre)) },
                    placeholder = { Text(stringResource(R.string.diario_ahorros_titulo_def)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(Espacios.m))
                OutlinedTextField(
                    value = meta,
                    onValueChange = { meta = AlcanciaDiario.montoAlEscribir(it) },
                    label = { Text(stringResource(R.string.diario_ahorros_meta)) },
                    prefix = { Text("$ ") },
                    singleLine = true,
                    visualTransformation = MilesConPuntos,
                    isError = meta.isNotEmpty() && !valido,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(Espacios.m))
                Text(stringResource(R.string.diario_ahorros_escalones), color = Oscuro.textoSecundario, fontSize = Tipografia.apoyo)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { niveles-- }, enabled = niveles > AlcanciaDiario.NIVELES_MIN) {
                        Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.diario_ahorros_escalones_menos))
                    }
                    Text(
                        niveles.toString(), color = Oscuro.texto, fontSize = Tipografia.valorCampo, fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { niveles++ }, enabled = niveles < AlcanciaDiario.NIVELES_MAX) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.diario_ahorros_escalones_mas))
                    }
                }
                if (valido) {
                    Text(
                        stringResource(R.string.diario_ahorros_cada_escalon, dineroTexto(metaValor / niveles)),
                        color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta
                    )
                }
                if (inicial.ahorrado > 0) {
                    Spacer(Modifier.height(Espacios.l))
                    if (!confirmarVaciar) {
                        BotonTextoVivo(onClick = { confirmarVaciar = true }) {
                            Text(stringResource(R.string.diario_ahorros_vaciar), color = Oscuro.error)
                        }
                    } else {
                        Text(stringResource(R.string.diario_ahorros_vaciar_seguro), color = Oscuro.texto, fontSize = Tipografia.apoyo)
                        Row {
                            BotonTextoVivo(onClick = onVaciar) {
                                Text(stringResource(R.string.diario_ahorros_vaciar), color = Oscuro.error, fontWeight = FontWeight.Bold)
                            }
                            BotonTextoVivo(onClick = { confirmarVaciar = false }) {
                                Text(stringResource(R.string.diario_cancelar_nombre))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            BotonTextoVivo(onClick = { onListo(titulo, metaValor, niveles) }, enabled = valido) {
                Text(stringResource(R.string.diario_agua_listo), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.diario_cancelar_nombre)) } }
    )
}
