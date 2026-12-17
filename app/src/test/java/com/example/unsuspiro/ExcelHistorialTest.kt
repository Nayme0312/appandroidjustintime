package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Calendar
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class ExcelHistorialTest {

    private fun lunes(h: Int, m: Int = 0): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.JANUARY, 6, h, m, 0)
    }.timeInMillis

    private val aspirina = Medicamento(1, "Aspirina", "100 mg", 9 * 60, 8, TODOS_LOS_DIAS)
    private val losartan = Medicamento(2, "Losartán & <Co>", "50 mg", 20 * 60, 24, TODOS_LOS_DIAS)

    private fun historial() =
        Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, lunes(9)), lunes(9)) +
            Historial.omitidasNuevas(listOf(losartan), emptyList(), emptySet(), lunes(19), lunes(21), lunes(22))

    /** Abre el .xlsx (un ZIP) y devuelve cada archivo interno como texto. */
    private fun abrir(bytes: ByteArray): Map<String, String> {
        val partes = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            generateSequence { zip.nextEntry }.forEach { e -> partes[e.name] = zip.readBytes().toString(Charsets.UTF_8) }
        }
        return partes
    }

    @Test
    fun xlsx_tieneLasPartesNecesariasYXmlValido() {
        val partes = abrir(ExcelHistorial.generar(historial(), setOf(1L)))
        listOf(
            "[Content_Types].xml", "_rels/.rels", "xl/workbook.xml",
            "xl/_rels/workbook.xml.rels", "xl/styles.xml", "xl/worksheets/sheet1.xml"
        ).forEach { assertTrue("falta $it", it in partes) }
        // Todos los XML deben poder leerse (un XML roto = Excel no abre el archivo).
        val lector = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        partes.values.forEach { lector.parse(ByteArrayInputStream(it.toByteArray(Charsets.UTF_8))) }
    }

    @Test
    fun xlsx_columnasEnOrdenYDatos() {
        val hoja = abrir(ExcelHistorial.generar(historial(), setOf(1L)))["xl/worksheets/sheet1.xml"]!!
        val titulos = listOf("Fecha", "Hora", "Medicamento", "Estado").map { hoja.indexOf(">$it<") }
        assertTrue(titulos.all { it > 0 })
        assertEquals(titulos.sorted(), titulos)
        // Losartán es la más reciente (20 h): va primero, y su nombre se escapa bien.
        assertTrue(hoja.indexOf("Losartán &amp; &lt;Co&gt; (50 mg) · eliminada") < hoja.indexOf("Aspirina (100 mg)"))
        assertTrue(hoja.contains(">Tomada<") && hoja.contains(">Omitida<"))
        // Fecha como número de Excel: 6/1/2025 = 45663; las 9:00 = 0.375 del día.
        assertTrue(hoja.contains("<v>45663</v>"))
        assertTrue(hoja.contains("<v>0.375</v>"))
        assertTrue(hoja.contains("""<autoFilter ref="A1:D3"/>"""))
    }

    @Test
    fun xlsx_formatoDeFechaSegunIdioma() {
        val es = abrir(ExcelHistorial.generar(historial(), setOf(1L)))["xl/styles.xml"]!!
        val en = abrir(ExcelHistorial.generar(historial(), setOf(1L), ExcelHistorial.Textos.ES.copy(ingles = true)))["xl/styles.xml"]!!
        assertTrue(es.contains("dd/mm/yyyy"))
        assertTrue(en.contains("mm/dd/yyyy"))
    }

    @Test
    fun xlsx_vacioSoloTitulos() {
        val hoja = abrir(ExcelHistorial.generar(emptyList(), emptySet()))["xl/worksheets/sheet1.xml"]!!
        assertTrue(hoja.contains(">Fecha<"))
        assertTrue(hoja.contains("""<autoFilter ref="A1:D1"/>"""))
    }

    @Test
    fun serialYHora() {
        assertEquals(45663L, ExcelHistorial.serialFecha(lunes(0)))
        assertEquals(45663L, ExcelHistorial.serialFecha(lunes(23, 59)))
        assertEquals(0.75, ExcelHistorial.fraccionHora(lunes(18)), 1e-9)
    }

    @Test
    fun escapar_quitaControlesYEscapa() {
        assertEquals("a&amp;b&lt;c&gt;&quot;d", ExcelHistorial.escapar("a&b<c>\"d\u0001"))
    }
}
