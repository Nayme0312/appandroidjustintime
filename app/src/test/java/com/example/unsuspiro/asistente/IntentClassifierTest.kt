package com.example.unsuspiro.asistente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentClassifierTest : PruebaAsistente() {

    private fun c(t: String): Clasificacion {
        val f = LanguageProcessor.procesar(t)
        return IntentClassifier.clasificar(f, DateTimeParser.analizar(f.preparado, ahora))
    }

    @Test
    fun intencionClaraEsSegura() {
        val x = c("Recuérdame llamar a Juan mañana")
        assertEquals(Intencion.REC_CREAR, x.intencion)
        assertEquals(Confianza.SEGURA, x.confianza)
    }

    @Test
    fun casiEmpateEsDudoso() {
        // "Cambia el recordatorio": ¿la fecha o el texto?
        val x = c("Cambia el recordatorio")
        assertEquals(Confianza.DUDOSA, x.confianza)
        assertEquals(
            setOf(Intencion.REC_CAMBIAR_FECHA, Intencion.REC_CAMBIAR_TEXTO),
            setOf(x.intencion, x.alternativa)
        )
    }

    @Test
    fun sinIndiciosEsDesconocida() {
        assertEquals(Confianza.DESCONOCIDA, c("Pon música").confianza)
        assertEquals(Confianza.DESCONOCIDA, c("Mañana va a llover").confianza)
    }

    @Test
    fun noDependeDeUnaSolaPalabra() {
        // Las mismas palabras clave ("tengo", "mañana") con otra forma: pregunta o petición.
        assertEquals(Intencion.REC_CONSULTAR, c("¿Qué tengo mañana?").intencion)
        assertEquals(Intencion.REC_CREAR, c("Mañana tengo que llamar a Juan").intencion)
        // "Pastilla" con un recordatorio es un recordatorio, no agregar un medicamento.
        assertEquals(Intencion.REC_CREAR, c("Recuérdame tomar la pastilla a las 9 de la noche").intencion)
        assertEquals(Intencion.MED_AGREGAR, c("Tengo que tomar ibuprofeno de 400 mg cada 8 horas").intencion)
    }

    @Test
    fun loNoPermitidoGanaYDiceElMotivo() {
        assertEquals(MotivoRechazo.CAMBIAR_TRATAMIENTO, c("Súbele la dosis al ibuprofeno").rechazo)
        // Eliminar un medicamento ya no se rechaza (se confirma); suspenderlo sí.
        assertEquals(Intencion.MED_ELIMINAR, c("Borra el ibuprofeno").intencion)
        assertEquals(MotivoRechazo.ELIMINAR_MEDICAMENTO, c("Suspende el ibuprofeno").rechazo)
        assertEquals(MotivoRechazo.CONSEJO_MEDICO, c("¿Para qué sirve el omeprazol?").rechazo)
        val x = c("Ya no voy a tomar la amoxicilina")
        assertEquals(Intencion.NO_PERMITIDA, x.intencion)
        assertEquals(MotivoRechazo.ELIMINAR_MEDICAMENTO, x.rechazo)
    }

    @Test
    fun preguntaSobreUnaTomaNoLaRegistra() {
        assertEquals(Intencion.MED_HISTORIAL, c("¿Ya me tomé la pastilla de las 8?").intencion)
        assertEquals(Intencion.MED_MARCAR_TOMADA, c("Ya me tomé la pastilla de las 8").intencion)
        assertTrue(c("No me he tomado la pastilla").intencion != Intencion.MED_MARCAR_TOMADA)
    }
}
