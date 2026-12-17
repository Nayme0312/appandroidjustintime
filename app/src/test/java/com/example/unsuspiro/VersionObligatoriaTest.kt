package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Actualización obligatoria: comparación de versionCode y lectura del valor remoto. */
class VersionObligatoriaTest {

    @Test
    fun versionMenorQueLaMinima_seBloquea() {
        assertTrue(VersionObligatoria.requiereActualizar(actual = 1, minima = 2))
        assertTrue(VersionObligatoria.requiereActualizar(actual = 9, minima = 10))
    }

    @Test
    fun versionIgualOMayor_noSeBloquea() {
        assertFalse(VersionObligatoria.requiereActualizar(actual = 5, minima = 5))
        assertFalse(VersionObligatoria.requiereActualizar(actual = 6, minima = 5))
    }

    @Test
    fun sinMinimo_noSeBloquea() {
        assertFalse(VersionObligatoria.requiereActualizar(actual = 1, minima = null))
        assertFalse(VersionObligatoria.requiereActualizar(actual = 1, minima = 0))
        assertFalse(VersionObligatoria.requiereActualizar(actual = 1, minima = -3))
    }

    @Test
    fun comparaNumeros_noTexto() {
        // "10" < "9" como texto; como versionCode, 9 < 10.
        assertTrue(VersionObligatoria.requiereActualizar(actual = 9, minima = 10))
        assertFalse(VersionObligatoria.requiereActualizar(actual = 10, minima = 9))
    }

    @Test
    fun minimaEfectiva_elRemotoManda_yAunqueBaje() {
        assertEquals(7L, VersionObligatoria.minimaEfectiva(remota = 7, guardada = 3))
        // Se bajó en Remote Config (p. ej. para deshacer un error): se desbloquea.
        assertEquals(2L, VersionObligatoria.minimaEfectiva(remota = 2, guardada = 9))
        assertEquals(0L, VersionObligatoria.minimaEfectiva(remota = 0, guardada = 9))
    }

    @Test
    fun minimaEfectiva_sinRed_usaLoGuardado_ySinNadaNoBloquea() {
        assertEquals(4L, VersionObligatoria.minimaEfectiva(remota = null, guardada = 4))
        assertNull(VersionObligatoria.minimaEfectiva(remota = null, guardada = null))
        val sinDatos = VersionObligatoria.minimaEfectiva(remota = null, guardada = null)
        assertFalse(VersionObligatoria.requiereActualizar(actual = 1, minima = sinDatos))
    }

    @Test
    fun sinRed_conMinimoGuardado_sigueBloqueada() {
        val minima = VersionObligatoria.minimaEfectiva(remota = null, guardada = 3)
        assertTrue(VersionObligatoria.requiereActualizar(actual = 2, minima = minima))
    }

    @Test
    fun interpretar_valorDeRemoteConfig() {
        assertEquals(5L, VersionObligatoria.interpretar("5"))
        assertEquals(5L, VersionObligatoria.interpretar(" 5 "))
        assertEquals(5L, VersionObligatoria.interpretar("5.0"))
        assertEquals(0L, VersionObligatoria.interpretar("0"))
        assertNull(VersionObligatoria.interpretar(""))
        assertNull(VersionObligatoria.interpretar(null))
        assertNull(VersionObligatoria.interpretar("abc"))
        assertNull(VersionObligatoria.interpretar("5.5"))
        assertNull(VersionObligatoria.interpretar("-1"))
    }

    @Test
    fun tienda_abreLaFichaDeJustInTime() {
        assertEquals(
            listOf(
                "market://details?id=com.justintime.medapp",
                "https://play.google.com/store/apps/details?id=com.justintime.medapp"
            ),
            VersionObligatoria.urlsTienda("com.justintime.medapp")
        )
    }
}
