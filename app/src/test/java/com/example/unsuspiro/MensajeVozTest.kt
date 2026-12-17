package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MensajeVozTest {

    @Test
    fun mensajeConTratamiento() {
        assertEquals(
            "Señora María, es hora de tomar su Losartán. Son las ocho y media de la mañana.",
            MensajeVoz.mensajeToma("María Pérez Gómez", Tratamiento.SENORA, "Losartán", 8 * 60 + 30)
        )
        assertEquals(
            "Señor Jorge, es hora de tomar su Aspirina. Son las nueve en punto de la noche.",
            MensajeVoz.mensajeToma("Jorge", Tratamiento.SENOR, "Aspirina", 21 * 60)
        )
    }

    @Test
    fun soloElNombre() {
        assertEquals(
            "Hola María, es hora de tomar su Losartán. Son las tres y cuarto de la tarde.",
            MensajeVoz.mensajeToma("María", Tratamiento.NOMBRE, "Losartán", 15 * 60 + 15)
        )
    }

    @Test
    fun sinNombre_saludoGenerico() {
        val esperado = "Hola, es hora de tomar su Losartán. Son las siete y 5 de la mañana."
        assertEquals(esperado, MensajeVoz.mensajeToma(null, Tratamiento.SENORA, "Losartán", 7 * 60 + 5))
        assertEquals(esperado, MensajeVoz.mensajeToma("  ", Tratamiento.SENOR, "Losartán", 7 * 60 + 5))
        // "Campeón" es el nombre de relleno cuando no hay cuenta de Google.
        assertEquals(esperado, MensajeVoz.mensajeToma("Campeón", Tratamiento.SENOR, "Losartán", 7 * 60 + 5))
        assertNull(MensajeVoz.primerNombre("Campeón"))
    }

    @Test
    fun fraseHora_casosEspeciales() {
        assertEquals("Es la una en punto de la tarde", MensajeVoz.fraseHora(13 * 60))
        assertEquals("Es la una y 20 de la madrugada", MensajeVoz.fraseHora(1 * 60 + 20))
        assertEquals("Son las doce en punto de la noche", MensajeVoz.fraseHora(0))
        assertEquals("Son las doce y media del mediodía", MensajeVoz.fraseHora(12 * 60 + 30))
        assertEquals("Son las once y 45 de la noche", MensajeVoz.fraseHora(23 * 60 + 45))
    }

    @Test
    fun mensajeAlarma() {
        assertEquals("Es la hora de tomar su Losartán.", MensajeVoz.mensajeAlarma(listOf(" Losartán ")))
        assertEquals(
            "Es la hora de tomar su Losartán y Metformina.",
            MensajeVoz.mensajeAlarma(listOf("Losartán", "Metformina", "Losartán"))
        )
        assertEquals(
            "Es la hora de tomar su Losartán, Metformina y Aspirina.",
            MensajeVoz.mensajeAlarma(listOf("Losartán", "Metformina", "Aspirina"))
        )
        assertEquals("Es la hora de tomar su medicina.", MensajeVoz.mensajeAlarma(emptyList()))
    }

    // ---------- Inglés ----------

    @Test
    fun ingles_mensajeConTratamiento() {
        assertEquals(
            "Mrs. María, it's time to take your Losartan. It's eight thirty in the morning.",
            MensajeVoz.mensajeToma("María Pérez Gómez", Tratamiento.SENORA, "Losartan", 8 * 60 + 30, ingles = true)
        )
        assertEquals(
            "Mr. Jorge, it's time to take your Aspirin. It's nine o'clock at night.",
            MensajeVoz.mensajeToma("Jorge", Tratamiento.SENOR, "Aspirin", 21 * 60, ingles = true)
        )
    }

    @Test
    fun ingles_soloElNombreYSinNombre() {
        assertEquals(
            "Hello Mary, it's time to take your Losartan. It's three fifteen in the afternoon.",
            MensajeVoz.mensajeToma("Mary", Tratamiento.NOMBRE, "Losartan", 15 * 60 + 15, ingles = true)
        )
        assertEquals(
            "Hello, it's time to take your Losartan. It's seven oh five in the morning.",
            MensajeVoz.mensajeToma("Campeón", Tratamiento.SENOR, "Losartan", 7 * 60 + 5, ingles = true)
        )
    }

    @Test
    fun ingles_fraseHora() {
        assertEquals("It's one o'clock in the afternoon", MensajeVoz.fraseHora(13 * 60, ingles = true))
        assertEquals("It's one twenty in the morning", MensajeVoz.fraseHora(1 * 60 + 20, ingles = true))
        assertEquals("It's twelve midnight", MensajeVoz.fraseHora(0, ingles = true))
        assertEquals("It's twelve noon", MensajeVoz.fraseHora(12 * 60, ingles = true))
        assertEquals("It's twelve thirty in the afternoon", MensajeVoz.fraseHora(12 * 60 + 30, ingles = true))
        assertEquals("It's six oh five in the evening", MensajeVoz.fraseHora(18 * 60 + 5, ingles = true))
        assertEquals("It's eleven forty five at night", MensajeVoz.fraseHora(23 * 60 + 45, ingles = true))
        assertEquals("eight thirty in the morning", MensajeVoz.horaHablada(8 * 60 + 30, ingles = true))
    }

    @Test
    fun ingles_mensajeAlarma() {
        assertEquals("It's time to take your Losartan.", MensajeVoz.mensajeAlarma(listOf(" Losartan "), ingles = true))
        assertEquals(
            "It's time to take your Losartan and Metformin.",
            MensajeVoz.mensajeAlarma(listOf("Losartan", "Metformin", "Losartan"), ingles = true)
        )
        assertEquals(
            "It's time to take your Losartan, Metformin and Aspirin.",
            MensajeVoz.mensajeAlarma(listOf("Losartan", "Metformin", "Aspirin"), ingles = true)
        )
        assertEquals("It's time to take your medicine.", MensajeVoz.mensajeAlarma(emptyList(), ingles = true))
    }

    @Test
    fun tratamiento_formaHablada() {
        assertEquals("Señora", Tratamiento.SENORA.etiquetaHablada(ingles = false))
        assertEquals("Mrs.", Tratamiento.SENORA.etiquetaHablada(ingles = true))
        assertEquals("Mr.", Tratamiento.SENOR.etiquetaHablada(ingles = true))
        // Los nombres guardados en DataStore no cambian.
        assertEquals(Tratamiento.SENORA, Tratamiento.desde("SENORA"))
        assertEquals(Tratamiento.NOMBRE, Tratamiento.desde(null))
    }

    /** La hora hablada (la usa el reloj parlante). */
    @Test
    fun fraseHoraExacta() {
        assertEquals("Son las diez y cuarto de la mañana.", MensajeVoz.fraseHora(10 * 60 + 15) + ".")
        assertEquals("Son las diez y 17 de la mañana.", MensajeVoz.fraseHora(10 * 60 + 17) + ".")
        assertEquals("Es la una y 5 de la tarde.", MensajeVoz.fraseHora(13 * 60 + 5) + ".")
        assertEquals("It's ten fifteen in the morning.", MensajeVoz.fraseHora(10 * 60 + 15, true) + ".")
    }
}
