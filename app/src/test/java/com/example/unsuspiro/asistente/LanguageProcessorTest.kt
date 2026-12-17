package com.example.unsuspiro.asistente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageProcessorTest {

    private fun p(t: String) = LanguageProcessor.procesar(t)

    @Test
    fun quitaMuletillasYCortesias() {
        assertEquals("recuérdame comprar pan", LanguageProcessor.limpiar("Oye, porfa, recuérdame comprar pan por favor"))
        assertEquals("recordarme comprar pan", LanguageProcessor.limpiar("¿Puedes recordarme comprar pan?"))
        assertEquals("recuérdame llamar a juan", LanguageProcessor.limpiar("Bueno, eh, recuérdame llamar a Juan, gracias"))
        assertEquals("me recuerdes ir al banco", LanguageProcessor.limpiar("Necesito que me recuerdes ir al banco"))
    }

    @Test
    fun normalizaFormasColoquiales() {
        assertEquals("para mañana", LanguageProcessor.limpiar("pa' mañana"))
        assertEquals("para el viernes", LanguageProcessor.limpiar("pal viernes"))
        assertEquals("que no se me olvide", LanguageProcessor.limpiar("q no se me olvide"))
    }

    @Test
    fun numerosEnPalabrasPasanACifras() {
        assertEquals("a las 8 y media", p("a las ocho y media").preparado)
        assertEquals("35 minutos", p("treinta y cinco minutos").preparado)
        assertEquals("a la 1 de la tarde", p("a la una de la tarde").preparado)
        assertEquals("a las 8:30", p("a las 8.30").preparado)
    }

    @Test
    fun conservaLaComaDecimalYLasTildes() {
        assertTrue(p("2,5 ml").preparado.contains("2'5"))
        assertEquals("llamar a mamá el miércoles", p("Llamar a mamá el miércoles").preparado)
    }

    @Test
    fun elTextoPlanoTieneElMismoLargo() {
        val t = "mañana el miércoles a la reunión"
        assertEquals(t.length, LanguageProcessor.alinear(t).length)
        assertEquals("manana el miercoles a la reunion", LanguageProcessor.alinear(t))
    }

    @Test
    fun noQuieroQueSeMeOlvideEsRecordarNoAtraso() {
        val f = p("No quiero que se me olvide llamar a Juan")
        assertTrue(f.tiene(Senal.RECORDAR))
        assertFalse(f.tiene(Senal.ATRASO))
    }

    @Test
    fun noMeRecuerdesEsLoContrarioDeRecordar() {
        val f = p("Ya no me recuerdes lo del gimnasio")
        assertFalse(f.tiene(Senal.RECORDAR))
        assertTrue(f.tiene(Senal.ELIMINAR))
    }

    @Test
    fun noMeLaTomeNoEsUnaTomaHecha() {
        assertFalse(p("No me tomé la pastilla").tiene(Senal.TOMA_HECHA))
        assertTrue(p("No me tomé la pastilla").tiene(Senal.ATRASO))
        assertTrue(p("Ya me la tomé").tiene(Senal.TOMA_HECHA))
    }

    @Test
    fun siClaroYSiDebil() {
        assertTrue(p("Sí").tiene(Senal.SI))
        assertTrue(p("Claro que sí").tiene(Senal.SI))
        assertTrue(p("Sí, bórralo").tiene(Senal.SI))
        assertTrue(p("Ok").tiene(Senal.SI_DEBIL))
        assertFalse(p("Ok").tiene(Senal.SI))
        assertTrue(p("Vale").tiene(Senal.SI_DEBIL))
        // "Gracias" no es un sí de ningún tipo.
        val gracias = p("Gracias")
        assertFalse(gracias.tiene(Senal.SI) || gracias.tiene(Senal.SI_DEBIL))
        assertTrue(p("Sí, pero a las 9").tiene(Senal.SI_INICIO))
    }

    @Test
    fun noCompletoYNoQueCorrige() {
        assertTrue(p("No").tiene(Senal.NO))
        assertTrue(p("Mejor no").tiene(Senal.NO))
        assertTrue(p("Cancela").tiene(Senal.NO))
        assertFalse(p("No, de la noche").tiene(Senal.NO))
        assertTrue(p("No, de la noche").tiene(Senal.NO_INICIO))
    }

    @Test
    fun reconocePreguntasSinSignos() {
        // El reconocedor de voz casi nunca pone signos de interrogación.
        assertTrue(p("qué tengo mañana").esPregunta)
        assertTrue(p("cuándo me toca la pastilla").esPregunta)
        assertTrue(p("dime mis recordatorios").esPregunta)
        assertFalse(p("recuérdame llamar a Juan").esPregunta)
    }

    @Test
    fun reconoceNombresDeMedicamentos() {
        assertTrue(p("ya me tomé el losartán").tiene(Senal.FARMACO))
        assertTrue(p("acetaminofén").tiene(Senal.FARMACO))
        assertFalse(p("llamar a Juan").tiene(Senal.FARMACO))
    }
}
