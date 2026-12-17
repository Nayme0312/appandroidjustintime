package com.example.unsuspiro

import java.text.Normalizer
import java.util.Calendar

/**
 * Frases HABLADAS de los recordatorios (lo que dice la voz al sonar y el aviso previo de las
 * reuniones). Todo local y en funciones puras: FraseRecordatorioTest.
 *
 * - Al sonar: "Son las ocho y 50 de la noche, tienes reunión de ecommerce" / "Son las doce en
 *   punto del mediodía, tienes que ir por los zapatos".
 * - Aviso previo (solo reuniones, 2 minutos antes): "En dos minutos, a las ocho y 50 de la noche,
 *   tienes reunión de ecommerce".
 *
 * La hora va EN PALABRAS y con su franja (madrugada/mañana/mediodía/tarde/noche), con el mismo
 * formateador de los avisos de medicinas ([MensajeVoz.fraseHora]). Nunca se le pasa al motor de
 * voz un "8:47" suelto: sin AM/PM, algunos motores lo leen como "8:47 de la mañana".
 *
 * El motivo se dice en segunda persona ("mi tío" → "tu tío"): [segundaPersona], que también usan
 * la notificación ([RecordatoriosCita.frase]) y la pantalla del aviso.
 */
object FraseRecordatorio {

    /** Antelación del aviso previo de voz de las reuniones. */
    const val AVISO_PREVIO_MS = 2 * 60_000L

    /**
     * Mientras el aviso está "a tiempo" (incluye las repeticiones de hasta 10 minutos de la
     * pantalla del recordatorio) se dice la hora PROGRAMADA; si Android lo entregó más tarde
     * (celular apagado), la hora real, para no decir una hora que ya pasó.
     */
    private const val MARGEN_HORA_PROGRAMADA_MS = 10 * 60_000L

    // ---- Hora ----------------------------------------------------------------------------

    /** Minuto del día (0..1439, 24 h) de [instanteMs] en la zona horaria del teléfono. */
    fun minutoDelDia(instanteMs: Long): Int =
        Calendar.getInstance().apply { timeInMillis = instanteMs }.let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    /** Qué hora decir: la programada si el aviso va a tiempo; si no, la actual. */
    internal fun minutoAnunciado(instanteMs: Long?, ahoraMs: Long): Int {
        val programada = instanteMs?.takeIf { it > 0L && ahoraMs - it in -AVISO_PREVIO_MS until MARGEN_HORA_PROGRAMADA_MS }
        return minutoDelDia(programada ?: ahoraMs)
    }

    /** "a las ocho y 50 de la noche" / "at eight fifty in the evening" / "às oito e 50 da noite". */
    internal fun aLaHora(minutoDelDia: Int, lengua: Lengua): String {
        val hora = MensajeVoz.horaHablada(minutoDelDia, lengua)
        return when (lengua) {
            Lengua.ES -> "a $hora" // horaHablada ya trae "la"/"las"
            Lengua.EN -> "at $hora"
            Lengua.PT -> when {
                hora.startsWith("meio-dia") -> "ao $hora"
                hora.startsWith("meia-noite") || hora.startsWith("uma") -> "à $hora"
                else -> "às $hora"
            }
        }
    }

    // ---- Frases ---------------------------------------------------------------------------

    /**
     * Lo que dice la voz cuando suena el recordatorio programado para [instanteMs] (null si no
     * se conoce: se usa la hora actual).
     */
    fun alSonar(motivo: String, instanteMs: Long?, ahoraMs: Long, lengua: Lengua, nombre: String? = null): String =
        conNombre(nombre, alSonarEnMinuto(motivo, minutoAnunciado(instanteMs, ahoraMs), lengua))

    /**
     * "Carlos, son las ocho de la noche, tienes reunión". Sin nombre real (null, vacío o el
     * genérico "Campeón") la frase queda tal cual: "Son las ocho de la noche, tienes reunión".
     */
    internal fun conNombre(nombre: String?, frase: String): String {
        val n = MensajeVoz.primerNombre(nombre) ?: return frase
        return "$n, ${frase.replaceFirstChar { it.lowercase() }}"
    }

    internal fun alSonarEnMinuto(motivo: String, minutoDelDia: Int, lengua: Lengua): String {
        // "Son las ocho y 50 de la noche" / "It's eight fifty in the evening" / "São oito e 50 da noite"
        val hora = MensajeVoz.fraseHora(minutoDelDia, lengua)
        val m = paraVoz(motivo, lengua)
        val accion = esAccion(m, lengua)
        return when (lengua) {
            Lengua.ES -> if (accion) "$hora, tienes que $m" else "$hora, tienes $m"
            Lengua.EN -> if (accion) "$hora, time to ${sinTo(m)}" else "$hora, time for your ${sinArticulo(m)}"
            Lengua.PT -> if (accion) "$hora, você precisa $m" else "$hora, você tem $m"
        }
    }

    /**
     * Aviso previo de una reunión programada para [instanteMs] (solo voz), con la hora exacta de
     * la reunión. Si Android lo entregó algo tarde y falta un minuto o menos, dice "en un minuto".
     */
    fun previo(motivo: String, instanteMs: Long, ahoraMs: Long, lengua: Lengua, nombre: String? = null): String =
        conNombre(nombre, previoEnMinuto(motivo, minutoDelDia(instanteMs), instanteMs - ahoraMs, lengua))

    internal fun previoEnMinuto(motivo: String, minutoDelDia: Int, restanteMs: Long, lengua: Lengua): String {
        val m = paraVoz(motivo, lengua)
        val unMinuto = restanteMs <= 60_000L
        val accion = esAccion(m, lengua)
        val aLas = aLaHora(minutoDelDia, lengua)
        return when (lengua) {
            Lengua.ES -> {
                val cuando = if (unMinuto) "En un minuto" else "En dos minutos"
                if (accion) "$cuando, $aLas, tienes que $m" else "$cuando, $aLas, tienes $m"
            }
            Lengua.EN -> {
                val cuando = if (unMinuto) "one minute" else "two minutes"
                if (accion) "In $cuando, $aLas, it's time to ${sinTo(m)}" else "Your ${sinArticulo(m)} starts in $cuando, $aLas"
            }
            Lengua.PT -> {
                val cuando = if (unMinuto) "Em um minuto" else "Em dois minutos"
                if (accion) "$cuando, $aLas, você precisa $m" else "$cuando, $aLas, você tem $m"
            }
        }
    }

    // ---- Primera → segunda persona ----------------------------------------------------------

    /**
     * El motivo dirigido al usuario: "llamar a mi tío" → "llamar a tu tío", "tomarme la pastilla"
     * → "tomarte la pastilla". Solo para decirlo o mostrarlo al sonar: lo guardado no cambia.
     * "call my uncle" → "call your uncle"; "ligar para meu tio" → "ligar para seu tio".
     */
    fun segundaPersona(motivo: String, lengua: Lengua): String = when (lengua) {
        Lengua.ES -> segundaPersonaEspanol(motivo)
        Lengua.EN -> segundaPersonaIngles(motivo)
        Lengua.PT -> segundaPersonaPortugues(motivo)
    }

    private fun segundaPersonaEspanol(motivo: String): String {
        var t = MI_SIN_TILDE.replace(motivo) { "ti" }
        t = MIO.replace(t) { conMayusculaDe(it.value, "tuy" + it.value.drop(2)) }
        return PALABRA.replace(t) { m ->
            val p = m.value.lowercase()
            val nueva = A_SEGUNDA[p] ?: INFINITIVO_ME.matchEntire(p)?.takeIf { p !in NO_INFINITIVO_ME }
                ?.let { it.groupValues[1] + "te" + it.groupValues[2] }
            if (nueva == null) m.value else conMayusculaDe(m.value, nueva)
        }
    }

    private fun segundaPersonaIngles(motivo: String): String {
        val t = YO_EN.replace(motivo) { m ->
            val nueva = when (m.groupValues[1].lowercase().replace('’', '\'')) {
                " am" -> "you are"
                "'m" -> "you're"
                " was" -> "you were"
                else -> "you" + m.groupValues[1]
            }
            // "I" siempre va en mayúscula: solo se conserva al principio del texto.
            if (m.range.first == 0) conMayusculaDe(m.value, nueva) else nueva
        }
        return cambiarPalabras(MINE_EN.replace(t, "yours"), A_SEGUNDA_EN)
    }

    private fun segundaPersonaPortugues(motivo: String): String {
        // Al principio lo hace el propio usuario: "me encontrar com Ana" / "vestir-me" → "-se".
        var t = ME_INICIAL_PT.replace(motivo) { conMayusculaDe(it.value, it.groupValues[1] + "-se") }
        t = INFINITIVO_ME_PT.replace(t, "$1-se")
        // En el resto lo hace otra persona: "pedir para Ana ligar-me" → "ligar-te".
        t = GUION_ME_PT.replace(t, "-te")
        return cambiarPalabras(t, A_SEGUNDA_PT)
    }

    /** Cambia solo palabras completas; no toca "my" o "me" dentro de otra palabra, un correo o una web. */
    private fun cambiarPalabras(texto: String, cambios: Map<String, String>) = PALABRA_SUELTA.replace(texto) { m ->
        cambios[m.value.lowercase()]?.let { conMayusculaDe(m.value, it) } ?: m.value
    }

    private fun conMayusculaDe(original: String, nueva: String) =
        if (original.first().isUpperCase()) nueva.replaceFirstChar { it.uppercase() } else nueva

    /**
     * El motivo listo para ir a mitad de la frase hablada. "Tengo que llamar a mi tío" queda en
     * "llamar a tu tío": la frase ya pone su propio "tienes que" ("time to", "você precisa").
     */
    private fun paraVoz(motivo: String, lengua: Lengua): String {
        val m = segundaPersona(limpiar(motivo), lengua)
        val sinObligacion = when (lengua) {
            Lengua.ES -> OBLIGACION.replace(m, "")
            // "to …" ya se trata como acción, aunque el verbo no esté en la lista.
            Lengua.EN -> OBLIGACION_EN.replace(m, "to ")
            Lengua.PT -> OBLIGACION_PT.replace(m, "")
        }
        return if (esAccion(sinObligacion, lengua)) sinObligacion else m
    }

    private val PALABRA = Regex("""\p{L}+""")

    /** Solo formas que no se confunden con un sustantivo ("pago", "tomo" o "compra" no se tocan). */
    private val A_SEGUNDA = mapOf(
        "mi" to "tu", "mis" to "tus", "mí" to "ti", "me" to "te", "conmigo" to "contigo", "yo" to "tú",
        "tengo" to "tienes", "debo" to "debes", "necesito" to "necesitas", "quiero" to "quieres",
        "puedo" to "puedes", "voy" to "vas", "estoy" to "estás", "soy" to "eres"
    )

    /** "para mi" escrito sin tilde, sin nada que poseer después: es "para mí" → "para ti". */
    private val MI_SIN_TILDE = Regex(
        """(?<=(?<!\p{L})(?:a|para|por|de|sin|sobre|hacia|contra) )mi(?=\s*(?:$|[,.;:!?)]|\s(?:y|o|mism[oa])(?!\p{L})))""",
        RegexOption.IGNORE_CASE
    )

    /** "un amigo mío" → "un amigo tuyo". Tras "a", "de", "con"… es el nombre propio: "llamar a Mía". */
    private val MIO = Regex(
        """(?<!(?<!\p{L})(?:a|de|con|para|por|y|e) )(?<=\p{L} )mí[oa]s?(?!\p{L})""", RegexOption.IGNORE_CASE
    )

    /** "tomarme" → "tomarte", "tomármela" → "tomártela". */
    private val INFINITIVO_ME = Regex("""(\p{L}*[aeiáéí]r)me(l[oa]s?)?""")
    private val NO_INFINITIVO_ME = setOf(
        "firme", "confirme", "afirme", "reafirme", "duerme", "gendarme", "desarme", "arme", "alarme", "inerme", "enferme", "merme"
    )

    private val OBLIGACION = Regex("""^(?:tienes que|debes(?: de)?|necesitas|quieres|vas a) """)

    private val PALABRA_SUELTA = Regex("""(?<![\p{L}\d@._-])\p{L}+(?![\p{L}\d@_-]|\.\p{L})""")

    private val A_SEGUNDA_EN = mapOf("my" to "your", "me" to "you", "myself" to "yourself")

    /** "a friend of mine" → "of yours"; "the mine" (la mina) no se toca. */
    private val MINE_EN = Regex("""(?<=(?<!\p{L})of )mine(?![\p{L}-])""", RegexOption.IGNORE_CASE)

    /** "I" como sujeto ("the shoes I ordered", "I'm"); no el número romano de "part I exam". */
    private val YO_EN = Regex(
        """(?<![\p{L}\d@._'’-])(?<!(?:part|type|war|phase|level|class|stage|chapter|volume|grade|unit|section) )""" +
            """i( am(?!\p{L})| was(?!\p{L})|['’](?:m|ve|ll|d)(?!\p{L})|(?= \p{L}))""",
        RegexOption.IGNORE_CASE
    )

    private val OBLIGACION_EN = Regex(
        """^(?:you )?(?:need to|have to|must|should|want to|gotta) |^you(?:['’]ve| have) got to |^you(?:['’]ll| will) """
    )

    private val A_SEGUNDA_PT = mapOf(
        "meu" to "seu", "meus" to "seus", "minha" to "sua", "minhas" to "suas", "comigo" to "com você",
        "mim" to "você", "eu" to "você", "me" to "te",
        "tenho" to "tem", "devo" to "deve", "preciso" to "precisa", "quero" to "quer", "posso" to "pode",
        "vou" to "vai", "estou" to "está", "sou" to "é"
    )
    private val ME_INICIAL_PT = Regex("""^me (\p{L}+(?:ar|er|ir|or))(?![\p{L}-])""", RegexOption.IGNORE_CASE)
    private val INFINITIVO_ME_PT = Regex("""^(\p{L}+[rR])-me(?![\p{L}-])""")
    private val GUION_ME_PT = Regex("""(?<=\p{L})-me(?![\p{L}-])""")
    private val OBLIGACION_PT = Regex("""^(?:você )?(?:tem (?:que|de)|deve|precisa|quer|vai) """)

    // ---- Reglas ---------------------------------------------------------------------------

    private val REUNION = Regex("""\b(reunion|reuniones|meeting|meetings|reuniao|reunioes)\b""")

    /** true si el motivo es una reunión (en cualquiera de los tres idiomas, con o sin tildes). */
    fun esReunion(motivo: String): Boolean = REUNION.containsMatchIn(sinTildes(motivo.lowercase()))

    /**
     * Cuándo programar el aviso previo de voz: 2 minutos antes de una reunión que aún no suena
     * y cuya antelación todavía no pasó. null = no hay aviso previo.
     */
    fun disparoPrevio(cita: RecordatorioCita, ahoraMs: Long): Long? {
        if (cita.sonoMs > 0L || !esReunion(cita.motivo)) return null
        val disparo = cita.instanteMs - AVISO_PREVIO_MS
        return if (disparo > ahoraMs) disparo else null
    }

    /** Al recibir el aviso previo: solo se dice si la reunión sigue pendiente y faltan ≤ 3 min. */
    fun previoVigente(cita: RecordatorioCita, ahoraMs: Long): Boolean {
        val restante = cita.instanteMs - ahoraMs
        return cita.sonoMs == 0L && esReunion(cita.motivo) && restante > 0 && restante <= AVISO_PREVIO_MS + 60_000L
    }

    /** Primera letra en minúscula, sin espacios ni punto final (va a mitad de frase). */
    internal fun limpiar(motivo: String): String =
        motivo.trim().trimEnd('.', '!', '¡', '?', '¿', ',', ';', ':').trim().replaceFirstChar { it.lowercase() }

    private fun sinTo(m: String) = m.removePrefix("to ")

    /** "a doctor's appointment" → "doctor's appointment" (va después de "your"). */
    private fun sinArticulo(m: String) = m.removePrefix("a ").removePrefix("an ").removePrefix("the ").removePrefix("my ").removePrefix("your ")

    /** true si el motivo empieza con un verbo ("ir por los zapatos", "llamar a mamá", "pick up…"). */
    internal fun esAccion(motivo: String, lengua: Lengua): Boolean {
        val primera = sinTildes(motivo.lowercase()).trim().split(Regex("\\s+")).firstOrNull().orEmpty()
            .trim(',', '.', ';', ':')
        if (primera.isEmpty()) return false
        return when (lengua) {
            Lengua.ES -> primera !in NO_VERBOS_ES && INFINITIVO_ES.matches(primera)
            Lengua.PT -> primera !in NO_VERBOS_PT && INFINITIVO_PT.matches(primera)
            Lengua.EN -> primera == "to" || primera in VERBOS_EN
        }
    }

    // Infinitivo (con pronombre pegado opcional: "bañarse", "llamarle").
    private val INFINITIVO_ES = Regex("""\p{L}*(ar|er|ir)(se|le|les|lo|la|los|las|me|te|nos)?""")
    private val INFINITIVO_PT = Regex("""\p{L}*(ar|er|ir|or)(-?se)?""")

    /** Sustantivos frecuentes que terminan como un infinitivo. */
    private val NO_VERBOS_ES = setOf(
        "lugar", "hogar", "bar", "mar", "par", "collar", "altar", "azucar", "taller", "mujer",
        "alfiler", "cancer", "caracter", "celular", "familiar", "particular", "dolar", "lunar",
        "solar", "radar", "escolar", "polar", "nectar", "militar", "titular", "hangar", "auxiliar",
        "pilar", "billar", "telar", "cadaver", "placer", "poder", "deber", "amanecer", "atardecer",
        "anochecer", "menester", "sueter", "elixir", "nadir", "tapir", "faquir", "emir", "visir"
    )

    private val NO_VERBOS_PT = setOf(
        "lugar", "bar", "mar", "par", "colar", "altar", "celular", "familiar", "particular", "dolar",
        "lunar", "solar", "radar", "escolar", "militar", "titular", "mulher", "colher", "prazer",
        "poder", "dever", "senhor", "doutor", "professor", "motor", "favor", "amor", "valor",
        "calor", "cor", "dor", "flor", "computador", "elevador", "melhor", "maior", "menor", "pior",
        "interior", "exterior", "anterior", "posterior", "diretor", "gestor", "sabor", "terror",
        "setor", "autor", "ator", "leitor", "vapor", "humor", "tumor", "rumor", "suor", "vigor",
        "cantor", "pintor", "lar"
    )

    private val VERBOS_EN = setOf(
        "go", "pick", "call", "buy", "pay", "take", "get", "bring", "send", "visit", "meet", "check",
        "book", "renew", "clean", "cook", "feed", "walk", "water", "return", "drop", "collect",
        "attend", "finish", "start", "do", "make", "see", "fix", "email", "text", "wash", "prepare",
        "order", "print", "sign", "submit", "change", "charge", "put", "give", "leave", "grab",
        "schedule", "study", "read", "write", "practice", "exercise", "eat", "drink", "deliver",
        "mail", "ship", "cancel", "confirm", "turn", "remember", "feed", "pack", "move", "watch"
    )

    private fun sinTildes(texto: String): String =
        Normalizer.normalize(texto, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
}
