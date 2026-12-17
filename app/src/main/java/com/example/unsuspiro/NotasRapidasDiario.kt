package com.example.unsuspiro

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AddReaction
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Formas
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.Tipografia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// "Notas rápidas" de Journaling, en dos pantallas separadas (se llega desde el + de la cuadrícula):
// - [PantallaRedactarNota]: escribir libre, sin cuadro, con Cancelar / Guardar arriba y, abajo,
//   solo Galería y Cámara; el ánimo se elige en la cápsula junto al nombre.
// - [PantallaVerNotas]: el feed de las notas guardadas (la más reciente arriba), cada una con su
//   ánimo (tema activo) y Compartir (sin comentar ni repostear).
// Se guardan con el diario de la cuenta (y entran en la copia de Journaling).

/** "16 dic · 14:32" (con el año si no es el actual). */
private fun fechaNota(ms: Long): String {
    val ahora = Calendar.getInstance()
    val cuando = Calendar.getInstance().apply { timeInMillis = ms }
    val patron = if (ahora.get(Calendar.YEAR) == cuando.get(Calendar.YEAR)) "d MMM · HH:mm" else "d MMM yyyy · HH:mm"
    return SimpleDateFormat(patron, Locale.getDefault()).format(Date(ms))
}

/** Nombre que firma las notas: el escrito en Journaling, el del perfil o "Yo". */
@Composable
private fun nombreDeNotas(vm: DiarioViewModel, nombrePerfil: String?): String =
    vm.nombreNotas.ifBlank { nombrePerfil?.trim().orEmpty() }.ifBlank { stringResource(R.string.diario_notas_nombre_def) }

// ════════════════════════ Escribir una nota ════════════════════════

/**
 * Pantalla limpia para escribir una nota: el texto va directo sobre el fondo (sin cuadro), con
 * "¿Qué estás pensando?". [onGuardada] después de guardar; [onCancelar] sin guardar (la foto
 * adjunta, si había, se borra).
 */
@Composable
internal fun PantallaRedactarNota(
    vm: DiarioViewModel,
    nombrePerfil: String?,
    onCancelar: () -> Unit,
    onGuardada: () -> Unit
) {
    val context = LocalContext.current
    val nombre = nombreDeNotas(vm, nombrePerfil)
    // Foto de perfil general de la app (Ajustes), de la cuenta del diario.
    val perfil = recordarFotoPerfil(vm.cuentaActual)
    val tema = vm.conjuntoAnimo
    val acento = LocalAcentoDiario.current
    var texto by rememberSaveable { mutableStateOf("") }
    var animo by rememberSaveable { mutableStateOf<AnimoDiario?>(null) }
    var eligiendoAnimo by rememberSaveable { mutableStateOf(false) }
    var foto by rememberSaveable { mutableStateOf<String?>(null) }
    var cargandoFoto by remember { mutableStateOf(false) }
    // Foto de la cámara: se escribe aquí y luego se copia al diario (comprimida).
    var archivoCamara by rememberSaveable { mutableStateOf<String?>(null) }
    val foco = remember { FocusRequester() }
    val puedeGuardar = (texto.isNotBlank() || foto != null) && !vm.guardando && !cargandoFoto

    fun adjuntar(uri: Uri, alFinal: () -> Unit = {}) {
        cargandoFoto = true
        vm.importarFotoNota(uri) { nombreFoto ->
            cargandoFoto = false
            alFinal()
            if (nombreFoto == null) {
                Toast.makeText(context, R.string.diario_notas_foto_error, Toast.LENGTH_LONG).show()
            } else {
                foto?.let(vm::descartarFotoNota) // solo una foto por nota: reemplaza la anterior
                foto = nombreFoto
            }
        }
    }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) adjuntar(uri)
    }
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { tomada ->
        val ruta = archivoCamara ?: return@rememberLauncherForActivityResult
        val archivo = File(ruta)
        if (tomada && archivo.length() > 0) {
            adjuntar(Uri.fromFile(archivo)) { archivo.delete() }
        } else {
            archivo.delete()
        }
        archivoCamara = null
    }
    fun abrirCamara() {
        val carpeta = File(context.cacheDir, "camara").apply { mkdirs() }
        val archivo = File(carpeta, "nota-${System.currentTimeMillis()}.jpg")
        archivoCamara = archivo.absolutePath
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", archivo)
        runCatching { camara.launch(uri) }.onFailure {
            archivoCamara = null
            Toast.makeText(context, R.string.diario_notas_sin_camara, Toast.LENGTH_LONG).show()
        }
    }
    fun cancelar() {
        foto?.let(vm::descartarFotoNota)
        onCancelar()
    }
    BackHandler(onBack = ::cancelar)
    LaunchedEffect(Unit) { runCatching { foco.requestFocus() } }

    Column(
        Modifier
            .fillMaxSize()
            .background(Oscuro.fondo)
            .imePadding()
    ) {
        // Arriba: Cancelar a la izquierda, Guardar a la derecha.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Espacios.s, vertical = Espacios.s)
        ) {
            BotonTextoVivo(onClick = ::cancelar) {
                Text(stringResource(R.string.diario_cancelar_nombre), color = Oscuro.texto, fontSize = Tipografia.cuerpo)
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    vm.publicarNota(texto, animo, foto) { bien ->
                        if (bien) {
                            foto = null // ya es de la nota: no se borra al salir
                            onGuardada()
                        } else {
                            Toast.makeText(context, R.string.diario_error_guardar, Toast.LENGTH_LONG).show()
                        }
                    }
                },
                enabled = puedeGuardar,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = acento, contentColor = Oscuro.sobreAcento,
                    disabledContainerColor = acento.copy(alpha = 0.35f), disabledContentColor = Oscuro.sobreAcento.copy(alpha = 0.6f)
                ),
                contentPadding = PaddingValues(horizontal = 22.dp),
                modifier = Modifier.heightIn(min = 44.dp).padding(end = Espacios.s)
            ) { Text(stringResource(R.string.diario_notas_guardar), fontWeight = FontWeight.Bold) }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacios.l)
        ) {
            // Avatar y, al lado, la cápsula del estado de ánimo (como "Todos ▾" de la referencia).
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarNota(nombre, perfil)
                Spacer(Modifier.width(Espacios.m))
                CapsulaAnimo(animo?.enTema(tema), abierta = eligiendoAnimo, onClick = { eligiendoAnimo = !eligiendoAnimo })
            }
            if (eligiendoAnimo) {
                Spacer(Modifier.height(Espacios.s))
                FilaAnimo(elegido = animo, onElegir = { animo = it; eligiendoAnimo = false }, conjunto = tema, compacta = true)
            }
            // El texto, libre sobre el fondo: sin borde ni caja.
            Box(Modifier.fillMaxWidth().padding(start = 44.dp + Espacios.m, top = Espacios.s)) {
                BasicTextField(
                    value = texto,
                    onValueChange = { texto = Diario.notaAlEscribir(it) },
                    textStyle = TextStyle(color = Oscuro.texto, fontSize = Tipografia.tituloSeccion, lineHeight = Tipografia.tituloSeccion * 1.35f),
                    cursorBrush = SolidColor(acento),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp).focusRequester(foco),
                    decorationBox = { campo ->
                        if (texto.isEmpty()) {
                            Text(stringResource(R.string.diario_notas_placeholder), color = Oscuro.textoApagado, fontSize = Tipografia.tituloSeccion)
                        }
                        campo()
                    }
                )
            }
            // Foto adjunta, con su ✕ para quitarla.
            val adjunta = foto
            if (adjunta != null || cargandoFoto) {
                Box(Modifier.fillMaxWidth().padding(start = 44.dp + Espacios.m, top = Espacios.m, bottom = Espacios.m)) {
                    if (adjunta != null) {
                        FotoNota(vm, adjunta, Modifier.fillMaxWidth())
                        IconButton(
                            onClick = { vm.descartarFotoNota(adjunta); foto = null },
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(36.dp)
                                .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.diario_notas_quitar_foto), tint = Color.White)
                        }
                    } else {
                        CircularProgressIndicator(color = acento, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }

        // Abajo, sobre el teclado: solo Galería y Cámara (y el tope, únicamente si se acerca).
        HorizontalDivider(color = Oscuro.borde)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Espacios.s, vertical = 2.dp)
        ) {
            IconButton(onClick = {
                galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, enabled = !cargandoFoto) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = stringResource(R.string.diario_notas_galeria), tint = acento)
            }
            IconButton(onClick = ::abrirCamara, enabled = !cargandoFoto) {
                Icon(Icons.Outlined.CameraAlt, contentDescription = stringResource(R.string.diario_notas_camara), tint = acento)
            }
            Spacer(Modifier.weight(1f))
            val quedan = Diario.MAX_NOTA - texto.length
            if (quedan <= 50) {
                Text(
                    quedan.toString(), color = if (quedan <= 10) Oscuro.error else Oscuro.textoApagado,
                    fontSize = Tipografia.etiqueta, modifier = Modifier.padding(end = Espacios.m)
                )
            }
        }
    }
}

/** Cápsula del ánimo junto al avatar: "🙂 Ánimo ▾" o el elegido. */
@Composable
private fun CapsulaAnimo(animo: AnimoDiario?, abierta: Boolean, onClick: () -> Unit) {
    val acento = LocalAcentoDiario.current
    val descripcion = if (animo != null) stringResource(R.string.diario_animo_desc, stringResource(animo.texto))
    else stringResource(R.string.diario_notas_agregar_animo)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .border(1.dp, if (animo != null) colorAnimo(animo) else Oscuro.borde, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = descripcion }
            .padding(start = 12.dp, end = 8.dp)
    ) {
        if (animo != null) {
            IconoAnimo(animo, if (animo.conImagen) 26.dp else 20.dp)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(animo.texto), color = Oscuro.texto, fontSize = Tipografia.apoyo, fontWeight = FontWeight.SemiBold, maxLines = 1)
        } else {
            Text(stringResource(R.string.diario_notas_animo), color = acento, fontSize = Tipografia.apoyo, fontWeight = FontWeight.SemiBold)
        }
        Icon(
            Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = acento,
            modifier = Modifier.size(22.dp).rotate(if (abierta) 180f else 0f)
        )
    }
}

// ════════════════════════ Ver notas ════════════════════════

/**
 * Feed de las notas guardadas: nombre, fecha, texto y foto; abajo, el ánimo y Compartir (la hoja
 * antigua con Blaka Ink). [onEscribir] abre la pantalla para escribir otra.
 */
@Composable
internal fun PantallaVerNotas(vm: DiarioViewModel, nombrePerfil: String?, onVolver: () -> Unit, onEscribir: () -> Unit) {
    val datos = vm.datos ?: return
    BackHandler(onBack = onVolver)
    val context = LocalContext.current
    val alcance = rememberCoroutineScope()
    val tema = vm.conjuntoAnimo
    val nombre = nombreDeNotas(vm, nombrePerfil)
    // Foto de perfil general de la app (Ajustes), de la cuenta del diario.
    val perfil = recordarFotoPerfil(vm.cuentaActual)
    val notas = remember(datos.notas) { Diario.notasRecientes(datos) }
    val avisarSiFallo: (Boolean) -> Unit = { bien ->
        if (!bien) Toast.makeText(context, R.string.diario_error_guardar, Toast.LENGTH_LONG).show()
    }
    var editandoNombre by rememberSaveable { mutableStateOf(false) }
    var animoDeNota by rememberSaveable { mutableStateOf<Long?>(null) }
    var borrarNota by rememberSaveable { mutableStateOf<Long?>(null) }
    var compartiendo by remember { mutableStateOf<Long?>(null) }

    Box(Modifier.fillMaxSize().background(Oscuro.fondo)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Espacios.s, vertical = Espacios.s)
            ) {
                IconButton(onClick = onVolver) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.med_volver), tint = Oscuro.texto)
                }
                Text(
                    stringResource(R.string.diario_notas_titulo), color = Oscuro.texto, fontSize = Tipografia.tituloPantalla,
                    fontWeight = Tipografia.pesoTitulo, modifier = Modifier.weight(1f).semantics { heading() }
                )
                IconButton(onClick = { editandoNombre = true }) {
                    Icon(Icons.Outlined.Badge, contentDescription = stringResource(R.string.diario_notas_cambiar_nombre), tint = Oscuro.textoSecundario)
                }
            }
            HorizontalDivider(color = Oscuro.borde)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                if (notas.isEmpty()) {
                    item(key = "vacio") {
                        Text(
                            stringResource(R.string.diario_notas_vacio), color = Oscuro.textoApagado, fontSize = Tipografia.apoyo,
                            modifier = Modifier.fillMaxWidth().padding(Espacios.xxl)
                        )
                    }
                }
                items(notas, key = { it.id }) { nota ->
                    TarjetaNota(
                        vm = vm,
                        nota = nota,
                        nombre = nombre,
                        perfil = perfil,
                        animo = nota.animo?.enTema(tema),
                        compartiendo = compartiendo == nota.id,
                        onAnimo = { animoDeNota = nota.id },
                        onCompartir = {
                            if (compartiendo == null) {
                                compartiendo = nota.id
                                alcance.launch {
                                    val bien = CompartirNotaDiario.compartir(context, nota)
                                    compartiendo = null
                                    if (!bien) Toast.makeText(context, R.string.diario_notas_compartir_error, Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        onEliminar = { borrarNota = nota.id }
                    )
                    HorizontalDivider(color = Oscuro.borde)
                }
            }
        }
        // Escribir otra nota.
        FloatingActionButton(
            onClick = onEscribir,
            shape = CircleShape,
            containerColor = LocalAcentoDiario.current,
            contentColor = Oscuro.sobreAcento,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(Espacios.xl).size(58.dp)
        ) {
            Icon(Icons.Rounded.EditNote, contentDescription = stringResource(R.string.diario_mas_nota), modifier = Modifier.size(28.dp))
        }
    }

    // Estado de ánimo de una nota guardada: la fila del tema activo.
    animoDeNota?.let { id ->
        val nota = datos.notas.firstOrNull { it.id == id }
        if (nota == null) {
            animoDeNota = null
        } else {
            AlertDialog(
                onDismissRequest = { animoDeNota = null },
                title = { Text(stringResource(R.string.diario_cambiar_animo)) },
                text = {
                    Column {
                        FilaAnimo(
                            elegido = nota.animo,
                            onElegir = { nuevo ->
                                if (!vm.guardando) vm.cambiarAnimoNota(id, nuevo) { bien -> avisarSiFallo(bien); if (bien) animoDeNota = null }
                            },
                            conjunto = tema
                        )
                        if (nota.animo != null) {
                            Spacer(Modifier.height(Espacios.s))
                            BotonTextoVivo(onClick = {
                                if (!vm.guardando) vm.cambiarAnimoNota(id, null) { bien -> avisarSiFallo(bien); if (bien) animoDeNota = null }
                            }) { Text(stringResource(R.string.diario_quitar_animo), color = Oscuro.textoSecundario) }
                        }
                    }
                },
                confirmButton = { BotonTextoVivo(onClick = { animoDeNota = null }) { Text(stringResource(R.string.diario_listo)) } }
            )
        }
    }

    borrarNota?.let { id ->
        AlertDialog(
            onDismissRequest = { borrarNota = null },
            title = { Text(stringResource(R.string.diario_notas_eliminar_titulo)) },
            text = { Text(stringResource(R.string.diario_notas_eliminar_mensaje)) },
            confirmButton = {
                BotonTextoVivo(onClick = {
                    borrarNota = null
                    vm.eliminarNota(id, avisarSiFallo)
                }, enabled = !vm.guardando) { Text(stringResource(R.string.diario_notas_eliminar), color = Oscuro.error, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { BotonTextoVivo(onClick = { borrarNota = null }) { Text(stringResource(R.string.diario_cancelar_nombre)) } }
        )
    }

    if (editandoNombre) {
        var nuevo by rememberSaveable { mutableStateOf(vm.nombreNotas.ifBlank { nombrePerfil.orEmpty() }) }
        AlertDialog(
            onDismissRequest = { editandoNombre = false },
            title = { Text(stringResource(R.string.diario_notas_cambiar_nombre)) },
            text = {
                OutlinedTextField(
                    value = nuevo,
                    onValueChange = { nuevo = it.take(Diario.MAX_CATEGORIA * 2) },
                    label = { Text(stringResource(R.string.diario_renombrar_categoria_campo)) },
                    supportingText = { Text(stringResource(R.string.diario_notas_nombre_ayuda)) },
                    singleLine = true,
                    shape = Formas.campo,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                BotonTextoVivo(onClick = {
                    // Igual al del perfil (o vacío) = seguir usando el del perfil.
                    vm.fijarNombreNotas(if (nuevo.trim() == nombrePerfil?.trim()) "" else nuevo)
                    editandoNombre = false
                }) { Text(stringResource(R.string.diario_guardar_nombre), fontWeight = FontWeight.Bold) }
            },
            dismissButton = { BotonTextoVivo(onClick = { editandoNombre = false }) { Text(stringResource(R.string.diario_cancelar_nombre)) } }
        )
    }
}

/**
 * Avatar de las notas: la foto de perfil general (se elige en Ajustes, [FotoPerfil]) o, si no
 * hay, la inicial en un círculo del color de acento. Aquí solo se muestra.
 */
@Composable
private fun AvatarNota(nombre: String, foto: ImageBitmap?) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(LocalAcentoDiario.current)
    ) {
        if (foto != null) {
            Image(foto, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(
                nombre.trim().firstOrNull()?.uppercase() ?: "•",
                color = Oscuro.sobreAcento, fontSize = Tipografia.tituloSeccion, fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Foto de una nota (de la carpeta del diario), con esquinas redondeadas. Se lee fuera del hilo
 * principal y reducida a un tamaño de pantalla.
 */
@Composable
private fun FotoNota(vm: DiarioViewModel, nombre: String, modifier: Modifier = Modifier) {
    val imagen by produceState<ImageBitmap?>(null, nombre) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val archivo = vm.archivoImagen(nombre) ?: return@runCatching null
                val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(archivo.path, medidas)
                var paso = 1
                while (medidas.outWidth / (paso * 2) >= 1080) paso *= 2
                BitmapFactory.decodeFile(archivo.path, BitmapFactory.Options().apply { inSampleSize = paso })?.asImageBitmap()
            }.getOrNull()
        }
    }
    val forma = RoundedCornerShape(16.dp)
    val bmp = imagen
    if (bmp == null) {
        Box(modifier.heightIn(min = 160.dp).clip(forma).background(Oscuro.tarjeta))
    } else {
        Image(
            bmp, contentDescription = stringResource(R.string.diario_notas_foto_desc),
            contentScale = ContentScale.Crop,
            modifier = modifier
                .aspectRatio((bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.75f, 1.9f))
                .clip(forma)
                .border(1.dp, Oscuro.borde, forma)
        )
    }
}

/** Insignia del estado de ánimo (o "Ánimo" si no tiene): abre la fila del tema activo. */
@Composable
private fun BotonAnimoNota(animo: AnimoDiario?, onClick: () -> Unit) {
    val descripcion = if (animo != null) stringResource(R.string.diario_animo_desc, stringResource(animo.texto))
    else stringResource(R.string.diario_notas_agregar_animo)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (animo != null) colorAnimo(animo).copy(alpha = 0.2f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = descripcion }
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        if (animo != null) {
            IconoAnimo(animo, if (animo.conImagen) 26.dp else 20.dp)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(animo.texto), color = Oscuro.texto, fontSize = Tipografia.etiqueta, maxLines = 1)
        } else {
            Icon(Icons.Outlined.AddReaction, contentDescription = null, tint = Oscuro.textoSecundario, modifier = Modifier.size(20.dp))
        }
    }
}

/** Una nota del feed: avatar, nombre · fecha, texto, foto y, abajo, ánimo y Compartir. */
@Composable
private fun TarjetaNota(
    vm: DiarioViewModel,
    nota: NotaRapida,
    nombre: String,
    perfil: ImageBitmap?,
    animo: AnimoDiario?,
    compartiendo: Boolean,
    onAnimo: () -> Unit,
    onCompartir: () -> Unit,
    onEliminar: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = Espacios.l, end = Espacios.s, top = Espacios.m, bottom = Espacios.xs)) {
        AvatarNota(nombre, perfil)
        Spacer(Modifier.width(Espacios.m))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    nombre, color = Oscuro.texto, fontSize = Tipografia.apoyo, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    " · " + fechaNota(nota.creadaMs), color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta,
                    maxLines = 1, modifier = Modifier.weight(1f)
                )
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Rounded.MoreHoriz, contentDescription = stringResource(R.string.diario_notas_opciones), tint = Oscuro.textoApagado)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.diario_notas_eliminar), color = Oscuro.error) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = Oscuro.error) },
                            onClick = { menu = false; onEliminar() }
                        )
                    }
                }
            }
            if (nota.texto.isNotBlank()) {
                Text(nota.texto, color = Oscuro.texto, fontSize = Tipografia.cuerpo, lineHeight = Tipografia.cuerpo * 1.35f)
            }
            nota.foto?.let {
                Spacer(Modifier.height(Espacios.s))
                FotoNota(vm, it, Modifier.fillMaxWidth())
            }
            // Acciones: solo el estado de ánimo y Compartir.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                BotonAnimoNota(animo, onClick = onAnimo)
                Spacer(Modifier.weight(1f))
                // La imagen en hoja antigua es del texto: sin texto no hay qué compartir.
                if (nota.texto.isNotBlank()) {
                    IconButton(onClick = onCompartir, enabled = !compartiendo) {
                        if (compartiendo) {
                            CircularProgressIndicator(color = LocalAcentoDiario.current, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        } else {
                            Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.diario_notas_compartir), tint = Oscuro.textoSecundario)
                        }
                    }
                }
            }
        }
    }
}
