package com.example.unsuspiro.asistente

/**
 * Saca de una frase los datos concretos: qué recordar, qué medicamento y en qué dosis, a qué
 * recordatorio se refiere, cuál es el texto nuevo… Trabaja sobre el "resto" que deja
 * [DateTimeParser] (la frase sin fecha ni hora). No inventa: lo que no se dijo queda en null.
 */
object EntityExtractor {

    private const val B = "(?<![a-z0-9])"
    private const val E = "(?![a-z0-9])"
    private fun r(x: String) = Regex("$B(?:$x)$E")

    private val ARTICULOS = setOf("el", "la", "los", "las", "un", "una", "unos", "unas", "lo", "mi", "mis")
    private val CONECTORES = setOf(
        "de", "del", "para", "a", "al", "que", "y", "e", "en", "por", "con", "sobre", "o", "pues", "entonces",
        "tambien", "ahora", "ya", "se", "me", "te", "le", "bueno", "porfa", "eh", "este"
    )

    // ── Descripción de un recordatorio ───────────────────────────────────────────────────────

    /** Lo que no es parte de la actividad: la orden, la obligación, la petición. */
    private val DISPARADORES_REC = listOf(
        r("(?:ya )?no (?:quiero|quisiera) que se me olvide(?: de)?"),
        r("(?:que )?no se me (?:olvide|pase|vaya a olvidar|puede olvidar|debe olvidar|olvida)(?: de)?"),
        r("no me dejes olvidar(?:me)?(?: de)?"),
        r("no (?:quiero|puedo|debo) olvidar(?:me)?(?: de)?"),
        r("(?:hazme|haceme|me haces|me hace) acuerdo(?: de| que)?|sin falta"),
        r("(?:me )?tienes que recordar(?:me)?(?: que| de)?"),
        r(
            "(?:pon|ponme|ponle|poner|ponerme|crea|creame|crear|haz|hazme|agrega|agregame|anade|anademe|programa|" +
                "programame|guarda|guardame|anota|anotame|apunta|apuntame|mete|meteme|registra|registrame|configura|" +
                "activa|activame)(?: (?:un|una|el|la|nuevo|nueva|otro|otra|mi))*" +
                "(?: (?:recordatorio|aviso|alarma|nota|tarea|actividad|pendiente|evento)s?)?(?: (?:para|de|que|a|sobre))?"
        ),
        r("agendame|agendar|agendarme|agenda"),
        r(
            "(?:me )?(?:recuerdame|recuerdeme|recordarme|recordar|recuerdes|recuerdas|recuerde|recuerdale|acuerdame|acuerdeme|" +
                "acordarme|avisame|aviseme|avisarme|avises|alertame)(?: (?:que|de|del|para|a|sobre))?"
        ),
        r("(?:tengo|tendre|tendria|tienes) que|debo|deberia|necesito|hay que|me toca|tengo pendiente|no puedo dejar de"),
        Regex("^\\s*(?:tengo|tendre|hay|voy a tener)$E")
    )

    /** "Recuérdame llamar a Juan mañana" → "llamar a Juan". null si no queda nada. */
    fun descripcion(resto: String, original: String): String? {
        val rec = Recortable(resto)
        for (re in DISPARADORES_REC) rec.quitarTodos(re)
        val limpio = recortarBordes(rec.resto())
        if (limpio.isBlank()) return null
        // Una sola palabra de relleno o una pregunta ("qué") no es una actividad.
        if (LanguageProcessor.sinTildes(limpio) in setOf("que", "algo", "nada", "eso", "esto", "recordatorio", "alarma", "aviso")) return null
        return restaurarMayusculas(limpio, original)
    }

    // ── Medicamentos ─────────────────────────────────────────────────────────────────────────

    private const val UNIDADES = "mg|miligramos?|mcg|microgramos?|g|gr|gramos?|ml|mililitros?|cc|gotas?|gotitas?|" +
        "pastillas?|pastillitas?|tabletas?|tabs?|capsulas?|comprimidos?|pildoras?|cucharaditas?|cucharadas?|" +
        "sobres?|ampollas?|ampolletas?|inyecciones?|inhalaciones?|puffs?|disparos?|aplicaciones?|unidades?|ui|" +
        "parches?|supositorios?|ovulos?"
    private val DOSIS = r("(\\d+(?:'\\d+)?|\\d+/\\d+|una|un|media|medio)\\s?($UNIDADES)")
    private val DOSIS_SIN_UNIDAD = r("de (\\d+(?:'\\d+)?)")
    /** "Por 7 días", "durante una semana": duración del tratamiento (no se guarda en esta fase). */
    private val DURACION = r("(?:por|durante) (?:\\d+|una?|dos|tres) (?:dias|semanas?|meses?)")
    private val SOLO_UNIDAD = Regex("^(?:en |son )?($UNIDADES)$")
    private val SOLO_NUMERO = Regex("^(?:son |de )?(\\d+(?:'\\d+)?)$")
    private val SOLO_FRECUENCIA = Regex("^(?:cada )?(\\d{1,2})(?: ?(?:horas?|hrs?|h))?$")

    private val DISPARADORES_MED = listOf(
        r("me (?:recetaron|receto|mandaron|mando|formularon|formulo|indicaron|dieron|ordenaron)(?: (?:tomar(?:me)?))?"),
        r("(?:empiezo|empece|comienzo|comence|empezare) a tomar(?:me)?|voy a (?:empezar a )?tomar(?:me)?"),
        r("(?:tengo que|debo|necesito) tomar(?:me)?|estoy tomando"),
        r(
            "(?:agrega|agregame|agregar|anade|anademe|anadir|registra|registrame|registrar|anota|anotame|anotar|" +
                "apunta|apuntame|pon|ponme|poner|incluye|incluir|crea|creame|crear|guarda|guardame|mete|meteme)" +
                "(?: (?:un|una|el|la|nuevo|nueva|otro|otra|mi))*(?: (?:medicamento|medicina|medicacion|remedio|tratamiento)s?)?"
        ),
        r("(?:nuevo|nueva) (?:medicamento|medicina|remedio)"),
        r("(?:recuerdame|recordarme|avisame)(?: que)?(?: tengo que| debo)? tomar(?:me)?"),
        r("ya (?:me )?(?:la |lo |las |los )?(?:tome|he tomado|habia tomado)|me (?:la |lo |las |los )?tome"),
        r("acabo de tomar(?:me)?(?:la|lo)?|me acabo de tomar"),
        r("marc[a-z]*(?: como)? tomad[ao]s?|marc[a-z]*|registr[a-z]*(?: la| mi)? toma"),
        r("(?:cuando|a que hora) (?:me toca|tomo|debo tomar|tengo que tomar|me tomo)(?: tomar(?:me)?)?"),
        r("(?:cual es |cuando es |dime )?(?:mi |la |el )?(?:proxim[ao]|siguiente)(?: (?:toma|dosis|pastilla))?"),
        r("(?:dame |dime )?(?:la )?(?:informacion|info|datos|detalles)"),
        r("cuanto (?:tomo|debo tomar|me toca|me tomo)|que dosis(?: tengo| tomo)?|cada cuanto(?: tomo| me tomo)?|cuantas veces(?: tomo)?"),
        r("como (?:tomo|me tomo|se toma)|horarios?"),
        r("tomar(?:me|la|lo)?|tomo|tome")
    )
    private val GENERICOS = setOf(
        "medicamento", "medicamentos", "medicina", "medicinas", "medicacion", "pastilla", "pastillas", "pastillita",
        "pasta", "pastas", "tableta", "tabletas", "capsula", "capsulas", "pildora", "pildoras", "remedio", "remedios",
        "dosis", "toma", "tomas", "jarabe", "gotas", "tratamiento", "hoy", "ahora"
    )

    fun tieneDosis(preparado: String): Boolean = DOSIS.containsMatchIn(LanguageProcessor.alinear(preparado))

    private fun cantidad(c: String): String = when (c) {
        "una", "un" -> "1"
        "media", "medio" -> "1/2"
        else -> c.replace('\'', ',')
    }

    /** Todos los datos de un medicamento que se dijeron en la frase. */
    fun medicamento(f: Frase, dt: DateTimeParser.Resultado): DatosMedicamento {
        val rec = Recortable(dt.resto)
        val dosis = rec.todos(DOSIS).map { m ->
            val texto = "${cantidad(m.groupValues[1])} ${rec.original(m.groups[2]!!.range).trim()}"
            rec.quitar(m.range)
            texto
        }.joinToString(" de ").ifBlank { null }
        var sinUnidad: String? = null
        if (dosis == null) rec.buscar(DOSIS_SIN_UNIDAD)?.let { sinUnidad = cantidad(it.groupValues[1]); rec.quitar(it.range) }
        rec.quitarTodos(DURACION)
        for (re in DISPARADORES_MED) rec.quitarTodos(re)
        var nombre = nombreDe(rec.resto(), f.original)
        // "Losartán 50": el número suelto es una dosis sin unidad, no parte del nombre.
        // Salvo en nombres que llevan número: "Omega 3", "Omega 3 6 9", "Vitamina B 12".
        nombre?.let { n ->
            if (numeroEsDelNombre(n)) return@let
            Regex("^(.+?) (\\d+(?:'\\d+)?)$").find(n)?.let { m ->
                nombre = m.groupValues[1]
                if (dosis == null && sinUnidad == null) sinUnidad = cantidad(m.groupValues[2])
            }
        }
        return DatosMedicamento(
            nombre = nombre,
            dosis = dosis,
            dosisSinUnidad = sinUnidad,
            // "Dos veces al día" = cada 12 horas; la confirmación final lo dice para que la persona lo revise.
            frecuenciaHoras = dt.cadaHoras ?: dt.vecesAlDia?.takeIf { it in 1..24 && 24 % it == 0 }?.let { 24 / it }
        ).con(horarios(dt))
    }

    /**
     * true si el número final es parte del nombre y no una dosis: después de "omega" ("Omega 3",
     * "Omega 3 6 9") o de una sola letra ("Vitamina B 12", "Vitamina D 3"). "Losartán 50" → false.
     */
    internal fun numeroEsDelNombre(nombre: String): Boolean {
        val palabras = LanguageProcessor.sinTildes(nombre).lowercase().split(' ').filter { it.isNotBlank() }
        if (palabras.size < 2 || !palabras.last().all { it.isDigit() } || palabras.last().length > 2) return false
        val antes = palabras.dropLastWhile { p -> p.all { it.isDigit() } }
        val previa = antes.lastOrNull() ?: return false
        return previa == "omega" || (previa.length == 1 && previa[0].isLetter())
    }

    /** Horas y días de un medicamento: nunca se deducen, solo se toman si se dijeron. */
    private fun horarios(dt: DateTimeParser.Resultado): DatosMedicamento {
        val horas = dt.horas
        val variasClaras = horas.size >= 2 && horas.all { it.minuto != null }
        val m = dt.momento
        return DatosMedicamento(
            horasFijas = if (variasClaras) horas.mapNotNull { it.minuto }.distinct().sorted() else emptyList(),
            horaInicio = if (variasClaras) null else m?.minuto,
            opcionesHoraInicio = if (variasClaras) emptyList() else m?.opcionesMinuto.orEmpty(),
            dias = dt.dias,
            diaInicioMs = m?.diaMs
        )
    }

    /** Lo que se contestó a una pregunta sobre el medicamento [antes]. */
    fun datosRespuesta(f: Frase, dt: DateTimeParser.Resultado, antes: DatosMedicamento, pregunta: TipoPregunta): DatosMedicamento {
        val completo = medicamento(f, dt)
        var d = completo.copy(nombre = null)
        val plano = LanguageProcessor.alinear(dt.resto).trim()
        when (pregunta) {
            // "Amoxicilina de 500 mg": el nombre sin la dosis (la dosis ya quedó en [d]).
            TipoPregunta.MED_NOMBRE -> d = d.copy(nombre = completo.nombre ?: nombreDe(dt.resto, f.original) ?: textoLibre(dt.resto, f.original))
            TipoPregunta.MED_UNIDAD -> SOLO_UNIDAD.find(plano)?.let { m ->
                antes.dosisSinUnidad?.let { n -> d = d.copy(dosis = "$n ${m.groupValues[1]}") }
            }
            TipoPregunta.MED_DOSIS -> if (d.dosis == null && d.dosisSinUnidad == null) {
                SOLO_NUMERO.find(plano)?.let { d = d.copy(dosisSinUnidad = cantidad(it.groupValues[1])) }
            }
            TipoPregunta.MED_FRECUENCIA -> if (d.frecuenciaHoras == null && d.horasFijas.isEmpty()) {
                SOLO_FRECUENCIA.find(plano)?.let { d = d.copy(frecuenciaHoras = it.groupValues[1].toInt()) }
            }
            TipoPregunta.MED_DIAS -> if (d.dias == null) d = d.copy(dias = dias(f.plano))
            TipoPregunta.AM_PM -> amPm(f, dt, antes.opcionesHoraInicio)?.let { d = d.copy(horaInicio = it, opcionesHoraInicio = emptyList()) }
            else -> Unit
        }
        return d
    }

    /** Palabras de una pregunta que nunca son parte del nombre de un medicamento. */
    private val PALABRAS_PREGUNTA = setOf(
        "que", "cual", "cuales", "cuando", "cuanto", "cuanta", "cuantas", "cuantos", "como", "hora", "horas",
        "tengo", "tienes", "toca", "tocan", "tomo", "tomar", "tomarme", "debo", "es", "son", "proxima", "proximo",
        "siguiente", "informacion", "info", "datos", "detalles", "pendiente", "pendientes", "falta", "faltan",
        "queda", "quedan", "dime", "sabes", "cada", "veces", "horario", "horarios", "listo", "ok", "va", "ya",
        "hoy", "ahora", "ya", "dosis", "sobre", "acerca",
        // Historial
        "omiti", "omitido", "omitida", "omitidos", "omitidas", "tome", "tomado", "tomada", "tomaste", "he", "habia",
        "salte", "perdi", "deje", "historial", "registro", "voy", "vamos", "llevo", "cumplimiento", "alguna", "alguno",
        "algun", "ninguna", "todas", "todos", "paso", "pasaron", "olvide", "olvido", "olvidaron", "se", "bien", "mal"
    )

    /**
     * Nombre del medicamento en una pregunta o confirmación ("ya me tomé el ibuprofeno", "¿cuándo
     * me toca la pastilla de la presión?"). null si no se nombró ninguno.
     */
    fun nombreMedicamento(resto: String, original: String): String? {
        val rec = Recortable(resto)
        LanguageProcessor.FARMACOS.find(rec.p)?.let { m ->
            return rec.original(m.range).replaceFirstChar { it.uppercase() }
        }
        rec.quitarTodos(DOSIS)
        for (re in DISPARADORES_MED) rec.quitarTodos(re)
        var palabras = rec.resto().split(" ").filter { it.isNotBlank() }
        val sobra = { s: String -> LanguageProcessor.sinTildes(s).let { it in PALABRAS_PREGUNTA || it in CONECTORES || it in ARTICULOS } }
        while (palabras.isNotEmpty() && sobra(palabras.first())) palabras = palabras.drop(1)
        while (palabras.isNotEmpty() && sobra(palabras.last())) palabras = palabras.dropLast(1)
        return nombreDe(palabras.joinToString(" "), original)
    }

    private fun nombreDe(texto: String, original: String): String? {
        var palabras = recortarBordes(texto).split(" ").filter { it.isNotBlank() }
        val clave = { s: String -> LanguageProcessor.sinTildes(s) }
        if (palabras.isEmpty()) return null
        if (palabras.all { clave(it) in GENERICOS || clave(it) in ARTICULOS || clave(it) in CONECTORES }) return null
        // "la pastilla de la presión" se queda entera; "la pastilla ibuprofeno" → "ibuprofeno".
        if (clave(palabras[0]) in GENERICOS && palabras.getOrNull(1)?.let { clave(it) } !in setOf("de", "del", "para")) {
            palabras = palabras.drop(1)
        }
        val nombre = recortarBordes(palabras.take(6).joinToString(" "))
        if (nombre.isBlank()) return null
        return restaurarMayusculas(nombre, original).replaceFirstChar { it.uppercase() }
    }

    /** Días de una respuesta: "todos los días", "lunes y miércoles", "de lunes a viernes". */
    fun dias(plano: String): Set<Int>? {
        val t = LanguageProcessor.sinTildes(plano)
        return when {
            r("todos los dias|diario|diariamente|cada dia|toda la semana|siempre|todos").containsMatchIn(t) -> (1..7).toSet()
            r("de lunes a viernes|entre semana|dias de semana|dias habiles").containsMatchIn(t) -> (1..5).toSet()
            r("de lunes a sabado").containsMatchIn(t) -> (1..6).toSet()
            r("fines? de semana").containsMatchIn(t) -> setOf(6, 7)
            else -> r("lunes|martes|miercoles|jueves|viernes|sabados?|domingos?").findAll(t).mapNotNull {
                mapOf("lunes" to 1, "martes" to 2, "miercoles" to 3, "jueves" to 4, "viernes" to 5)[it.value]
                    ?: if (it.value.startsWith("sabado")) 6 else if (it.value.startsWith("domingo")) 7 else null
            }.toSet().ifEmpty { null }
        }
    }

    // ── Elecciones en una respuesta ──────────────────────────────────────────────────────────

    /** "De la mañana", "en la noche", "la primera", "a las 8 de la noche" → una de las [opciones]. */
    fun amPm(f: Frase, dt: DateTimeParser.Resultado, opciones: List<Int>): Int? {
        dt.momento?.minuto?.let { return it }
        if (opciones.isEmpty()) return null
        val t = f.plano
        val parte = when {
            r("primera|la primera").containsMatchIn(t) -> return opciones[0]
            r("segunda|la segunda").containsMatchIn(t) -> return opciones.getOrNull(1)
            r("madrugada").containsMatchIn(t) -> ParteDelDia.MADRUGADA
            r("manana|mananita|temprano|am|amanecer").containsMatchIn(t) -> ParteDelDia.MANANA
            r("mediodia|del dia").containsMatchIn(t) -> ParteDelDia.TARDE
            r("tarde|pm").containsMatchIn(t) -> ParteDelDia.TARDE
            r("noche|nochecita").containsMatchIn(t) -> ParteDelDia.NOCHE
            else -> dt.momento?.parteDelDia ?: return null
        }
        return DateTimeParser.elegir(opciones, parte)
    }

    /** "Hoy" / "el de la otra semana" → una de las [opciones] de día. */
    fun diaElegido(f: Frase, dt: DateTimeParser.Resultado, opciones: List<Long>): Long? {
        if (opciones.size < 2) return null
        val t = f.plano
        return when {
            r("proxim[a-z]*|siguiente|que viene|otra semana|la otra|el otro|de la otra|despues|segund[ao]").containsMatchIn(t) -> opciones[1]
            r("hoy|este|esta|ahora|hoy mismo|primer[ao]?").containsMatchIn(t) -> opciones[0]
            else -> dt.momento?.diaMs?.takeIf { it in opciones } ?: dt.momento?.opcionesDia?.firstOrNull()?.takeIf { it in opciones }
        }
    }

    // ── Referencias a un recordatorio ────────────────────────────────────────────────────────

    private val ORDINALES = mapOf(
        "primero" to 1, "primer" to 1, "primera" to 1, "segundo" to 2, "segunda" to 2, "tercero" to 3,
        "tercer" to 3, "tercera" to 3, "cuarto" to 4, "cuarta" to 4, "quinto" to 5, "quinta" to 5,
        "ultimo" to -1, "ultima" to -1
    )
    private val ORDINAL = r(
        "(?:el|la) (?:numero )?(primer[oa]?|segund[oa]|tercer[oa]?|cuart[oa]|quint[oa]|ultim[oa]|[1-9])" +
            "(?: (?:recordatorio|aviso|alarma|actividad|tarea|cita))?"
    )
    private val POR_TEXTO = r(
        "(?:(?:el|la|los|las|mi) )?(?:recordatorio|aviso|alarma|actividad|tarea|cita|nota|pendiente)s? " +
            "(?:de|del|para|sobre|que dice|que decia|de que)|(?:el|la|lo) (?:de|del|que dice|que decia|para)"
    )
    private val PRONOMBRE = r(
        "ese|esa|eso|este|esta|aquel|aquella|el ultimo que (?:cree|puse|hice|agregue)|lo que (?:te dije|acabo de decir)"
    )
    private val ENCLITICO = r(
        "(?:pasa|borra|elimina|quita|cambia|mueve|aplaza|pospon|pon|deja|cancela|adelanta|atrasa|retrasa|corrige|" +
            "edita|modifica|reprograma|corre|suprime|anula|saca|actualiza|renombra|posterga|descarta|olvida)" +
            "(?:me)?(?:lo|la|los|las)"
    )

    /** A qué recordatorio se refiere: "el de estudiar", "el segundo", "ese"/"bórralo"; null si no lo dice. */
    fun referencia(resto: String): Referencia? {
        val rec = Recortable(resto)
        rec.buscar(POR_TEXTO)?.let { m ->
            val desde = m.range.last + 1
            val texto = recortarBordes(limpiarTextoReferido(rec.t.substring(desde)))
            if (texto.isNotBlank()) return Referencia.Texto(texto)
        }
        rec.buscar(ORDINAL)?.let { m ->
            val v = m.groupValues[1]
            val n = v.toIntOrNull() ?: ORDINALES[v]
            if (n != null) return Referencia.Ordinal(n)
        }
        if (ENCLITICO.containsMatchIn(rec.p) || PRONOMBRE.containsMatchIn(rec.p)) return Referencia.Contexto
        return null
    }

    private fun limpiarTextoReferido(t: String): String {
        val rec = Recortable(t)
        for (re in DISPARADORES_REC) rec.quitarTodos(re)
        return rec.resto()
    }

    // ── Texto nuevo de un recordatorio ───────────────────────────────────────────────────────

    data class CambioTexto(val objetivo: Referencia?, val nuevo: String?, val reemplaza: String?)

    private const val VERBO_CAMBIO = "(?:cambi|modific|corrig|edit|actualiz|renombr)[a-z]*" +
        "(?: (?:el|la) (?:texto|nombre|motivo|contenido|descripcion|recordatorio|aviso|alarma|actividad|tarea|nota))?" +
        "(?: (?:el|la|lo))?"
    /** Grupos: 1 lo que se cambia (una parte del texto), 2 lo nuevo. */
    private val PARCIALES = listOf(
        r("(?:en vez de|en lugar de) (.+?) (?:pon|ponle|ponme|que sea|que diga|di|escribe|mejor|quiero|es|va) (.+)"),
        r("no era (.+?) (?:era|es|sino) (.+)"),
        r("$VERBO_CAMBIO(?: (?:de|del))? (.+?) por (.+)")
    )
    /** Grupos: 1 el recordatorio nombrado (opcional), 2 el texto completo nuevo. */
    private val COMPLETOS = listOf(
        r("$VERBO_CAMBIO(?: (?:de|del) (.+?))? por (.+)"),
        r("$VERBO_CAMBIO(?: (?:de|del) (.+?))? (?:a|para que diga|para que sea|y pon|que diga|y que diga|como) (.+)"),
        r("()(?:que diga|ponle|pon que|escribe|que se llame|llamalo|llamala) (.+)")
    )

    /**
     * "Cámbialo a llamar a Pedro", "cambia el de estudiar a leer", "en vez de pan pon leche",
     * "no era pan, era leche". Lo que no se dijo queda en null.
     */
    fun nuevoTexto(resto: String, original: String): CambioTexto {
        val rec = Recortable(resto)
        fun texto(g: MatchGroup?): String? = g?.let { recortarBordes(limpiarTextoReferido(rec.original(it.range))) }
            ?.takeIf { it.isNotBlank() }?.let { restaurarMayusculas(it, original) }
        for (re in PARCIALES + COMPLETOS) {
            val m = rec.buscar(re) ?: continue
            val nuevo = texto(m.groups[2]) ?: continue
            val primero = texto(m.groups[1])
            return if (re in PARCIALES) {
                CambioTexto(null, nuevo, primero)
            } else CambioTexto(primero?.let { Referencia.Texto(it) }, nuevo, null)
        }
        return CambioTexto(null, null, null)
    }

    /** Texto libre de una respuesta (sin órdenes ni relleno). */
    fun textoLibre(resto: String, original: String): String? {
        val t = recortarBordes(limpiarTextoReferido(resto))
        return t.ifBlank { null }?.let { restaurarMayusculas(it, original) }
    }

    // ── Utilidades ───────────────────────────────────────────────────────────────────────────

    internal fun recortarBordes(texto: String): String {
        var palabras = texto.split(Regex("\\s+")).filter { it.isNotBlank() }
        val sobra = { s: String -> LanguageProcessor.sinTildes(s).let { it in CONECTORES || it in ARTICULOS } }
        while (palabras.isNotEmpty() && sobra(palabras.first())) palabras = palabras.drop(1)
        while (palabras.isNotEmpty() && sobra(palabras.last())) palabras = palabras.dropLast(1)
        return palabras.joinToString(" ")
    }

    /** Devuelve las mayúsculas que traía la frase original ("juan" → "Juan"), salvo en la primera palabra. */
    internal fun restaurarMayusculas(texto: String, original: String): String {
        val formas = original.split(Regex("[\\s,.;:!?¿¡\"]+")).filter { it.isNotBlank() }
            .drop(1)
            .filter { w -> w.any { it.isUpperCase() } }
            .associateBy { it.lowercase() }
        return texto.split(" ").joinToString(" ") { formas[it] ?: it }
    }
}
