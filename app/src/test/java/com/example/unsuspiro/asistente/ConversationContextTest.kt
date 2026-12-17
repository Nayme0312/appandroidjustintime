package com.example.unsuspiro.asistente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationContextTest {

    private val t0 = 1_000_000L
    private val m = Mencion(TipoElemento.RECORDATORIO, "estudiar", 1L)

    @Test
    fun vigenteDuranteDosMinutos() {
        val c = ConversationContext(ultimaMencion = m, instanteMs = t0)
        assertTrue(c.vigente(t0 + ConversationContext.DURACION_MS))
        assertFalse(c.vigente(t0 + ConversationContext.DURACION_MS + 1))
        assertEquals(c, c.vigenteEn(t0 + 60_000))
        assertEquals(ConversationContext.VACIO, c.vigenteEn(t0 + 3 * 60_000))
    }

    @Test
    fun elContextoVacioNuncaEstaVigente() {
        assertFalse(ConversationContext.VACIO.vigente(t0))
    }

    @Test
    fun unSoloResultadoPasaASerLoMencionado() {
        val c = ConversationContext(instanteMs = t0).conResultados(listOf(m))
        assertEquals(m, c.ultimaMencion)
        val varios = ConversationContext(instanteMs = t0).conResultados(listOf(m, m.copy(id = 2L)))
        assertNull(varios.ultimaMencion)
        assertEquals(2, varios.ultimaLista.size)
    }

    @Test
    fun pendienteSinPreguntaEsperaUnSi() {
        val a = Accion.Eliminar(Referencia.Elemento(m))
        assertTrue(ConversationContext.Pendiente(a, null).esperaConfirmacion)
        assertFalse(ConversationContext.Pendiente(a, Pregunta(TipoPregunta.CUAL_RECORDATORIO)).esperaConfirmacion)
    }
}
