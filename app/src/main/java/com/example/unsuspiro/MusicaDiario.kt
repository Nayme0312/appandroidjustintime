package com.example.unsuspiro

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ════════════════════════ Tarjeta de música (Journaling) ════════════════════════

/** Los dos colores del degradado de la portada (sin foto) y del botón de reproducir. */
internal fun coloresDe(e: EstiloMusica): Pair<Color, Color> = when (e) {
    EstiloMusica.ATARDECER -> Color(0xFFFFB37A) to Color(0xFFF06A8B)
    EstiloMusica.OCEANO -> Color(0xFF6EC6E8) to Color(0xFF3B6FD9)
    EstiloMusica.BOSQUE -> Color(0xFF9BD49A) to Color(0xFF3E8E6E)
    EstiloMusica.LAVANDA -> Color(0xFFD3B8F5) to Color(0xFF8D6BD9)
    EstiloMusica.NOCHE -> Color(0xFF4B4F7A) to Color(0xFF1E2140)
}

private val TintaMusica = Color(0xFF2B2B2B)
private val TintaMusicaSuave = Color(0xFF8A857E)

/**
 * Tarjeta con apariencia de reproductor: portada (foto o degradado con una nota musical),
 * canción, artista, barra de avance, botones y la nota opcional. Es solo un dibujo: los botones
 * no reproducen nada. Mide [ancho] de ancho y [PROPORCION_MUSICA] de alto, y todo
 * escala con su ancho (al agrandarla o achicarla crece entera).
 * [portada] dibuja la foto de portada si la hay.
 */
@Composable
internal fun TarjetaMusica(
    datos: DatosMusica,
    opacidad: Float,
    ancho: Dp,
    portada: (@Composable (alto: Dp, modifier: Modifier) -> Unit)?,
    modifier: Modifier = Modifier
) {
    // Recibe solo lo que dibuja (no el elemento entero): al moverla por la hoja no se recompone.
    val (claro, fuerte) = coloresDe(datos.estilo)
    val tituloVacio = stringResource(R.string.diario_mu_titulo_vacio)
    val artistaVacio = stringResource(R.string.diario_mu_artista_vacio)
    val descripcion = stringResource(
        R.string.diario_mu_desc,
        datos.titulo.ifBlank { tituloVacio },
        datos.artista.ifBlank { artistaVacio }
    )
    Box(modifier.width(ancho)) {
        val alto = ancho * PROPORCION_MUSICA
        // Unidad: 1/260 del ancho (la tarjeta se pensó para ~260 dp).
        val u = ancho / 260f
        val densidad = LocalDensity.current
        val sp1 = with(densidad) { u.toSp() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(alto)
                .alpha(opacidad)
                .shadow(u * 3, RoundedCornerShape(u * 14))
                .background(Color.White, RoundedCornerShape(u * 14))
                .border(u * 1, Color(0xFFECE7E0), RoundedCornerShape(u * 14))
                .padding(u * 8)
                .semantics { contentDescription = descripcion }
        ) {
            // Portada cuadrada.
            val lado = alto - u * 16
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(lado)
                    .clip(RoundedCornerShape(u * 10))
                    .background(Brush.linearGradient(listOf(claro, fuerte)))
            ) {
                if (portada != null) {
                    portada(lado, Modifier.fillMaxSize())
                } else {
                    // Disquito: un aro y la nota en el centro.
                    Box(Modifier.size(lado * 0.62f).border(u * 2, Color.White.copy(alpha = 0.55f), CircleShape))
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(lado * 0.38f))
                }
            }
            Spacer(Modifier.width(u * 10))
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            datos.titulo.ifBlank { tituloVacio },
                            color = if (datos.titulo.isBlank()) TintaMusicaSuave else TintaMusica,
                            fontSize = sp1 * 14, lineHeight = sp1 * 17, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            datos.artista.ifBlank { artistaVacio },
                            color = TintaMusicaSuave, fontSize = sp1 * 11.5f, lineHeight = sp1 * 14,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Rounded.Favorite, contentDescription = null, tint = fuerte.copy(alpha = 0.8f), modifier = Modifier.size(u * 15))
                }
                if (datos.nota.isNotBlank()) {
                    Text(
                        datos.nota, color = TintaMusica.copy(alpha = 0.75f), fontSize = sp1 * 10.5f, lineHeight = sp1 * 12.5f,
                        fontStyle = FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                // Barra de avance (decorativa).
                Column {
                    Box(Modifier.fillMaxWidth().height(u * 3).clip(CircleShape).background(Color(0xFFE9E4DD))) {
                        Box(Modifier.fillMaxWidth(0.38f).fillMaxHeight().background(fuerte))
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Text("1:24", color = TintaMusicaSuave, fontSize = sp1 * 8.5f, lineHeight = sp1 * 10)
                        Spacer(Modifier.weight(1f))
                        Text("3:41", color = TintaMusicaSuave, fontSize = sp1 * 8.5f, lineHeight = sp1 * 10)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = null, tint = TintaMusica, modifier = Modifier.size(u * 18))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(u * 24).background(fuerte, CircleShape)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(u * 17))
                    }
                    Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = TintaMusica, modifier = Modifier.size(u * 18))
                }
            }
        }
    }
}

/** La tarjeta en las miniaturas de "Mis plantillas" (caja x, y, ancho [w] en px de la miniatura). */
internal fun DrawScope.miniaturaMusica(el: ElementoHoja, x: Float, y: Float, w: Float) {
    val alto = w * PROPORCION_MUSICA
    val (claro, fuerte) = coloresDe(el.musica?.estilo ?: EstiloMusica.ATARDECER)
    drawRoundRect(Color.White, Offset(x, y), Size(w, alto), CornerRadius(alto * 0.12f))
    drawRoundRect(Color(0xFFDDD6CC), Offset(x, y), Size(w, alto), CornerRadius(alto * 0.12f), style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
    val lado = alto * 0.8f
    drawRoundRect(Brush.linearGradient(listOf(claro, fuerte), Offset(x, y), Offset(x + lado, y + lado)), Offset(x + alto * 0.1f, y + alto * 0.1f), Size(lado, lado), CornerRadius(lado * 0.12f))
    val x0 = x + alto * 0.1f + lado + alto * 0.1f
    drawRoundRect(TintaMusica.copy(alpha = 0.5f), Offset(x0, y + alto * 0.2f), Size((x + w - x0) * 0.7f, alto * 0.1f), CornerRadius(alto * 0.05f))
    drawRoundRect(fuerte, Offset(x0, y + alto * 0.6f), Size((x + w - x0) * 0.85f, alto * 0.05f), CornerRadius(alto * 0.03f))
}

/**
 * Editar la tarjeta: canción, artista, nota, color de la portada, foto de portada y, si se
 * puede, la canción que está sonando en el teléfono.
 */
@Composable
internal fun DialogoMusica(
    inicial: DatosMusica,
    tienePortada: Boolean,
    onGuardar: (DatosMusica) -> Unit,
    onElegirPortada: (DatosMusica) -> Unit,
    onQuitarPortada: () -> Unit,
    onCerrar: () -> Unit
) {
    val context = LocalContext.current
    var titulo by rememberSaveable { mutableStateOf(inicial.titulo) }
    var artista by rememberSaveable { mutableStateOf(inicial.artista) }
    var nota by rememberSaveable { mutableStateOf(inicial.nota) }
    var estilo by rememberSaveable { mutableStateOf(inicial.estilo) }
    var aviso by remember { mutableStateOf<String?>(null) }
    val actual = { DatosMusica(titulo, artista, nota, estilo).limitada() }
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(R.string.diario_mu_editar)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = titulo, onValueChange = { titulo = it.take(DatosMusica.MAX_LINEA) },
                    label = { Text(stringResource(R.string.diario_mu_cancion)) }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = artista, onValueChange = { artista = it.take(DatosMusica.MAX_LINEA) },
                    label = { Text(stringResource(R.string.diario_mu_artista)) }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = nota, onValueChange = { nota = it.take(DatosMusica.MAX_NOTA) },
                    label = { Text(stringResource(R.string.diario_mu_nota)) }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                // Canción que suena ahora (solo si Android lo permite; nunca falla).
                TextButton(onClick = {
                    when (val r = CancionSonando.consultar(context)) {
                        is CancionSonando.Resultado.Encontrada -> {
                            if (r.titulo.isNotBlank()) titulo = r.titulo.take(DatosMusica.MAX_LINEA)
                            if (r.artista.isNotBlank()) artista = r.artista.take(DatosMusica.MAX_LINEA)
                            aviso = null
                        }
                        CancionSonando.Resultado.SinPermiso -> aviso = context.getString(R.string.diario_mu_sin_permiso)
                        CancionSonando.Resultado.NadaSonando -> aviso = context.getString(R.string.diario_mu_nada_sonando)
                    }
                }) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.diario_mu_sonando))
                }
                aviso?.let { Text(it, fontSize = 12.sp, color = TintaMusicaSuave) }
                Text(stringResource(R.string.diario_mu_color), fontSize = 13.sp, color = TintaMusicaSuave)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EstiloMusica.entries.forEach { e ->
                        val (claro, fuerte) = coloresDe(e)
                        val elegido = e == estilo
                        val nombre = stringResource(nombreEstilo(e))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(claro, fuerte)))
                                .border(if (elegido) 3.dp else 0.dp, if (elegido) TintaMusica else Color.Transparent, CircleShape)
                                .clickable(role = Role.RadioButton, onClickLabel = nombre) { estilo = e }
                                .semantics {
                                    contentDescription = nombre
                                    selected = elegido
                                }
                        ) {
                            if (elegido) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onElegirPortada(actual()) }) {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (tienePortada) R.string.diario_mu_cambiar_portada else R.string.diario_mu_portada))
                    }
                    if (tienePortada) {
                        TextButton(onClick = onQuitarPortada) {
                            Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.diario_mu_quitar_portada))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onGuardar(actual()) }) {
                Text(stringResource(R.string.diario_ed_guardar), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onCerrar) { Text(stringResource(R.string.inicio_cancelar)) } }
    )
}

private fun nombreEstilo(e: EstiloMusica): Int = when (e) {
    EstiloMusica.ATARDECER -> R.string.diario_mu_atardecer
    EstiloMusica.OCEANO -> R.string.diario_mu_oceano
    EstiloMusica.BOSQUE -> R.string.diario_mu_bosque
    EstiloMusica.LAVANDA -> R.string.diario_mu_lavanda
    EstiloMusica.NOCHE -> R.string.diario_mu_noche
}

// ───── La canción que suena en el teléfono ─────

/**
 * Lee la canción que suena en otra app (título y artista). Android solo lo permite a las apps
 * con "acceso a notificaciones" (un [NotificationListenerService] declarado en el manifest y
 * activado por la persona en Ajustes). Hoy la app no lo declara, así que la respuesta es
 * [Resultado.SinPermiso] (o [Resultado.NadaSonando]); nunca lanza errores.
 */
internal object CancionSonando {
    private const val TAG = "CancionSonando"

    sealed interface Resultado {
        data class Encontrada(val titulo: String, val artista: String) : Resultado
        data object SinPermiso : Resultado
        data object NadaSonando : Resultado
    }

    fun consultar(context: Context): Resultado {
        val hayMusica = try {
            (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.isMusicActive == true
        } catch (_: Exception) {
            false
        }
        val permitido = try {
            androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        } catch (_: Exception) {
            false
        }
        if (!permitido) return if (hayMusica) Resultado.SinPermiso else Resultado.NadaSonando
        return try {
            val gestor = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return Resultado.NadaSonando
            val sesiones = gestor.getActiveSessions(ComponentName(context, OyenteMusicaDiario::class.java))
            // La que está reproduciendo; si ninguna, la primera con datos.
            val sesion = sesiones.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sesiones.firstOrNull { it.metadata != null }
            val datos = sesion?.metadata ?: return Resultado.NadaSonando
            val titulo = datos.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
            val artista = (datos.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: datos.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)).orEmpty()
            if (titulo.isBlank() && artista.isBlank()) Resultado.NadaSonando else Resultado.Encontrada(titulo.trim(), artista.trim())
        } catch (e: SecurityException) {
            Log.w(TAG, "Sin acceso a las sesiones de música", e)
            Resultado.SinPermiso
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo leer la canción que suena", e)
            Resultado.NadaSonando
        }
    }
}

/**
 * Oyente de notificaciones vacío: solo sirve para que Android deje leer la canción que suena
 * ([CancionSonando]). No lee ni guarda notificaciones. Para usarlo hay que declararlo en el
 * manifest (con el permiso BIND_NOTIFICATION_LISTENER_SERVICE) y que la persona lo active;
 * mientras no esté declarado, no hace nada.
 */
class OyenteMusicaDiario : NotificationListenerService()
