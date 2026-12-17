package com.example.unsuspiro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RespuestaVozTest {

    @Test
    fun frasesQueConfirman() {
        listOf(
            "ya me la tomé", "¡Ya me la tomé!", "Listo", "tomada", "ya", "sí", "Si", "SÍ, ya",
            "me la tomé", "ya la tomé", "listo ya está", "hecho",
            "ok", "Okay", "lista", "tomé", "ya la tomé mija", "dale", "vale", "bueno ya me la tomé"
        ).forEach { assertTrue(it, RespuestaVoz.esConfirmacion(it)) }
    }

    @Test
    fun fraseClaveEstricta() {
        listOf("ya me la tomé", "¡Me la tomé!", "bueno ya me lo tomé", "ya me la tome mija")
            .forEach { assertTrue(it, RespuestaVoz.esFraseClave(it)) }
        // Sueltas o con negación no interrumpen a la voz; tampoco el propio anuncio.
        listOf(
            "ya", "sí", "listo", "ok", "la tomé", "no me la he tomado", "todavía no me la tomé",
            "es la hora de tomar su losartán", ""
        ).forEach { assertFalse(it, RespuestaVoz.esFraseClave(it)) }
    }

    @Test
    fun negacionesNoConfirman() {
        listOf(
            "no", "todavía no", "ya no", "no me la he tomado", "aún no", "después", "espera", "luego me la tomo"
        ).forEach { assertFalse(it, RespuestaVoz.esConfirmacion(it)) }
    }

    @Test
    fun ruidoNoConfirma() {
        listOf("", "   ", "hola", "qué hora es", "mamá", "yate", "sino").forEach {
            assertFalse(it, RespuestaVoz.esConfirmacion(it))
        }
    }

    @Test
    fun cualquierAlternativaSirve() {
        assertTrue(RespuestaVoz.algunaConfirma(listOf("yate me la", "ya me la tomé")))
        assertFalse(RespuestaVoz.algunaConfirma(emptyList()))
    }

    // ---------- Inglés ----------

    @Test
    fun ingles_frasesQueConfirman() {
        listOf(
            "yes", "Yes, I took it", "I took it", "done", "I already took it", "taken", "yeah",
            "okay", "all set", "I've taken my pill", "sure", "yep, done"
        ).forEach { assertTrue(it, RespuestaVoz.esConfirmacion(it)) }
    }

    @Test
    fun ingles_negacionesNoConfirman() {
        listOf(
            "not yet", "no", "I haven't taken it", "I didn't take it", "later", "wait",
            "I'll take it later", "don't", "never", "no I haven't"
        ).forEach { assertFalse(it, RespuestaVoz.esConfirmacion(it)) }
    }

    @Test
    fun ingles_fraseClaveEstricta() {
        listOf("I took it", "I already took it", "I've taken it", "yes I took my pill")
            .forEach { assertTrue(it, RespuestaVoz.esFraseClave(it)) }
        listOf(
            "yes", "done", "ok", "took", "I haven't taken it", "I didn't take it",
            "It's time to take your Losartan"
        ).forEach { assertFalse(it, RespuestaVoz.esFraseClave(it)) }
    }

    /** "Ya me la tomé" en portugués, en la pantalla de la alarma. */
    @Test
    fun confirmarTomaEnPortugues() {
        listOf("sim", "já tomei", "Eu tomei o remédio", "tomei", "tudo certo")
            .forEach { assertTrue(it, RespuestaVoz.esConfirmacion(it)) }
        listOf("não", "ainda não tomei", "depois", "não tomei")
            .forEach { assertFalse(it, RespuestaVoz.esConfirmacion(it)) }
        assertTrue(RespuestaVoz.esFraseClave("já tomei"))
        assertTrue(RespuestaVoz.esFraseClave("eu tomei o remédio"))
        assertFalse(RespuestaVoz.esFraseClave("sim"))
        assertFalse(RespuestaVoz.esFraseClave("ainda não tomei o remédio"))
    }
}
