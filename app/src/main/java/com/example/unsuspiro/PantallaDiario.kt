package com.example.unsuspiro

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.ColoresJit
import com.example.unsuspiro.ui.theme.Elevaciones
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Formas
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.Tipografia
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Journaling: pantalla propia (se abre desde la tarjeta JOURNALING de Inicio). Muestra la
 * cuadrícula de diarios, "Crear nuevo diario" o, si hay uno abierto, sus hojas. Va dentro de
 * TemaOscuroJit.
 */
@Composable
fun PantallaDiario(
    vm: DiarioViewModel,
    pin: PinDiarioViewModel,
    onVolver: () -> Unit,
    /** Nombre del perfil para las notas rápidas (solo se lee; no toca la sesión). */
    nombreUsuario: String? = null
) {
    val datos = vm.datos
    val creador = vm.creador
    val libroId = vm.libroId
    // El libro abierto, si su diario sigue existiendo (y sus hojas ya se leyeron).
    val libro = if (creador == null && libroId != null) datos?.entradas?.firstOrNull { it.id == libroId } else null
    val hojas = vm.hojas
    // Las hojas son claras (íconos oscuros arriba y abajo); el resto de Journaling es oscuro.
    IconosBarrasSistema(oscuros = libro != null && hojas != null)
    // Se borró el diario abierto (o ya no está): de vuelta a la cuadrícula.
    if (datos != null && libroId != null && creador == null && libro == null) {
        LaunchedEffect(libroId) { vm.cerrarLibro() }
    }
    var filtro by rememberSaveable { mutableStateOf<String?>(null) }
    var filtroAnimo by rememberSaveable { mutableStateOf<AnimoDiario?>(null) }
    // Secciones del +: 0 = ninguna, 1 = escribir una nota, 2 = ver notas, 3 = toma de agua,
    // 4 = mis ahorros. Todas quedan dentro de Journaling (sin barra inferior, mismo bloqueo).
    var notas by rememberSaveable { mutableIntStateOf(NOTAS_NO) }
    // Si se llegó a escribir desde "Ver notas", Cancelar vuelve ahí (si no, a la cuadrícula).
    var escribirDesdeFeed by rememberSaveable { mutableStateOf(false) }

    // En el creador manda el ánimo elegido; en el libro, el del diario; en la cuadrícula, el del filtro.
    AcentoDiario(animo = creador?.animo ?: if (libro != null) libro.animo else filtroAnimo) {
    Box(
        Modifier
            .fillMaxSize()
            // Detrás de las barras del sistema, el mismo fondo que la pantalla de turno.
            .background(if (libro != null && hojas != null) FondoLibro else Oscuro.fondo)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        if (datos == null) {
            DiarioSinDatos(error = vm.errorLectura, onReintentar = { vm.cargar() }, onVolver = onVolver)
        } else {
            val categorias = categoriasDe(datos)
            if (creador != null) {
                PantallaCrearDiario(vm, creador, categorias)
            } else if (libro != null) {
                if (hojas != null) PantallaLibroDiario(vm, libro, hojas)
            } else if (notas == NOTAS_ESCRIBIR) {
                PantallaRedactarNota(
                    vm, nombreUsuario,
                    onCancelar = { notas = if (escribirDesdeFeed) NOTAS_VER else NOTAS_NO },
                    // Guardada: al feed, para verla arriba de todo.
                    onGuardada = { notas = NOTAS_VER }
                )
            } else if (notas == NOTAS_VER) {
                PantallaVerNotas(
                    vm, nombreUsuario,
                    onVolver = { notas = NOTAS_NO },
                    onEscribir = { escribirDesdeFeed = true; notas = NOTAS_ESCRIBIR }
                )
            } else if (notas == SECCION_AGUA) {
                PantallaAguaDiario(vm, onVolver = { notas = NOTAS_NO })
            } else if (notas == SECCION_AHORROS) {
                PantallaAhorrosDiario(vm, onVolver = { notas = NOTAS_NO })
            } else if (notas == SECCION_LIBRO_FIJO) {
                PantallaLibroFijo(vm, onVolver = { notas = NOTAS_NO })
            } else {
                CuadriculaDiario(
                    vm = vm,
                    pin = pin,
                    datos = datos,
                    categorias = categorias,
                    // El filtro de una categoría que ya no existe, o que se ocultó, equivale a "Todos".
                    filtro = filtro?.takeIf { f -> categorias.any { it.id == f } && f !in datos.categoriasOcultas },
                    onFiltro = { elegida ->
                        filtro = elegida
                        // "Todos" muestra todo: también quita el filtro de ánimo.
                        if (elegida == null) filtroAnimo = null
                    },
                    animo = filtroAnimo,
                    onAnimo = { filtroAnimo = it },
                    onNotaRapida = { escribirDesdeFeed = false; notas = NOTAS_ESCRIBIR },
                    onVerNotas = { notas = NOTAS_VER },
                    onAgua = { notas = SECCION_AGUA },
                    onAhorros = { notas = SECCION_AHORROS },
                    onLibroFijo = { notas = SECCION_LIBRO_FIJO },
                    onVolver = onVolver
                )
            }
        }
    }
    } // AcentoDiario
}

// ════════════════════════ Acento según el ánimo (solo Journaling) ════════════════════════

/** Acento de esta pantalla. Fuera de [AcentoDiario] es el elegido en Ajustes. */
internal val LocalAcentoDiario = compositionLocalOf { Oscuro.acento }


/**
 * Cambia el acento SOLO de lo que hay dentro de [contenido]; no toca AcentoApp, Color.kt ni
 * Theme.kt. Sin ánimo (null) vuelve al acento de la app elegido en Ajustes.
 */
@Composable
private fun AcentoDiario(animo: AnimoDiario?, contenido: @Composable () -> Unit) {
    val acento by animateColorAsState(
        targetValue = if (animo != null) colorAnimo(animo) else Oscuro.acento,
        animationSpec = tween(350), label = "AcentoDiario"
    )
    CompositionLocalProvider(LocalAcentoDiario provides acento) {
        // Campos, cursor y botones de los diálogos toman el color del tema de Material.
        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme.copy(primary = acento),
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            content = contenido
        )
    }
}

private const val NOTAS_NO = 0
private const val NOTAS_ESCRIBIR = 1
private const val NOTAS_VER = 2
private const val SECCION_AGUA = 3
private const val SECCION_AHORROS = 4
private const val SECCION_LIBRO_FIJO = 5

/**
 * "Personal" y "Trabajo" (con el nombre que la persona les puso o, si no, traducidas) y, después,
 * las creadas por la persona.
 */
@Composable
private fun categoriasDe(datos: DatosDiario): List<CategoriaDiario> = listOf(
    CategoriaDiario(Diario.PERSONAL, datos.nombresPredeterminadas[Diario.PERSONAL] ?: stringResource(R.string.diario_categoria_personal)),
    CategoriaDiario(Diario.TRABAJO, datos.nombresPredeterminadas[Diario.TRABAJO] ?: stringResource(R.string.diario_categoria_trabajo))
) + datos.categorias

private fun colorDe(categorias: List<CategoriaDiario>, id: String): Color {
    val paleta = ColoresJit.paletaRecordatorios
    return paleta[categorias.indexOfFirst { it.id == id }.coerceAtLeast(0) % paleta.size]
}

private fun formatearFecha(ms: Long): String {
    val (patron, idioma) = when (Idioma.lengua()) {
        Lengua.ES -> "d MMM yyyy" to "es"
        Lengua.EN -> "MMM d, yyyy" to "en"
        Lengua.PT -> "d MMM yyyy" to "pt-BR"
    }
    return SimpleDateFormat(patron, Locale.forLanguageTag(idioma)).format(Date(ms))
}

@Composable
internal fun EncabezadoDiario(titulo: String, onVolver: () -> Unit, accion: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(
            onClick = onVolver,
            modifier = Modifier
                .size(52.dp)
                .background(Oscuro.tarjeta, CircleShape)
                .border(1.dp, Oscuro.borde, CircleShape)
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.med_volver),
                tint = LocalAcentoDiario.current,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(
            titulo,
            color = Oscuro.texto, fontSize = Tipografia.tituloDialogo, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        accion()
    }
}

/** Mientras se lee el archivo, o si no se pudo leer. */
@Composable
private fun DiarioSinDatos(error: Boolean, onReintentar: () -> Unit, onVolver: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = Espacios.xl, vertical = Espacios.m)) {
        EncabezadoDiario(stringResource(R.string.diario_titulo), onVolver)
        if (error) {
            Spacer(Modifier.height(Espacios.xxl))
            Text(stringResource(R.string.diario_error_leer), color = Oscuro.textoSecundario, fontSize = Tipografia.cuerpo)
            Spacer(Modifier.height(Espacios.l))
            BotonSecundarioJit(texto = stringResource(R.string.diario_reintentar), onClick = onReintentar)
        }
    }
}

// ════════════════════════ Cuadrícula ════════════════════════

@Composable
private fun CuadriculaDiario(
    vm: DiarioViewModel,
    pin: PinDiarioViewModel,
    datos: DatosDiario,
    categorias: List<CategoriaDiario>,
    filtro: String?,
    onFiltro: (String?) -> Unit,
    animo: AnimoDiario?,
    onAnimo: (AnimoDiario?) -> Unit,
    onNotaRapida: () -> Unit,
    onVerNotas: () -> Unit,
    onAgua: () -> Unit,
    onAhorros: () -> Unit,
    onLibroFijo: () -> Unit,
    onVolver: () -> Unit
) {
    // Menú del +: Libro, Nota rápida, Ver notas, Toma de agua o Mis ahorros.
    var menuNuevo by remember { mutableStateOf(false) }
    var carpetasAbiertas by rememberSaveable { mutableStateOf(false) }
    // Entrada que se pidió eliminar desde la flechita de su portada.
    var idAEliminar by rememberSaveable { mutableStateOf<Long?>(null) }
    // Entrada cuyo estado de ánimo se está cambiando desde sus opciones rápidas.
    var idCambiarAnimo by rememberSaveable { mutableStateOf<Long?>(null) }
    val context = LocalContext.current
    val avisarSiFallo: (Boolean) -> Unit = { bien ->
        if (!bien) Toast.makeText(context, R.string.diario_error_guardar, Toast.LENGTH_LONG).show()
    }
    val entradas = remember(datos, filtro, animo) { Diario.visibles(datos, filtro, animo) }
    val reserva = LocalReservaBarra.current

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(start = Espacios.xl, end = Espacios.xl, top = Espacios.m)) {
                EncabezadoDiario(stringResource(R.string.diario_titulo), onVolver) { BotonSeguridadDiario(pin) }
            }
            // Tarjeta de organización: categorías con su contador, botón Organizar y el filtro de
            // estado de ánimo (clásicos o mascota). Se combinan entre sí.
            CabeceraDiarios(
                datos = datos,
                categorias = categorias,
                colorCategoria = { id -> colorDe(categorias, id) },
                filtro = filtro,
                onFiltro = onFiltro,
                animo = animo,
                onAnimo = onAnimo,
                conjunto = vm.conjuntoAnimo,
                onOrganizar = { carpetasAbiertas = true },
                modifier = Modifier.padding(start = Espacios.xl, end = Espacios.xl, top = Espacios.m)
            )

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 132.dp), // dos columnas en un teléfono
                horizontalArrangement = Arrangement.spacedBy(Espacios.xxl),
                verticalArrangement = Arrangement.spacedBy(Espacios.xl),
                // Abajo: la barra de navegación y el botón "+" no tapan la última fila.
                contentPadding = PaddingValues(
                    start = Espacios.xl, end = Espacios.xl, top = Espacios.m, bottom = reserva + 88.dp
                ),
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                // Primera casilla de la cuadrícula, del mismo tamaño que las libretas.
                item(key = "nuevo") {
                    TarjetaNuevoDiario(onClick = { vm.crearNuevo(filtro, animo) })
                }
                // Justo al lado: el libro por defecto (siempre visible; no se elimina ni se organiza).
                item(key = "libro_fijo") {
                    TarjetaLibroFijo(
                        libro = datos.libroFijo,
                        onAbrir = onLibroFijo,
                        // El mismo personalizador de los demás diarios (diseño, color, letra, título y su posición).
                        onEditarPortada = { vm.personalizarLibroFijo() }
                    )
                }
                if (entradas.isEmpty()) {
                    item(key = "vacio", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            stringResource(
                                when {
                                    animo != null -> R.string.diario_vacio_animo
                                    filtro != null -> R.string.diario_vacio_categoria
                                    else -> R.string.diario_vacio
                                }
                            ),
                            color = Oscuro.textoApagado, fontSize = Tipografia.cuerpo, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = Espacios.xxl)
                        )
                    }
                }
                items(entradas, key = { it.id }) { e ->
                    LibretaEntrada(
                        entrada = e,
                        categoria = (categorias.firstOrNull { it.id == e.categoria } ?: categorias.first()).nombre,
                        onAbrir = { vm.abrirLibro(e) },
                        onPersonalizar = { vm.personalizar(e) },
                        onFavorita = { vm.alternarFavorita(e.id, avisarSiFallo) },
                        onCambiarAnimo = { idCambiarAnimo = e.id },
                        onEliminar = { idAEliminar = e.id },
                        tema = vm.conjuntoAnimo
                    )
                }
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = Espacios.xl, bottom = reserva + Espacios.s)
        ) {
            FloatingActionButton(
                // El + ya no crea un libro directo: pregunta qué crear.
                onClick = { menuNuevo = true },
                shape = CircleShape,
                containerColor = LocalAcentoDiario.current,
                contentColor = Oscuro.sobreAcento,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = Elevaciones.flotante),
                modifier = Modifier.size(60.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.diario_mas_crear), modifier = Modifier.size(32.dp))
            }
            DropdownMenu(expanded = menuNuevo, onDismissRequest = { menuNuevo = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.diario_mas_libro), fontSize = Tipografia.cuerpo) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null) },
                    onClick = {
                        menuNuevo = false
                        vm.crearNuevo(filtro, animo)
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.diario_mas_nota), fontSize = Tipografia.cuerpo) },
                    leadingIcon = { Icon(Icons.Rounded.EditNote, contentDescription = null) },
                    onClick = {
                        menuNuevo = false
                        onNotaRapida()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.diario_mas_ver_notas), fontSize = Tipografia.cuerpo) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ViewList, contentDescription = null) },
                    onClick = {
                        menuNuevo = false
                        onVerNotas()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.diario_mas_agua), fontSize = Tipografia.cuerpo) },
                    leadingIcon = { Icon(Icons.Rounded.WaterDrop, contentDescription = null) },
                    onClick = {
                        menuNuevo = false
                        onAgua()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.diario_mas_ahorros), fontSize = Tipografia.cuerpo) },
                    leadingIcon = { Icon(Icons.Rounded.Savings, contentDescription = null) },
                    onClick = {
                        menuNuevo = false
                        onAhorros()
                    }
                )
            }
        }
    }

    if (carpetasAbiertas) {
        DialogoCategorias(vm, datos, categorias, animo, onAnimo, onCerrar = { carpetasAbiertas = false })
    }
    idCambiarAnimo?.let { id ->
        val e = datos.entradas.firstOrNull { it.id == id }
        if (e == null) {
            LaunchedEffect(id) { idCambiarAnimo = null }
        } else {
            DialogoAnimoEntrada(
                entrada = e,
                conjunto = vm.conjuntoAnimo,
                habilitado = !vm.guardando,
                onElegir = { nuevo ->
                    vm.cambiarAnimo(id, nuevo) { bien ->
                        avisarSiFallo(bien)
                        if (bien) idCambiarAnimo = null
                    }
                },
                onCerrar = { idCambiarAnimo = null }
            )
        }
    }
    idAEliminar?.let { id ->
        DialogoEliminarEntrada(
            onEliminar = {
                idAEliminar = null
                vm.eliminar(id, avisarSiFallo)
            },
            onCancelar = { idAEliminar = null }
        )
    }
}

@Composable
internal fun ChipDiario(texto: String, elegido: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = elegido,
        onClick = onClick,
        label = { Text(texto, fontSize = Tipografia.apoyo, fontWeight = FontWeight.SemiBold, maxLines = 1) },
        shape = Formas.boton,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Oscuro.tarjeta,
            labelColor = Oscuro.textoSecundario,
            selectedContainerColor = LocalAcentoDiario.current,
            selectedLabelColor = Oscuro.sobreAcento
        )
    )
}

/** Proporción ancho/alto de las portadas y de "Nuevo Diario". */
internal const val PROPORCION_LIBRETA = 0.72f

/** Lado del doblez de "Nuevo Diario", en fracción del ancho de la tarjeta. */
private const val DOBLEZ = 0.22f

/** Tarjeta redondeada con la esquina superior derecha cortada: ahí va [EsquinaDoblada]. */
private val FormaNuevoDiario = GenericShape { tam, _ ->
    val r = tam.width * 0.07f
    val d = tam.width * DOBLEZ
    moveTo(r, 0f)
    lineTo(tam.width - d, 0f)
    lineTo(tam.width, d)
    lineTo(tam.width, tam.height - r)
    quadraticTo(tam.width, tam.height, tam.width - r, tam.height)
    lineTo(r, tam.height)
    quadraticTo(0f, tam.height, 0f, tam.height - r)
    lineTo(0f, r)
    quadraticTo(0f, 0f, r, 0f)
    close()
}

/** Primera casilla: abre "Crear nuevo diario", igual que el botón "+". */
@Composable
private fun TarjetaNuevoDiario(onClick: () -> Unit) {
    val fuente = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(PROPORCION_LIBRETA)
            .hundirAlPresionar(fuente)
            .clip(FormaNuevoDiario)
            .background(Oscuro.tarjeta)
            .border(1.5.dp, LocalAcentoDiario.current, FormaNuevoDiario)
            .clickable(fuente, ripple(), role = Role.Button, onClick = onClick)
    ) {
        EsquinaDoblada(LocalAcentoDiario.current, Modifier.align(Alignment.TopEnd).fillMaxWidth(DOBLEZ).aspectRatio(1f))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(Espacios.s)
        ) {
            IconoCuadernoNuevo(LocalAcentoDiario.current, Modifier.fillMaxWidth(0.44f).aspectRatio(0.8f))
            Spacer(Modifier.height(Espacios.l))
            Text(
                stringResource(R.string.diario_nuevo),
                color = Oscuro.texto, fontSize = Tipografia.cuerpo, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Un diario como libreta: portada, corazón, flechita de opciones y, debajo, título y fecha.
 * Tocar la portada lo abre por dentro (sus hojas); la flechita solo tiene personalizar y eliminar.
 */
@Composable
private fun LibretaEntrada(
    entrada: EntradaDiario,
    categoria: String,
    onAbrir: () -> Unit,
    onPersonalizar: () -> Unit,
    onFavorita: () -> Unit,
    onCambiarAnimo: () -> Unit,
    onEliminar: () -> Unit,
    /** Tema activo: la insignia muestra la emoción del diario con ese personaje. */
    tema: ConjuntoAnimo
) {
    val fuente = remember { MutableInteractionSource() }
    val animo = entrada.animo?.enTema(tema)
    val fecha = remember(entrada.creadaMs) { formatearFecha(entrada.creadaMs) }
    val portada = entrada.portada
    var menuAbierto by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .hundirAlPresionar(fuente)
            .clickable(fuente, indication = null, role = Role.Button, onClick = onAbrir)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(PROPORCION_LIBRETA)) {
            if (portada != null) {
                // Creada en "Crear nuevo diario": su pasta, el título en diagonal y el emoji.
                PortadaPersonalizada(portada, entrada.titulo.ifBlank { fecha }, animo, Modifier.fillMaxSize())
            } else {
                PortadaLibreta(entrada.id, Modifier.fillMaxSize())
            }
            BotonPortada(
                icono = if (entrada.favorita) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                descripcion = stringResource(
                    if (entrada.favorita) R.string.diario_quitar_favorita else R.string.diario_marcar_favorita
                ),
                color = Color(0xFFE0455E),
                onClick = onFavorita,
                modifier = Modifier.align(Alignment.TopStart).padding(start = Espacios.m)
            )
            // Ánimo de las libretas anteriores: abajo a la izquierda, junto a la espiral. Las
            // personalizadas lo llevan dibujado en la portada. Sin ánimo no sale nada.
            if (portada == null) animo?.let { a ->
                val descripcionAnimo = stringResource(R.string.diario_animo_desc, stringResource(a.texto))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = Espacios.xl, bottom = Espacios.s)
                        .size(32.dp)
                        .background(Color.White.copy(alpha = 0.88f), CircleShape)
                        .border(2.dp, LocalAcentoDiario.current, CircleShape)
                        .clearAndSetSemantics { contentDescription = descripcionAnimo }
                ) {
                    // Emoji o mascota, en dp: con letra grande del sistema no se sale del círculo.
                    IconoAnimo(a, if (a.conImagen) 28.dp else 20.dp)
                }
            }
            Box(Modifier.align(Alignment.BottomEnd)) {
                BotonPortada(
                    icono = Icons.Rounded.KeyboardArrowDown,
                    descripcion = stringResource(R.string.diario_opciones),
                    color = Color(0xFF1B1B1D),
                    onClick = { menuAbierto = true }
                )
                DropdownMenu(expanded = menuAbierto, onDismissRequest = { menuAbierto = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.diario_personalizar_portada), fontSize = Tipografia.cuerpo) },
                        onClick = {
                            menuAbierto = false
                            onPersonalizar()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.diario_cambiar_animo), fontSize = Tipografia.cuerpo) },
                        leadingIcon = if (animo != null) {
                            { IconoAnimo(animo, 24.dp) }
                        } else null,
                        onClick = {
                            menuAbierto = false
                            onCambiarAnimo()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.diario_eliminar_diario), color = Oscuro.error, fontSize = Tipografia.cuerpo) },
                        onClick = {
                            menuAbierto = false
                            onEliminar()
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(Espacios.s))
        // Las personalizadas ya muestran el título en la portada: debajo solo categoría y fecha.
        if (portada == null) {
            Text(
                entrada.titulo.ifBlank { fecha },
                color = Oscuro.texto, fontSize = Tipografia.cuerpo, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            if (entrada.titulo.isBlank() && portada == null) categoria else "$categoria · $fecha",
            color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/** Botón redondo claro sobre la portada: se ve de 32 dp, pero se toca en 48 dp. */
@Composable
private fun BotonPortada(
    icono: ImageVector,
    descripcion: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(32.dp).background(Color.White.copy(alpha = 0.85f), CircleShape)
        ) {
            Icon(icono, contentDescription = descripcion, tint = color, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun DialogoEliminarEntrada(onEliminar: () -> Unit, onCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(stringResource(R.string.diario_eliminar_diario_titulo)) },
        text = { Text(stringResource(R.string.diario_eliminar_diario_mensaje)) },
        confirmButton = {
            BotonTextoVivo(onClick = onEliminar) { Text(stringResource(R.string.inicio_eliminar), color = Oscuro.error) }
        },
        dismissButton = {
            BotonTextoVivo(onClick = onCancelar) { Text(stringResource(R.string.inicio_cancelar)) }
        }
    )
}

// ════════════════════════ Categorías (botón de carpeta) ════════════════════════

@Composable
private fun DialogoCategorias(
    vm: DiarioViewModel,
    datos: DatosDiario,
    categorias: List<CategoriaDiario>,
    filtroAnimo: AnimoDiario?,
    onFiltroAnimo: (AnimoDiario?) -> Unit,
    onCerrar: () -> Unit
) {
    val context = LocalContext.current
    var nombre by rememberSaveable { mutableStateOf("") }
    val repetida = categorias.any { it.nombre.equals(nombre.trim(), ignoreCase = true) }
    val avisarSiFallo: (Boolean) -> Unit = { bien ->
        if (!bien) Toast.makeText(context, R.string.diario_error_guardar, Toast.LENGTH_LONG).show()
    }

    // 0 = categorías, 1 = estado de ánimo de los diarios guardados.
    var pestana by rememberSaveable { mutableIntStateOf(0) }
    // Id de la categoría que se está renombrando (null = ninguna).
    var renombrando by rememberSaveable { mutableStateOf<String?>(null) }
    val fechaDe: (EntradaDiario) -> String = { e -> Diario.tituloEnUnaLinea(e.titulo).ifBlank { formatearFecha(e.creadaMs) } }
    val entradas = remember(datos) { Diario.visibles(datos, null, incluirOcultas = true) }

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(R.string.diario_organizar)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PestanasOrganizar(pestana, onElegir = { pestana = it })
                Spacer(Modifier.height(Espacios.m))
                if (pestana == 1) {
                    ListaAnimoDiarios(
                        entradas = entradas,
                        tituloDe = fechaDe,
                        habilitado = !vm.guardando,
                        filtro = filtroAnimo,
                        onFiltro = onFiltroAnimo,
                        conjunto = vm.conjuntoAnimo,
                        onConjunto = { tema ->
                            vm.elegirConjuntoAnimo(tema)
                            // El filtro pasa a la misma emoción en el tema nuevo (los diarios que
                            // muestra no cambian); un clásico sin equivalente se quita.
                            if (filtroAnimo != null && filtroAnimo !in tema.animos) {
                                val igual = filtroAnimo.enTema(tema)
                                onFiltroAnimo(if (igual in tema.animos) igual else null)
                            }
                        },
                        onCambiar = { e, nuevo -> vm.cambiarAnimo(e.id, nuevo, avisarSiFallo) }
                    )
                } else {
                categorias.forEach { c ->
                    val propia = datos.categorias.any { it.id == c.id }
                    val oculta = c.id in datos.categoriasOcultas
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Box(
                            Modifier.size(14.dp).background(colorDe(categorias, c.id).copy(alpha = if (oculta) 0.35f else 1f), CircleShape)
                        )
                        Spacer(Modifier.width(Espacios.m))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${c.nombre} (${datos.entradas.count { it.categoria == c.id }})",
                                color = if (oculta) Oscuro.textoApagado else Oscuro.texto, fontSize = Tipografia.cuerpo
                            )
                            if (oculta) {
                                Text(stringResource(R.string.diario_categoria_oculta), color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta)
                            }
                        }
                        // Ojito: oculta o vuelve a mostrar sus diarios en la cuadrícula (no los borra ni los mueve).
                        IconButton(onClick = { vm.alternarOcultaCategoria(c.id, avisarSiFallo) }, enabled = !vm.guardando) {
                            Icon(
                                if (oculta) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = stringResource(
                                    if (oculta) R.string.diario_mostrar_categoria_desc else R.string.diario_ocultar_categoria_desc,
                                    c.nombre
                                ),
                                tint = if (oculta) Oscuro.textoApagado else LocalAcentoDiario.current
                            )
                        }
                        // Todas se pueden renombrar, también "Personal" y "Trabajo".
                        IconButton(onClick = { renombrando = c.id }, enabled = !vm.guardando) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.diario_renombrar_categoria_desc, c.nombre),
                                tint = Oscuro.textoSecundario
                            )
                        }
                        if (propia) {
                            IconButton(onClick = { vm.eliminarCategoria(c.id, avisarSiFallo) }, enabled = !vm.guardando) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = stringResource(R.string.diario_eliminar_categoria, c.nombre),
                                    tint = Oscuro.error
                                )
                            }
                        }
                    }
                }
                if (datos.categorias.isNotEmpty()) {
                    Text(stringResource(R.string.diario_categoria_nota, categorias.first().nombre), color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta)
                }
                Spacer(Modifier.height(Espacios.m))
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it.take(Diario.MAX_CATEGORIA) },
                    label = { Text(stringResource(R.string.diario_categoria_nueva)) },
                    isError = repetida,
                    supportingText = if (repetida) {
                        { Text(stringResource(R.string.diario_categoria_repetida)) }
                    } else null,
                    singleLine = true,
                    shape = Formas.campo,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth()
                )
                } // pestaña Categorías
            }
        },
        confirmButton = {
            // "Agregar" es de la pestaña Categorías; en la de ánimo cada cambio se guarda al tocar.
            if (pestana == 0) BotonTextoVivo(
                enabled = nombre.isNotBlank() && !repetida && !vm.guardando,
                onClick = {
                    vm.agregarCategoria(nombre) { bien ->
                        if (bien) nombre = ""
                        avisarSiFallo(bien)
                    }
                }
            ) { Text(stringResource(R.string.diario_agregar), fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.diario_listo)) }
        }
    )

    renombrando?.let { id ->
        val actual = categorias.firstOrNull { it.id == id }
        if (actual == null) {
            renombrando = null
        } else {
            DialogoRenombrarCategoria(
                actual = actual,
                otras = categorias.filterNot { it.id == id },
                // "Personal"/"Trabajo" con nombre propio pueden volver al de la app.
                puedeRestaurar = Diario.esPredeterminada(id) && datos.nombresPredeterminadas.containsKey(id),
                guardando = vm.guardando,
                onGuardar = { nuevo ->
                    vm.renombrarCategoria(id, nuevo) { bien ->
                        if (bien) renombrando = null
                        avisarSiFallo(bien)
                    }
                },
                onCerrar = { renombrando = null }
            )
        }
    }
}

/** Pestañas del diálogo Organizar: "Categorías" | "Estados de ánimo". */
@Composable
private fun PestanasOrganizar(elegida: Int, onElegir: (Int) -> Unit) {
    val acento = LocalAcentoDiario.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(Oscuro.fondo)
            .border(1.dp, Oscuro.borde, CircleShape)
            .padding(3.dp)
    ) {
        listOf(R.string.diario_organizar_tab_categorias, R.string.diario_organizar_tab_animo).forEachIndexed { i, texto ->
            val activa = i == elegida
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(CircleShape)
                    .background(if (activa) acento else Color.Transparent)
                    .clickable(role = Role.Tab) { onElegir(i) }
                    .semantics { selected = activa }
                    .padding(horizontal = 8.dp)
            ) {
                Text(
                    stringResource(texto), color = if (activa) Oscuro.sobreAcento else Oscuro.textoSecundario,
                    fontSize = Tipografia.apoyo, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** Opciones rápidas de un diario → "Cambiar estado de ánimo": la fila del tipo elegido en Organizar. */
@Composable
private fun DialogoAnimoEntrada(
    entrada: EntradaDiario,
    conjunto: ConjuntoAnimo,
    habilitado: Boolean,
    onElegir: (AnimoDiario?) -> Unit,
    onCerrar: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(R.string.diario_cambiar_animo)) },
        text = {
            Column {
                Text(
                    Diario.tituloEnUnaLinea(entrada.titulo).ifBlank { formatearFecha(entrada.creadaMs) },
                    color = Oscuro.textoSecundario, fontSize = Tipografia.apoyo,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(Espacios.m))
                FilaAnimo(elegido = entrada.animo, onElegir = { if (habilitado) onElegir(it) }, conjunto = conjunto)
                if (entrada.animo != null) {
                    Spacer(Modifier.height(Espacios.s))
                    BotonTextoVivo(onClick = { if (habilitado) onElegir(null) }) {
                        Text(stringResource(R.string.diario_quitar_animo), color = Oscuro.textoSecundario)
                    }
                }
            }
        },
        confirmButton = {
            BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.diario_listo)) }
        }
    )
}

/**
 * Organizar → lápiz de una categoría: campo con su nombre actual para cambiarlo. Solo cambia el
 * nombre visible (el id queda igual: sus diarios y filtros no se mueven). [onGuardar] con ""
 * devuelve "Personal"/"Trabajo" a su nombre de la app.
 */
@Composable
private fun DialogoRenombrarCategoria(
    actual: CategoriaDiario,
    otras: List<CategoriaDiario>,
    puedeRestaurar: Boolean,
    guardando: Boolean,
    onGuardar: (String) -> Unit,
    onCerrar: () -> Unit
) {
    var nombre by rememberSaveable(actual.id) { mutableStateOf(actual.nombre) }
    val limpio = nombre.trim()
    val repetida = otras.any { it.nombre.equals(limpio, ignoreCase = true) }
    val valido = limpio.isNotEmpty() && !repetida && limpio != actual.nombre
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(R.string.diario_renombrar_categoria)) },
        text = {
            Column {
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it.take(Diario.MAX_CATEGORIA) },
                    label = { Text(stringResource(R.string.diario_renombrar_categoria_campo)) },
                    isError = repetida,
                    supportingText = {
                        Text(
                            if (repetida) stringResource(R.string.diario_categoria_repetida)
                            else stringResource(R.string.diario_renombrar_categoria_ayuda)
                        )
                    },
                    singleLine = true,
                    shape = Formas.campo,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (valido && !guardando) onGuardar(limpio) }),
                    modifier = Modifier.fillMaxWidth()
                )
                if (puedeRestaurar) {
                    BotonTextoVivo(onClick = { onGuardar("") }, enabled = !guardando) {
                        Text(stringResource(R.string.diario_renombrar_categoria_restaurar), color = Oscuro.textoSecundario)
                    }
                }
            }
        },
        confirmButton = {
            BotonTextoVivo(onClick = { onGuardar(limpio) }, enabled = valido && !guardando) {
                Text(stringResource(R.string.diario_guardar_nombre), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            BotonTextoVivo(onClick = onCerrar) { Text(stringResource(R.string.diario_cancelar_nombre)) }
        }
    )
}
