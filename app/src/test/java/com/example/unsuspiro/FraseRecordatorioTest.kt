package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Frases habladas de los recordatorios y aviso previo de voz de las reuniones. */
class FraseRecordatorioTest {

    private fun ms(h: Int, m: Int = 0, s: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 11, h, m, s) }.timeInMillis

    /** Caso reportado: a las 8:47 PM decía "de la mañana". */
    @Test
    fun lasOchoYCuarentaYSieteDeLaNocheNoDeLaManana() {
        val frase = FraseRecordatorio.alSonar("reunión de ecommerce", ms(20, 47), ms(20, 47, 3), Lengua.ES)
        assertEquals("Son las ocho y 47 de la noche, tienes reunión de ecommerce", frase)
        assertFalse(frase.contains("mañana"))
        assertFalse(frase.contains(":"))
        assertEquals(
            "Son las ocho y 47 de la mañana, tienes reunión de ecommerce",
            FraseRecordatorio.alSonar("reunión de ecommerce", ms(8, 47), ms(8, 47), Lengua.ES)
        )
    }

    @Test
    fun diceLaHoraProgramadaMientrasElAvisoVaATiempo() {
        val programada = ms(20, 47)
        assertEquals(20 * 60 + 47, FraseRecordatorio.minutoAnunciado(programada, ms(20, 47, 40)))
        // Repeticiones de la pantalla del aviso (hasta 10 minutos): sigue la hora programada.
        assertEquals(20 * 60 + 47, FraseRecordatorio.minutoAnunciado(programada, ms(20, 55)))
        // Llegó muy tarde (celular apagado): la hora real.
        assertEquals(21 * 60 + 30, FraseRecordatorio.minutoAnunciado(programada, ms(21, 30)))
        // Sin hora programada: la hora real.
        assertEquals(21 * 60 + 30, FraseRecordatorio.minutoAnunciado(null, ms(21, 30)))
    }

    @Test
    fun frasesNaturalesAlSonar() {
        assertEquals(
            "Son las ocho y 50 de la noche, tienes reunión de ecommerce",
            FraseRecordatorio.alSonarEnMinuto("reunión de ecommerce", 20 * 60 + 50, Lengua.ES)
        )
        assertEquals(
            "Son las doce en punto del mediodía, tienes que ir por los zapatos",
            FraseRecordatorio.alSonarEnMinuto("Ir por los zapatos.", 12 * 60, Lengua.ES)
        )
        assertEquals(
            "Es la una y cuarto de la tarde, tienes cita médica de control general",
            FraseRecordatorio.alSonarEnMinuto("cita médica de control general", 13 * 60 + 15, Lengua.ES)
        )
        assertEquals(
            "It's eight fifty in the evening, time for your doctor's appointment",
            FraseRecordatorio.alSonarEnMinuto("a doctor's appointment", 20 * 60 + 50, Lengua.EN)
        )
        assertEquals(
            "São três horas da tarde, você precisa buscar os sapatos",
            FraseRecordatorio.alSonarEnMinuto("buscar os sapatos", 15 * 60, Lengua.PT)
        )
    }

    @Test
    fun sustantivosQueTerminanComoVerboNoLlevanTienesQue() {
        assertFalse(FraseRecordatorio.esAccion("lugar de la cita", Lengua.ES))
        assertFalse(FraseRecordatorio.esAccion("taller del carro", Lengua.ES))
        assertTrue(FraseRecordatorio.esAccion("llamar a mamá", Lengua.ES))
        assertTrue(FraseRecordatorio.esAccion("bañarse", Lengua.ES))
    }

    @Test
    fun detectaReuniones() {
        assertTrue(FraseRecordatorio.esReunion("reunión de ecommerce"))
        assertTrue(FraseRecordatorio.esReunion("Reunion con ventas"))
        assertTrue(FraseRecordatorio.esReunion("sales meeting"))
        assertTrue(FraseRecordatorio.esReunion("reunião de equipe"))
        assertFalse(FraseRecordatorio.esReunion("ir por los zapatos"))
    }

    @Test
    fun avisoPrevioSoloEnReunionesYDosMinutosAntes() {
        val reunion = RecordatorioCita(1, "reunión de ecommerce", ms(20, 50))
        assertEquals(ms(20, 48), FraseRecordatorio.disparoPrevio(reunion, ms(18)))
        // Ya pasó la antelación (faltan menos de 2 minutos): no hay aviso previo.
        assertNull(FraseRecordatorio.disparoPrevio(reunion, ms(20, 49)))
        // Ya sonó: no hay aviso previo.
        assertNull(FraseRecordatorio.disparoPrevio(reunion.copy(sonoMs = ms(20, 50)), ms(18)))
        // No es reunión: no hay aviso previo.
        assertNull(FraseRecordatorio.disparoPrevio(RecordatorioCita(2, "ir por los zapatos", ms(12)), ms(10)))
    }

    @Test
    fun avisoPrevioSoloSiSigueVigente() {
        val reunion = RecordatorioCita(1, "reunión de ecommerce", ms(20, 50))
        assertTrue(FraseRecordatorio.previoVigente(reunion, ms(20, 48)))
        assertFalse(FraseRecordatorio.previoVigente(reunion, ms(20, 50)))
        assertFalse(FraseRecordatorio.previoVigente(reunion, ms(20, 40)))
        assertFalse(FraseRecordatorio.previoVigente(reunion.copy(sonoMs = ms(20, 48)), ms(20, 48)))
    }

    @Test
    fun frasesDelAvisoPrevio() {
        val m = 20 * 60 + 47
        assertEquals(
            "En dos minutos, a las ocho y 47 de la noche, tienes reunión de ecommerce",
            FraseRecordatorio.previoEnMinuto("reunión de ecommerce", m, 120_000L, Lengua.ES)
        )
        assertEquals(
            "En un minuto, a las ocho y 47 de la noche, tienes reunión de ecommerce",
            FraseRecordatorio.previoEnMinuto("reunión de ecommerce", m, 50_000L, Lengua.ES)
        )
        assertEquals(
            "Your sales meeting starts in two minutes, at eight forty seven in the evening",
            FraseRecordatorio.previoEnMinuto("sales meeting", m, 120_000L, Lengua.EN)
        )
        assertEquals(
            "Em dois minutos, às oito e 47 da noite, você tem reunião de equipe",
            FraseRecordatorio.previoEnMinuto("reunião de equipe", m, 120_000L, Lengua.PT)
        )
        // Con instantes reales: la hora dicha es la de la reunión, no la del aviso.
        assertEquals(
            "En dos minutos, a las ocho y 47 de la noche, tienes reunión de ecommerce",
            FraseRecordatorio.previo("reunión de ecommerce", ms(20, 47), ms(20, 45), Lengua.ES)
        )
    }
    // ---- Nombre del usuario -----------------------------------------------------------------

    @Test
    fun conNombreLoPoneAlPrincipioYSinNombreQuedaIgual() {
        val frase = FraseRecordatorio.alSonarEnMinuto("reunión", 20 * 60, Lengua.ES)
        assertEquals("Carlos, son las ocho en punto de la noche, tienes reunión", FraseRecordatorio.conNombre("Carlos Pérez", frase))
        // Sin nombre real: la frase natural de siempre.
        assertEquals(frase, FraseRecordatorio.conNombre(null, frase))
        assertEquals(frase, FraseRecordatorio.conNombre("  ", frase))
        assertEquals(frase, FraseRecordatorio.conNombre("Campeón", frase))
    }

    @Test
    fun conNombreEnInglesYPortugues() {
        val en = FraseRecordatorio.conNombre("Ana", FraseRecordatorio.alSonarEnMinuto("meeting", 20 * 60, Lengua.EN))
        assertTrue(en, en.startsWith("Ana, it's eight"))
        val pt = FraseRecordatorio.conNombre("Ana", FraseRecordatorio.alSonarEnMinuto("reunião", 20 * 60, Lengua.PT))
        assertTrue(pt, pt.startsWith("Ana, são oito"))
    }

    // ---- Segunda persona --------------------------------------------------------------------

    @Test
    fun hablaAlUsuarioEnSegundaPersona() {
        fun tu(motivo: String) = FraseRecordatorio.segundaPersona(motivo, Lengua.ES)
        mapOf(
            "llamar a mi tío" to "llamar a tu tío",
            "Mi cita con mis hijos" to "Tu cita con tus hijos",
            "pedir que me llamen" to "pedir que te llamen",
            "que Ana venga conmigo" to "que Ana venga contigo",
            "comprar algo para mí" to "comprar algo para ti",
            "comprar algo para mi" to "comprar algo para ti",
            "comprar algo para mi mamá" to "comprar algo para tu mamá",
            "debo pagar mi recibo" to "debes pagar tu recibo",
            "tomarme la pastilla" to "tomarte la pastilla",
            "tomármela con agua" to "tomártela con agua",
            "visitar a un amigo mío" to "visitar a un amigo tuyo"
        ).forEach { (antes, despues) ->
            assertEquals(despues, tu(antes))
            assertEquals("Repetir no cambia nada", despues, tu(despues))
        }
    }

    @Test
    fun segundaPersonaNoTocaLoDemas() {
        listOf(
            "llamar a mamá", "llamar a Mía", "reunión con Miguel", "pago del recibo", "que el jefe firme el contrato",
            "ir al médico", "comprar comida", "reunión de ecommerce", ""
        ).forEach { assertEquals(it, FraseRecordatorio.segundaPersona(it, Lengua.ES)) }
    }

    @Test
    fun segundaPersonaEnIngles() {
        mapOf(
            "call my uncle" to "call your uncle",
            "My appointment" to "Your appointment",
            "ask Ana to call me" to "ask Ana to call you",
            "pick up the shoes I ordered" to "pick up the shoes you ordered",
            "bring what I'm missing" to "bring what you're missing",
            "I need to pay my bill" to "You need to pay your bill",
            "visit a friend of mine" to "visit a friend of yours",
            "lunch with my mom and me" to "lunch with your mom and you"
        ).forEach { (antes, despues) ->
            assertEquals(despues, FraseRecordatorio.segundaPersona(antes, Lengua.EN))
            assertEquals(despues, FraseRecordatorio.segundaPersona(despues, Lengua.EN))
        }
        listOf("call Amy", "team meeting", "buy medicine", "visit the mine", "study for part I exam", "email ana@me.com", "fix the wi-fi", "")
            .forEach { assertEquals(it, FraseRecordatorio.segundaPersona(it, Lengua.EN)) }
    }

    @Test
    fun segundaPersonaEnPortugues() {
        mapOf(
            "ligar para meu tio" to "ligar para seu tio",
            "Minha consulta" to "Sua consulta",
            "levar meus documentos" to "levar seus documentos",
            "buscar minhas chaves" to "buscar suas chaves",
            "pedir para Ana vir comigo" to "pedir para Ana vir com você",
            "comprar algo para mim" to "comprar algo para você",
            "me encontrar com Ana" to "encontrar-se com Ana",
            "pesar-me" to "pesar-se",
            "pedir para Ana me ligar" to "pedir para Ana te ligar"
        ).forEach { (antes, despues) ->
            assertEquals(despues, FraseRecordatorio.segundaPersona(antes, Lengua.PT))
            assertEquals(despues, FraseRecordatorio.segundaPersona(despues, Lengua.PT))
        }
        listOf("comprar remédio", "visitar o museu", "reunião com Romeu", "ir ao médico", "")
            .forEach { assertEquals(it, FraseRecordatorio.segundaPersona(it, Lengua.PT)) }
    }

    @Test
    fun alSonarEnInglesYPortuguesHablaAlUsuario() {
        fun en(m: String) = FraseRecordatorio.alSonarEnMinuto(m, 16 * 60 + 40, Lengua.EN).substringAfter(", ")
        fun pt(m: String) = FraseRecordatorio.alSonarEnMinuto(m, 16 * 60 + 40, Lengua.PT).substringAfter(", ")
        assertEquals("time to call your uncle", en("call my uncle"))
        assertEquals("time to call your uncle", en("I have to call my uncle"))
        assertEquals("time for your appointment", en("my appointment"))
        assertEquals("time for your check up", en("your check up"))
        assertEquals("você precisa ligar para seu tio", pt("ligar para meu tio"))
        assertEquals("você precisa ligar para seu tio", pt("tenho que ligar para meu tio"))
        assertEquals("você precisa encontrar-se com Ana", pt("me encontrar com Ana"))
        assertEquals("você tem sua consulta", pt("minha consulta"))
    }

    @Test
    fun alSonarDiceTuTioSinRepetirTienesQue() {
        val esperada = "Carlos, son las cuatro y 40 de la tarde, tienes que llamar a tu tío"
        listOf("llamar a mi tío", "Tengo que llamar a mi tío.", "debo llamar a mi tío").forEach {
            assertEquals(esperada, FraseRecordatorio.alSonar(it, ms(16, 40), ms(16, 40), Lengua.ES, "Carlos"))
        }
        assertEquals(
            "En dos minutos, a las cuatro y 40 de la tarde, tienes reunión con tu jefe",
            FraseRecordatorio.previoEnMinuto("reunión con mi jefe", 16 * 60 + 40, 120_000L, Lengua.ES)
        )
    }
}
