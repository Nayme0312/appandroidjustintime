package com.example.unsuspiro.asistente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Consultas reales de principio a fin: frase → texto, con los datos de [PruebaConDatos]. */
class ConsultasAsistenteTest : PruebaConDatos() {

    // ── Medicamentos ──

    @Test
    fun listaDeMedicamentos() {
        assertEquals(
            "Tienes tres medicamentos registrados: Losartán 50 mg, Metformina 850 mg e Ibuprofeno 400 mg.",
            responde("¿Qué medicamentos tengo?")
        )
    }

    @Test
    fun pendientesDeHoyComoLaTarjetaDelInicio() {
        assertEquals(
            "Te quedan tres tomas para hoy: Ibuprofeno 400 mg a las 2 de la tarde, Metformina 850 mg a las 7 de la noche " +
                "e Ibuprofeno 400 mg a las 10 de la noche. Además, una toma de hoy está sin confirmar: Metformina 850 mg a las 7 de la mañana.",
            responde("¿Qué me toca tomar hoy?")
        )
    }

    @Test
    fun tomasAtrasadas() {
        assertEquals(
            "Tienes una toma de hoy sin confirmar: Metformina 850 mg a las 7 de la mañana.",
            responde("¿Tengo tomas atrasadas?")
        )
    }

    @Test
    fun tomasDeMananaConPaginas() {
        val c = Conversacion()
        assertEquals(
            "Mañana te tocan cinco tomas: Metformina 850 mg a las 7 de la mañana, Losartán 50 mg a las 8 de la mañana " +
                "e Ibuprofeno 400 mg a las 2 de la tarde. Hay 2 más; di «¿y después?» para escucharlos.",
            c.di("¿Qué pastillas me tocan mañana?")
        )
        assertEquals(
            "También: Metformina 850 mg a las 7 de la noche e Ibuprofeno 400 mg a las 10 de la noche.",
            c.di("¿Y después?")
        )
        assertEquals("Eso es todo.", c.di("¿Y después?"))
    }

    @Test
    fun proximaTomaDeTodos() {
        assertEquals(
            "Tu próxima toma es Ibuprofeno 400 mg hoy a las 2 de la tarde. Después: Metformina hoy a las 7 de la noche " +
                "y Losartán mañana a las 8 de la mañana.",
            responde("¿Cuándo me toca la próxima pastilla?")
        )
    }

    @Test
    fun proximaTomaDeUnoSinTildeYConErrorDelReconocedor() {
        assertEquals("La próxima toma de Losartán 50 mg es mañana a las 8 de la mañana.", responde("a qué hora me toca el losartan"))
        assertEquals("La próxima toma de Metformina 850 mg es hoy a las 7 de la noche.", responde("cuándo me toca la metformin"))
    }

    @Test
    fun informacionDeUnMedicamento() {
        assertEquals(
            "Metformina, 850 mg, cada 12 horas (7 de la mañana y 7 de la noche), todos los días. La próxima toma es hoy a las 7 de la noche.",
            responde("¿Cada cuánto tomo la metformina?")
        )
        assertEquals(
            "Ibuprofeno, 400 mg, a las 2 de la tarde y a las 10 de la noche, de lunes a viernes. La próxima toma es hoy a las 2 de la tarde.",
            responde("Dame la información del ibuprofeno")
        )
    }

    @Test
    fun unMedicamentoQueNoExisteNoSeInventa() {
        assertEquals("No encontré «Omeprazol» entre tus medicamentos.", responde("¿Cuándo me toca el omeprazol?"))
    }

    // ── Historial ──

    @Test
    fun dosisOmitidasAyer() {
        assertEquals("Ayer se omitió una dosis: Metformina 850 mg a las 7 de la noche.", responde("¿Qué dosis omití ayer?"))
    }

    @Test
    fun loQueTomeAyer() {
        assertEquals(
            "Ayer tomaste 4 dosis: Ibuprofeno 400 mg a las 10 de la noche, Ibuprofeno 400 mg a las 2 de la tarde " +
                "y Losartán 50 mg a las 8 de la mañana. Hay uno más; di «¿y después?» para escucharlo.",
            responde("¿Qué pastillas me tomé ayer?")
        )
    }

    @Test
    fun verificarUnaTomaDeAyer() {
        assertEquals(
            "La toma de Losartán 50 mg ayer a las 8 de la mañana está registrada como tomada.",
            responde("¿Me tomé ayer el losartán?")
        )
    }

    @Test
    fun verificarLaDeLasOchoDeHoy() {
        // "Las 8" sin mañana ni noche: los datos reales lo resuelven (solo hay una toma a las 8).
        assertEquals(
            "La toma de Losartán 50 mg hoy a las 8 de la mañana está registrada como tomada.",
            responde("¿Ya me tomé la pastilla de las 8?")
        )
        assertEquals(
            "La toma de Metformina 850 mg hoy a las 7 de la mañana quedó como omitida.",
            responde("¿Ya me tomé la metformina de las 7 de la mañana?")
        )
        assertEquals(
            "La toma de Metformina 850 mg hoy a las 7 de la noche todavía no llega.",
            responde("¿Ya me tomé la metformina de las 7 de la noche?")
        )
    }

    @Test
    fun verificarUnaTomaQueNoExiste() {
        assertEquals("No encontré ninguna toma a las 5 de la tarde hoy.", responde("¿Ya me tomé la de las 5 de la tarde?"))
    }

    @Test
    fun resumenDeLaSemana() {
        assertEquals(
            "En los últimos 7 días tomaste 8 de 10 dosis registradas (80 %) y se omitieron 2.",
            responde("¿Cómo voy con mis tomas?")
        )
    }

    @Test
    fun historialDeUnMedicamentoYPeriodoSinRegistros() {
        assertEquals("No hay dosis de Losartán omitidas la semana pasada.", responde("¿Omití alguna dosis del losartán la semana pasada?"))
    }

    @Test
    fun yLaSemanaPasadaSigueConElHistorial() {
        val c = Conversacion()
        c.di("¿Qué dosis omití ayer?")
        assertEquals("No hay dosis omitidas la semana pasada.", c.di("¿Y la semana pasada?"))
    }

    // ── Recordatorios y citas ──

    @Test
    fun recordatoriosDeManana() {
        assertEquals("Mañana tienes un recordatorio: cita con el dentista a las 3 de la tarde.", responde("¿Qué tengo mañana?"))
    }

    @Test
    fun yElViernes() {
        val c = Conversacion()
        c.di("¿Qué tengo mañana?")
        assertEquals("El viernes tienes un recordatorio: pagar la luz a las 6 de la tarde.", c.di("¿Y el viernes?"))
    }

    @Test
    fun proximosRecordatorios() {
        assertEquals(
            "Tienes tres recordatorios próximos: cita con el dentista mañana a las 3 de la tarde, pagar la luz el viernes a las 6 de la tarde " +
                "y control de presión el 2 de diciembre a las 9 de la mañana.",
            responde("¿Qué recordatorios tengo?")
        )
    }

    @Test
    fun soloCitas() {
        assertEquals(
            "La próxima semana tienes una cita: control de presión el 2 de diciembre a las 9 de la mañana.",
            responde("¿Qué citas tengo la próxima semana?")
        )
        assertEquals("No tienes citas el viernes.", responde("¿Tengo citas el viernes?"))
    }

    @Test
    fun recordatoriosSinAtender() {
        assertEquals("Tienes un recordatorio sin atender: llamar a mamá, que era hoy a las 9 de la mañana.", responde("¿Tengo algo atrasado?"))
    }

    @Test
    fun nadaParaUnDiaVacio() {
        assertEquals("No tienes recordatorios pasado mañana.", responde("¿Qué tengo el jueves?"))
        assertEquals("No tienes recordatorios el sábado.", responde("¿Qué tengo el sábado?"))
    }

    // ── Contexto con los datos reales ──

    @Test
    fun loLeidoQuedaEnElContextoConSuId() {
        val c = Conversacion()
        c.di("¿Qué recordatorios tengo?")
        assertEquals(listOf(101L, 102L, 104L), c.ctx.ultimaLista.map { it.id })
    }

    @Test
    fun borrarElSegundoMedicamentoSeRechaza() {
        val c = Conversacion()
        c.di("¿Qué medicamentos tengo?")
        assertEquals(VoiceResponse.rechazo(MotivoRechazo.ELIMINAR_MEDICAMENTO), c.di("Borra el segundo"))
    }

    // ── Lo que todavía no se hace ──

    @Test
    fun crearUnRecordatorioNoSeHace() {
        val c = Conversacion()
        assertEquals(
            "Entendí que quieres crear un recordatorio. Por ahora solo puedo consultar tu información; esa función estará disponible más adelante.",
            c.di("Recuérdame llamar a Juan mañana a las 4 de la tarde")
        )
        assertTrue(c.ultimo.resultado is ResultadoConsulta.NoDisponibleTodavia)
    }

    @Test
    fun noSePidenDatosParaAlgoQueNoSePuedeHacer() {
        val c = Conversacion()
        // Faltaría la fecha, pero no se pregunta: crear todavía no está disponible.
        assertTrue(c.di("Recuérdame llamar a Juan").startsWith("Entendí que quieres crear un recordatorio."))
        assertNull(c.ctx.pendiente)
    }

    @Test
    fun unSiDespuesNoEjecutaNada() {
        val c = Conversacion()
        c.di("¿Qué recordatorios tengo?")
        assertTrue(c.di("Borra el primero").startsWith("Entendí que quieres eliminar un recordatorio."))
        assertNull(c.ctx.pendiente)
        assertEquals(VoiceResponse.NO_ENTENDI, c.di("Sí"))
        assertTrue(c.di("Ya me tomé el losartán").startsWith("Entendí que quieres registrar una toma."))
        assertTrue(c.di("Agrega un medicamento").startsWith("Entendí que quieres agregar un medicamento."))
    }

    @Test
    fun rechazosYAyuda() {
        assertEquals(VoiceResponse.rechazo(MotivoRechazo.CAMBIAR_TRATAMIENTO), responde("Súbele la dosis al ibuprofeno"))
        assertEquals(VoiceResponse.AYUDA, responde("¿Qué puedes hacer?"))
        assertEquals(VoiceResponse.NO_ENTENDI, responde("Pon música"))
    }

    @Test
    fun sinDatosCargadosLoDice() {
        val r = Asistente(FuenteDatos { null }).responder("¿Qué medicamentos tengo?", ahora)
        assertEquals("Todavía estoy cargando tu información. Inténtalo de nuevo en un momento.", r.texto)
    }
}

/** Dos medicamentos con el mismo nombre: se pregunta cuál y la respuesta completa la consulta. */
class ConsultasNombresRepetidosTest : PruebaConDatos() {

    private val losartan100 get() = losartan.copy(id = ms(2026, 11, 2, 7, 0), dosis = "100 mg", horasFijas = listOf(hm(20)), horaInicioMin = hm(20))

    override fun medicamentos() = listOf(losartan, losartan100, metformina)

    @Test
    fun preguntaCualYSigue() {
        val c = Conversacion()
        assertEquals("Encontré varios: Losartán 50 mg o Losartán 100 mg. ¿Cuál de ellos?", c.di("¿Cada cuánto tomo el losartán?"))
        assertEquals(
            "Losartán, 100 mg, a las 8 de la noche, todos los días. La próxima toma es hoy a las 8 de la noche.",
            c.di("el de 100")
        )
    }
}
