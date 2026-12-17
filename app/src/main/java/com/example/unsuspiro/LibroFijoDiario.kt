package com.example.unsuspiro

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.Tipografia
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

// Libro por defecto de Journaling: aparece siempre junto a "Nuevo diario". Se puede cambiar el
// título y toda la portada (como en los demás diarios), pero NO es un diario más (no está en DatosDiario.entradas):
// no tiene "Eliminar", no sale en Organizar y sus 6 páginas son fijas (no se pueden quitar ni
// reemplazar); solo se llenan, marcan o colorean. Se guarda en el archivo local del diario de la
// cuenta (DatosDiario.libroFijo).

// ════════════════════════ Modelo (sin Android) ════════════════════════

enum class PaginaFija(val id: String, @StringRes val titulo: Int) {
    MEJOR_DIA("mejor_dia", R.string.libro_fijo_mejor_dia),
    DESCANSO("descanso", R.string.libro_fijo_descanso),
    CALIFICAR("calificar", R.string.libro_fijo_calificar),
    ANSIEDAD("ansiedad", R.string.libro_fijo_ansiedad),
    TIBURON("tiburon", R.string.libro_fijo_tiburon),
    LECTURA("lectura", R.string.libro_fijo_lectura)
}

enum class TipoLectura(val id: String, @StringRes val texto: Int) {
    LIBRO("libro", R.string.libro_fijo_tipo_libro),
    SERIE("serie", R.string.libro_fijo_tipo_serie),
    PELICULA("pelicula", R.string.libro_fijo_tipo_pelicula);

    companion object {
        fun deId(id: String?): TipoLectura = entries.firstOrNull { it.id == id } ?: LIBRO
    }
}

enum class EstadoLectura(val id: String, @StringRes val texto: Int) {
    PENDIENTE("pendiente", R.string.libro_fijo_estado_pendiente),
    EN_CURSO("en_curso", R.string.libro_fijo_estado_en_curso),
    TERMINADO("terminado", R.string.libro_fijo_estado_terminado);

    companion object {
        fun deId(id: String?): EstadoLectura = entries.firstOrNull { it.id == id } ?: PENDIENTE
    }
}

/** Un libro, serie o película de la página "Lectura o series/películas". */
data class ItemLectura(
    val id: Long,
    val tipo: TipoLectura,
    val titulo: String,
    /** Capítulos leídos / episodios vistos. */
    val avance: Int = 0,
    /** Total de capítulos/episodios; 0 = sin total (p. ej. una película). */
    val total: Int = 0,
    val estado: EstadoLectura = EstadoLectura.PENDIENTE,
    /** 0 = sin calificar; 1..5 estrellas. */
    val estrellas: Int = 0
) {
    /**
     * Suma [delta] al avance (sin bajar de 0 ni pasar del total). Llegar al total lo marca
     * terminado; avanzar desde pendiente lo pone en curso; bajar de un terminado lo vuelve en curso.
     */
    fun avanzar(delta: Int): ItemLectura {
        val tope = if (total > 0) total else LibroFijo.MAX_CAPITULOS
        val nuevo = (avance + delta).coerceIn(0, tope)
        val estado = when {
            total > 0 && nuevo >= total -> EstadoLectura.TERMINADO
            nuevo > 0 -> EstadoLectura.EN_CURSO
            estado == EstadoLectura.TERMINADO -> EstadoLectura.EN_CURSO
            else -> estado
        }
        return copy(avance = nuevo, estado = estado)
    }

    /** Pendiente → En curso → Terminado → Pendiente. Terminado con total completa el avance. */
    fun siguienteEstado(): ItemLectura {
        val sig = EstadoLectura.entries[(estado.ordinal + 1) % EstadoLectura.entries.size]
        return copy(estado = sig, avance = if (sig == EstadoLectura.TERMINADO && total > 0) total else avance)
    }

    fun limitado(): ItemLectura = copy(
        titulo = titulo.take(LibroFijo.MAX_TITULO_LECTURA),
        total = total.coerceIn(0, LibroFijo.MAX_CAPITULOS),
        avance = avance.coerceIn(0, if (total > 0) total.coerceAtMost(LibroFijo.MAX_CAPITULOS) else LibroFijo.MAX_CAPITULOS),
        estrellas = estrellas.coerceIn(0, 5)
    )
}

data class LibroFijo(
    /** Título de la portada; vacío = el de la app ("Mi libro de seguimiento"). */
    val titulo: String = "",
    /**
     * Portada completa, como la de los demás diarios: diseño, color, letra y dónde va el título
     * (posición, giro y tamaño). Se edita con el mismo personalizador ([PantallaCrearDiario]).
     */
    val portada: PortadaDiario = PORTADA_INICIAL,
    /** "Lo mejor del día": fecha "aaaa-MM-dd" → texto. */
    val mejores: Map<String, String> = emptyMap(),
    /** "Registro de descanso": fecha → 24 dígitos (hora 0..23), '0' = sin marcar, '1'..'3' = tipo. */
    val descanso: Map<String, String> = emptyMap(),
    /** Calificar, ansiedad y tiburón: id del registro → (fecha → nivel 1..5). */
    val registros: Map<String, Map<String, Int>> = emptyMap(),
    val lecturas: List<ItemLectura> = emptyList()
) {
    fun mejor(fecha: String): String = mejores[fecha].orEmpty()

    fun conMejor(fecha: String, texto: String): LibroFijo {
        val t = texto.replace("\n", " ").take(MAX_MEJOR)
        return copy(mejores = if (t.isEmpty()) mejores - fecha else mejores + (fecha to t))
    }

    /** Las 24 horas del día [fecha] ('0' = sin marcar). */
    fun horas(fecha: String): String = descanso[fecha] ?: HORAS_VACIAS

    fun horaDescanso(fecha: String, hora: Int): Int = horas(fecha)[hora] - '0'

    fun conHora(fecha: String, hora: Int, tipo: Int): LibroFijo {
        if (hora !in 0..23) return this
        val nuevas = StringBuilder(horas(fecha)).apply { setCharAt(hora, '0' + tipo.coerceIn(0, MAX_TIPO_DESCANSO)) }.toString()
        return copy(descanso = if (nuevas == HORAS_VACIAS) descanso - fecha else descanso + (fecha to nuevas))
    }

    /** Horas marcadas (de cualquier tipo) del día. */
    fun horasMarcadas(fecha: String): Int = horas(fecha).count { it != '0' }

    fun nivel(registro: String, fecha: String): Int = registros[registro]?.get(fecha) ?: 0

    /** [nivel] 0 = borrar ese día. */
    fun conNivel(registro: String, fecha: String, nivel: Int): LibroFijo {
        val actual = registros[registro].orEmpty()
        val nuevo = if (nivel <= 0) actual - fecha else actual + (fecha to nivel.coerceAtMost(MAX_NIVEL))
        return copy(registros = registros + (registro to nuevo))
    }

    fun agregarLectura(item: ItemLectura): LibroFijo {
        if (item.titulo.isBlank()) return this
        val id = maxOf(item.id, (lecturas.maxOfOrNull { it.id } ?: Long.MIN_VALUE) + 1)
        return copy(lecturas = (lecturas + item.copy(id = id, titulo = item.titulo.trim()).limitado()).takeLast(MAX_LECTURAS))
    }

    fun cambiarLectura(id: Long, cambio: (ItemLectura) -> ItemLectura): LibroFijo =
        copy(lecturas = lecturas.map { if (it.id == id) cambio(it).limitado() else it })

    /** Quita una fila que la persona escribió (la página sigue ahí: no es borrar la plantilla). */
    fun quitarLectura(id: Long): LibroFijo = copy(lecturas = lecturas.filterNot { it.id == id })

    fun limitado(): LibroFijo = copy(
        titulo = Diario.tituloAlEscribir(titulo),
        portada = portada.limitada(),
        mejores = mejores.filterKeys(::esFecha).mapValues { it.value.take(MAX_MEJOR) }.filterValues { it.isNotEmpty() },
        descanso = descanso.filter { (k, v) -> esFecha(k) && v.length == 24 && v.all { it in '0'..('0' + MAX_TIPO_DESCANSO) } && v != HORAS_VACIAS },
        registros = registros.filterKeys { it in REGISTROS }.mapValues { (_, m) ->
            m.filter { (k, v) -> esFecha(k) && v in 1..MAX_NIVEL }
        },
        lecturas = lecturas.map { it.limitado() }.filter { it.titulo.isNotBlank() }.distinctBy { it.id }.takeLast(MAX_LECTURAS)
    )

    companion object {
        val COLOR_INICIAL: Long = Diario.PALETA_PORTADA.first()
        /** Tapa dura azul noche, con el título como en los demás diarios. */
        val PORTADA_INICIAL = PortadaDiario(estilo = EstiloPortada.TAPA_DURA, color = COLOR_INICIAL)
        const val MAX_MEJOR = 200
        const val MAX_NIVEL = 5
        const val MAX_TIPO_DESCANSO = 3
        const val MAX_LECTURAS = 500
        const val MAX_TITULO_LECTURA = 100
        const val MAX_CAPITULOS = 9_999
        const val REG_CALIFICAR = "calificar"
        const val REG_ANSIEDAD = "ansiedad"
        const val REG_TIBURON = "tiburon"
        val REGISTROS = setOf(REG_CALIFICAR, REG_ANSIEDAD, REG_TIBURON)
        val HORAS_VACIAS = "0".repeat(24)

        /** [mes0] de 0 (enero) a 11. */
        fun fecha(anio: Int, mes0: Int, dia: Int): String =
            String.format(Locale.US, "%04d-%02d-%02d", anio, mes0 + 1, dia)

        private val PATRON_FECHA = Regex("""\d{4}-\d{2}-\d{2}""")
        fun esFecha(s: String): Boolean = PATRON_FECHA.matches(s)

        fun aJson(l: LibroFijo): JSONObject = JSONObject()
            .put("titulo", l.titulo)
            .put("portada", Diario.portadaAJson(l.portada))
            .put("mejores", JSONObject().apply { l.mejores.forEach { (k, v) -> put(k, v) } })
            .put("descanso", JSONObject().apply { l.descanso.forEach { (k, v) -> put(k, v) } })
            .put("registros", JSONObject().apply {
                l.registros.forEach { (r, m) -> put(r, JSONObject().apply { m.forEach { (k, v) -> put(k, v) } }) }
            })
            .put("lecturas", JSONArray().apply {
                l.lecturas.forEach {
                    put(
                        JSONObject().put("id", it.id).put("tipo", it.tipo.id).put("titulo", it.titulo)
                            .put("avance", it.avance).put("total", it.total)
                            .put("estado", it.estado.id).put("estrellas", it.estrellas)
                    )
                }
            })

        /** Los diarios anteriores no lo traen (= libro nuevo, sin llenar). */
        fun leer(o: JSONObject?): LibroFijo {
            if (o == null) return LibroFijo()
            fun textos(x: JSONObject?): Map<String, String> =
                x?.keys()?.asSequence()?.associateWith { x.optString(it) }.orEmpty()
            val registros = o.optJSONObject("registros")?.let { r ->
                r.keys().asSequence().associateWith { k ->
                    val m = r.optJSONObject(k)
                    m?.keys()?.asSequence()?.associateWith { m.optInt(it) }.orEmpty()
                }
            }.orEmpty()
            val lecturas = o.optJSONArray("lecturas")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val x = a.optJSONObject(i) ?: return@mapNotNull null
                    ItemLectura(
                        id = x.optLong("id"),
                        tipo = TipoLectura.deId(x.optString("tipo")),
                        titulo = x.optString("titulo"),
                        avance = x.optInt("avance"),
                        total = x.optInt("total"),
                        estado = EstadoLectura.deId(x.optString("estado")),
                        estrellas = x.optInt("estrellas")
                    )
                }
            }.orEmpty()
            return LibroFijo(
                titulo = o.optString("titulo"),
                portada = o.optJSONObject("portada")?.let { Diario.leerPortada(it, EstiloPortada.TAPA_DURA) }
                    // Antes de poder elegir el diseño solo se guardaba el color.
                    ?: PORTADA_INICIAL.copy(color = o.optLong("color", COLOR_INICIAL)),
                mejores = textos(o.optJSONObject("mejores")),
                descanso = textos(o.optJSONObject("descanso")),
                registros = registros,
                lecturas = lecturas
            ).limitado()
        }

        /**
         * Al importar una copia: lo de este teléfono manda (título, color y cada día ya llenado);
         * de la copia se suman los días y las lecturas que aquí no hay.
         */
        fun combinar(actual: LibroFijo, copia: LibroFijo): LibroFijo {
            val sinTocar = actual.titulo.isEmpty() && actual.portada == PORTADA_INICIAL
            return actual.copy(
                titulo = if (sinTocar) copia.titulo else actual.titulo,
                portada = if (sinTocar) copia.portada else actual.portada,
                mejores = copia.mejores + actual.mejores,
                descanso = copia.descanso + actual.descanso,
                registros = (copia.registros.keys + actual.registros.keys).associateWith { k ->
                    copia.registros[k].orEmpty() + actual.registros[k].orEmpty()
                },
                lecturas = (actual.lecturas + copia.lecturas.filter { c -> actual.lecturas.none { it.id == c.id } })
                    .takeLast(MAX_LECTURAS)
            )
        }
    }
}

// ════════════════════════ Portada en la cuadrícula ════════════════════════

/**
 * El libro por defecto en la cuadrícula, junto a "Nuevo diario". Sin corazón ni "Eliminar": su
 * flechita solo tiene "Personalizar portada" (el mismo editor de los demás diarios: diseño, color,
 * letra, título y su posición). El candado avisa que no se puede borrar.
 */
@Composable
internal fun TarjetaLibroFijo(libro: LibroFijo, onAbrir: () -> Unit, onEditarPortada: () -> Unit) {
    val fuente = remember { MutableInteractionSource() }
    var menu by remember { mutableStateOf(false) }
    val titulo = libro.titulo.ifBlank { stringResource(R.string.libro_fijo_titulo_def) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .hundirAlPresionar(fuente)
            .clickable(fuente, indication = null, role = Role.Button, onClick = onAbrir)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(PROPORCION_LIBRETA)) {
            PortadaPersonalizada(
                libro.portada, titulo, null, Modifier.fillMaxSize(), mostrarAnimo = false
            )
            val avisoFijo = stringResource(R.string.libro_fijo_no_se_borra)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = Espacios.m, top = Espacios.s)
                    .size(30.dp)
                    .background(Color.White.copy(alpha = 0.85f), CircleShape)
                    .semantics { contentDescription = avisoFijo }
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color(0xFF1B1B1D), modifier = Modifier.size(18.dp))
            }
            Box(Modifier.align(Alignment.BottomEnd)) {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(32.dp).background(Color.White.copy(alpha = 0.85f), CircleShape)
                    ) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.diario_opciones),
                            tint = Color(0xFF1B1B1D), modifier = Modifier.size(22.dp)
                        )
                    }
                }
                // Solo editar la portada: este libro no se elimina.
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.diario_personalizar_portada), fontSize = Tipografia.cuerpo) },
                        onClick = {
                            menu = false
                            onEditarPortada()
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(Espacios.s))
        Text(
            stringResource(R.string.libro_fijo_subtitulo, PaginaFija.entries.size),
            color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

// ════════════════════════ El libro por dentro ════════════════════════

/** Papel y tinta de las páginas (claras, como las hojas de los demás libros). */
internal val TintaFija = Color(0xFF2B2A33)
internal val LineaFija = Color(0xFFCFCBC0)

@Composable
internal fun PantallaLibroFijo(vm: DiarioViewModel, onVolver: () -> Unit) {
    BackHandler(onBack = onVolver)
    val app = LocalContext.current.applicationContext
    // Mientras está abierto manda este estado; se guarda poco después de cada cambio y al salir.
    var libro by remember { mutableStateOf(vm.libroFijoActual) }
    val avisar: (Boolean) -> Unit = { bien ->
        if (!bien) Toast.makeText(app, R.string.diario_error_guardar, Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(libro) {
        delay(600)
        if (libro != vm.libroFijoActual) vm.guardarLibroFijo(libro, avisar)
    }
    val ultimo by rememberUpdatedState(libro)
    DisposableEffect(Unit) {
        onDispose { if (ultimo != vm.libroFijoActual) vm.guardarLibroFijo(ultimo, avisar) }
    }
    val cambiar: ((LibroFijo) -> LibroFijo) -> Unit = { f -> libro = f(libro) }
    val paginas = PaginaFija.entries
    // Se pasa de hoja deslizando, como un cuaderno (el estado sobrevive a girar el teléfono).
    val pager = rememberPagerState { paginas.size }
    val alcance = rememberCoroutineScope()
    val pestanas = rememberScrollState()
    // Con el teclado abierto no se pasa de hoja (para no saltar mientras se escribe).
    val tecladoAbierto = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Column(Modifier.fillMaxSize().padding(top = Espacios.m)) {
        Box(Modifier.padding(horizontal = Espacios.xl)) {
            EncabezadoDiario(libro.titulo.ifBlank { stringResource(R.string.libro_fijo_titulo_def) }.let(Diario::tituloEnUnaLinea), onVolver)
        }
        Spacer(Modifier.height(Espacios.m))
        // Índice de páginas (fijas, sin "agregar" ni "quitar"): marca la hoja abierta y, al
        // tocarlo, pasa a esa hoja. Para ir a la siguiente o la anterior se desliza la hoja.
        Row(
            Modifier.horizontalScroll(pestanas).padding(horizontal = Espacios.xl),
            horizontalArrangement = Arrangement.spacedBy(Espacios.s)
        ) {
            paginas.forEachIndexed { i, p ->
                OpcionJournal(stringResource(p.titulo), i == pager.currentPage) {
                    alcance.launch { pager.animateScrollToPage(i) }
                }
            }
        }
        Spacer(Modifier.height(Espacios.xs))
        Text(
            stringResource(R.string.libro_fijo_pagina_de, pager.currentPage + 1, paginas.size) +
                " · " + stringResource(R.string.libro_fijo_desliza),
            color = Oscuro.textoApagado, fontSize = Tipografia.etiqueta, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = Espacios.xs)
        )
        // Las hojas: se pasan deslizando, con el mismo efecto de pasar hoja de los demás libros.
        // Pintar en las cuadrículas es "mantener presionado y arrastrar", así que no choca con
        // deslizar: un arrastre sin mantener pasa la hoja.
        HorizontalPager(
            state = pager,
            userScrollEnabled = !tecladoAbierto,
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) { i ->
            val pagina = paginas[i]
            Box(
                Modifier
                    .fillMaxSize()
                    .efectoPasarHoja(pager, i)
                    .sinSaltoDeHoja()
                    .padding(start = Espacios.m, end = Espacios.m, bottom = Espacios.m)
                    .clip(RoundedCornerShape(18.dp))
                    .background(FondoLibro)
            ) {
                when (pagina) {
                    PaginaFija.MEJOR_DIA -> PaginaMejorDia(libro, cambiar)
                    PaginaFija.DESCANSO -> PaginaDescanso(libro, cambiar)
                    PaginaFija.CALIFICAR -> PaginaRegistroAnual(pagina, LibroFijo.REG_CALIFICAR, NIVELES_CALIFICAR, libro, cambiar)
                    PaginaFija.ANSIEDAD -> PaginaRegistroAnual(pagina, LibroFijo.REG_ANSIEDAD, NIVELES_ANSIEDAD, libro, cambiar)
                    PaginaFija.TIBURON -> PaginaRegistroAnual(pagina, LibroFijo.REG_TIBURON, NIVELES_TIBURON, libro, cambiar)
                    PaginaFija.LECTURA -> PaginaLectura(libro, cambiar)
                }
            }
        }
        // La pestaña de la hoja abierta siempre a la vista.
        LaunchedEffect(pager.currentPage) {
            pestanas.animateScrollTo((pestanas.maxValue * pager.currentPage / paginas.lastIndex.coerceAtLeast(1)))
        }
    }
}
