package com.example.unsuspiro

import java.text.Normalizer
import java.util.Locale

/** Qué quiso decir la persona cuando suena la alarma. */
enum class IntencionAlarma { CONFIRMAR, POSPONER, NINGUNA }

/**
 * Decide si lo que dijo la persona confirma que ya tomó la medicina o pide unos minutos.
 * No exige una frase exacta: basta con que aparezca una palabra clave en cualquier parte.
 * Entiende español e inglés a la vez ("ya me la tomé", "I took it"): las palabras de un
 * idioma no chocan con las del otro, así no depende del idioma del teléfono.
 * Posponer siempre gana a confirmar: ante la duda no se registra una dosis no tomada.
 */
object RespuestaVoz {

    /** Palabras sueltas que confirman. Sin tildes ("tomé" → "tome"). */
    private val PALABRAS_SI = setOf(
        "si", "ya", "listo", "lista", "listos", "listas",
        "tomada", "tomado", "tomadas", "tomados", "tome",
        "ok", "okay", "okey", "oki", "vale", "dale", "claro", "hecho", "confirmo", "confirmado",
        // Inglés
        "yes", "yeah", "yep", "yup", "done", "took", "taken", "sure", "alright", "finished",
        "ready", "confirm", "confirmed",
        // Portugués (no "pronto": en español es "dentro de poco")
        "sim", "tomei", "feito", "certo", "beleza"
    )

    /** Frases que confirman aunque no lleven ninguna de las palabras anteriores. */
    private val FRASES_SI = listOf(
        "me la tome", "la tome", "me lo tome", "lo tome", "ya la tome", "ya me la tome", "ya esta", "ya quedo",
        "lo hice", "la hice", "lo hize", "la hize", "lo realice", "la realice",
        "all set", "got it", "i did",
        "ja tomei", "eu tomei", "ta tomado", "esta tomado", "ja foi", "tudo certo", "ja fiz", "eu fiz"
    )

    /** Palabras sueltas que piden esperar. */
    private val PALABRAS_POSPONER = setOf("espera", "espere", "wait", "coming", "aguarda", "aguarde")

    /**
     * Frases que piden esperar. Van aparte de las palabras porque son lo bastante específicas
     * para aceptarlas también mientras habla la voz de la app.
     */
    private val FRASES_POSPONER = listOf(
        "ya voy", "ya casi", "ya vengo", "ahi voy", "en un momento", "un momento", "un segundo",
        "la voy a tomar", "lo voy a tomar",
        // Inglés
        "on my way", "one moment", "a moment", "one second", "just a second", "one sec", "just a sec", "hold on",
        // Portugués
        "ja vou", "ja estou indo", "estou indo", "to indo", "um momento", "um segundo", "vou tomar"
    )

    /**
     * Si aparece alguna de estas, NO se confirma: "todavía no", "ya no", "no me la he
     * tomado"… Con "ya" y "sí" como palabras válidas, esto evita apagar la alarma por error.
     */
    private val PALABRAS_NO = setOf(
        "no", "todavia", "aun", "nunca", "despues", "luego", "espera", "espere", "falta",
        // Inglés ("haven't" queda como "havent" al normalizar)
        "not", "nope", "never", "later", "wait", "dont", "didnt", "havent", "hasnt", "isnt",
        "cant", "wont", "yet", "soon", "hold",
        // Portugués ("não" queda "nao")
        "nao", "ainda", "depois"
    )

    /**
     * Minúsculas, sin tildes ni signos: "¡Ya me la tomé!" → "ya me la tome".
     * Las negaciones en inglés quedan en una palabra: "haven't" → "havent".
     */
    fun normalizar(texto: String): String =
        Normalizer.normalize(texto.lowercase(Locale.ROOT).replace(Regex("n['’]t\\b"), "nt"), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9ñ ]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun contieneFrase(t: String, frases: List<String>): Boolean = frases.any { " $t ".contains(" $it ") }

    /** "Ya voy", "un momento", "wait", "já vou"…: pide esperar, no confirma la toma. */
    fun esPosponer(texto: String): Boolean {
        val t = normalizar(texto)
        if (t.isEmpty()) return false
        return t.split(' ').any { it in PALABRAS_POSPONER } || contieneFrase(t, FRASES_POSPONER)
    }

    /** Qué pidió la persona según todas las alternativas del reconocedor. */
    fun intencion(alternativas: List<String>): IntencionAlarma = when {
        alternativas.any(::esPosponer) -> IntencionAlarma.POSPONER
        alternativas.any(::esConfirmacion) -> IntencionAlarma.CONFIRMAR
        else -> IntencionAlarma.NINGUNA
    }

    /**
     * Mientras habla la app solo valen frases específicas: el micrófono capta mucho ruido y
     * una palabra suelta podría apagar o posponer la alarma por error.
     */
    fun intencionDuranteVoz(alternativas: List<String>): IntencionAlarma = when {
        alternativas.any { contieneFrase(normalizar(it), FRASES_POSPONER) } -> IntencionAlarma.POSPONER
        alternativas.any(::esFraseClave) -> IntencionAlarma.CONFIRMAR
        else -> IntencionAlarma.NINGUNA
    }

    fun decideDuranteVoz(alternativas: List<String>): Boolean =
        intencionDuranteVoz(alternativas) != IntencionAlarma.NINGUNA

    /**
     * ¿Un resultado PARCIAL ya basta para actuar? Un "ya" suelto no: puede estar empezando
     * "ya voy" o "ya no". Esas palabras cortas se deciden con el resultado final.
     */
    fun decideConParcial(alternativas: List<String>): Boolean =
        alternativas.any { esPosponer(it) || esFraseClave(it) }

    fun esConfirmacion(texto: String): Boolean {
        val t = normalizar(texto)
        if (t.isEmpty()) return false
        if (esPosponer(t)) return false
        val palabras = t.split(' ').toSet()
        if (palabras.any { it in PALABRAS_NO }) return false
        return palabras.any { it in PALABRAS_SI } || FRASES_SI.any { " $t ".contains(" $it ") }
    }

    /** Alguna de las alternativas que devolvió el reconocedor confirma. */
    fun algunaConfirma(alternativas: List<String>): Boolean = alternativas.any(::esConfirmacion)

    /**
     * Frase clave estricta: "ya me la tomé" o "me la tomé" (también "me lo tomé").
     * En inglés: "I took it", "I've taken it", "I already took my pill"…
     */
    private val FRASES_CLAVE = listOf(
        "me la tome", "me lo tome", "lo hice", "la hice", "lo hize", "la hize", "lo realice", "la realice",
        "did it", "done it", "ja fiz", "eu fiz",
        "took it", "taken it", "took my", "taken my", "took them", "taken them", "took the", "taken the",
        // Portugués: "já tomei", "eu tomei", "tomei o remédio"…
        "ja tomei", "eu tomei", "tomei o", "tomei a", "tomei os", "tomei as",
        "tomei meu", "tomei minha", "tomei meus", "tomei minhas"
    )

    /**
     * Frase clave para interrumpir a la voz de la app mientras habla. Es más estricta que
     * [esConfirmacion]: con la voz sonando el micrófono capta mucho ruido, y palabras
     * sueltas como "ya" o "sí" apagarían la alarma por error.
     */
    fun esFraseClave(texto: String): Boolean {
        val t = normalizar(texto)
        if (t.isEmpty()) return false
        if (esPosponer(t)) return false
        if (t.split(' ').any { it in PALABRAS_NO }) return false
        return FRASES_CLAVE.any { " $t ".contains(" $it ") }
    }

    fun algunaEsFraseClave(alternativas: List<String>): Boolean = alternativas.any(::esFraseClave)
}
