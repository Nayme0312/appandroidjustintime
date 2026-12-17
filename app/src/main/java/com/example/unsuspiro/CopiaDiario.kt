package com.example.unsuspiro

import android.content.Context
import android.graphics.BitmapFactory
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** El archivo elegido no es una copia de Journaling (o está dañado). */
class CopiaNoValida : IOException("Copia de Journaling no válida")

/** Resultado de exportar o importar, para el aviso de Ajustes. */
sealed interface ResultadoCopia {
    data class Exportada(val diarios: Int, val fotos: Int) : ResultadoCopia
    data class Importada(val diarios: Int, val fotos: Int) : ResultadoCopia
    data object NoValida : ResultadoCopia
    data object Error : ResultadoCopia
}

/**
 * Copia de seguridad de Journaling en UN solo archivo .zip, para pasarla a otro teléfono:
 * - `info.json`: formato, versión, fecha y cantidad de diarios.
 * - `journaling.json`: todo lo de la cuenta tal como se guarda ([Diario.aJson]): libros, portadas,
 *   hojas, textos, stickers, trazos, formas, plantillas propias, colores y paletas.
 * - `img/<nombre>`: las fotos que usa alguna hoja (fotos, fondos, fotos de plantillas) y sus notas de voz (.m4a).
 *
 * El archivo NO va cifrado: quien lo tenga puede leer los diarios. Por eso Ajustes pide el PIN de
 * Journaling antes de crearlo, y la persona decide dónde lo guarda.
 *
 * Usa disco: llamar fuera del hilo principal.
 */
object CopiaDiario {
    const val FORMATO = "jit-journaling"
    const val VERSION = 1
    const val TIPO_MIME = "application/zip"
    /** Tipos con los que los gestores de archivos suelen marcar un .zip. */
    val TIPOS_AL_ABRIR = arrayOf("application/zip", "application/x-zip-compressed", "application/x-zip", "application/octet-stream")

    private const val ARCHIVO_INFO = "info.json"
    private const val ARCHIVO_DATOS = "journaling.json"
    private const val CARPETA_IMG = "img/"

    // Topes al importar: un archivo extraño o malicioso no puede llenar el teléfono.
    private const val MAX_INFO = 64L * 1024
    private const val MAX_JSON = 64L * 1024 * 1024
    private const val MAX_IMAGEN = 30L * 1024 * 1024
    private const val MAX_TOTAL = 2L * 1024 * 1024 * 1024
    /** Solo nombres simples (los de la app son UUID.jpg): nunca rutas como "../". */
    private val NOMBRE_VALIDO = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,99}")

    /** "JustInTime-Journaling-2026-12-16.zip" */
    fun nombreSugerido(ahoraMs: Long = System.currentTimeMillis()): String =
        "JustInTime-Journaling-" + SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(ahoraMs)) + ".zip"

    /** Todas las fotos que usan los diarios, las plantillas propias y las notas rápidas. */
    fun imagenesUsadas(datos: DatosDiario): Set<String> =
        (datos.entradas.flatMap(Diario::imagenesDe) + datos.plantillas.flatMap { it.hoja.archivos } + Diario.fotosDeNotas(datos)).toSet()

    // ───────── Exportar ─────────

    /** Escribe la copia en [salida]. @return cuántos diarios y fotos se guardaron. */
    fun exportar(context: Context, cuenta: String, datos: DatosDiario, salida: OutputStream): ResultadoCopia.Exportada {
        var fotos = 0
        ZipOutputStream(BufferedOutputStream(salida)).use { zip ->
            val info = JSONObject()
                .put("formato", FORMATO)
                .put("version", VERSION)
                .put("creado", System.currentTimeMillis())
                .put("diarios", datos.entradas.size)
            zip.putNextEntry(ZipEntry(ARCHIVO_INFO))
            zip.write(info.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(ARCHIVO_DATOS))
            zip.write(Diario.aJson(datos).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            imagenesUsadas(datos).sorted().forEach { nombre ->
                val archivo = AlmacenDiario.archivoImagen(context, cuenta, nombre)
                if (!archivo.isFile) return@forEach // ya no estaba: la hoja la muestra vacía igual que aquí
                zip.putNextEntry(ZipEntry(CARPETA_IMG + archivo.name))
                archivo.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                fotos++
            }
        }
        return ResultadoCopia.Exportada(datos.entradas.size, fotos)
    }

    // ───────── Importar ─────────

    /**
     * Copia leída y comprobada: [datos] y sus fotos, todavía en una carpeta temporal. Después de
     * guardar los datos, [instalarFotos] las pasa a la carpeta de la cuenta; si algo falla,
     * [descartar] borra la carpeta temporal.
     */
    class CopiaLeida internal constructor(val datos: DatosDiario, private val temporal: File) {
        val fotos: Int get() = temporal.listFiles()?.size ?: 0

        /** Pasa las fotos a la carpeta de la cuenta. Una con el mismo nombre ya está: se deja la que hay. */
        fun instalarFotos(context: Context, cuenta: String) {
            try {
                temporal.listFiles()?.forEach { f ->
                    val destino = AlmacenDiario.archivoImagen(context, cuenta, f.name)
                    destino.parentFile?.mkdirs()
                    if (destino.exists()) {
                        f.delete()
                    } else if (!f.renameTo(destino)) {
                        f.copyTo(destino)
                        f.delete()
                    }
                }
            } finally {
                descartar()
            }
        }

        fun descartar() {
            temporal.deleteRecursively()
        }
    }

    /**
     * Lee y comprueba la copia de [entrada]. Las fotos quedan en una carpeta temporal dentro del
     * almacenamiento privado de Journaling (nunca en la de la cuenta hasta [CopiaLeida.instalarFotos]).
     * @throws CopiaNoValida si no es una copia de Journaling o está dañada.
     * @throws IOException si no se pudo leer o escribir.
     */
    fun leer(context: Context, cuenta: String, entrada: InputStream): CopiaLeida {
        val temporal = File(File(context.noBackupFilesDir, "diario"), "importando-" + AlmacenDiario.resumenCuenta(cuenta))
        temporal.deleteRecursively()
        if (!temporal.mkdirs()) throw IOException("No se pudo preparar la importación")
        try {
            var json: String? = null
            var total = 0L
            ZipInputStream(BufferedInputStream(entrada)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    when {
                        e.name == ARCHIVO_INFO -> {
                            val info = String(leerConTope(zip, MAX_INFO), Charsets.UTF_8)
                            val formato = try { JSONObject(info).optString("formato") } catch (_: JSONException) { "" }
                            if (formato != FORMATO) throw CopiaNoValida()
                        }
                        e.name == ARCHIVO_DATOS -> json = String(leerConTope(zip, MAX_JSON), Charsets.UTF_8)
                        e.name.startsWith(CARPETA_IMG) -> {
                            val nombre = e.name.removePrefix(CARPETA_IMG)
                            if (!NOMBRE_VALIDO.matches(nombre)) continue
                            val destino = File(temporal, nombre)
                            total += FileOutputStream(destino).use { copiarConTope(zip, it, MAX_IMAGEN) }
                            if (total > MAX_TOTAL) throw CopiaNoValida()
                        }
                        else -> Unit // otro archivo: se ignora
                    }
                }
            }
            val datos = try {
                Diario.desdeJson(json ?: throw CopiaNoValida())
            } catch (_: JSONException) {
                throw CopiaNoValida()
            }
            // Solo se conservan las fotos (y notas de voz) que usa la copia y que de verdad lo son.
            val usadas = imagenesUsadas(datos)
            temporal.listFiles()?.forEach { f ->
                if (f.name !in usadas || !(esImagen(f) || esNotaDeVoz(f))) f.delete()
            }
            return CopiaLeida(datos, temporal)
        } catch (e: Exception) {
            temporal.deleteRecursively()
            throw when (e) {
                is IOException -> e
                // ZipInputStream lanza IllegalArgumentException con nombres mal codificados.
                else -> CopiaNoValida()
            }
        }
    }

    /**
     * Junta la copia con lo que ya hay en este teléfono, sin borrar nada de lo propio. Un diario
     * con el mismo id (su hora de creación: es el mismo diario) se reemplaza por el de la copia;
     * los demás se agregan. Categorías y plantillas propias se suman por id; colores sin repetir.
     */
    fun combinar(actual: DatosDiario, copia: DatosDiario): DatosDiario {
        val idsCopia = copia.entradas.map { it.id }.toSet()
        val categorias = actual.categorias +
            copia.categorias.filter { c -> actual.categorias.none { it.id == c.id } }
        val plantillas = (actual.plantillas + copia.plantillas.filter { p -> actual.plantillas.none { it.id == p.id } })
            .take(Diario.MAX_PLANTILLAS)
        val paletas = if (actual.paletas.isEmpty()) copia.paletas
        else actual.paletas + copia.paletas.filter { p -> actual.paletas.none { it.nombre == p.nombre } }
        val idsNotasCopia = copia.notas.map { it.id }.toSet()
        return actual.copy(
            // Notas rápidas: igual que los diarios (misma id = la de la copia).
            notas = (actual.notas.filterNot { it.id in idsNotasCopia } + copia.notas)
                .sortedBy { it.creadaMs }.takeLast(Diario.MAX_NOTAS),
            entradas = actual.entradas.filterNot { it.id in idsCopia } + copia.entradas,
            // Agua y alcancía: lo de este teléfono manda; la copia solo llena lo que aquí no se usó.
            agua = if (actual.agua == AguaDiario()) copia.agua else actual.agua,
            alcancia = if (actual.alcancia == AlcanciaDiario()) copia.alcancia else actual.alcancia,
            libroFijo = LibroFijo.combinar(actual.libroFijo, copia.libroFijo),
            categorias = categorias,
            coloresGuardados = (actual.coloresGuardados + copia.coloresGuardados).distinct().take(Diario.MAX_COLORES_GUARDADOS),
            paletas = paletas,
            plantillas = plantillas,
            // Si aquí ya se renombró Personal/Trabajo, se respeta; si no, toma el de la copia.
            nombresPredeterminadas = copia.nombresPredeterminadas + actual.nombresPredeterminadas,
            // Lo que aquí ya se ve u oculta se respeta; de la copia solo las categorías que llegan nuevas.
            categoriasOcultas = actual.categoriasOcultas +
                copia.categoriasOcultas.filter { id -> copia.categorias.any { it.id == id } && actual.categorias.none { it.id == id } }
        )
    }

    private fun leerConTope(entrada: InputStream, tope: Long): ByteArray =
        ByteArrayOutputStream().also { copiarConTope(entrada, it, tope) }.toByteArray()

    /** Copia hasta [tope] bytes; si hay más, la copia no es válida. @return bytes copiados. */
    private fun copiarConTope(entrada: InputStream, salida: OutputStream, tope: Long): Long {
        val bufer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = entrada.read(bufer)
            if (n < 0) break
            total += n
            if (total > tope) throw CopiaNoValida()
            salida.write(bufer, 0, n)
        }
        return total
    }

    /** Nota de voz de las hojas: .m4a con la marca "ftyp" de MPEG-4 al principio. */
    private fun esNotaDeVoz(f: File): Boolean {
        if (!f.name.endsWith(".m4a", ignoreCase = true)) return false
        val cabecera = ByteArray(8)
        val leidos = try { f.inputStream().use { it.read(cabecera) } } catch (_: IOException) { -1 }
        return leidos == 8 && String(cabecera, 4, 4, Charsets.US_ASCII) == "ftyp"
    }

    private fun esImagen(f: File): Boolean {
        val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, medidas)
        return medidas.outWidth > 0 && medidas.outHeight > 0
    }
}
