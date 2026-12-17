package com.example.unsuspiro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.AtomicFile
import android.util.LruCache
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.max
import kotlin.math.sqrt

/** Qué es un elemento de la hoja. [id] es lo que se guarda: no cambiarlo. */
enum class TipoElemento(val id: String) {
    TEXTO("texto"),
    IMAGEN("imagen"),
    /** Figura geométrica (ver [FormaDiario]); su [ElementoHoja.color] es el del trazo. */
    FORMA("forma"),
    /**
     * Sticker libre: uno de la app dibujado en código ([StickerNativo]) o un emoji sacado de un
     * texto (ver [ElementoHoja.sticker]). Se mueve, se agranda y se gira ([ElementoHoja.giro]).
     */
    STICKER("sticker"),
    /**
     * Tarjeta de música (reproductor): canción, artista, nota y estilo en [ElementoHoja.musica];
     * su portada, si la persona eligió una foto, en [ElementoHoja.imagen].
     */
    MUSICA("musica"),
    /**
     * Nota de voz grabada en la hoja: el archivo (en la carpeta del diario de la cuenta) va en
     * [ElementoHoja.audio] y su duración en [ElementoHoja.duracionMs]. Se mueve y se agranda.
     */
    AUDIO("audio");

    companion object {
        fun deId(id: String?): TipoElemento? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Algo colocado libremente sobre una hoja: un cuadro de texto o una imagen.
 *
 * [x] e [y] son la esquina superior izquierda y [ancho] el ancho, todo en fracciones del ancho
 * y del alto de la hoja: así se ve igual en cualquier pantalla. [imagen] es el nombre del
 * archivo (ver [AlmacenDiario.archivoImagen]) y [proporcion] su alto / ancho, para reservarle
 * el lugar antes de cargarla.
 *
 * El formato de los textos ([tamano] en sp, [color], [fuente], negrita, etc.) se aplica al cuadro
 * completo. [opacidad] (0 a 1), [bloqueado] (no se mueve ni se edita) y [enlace] (https) sirven
 * para textos e imágenes.
 */
data class ElementoHoja(
    val id: String,
    val tipo: TipoElemento,
    val x: Float,
    val y: Float,
    val ancho: Float,
    val texto: String = "",
    val imagen: String? = null,
    val proporcion: Float = 0.75f,
    val tamano: Float = TAMANO_INICIAL,
    val color: Long = COLOR_INICIAL,
    val fuente: FuenteDiario = FuenteDiario.PREDETERMINADA,
    val negrita: Boolean = false,
    val cursiva: Boolean = false,
    val subrayado: Boolean = false,
    val tachado: Boolean = false,
    val resaltado: Boolean = false,
    val alineacion: AlineacionTexto = AlineacionTexto.IZQUIERDA,
    val vinetas: Boolean = false,
    val opacidad: Float = 1f,
    val bloqueado: Boolean = false,
    val enlace: String? = null,
    /** Solo en [TipoElemento.FORMA]: la figura; su contorno usa [color]. */
    val forma: FormaDiario? = null,
    /** Relleno de la forma (ARGB); null = sin relleno (transparente). */
    val relleno: Long? = null,
    /** Grosor del contorno de la forma, en dp. */
    val grosorTrazo: Float = GROSOR_TRAZO_INICIAL,
    /**
     * Formato de partes del texto (negrita, color… de solo unas letras), encima del formato del
     * cuadro completo. Sin tramos = todo el texto con el formato del cuadro.
     */
    val tramos: List<TramoTexto> = emptyList(),
    /**
     * Solo en [TipoElemento.STICKER]: el id de un [StickerNativo] o [Diario.PREFIJO_EMOJI] + el
     * emoji (ver [Diario.stickerValido]).
     */
    val sticker: String? = null,
    /** Giro en grados (-180 a 180), por ahora solo de los stickers. */
    val giro: Float = 0f,
    /** Solo en [TipoElemento.MUSICA]: lo que muestra la tarjeta. */
    val musica: DatosMusica? = null,
    /** Solo en [TipoElemento.AUDIO]: nombre del archivo de la nota de voz (nunca una ruta). */
    val audio: String? = null,
    /** Duración de la nota de voz, en milisegundos. */
    val duracionMs: Long = 0
) {
    companion object {
        const val TAMANO_INICIAL = 16f
        const val TAMANO_MIN = 8f
        const val TAMANO_MAX = 72f
        const val COLOR_INICIAL = 0xFF242424
        const val GROSOR_TRAZO_INICIAL = 3f
        const val GROSOR_TRAZO_MIN = 0.5f
        const val GROSOR_TRAZO_MAX = 16f
    }

    /** Deja el elemento al menos en parte sobre la hoja y en tamaños usables. */
    fun limitado(): ElementoHoja {
        val (minAncho, maxAncho) = when (tipo) {
            TipoElemento.IMAGEN -> 0.15f to 1.5f
            TipoElemento.FORMA -> 0.05f to 1.5f
            TipoElemento.STICKER -> 0.06f to 1.2f
            TipoElemento.MUSICA -> 0.4f to 1f
            TipoElemento.AUDIO -> 0.35f to 1f
            TipoElemento.TEXTO -> 0.2f to 1f
        }
        val a = ancho.coerceIn(minAncho, maxAncho)
        return copy(
            ancho = a,
            x = x.coerceIn(-a + 0.1f, 0.9f),
            y = y.coerceIn(-0.05f, 0.95f),
            tamano = tamano.coerceIn(TAMANO_MIN, TAMANO_MAX),
            texto = texto.take(Diario.MAX_TEXTO),
            proporcion = proporcion.coerceIn(0.05f, 20f),
            opacidad = opacidad.coerceIn(0f, 1f),
            grosorTrazo = grosorTrazo.coerceIn(GROSOR_TRAZO_MIN, GROSOR_TRAZO_MAX),
            giro = if (giro.isFinite()) (giro + 180f).mod(360f) - 180f else 0f,
            musica = musica?.limitada(),
            duracionMs = duracionMs.coerceIn(0, Diario.MAX_AUDIO_MS)
        )
    }
}

/**
 * Lo que muestra una tarjeta de música: [titulo] de la canción, [artista], una [nota] opcional
 * y el [estilo] de la portada cuando no hay foto (ver [EstiloMusica]).
 */
data class DatosMusica(
    val titulo: String = "",
    val artista: String = "",
    val nota: String = "",
    val estilo: EstiloMusica = EstiloMusica.ATARDECER
) {
    fun limitada(): DatosMusica = copy(
        titulo = titulo.take(MAX_LINEA).trim(),
        artista = artista.take(MAX_LINEA).trim(),
        nota = nota.take(MAX_NOTA).trim()
    )

    companion object {
        const val MAX_LINEA = 60
        const val MAX_NOTA = 120
    }
}

/** Alto de la tarjeta de nota de voz respecto de su ancho. */
internal const val PROPORCION_AUDIO = 0.3f

/** Alto de la tarjeta de música respecto de su ancho. */
internal const val PROPORCION_MUSICA = 0.42f

/** Colores de la portada y del acento de la tarjeta de música. [id] es lo que se guarda. */
enum class EstiloMusica(val id: String) {
    ATARDECER("atardecer"), OCEANO("oceano"), BOSQUE("bosque"), LAVANDA("lavanda"), NOCHE("noche");

    companion object {
        fun deId(id: String?): EstiloMusica = entries.firstOrNull { it.id == id } ?: ATARDECER
    }
}

/** Grupos del panel "Stickers". */
enum class CategoriaSticker { ANIMALES, ROSAS, FIGURAS }

/**
 * Stickers de la app, dibujados en código (StickersDiario.kt): no pesan en el APK. [id] es lo
 * que se guarda: no cambiarlo. [proporcion] es su alto / ancho.
 */
enum class StickerNativo(val id: String, val categoria: CategoriaSticker, val proporcion: Float = 1f) {
    GATO("gato", CategoriaSticker.ANIMALES),
    PERRO("perro", CategoriaSticker.ANIMALES),
    CONEJO("conejo", CategoriaSticker.ANIMALES),
    OSO("oso", CategoriaSticker.ANIMALES),
    PANDA("panda", CategoriaSticker.ANIMALES),
    POLLITO("pollito", CategoriaSticker.ANIMALES),
    MARIQUITA("mariquita", CategoriaSticker.ANIMALES),
    MARIPOSA("mariposa", CategoriaSticker.ANIMALES),
    ROSA_ROJA("rosa_roja", CategoriaSticker.ROSAS),
    ROSA_ROSADA("rosa_rosada", CategoriaSticker.ROSAS),
    RAMO("ramo", CategoriaSticker.ROSAS),
    TULIPAN("tulipan", CategoriaSticker.ROSAS),
    MARGARITA("margarita", CategoriaSticker.ROSAS),
    GIRASOL("girasol", CategoriaSticker.ROSAS),
    CORAZON("corazon", CategoriaSticker.FIGURAS),
    ESTRELLA("estrella", CategoriaSticker.FIGURAS),
    NUBE("nube", CategoriaSticker.FIGURAS, 0.7f),
    ARCOIRIS("arcoiris", CategoriaSticker.FIGURAS, 0.62f),
    LUNA("luna", CategoriaSticker.FIGURAS),
    SOL("sol", CategoriaSticker.FIGURAS),
    DESTELLO("destello", CategoriaSticker.FIGURAS),
    RAYO("rayo", CategoriaSticker.FIGURAS);

    companion object {
        fun deId(id: String?): StickerNativo? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Formato de una parte del texto. Cada valor null = el del cuadro completo; true/false lo
 * cambia solo en esa parte (p. ej. negrita = false quita la negrita de unas letras de un
 * cuadro en negrita). [color] en ARGB.
 */
data class FormatoTramo(
    val negrita: Boolean? = null,
    val cursiva: Boolean? = null,
    val subrayado: Boolean? = null,
    val tachado: Boolean? = null,
    val resaltado: Boolean? = null,
    val color: Long? = null
)

/** Las letras [inicio] (incluida) a [fin] (sin incluir) del texto, con su [formato]. */
data class TramoTexto(val inicio: Int, val fin: Int, val formato: FormatoTramo)

/** Formatos de sí o no que se pueden dar a una parte del texto. */
enum class RasgoTexto {
    NEGRITA, CURSIVA, SUBRAYADO, TACHADO, RESALTADO;

    /** El valor en [f] (null = el del cuadro). */
    fun en(f: FormatoTramo): Boolean? = when (this) {
        NEGRITA -> f.negrita
        CURSIVA -> f.cursiva
        SUBRAYADO -> f.subrayado
        TACHADO -> f.tachado
        RESALTADO -> f.resaltado
    }

    /** El valor del cuadro completo. */
    fun en(el: ElementoHoja): Boolean = when (this) {
        NEGRITA -> el.negrita
        CURSIVA -> el.cursiva
        SUBRAYADO -> el.subrayado
        TACHADO -> el.tachado
        RESALTADO -> el.resaltado
    }

    fun con(f: FormatoTramo, v: Boolean?): FormatoTramo = when (this) {
        NEGRITA -> f.copy(negrita = v)
        CURSIVA -> f.copy(cursiva = v)
        SUBRAYADO -> f.copy(subrayado = v)
        TACHADO -> f.copy(tachado = v)
        RESALTADO -> f.copy(resaltado = v)
    }
}

/**
 * Una plantilla de la app puesta en una hoja. [x] e [y] (esquina superior izquierda) son
 * fracciones del ancho y del alto de la hoja; [escala] es su tamaño (1 = la hoja completa, que es
 * como se pone al elegirla). Se encoge parejo, así conserva la forma de la hoja.
 * Lo escrito en sus campos se guarda en la hoja con la clave [clave] (su id + el del campo).
 * [bloques]: los bloques (cajitas, listas, nubes…) que la persona movió o quitó, por su id
 * (ver PlantillasDiario.kt); los que no están quedan en su lugar.
 */
data class PlantillaEnHoja(
    val id: String,
    val tipo: PlantillaNativa,
    val x: Float = 0f,
    val y: Float = 0f,
    val escala: Float = 1f,
    val bloques: Map<String, AjusteBloque> = emptyMap()
) {
    fun clave(campo: String): String = "$id/$campo"

    /** Al menos un poco sobre la hoja y en un tamaño usable. */
    fun limitada(): PlantillaEnHoja {
        val e = escala.coerceIn(ESCALA_MIN, ESCALA_MAX)
        return copy(escala = e, x = x.coerceIn(-e + 0.1f, 0.9f), y = y.coerceIn(-e + 0.05f, 0.95f))
    }

    /** Ocupa la hoja completa (como al elegirla) y nadie movió ni quitó ninguno de sus bloques. */
    val completa: Boolean get() = escala >= ESCALA_MAX - 0.001f && x == 0f && y == 0f && bloques.isEmpty()

    companion object {
        const val ESCALA_MIN = 0.2f
        const val ESCALA_MAX = 1f
    }
}

/**
 * Cómo quedó un bloque de una plantilla: corrido ([dx], [dy], fracciones de la hoja) y/o
 * [quitado]. Sin cambios no se guarda.
 */
data class AjusteBloque(val dx: Float = 0f, val dy: Float = 0f, val quitado: Boolean = false) {
    val sinCambios: Boolean get() = dx == 0f && dy == 0f && !quitado
}

/** Fondos de hoja dibujados en código (sin imágenes en el APK). [id] es lo que se guarda. */
enum class FondoNativo(val id: String) {
    PERGAMINO("pergamino"),
    ORNAMENTAL("ornamental"),
    KRAFT("kraft"),
    ATARDECER("atardecer"),
    NOCHE("noche"),
    BOTANICO("botanico"),
    SEPIA("sepia"),
    /** Mitad noche con luna y montañas, mitad día con sol y flores, unidas por papel rasgado. */
    LUNA_SOL("luna_sol"),
    LLUVIA("lluvia"),
    CAFE("cafe"),
    AURORA("aurora"),
    /** Oscuro con un filo coral fino a la izquierda. */
    OSCURO_FILO("oscuro_filo"),
    /**
     * Papel crema de bordes rasgados sobre un marco vinotinto, con un moño en la esquina de
     * arriba a la derecha (se agranda, achica o quita: [FondoHoja.mono]).
     */
    PAPEL_VINO("papel_vino");

    companion object {
        fun deId(id: String?): FondoNativo? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Fondo de una hoja: uno dibujado ([tipo]) o una foto de la galería ([imagen], archivo en la
 * carpeta privada del diario), con su [opacidad] (0,1 a 1). Sin fondo = hoja blanca.
 */
data class FondoHoja(
    val tipo: FondoNativo? = null,
    val imagen: String? = null,
    val opacidad: Float = 1f,
    /**
     * Tamaño del adorno del fondo (hoy, el moño de [FondoNativo.PAPEL_VINO]): 1 = normal,
     * [MONO_MIN] a [MONO_MAX] al achicarlo o agrandarlo; 0 = quitado.
     */
    val mono: Float = 1f
) {
    fun limitado(): FondoHoja = copy(
        opacidad = opacidad.coerceIn(OPACIDAD_MIN, 1f),
        mono = if (!mono.isFinite() || mono <= 0f) 0f else mono.coerceIn(MONO_MIN, MONO_MAX)
    )

    companion object {
        const val OPACIDAD_MIN = 0.1f
        const val MONO_MIN = 0.5f
        const val MONO_MAX = 1.8f
    }
}

/** Esquina ([x], [y]) y [ancho] de un cuadro de texto nuevo, en fracciones de la hoja (ver [Diario.lugarTextoNuevo]). */
data class LugarTextoNuevo(val x: Float, val y: Float, val ancho: Float)

/** Alineación de un cuadro de texto. [id] es lo que se guarda. */
enum class AlineacionTexto(val id: String) {
    IZQUIERDA("izquierda"),
    CENTRO("centro"),
    DERECHA("derecha");

    /** Izquierda → centro → derecha → izquierda. */
    fun siguiente(): AlineacionTexto = entries[(ordinal + 1) % entries.size]

    companion object {
        fun deId(id: String?): AlineacionTexto = entries.firstOrNull { it.id == id } ?: IZQUIERDA
    }
}

/** Paleta con nombre (Spring, Nature…); la persona puede cambiar sus colores. */
data class PaletaColores(val nombre: String, val colores: List<Long>)

/**
 * Plantilla de la persona ("Mis plantillas"): una hoja guardada con "Guardar hoja como
 * plantilla". [hoja] guarda el diseño: textos, formas, dibujos, plantillas (con sus bloques
 * movidos o quitados y su formato), el fondo dibujado y la orientación; nunca fotos (ni de
 * elementos ni de fondo) ni lo escrito en los campos de las plantillas.
 */
data class PlantillaHoja(val id: String, val nombre: String, val hoja: PaginaDiario)

/** Figuras de "Formas". Líneas y flechas van de izquierda a derecha, por el centro de su caja. */
enum class FormaDiario(val id: String, val proporcionInicial: Float) {
    RECTANGULO("rectangulo", 0.7f),
    CIRCULO("circulo", 1f),
    TRIANGULO("triangulo", 0.9f),
    ESTRELLA("estrella", 1f),
    ROMBO("rombo", 1f),
    /** Bocadillo de diálogo con punta. */
    BURBUJA("burbuja", 0.8f),
    /** Globo de fiesta, con nudo e hilo. */
    GLOBO("globo", 1.3f),
    LINEA("linea", 0.12f),
    FLECHA("flecha", 0.2f);

    /** Líneas y flechas no tienen interior: el relleno no les aplica. */
    val tieneRelleno: Boolean get() = this != LINEA && this != FLECHA

    companion object {
        fun deId(id: String?): FormaDiario? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Plantillas propias de la app, dibujadas en código (sin imágenes). Su diseño y campos están en
 * PlantillasDiario.kt; aquí solo lo que se guarda. [horizontal]: hecha para hoja apaisada (16:9).
 */
enum class PlantillaNativa(val id: String, val horizontal: Boolean = false) {
    RUTINA_DIARIA("rutina_diaria"),
    NOTAS_RAYADAS("notas_rayadas"),
    PLANIFICADOR("planificador_4"),
    REFLEXION("reflexion"),
    PUNTEADA("punteada"),
    POEMA("poema"),
    CARTA("carta"),
    // Cuaderno con anillos (verticales).
    MI_DIA("mi_dia"),
    LISTAS_PASTEL("listas_pastel"),
    BIENESTAR("bienestar"),
    // Cuaderno con anillos (horizontales).
    RUTINA_HORIZONTAL("rutina_horizontal", horizontal = true),
    SEMANA_HORIZONTAL("semana_horizontal", horizontal = true),
    METAS_HORIZONTAL("metas_horizontal", horizontal = true),
    // Metas del año (verticales).
    ESCALERA_METAS("escalera_metas"),
    SENDERO_METAS("sendero_metas"),
    METAS_AREAS("metas_areas"),
    LISTA_METAS("lista_metas"),
    // Viajes (verticales).
    DESTINOS_SONADOS("destinos_sonados"),
    ITINERARIO("itinerario"),
    BITACORA_RUTA("bitacora_ruta"),
    LISTA_MALETA("lista_maleta"),
    GASTOS_VIAJE("gastos_viaje"),
    POSTAL_RECUERDO("postal_recuerdo");

    companion object {
        fun deId(id: String?): PlantillaNativa? = entries.firstOrNull { it.id == id }
    }
}

/** Relleno (null = sin relleno), color y grosor (dp) del contorno de una forma. */
data class EstiloForma(
    val relleno: Long? = null,
    val trazo: Long = ElementoHoja.COLOR_INICIAL,
    val grosor: Float = ElementoHoja.GROSOR_TRAZO_INICIAL
)

/** Punta del modo Dibujar. [id] es lo que se guarda. */
enum class PuntaDibujo(val id: String, val factorAncho: Float) {
    LAPIZ("lapiz", 1f),
    FINO("fino", 0.5f),
    PLUMA("pluma", 1.2f),
    MARCADOR("marcador", 2.6f);

    companion object {
        fun deId(id: String?): PuntaDibujo = entries.firstOrNull { it.id == id } ?: LAPIZ
    }
}

/**
 * Un trazo hecho con el dedo. [puntos] son pares x, y en fracciones del ancho y del alto de la
 * hoja (como los elementos); [grosor] es fracción del ancho de la hoja. Así se ve igual en
 * cualquier pantalla.
 */
data class TrazoHoja(
    val id: String,
    val punta: PuntaDibujo,
    val color: Long,
    val grosor: Float,
    val puntos: List<Float>
) {
    companion object {
        /**
         * Tope de puntos por trazo (pares x, y) al leer y al capturar el dedo. Se mantiene en
         * 3000 para no recortar trazos ya guardados.
         */
        const val MAX_PUNTOS = 3000

        /** Tope de los trazos nuevos, ya simplificados al soltar el dedo ([Diario.simplificarTrazo]). */
        const val MAX_PUNTOS_NUEVO = 1500

        /** Tolerancia (px de la hoja) al simplificar: lo que se quita no se nota a la vista. */
        const val TOLERANCIA_PX = 0.5f
    }
}

/**
 * Una hoja del libro: sus elementos, en orden de dibujo (el último queda encima), y los trazos
 * del modo Dibujar (encima de los elementos).
 */
data class PaginaDiario(
    val elementos: List<ElementoHoja> = emptyList(),
    val trazos: List<TrazoHoja> = emptyList(),
    /** Plantillas de la app puestas en la hoja (debajo de todo lo demás, la última encima). */
    val plantillas: List<PlantillaEnHoja> = emptyList(),
    /**
     * Lo escrito y marcado en los campos de las plantillas, por clave (ver [PlantillaEnHoja.clave]):
     * textos de renglones, "1" en casillas marcadas, el id del ánimo elegido. Lo vacío no se guarda.
     */
    val campos: Map<String, String> = emptyMap(),
    /**
     * Formato que la persona dio a cada campo (fuente, tamaño, color, negrita, tramos…), por
     * clave. Sin entrada = el formato propio de la plantilla.
     */
    val estilos: Map<String, ElementoHoja> = emptyMap(),
    /** Fondo de la hoja, debajo de todo (null = hoja blanca). */
    val fondo: FondoHoja? = null,
    /** Hoja apaisada (16:9); false = vertical, como todas las anteriores. */
    val horizontal: Boolean = false
) {
    /** Las imágenes de los elementos (las que cuentan para el tope de fotos por hoja). */
    val imagenes: List<String> get() = elementos.mapNotNull { it.imagen }

    /** Archivos de las notas de voz de la hoja. */
    val audios: List<String> get() = elementos.mapNotNull { it.audio }

    /** Fotos puestas en los marcos de las plantillas (campos con [Diario.PREFIJO_FOTO_CAMPO]). */
    val fotosDeCampos: List<String>
        get() = campos.values.mapNotNull { v -> v.takeIf { it.startsWith(Diario.PREFIJO_FOTO_CAMPO) }?.removePrefix(Diario.PREFIJO_FOTO_CAMPO)?.ifEmpty { null } }

    /** Todos los archivos de imagen que usa la hoja: fotos, foto de fondo y fotos de las plantillas. */
    val archivos: List<String> get() = imagenes + audios + listOfNotNull(fondo?.imagen) + fotosDeCampos
}

/**
 * Un diario (Journaling): portada y hojas. [titulo] puede ir vacío: entonces se muestra la fecha.
 * Siempre tiene al menos una hoja.
 */
data class EntradaDiario(
    val id: Long,
    val titulo: String,
    val paginas: List<PaginaDiario>,
    val categoria: String,
    val creadaMs: Long,
    val editadaMs: Long = creadaMs,
    /** Marcada con el corazón de su portada. */
    val favorita: Boolean = false,
    /** Estado de ánimo; null = no se eligió (también en las entradas anteriores a esta opción). */
    val animo: AnimoDiario? = null,
    /** Portada elegida al crear el diario; null = las anteriores, con su dibujo según el id. */
    val portada: PortadaDiario? = null
)

/** Diseño de la pasta. [id] es lo que se guarda: no cambiarlo. */
enum class EstiloPortada(val id: String, @StringRes val texto: Int) {
    CLASICO("clasico", R.string.diario_estilo_clasico),
    MINIMALISTA("minimalista", R.string.diario_estilo_minimalista),
    ESPIRAL("espiral", R.string.diario_estilo_espiral),
    EDITORIAL("editorial", R.string.diario_estilo_editorial),
    /** Agenda de cuero: grano, costura alrededor, esquinas gastadas y correa con broche. */
    CUERO("cuero", R.string.diario_estilo_cuero),
    /** Libro de tapa dura: lomo con nervios dorados y marco dorado con adornos en las esquinas. */
    TAPA_DURA("tapa_dura", R.string.diario_estilo_tapa_dura),
    /** Tapa forrada en tela/lino: trama fina y cinta con pespunte. */
    TELA("tela", R.string.diario_estilo_tela);

    companion object {
        fun deId(id: String?): EstiloPortada? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Letra del título de la portada. Solo familias que trae Android (Default, Serif, Monospace,
 * Cursive): no se descargan fuentes y, si un teléfono no tiene alguna, usa la normal.
 */
enum class FuenteDiario(val id: String, @StringRes val texto: Int) {
    PREDETERMINADA("predeterminada", R.string.diario_fuente_predeterminada),
    NEGRITA("negrita", R.string.diario_fuente_negrita),
    CURSIVA("cursiva", R.string.diario_fuente_cursiva),
    SERIF("serif", R.string.diario_fuente_serif),
    MONO("mono", R.string.diario_fuente_mono),
    MANUSCRITA("manuscrita", R.string.diario_fuente_manuscrita),
    // Fuentes incluidas en res/font (OFL / Apache, de Google Fonts). Cubren ñ, tildes, ¿ y ¡.
    BEBAS_NEUE("bebas_neue", R.string.diario_fuente_bebas_neue),
    BLACK_OPS_ONE("black_ops_one", R.string.diario_fuente_black_ops_one),
    BLAKA_INK("blaka_ink", R.string.diario_fuente_blaka_ink),
    BUNGEE_INLINE("bungee_inline", R.string.diario_fuente_bungee_inline),
    BUNGEE("bungee", R.string.diario_fuente_bungee),
    CARROIS_GOTHIC_SC("carrois_gothic_sc", R.string.diario_fuente_carrois_gothic_sc),
    CAVEAT("caveat", R.string.diario_fuente_caveat),
    CHEWY("chewy", R.string.diario_fuente_chewy),
    CHICLE("chicle", R.string.diario_fuente_chicle);

    companion object {
        fun deId(id: String?): FuenteDiario? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Cómo se ve la pasta de un diario. [color] es ARGB (ver [Diario.PALETA_PORTADA]).
 *
 * El título se mueve, gira y agranda libremente sobre la pasta: [tituloX] y [tituloY] corren su
 * centro en fracciones del ancho y del alto (0 = centrado; ±0.5 = el borde de la pasta), [giro]
 * son grados (negativo = sube hacia la derecha; da la vuelta completa) y [escala] multiplica el
 * tamaño de letra. Usar [limitada] antes de guardar.
 */
data class PortadaDiario(
    val estilo: EstiloPortada = EstiloPortada.CLASICO,
    val color: Long = Diario.PALETA_PORTADA.first(),
    val fuente: FuenteDiario = FuenteDiario.PREDETERMINADA,
    val tituloX: Float = 0f,
    val tituloY: Float = 0f,
    val giro: Float = GIRO_INICIAL,
    val escala: Float = 1f
) {
    /**
     * El centro del título no sale de la pasta y la escala queda en un rango amplio. El giro NO
     * tiene tope: solo se expresa entre -180° y 180° (390° se guarda como 30°, es el mismo ángulo).
     */
    fun limitada(): PortadaDiario = copy(
        tituloX = tituloX.coerceIn(-MAX_DESPLAZAMIENTO, MAX_DESPLAZAMIENTO),
        tituloY = tituloY.coerceIn(-MAX_DESPLAZAMIENTO, MAX_DESPLAZAMIENTO),
        giro = (giro + 180f).mod(360f) - 180f,
        escala = escala.coerceIn(MIN_ESCALA, MAX_ESCALA)
    )

    /** Mismo diseño, color y letra, con el título como al principio (centrado y en diagonal). */
    fun tituloInicial(): PortadaDiario = copy(tituloX = 0f, tituloY = 0f, giro = GIRO_INICIAL, escala = 1f)

    companion object {
        const val GIRO_INICIAL = -11f
        const val MIN_ESCALA = 0.2f
        const val MAX_ESCALA = 5f
        /** Hasta el borde real de la pasta. */
        const val MAX_DESPLAZAMIENTO = 0.5f
    }
}

/**
 * Las 5 emociones que todos los temas tienen (Clásicos, Mascota, Panda, Zorro, Koala). Permiten
 * ver un diario con el personaje del tema activo y filtrar por emoción sin importar el tema
 * con que se creó. No se guarda: sale del ánimo guardado.
 */
enum class EmocionBase { FELIZ, ENAMORADO, TRISTE, ENOJADO, NEUTRAL }

/**
 * Estados de ánimo. [id] es lo que se guarda: no cambiarlo aunque cambie el texto o el emoji.
 * Los "clásicos" se dibujan con su [emoji]; los de la mascota y los del panda con su [imagen]
 * (la cápsula o el panda), y su [emoji] queda solo de respaldo. Los nuevos van al final: los guardados antes
 * siguen leyéndose igual (y una versión anterior de la app, sin conocerlos, los lee como "sin ánimo").
 */
enum class AnimoDiario(
    val id: String,
    val emoji: String,
    @StringRes val texto: Int,
    @DrawableRes val imagen: Int? = null,
    /** Emoción común a todos los temas; null en los clásicos que no tienen equivalente. */
    val base: EmocionBase? = null
) {
    GENIAL("genial", "\uD83D\uDE04", R.string.diario_animo_genial, base = EmocionBase.FELIZ),         // 😄
    TRANQUILO("tranquilo", "\uD83D\uDE42", R.string.diario_animo_tranquilo),                        // 🙂
    CANSADO("cansado", "\uD83D\uDE34", R.string.diario_animo_cansado),                              // 😴
    ESTRESADO("estresado", "\uD83D\uDE30", R.string.diario_animo_estresado),                        // 😰
    TRISTE("triste", "\uD83D\uDE22", R.string.diario_animo_triste, base = EmocionBase.TRISTE),       // 😢
    ENAMORADO("enamorado", "\uD83D\uDE0D", R.string.diario_animo_enamorado, base = EmocionBase.ENAMORADO), // 😍
    MOTIVADO("motivado", "\uD83D\uDCAA", R.string.diario_animo_motivado),                           // 💪
    AGRADECIDO("agradecido", "\uD83D\uDE4F", R.string.diario_animo_agradecido),                     // 🙏
    REFLEXIVO("reflexivo", "\uD83E\uDD14", R.string.diario_animo_reflexivo),                        // 🤔
    ENOJADO("enojado", "\uD83D\uDE20", R.string.diario_animo_enojado, base = EmocionBase.ENOJADO),   // 😠
    NEUTRAL("neutral", "\uD83D\uDE10", R.string.diario_animo_neutral, base = EmocionBase.NEUTRAL),   // 😐

    // La mascota (cápsula roja de la app).
    MASCOTA_FELIZ("mascota_feliz", "\uD83D\uDE04", R.string.diario_animo_mascota_feliz, R.drawable.ic_animo_mascota_feliz, EmocionBase.FELIZ),
    MASCOTA_ENAMORADA("mascota_enamorada", "\uD83D\uDE0D", R.string.diario_animo_mascota_enamorada, R.drawable.ic_animo_mascota_enamorada, EmocionBase.ENAMORADO),
    MASCOTA_TRISTE("mascota_triste", "\uD83D\uDE22", R.string.diario_animo_mascota_triste, R.drawable.ic_animo_mascota_triste, EmocionBase.TRISTE),
    MASCOTA_ENOJADO("mascota_enojado", "\uD83D\uDE20", R.string.diario_animo_mascota_enojado, R.drawable.ic_animo_mascota_enojado, EmocionBase.ENOJADO),
    MASCOTA_NEUTRAL("mascota_neutral", "\uD83D\uDE10", R.string.diario_animo_mascota_neutral, R.drawable.ic_animo_mascota_neutral, EmocionBase.NEUTRAL),

    // Personajes dibujados en vectores (res/drawable/ic_animo_<animal>_<emoción>.xml).
    PANDA_FELIZ("panda_feliz", "\uD83D\uDC3C", R.string.diario_animo_base_feliz, R.drawable.ic_animo_panda_feliz, EmocionBase.FELIZ),
    PANDA_ENAMORADO("panda_enamorado", "\uD83D\uDC3C", R.string.diario_animo_base_enamorado, R.drawable.ic_animo_panda_enamorado, EmocionBase.ENAMORADO),
    PANDA_TRISTE("panda_triste", "\uD83D\uDC3C", R.string.diario_animo_base_triste, R.drawable.ic_animo_panda_triste, EmocionBase.TRISTE),
    PANDA_ENOJADO("panda_enojado", "\uD83D\uDC3C", R.string.diario_animo_base_enojado, R.drawable.ic_animo_panda_enojado, EmocionBase.ENOJADO),
    PANDA_NEUTRAL("panda_neutral", "\uD83D\uDC3C", R.string.diario_animo_base_neutral, R.drawable.ic_animo_panda_neutral, EmocionBase.NEUTRAL),

    ZORRO_FELIZ("zorro_feliz", "\uD83E\uDD8A", R.string.diario_animo_base_feliz, R.drawable.ic_animo_zorro_feliz, EmocionBase.FELIZ),
    ZORRO_ENAMORADO("zorro_enamorado", "\uD83E\uDD8A", R.string.diario_animo_base_enamorado, R.drawable.ic_animo_zorro_enamorado, EmocionBase.ENAMORADO),
    ZORRO_TRISTE("zorro_triste", "\uD83E\uDD8A", R.string.diario_animo_base_triste, R.drawable.ic_animo_zorro_triste, EmocionBase.TRISTE),
    ZORRO_ENOJADO("zorro_enojado", "\uD83E\uDD8A", R.string.diario_animo_base_enojado, R.drawable.ic_animo_zorro_enojado, EmocionBase.ENOJADO),
    ZORRO_NEUTRAL("zorro_neutral", "\uD83E\uDD8A", R.string.diario_animo_base_neutral, R.drawable.ic_animo_zorro_neutral, EmocionBase.NEUTRAL),

    KOALA_FELIZ("koala_feliz", "\uD83D\uDC28", R.string.diario_animo_base_feliz, R.drawable.ic_animo_koala_feliz, EmocionBase.FELIZ),
    KOALA_ENAMORADO("koala_enamorado", "\uD83D\uDC28", R.string.diario_animo_base_enamorado, R.drawable.ic_animo_koala_enamorado, EmocionBase.ENAMORADO),
    KOALA_TRISTE("koala_triste", "\uD83D\uDC28", R.string.diario_animo_base_triste, R.drawable.ic_animo_koala_triste, EmocionBase.TRISTE),
    KOALA_ENOJADO("koala_enojado", "\uD83D\uDC28", R.string.diario_animo_base_enojado, R.drawable.ic_animo_koala_enojado, EmocionBase.ENOJADO),
    KOALA_NEUTRAL("koala_neutral", "\uD83D\uDC28", R.string.diario_animo_base_neutral, R.drawable.ic_animo_koala_neutral, EmocionBase.NEUTRAL);

    /**
     * Este ánimo dibujado con el [tema] activo: la misma emoción base en ese tema (la mascota
     * feliz con el tema Panda se ve como el panda feliz). Lo guardado no cambia. Los clásicos sin
     * equivalente (Cansado, Motivado…) se ven siempre como son.
     */
    fun enTema(tema: ConjuntoAnimo): AnimoDiario =
        base?.let { b -> tema.animos.firstOrNull { it.base == b } } ?: this

    /** Misma emoción: el mismo ánimo o la misma emoción base en otro tema. */
    fun mismaEmocion(otro: AnimoDiario?): Boolean =
        otro != null && (otro == this || (base != null && base == otro.base))

    /** Se dibuja con imagen (mascota o panda) y no con emoji: va un poco más grande. */
    val conImagen: Boolean get() = imagen != null

    companion object {
        /** null si no hay ánimo guardado o no se reconoce. */
        fun deId(id: String?): AnimoDiario? = entries.firstOrNull { it.id == id }

        /** Los de emoji. */
        val CLASICOS: List<AnimoDiario> = entries.filter { !it.conImagen }
        /** Los de la mascota. */
        val DE_MASCOTA: List<AnimoDiario> = listOf(MASCOTA_FELIZ, MASCOTA_ENAMORADA, MASCOTA_TRISTE, MASCOTA_ENOJADO, MASCOTA_NEUTRAL)
        /** Los de cada personaje, en el orden de [EmocionBase]. */
        val DE_PANDA: List<AnimoDiario> = listOf(PANDA_FELIZ, PANDA_ENAMORADO, PANDA_TRISTE, PANDA_ENOJADO, PANDA_NEUTRAL)
        val DE_ZORRO: List<AnimoDiario> = listOf(ZORRO_FELIZ, ZORRO_ENAMORADO, ZORRO_TRISTE, ZORRO_ENOJADO, ZORRO_NEUTRAL)
        val DE_KOALA: List<AnimoDiario> = listOf(KOALA_FELIZ, KOALA_ENAMORADO, KOALA_TRISTE, KOALA_ENOJADO, KOALA_NEUTRAL)
        /** Los 5 de siempre: el campo "ánimo" de las plantillas tiene lugar justo para ellos. */
        val DE_PLANTILLA: List<AnimoDiario> = listOf(GENIAL, TRANQUILO, CANSADO, ESTRESADO, TRISTE)
    }
}

/**
 * Conjunto de estados de ánimo que se ofrece al elegir uno (al crear un libro y al cambiar el
 * ánimo de un diario). Se elige en Organizar y se recuerda ([PreferenciaConjuntoAnimo]).
 * [id] es lo que se guarda: no cambiarlo.
 */
enum class ConjuntoAnimo(val id: String, @StringRes val texto: Int) {
    /** Los de emoji. */
    CLASICOS("clasicos", R.string.diario_animo_grupo_clasicos),
    /** Las 5 imágenes de la mascota. */
    MASCOTA("mascota", R.string.diario_animo_grupo_mascota),
    /** Los 5 pandas. */
    PANDA("panda", R.string.diario_animo_grupo_panda),
    /** Los 5 zorros. */
    ZORRO("zorro", R.string.diario_animo_grupo_zorro),
    /** Los 5 koalas. */
    KOALA("koala", R.string.diario_animo_grupo_koala);

    /** Lo único que muestra la fila de emociones con este tema activo. */
    val animos: List<AnimoDiario>
        get() = when (this) {
            CLASICOS -> AnimoDiario.CLASICOS
            MASCOTA -> AnimoDiario.DE_MASCOTA
            PANDA -> AnimoDiario.DE_PANDA
            ZORRO -> AnimoDiario.DE_ZORRO
            KOALA -> AnimoDiario.DE_KOALA
        }

    companion object {
        fun deId(id: String?): ConjuntoAnimo = entries.firstOrNull { it.id == id } ?: CLASICOS
    }
}

/**
 * Nota rápida (sección "Notas rápidas", desde el + de Journaling): un texto corto con fecha y,
 * si se eligió, un estado de ánimo. [id] = hora de publicación (única).
 */
data class NotaRapida(
    val id: Long,
    val texto: String,
    val creadaMs: Long,
    val animo: AnimoDiario? = null,
    /** Foto adjunta (archivo en la carpeta de imágenes del diario de la cuenta), o null. */
    val foto: String? = null
)

/** Categoría creada por la persona. "Personal" y "Trabajo" vienen con la app (ver [Diario]). */
data class CategoriaDiario(val id: String, val nombre: String)

/** Todo lo que se guarda del diario de una cuenta. */
data class DatosDiario(
    val entradas: List<EntradaDiario> = emptyList(),
    /** Solo las creadas por la persona, en el orden en que se agregaron. */
    val categorias: List<CategoriaDiario> = emptyList(),
    /** Colores que la persona guardó en "personalizado". */
    val coloresGuardados: List<Long> = emptyList(),
    /** Paletas con nombre; vacía = las de la app ([Diario.PALETAS_INICIALES]). */
    val paletas: List<PaletaColores> = emptyList(),
    val plantillas: List<PlantillaHoja> = emptyList(),
    /**
     * Nombre que la persona le puso a "Personal" o "Trabajo" (clave: su id). Sin entrada = el
     * nombre de la app, traducido. El id no cambia: los diarios siguen en su categoría.
     */
    val nombresPredeterminadas: Map<String, String> = emptyMap(),
    /**
     * Ids de las categorías ocultas con el ojito de Organizar: sus diarios no salen en la
     * cuadrícula, pero no se borran ni cambian de categoría.
     */
    val categoriasOcultas: Set<String> = emptySet(),
    /** Notas rápidas, en el orden en que se publicaron (ver [Diario.notasRecientes]). */
    val notas: List<NotaRapida> = emptyList(),
    /** "Toma de agua" (desde el +): meta, vaso y lo tomado hoy. */
    val agua: AguaDiario = AguaDiario(),
    /** "Mis ahorros" (desde el +): la alcancía-cochinito. */
    val alcancia: AlcanciaDiario = AlcanciaDiario(),
    /** Libro por defecto (junto a "Nuevo diario"): no es una entrada y no se puede eliminar. */
    val libroFijo: LibroFijo = LibroFijo()
) {
    val paletasVisibles: List<PaletaColores> get() = paletas.ifEmpty { Diario.PALETAS_INICIALES }
}

/** Reglas del diario, sin Android: no toca medicinas, alarmas, recordatorios ni historial. */
object Diario {
    const val PERSONAL = "personal"
    const val TRABAJO = "trabajo"

    const val MAX_TITULO = 80
    /** Renglones del título de la portada (Enter = renglón nuevo). */
    const val MAX_LINEAS_TITULO = 4

    /**
     * Mientras se escribe el título: deja pasar los saltos de línea hasta [MAX_LINEAS_TITULO]
     * renglones y [MAX_TITULO] caracteres. No recorta espacios (se está escribiendo).
     */
    fun tituloAlEscribir(texto: String): String =
        texto.replace("\r", "").split('\n').take(MAX_LINEAS_TITULO).joinToString("\n").take(MAX_TITULO)

    /** Título para guardar: cada renglón sin espacios a los lados y sin renglones vacíos al principio o al final. */
    fun tituloLimpio(texto: String): String =
        texto.replace("\r", "").split('\n').map { it.trim() }
            .dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
            .take(MAX_LINEAS_TITULO).joinToString("\n").take(MAX_TITULO).trim()

    /** El título en un solo renglón, para encabezados que no caben en varias líneas. */
    fun tituloEnUnaLinea(texto: String): String =
        texto.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
    /** Por cuadro de texto. */
    const val MAX_TEXTO = 20_000
    const val MAX_PAGINAS = 300
    const val MAX_IMAGENES_POR_HOJA = 6
    /** Notas de voz por hoja y duración máxima de cada una (10 minutos). */
    const val MAX_AUDIOS_POR_HOJA = 6
    const val MAX_AUDIO_MS = 10 * 60 * 1000L
    const val MAX_CATEGORIA = 24

    const val MAX_COLORES_GUARDADOS = 24
    /** Tope para dibujar trazos nuevos en una hoja. */
    const val MAX_TRAZOS_POR_HOJA = 600
    /**
     * Tope al leer: el borrador puede partir trazos en dos, así que una hoja puede pasar de
     * [MAX_TRAZOS_POR_HOJA]; no se deben perder al volver a abrirla.
     */
    const val MAX_TRAZOS_LEIDOS = 3000

    /** Ancho de un cuadro de texto nuevo al tocar la hoja (fracción del ancho de la hoja). */
    const val ANCHO_TEXTO_NUEVO = 0.45f
    /** Cerca del borde derecho el cuadro nuevo se angosta hasta aquí antes de correrse a la izquierda. */
    const val ANCHO_TEXTO_NUEVO_MIN = 0.3f

    /**
     * Dónde nace un cuadro de texto al tocar la hoja en ([toqueX], [toqueY]) (fracciones): el
     * cursor de su primera línea queda justo en el toque (se descuenta el [rellenoPx] interno del
     * cuadro y media [lineaPx]). Es compacto ([ANCHO_TEXTO_NUEVO]); junto al borde derecho se
     * angosta y, si no cabe, se corre lo justo para quedar entero dentro de la hoja. Igual abajo.
     */
    fun lugarTextoNuevo(
        toqueX: Float, toqueY: Float, anchoHojaPx: Float, altoHojaPx: Float, rellenoPx: Float, lineaPx: Float
    ): LugarTextoNuevo {
        if (anchoHojaPx <= 0f || altoHojaPx <= 0f) return LugarTextoNuevo(0.1f, 0.1f, ANCHO_TEXTO_NUEVO)
        val inicioX = toqueX.coerceIn(0f, 1f) - rellenoPx / anchoHojaPx
        val ancho = (1f - inicioX).coerceIn(ANCHO_TEXTO_NUEVO_MIN, ANCHO_TEXTO_NUEVO)
        val x = inicioX.coerceIn(0f, 1f - ancho)
        val altoCuadro = (lineaPx + rellenoPx * 2f) / altoHojaPx
        val y = (toqueY.coerceIn(0f, 1f) - (rellenoPx + lineaPx / 2f) / altoHojaPx)
            // Tope 0,95: el mismo de ElementoHoja.limitado(), así no se vuelve a mover al guardarse.
            .coerceIn(0f, (1f - altoCuadro).coerceIn(0f, 0.95f))
        return LugarTextoNuevo(x, y, ancho)
    }

    /** Los 5 grosores de Dibujar, en fracción del ancho de la hoja (fino → grueso). */
    val GROSORES_DIBUJO: List<Float> = listOf(0.004f, 0.008f, 0.013f, 0.02f, 0.032f)
    const val MAX_PLANTILLAS = 50

    /** "Predeterminado" del panel de color: 12 tonos pastel. */
    val PASTELES: List<Long> = listOf(
        0xFFF8B4B4, 0xFFFBCFA8, 0xFFFDE8A6, 0xFFD9F2A9, 0xFFB5E8C8, 0xFFA8E2E0,
        0xFFAED4F5, 0xFFB9C3F2, 0xFFD3B8F0, 0xFFF2B8E0, 0xFFE6D3C3, 0xFFD5D5D5
    )

    /** Paletas con nombre que trae la app (12 colores cada una). */
    val PALETAS_INICIALES: List<PaletaColores> = listOf(
        PaletaColores("Spring", listOf(
            0xFFF7C6D9, 0xFFF49AC1, 0xFFFFD6A5, 0xFFFDFFB6, 0xFFCAFFBF, 0xFF9BF6FF,
            0xFFA0C4FF, 0xFFBDB2FF, 0xFFFFC6FF, 0xFFB5EAD7, 0xFFE2F0CB, 0xFFFFDAC1
        )),
        PaletaColores("Nature", listOf(
            0xFF2D6A4F, 0xFF40916C, 0xFF52B788, 0xFF74C69D, 0xFF95D5B2, 0xFFB7E4C7,
            0xFF7F5539, 0xFF9C6644, 0xFFB08968, 0xFFDDB892, 0xFFE6CCB2, 0xFF606C38
        )),
        PaletaColores("Summer", listOf(
            0xFFFF595E, 0xFFFF924C, 0xFFFFCA3A, 0xFFC5CA30, 0xFF8AC926, 0xFF52A675,
            0xFF1982C4, 0xFF4267AC, 0xFF6A4C93, 0xFFF15BB5, 0xFF00BBF9, 0xFF00F5D4
        ))
    )

    /** Colores de la pasta (ARGB). Se guarda el valor, así que cambiar la lista no altera los ya creados. */
    val PALETA_PORTADA: List<Long> = listOf(
        0xFF2F3B63, // azul noche
        0xFF7A2E3A, // vino
        0xFF3E6B4F, // verde bosque
        0xFFC9704A, // terracota
        0xFFE8B4BC, // rosa
        0xFFF2D58A, // mantequilla
        0xFFA8D5C8, // menta
        0xFFB9A7E0, // lavanda
        0xFFEDE6DA, // crema
        0xFF26262A  // carbón
    )

    /** Agrega la entrada o reemplaza la que tiene el mismo id. */
    fun guardar(d: DatosDiario, e: EntradaDiario): DatosDiario =
        d.copy(entradas = d.entradas.filterNot { it.id == e.id } + e)

    fun eliminar(d: DatosDiario, id: Long): DatosDiario =
        d.copy(entradas = d.entradas.filterNot { it.id == id })

    /** Cambia el estado de ánimo de un diario ([animo] null = sin ánimo). No cuenta como edición de sus hojas. */
    fun cambiarAnimo(d: DatosDiario, id: Long, animo: AnimoDiario?): DatosDiario =
        d.copy(entradas = d.entradas.map { if (it.id == id) it.copy(animo = animo) else it })

    fun alternarFavorita(d: DatosDiario, id: Long): DatosDiario =
        d.copy(entradas = d.entradas.map { if (it.id == id) it.copy(favorita = !it.favorita) else it })

    /**
     * Quita una categoría propia; sus entradas NO se borran: pasan a "Personal". Lo demás
     * (colores, paletas, plantillas, nombres) se conserva.
     */
    fun eliminarCategoria(d: DatosDiario, id: String): DatosDiario = d.copy(
        entradas = d.entradas.map { if (it.categoria == id) it.copy(categoria = PERSONAL) else it },
        categorias = d.categorias.filterNot { it.id == id },
        categoriasOcultas = d.categoriasOcultas - id
    )

    /** Ojito de Organizar: oculta o vuelve a mostrar los diarios de la categoría [id]. Solo cambia la visibilidad. */
    fun alternarOcultaCategoria(d: DatosDiario, id: String): DatosDiario = d.copy(
        categoriasOcultas = if (id in d.categoriasOcultas) d.categoriasOcultas - id else d.categoriasOcultas + id
    )

    /**
     * Altura (fracción de la hoja) para un cuadro nuevo de "Ideas para escribir": el primer
     * renglón libre de arriba hacia abajo, sin caer encima de otro elemento; si no hay, arriba.
     */
    fun alturaLibre(elementos: List<ElementoHoja>): Float {
        val candidatas = (0..6).map { 0.06f + it * 0.12f }
        return candidatas.firstOrNull { y -> elementos.none { kotlin.math.abs(it.y - y) < 0.1f } } ?: candidatas.first()
    }

    // ───── Notas rápidas ─────

    const val MAX_NOTA = 500
    const val MAX_NOTAS = 5_000

    /** Lo que se puede escribir en una nota: hasta [MAX_NOTA] caracteres. */
    fun notaAlEscribir(texto: String): String = texto.replace("\r", "").take(MAX_NOTA)

    /**
     * Publica una nota (texto sin espacios a los lados; vacía no se publica). Su id es [ahoraMs]
     * o, si ya hay una con esa hora, el siguiente libre.
     */
    fun publicarNota(d: DatosDiario, texto: String, animo: AnimoDiario?, ahoraMs: Long, foto: String? = null): DatosDiario {
        val limpio = notaAlEscribir(texto).trim()
        val conFoto = foto?.takeIf { it.isNotBlank() }
        // Vacía (sin texto ni foto) no se publica.
        if (limpio.isEmpty() && conFoto == null) return d
        val id = maxOf(ahoraMs, (d.notas.maxOfOrNull { it.id } ?: Long.MIN_VALUE) + 1)
        return d.copy(notas = (d.notas + NotaRapida(id, limpio, ahoraMs, animo, conFoto)).takeLast(MAX_NOTAS))
    }

    /** Fotos adjuntas a las notas rápidas (no se borran al limpiar las de los libros). */
    fun fotosDeNotas(d: DatosDiario): List<String> = d.notas.mapNotNull { it.foto }

    fun cambiarAnimoNota(d: DatosDiario, id: Long, animo: AnimoDiario?): DatosDiario =
        d.copy(notas = d.notas.map { if (it.id == id) it.copy(animo = animo) else it })

    fun eliminarNota(d: DatosDiario, id: Long): DatosDiario = d.copy(notas = d.notas.filterNot { it.id == id })

    /** Como un timeline: la más reciente arriba. */
    fun notasRecientes(d: DatosDiario): List<NotaRapida> = d.notas.sortedByDescending { it.creadaMs }

    fun esPredeterminada(id: String): Boolean = id == PERSONAL || id == TRABAJO

    /**
     * Cambia solo el nombre visible de la categoría [id]; su id queda igual, así que sus diarios,
     * contadores y filtros siguen funcionando. En "Personal"/"Trabajo", un [nombre] vacío vuelve
     * al nombre de la app. Una categoría propia con nombre vacío no cambia.
     */
    fun renombrarCategoria(d: DatosDiario, id: String, nombre: String): DatosDiario {
        val limpio = nombre.trim().take(MAX_CATEGORIA)
        return when {
            esPredeterminada(id) -> d.copy(
                nombresPredeterminadas = if (limpio.isEmpty()) d.nombresPredeterminadas - id
                else d.nombresPredeterminadas + (id to limpio)
            )
            limpio.isEmpty() -> d
            else -> d.copy(categorias = d.categorias.map { if (it.id == id) it.copy(nombre = limpio) else it })
        }
    }

    /**
     * Entradas de [categoria] y con la emoción de [animo] (null = cualquiera), de la más reciente
     * a la más antigua. Compara la emoción base: filtrar por "Feliz" con el tema Panda también
     * muestra los diarios creados felices con la mascota, el zorro o el emoji 😄.
     */
    fun visibles(
        d: DatosDiario,
        categoria: String?,
        animo: AnimoDiario? = null,
        /** true en Organizar: ahí se ven también los de categorías ocultas. */
        incluirOcultas: Boolean = false
    ): List<EntradaDiario> =
        d.entradas
            .filter { incluirOcultas || it.categoria !in d.categoriasOcultas }
            .filter { (categoria == null || it.categoria == categoria) && (animo == null || animo.mismaEmocion(it.animo)) }
            .sortedByDescending { it.creadaMs }

    /** Portada (de un diario o del libro por defecto). */
    fun portadaAJson(p: PortadaDiario): JSONObject =
        JSONObject().put("estilo", p.estilo.id).put("color", p.color).put("fuente", p.fuente.id)
            .put("x", p.tituloX.toDouble()).put("y", p.tituloY.toDouble())
            .put("giro", p.giro.toDouble()).put("escala", p.escala.toDouble())

    /** [estiloInicial]: el que toma si no trae un diseño conocido. */
    fun leerPortada(p: JSONObject, estiloInicial: EstiloPortada = EstiloPortada.CLASICO): PortadaDiario =
        PortadaDiario(
            estilo = EstiloPortada.deId(p.optString("estilo")) ?: estiloInicial,
            color = p.optLong("color", PALETA_PORTADA.first()),
            fuente = FuenteDiario.deId(p.optString("fuente")) ?: FuenteDiario.PREDETERMINADA,
            // Las portadas creadas antes de poder mover el título no traen estos campos.
            tituloX = p.optDouble("x", 0.0).toFloat(),
            tituloY = p.optDouble("y", 0.0).toFloat(),
            giro = p.optDouble("giro", PortadaDiario.GIRO_INICIAL.toDouble()).toFloat(),
            escala = p.optDouble("escala", 1.0).toFloat()
        ).limitada()

    fun aJson(d: DatosDiario): String {
        val entradas = JSONArray()
        d.entradas.forEach {
            entradas.put(
                JSONObject()
                    .put("id", it.id)
                    .put("titulo", it.titulo)
                    .put("paginas", JSONArray().apply { it.paginas.forEach { p -> put(paginaAJson(p)) } })
                    .put("categoria", it.categoria)
                    .put("creada", it.creadaMs)
                    .put("editada", it.editadaMs)
                    .put("favorita", it.favorita)
                    .put("animo", it.animo?.id) // sin ánimo no se escribe
                    .put("portada", it.portada?.let(::portadaAJson)) // sin portada no se escribe
            )
        }
        val categorias = JSONArray()
        d.categorias.forEach { categorias.put(JSONObject().put("id", it.id).put("nombre", it.nombre)) }
        return JSONObject()
            .put("version", 1)
            .put("entradas", entradas)
            .put("categorias", categorias)
            .put("coloresGuardados", JSONArray(d.coloresGuardados))
            .put("paletas", JSONArray().apply {
                d.paletas.forEach { put(JSONObject().put("nombre", it.nombre).put("colores", JSONArray(it.colores))) }
            })
            .put("plantillas", JSONArray().apply {
                d.plantillas.forEach {
                    put(JSONObject().put("id", it.id).put("nombre", it.nombre).put("hoja", paginaAJson(it.hoja)))
                }
            })
            // Nombres propios de Personal/Trabajo; los diarios anteriores no lo traen.
            .put("nombresPredeterminadas", JSONObject().apply { d.nombresPredeterminadas.forEach { (k, v) -> put(k, v) } })
            // Ojito de Organizar; los diarios anteriores no lo traen (= ninguna oculta).
            .put("categoriasOcultas", JSONArray(d.categoriasOcultas.sorted()))
            // Notas rápidas; los diarios anteriores no lo traen (= ninguna).
            .put("notas", JSONArray().apply {
                d.notas.forEach {
                    put(
                        JSONObject().put("id", it.id).put("texto", it.texto).put("creada", it.creadaMs)
                            .put("animo", it.animo?.id).put("foto", it.foto) // sin ánimo / sin foto no se escriben
                    )
                }
            })
            // Toma de agua y Mis ahorros; los diarios anteriores no lo traen (= sin usar).
            .put("agua", AguaDiario.aJson(d.agua))
            .put("alcancia", AlcanciaDiario.aJson(d.alcancia))
            // Libro por defecto; los diarios anteriores no lo traen (= sin llenar).
            .put("libroFijo", LibroFijo.aJson(d.libroFijo))
            .toString()
    }

    /** Una hoja (también la de una plantilla de "Mis plantillas"). */
    private fun paginaAJson(p: PaginaDiario): JSONObject =
        JSONObject()
            .put("elementos", elementosAJson(p.elementos))
            .put("trazos", trazosAJson(p.trazos))
            .put("plantillas", JSONArray().apply {
                p.plantillas.forEach { pl ->
                    put(
                        JSONObject().put("id", pl.id).put("tipo", pl.tipo.id)
                            .put("x", pl.x.toDouble()).put("y", pl.y.toDouble())
                            .put("escala", pl.escala.toDouble())
                            .apply { if (pl.bloques.isNotEmpty()) put("bloques", bloquesAJson(pl.bloques)) }
                    )
                }
            })
            .put("campos", JSONObject(p.campos as Map<*, *>))
            .put("fondo", p.fondo?.let { f ->
                JSONObject().put("tipo", f.tipo?.id).put("imagen", f.imagen)
                    .put("opacidad", f.opacidad.toDouble())
                    .apply { if (f.mono != 1f) put("mono", f.mono.toDouble()) }
            }) // sin fondo no se escribe
            .put("estilos", elementosAJson(p.estilos.values.toList()))
            .apply { if (p.horizontal) put("horizontal", true) }

    private fun bloquesAJson(bloques: Map<String, AjusteBloque>): JSONObject = JSONObject().apply {
        bloques.forEach { (id, a) ->
            put(id, JSONObject().put("dx", a.dx.toDouble()).put("dy", a.dy.toDouble()).apply { if (a.quitado) put("quitado", true) })
        }
    }

    /** Bloques movidos o quitados de una plantilla; los dañados o sin cambios se omiten. */
    private fun leerBloques(o: JSONObject?): Map<String, AjusteBloque> {
        if (o == null) return emptyMap()
        val res = LinkedHashMap<String, AjusteBloque>()
        val claves = o.keys()
        while (claves.hasNext() && res.size < MAX_BLOQUES) {
            val k = claves.next()
            val b = o.optJSONObject(k) ?: continue
            val a = AjusteBloque(
                b.optDouble("dx", 0.0).toFloat().coerceIn(-1f, 1f),
                b.optDouble("dy", 0.0).toFloat().coerceIn(-1f, 1f),
                b.optBoolean("quitado")
            )
            if (k.isNotEmpty() && !a.sinCambios) res[k] = a
        }
        return res
    }

    private fun elementosAJson(elementos: List<ElementoHoja>): JSONArray = JSONArray().apply {
        elementos.forEach { el ->
            put(
                JSONObject()
                    .put("id", el.id).put("tipo", el.tipo.id)
                    .put("x", el.x.toDouble()).put("y", el.y.toDouble())
                    .put("ancho", el.ancho.toDouble())
                    .put("texto", el.texto).put("imagen", el.imagen)
                    .put("proporcion", el.proporcion.toDouble())
                    .put("tamano", el.tamano.toDouble()).put("color", el.color)
                    .put("fuente", el.fuente.id)
                    .put("negrita", el.negrita).put("cursiva", el.cursiva)
                    .put("subrayado", el.subrayado).put("tachado", el.tachado)
                    .put("resaltado", el.resaltado).put("alineacion", el.alineacion.id)
                    .put("vinetas", el.vinetas).put("opacidad", el.opacidad.toDouble())
                    .put("bloqueado", el.bloqueado).put("enlace", el.enlace)
                    .put("forma", el.forma?.id)
                    .put("relleno", el.relleno ?: JSONObject.NULL)
                    .put("grosorTrazo", el.grosorTrazo.toDouble())
                    .apply { if (el.tramos.isNotEmpty()) put("tramos", tramosAJson(el.tramos)) }
                    .apply { if (el.sticker != null) put("sticker", el.sticker) }
                    .apply { if (el.giro != 0f) put("giro", el.giro.toDouble()) }
                    .apply { if (el.audio != null) put("audio", el.audio).put("duracion", el.duracionMs) }
                    .apply {
                        el.musica?.let { m ->
                            put(
                                "musica",
                                JSONObject().put("titulo", m.titulo).put("artista", m.artista)
                                    .put("nota", m.nota).put("estilo", m.estilo.id)
                            )
                        }
                    }
            )
        }
    }

    private fun tramosAJson(tramos: List<TramoTexto>): JSONArray = JSONArray().apply {
        tramos.forEach { t ->
            val f = t.formato
            put(
                JSONObject().put("i", t.inicio).put("f", t.fin)
                    .apply {
                        f.negrita?.let { put("n", it) }
                        f.cursiva?.let { put("c", it) }
                        f.subrayado?.let { put("s", it) }
                        f.tachado?.let { put("t", it) }
                        f.resaltado?.let { put("r", it) }
                        f.color?.let { put("col", it) }
                    }
            )
        }
    }

    private fun opcional(o: JSONObject, k: String): Boolean? = if (o.has(k) && !o.isNull(k)) o.optBoolean(k) else null

    /** Tramos de formato de un texto; los dañados o vacíos se omiten. */
    private fun leerTramos(arreglo: JSONArray?): List<TramoTexto> {
        if (arreglo == null) return emptyList()
        return (0 until minOf(arreglo.length(), MAX_TRAMOS)).mapNotNull { i ->
            val o = arreglo.optJSONObject(i) ?: return@mapNotNull null
            val inicio = o.optInt("i", -1)
            val fin = o.optInt("f", -1)
            if (inicio < 0 || fin <= inicio || fin > MAX_TEXTO) return@mapNotNull null
            val f = FormatoTramo(
                opcional(o, "n"), opcional(o, "c"), opcional(o, "s"), opcional(o, "t"), opcional(o, "r"),
                if (o.has("col") && !o.isNull("col")) o.optLong("col") else null
            )
            if (f == FormatoTramo()) null else TramoTexto(inicio, fin, f)
        }
    }

    private fun trazosAJson(trazos: List<TrazoHoja>): JSONArray = JSONArray().apply {
        trazos.forEach { t ->
            put(
                JSONObject()
                    .put("id", t.id).put("punta", t.punta.id).put("color", t.color)
                    .put("grosor", t.grosor.toDouble())
                    // 4 decimales bastan (0,01 % de la hoja) y el archivo no crece de más.
                    .put("puntos", JSONArray().apply { t.puntos.forEach { v -> put(Math.round(v * 10000.0) / 10000.0) } })
            )
        }
    }

    /** Trazos de una hoja; los dañados se omiten. */
    private fun leerTrazos(arreglo: JSONArray?): List<TrazoHoja> {
        if (arreglo == null) return emptyList()
        return (0 until arreglo.length()).mapNotNull { i ->
            val t = arreglo.optJSONObject(i) ?: return@mapNotNull null
            val pts = t.optJSONArray("puntos") ?: return@mapNotNull null
            val puntos = (0 until minOf(pts.length(), TrazoHoja.MAX_PUNTOS * 2)).map { pts.optDouble(it, 0.0).toFloat() }
            if (puntos.size < 2) return@mapNotNull null
            TrazoHoja(
                id = t.optString("id").ifEmpty { UUID.randomUUID().toString() },
                punta = PuntaDibujo.deId(t.optString("punta")),
                color = t.optLong("color", ElementoHoja.COLOR_INICIAL),
                grosor = t.optDouble("grosor", GROSORES_DIBUJO[1].toDouble()).toFloat().coerceIn(0.001f, 0.1f),
                puntos = if (puntos.size % 2 == 0) puntos else puntos.dropLast(1)
            )
        }.take(MAX_TRAZOS_LEIDOS)
    }

    /**
     * Borrador parcial: quita de los trazos solo lo que queda dentro del borrador en cada centro
     * de [centros] (pares x, y en px), con radio [radioPx], sobre una hoja de [anchoPx] x
     * [altoPx]. Un trazo cortado por el medio se divide en dos; uno tocado en la punta se acorta.
     * El corte se calcula donde cada segmento entra y sale del círculo, así que es preciso aunque
     * los puntos del trazo estén separados.
     *
     * El radio efectivo suma medio grosor del trazo: como sus puntas son redondas, así el trazo
     * que queda termina justo en el borde del borrador.
     */
    fun borrarEnTrazos(
        trazos: List<TrazoHoja>,
        centros: List<Float>,
        radioPx: Float,
        anchoPx: Float,
        altoPx: Float
    ): List<TrazoHoja> {
        if (centros.size < 2 || anchoPx <= 0f || altoPx <= 0f) return trazos
        var resultado = trazos
        for (k in 0 until centros.size / 2) {
            val cx = centros[2 * k]
            val cy = centros[2 * k + 1]
            resultado = resultado.flatMap { t ->
                val radio = radioPx + t.grosor * anchoPx * t.punta.factorAncho / 2f
                recortarTrazo(t, cx, cy, radio, anchoPx, altoPx)
            }
        }
        return resultado
    }

    /** Lo que queda del trazo [t] fuera del círculo (px). Devuelve [t] tal cual si no lo toca. */
    private fun recortarTrazo(t: TrazoHoja, cx: Float, cy: Float, r: Float, ancho: Float, alto: Float): List<TrazoHoja> {
        val n = t.puntos.size / 2
        if (n == 0) return emptyList()
        val xs = FloatArray(n) { t.puntos[2 * it] * ancho }
        val ys = FloatArray(n) { t.puntos[2 * it + 1] * alto }
        // Descarte rápido: la caja del trazo no llega al borrador.
        if (xs.min() > cx + r || xs.max() < cx - r || ys.min() > cy + r || ys.max() < cy - r) return listOf(t)

        val piezas = mutableListOf<MutableList<Float>>() // en px
        var actual: MutableList<Float>? = null
        var toco = false
        for (i in 0 until maxOf(1, n - 1)) {
            val ax = xs[i]
            val ay = ys[i]
            val bx = xs[minOf(i + 1, n - 1)]
            val by = ys[minOf(i + 1, n - 1)]
            val dx = bx - ax
            val dy = by - ay
            val a = dx * dx + dy * dy
            val fx = ax - cx
            val fy = ay - cy
            val c = fx * fx + fy * fy - r * r
            // Partes del segmento (en t de 0 a 1) que quedan fuera del círculo.
            val fuera: List<Pair<Float, Float>> = if (a == 0f) {
                if (c <= 0f) emptyList() else listOf(0f to 1f)
            } else {
                val b = 2f * (fx * dx + fy * dy)
                val disc = b * b - 4f * a * c
                if (disc <= 0f) {
                    listOf(0f to 1f)
                } else {
                    val raiz = kotlin.math.sqrt(disc)
                    val t0 = (-b - raiz) / (2f * a)
                    val t1 = (-b + raiz) / (2f * a)
                    if (t1 <= 0f || t0 >= 1f) listOf(0f to 1f)
                    else listOfNotNull(
                        if (t0 > 0f) 0f to t0 else null,
                        if (t1 < 1f) t1 to 1f else null
                    )
                }
            }
            if (fuera.size != 1 || fuera[0] != (0f to 1f)) toco = true
            for ((s, e) in fuera) {
                val sx = ax + dx * s
                val sy = ay + dy * s
                val ex = ax + dx * e
                val ey = ay + dy * e
                val lista = actual
                if (s == 0f && lista != null) {
                    lista += ex; lista += ey
                } else {
                    lista?.let { piezas += it }
                    actual = mutableListOf(sx, sy, ex, ey)
                }
                if (e < 1f) {
                    actual?.let { piezas += it }
                    actual = null
                }
            }
            if (fuera.isEmpty()) {
                actual?.let { piezas += it }
                actual = null
            }
        }
        actual?.let { piezas += it }
        if (!toco) return listOf(t)
        return piezas
            .filter { it.size >= 4 }
            .mapIndexed { i, p ->
                t.copy(
                    // El primer pedazo conserva el id; los demás reciben uno nuevo.
                    id = if (i == 0) t.id else UUID.randomUUID().toString(),
                    puntos = p.mapIndexed { j, v -> if (j % 2 == 0) v / ancho else v / alto }
                )
            }
    }

    /** Fondo de una hoja; uno dañado o desconocido = hoja blanca. */
    private fun leerFondo(o: JSONObject?): FondoHoja? {
        if (o == null) return null
        val imagen = if (o.isNull("imagen")) null else o.optString("imagen").ifEmpty { null }
            ?.takeIf { !it.contains('/') && !it.contains("..") } // solo un nombre de la carpeta del diario
        val tipo = if (imagen != null) null else FondoNativo.deId(o.optString("tipo")) ?: return null
        return FondoHoja(tipo, imagen, o.optDouble("opacidad", 1.0).toFloat(), o.optDouble("mono", 1.0).toFloat()).limitado()
    }

    /** Plantillas de la app que caben en una hoja. */
    const val MAX_PLANTILLAS_HOJA = 6
    private const val MAX_BLOQUES = 60
    private const val MAX_TRAMOS = 2000

    /**
     * Las plantillas de la hoja [p] y sus campos. Las hojas de la versión anterior tenían una sola
     * "plantilla" a hoja completa, con los campos sin el id de la plantilla delante: pasa a ser
     * la plantilla "p0" y sus claves se completan. Los campos de plantillas que ya no están se omiten.
     */
    private fun leerPlantillasDeHoja(p: JSONObject, hoja: PaginaDiario): PaginaDiario {
        val arreglo = p.optJSONArray("plantillas")
        if (arreglo == null) {
            val anterior = PlantillaNativa.deId(p.optString("plantilla"))
                ?: return hoja.copy(campos = emptyMap(), estilos = emptyMap())
            val pl = PlantillaEnHoja("p0", anterior)
            return hoja.copy(
                plantillas = listOf(pl),
                campos = hoja.campos.mapKeys { pl.clave(it.key) },
                estilos = hoja.estilos.entries.associate { (k, v) -> pl.clave(k) to v.copy(id = pl.clave(k)) }
            )
        }
        val plantillas = (0 until minOf(arreglo.length(), MAX_PLANTILLAS_HOJA)).mapNotNull { i ->
            val o = arreglo.optJSONObject(i) ?: return@mapNotNull null
            val tipo = PlantillaNativa.deId(o.optString("tipo")) ?: return@mapNotNull null
            PlantillaEnHoja(
                o.optString("id").ifEmpty { UUID.randomUUID().toString() }, tipo,
                o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat(), o.optDouble("escala", 1.0).toFloat(),
                leerBloques(o.optJSONObject("bloques"))
            ).limitada()
        }.distinctBy { it.id }
        val ids = plantillas.map { it.id }.toSet()
        val propia: (String) -> Boolean = { k -> k.substringBefore('/', "") in ids }
        return hoja.copy(
            plantillas = plantillas,
            campos = hoja.campos.filterKeys(propia),
            estilos = hoja.estilos.filterKeys(propia)
        )
    }

    // ───────── Formato de partes del texto ─────────

    /** El formato de cada letra de un texto de [largo] letras (sin formato propio = vacío). */
    private fun formatosPorLetra(tramos: List<TramoTexto>, largo: Int): Array<FormatoTramo> {
        val vacio = FormatoTramo()
        val res = Array(largo) { vacio }
        tramos.forEach { t ->
            for (k in t.inicio.coerceAtLeast(0) until t.fin.coerceAtMost(largo)) res[k] = t.formato
        }
        return res
    }

    /** Junta letras seguidas con el mismo formato en tramos (sin los de formato vacío). */
    private fun tramosDe(formatos: Array<FormatoTramo>): List<TramoTexto> {
        val vacio = FormatoTramo()
        val res = mutableListOf<TramoTexto>()
        var k = 0
        while (k < formatos.size) {
            val f = formatos[k]
            var fin = k + 1
            while (fin < formatos.size && formatos[fin] == f) fin++
            if (f != vacio) res += TramoTexto(k, fin, f)
            k = fin
        }
        return res
    }

    /** El formato propio de la letra [pos] (vacío si no tiene o no existe). */
    fun formatoEn(tramos: List<TramoTexto>, pos: Int): FormatoTramo =
        tramos.lastOrNull { pos >= it.inicio && pos < it.fin }?.formato ?: FormatoTramo()

    /** Cambia el formato de las letras [inicio] a [fin] de un texto de [largo] letras. */
    fun aplicarFormato(
        tramos: List<TramoTexto>, largo: Int, inicio: Int, fin: Int, cambio: (FormatoTramo) -> FormatoTramo
    ): List<TramoTexto> {
        val a = inicio.coerceIn(0, largo)
        val b = fin.coerceIn(a, largo)
        if (a == b) return tramos
        val formatos = formatosPorLetra(tramos, largo)
        for (k in a until b) formatos[k] = cambio(formatos[k])
        return tramosDe(formatos)
    }

    /** true si todas las letras [inicio] a [fin] tienen el [rasgo] (el propio o, si no, el de [el]). */
    fun rasgoEnTodo(el: ElementoHoja, rasgo: RasgoTexto, largo: Int, inicio: Int, fin: Int): Boolean {
        val formatos = formatosPorLetra(el.tramos, largo)
        val base = rasgo.en(el)
        return (inicio.coerceIn(0, largo) until fin.coerceIn(0, largo)).all { rasgo.en(formatos[it]) ?: base }
    }

    /**
     * Mueve los tramos de formato cuando el texto pasa de [viejo] a [nuevo] (lo de antes del cambio
     * no se toca). Lo escrito toma el formato [pendiente] (el elegido con el cursor ahí) o, si no
     * hay, el de la letra anterior, como en un procesador de textos. [cursor] es dónde quedó el
     * cursor después de escribir (-1 = no se sabe): sirve para saber dónde se escribió cuando hay
     * letras repetidas ("aa").
     */
    fun ajustarTramos(
        tramos: List<TramoTexto>, viejo: String, nuevo: String, pendiente: FormatoTramo? = null, cursor: Int = -1
    ): List<TramoTexto> {
        if (viejo == nuevo) return tramos
        if (tramos.isEmpty() && pendiente == null) return tramos
        // Final en común: si se sabe el cursor, lo que queda después de él.
        var fin = -1
        if (cursor in 0..nuevo.length) {
            val resto = nuevo.length - cursor
            if (resto <= viejo.length && viejo.endsWith(nuevo.substring(cursor))) fin = resto
        }
        val maxComun = minOf(viejo.length, nuevo.length)
        if (fin < 0) {
            fin = 0
            while (fin < maxComun && viejo[viejo.length - 1 - fin] == nuevo[nuevo.length - 1 - fin]) fin++
        }
        // Comienzo en común, sin pisar el final.
        val limite = minOf(viejo.length - fin, nuevo.length - fin)
        var ini = 0
        while (ini < limite && viejo[ini] == nuevo[ini]) ini++
        val antes = formatosPorLetra(tramos, viejo.length)
        val escritas = nuevo.length - fin - ini
        val heredado = pendiente ?: if (ini > 0) antes[ini - 1] else FormatoTramo()
        val nuevos = Array(nuevo.length) { k ->
            when {
                k < ini -> antes[k]
                k < ini + escritas -> heredado
                else -> antes[viejo.length - (nuevo.length - k)]
            }
        }
        return tramosDe(nuevos)
    }

    const val MAX_CAMPO = 500
    /** Id del campo de fecha de las plantillas (se llena con la fecha de hoy al aplicarla). */
    const val CAMPO_FECHA = "fecha"
    private const val MAX_CAMPOS = 300

    private fun leerCampos(o: JSONObject?): Map<String, String> {
        if (o == null) return emptyMap()
        val res = LinkedHashMap<String, String>()
        val claves = o.keys()
        while (claves.hasNext() && res.size < MAX_CAMPOS) {
            val k = claves.next()
            val v = o.optString(k, "").take(MAX_CAMPO)
            if (k.isNotEmpty() && v.isNotEmpty()) res[k] = v
        }
        return res
    }

    private fun leerElementos(arreglo: JSONArray?): List<ElementoHoja> =
        if (arreglo == null) emptyList() else (0 until arreglo.length()).mapNotNull { leerElemento(arreglo.getJSONObject(it)) }

    private fun leerColores(arreglo: JSONArray?): List<Long> =
        if (arreglo == null) emptyList() else (0 until arreglo.length()).map { arreglo.getLong(it) }

    /**
     * Las hojas. Los diarios anteriores traen un solo "texto" (pasa a ser la hoja 1) u hojas con
     * "texto" e "imagenes" sin posición (se acomodan: el texto arriba y las imágenes debajo).
     */
    private fun leerPaginas(o: JSONObject): List<PaginaDiario> {
        val arreglo = o.optJSONArray("paginas")
            ?: return listOf(hojaAnterior(o.optString("texto", ""), emptyList()))
        val hojas = (0 until arreglo.length()).map { i -> leerPagina(arreglo.getJSONObject(i)) }
        return hojas.ifEmpty { listOf(PaginaDiario()) }
    }

    /** Una hoja (también la de una plantilla de "Mis plantillas"). */
    private fun leerPagina(p: JSONObject): PaginaDiario {
        val elementos = p.optJSONArray("elementos")
        if (elementos == null) {
            val imagenes = p.optJSONArray("imagenes")
            return hojaAnterior(
                p.optString("texto", ""),
                if (imagenes == null) emptyList() else (0 until imagenes.length()).map { imagenes.getString(it) }
            )
        }
        return leerPlantillasDeHoja(
            p,
            PaginaDiario(
                leerElementos(elementos), leerTrazos(p.optJSONArray("trazos")),
                campos = leerCampos(p.optJSONObject("campos")),
                estilos = leerElementos(p.optJSONArray("estilos"))
                    .filter { it.tipo == TipoElemento.TEXTO }
                    .associateBy { it.id },
                fondo = leerFondo(p.optJSONObject("fondo")),
                horizontal = p.optBoolean("horizontal")
            )
        )
    }

    /** null si el elemento no se reconoce (se omite en vez de perder todo el diario). */
    private fun leerElemento(e: JSONObject): ElementoHoja? {
        val tipo = TipoElemento.deId(e.optString("tipo")) ?: return null
        val imagen = if (e.isNull("imagen")) null else e.optString("imagen").ifEmpty { null }
        if (tipo == TipoElemento.IMAGEN && imagen == null) return null
        val forma = FormaDiario.deId(e.optString("forma"))
        if (tipo == TipoElemento.FORMA && forma == null) return null
        val sticker = if (e.isNull("sticker")) null else e.optString("sticker").takeIf { stickerValido(it) }
        if (tipo == TipoElemento.STICKER && sticker == null) return null
        // Solo un nombre de archivo simple (nunca una ruta); sin archivo, la nota se omite.
        val audio = if (e.isNull("audio")) null else e.optString("audio").takeIf { it.isNotBlank() && !it.contains('/') && !it.contains('\\') }
        if (tipo == TipoElemento.AUDIO && audio == null) return null
        return ElementoHoja(
            id = e.optString("id").ifEmpty { UUID.randomUUID().toString() },
            tipo = tipo,
            x = e.optDouble("x", 0.0).toFloat(),
            y = e.optDouble("y", 0.0).toFloat(),
            ancho = e.optDouble("ancho", 0.8).toFloat(),
            texto = e.optString("texto", ""),
            imagen = imagen,
            proporcion = e.optDouble("proporcion", 0.75).toFloat(),
            // Antes había "escala" (sobre 17 sp) en vez de tamaño.
            tamano = e.optDouble("tamano", 17.0 * e.optDouble("escala", ElementoHoja.TAMANO_INICIAL / 17.0)).toFloat(),
            color = e.optLong("color", ElementoHoja.COLOR_INICIAL),
            fuente = FuenteDiario.deId(e.optString("fuente")) ?: FuenteDiario.PREDETERMINADA,
            negrita = e.optBoolean("negrita"),
            cursiva = e.optBoolean("cursiva"),
            subrayado = e.optBoolean("subrayado"),
            tachado = e.optBoolean("tachado"),
            resaltado = e.optBoolean("resaltado"),
            alineacion = AlineacionTexto.deId(e.optString("alineacion")),
            vinetas = e.optBoolean("vinetas"),
            opacidad = e.optDouble("opacidad", 1.0).toFloat(),
            bloqueado = e.optBoolean("bloqueado"),
            enlace = if (e.isNull("enlace")) null else e.optString("enlace").ifEmpty { null },
            forma = if (tipo == TipoElemento.FORMA) forma else null,
            // Las formas guardadas antes de tener relleno no traen estos campos: sin relleno, 3 dp.
            relleno = if (e.has("relleno") && !e.isNull("relleno")) e.optLong("relleno") else null,
            grosorTrazo = e.optDouble("grosorTrazo", ElementoHoja.GROSOR_TRAZO_INICIAL.toDouble()).toFloat(),
            tramos = if (tipo == TipoElemento.TEXTO) leerTramos(e.optJSONArray("tramos")) else emptyList(),
            sticker = if (tipo == TipoElemento.STICKER) sticker else null,
            giro = if (tipo == TipoElemento.STICKER) e.optDouble("giro", 0.0).toFloat() else 0f,
            musica = if (tipo == TipoElemento.MUSICA) {
                val m = e.optJSONObject("musica")
                DatosMusica(
                    titulo = m?.optString("titulo").orEmpty(),
                    artista = m?.optString("artista").orEmpty(),
                    nota = m?.optString("nota").orEmpty(),
                    estilo = EstiloMusica.deId(m?.optString("estilo"))
                )
            } else null,
            audio = if (tipo == TipoElemento.AUDIO) audio else null,
            duracionMs = if (tipo == TipoElemento.AUDIO) e.optLong("duracion", 0L) else 0L
        ).limitado()
    }

    /** Valor de un campo de plantilla que guarda una foto: este prefijo + el nombre del archivo. */
    const val PREFIJO_FOTO_CAMPO = "img:"

    /**
     * Valor de una etiqueta de plantilla (título, sección) que la persona borró del todo: así no
     * vuelve a aparecer el texto original. Sin valor guardado, la etiqueta muestra su texto.
     */
    const val ETIQUETA_VACIA = "\u0000"

    // ───── Trazos ─────

    /**
     * Simplifica un trazo (pares x, y en px) quitando puntos casi alineados (Ramer–Douglas–
     * Peucker): ninguno queda a más de [tolerancia] px del trazo original. Conserva siempre el
     * primero y el último. Si aun así pasa de [maxPuntos], repite con más tolerancia hasta caber.
     * No cambia la forma de guardar: devuelve los mismos pares x, y, solo menos.
     */
    fun simplificarTrazo(xy: List<Float>, tolerancia: Float, maxPuntos: Int): List<Float> {
        val n = xy.size / 2
        if (n <= 2) return xy.take(n * 2)
        var tol = tolerancia.coerceAtLeast(0.01f)
        while (true) {
            val conservar = BooleanArray(n)
            conservar[0] = true
            conservar[n - 1] = true
            val pila = ArrayDeque<Long>()
            pila.addLast(0L shl 32 or (n - 1).toLong())
            while (pila.isNotEmpty()) {
                val par = pila.removeLast()
                val i = (par ushr 32).toInt()
                val j = (par and 0xFFFFFFFFL).toInt()
                if (j - i < 2) continue
                var mayor = -1f
                var k = -1
                for (m in i + 1 until j) {
                    val d = distanciaASegmento(xy[2 * m], xy[2 * m + 1], xy[2 * i], xy[2 * i + 1], xy[2 * j], xy[2 * j + 1])
                    if (d > mayor) {
                        mayor = d
                        k = m
                    }
                }
                if (mayor > tol) {
                    conservar[k] = true
                    pila.addLast(i.toLong() shl 32 or k.toLong())
                    pila.addLast(k.toLong() shl 32 or j.toLong())
                }
            }
            val cuantos = conservar.count { it }
            if (cuantos <= maxPuntos || tol > 1_000f) {
                val salida = ArrayList<Float>(cuantos * 2)
                for (m in 0 until n) if (conservar[m]) {
                    salida += xy[2 * m]
                    salida += xy[2 * m + 1]
                }
                return salida
            }
            tol *= 1.6f
        }
    }

    /** Distancia del punto (px, py) al segmento (ax, ay)–(bx, by). */
    private fun distanciaASegmento(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val largo2 = dx * dx + dy * dy
        val t = if (largo2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / largo2).coerceIn(0f, 1f)
        val cx = ax + t * dx - px
        val cy = ay + t * dy - py
        return sqrt(cx * cx + cy * cy)
    }

    // ───── Stickers y emojis ─────

    /** Antes del emoji en [ElementoHoja.sticker] de un sticker hecho con un emoji. */
    const val PREFIJO_EMOJI = "emoji:"

    /** Un emoji (con sus modificadores y uniones) no pasa de esto en el sticker. */
    private const val MAX_EMOJI = 32

    /** El sticker de un [StickerNativo] o el de un emoji (un solo emoji). */
    fun stickerValido(s: String?): Boolean = when {
        s == null -> false
        s.startsWith(PREFIJO_EMOJI) -> s.removePrefix(PREFIJO_EMOJI).let { e -> e.length in 1..MAX_EMOJI && emojis(e) == listOf(e.indices) }
        else -> StickerNativo.deId(s) != null
    }

    /** ¿Este caracter visible (cluster) es un emoji? */
    private fun esEmoji(cluster: String): Boolean {
        if (cluster.isBlank()) return false
        val cp = cluster.codePointAt(0)
        // Dígitos, # y * solo cuentan con el recuadro (1️⃣); el resto por su bloque Unicode o el
        // selector de emoji (♥️, ☀️).
        if (cp < 0x80) return cluster.contains('\u20E3')
        return cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF ||
            cp in 0x2190..0x21FF || cp in 0x2300..0x23FF || cp == 0x00A9 || cp == 0x00AE ||
            cp == 0x203C || cp == 0x2049 || cp == 0x2122 || cp == 0x2139 || cp == 0x3030 || cp == 0x303D ||
            cluster.contains('\uFE0F')
    }

    /**
     * Dónde hay emojis en [texto] (inicio incluido, fin sin incluir), cada uno entero: con tono de
     * piel, banderas y familias unidas (por caracteres visibles).
     */
    fun emojis(texto: String): List<IntRange> {
        if (texto.isEmpty()) return emptyList()
        val res = mutableListOf<IntRange>()
        val partes = java.text.BreakIterator.getCharacterInstance()
        partes.setText(texto)
        var inicio = partes.first()
        var fin = partes.next()
        while (fin != java.text.BreakIterator.DONE) {
            // Algunos motores parten las uniones (ZWJ) y los tonos: se juntan aquí.
            val ultimo = res.lastOrNull()
            val pegado = ultimo != null && ultimo.last + 1 == inicio &&
                (texto[inicio - 1] == '\u200D' || texto.codePointAt(inicio).let { it in 0x1F3FB..0x1F3FF || it == 0x200D || it == 0xFE0F || it == 0x20E3 })
            if (pegado) {
                res[res.lastIndex] = ultimo!!.first until fin
            } else if (esEmoji(texto.substring(inicio, fin))) {
                res += inicio until fin
            }
            inicio = fin
            fin = partes.next()
        }
        return res
    }

    /**
     * El emoji a convertir en sticker: el primero dentro de lo elegido ([inicio] a [fin]); con el
     * cursor quieto, el que está justo antes (o después) del cursor; si no, el último del texto.
     */
    fun emojiElegido(texto: String, inicio: Int, fin: Int): IntRange? {
        val todos = emojis(texto)
        if (todos.isEmpty()) return null
        val a = minOf(inicio, fin).coerceIn(0, texto.length)
        val b = maxOf(inicio, fin).coerceIn(0, texto.length)
        if (a < b) todos.firstOrNull { it.first < b && it.last >= a }?.let { return it }
        return todos.lastOrNull { it.last + 1 == a } ?: todos.firstOrNull { it.first == a } ?: todos.last()
    }

    /** Hoja con el formato anterior: el texto arriba a todo el ancho y las imágenes debajo. */
    fun hojaAnterior(texto: String, imagenes: List<String>): PaginaDiario {
        val elementos = mutableListOf<ElementoHoja>()
        if (texto.isNotBlank()) {
            elementos += ElementoHoja("t-0", TipoElemento.TEXTO, x = 0.06f, y = 0.04f, ancho = 0.88f, texto = texto)
        }
        imagenes.forEachIndexed { i, nombre ->
            elementos += ElementoHoja(
                "i-$i", TipoElemento.IMAGEN, x = 0.15f, y = (0.35f + i * 0.08f).coerceAtMost(0.9f),
                ancho = 0.7f, imagen = nombre
            )
        }
        return PaginaDiario(elementos)
    }

    /**
     * El diseño de [hoja] para guardarlo como plantilla: sin fotos (elementos ni fondo), sin lo
     * escrito en los campos de sus plantillas (sí con su formato) y con ids nuevos.
     */
    fun disenoParaPlantilla(hoja: PaginaDiario): PaginaDiario {
        val limpia = sinFotos(hoja)
        return limpia.copy(
            elementos = limpia.elementos.map { it.copy(id = UUID.randomUUID().toString()) },
            campos = emptyMap()
        )
    }

    /** [hoja] sin imágenes: así una plantilla nunca depende de fotos que se pueden borrar. */
    private fun sinFotos(hoja: PaginaDiario): PaginaDiario = hoja.copy(
        // Las tarjetas de música se guardan sin su portada de foto (quedan con su estilo de color).
        // Ni las notas de voz: son de esa hoja, no del diseño.
        elementos = hoja.elementos.filter { it.tipo != TipoElemento.IMAGEN && it.tipo != TipoElemento.AUDIO }.map { if (it.tipo == TipoElemento.MUSICA) it.copy(imagen = null) else it },
        fondo = hoja.fondo?.takeIf { it.imagen == null },
        // Ni las fotos de los marcos de las plantillas (Viajes).
        campos = hoja.campos.filterValues { !it.startsWith(PREFIJO_FOTO_CAMPO) }
    )

    /**
     * Pone el diseño de la plantilla [p] en [hoja]: sus textos, formas y dibujos encima de lo
     * que ya hay; sus plantillas reemplazan las de [hoja] que estén a hoja completa y sin nada
     * escrito (como al elegir una de la app); su fondo, si tiene, reemplaza el de [hoja]. Todo
     * con ids nuevos. null si no cabe (más de [MAX_PLANTILLAS_HOJA] plantillas).
     */
    fun aplicarDiseno(hoja: PaginaDiario, p: PlantillaHoja): PaginaDiario? {
        val d = p.hoja
        val sinUsar: (PlantillaEnHoja) -> Boolean = { pl ->
            pl.completa && hoja.campos.keys.none { it.startsWith(pl.id + "/") && it != pl.clave(CAMPO_FECHA) }
        }
        val quedan = if (d.plantillas.isEmpty()) hoja.plantillas else hoja.plantillas.filterNot(sinUsar)
        if (quedan.size + d.plantillas.size > MAX_PLANTILLAS_HOJA) return null
        val fuera = (hoja.plantillas - quedan.toSet()).map { it.id + "/" }
        val propia: (String) -> Boolean = { k -> fuera.none { k.startsWith(it) } }
        // Ids nuevos para las plantillas; el formato de sus campos pasa a las claves nuevas.
        val nuevas = d.plantillas.map { it to it.copy(id = UUID.randomUUID().toString()) }
        val estilos = nuevas.flatMap { (vieja, nueva) ->
            d.estilos.filterKeys { it.startsWith(vieja.id + "/") }.map { (k, v) ->
                val clave = nueva.id + "/" + k.substringAfter('/')
                clave to v.copy(id = clave)
            }
        }.toMap()
        return hoja.copy(
            elementos = hoja.elementos + d.elementos.map { it.copy(id = UUID.randomUUID().toString()) },
            trazos = (hoja.trazos + d.trazos.map { it.copy(id = UUID.randomUUID().toString()) }).take(MAX_TRAZOS_POR_HOJA.coerceAtLeast(hoja.trazos.size)),
            plantillas = quedan + nuevas.map { it.second },
            campos = hoja.campos.filterKeys(propia),
            estilos = hoja.estilos.filterKeys(propia) + estilos,
            fondo = d.fondo ?: hoja.fondo
        )
    }

    /** Todas las imágenes de un diario (para borrarlas con él). */
    fun imagenesDe(e: EntradaDiario): List<String> = e.paginas.flatMap { it.archivos }

    /** @throws JSONException si el texto no es un diario válido. */
    fun desdeJson(json: String): DatosDiario {
        val raiz = JSONObject(json)
        val entradas = raiz.getJSONArray("entradas")
        val categorias = raiz.getJSONArray("categorias")
        return DatosDiario(
            entradas = (0 until entradas.length()).map { i ->
                val o = entradas.getJSONObject(i)
                val creada = o.getLong("creada")
                EntradaDiario(
                    id = o.getLong("id"),
                    titulo = o.getString("titulo"),
                    paginas = leerPaginas(o),
                    categoria = o.getString("categoria"),
                    creadaMs = creada,
                    editadaMs = o.optLong("editada", creada),
                    favorita = o.optBoolean("favorita", false),
                    animo = AnimoDiario.deId(o.optString("animo")),
                    portada = o.optJSONObject("portada")?.let { leerPortada(it) }
                )
            },
            categorias = (0 until categorias.length()).map { i ->
                val o = categorias.getJSONObject(i)
                CategoriaDiario(o.getString("id"), o.getString("nombre"))
            },
            coloresGuardados = leerColores(raiz.optJSONArray("coloresGuardados")),
            paletas = raiz.optJSONArray("paletas")?.let { a ->
                (0 until a.length()).map { i ->
                    val o = a.getJSONObject(i)
                    PaletaColores(o.optString("nombre"), leerColores(o.optJSONArray("colores")))
                }
            }.orEmpty(),
            plantillas = raiz.optJSONArray("plantillas")?.let { a ->
                (0 until a.length()).map { i ->
                    val o = a.getJSONObject(i)
                    // Las guardadas antes solo tenían "elementos" (sus textos).
                    val hoja = o.optJSONObject("hoja")?.let { leerPagina(it) }
                        ?: PaginaDiario(leerElementos(o.optJSONArray("elementos")))
                    PlantillaHoja(o.optString("id"), o.optString("nombre"), sinFotos(hoja))
                }
            }.orEmpty(),
            nombresPredeterminadas = raiz.optJSONObject("nombresPredeterminadas")?.let { o ->
                listOf(PERSONAL, TRABAJO).mapNotNull { k ->
                    o.optString(k).trim().take(MAX_CATEGORIA).takeIf { it.isNotEmpty() }?.let { k to it }
                }.toMap()
            }.orEmpty(),
            categoriasOcultas = raiz.optJSONArray("categoriasOcultas")?.let { a ->
                (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.toSet()
            }.orEmpty(),
            notas = raiz.optJSONArray("notas")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val o = a.optJSONObject(i) ?: return@mapNotNull null
                    val texto = o.optString("texto").take(MAX_NOTA)
                    val creada = o.optLong("creada", o.optLong("id"))
                    val foto = o.optString("foto").takeIf { it.isNotBlank() && !it.contains('/') && !it.contains('\\') }
                    if (texto.isBlank() && foto == null) null
                    else NotaRapida(o.optLong("id", creada), texto, creada, AnimoDiario.deId(o.optString("animo")), foto)
                }.distinctBy { it.id }.takeLast(MAX_NOTAS)
            }.orEmpty(),
            agua = AguaDiario.leer(raiz.optJSONObject("agua")),
            alcancia = AlcanciaDiario.leer(raiz.optJSONObject("alcancia")),
            libroFijo = LibroFijo.leer(raiz.optJSONObject("libroFijo"))
        )
    }
}

/**
 * Guarda el diario SOLO en este teléfono, en la carpeta privada de la app (noBackupFilesDir: ni
 * otras apps la leen ni entra en copias de seguridad). No se sube a Firebase ni a Analytics.
 *
 * Un archivo por cuenta: si otra persona inicia sesión en el mismo teléfono no ve estas
 * entradas, y al volver la primera las encuentra intactas (cerrar sesión no borra nada).
 *
 * Las funciones leen y escriben disco: llamarlas fuera del hilo principal.
 */
object AlmacenDiario {

    /** Resumen SHA-256 de la cuenta: identifica sus datos sin dejar el correo a la vista. */
    internal fun resumenCuenta(cuenta: String): String =
        MessageDigest.getInstance("SHA-256").digest(cuenta.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun archivo(context: Context, cuenta: String): File =
        File(File(context.noBackupFilesDir, "diario"), "${resumenCuenta(cuenta)}.json")

    /** @throws IOException si el archivo existe pero no se pudo leer (no se debe sobrescribir). */
    fun leer(context: Context, cuenta: String): DatosDiario {
        val base = archivo(context, cuenta)
        val bytes = try {
            AtomicFile(base).readFully()
        } catch (_: FileNotFoundException) {
            return DatosDiario() // todavía no hay diario
        }
        return try {
            Diario.desdeJson(String(bytes, Charsets.UTF_8))
        } catch (_: JSONException) {
            // Archivo dañado: se aparta (no se borra) para poder seguir escribiendo. El error no
            // va al registro porque su mensaje puede traer texto del diario.
            Log.w("Diario", "Diario ilegible: se aparta una copia")
            if (!base.renameTo(File(base.path + ".danado-" + System.currentTimeMillis()))) {
                throw IOException("No se pudo apartar el diario dañado")
            }
            DatosDiario()
        }
    }

    /** Escritura atómica: si algo falla a la mitad, queda intacto lo guardado antes. */
    fun escribir(context: Context, cuenta: String, datos: DatosDiario) {
        val base = archivo(context, cuenta)
        base.parentFile?.mkdirs()
        val atomico = AtomicFile(base)
        val salida = atomico.startWrite()
        try {
            salida.write(Diario.aJson(datos).toByteArray(Charsets.UTF_8))
            atomico.finishWrite(salida)
        } catch (e: IOException) {
            atomico.failWrite(salida)
            throw e
        }
    }

    // ───────── Imágenes de las hojas ─────────
    // También en noBackupFilesDir, una carpeta por cuenta. Se guardan como copia propia: la foto
    // original puede borrarse de la galería y la hoja la sigue mostrando.

    /** Lado mayor de las imágenes guardadas: buena calidad en pantalla sin ocupar de más. */
    private const val LADO_MAX_IMAGEN = 1600

    private fun carpetaImagenes(context: Context, cuenta: String): File =
        File(File(context.noBackupFilesDir, "diario"), "img-${resumenCuenta(cuenta)}")

    /** Archivo de la imagen [nombre]. Solo se usa el nombre (nunca una ruta que venga del JSON). */
    fun archivoImagen(context: Context, cuenta: String, nombre: String): File =
        File(carpetaImagenes(context, cuenta), File(nombre).name)

    /**
     * Copia la imagen elegida en la galería: derecha (según su orientación), reducida a
     * [LADO_MAX_IMAGEN] px y como JPEG nuevo, sin los datos EXIF (ni ubicación ni cámara).
     * @return el nombre del archivo guardado y su proporción (alto / ancho).
     * @throws IOException si no se pudo leer o guardar.
     */
    fun importarImagen(context: Context, cuenta: String, uri: Uri): Pair<String, Float> {
        val imagen = decodificar(context, uri) ?: throw IOException("Imagen ilegible")
        val carpeta = carpetaImagenes(context, cuenta)
        carpeta.mkdirs()
        val nombre = "${UUID.randomUUID()}.jpg"
        val proporcion = imagen.height.toFloat() / imagen.width.coerceAtLeast(1)
        val destino = File(carpeta, nombre)
        try {
            FileOutputStream(destino).use { salida ->
                if (!imagen.compress(Bitmap.CompressFormat.JPEG, 85, salida)) throw IOException("No se pudo comprimir")
            }
        } catch (e: IOException) {
            destino.delete()
            throw e
        } finally {
            imagen.recycle()
        }
        return nombre to proporcion
    }

    // ───── Lectura para mostrar: tamaño justo y caché ─────

    /** Tope del lado mayor (px) al leer una imagen para la pantalla. */
    const val LADO_MAX_PANTALLA = 1080

    /** Escalones de lado (px): así agrandar un poco una foto no la vuelve a leer en cada cambio. */
    private val LADOS_PEDIDOS = intArrayOf(256, 384, 512, 768, LADO_MAX_PANTALLA)

    /** El lado (px) a pedir para mostrar una imagen que ocupa [px] en pantalla (tope [LADO_MAX_PANTALLA]). */
    fun ladoPedido(px: Float): Int = LADOS_PEDIDOS.firstOrNull { it >= px } ?: LADO_MAX_PANTALLA

    /**
     * Imágenes ya leídas (por archivo y lado pedido), para no volver a leerlas al pasar de hoja,
     * volver a una hoja o girar el teléfono. Ocupa como máximo 1/8 de la memoria de la app
     * (entre 8 y 48 MB); al llenarse suelta las usadas hace más tiempo. Los nombres de archivo
     * son únicos (UUID): una imagen guardada no cambia, así que la caché nunca queda vieja.
     */
    private val cache: LruCache<String, Bitmap> by lazy {
        val kb = (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceIn(8 * 1024, 48 * 1024)
        object : LruCache<String, Bitmap>(kb) {
            override fun sizeOf(key: String, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    private fun claveCache(archivo: File, ladoMax: Int) = "${archivo.path}@$ladoMax"

    /** La imagen si ya está leída (sin tocar el disco; se puede llamar en el hilo principal). */
    fun imagenEnCache(archivo: File, ladoMax: Int): Bitmap? = cache.get(claveCache(archivo, ladoMax))

    /**
     * Imagen guardada, reducida para mostrarla con [ladoMax] px como mínimo útil (con muestreo,
     * nunca a tamaño completo de más) y en RGB_565: son todas JPEG, sin transparencia, y así
     * ocupan la mitad. Viene de la caché si ya se leyó. null si no se puede leer.
     * Leer fuera del hilo principal. No reciclar el resultado: lo comparte la caché.
     */
    fun cargarImagen(archivo: File, ladoMax: Int): Bitmap? {
        val clave = claveCache(archivo, ladoMax)
        cache.get(clave)?.let { return it }
        val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(archivo.path, medidas)
        if (medidas.outWidth <= 0 || medidas.outHeight <= 0) return null
        val bmp = BitmapFactory.decodeFile(
            archivo.path,
            BitmapFactory.Options().apply {
                inSampleSize = muestreo(medidas.outWidth, medidas.outHeight, ladoMax)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
        ) ?: return null
        cache.put(clave, bmp)
        return bmp
    }

    /** Saca de la caché las lecturas de [archivo] (al borrarlo). */
    private fun olvidarEnCache(archivo: File) {
        val prefijo = archivo.path + "@"
        cache.snapshot().keys.filter { it.startsWith(prefijo) }.forEach { cache.remove(it) }
    }

    /**
     * Guarda una nota de voz recién grabada: mueve [temporal] (carpeta de caché) a la carpeta del
     * diario de la cuenta, junto a las fotos, con un nombre nuevo. Así la limpieza de archivos sin
     * uso, borrar un diario y la copia .zip de Journaling la tratan igual que a una foto.
     * @return el nombre del archivo guardado.
     * @throws IOException si no se pudo guardar.
     */
    fun guardarAudio(context: Context, cuenta: String, temporal: File): String {
        if (!temporal.isFile || temporal.length() == 0L) throw IOException("Grabación vacía")
        val carpeta = carpetaImagenes(context, cuenta)
        carpeta.mkdirs()
        val nombre = "${UUID.randomUUID()}.m4a"
        val destino = File(carpeta, nombre)
        if (!temporal.renameTo(destino)) {
            try {
                temporal.copyTo(destino, overwrite = true)
            } catch (e: Exception) {
                destino.delete()
                throw IOException("No se pudo guardar la nota de voz", e)
            } finally {
                temporal.delete()
            }
        }
        // Recién agregada: la limpieza respeta los archivos de los últimos minutos.
        destino.setLastModified(System.currentTimeMillis())
        return nombre
    }

    /** Copia de una nota de voz (al duplicar o pegar): cada elemento tiene su propio archivo. */
    fun copiarAudio(context: Context, cuenta: String, nombre: String): String {
        val origen = archivoImagen(context, cuenta, nombre)
        val nuevo = "${UUID.randomUUID()}.m4a"
        origen.copyTo(File(carpetaImagenes(context, cuenta), nuevo))
        return nuevo
    }

    /** Copia de una imagen guardada (al duplicar o pegar): cada elemento tiene su propio archivo. */
    fun copiarImagen(context: Context, cuenta: String, nombre: String): String {
        val origen = archivoImagen(context, cuenta, nombre)
        val nuevo = "${UUID.randomUUID()}.jpg"
        origen.copyTo(File(carpetaImagenes(context, cuenta), nuevo))
        return nuevo
    }

    /**
     * Borra las imágenes de la cuenta que no están en [usadas]. Se respetan las de los últimos
     * minutos (una imagen que se está agregando todavía no figura en ninguna hoja).
     */
    fun limpiarImagenesSinUso(context: Context, cuenta: String, usadas: Set<String>) {
        val limite = System.currentTimeMillis() - 2 * 60_000L
        carpetaImagenes(context, cuenta).listFiles()?.forEach { f ->
            if (f.name !in usadas && f.lastModified() < limite) {
                olvidarEnCache(f)
                f.delete()
            }
        }
    }

    /** Borra imágenes que ya no usa ninguna hoja. Si alguna no se puede borrar, se sigue. */
    fun borrarImagenes(context: Context, cuenta: String, nombres: Collection<String>) {
        nombres.forEach {
            val f = archivoImagen(context, cuenta, it)
            olvidarEnCache(f)
            f.delete()
        }
    }

    private fun muestreo(ancho: Int, alto: Int, ladoMax: Int): Int {
        var muestra = 1
        while (max(ancho, alto) / (muestra * 2) >= ladoMax) muestra *= 2
        return muestra
    }

    /** También la usa [FotoPerfil] (foto de perfil de Ajustes). */
    internal fun decodificar(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder ya endereza la foto según su orientación.
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // para poder comprimirla
                val lado = max(info.size.width, info.size.height)
                if (lado > LADO_MAX_IMAGEN) {
                    val f = LADO_MAX_IMAGEN.toFloat() / lado
                    decoder.setTargetSize(
                        (info.size.width * f).toInt().coerceAtLeast(1),
                        (info.size.height * f).toInt().coerceAtLeast(1)
                    )
                }
            }
        }
        // Android 7 a 8.1: BitmapFactory no endereza; se gira según el EXIF.
        val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, medidas) } ?: return null
        if (medidas.outWidth <= 0 || medidas.outHeight <= 0) return null
        val opciones = BitmapFactory.Options().apply {
            inSampleSize = muestreo(medidas.outWidth, medidas.outHeight, LADO_MAX_IMAGEN)
        }
        val imagen = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opciones) } ?: return null
        val giro = try {
            resolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: IOException) {
            0f
        }
        if (giro == 0f) return imagen
        val derecha = Bitmap.createBitmap(imagen, 0, 0, imagen.width, imagen.height, Matrix().apply { postRotate(giro) }, true)
        if (derecha !== imagen) imagen.recycle()
        return derecha
    }
}
