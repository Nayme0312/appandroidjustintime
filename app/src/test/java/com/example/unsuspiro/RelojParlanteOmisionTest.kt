package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** [RelojParlante.motivoOmision]: el registro de por qué no se dijo la hora. */
class RelojParlanteOmisionTest {

    private fun a(h: Int, m: Int = 0, s: Int = 0): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.JANUARY, 6, h, m, s)
    }.timeInMillis

    private val de6a20 = ConfigReloj(activo = true, inicioHora = 6, finHora = 20)

    @Test
    fun aTiempo_enRango_sinAlarma_seAnuncia() {
        assertNull(RelojParlante.motivoOmision(de6a20, a(9), a(9, 0, 3), alarmaEnPantalla = false))
    }

    @Test
    fun desactivado() {
        assertNotNull(RelojParlante.motivoOmision(de6a20.copy(activo = false), a(9), a(9), false))
    }

    @Test
    fun llegoTarde() {
        val m = RelojParlante.motivoOmision(de6a20, a(9), a(9, 6), false)
        assertTrue(m!!.contains("tarde"))
    }

    @Test
    fun fueraDeRango() {
        assertNotNull(RelojParlante.motivoOmision(de6a20, a(22), a(22), false))
    }

    @Test
    fun alarmaDeMedicinaEnPantalla() {
        assertNotNull(RelojParlante.motivoOmision(de6a20, a(9), a(9), alarmaEnPantalla = true))
    }

    /** Debe decidir exactamente lo mismo que debeAnunciar + "sin alarma en pantalla". */
    @Test
    fun equivaleADebeAnunciar() {
        val configs = listOf(de6a20, de6a20.copy(activo = false), ConfigReloj(true, 22, 6))
        for (c in configs) for (hObj in 0..23) for (retrasoMin in listOf(-10, -5, 0, 4, 5, 6, 30)) for (visible in listOf(false, true)) {
            val objetivo = a(hObj)
            val ahora = objetivo + retrasoMin * 60_000L
            val esperado = RelojParlante.debeAnunciar(c, objetivo, ahora) && !visible
            assertEquals(
                "config=$c h=$hObj retraso=$retrasoMin visible=$visible",
                esperado,
                RelojParlante.motivoOmision(c, objetivo, ahora, visible) == null
            )
        }
    }

    @Test
    fun vigilante_masLargaQueUnaHora() {
        // Si fuera menor que el intervalo entre anuncios, dispararía con la cadena sana.
        assertTrue(RelojParlante.INTERVALO_VIGILANTE_MS > 60 * 60 * 1000L)
    }
}
