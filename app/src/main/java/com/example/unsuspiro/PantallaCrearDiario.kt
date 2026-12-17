package com.example.unsuspiro

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.TextFields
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Formas
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.Tipografia

/** Desplegable abierto debajo de los botones Color / Letra (solo uno a la vez). */
private const val PANEL_COLOR = "color"
private const val PANEL_LETRA = "letra"

/** Cuánto cambia cada acción del lector de pantalla (sin gestos). */
private const val PASO_GIRO = 5f
private const val PASO_ESCALA = 1.1f

/** Ancho de cada casilla de diseño en la fila deslizable. */
private val ANCHO_OPCION_ESTILO = 84.dp

/**
 * "Crear nuevo diario" (Journaling). La portada de arriba es el editor:
 * - tocarla abre un campo de texto sobre la misma pasta para escribir el nombre;
 * - arrastrar con un dedo mueve el título; con dos dedos se pellizca (tamaño) y se gira, todo a
 *   la vez y en tiempo real. No hay barras deslizantes: el título se ajusta solo con los dedos
 *   (y, para el lector de pantalla, con acciones propias de la portada).
 * Los gestos se reciben en toda la portada y no solo sobre las letras: así un título pequeño
 * también se puede pellizcar y girar. Los límites están en [PortadaDiario.limitada].
 * Debajo: emoción, diseño y dos botones desplegables (color y letra) que empiezan cerrados.
 *
 * Lo elegido vive en [DiarioViewModel.creador] (girar el teléfono no lo pierde). Solo usa piezas
 * de Journaling: no toca el tema global de la app. También sirve para cambiar la portada de un
 * diario ya creado ([CreadorDiario.id] distinto de 0).
 */
@Composable
internal fun PantallaCrearDiario(vm: DiarioViewModel, creador: CreadorDiario, categorias: List<CategoriaDiario>) {
    val context = LocalContext.current
    var confirmarSalida by rememberSaveable { mutableStateOf(false) }
    var editandoTitulo by rememberSaveable { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf<String?>(null) }
    val nuevo = creador.id == 0L
    // Portada del libro por defecto: mismo editor, sin ánimo ni carpeta; se guarda en el libro.
    val fijo = creador.esLibroFijo
    val portada = creador.portada
    val acento = LocalAcentoDiario.current

    val salir: () -> Unit = {
        if (vm.creadorConCambios()) confirmarSalida = true else vm.cerrarCreador()
    }
    BackHandler(onBack = salir)
    // Declarado después: mientras se escribe el nombre, Atrás solo termina de escribir.
    BackHandler(enabled = editandoTitulo) { editandoTitulo = false }

    // Con el teclado abierto la barra de la app queda detrás de él: no hace falta dejarle espacio,
    // y la portada se achica un poco para que el campo siga a la vista.
    val tecladoAbierto = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val altoPortada by animateDpAsState(if (tecladoAbierto) 190.dp else 250.dp, label = "altoPortada")
    val margenAbajo = if (tecladoAbierto) Espacios.s else LocalReservaBarra.current + Espacios.m

    val ejemplo = stringResource(if (fijo) R.string.libro_fijo_titulo_def else R.string.diario_crear_nombre_ejemplo)
    val sinNombre = creador.titulo.isBlank()
    val tituloVisible = creador.titulo.ifBlank { ejemplo }
    val descripcionVista = stringResource(R.string.diario_crear_vista_previa, tituloVisible)
    val accionEscribir = stringResource(R.string.diario_crear_escribir_nombre)
    val etiquetaCampo = stringResource(R.string.diario_crear_nombre)

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = Espacios.xl, vertical = Espacios.m)) {
            EncabezadoDiario(
                titulo = stringResource(if (nuevo) R.string.diario_crear_titulo else R.string.diario_personalizar_portada),
                onVolver = salir
            ) {
                if (editandoTitulo) {
                    Spacer(Modifier.width(Espacios.s))
                    BotonTextoVivo(onClick = { editandoTitulo = false }) {
                        Text(stringResource(R.string.diario_listo), color = acento, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // ── Portada: vista previa en vivo y editor del título ──
        // Cambia el título partiendo del estado actual (no del capturado: llegan varios eventos por cuadro).
        val ajustarTitulo: ((PortadaDiario) -> PortadaDiario) -> Unit = { cambio ->
            vm.creador?.let { c -> vm.editarCreador(c.copy(portada = cambio(c.portada))) }
        }
        val accionAgrandar = stringResource(R.string.diario_accion_agrandar)
        val accionAchicar = stringResource(R.string.diario_accion_achicar)
        val accionGirarIzq = stringResource(R.string.diario_accion_girar_izquierda)
        val accionGirarDer = stringResource(R.string.diario_accion_girar_derecha)
        val accionCentrar = stringResource(R.string.diario_restablecer_titulo)
        val gestos = if (editandoTitulo) {
            Modifier
        } else {
            Modifier
                // Toque simple: escribir el nombre. Si el dedo se arrastra o entra un segundo
                // dedo, el gesto de abajo lo toma y el toque se cancela (no se abre el teclado).
                .pointerInput(Unit) { detectTapGestures(onTap = { editandoTitulo = true }) }
                // 1 dedo mueve; 2 dedos pellizcan y giran (y también mueven), todo a la vez.
                .pointerInput(Unit) {
                    detectTransformGestures { _, mover, zoom, girar ->
                        ajustarTitulo { p ->
                            p.copy(
                                tituloX = p.tituloX + mover.x / size.width,
                                tituloY = p.tituloY + mover.y / size.height,
                                escala = p.escala * zoom,
                                giro = p.giro + girar
                            )
                        }
                    }
                }
                // Sin barras deslizantes, el lector de pantalla ajusta el título con acciones.
                .clearAndSetSemantics {
                    contentDescription = descripcionVista
                    role = Role.Button
                    onClick(label = accionEscribir) { editandoTitulo = true; true }
                    customActions = listOf(
                        CustomAccessibilityAction(accionAgrandar) { ajustarTitulo { it.copy(escala = it.escala * PASO_ESCALA) }; true },
                        CustomAccessibilityAction(accionAchicar) { ajustarTitulo { it.copy(escala = it.escala / PASO_ESCALA) }; true },
                        CustomAccessibilityAction(accionGirarIzq) { ajustarTitulo { it.copy(giro = it.giro - PASO_GIRO) }; true },
                        CustomAccessibilityAction(accionGirarDer) { ajustarTitulo { it.copy(giro = it.giro + PASO_GIRO) }; true },
                        CustomAccessibilityAction(accionCentrar) { ajustarTitulo { it.tituloInicial() }; true }
                    )
                }
        }
        // Campo que reemplaza al título sobre la pasta mientras se escribe el nombre.
        val campoTitulo: @Composable (TextStyle, Modifier) -> Unit = { estilo, lugar ->
            val foco = remember { FocusRequester() }
            LaunchedEffect(Unit) { foco.requestFocus() }
            BasicTextField(
                value = creador.titulo,
                onValueChange = { texto ->
                    // Enter = renglón nuevo (hasta Diario.MAX_LINEAS_TITULO); se cierra con "Listo".
                    vm.creador?.let { vm.editarCreador(it.copy(titulo = Diario.tituloAlEscribir(texto))) }
                },
                textStyle = estilo,
                // Varios renglones, con el mismo ancho y la misma letra que la portada guardada.
                singleLine = false,
                cursorBrush = SolidColor(estilo.color),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Default
                ),
                decorationBox = { campo ->
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                        if (creador.titulo.isEmpty()) {
                            Text(ejemplo, style = estilo.copy(color = estilo.color.copy(alpha = 0.45f)))
                        }
                        campo()
                    }
                },
                modifier = lugar
                    .focusRequester(foco)
                    .semantics { contentDescription = etiquetaCampo }
            )
        }
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
            PortadaPersonalizada(
                portada = portada,
                titulo = tituloVisible,
                animo = if (fijo) null else creador.animo?.enTema(vm.conjuntoAnimo),
                // Sin título, el libro por defecto muestra su nombre de siempre (no un ejemplo apagado).
                tituloApagado = sinNombre && !fijo,
                modifier = Modifier
                    .height(altoPortada)
                    .aspectRatio(PROPORCION_LIBRETA)
                    .then(gestos),
                editorTitulo = if (editandoTitulo) campoTitulo else null
            )
        }
        Text(
            stringResource(if (editandoTitulo) R.string.diario_crear_ayuda_escribiendo else R.string.diario_crear_ayuda_portada),
            color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Espacios.xl, vertical = Espacios.s)
        )
        // Solo si el título ya se movió, giró o cambió de tamaño: lo deja como al principio.
        if (!editandoTitulo && portada != portada.tituloInicial()) {
            BotonTextoVivo(
                onClick = { ajustarTitulo { it.tituloInicial() } },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(accionCentrar, color = acento, fontWeight = FontWeight.SemiBold)
            }
        }

        // ── Opciones ──
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacios.xl)
        ) {
            if (!fijo) {
                Seccion(stringResource(R.string.diario_crear_animo))
                // La fila del tipo de emociones elegido en Organizar (Clásicos, Mascota, Panda, Zorro o Koala).
                FilaAnimo(
                    elegido = creador.animo,
                    onElegir = { vm.editarCreador(creador.copy(animo = it)) },
                    conjunto = vm.conjuntoAnimo
                )
            }

            Seccion(stringResource(R.string.diario_crear_estilo))
            // 7 diseños: no caben a lo ancho, la fila se desliza de lado.
            Row(
                horizontalArrangement = Arrangement.spacedBy(Espacios.s),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                EstiloPortada.entries.forEach { e ->
                    OpcionEstilo(
                        estilo = e,
                        color = portada.color,
                        elegido = portada.estilo == e,
                        onClick = { vm.editarCreador(creador.copy(portada = portada.copy(estilo = e))) },
                        modifier = Modifier.width(ANCHO_OPCION_ESTILO)
                    )
                }
            }

            // Dos botones; cada uno abre o cierra su panel (abrir uno cierra el otro).
            Spacer(Modifier.height(Espacios.l))
            val alternar: (String) -> Unit = { p -> panel = if (panel == p) null else p }
            Row(horizontalArrangement = Arrangement.spacedBy(Espacios.s), modifier = Modifier.fillMaxWidth()) {
                BotonDesplegable(
                    icono = Icons.Rounded.Palette,
                    texto = stringResource(R.string.diario_boton_color),
                    abierto = panel == PANEL_COLOR,
                    onClick = { alternar(PANEL_COLOR) },
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        Modifier
                            .size(16.dp)
                            .background(Color(portada.color), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                    )
                }
                BotonDesplegable(
                    icono = Icons.Rounded.TextFields,
                    texto = stringResource(R.string.diario_boton_letra),
                    abierto = panel == PANEL_LETRA,
                    onClick = { alternar(PANEL_LETRA) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "Aa",
                        style = estiloDe(portada.fuente).copy(
                            color = Oscuro.texto,
                            fontSize = with(LocalDensity.current) { 15.dp.toSp() }
                        )
                    )
                }
            }

            Panel(visible = panel == PANEL_COLOR) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Espacios.m),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 2.dp)
                ) {
                    val paleta = Diario.PALETA_PORTADA
                    paleta.forEachIndexed { i, c ->
                        CirculoColor(
                            color = Color(c),
                            elegido = portada.color == c,
                            descripcion = stringResource(R.string.diario_color_n, i + 1, paleta.size),
                            onClick = {
                                vm.editarCreador(creador.copy(portada = portada.copy(color = c)))
                                panel = null // elegido el color, el panel se cierra
                            }
                        )
                    }
                }
            }

            Panel(visible = panel == PANEL_LETRA) {
                FuenteDiario.entries.chunked(3).forEach { fila ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Espacios.s),
                        modifier = Modifier.fillMaxWidth().padding(bottom = Espacios.s)
                    ) {
                        fila.forEach { f ->
                            OpcionFuente(
                                fuente = f,
                                elegida = portada.fuente == f,
                                onClick = {
                                    vm.editarCreador(creador.copy(portada = portada.copy(fuente = f)))
                                    panel = null
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            if (!fijo) {
                Seccion(stringResource(R.string.diario_crear_carpeta))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Espacios.s),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                ) {
                    categorias.forEach { c ->
                        ChipDiario(c.nombre, creador.categoria == c.id) { vm.editarCreador(creador.copy(categoria = c.id)) }
                    }
                }
                Spacer(Modifier.height(Espacios.s))
                Text(stringResource(R.string.diario_privado), color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta)
            } else {
                Spacer(Modifier.height(Espacios.l))
                Text(stringResource(R.string.libro_fijo_portada_nota), color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta)
            }
            Spacer(Modifier.height(Espacios.l))
        }

        // ── Botón fijo abajo: deja libre la barra de la app y el micrófono del asistente ──
        Column(
            Modifier
                .fillMaxWidth()
                .background(Oscuro.fondo)
                .padding(horizontal = Espacios.xl)
                .padding(top = Espacios.s, bottom = margenAbajo)
        ) {
            if (sinNombre && !editandoTitulo && !fijo) {
                Text(
                    stringResource(R.string.diario_crear_nombre_falta),
                    color = Oscuro.textoSecundario, fontSize = Tipografia.etiqueta, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = Espacios.xs)
                )
            }
            BotonVivo(
                onClick = {
                    editandoTitulo = false
                    vm.crearDiario { bien ->
                        Toast.makeText(
                            context,
                            when {
                                !bien -> R.string.diario_error_guardar
                                nuevo -> R.string.diario_creado
                                else -> R.string.diario_portada_guardada
                            },
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                enabled = (!sinNombre || fijo) && !vm.guardando,
                shape = Formas.boton,
                colors = ButtonDefaults.buttonColors(
                    containerColor = acento,
                    contentColor = Oscuro.sobreAcento,
                    disabledContainerColor = acento.copy(alpha = 0.28f),
                    disabledContentColor = Oscuro.sobreAcento.copy(alpha = 0.7f)
                ),
                elevation = null,
                contentPadding = PaddingValues(horizontal = Espacios.xl, vertical = Espacios.m),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) {
                Text(
                    stringResource(if (nuevo) R.string.diario_crear_boton else R.string.diario_guardar_portada),
                    fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
            }
        }
    }

    if (confirmarSalida) {
        AlertDialog(
            onDismissRequest = { confirmarSalida = false },
            title = { Text(stringResource(R.string.diario_descartar_titulo)) },
            text = { Text(stringResource(R.string.diario_descartar_mensaje)) },
            confirmButton = {
                BotonTextoVivo(onClick = {
                    confirmarSalida = false
                    vm.cerrarCreador()
                }) { Text(stringResource(R.string.diario_descartar), color = Oscuro.error) }
            },
            dismissButton = {
                BotonTextoVivo(onClick = { confirmarSalida = false }) { Text(stringResource(R.string.diario_seguir)) }
            }
        )
    }
}

/** Título de cada grupo de opciones. */
@Composable
private fun Seccion(texto: String) {
    Spacer(Modifier.height(Espacios.l))
    Text(texto, color = Oscuro.textoSecundario, fontSize = Tipografia.apoyo, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(Espacios.s))
}

/** Contenido de un botón desplegable: aparece y se oculta deslizándose. */
@Composable
private fun ColumnScope.Panel(visible: Boolean, contenido: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Column(Modifier.fillMaxWidth().padding(top = Espacios.m), content = contenido)
    }
}

/** Botón que abre o cierra un panel: ícono, nombre, [muestra] de lo elegido y flechita que gira. */
@Composable
private fun BotonDesplegable(
    icono: ImageVector,
    texto: String,
    abierto: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    muestra: (@Composable () -> Unit)? = null
) {
    val fuente = remember { MutableInteractionSource() }
    val acento = LocalAcentoDiario.current
    val giroFlecha by animateFloatAsState(if (abierto) 180f else 0f, label = "giroFlecha")
    val estado = stringResource(if (abierto) R.string.diario_desplegado else R.string.diario_plegado)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .hundirAlPresionar(fuente)
            .clip(Formas.campo)
            .background(if (abierto) acento.copy(alpha = 0.16f).compositeOver(Oscuro.tarjeta) else Oscuro.tarjeta)
            .border(if (abierto) 1.5.dp else 1.dp, if (abierto) acento else Oscuro.borde, Formas.campo)
            .clickable(fuente, ripple(), role = Role.Button, onClick = onClick)
            .semantics { stateDescription = estado }
            .padding(horizontal = 6.dp, vertical = Espacios.s)
    ) {
        Icon(icono, contentDescription = null, tint = acento, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(4.dp))
        TextoAjustable(
            texto, Oscuro.texto, 13f,
            modifier = Modifier.weight(1f, fill = false),
            fontWeight = FontWeight.SemiBold, tamañoMin = 9f
        )
        if (muestra != null) {
            Spacer(Modifier.width(4.dp))
            Box(Modifier.clearAndSetSemantics {}) { muestra() }
        }
        Icon(
            Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = Oscuro.textoSecundario,
            modifier = Modifier.size(20.dp).rotate(giroFlecha)
        )
    }
}

/** Casilla de un diseño: la pasta en miniatura con el color elegido y su nombre debajo. */
@Composable
private fun OpcionEstilo(
    estilo: EstiloPortada,
    color: Long,
    elegido: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fuente = remember { MutableInteractionSource() }
    val acento = LocalAcentoDiario.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .hundirAlPresionar(fuente)
            .clip(Formas.campo)
            .background(if (elegido) acento.copy(alpha = 0.16f).compositeOver(Oscuro.tarjeta) else Oscuro.tarjeta)
            .border(if (elegido) 2.dp else 1.dp, if (elegido) acento else Oscuro.borde, Formas.campo)
            .clickable(fuente, ripple(), role = Role.Button, onClick = onClick)
            .semantics { selected = elegido }
            .padding(Espacios.s)
    ) {
        MiniaturaEstilo(estilo, color, Modifier.fillMaxWidth(0.8f).aspectRatio(PROPORCION_LIBRETA))
        Spacer(Modifier.height(Espacios.xs))
        TextoAjustable(
            stringResource(estilo.texto),
            if (elegido) acento else Oscuro.textoSecundario, 12f,
            modifier = Modifier.fillMaxWidth(),
            fontWeight = if (elegido) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center, maxLines = 2, tamañoMin = 8f
        )
    }
}

/** Círculo de la paleta: se ve de 40 dp y se toca en 48 dp; el elegido lleva anillo y ✓. */
@Composable
private fun CirculoColor(color: Color, elegido: Boolean, descripcion: String, onClick: () -> Unit) {
    val fuente = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .hundirAlPresionar(fuente)
            .clip(CircleShape)
            .clickable(fuente, ripple(), role = Role.RadioButton, onClick = onClick)
            .semantics {
                contentDescription = descripcion
                selected = elegido
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .background(color, CircleShape)
                .border(
                    if (elegido) 3.dp else 1.dp,
                    if (elegido) LocalAcentoDiario.current else Color.White.copy(alpha = 0.25f),
                    CircleShape
                )
        ) {
            if (elegido) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = tintaSobre(color), modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** Casilla de una letra: "Aa" escrito con ella y su nombre. */
@Composable
private fun OpcionFuente(fuente: FuenteDiario, elegida: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaccion = remember { MutableInteractionSource() }
    val acento = LocalAcentoDiario.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .hundirAlPresionar(interaccion)
            .clip(Formas.campo)
            .background(if (elegida) acento.copy(alpha = 0.16f).compositeOver(Oscuro.tarjeta) else Oscuro.tarjeta)
            .border(if (elegida) 2.dp else 1.dp, if (elegida) acento else Oscuro.borde, Formas.campo)
            .clickable(interaccion, ripple(), role = Role.Button, onClick = onClick)
            .semantics { selected = elegida }
            .padding(vertical = Espacios.s, horizontal = 4.dp)
    ) {
        // "Aa" es solo muestra: el lector de pantalla lee el nombre.
        Text(
            "Aa",
            style = estiloDe(fuente).copy(
                color = if (elegida) acento else Oscuro.texto,
                fontSize = with(LocalDensity.current) { 24.dp.toSp() }
            ),
            modifier = Modifier.clearAndSetSemantics {}
        )
        TextoAjustable(
            stringResource(fuente.texto),
            if (elegida) acento else Oscuro.textoSecundario, 12f,
            modifier = Modifier.fillMaxWidth(),
            fontWeight = if (elegida) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center, tamañoMin = 8f
        )
    }
}
