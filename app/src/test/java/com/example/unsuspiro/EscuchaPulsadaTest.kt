package com.example.unsuspiro

import android.speech.SpeechRecognizer
import com.example.unsuspiro.FragmentosVoz.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EscuchaPulsadaTest {

    private fun decide(codigo: Int, pulsado: Boolean, hayTexto: Boolean = false, reaperturas: Int = 0) =
        FragmentosVoz.trasError(codigo, pulsado, hayTexto, reaperturas)

    @Test
    fun pausaMientrasSiguePulsado_reabreSinEnviar() {
        for (c in listOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT)) {
            assertEquals(Decision.Reabrir, decide(c, pulsado = true))
            assertEquals(Decision.Reabrir, decide(c, pulsado = true, hayTexto = true))
        }
    }

    @Test
    fun trasSoltar_seEntregaLoReunido() {
        for (c in listOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_CLIENT)) {
            assertEquals(Decision.Entregar, decide(c, pulsado = false, hayTexto = true))
            assertEquals(Decision.Entregar, decide(c, pulsado = false))
        }
    }

    @Test
    fun reaperturasConTope_noHayBucle() {
        assertEquals(Decision.Entregar, decide(SpeechRecognizer.ERROR_NO_MATCH, true, reaperturas = FragmentosVoz.MAX_REAPERTURAS))
    }

    @Test
    fun sinPermiso_fallaSiempre() {
        assertEquals(Decision.Fallar(ResultadoMicrofono.SinPermiso),
            decide(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, pulsado = true, hayTexto = true))
    }

    @Test
    fun sinRed_conservaLoDichoSiHayTexto() {
        for (c in listOf(SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED)) {
            assertEquals(Decision.Fallar(ResultadoMicrofono.SinConexion), decide(c, pulsado = true))
            assertEquals(Decision.Entregar, decide(c, pulsado = true, hayTexto = true))
        }
    }

    @Test
    fun otrosErrores_microfonoNoDisponible() {
        assertEquals(Decision.Fallar(ResultadoMicrofono.NoDisponible), decide(SpeechRecognizer.ERROR_AUDIO, true))
        assertEquals(Decision.Entregar, decide(SpeechRecognizer.ERROR_AUDIO, true, hayTexto = true))
    }

    @Test
    fun unir_juntaLosTrozosDeUnaPregunta() {
        assertEquals("qué medicina tomo hoy", FragmentosVoz.unir(listOf(" qué medicina ", "", "tomo hoy", "  ")))
        assertEquals("", FragmentosVoz.unir(emptyList()))
    }

    @Test
    fun plazos_razonables() {
        assertTrue(FragmentosVoz.SESION_MAXIMA_MS >= 30_000)
        assertTrue(FragmentosVoz.ESPERA_FINAL_MS in 1_000..5_000)
    }

    // ── TextToSpeech ──

    @Test
    fun paraVoz_quitaComillasYConservaElTexto() {
        assertEquals("Voy a eliminar la cita cita con el dentista. ¿Confirmas?",
            TextoHablado.paraVoz("Voy a eliminar la cita «cita con el dentista». ¿Confirmas?"))
        assertEquals("di deshazlo", TextoHablado.paraVoz("di “deshazlo”"))
        assertEquals("Tienes 2 tomas pendientes.", TextoHablado.paraVoz("Tienes 2 tomas pendientes."))
    }

    @Test
    fun espanolSiempre_enElReconocimientoYLaVoz() {
        assertEquals("es-MX", localeEspanol(java.util.Locale.forLanguageTag("es-MX")).toLanguageTag())
        assertEquals("es-CO", localeEspanol(java.util.Locale.forLanguageTag("en-US")).toLanguageTag())
        assertEquals("es-CO", localeEspanol(java.util.Locale.forLanguageTag("pt-BR")).toLanguageTag())
        assertEquals("es-CO", Idioma.etiquetaReconocimiento(localeEspanol(java.util.Locale.forLanguageTag("fr-FR"))))
    }

    @Test
    fun trozos_textoCortoEnUnSoloTrozo() {
        assertEquals(listOf("Hola. ¿Qué tal?"), TextoHablado.trozos("Hola. ¿Qué tal?", 100))
    }

    @Test
    fun trozos_respetanElMaximoYCortanPorFrases() {
        val texto = "Primera frase corta. Segunda frase algo más larga. Tercera."
        val t = TextoHablado.trozos(texto, 30)
        assertTrue(t.all { it.length <= 30 })
        assertEquals(listOf("Primera frase corta.", "Segunda frase algo más larga.", "Tercera."), t)
    }

    @Test
    fun trozos_fraseMasLargaQueElMaximo_seCortaPorEspacios() {
        val t = TextoHablado.trozos("uno dos tres cuatro cinco seis", 10)
        assertTrue(t.all { it.length <= 10 })
        assertEquals("uno dos tres cuatro cinco seis", t.joinToString(" "))
    }

    // ── Avisos ──

    @Test
    fun cadaAviso_tieneSuTexto() {
        val avisos = AvisoVoz.entries
        val recursos = avisos.map(::recursoAviso)
        assertEquals("Cada aviso con su propio texto", avisos.size, recursos.toSet().size)
    }
}
