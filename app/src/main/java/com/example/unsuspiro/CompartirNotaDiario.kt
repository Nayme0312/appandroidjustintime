package com.example.unsuspiro

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * "Compartir" de una nota rápida: la nota escrita con la fuente Blaka Ink sobre la hoja antigua
 * (res/drawable-nodpi/bg_pergamino_nota.webp), como imagen PNG, y el menú de compartir de Android.
 *
 * El alto de la hoja se adapta al texto sin aplastar la textura ni los bordes quemados: la hoja
 * se arma con su parte de arriba y su parte de abajo tal cual y, en medio, se recorta (texto
 * corto) o se repite su centro (texto largo); las uniones se funden con un degradado. La letra es
 * grande y centrada si el texto es corto, y se achica hasta un mínimo si es largo.
 */
internal object CompartirNotaDiario {
    /** Ancho de la imagen. */
    private const val ANCHO = 1080
    /** Margen oscuro alrededor de la hoja (las apps que no muestran transparencia). */
    private const val MARCO = 44
    private val FONDO = 0xFF2A2420.toInt()
    private val TINTA = 0xFF3B2414.toInt()

    // Proporciones respecto al ancho de la hoja: dentro de estos márgenes no hay borde quemado.
    private const val LADO = 0.15f
    private const val ARRIBA = 0.14f
    private const val ABAJO = 0.12f
    /** Fundido de las uniones de la hoja. */
    private const val FUNDIDO = 0.12f
    /** La hoja más baja (texto muy corto): apaisada, no una tira. */
    private const val ALTO_MIN = 0.62f

    private const val LETRA_MAX = 124f
    private const val LETRA_MIN = 50f
    /** Hasta esta cantidad de renglones el texto va centrado. */
    private const val RENGLONES_CENTRADOS = 4

    /** Arma la imagen y abre "Compartir". Devuelve false si algo falló (sin espacio, etc.). */
    suspend fun compartir(context: Context, nota: NotaRapida): Boolean {
        val uri = withContext(Dispatchers.IO) {
            runCatching {
                val imagen = dibujar(context, nota.texto)
                val carpeta = File(context.cacheDir, "notas").apply { mkdirs() }
                // Solo queda la última compartida (no se acumulan en la caché).
                carpeta.listFiles()?.forEach { it.delete() }
                val archivo = File(carpeta, "nota-${nota.id}.png")
                archivo.outputStream().use { imagen.compress(Bitmap.CompressFormat.PNG, 100, it) }
                imagen.recycle()
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", archivo)
            }.getOrNull()
        } ?: return false
        val enviar = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, nota.texto)
            clipData = ClipData.newRawUri("nota", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(
                Intent.createChooser(enviar, context.getString(R.string.diario_notas_compartir_titulo))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .apply { if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            )
            true
        }.getOrDefault(false)
    }

    /**
     * Solo el texto de la nota sobre la hoja antigua, del alto que pida el texto. Sin firma: no
     * se dibuja nombre, fecha ni hora.
     */
    fun dibujar(context: Context, texto: String): Bitmap {
        val hoja = BitmapFactory.decodeResource(
            context.resources, R.drawable.bg_pergamino_nota, BitmapFactory.Options().apply { inScaled = false }
        )
        val ancho = ANCHO - 2 * MARCO
        val escala = ancho.toFloat() / hoja.width
        val altoNatural = (hoja.height * escala).roundToInt()

        // Blaka Ink, la fuente que ya usa el diario (res/font). Si no carga, una con serifa.
        val fuente = runCatching { ResourcesCompat.getFont(context, R.font.diario_blaka_ink) }.getOrNull() ?: Typeface.SERIF
        val pintura = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fuente; color = TINTA }
        val anchoTexto = (ancho * (1 - 2 * LADO)).roundToInt()
        val arriba = ancho * ARRIBA
        val abajo = ancho * ABAJO
        // Lugar para el texto si la hoja tuviera su proporción natural.
        val lugarNatural = altoNatural - arriba - abajo

        // La letra más grande con la que el texto cabe en la hoja natural; si ni con la mínima
        // cabe, la mínima y la hoja se alarga.
        var tam = LETRA_MAX
        var capa = armar(texto, pintura, tam, anchoTexto)
        while (tam > LETRA_MIN && capa.height > lugarNatural) {
            tam -= 4f
            capa = armar(texto, pintura, tam, anchoTexto)
        }
        if (capa.lineCount > RENGLONES_CENTRADOS) capa = armar(texto, pintura, tam, anchoTexto, centrado = false)

        val altoHoja = maxOf((ancho * ALTO_MIN).roundToInt(), (arriba + capa.height + abajo).roundToInt())
        val resultado = Bitmap.createBitmap(ANCHO, altoHoja + 2 * MARCO, Bitmap.Config.ARGB_8888)
        val lienzo = Canvas(resultado)
        lienzo.drawColor(FONDO)
        lienzo.save()
        lienzo.translate(MARCO.toFloat(), MARCO.toFloat())
        dibujarHoja(lienzo, hoja, ancho, altoHoja, escala)
        hoja.recycle()

        // El texto, centrado en el alto libre (si la hoja quedó más alta que el texto).
        val libre = altoHoja - arriba - abajo
        lienzo.save()
        lienzo.translate(ancho * LADO, arriba + maxOf(0f, (libre - capa.height) / 2f))
        capa.draw(lienzo)
        lienzo.restore()

        lienzo.restore()
        return resultado
    }

    private fun armar(texto: String, pintura: TextPaint, tam: Float, ancho: Int, centrado: Boolean = true): StaticLayout {
        pintura.textSize = tam
        return StaticLayout.Builder.obtain(texto, 0, texto.length, pintura, ancho)
            .setAlignment(if (centrado) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.08f)
            .setIncludePad(false)
            .build()
    }

    /**
     * La hoja de [alto] px: arriba y abajo tal cual (bordes quemados intactos); en medio, si
     * sobra, se recorta el centro y, si falta, se repite. Mismo ancho: los bordes de los lados
     * no se estiran.
     */
    private fun dibujarHoja(lienzo: Canvas, hoja: Bitmap, ancho: Int, alto: Int, escala: Float) {
        val natural = hoja.height * escala
        val fundido = ancho * FUNDIDO
        val pintura = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        // Pega la franja [y0, y1) de la hoja natural en [destino]; con [fundir], su borde de
        // arriba aparece de a poco sobre lo anterior.
        fun pegar(y0: Float, y1: Float, destino: Float, fundir: Boolean) {
            val origen = Rect(0, (y0 / escala).roundToInt(), hoja.width, (y1 / escala).roundToInt().coerceAtMost(hoja.height))
            val dst = RectF(0f, destino, ancho.toFloat(), destino + (y1 - y0))
            if (!fundir) {
                lienzo.drawBitmap(hoja, origen, dst, pintura)
                return
            }
            val capa = lienzo.saveLayer(dst, null)
            lienzo.drawBitmap(hoja, origen, dst, pintura)
            val mascara = Paint().apply {
                shader = LinearGradient(0f, destino, 0f, destino + fundido, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            lienzo.drawRect(0f, destino, ancho.toFloat(), destino + fundido, mascara)
            lienzo.restoreToCount(capa)
        }
        if (alto <= natural) {
            // Más baja: la mitad de arriba y la de abajo, encimadas en el centro.
            val a = (alto + fundido) / 2f
            val b = alto + fundido - a
            pegar(0f, a, 0f, false)
            pegar(natural - b, natural, alto - b, true)
        } else {
            // Más alta: mitad de arriba, el centro repetido y la mitad de abajo.
            val mitad = natural / 2f
            pegar(0f, mitad, 0f, false)
            var y = mitad - fundido
            val m0 = natural * 0.22f
            val m1 = natural * 0.78f
            while (y + (natural - mitad) + fundido < alto) {
                val h = minOf(m1 - m0, alto - (natural - mitad) - y)
                pegar(m0, m0 + h, y, true)
                y += h - fundido
            }
            pegar(natural - (alto - y), natural, y, true)
        }
    }
}

/** Nombre para las notas escrito en Journaling (si no, se usa el del perfil). Solo Journaling. */
internal object PreferenciaNombreNotas {
    private const val ARCHIVO = "diario_preferencias"
    private const val CLAVE = "nombre_notas"

    fun leer(context: Context): String =
        context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE).getString(CLAVE, null).orEmpty()

    fun guardar(context: Context, nombre: String) {
        context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE).edit().putString(CLAVE, nombre).apply()
    }
}
