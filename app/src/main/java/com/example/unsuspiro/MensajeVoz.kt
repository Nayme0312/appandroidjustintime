package com.example.unsuspiro

/**
 * Cómo se dirige la voz al usuario. La app no sabe el género, así que lo elige él en Ajustes.
 * Los nombres (SENOR, SENORA, NOMBRE) se guardan en DataStore: no cambiarlos.
 *
 * @param etiqueta forma hablada en español ("Señora María").
 * @param etiquetaIngles forma hablada en inglés ("Mrs. María").
 * @param etiquetaPortugues forma hablada en portugués de Brasil ("Senhora María").
 */
enum class Tratamiento(val etiqueta: String, val etiquetaIngles: String, val etiquetaPortugues: String) {
    SENOR("Señor", "Mr.", "Senhor"),
    SENORA("Señora", "Mrs.", "Senhora"),
    NOMBRE("Solo el nombre", "Just the name", "Só o nome");

    /** Forma hablada según el idioma de la voz. */
    fun etiquetaHablada(ingles: Boolean): String = etiquetaHablada(Lengua.de(ingles))

    fun etiquetaHablada(lengua: Lengua): String = when (lengua) {
        Lengua.ES -> etiqueta
        Lengua.EN -> etiquetaIngles
        Lengua.PT -> etiquetaPortugues
    }

    companion object {
        fun desde(valor: String?): Tratamiento = entries.firstOrNull { it.name == valor } ?: NOMBRE
    }
}

/** Nombres usados cuando no hay un nombre real (ver LoginScreen). */
private val NOMBRES_GENERICOS = setOf("campeón", "campeon")

/**
 * Textos que lee el asistente de voz, en español (por defecto), inglés o portugués de Brasil
 * (desde Android se pasa `Idioma.lengua()`). Las versiones con `ingles: Boolean` siguen para
 * el código antiguo. Funciones puras: se prueban en MensajeVozTest y PortuguesFormatoTest.
 */
object MensajeVoz {

    private val HORAS = listOf(
        "doce", "una", "dos", "tres", "cuatro", "cinco",
        "seis", "siete", "ocho", "nueve", "diez", "once"
    )

    private val HORAS_EN = listOf(
        "twelve", "one", "two", "three", "four", "five",
        "six", "seven", "eight", "nine", "ten", "eleven"
    )

    /** Las horas en portugués son femeninas: "uma", "duas". */
    private val HORAS_PT = listOf(
        "doze", "uma", "duas", "três", "quatro", "cinco",
        "seis", "sete", "oito", "nove", "dez", "onze"
    )

    private val UNIDADES_EN = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
        "seventeen", "eighteen", "nineteen"
    )
    private val DECENAS_EN = listOf("", "", "twenty", "thirty", "forty", "fifty")

    /** Solo el primer nombre ("María Pérez Gómez" → "María"); null si no hay nombre real. */
    fun primerNombre(nombre: String?): String? =
        nombre?.trim()?.split(Regex("\\s+"))?.firstOrNull()
            ?.takeIf { it.isNotBlank() && it.lowercase() !in NOMBRES_GENERICOS }

    /** "A, B y C" / "A, B and C" / "A, B e C". */
    private fun enumerar(nombres: List<String>, lengua: Lengua): String {
        if (nombres.size == 1) return nombres.first()
        val y = when (lengua) {
            Lengua.ES -> " y "
            Lengua.EN -> " and "
            Lengua.PT -> " e "
        }
        return nombres.dropLast(1).joinToString(", ") + y + nombres.last()
    }

    /**
     * Lo que dice la alarma, una sola vez: "Es la hora de tomar su Losartán".
     * Varias a la misma hora: "Es la hora de tomar su Losartán, Metformina y Aspirina".
     * En inglés: "It's time to take your Losartan, Metformin and Aspirin."
     * En portugués: "Está na hora de tomar Losartana, Metformina e Aspirina." (sin "o seu /
     * a sua": no sabemos el género de cada medicina).
     */
    fun mensajeAlarma(medicamentos: List<String>, ingles: Boolean = false): String =
        mensajeAlarma(medicamentos, Lengua.de(ingles))

    fun mensajeAlarma(medicamentos: List<String>, lengua: Lengua): String {
        val nombres = medicamentos.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        // Sin nombres en portugués: "o seu remédio".
        if (nombres.isEmpty() && lengua == Lengua.PT) return "Está na hora de tomar o seu remédio."
        val lista = enumerar(nombres.ifEmpty { listOf(if (lengua.ingles) "medicine" else "medicina") }, lengua)
        return when (lengua) {
            Lengua.EN -> "It's time to take your $lista."
            Lengua.PT -> "Está na hora de tomar $lista."
            Lengua.ES -> "Es la hora de tomar su $lista."
        }
    }

    /**
     * "Señora María, es hora de tomar su Losartán. Son las ocho y media de la mañana."
     * Sin nombre: "Hola, es hora de tomar su Losartán. …"
     * En inglés: "Mrs. María, it's time to take your Losartan. It's eight thirty in the morning."
     * En portugués: "Senhora María, está na hora de tomar Losartana. São oito e meia da manhã."
     */
    fun mensajeToma(
        nombreUsuario: String?,
        tratamiento: Tratamiento,
        medicamento: String,
        minutoDelDia: Int,
        ingles: Boolean = false
    ): String = mensajeToma(nombreUsuario, tratamiento, medicamento, minutoDelDia, Lengua.de(ingles))

    fun mensajeToma(
        nombreUsuario: String?,
        tratamiento: Tratamiento,
        medicamento: String,
        minutoDelDia: Int,
        lengua: Lengua
    ): String {
        val nombre = primerNombre(nombreUsuario)
        val hola = when (lengua) {
            Lengua.ES -> "Hola"
            Lengua.EN -> "Hello"
            Lengua.PT -> "Olá"
        }
        val saludo = when {
            nombre == null -> hola
            tratamiento == Tratamiento.NOMBRE -> "$hola $nombre"
            else -> "${tratamiento.etiquetaHablada(lengua)} $nombre"
        }
        val med = medicamento.trim()
        val hora = fraseHora(minutoDelDia, lengua)
        return when (lengua) {
            Lengua.EN -> "$saludo, it's time to take your $med. $hora."
            Lengua.PT -> "$saludo, está na hora de tomar $med. $hora."
            Lengua.ES -> "$saludo, es hora de tomar su $med. $hora."
        }
    }

    /**
     * La hora como se dice en voz alta: "Son las ocho y media de la mañana",
     * "Es la una en punto de la tarde". Las horas van en palabras porque algunos
     * motores leen "la 1" como "la uno". En inglés: "It's eight thirty in the morning".
     * En portugués: "São oito e meia da manhã", "É uma hora da tarde", "É meio-dia".
     */
    fun fraseHora(minutoDelDia: Int, ingles: Boolean = false): String = fraseHora(minutoDelDia, Lengua.de(ingles))

    fun fraseHora(minutoDelDia: Int, lengua: Lengua): String {
        val h12 = (minutoDelDia.mod(Medicamento.MINUTOS_DIA) / 60) % 12
        val inicio = when (lengua) {
            Lengua.EN -> "It's"
            Lengua.ES -> if (h12 == 1) "Es" else "Son"
            // "É uma…", "É meio-dia", "É meia-noite"; el resto en plural: "São duas…".
            Lengua.PT -> if (h12 == 1 || h12 == 0) "É" else "São"
        }
        return "$inicio ${horaHablada(minutoDelDia, lengua)}"
    }

    /**
     * "las ocho y media de la mañana", "la una en punto de la tarde".
     * En inglés: "eight thirty in the morning", "one o'clock in the afternoon", "twelve noon".
     * En portugués: "oito e meia da manhã", "uma hora da tarde", "meio-dia e quinze".
     */
    fun horaHablada(minutoDelDia: Int, ingles: Boolean = false): String = horaHablada(minutoDelDia, Lengua.de(ingles))

    fun horaHablada(minutoDelDia: Int, lengua: Lengua): String = when (lengua) {
        Lengua.EN -> horaHabladaIngles(minutoDelDia)
        Lengua.PT -> horaHabladaPortugues(minutoDelDia)
        Lengua.ES -> horaHabladaEspanol(minutoDelDia)
    }

    private fun horaHabladaEspanol(minutoDelDia: Int): String {
        val m = minutoDelDia.mod(Medicamento.MINUTOS_DIA)
        val h24 = m / 60
        val min = m % 60
        val h12 = h24 % 12
        val articulo = if (h12 == 1) "la" else "las"
        val minutos = when (min) {
            0 -> "en punto"
            15 -> "y cuarto"
            30 -> "y media"
            else -> "y $min"
        }
        val parte = when (h24) {
            0 -> "de la noche"
            in 1..5 -> "de la madrugada"
            in 6..11 -> "de la mañana"
            12 -> "del mediodía"
            in 13..18 -> "de la tarde"
            else -> "de la noche"
        }
        return "$articulo ${HORAS[h12]} $minutos $parte"
    }

    /**
     * Lee en palabras la hora tal como la muestra una tarjeta ([Agenda.formatearHora]):
     * "1:24 PM" → "la una y 24 de la tarde" (inglés: "one twenty four in the afternoon";
     * portugués: "uma e 24 da tarde").
     * Hora y minutos salen del texto mismo, sin recalcular nada. Si el texto no tiene ese
     * formato, se devuelve tal cual (mejor decirlo así que callar o decir otra hora).
     */
    fun horaHabladaDesdeTexto(texto: String, ingles: Boolean = false): String =
        horaHabladaDesdeTexto(texto, Lengua.de(ingles))

    fun horaHabladaDesdeTexto(texto: String, lengua: Lengua): String {
        val m = Regex("""^\s*(\d{1,2}):(\d{2})\s*([AaPp])\.?\s*[Mm]\.?\s*$""").find(texto) ?: return texto
        val h12 = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h12 !in 1..12 || min !in 0..59) return texto
        val pm = m.groupValues[3].equals("p", ignoreCase = true)
        val h24 = (h12 % 12) + if (pm) 12 else 0
        return horaHablada(h24 * 60 + min, lengua)
    }

    /**
     * Portugués de Brasil: "oito horas da manhã", "três e quinze da tarde", "uma e meia da
     * madrugada". A las 12 se dice "meio-dia" / "meia-noite" ("meio-dia e meia"), sin parte del día.
     */
    private fun horaHabladaPortugues(minutoDelDia: Int): String {
        val m = minutoDelDia.mod(Medicamento.MINUTOS_DIA)
        val h24 = m / 60
        val min = m % 60
        val minutos = when (min) {
            0 -> ""
            15 -> " e quinze"
            30 -> " e meia"
            else -> " e $min"
        }
        if (h24 == 12) return "meio-dia$minutos"
        if (h24 == 0) return "meia-noite$minutos"
        val h12 = h24 % 12
        // En punto: "uma hora", "oito horas" (más natural que "em ponto").
        val hora = if (min == 0) "${HORAS_PT[h12]} ${if (h12 == 1) "hora" else "horas"}" else HORAS_PT[h12] + minutos
        val parte = when (h24) {
            in 1..5 -> "da madrugada"
            in 6..11 -> "da manhã"
            in 13..18 -> "da tarde"
            else -> "da noite"
        }
        return "$hora $parte"
    }

    private fun horaHabladaIngles(minutoDelDia: Int): String {
        val m = minutoDelDia.mod(Medicamento.MINUTOS_DIA)
        val h24 = m / 60
        val min = m % 60
        if (min == 0 && h24 == 12) return "twelve noon"
        if (min == 0 && h24 == 0) return "twelve midnight"
        val hora = HORAS_EN[h24 % 12]
        val minutos = when {
            min == 0 -> "o'clock"
            min < 10 -> "oh ${UNIDADES_EN[min]}"
            else -> minutosIngles(min)
        }
        val parte = when (h24) {
            0 -> "at night"
            in 1..11 -> "in the morning"
            in 12..17 -> "in the afternoon"
            in 18..20 -> "in the evening"
            else -> "at night"
        }
        return "$hora $minutos $parte"
    }

    /** 10..59 en palabras: "fifteen", "thirty", "forty five". */
    private fun minutosIngles(min: Int): String =
        if (min < 20) UNIDADES_EN[min]
        else DECENAS_EN[min / 10] + if (min % 10 != 0) " ${UNIDADES_EN[min % 10]}" else ""
}
