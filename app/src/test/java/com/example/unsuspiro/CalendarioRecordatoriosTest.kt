package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CalendarioRecordatoriosTest {

    private fun ms(anio: Int, mes: Int, dia: Int, h: Int, m: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(anio, mes, dia, h, m, 0) }.timeInMillis

    private fun cita(id: Long, instante: Long) = RecordatorioCita(id, "cita $id", instante)

    // "Ahora": 2 de diciembre de 2026, 10:00 a. m.
    private val ahora = ms(2026, Calendar.DECEMBER, 2, 10)

    @Test
    fun soloDeHoyEnAdelante() {
        val ayer = cita(1, ms(2026, Calendar.DECEMBER, 1, 23, 59))
        val hoyTemprano = cita(2, ms(2026, Calendar.DECEMBER, 2, 0, 0)) // ya pasó la hora pero es hoy
        val hoyTarde = cita(3, ms(2026, Calendar.DECEMBER, 2, 18))
        val dia5 = cita(4, ms(2026, Calendar.DECEMBER, 5, 8))
        val enero = cita(5, ms(2027, Calendar.JANUARY, 3, 8))
        val r = CalendarioRecordatorios.desdeHoy(listOf(dia5, ayer, enero, hoyTarde, hoyTemprano), ahora)
        assertEquals(listOf(2L, 3L, 4L, 5L), r.map { it.id })
    }

    @Test
    fun agrupaPorDiaSoloDelMesPedido() {
        val lista = listOf(
            cita(1, ms(2026, Calendar.DECEMBER, 2, 9)),
            cita(2, ms(2026, Calendar.DECEMBER, 2, 15)),
            cita(3, ms(2026, Calendar.DECEMBER, 5, 8)),
            cita(4, ms(2027, Calendar.JANUARY, 2, 8))
        )
        val porDia = CalendarioRecordatorios.porDiaDelMes(lista, 2026, Calendar.DECEMBER)
        assertEquals(setOf(2, 5), porDia.keys)
        assertEquals(listOf(1L, 2L), porDia[2]!!.map { it.id })
        assertTrue(CalendarioRecordatorios.porDiaDelMes(lista, 2026, Calendar.NOVEMBER).isEmpty())
    }

    @Test
    fun principalDelDiaEsElProximoOElMasReciente() {
        val temprano = cita(1, ms(2026, Calendar.DECEMBER, 2, 8))   // ya pasó (son las 10)
        val tarde = cita(2, ms(2026, Calendar.DECEMBER, 2, 18))
        val noche = cita(3, ms(2026, Calendar.DECEMBER, 2, 21))
        assertEquals(2L, CalendarioRecordatorios.principalDelDia(listOf(noche, temprano, tarde), ahora)?.id)
        // Todos los de hoy ya pasaron: el más reciente.
        val otro = cita(4, ms(2026, Calendar.DECEMBER, 2, 9))
        assertEquals(4L, CalendarioRecordatorios.principalDelDia(listOf(temprano, otro), ahora)?.id)
        assertNull(CalendarioRecordatorios.principalDelDia(emptyList(), ahora))
    }

    @Test
    fun colorEstableYDentroDeLaPaleta() {
        listOf(0L, 1L, 7L, 8L, 1_764_000_000_000L, -5L, Long.MAX_VALUE).forEach { id ->
            val i = CalendarioRecordatorios.indiceColor(id)
            assertTrue(i in 0 until CalendarioRecordatorios.COLORES)
            assertEquals(i, CalendarioRecordatorios.indiceColor(id))
        }
        // Ids seguidos (así se crean) reciben colores distintos.
        assertTrue((100L..107L).map { CalendarioRecordatorios.indiceColor(it) }.toSet().size == 8)
    }

    @Test
    fun noConfirmadoSoloSiYaSonoYSuHoraPaso() {
        val sono = RecordatorioCita(1, "reunión", ms(2026, Calendar.DECEMBER, 2, 9), sonoMs = ms(2026, Calendar.DECEMBER, 2, 9))
        assertTrue(CalendarioRecordatorios.noConfirmado(sono, ahora))
        // Pendiente (no ha sonado) aunque su hora pasó: aún no se marca.
        assertTrue(!CalendarioRecordatorios.noConfirmado(sono.copy(sonoMs = 0L), ahora))
        // Editado a una hora futura (sonoMs vuelve a 0): deja de estar marcado.
        val editado = RecordatoriosCita.conEdicion(listOf(sono), 1, "reunión", ms(2026, Calendar.DECEMBER, 3, 9), false)!!.single()
        assertTrue(!CalendarioRecordatorios.noConfirmado(editado, ahora))
    }

    @Test
    fun programarParaMananaConservaLaHora() {
        // Sonó hoy a las 4:30 p. m.; son las 10 p. m. → mañana 3 de diciembre a las 4:30 p. m.
        val noche = ms(2026, Calendar.DECEMBER, 2, 22)
        assertEquals(
            ms(2026, Calendar.DECEMBER, 3, 16, 30),
            CalendarioRecordatorios.mananaMismaHora(ms(2026, Calendar.DECEMBER, 2, 16, 30), noche)
        )
        // Fin de mes y de año.
        assertEquals(
            ms(2027, Calendar.JANUARY, 1, 8),
            CalendarioRecordatorios.mananaMismaHora(ms(2026, Calendar.DECEMBER, 31, 8), ms(2026, Calendar.DECEMBER, 31, 9))
        )
        // Siempre queda en el futuro: se puede guardar sin error de "ya pasó".
        assertTrue(CalendarioRecordatorios.mananaMismaHora(ms(2026, Calendar.DECEMBER, 2, 23, 59), noche) > noche)
    }

    @Test
    fun cuadriculaDeDiciembre2026EmpiezaEnMartesConLunesPrimero() {
        // 1 de diciembre de 2026 es martes: con semana desde el lunes hay 1 hueco.
        val celdas = CalendarioRecordatorios.celdasDelMes(2026, Calendar.DECEMBER, Calendar.MONDAY)
        assertNull(celdas[0])
        assertEquals(1, celdas[1])
        assertEquals(0, celdas.size % 7)
        assertEquals((1..31).toList(), celdas.filterNotNull())
        // Con semana desde el domingo hay 2 huecos.
        val domingo = CalendarioRecordatorios.celdasDelMes(2026, Calendar.DECEMBER, Calendar.SUNDAY)
        assertEquals(1, domingo[2])
    }

    @Test
    fun proximoPendienteEsElMasCercanoQueNoHaPasado() {
        val pasado = cita(1, ms(2026, Calendar.DECEMBER, 2, 9))
        val tarde = cita(2, ms(2026, Calendar.DECEMBER, 2, 18))
        val manana = cita(3, ms(2026, Calendar.DECEMBER, 3, 8))
        assertEquals(2L, CalendarioRecordatorios.proximoPendiente(listOf(manana, pasado, tarde), ahora)?.id)
    }

    @Test
    fun proximoPendienteConservaUnMinutoElQueAcabaDeLlegar() {
        val justoAhora = cita(1, ahora - 30_000L)
        val despues = cita(2, ms(2026, Calendar.DECEMBER, 2, 11))
        assertEquals(1L, CalendarioRecordatorios.proximoPendiente(listOf(despues, justoAhora), ahora)?.id)
        // Pasado el margen ya cuenta el siguiente.
        assertEquals(2L, CalendarioRecordatorios.proximoPendiente(listOf(despues, justoAhora), ahora + 31_000L)?.id)
    }

    @Test
    fun proximoPendienteNullSinPendientes() {
        assertNull(CalendarioRecordatorios.proximoPendiente(emptyList(), ahora))
        assertNull(CalendarioRecordatorios.proximoPendiente(listOf(cita(1, ms(2026, Calendar.DECEMBER, 2, 8))), ahora))
    }

    // ── Barra "Progreso del día": recordatorios y citas ──

    private val inicioHoy = ms(2026, Calendar.DECEMBER, 2, 0)

    @Test
    fun progresoCuentaSoloLosRecordatoriosDeEseDia() {
        val lista = listOf(
            cita(1, ms(2026, Calendar.DECEMBER, 1, 23, 59)), // ayer: fuera
            cita(2, ms(2026, Calendar.DECEMBER, 2, 0, 0)),   // borde 00:00: dentro
            cita(3, ms(2026, Calendar.DECEMBER, 2, 9)),
            cita(4, ms(2026, Calendar.DECEMBER, 2, 15)),
            cita(5, ms(2026, Calendar.DECEMBER, 2, 23, 59)), // borde 23:59: dentro
            cita(6, ms(2026, Calendar.DECEMBER, 3, 0, 0))    // mañana: fuera
        )
        assertEquals(ProgresoDia(0, 4), ProgresoDiario.recordatoriosDelDia(lista, emptyList(), inicioHoy))
    }

    @Test
    fun progresoSumaLosAtendidosComoCompletados() {
        val pendientes = listOf(cita(3, ms(2026, Calendar.DECEMBER, 2, 15)), cita(4, ms(2026, Calendar.DECEMBER, 2, 18)))
        val atendidos = listOf(
            cita(1, ms(2026, Calendar.DECEMBER, 2, 8)),
            cita(2, ms(2026, Calendar.DECEMBER, 2, 9)),
            cita(9, ms(2026, Calendar.DECEMBER, 1, 9)) // de otro día: no cuenta
        )
        assertEquals(ProgresoDia(2, 4), ProgresoDiario.recordatoriosDelDia(pendientes, atendidos, inicioHoy))
    }

    @Test
    fun progresoNoCuentaDosVecesElMismoRecordatorio() {
        val c = cita(1, ms(2026, Calendar.DECEMBER, 2, 8))
        assertEquals(ProgresoDia(1, 1), ProgresoDiario.recordatoriosDelDia(listOf(c), listOf(c), inicioHoy))
    }

    @Test
    fun progresoDelDiaSumaTomasYRecordatorios() {
        // Sin medicinas, el total es solo el de los recordatorios; con un día sin nada, 0/0.
        val lista = listOf(cita(1, ms(2026, Calendar.DECEMBER, 2, 9)), cita(2, ms(2026, Calendar.DECEMBER, 2, 10)))
        val atendidos = listOf(cita(3, ms(2026, Calendar.DECEMBER, 2, 7)))
        assertEquals(ProgresoDia(1, 3), ProgresoDiario.calcular(emptyList(), emptySet(), emptyList(), inicioHoy, lista, atendidos))
        val manana = ProgresoDiario.inicioDiaSiguiente(inicioHoy)
        assertEquals(ProgresoDia(0, 0), ProgresoDiario.calcular(emptyList(), emptySet(), emptyList(), manana, lista, atendidos))
    }

    @Test
    fun atendidosSeReinicianAlCambiarDeDia() {
        val deAyer = cita(1, ms(2026, Calendar.DECEMBER, 1, 20))
        val deHoy = cita(2, ms(2026, Calendar.DECEMBER, 2, 9))
        // Al anotar uno nuevo se quitan los de días anteriores y no se repite el id.
        val r = RecordatoriosCita.conAtendido(listOf(deAyer, deHoy), deHoy, ahora)
        assertEquals(listOf(2L), r.map { it.id })
        // Pasada la medianoche (3 de diciembre, 00:00) ya no queda ninguno de hoy.
        assertTrue(RecordatoriosCita.soloDesdeHoy(r, ms(2026, Calendar.DECEMBER, 3, 0)).isEmpty())
    }
}
