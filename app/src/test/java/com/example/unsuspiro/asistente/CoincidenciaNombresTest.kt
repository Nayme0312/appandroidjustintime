package com.example.unsuspiro.asistente

import com.example.unsuspiro.asistente.CoincidenciaNombres.Resultado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoincidenciaNombresTest {

    private val nombres = listOf("Losartán 50 mg", "Metformina 850 mg", "Ibuprofeno 400 mg", "Acetaminofén 500 mg")

    private fun busca(dicho: String) = CoincidenciaNombres.buscar(dicho, nombres) { it }

    @Test
    fun igualSinTildesNiMayusculas() {
        assertEquals(Resultado.Unico("Losartán 50 mg"), busca("losartan"))
        assertEquals(Resultado.Unico("Acetaminofén 500 mg"), busca("ACETAMINOFEN"))
    }

    @Test
    fun conPalabrasDeRelleno() {
        assertEquals(Resultado.Unico("Metformina 850 mg"), busca("la pastilla de metformina"))
    }

    @Test
    fun erroresPequenosDelReconocedor() {
        assertEquals(Resultado.Unico("Metformina 850 mg"), busca("metformin"))
        assertEquals(Resultado.Unico("Ibuprofeno 400 mg"), busca("ibuprofeno"))
        assertEquals(Resultado.Unico("Ibuprofeno 400 mg"), busca("ivuprofeno"))
        assertEquals(Resultado.Unico("Losartán 50 mg"), busca("lozartan"))
    }

    @Test
    fun nadaParecidoNoSeInventa() {
        assertEquals(Resultado.Ninguno, busca("omeprazol"))
        assertEquals(Resultado.Ninguno, busca("la pastilla"))
        assertEquals(Resultado.Ninguno, busca(""))
        assertEquals(Resultado.Ninguno, CoincidenciaNombres.buscar("losartan", emptyList<String>()) { it })
    }

    @Test
    fun palabrasCortasNoSeAproximan() {
        // "sal" está a 1 letra de "sol", pero es demasiado corta para adivinar.
        assertEquals(Resultado.Ninguno, CoincidenciaNombres.buscar("sal", listOf("Sol")) { it })
    }

    @Test
    fun variosIgualDeParecidos() {
        val r = CoincidenciaNombres.buscar("losartan", listOf("Losartán 50 mg", "Losartán 100 mg", "Metformina")) { it }
        assertTrue(r is Resultado.Varios)
        assertEquals(2, (r as Resultado.Varios).opciones.size)
        // La dosis dicha desempata.
        assertEquals(Resultado.Unico("Losartán 100 mg"), CoincidenciaNombres.buscar("losartan 100", listOf("Losartán 50 mg", "Losartán 100 mg")) { it })
    }

    @Test
    fun distancia() {
        assertEquals(0, CoincidenciaNombres.distancia("abc", "abc"))
        assertEquals(1, CoincidenciaNombres.distancia("metformin", "metformina"))
        assertEquals(3, CoincidenciaNombres.distancia("", "abc"))
    }

    @Test
    fun nombresConNumeroNoSeConfunden() {
        val omegas = listOf("Omega 6 ", "Omega 3 1000 mg")
        assertEquals(Resultado.Unico("Omega 3 1000 mg"), CoincidenciaNombres.buscar("omega 3", omegas) { it })
        assertEquals(Resultado.Unico("Omega 3 1000 mg"), CoincidenciaNombres.buscar("omega3", omegas) { it })
        assertEquals(Resultado.Unico("Omega 6 "), CoincidenciaNombres.buscar("omega 6", omegas) { it })
        // Solo "Omega 6" guardado: "omega 3" no es ese.
        assertEquals(Resultado.Ninguno, CoincidenciaNombres.buscar("omega 3", listOf("Omega 6 ")) { it })
        // Sin número dicho, sigue encontrando por el nombre.
        assertEquals(Resultado.Unico("Losartán 50 mg"), busca("losartan"))
    }
}
