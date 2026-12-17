package com.example.unsuspiro

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Lo que se está eligiendo en "Crear nuevo diario". [id] 0 = diario nuevo; otro = cambiar su portada. */
data class CreadorDiario(
    val id: Long,
    val titulo: String,
    val categoria: String,
    val animo: AnimoDiario?,
    val portada: PortadaDiario = PortadaDiario()
) {
    /** true = se está personalizando la portada del libro por defecto (no un diario). */
    val esLibroFijo: Boolean get() = id == ID_LIBRO_FIJO

    companion object {
        /** Id del personalizador para el libro por defecto: ningún diario usa un id negativo. */
        const val ID_LIBRO_FIJO = -1L
    }
}

/**
 * Estado de la pantalla de Journaling. Va aparte de SesionViewModel: no lee ni escribe
 * medicinas, alarmas, suscripción ni prueba gratis.
 *
 * Las hojas del libro abierto viven aquí y se guardan solas en el disco poco después de cada
 * cambio (y al salir o pasar a segundo plano): girar el teléfono o que Android cierre la app no
 * pierde lo escrito.
 */
class DiarioViewModel(app: Application, private val estado: SavedStateHandle) : AndroidViewModel(app) {

    /** null = cargando o no se pudo leer (ver [errorLectura]). */
    var datos by mutableStateOf<DatosDiario?>(null)
        private set
    var errorLectura by mutableStateOf(false)
        private set
    /** Diario abierto por dentro (sus hojas); null = se ve la cuadrícula. */
    var libroId by mutableStateOf(estado.get<Long>(K_LIBRO))
        private set
    /** Hojas del libro abierto, con lo último escrito. null = cerrado o aún sin leer el disco. */
    var hojas by mutableStateOf<List<PaginaDiario>?>(null)
        private set
    /** La última escritura automática de las hojas falló (se reintenta con el próximo cambio). */
    var errorHojas by mutableStateOf(false)
        private set
    private var guardadoPendiente: Job? = null

    // Deshacer / Rehacer del libro abierto: fotos de las hojas antes de cada cambio. Solo en
    // memoria y solo mientras el libro está abierto.
    var puedeDeshacer by mutableStateOf(false)
        private set
    var puedeRehacer by mutableStateOf(false)
        private set
    private val pilaDeshacer = ArrayDeque<List<PaginaDiario>>()
    private val pilaRehacer = ArrayDeque<List<PaginaDiario>>()
    /** Cambios seguidos con la misma clave (escribir, arrastrar) cuentan como uno solo. */
    private var ultimaClave: String? = null
    private var ultimoRegistroMs = 0L

    /** Elemento copiado o recortado (Copiar / Recortar / Pegar); solo dentro de Journaling. */
    var portapapeles by mutableStateOf<ElementoHoja?>(null)
        private set
    var guardando by mutableStateOf(false)
        private set
    /** Pantalla "Crear nuevo diario" abierta; null = cerrada. */
    var creador by mutableStateOf<CreadorDiario?>(restaurarCreador())
        private set

    private var cuenta: String? = estado.get<String>(K_CUENTA)
    /** Lecturas y escrituras van una por una, siempre sobre lo último guardado. */
    private val turno = Mutex()

    /**
     * Cuenta con la sesión abierta (null = sin sesión). Si cambia, se olvida de la memoria lo de
     * la anterior; sus entradas siguen en el disco.
     * @return true si la cuenta cambió.
     */
    fun usarCuenta(nueva: String?): Boolean {
        val cambio = nueva != cuenta
        if (cambio) {
            cuenta = nueva
            estado[K_CUENTA] = nueva
            datos = null
            errorLectura = false
            guardadoPendiente?.cancel()
            fijarLibro(null)
            fijarCreador(null)
        }
        if (nueva != null && datos == null) cargar()
        return cambio
    }

    fun cargar() {
        val de = cuenta ?: return
        viewModelScope.launch {
            turno.withLock {
                if (de != cuenta || datos != null) return@withLock
                val leidos = try {
                    withContext(Dispatchers.IO) { AlmacenDiario.leer(getApplication(), de) }
                } catch (_: IOException) {
                    Log.w(TAG, "No se pudo leer el diario")
                    null
                }
                if (de != cuenta) return@withLock
                errorLectura = leidos == null
                datos = leidos
                // Android cerró la app con un libro abierto: se vuelve a abrir con lo guardado.
                val id = libroId
                if (leidos != null && id != null) {
                    val e = leidos.entradas.firstOrNull { it.id == id }
                    if (e != null) hojas = e.paginas else fijarLibro(null)
                }
            }
        }
    }

    // ───────── Crear nuevo diario (personalizar portada) ─────────

    /** "Nuevo Diario" y "+": abre el personalizador con la categoría y el ánimo del filtro. */
    fun crearNuevo(categoria: String?, animo: AnimoDiario?) {
        fijarCreador(CreadorDiario(0L, "", categoria ?: Diario.PERSONAL, animo))
    }

    /** Cambiar la portada de un diario ya creado; su texto no se toca. */
    fun personalizar(e: EntradaDiario) {
        fijarCreador(CreadorDiario(e.id, e.titulo, e.categoria, e.animo, e.portada ?: PortadaDiario()))
    }

    /**
     * Personalizar la portada del libro por defecto con el mismo editor de los demás diarios
     * (diseño, color, letra, título y su posición). Al guardar va a [LibroFijo.portada], nunca a
     * las entradas: no se crea ni se borra ningún diario.
     */
    fun personalizarLibroFijo() {
        val l = libroFijoActual
        fijarCreador(CreadorDiario(CreadorDiario.ID_LIBRO_FIJO, l.titulo, Diario.PERSONAL, null, l.portada))
    }

    fun editarCreador(c: CreadorDiario) {
        fijarCreador(c.copy(titulo = c.titulo.take(Diario.MAX_TITULO), portada = c.portada.limitada()))
    }

    fun cerrarCreador() {
        fijarCreador(null)
    }

    /** true si salir del personalizador perdería algo elegido. */
    fun creadorConCambios(): Boolean {
        val c = creador ?: return false
        if (c.esLibroFijo) {
            val l = libroFijoActual
            return c.titulo != l.titulo || c.portada != l.portada
        }
        val original = datos?.entradas?.firstOrNull { it.id == c.id && c.id != 0L }
            ?: return c.titulo.isNotBlank()
        return c.titulo != original.titulo || c.categoria != original.categoria ||
            c.animo != original.animo || c.portada != (original.portada ?: PortadaDiario())
    }

    /**
     * Guarda el diario con su portada, título, letra y ánimo, y vuelve a la cuadrícula. Si el
     * diario ya existía conserva su texto, fecha y favorita. Si falla, el personalizador sigue abierto.
     */
    fun crearDiario(alTerminar: (Boolean) -> Unit) {
        val c = creador ?: return
        // Conserva los renglones del título (Enter), sin espacios ni renglones vacíos sobrantes.
        val titulo = Diario.tituloLimpio(c.titulo)
        if (c.esLibroFijo) {
            // Libro por defecto: solo su portada y su título (vacío = el nombre de la app).
            guardarLibroFijo(libroFijoActual.copy(titulo = titulo, portada = c.portada.limitada())) { bien ->
                if (bien) cerrarCreador()
                alTerminar(bien)
            }
            return
        }
        if (titulo.isEmpty()) return
        val ahora = System.currentTimeMillis()
        val cerrar: (Boolean) -> Unit = { bien ->
            if (bien) cerrarCreador()
            alTerminar(bien)
        }
        cambiar(cerrar) { d ->
            val original = d.entradas.firstOrNull { it.id == c.id && c.id != 0L }
            Diario.guardar(
                d,
                original?.copy(
                    titulo = titulo, categoria = c.categoria, animo = c.animo,
                    portada = c.portada, editadaMs = ahora
                ) ?: EntradaDiario(
                    id = ahora, titulo = titulo, paginas = listOf(PaginaDiario()), categoria = c.categoria,
                    creadaMs = ahora, animo = c.animo, portada = c.portada
                )
            )
        }
    }

    // ───────── Copia de seguridad (Ajustes) ─────────
    // Van por el mismo turno que los guardados: nunca se cruzan con una escritura del diario.

    /** Escribe en [uri] la copia completa de Journaling de la cuenta, con lo último guardado. */
    fun exportarCopia(uri: Uri, alTerminar: (ResultadoCopia) -> Unit) {
        val de = cuenta ?: return alTerminar(ResultadoCopia.Error)
        // Hojas de un libro abierto que aún no llegaron al disco.
        guardarHojasYa()
        viewModelScope.launch {
            val r = turno.withLock {
                try {
                    withContext(Dispatchers.IO) {
                        val app = getApplication<Application>()
                        val guardados = AlmacenDiario.leer(app, de)
                        app.contentResolver.openOutputStream(uri, "wt")?.use { salida ->
                            CopiaDiario.exportar(app, de, guardados, salida)
                        } ?: throw IOException("No se pudo abrir el archivo")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "No se pudo exportar Journaling: ${e.javaClass.simpleName}")
                    ResultadoCopia.Error
                }
            }
            alTerminar(r)
        }
    }

    /**
     * Importa la copia de [uri] y la junta con lo de este teléfono ([CopiaDiario.combinar]): no se
     * borra nada propio; un diario que ya está se reemplaza por el de la copia. Primero se
     * comprueba todo el archivo; si no es válido, no cambia nada.
     */
    fun importarCopia(uri: Uri, alTerminar: (ResultadoCopia) -> Unit) {
        val de = cuenta ?: return alTerminar(ResultadoCopia.Error)
        // Un libro abierto se guarda y se cierra: sus hojas en memoria quedarían viejas.
        if (libroId != null) cerrarLibro()
        fijarCreador(null)
        viewModelScope.launch {
            val r = turno.withLock {
                val app = getApplication<Application>()
                var copia: CopiaDiario.CopiaLeida? = null
                try {
                    val (nuevos, resultado) = withContext(Dispatchers.IO) {
                        val leida = app.contentResolver.openInputStream(uri)?.use { CopiaDiario.leer(app, de, it) }
                            ?: throw IOException("No se pudo abrir el archivo")
                        copia = leida
                        // Si lo guardado aquí no se puede leer, no se escribe encima (se perdería).
                        val actuales = AlmacenDiario.leer(app, de)
                        val nuevos = CopiaDiario.combinar(actuales, leida.datos)
                        val resultado = ResultadoCopia.Importada(leida.datos.entradas.size, leida.fotos)
                        // Fotos primero: si el guardado fallara, sobran fotos (se limpian solas)
                        // pero nunca falta una foto de un diario guardado.
                        leida.instalarFotos(app, de)
                        AlmacenDiario.escribir(app, de, nuevos)
                        nuevos to resultado
                    }
                    if (de == cuenta) {
                        datos = nuevos
                        errorLectura = false
                    }
                    resultado
                } catch (_: CopiaNoValida) {
                    ResultadoCopia.NoValida
                } catch (e: Exception) {
                    Log.w(TAG, "No se pudo importar Journaling: ${e.javaClass.simpleName}")
                    ResultadoCopia.Error
                } finally {
                    withContext(Dispatchers.IO) { copia?.descartar() }
                }
            }
            alTerminar(r)
        }
    }

    // ───────── Portadas de la cuadrícula ─────────

    /**
     * Conjunto de estados de ánimo elegido en Organizar (Clásicos, Mascota, Panda, Zorro o Koala). Decide
     * la fila de emociones al crear un libro y al cambiar el ánimo de uno. Se recuerda en el teléfono.
     */
    var conjuntoAnimo by mutableStateOf(PreferenciaConjuntoAnimo.leer(app))
        private set

    fun elegirConjuntoAnimo(c: ConjuntoAnimo) {
        if (c == conjuntoAnimo) return
        conjuntoAnimo = c
        PreferenciaConjuntoAnimo.guardar(getApplication(), c)
    }

    /** Cambia el estado de ánimo de un diario ya guardado (null = sin ánimo). */
    fun cambiarAnimo(id: Long, animo: AnimoDiario?, alTerminar: (Boolean) -> Unit) {
        cambiar(alTerminar) { Diario.cambiarAnimo(it, id, animo) }
    }

    fun alternarFavorita(id: Long, alTerminar: (Boolean) -> Unit) {
        cambiar(alTerminar) { Diario.alternarFavorita(it, id) }
    }

    /**
     * Archivos (fotos y notas de voz) del último libro cerrado que pueden no figurar aún en lo
     * guardado: los de sus hojas al cerrar y los de su historial de deshacer. Así, borrar ese
     * diario justo después de cerrarlo no deja archivos sueltos. (id del diario, nombres)
     */
    private var archivosUltimoCerrado: Pair<Long, Set<String>>? = null

    /**
     * Elimina el diario y, ya guardado el cambio, sus fotos y notas de voz. Nunca se descarta:
     * espera su turno detrás de cualquier guardado en curso (el del libro recién cerrado
     * incluido) y [alTerminar] siempre llega (false = no se pudo; el diario sigue ahí).
     * El libro por defecto no es un diario de la lista: no pasa por aquí.
     */
    fun eliminar(id: Long, alTerminar: (Boolean) -> Unit) {
        val de = cuenta ?: return alTerminar(false)
        // Si por algún camino estuviera abierto, se cierra sin volver a guardarlo.
        if (libroId == id) {
            guardadoPendiente?.cancel()
            fijarLibro(null)
            limpiarHistorial()
        }
        viewModelScope.launch {
            var borrar: Set<String> = emptySet()
            var conservar: Set<String> = emptySet()
            val bien = turno.withLock {
                val actuales = datos
                if (de != cuenta || actuales == null) return@withLock false
                val entrada = actuales.entradas.firstOrNull { it.id == id }
                    ?: return@withLock true // ya no estaba: nada que borrar
                val nuevos = Diario.eliminar(actuales, id)
                val escrito = try {
                    withContext(Dispatchers.IO) { AlmacenDiario.escribir(getApplication(), de, nuevos) }
                    true
                } catch (_: IOException) {
                    Log.w(TAG, "No se pudo eliminar el diario")
                    false
                }
                if (!escrito || de != cuenta) return@withLock escrito
                datos = nuevos
                // Leído dentro del turno: incluye lo que el cierre del libro acabó de guardar.
                val recientes = archivosUltimoCerrado?.takeIf { it.first == id }?.second.orEmpty()
                if (archivosUltimoCerrado?.first == id) archivosUltimoCerrado = null
                borrar = Diario.imagenesDe(entrada).toSet() + recientes
                // Por seguridad, nunca se borra un archivo que use otra cosa del diario.
                conservar = archivosEnUso(nuevos) + hojas.orEmpty().flatMap { it.archivos }
                true
            }
            if (bien) {
                val quitar = borrar - conservar
                // El portapapeles no se queda con una foto o nota de voz que ya no existe.
                if (portapapeles?.let { p -> p.imagen in quitar || p.audio in quitar } == true) portapapeles = null
                if (quitar.isNotEmpty()) {
                    withContext(Dispatchers.IO) { AlmacenDiario.borrarImagenes(getApplication(), de, quitar) }
                }
                // Y los archivos sueltos de antes (con más de unos minutos), sin esperar a cerrar otro libro.
                if (libroId == null && de == cuenta) {
                    val enUso = turno.withLock { datos?.let(::archivosEnUso) }
                    if (enUso != null && de == cuenta) {
                        withContext(Dispatchers.IO) { AlmacenDiario.limpiarImagenesSinUso(getApplication(), de, enUso) }
                    }
                }
            }
            alTerminar(bien)
        }
    }

    /** Fotos y notas de voz que usa lo guardado: hojas de los diarios y fotos de las notas rápidas. */
    private fun archivosEnUso(d: DatosDiario): Set<String> =
        (d.entradas.flatMap(Diario::imagenesDe) + Diario.fotosDeNotas(d) + d.plantillas.flatMap { it.hoja.archivos }).toSet()

    // ───────── Libro por dentro (hojas) ─────────

    fun abrirLibro(e: EntradaDiario) {
        fijarLibro(e.id)
        hojas = e.paginas
        errorHojas = false
        limpiarHistorial()
    }

    /**
     * Guarda ya lo pendiente y vuelve a la cuadrícula. Después borra las imágenes que ya no usa
     * ninguna hoja (no se borran al quitarlas para poder deshacer).
     */
    fun cerrarLibro() {
        val id = libroId
        val h = hojas
        val de = cuenta
        guardadoPendiente?.cancel()
        // Lo que usó este libro (hojas e historial de deshacer), por si se borra enseguida.
        if (id != null && h != null) {
            archivosUltimoCerrado = id to (h + pilaDeshacer.flatten() + pilaRehacer.flatten()).flatMap { it.archivos }.toSet()
        }
        fijarLibro(null)
        limpiarHistorial()
        // Su foto o nota de voz puede limpiarse al cerrar: el portapapeles no se queda con un archivo roto.
        if (portapapeles?.imagen != null || portapapeles?.audio != null) portapapeles = null
        if (id == null || h == null || de == null) return
        viewModelScope.launch {
            escribirHojas(id, h)
            // También las fotos de las notas rápidas (no son de ningún libro).
            val usadas = turno.withLock { datos?.let { d -> d.entradas.flatMap(Diario::imagenesDe) + Diario.fotosDeNotas(d) } }?.toSet()
                ?: return@launch
            if (de != cuenta) return@launch
            // También las de [h], por si su guardado falló: así no se pierden.
            val conservar = usadas + h.flatMap { it.archivos }
            withContext(Dispatchers.IO) { AlmacenDiario.limpiarImagenesSinUso(getApplication(), de, conservar) }
        }
    }

    // ───────── Deshacer / Rehacer ─────────

    fun deshacer() {
        val actual = hojas ?: return
        val previo = pilaDeshacer.removeLastOrNull() ?: return
        pilaRehacer.addLast(actual)
        aplicarHistorial(previo)
    }

    fun rehacer() {
        val actual = hojas ?: return
        val siguiente = pilaRehacer.removeLastOrNull() ?: return
        pilaDeshacer.addLast(actual)
        aplicarHistorial(siguiente)
    }

    private fun aplicarHistorial(h: List<PaginaDiario>) {
        ultimaClave = null
        cambiarHojas(inmediato = true, registrar = false) { h }
        actualizarPilas()
    }

    private fun registrarHistorial(antes: List<PaginaDiario>, clave: String?) {
        val ahora = System.currentTimeMillis()
        if (clave == null || clave != ultimaClave || ahora - ultimoRegistroMs > AGRUPAR_CAMBIOS_MS) {
            pilaDeshacer.addLast(antes)
            while (pilaDeshacer.size > MAX_HISTORIAL) pilaDeshacer.removeFirst()
            pilaRehacer.clear()
        }
        ultimaClave = clave
        ultimoRegistroMs = ahora
        actualizarPilas()
    }

    private fun limpiarHistorial() {
        pilaDeshacer.clear()
        pilaRehacer.clear()
        ultimaClave = null
        actualizarPilas()
    }

    private fun actualizarPilas() {
        puedeDeshacer = pilaDeshacer.isNotEmpty()
        puedeRehacer = pilaRehacer.isNotEmpty()
    }

    // Elementos libres de la hoja (cuadros de texto e imágenes).

    /**
     * Crea un cuadro de texto vacío en [lugar] (esquina y ancho en fracciones de la hoja, ver
     * [Diario.lugarTextoNuevo]) y queda encima de los demás. No toca los demás elementos, la
     * plantilla ni el fondo. @return su id, o null si no hay libro abierto.
     */
    fun agregarTexto(hoja: Int, lugar: LugarTextoNuevo): String? {
        val h = hojas ?: return null
        if (hoja !in h.indices) return null
        val nuevo = ElementoHoja(UUID.randomUUID().toString(), TipoElemento.TEXTO, lugar.x, lugar.y, ancho = lugar.ancho).limitado()
        // Vacío no hace falta guardarlo todavía (se guarda al escribir) ni cuenta para Deshacer.
        cambiarElementos(hoja, guardar = false, registrar = false) { it + nuevo }
        return nuevo.id
    }

    /**
     * Cambia un elemento: escribir, mover (arrastrar) o cambiar su tamaño (pellizcar). Se leen
     * los valores actuales (no los capturados): durante un gesto llegan varios cambios por cuadro.
     */
    fun editarElemento(hoja: Int, id: String, clave: String? = null, cambio: (ElementoHoja) -> ElementoHoja) {
        cambiarElementos(hoja, clave = clave?.let { "$it:$id" }) { lista ->
            lista.map { if (it.id == id) cambio(it).limitado() else it }
        }
    }

    /** Pone el elemento debajo de los demás ("Mover" → enviar atrás). */
    fun enviarAtras(hoja: Int, id: String) {
        val lista = hojas?.getOrNull(hoja)?.elementos ?: return
        val el = lista.firstOrNull { it.id == id } ?: return
        if (lista.firstOrNull()?.id == id) return
        cambiarElementos(hoja) { listOf(el) + it.filterNot { e -> e.id == id } }
    }

    fun elemento(hoja: Int, id: String?): ElementoHoja? =
        id?.let { i -> hojas?.getOrNull(hoja)?.elementos?.firstOrNull { it.id == i } }

    /** Copia un poco desplazada, encima de los demás. [alTerminar] recibe su id (null si falló). */
    fun duplicar(hoja: Int, id: String, alTerminar: (String?) -> Unit) {
        val el = elemento(hoja, id) ?: return alTerminar(null)
        copiaDe(el, desplazar = true) { nuevo ->
            if (nuevo == null) return@copiaDe alTerminar(null)
            cambiarElementos(hoja, inmediato = true) { it + nuevo }
            alTerminar(nuevo.id)
        }
    }

    fun copiar(hoja: Int, id: String) {
        portapapeles = elemento(hoja, id)
    }

    /** Copia y quita (se puede deshacer). */
    fun recortar(hoja: Int, id: String) {
        portapapeles = elemento(hoja, id) ?: return
        quitarElemento(hoja, id)
    }

    /** Pega lo copiado en la hoja [hoja]. [alTerminar] recibe el id del pegado (null si falló). */
    fun pegar(hoja: Int, alTerminar: (String?) -> Unit) {
        val el = portapapeles ?: return alTerminar(null)
        copiaDe(el, desplazar = true) { nuevo ->
            // Su archivo ya no existe: se vacía el portapapeles para no volver a intentarlo.
            if (nuevo == null && portapapeles === el) portapapeles = null
            if (nuevo == null || hojas?.getOrNull(hoja) == null) return@copiaDe alTerminar(null)
            cambiarElementos(hoja, inmediato = true) { it + nuevo }
            alTerminar(nuevo.id)
        }
    }

    /**
     * "Horario": la fecha y hora actuales. En un texto seleccionado se agregan al final; si no,
     * van en un cuadro nuevo. @return el id del cuadro con la fecha.
     */
    fun insertarHorario(hoja: Int, id: String?): String? {
        val fecha = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date())
        val el = elemento(hoja, id)
        if (el != null && el.tipo == TipoElemento.TEXTO && !el.bloqueado) {
            editarElemento(hoja, el.id) { it.copy(texto = if (it.texto.isBlank()) fecha else it.texto.trimEnd() + "\n" + fecha) }
            return el.id
        }
        val nuevo = ElementoHoja(UUID.randomUUID().toString(), TipoElemento.TEXTO, 0.08f, 0.06f, 0.6f, texto = fecha).limitado()
        cambiarElementos(hoja) { it + nuevo }
        return nuevo.id
    }

    /**
     * "Ideas para escribir" → "Usar frase": en un texto seleccionado (que se pueda editar) la
     * [frase] va en un renglón nuevo al final; si no, en un cuadro nuevo en un lugar libre de la
     * hoja. Se puede deshacer. @return el id del cuadro con la frase.
     */
    fun insertarIdea(hoja: Int, id: String?, frase: String): String? {
        val h = hojas ?: return null
        if (hoja !in h.indices) return null
        val el = elemento(hoja, id)
        if (el != null && el.tipo == TipoElemento.TEXTO && !el.bloqueado) {
            editarElemento(hoja, el.id) { it.copy(texto = if (it.texto.isBlank()) frase else it.texto.trimEnd() + "\n" + frase) }
            return el.id
        }
        val y = Diario.alturaLibre(h[hoja].elementos)
        val nuevo = ElementoHoja(UUID.randomUUID().toString(), TipoElemento.TEXTO, 0.08f, y, 0.8f, texto = frase).limitado()
        cambiarElementos(hoja) { it + nuevo }
        return nuevo.id
    }

    /**
     * Hipervínculo: [url] (se le agrega https:// si no trae esquema; solo http y https) y, si no
     * va vacío, el [texto] visible del cuadro. Con [url] vacía se quita el enlace.
     * @return false si la dirección no es válida.
     */
    fun fijarEnlace(hoja: Int, id: String, texto: String, url: String): Boolean {
        val limpia = url.trim()
        val enlace = when {
            limpia.isEmpty() -> null
            limpia.startsWith("http://", ignoreCase = true) || limpia.startsWith("https://", ignoreCase = true) -> limpia
            "://" in limpia -> return false // otros esquemas (intent:, file:…) no se abren desde el diario
            else -> "https://$limpia"
        }
        if (enlace != null && android.util.Patterns.WEB_URL.matcher(enlace).matches().not()) return false
        editarElemento(hoja, id) { el ->
            el.copy(enlace = enlace, texto = if (el.tipo == TipoElemento.TEXTO && texto.isNotBlank()) texto.trim() else el.texto)
        }
        return true
    }

    /** "Guardar": escribe ya las hojas en el teléfono. */
    fun guardarAhora(alTerminar: (Boolean) -> Unit) {
        val id = libroId ?: return
        val h = hojas ?: return
        guardadoPendiente?.cancel()
        viewModelScope.launch { alTerminar(escribirHojas(id, h)) }
    }

    private fun nombrePlantilla(nombre: String): String = nombre.trim().take(Diario.MAX_CATEGORIA * 2)

    /**
     * "Guardar hoja como plantilla": guarda el diseño de la hoja en "Mis plantillas" (textos,
     * formas, dibujos, plantillas con su formato y fondo dibujado; sin fotos ni lo escrito en los
     * campos de las plantillas, ver [Diario.disenoParaPlantilla]).
     */
    fun guardarComoPlantilla(hoja: Int, nombre: String, alTerminar: (Boolean) -> Unit) {
        val actual = hojas?.getOrNull(hoja) ?: return
        val plantilla = PlantillaHoja(UUID.randomUUID().toString(), nombrePlantilla(nombre), Diario.disenoParaPlantilla(actual))
        cambiar(alTerminar) { it.copy(plantillas = (it.plantillas + plantilla).takeLast(Diario.MAX_PLANTILLAS)) }
    }

    /**
     * Pone la plantilla propia [plantillaId] en la hoja [hoja] (ver [Diario.aplicarDiseno]). Se
     * puede deshacer. @return false si no cabe (la hoja ya tiene demasiadas plantillas).
     */
    fun aplicarPropia(hoja: Int, plantillaId: String): Boolean {
        val p = datos?.plantillas?.firstOrNull { it.id == plantillaId } ?: return false
        val actual = hojas?.getOrNull(hoja) ?: return false
        val nueva = Diario.aplicarDiseno(actual, p) ?: return false
        cambiarHojas(inmediato = true) { lista -> lista.mapIndexed { i, h -> if (i == hoja) nueva else h } }
        return true
    }

    /** Agrega una hoja nueva con el diseño de la plantilla propia. @return su posición, o null. */
    fun aplicarPlantilla(plantillaId: String, despuesDe: Int): Int? {
        val p = datos?.plantillas?.firstOrNull { it.id == plantillaId } ?: return null
        val h = hojas ?: return null
        if (h.size >= Diario.MAX_PAGINAS) return null
        val posicion = (despuesDe + 1).coerceIn(0, h.size)
        // La hoja nueva toma la orientación de la plantilla.
        val hoja = Diario.aplicarDiseno(PaginaDiario(horizontal = p.hoja.horizontal), p) ?: return null
        cambiarHojas(inmediato = true) { it.toMutableList().apply { add(posicion, hoja) } }
        return posicion
    }

    fun renombrarPlantilla(plantillaId: String, nombre: String, alTerminar: (Boolean) -> Unit) {
        val limpio = nombrePlantilla(nombre)
        if (limpio.isEmpty()) return
        cambiar(alTerminar) { d -> d.copy(plantillas = d.plantillas.map { if (it.id == plantillaId) it.copy(nombre = limpio) else it }) }
    }

    fun eliminarPlantilla(plantillaId: String, alTerminar: (Boolean) -> Unit) {
        cambiar(alTerminar) { d -> d.copy(plantillas = d.plantillas.filterNot { it.id == plantillaId }) }
    }

    // ───────── Colores guardados y paletas (panel "color") ─────────

    fun guardarColor(color: Long, alTerminar: (Boolean) -> Unit = {}) {
        cambiar(alTerminar) { d ->
            d.copy(coloresGuardados = (listOf(color) + d.coloresGuardados.filter { it != color }).take(Diario.MAX_COLORES_GUARDADOS))
        }
    }

    /** Cambia un color de una paleta con nombre (lápiz de "Paleta de colores"). */
    fun cambiarColorPaleta(paleta: Int, posicion: Int, color: Long, alTerminar: (Boolean) -> Unit = {}) {
        cambiar(alTerminar) { d ->
            d.copy(paletas = d.paletasVisibles.mapIndexed { i, p ->
                if (i != paleta) p else p.copy(colores = p.colores.mapIndexed { j, c -> if (j == posicion) color else c })
            })
        }
    }

    // ───────── Dibujar y Formas ─────────

    /** Agrega un trazo hecho con el dedo a la hoja [hoja] (se guarda tras una pausa corta). */
    fun agregarTrazo(hoja: Int, trazo: TrazoHoja) {
        val h = hojas?.getOrNull(hoja) ?: return
        if (h.trazos.size >= Diario.MAX_TRAZOS_POR_HOJA || trazo.puntos.size < 2) return
        cambiarHojas { lista -> lista.mapIndexed { i, p -> if (i == hoja) p.copy(trazos = p.trazos + trazo) else p } }
    }

    /**
     * Borrador: quita de los trazos solo la zona por donde pasó el dedo (ver
     * [Diario.borrarEnTrazos]). Se calcula sobre lo último en pantalla, así que varios
     * movimientos seguidos no se pisan. Todo lo borrado en una misma pasada ([pasada]) se
     * deshace de una vez; se guarda tras una pausa corta.
     */
    fun borrarZona(hoja: Int, centros: List<Float>, radioPx: Float, anchoPx: Float, altoPx: Float, pasada: String) {
        if (centros.size < 2) return
        cambiarHojas(clave = "borrador:$pasada") { lista ->
            lista.mapIndexed { i, p ->
                if (i == hoja) p.copy(trazos = Diario.borrarEnTrazos(p.trazos, centros, radioPx, anchoPx, altoPx)) else p
            }
        }
    }

    /** Inserta la figura centrada en la hoja, encima de lo demás. @return su id. */
    fun agregarForma(hoja: Int, forma: FormaDiario, estilo: EstiloForma): String? {
        if (hojas?.getOrNull(hoja) == null) return null
        val ancho = if (forma.tieneRelleno) 0.35f else 0.5f
        val nueva = ElementoHoja(
            UUID.randomUUID().toString(), TipoElemento.FORMA,
            x = (1f - ancho) / 2f, y = 0.3f, ancho = ancho,
            proporcion = forma.proporcionInicial, color = estilo.trazo, forma = forma,
            relleno = estilo.relleno, grosorTrazo = estilo.grosor
        ).limitado()
        cambiarElementos(hoja) { it + nueva }
        return nueva.id
    }

    // ───────── Notas de voz ─────────

    /** Archivo nuevo para grabar (en la caché de la app; se mueve al diario al confirmar). */
    fun archivoGrabacionNuevo(): File =
        File(File(getApplication<Application>().cacheDir, "notas_voz").apply { mkdirs() }, "grabando-${UUID.randomUUID()}.m4a")

    /**
     * Guarda la grabación [temporal] en la carpeta del diario y la pone en la hoja [hoja], en el
     * primer lugar libre, como tarjeta reproducible. [alTerminar] recibe el id del elemento nuevo
     * (para dejarlo seleccionado) o null si no se pudo.
     */
    fun agregarAudio(hoja: Int, temporal: File, duracionMs: Long, alTerminar: (String?) -> Unit) {
        val de = cuenta
        if (de == null) {
            temporal.delete()
            return alTerminar(null)
        }
        val libro = libroId
        viewModelScope.launch {
            val nombre = try {
                withContext(Dispatchers.IO) { AlmacenDiario.guardarAudio(getApplication(), de, temporal) }
            } catch (_: IOException) {
                Log.w(TAG, "No se pudo guardar la nota de voz")
                null
            }
            val h = hojas
            if (nombre == null || de != cuenta || libroId != libro || h == null || hoja !in h.indices) {
                if (nombre != null) borrarImagenes(de, listOf(nombre))
                temporal.delete()
                return@launch alTerminar(null)
            }
            val ancho = 0.7f
            val nueva = ElementoHoja(
                UUID.randomUUID().toString(), TipoElemento.AUDIO,
                x = (1f - ancho) / 2f, y = Diario.alturaLibre(h[hoja].elementos), ancho = ancho,
                proporcion = PROPORCION_AUDIO, audio = nombre, duracionMs = duracionMs
            ).limitado()
            cambiarElementos(hoja, inmediato = true) { it + nueva }
            alTerminar(nueva.id)
        }
    }

    // ───────── Tarjeta de música y fotos en las plantillas ─────────

    /** Pone una tarjeta de música (sin datos aún) centrada en la hoja. @return su id. */
    fun agregarMusica(hoja: Int, datos: DatosMusica = DatosMusica()): String? {
        if (hojas?.getOrNull(hoja) == null) return null
        val ancho = 0.72f
        val nueva = ElementoHoja(
            UUID.randomUUID().toString(), TipoElemento.MUSICA,
            x = (1f - ancho) / 2f, y = 0.3f, ancho = ancho, proporcion = PROPORCION_MUSICA, musica = datos
        ).limitado()
        cambiarElementos(hoja) { it + nueva }
        return nueva.id
    }

    /** Cambia canción, artista, nota o estilo de la tarjeta (un paso para deshacer). */
    fun editarMusica(hoja: Int, id: String, datos: DatosMusica) {
        editarElemento(hoja, id) { if (it.tipo == TipoElemento.MUSICA) it.copy(musica = datos) else it }
    }

    /** Quita la foto de portada de la tarjeta (vuelve a su estilo de color). */
    fun quitarPortadaMusica(hoja: Int, id: String) {
        editarElemento(hoja, id) { if (it.tipo == TipoElemento.MUSICA) it.copy(imagen = null) else it }
    }

    /**
     * Pone una foto de la galería como portada de la tarjeta [id]. La anterior queda sin uso y se
     * borra al cerrar el libro (así se puede deshacer). [alTerminar] dice si se pudo.
     */
    fun portadaMusica(hoja: Int, id: String, uri: Uri, alTerminar: (Boolean) -> Unit) {
        importarParaHoja(hoja, uri, alTerminar) { nombre ->
            cambiarElementos(hoja, inmediato = true, alGuardar = alTerminar) { lista ->
                lista.map { if (it.id == id && it.tipo == TipoElemento.MUSICA) it.copy(imagen = nombre) else it }
            }
        }
    }

    /**
     * Pone una foto de la galería en el marco [campo] (clave completa) de una plantilla de la
     * hoja. La anterior queda sin uso y se borra al cerrar el libro.
     */
    fun fotoEnCampo(hoja: Int, campo: String, uri: Uri, alTerminar: (Boolean) -> Unit) {
        importarParaHoja(hoja, uri, alTerminar) { nombre ->
            cambiarHojas(inmediato = true, alGuardar = alTerminar) { lista ->
                lista.mapIndexed { i, p ->
                    if (i != hoja) p else p.copy(campos = p.campos + (campo to Diario.PREFIJO_FOTO_CAMPO + nombre))
                }
            }
        }
    }

    /** Quita la foto del marco [campo] (se puede deshacer). */
    fun quitarFotoCampo(hoja: Int, campo: String) {
        cambiarHojas(inmediato = true) { lista ->
            lista.mapIndexed { i, p -> if (i != hoja) p else p.copy(campos = p.campos - campo) }
        }
    }

    /**
     * Copia la foto [uri] a la carpeta del diario (en segundo plano) y, si el libro y la hoja
     * siguen abiertos, llama a [usar] con su nombre. Si no, la borra y avisa con false.
     */
    private fun importarParaHoja(hoja: Int, uri: Uri, alTerminar: (Boolean) -> Unit, usar: (String) -> Unit) {
        val de = cuenta ?: return alTerminar(false)
        val libro = libroId ?: return alTerminar(false)
        viewModelScope.launch {
            val importada = try {
                withContext(Dispatchers.IO) { AlmacenDiario.importarImagen(getApplication(), de, uri) }
            } catch (_: Exception) {
                Log.w(TAG, "No se pudo copiar la imagen")
                null
            }
            val h = hojas
            if (importada == null || de != cuenta || libroId != libro || h == null || hoja !in h.indices) {
                if (importada != null) borrarImagenes(de, listOf(importada.first))
                alTerminar(false)
                return@launch
            }
            usar(importada.first)
        }
    }

    /** Pone un sticker de la app centrado en la hoja, encima de lo demás. @return su id. */
    fun agregarSticker(hoja: Int, sticker: StickerNativo): String? {
        if (hojas?.getOrNull(hoja) == null) return null
        val ancho = 0.3f
        val nuevo = ElementoHoja(
            UUID.randomUUID().toString(), TipoElemento.STICKER,
            x = (1f - ancho) / 2f, y = 0.32f, ancho = ancho, proporcion = sticker.proporcion, sticker = sticker.id
        ).limitado()
        cambiarElementos(hoja) { it + nuevo }
        return nuevo.id
    }

    /**
     * Convierte un emoji del texto [id] en un sticker libre: el emoji elegido ([inicio] a [fin],
     * ver [Diario.emojiElegido]) sale del texto y aparece como sticker junto al cuadro, más
     * grande, listo para moverlo, agrandarlo o girarlo. Un solo paso para deshacer.
     * @return el id del sticker (null si el texto no tiene emojis).
     */
    fun emojiASticker(hoja: Int, id: String, inicio: Int, fin: Int): String? {
        val el = elemento(hoja, id)?.takeIf { it.tipo == TipoElemento.TEXTO && !it.bloqueado } ?: return null
        val r = Diario.emojiElegido(el.texto, inicio, fin) ?: return null
        val emoji = el.texto.substring(r.first, r.last + 1)
        val nuevoTexto = el.texto.removeRange(r)
        val ancho = 0.22f
        val sticker = ElementoHoja(
            UUID.randomUUID().toString(), TipoElemento.STICKER,
            // A la derecha del cuadro si cabe; si no, debajo.
            x = if (el.x + el.ancho + ancho <= 1f) el.x + el.ancho else (el.x + el.ancho / 2f - ancho / 2f),
            y = if (el.x + el.ancho + ancho <= 1f) el.y else el.y + 0.06f,
            ancho = ancho, proporcion = 1f, sticker = Diario.PREFIJO_EMOJI + emoji
        ).limitado()
        cambiarElementos(hoja, inmediato = true) { lista ->
            lista.map {
                if (it.id == id) it.copy(texto = nuevoTexto, tramos = Diario.ajustarTramos(it.tramos, it.texto, nuevoTexto)).limitado()
                else it
            } + sticker
        }
        return sticker.id
    }

    /**
     * Cambia la figura de la forma seleccionada sin moverla. Entre figuras con y sin interior
     * (p. ej. rectángulo ↔ línea) su caja toma la proporción de la nueva figura.
     */
    fun cambiarFigura(hoja: Int, id: String, forma: FormaDiario) {
        editarElemento(hoja, id) {
            if (it.forma == forma) it
            else if (it.forma?.tieneRelleno == forma.tieneRelleno) it.copy(forma = forma)
            else it.copy(forma = forma, proporcion = forma.proporcionInicial)
        }
    }

    /** Relleno, color y grosor del contorno de la forma [id]. */
    fun cambiarEstiloForma(hoja: Int, id: String, estilo: EstiloForma, clave: String) {
        editarElemento(hoja, id, clave) { it.copy(relleno = estilo.relleno, color = estilo.trazo, grosorTrazo = estilo.grosor) }
    }

    // ───────── Plantillas de la app (fondo con campos) ─────────

    /**
     * Pone la plantilla [plantilla] en la hoja [hoja] a hoja completa y devuelve su id (null =
     * hoja en blanco: quita todas). Las plantillas a hoja completa sin nada escrito se reemplazan;
     * las que la persona achicó, movió o llenó se conservan (así se pueden combinar varias). Los
     * elementos, fotos, formas y dibujos se conservan. [fechaHoy] llena su campo "fecha".
     * Devuelve también null si la hoja ya tiene [Diario.MAX_PLANTILLAS_HOJA].
     */
    fun aplicarPlantillaNativa(hoja: Int, plantilla: PlantillaNativa?, fechaHoy: String?): String? {
        val actual = hojas?.getOrNull(hoja) ?: return null
        if (plantilla == null) {
            if (actual.plantillas.isEmpty()) return null
            cambiarHojas(inmediato = true) { lista ->
                lista.mapIndexed { i, p -> if (i != hoja) p else p.copy(plantillas = emptyList(), campos = emptyMap(), estilos = emptyMap()) }
            }
            return null
        }
        val sinUsar: (PaginaDiario, PlantillaEnHoja) -> Boolean = { p, pl ->
            pl.completa && p.campos.keys.none { it.startsWith(pl.id + "/") && it != pl.clave(Diario.CAMPO_FECHA) }
        }
        val quedan = actual.plantillas.count { !sinUsar(actual, it) }
        if (quedan >= Diario.MAX_PLANTILLAS_HOJA) return null
        val nueva = PlantillaEnHoja(UUID.randomUUID().toString(), plantilla)
        cambiarHojas(inmediato = true) { lista ->
            lista.mapIndexed { i, p ->
                if (i != hoja) p
                else {
                    val fuera = p.plantillas.filter { sinUsar(p, it) }.map { it.id + "/" }
                    val propia: (String) -> Boolean = { k -> fuera.none { k.startsWith(it) } }
                    p.copy(
                        plantillas = p.plantillas.filter { !sinUsar(p, it) } + nueva,
                        campos = p.campos.filterKeys(propia) + listOfNotNull(fechaHoy?.let { nueva.clave(Diario.CAMPO_FECHA) to it }),
                        estilos = p.estilos.filterKeys(propia)
                    )
                }
            }
        }
        return nueva.id
    }

    /**
     * Hoja nueva después de [despuesDe], con orientación [horizontal] y la plantilla [plantilla]
     * a hoja completa (null = en blanco). La hoja donde se venía escribiendo no cambia.
     * [fechaHoy] llena su campo "fecha". @return su posición, o null si ya hay demasiadas hojas.
     */
    fun agregarHojaConPlantilla(despuesDe: Int, plantilla: PlantillaNativa?, horizontal: Boolean, fechaHoy: String?): Int? {
        val h = hojas ?: return null
        if (h.size >= Diario.MAX_PAGINAS) return null
        val posicion = (despuesDe + 1).coerceIn(0, h.size)
        val pl = plantilla?.let { PlantillaEnHoja(UUID.randomUUID().toString(), it) }
        val hoja = PaginaDiario(
            plantillas = listOfNotNull(pl),
            campos = if (pl != null && fechaHoy != null) mapOf(pl.clave(Diario.CAMPO_FECHA) to fechaHoy) else emptyMap(),
            horizontal = horizontal
        )
        cambiarHojas(inmediato = true) { it.toMutableList().apply { add(posicion, hoja) } }
        return posicion
    }

    /**
     * Corre el bloque [bloque] de la plantilla [id] (arrastre, en fracciones de la hoja). Queda al
     * menos en parte sobre la hoja. Un arrastre seguido es un solo paso de Deshacer.
     */
    fun moverBloque(hoja: Int, id: String, bloque: String, dx: Float, dy: Float) {
        cambiarHojas(clave = "bloque:$hoja:$id:$bloque") { lista ->
            lista.mapIndexed { i, p ->
                if (i != hoja) p
                else p.copy(plantillas = p.plantillas.map { pl ->
                    if (pl.id != id) pl
                    else {
                        val b = disenoDe(pl.tipo).bloques.firstOrNull { it.id == bloque } ?: return@map pl
                        val a = pl.bloques[bloque] ?: AjusteBloque()
                        val nuevo = a.copy(
                            dx = (a.dx + dx).coerceIn(-b.x - b.ancho + 0.08f, 0.92f - b.x),
                            dy = (a.dy + dy).coerceIn(-b.y - b.alto + 0.05f, 0.95f - b.y)
                        )
                        pl.copy(bloques = pl.bloques + (bloque to nuevo))
                    }
                })
            }
        }
    }

    /**
     * Quita el bloque [bloque] de la plantilla [id] con lo escrito y el formato de sus campos (se
     * puede deshacer). El resto de la plantilla queda igual.
     */
    fun quitarBloque(hoja: Int, id: String, bloque: String) {
        cambiarHojas(inmediato = true) { lista ->
            lista.mapIndexed { i, p ->
                val pl = p.plantillas.firstOrNull { it.id == id }
                if (i != hoja || pl == null) p
                else {
                    val claves = disenoDe(pl.tipo).bloques.firstOrNull { it.id == bloque }?.campos.orEmpty()
                        .flatMap { listOf(pl.clave(it.id), pl.clave(it.id + "_t")) }.toSet()
                    p.copy(
                        plantillas = p.plantillas.map {
                            if (it.id != id) it
                            else it.copy(bloques = it.bloques + (bloque to (it.bloques[bloque] ?: AjusteBloque()).copy(quitado = true)))
                        },
                        campos = p.campos - claves,
                        estilos = p.estilos - claves
                    )
                }
            }
        }
    }

    /** La plantilla [id] de la hoja [hoja] (null si ya no está). */
    fun plantillaEn(hoja: Int, id: String?): PlantillaEnHoja? =
        if (id == null) null else hojas?.getOrNull(hoja)?.plantillas?.firstOrNull { it.id == id }

    /** Mueve o cambia el tamaño de una plantilla de la hoja. Un arrastre seguido es un solo paso de Deshacer. */
    fun ajustarPlantilla(hoja: Int, id: String, clave: String, cambio: (PlantillaEnHoja) -> PlantillaEnHoja) {
        cambiarHojas(clave = "plantilla:$hoja:$id:$clave") { lista ->
            lista.mapIndexed { i, p ->
                if (i != hoja) p else p.copy(plantillas = p.plantillas.map { if (it.id == id) cambio(it).limitada() else it })
            }
        }
    }

    /** Quita una plantilla de la hoja con lo escrito en ella (se puede deshacer). */
    fun quitarPlantilla(hoja: Int, id: String) {
        val prefijo = "$id/"
        cambiarHojas(inmediato = true) { lista ->
            lista.mapIndexed { i, p ->
                if (i != hoja) p
                else p.copy(
                    plantillas = p.plantillas.filterNot { it.id == id },
                    campos = p.campos.filterKeys { !it.startsWith(prefijo) },
                    estilos = p.estilos.filterKeys { !it.startsWith(prefijo) }
                )
            }
        }
    }

    /**
     * Escribe o marca un campo de una plantilla (vacío = se borra). Escribir seguido es un solo
     * paso de Deshacer. El formato de partes del texto se mueve con lo escrito; lo nuevo toma
     * [pendiente] (o el de la letra anterior). [cursor]: dónde quedó el cursor (-1 = no se sabe).
     * [base]: el formato de la plantilla, por si el campo todavía no tiene uno propio.
     */
    fun editarCampo(
        hoja: Int, campo: String, valor: String,
        pendiente: FormatoTramo? = null, cursor: Int = -1, base: ElementoHoja? = null
    ) {
        val limpio = valor.take(Diario.MAX_CAMPO)
        cambiarHojas(clave = "campo:$hoja:$campo") { lista ->
            lista.mapIndexed { i, p ->
                if (i != hoja) p
                else {
                    val estilo = p.estilos[campo]
                    val anterior = p.campos[campo].orEmpty().let { if (it == Diario.ETIQUETA_VACIA) "" else it }
                    val tramos = Diario.ajustarTramos(estilo?.tramos.orEmpty(), anterior, limpio, pendiente, cursor)
                    val estilos = when {
                        estilo != null -> p.estilos + (campo to estilo.copy(tramos = tramos))
                        tramos.isNotEmpty() && base != null -> p.estilos + (campo to base.copy(id = campo, texto = "", tramos = tramos))
                        else -> p.estilos
                    }
                    // Una etiqueta (título, sección) borrada del todo queda vacía; los demás campos
                    // vacíos se quitan.
                    val campos = when {
                        limpio.isNotEmpty() -> p.campos + (campo to limpio)
                        esEtiquetaDe(p, campo) -> p.campos + (campo to Diario.ETIQUETA_VACIA)
                        else -> p.campos - campo
                    }
                    p.copy(campos = campos, estilos = estilos)
                }
            }
        }
    }

    /**
     * El campo [id] de la plantilla como un cuadro de texto (para la barra de edición): su formato
     * guardado, o [base] (el de la plantilla) si la persona no lo cambió, con el texto escrito.
     */
    fun estiloCampo(hoja: Int, id: String, base: ElementoHoja): ElementoHoja? {
        val p = hojas?.getOrNull(hoja) ?: return null
        if (p.plantillas.isEmpty()) return null
        // Sin nada escrito: el texto de la base (en las etiquetas, su texto original).
        val texto = when (val guardado = p.campos[id]) {
            null -> base.texto
            Diario.ETIQUETA_VACIA -> ""
            else -> guardado
        }
        return (p.estilos[id] ?: base).copy(id = id, texto = texto)
    }

    /** Cambia el formato del campo [id] (fuente, tamaño, color, negrita…). Se puede deshacer. */
    fun editarEstiloCampo(hoja: Int, id: String, base: ElementoHoja, clave: String?, cambio: (ElementoHoja) -> ElementoHoja) {
        cambiarHojas(clave = clave?.let { "estilo:$hoja:$id:$it" }) { lista ->
            lista.mapIndexed { i, p ->
                if (i != hoja || p.plantillas.isEmpty()) p
                else p.copy(estilos = p.estilos + (id to cambio(p.estilos[id] ?: base).limitado().copy(id = id, texto = "")))
            }
        }
    }

    /** Copia un texto (de un campo de plantilla) para Pegar en otro campo o en la hoja. */
    fun copiarTexto(el: ElementoHoja) {
        if (el.texto.isEmpty()) return
        portapapeles = el.copy(id = UUID.randomUUID().toString(), tipo = TipoElemento.TEXTO, x = 0.1f, y = 0.1f, ancho = 0.6f).limitado()
    }

    /** "Horario" en un campo de plantilla: agrega la fecha y hora al final de lo escrito. */
    fun insertarHorarioCampo(hoja: Int, id: String) {
        val actual = hojas?.getOrNull(hoja)?.campos?.get(id).orEmpty()
        val fecha = fechaHoraAhora()
        editarCampo(hoja, id, if (actual.isBlank()) fecha else actual.trimEnd() + " " + fecha)
    }

    private fun fechaHoraAhora(): String = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date())

    /** Pone el elemento encima de los demás ("Mover" → traer al frente). */
    fun traerAlFrente(hoja: Int, id: String) {
        val lista = hojas?.getOrNull(hoja)?.elementos ?: return
        val el = lista.firstOrNull { it.id == id } ?: return
        if (lista.lastOrNull()?.id == id) return
        cambiarElementos(hoja) { it.filterNot { e -> e.id == id } + el }
    }

    /**
     * Quita el elemento (se puede deshacer). Si es una imagen, su archivo se borra al cerrar el
     * libro, cuando ya ninguna hoja la usa (ver [cerrarLibro]).
     */
    fun quitarElemento(hoja: Int, id: String, registrar: Boolean = true) {
        if (elemento(hoja, id) == null) return
        cambiarElementos(hoja, inmediato = true, registrar = registrar) { it.filterNot { e -> e.id == id } }
    }

    /** Al deseleccionar: un cuadro de texto que quedó vacío no se conserva (no cuenta para Deshacer). */
    fun quitarSiVacio(hoja: Int, id: String) {
        val el = elemento(hoja, id) ?: return
        if (el.tipo == TipoElemento.TEXTO && el.texto.isBlank()) quitarElemento(hoja, id, registrar = false)
    }

    /** Agrega una hoja en blanco después de [despuesDe]. @return su posición, o null si ya hay demasiadas. */
    fun agregarHoja(despuesDe: Int): Int? {
        val h = hojas ?: return null
        if (h.size >= Diario.MAX_PAGINAS) return null
        val posicion = (despuesDe + 1).coerceIn(0, h.size)
        cambiarHojas { it.toMutableList().apply { add(posicion, PaginaDiario()) } }
        return posicion
    }

    /** Quita la hoja (si es la única, la deja en blanco). Se puede deshacer. */
    fun eliminarHoja(indice: Int) {
        val h = hojas ?: return
        if (indice !in h.indices) return
        val nuevas = if (h.size == 1) listOf(PaginaDiario()) else h.filterIndexed { i, _ -> i != indice }
        cambiarHojas(inmediato = true) { nuevas }
    }

    /**
     * Copia la imagen elegida en la galería a la carpeta privada del diario y la pone en la hoja
     * [indice], centrada y encima de lo demás. Se guarda enseguida (no espera al guardado
     * automático). [alTerminar] recibe el id del elemento nuevo, o null si falló.
     */
    fun agregarImagen(indice: Int, uri: Uri, alTerminar: (String?) -> Unit) {
        val de = cuenta ?: return
        val libro = libroId ?: return
        viewModelScope.launch {
            val importada = try {
                withContext(Dispatchers.IO) { AlmacenDiario.importarImagen(getApplication(), de, uri) }
            } catch (_: Exception) { // IOException o imagen con un formato que Android no entiende
                Log.w(TAG, "No se pudo copiar la imagen")
                null
            }
            val h = hojas
            // Mientras se copiaba, se pudo cerrar el libro o abrir otro.
            if (importada == null || de != cuenta || libroId != libro || h == null || indice !in h.indices) {
                if (importada != null) borrarImagenes(de, listOf(importada.first))
                alTerminar(null)
                return@launch
            }
            val (nombre, proporcion) = importada
            // 60 % del ancho, centrada; si es muy alta, más angosta para que quepa en la hoja.
            val ancho = 0.6f.coerceAtMost(0.8f / proporcion.coerceAtLeast(0.01f))
            val nueva = ElementoHoja(
                UUID.randomUUID().toString(), TipoElemento.IMAGEN,
                x = (1f - ancho) / 2f, y = 0.2f, ancho = ancho, imagen = nombre, proporcion = proporcion
            ).limitado()
            cambiarElementos(indice, inmediato = true, alGuardar = { bien -> alTerminar(if (bien) nueva.id else null) }) {
                it + nueva
            }
        }
    }

    // ───────── Fondos ─────────

    /** Pone un fondo dibujado en la hoja [hoja] (null = Blanco clásico: sin fondo). Se puede deshacer. */
    fun ponerFondo(hoja: Int, tipo: FondoNativo?) {
        cambiarHojas(inmediato = true) { lista ->
            lista.mapIndexed { i, p ->
                if (i != hoja) p
                else if (tipo == null) p.copy(fondo = null)
                // Cambiar de fondo conserva la opacidad elegida.
                else p.copy(fondo = FondoHoja(tipo = tipo, opacidad = p.fondo?.opacidad ?: 1f, mono = p.fondo?.mono ?: 1f))
            }
        }
    }

    /**
     * Moño del fondo (Papel vinotinto): su tamaño ([FondoHoja.MONO_MIN] a [FondoHoja.MONO_MAX]) o
     * 0 para quitarlo. Mover el control seguido es un solo paso de Deshacer.
     */
    fun monoFondo(hoja: Int, mono: Float) {
        cambiarHojas(clave = "fondo:$hoja:mono") { lista ->
            lista.mapIndexed { i, p ->
                if (i != hoja || p.fondo == null) p else p.copy(fondo = p.fondo.copy(mono = mono).limitado())
            }
        }
    }

    /** Opacidad del fondo de la hoja (10 % a 100 %). Mover el control seguido es un solo paso de Deshacer. */
    fun opacidadFondo(hoja: Int, opacidad: Float) {
        cambiarHojas(clave = "fondo:$hoja:opacidad") { lista ->
            lista.mapIndexed { i, p ->
                if (i != hoja || p.fondo == null) p else p.copy(fondo = p.fondo.copy(opacidad = opacidad).limitado())
            }
        }
    }

    /**
     * Copia la foto elegida en la galería a la carpeta privada del diario (reducida y sin EXIF,
     * como las fotos de las hojas) y la pone de fondo de la hoja [indice]. [alTerminar]: si se pudo.
     */
    fun fondoDeGaleria(indice: Int, uri: Uri, alTerminar: (Boolean) -> Unit) {
        val de = cuenta ?: return
        val libro = libroId ?: return
        viewModelScope.launch {
            val importada = try {
                withContext(Dispatchers.IO) { AlmacenDiario.importarImagen(getApplication(), de, uri) }
            } catch (_: Exception) {
                Log.w(TAG, "No se pudo copiar la imagen de fondo")
                null
            }
            val h = hojas
            if (importada == null || de != cuenta || libroId != libro || h == null || indice !in h.indices) {
                if (importada != null) borrarImagenes(de, listOf(importada.first))
                alTerminar(false)
                return@launch
            }
            // La foto anterior de fondo queda sin uso: se borra al cerrar el libro (así se puede deshacer).
            cambiarHojas(inmediato = true, alGuardar = alTerminar) { lista ->
                lista.mapIndexed { i, p ->
                    if (i != indice) p
                    // Una foto se lee mejor con el texto si arranca algo tenue.
                    else p.copy(fondo = FondoHoja(imagen = importada.first, opacidad = p.fondo?.opacidad ?: 0.6f))
                }
            }
        }
    }

    /** Archivo de una imagen de las hojas (null sin sesión). Leerlo fuera del hilo principal. */
    fun archivoImagen(nombre: String): File? =
        cuenta?.let { AlmacenDiario.archivoImagen(getApplication(), it, nombre) }

    /** Escribe ya lo pendiente (al salir del libro o al pasar la app a segundo plano). */
    fun guardarHojasYa() {
        if (guardadoPendiente?.isActive != true) return
        guardadoPendiente?.cancel()
        val id = libroId ?: return
        val h = hojas ?: return
        viewModelScope.launch { escribirHojas(id, h) }
    }

    // ───────── Categorías ─────────

    fun agregarCategoria(nombre: String, alTerminar: (Boolean) -> Unit) {
        val limpio = nombre.trim().take(Diario.MAX_CATEGORIA)
        if (limpio.isEmpty()) return
        val agregada = CategoriaDiario("c${System.currentTimeMillis()}", limpio)
        cambiar(alTerminar) { it.copy(categorias = it.categorias + agregada) }
    }

    // ───────── Notas rápidas ─────────

    /** Nombre que se muestra en las notas si la persona lo escribió en Journaling ("" = el del perfil). */
    var nombreNotas by mutableStateOf(PreferenciaNombreNotas.leer(app))
        private set

    fun fijarNombreNotas(nombre: String) {
        nombreNotas = nombre.trim().take(Diario.MAX_CATEGORIA * 2)
        PreferenciaNombreNotas.guardar(getApplication(), nombreNotas)
    }

    /** Cuenta del diario abierto: la foto de perfil general ([FotoPerfil]) es de esta cuenta. */
    val cuentaActual: String? get() = cuenta

    fun publicarNota(texto: String, animo: AnimoDiario?, foto: String?, alTerminar: (Boolean) -> Unit) {
        if (texto.isBlank() && foto == null) return
        val ahora = System.currentTimeMillis()
        cambiar(alTerminar) { Diario.publicarNota(it, texto, animo, ahora, foto) }
    }

    /**
     * Copia la foto elegida (galería o cámara) a la carpeta de imágenes del diario, para adjuntarla
     * a una nota. [alTerminar] recibe su nombre, o null si no se pudo leer.
     */
    fun importarFotoNota(uri: Uri, alTerminar: (String?) -> Unit) {
        val de = cuenta ?: return alTerminar(null)
        viewModelScope.launch {
            val nombre = try {
                withContext(Dispatchers.IO) { AlmacenDiario.importarImagen(getApplication(), de, uri).first }
            } catch (_: Exception) {
                Log.w(TAG, "No se pudo copiar la foto de la nota")
                null
            }
            if (nombre != null && de != cuenta) {
                borrarImagenes(de, listOf(nombre))
                alTerminar(null)
            } else {
                alTerminar(nombre)
            }
        }
    }

    /** La foto de una nota que no se guardó (se quitó o se canceló): se borra el archivo. */
    fun descartarFotoNota(nombre: String) {
        val de = cuenta ?: return
        if (datos?.notas?.any { it.foto == nombre } == true) return
        borrarImagenes(de, listOf(nombre))
    }

    fun cambiarAnimoNota(id: Long, animo: AnimoDiario?, alTerminar: (Boolean) -> Unit) {
        cambiar(alTerminar) { Diario.cambiarAnimoNota(it, id, animo) }
    }

    fun eliminarNota(id: Long, alTerminar: (Boolean) -> Unit) {
        val foto = datos?.notas?.firstOrNull { it.id == id }?.foto
        val de = cuenta
        cambiar({ bien ->
            // Ya guardado sin la nota: su foto se puede borrar.
            if (bien && foto != null && de != null) borrarImagenes(de, listOf(foto))
            alTerminar(bien)
        }) { Diario.eliminarNota(it, id) }
    }

    // ───────── Toma de agua y Mis ahorros ─────────

    // Lo último que pidió guardar cada pantalla, mientras se escribe: si la pantalla se vuelve a
    // armar (p. ej. al girar) antes de terminar, arranca con esto y no con lo anterior.
    private var aguaPendiente: AguaDiario? = null
    private var alcanciaPendiente: AlcanciaDiario? = null
    private var libroFijoPendiente: LibroFijo? = null

    val aguaActual: AguaDiario get() = aguaPendiente ?: datos?.agua ?: AguaDiario()
    val alcanciaActual: AlcanciaDiario get() = alcanciaPendiente ?: datos?.alcancia ?: AlcanciaDiario()

    val libroFijoActual: LibroFijo get() = libroFijoPendiente ?: datos?.libroFijo ?: LibroFijo()

    /** Libro por defecto: título, color y lo llenado en sus páginas (nunca se elimina). */
    fun guardarLibroFijo(libro: LibroFijo, alTerminar: (Boolean) -> Unit = {}) {
        libroFijoPendiente = libro
        guardarSeccion(alTerminar, soltar = { if (libroFijoPendiente == libro) libroFijoPendiente = null }) {
            it.copy(libroFijo = libro)
        }
    }

    fun guardarAgua(agua: AguaDiario, alTerminar: (Boolean) -> Unit = {}) {
        aguaPendiente = agua
        guardarSeccion(alTerminar, soltar = { if (aguaPendiente == agua) aguaPendiente = null }) { it.copy(agua = agua) }
    }

    fun guardarAlcancia(alcancia: AlcanciaDiario, alTerminar: (Boolean) -> Unit = {}) {
        alcanciaPendiente = alcancia
        guardarSeccion(alTerminar, soltar = { if (alcanciaPendiente == alcancia) alcanciaPendiente = null }) {
            it.copy(alcancia = alcancia)
        }
    }

    /**
     * Como [cambiar], pero sin descartar el pedido si hay otro guardado en curso: estas pantallas
     * guardan seguido (al soltar la barra, al echar dinero) y cada pedido espera su turno en orden.
     */
    private fun guardarSeccion(alTerminar: (Boolean) -> Unit, soltar: () -> Unit, cambio: (DatosDiario) -> DatosDiario) {
        val de = cuenta ?: return soltar()
        viewModelScope.launch {
            turno.withLock {
                val actuales = datos
                if (de != cuenta || actuales == null) return@withLock soltar()
                val nuevos = cambio(actuales)
                val bien = try {
                    withContext(Dispatchers.IO) { AlmacenDiario.escribir(getApplication(), de, nuevos) }
                    true
                } catch (_: IOException) {
                    Log.w(TAG, "No se pudo guardar agua/ahorros")
                    false
                }
                if (de != cuenta) return@withLock soltar()
                if (bien) datos = nuevos
                soltar()
                alTerminar(bien)
            }
        }
    }

    /** Cambia solo el nombre de la categoría [id] (también "Personal" y "Trabajo"); el id no cambia. */
    fun renombrarCategoria(id: String, nombre: String, alTerminar: (Boolean) -> Unit) {
        cambiar(alTerminar) { Diario.renombrarCategoria(it, id, nombre) }
    }

    /** Ojito de Organizar: oculta o muestra los diarios de la categoría [id] (no los borra ni los mueve). */
    fun alternarOcultaCategoria(id: String, alTerminar: (Boolean) -> Unit) {
        cambiar(alTerminar) { Diario.alternarOcultaCategoria(it, id) }
    }

    fun eliminarCategoria(id: String, alTerminar: (Boolean) -> Unit) {
        cambiar(alTerminar) { Diario.eliminarCategoria(it, id) }
    }

    // ───────── Interno ─────────

    private fun cambiarElementos(
        hoja: Int,
        inmediato: Boolean = false,
        guardar: Boolean = true,
        registrar: Boolean = true,
        clave: String? = null,
        alGuardar: (Boolean) -> Unit = {},
        cambio: (List<ElementoHoja>) -> List<ElementoHoja>
    ) {
        cambiarHojas(inmediato, alGuardar, guardar, registrar, clave) { h ->
            h.mapIndexed { i, p -> if (i == hoja) p.copy(elementos = cambio(p.elementos)) else p }
        }
    }

    /** Copia de [el] con id nuevo; si es imagen, también copia su archivo (en segundo plano). */
    private fun copiaDe(el: ElementoHoja, desplazar: Boolean, alListo: (ElementoHoja?) -> Unit) {
        val base = el.copy(
            id = UUID.randomUUID().toString(),
            x = if (desplazar) el.x + 0.04f else el.x,
            y = if (desplazar) el.y + 0.04f else el.y,
            bloqueado = false
        ).limitado()
        val audio = el.audio
        if (el.imagen == null && audio != null) {
            // Nota de voz: su propia copia del archivo (borrar una no deja muda a la otra).
            val de = cuenta ?: return alListo(null)
            viewModelScope.launch {
                val nombre = try {
                    withContext(Dispatchers.IO) { AlmacenDiario.copiarAudio(getApplication(), de, audio) }
                } catch (_: IOException) {
                    Log.w(TAG, "No se pudo copiar la nota de voz")
                    null
                }
                alListo(if (nombre != null && de == cuenta) base.copy(audio = nombre) else null)
            }
            return
        }
        val imagen = el.imagen ?: return alListo(base)
        val de = cuenta ?: return alListo(null)
        viewModelScope.launch {
            val nombre = try {
                withContext(Dispatchers.IO) { AlmacenDiario.copiarImagen(getApplication(), de, imagen) }
            } catch (_: IOException) {
                Log.w(TAG, "No se pudo copiar la imagen")
                null
            }
            alListo(if (nombre != null && de == cuenta) base.copy(imagen = nombre) else null)
        }
    }

    /**
     * Cambia las hojas en pantalla al instante y programa su guardado: tras una pausa corta al
     * escribir (no se escribe el disco con cada letra) o enseguida si [inmediato].
     */
    private fun cambiarHojas(
        inmediato: Boolean = false,
        alGuardar: (Boolean) -> Unit = {},
        guardar: Boolean = true,
        registrar: Boolean = true,
        clave: String? = null,
        cambio: (List<PaginaDiario>) -> List<PaginaDiario>
    ) {
        val id = libroId ?: return
        val actuales = hojas ?: return
        val nuevas = cambio(actuales)
        if (nuevas == actuales) return
        if (registrar) registrarHistorial(actuales, clave)
        hojas = nuevas
        // Un cuadro de texto recién creado y vacío no hace falta guardarlo todavía.
        if (!guardar) return
        guardadoPendiente?.cancel()
        if (inmediato) {
            // No se cancela con lo que se escriba después: su [alGuardar] (p. ej. borrar la imagen
            // quitada) debe llegar. Las escrituras van en fila (turno), cada una con lo último.
            val ahora = hojas ?: return
            viewModelScope.launch { alGuardar(escribirHojas(id, ahora)) }
        } else {
            guardadoPendiente = viewModelScope.launch {
                delay(PAUSA_GUARDADO_MS)
                // Se guarda lo último que haya en pantalla en ese momento.
                alGuardar(escribirHojas(id, hojas ?: return@launch))
            }
        }
    }

    /** Escribe las hojas del diario [id] sobre lo último guardado. @return true si quedó en disco. */
    private suspend fun escribirHojas(id: Long, nuevas: List<PaginaDiario>): Boolean {
        val de = cuenta ?: return false
        return turno.withLock {
            val actuales = datos
            val e = actuales?.entradas?.firstOrNull { it.id == id }
            if (de != cuenta || actuales == null || e == null) return@withLock false
            if (e.paginas == nuevas) return@withLock true
            val guardados = Diario.guardar(actuales, e.copy(paginas = nuevas, editadaMs = System.currentTimeMillis()))
            val bien = try {
                withContext(Dispatchers.IO) { AlmacenDiario.escribir(getApplication(), de, guardados) }
                true
            } catch (_: IOException) {
                Log.w(TAG, "No se pudieron guardar las hojas")
                false
            }
            if (bien && de == cuenta) datos = guardados
            errorHojas = !bien
            bien
        }
    }

    private fun borrarImagenes(de: String, nombres: List<String>) {
        viewModelScope.launch(Dispatchers.IO) { AlmacenDiario.borrarImagenes(getApplication(), de, nombres) }
    }

    private fun fijarLibro(id: Long?) {
        libroId = id
        estado[K_LIBRO] = id
        if (id == null) {
            hojas = null
            errorHojas = false
        }
    }

    /** Primero se escribe en el disco; la pantalla cambia solo si se guardó de verdad. */
    private fun cambiar(alTerminar: (Boolean) -> Unit, cambio: (DatosDiario) -> DatosDiario) {
        val de = cuenta ?: return
        if (guardando) return
        guardando = true
        viewModelScope.launch {
            try {
                turno.withLock {
                    // Sin haber leído lo guardado (datos null) no se escribe: se perdería.
                    val actuales = datos
                    if (de != cuenta || actuales == null) return@withLock
                    val nuevos = cambio(actuales)
                    val bien = try {
                        withContext(Dispatchers.IO) { AlmacenDiario.escribir(getApplication(), de, nuevos) }
                        true
                    } catch (_: IOException) {
                        Log.w(TAG, "No se pudo guardar el diario")
                        false
                    }
                    if (de != cuenta) return@withLock
                    if (bien) datos = nuevos
                    alTerminar(bien)
                }
            } finally {
                guardando = false
            }
        }
    }

    private fun fijarCreador(c: CreadorDiario?) {
        creador = c
        estado[K_C_ID] = c?.id
        estado[K_C_TITULO] = c?.titulo
        estado[K_C_CATEGORIA] = c?.categoria
        estado[K_C_ANIMO] = c?.animo?.id
        estado[K_C_ESTILO] = c?.portada?.estilo?.id
        estado[K_C_COLOR] = c?.portada?.color
        estado[K_C_FUENTE] = c?.portada?.fuente?.id
        estado[K_C_X] = c?.portada?.tituloX
        estado[K_C_Y] = c?.portada?.tituloY
        estado[K_C_GIRO] = c?.portada?.giro
        estado[K_C_ESCALA] = c?.portada?.escala
    }

    private fun restaurarCreador(): CreadorDiario? {
        val id = estado.get<Long>(K_C_ID) ?: return null
        return CreadorDiario(
            id = id,
            titulo = estado.get<String>(K_C_TITULO).orEmpty(),
            categoria = estado.get<String>(K_C_CATEGORIA) ?: Diario.PERSONAL,
            animo = AnimoDiario.deId(estado.get<String>(K_C_ANIMO)),
            portada = PortadaDiario(
                estilo = EstiloPortada.deId(estado.get<String>(K_C_ESTILO)) ?: EstiloPortada.CLASICO,
                color = estado.get<Long>(K_C_COLOR) ?: Diario.PALETA_PORTADA.first(),
                fuente = FuenteDiario.deId(estado.get<String>(K_C_FUENTE)) ?: FuenteDiario.PREDETERMINADA,
                tituloX = estado.get<Float>(K_C_X) ?: 0f,
                tituloY = estado.get<Float>(K_C_Y) ?: 0f,
                giro = estado.get<Float>(K_C_GIRO) ?: PortadaDiario.GIRO_INICIAL,
                escala = estado.get<Float>(K_C_ESCALA) ?: 1f
            ).limitada()
        )
    }

    private companion object {
        const val TAG = "Diario"
        const val K_CUENTA = "diario_cuenta"
        const val K_LIBRO = "diario_libro"
        /** Pausa sin escribir antes de guardar las hojas. */
        const val PAUSA_GUARDADO_MS = 700L
        const val AGRUPAR_CAMBIOS_MS = 1_000L
        const val MAX_HISTORIAL = 60
        const val K_C_ID = "diario_creador_id"
        const val K_C_TITULO = "diario_creador_titulo"
        const val K_C_CATEGORIA = "diario_creador_categoria"
        const val K_C_ANIMO = "diario_creador_animo"
        const val K_C_ESTILO = "diario_creador_estilo"
        const val K_C_COLOR = "diario_creador_color"
        const val K_C_FUENTE = "diario_creador_fuente"
        const val K_C_X = "diario_creador_x"
        const val K_C_Y = "diario_creador_y"
        const val K_C_GIRO = "diario_creador_giro"
        const val K_C_ESCALA = "diario_creador_escala"
    }
}
