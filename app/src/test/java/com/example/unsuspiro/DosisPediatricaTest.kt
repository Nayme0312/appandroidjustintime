package com.example.unsuspiro

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.example.unsuspiro.DosisPediatrica.Unidad

class DosisPediatricaTest {

    @Test
    fun componer_espanol() {
        assertEquals("5 gotas", DosisPediatrica.componer("5", Unidad.GOTAS))
        assertEquals("1 gota", DosisPediatrica.componer("1", Unidad.GOTAS))
        assertEquals("2,5 ml", DosisPediatrica.componer("2,5", Unidad.ML))
        assertEquals("1 cucharadita", DosisPediatrica.componer("1", Unidad.CUCHARADITAS))
        assertEquals("1/2 cucharaditas", DosisPediatrica.componer("1/2", Unidad.CUCHARADITAS))
        assertEquals("3 cucharaditas", DosisPediatrica.componer(" 3 ", Unidad.CUCHARADITAS))
    }

    @Test
    fun componer_ingles() {
        assertEquals("5 drops", DosisPediatrica.componer("5", Unidad.GOTAS, ingles = true))
        assertEquals("1 drop", DosisPediatrica.componer("1", Unidad.GOTAS, ingles = true))
        assertEquals("2.5 ml", DosisPediatrica.componer("2.5", Unidad.ML, ingles = true))
        assertEquals("2 teaspoons", DosisPediatrica.componer("2", Unidad.CUCHARADITAS, ingles = true))
    }

    @Test
    fun cantidadInvalida_noArmaDosis() {
        listOf("", "0", "0,0", "abc", "5,", ",5", "1/0", "0/2", "1234", "2,555").forEach {
            assertFalse("'$it' no debería valer", DosisPediatrica.cantidadValida(it))
        }
        assertNull(DosisPediatrica.componer("", Unidad.GOTAS))
        assertNull(DosisPediatrica.componer("5", Unidad.PERSONALIZADA))
        assertTrue(DosisPediatrica.cantidadValida("0.75"))
    }

    @Test
    fun limpiarCantidad_soloNumeros() {
        assertEquals("2,5", DosisPediatrica.limpiarCantidad("2,5 ml"))
        assertEquals("10", DosisPediatrica.limpiarCantidad("10 gotas"))
        assertEquals("123456", DosisPediatrica.limpiarCantidad("1234567"))
    }

    @Test
    fun separar_paraEditar() {
        assertEquals("5" to Unidad.GOTAS, DosisPediatrica.separar("5 gotas"))
        assertEquals("1" to Unidad.GOTAS, DosisPediatrica.separar("1 gota"))
        assertEquals("2,5" to Unidad.ML, DosisPediatrica.separar("2,5 ml"))
        assertEquals("5" to Unidad.ML, DosisPediatrica.separar("5 mililitros"))
        assertEquals("2" to Unidad.CUCHARADITAS, DosisPediatrica.separar("2 teaspoons"))
        assertEquals("5" to Unidad.GOTAS, DosisPediatrica.separar("5 Drops"))
        // No es cantidad + unidad conocida → se edita como texto libre.
        assertNull(DosisPediatrica.separar("media cucharada"))
        assertNull(DosisPediatrica.separar("1 sobre"))
        assertNull(DosisPediatrica.separar(""))
    }

    @Test
    fun idaYVuelta() {
        listOf(Unidad.GOTAS, Unidad.ML, Unidad.CUCHARADITAS).forEach { u ->
            listOf("1", "5", "2,5").forEach { c ->
                listOf(false, true).forEach { ingles ->
                    val texto = DosisPediatrica.componer(c, u, ingles)!!
                    assertEquals(c to u, DosisPediatrica.separar(texto))
                }
            }
        }
    }

    // ── Guardado (JSON de DataStore) ──

    private val jarabe = Medicamento(1, "Ibuprofeno jarabe", "5 ml", 8 * 60, 8, TODOS_LOS_DIAS, paciente = Paciente.NINO)

    @Test
    fun json_guardaPacienteYDosis() {
        val leido = Medicamento.desdeJson(JSONObject(jarabe.aJson().toString()))!!
        assertEquals(Paciente.NINO, leido.paciente)
        assertEquals("5 ml", leido.dosis)
        assertEquals(jarabe, leido)
    }

    @Test
    fun json_medicinasViejasSonDeAdulto() {
        val vieja = jarabe.aJson().apply { remove("paciente") }
        assertEquals(Paciente.ADULTO, Medicamento.desdeJson(vieja)!!.paciente)
        val rara = jarabe.aJson().put("paciente", "gato")
        assertEquals(Paciente.ADULTO, Medicamento.desdeJson(rara)!!.paciente)
        assertEquals(Paciente.ADULTO, Paciente.desdeClave(null))
    }
}
