package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class HistorialTest {

    /** Lunes 6 de enero de 2025 a la hora indicada. */
    private fun lunes(h: Int, m: Int = 0): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.JANUARY, 6, h, m, 0)
    }.timeInMillis

    private val hora = 60L * 60 * 1000
    private val aspirina = Medicamento(1, "Aspirina", "100 mg", 9 * 60, 8, TODOS_LOS_DIAS) // 1, 9, 17 h
    private val losartan = Medicamento(2, "Losartán", "50 mg", 20 * 60, 24, TODOS_LOS_DIAS)

    @Test
    fun marcarTomada_guardaNombreYHora() {
        val clave = Historial.claveDe(1, lunes(9))
        val h = Historial.registrarTomada(emptyList(), listOf(aspirina), clave, lunes(9, 3))
        val r = h.single()
        assertEquals(EstadoDosis.TOMADA, r.estado)
        assertEquals("Aspirina", r.nombre)
        assertEquals("100 mg", r.dosis)
        assertEquals(lunes(9), r.instanteMs)
    }

    @Test
    fun tomasSinMarcar_quedanOmitidas() {
        // Revisión de 8:00 a 18:00: la de las 9:00 se tomó, la de las 17:00 no.
        val tomadas = setOf(Historial.claveDe(1, lunes(9)))
        val nuevas = Historial.omitidasNuevas(listOf(aspirina), emptyList(), tomadas, lunes(8), lunes(18), lunes(19))
        assertEquals(listOf(lunes(17)), nuevas.map { it.instanteMs })
        assertTrue(nuevas.all { it.estado == EstadoDosis.OMITIDA })
    }

    @Test
    fun noDuplicaLoQueYaEstaEnElHistorial() {
        val previa = Historial.omitidasNuevas(listOf(aspirina), emptyList(), emptySet(), lunes(8), lunes(18), lunes(19))
        val otraVez = Historial.omitidasNuevas(listOf(aspirina), previa, emptySet(), lunes(8), lunes(18), lunes(19))
        assertTrue(otraVez.isEmpty())
    }

    @Test
    fun marcarTardeCorrigeOmitida() {
        val omitida = Historial.omitidasNuevas(listOf(aspirina), emptyList(), emptySet(), lunes(16), lunes(18), lunes(19))
        val corregida = Historial.registrarTomada(omitida, listOf(aspirina), Historial.claveDe(1, lunes(17)), lunes(19))
        assertEquals(EstadoDosis.TOMADA, corregida.single().estado)
    }

    @Test
    fun desmarcar_pasadoElMargenQuedaOmitida() {
        val clave = Historial.claveDe(1, lunes(9))
        val h = Historial.registrarTomada(emptyList(), listOf(aspirina), clave, lunes(9))
        // A las 9:20 aún está a tiempo: se quita.
        assertTrue(Historial.quitarTomada(h, clave, lunes(9, 20)).isEmpty())
        // A las 9:31 ya pasó el margen de 30 min: queda omitida.
        assertEquals(EstadoDosis.OMITIDA, Historial.quitarTomada(h, clave, lunes(9, 31)).single().estado)
    }

    @Test
    fun margenDeOmision_es30Minutos() {
        assertEquals(30L * 60 * 1000, Historial.MARGEN_OMISION_MS)
        // Toma de las 9:00 sin marcar: a las 9:29 todavía no es omitida; a las 9:31 sí.
        val antes = Historial.omitidasNuevas(listOf(aspirina), emptyList(), emptySet(),
            lunes(8), lunes(9, 29) - Historial.MARGEN_OMISION_MS, lunes(9, 29))
        assertTrue(antes.isEmpty())
        val despues = Historial.omitidasNuevas(listOf(aspirina), emptyList(), emptySet(),
            lunes(8), lunes(9, 31) - Historial.MARGEN_OMISION_MS, lunes(9, 31))
        assertEquals(listOf(lunes(9)), despues.map { it.instanteMs })
    }

    @Test
    fun noCuentaTomasAntesDeCrearLaMedicina() {
        val creadaA830 = aspirina.copy(id = lunes(8, 30))
        val nuevas = Historial.omitidasNuevas(listOf(creadaA830), emptyList(), emptySet(), lunes(0), lunes(10), lunes(11))
        // La de la 1:00 AM fue antes de crearla; solo cuenta la de las 9:00.
        assertEquals(listOf(lunes(9)), nuevas.map { it.instanteMs })
    }

    @Test
    fun modoPrueba_noLlenaElHistorialDeOmitidas() {
        val prueba = Medicamento(3, "Prueba", "", 9 * 60, 8, TODOS_LOS_DIAS, intervaloMinutos = 1)
        assertTrue(Historial.omitidasNuevas(listOf(prueba), emptyList(), emptySet(), lunes(8), lunes(10), lunes(11)).isEmpty())
    }

    @Test
    fun filtro_soloActivasPorDefecto() {
        val h = Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, lunes(9)), lunes(9)) +
            Historial.registrarTomada(emptyList(), listOf(losartan), Historial.claveDe(2, lunes(20)), lunes(20))
        // Losartán se eliminó: solo queda Aspirina activa.
        assertEquals(listOf(1L), Historial.paraMostrar(h, setOf(1L), soloActivas = true).map { it.medId })
        // "Todas": ambas, la más reciente primero.
        assertEquals(listOf(2L, 1L), Historial.paraMostrar(h, setOf(1L), soloActivas = false).map { it.medId })
    }

    @Test
    fun podar_borraLoMuyViejo() {
        val viejo = Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, lunes(9)), lunes(9))
        val dentroDe100Dias = lunes(9) + 100L * 24 * hora
        assertTrue(Historial.podar(viejo, dentroDe100Dias).isEmpty())
    }

    @Test
    fun podar_noBorraElDia30_hayGraciaHasta35() {
        val h = Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, lunes(9)), lunes(9))
        fun dias(n: Long) = lunes(9) + n * 24 * hora
        assertEquals(35, Historial.DIAS_GUARDADOS)
        // El día 30 y los días de gracia siguientes el registro sigue ahí.
        assertEquals(1, Historial.podar(h, dias(29)).size)
        assertEquals(1, Historial.podar(h, dias(30)).size)
        assertEquals(1, Historial.podar(h, dias(31)).size)
        assertEquals(1, Historial.podar(h, dias(34)).size)
        assertEquals(1, Historial.podar(h, dias(35) - 1).size)
        // Solo pasado el periodo de gracia se borra.
        assertTrue(Historial.podar(h, dias(35)).isEmpty())
        assertTrue(Historial.podar(h, dias(36)).isEmpty())
    }

    @Test
    fun textoMedicamento_conDosisYEliminada() {
        val r = Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, lunes(9)), lunes(9)).single()
        assertEquals("Aspirina (100 mg)", Historial.textoMedicamento(r, activa = true, txtEliminada = "eliminada"))
        assertEquals("Aspirina (100 mg) · eliminada", Historial.textoMedicamento(r, activa = false, txtEliminada = "eliminada"))
        assertEquals("Aspirina", Historial.textoMedicamento(r.copy(dosis = ""), activa = true, txtEliminada = "x"))
    }

    @Test
    fun aviso_apareceDesde25Dias() {
        val h = Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, lunes(9)), lunes(9))
        assertTrue(!Historial.hayProximosABorrar(h, lunes(9) + 24L * 24 * hora))
        assertTrue(Historial.hayProximosABorrar(h, lunes(9) + 26L * 24 * hora))
    }

    @Test
    fun reportePorDia_masRecientePrimero() {
        val h = Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, lunes(9)), lunes(9)) +
            Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, lunes(9) + 24 * hora), lunes(10))
        val dias = Historial.porDiaParaReporte(h)
        assertEquals(2, dias.size)
        assertEquals("Martes 07/01/2025", Historial.encabezadoReporte(dias[0].first))
        assertEquals("Lunes 06/01/2025", Historial.encabezadoReporte(dias[1].first))
    }

    @Test
    fun filtrar_porEstado() {
        val h = Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, lunes(9)), lunes(9)) +
            Historial.omitidasNuevas(listOf(losartan), emptyList(), emptySet(), lunes(19), lunes(21), lunes(22))
        assertEquals(2, Historial.filtrar(h, Historial.Filtro.TODAS).size)
        assertEquals(listOf(1L), Historial.filtrar(h, Historial.Filtro.TOMADAS).map { it.medId })
        assertEquals(listOf(2L), Historial.filtrar(h, Historial.Filtro.OMITIDAS).map { it.medId })
        // Más reciente primero.
        assertEquals(listOf(2L, 1L), Historial.filtrar(h, Historial.Filtro.TODAS).map { it.medId })
    }

    @Test
    fun pagina_cortaYAjustaIndice() {
        val h = (0 until 25).map { i ->
            Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, lunes(0) + i * hora), lunes(0)).single()
        }
        val p1 = Historial.pagina(h, 0, 12)
        assertEquals(12, p1.registros.size); assertEquals(3, p1.total)
        val ultima = Historial.pagina(h, 2, 12)
        assertEquals(1, ultima.registros.size)
        // Página que ya no existe (la lista se achicó): queda en la última.
        assertEquals(2, Historial.pagina(h, 9, 12).indice)
        // Lista vacía: una sola página, sin registros.
        val vacia = Historial.pagina(emptyList(), 0, 12)
        assertEquals(1, vacia.total); assertTrue(vacia.registros.isEmpty())
    }

    @Test
    fun fechaTarjeta_formatoCorto() {
        assertEquals("6 Ene - 12:00 PM", Historial.fechaTarjeta(lunes(12)))
    }

    @Test
    fun rangoUltimosDias_incluyeDiasCompletos() {
        // Hoy: lunes 6 de enero de 2025 a las 10:00. 15 días = del 23 de diciembre al 6 de enero.
        val ahora = lunes(10)
        val (desde, hasta) = Historial.rangoUltimosDias(15, ahora)
        val dia = 24 * hora
        assertEquals(lunes(0) - 14 * dia, desde)
        assertEquals(lunes(0) + dia, hasta) // medianoche del martes, excluida
        assertEquals(15, Historial.diasEnRango(desde, hasta))

        val h = listOf(lunes(0) - 14 * dia + hora, lunes(0) - 14 * dia - hora, lunes(23)).map {
            Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, it), it).single()
        }
        // Entra la de hace 14 días a la 1 AM y la de hoy 11 PM; no la de hace 15 días a las 11 PM.
        assertEquals(listOf(h[0], h[2]), Historial.enRango(h, desde, hasta))
    }

    @Test
    fun selector_utcADiaLocal() {
        // El selector entrega medianoche UTC; debe quedar el mismo día del calendario local.
        val utc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear(); set(2025, java.util.Calendar.JANUARY, 6)
        }.timeInMillis
        assertEquals(lunes(0), Historial.diaLocalDesdeUtc(utc))
        assertEquals(utc, Historial.utcDesdeDiaLocal(lunes(15)))
        // Un solo día elegido: de su medianoche a la siguiente.
        assertEquals(lunes(0) to lunes(0) + 24 * hora, Historial.rangoDesdeSelector(utc, null))
        assertEquals("06/01/2025", Historial.descripcionPeriodo(lunes(0), lunes(0) + 24 * hora))
    }

    @Test
    fun selector_utcADiaLocal_enOtrasZonas() {
        // Colombia (UTC-5) y Japón (UTC+9): la conversión no corre el día.
        val original = java.util.TimeZone.getDefault()
        try {
            for (zona in listOf("America/Bogota", "Asia/Tokyo")) {
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zona))
                val utc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                    clear(); set(2025, java.util.Calendar.MARCH, 25)
                }.timeInMillis
                val local = Historial.diaLocalDesdeUtc(utc)
                assertEquals("25/03/2025", Historial.fechaCorta(local))
                assertEquals(utc, Historial.utcDesdeDiaLocal(local))
            }
        } finally {
            java.util.TimeZone.setDefault(original)
        }
    }

    @Test
    fun fechas_enIngles() {
        assertEquals("Jan 6 - 12:00 PM", Historial.fechaTarjeta(lunes(12), ingles = true))
        assertEquals("01/06/2025", Historial.fechaCorta(lunes(0), ingles = true))
        assertEquals("Monday 01/06/2025", Historial.encabezadoReporte(lunes(0), ingles = true))
        val dia = 24 * hora
        assertEquals("01/06/2025 to 01/07/2025", Historial.descripcionPeriodo(lunes(0), lunes(0) + 2 * dia, ingles = true))
        assertEquals("06/01/2025 al 07/01/2025", Historial.descripcionPeriodo(lunes(0), lunes(0) + 2 * dia))
        assertEquals("Today", Historial.etiquetaFecha(lunes(9), lunes(15), ingles = true))
        assertEquals("Yesterday", Historial.etiquetaFecha(lunes(9) - dia, lunes(15), ingles = true))
        assertEquals("Saturday, January 4", Historial.etiquetaFecha(lunes(9) - 2 * dia, lunes(15), ingles = true))
    }

    @Test
    fun json_idaYVuelta() {
        val h = Historial.registrarTomada(emptyList(), listOf(aspirina), Historial.claveDe(1, lunes(9)), lunes(9, 2)) +
            Historial.omitidasNuevas(listOf(losartan), emptyList(), emptySet(), lunes(19), lunes(21), lunes(22))
        assertEquals(h, Historial.listaDesdeJson(Historial.listaAJson(h)))
        assertTrue(Historial.listaDesdeJson("no es json").isEmpty())
    }

    @Test
    fun adherenciaSemanalPorDia() {
        val ahora = java.util.Calendar.getInstance().apply { set(2026, 9, 20, 15, 0, 0) }.timeInMillis
        val dia = 24L * 60 * 60 * 1000
        fun r(instante: Long, estado: EstadoDosis) = RegistroDosis("1@$instante", 1, "X", "", instante, estado, instante)
        val lista = listOf(
            r(ahora - 1000, EstadoDosis.TOMADA),          // hoy
            r(ahora - 2000, EstadoDosis.OMITIDA),         // hoy
            r(ahora - dia, EstadoDosis.TOMADA),           // ayer
            r(ahora - 10 * dia, EstadoDosis.TOMADA)       // fuera de la semana
        )
        val a = Historial.adherenciaSemanal(lista, ahora)
        org.junit.Assert.assertEquals(7, a.size)
        org.junit.Assert.assertEquals(0.5f, a[6]!!, 0.001f)
        org.junit.Assert.assertEquals(1f, a[5]!!, 0.001f)
        org.junit.Assert.assertNull(a[0])
    }

    @Test
    fun constanciaPorDiaYRacha() {
        val ahora = java.util.Calendar.getInstance().apply { set(2026, 9, 20, 15, 0, 0) }.timeInMillis
        val dia = 24L * 60 * 60 * 1000
        var n = 0L
        fun r(instante: Long, estado: EstadoDosis) = RegistroDosis("${++n}@$instante", n, "X", "", instante, estado, instante)
        val lista = listOf(
            r(ahora - 1000, EstadoDosis.TOMADA),              // hoy: completo
            r(ahora - dia, EstadoDosis.TOMADA),               // ayer: completo
            r(ahora - dia - 1000, EstadoDosis.TOMADA),
            // anteayer: sin tomas (no corta la racha)
            r(ahora - 3 * dia, EstadoDosis.TOMADA),           // hace 3: completo
            r(ahora - 4 * dia, EstadoDosis.TOMADA),           // hace 4: parcial (corta la racha)
            r(ahora - 4 * dia - 1000, EstadoDosis.OMITIDA),
            r(ahora - 5 * dia, EstadoDosis.OMITIDA)           // hace 5: omitido
            // hace 6: sin tomas
        )
        val c = Historial.constancia(lista, ahora)
        org.junit.Assert.assertEquals(
            listOf(
                DiaConstancia.SIN_TOMAS, DiaConstancia.OMITIDO, DiaConstancia.PARCIAL, DiaConstancia.COMPLETO,
                DiaConstancia.SIN_TOMAS, DiaConstancia.COMPLETO, DiaConstancia.COMPLETO
            ),
            c.dias
        )
        org.junit.Assert.assertEquals(3, c.cumplidos)
        org.junit.Assert.assertEquals(5, c.conTomas)
        org.junit.Assert.assertEquals(3, c.racha)
    }

    @Test
    fun constanciaSinHistorialYRachaQueSuperaLaSemana() {
        val ahora = java.util.Calendar.getInstance().apply { set(2026, 9, 20, 15, 0, 0) }.timeInMillis
        val dia = 24L * 60 * 60 * 1000
        val vacia = Historial.constancia(emptyList(), ahora)
        org.junit.Assert.assertEquals(List(7) { DiaConstancia.SIN_TOMAS }, vacia.dias)
        org.junit.Assert.assertEquals(0, vacia.conTomas)
        org.junit.Assert.assertEquals(0, vacia.racha)
        // 10 días seguidos cumplidos: la racha mira más allá de los 7 días.
        val diez = (0 until 10).map { i -> RegistroDosis("1@$i", 1, "X", "", ahora - i * dia - 1000, EstadoDosis.TOMADA, 0) }
        org.junit.Assert.assertEquals(10, Historial.constancia(diez, ahora).racha)
        // Una omisión hoy corta la racha.
        val conOmision = diez + RegistroDosis("2@0", 2, "Y", "", ahora - 500, EstadoDosis.OMITIDA, 0)
        org.junit.Assert.assertEquals(0, Historial.constancia(conOmision, ahora).racha)
    }

    @Test
    fun agrupaPorDiaConEtiquetasYConteos() {
        val ahora = java.util.Calendar.getInstance().apply { set(2026, 9, 20, 15, 0, 0) }.timeInMillis
        val dia = 24L * 60 * 60 * 1000
        fun r(medId: Long, instante: Long, estado: EstadoDosis) =
            RegistroDosis("$medId@$instante", medId, "X", "", instante, estado, instante)
        val grupos = Historial.agruparPorDia(
            listOf(
                r(1, ahora - 3 * dia, EstadoDosis.TOMADA),
                r(1, ahora - 1000, EstadoDosis.TOMADA),
                r(2, ahora - 2000, EstadoDosis.OMITIDA),
                r(1, ahora - dia, EstadoDosis.OMITIDA)
            ),
            ahora
        )
        org.junit.Assert.assertEquals(listOf("Hoy", "Ayer", "Sábado 17 de octubre"), grupos.map { it.etiqueta })
        org.junit.Assert.assertEquals(1, grupos[0].tomadas)
        org.junit.Assert.assertEquals(1, grupos[0].omitidas)
        org.junit.Assert.assertEquals(ahora - 1000, grupos[0].registros.first().instanteMs) // más reciente primero
    }
}
