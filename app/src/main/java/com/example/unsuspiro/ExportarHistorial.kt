package com.example.unsuspiro

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.util.Calendar
import java.util.Locale

/**
 * Exporta el historial (PDF o Excel .xlsx) y abre el menú de compartir de Android
 * (WhatsApp, correo, Drive, "Guardar en Descargas"...). El archivo queda en la caché
 * privada de la app y se entrega a la otra app solo con permiso de lectura temporal.
 */
object ExportarHistorial {

    enum class Formato(val extension: String, val mime: String) {
        PDF("pdf", "application/pdf"),
        EXCEL("xlsx", ExcelHistorial.MIME)
    }

    /** Debe coincidir con android:authorities del <provider> en el AndroidManifest. */
    private fun autoridad(context: Context) = "${context.packageName}.fileprovider"

    /**
     * [historial] ya viene filtrado al rango elegido; [periodo] ("15/10/2026 al 22/10/2026")
     * se imprime en el reporte para que el médico sepa qué fechas cubre. Debe venir en el
     * idioma del teléfono: Historial.descripcionPeriodo(desde, hasta, Idioma.lengua()).
     */
    fun compartir(
        context: Context,
        historial: List<RegistroDosis>,
        idsActivos: Set<Long>,
        formato: Formato,
        periodo: String? = null
    ) {
        val ahora = System.currentTimeMillis()
        try {
            val carpeta = File(context.cacheDir, "reportes").apply { mkdirs() }
            // Solo se guarda el último reporte: no se acumulan copias con datos de salud.
            carpeta.listFiles()?.forEach { it.delete() }
            val c = Calendar.getInstance().apply { timeInMillis = ahora }
            val nombre = String.format(
                Locale.ROOT, "historial_dosis_%04d-%02d-%02d.%s",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH), formato.extension
            )
            val archivo = File(carpeta, nombre)
            when (formato) {
                Formato.EXCEL -> archivo.writeBytes(ExcelHistorial.generar(historial, idsActivos, textosExcel(context)))
                Formato.PDF -> escribirPdf(context, archivo, historial, idsActivos, ahora, periodo)
            }

            val uri = FileProvider.getUriForFile(context, autoridad(context), archivo)
            val enviar = Intent(Intent.ACTION_SEND).apply {
                type = formato.mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.historial_exportar_asunto, context.getString(R.string.app_name)))
                clipData = ClipData.newRawUri(nombre, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(enviar, context.getString(R.string.historial_exportar_titulo)).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, context.getString(R.string.historial_exportar_sin_apps), Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.historial_exportar_error), Toast.LENGTH_LONG).show()
        }
    }

    /** Textos de la hoja de Excel en el idioma del teléfono. */
    private fun textosExcel(context: Context) = ExcelHistorial.Textos(
        hoja = context.getString(R.string.historial_excel_hoja),
        fecha = context.getString(R.string.historial_pdf_col_fecha),
        hora = context.getString(R.string.historial_pdf_col_hora),
        medicamento = context.getString(R.string.historial_pdf_col_medicamento),
        estado = context.getString(R.string.historial_pdf_col_estado),
        tomada = context.getString(R.string.historial_estado_tomada),
        omitida = context.getString(R.string.historial_estado_omitida),
        eliminada = context.getString(R.string.historial_pdf_eliminada),
        ingles = Idioma.esIngles(),
        lengua = Idioma.lengua()
    )

    // ── PDF (A4 en puntos: 595 × 842) ──

    private const val ANCHO = 595
    private const val ALTO = 842
    private const val MARGEN = 40f
    private const val DERECHA = ANCHO - MARGEN

    // Tabla: Fecha | Hora | Medicamento | Estado
    private const val ALTO_TITULOS = 24f
    private const val ALTO_FILA = 21f
    private const val PAD_CELDA = 8f
    private val BORDES_COLUMNAS = floatArrayOf(MARGEN, MARGEN + 82f, MARGEN + 150f, DERECHA - 92f, DERECHA)
    /** Lo más abajo que puede llegar la tabla (queda sitio para el pie de página). */
    private const val LIMITE_INFERIOR = ALTO - MARGEN - 22f

    // Colores de impresión: legibles en papel blanco (el neon de la app no se lee impreso).
    private const val VERDE = 0xFF1F6B33.toInt()
    private const val VERDE_SUAVE = 0xFFE8F3EB.toInt()
    private const val ROJO = 0xFFB3261E.toInt()
    private const val GRIS = 0xFF52525B.toInt()
    private const val NEGRO = 0xFF09090B.toInt()
    private const val LINEA = 0xFFD4D4D8.toInt()
    private const val CEBRA = 0xFFF6F7F6.toInt()

    /** Icono de la app como imagen; null si no se pudo dibujar (el PDF sale igual, sin logo). */
    private fun logo(context: Context, px: Int): Bitmap? = try {
        ContextCompat.getDrawable(context, R.mipmap.ic_launcher)?.let { d ->
            Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { bmp ->
                d.setBounds(0, 0, px, px)
                d.draw(Canvas(bmp))
            }
        }
    } catch (e: Exception) {
        null
    }

    /** Línea base para centrar el texto en vertical dentro de una fila. */
    private fun baseCentrada(arriba: Float, alto: Float, p: Paint): Float =
        arriba + alto / 2f - (p.ascent() + p.descent()) / 2f

    private fun escribirPdf(
        context: Context,
        archivo: File,
        lista: List<RegistroDosis>,
        idsActivos: Set<Long>,
        ahoraMs: Long,
        periodo: String?
    ) {
        // Fechas del PDF: día/mes/año en español y portugués, mes/día/año en inglés.
        val lengua = Idioma.lengua()
        val nombreApp = context.getString(R.string.app_name)
        val txtTomada = context.getString(R.string.historial_estado_tomada)
        val txtOmitida = context.getString(R.string.historial_estado_omitida)
        val txtEliminada = context.getString(R.string.historial_pdf_eliminada)
        val columnas = listOf(
            context.getString(R.string.historial_pdf_col_fecha),
            context.getString(R.string.historial_pdf_col_hora),
            context.getString(R.string.historial_pdf_col_medicamento),
            context.getString(R.string.historial_pdf_col_estado)
        )

        val titulo = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; color = NEGRO; typeface = Typeface.DEFAULT_BOLD }
        val marca = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f; color = VERDE; typeface = Typeface.DEFAULT_BOLD }
        val normal = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f; color = NEGRO }
        val secundario = TextPaint(normal).apply { color = GRIS }
        val negrita = TextPaint(normal).apply { typeface = Typeface.DEFAULT_BOLD }
        val tituloColumna = TextPaint(negrita).apply { color = 0xFFFFFFFF.toInt() }
        val estadoTomada = TextPaint(negrita).apply { color = VERDE }
        val estadoOmitida = TextPaint(negrita).apply { color = ROJO }
        val relleno = Paint().apply { style = Paint.Style.FILL }
        val linea = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LINEA; strokeWidth = 0.7f; style = Paint.Style.STROKE }
        val lineaDia = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GRIS; strokeWidth = 1.1f }
        val pinturaLogo = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // El logo se dibuja a 4× para que se vea nítido al imprimir.
        val imagenLogo = logo(context, 192)

        val doc = PdfDocument()
        var numPagina = 0
        lateinit var pagina: PdfDocument.Page
        lateinit var canvas: Canvas
        var y = 0f

        fun piePagina() {
            canvas.drawLine(MARGEN, ALTO - 36f, DERECHA, ALTO - 36f, linea)
            canvas.drawText(context.getString(R.string.historial_pdf_pie, nombreApp, numPagina), MARGEN, ALTO - 22f, secundario)
        }

        /** Logo arriba a la izquierda, título y nombre de la app al lado. */
        fun encabezado() {
            val lado = if (numPagina == 1) 50f else 30f
            imagenLogo?.let { canvas.drawBitmap(it, null, RectF(MARGEN, MARGEN, MARGEN + lado, MARGEN + lado), pinturaLogo) }
            val xTexto = if (imagenLogo != null) MARGEN + lado + 12f else MARGEN
            if (numPagina == 1) {
                canvas.drawText(context.getString(R.string.historial_pdf_titulo), xTexto, MARGEN + 22f, titulo)
                canvas.drawText(nombreApp, xTexto, MARGEN + 40f, marca)
            } else {
                canvas.drawText(context.getString(R.string.historial_pdf_titulo), xTexto, MARGEN + 13f, negrita)
                canvas.drawText(nombreApp, xTexto, MARGEN + 26f, marca)
            }
            y = MARGEN + lado + 10f
            // Raya verde bajo el encabezado
            relleno.color = VERDE
            canvas.drawRect(MARGEN, y, DERECHA, y + 2f, relleno)
            y += 16f
        }

        /** Periodo, fecha de generación y conteos, en un recuadro (solo en la primera página). */
        fun resumen() {
            val tomadas = lista.count { it.estado == EstadoDosis.TOMADA }
            val alto = if (periodo != null) 58f else 42f
            relleno.color = VERDE_SUAVE
            canvas.drawRoundRect(RectF(MARGEN, y, DERECHA, y + alto), 6f, 6f, relleno)
            var yt = y + 17f
            if (periodo != null) {
                canvas.drawText(context.getString(R.string.historial_reporte_periodo, periodo), MARGEN + 12f, yt, negrita)
                yt += 16f
            }
            canvas.drawText(
                context.getString(R.string.historial_reporte_resumen, lista.size, tomadas, lista.size - tomadas),
                MARGEN + 12f, yt, normal
            )
            yt += 16f
            canvas.drawText(
                context.getString(
                    R.string.historial_reporte_generado,
                    "${Historial.fechaCorta(ahoraMs, lengua)} ${Historial.horaCorta(ahoraMs)}"
                ),
                MARGEN + 12f, yt, secundario
            )
            y += alto + 16f
        }

        /** Fila de títulos de la tabla, con fondo verde. Se repite en cada página. */
        fun titulosTabla() {
            relleno.color = VERDE
            canvas.drawRect(BORDES_COLUMNAS.first(), y, BORDES_COLUMNAS.last(), y + ALTO_TITULOS, relleno)
            val base = baseCentrada(y, ALTO_TITULOS, tituloColumna)
            columnas.forEachIndexed { i, t -> canvas.drawText(t, BORDES_COLUMNAS[i] + PAD_CELDA, base, tituloColumna) }
            y += ALTO_TITULOS
        }

        fun nuevaPagina() {
            if (numPagina > 0) { piePagina(); doc.finishPage(pagina) }
            numPagina++
            pagina = doc.startPage(PdfDocument.PageInfo.Builder(ANCHO, ALTO, numPagina).create())
            canvas = pagina.canvas
            encabezado()
            if (numPagina == 1) resumen()
            titulosTabla()
        }

        /** Una fila con bordes en todas las celdas (y fondo cebra en las pares). */
        fun fila(textos: List<String>, pinturas: List<TextPaint>, cebra: Boolean, cambioDeDia: Boolean) {
            val arriba = y
            val abajo = y + ALTO_FILA
            if (cebra) {
                relleno.color = CEBRA
                canvas.drawRect(BORDES_COLUMNAS.first(), arriba, BORDES_COLUMNAS.last(), abajo, relleno)
            }
            BORDES_COLUMNAS.forEach { x -> canvas.drawLine(x, arriba, x, abajo, linea) }
            canvas.drawLine(BORDES_COLUMNAS.first(), abajo, BORDES_COLUMNAS.last(), abajo, linea)
            // Raya más marcada donde empieza otro día: separa los días a simple vista.
            if (cambioDeDia) canvas.drawLine(BORDES_COLUMNAS.first(), arriba, BORDES_COLUMNAS.last(), arriba, lineaDia)
            textos.forEachIndexed { i, t ->
                val p = pinturas[i]
                val ancho = BORDES_COLUMNAS[i + 1] - BORDES_COLUMNAS[i] - PAD_CELDA * 2
                // Textos largos se recortan con "…" para no pisar la columna siguiente.
                val recortado = TextUtils.ellipsize(t, p, ancho, TextUtils.TruncateAt.END).toString()
                canvas.drawText(recortado, BORDES_COLUMNAS[i] + PAD_CELDA, baseCentrada(arriba, ALTO_FILA, p), p)
            }
            y = abajo
        }

        nuevaPagina()
        if (lista.isEmpty()) {
            fila(listOf(context.getString(R.string.historial_reporte_vacio), "", "", ""),
                listOf(secundario, secundario, secundario, secundario), cebra = false, cambioDeDia = false)
        }

        var indice = 0
        var diaAnterior: Long? = null
        Historial.porDiaParaReporte(lista).forEach { (inicioDia, registros) ->
            registros.forEach { r ->
                var cambioDeDia = diaAnterior != null && diaAnterior != inicioDia
                if (y + ALTO_FILA > LIMITE_INFERIOR) {
                    nuevaPagina()
                    cambioDeDia = false // la página nueva ya empieza con los títulos
                }
                val tomada = r.estado == EstadoDosis.TOMADA
                fila(
                    textos = listOf(
                        Historial.fechaCorta(r.instanteMs, lengua),
                        Historial.horaCorta(r.instanteMs),
                        Historial.textoMedicamento(r, r.medId in idsActivos, txtEliminada),
                        if (tomada) txtTomada else txtOmitida
                    ),
                    pinturas = listOf(normal, normal, normal, if (tomada) estadoTomada else estadoOmitida),
                    cebra = indice % 2 == 1,
                    cambioDeDia = cambioDeDia
                )
                diaAnterior = inicioDia
                indice++
            }
        }

        piePagina()
        doc.finishPage(pagina)
        try {
            archivo.outputStream().use { doc.writeTo(it) }
        } finally {
            doc.close()
            imagenLogo?.recycle()
        }
    }
}
