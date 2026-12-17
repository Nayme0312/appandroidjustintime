package com.example.unsuspiro.asistente

import com.example.unsuspiro.AlarmScheduler
import com.example.unsuspiro.EstadoDosis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registrar una toma: la toma exacta, confirmada, una sola vez y solo si ya llegó su hora. */
class AccionesTomasTest : PruebaAcciones() {

    /** Martes 24/11 a las 14:10: la toma del ibuprofeno de las 14:00 se puede registrar. */
    private val tarde = ms(2026, 11, 24, 14, 10)
    private val claveIbu get() = clave(ibuprofeno.id, ms(2026, 11, 24, 14, 0))

    @Test
    fun registrarConConfirmacion() {
        val c = Conversacion(en = tarde)
        assertEquals("¿Registro como tomada la dosis de Ibuprofeno 400 mg de hoy a las 2 de la tarde?", c.di("Ya me tomé el ibuprofeno"))
        sinLlamadas()
        assertEquals("Listo, registré como tomada la dosis de Ibuprofeno 400 mg a las 2 de la tarde.", c.di("sí"))
        assertEquals(listOf("toma:$claveIbu"), app.llamadas)
        assertTrue(claveIbu in app.datos.tomadas)
        val registro = app.datos.historial.first { it.clave == claveIbu }
        assertEquals(EstadoDosis.TOMADA, registro.estado)
        // La siguiente alarma del ibuprofeno pasa a las 10 de la noche.
        val tomas = AlarmScheduler.tomasAProgramar(app.datos.medicamentos, app.datos.tomadas, c.en)
        assertEquals(ms(2026, 11, 24, 22, 0), tomas.first { it.medicamento.id == ibuprofeno.id }.instanteMs)
    }

    @Test
    fun noSeRegistraDosVeces() {
        val c = Conversacion(en = tarde)
        c.di("Ya me tomé el ibuprofeno")
        c.di("sí")
        assertEquals(
            "La toma de Ibuprofeno 400 mg de hoy a las 2 de la tarde ya estaba registrada. No la registré otra vez.",
            c.di("Ya me tomé el ibuprofeno")
        )
        c.di("sí")
        assertEquals(1, app.llamadas.size)
        assertEquals(1, app.datos.historial.count { it.clave == claveIbu })
    }

    @Test
    fun yaRegistradaDesdeElInicio() {
        assertEquals(
            "La toma de Losartán 50 mg de hoy a las 8 de la mañana ya estaba registrada. No la registré otra vez.",
            responde("Ya me tomé el losartán")
        )
        sinLlamadas()
    }

    @Test
    fun valeNoBastaParaRegistrar() {
        val c = Conversacion(en = tarde)
        val propuesta = c.di("Ya me tomé el ibuprofeno")
        assertEquals(propuesta, c.di("vale"))
        assertEquals(propuesta, c.di("gracias"))
        sinLlamadas()
    }

    @Test
    fun cancelarNoRegistra() {
        val c = Conversacion(en = tarde)
        c.di("Ya me tomé el ibuprofeno")
        assertEquals(VoiceResponse.SIN_CAMBIOS, c.di("no"))
        sinLlamadas()
    }

    @Test
    fun unaTomaFuturaNoSeRegistra() {
        assertEquals(
            "Todavía no es la hora de Metformina 850 mg: la próxima toma es hoy a las 7 de la noche. Solo se registran tomas cuya hora ya llegó.",
            asistente.responder("Ya me tomé la metformina", tarde).texto
        )
        sinLlamadas()
    }

    @Test
    fun unMedicamentoQueNoExiste() {
        assertEquals("No encontré «Omeprazol» entre tus medicamentos.", asistente.responder("Ya me tomé el omeprazol", tarde).texto)
        sinLlamadas()
    }

    @Test
    fun sinNombreYConUnaSolaTomaPorRegistrar() {
        val c = Conversacion(en = tarde)
        assertEquals("¿Registro como tomada la dosis de Ibuprofeno 400 mg de hoy a las 2 de la tarde?", c.di("Ya me tomé la pastilla"))
    }

    @Test
    fun marcarNoExigePremium() {
        app.premium = false
        val c = Conversacion(en = tarde)
        c.di("Ya me tomé el ibuprofeno")
        c.di("sí")
        assertEquals(listOf("toma:$claveIbu"), app.llamadas)
    }

    @Test
    fun siOtraParteDeLaAppLaMarcoAntesDelSiNoSeRepite() {
        val c = Conversacion(en = tarde)
        c.di("Ya me tomé el ibuprofeno")
        app.datos = app.datos.copy(tomadas = app.datos.tomadas + claveIbu)
        assertTrue(c.di("sí").contains("ya estaba registrada"))
        sinLlamadas()
    }

    @Test
    fun laConfirmacionNoPasaAOtraToma() {
        val c = Conversacion(en = tarde)
        c.di("Ya me tomé el ibuprofeno")
        c.di("¿Qué medicamentos tengo?")
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun losDemasDatosNoCambian() {
        val antes = app.datos
        val c = Conversacion(en = tarde)
        c.di("Ya me tomé el ibuprofeno")
        c.di("sí")
        assertEquals(antes.recordatorios, app.datos.recordatorios)
        assertEquals(antes.medicamentos.filterNot { it.id == ibuprofeno.id }, app.datos.medicamentos.filterNot { it.id == ibuprofeno.id })
        assertEquals(antes.historial.toSet(), app.datos.historial.filterNot { it.clave == claveIbu }.toSet())
        // El ibuprofeno solo cambia su horario como al tocar "Ya la tomé" (horas fijas: no cambia).
        assertEquals(ibuprofeno, app.datos.medicamentos.first { it.id == ibuprofeno.id })
    }
}

/** A las 8:05 sin nada marcado: Metformina (7:00) y Losartán (8:00) se pueden registrar. */
class AccionesVariasTomasTest : PruebaAcciones() {

    private val temprano = ms(2026, 11, 24, 8, 5)

    override fun inicial() = datos(temprano).copy(tomadas = emptySet(), historial = emptyList())

    @Test
    fun preguntaCualPorNombre() {
        val c = Conversacion(en = temprano)
        assertEquals(
            "Tienes varias tomas por registrar: Metformina 850 mg a las 7 de la mañana o Losartán 50 mg a las 8 de la mañana. ¿Cuál tomaste?",
            c.di("Ya me tomé la pastilla")
        )
        assertEquals(VoiceResponse.NECESITO_CUAL, c.di("sí"))
        assertEquals("¿Registro como tomada la dosis de Losartán 50 mg de hoy a las 8 de la mañana?", c.di("el losartán"))
        c.di("sí")
        assertEquals(listOf("toma:${clave(losartan.id, ms(2026, 11, 24, 8, 0))}"), app.llamadas)
    }

    @Test
    fun preguntaCualPorOrden() {
        val c = Conversacion(en = temprano)
        c.di("Ya me tomé la pastilla")
        assertEquals("¿Registro como tomada la dosis de Metformina 850 mg de hoy a las 7 de la mañana?", c.di("la primera"))
        c.di("sí")
        assertEquals(listOf("toma:${clave(metformina.id, ms(2026, 11, 24, 7, 0))}"), app.llamadas)
    }

    @Test
    fun conLaHoraDichaNoHaceFaltaPreguntar() {
        val c = Conversacion(en = temprano)
        assertEquals(
            "¿Registro como tomada la dosis de Metformina 850 mg de hoy a las 7 de la mañana?",
            c.di("Ya me tomé la pastilla de las 7 de la mañana")
        )
    }
}
