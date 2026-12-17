package com.example.unsuspiro

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.HighlightOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Barra de edición de las hojas de Journaling y sus paneles. Todo es de este módulo: no usa ni
// cambia el tema global de la app.

private val TintaBarra = Color(0xFF242424)
/** Opción activa (negrita puesta, etc.): amarillo suave. */
private val AmarilloActivo = Color(0xFFFFF1B8)
/** Borde de la pastilla "editar". */
private val CoralEditar = Color(0xFFFF7F6B)
/** Fondo del texto resaltado. */
internal val ResaltadoTexto = Color(0xFFFFF176)
/** Paneles oscuros flotantes (tamaño, color, opacidad). */
private val FondoPanel = Color(0xFF1F1F22)
private val TextoPanel = Color(0xFFF2F2F2)
private val TextoPanelSuave = Color(0xFFA8A8AC)

/** Lo que se puede tocar en la barra de edición. */
internal enum class AccionBarra {
    EDITAR, FUENTE, TAMANO, COLOR, NEGRITA, CURSIVA, SUBRAYADO, TACHADO, RESALTADO, ALINEACION, VINETAS,
    ELIMINAR, DUPLICAR, COPIAR, PEGAR, RECORTAR, HORARIO, ENLACE, TRAER_AL_FRENTE, ENVIAR_ATRAS, OPACIDAD,
    BLOQUEAR, GUARDAR_AHORA, GUARDAR_PLANTILLA, IA, CERRAR,
    /** Textos con emojis: saca el emoji elegido del texto y lo pone en la hoja como sticker. */
    EMOJI_STICKER,
    /** Modo inserción: el próximo toque en la hoja crea un cuadro de texto ahí. */
    CUADRO_TEXTO,
    /** Formas: abre el panel de figura, relleno y trazo. */
    FORMA,
    /** Tarjeta de música: abre la edición de canción, artista, nota y portada. */
    MUSICA
}

// ════════════════════════ Estilo de los cuadros de texto ════════════════════════

/** Cómo se ve el texto de [el]: su letra, tamaño, color y formato (para todo el cuadro). */
/** Alto de línea de los cuadros de texto, en veces su tamaño de letra. */
internal const val FACTOR_INTERLINEA = 1.45f

internal fun estiloTextoDe(el: ElementoHoja): TextStyle {
    val base = estiloDe(el.fuente)
    val decoraciones = listOfNotNull(
        if (el.subrayado || el.enlace != null) TextDecoration.Underline else null,
        if (el.tachado) TextDecoration.LineThrough else null
    )
    return base.copy(
        color = Color(el.color),
        fontSize = el.tamano.sp,
        lineHeight = (el.tamano * FACTOR_INTERLINEA).sp,
        fontWeight = if (el.negrita) FontWeight.Bold else base.fontWeight,
        fontStyle = if (el.cursiva) FontStyle.Italic else base.fontStyle,
        textDecoration = if (decoraciones.isEmpty()) null else TextDecoration.combine(decoraciones),
        background = if (el.resaltado) ResaltadoTexto else Color.Unspecified,
        textAlign = when (el.alineacion) {
            AlineacionTexto.IZQUIERDA -> TextAlign.Start
            AlineacionTexto.CENTRO -> TextAlign.Center
            AlineacionTexto.DERECHA -> TextAlign.End
        }
    )
}

private const val VINETA = "•  "

/** El texto con una viñeta al inicio de cada línea (para mostrarlo sin editar). */
internal fun conVinetas(texto: String): String = texto.split('\n').joinToString("\n") { VINETA + it }

/**
 * Viñetas mientras se escribe: se ven al inicio de cada línea, pero no forman parte del texto
 * guardado (así quitarlas no deja símbolos sueltos).
 */
internal object TransformacionVinetas : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val original = text.text
        val inicios = buildList {
            add(0)
            original.forEachIndexed { i, c -> if (c == '\n') add(i + 1) }
        }
        val n = VINETA.length
        val mapeo = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                offset + n * inicios.count { it <= offset }

            override fun transformedToOriginal(offset: Int): Int {
                var k = 0
                while (k + 1 < inicios.size && inicios[k + 1] + n * (k + 1) <= offset) k++
                return (offset - n * (k + 1)).coerceIn(inicios[k], original.length)
            }
        }
        // Se arma pedazo a pedazo para conservar el formato de partes del texto.
        val transformado = buildAnnotatedString {
            inicios.forEachIndexed { k, a ->
                val b = if (k + 1 < inicios.size) inicios[k + 1] else original.length
                append(VINETA)
                append(text.subSequence(a, b))
            }
        }
        return TransformedText(transformado, mapeo)
    }
}

// ════════════════════════ Formato de partes del texto ════════════════════════

/** Cómo se ve una parte con formato propio [f] dentro de [el] (solo lo que cambia). */
private fun estiloTramo(el: ElementoHoja, f: FormatoTramo): SpanStyle {
    val decoracion = if (f.subrayado != null || f.tachado != null) {
        val sub = f.subrayado ?: (el.subrayado || el.enlace != null)
        val tach = f.tachado ?: el.tachado
        TextDecoration.combine(listOfNotNull(if (sub) TextDecoration.Underline else null, if (tach) TextDecoration.LineThrough else null))
    } else null
    return SpanStyle(
        color = f.color?.let { Color(it) } ?: Color.Unspecified,
        fontWeight = f.negrita?.let { if (it) FontWeight.Bold else estiloDe(el.fuente).fontWeight ?: FontWeight.Normal },
        fontStyle = f.cursiva?.let { if (it) FontStyle.Italic else FontStyle.Normal },
        textDecoration = decoracion,
        background = f.resaltado?.let { if (it) ResaltadoTexto else Color.Transparent } ?: Color.Unspecified
    )
}

/** [texto] con el formato de sus partes (los tramos de [el]); sin viñetas. */
internal fun textoConFormato(el: ElementoHoja, texto: String): AnnotatedString {
    if (el.tramos.isEmpty()) return AnnotatedString(texto)
    return buildAnnotatedString {
        append(texto)
        el.tramos.forEach { t ->
            val a = t.inicio.coerceIn(0, texto.length)
            val b = t.fin.coerceIn(a, texto.length)
            if (a < b) addStyle(estiloTramo(el, t.formato), a, b)
        }
    }
}

/**
 * Lo que se ve mientras se escribe: el formato de cada parte y, si las tiene, las viñetas.
 * Es data class para que Compose vea cuándo cambió.
 */
internal data class TransformacionTexto(val el: ElementoHoja) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val conFormato = textoConFormato(el, text.text)
        return if (el.vinetas) TransformacionVinetas.filter(conFormato) else TransformedText(conFormato, OffsetMapping.Identity)
    }
}

/** El texto de [el] listo para mostrarse sin editar: con su formato por partes y sus viñetas. */
internal fun textoParaMostrar(el: ElementoHoja): AnnotatedString = TransformacionTexto(el).filter(AnnotatedString(el.texto)).text

/**
 * Dónde está el cursor o qué letras están elegidas en el texto que se escribe ([dueno]: id del
 * cuadro o clave del campo), y el formato [pendiente]: el elegido en la barra con el cursor
 * quieto, para lo que se escriba desde ahí (moverse a otro lugar lo descarta).
 */
@Stable
internal class EditorTexto {
    var dueno by mutableStateOf<String?>(null)
        private set
    var seleccion by mutableStateOf(TextRange.Zero)
        private set
    var pendiente by mutableStateOf<FormatoTramo?>(null)

    /** Lo informa el campo con el foco en cada cambio. [cambioTexto]: si cambió lo escrito. */
    fun informar(id: String, sel: TextRange, cambioTexto: Boolean) {
        if (dueno != id) {
            dueno = id
            pendiente = null
        } else if (!cambioTexto && sel != seleccion) {
            pendiente = null
        }
        seleccion = sel
    }

    /** El formato pendiente de [id] (y deja de estar pendiente: ya se usó). */
    fun tomarPendiente(id: String): FormatoTramo? {
        if (dueno != id) return null
        return pendiente.also { pendiente = null }
    }

    /** Para un texto sin foco: el formato elegido se usará al empezar a escribir en él. */
    fun prepararPara(id: String, f: FormatoTramo) {
        dueno = id
        seleccion = TextRange.Zero
        pendiente = f
    }
}

// ════════════════════════ Barra de edición (dos filas) ════════════════════════

/**
 * Barra que reemplaza a Galería / Plantillas mientras hay un elemento seleccionado.
 * Fila de arriba: formato del texto (deslizable). Fila de abajo: acciones del elemento
 * (deslizable) y, fija a la derecha, la ✕ que cierra la edición.
 */
@Composable
internal fun BarraEdicion(
    el: ElementoHoja,
    puedePegar: Boolean,
    onAccion: (AccionBarra) -> Unit,
    /**
     * true = se edita un campo de una plantilla (renglones fijos): duplicar, enlace, mover,
     * opacidad y bloquear no aplican y se ven apagados.
     */
    deCampo: Boolean = false,
    /** Modo "Cuadro de texto" activo: su botón se ve marcado. */
    insertandoTexto: Boolean = false
) {
    val esTexto = el.tipo == TipoElemento.TEXTO
    val formato = esTexto && !el.bloqueado
    Column(Modifier.fillMaxWidth().background(Color.White)) {
        // ── Fila de arriba: formato ──
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp)
        ) {
            // Pastilla "editar": enfoca el texto y abre el teclado (en la tarjeta de música, su edición).
            val editable = formato || (el.tipo == TipoElemento.MUSICA && !el.bloqueado)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .alpha(if (editable) 1f else 0.35f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(50))
                    .border(1.5.dp, CoralEditar, RoundedCornerShape(50))
                    .clickable(enabled = editable, role = Role.Button) { onAccion(AccionBarra.EDITAR) }
                    .padding(horizontal = 14.dp)
            ) {
                Text(stringResource(R.string.diario_ed_editar), color = TintaBarra, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            if (el.tipo == TipoElemento.FORMA) {
                BotonFormato(stringResource(R.string.diario_ed_forma), !el.bloqueado, onClick = { onAccion(AccionBarra.FORMA) }) {
                    Icon(Icons.Outlined.FormatColorFill, null, tint = TintaBarra)
                }
            }
            if (el.tipo == TipoElemento.MUSICA) {
                BotonFormato(stringResource(R.string.diario_mu_editar), !el.bloqueado, onClick = { onAccion(AccionBarra.MUSICA) }) {
                    Icon(Icons.Outlined.LibraryMusic, null, tint = TintaBarra)
                }
            }
            BotonFormato(stringResource(R.string.diario_ed_fuente), formato, onClick = { onAccion(AccionBarra.FUENTE) }) {
                Text("Aa", style = estiloDe(el.fuente).copy(color = TintaBarra, fontSize = 18.sp))
            }
            BotonFormato(stringResource(R.string.diario_ed_tamano), formato, onClick = { onAccion(AccionBarra.TAMANO) }) {
                Text("${el.tamano.roundToInt()}", color = TintaBarra, fontSize = 17.sp)
            }
            // El color también sirve para el trazo de las formas.
            val conColor = formato || (el.tipo == TipoElemento.FORMA && !el.bloqueado)
            BotonFormato(stringResource(R.string.diario_ed_color), conColor, onClick = { onAccion(AccionBarra.COLOR) }) {
                Box(
                    Modifier.size(24.dp).background(Color(el.color), CircleShape)
                        .border(1.dp, Color.Black.copy(alpha = 0.15f), CircleShape)
                )
            }
            BotonFormato(stringResource(R.string.diario_ed_negrita), formato, activo = el.negrita, onClick = { onAccion(AccionBarra.NEGRITA) }) {
                Icon(Icons.Rounded.FormatBold, null, tint = TintaBarra)
            }
            BotonFormato(stringResource(R.string.diario_ed_cursiva), formato, activo = el.cursiva, onClick = { onAccion(AccionBarra.CURSIVA) }) {
                Icon(Icons.Rounded.FormatItalic, null, tint = TintaBarra)
            }
            BotonFormato(stringResource(R.string.diario_ed_subrayado), formato, activo = el.subrayado, onClick = { onAccion(AccionBarra.SUBRAYADO) }) {
                Icon(Icons.Rounded.FormatUnderlined, null, tint = TintaBarra)
            }
            BotonFormato(stringResource(R.string.diario_ed_tachado), formato, activo = el.tachado, onClick = { onAccion(AccionBarra.TACHADO) }) {
                Icon(Icons.Rounded.FormatStrikethrough, null, tint = TintaBarra)
            }
            BotonFormato(stringResource(R.string.diario_ed_resaltado), formato, activo = el.resaltado, onClick = { onAccion(AccionBarra.RESALTADO) }) {
                // "T" con fondo amarillo.
                Box(contentAlignment = Alignment.Center) {
                    Box(Modifier.width(18.dp).height(8.dp).offset(y = 5.dp).background(ResaltadoTexto))
                    Text("T", color = TintaBarra, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                }
            }
            BotonFormato(
                stringResource(
                    when (el.alineacion) {
                        AlineacionTexto.IZQUIERDA -> R.string.diario_ed_alinear_izquierda
                        AlineacionTexto.CENTRO -> R.string.diario_ed_alinear_centro
                        AlineacionTexto.DERECHA -> R.string.diario_ed_alinear_derecha
                    }
                ),
                formato, onClick = { onAccion(AccionBarra.ALINEACION) }
            ) {
                Icon(
                    when (el.alineacion) {
                        AlineacionTexto.IZQUIERDA -> Icons.AutoMirrored.Rounded.FormatAlignLeft
                        AlineacionTexto.CENTRO -> Icons.Rounded.FormatAlignCenter
                        AlineacionTexto.DERECHA -> Icons.AutoMirrored.Rounded.FormatAlignRight
                    },
                    null, tint = TintaBarra
                )
            }
            BotonFormato(stringResource(R.string.diario_ed_vinetas), formato, activo = el.vinetas, onClick = { onAccion(AccionBarra.VINETAS) }) {
                Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, null, tint = TintaBarra)
            }
        }
        HorizontalDivider(color = Color(0xFFEDEDED))

        // ── Fila de abajo: acciones del elemento + ✕ fija ──
        var menuMover by remember { mutableStateOf(false) }
        var menuGuardar by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)
            ) {
                val libre = !el.bloqueado
                val deElemento = libre && !deCampo
                // Primero, si el texto tiene emojis: convertir uno en sticker libre.
                val conEmoji = esTexto && deElemento && remember(el.texto) { Diario.emojis(el.texto).isNotEmpty() }
                if (conEmoji) {
                    AccionConEtiqueta(Icons.Outlined.EmojiEmotions, stringResource(R.string.diario_ed_emoji_sticker)) { onAccion(AccionBarra.EMOJI_STICKER) }
                }
                AccionConEtiqueta(Icons.Outlined.Delete, stringResource(R.string.diario_ed_eliminar), libre) { onAccion(AccionBarra.ELIMINAR) }
                AccionConEtiqueta(Icons.Outlined.FileCopy, stringResource(R.string.diario_ed_duplicar), !deCampo) { onAccion(AccionBarra.DUPLICAR) }
                AccionConEtiqueta(Icons.Outlined.ContentCopy, stringResource(R.string.diario_ed_copiar)) { onAccion(AccionBarra.COPIAR) }
                AccionConEtiqueta(Icons.Outlined.ContentPaste, stringResource(R.string.diario_ed_pegar), puedePegar) { onAccion(AccionBarra.PEGAR) }
                AccionConEtiqueta(Icons.Outlined.ContentCut, stringResource(R.string.diario_ed_recortar), libre) { onAccion(AccionBarra.RECORTAR) }
                AccionConEtiqueta(
                    Icons.Outlined.TextFields, stringResource(R.string.diario_ed_cuadro_texto), activo = insertandoTexto
                ) { onAccion(AccionBarra.CUADRO_TEXTO) }
                AccionConEtiqueta(Icons.Outlined.Schedule, stringResource(R.string.diario_ed_horario)) { onAccion(AccionBarra.HORARIO) }
                AccionConEtiqueta(Icons.Outlined.Link, stringResource(R.string.diario_ed_enlace), deElemento) { onAccion(AccionBarra.ENLACE) }
                Box {
                    AccionConEtiqueta(Icons.Outlined.OpenWith, stringResource(R.string.diario_ed_mover), deElemento) { menuMover = true }
                    DropdownMenu(expanded = menuMover, onDismissRequest = { menuMover = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.diario_ed_traer_frente)) },
                            onClick = { menuMover = false; onAccion(AccionBarra.TRAER_AL_FRENTE) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.diario_ed_enviar_atras)) },
                            onClick = { menuMover = false; onAccion(AccionBarra.ENVIAR_ATRAS) }
                        )
                        Text(
                            stringResource(R.string.diario_ed_mover_ayuda), fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).widthIn(max = 220.dp)
                        )
                    }
                }
                AccionConEtiqueta(Icons.Outlined.Opacity, stringResource(R.string.diario_ed_opacidad), deElemento) { onAccion(AccionBarra.OPACIDAD) }
                AccionConEtiqueta(
                    if (el.bloqueado) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    stringResource(if (el.bloqueado) R.string.diario_ed_desbloquear else R.string.diario_ed_bloquear),
                    habilitado = !deCampo,
                    activo = el.bloqueado
                ) { onAccion(AccionBarra.BLOQUEAR) }
                Box {
                    AccionConEtiqueta(Icons.Outlined.Save, stringResource(R.string.diario_ed_guardar)) { menuGuardar = true }
                    DropdownMenu(expanded = menuGuardar, onDismissRequest = { menuGuardar = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.diario_ed_guardar_ahora)) },
                            onClick = { menuGuardar = false; onAccion(AccionBarra.GUARDAR_AHORA) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.diario_ed_guardar_plantilla)) },
                            onClick = { menuGuardar = false; onAccion(AccionBarra.GUARDAR_PLANTILLA) }
                        )
                    }
                }
                AccionConEtiqueta(Icons.Outlined.AutoAwesome, stringResource(R.string.diario_ed_ia)) { onAccion(AccionBarra.IA) }
            }
            VerticalDivider(color = Color(0xFFEDEDED), modifier = Modifier.height(36.dp))
            // ✕ fija: deselecciona y vuelve a Galería / Plantillas.
            IconButton(onClick = { onAccion(AccionBarra.CERRAR) }, modifier = Modifier.padding(horizontal = 4.dp)) {
                Icon(
                    Icons.Rounded.HighlightOff, contentDescription = stringResource(R.string.diario_ed_cerrar),
                    tint = Color(0xFF8A8A8E), modifier = Modifier.size(30.dp)
                )
            }
        }
    }
}

/** Botón de la fila de formato; [activo] lo pinta de amarillo suave. */
@Composable
private fun BotonFormato(
    descripcion: String,
    habilitado: Boolean,
    activo: Boolean = false,
    onClick: () -> Unit,
    contenido: @Composable () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .alpha(if (habilitado) 1f else 0.35f)
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (activo) AmarilloActivo else Color.Transparent)
            .clickable(enabled = habilitado, role = Role.Button, onClickLabel = descripcion, onClick = onClick)
            .semantics {
                contentDescription = descripcion
                selected = activo
            }
    ) {
        Box(Modifier.clearAndSetSemantics {}) { contenido() }
    }
}

/** Acción de la fila de abajo: ícono y etiqueta corta. */
@Composable
private fun AccionConEtiqueta(
    icono: ImageVector,
    texto: String,
    habilitado: Boolean = true,
    activo: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .alpha(if (habilitado) 1f else 0.35f)
            .widthIn(min = 60.dp)
            .height(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (activo) AmarilloActivo else Color.Transparent)
            .clickable(enabled = habilitado, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp)
    ) {
        Icon(icono, contentDescription = null, tint = TintaBarra, modifier = Modifier.size(22.dp))
        Text(texto, color = TintaBarra, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1)
    }
}

// ════════════════════════ "Elegir fuente" ════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HojaElegirFuente(actual: FuenteDiario, onElegir: (FuenteDiario) -> Unit, onCerrar: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        contentColor = TintaBarra
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            IconButton(onClick = onCerrar) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.med_volver), tint = TintaBarra)
            }
            Text(
                stringResource(R.string.diario_ed_elegir_fuente),
                color = TintaBarra, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
        }
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            FuenteDiario.entries.forEach { f ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .background(if (f == actual) AmarilloActivo else Color.Transparent)
                        .clickable(role = Role.Button) { onElegir(f) }
                        .semantics { selected = f == actual }
                        .padding(horizontal = 24.dp)
                ) {
                    Text(
                        stringResource(f.texto),
                        style = estiloDe(f).copy(color = TintaBarra, fontSize = 19.sp),
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = Color(0xFF9A9A9E))
                }
            }
        }
    }
}

// ════════════════════════ Rueda de tamaño ════════════════════════

private val ALTO_NUMERO = 34.dp
private const val NUMEROS_VISIBLES = 7 // del 13 al 19 alrededor del 16

/**
 * Rueda oscura con los tamaños: el del centro, entre dos líneas, es el que queda. Se aplica al
 * dejar de girar (o al tocar un número).
 */
@Composable
internal fun RuedaTamano(actual: Int, onElegir: (Int) -> Unit, modifier: Modifier = Modifier) {
    val valores = remember { (ElementoHoja.TAMANO_MIN.toInt()..ElementoHoja.TAMANO_MAX.toInt()).toList() }
    val inicial = valores.indexOf(actual).coerceAtLeast(0)
    val estado = rememberLazyListState(initialFirstVisibleItemIndex = inicial)
    val scope = rememberCoroutineScope()
    val altoPx = with(LocalDensity.current) { ALTO_NUMERO.toPx() }
    val centro by remember {
        derivedStateOf {
            (estado.firstVisibleItemIndex + if (estado.firstVisibleItemScrollOffset > altoPx / 2) 1 else 0)
                .coerceIn(0, valores.lastIndex)
        }
    }
    LaunchedEffect(estado) {
        snapshotFlow { estado.isScrollInProgress to centro }
            .distinctUntilChanged()
            .drop(1) // el valor con el que abre no es un cambio
            .collect { (girando, c) -> if (!girando) onElegir(valores[c]) }
    }
    val margen = ALTO_NUMERO * (NUMEROS_VISIBLES / 2)
    Box(
        modifier
            .width(96.dp)
            .height(ALTO_NUMERO * NUMEROS_VISIBLES)
            .clip(RoundedCornerShape(16.dp))
            .background(FondoPanel)
    ) {
        LazyColumn(
            state = estado,
            flingBehavior = rememberSnapFlingBehavior(lazyListState = estado),
            contentPadding = PaddingValues(vertical = margen),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(valores) { i, v ->
                val elegido = i == centro
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ALTO_NUMERO)
                        .clickable { scope.launch { estado.animateScrollToItem(i) } }
                ) {
                    Text(
                        "$v",
                        color = if (elegido) TextoPanel else TextoPanelSuave,
                        fontSize = if (elegido) 20.sp else 16.sp,
                        fontWeight = if (elegido) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
        // Las dos líneas que encierran el valor actual.
        HorizontalDivider(color = TextoPanelSuave, modifier = Modifier.align(Alignment.Center).offset(y = -ALTO_NUMERO / 2).padding(horizontal = 14.dp))
        HorizontalDivider(color = TextoPanelSuave, modifier = Modifier.align(Alignment.Center).offset(y = ALTO_NUMERO / 2).padding(horizontal = 14.dp))
    }
}

// ════════════════════════ Opacidad ════════════════════════

@Composable
internal fun PanelOpacidad(valor: Float, onCambio: (Float) -> Unit, onCerrar: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(FondoPanel)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.diario_ed_opacidad), color = TextoPanel, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text("${(valor * 100).roundToInt()} %", color = TextoPanel, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = onCerrar) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.diario_ed_cerrar), tint = TextoPanel)
            }
        }
        Slider(
            value = valor,
            onValueChange = onCambio,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = TextoPanelSuave)
        )
    }
}

// ════════════════════════ Panel "color" ════════════════════════

/**
 * Panel oscuro de color. Elegir un color lo aplica al instante. "personalizado": rueda de tono y
 * saturación + brillo, colores guardados y "+" para guardar el actual. "Predeterminado": 12
 * pasteles. "Paleta de colores": paletas con nombre; con el lápiz, tocar un color de la paleta
 * lo cambia por el personalizado.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PanelColor(
    actual: Long,
    guardados: List<Long>,
    paletas: List<PaletaColores>,
    onElegir: (Long) -> Unit,
    onGuardar: (Long) -> Unit,
    onCambiarPaleta: (paleta: Int, posicion: Int, color: Long) -> Unit,
    onCerrar: () -> Unit
) {
    val hsvInicial = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(actual.toInt(), it) }
    }
    var tono by rememberSaveable { mutableFloatStateOf(hsvInicial[0]) }
    var saturacion by rememberSaveable { mutableFloatStateOf(hsvInicial[1]) }
    var brillo by rememberSaveable { mutableFloatStateOf(hsvInicial[2].coerceAtLeast(0.15f)) }
    var paletaEditando by rememberSaveable { mutableIntStateOf(-1) }
    val personalizado = Color.hsv(tono, saturacion, brillo)
    val argbPersonalizado = personalizado.toArgb().toLong() and 0xFFFFFFFFL

    ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = FondoPanel,
        contentColor = TextoPanel
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp)) {
            Text(
                stringResource(R.string.diario_ed_panel_color), color = TextoPanel, fontSize = 19.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() }
            )
            IconButton(onClick = onCerrar) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.diario_ed_cerrar), tint = TextoPanel)
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            // ── personalizado ──
            TituloSeccionColor(stringResource(R.string.diario_ed_personalizado))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RuedaColor(
                    tono = tono, saturacion = saturacion,
                    onCambio = { t, s ->
                        tono = t
                        saturacion = s
                        onElegir(Color.hsv(t, s, brillo).toArgb().toLong() and 0xFFFFFFFFL)
                    },
                    modifier = Modifier.size(170.dp)
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Box(Modifier.size(44.dp).background(personalizado, CircleShape).border(2.dp, Color.White, CircleShape))
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.diario_ed_brillo), color = TextoPanelSuave, fontSize = 13.sp)
                    Slider(
                        value = brillo,
                        onValueChange = {
                            brillo = it
                            onElegir(Color.hsv(tono, saturacion, it).toArgb().toLong() and 0xFFFFFFFFL)
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = TextoPanelSuave)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                // "+" guarda el color personalizado actual.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, TextoPanelSuave, CircleShape)
                        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.diario_ed_guardar_color)) {
                            onGuardar(argbPersonalizado)
                        }
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.diario_ed_guardar_color), tint = TextoPanel)
                }
                guardados.forEach { c -> Muestra(c, c == actual) { onElegir(c) } }
            }

            // ── Predeterminado ──
            TituloSeccionColor(stringResource(R.string.diario_ed_predeterminado))
            CuadriculaColores(Diario.PASTELES, actual) { _, c -> onElegir(c) }

            // ── Paleta de colores ──
            TituloSeccionColor(stringResource(R.string.diario_ed_paletas))
            paletas.forEachIndexed { i, p ->
                val editando = paletaEditando == i
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.nombre, color = TextoPanel, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { paletaEditando = if (editando) -1 else i }) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.diario_ed_editar_paleta, p.nombre),
                            tint = if (editando) ResaltadoTexto else TextoPanelSuave
                        )
                    }
                }
                if (editando) {
                    Text(stringResource(R.string.diario_ed_editar_paleta_ayuda), color = TextoPanelSuave, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                }
                CuadriculaColores(p.colores, actual) { j, c ->
                    if (editando) onCambiarPaleta(i, j, argbPersonalizado) else onElegir(c)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun TituloSeccionColor(texto: String) {
    Spacer(Modifier.height(14.dp))
    Text(texto, color = TextoPanel, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(10.dp))
}

/** Colores en filas de 6. */
@Composable
private fun CuadriculaColores(colores: List<Long>, actual: Long, onTocar: (Int, Long) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        colores.chunked(6).forEachIndexed { fila, grupo ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                grupo.forEachIndexed { j, c -> Muestra(c, c == actual) { onTocar(fila * 6 + j, c) } }
            }
        }
    }
}

@Composable
private fun Muestra(color: Long, elegido: Boolean, onClick: () -> Unit) {
    val hex = "#%06X".format(color and 0xFFFFFF)
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color(color))
            .border(if (elegido) 3.dp else 1.dp, if (elegido) Color.White else Color.White.copy(alpha = 0.2f), CircleShape)
            .clickable(role = Role.Button, onClickLabel = hex, onClick = onClick)
            .semantics {
                contentDescription = hex
                selected = elegido
            }
    )
}

/** Rueda de color: el ángulo es el tono y la distancia al centro, la saturación. */
@Composable
private fun RuedaColor(tono: Float, saturacion: Float, onCambio: (Float, Float) -> Unit, modifier: Modifier = Modifier) {
    val elegir: (Offset, Float, Float) -> Unit = { p, ancho, alto ->
        val cx = ancho / 2f
        val cy = alto / 2f
        val radio = min(cx, cy)
        val dx = p.x - cx
        val dy = p.y - cy
        val angulo = ((Math.toDegrees(atan2(dy, dx).toDouble()) + 360) % 360).toFloat()
        onCambio(angulo, (hypot(dx, dy) / radio).coerceIn(0f, 1f))
    }
    val descripcion = stringResource(R.string.diario_ed_rueda_color)
    Canvas(
        modifier
            .semantics { contentDescription = descripcion }
            .pointerInput(Unit) { detectTapGestures { elegir(it, size.width.toFloat(), size.height.toFloat()) } }
            .pointerInput(Unit) {
                detectDragGestures { cambio, _ ->
                    cambio.consume()
                    elegir(cambio.position, size.width.toFloat(), size.height.toFloat())
                }
            }
    ) {
        val radio = size.minDimension / 2f
        val tonos = (0..360 step 30).map { Color.hsv(it.toFloat() % 360f, 1f, 1f) }
        drawCircle(Brush.sweepGradient(tonos, center), radio)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), center, radio), radio)
        // Marca del color elegido.
        val rad = Math.toRadians(tono.toDouble())
        val marca = Offset(center.x + (cos(rad) * saturacion * radio).toFloat(), center.y + (sin(rad) * saturacion * radio).toFloat())
        drawCircle(Color.White, 9.dp.toPx(), marca, style = Stroke(3.dp.toPx()))
    }
}

// ════════════════════════ Hipervínculo, plantilla, IA ════════════════════════

@Composable
internal fun DialogoEnlace(
    textoInicial: String,
    urlInicial: String,
    conTexto: Boolean,
    onAceptar: (texto: String, url: String) -> Boolean,
    /** Abrir el enlace que ya tiene (null si no tiene). */
    onAbrir: (() -> Unit)?,
    onCerrar: () -> Unit
) {
    var texto by rememberSaveable { mutableStateOf(textoInicial) }
    var url by rememberSaveable { mutableStateOf(urlInicial) }
    var invalida by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(R.string.diario_ed_enlace_titulo)) },
        text = {
            Column {
                if (conTexto) {
                    OutlinedTextField(
                        value = texto, onValueChange = { texto = it.take(Diario.MAX_TITULO * 2) },
                        label = { Text(stringResource(R.string.diario_ed_enlace_texto)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = url, onValueChange = { url = it.take(2000); invalida = false },
                    label = { Text(stringResource(R.string.diario_ed_enlace_url)) }, singleLine = true,
                    isError = invalida,
                    supportingText = { Text(stringResource(if (invalida) R.string.diario_ed_enlace_invalido else R.string.diario_ed_enlace_nota)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            BotonTextoVivo(onClick = { if (onAceptar(texto, url)) onCerrar() else invalida = true }) {
                Text(stringResource(R.string.diario_listo), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                if (onAbrir != null) {
                    BotonTextoVivo(onClick = onAbrir) { Text(stringResource(R.string.diario_ed_enlace_abrir)) }
                }
                BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.inicio_cancelar)) }
            }
        }
    )
}

@Composable
internal fun DialogoNombrePlantilla(
    onAceptar: (String) -> Unit,
    onCerrar: () -> Unit,
    @StringRes titulo: Int = R.string.diario_ed_guardar_plantilla,
    inicial: String = "",
    /** Muestra qué se guarda de la hoja (no al renombrar). */
    conNota: Boolean = true
) {
    var nombre by rememberSaveable { mutableStateOf(inicial) }
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(titulo)) },
        text = {
            Column {
                if (conNota) {
                    Text(stringResource(R.string.diario_ed_plantilla_nota), fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = nombre, onValueChange = { nombre = it.take(Diario.MAX_CATEGORIA * 2) },
                    label = { Text(stringResource(R.string.diario_ed_plantilla_nombre)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            BotonTextoVivo(enabled = nombre.isNotBlank(), onClick = { onAceptar(nombre) }) {
                Text(stringResource(R.string.diario_ed_guardar), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.inicio_cancelar)) } }
    )
}

/**
 * "Pregunta a la IA": el panel ya está, pero la app no tiene hoy ningún servicio de IA
 * conectado, así que no envía nada y avisa que llegará más adelante.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PanelIA(onCerrar: () -> Unit) {
    var opcion by rememberSaveable { mutableIntStateOf(0) }
    var pedido by rememberSaveable { mutableStateOf("") }
    val opciones = listOf(
        R.string.diario_ia_escribir, R.string.diario_ia_reescribir, R.string.diario_ia_resumir, R.string.diario_ia_corregir
    )
    ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        contentColor = TintaBarra
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(
                stringResource(R.string.diario_ed_ia), color = TintaBarra, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                opciones.forEachIndexed { i, o ->
                    FilterChip(selected = opcion == i, onClick = { opcion = i }, label = { Text(stringResource(o)) })
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = pedido, onValueChange = { pedido = it.take(1000) },
                label = { Text(stringResource(R.string.diario_ia_pedido)) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.diario_ia_no_disponible), fontSize = 14.sp, color = Color(0xFF6B6B70),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF3F2EE), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.diario_entendido), color = TintaBarra) }
                Spacer(Modifier.width(8.dp))
                BotonTextoVivo(enabled = false, onClick = {}) { Text(stringResource(R.string.diario_ia_insertar)) }
            }
        }
    }
}
