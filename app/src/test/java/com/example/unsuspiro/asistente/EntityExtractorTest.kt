package com.example.unsuspiro.asistente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntityExtractorTest : PruebaAsistente() {

    private fun dt(t: String, respuesta: Boolean = false) =
        DateTimeParser.analizar(LanguageProcessor.procesar(t).preparado, ahora, respuesta)

    private fun desc(t: String) = EntityExtractor.descripcion(dt(t).resto, t)

    private fun med(t: String) = EntityExtractor.medicamento(LanguageProcessor.procesar(t), dt(t))

    @Test
    fun laMismaActividadDichaDeCuatroManeras() {
        assertEquals("llamar a Juan", desc("Recuérdame llamar a Juan mañana"))
        assertEquals("llamar a Juan", desc("Mañana tengo que llamar a Juan"))
        assertEquals("llamar a Juan", desc("Ponme un recordatorio para llamar a Juan mañana"))
        assertEquals("llamar a Juan", desc("No quiero que se me olvide llamar a Juan mañana"))
    }

    @Test
    fun descripcionesColoquiales() {
        assertEquals("llamar a Juan", desc("Porfa acuérdame de llamar a Juan mañana"))
        assertEquals("llamo a Juan", desc("Mañana sin falta llamo a Juan"))
        assertEquals("llamar al médico", desc("Hazme acuerdo de llamar al médico mañana"))
        assertEquals("reunión", desc("Acuérdame de la reunión de mañana a las 9 de la mañana"))
        assertEquals("apague el horno", desc("Avísame dentro de media hora que apague el horno"))
        assertEquals("cita con el dentista", desc("Agenda una cita con el dentista el 15 de diciembre a las 9 de la mañana"))
        assertEquals("reunión", desc("Anota que el sábado tengo reunión a las 4 de la tarde"))
        assertEquals("ir al banco", desc("Necesito que me recuerdes ir al banco pasado mañana"))
        assertEquals("pagar el recibo de la luz", desc("Recuérdame pagar el recibo de la luz el viernes"))
    }

    @Test
    fun sinActividadNoSeInventaUna() {
        assertNull(desc("Ponme una alarma para mañana a las 6 de la mañana"))
        assertNull(desc("Recuérdame mañana"))
    }

    @Test
    fun datosCompletosDeUnMedicamento() {
        val d = med("Me recetaron amoxicilina de 500 mg cada 8 horas por 7 días")
        assertEquals("Amoxicilina", d.nombre)
        assertEquals("500 mg", d.dosis)
        assertEquals(8, d.frecuenciaHoras)
        assertNull(d.horaInicio)
        assertNull(d.dias)
    }

    @Test
    fun loQueNoSeDijoQuedaVacio() {
        val d = med("Registra ibuprofeno de 400 cada 12 horas")
        assertEquals("Ibuprofeno", d.nombre)
        assertNull(d.dosis)
        assertEquals("400", d.dosisSinUnidad)
        assertEquals(12, d.frecuenciaHoras)
        assertNull(d.dias)
        assertNull(d.horaInicio)
    }

    @Test
    fun horarioYDiasDichos() {
        val d = med("Empiezo a tomar losartán de 50 mg todos los días a las 8 de la mañana")
        assertEquals("Losartán", d.nombre)
        assertEquals("50 mg", d.dosis)
        assertEquals((1..7).toSet(), d.dias)
        assertEquals(hm(8), d.horaInicio)
        assertNull(d.frecuenciaHoras)
    }

    @Test
    fun dosisVariadas() {
        assertEquals("1/2 pastilla", med("media pastilla de enalapril").dosis)
        assertEquals("2,5 ml", med("2,5 ml de jarabe").dosis)
        assertEquals("1 cápsula", med("una cápsula de omeprazol").dosis)
        assertEquals("5 gotas", med("5 gotas de vitamina D").dosis)
    }

    @Test
    fun horasFijasYVecesAlDia() {
        assertEquals(listOf(hm(8), hm(20)), med("metformina a las 8 de la mañana y a las 8 de la noche").horasFijas)
        assertEquals(12, med("metformina de 850 mg dos veces al día").frecuenciaHoras)
        assertEquals(24, med("loratadina una vez al día").frecuenciaHoras)
        // "Cinco veces al día" no da un intervalo exacto: no se calcula.
        assertNull(med("gotas cinco veces al día").frecuenciaHoras)
    }

    @Test
    fun horaAmbiguaDelMedicamentoNoSeSupone() {
        val d = med("ibuprofeno de 400 mg cada 8 horas desde las 6")
        assertNull(d.horaInicio)
        assertEquals(listOf(hm(6), hm(18)), d.opcionesHoraInicio)
    }

    @Test
    fun referencias() {
        assertEquals(Referencia.Texto("estudiar"), EntityExtractor.referencia("borra el recordatorio de estudiar"))
        assertEquals(Referencia.Texto("dentista"), EntityExtractor.referencia("cancela la cita del dentista"))
        assertEquals(Referencia.Contexto, EntityExtractor.referencia("bórralo"))
        assertEquals(Referencia.Contexto, EntityExtractor.referencia("elimina ese recordatorio"))
        assertEquals(Referencia.Ordinal(2), EntityExtractor.referencia("elimina el segundo"))
        assertEquals(Referencia.Ordinal(-1), EntityExtractor.referencia("borra el último"))
        assertNull(EntityExtractor.referencia("elimina el recordatorio"))
    }

    @Test
    fun textoNuevoCompletoOParcial() {
        val completo = EntityExtractor.nuevoTexto("cámbialo a llamar a pedro", "Cámbialo a llamar a Pedro")
        assertEquals("llamar a Pedro", completo.nuevo)
        assertNull(completo.reemplaza)

        val parcial = EntityExtractor.nuevoTexto("en vez de pan pon leche", "En vez de pan pon leche")
        assertEquals("leche", parcial.nuevo)
        assertEquals("pan", parcial.reemplaza)

        val noEra = EntityExtractor.nuevoTexto("no era pan era leche", "No era pan, era leche")
        assertEquals("leche", noEra.nuevo)
        assertEquals("pan", noEra.reemplaza)

        val nombrado = EntityExtractor.nuevoTexto("cambia el de estudiar a leer", "Cambia el de estudiar a leer")
        assertEquals(Referencia.Texto("estudiar"), nombrado.objetivo)
        assertEquals("leer", nombrado.nuevo)
    }

    @Test
    fun nombreDelMedicamentoEnUnaPregunta() {
        fun n(t: String) = EntityExtractor.nombreMedicamento(dt(t).resto, t)
        assertEquals("Losartán", n("¿A qué hora me toca el losartán?"))
        assertEquals("Pastilla de la presión", n("¿Cuándo me toca la pastilla de la presión?"))
        assertEquals("Ibuprofeno", n("Ya me tomé el ibuprofeno"))
        assertNull(n("¿Cuál es mi próxima toma?"))
        assertNull(n("Ya me la tomé"))
    }

    @Test
    fun elegirMananaOTardeEnUnaRespuesta() {
        val o = listOf(hm(8), hm(20))
        fun x(t: String) = EntityExtractor.amPm(LanguageProcessor.procesar(t), dt(t, respuesta = true), o)
        assertEquals(hm(20), x("de la noche"))
        assertEquals(hm(8), x("en la mañana"))
        assertEquals(hm(8), x("mañana"))
        assertEquals(hm(20), x("pm"))
        assertEquals(hm(20), x("la segunda"))
        assertEquals(hm(20), x("a las 8 de la noche"))
        assertNull(x("no sé"))
    }

    @Test
    fun diasDeUnaRespuesta() {
        assertEquals((1..7).toSet(), EntityExtractor.dias("todos los días"))
        assertEquals((1..5).toSet(), EntityExtractor.dias("de lunes a viernes"))
        assertEquals(setOf(1, 3), EntityExtractor.dias("lunes y miércoles"))
        assertNull(EntityExtractor.dias("no sé"))
    }

    @Test
    fun nombresConNumeroNoPierdenElNumero() {
        val d = med("Agrega omega 3 cada 24 horas")
        assertEquals("Omega 3", d.nombre)
        assertNull(d.dosis)
        assertNull(d.dosisSinUnidad)
        assertEquals(24, d.frecuenciaHoras)
        assertEquals("Omega 3", med("Agrega omega 3 de 1000 mg cada 24 horas").nombre)
        assertEquals("1000 mg", med("Agrega omega 3 de 1000 mg cada 24 horas").dosis)
        // Un número suelto después de un nombre común sigue siendo la dosis.
        assertEquals("50", med("Agrega losartán 50 cada 24 horas").dosisSinUnidad)
        assertTrue(EntityExtractor.numeroEsDelNombre("Vitamina B 12"))
        assertTrue(EntityExtractor.numeroEsDelNombre("Omega 3 6 9"))
        assertFalse(EntityExtractor.numeroEsDelNombre("Losartán 50"))
    }
}
