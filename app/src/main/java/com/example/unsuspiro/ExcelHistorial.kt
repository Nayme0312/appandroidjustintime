package com.example.unsuspiro

import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Historial en Excel (.xlsx) con columnas Fecha | Hora | Medicamento | Estado.
 *
 * Se arma a mano (un .xlsx es un ZIP con unos XML), sin librerías: no suma peso a la app.
 * Fecha y hora van como valores de Excel de verdad (no texto), así el médico o el familiar
 * puede ordenar y filtrar. La fila de títulos queda fija y con filtro.
 * Funciones puras: se prueban en ExcelHistorialTest.
 */
object ExcelHistorial {

    const val MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    /** Textos de la hoja en el idioma del teléfono; [ES] es el español por defecto (pruebas JVM). */
    data class Textos(
        val hoja: String,
        val fecha: String,
        val hora: String,
        val medicamento: String,
        val estado: String,
        val tomada: String,
        val omitida: String,
        val eliminada: String,
        /** Fechas mes/día/año. */
        val ingles: Boolean = false,
        /** Idioma de la hoja; sale de [ingles] si no se pasa. Portugués: día/mes/año. */
        val lengua: Lengua = Lengua.de(ingles)
    ) {
        companion object {
            val ES = Textos("Historial", "Fecha", "Hora", "Medicamento", "Estado", "Tomada", "Omitida", "eliminada")
        }
    }

    // Estilos (índices de cellXfs en styles.xml)
    private const val S_TITULO = 1
    private const val S_FECHA = 2
    private const val S_HORA = 3
    private const val S_TEXTO = 4
    private const val S_TOMADA = 5
    private const val S_OMITIDA = 6

    /** Genera el .xlsx. Registros del más reciente al más viejo, igual que el PDF. */
    fun generar(lista: List<RegistroDosis>, idsActivos: Set<Long>, textos: Textos = Textos.ES): ByteArray {
        val ordenada = lista.sortedByDescending { it.instanteMs }
        val salida = ByteArrayOutputStream()
        ZipOutputStream(salida).use { zip ->
            fun entrada(nombre: String, xml: String) {
                zip.putNextEntry(ZipEntry(nombre))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entrada("[Content_Types].xml", CONTENT_TYPES)
            entrada("_rels/.rels", RELS)
            entrada("xl/workbook.xml", workbook(nombreHoja(textos.hoja), ordenada.size + 1))
            entrada("xl/_rels/workbook.xml.rels", WORKBOOK_RELS)
            // [Textos.ingles] manda también tras un copy(ingles = true), que no cambia [Textos.lengua].
            entrada("xl/styles.xml", estilos(if (textos.ingles) Lengua.EN else textos.lengua))
            entrada("xl/worksheets/sheet1.xml", hoja(ordenada, idsActivos, textos))
        }
        return salida.toByteArray()
    }

    /**
     * Número de serie de Excel (días desde el 30/12/1899) para el día local de [ms].
     * Se arma con año/mes/día del calendario local para que la zona horaria no corra el día.
     */
    fun serialFecha(ms: Long): Long {
        val local = Calendar.getInstance().apply { timeInMillis = ms }
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
        }
        return utc.timeInMillis / DIA_MS + DIAS_1899_A_1970
    }

    /** Fracción del día (0 a 1) de la hora local de [ms]: así Excel la muestra como hora. */
    fun fraccionHora(ms: Long): Double {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return (c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)) / (24.0 * 60)
    }

    private const val DIA_MS = 24L * 60 * 60 * 1000
    private const val DIAS_1899_A_1970 = 25569L

    private fun hoja(lista: List<RegistroDosis>, idsActivos: Set<Long>, t: Textos): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        // Fila de títulos fija al bajar.
        append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        append("""<sheetFormatPr defaultRowHeight="18" customHeight="1"/>""")
        append("""<cols><col min="1" max="1" width="14" customWidth="1"/><col min="2" max="2" width="12" customWidth="1"/>""")
        append("""<col min="3" max="3" width="44" customWidth="1"/><col min="4" max="4" width="14" customWidth="1"/></cols>""")
        append("<sheetData>")
        append("""<row r="1" ht="22" customHeight="1">""")
        listOf(t.fecha, t.hora, t.medicamento, t.estado).forEachIndexed { i, s -> celdaTexto("${COLUMNAS[i]}1", s, S_TITULO) }
        append("</row>")
        lista.forEachIndexed { i, r ->
            val fila = i + 2
            val tomada = r.estado == EstadoDosis.TOMADA
            append("""<row r="$fila">""")
            append("""<c r="A$fila" s="$S_FECHA"><v>${serialFecha(r.instanteMs)}</v></c>""")
            append("""<c r="B$fila" s="$S_HORA"><v>${fraccionHora(r.instanteMs)}</v></c>""")
            celdaTexto("C$fila", Historial.textoMedicamento(r, r.medId in idsActivos, t.eliminada), S_TEXTO)
            celdaTexto("D$fila", if (tomada) t.tomada else t.omitida, if (tomada) S_TOMADA else S_OMITIDA)
            append("</row>")
        }
        append("</sheetData>")
        append("""<autoFilter ref="A1:D${lista.size + 1}"/>""")
        append("""<pageMargins left="0.5" right="0.5" top="0.6" bottom="0.6" header="0.3" footer="0.3"/>""")
        append("</worksheet>")
    }

    private fun StringBuilder.celdaTexto(ref: String, texto: String, estilo: Int) {
        append("""<c r="$ref" t="inlineStr" s="$estilo"><is><t xml:space="preserve">""")
        append(escapar(texto))
        append("</t></is></c>")
    }

    private val COLUMNAS = listOf("A", "B", "C", "D")

    /** Escapa XML y quita caracteres de control que romperían el archivo. */
    fun escapar(s: String): String = buildString {
        s.forEach { ch ->
            when {
                ch == '&' -> append("&amp;")
                ch == '<' -> append("&lt;")
                ch == '>' -> append("&gt;")
                ch == '"' -> append("&quot;")
                ch < ' ' && ch != '\t' && ch != '\n' && ch != '\r' -> Unit
                else -> append(ch)
            }
        }
    }

    /** Excel no acepta en el nombre de la hoja : \ / ? * [ ] ni más de 31 letras. */
    private fun nombreHoja(s: String): String =
        s.filterNot { it in ":\\/?*[]'" }.take(31).ifBlank { "Hoja1" }

    private fun workbook(hoja: String, ultimaFila: Int) =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
            """<sheets><sheet name="${escapar(hoja)}" sheetId="1" r:id="rId1"/></sheets>""" +
            """<definedNames><definedName name="_xlnm._FilterDatabase" localSheetId="0" hidden="1">'${escapar(hoja)}'!${'$'}A${'$'}1:${'$'}D${'$'}$ultimaFila</definedName></definedNames>""" +
            "</workbook>"

    private fun estilos(lengua: Lengua): String {
        // Solo el inglés va mes/día/año; español y portugués, día/mes/año.
        val formatoFecha = if (lengua == Lengua.EN) "mm/dd/yyyy" else "dd/mm/yyyy"
        val borde = """<border><left style="thin"><color rgb="FFD4D4D8"/></left><right style="thin"><color rgb="FFD4D4D8"/></right>""" +
            """<top style="thin"><color rgb="FFD4D4D8"/></top><bottom style="thin"><color rgb="FFD4D4D8"/></bottom><diagonal/></border>"""
        val centro = """<alignment vertical="center"/>"""
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<numFmts count="2"><numFmt numFmtId="164" formatCode="$formatoFecha"/><numFmt numFmtId="165" formatCode="h:mm AM/PM"/></numFmts>""" +
            """<fonts count="4">""" +
            """<font><sz val="11"/><color rgb="FF09090B"/><name val="Calibri"/><family val="2"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/><family val="2"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FF1F6B33"/><name val="Calibri"/><family val="2"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFB3261E"/><name val="Calibri"/><family val="2"/></font>""" +
            "</fonts>" +
            """<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FF1F6B33"/><bgColor indexed="64"/></patternFill></fill></fills>""" +
            """<borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border>$borde</borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="7">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">$centro</xf>""" +
            """<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
            """<xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1">$centro</xf>""" +
            """<xf numFmtId="0" fontId="2" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">$centro</xf>""" +
            """<xf numFmtId="0" fontId="3" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">$centro</xf>""" +
            "</cellXfs>" +
            """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""" +
            "</styleSheet>"
    }

    private const val CONTENT_TYPES =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
            """<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" +
            """<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
            "</Types>"

    private const val RELS =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            "</Relationships>"

    private const val WORKBOOK_RELS =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
            "</Relationships>"
}
