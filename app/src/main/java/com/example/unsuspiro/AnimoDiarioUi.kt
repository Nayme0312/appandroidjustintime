package com.example.unsuspiro

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.Tipografia

// Estados de ánimo de Journaling (emoji y mascota) y la cabecera de la cuadrícula. Solo Journaling.

/**
 * Tono suave de cada ánimo: acento de Journaling y fondo de su píldora. Todos claros. Las 5
 * emociones base tienen el mismo color en todos los temas (Mascota, Panda, Zorro, Koala…).
 */
internal fun colorAnimo(animo: AnimoDiario): Color = when (animo.base) {
    EmocionBase.FELIZ -> Color(0xFFF2C94C)                 // dorado
    EmocionBase.ENAMORADO -> Color(0xFFF4A3C0)             // rosa
    EmocionBase.TRISTE -> Color(0xFF9DB4C8)                // azul grisáceo
    EmocionBase.ENOJADO -> Color(0xFFF28C82)               // coral
    EmocionBase.NEUTRAL -> Color(0xFFC9CCD1)               // gris claro
    null -> when (animo) {                                 // clásicos sin equivalente
        AnimoDiario.TRANQUILO -> Color(0xFF8FD9B6)         // verde menta
        AnimoDiario.CANSADO -> Color(0xFF7FB2F0)           // azul calma
        AnimoDiario.ESTRESADO -> Color(0xFFB9A0F0)         // morado suave
        AnimoDiario.MOTIVADO -> Color(0xFFF5B26B)          // naranja suave
        AnimoDiario.AGRADECIDO -> Color(0xFFE8C9A0)        // durazno
        AnimoDiario.REFLEXIVO -> Color(0xFFA9C1F0)         // lavanda azul
        else -> Color(0xFFC9CCD1)
    }
}

/**
 * El ánimo dibujado en [tam]: la imagen de la mascota o el emoji. Sin descripción propia: quien
 * lo usa pone la etiqueta (así el lector de pantalla no lee "cara sonriente…").
 */
@Composable
internal fun IconoAnimo(animo: AnimoDiario, tam: Dp, modifier: Modifier = Modifier) {
    val imagen = animo.imagen
    if (imagen != null) {
        Image(painterResource(imagen), contentDescription = null, modifier = modifier.size(tam))
    } else {
        Box(modifier.size(tam), contentAlignment = Alignment.Center) {
            // En dp: con la letra grande del sistema el emoji no se sale de su lugar.
            Text(animo.emoji, fontSize = with(LocalDensity.current) { (tam * 0.8f).toSp() }, modifier = Modifier.clearAndSetSemantics {})
        }
    }
}

private val FormaPildoraAnimo = RoundedCornerShape(18.dp)

/**
 * Fila de emociones del [conjunto] elegido en Organizar (Clásicos, Mascota, Panda, Zorro o Koala), en
 * píldoras que se deslizan de lado. Sin interruptores: el conjunto se cambia solo en Organizar.
 * Muestra ÚNICAMENTE las del tema activo. Tocar el elegido lo quita (null).
 * [titulo] va encima; [relleno] es el margen lateral de la fila.
 */
@Composable
internal fun FilaAnimo(
    elegido: AnimoDiario?,
    onElegir: (AnimoDiario?) -> Unit,
    conjunto: ConjuntoAnimo,
    modifier: Modifier = Modifier,
    titulo: String? = null,
    relleno: Dp = 0.dp,
    /** Píldoras más chicas (cabecera de la pantalla principal). */
    compacta: Boolean = false
) {
    Column(modifier.fillMaxWidth()) {
        if (titulo != null) {
            Text(
                titulo, color = Oscuro.textoSecundario, fontSize = Tipografia.etiqueta, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = relleno).semantics { heading() }
            )
            Spacer(Modifier.height(Espacios.s))
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(if (compacta) 6.dp else Espacios.s),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = relleno)
        ) {
            conjunto.animos.forEach { a ->
                // Marcada si es la misma emoción, aunque el diario o el filtro sean de otro tema.
                val activo = a.mismaEmocion(elegido)
                PildoraAnimo(a, activo = activo, compacta = compacta, onClick = { onElegir(if (activo) null else a) })
            }
        }
    }
}

/** Guarda en el teléfono el conjunto de ánimos elegido en Organizar (solo Journaling). */
internal object PreferenciaConjuntoAnimo {
    // El mismo archivo de las preferencias de Journaling (ver PreferenciaSonidoHoja).
    private const val ARCHIVO = "diario_preferencias"
    private const val CLAVE = "conjunto_animo"

    fun leer(context: Context): ConjuntoAnimo =
        ConjuntoAnimo.deId(context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE).getString(CLAVE, null))

    fun guardar(context: Context, c: ConjuntoAnimo) {
        context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE).edit().putString(CLAVE, c.id).apply()
    }
}

/** Una opción de ánimo: círculo de su color con el emoji o la mascota, y su nombre. */
@Composable
private fun PildoraAnimo(animo: AnimoDiario, activo: Boolean, compacta: Boolean = false, onClick: () -> Unit) {
    val fuente = remember { MutableInteractionSource() }
    val tono = colorAnimo(animo)
    val nombre = stringResource(animo.texto)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(if (compacta) 62.dp else 76.dp)
            .hundirAlPresionar(fuente)
            .then(if (activo) Modifier.shadow(6.dp, FormaPildoraAnimo, ambientColor = tono, spotColor = tono) else Modifier)
            .clip(FormaPildoraAnimo)
            .background(
                if (activo) Brush.verticalGradient(listOf(tono.copy(alpha = 0.32f).compositeOver(Oscuro.tarjeta), Oscuro.tarjeta))
                else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.04f).compositeOver(Oscuro.tarjeta), Oscuro.tarjeta))
            )
            .border(if (activo) 1.5.dp else 1.dp, if (activo) tono else Oscuro.borde, FormaPildoraAnimo)
            .clickable(fuente, ripple(), role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                selected = activo
                contentDescription = nombre
            }
            .padding(vertical = if (compacta) 6.dp else Espacios.s, horizontal = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(if (compacta) 34.dp else 42.dp)
                .background(tono.copy(alpha = if (activo) 0.34f else 0.16f), CircleShape)
        ) {
            IconoAnimo(
                animo,
                when {
                    animo.conImagen -> if (compacta) 30.dp else 36.dp
                    else -> if (compacta) 21.dp else 26.dp
                }
            )
        }
        Spacer(Modifier.height(if (compacta) 2.dp else 4.dp))
        TextoAjustable(
            nombre,
            if (activo) tono else Oscuro.textoSecundario, if (compacta) 11f else 12f,
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            fontWeight = if (activo) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center, maxLines = 1, tamañoMin = 8f
        )
    }
}

/**
 * Organizar → "Tema de estados de ánimo": Clásicos | Mascota | Panda | Zorro | Koala, cada uno con una
 * muestra. Lo elegido se recuerda y decide la fila de emociones al crear un libro.
 */
@Composable
internal fun SelectorConjuntoAnimo(elegido: ConjuntoAnimo, onElegir: (ConjuntoAnimo) -> Unit) {
    val acento = LocalAcentoDiario.current
    // 5 temas no caben a lo ancho de un diálogo: se desliza de lado.
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Oscuro.fondo)
            .border(1.dp, Oscuro.borde, RoundedCornerShape(18.dp))
            .horizontalScroll(rememberScrollState())
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ConjuntoAnimo.entries.forEach { c ->
            val activo = c == elegido
            val fuente = remember { MutableInteractionSource() }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(84.dp)
                    .hundirAlPresionar(fuente)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (activo) acento else Color.Transparent)
                    .clickable(fuente, ripple(), role = Role.RadioButton) { onElegir(c) }
                    .semantics(mergeDescendants = true) { selected = activo }
                    .padding(vertical = 8.dp, horizontal = 4.dp)
            ) {
                // Muestra: tres del conjunto, un poco encimadas.
                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    c.animos.take(3).forEach { a ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
                                .background(colorAnimo(a).copy(alpha = if (activo) 0.55f else 0.25f).compositeOver(Oscuro.tarjeta), CircleShape)
                                .border(1.dp, Oscuro.fondo, CircleShape)
                        ) { IconoAnimo(a, if (a.conImagen) 24.dp else 17.dp) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                TextoAjustable(
                    stringResource(c.texto),
                    if (activo) Oscuro.sobreAcento else Oscuro.textoSecundario, 13f,
                    modifier = Modifier.fillMaxWidth(),
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, tamañoMin = 9f
                )
            }
        }
    }
}

// ════════════════════════ Cabecera de la cuadrícula ════════════════════════

private val FormaCabecera = RoundedCornerShape(24.dp)

/**
 * Tarjeta de organización arriba de la cuadrícula: categorías (con su color y cuántos diarios
 * tiene cada una) y el botón Organizar; debajo, una fila compacta con las emociones del tipo
 * elegido en Organizar, que filtra la cuadrícula. El TEMA (Clásicos, Mascota, Panda, Zorro, Koala) se
 * cambia solo en Organizar: aquí no hay interruptores. "Todos" quita los dos filtros.
 */
@Composable
internal fun CabeceraDiarios(
    datos: DatosDiario,
    categorias: List<CategoriaDiario>,
    colorCategoria: (String) -> Color,
    filtro: String?,
    onFiltro: (String?) -> Unit,
    animo: AnimoDiario?,
    onAnimo: (AnimoDiario?) -> Unit,
    /** Tipo de emociones elegido en Organizar: decide la fila de abajo. */
    conjunto: ConjuntoAnimo,
    onOrganizar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val acento = LocalAcentoDiario.current
    Column(
        modifier
            .fillMaxWidth()
            .shadow(8.dp, FormaCabecera, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(FormaCabecera)
            .background(
                Brush.verticalGradient(
                    listOf(acento.copy(alpha = 0.10f).compositeOver(Oscuro.tarjeta), Oscuro.tarjeta)
                )
            )
            .border(1.dp, Oscuro.borde, FormaCabecera)
            .padding(vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
        ) {
            Text(
                stringResource(R.string.diario_cabecera_categorias),
                color = Oscuro.textoSecundario, fontSize = Tipografia.etiqueta, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            BotonOrganizar(onOrganizar)
        }
        Spacer(Modifier.height(Espacios.s))
        Row(
            horizontalArrangement = Arrangement.spacedBy(Espacios.s),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
        ) {
            // Las categorías ocultas con el ojito de Organizar no salen aquí ni cuentan en "Todos".
            val ocultas = datos.categoriasOcultas
            PildoraCategoria(
                stringResource(R.string.diario_filtro_todos), datos.entradas.count { it.categoria !in ocultas }, null,
                activa = filtro == null && animo == null
            ) { onFiltro(null) }
            categorias.filterNot { it.id in ocultas }.forEach { c ->
                PildoraCategoria(
                    c.nombre, datos.entradas.count { it.categoria == c.id }, colorCategoria(c.id),
                    activa = filtro == c.id
                ) { onFiltro(c.id) }
            }
        }
        // Debajo de las categorías: la fila compacta de emociones del tipo elegido en Organizar
        // (sin interruptores). Tocar una filtra la cuadrícula; tocarla otra vez quita el filtro.
        Spacer(Modifier.height(10.dp))
        FilaAnimo(
            elegido = animo,
            onElegir = onAnimo,
            conjunto = conjunto,
            relleno = 14.dp,
            compacta = true
        )
    }
}

/** Categoría como píldora: punto de su color, nombre y cuántos diarios tiene. */
@Composable
private fun PildoraCategoria(texto: String, cantidad: Int, color: Color?, activa: Boolean, onClick: () -> Unit) {
    val acento = LocalAcentoDiario.current
    val fuente = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .hundirAlPresionar(fuente)
            .clip(CircleShape)
            .background(if (activa) acento else Oscuro.fondo)
            .border(1.dp, if (activa) acento else Oscuro.borde, CircleShape)
            .clickable(fuente, ripple(), role = Role.Button, onClick = onClick)
            .semantics { selected = activa }
            .padding(start = if (color != null) 10.dp else 14.dp, end = 6.dp)
    ) {
        if (color != null) {
            Box(
                Modifier
                    .size(10.dp)
                    .background(color, CircleShape)
                    .border(1.dp, if (activa) Oscuro.sobreAcento.copy(alpha = 0.4f) else Color.Transparent, CircleShape)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            texto, color = if (activa) Oscuro.sobreAcento else Oscuro.texto,
            fontSize = Tipografia.apoyo, fontWeight = FontWeight.SemiBold, maxLines = 1
        )
        Spacer(Modifier.width(6.dp))
        // Contador en una burbujita.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .heightIn(min = 24.dp)
                .widthIn(min = 24.dp)
                .background(
                    if (activa) Oscuro.sobreAcento.copy(alpha = 0.16f) else Oscuro.tarjeta,
                    CircleShape
                )
                .padding(horizontal = 6.dp)
        ) {
            Text(
                cantidad.toString(), color = if (activa) Oscuro.sobreAcento else Oscuro.textoSecundario,
                fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Botón "Organizar": categorías y estado de ánimo de los diarios guardados. */
@Composable
private fun BotonOrganizar(onClick: () -> Unit) {
    val acento = LocalAcentoDiario.current
    val fuente = remember { MutableInteractionSource() }
    val descripcion = stringResource(R.string.diario_organizar)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .hundirAlPresionar(fuente)
            .shadow(4.dp, CircleShape, ambientColor = acento, spotColor = acento)
            .clip(CircleShape)
            .background(acento)
            .clickable(fuente, ripple(), role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = descripcion }
            .padding(horizontal = 14.dp)
    ) {
        Icon(Icons.Rounded.FolderSpecial, contentDescription = null, tint = Oscuro.sobreAcento, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(R.string.diario_organizar_corto),
            color = Oscuro.sobreAcento, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {}
        )
    }
}

// ════════════════════════ Cambiar el ánimo de un diario guardado ════════════════════════

/**
 * Pestaña "Estados de ánimo" de Organizar: el tema de emociones (Clásicos, Mascota, Panda, Zorro o Koala,
 * se recuerda), el filtro por ánimo de la pantalla principal y los diarios con su ánimo: tocar
 * uno despliega la fila del tipo elegido y elegir lo guarda al instante.
 */
@Composable
internal fun ListaAnimoDiarios(
    entradas: List<EntradaDiario>,
    tituloDe: (EntradaDiario) -> String,
    habilitado: Boolean,
    filtro: AnimoDiario?,
    onFiltro: (AnimoDiario?) -> Unit,
    conjunto: ConjuntoAnimo,
    onConjunto: (ConjuntoAnimo) -> Unit,
    onCambiar: (EntradaDiario, AnimoDiario?) -> Unit
) {
    var abierto by rememberSaveable { mutableStateOf<Long?>(null) }
    Column {
        // 1) Qué emociones se ofrecen (también al crear un libro). Se recuerda.
        Text(
            stringResource(R.string.diario_organizar_tipo_animo),
            color = Oscuro.textoSecundario, fontSize = Tipografia.etiqueta, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.diario_organizar_tipo_animo_ayuda), color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta)
        Spacer(Modifier.height(Espacios.s))
        SelectorConjuntoAnimo(conjunto, onConjunto)
        HorizontalDivider(color = Oscuro.borde, modifier = Modifier.padding(vertical = 14.dp))
        // 2) Ver solo los diarios con un ánimo (se refleja en la pantalla principal).
        FilaAnimo(
            elegido = filtro,
            onElegir = onFiltro,
            conjunto = conjunto,
            titulo = stringResource(R.string.diario_organizar_filtrar_animo)
        )
        HorizontalDivider(color = Oscuro.borde, modifier = Modifier.padding(vertical = 14.dp))
        // 3) Cambiar el ánimo de cada diario guardado.
        Text(
            stringResource(R.string.diario_organizar_cambiar_animo),
            color = Oscuro.textoSecundario, fontSize = Tipografia.etiqueta, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.diario_organizar_animo_ayuda),
            color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta
        )
        Spacer(Modifier.height(Espacios.s))
        if (entradas.isEmpty()) {
            Text(stringResource(R.string.diario_vacio), color = Oscuro.textoSecundario, fontSize = Tipografia.apoyo)
        }
        entradas.forEach { e ->
            val desplegado = abierto == e.id
            val fuente = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (desplegado) Oscuro.fondo else Color.Transparent)
                    .border(1.dp, if (desplegado) LocalAcentoDiario.current else Oscuro.borde, RoundedCornerShape(16.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(fuente, ripple(), role = Role.Button) { abierto = if (desplegado) null else e.id }
                        .padding(horizontal = 10.dp)
                ) {
                    val a = e.animo?.enTema(conjunto) // con el personaje del tema activo
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .background((a?.let(::colorAnimo) ?: Oscuro.borde).copy(alpha = 0.22f), CircleShape)
                    ) {
                        if (a != null) IconoAnimo(a, if (a.conImagen) 30.dp else 22.dp)
                        else Text("—", color = Oscuro.textoApagado, fontSize = 14.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            tituloDe(e), color = Oscuro.texto, fontSize = Tipografia.apoyo, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            a?.let { stringResource(it.texto) } ?: stringResource(R.string.diario_sin_animo),
                            color = Oscuro.textoApagado, fontSize = 12.sp, maxLines = 1
                        )
                    }
                }
                if (desplegado) {
                    FilaAnimo(
                        elegido = e.animo,
                        onElegir = { if (habilitado) onCambiar(e, it) },
                        conjunto = conjunto,
                        relleno = 10.dp,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
            }
        }
    }
}
