package com.example.unsuspiro

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Oscuro
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

// Colores de las hojas (claras, como papel). Solo para esta pantalla: no tocan el tema de la app.
/** Fondo alrededor de la hoja; también va detrás de las barras del sistema (ver PantallaDiario). */
internal val FondoLibro = Color(0xFFEDECE6)
private val PapelHoja = Color.White
private val TintaHoja = Color(0xFF242424)
private val TintaSuave = Color(0xFF8A8A86)
private val BarraHerramientas = Color.White
private val LineaBarra = Color(0xFFE2E1DB)
/** Marco y manejadores del elemento seleccionado: visible sobre el papel blanco. */
private val ColorSeleccion = Color(0xFF3D7BF4)

/** Lado máximo (px) al cargar una imagen para la hoja. */
private const val LADO_IMAGEN_EN_HOJA = AlmacenDiario.LADO_MAX_PANTALLA

/** Tamaño visible de los manejadores (se tocan en [TOQUE_MANEJADOR]). */
private val MANEJADOR = 26.dp
private val TOQUE_MANEJADOR = 40.dp
/**
 * Margen alrededor de cada elemento: ahí van los manejadores, centrados en sus esquinas. Así
 * quedan dentro del área táctil del elemento (lo que sobresale de él no recibe toques).
 */
private val MARGEN_ELEMENTO = TOQUE_MANEJADOR / 2
/** Relleno interno de un cuadro de texto (entre su marco y las letras). */
private val RELLENO_TEXTO = 6.dp

/**
 * El diario por dentro: hojas blancas que se pasan hacia los lados (como un libro). Cada hoja es
 * un lienzo libre:
 * - tocar un lugar vacío crea ahí un cuadro de texto con el cursor listo;
 * - los cuadros de texto y las imágenes se arrastran con el dedo y se agrandan o achican
 *   pellizcando con dos dedos (o con el manejador de la esquina cuando están seleccionados);
 * - tocar un elemento lo selecciona; tocar fuera lo deselecciona (un texto vacío desaparece).
 *
 * Arriba: volver, título, Deshacer / Rehacer, agregar hoja y opciones. Abajo, compacta:
 * Galería y Plantillas; con un elemento seleccionado se cambia (~200 ms) por la barra de edición
 * de dos filas (ver [BarraEdicion]). Todo se guarda solo en este teléfono, poco después de cada
 * cambio. La barra inferior de la app no se muestra en Journaling.
 */
@Composable
internal fun PantallaLibroDiario(vm: DiarioViewModel, libro: EntradaDiario, hojas: List<PaginaDiario>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val foco = LocalFocusManager.current
    val pager = rememberPagerState { hojas.size }
    // Sonido de papel al cambiar de hoja (se puede apagar en ⋮); se libera al salir del libro.
    val sonidoHoja = rememberSonidoPasarHoja()
    var sonidoHojaActivo by remember { mutableStateOf(PreferenciaSonidoHoja.activo(context)) }
    LaunchedEffect(pager) {
        // Suena cuando la hoja a la vista cambia (al pasar la mitad del gesto, o con ‹ ›).
        snapshotFlow { pager.currentPage }.drop(1).collect { if (sonidoHojaActivo) sonidoHoja.sonar() }
    }
    // Hoja horizontal a la vista (ya asentada, no a mitad de pasar): la pantalla gira con el celular.
    GiroConSensor(activo = hojas.getOrNull(pager.settledPage)?.horizontal == true)
    var irAHoja by remember { mutableStateOf<Int?>(null) }
    var menuAbierto by remember { mutableStateOf(false) }
    var confirmarBorrarHoja by rememberSaveable { mutableStateOf(false) }
    var plantillasAbiertas by rememberSaveable { mutableStateOf(false) }
    // Desde "Mis plantillas": crear una, guardar la hoja actual como plantilla o renombrar una.
    var guardandoHoja by rememberSaveable { mutableStateOf(false) }
    var renombrando by remember { mutableStateOf<PlantillaHoja?>(null) }
    // Panel de Fondos y la foto de galería que se está copiando para usarla de fondo.
    var fondosAbiertos by rememberSaveable { mutableStateOf(false) }
    var importandoFondo by remember { mutableStateOf(false) }
    // Campo de la plantilla en edición (con la barra de dos filas); null = ninguno.
    var campoSel by remember { mutableStateOf<CampoActivo?>(null) }
    // Plantilla en modo ajuste (mover / cambiar tamaño): su hoja y su id; null = ninguna.
    var plantillaSel by remember { mutableStateOf<SelPlantilla?>(null) }
    // Cursor, letras elegidas y formato pendiente del texto que se escribe.
    val editor = remember { EditorTexto() }
    // Panel abierto desde la barra de edición (fuente, tamaño, color…).
    var panel by rememberSaveable { mutableStateOf(PanelEdicion.NINGUNO) }
    // Cada aumento pide el foco del texto seleccionado (pastilla "editar").
    var pedidoFoco by remember { mutableIntStateOf(0) }
    // "Cuadro de texto" (barra de edición): el próximo toque en la hoja crea un texto ahí.
    var insertandoTexto by remember { mutableStateOf(false) }
    // Modo Dibujar y sus herramientas; selector de Formas.
    var dibujando by rememberSaveable { mutableStateOf(false) }
    var punta by rememberSaveable { mutableStateOf(PuntaDibujo.LAPIZ) }
    var grosor by rememberSaveable { mutableIntStateOf(1) }
    var colorDibujo by rememberSaveable { mutableLongStateOf(COLORES_RAPIDOS.first()) }
    var borrador by rememberSaveable { mutableStateOf(false) }
    var paletaDibujo by rememberSaveable { mutableStateOf(false) }
    var formasAbiertas by rememberSaveable { mutableStateOf(false) }
    var stickersAbiertos by rememberSaveable { mutableStateOf(false) }
    // "Ideas para escribir": panel de abajo con preguntas según la emoción del diario.
    var ideasAbiertas by rememberSaveable { mutableStateOf(false) }
    // Modo "Máquina de escribir con lámpara": riel, carro, sonido y lámpara al escribir en la hoja.
    val maquinaHoja = rememberMaquinaEnHoja()
    var lamparaMaquina by rememberSaveable { mutableStateOf(PreferenciaMaquinaEscribir.lampara(context)) }
    var amplitudLuz by rememberSaveable { mutableFloatStateOf(PreferenciaMaquinaEscribir.amplitud(context)) }
    var intensidadLuz by rememberSaveable { mutableFloatStateOf(PreferenciaMaquinaEscribir.intensidad(context)) }
    // Esquina del área de las hojas en la ventana (la capa de la máquina se dibuja ahí).
    var origenHojas by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    // Marco de foto de una plantilla que se está llenando (hoja, clave) y su menú Cambiar / Quitar.
    var fotoCampo by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var opcionesFotoCampo by remember { mutableStateOf(false) }
    // Panel de grabar nota de voz abierto y la hoja que recibirá el audio.
    var grabandoAudio by rememberSaveable { mutableStateOf(false) }
    var hojaAudio by rememberSaveable { mutableIntStateOf(0) }
    // Tarjeta de música que se edita (hoja, id).
    var musicaEdit by remember { mutableStateOf<Pair<Int, String>?>(null) }
    // Tarjeta a la que se le elige portada (hoja, id).
    var portadaPara by remember { mutableStateOf<Pair<Int, String>?>(null) }
    // Estilo para las formas nuevas (el último elegido en el panel de Formas).
    var rellenoForma by rememberSaveable { mutableStateOf<Long?>(null) }
    var trazoForma by rememberSaveable { mutableLongStateOf(ElementoHoja.COLOR_INICIAL) }
    var grosorForma by rememberSaveable { mutableFloatStateOf(ElementoHoja.GROSOR_TRAZO_INICIAL) }
    // Paleta completa abierta desde Formas: "relleno" o "trazo".
    var paletaFormas by rememberSaveable { mutableStateOf<String?>(null) }
    val ajustesDibujo = AjustesDibujo(punta, grosor, colorDibujo, borrador)
    val teclado = LocalSoftwareKeyboardController.current
    val abrirEnlace = LocalUriHandler.current
    val avisos = remember { SnackbarHostState() }
    var importando by remember { mutableStateOf(false) }
    // Hoja a la que va la imagen elegida (la galería tarda: se pudo pasar de hoja mientras tanto).
    var hojaDestino by rememberSaveable { mutableIntStateOf(0) }
    // Elemento seleccionado: su hoja y su id (null = ninguno).
    var hojaSeleccion by rememberSaveable { mutableIntStateOf(-1) }
    var idSeleccion by rememberSaveable { mutableStateOf<String?>(null) }

    fun seleccionar(hoja: Int, id: String) {
        val anterior = idSeleccion
        if (anterior != null && anterior != id) vm.quitarSiVacio(hojaSeleccion, anterior)
        hojaSeleccion = hoja
        idSeleccion = id
        campoSel = null
        plantillaSel = null
    }
    /** Suelta la selección (y el campo de plantilla en edición) sin tocar el elemento. */
    fun soltar() {
        foco.clearFocus()
        panel = PanelEdicion.NINGUNO
        idSeleccion = null
        hojaSeleccion = -1
        campoSel = null
    }
    fun deseleccionar() {
        if (idSeleccion == null && campoSel != null) {
            soltar()
            return
        }
        val id = idSeleccion ?: return
        val hoja = hojaSeleccion
        soltar()
        vm.quitarSiVacio(hoja, id)
    }

    BackHandler { vm.cerrarLibro() }
    // Declarado después: con algo seleccionado, Atrás primero lo deselecciona.
    BackHandler(enabled = idSeleccion != null || campoSel != null) { deseleccionar() }
    // En modo Dibujar, Atrás sale del modo (como "Alejar").
    BackHandler(enabled = dibujando) { dibujando = false }
    // Al salir de Dibujar, los trazos se guardan ya (no se espera la pausa de guardado).
    LaunchedEffect(dibujando) { if (!dibujando) vm.guardarHojasYa() }
    // Ajustando una plantilla, Atrás termina el ajuste.
    BackHandler(enabled = plantillaSel != null) { plantillaSel = null }
    // Al pasar la app a segundo plano se guarda ya lo que estuviera pendiente.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        vm.guardarHojasYa()
        // Una nota de voz no sigue sonando con la app en segundo plano.
        ReproductorNotaVoz.pausar()
    }
    // Al cerrar el libro se calla y se suelta el reproductor.
    DisposableEffect(Unit) { onDispose { ReproductorNotaVoz.detener() } }
    // Al pasar de hoja, lo seleccionado en la anterior se suelta.
    LaunchedEffect(pager.currentPage) {
        if (idSeleccion != null && hojaSeleccion != pager.currentPage) deseleccionar()
        if (campoSel != null && campoSel?.hoja != pager.currentPage) soltar()
        if (plantillaSel?.hoja != pager.currentPage) plantillaSel = null
    }
    // La plantilla en ajuste puede desaparecer (Deshacer, Hoja en blanco): se termina el ajuste.
    val plantillaAjuste = plantillaSel?.let { sel -> vm.plantillaEn(sel.hoja, sel.id) }
    LaunchedEffect(plantillaSel != null && plantillaAjuste == null) {
        if (plantillaSel != null && plantillaAjuste == null) plantillaSel = null
    }
    // Lo seleccionado puede desaparecer (Deshacer, Rehacer): entonces se suelta.
    val seleccionado = vm.elemento(hojaSeleccion, idSeleccion)
    LaunchedEffect(seleccionado == null, idSeleccion) {
        if (idSeleccion != null && seleccionado == null) soltar()
    }
    // El campo de plantilla en edición, como cuadro de texto (para la barra y sus paneles).
    val campoActivo = campoSel?.let { vm.estiloCampo(it.hoja, it.id, it.base) }
    LaunchedEffect(campoSel != null && campoActivo == null) {
        // La plantilla se quitó (hoja en blanco, Deshacer): se suelta el campo.
        if (campoSel != null && campoActivo == null) campoSel = null
    }
    /** Lo que edita la barra de dos filas: el elemento seleccionado o el campo de plantilla. */
    val editable = seleccionado ?: campoActivo
    val hojaObjetivo = campoSel?.hoja ?: hojaSeleccion
    fun editarObjetivo(clave: String?, cambio: (ElementoHoja) -> ElementoHoja) {
        val c = campoSel
        if (c != null) {
            vm.editarEstiloCampo(c.hoja, c.id, c.base, clave, cambio)
        } else {
            idSeleccion?.let { vm.editarElemento(hojaSeleccion, it, clave, cambio) }
        }
    }
    /** El texto que edita la barra, como está guardado (null si lo elegido no es un texto). */
    fun textoObjetivo(): ElementoHoja? =
        campoSel?.let { vm.estiloCampo(it.hoja, it.id, it.base) }
            ?: vm.elemento(hojaSeleccion, idSeleccion)?.takeIf { it.tipo == TipoElemento.TEXTO }

    /**
     * Letras a las que va el formato de la barra: las elegidas en el texto con el foco; con el
     * cursor quieto, ninguna (a == b, el formato queda pendiente para lo que se escriba); si el
     * texto no tiene el foco, todas.
     */
    fun rangoFormato(el: ElementoHoja): Pair<Int, Int> {
        val n = el.texto.length
        if (editor.dueno != el.id) return 0 to n
        return editor.seleccion.min.coerceIn(0, n) to editor.seleccion.max.coerceIn(0, n)
    }

    /** Formato en el cursor: el pendiente o, si no hay, el de la letra anterior. */
    fun formatoCursor(el: ElementoHoja, a: Int): FormatoTramo =
        (if (editor.dueno == el.id) editor.pendiente else null)
            ?: if (a > 0) Diario.formatoEn(el.tramos, a - 1) else FormatoTramo()

    /** Aplica [cambio] a las letras elegidas o, con el cursor quieto, a lo que se escriba desde ahí. */
    fun cambiarFormato(el: ElementoHoja, clave: String?, cambio: (FormatoTramo) -> FormatoTramo) {
        val n = el.texto.length
        val (a, b) = rangoFormato(el)
        if (a < b) {
            editarObjetivo(clave) { it.copy(tramos = Diario.aplicarFormato(it.tramos, n, a, b, cambio)) }
        } else {
            val nuevo = cambio(formatoCursor(el, a))
            if (editor.dueno == el.id) editor.pendiente = nuevo else editor.prepararPara(el.id, nuevo)
        }
    }

    /** B, I, U, tachado o resaltado: se quita si todo lo elegido ya lo tiene; si no, se pone. */
    fun alternarRasgo(r: RasgoTexto) {
        val el = textoObjetivo() ?: return
        val (a, b) = rangoFormato(el)
        val activo = if (a < b) Diario.rasgoEnTodo(el, r, el.texto.length, a, b) else r.en(formatoCursor(el, a)) ?: r.en(el)
        cambiarFormato(el, null) { r.con(it, !activo) }
    }

    /** Lo que muestra la barra: el formato de las letras elegidas o del cursor (no el del cuadro). */
    fun vistaFormato(el: ElementoHoja): ElementoHoja {
        if (el.tipo != TipoElemento.TEXTO) return el
        val n = el.texto.length
        val (a, b) = rangoFormato(el)
        if (a < b) {
            return el.copy(
                negrita = Diario.rasgoEnTodo(el, RasgoTexto.NEGRITA, n, a, b),
                cursiva = Diario.rasgoEnTodo(el, RasgoTexto.CURSIVA, n, a, b),
                subrayado = Diario.rasgoEnTodo(el, RasgoTexto.SUBRAYADO, n, a, b),
                tachado = Diario.rasgoEnTodo(el, RasgoTexto.TACHADO, n, a, b),
                resaltado = Diario.rasgoEnTodo(el, RasgoTexto.RESALTADO, n, a, b),
                color = Diario.formatoEn(el.tramos, a).color ?: el.color
            )
        }
        val f = formatoCursor(el, a)
        return el.copy(
            negrita = f.negrita ?: el.negrita,
            cursiva = f.cursiva ?: el.cursiva,
            subrayado = f.subrayado ?: el.subrayado,
            tachado = f.tachado ?: el.tachado,
            resaltado = f.resaltado ?: el.resaltado,
            color = f.color ?: el.color
        )
    }
    val vista = editable?.let { vistaFormato(it) }

    // El último editable, para que la barra de edición se vea completa mientras se va.
    var ultimoSeleccionado by remember { mutableStateOf<ElementoHoja?>(null) }
    SideEffect { if (vista != null) ultimoSeleccionado = vista }

    /** Quita la plantilla en ajuste (con "Deshacer" en el aviso). */
    fun quitarPlantillaAjuste() {
        val (hoja, id, bloque) = plantillaSel ?: return
        plantillaSel = null
        if (bloque != null) {
            vm.quitarBloque(hoja, id, bloque)
            scope.launch {
                val r = avisos.showSnackbar(
                    context.getString(R.string.diario_pl_bloque_quitado),
                    actionLabel = context.getString(R.string.diario_deshacer),
                    duration = SnackbarDuration.Short
                )
                if (r == SnackbarResult.ActionPerformed) vm.deshacer()
            }
            return
        }
        vm.quitarPlantilla(hoja, id)
        scope.launch {
            val r = avisos.showSnackbar(
                context.getString(R.string.diario_pl_quitada),
                actionLabel = context.getString(R.string.diario_deshacer),
                duration = SnackbarDuration.Short
            )
            if (r == SnackbarResult.ActionPerformed) vm.deshacer()
        }
    }

    /** Mantener presionada una plantilla: suelta lo demás y la deja lista para moverla o achicarla. */
    fun ajustarPlantilla(hoja: Int, id: String) {
        if (idSeleccion != null || campoSel != null) deseleccionar() else foco.clearFocus()
        plantillaSel = SelPlantilla(hoja, id)
        Toast.makeText(context, R.string.diario_pl_ajustar_ayuda, Toast.LENGTH_SHORT).show()
    }

    /** Mantener presionado un bloque de una plantilla: lo deja listo para moverlo o quitarlo. */
    fun ajustarBloque(hoja: Int, id: String, bloque: String) {
        if (idSeleccion != null || campoSel != null) deseleccionar() else foco.clearFocus()
        plantillaSel = SelPlantilla(hoja, id, bloque)
        Toast.makeText(context, R.string.diario_pl_bloque_ayuda, Toast.LENGTH_SHORT).show()
    }

    // Una hoja recién agregada: se pasa a ella cuando ya forma parte del libro.
    LaunchedEffect(irAHoja, hojas.size) {
        val destino = irAHoja ?: return@LaunchedEffect
        if (destino < hojas.size) {
            pager.animateScrollToPage(destino)
            irAHoja = null
        }
    }

    val avisar: (Int) -> Unit = { texto -> Toast.makeText(context, texto, Toast.LENGTH_SHORT).show() }
    /** Las imágenes por hoja tienen tope: false (y aviso) si la hoja [hoja] ya está llena. */
    fun caben(hoja: Int, el: ElementoHoja?): Boolean {
        if (el?.tipo != TipoElemento.IMAGEN) return true
        val llena = (hojas.getOrNull(hoja)?.imagenes?.size ?: 0) >= Diario.MAX_IMAGENES_POR_HOJA
        if (llena) {
            Toast.makeText(
                context, context.getString(R.string.diario_imagen_limite, Diario.MAX_IMAGENES_POR_HOJA), Toast.LENGTH_SHORT
            ).show()
        }
        return !llena
    }

    /** Activa o apaga el modo "Cuadro de texto"; al activarlo explica qué hacer. */
    fun alternarInsercionTexto() {
        insertandoTexto = !insertandoTexto
        if (insertandoTexto) avisar(R.string.diario_ed_cuadro_texto_ayuda)
    }

    /** Acciones de la barra sobre un campo de plantilla (renglones fijos de la hoja). */
    fun accionCampo(c: CampoActivo, a: AccionBarra) {
        val el = vm.estiloCampo(c.hoja, c.id, c.base) ?: return
        when (a) {
            AccionBarra.EDITAR -> {
                pedidoFoco++
                teclado?.show()
            }
            AccionBarra.FUENTE -> panel = PanelEdicion.FUENTE
            AccionBarra.TAMANO -> panel = if (panel == PanelEdicion.TAMANO) PanelEdicion.NINGUNO else PanelEdicion.TAMANO
            AccionBarra.COLOR -> panel = PanelEdicion.COLOR
            AccionBarra.NEGRITA -> alternarRasgo(RasgoTexto.NEGRITA)
            AccionBarra.CURSIVA -> alternarRasgo(RasgoTexto.CURSIVA)
            AccionBarra.SUBRAYADO -> alternarRasgo(RasgoTexto.SUBRAYADO)
            AccionBarra.TACHADO -> alternarRasgo(RasgoTexto.TACHADO)
            AccionBarra.RESALTADO -> alternarRasgo(RasgoTexto.RESALTADO)
            AccionBarra.ALINEACION -> editarObjetivo(null) { it.copy(alineacion = it.alineacion.siguiente()) }
            AccionBarra.VINETAS -> editarObjetivo(null) { it.copy(vinetas = !it.vinetas) }
            AccionBarra.ELIMINAR -> {
                // Borra lo escrito en el campo (los renglones de la plantilla quedan).
                vm.editarCampo(c.hoja, c.id, "")
                scope.launch {
                    val r = avisos.showSnackbar(
                        context.getString(R.string.diario_ed_eliminado),
                        actionLabel = context.getString(R.string.diario_deshacer),
                        duration = SnackbarDuration.Short
                    )
                    if (r == SnackbarResult.ActionPerformed) vm.deshacer()
                }
            }
            AccionBarra.COPIAR -> {
                vm.copiarTexto(el)
                avisar(R.string.diario_ed_copiado)
            }
            AccionBarra.PEGAR -> vm.portapapeles?.takeIf { it.tipo == TipoElemento.TEXTO }?.let { copiado ->
                val junto = if (el.texto.isBlank()) copiado.texto else el.texto.trimEnd() + " " + copiado.texto
                vm.editarCampo(c.hoja, c.id, junto)
            }
            AccionBarra.RECORTAR -> {
                vm.copiarTexto(el)
                vm.editarCampo(c.hoja, c.id, "")
                avisar(R.string.diario_ed_recortado)
            }
            AccionBarra.HORARIO -> vm.insertarHorarioCampo(c.hoja, c.id)
            AccionBarra.CUADRO_TEXTO -> alternarInsercionTexto()
            AccionBarra.GUARDAR_AHORA -> vm.guardarAhora { bien -> avisar(if (bien) R.string.diario_ed_guardado else R.string.diario_hojas_error) }
            AccionBarra.GUARDAR_PLANTILLA -> panel = PanelEdicion.PLANTILLA
            AccionBarra.IA -> panel = PanelEdicion.IA
            AccionBarra.CERRAR -> soltar()
            // Duplicar, enlace, mover, opacidad, bloquear y forma no aplican a un campo fijo.
            else -> Unit
        }
    }

    fun accion(a: AccionBarra) {
        campoSel?.let { c ->
            accionCampo(c, a)
            return
        }
        val hoja = hojaSeleccion
        val id = idSeleccion ?: return
        val el = vm.elemento(hoja, id) ?: return
        when (a) {
            AccionBarra.EDITAR -> {
                if (el.tipo == TipoElemento.MUSICA) {
                    if (!el.bloqueado) musicaEdit = hoja to id
                } else {
                    pedidoFoco++
                    teclado?.show()
                }
            }
            AccionBarra.MUSICA -> if (!el.bloqueado) musicaEdit = hoja to id
            AccionBarra.FUENTE -> panel = PanelEdicion.FUENTE
            AccionBarra.TAMANO -> panel = if (panel == PanelEdicion.TAMANO) PanelEdicion.NINGUNO else PanelEdicion.TAMANO
            AccionBarra.COLOR -> panel = PanelEdicion.COLOR
            // En los textos, solo a las letras elegidas (o a lo que se escriba desde el cursor).
            AccionBarra.NEGRITA -> alternarRasgo(RasgoTexto.NEGRITA)
            AccionBarra.CURSIVA -> alternarRasgo(RasgoTexto.CURSIVA)
            AccionBarra.SUBRAYADO -> alternarRasgo(RasgoTexto.SUBRAYADO)
            AccionBarra.TACHADO -> alternarRasgo(RasgoTexto.TACHADO)
            AccionBarra.RESALTADO -> alternarRasgo(RasgoTexto.RESALTADO)
            AccionBarra.ALINEACION -> vm.editarElemento(hoja, id) { it.copy(alineacion = it.alineacion.siguiente()) }
            AccionBarra.VINETAS -> vm.editarElemento(hoja, id) { it.copy(vinetas = !it.vinetas) }
            AccionBarra.ELIMINAR -> {
                soltar()
                vm.quitarElemento(hoja, id)
                scope.launch {
                    val r = avisos.showSnackbar(
                        context.getString(R.string.diario_ed_eliminado),
                        actionLabel = context.getString(R.string.diario_deshacer),
                        duration = SnackbarDuration.Short
                    )
                    if (r == SnackbarResult.ActionPerformed) vm.deshacer()
                }
            }
            AccionBarra.DUPLICAR -> if (caben(hoja, el)) {
                vm.duplicar(hoja, id) { nuevo ->
                    if (nuevo == null) avisar(R.string.diario_ed_error_copia) else if (pager.currentPage == hoja) seleccionar(hoja, nuevo)
                }
            }
            AccionBarra.COPIAR -> {
                vm.copiar(hoja, id)
                avisar(R.string.diario_ed_copiado)
            }
            AccionBarra.PEGAR -> if (caben(hoja, vm.portapapeles)) {
                vm.pegar(hoja) { nuevo ->
                    if (nuevo == null) avisar(R.string.diario_ed_error_copia) else if (pager.currentPage == hoja) seleccionar(hoja, nuevo)
                }
            }
            AccionBarra.RECORTAR -> {
                soltar()
                vm.recortar(hoja, id)
                avisar(R.string.diario_ed_recortado)
            }
            AccionBarra.HORARIO -> vm.insertarHorario(hoja, id)?.let { if (it != id) seleccionar(hoja, it) }
            AccionBarra.ENLACE -> panel = PanelEdicion.ENLACE
            AccionBarra.TRAER_AL_FRENTE -> vm.traerAlFrente(hoja, id)
            AccionBarra.ENVIAR_ATRAS -> vm.enviarAtras(hoja, id)
            AccionBarra.OPACIDAD -> panel = if (panel == PanelEdicion.OPACIDAD) PanelEdicion.NINGUNO else PanelEdicion.OPACIDAD
            AccionBarra.BLOQUEAR -> {
                if (!el.bloqueado) foco.clearFocus()
                vm.editarElemento(hoja, id) { it.copy(bloqueado = !it.bloqueado) }
            }
            AccionBarra.GUARDAR_AHORA -> vm.guardarAhora { bien -> avisar(if (bien) R.string.diario_ed_guardado else R.string.diario_hojas_error) }
            AccionBarra.GUARDAR_PLANTILLA -> panel = PanelEdicion.PLANTILLA
            AccionBarra.IA -> panel = PanelEdicion.IA
            AccionBarra.FORMA -> panel = PanelEdicion.FORMA
            AccionBarra.CUADRO_TEXTO -> alternarInsercionTexto()
            AccionBarra.EMOJI_STICKER -> {
                // El emoji elegido (o junto al cursor) sale del texto y queda como sticker libre.
                val sel = if (editor.dueno == id) editor.seleccion else TextRange(el.texto.length)
                val nuevo = vm.emojiASticker(hoja, id, sel.start, sel.end)
                if (nuevo == null) {
                    avisar(R.string.diario_ed_sin_emoji)
                } else {
                    foco.clearFocus()
                    seleccionar(hoja, nuevo)
                    avisar(R.string.diario_ed_emoji_listo)
                }
            }
            AccionBarra.CERRAR -> deseleccionar()
        }
    }
    // Micrófono: se pide solo al tocar "Audio" la primera vez. Sin permiso no se graba nada.
    val pedirMicrofono = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        if (concedido) {
            grabandoAudio = true
        } else {
            Toast.makeText(context, context.getString(R.string.diario_audio_sin_permiso), Toast.LENGTH_LONG).show()
        }
    }
    val elegirImagen = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            importando = true
            val destino = hojaDestino
            vm.agregarImagen(destino, uri) { id ->
                importando = false
                if (id == null) avisar(R.string.diario_imagen_error) else seleccionar(destino, id)
            }
        }
    }

    // Foto de la galería para un marco de una plantilla (Viajes).
    val elegirFotoCampo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val destino = fotoCampo
        if (uri != null && destino != null) {
            vm.fotoEnCampo(destino.first, destino.second, uri) { bien -> if (!bien) avisar(R.string.diario_imagen_error) }
        }
    }
    // Foto de la galería como portada de una tarjeta de música.
    val elegirPortada = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val destino = portadaPara
        portadaPara = null
        if (uri != null && destino != null) {
            vm.portadaMusica(destino.first, destino.second, uri) { bien -> if (!bien) avisar(R.string.diario_imagen_error) }
        }
    }

    // Foto de la galería como fondo de la hoja (se copia a la carpeta privada del diario).
    val elegirFondo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            importandoFondo = true
            vm.fondoDeGaleria(hojaDestino, uri) { bien ->
                importandoFondo = false
                if (!bien) avisar(R.string.diario_imagen_error)
            }
        }
    }

    val modoBarra = when {
        dibujando -> ModoBarra.DIBUJO
        plantillaAjuste != null -> ModoBarra.AJUSTE
        editable != null -> ModoBarra.EDICION
        else -> ModoBarra.HERRAMIENTAS
    }
    // Celular girado: el encabezado (título, deshacer, +, ⋮) se pliega para dejarle la altura a la
    // hoja; queda una pastilla arriba con "volver" y "mostrar". Al abrir el teclado se vuelve a
    // plegar. En vertical siempre se ve.
    val girado = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val tecladoAbierto = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var encabezadoAbierto by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(girado, tecladoAbierto) { if (!girado || tecladoAbierto) encabezadoAbierto = false }
    val encabezadoPlegado = girado && !encabezadoAbierto
    // Barras escondidas a pedido: la de herramientas y la de edición (dos filas) por separado.
    // Al dibujar o ajustar una plantilla, su barra aparece igual. Esconder la de edición no suelta
    // lo seleccionado ni quita el foco del texto; al soltar la selección vuelve a mostrarse para
    // la siguiente vez.
    var herramientasOcultas by rememberSaveable { mutableStateOf(false) }
    var edicionOculta by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(editable == null) { if (editable == null) edicionOculta = false }
    // El modo "Cuadro de texto" vive con la barra de edición: si se cierra, se apaga.
    LaunchedEffect(modoBarra) { if (modoBarra != ModoBarra.EDICION) insertandoTexto = false }
    val barraVisible = when (modoBarra) {
        ModoBarra.HERRAMIENTAS -> !herramientasOcultas
        ModoBarra.EDICION -> !edicionOculta
        else -> true
    }

    CompositionLocalProvider(LocalMaquinaEnHoja provides maquinaHoja) {
    Column(Modifier.fillMaxSize().background(FondoLibro)) {
        // ── Barra superior ──
        AnimatedVisibility(
            visible = !encabezadoPlegado,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = Espacios.xs)
        ) {
            IconButton(onClick = { vm.cerrarLibro() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.med_volver), tint = TintaHoja)
            }
            val estiloTitulo = libro.portada?.let { estiloDe(it.fuente) } ?: TextStyle(fontWeight = FontWeight.SemiBold)
            Text(
                // El título puede tener varios renglones en la portada; aquí va en uno solo.
                Diario.tituloEnUnaLinea(libro.titulo),
                style = estiloTitulo.copy(color = TintaHoja, fontSize = 19.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            IconButton(onClick = { vm.deshacer() }, enabled = vm.puedeDeshacer) {
                Icon(
                    Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.diario_deshacer),
                    tint = if (vm.puedeDeshacer) TintaHoja else LineaBarra
                )
            }
            IconButton(onClick = { vm.rehacer() }, enabled = vm.puedeRehacer) {
                Icon(
                    Icons.AutoMirrored.Rounded.Redo, contentDescription = stringResource(R.string.diario_rehacer),
                    tint = if (vm.puedeRehacer) TintaHoja else LineaBarra
                )
            }
            IconButton(onClick = {
                deseleccionar()
                val nueva = vm.agregarHoja(pager.currentPage)
                if (nueva == null) avisar(R.string.diario_limite_hojas) else irAHoja = nueva
            }) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.diario_agregar_hoja), tint = TintaHoja)
            }
            Box {
                IconButton(onClick = { menuAbierto = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.diario_opciones_hoja), tint = TintaHoja)
                }
                DropdownMenu(expanded = menuAbierto, onDismissRequest = { menuAbierto = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.diario_sonido_hoja)) },
                        trailingIcon = { Switch(checked = sonidoHojaActivo, onCheckedChange = null) },
                        onClick = {
                            sonidoHojaActivo = !sonidoHojaActivo
                            PreferenciaSonidoHoja.guardar(context, sonidoHojaActivo)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.diario_eliminar_hoja), color = Oscuro.error) },
                        onClick = {
                            menuAbierto = false
                            confirmarBorrarHoja = true
                        }
                    )
                }
            }
            if (girado) {
                // Girado: volver a plegarlo.
                IconButton(onClick = { encabezadoAbierto = false }) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = stringResource(R.string.diario_ocultar_encabezado), tint = TintaHoja)
                }
            }
        }
        } // AnimatedVisibility (encabezado)
        if (vm.errorHojas) {
            Text(
                stringResource(R.string.diario_hojas_error),
                color = Color(0xFFB3261E), fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Espacios.xl, vertical = Espacios.xs)
            )
        }

        // ── Hojas: se pasan hacia los lados ──
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .onGloballyPositioned { origenHojas = it.positionInRoot() }
        ) {
            HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                pageSpacing = 12.dp,
                // Dibujando, el dedo traza: la hoja no se pasa sola (se cambia con ‹ ›). Escribiendo
                // (teclado abierto) tampoco: elegir letras o mover el cursor no cambia de hoja.
                userScrollEnabled = !dibujando && !tecladoAbierto,
                modifier = Modifier.fillMaxSize()
            ) { i ->
                val hoja = hojas.getOrNull(i) ?: return@HorizontalPager
                // Pasar hoja: gira con perspectiva y sombra, siguiendo el dedo.
                Box(Modifier.fillMaxSize().efectoPasarHoja(pager, i).sinSaltoDeHoja()) {
                HojaLienzo(
                    hoja = hoja,
                    insertandoTexto = insertandoTexto && !dibujando,
                    seleccionado = if (hojaSeleccion == i) idSeleccion else null,
                    pedidoFoco = pedidoFoco,
                    archivoDe = vm::archivoImagen,
                    onTocarVacio = { lugar ->
                        if (insertandoTexto) {
                            // Modo "Cuadro de texto": un texto nuevo justo donde se tocó (aunque
                            // hubiera algo elegido), listo para escribir.
                            insertandoTexto = false
                            plantillaSel = null
                            vm.agregarTexto(i, lugar)?.let {
                                seleccionar(i, it)
                                pedidoFoco++
                                teclado?.show()
                            }
                        } else if (plantillaSel != null) {
                            plantillaSel = null
                        } else if (idSeleccion != null || campoSel != null) {
                            deseleccionar()
                        } else {
                            vm.agregarTexto(i, lugar)?.let { seleccionar(i, it) }
                        }
                    },
                    onSeleccionar = { id -> seleccionar(i, id) },
                    onCambiar = { id, clave, cambio -> vm.editarElemento(i, id, clave, cambio) },
                    onCampo = { e -> vm.editarCampo(i, e.id, e.valor, e.pendiente, e.cursor, e.base) },
                    editor = editor,
                    plantillaAjuste = plantillaSel?.takeIf { it.hoja == i },
                    onMantenerPlantilla = { id -> if (!dibujando) ajustarPlantilla(i, id) },
                    onAjustarPlantilla = { id, clave, cambio -> vm.ajustarPlantilla(i, id, clave, cambio) },
                    onMantenerBloque = { id, bloque -> if (!dibujando) ajustarBloque(i, id, bloque) },
                    onMoverBloque = { id, bloque, dx, dy -> vm.moverBloque(i, id, bloque, dx, dy) },
                    onQuitarBloque = { _, _ -> quitarPlantillaAjuste() },
                    onFotoCampo = { clave ->
                        if (!dibujando) {
                            val tiene = hoja.campos[clave]?.startsWith(Diario.PREFIJO_FOTO_CAMPO) == true
                            fotoCampo = i to clave
                            // Con foto: preguntar si cambiarla o quitarla. Sin foto: directo a la galería.
                            if (tiene) opcionesFotoCampo = true
                            else elegirFotoCampo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    },
                    campoActivo = campoSel?.takeIf { it.hoja == i }?.id,
                    onEnfocarCampo = { campo, base ->
                        // Escribir en la plantilla suelta lo seleccionado (sin quitarle el foco al
                        // renglón) y muestra la barra de dos filas para ese campo.
                        val id = idSeleccion
                        if (id != null) {
                            val hoja = hojaSeleccion
                            idSeleccion = null
                            hojaSeleccion = -1
                            vm.quitarSiVacio(hoja, id)
                        }
                        if (campoSel?.id != campo || campoSel?.hoja != i) panel = PanelEdicion.NINGUNO
                        campoSel = CampoActivo(i, campo, base)
                    },
                    dibujo = if (dibujando && i == pager.currentPage) ajustesDibujo else null,
                    // Dibujando, ninguna hoja (tampoco la vecina que asoma al borde) atiende otros toques.
                    soloDibujo = dibujando,
                    onTrazo = { t -> vm.agregarTrazo(i, t) },
                    onBorrarZona = { centros, radio, ancho, alto, pasada -> vm.borrarZona(i, centros, radio, ancho, alto, pasada) }
                )
                } // efectoPasarHoja
            }
            // Máquina de escribir sobre la hoja: riel, carro y lámpara siguiendo el cursor (no
            // recibe toques: todo sigue llegando a la hoja).
            CapaMaquinaEscribir(
                maquina = maquinaHoja,
                visible = tecladoAbierto && !dibujando,
                lampara = lamparaMaquina,
                amplitud = amplitudLuz,
                intensidad = intensidadLuz,
                origen = origenHojas,
                modifier = Modifier.matchParentSize()
            )
            // Paneles flotantes oscuros: tamaño (rueda) y opacidad. Tocar fuera los cierra.
            val flotante = panel == PanelEdicion.TAMANO || panel == PanelEdicion.OPACIDAD
            val objetivo = editable
            if (flotante && objetivo != null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures { panel = PanelEdicion.NINGUNO } }
                )
                if (panel == PanelEdicion.TAMANO) {
                    RuedaTamano(
                        actual = objetivo.tamano.roundToInt(),
                        onElegir = { t -> editarObjetivo("tamano") { it.copy(tamano = t.toFloat()) } },
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 72.dp, bottom = Espacios.s)
                    )
                } else {
                    PanelOpacidad(
                        valor = objetivo.opacidad,
                        onCambio = { o -> editarObjetivo("opacidad") { it.copy(opacidad = o) } },
                        onCerrar = { panel = PanelEdicion.NINGUNO },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = Espacios.s)
                    )
                }
            }
            if (encabezadoPlegado) {
                // Encabezado plegado: salir del libro o volver a mostrarlo, sin tapar la hoja.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 6.dp, top = 6.dp)
                        .shadow(3.dp, RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(14.dp))
                ) {
                    IconButton(onClick = { vm.cerrarLibro() }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.med_volver), tint = TintaHoja)
                    }
                    IconButton(onClick = { encabezadoAbierto = true }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.diario_mostrar_encabezado), tint = TintaHoja)
                    }
                }
            }
            if (modoBarra == ModoBarra.HERRAMIENTAS || modoBarra == ModoBarra.EDICION) {
                // Esconder o volver a mostrar la barra de abajo (más hoja a la vista, también sobre
                // el teclado). No es enfocable: tocarlo no le quita el foco al texto en curso.
                IconButton(
                    onClick = {
                        if (modoBarra == ModoBarra.EDICION) {
                            panel = PanelEdicion.NINGUNO
                            edicionOculta = !edicionOculta
                        } else {
                            herramientasOcultas = !herramientasOcultas
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 24.dp, bottom = Espacios.m)
                        .shadow(3.dp, RoundedCornerShape(14.dp))
                        .background(Color.White, RoundedCornerShape(14.dp))
                        .size(40.dp)
                ) {
                    val oculta = !barraVisible
                    Icon(
                        if (oculta) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(
                            when {
                                modoBarra == ModoBarra.EDICION && oculta -> R.string.diario_mostrar_edicion
                                modoBarra == ModoBarra.EDICION -> R.string.diario_ocultar_edicion
                                oculta -> R.string.diario_mostrar_herramientas
                                else -> R.string.diario_ocultar_herramientas
                            }
                        ),
                        tint = TintaHoja
                    )
                }
            }
            SnackbarHost(avisos, Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp))
            ContadorHojas(
                actual = pager.currentPage + 1,
                total = hojas.size,
                onAnterior = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                onSiguiente = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 24.dp, bottom = Espacios.m)
            )
        }

        // ── Abajo: herramientas, barra de edición (algo seleccionado) o barra de dibujo ──
        AnimatedVisibility(
            visible = barraVisible,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
        ) {
        Column {
        HorizontalDivider(color = LineaBarra)
        AnimatedContent(
            targetState = modoBarra,
            transitionSpec = {
                (fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 3 }) togetherWith
                    (fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 3 })
            },
            label = "barraHoja",
            modifier = Modifier.fillMaxWidth().background(BarraHerramientas)
        ) { modo ->
        val el = if (modo == ModoBarra.EDICION) vista ?: ultimoSeleccionado else null
        if (modo == ModoBarra.AJUSTE) {
            // Ajustando una plantilla: sus acciones van aquí, fuera de la hoja (no tapan la plantilla).
            Row(
                horizontalArrangement = Arrangement.spacedBy(Espacios.s, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                val conBloque = plantillaSel?.bloque != null
                Herramienta(
                    icono = Icons.Outlined.Delete,
                    texto = stringResource(if (conBloque) R.string.diario_pl_quitar_bloque else R.string.diario_pl_quitar),
                    onClick = { quitarPlantillaAjuste() }
                )
                if (conBloque) {
                    // Pasar del bloque a la plantilla entera (moverla o achicarla).
                    Herramienta(
                        icono = Icons.Rounded.OpenInFull,
                        texto = stringResource(R.string.diario_pl_toda),
                        onClick = { plantillaSel = plantillaSel?.copy(bloque = null) }
                    )
                }
                Herramienta(
                    icono = Icons.Rounded.Check,
                    texto = stringResource(R.string.diario_pl_listo),
                    onClick = { plantillaSel = null }
                )
            }
        } else if (modo == ModoBarra.DIBUJO) {
            BarraDibujo(
                ajustes = ajustesDibujo,
                onCambiar = { a ->
                    punta = a.punta
                    grosor = a.grosor
                    colorDibujo = a.color
                    borrador = a.borrador
                },
                onPaleta = { paletaDibujo = true },
                onAlejar = { dibujando = false }
            )
        } else if (el != null) {
            val deCampo = campoSel != null
            BarraEdicion(
                el = el,
                insertandoTexto = insertandoTexto,
                // En un campo de plantilla solo se pega texto.
                puedePegar = if (deCampo) vm.portapapeles?.tipo == TipoElemento.TEXTO else vm.portapapeles != null,
                onAccion = ::accion,
                deCampo = deCampo
            )
        } else {
        // Cinco herramientas compactas; en pantallas angostas la fila se desliza.
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            // Primera de la fila: ayuda para cuando no se sabe qué escribir. No tapa la hoja.
            Herramienta(
                icono = Icons.Outlined.Lightbulb,
                texto = stringResource(R.string.diario_ideas),
                onClick = {
                    // La selección se conserva: "Usar frase" escribe en el texto elegido.
                    teclado?.hide()
                    ideasAbiertas = true
                }
            )
            Herramienta(
                icono = Icons.Outlined.PhotoLibrary,
                texto = stringResource(R.string.diario_galeria),
                ocupado = importando,
                onClick = {
                    val hoja = hojas.getOrNull(pager.currentPage)
                    when {
                        hoja == null -> Unit
                        hoja.imagenes.size >= Diario.MAX_IMAGENES_POR_HOJA ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.diario_imagen_limite, Diario.MAX_IMAGENES_POR_HOJA),
                                Toast.LENGTH_SHORT
                            ).show()
                        else -> {
                            deseleccionar()
                            hojaDestino = pager.currentPage
                            // Selector de fotos del sistema: no pide permisos de almacenamiento.
                            elegirImagen.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    }
                }
            )
            Herramienta(
                icono = Icons.Outlined.Draw,
                texto = stringResource(R.string.diario_dibujar),
                onClick = {
                    deseleccionar()
                    // Sin foco ni teclado (sus manijas y la lupa van encima de la hoja), sin
                    // plantilla en ajuste ni modo "Cuadro de texto": el dedo solo dibuja.
                    soltar()
                    teclado?.hide()
                    plantillaSel = null
                    insertandoTexto = false
                    dibujando = true
                }
            )
            Herramienta(
                icono = Icons.Outlined.Category,
                texto = stringResource(R.string.diario_formas),
                onClick = {
                    deseleccionar()
                    formasAbiertas = true
                }
            )
            Herramienta(
                icono = Icons.Outlined.EmojiEmotions,
                texto = stringResource(R.string.diario_stickers),
                onClick = {
                    deseleccionar()
                    stickersAbiertos = true
                }
            )
            // Nota de voz: panel de grabación abajo; al guardar, queda como tarjeta en la hoja.
            Herramienta(
                icono = Icons.Outlined.Mic,
                texto = stringResource(R.string.diario_audio),
                onClick = {
                    val hoja = hojas.getOrNull(pager.currentPage)
                    when {
                        hoja == null -> Unit
                        hoja.audios.size >= Diario.MAX_AUDIOS_POR_HOJA ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.diario_audio_limite, Diario.MAX_AUDIOS_POR_HOJA),
                                Toast.LENGTH_SHORT
                            ).show()
                        else -> {
                            deseleccionar()
                            soltar()
                            teclado?.hide()
                            ReproductorNotaVoz.detener()
                            hojaAudio = pager.currentPage
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                grabandoAudio = true
                            } else {
                                pedirMicrofono.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    }
                }
            )
            Herramienta(
                icono = Icons.Outlined.LibraryMusic,
                texto = stringResource(R.string.diario_musica),
                onClick = {
                    deseleccionar()
                    val hoja = pager.currentPage
                    // Nace seleccionada y con su edición abierta para escribir la canción.
                    vm.agregarMusica(hoja)?.let {
                        seleccionar(hoja, it)
                        musicaEdit = hoja to it
                    }
                }
            )
            Herramienta(
                icono = Icons.Outlined.Description,
                texto = stringResource(R.string.diario_plantillas),
                onClick = {
                    deseleccionar()
                    plantillasAbiertas = true
                }
            )
            Herramienta(
                icono = Icons.Outlined.Wallpaper,
                texto = stringResource(R.string.diario_fondos),
                ocupado = importandoFondo,
                onClick = {
                    deseleccionar()
                    fondosAbiertos = true
                }
            )
        }
        } // Galería / Plantillas
        } // AnimatedContent
        } // Column (barra)
        } // AnimatedVisibility (barra)

        // Barra de la máquina de escribir, justo encima del teclado mientras se escribe en la hoja.
        AnimatedVisibility(
            visible = tecladoAbierto && !dibujando && maquinaHoja.dueno != null,
            enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut()
        ) {
            BarraLamparaMaquina(
                lampara = lamparaMaquina,
                onLampara = {
                    lamparaMaquina = !lamparaMaquina
                    PreferenciaMaquinaEscribir.guardarLampara(context, lamparaMaquina)
                },
                sonidoActivo = maquinaHoja.sonidoActivo,
                onSonido = {
                    maquinaHoja.sonidoActivo = !maquinaHoja.sonidoActivo
                    PreferenciaMaquinaEscribir.guardarSonido(context, maquinaHoja.sonidoActivo)
                },
                amplitud = amplitudLuz,
                onAmplitud = { amplitudLuz = it },
                intensidad = intensidadLuz,
                onIntensidad = { intensidadLuz = it },
                onSoltarAjuste = {
                    PreferenciaMaquinaEscribir.guardarAmplitud(context, amplitudLuz)
                    PreferenciaMaquinaEscribir.guardarIntensidad(context, intensidadLuz)
                },
                modifier = Modifier.background(FondoLibro)
            )
        }
    }
    } // CompositionLocalProvider (máquina de escribir)

    if (confirmarBorrarHoja) {
        AlertDialog(
            onDismissRequest = { confirmarBorrarHoja = false },
            title = { Text(stringResource(R.string.diario_eliminar_hoja_titulo)) },
            text = { Text(stringResource(R.string.diario_eliminar_hoja_mensaje)) },
            confirmButton = {
                BotonTextoVivo(onClick = {
                    confirmarBorrarHoja = false
                    soltar()
                    vm.eliminarHoja(pager.currentPage)
                }) { Text(stringResource(R.string.inicio_eliminar), color = Oscuro.error) }
            },
            dismissButton = {
                BotonTextoVivo(onClick = { confirmarBorrarHoja = false }) { Text(stringResource(R.string.inicio_cancelar)) }
            }
        )
    }
    // Panel de Formas: para insertar (desde la barra de la hoja) o para la forma seleccionada.
    val formaSel = seleccionado?.takeIf { it.tipo == TipoElemento.FORMA && !it.bloqueado }
    val editandoForma = panel == PanelEdicion.FORMA && formaSel != null
    val estiloForma = if (editandoForma && formaSel != null) {
        EstiloForma(formaSel.relleno, formaSel.color, formaSel.grosorTrazo)
    } else {
        EstiloForma(rellenoForma, trazoForma, grosorForma)
    }
    val aplicarEstiloForma: (EstiloForma, String) -> Unit = { e, clave ->
        // También queda como estilo de las próximas formas.
        rellenoForma = e.relleno
        trazoForma = e.trazo
        grosorForma = e.grosor
        if (editandoForma && formaSel != null) vm.cambiarEstiloForma(hojaSeleccion, formaSel.id, e, clave)
    }
    musicaEdit?.let { (h, id) ->
        val el = vm.elemento(h, id)
        if (el == null || el.tipo != TipoElemento.MUSICA) {
            LaunchedEffect(Unit) { musicaEdit = null }
        } else {
            key(h, id) {
                DialogoMusica(
                    inicial = el.musica ?: DatosMusica(),
                    tienePortada = el.imagen != null,
                    onGuardar = { datos ->
                        vm.editarMusica(h, id, datos)
                        musicaEdit = null
                    },
                    onElegirPortada = { datos ->
                        // Se guarda lo escrito antes de ir a la galería.
                        vm.editarMusica(h, id, datos)
                        musicaEdit = null
                        portadaPara = h to id
                        elegirPortada.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onQuitarPortada = { vm.quitarPortadaMusica(h, id) },
                    onCerrar = { musicaEdit = null }
                )
            }
        }
    }
    if (opcionesFotoCampo) {
        val destino = fotoCampo
        AlertDialog(
            onDismissRequest = { opcionesFotoCampo = false },
            title = { Text(stringResource(R.string.diario_pl_v_foto_titulo)) },
            confirmButton = {
                TextButton(onClick = {
                    opcionesFotoCampo = false
                    elegirFotoCampo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text(stringResource(R.string.diario_pl_v_cambiar_foto)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    opcionesFotoCampo = false
                    if (destino != null) vm.quitarFotoCampo(destino.first, destino.second)
                }) { Text(stringResource(R.string.diario_pl_v_quitar_foto), color = Color(0xFFB3261E)) }
            }
        )
    }
    if (ideasAbiertas) {
        HojaIdeas(
            // Con el personaje del tema elegido en Organizar (la emoción es la misma).
            animo = libro.animo?.enTema(vm.conjuntoAnimo),
            onUsar = { frase ->
                ideasAbiertas = false
                val hoja = pager.currentPage
                // Si hay un texto elegido en esta hoja, la frase va ahí; si no, en un cuadro nuevo.
                val enTexto = if (hojaSeleccion == hoja) idSeleccion else null
                vm.insertarIdea(hoja, enTexto, frase)?.let {
                    seleccionar(hoja, it)
                    // Listo para seguir escribiendo debajo de la frase.
                    pedidoFoco++
                    teclado?.show()
                }
            },
            onCerrar = { ideasAbiertas = false }
        )
    }
    if (grabandoAudio) {
        HojaGrabarAudio(
            nuevoArchivo = vm::archivoGrabacionNuevo,
            onGuardar = { archivo, duracion ->
                grabandoAudio = false
                val hoja = hojaAudio
                vm.agregarAudio(hoja, archivo, duracion) { id ->
                    if (id != null) {
                        seleccionar(hoja, id)
                    } else {
                        Toast.makeText(context, context.getString(R.string.diario_audio_error_guardar), Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onCerrar = { grabandoAudio = false }
        )
    }
    if (stickersAbiertos) {
        HojaStickers(
            onElegir = { s ->
                stickersAbiertos = false
                val hoja = pager.currentPage
                vm.agregarSticker(hoja, s)?.let { seleccionar(hoja, it) }
            },
            onCerrar = { stickersAbiertos = false }
        )
    }
    if (formasAbiertas || editandoForma) {
        HojaFormas(
            actual = if (editandoForma) formaSel?.forma else null,
            estilo = estiloForma,
            onElegir = { f ->
                if (editandoForma && formaSel != null) {
                    vm.cambiarFigura(hojaSeleccion, formaSel.id, f)
                } else {
                    formasAbiertas = false
                    val hoja = pager.currentPage
                    vm.agregarForma(hoja, f, estiloForma)?.let { seleccionar(hoja, it) }
                }
            },
            onEstilo = aplicarEstiloForma,
            onPaleta = { deRelleno -> paletaFormas = if (deRelleno) "relleno" else "trazo" },
            onCerrar = {
                formasAbiertas = false
                if (panel == PanelEdicion.FORMA) panel = PanelEdicion.NINGUNO
            }
        )
    }
    paletaFormas?.let { destino ->
        val datos = vm.datos
        val deRelleno = destino == "relleno"
        PanelColor(
            actual = if (deRelleno) estiloForma.relleno ?: 0xFFFFFFFF else estiloForma.trazo,
            guardados = datos?.coloresGuardados.orEmpty(),
            paletas = datos?.paletasVisibles ?: Diario.PALETAS_INICIALES,
            onElegir = { c ->
                aplicarEstiloForma(if (deRelleno) estiloForma.copy(relleno = c) else estiloForma.copy(trazo = c), destino)
            },
            onGuardar = { c -> vm.guardarColor(c) { bien -> if (!bien) avisar(R.string.diario_hojas_error) } },
            onCambiarPaleta = { p, j, c -> vm.cambiarColorPaleta(p, j, c) { bien -> if (!bien) avisar(R.string.diario_hojas_error) } },
            onCerrar = { paletaFormas = null }
        )
    }
    if (paletaDibujo) {
        val datos = vm.datos
        PanelColor(
            actual = colorDibujo,
            guardados = datos?.coloresGuardados.orEmpty(),
            paletas = datos?.paletasVisibles ?: Diario.PALETAS_INICIALES,
            onElegir = { c ->
                colorDibujo = c
                borrador = false
            },
            onGuardar = { c -> vm.guardarColor(c) { bien -> if (!bien) avisar(R.string.diario_hojas_error) } },
            onCambiarPaleta = { p, j, c -> vm.cambiarColorPaleta(p, j, c) { bien -> if (!bien) avisar(R.string.diario_hojas_error) } },
            onCerrar = { paletaDibujo = false }
        )
    }
    if (fondosAbiertos) {
        val actual = pager.currentPage
        PanelFondos(
            fondo = hojas.getOrNull(actual)?.fondo,
            archivoDe = vm::archivoImagen,
            importando = importandoFondo,
            onElegir = { t -> vm.ponerFondo(actual, t) },
            onGaleria = {
                hojaDestino = actual
                elegirFondo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onOpacidad = { o -> vm.opacidadFondo(actual, o) },
            onCerrar = { fondosAbiertos = false },
            onMono = { m -> vm.monoFondo(actual, m) }
        )
    }
    if (plantillasAbiertas) {
        CatalogoPlantillas(
            actual = hojas.getOrNull(pager.currentPage)?.plantillas?.lastOrNull()?.tipo,
            hojaHorizontal = hojas.getOrNull(pager.currentPage)?.horizontal == true,
            propias = vm.datos?.plantillas.orEmpty(),
            onNativa = { p, horizontal ->
                plantillasAbiertas = false
                foco.clearFocus()
                val hoy = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date())
                val actual = pager.currentPage
                if (horizontal != (hojas.getOrNull(actual)?.horizontal == true)) {
                    // Otra orientación: va en una hoja nueva; la hoja actual queda como estaba.
                    val nueva = vm.agregarHojaConPlantilla(actual, p, horizontal, hoy)
                    if (nueva == null) avisar(R.string.diario_limite_hojas) else irAHoja = nueva
                } else {
                    val puesta = vm.aplicarPlantillaNativa(actual, p, hoy)
                    if (p != null && puesta == null) {
                        Toast.makeText(
                            context, context.getString(R.string.diario_pl_limite, Diario.MAX_PLANTILLAS_HOJA), Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onPropia = { p ->
                plantillasAbiertas = false
                foco.clearFocus()
                if (p.hoja.horizontal != (hojas.getOrNull(pager.currentPage)?.horizontal == true)) {
                    // Guardada en otra orientación: en una hoja nueva.
                    val nueva = vm.aplicarPlantilla(p.id, pager.currentPage)
                    if (nueva == null) avisar(R.string.diario_limite_hojas) else irAHoja = nueva
                } else if (!vm.aplicarPropia(pager.currentPage, p.id)) {
                    Toast.makeText(
                        context, context.getString(R.string.diario_pl_limite, Diario.MAX_PLANTILLAS_HOJA), Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onPropiaHojaNueva = { p ->
                plantillasAbiertas = false
                val nueva = vm.aplicarPlantilla(p.id, pager.currentPage)
                if (nueva == null) avisar(R.string.diario_limite_hojas) else irAHoja = nueva
            },
            onRenombrarPropia = { p -> renombrando = p },
            onEliminarPropia = { p -> vm.eliminarPlantilla(p.id) { bien -> if (!bien) avisar(R.string.diario_hojas_error) } },
            onGuardarHoja = {
                plantillasAbiertas = false
                guardandoHoja = true
            },
            onCerrar = { plantillasAbiertas = false }
        )
    }
    if (guardandoHoja) {
        val hoja = pager.currentPage
        DialogoNombrePlantilla(
            onAceptar = { nombre ->
                guardandoHoja = false
                vm.guardarComoPlantilla(hoja, nombre) { bien ->
                    avisar(if (bien) R.string.diario_ed_plantilla_guardada else R.string.diario_hojas_error)
                }
            },
            onCerrar = { guardandoHoja = false }
        )
    }
    renombrando?.let { p ->
        DialogoNombrePlantilla(
            titulo = R.string.diario_pl_renombrar_titulo,
            inicial = p.nombre,
            conNota = false,
            onAceptar = { nombre ->
                renombrando = null
                vm.renombrarPlantilla(p.id, nombre) { bien -> if (!bien) avisar(R.string.diario_hojas_error) }
            },
            onCerrar = { renombrando = null }
        )
    }

    // Paneles de la barra de edición (con lo seleccionado).
    val sel = editable
    if (sel != null) {
        val hoja = hojaObjetivo
        when (panel) {
            PanelEdicion.FUENTE -> HojaElegirFuente(
                actual = sel.fuente,
                onElegir = { f ->
                    editarObjetivo(null) { it.copy(fuente = f) }
                    panel = PanelEdicion.NINGUNO
                },
                onCerrar = { panel = PanelEdicion.NINGUNO }
            )
            PanelEdicion.COLOR -> {
                val datos = vm.datos
                PanelColor(
                    actual = vista?.color ?: sel.color,
                    guardados = datos?.coloresGuardados.orEmpty(),
                    paletas = datos?.paletasVisibles ?: Diario.PALETAS_INICIALES,
                    onElegir = { c ->
                        val texto = textoObjetivo()
                        if (texto != null) cambiarFormato(texto, "color") { it.copy(color = c) }
                        else editarObjetivo("color") { it.copy(color = c) }
                    },
                    onGuardar = { c -> vm.guardarColor(c) { bien -> if (!bien) avisar(R.string.diario_hojas_error) } },
                    onCambiarPaleta = { p, j, c -> vm.cambiarColorPaleta(p, j, c) { bien -> if (!bien) avisar(R.string.diario_hojas_error) } },
                    onCerrar = { panel = PanelEdicion.NINGUNO }
                )
            }
            PanelEdicion.ENLACE -> DialogoEnlace(
                textoInicial = if (sel.tipo == TipoElemento.TEXTO) sel.texto.take(Diario.MAX_TITULO * 2) else "",
                urlInicial = sel.enlace.orEmpty(),
                conTexto = sel.tipo == TipoElemento.TEXTO,
                onAceptar = { texto, url -> vm.fijarEnlace(hoja, sel.id, texto, url) },
                onAbrir = sel.enlace?.let { url ->
                    {
                        try {
                            abrirEnlace.openUri(url)
                        } catch (_: Exception) { // ningún navegador instalado
                            avisar(R.string.diario_ed_enlace_no_abre)
                        }
                    }
                },
                onCerrar = { panel = PanelEdicion.NINGUNO }
            )
            PanelEdicion.PLANTILLA -> DialogoNombrePlantilla(
                onAceptar = { nombre ->
                    panel = PanelEdicion.NINGUNO
                    vm.guardarComoPlantilla(hoja, nombre) { bien ->
                        avisar(if (bien) R.string.diario_ed_plantilla_guardada else R.string.diario_hojas_error)
                    }
                },
                onCerrar = { panel = PanelEdicion.NINGUNO }
            )
            PanelEdicion.IA -> PanelIA(onCerrar = { panel = PanelEdicion.NINGUNO })
            else -> Unit
        }
    }
}

/** Ancho mínimo del marco de un texto (con su relleno): cabe el cursor y se puede tocar. */
private val ANCHO_MIN_TEXTO = 44.dp

// Capas de la hoja (zIndex), de abajo hacia arriba. Ver HojaLienzo.
private const val Z_FONDO = 0f
private const val Z_PLANTILLA = 1f
private const val Z_ELEMENTOS = 2f
private const val Z_TRAZOS = 3f
private const val Z_ELEGIDO = 4f
private const val Z_MARCO = 5f
/** Captura de toques del modo "Cuadro de texto" (encima de todo menos del modo Dibujar). */
private const val Z_INSERCION = 6f
private const val Z_DIBUJO = 7f

/** Plantilla en ajuste: su hoja, su id y el bloque elegido (null = la plantilla entera). */
private data class SelPlantilla(val hoja: Int, val id: String, val bloque: String? = null)

/**
 * Una hoja horizontal (16:9) es más ancha que la pantalla, para que se lea cómoda: mide este
 * múltiplo del ancho visible y se recorre con el dedo de lado a lado (al llegar al borde, el
 * gesto pasa de hoja).
 */
private const val ANCHO_HORIZONTAL = 1.8f

/**
 * Ancho con que se arma siempre una hoja horizontal (alto = 9/16 de esto). Después se agranda o
 * achica parejo al ancho que se ve, así se ve igual con el celular vertical o girado.
 */
private val ANCHO_BASE_HORIZONTAL = 640.dp

/**
 * Mientras se ve una hoja horizontal ([activo]), la pantalla sigue el giro del celular aunque la
 * rotación automática del sistema esté apagada; en una hoja vertical o al salir del libro vuelve
 * a lo de siempre (lo que diga el sistema). Solo afecta a Journaling. Durante el giro mismo
 * (la actividad se vuelve a crear) no se toca, para que la pantalla no rebote.
 */
@Composable
private fun GiroConSensor(activo: Boolean) {
    val actividad = LocalContext.current as? android.app.Activity
    DisposableEffect(actividad, activo) {
        if (activo) actividad?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        onDispose {
            if (activo && actividad?.isChangingConfigurations != true) {
                actividad?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}

/** Campo de plantilla en edición: su hoja, su id y su formato inicial (el de la plantilla). */
private data class CampoActivo(val hoja: Int, val id: String, val base: ElementoHoja)

/** Qué barra se ve abajo. */
private enum class ModoBarra { HERRAMIENTAS, EDICION, DIBUJO, AJUSTE }

/** Panel abierto desde la barra de edición. */
private enum class PanelEdicion { NINGUNO, FUENTE, TAMANO, COLOR, OPACIDAD, ENLACE, PLANTILLA, IA, FORMA }

/**
 * Una hoja como lienzo. Su alto queda fijo aunque se abra el teclado (las posiciones son
 * fracciones del alto: si la hoja se encogiera, todo se movería); con el teclado abierto la hoja
 * se desplaza hacia arriba y abajo para llegar al cuadro que se escribe.
 */
@Composable
private fun HojaLienzo(
    hoja: PaginaDiario,
    seleccionado: String?,
    pedidoFoco: Int,
    archivoDe: (String) -> File?,
    /** Toque en un lugar vacío; [LugarTextoNuevo] es donde nacería un cuadro de texto ahí. */
    onTocarVacio: (LugarTextoNuevo) -> Unit,
    /**
     * Modo "Cuadro de texto": todo toque en la hoja (también sobre la plantilla o sobre otro
     * elemento) va a [onTocarVacio] con su lugar, para crear ahí el cuadro nuevo.
     */
    insertandoTexto: Boolean = false,
    onSeleccionar: (String) -> Unit,
    onCambiar: (id: String, clave: String?, (ElementoHoja) -> ElementoHoja) -> Unit,
    onCampo: (EscrituraCampo) -> Unit,
    campoActivo: String?,
    onEnfocarCampo: (campo: String, base: ElementoHoja) -> Unit,
    editor: EditorTexto,
    /** Plantilla (y bloque) en modo ajuste en esta hoja (null = ninguna). */
    plantillaAjuste: SelPlantilla?,
    onMantenerPlantilla: (id: String) -> Unit,
    onAjustarPlantilla: (id: String, clave: String, (PlantillaEnHoja) -> PlantillaEnHoja) -> Unit,
    onMantenerBloque: (id: String, bloque: String) -> Unit,
    onMoverBloque: (id: String, bloque: String, dx: Float, dy: Float) -> Unit,
    onQuitarBloque: (id: String, bloque: String) -> Unit,
    /** Toque en un marco de foto de una plantilla: [clave] completa del campo. */
    onFotoCampo: (clave: String) -> Unit = {},

    /** No null = modo Dibujar en esta hoja. */
    dibujo: AjustesDibujo?,
    /**
     * Modo Dibujar activo (en esta u otra hoja): ni la plantilla, ni los elementos, ni la hoja
     * reciben toques; solo la capa de dibujo (si es esta hoja).
     */
    soloDibujo: Boolean = false,
    onTrazo: (TrazoHoja) -> Unit,
    onBorrarZona: (centros: List<Float>, radioPx: Float, anchoPx: Float, altoPx: Float, pasada: String) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // El mayor alto visto con este ancho (sin teclado): ese es el alto de la hoja.
        var altoVisto by remember(maxWidth) { mutableStateOf(0.dp) }
        val altoHoja = if (maxHeight > altoVisto) maxHeight else altoVisto
        SideEffect { altoVisto = altoHoja }

        // Toque en vacío (x, y en fracciones) → lugar del cuadro de texto que nacería ahí: con el
        // cursor justo en el toque, compacto y entero dentro de la hoja (ver Diario.lugarTextoNuevo).
        val densidad = LocalDensity.current
        val rellenoPx = with(densidad) { RELLENO_TEXTO.toPx() }
        val lineaPx = with(densidad) { (ElementoHoja.TAMANO_INICIAL * FACTOR_INTERLINEA).sp.toPx() }
        // Foto de un marco de plantilla (recordada: escribir en la plantilla no la vuelve a armar).
        val descFoto = stringResource(R.string.diario_pl_v_foto_desc)
        val fotoDeMarco = remember(archivoDe, descFoto) {
            val dibujar: @Composable (String, Dp, Modifier) -> Unit = { nombre, alto, m ->
                ImagenHoja(remember(nombre) { archivoDe(nombre) }, alto, descFoto, m)
            }
            dibujar
        }
        val tocarVacio by rememberUpdatedState<(Float, Float, Float, Float) -> Unit> { x, y, anchoPx, altoPx ->
            onTocarVacio(Diario.lugarTextoNuevo(x, y, anchoPx, altoPx, rellenoPx, lineaPx))
        }

        // Horizontal (16:9): se arma siempre en la misma medida base y se agranda o achica entera
        // (como una foto) al ancho que se ve. Así, al girar el celular, cajitas, textos, dibujos y
        // renglones quedan exactamente en el mismo lugar entre sí: nada se recorta ni se corre.
        // - Celular vertical: más ancha que la pantalla (se recorre de lado), sin pasar del alto.
        // - Celular girado: a todo el ancho; si es más alta que el lugar, se desplaza hacia abajo.
        val girado = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val tamano = if (hoja.horizontal) {
            val anchoVisible = if (girado) maxWidth else minOf(maxWidth * ANCHO_HORIZONTAL, altoHoja * (16f / 9f))
            Modifier.escalaPareja(
                anchoVisible / ANCHO_BASE_HORIZONTAL,
                with(densidad) { ANCHO_BASE_HORIZONTAL.roundToPx() },
                with(densidad) { (ANCHO_BASE_HORIZONTAL * (9f / 16f)).roundToPx() }
            )
        } else {
            Modifier.fillMaxWidth().height(altoHoja)
        }
        // Se recorre de lado solo si es más ancha que la pantalla (horizontal con el celular vertical).
        val deLado = hoja.horizontal && !girado
        // Dibujando, la hoja tampoco se desplaza hacia arriba y abajo (ni de lado).
        Box(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState(), enabled = dibujo == null)
                .then(if (deLado) Modifier.horizontalScroll(rememberScrollState(), enabled = dibujo == null) else Modifier)
        ) {
            BoxWithConstraints(
                Modifier
                    .then(tamano)
                    .shadow(2.dp, RoundedCornerShape(4.dp))
                    .background(PapelHoja, RoundedCornerShape(4.dp))
                    .clipToBounds()
                    // Dibujando: antes que nadie (pasada inicial, de la hoja hacia sus capas) se
                    // marcan los toques como tomados. Campos, casillas, bloques, elementos, el
                    // toque en la hoja, el desplazamiento y el paso de hoja los ignoran; la capa de
                    // dibujo no mira esa marca y traza igual, encima de la plantilla.
                    .then(if (soloDibujo) Modifier.pointerInput(Unit) { tomarTodoAntes() } else Modifier)
                    .pointerInput(Unit) {
                        detectTapGestures { p ->
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            tocarVacio(p.x / w, p.y / h, w, h)
                        }
                    }
            ) {
                val anchoPx = constraints.maxWidth.toFloat()
                val altoPx = constraints.maxHeight.toFloat()
                // Orden de las capas, fijo con zIndex (el toque también llega primero a la de más
                // arriba): fondo < plantillas < textos, fotos, formas y stickers < trazos <
                // elemento elegido < marco de ajuste < modo Dibujar. Así un cuadro de texto nunca
                // queda detrás de la plantilla ni del fondo, y el que se edita queda encima de todo.
                // Fondo de la hoja: debajo de todo (plantillas, textos, fotos, formas y dibujos).
                hoja.fondo?.let { CapaFondo(it, archivoDe, Modifier.matchParentSize().zIndex(Z_FONDO)) }
                // Plantillas con sus renglones y casillas (debajo de todo lo demás), cada una en su
                // lugar y tamaño: a hoja completa al elegirla; se ajusta manteniéndola presionada.
                hoja.plantillas.forEach { pl ->
                    key(pl.id) {
                        // Se arma a hoja completa y se achica entera (letras, renglones, cajas y lo
                        // escrito en la misma proporción): nada queda grande ni se encima.
                        CapaPlantilla(
                            plantilla = pl,
                            prefijo = pl.clave(""),
                            campos = hoja.campos,
                            estilos = hoja.estilos,
                            anchoPx = anchoPx,
                            altoPx = altoPx,
                            campoActivo = campoActivo,
                            pedidoFoco = pedidoFoco,
                            editor = editor,
                            onCampo = onCampo,
                            onEnfocar = onEnfocarCampo,
                            onMantener = { onMantenerPlantilla(pl.id) },
                            onMantenerBloque = { b -> onMantenerBloque(pl.id, b) },
                            bloqueElegido = plantillaAjuste?.takeIf { it.id == pl.id && dibujo == null }?.bloque,
                            onMoverBloque = { b, dx, dy -> onMoverBloque(pl.id, b, dx, dy) },
                            onQuitarBloque = { b -> onQuitarBloque(pl.id, b) },
                            onFoto = onFotoCampo,
                            fotoDe = fotoDeMarco,
                            // El toque llega en medidas de la plantilla sin achicar.
                            onTocarFondo = { o ->
                                tocarVacio(
                                    (pl.x * anchoPx + o.x * pl.escala) / anchoPx,
                                    (pl.y * altoPx + o.y * pl.escala) / altoPx,
                                    anchoPx, altoPx
                                )
                            },
                            modifier = Modifier
                                .zIndex(Z_PLANTILLA)
                                .offset { IntOffset((pl.x * anchoPx).roundToInt(), (pl.y * altoPx).roundToInt()) }
                                .escalaPareja(pl.escala, anchoPx.roundToInt(), altoPx.roundToInt())
                        )
                    }
                }
                if (hoja.plantillas.isEmpty() && hoja.elementos.isEmpty() && hoja.trazos.isEmpty() && seleccionado == null && dibujo == null) {
                    Text(
                        stringResource(R.string.diario_hoja_toca),
                        color = TintaSuave, fontSize = 15.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).padding(Espacios.xl)
                    )
                }
                hoja.elementos.forEach { el ->
                    key(el.id) {
                        ElementoEnHoja(
                            el = el,
                            seleccionado = el.id == seleccionado,
                            pedidoFoco = pedidoFoco,
                            anchoPx = anchoPx,
                            altoPx = altoPx,
                            editor = editor,
                            // Foto, portada de música o archivo de la nota de voz.
                            archivo = (el.imagen ?: el.audio)?.let(archivoDe),
                            onSeleccionar = { onSeleccionar(el.id) },
                            onCambiar = { clave, cambio -> onCambiar(el.id, clave, cambio) },
                            // El elegido (p. ej. el texto que se escribe) va encima de los demás
                            // elementos y de los trazos, para que nada lo tape mientras se edita.
                            modifier = Modifier.zIndex(if (el.id == seleccionado) Z_ELEGIDO else Z_ELEMENTOS)
                        )
                    }
                }
                // Los trazos van encima de los elementos (como dibujar sobre la página).
                CapaTrazos(hoja.trazos, Modifier.matchParentSize().zIndex(Z_TRAZOS))
                // Plantilla en ajuste: su marco va encima de todo para poder moverla y achicarla.
                // (Con un bloque elegido, su marco lo dibuja la plantilla.)
                val ajustando = hoja.plantillas.firstOrNull { it.id == plantillaAjuste?.id }
                if (ajustando != null && plantillaAjuste?.bloque == null && dibujo == null) {
                    // Contenedor sin gestos propios (el marco y su manejador reciben los toques).
                    Box(Modifier.matchParentSize().zIndex(Z_MARCO)) {
                        MarcoPlantilla(
                            pl = ajustando,
                            anchoPx = anchoPx,
                            altoPx = altoPx,
                            onAjustar = { clave, cambio -> onAjustarPlantilla(ajustando.id, clave, cambio) }
                        )
                    }
                }
                if (insertandoTexto && dibujo == null) {
                    // Capa transparente encima de la plantilla y de los elementos: el toque no lo
                    // toma ningún campo ni bloque, y el cuadro nace justo donde se tocó. Arrastrar
                    // sigue desplazando la hoja (solo se reconocen toques). Sin el modo, esta capa
                    // no existe y la plantilla se edita como siempre.
                    Box(
                        Modifier
                            .matchParentSize()
                            .zIndex(Z_INSERCION)
                            .pointerInput(Unit) {
                                detectTapGestures { p ->
                                    val w = size.width.toFloat()
                                    val h = size.height.toFloat()
                                    tocarVacio(p.x / w, p.y / h, w, h)
                                }
                            }
                    )
                }
                if (dibujo != null) {
                    CapaDibujo(
                        ajustes = dibujo,
                        trazos = hoja.trazos,
                        onTrazo = onTrazo,
                        onBorrar = onBorrarZona,
                        modifier = Modifier.matchParentSize().zIndex(Z_DIBUJO)
                    )
                }
            }
        }
    }
}

/**
 * Un cuadro de texto o una imagen en su lugar de la hoja.
 * - Sin seleccionar: tocar lo selecciona; arrastrar lo mueve; pellizcar cambia su tamaño.
 * - Seleccionado: marco azul, manejador de la esquina para el tamaño y, en los textos, el campo
 *   para escribir (se mueven con el manejador de arriba, porque arrastrar dentro del campo sirve
 *   para elegir texto). Quitarlo, copiarlo, etc. está en la barra de edición.
 * - Bloqueado: solo se selecciona (para desbloquearlo); no se mueve, ni cambia de tamaño, ni se
 *   escribe en él. Muestra un candado.
 */
@Composable
private fun ElementoEnHoja(
    el: ElementoHoja,
    seleccionado: Boolean,
    pedidoFoco: Int,
    anchoPx: Float,
    altoPx: Float,
    editor: EditorTexto,
    archivo: File?,
    onSeleccionar: () -> Unit,
    onCambiar: (clave: String?, (ElementoHoja) -> ElementoHoja) -> Unit,
    modifier: Modifier = Modifier
) {
    val densidad = LocalDensity.current
    val anchoDp = with(densidad) { (el.ancho * anchoPx).toDp() }
    val esTexto = el.tipo == TipoElemento.TEXTO
    val libre = !el.bloqueado
    val mover: (Float, Float) -> Unit = { dx, dy ->
        onCambiar("mover") { it.copy(x = it.x + dx / anchoPx, y = it.y + dy / altoPx) }
    }
    // Agrandar o achicar: las imágenes cambian de ancho; los textos, de ancho y de letra.
    val esForma = el.tipo == TipoElemento.FORMA
    // Formas: la esquina estira el ancho y el alto por separado.
    val estirar: (Float, Float) -> Unit = { dx, dy ->
        onCambiar("escalar") {
            val ancho = (it.ancho * anchoPx + dx).coerceAtLeast(anchoPx * 0.05f)
            val alto = (it.ancho * anchoPx * it.proporcion + dy).coerceAtLeast(8f)
            it.copy(ancho = ancho / anchoPx, proporcion = alto / ancho)
        }
    }
    val escalar: (Float) -> Unit = { f ->
        onCambiar("escalar") { if (esTexto) it.copy(ancho = it.ancho * f, tamano = it.tamano * f) else it.copy(ancho = it.ancho * f) }
    }
    // Stickers: también giran (con dos dedos o con su manejador).
    val esSticker = el.tipo == TipoElemento.STICKER
    val girar: (Float) -> Unit = { grados -> onCambiar("girar") { it.copy(giro = it.giro + grados) } }
    val accionSeleccionar = stringResource(R.string.diario_seleccionar)
    // Ancho actual durante el gesto del manejador (sin reiniciar el gesto en cada cambio).
    val anchoActualPx by rememberUpdatedState(el.ancho * anchoPx)
    // Textos: el marco se ajusta a lo escrito (con un mínimo cómodo para el cursor); [ElementoHoja.ancho]
    // es solo hasta dónde puede crecer antes de pasar al renglón siguiente. Ancho medido del cuadro,
    // para que el manejador de tamaño responda al marco que se ve y no al ancho máximo.
    var anchoTextoPx by remember { mutableFloatStateOf(0f) }
    val margenPx = with(densidad) { MARGEN_ELEMENTO.roundToPx() }

    // Caja externa con margen para los manejadores; el elemento va dentro, en su posición exacta.
    Box(
        modifier
            .offset { IntOffset((el.x * anchoPx).roundToInt() - margenPx, (el.y * altoPx).roundToInt() - margenPx) }
            .then(
                if (esTexto) Modifier.widthIn(max = anchoDp + MARGEN_ELEMENTO * 2)
                else Modifier.width(anchoDp + MARGEN_ELEMENTO * 2)
            )
    ) {
    Box(Modifier.padding(MARGEN_ELEMENTO).then(if (esTexto) Modifier else Modifier.fillMaxWidth())) {
        // Gestos sobre el elemento (en los textos seleccionados y libres, el campo de texto los recibe).
        val gestos = when {
            seleccionado && esTexto && libre -> Modifier
            !libre -> Modifier
                .pointerInput(anchoPx, altoPx) { detectTapGestures { onSeleccionar() } }
                .semantics { onClick(label = accionSeleccionar) { onSeleccionar(); true } }
            else -> Modifier
                .pointerInput(anchoPx, altoPx) { detectTapGestures { onSeleccionar() } }
                .pointerInput(anchoPx, altoPx) {
                    detectTransformGestures { _, pan, zoom, giro ->
                        mover(pan.x, pan.y)
                        if (zoom != 1f) escalar(zoom)
                        if (esSticker && giro != 0f) girar(giro)
                    }
                }
                .semantics { onClick(label = accionSeleccionar) { onSeleccionar(); true } }
        }
        val marco = if (seleccionado) Modifier.border(1.5.dp, ColorSeleccion, RoundedCornerShape(4.dp)) else Modifier
        // La opacidad es del contenido: el marco y los manejadores se siguen viendo.
        val transparencia = Modifier.alpha(el.opacidad)

        if (esTexto) {
            val estilo = estiloTextoDe(el)
            Box(
                Modifier
                    .widthIn(min = ANCHO_MIN_TEXTO)
                    .onSizeChanged { anchoTextoPx = it.width.toFloat() }
                    .then(marco)
                    .then(gestos)
                    .padding(RELLENO_TEXTO)
            ) {
                if (seleccionado && libre) {
                    val pedirFoco = remember { FocusRequester() }
                    LaunchedEffect(pedidoFoco) { pedirFoco.requestFocus() }
                    // Con el cursor y lo elegido (para dar formato solo a esas letras).
                    var valor by remember { mutableStateOf(TextFieldValue(el.texto, TextRange(el.texto.length))) }
                    if (valor.text != el.texto) {
                        valor = TextFieldValue(el.texto, TextRange(valor.selection.end.coerceAtMost(el.texto.length)))
                    }
                    var enfocado by remember { mutableStateOf(false) }
                    // Máquina de escribir: sonido por tecla y cursor para el riel y la lámpara.
                    val campoMaquina = rememberCampoMaquina(el.id)
                    val transformacionTexto = TransformacionTexto(el)
                    campoMaquina.Cursor(valor.selection.end, transformacionTexto, valor.text)
                    BasicTextField(
                        value = valor,
                        onValueChange = { nuevo ->
                            val cambio = nuevo.text != valor.text
                            valor = nuevo
                            if (cambio) {
                                campoMaquina.teclear()
                                // Lo escrito toma el formato pendiente o el de la letra anterior.
                                val pendiente = editor.tomarPendiente(el.id)
                                val cursor = nuevo.selection.end
                                onCambiar("texto") {
                                    it.copy(texto = nuevo.text, tramos = Diario.ajustarTramos(it.tramos, it.texto, nuevo.text, pendiente, cursor))
                                }
                            }
                            if (enfocado) editor.informar(el.id, nuevo.selection, cambio)
                        },
                        textStyle = estilo,
                        cursorBrush = SolidColor(Color(el.color)),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        visualTransformation = transformacionTexto,
                        onTextLayout = campoMaquina::alDisenar,
                        decorationBox = { campo ->
                            Box {
                                if (el.texto.isEmpty()) {
                                    Text(
                                        stringResource(R.string.diario_hoja_escribe),
                                        style = estilo.copy(color = TintaSuave, background = Color.Unspecified)
                                    )
                                }
                                campo()
                            }
                        },
                        modifier = Modifier
                            .then(transparencia)
                            .focusRequester(pedirFoco)
                            .onFocusChanged {
                                enfocado = it.isFocused
                                campoMaquina.alFoco(it.isFocused)
                                if (it.isFocused) editor.informar(el.id, valor.selection, false)
                            }
                            .then(campoMaquina.modifier)
                    )
                } else {
                    Text(
                        textoParaMostrar(el),
                        style = estilo,
                        modifier = transparencia
                    )
                }
            }
        } else if (esForma) {
            Box(Modifier.then(marco).then(gestos)) {
                FiguraHoja(el)
            }
        } else if (esSticker) {
            Box(Modifier.then(marco).then(gestos)) {
                StickerHoja(el)
            }
        } else if (el.tipo == TipoElemento.MUSICA) {
            Box(Modifier.then(marco).then(gestos)) {
                val descPortada = stringResource(R.string.diario_mu_portada_desc)
                // Recordada: al mover o escalar la tarjeta, su contenido no se vuelve a armar.
                val portada = remember(archivo, descPortada) {
                    archivo?.let { a ->
                        val dibujar: @Composable (Dp, Modifier) -> Unit = { alto, m -> ImagenHoja(a, alto, descPortada, m) }
                        dibujar
                    }
                }
                TarjetaMusica(el.musica ?: DatosMusica(), el.opacidad, anchoDp, portada)
            }
        } else if (el.tipo == TipoElemento.AUDIO) {
            // Nota de voz: arrastrarla la mueve, con dos dedos o con la esquina se agranda
            // (todo crece parejo con el ancho); su botón redondo reproduce o pausa.
            Box(Modifier.then(marco).then(gestos)) {
                val context = LocalContext.current
                TarjetaAudio(
                    el = el,
                    archivo = archivo,
                    ancho = anchoDp,
                    onError = {
                        Toast.makeText(context, context.getString(R.string.diario_audio_no_reproduce), Toast.LENGTH_SHORT).show()
                    },
                    modifier = transparencia
                )
            }
        } else {
            Box(Modifier.then(marco).then(gestos)) {
                ImagenHoja(
                    archivo = archivo,
                    alto = anchoDp * el.proporcion,
                    descripcion = stringResource(R.string.diario_imagen_desc_libre),
                    modifier = transparencia,
                    // Se lee del tamaño con que se ve (lado mayor en px), no a tamaño completo.
                    ladoMax = AlmacenDiario.ladoPedido(el.ancho * anchoPx * maxOf(1f, el.proporcion))
                )
            }
        }
    } // elemento

        if (el.bloqueado) {
            // Candado cerrado arriba a la derecha (bloqueado: sin manejadores).
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(22.dp)
                    .background(if (seleccionado) ColorSeleccion else TintaSuave, CircleShape)
            ) {
                Icon(
                    Icons.Rounded.Lock, contentDescription = stringResource(R.string.diario_ed_bloqueado),
                    tint = Color.White, modifier = Modifier.size(13.dp)
                )
            }
        }
        if (seleccionado && libre) {
            // Stickers: arrastrar este manejador de lado los gira (con dos dedos también).
            if (esSticker) {
                Manejador(
                    icono = Icons.Rounded.Refresh,
                    descripcion = stringResource(R.string.diario_st_girar),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .pointerInput(anchoPx, altoPx) {
                            detectDragGestures { cambio, arrastre ->
                                cambio.consume()
                                girar((arrastre.x - arrastre.y) * 0.6f)
                            }
                        }
                )
            }
            // Textos seleccionados: se mueven con este manejador (arriba a la izquierda).
            if (esTexto) {
                Manejador(
                    icono = Icons.Rounded.OpenWith,
                    descripcion = stringResource(R.string.diario_mover),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        // Un toque sin arrastrar no llega a la hoja (no deselecciona).
                        .pointerInput(Unit) { detectTapGestures { } }
                        .pointerInput(anchoPx, altoPx) {
                            detectDragGestures { cambio, arrastre ->
                                cambio.consume()
                                mover(arrastre.x, arrastre.y)
                            }
                        }
                )
            }
            // Esquina inferior derecha: arrastrar hacia afuera agranda, hacia adentro achica.
            Manejador(
                icono = Icons.Rounded.OpenInFull,
                descripcion = stringResource(R.string.diario_cambiar_tamano),
                girarIcono = true,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .pointerInput(anchoPx, altoPx) {
                        detectDragGestures { cambio, arrastre ->
                            cambio.consume()
                            if (esForma) {
                                estirar(arrastre.x, arrastre.y)
                            } else {
                                // Textos: según el marco que se ve (ajustado a lo escrito).
                                val actual = (if (esTexto && anchoTextoPx > 0f) anchoTextoPx else anchoActualPx).coerceAtLeast(1f)
                                escalar((actual + (arrastre.x + arrastre.y) / 2f) / actual)
                            }
                        }
                    }
            )
        }
    }
}

/**
 * Marco de una plantilla en modo ajuste, justo sobre ella: arrastrarla la mueve y el manejador de
 * la esquina de abajo cambia su tamaño (parejo, conserva la forma de la hoja). Quitar y Listo
 * están en la barra de abajo, así nada tapa el encabezado ni el contenido. Tocar fuera de ella
 * (en la hoja) termina el ajuste.
 */
@Composable
private fun MarcoPlantilla(
    pl: PlantillaEnHoja,
    anchoPx: Float,
    altoPx: Float,
    onAjustar: (clave: String, (PlantillaEnHoja) -> PlantillaEnHoja) -> Unit
) {
    val densidad = LocalDensity.current
    val ajustar by rememberUpdatedState(onAjustar)
    val izquierda = pl.x * anchoPx
    val arriba = pl.y * altoPx
    val anchoPl = pl.escala * anchoPx
    val altoPl = pl.escala * altoPx
    Box(
        Modifier
            .offset { IntOffset(izquierda.roundToInt(), arriba.roundToInt()) }
            .size(with(densidad) { anchoPl.toDp() }, with(densidad) { altoPl.toDp() })
            .background(ColorSeleccion.copy(alpha = 0.06f), RoundedCornerShape(4.dp))
            .border(2.dp, ColorSeleccion, RoundedCornerShape(4.dp))
            // Un toque dentro no llega a la hoja (no termina el ajuste ni crea un texto).
            .pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(anchoPx, altoPx) {
                detectDragGestures { cambio, arrastre ->
                    cambio.consume()
                    ajustar("mover") { it.copy(x = it.x + arrastre.x / anchoPx, y = it.y + arrastre.y / altoPx) }
                }
            }
    )
    // Manejador de tamaño: centrado en la esquina de abajo a la derecha, pero siempre entero
    // dentro de la hoja (a hoja completa la esquina queda en el borde y se cortaría).
    val radio = with(densidad) { (TOQUE_MANEJADOR / 2).toPx() }
    val cx = (izquierda + anchoPl).coerceIn(radio, (anchoPx - radio).coerceAtLeast(radio))
    val cy = (arriba + altoPl).coerceIn(radio, (altoPx - radio).coerceAtLeast(radio))
    Manejador(
        icono = Icons.Rounded.OpenInFull,
        descripcion = stringResource(R.string.diario_cambiar_tamano),
        girarIcono = true,
        modifier = Modifier
            .offset { IntOffset((cx - radio).roundToInt(), (cy - radio).roundToInt()) }
            .pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(anchoPx, altoPx) {
                detectDragGestures { cambio, arrastre ->
                    cambio.consume()
                    val delta = (arrastre.x / anchoPx + arrastre.y / altoPx) / 2f
                    ajustar("escalar") { it.copy(escala = it.escala + delta) }
                }
            }
    )
}

/** Botón redondo azul en una esquina del elemento seleccionado (se toca en [TOQUE_MANEJADOR]). */
@Composable
private fun Manejador(
    icono: ImageVector,
    descripcion: String,
    modifier: Modifier = Modifier,
    girarIcono: Boolean = false,
    onToque: (() -> Unit)? = null
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(TOQUE_MANEJADOR)
            .then(
                if (onToque != null) {
                    Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = descripcion, onClick = onToque)
                } else Modifier
            )
            .semantics { contentDescription = descripcion }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(MANEJADOR).shadow(2.dp, CircleShape).background(ColorSeleccion, CircleShape)
        ) {
            Icon(
                icono, contentDescription = null, tint = Color.White,
                modifier = Modifier.size(16.dp).then(if (girarIcono) Modifier.rotate(90f) else Modifier)
            )
        }
    }
}

/** Imagen guardada, del alto que le toca (así su lugar no salta mientras carga). */
@Composable
private fun ImagenHoja(
    archivo: File?,
    alto: Dp,
    descripcion: String,
    modifier: Modifier = Modifier,
    /**
     * Lado mayor (px) al leerla. Sin indicarlo, se calcula de su alto en pantalla (marcos de
     * plantilla, portadas), con margen para fotos apaisadas; tope [LADO_IMAGEN_EN_HOJA].
     */
    ladoMax: Int? = null
) {
    val lado = ladoMax ?: with(LocalDensity.current) { AlmacenDiario.ladoPedido(alto.toPx() * 1.5f) }
    // null = cargando; Result fallido = no se pudo leer (p. ej. se borró el archivo). Si ya está
    // en la caché aparece enseguida (al volver a la hoja o al girar, sin el círculo de carga), y
    // al cambiar de tamaño se sigue viendo la anterior hasta que llega la nueva.
    val imagen by produceState(
        initialValue = archivo?.let { AlmacenDiario.imagenEnCache(it, lado) }?.let { Result.success(it.asImageBitmap()) },
        archivo, lado
    ) {
        value = withContext(Dispatchers.IO) {
            val bmp = archivo?.let { AlmacenDiario.cargarImagen(it, lado) }
            if (bmp != null) Result.success(bmp.asImageBitmap()) else Result.failure(IllegalStateException())
        }
    }
    Box(modifier.fillMaxWidth().height(alto).clip(RoundedCornerShape(4.dp))) {
        val cargada = imagen?.getOrNull()
        if (cargada != null) {
            Image(
                bitmap = cargada,
                contentDescription = descripcion,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().background(FondoLibro)) {
                if (imagen == null) {
                    CircularProgressIndicator(color = TintaSuave, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                } else {
                    Text(stringResource(R.string.diario_imagen_no_disponible), color = TintaSuave, fontSize = 13.sp)
                }
            }
        }
    }
}

/** "1/3" con flechas para pasar de hoja, flotando sobre la esquina de la hoja. */
@Composable
private fun ContadorHojas(
    actual: Int,
    total: Int,
    onAnterior: () -> Unit,
    onSiguiente: () -> Unit,
    modifier: Modifier = Modifier
) {
    val descripcion = stringResource(R.string.diario_hoja_n, actual, total)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .shadow(3.dp, RoundedCornerShape(14.dp))
            .background(Color.White, RoundedCornerShape(14.dp))
    ) {
        IconButton(onClick = onAnterior, enabled = actual > 1, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Rounded.ChevronLeft, contentDescription = stringResource(R.string.diario_hoja_anterior),
                tint = if (actual > 1) TintaHoja else LineaBarra
            )
        }
        Text(
            "$actual/$total",
            color = TintaHoja, fontSize = 14.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.semantics { contentDescription = descripcion }
        )
        IconButton(onClick = onSiguiente, enabled = actual < total, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Rounded.ChevronRight, contentDescription = stringResource(R.string.diario_hoja_siguiente),
                tint = if (actual < total) TintaHoja else LineaBarra
            )
        }
    }
}

/** Botón de la barra de herramientas: ícono fino y nombre pequeño, en el espacio justo (48 dp). */
@Composable
private fun Herramienta(icono: ImageVector, texto: String, onClick: () -> Unit, ocupado: Boolean = false) {
    val fuente = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .widthIn(min = 58.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(fuente, ripple(), enabled = !ocupado, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp)
    ) {
        if (ocupado) {
            CircularProgressIndicator(color = TintaHoja, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        } else {
            Icon(icono, contentDescription = null, tint = TintaHoja, modifier = Modifier.size(22.dp))
        }
        Text(texto, color = TintaHoja, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1)
    }
}
