package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NombreUsuarioTest {

    @Test
    fun quitaEspaciosDeSobra() {
        assertEquals("Juan Pérez", NombreUsuario.limpiar("  Juan   Pérez \n"))
    }

    @Test
    fun vacioOSoloEspacios_noSeGuarda() {
        // Un nombre vacío sacaría a la persona al Login.
        assertNull(NombreUsuario.limpiar(""))
        assertNull(NombreUsuario.limpiar("   \n "))
    }

    @Test
    fun largoMaximo() {
        val largo = "a".repeat(50)
        assertEquals(NombreUsuario.LARGO_MAX, NombreUsuario.limpiar(largo)!!.length)
    }

    @Test
    fun laVozUsaElPrimerNombreNuevo() {
        assertEquals("Pepito", MensajeVoz.primerNombre(NombreUsuario.limpiar(" Pepito  Gómez ")))
    }
}
