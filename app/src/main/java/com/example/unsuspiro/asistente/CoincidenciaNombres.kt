package com.example.unsuspiro.asistente

/**
 * Busca lo que la persona nombró ("el losartan", "la pastilla de la presión") entre los
 * elementos reales, sin importar tildes ni mayúsculas y tolerando errores pequeños del
 * reconocedor de voz ("acetaminofen", "metformin"). Nunca inventa: si nada se parece, dice
 * que no lo encontró; si varios se parecen igual, devuelve todos para preguntar cuál.
 */
object CoincidenciaNombres {

    sealed interface Resultado<out T> {
        data class Unico<T>(val elemento: T) : Resultado<T>
        data class Varios<T>(val opciones: List<T>) : Resultado<T>
        data object Ninguno : Resultado<Nothing>
    }

    /** Palabras que no distinguen un medicamento de otro. */
    private val VACIAS = setOf(
        "el", "la", "los", "las", "de", "del", "mi", "mis", "un", "una", "para", "que", "con", "y", "a", "al",
        "pastilla", "pastillas", "medicamento", "medicamentos", "medicina", "medicinas", "remedio", "tableta",
        "tabletas", "capsula", "capsulas", "pildora", "toma", "dosis"
    )

    /** Letras y números pegados se separan: "omega3" = "omega 3", "b12" = "b 12". */
    private val LETRA_NUMERO = Regex("(?<=[a-z])(?=\\d)|(?<=\\d)(?=[a-z])")

    private fun palabras(texto: String): List<String> =
        LanguageProcessor.sinTildes(texto).replace(Regex("[^a-z0-9 ]"), " ").replace(LETRA_NUMERO, " ").split(" ")
            .filter { it.isNotBlank() && it !in VACIAS }

    private fun numeros(p: List<String>) = p.filter { w -> w.all { it.isDigit() } }.toSet()

    /** Puntaje: 100 igual, 80 contiene todas las palabras dichas, 60 alguna palabra casi igual, 0 nada. */
    fun puntaje(dicho: String, nombre: String): Int {
        val d = palabras(dicho)
        val n = palabras(nombre)
        if (d.isEmpty() || n.isEmpty()) return 0
        if (d == n) return 100
        // "Omega 3" no es "Omega 6": si se dijo un número y el guardado (nombre y dosis) lleva otros
        // números, son productos o dosis distintos. "Omega 3" sí es "Omega 3 1000 mg".
        val nd = numeros(d)
        val nn = numeros(n)
        if (nd.isNotEmpty() && nn.isNotEmpty() && !nn.containsAll(nd)) return 0
        if (d.all { it in n }) return 80
        val parecida = d.any { a ->
            a.length >= 4 && n.any { b -> b.length >= 4 && distancia(a, b) <= if (minOf(a.length, b.length) <= 5) 1 else 2 }
        }
        if (parecida) return 60
        // "losartan" dicho y "losartan potasico" guardado: la primera palabra basta.
        if (d.any { it.length >= 4 && n.first().startsWith(it) }) return 60
        return 0
    }

    fun <T> buscar(dicho: String, candidatos: List<T>, nombre: (T) -> String): Resultado<T> {
        val puntuados = candidatos.map { it to puntaje(dicho, nombre(it)) }.filter { it.second > 0 }
        val mejor = puntuados.maxOfOrNull { it.second } ?: return Resultado.Ninguno
        val ganadores = puntuados.filter { it.second == mejor }.map { it.first }
        return if (ganadores.size == 1) Resultado.Unico(ganadores[0]) else Resultado.Varios(ganadores)
    }

    /** Distancia de edición (Levenshtein). */
    internal fun distancia(a: String, b: String): Int {
        var previa = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val actual = IntArray(b.length + 1)
            actual[0] = i
            for (j in 1..b.length) {
                val costo = if (a[i - 1] == b[j - 1]) 0 else 1
                actual[j] = minOf(actual[j - 1] + 1, previa[j] + 1, previa[j - 1] + costo)
            }
            previa = actual
        }
        return previa[b.length]
    }
}
