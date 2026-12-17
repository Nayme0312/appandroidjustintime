package com.example.unsuspiro

import java.util.Locale

/**
 * Idioma en que la app habla, escucha y escribe fechas.
 *
 * - [ES] español (idioma base: también para cualquier idioma no soportado).
 * - [EN] inglés.
 * - [PT] portugués de Brasil.
 *
 * Las funciones antiguas que reciben `ingles: Boolean` siguen existiendo y equivalen a
 * [EN] / [ES]; las nuevas reciben una [Lengua].
 */
enum class Lengua {
    ES, EN, PT;

    val ingles: Boolean get() = this == EN
    val portugues: Boolean get() = this == PT

    companion object {
        /** Para las funciones antiguas con `ingles: Boolean`. */
        fun de(ingles: Boolean): Lengua = if (ingles) EN else ES
    }
}

/**
 * Idioma de la app según el idioma del sistema del teléfono (Locale).
 *
 * - Inglés si el teléfono está en inglés, portugués si está en portugués; en cualquier
 *   otro caso, español (idioma base).
 * - Lo usan el asistente de voz (reconocimiento y TextToSpeech), los textos hablados y
 *   las fechas.
 * - Los textos de pantalla salen de res/values/strings.xml (español),
 *   res/values-en/strings.xml (inglés) y res/values-pt-rBR/strings.xml (portugués de
 *   Brasil): Android elige el archivo solo.
 *
 * Se lee en cada llamada (no se guarda) para respetar un cambio de idioma del sistema
 * sin reiniciar la app.
 */
object Idioma {

    /** Lengua del teléfono: ES, EN o PT. */
    fun lengua(locale: Locale = Locale.getDefault()): Lengua = when (locale.language) {
        "en" -> Lengua.EN
        "pt" -> Lengua.PT
        else -> Lengua.ES
    }

    /** true si el teléfono está en inglés. */
    fun esIngles(locale: Locale = Locale.getDefault()): Boolean = locale.language == "en"

    /** true si el teléfono está en portugués. */
    fun esPortugues(locale: Locale = Locale.getDefault()): Boolean = locale.language == "pt"

    /** Etiqueta BCP-47 para el reconocedor de voz ("en-US", "es-CO", "pt-BR"…). */
    fun etiquetaReconocimiento(locale: Locale = Locale.getDefault()): String = when {
        locale.language == "en" -> locale.toLanguageTag().takeIf { it.contains('-') } ?: "en-US"
        locale.language == "es" -> locale.toLanguageTag().takeIf { it.contains('-') } ?: "es-CO"
        // Portugués: se escucha en el de Brasil aunque el teléfono diga solo "pt" o "pt-PT".
        locale.language == "pt" -> "pt-BR"
        else -> "es-CO"
    }

    /** Voces de TextToSpeech a probar en orden: primero la del teléfono, luego variantes. */
    fun candidatosVoz(locale: Locale = Locale.getDefault()): List<Locale> = when (lengua(locale)) {
        Lengua.EN -> listOfNotNull(
            locale.takeIf { it.country.isNotEmpty() },
            Locale.forLanguageTag("en-US"),
            Locale.forLanguageTag("en-GB"),
            Locale.forLanguageTag("en")
        )
        Lengua.PT -> listOf(
            Locale.forLanguageTag("pt-BR"),
            Locale.forLanguageTag("pt")
        )
        Lengua.ES -> listOfNotNull(
            locale.takeIf { it.language == "es" },
            Locale.forLanguageTag("es-CO"),
            Locale.forLanguageTag("es-US"),
            Locale.forLanguageTag("es-MX"),
            Locale.forLanguageTag("es-ES"),
            Locale.forLanguageTag("es")
        )
    }
}
