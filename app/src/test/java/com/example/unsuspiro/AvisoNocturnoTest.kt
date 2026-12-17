package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AvisoNocturnoTest {

    private fun en(h: Int, m: Int, dia: Int = 10): Long =
        Calendar.getInstance().apply { set(2026, 11, dia, h, m, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    private val activo = ConfigAvisoNocturno(activo = true, minutoDelDia = 20 * 60 + 30)

    @Test
    fun apagadoNoProgramaNada() {
        assertNull(AvisoNocturno.proximo(ConfigAvisoNocturno(activo = false), en(10, 0)))
    }

    @Test
    fun antesDeLaHoraEsHoyYDespuesEsManana() {
        assertEquals(en(20, 30), AvisoNocturno.proximo(activo, en(10, 0)))
        // Justo a la hora ya no: el siguiente es mañana (evita mostrarlo dos veces).
        assertEquals(en(20, 30, dia = 11), AvisoNocturno.proximo(activo, en(20, 30)))
        assertEquals(en(20, 30, dia = 11), AvisoNocturno.proximo(activo, en(23, 0)))
    }

    @Test
    fun porDefectoEsALasOchoYMedia() {
        assertEquals(20 * 60 + 30, ConfigAvisoNocturno().minutoDelDia)
        assertFalse(ConfigAvisoNocturno().activo)
    }

    @Test
    fun noSeMuestraApagadoNiMuyTarde() {
        val objetivo = en(20, 30)
        assertTrue(AvisoNocturno.debeMostrar(activo, objetivo, objetivo + 5 * 60_000))
        assertFalse(AvisoNocturno.debeMostrar(activo.copy(activo = false), objetivo, objetivo))
        assertFalse(AvisoNocturno.debeMostrar(activo, objetivo, objetivo + 3 * 60 * 60_000))
    }

    @Test
    fun noOcupaLaPantallaConUnaAlarmaAPuntoDeSonar() {
        org.junit.Assert.assertTrue(AvisoNocturno.alarmaCercana(100_000L, 100_000L))
        org.junit.Assert.assertTrue(AvisoNocturno.alarmaCercana(130_000L, 100_000L))
        org.junit.Assert.assertFalse(AvisoNocturno.alarmaCercana(200_000L, 100_000L))
        org.junit.Assert.assertFalse(AvisoNocturno.alarmaCercana(null, 100_000L))
    }

    @Test
    fun elEfectoPendienteCaduca() {
        org.junit.Assert.assertTrue(AvisoNocturno.efectoVigente(100_000L, 160_000L))
        org.junit.Assert.assertFalse(AvisoNocturno.efectoVigente(100_000L, 100_001L + AvisoNocturno.RETRASO_MAXIMO_MS))
        org.junit.Assert.assertFalse(AvisoNocturno.efectoVigente(0L, 100_000L))
    }
}
