package com.example.unsuspiro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NavidadUtilsTest {

    @Test
    fun antesDeLaTemporada_noHayNieve() {
        assertFalse(esTemporadaNavidena(LocalDate.of(2026, 11, 26)))
    }

    @Test
    fun primerDia_hayNieve() {
        assertTrue(esTemporadaNavidena(LocalDate.of(2026, 11, 27)))
    }

    @Test
    fun navidad_hayNieve() {
        assertTrue(esTemporadaNavidena(LocalDate.of(2026, 12, 25)))
        assertTrue(esTemporadaNavidena(LocalDate.of(2026, 12, 31)))
        assertTrue(esTemporadaNavidena(LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun ultimoDia_hayNieve() {
        assertTrue(esTemporadaNavidena(LocalDate.of(2027, 1, 7)))
    }

    @Test
    fun despuesDeLaTemporada_seApagaSola() {
        assertFalse(esTemporadaNavidena(LocalDate.of(2027, 1, 8)))
        assertFalse(esTemporadaNavidena(LocalDate.of(2027, 11, 27))) // el año siguiente tampoco
        assertFalse(esTemporadaNavidena(LocalDate.of(2025, 12, 25)))
    }
}
