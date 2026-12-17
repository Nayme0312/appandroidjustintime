package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Test

class PaginasListaTest {

    @Test
    fun totalDePaginas() {
        assertEquals(1, PaginasLista.totalPaginas(0))
        assertEquals(1, PaginasLista.totalPaginas(4))
        assertEquals(2, PaginasLista.totalPaginas(5))
        assertEquals(3, PaginasLista.totalPaginas(9))
        assertEquals(3, PaginasLista.totalPaginas(12))
    }

    @Test
    fun maximoCuatroPorPagina() {
        val lista = (1..10).toList()
        assertEquals(listOf(1, 2, 3, 4), PaginasLista.deLaPagina(lista, 0))
        assertEquals(listOf(5, 6, 7, 8), PaginasLista.deLaPagina(lista, 1))
        assertEquals(listOf(9, 10), PaginasLista.deLaPagina(lista, 2))
    }

    @Test
    fun paginaFueraDeRangoSeAjusta() {
        // Estaba en la página 3 (índice 2) y se eliminó el único de esa página: vuelve a la 2.
        assertEquals(1, PaginasLista.ajustar(2, 8))
        assertEquals(listOf(5, 6, 7, 8), PaginasLista.deLaPagina((1..8).toList(), 2))
        assertEquals(0, PaginasLista.ajustar(-1, 3))
        assertEquals(emptyList<Int>(), PaginasLista.deLaPagina(emptyList<Int>(), 0))
    }
}
