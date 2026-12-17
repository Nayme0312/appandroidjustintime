package com.example.unsuspiro

/**
 * Prepara las respuestas del asistente para leerlas en voz alta (funciones puras:
 * TextoHabladoTest). La pantalla muestra el texto tal cual.
 */
object TextoHablado {
    private val comillas = Regex("[«»“”\"]")
    private val espacios = Regex("\\s+")

    /** Sin comillas: algunas voces las leen ("comillas pagar la luz"). */
    fun paraVoz(texto: String): String = espacios.replace(comillas.replace(texto, ""), " ").trim()

    private val frase = Regex("(?<=[.!?…])\\s+")

    /**
     * Parte [texto] en trozos de como mucho [maximo] caracteres, por frases (TextToSpeech
     * rechaza textos más largos que getMaxSpeechInputLength). Una frase más larga que el
     * máximo se corta por espacios.
     */
    fun trozos(texto: String, maximo: Int): List<String> {
        require(maximo > 0)
        val resultado = mutableListOf<String>()
        val actual = StringBuilder()
        fun cerrar() {
            if (actual.isNotBlank()) resultado += actual.toString().trim()
            actual.clear()
        }
        for (f in frase.split(texto.trim()).filter { it.isNotBlank() }) {
            var resto = f
            while (resto.length > maximo) {
                cerrar()
                val corte = resto.lastIndexOf(' ', maximo).takeIf { it > 0 } ?: maximo
                resultado += resto.substring(0, corte).trim()
                resto = resto.substring(corte).trim()
            }
            if (actual.isNotEmpty() && actual.length + 1 + resto.length > maximo) cerrar()
            if (actual.isNotEmpty()) actual.append(' ')
            actual.append(resto)
        }
        cerrar()
        return resultado.filter { it.isNotEmpty() }
    }
}
