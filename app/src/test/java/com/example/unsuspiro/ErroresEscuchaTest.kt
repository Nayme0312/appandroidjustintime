package com.example.unsuspiro

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Test

class ErroresEscuchaTest {

    private val silencio = ResultadoEscucha.Oido(emptyList())

    @Test
    fun silencioReal_conMicrofonoAbierto_esOidoVacio() {
        assertEquals(silencio, ErroresEscucha.clasificar(SpeechRecognizer.ERROR_NO_MATCH, 4_000, microfonoAbierto = true))
        assertEquals(silencio, ErroresEscucha.clasificar(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, 5_000, microfonoAbierto = true))
    }

    @Test
    fun sinCoincidenciaAlInstante_sinMicrofono_esArranqueFalso() {
        assertEquals(
            ResultadoEscucha.Fallo(SpeechRecognizer.ERROR_NO_MATCH),
            ErroresEscucha.clasificar(SpeechRecognizer.ERROR_NO_MATCH, 80, microfonoAbierto = false)
        )
    }

    @Test
    fun sinCoincidenciaRapida_peroConMicrofonoAbierto_esSilencio() {
        assertEquals(silencio, ErroresEscucha.clasificar(SpeechRecognizer.ERROR_NO_MATCH, 80, microfonoAbierto = true))
    }

    @Test
    fun sinCoincidenciaTardia_sinMicrofono_esSilencio() {
        assertEquals(
            silencio,
            ErroresEscucha.clasificar(SpeechRecognizer.ERROR_NO_MATCH, ErroresEscucha.ARRANQUE_FALSO_MS, microfonoAbierto = false)
        )
    }

    @Test
    fun sinPermiso() {
        assertEquals(
            ResultadoEscucha.SinPermiso,
            ErroresEscucha.clasificar(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, 10, microfonoAbierto = false)
        )
    }

    @Test
    fun ocupadoRedYCliente_sonFallo() {
        listOf(
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_AUDIO
        ).forEach { e ->
            assertEquals(ResultadoEscucha.Fallo(e), ErroresEscucha.clasificar(e, 2_000, microfonoAbierto = true))
        }
    }

    @Test
    fun plazos_coherentes() {
        assert(ErroresEscucha.ARRANQUE_FALSO_MS < ErroresEscucha.SIN_ARRANQUE_MS)
        assert(ErroresEscucha.SIN_ARRANQUE_MS < ErroresEscucha.SESION_MAXIMA_MS)
    }
}
