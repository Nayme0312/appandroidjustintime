package com.example.unsuspiro.asistente

import com.example.unsuspiro.Medicamento
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas especiales: medicamentos con intervalos extraños (el modo de prueba "cada minuto" y
 * frecuencias poco comunes). No deben producir errores ni respuestas interminables.
 */
class MedicamentosDePruebaTest : PruebaConDatos() {

    private val cadaMinuto = Medicamento(
        id = ms(2026, 11, 24, 9, 0), nombre = "Melatonina", dosis = "", horaInicioMin = hm(9), frecuenciaHoras = 24,
        dias = (1..7).toSet(), intervaloMinutos = 1, inicioMs = ms(2026, 11, 24, 9, 0)
    )
    private val cada7Min = cadaMinuto.copy(id = ms(2026, 11, 24, 9, 1), nombre = "Rápida", intervaloMinutos = 7)
    private val cada5Horas = Medicamento(
        id = ms(2026, 11, 1, 7, 5), nombre = "Raro", dosis = "1 gota", horaInicioMin = hm(1), frecuenciaHoras = 5,
        dias = setOf(2, 4), inicioMs = ms(2026, 11, 1, 1, 0)
    )

    override fun medicamentos() = listOf(cadaMinuto, cada7Min, cada5Horas)

    private val FRASES = listOf(
        "¿Qué medicamentos tengo?", "¿Qué me toca tomar hoy?", "¿Qué pastillas me tocan mañana?",
        "¿Cuándo me toca la próxima pastilla?", "¿Tengo tomas atrasadas?", "¿Qué me toca esta semana?",
        "¿Cada cuánto tomo la melatonina?", "¿Cuándo me toca rápida?", "¿Cada cuánto tomo raro?", "¿Cómo voy con mis tomas?",
        "¿Ya me tomé la de las 9?"
    )

    @Test
    fun ningunaConsultaFallaYTodasSonBreves() {
        val c = Conversacion()
        for (f in FRASES) {
            val texto = c.di(f)
            assertTrue("Sin respuesta para «$f»", texto.isNotBlank())
            // Nunca lee cientos de tomas: como mucho 3 por respuesta.
            assertTrue("Respuesta demasiado larga para «$f»: $texto", texto.length < 600)
            c.di("¿Y después?")
        }
    }

    @Test
    fun describeElModoDePrueba() {
        assertTrue(responde("¿Cada cuánto tomo la melatonina?").startsWith("Melatonina, cada minuto (modo de prueba), todos los días."))
        assertTrue(responde("¿Cada cuánto tomo rápida?").startsWith("Rápida, cada 7 minutos (modo de prueba)"))
    }

    @Test
    fun frecuenciaDeCincoHoras() {
        assertTrue(responde("¿Cada cuánto tomo raro?").startsWith("Raro, 1 gota, cada 5 horas"))
        assertTrue(responde("¿Cada cuánto tomo raro?").contains("los martes y jueves"))
    }

    @Test
    fun lasPaginasDeUnaListaEnormeTerminan() {
        // Hoy, cada minuto: cientos de tomas pendientes. La lista se lee de 3 en 3 y avisa cuántas faltan.
        val r = asistente.responder("¿Qué me toca tomar hoy?", ahora)
        val p = (r.resultado as ResultadoConsulta.PendientesHoy).pendientes
        assertTrue(p.total > 100)
        assertEquals(3, p.elementos.size)
        assertTrue(r.texto.contains("di «¿y después?»"))
    }
}
