package com.example.unsuspiro

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.ColoresJit
import com.example.unsuspiro.ui.theme.LocalSuperficieOscura
import com.example.unsuspiro.ui.theme.NeonVerde
import com.example.unsuspiro.ui.theme.TarjetaDashboard
import com.example.unsuspiro.ui.theme.TextoSecundarioDash
import com.example.unsuspiro.ui.theme.VerdeClaroTarjeta
import com.example.unsuspiro.ui.theme.VerdePrincipal
import com.example.unsuspiro.ui.theme.VerdeTextoProfundo
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

// ───────────────────────────────────────────────────────────────
//  Selector de hora tipo rueda (tambor) con columnas de hora, minutos y a.m./p.m.
//  El valor que queda en la franja central es el elegido. Trabaja siempre con
//  "minuto del día" (0..1439), el mismo dato que ya usan las pantallas.
// ───────────────────────────────────────────────────────────────

/** Colores de la rueda: [claro] para formularios blancos, [oscuro] para las pantallas Dark Neon. */
data class ColoresRueda(
    /** Fondo del contenedor (se usa para difuminar arriba y abajo). */
    val fondo: Color,
    val franja: Color,
    val bordeFranja: Color,
    val textoElegido: Color,
    val textoApagado: Color,
    val titulo: Color,
    val botonAceptar: Color,
    val botonCancelar: Color
) {
    companion object {
        fun claro() = ColoresRueda(
            fondo = Color.White,
            franja = VerdeClaroTarjeta,
            bordeFranja = VerdePrincipal,
            textoElegido = Color.Black,
            textoApagado = ColoresJit.textoApagado,
            titulo = VerdeTextoProfundo,
            botonAceptar = VerdePrincipal,
            botonCancelar = VerdeTextoProfundo
        )

        fun oscuro() = ColoresRueda(
            fondo = TarjetaDashboard,
            franja = NeonVerde.copy(alpha = 0.14f),
            bordeFranja = NeonVerde,
            textoElegido = Color.White,
            textoApagado = TextoSecundarioDash.copy(alpha = 0.75f),
            titulo = Color.White,
            botonAceptar = NeonVerde,
            botonCancelar = Color.White
        )
    }
}

/** Conversión entre minuto del día y (hora 1..12, minuto, p.m.). Funciones puras: RuedaHoraTest. */
object HoraRueda {
    fun hora12(minutoDelDia: Int): Int = (minutoDelDia.mod(MINUTOS_DIA) / 60).let { if (it % 12 == 0) 12 else it % 12 }
    fun minuto(minutoDelDia: Int): Int = minutoDelDia.mod(MINUTOS_DIA) % 60
    fun esPm(minutoDelDia: Int): Boolean = minutoDelDia.mod(MINUTOS_DIA) / 60 >= 12

    fun aMinutoDelDia(hora12: Int, minuto: Int, pm: Boolean): Int {
        val h = (hora12 % 12) + if (pm) 12 else 0
        return h * 60 + minuto
    }

    private const val MINUTOS_DIA = 24 * 60
}

private val ALTO_FILA_RUEDA = 52.dp
private const val FILAS_VISIBLES_RUEDA = 5
/** Vueltas virtuales de las columnas que giran sin fin (hora y minutos). */
private const val VUELTAS_RUEDA = 400

/**
 * Rueda de hora completa (hora · minutos · a.m./p.m.) con una franja central resaltada.
 * [minutos] son los minutos que se pueden elegir (por ejemplo solo `listOf(0)` para horas en punto).
 * Llama a [onCambio] con el minuto del día cada vez que cambia el valor central.
 */
@Composable
fun SelectorHoraRueda(
    minutoDelDia: Int,
    onCambio: (Int) -> Unit,
    colores: ColoresRueda,
    modifier: Modifier = Modifier,
    minutos: List<Int> = (0..59).toList()
) {
    val horas = remember { (1..12).toList() }
    var hora by rememberSaveable { mutableIntStateOf(HoraRueda.hora12(minutoDelDia)) }
    var minuto by rememberSaveable {
        val m = HoraRueda.minuto(minutoDelDia)
        mutableIntStateOf(if (m in minutos) m else minutos.minBy { abs(it - m) })
    }
    var pm by rememberSaveable { mutableIntStateOf(if (HoraRueda.esPm(minutoDelDia)) 1 else 0) }
    val onCambioActual by rememberUpdatedState(onCambio)
    LaunchedEffect(Unit) {
        snapshotFlow { HoraRueda.aMinutoDelDia(hora, minuto, pm == 1) }.collect { onCambioActual(it) }
    }

    val altoRueda = ALTO_FILA_RUEDA * FILAS_VISIBLES_RUEDA
    val am = stringResource(R.string.rueda_hora_am)
    val pmTexto = stringResource(R.string.rueda_hora_pm)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(altoRueda)
            .clipToBounds()
    ) {
        // Franja central resaltada (detrás de las tres columnas).
        Box(
            Modifier
                .fillMaxWidth()
                .height(ALTO_FILA_RUEDA)
                .background(colores.franja, RoundedCornerShape(14.dp))
                .border(2.dp, colores.bordeFranja, RoundedCornerShape(14.dp))
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            ColumnaRueda(
                valores = horas,
                inicial = horas.indexOf(hora).coerceAtLeast(0),
                texto = { "$it" },
                descripcion = stringResource(R.string.rueda_hora_columna_hora),
                colores = colores,
                ancho = 72.dp,
                sinFin = true,
                onElegido = { hora = it }
            )
            Text(":", color = colores.textoElegido, fontSize = 28.sp, fontWeight = FontWeight.Black)
            ColumnaRueda(
                valores = minutos,
                inicial = minutos.indexOf(minuto).coerceAtLeast(0),
                texto = { String.format(Locale.ROOT, "%02d", it) },
                descripcion = stringResource(R.string.rueda_hora_columna_minutos),
                colores = colores,
                ancho = 72.dp,
                sinFin = minutos.size > FILAS_VISIBLES_RUEDA,
                onElegido = { minuto = it }
            )
            ColumnaRueda(
                valores = listOf(0, 1),
                inicial = pm,
                texto = { if (it == 1) pmTexto else am },
                descripcion = stringResource(R.string.rueda_hora_columna_periodo),
                colores = colores,
                ancho = 80.dp,
                sinFin = false,
                onElegido = { pm = it }
            )
        }
        // Difuminado arriba y abajo: las filas lejanas se apagan hacia el fondo.
        val alto = ALTO_FILA_RUEDA * 1.6f
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(alto)
                .background(Brush.verticalGradient(listOf(colores.fondo, colores.fondo.copy(alpha = 0f))))
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(alto)
                .background(Brush.verticalGradient(listOf(colores.fondo.copy(alpha = 0f), colores.fondo)))
        )
    }
}

/** Una columna de la rueda. Con [sinFin] gira en círculo (12 → 1, 59 → 00). */
@Composable
private fun ColumnaRueda(
    valores: List<Int>,
    inicial: Int,
    texto: (Int) -> String,
    descripcion: String,
    colores: ColoresRueda,
    ancho: Dp,
    sinFin: Boolean,
    onElegido: (Int) -> Unit
) {
    val n = valores.size
    val total = if (sinFin) n * VUELTAS_RUEDA else n
    val inicio = if (sinFin) n * (VUELTAS_RUEDA / 2) + inicial else inicial
    val estado = rememberLazyListState(initialFirstVisibleItemIndex = inicio)
    val ambito = rememberCoroutineScope()
    val indiceCentral by remember(estado) {
        derivedStateOf {
            val info = estado.layoutInfo
            val centro = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - centro) }?.index ?: inicio
        }
    }
    val onElegidoActual by rememberUpdatedState(onElegido)
    LaunchedEffect(estado) {
        snapshotFlow { indiceCentral }.collect { onElegidoActual(valores[it % n]) }
    }
    val altoRueda = ALTO_FILA_RUEDA * FILAS_VISIBLES_RUEDA
    val valorActual = valores[indiceCentral % n]
    LazyColumn(
        state = estado,
        flingBehavior = rememberSnapFlingBehavior(estado),
        contentPadding = PaddingValues(vertical = (altoRueda - ALTO_FILA_RUEDA) / 2),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(ancho)
            .height(altoRueda)
            .selectableGroup()
            .semantics { contentDescription = "$descripcion: ${texto(valorActual)}" }
    ) {
        items(total) { i ->
            val valor = valores[i % n]
            val elegido = i == indiceCentral
            // Tocar un valor lo lleva al centro (también sirve con TalkBack).
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ALTO_FILA_RUEDA)
                    .selectable(
                        selected = elegido,
                        role = Role.RadioButton,
                        onClick = { ambito.launch { estado.animateScrollToItem(i) } }
                    )
            ) {
                Text(
                    texto(valor),
                    color = if (elegido) colores.textoElegido else colores.textoApagado,
                    fontSize = if (elegido) 30.sp else 22.sp,
                    fontWeight = if (elegido) FontWeight.Black else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Diálogo con la rueda de hora. [onAceptar] recibe el minuto del día elegido; cancelar no
 * cambia nada. Mismo esquema que los diálogos anteriores (Aceptar / Cancelar).
 */
@Composable
fun DialogoHoraRueda(
    titulo: String,
    minutoInicial: Int,
    onAceptar: (Int) -> Unit,
    onCancelar: () -> Unit,
    textoAceptar: String,
    textoCancelar: String,
    colores: ColoresRueda = if (LocalSuperficieOscura.current) ColoresRueda.oscuro() else ColoresRueda.claro(),
    minutos: List<Int> = (0..59).toList()
) {
    var elegido by rememberSaveable { mutableIntStateOf(minutoInicial) }
    AlertDialog(
        onDismissRequest = onCancelar,
        containerColor = colores.fondo,
        titleContentColor = colores.titulo,
        title = { Text(titulo, fontSize = 22.sp, fontWeight = FontWeight.Bold) },
        text = {
            SelectorHoraRueda(
                minutoDelDia = minutoInicial,
                onCambio = { elegido = it },
                colores = colores,
                minutos = minutos
            )
        },
        confirmButton = {
            BotonTextoVivo(onClick = { onAceptar(elegido) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(textoAceptar, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = colores.botonAceptar)
            }
        },
        dismissButton = {
            BotonTextoVivo(onClick = onCancelar, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(textoCancelar, fontSize = 19.sp, color = colores.botonCancelar)
            }
        }
    )
}
