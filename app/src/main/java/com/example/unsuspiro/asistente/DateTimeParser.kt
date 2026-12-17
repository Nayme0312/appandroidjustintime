package com.example.unsuspiro.asistente

import com.example.unsuspiro.ComandoCitaVoz
import com.example.unsuspiro.Lengua
import java.util.Calendar

/**
 * Fechas, horas y repeticiones dichas en español.
 *
 * Reutiliza el intérprete de fechas que ya tiene la app ([ComandoCitaVoz.cuando]: hoy, mañana,
 * pasado mañana, días de la semana, "14 de diciembre", "14/12") sin modificarlo, y le agrega lo
 * que el asistente necesita:
 * - Una hora sin "de la mañana/tarde/noche" ("a las 8") NO se supone: queda con dos opciones
 *   para preguntar. ComandoCitaVoz sí la supone, porque allí la usan las citas.
 * - "En 2 horas", "dentro de media hora", "pospónlo una hora".
 * - "Esta noche", "mañana en la tarde", "temprano".
 * - "La próxima semana", "este fin de semana", "el día 15".
 * - Repeticiones: "todos los días", "cada 8 horas", "de lunes a viernes", "los martes y jueves".
 *
 * Todo usa la zona horaria del teléfono (Calendar): "mañana a las 8" es a las 8 locales, aunque
 * esa noche cambie el horario de verano.
 */
object DateTimeParser {

    data class HoraDicha(val minuto: Int?, val opciones: List<Int>)

    /**
     * @param momento para crear o mover algo; null si no se dijo ni fecha ni hora.
     * @param rango para consultas ("¿qué tengo mañana?"); null si no se dijo un período.
     * @param horas todas las horas dichas, en orden (para las horas fijas de un medicamento).
     * @param dias días de la semana de una repetición ("todos los días" = los 7).
     * @param desplazamientoMin corrimiento relativo ("pospónlo una hora" = 60, "adelántalo 30 minutos" = -30).
     * @param semanaSinDia se dijo una semana ("la próxima semana") pero no el día.
     * @param resto la frase sin lo que se usó aquí (de ahí salen las descripciones).
     */
    data class Resultado(
        val momento: Momento?,
        val rango: Rango?,
        val horas: List<HoraDicha>,
        val dias: Set<Int>?,
        val cadaHoras: Int?,
        val cadaDias: Int?,
        val vecesAlDia: Int?,
        val desplazamientoMin: Int?,
        /** Período pasado o hasta hoy, para el historial ("ayer", "la semana pasada", "esta semana"). */
        val rangoPasado: Rango?,
        /** [rangoPasado] termina antes de hoy ("ayer", "la semana pasada"): solo puede ser historial. */
        val soloPasado: Boolean,
        val semanaSinDia: Boolean,
        val resto: String
    ) {
        val repeticion: Repeticion?
            get() = when {
                cadaHoras != null -> Repeticion.CadaHoras(cadaHoras)
                cadaDias != null -> Repeticion.CadaDias(cadaDias)
                dias != null && dias.size == 7 -> Repeticion.Diaria
                dias != null -> Repeticion.Semanal(dias)
                else -> null
            }
    }

    private const val B = "(?<![a-z0-9])"
    private const val E = "(?![a-z0-9])"
    private fun r(x: String) = Regex("$B(?:$x)$E")

    private const val DIA = "lunes|martes|miercoles|jueves|viernes|sabados?|domingos?"
    private val NUMERO_DIA = mapOf(
        "lunes" to 1, "martes" to 2, "miercoles" to 3, "jueves" to 4, "viernes" to 5,
        "sabado" to 6, "sabados" to 6, "domingo" to 7, "domingos" to 7
    )

    // ── Repeticiones ──
    private val CADA_HORAS = r("cada (\\d{1,2}) ?(?:horas?|hrs?|h)")
    private val CADA_HORA = r("cada hora")
    private val VECES_DIA = r("(una|un|\\d) (?:vez|veces) (?:al|por|cada|en el) dia|una vez diaria")
    private val CADA_DIAS = r("cada (\\d{1,2}) dias")
    private val DIA_POR_MEDIO = r("dia (?:de )?por medio|un dia si y (?:un dia|otro) no|interdiario")
    private val DIARIO = r("todos los dias(?: de la semana)?|cada dia|diariamente|a diario|diario|toda la semana")
    private val LABORABLES = r("de lunes a viernes|entre semana|(?:los )?dias (?:de semana|habiles|laborales)")
    private val LUNES_SABADO = r("de lunes a sabado")
    private val FINES = r("(?:todos los|cada|los) fines? de semana")
    private val LISTA_DIAS = r("(?:todos los|cada|los) (?:$DIA)(?:(?: ?,| y| e)? (?:los )?(?:$DIA))*")
    private val NOMBRE_DIA = r(DIA)

    // ── Desplazamientos ──
    private const val CANT = "(\\d{1,3}|un|una|media|medio)"
    private val EN_MEDIA_HORA = r("(?:en|dentro de) (?:una )?media hora")
    private val EN_DURACION = r("(?:en|dentro de) $CANT (minutos?|horas?|dias?|semanas?)( y media)?")
    private val CORRIMIENTO = r("$CANT (minutos?|horas?|dias?)( y media)?(?: (mas tarde|mas temprano|antes|despues|mas))?")
    private val VERBO_CORRER = r(
        "pospon[a-z]*|pospong[a-z]*|aplaz[a-z]*|atras[ae][a-z]*|retras[ae][a-z]*|adelant[a-z]*|corre[a-z]*|" +
            "posterg[a-z]*|muev[ae][a-z]*|mover[a-z]*|pasa[a-z]*|dale|ponlo|ponla|recorr[a-z]*"
    )

    // ── Partes del día ──
    private val ESTA_PARTE = r("esta (manana|tarde|noche|madrugada)|hoy (?:en|por) la (manana|tarde|noche|madrugada)")
    private val PARTE = r("(?:en|por|de|a) la (manana|tarde|noche|madrugada)|(?:en|por) las (mananas|tardes|noches)|(temprano)|en la (mananita)")
    /** "Ahorita" (también "ahoritica", "ahorito"): con una hora ambigua, la franja más cercana a ahora. */
    private val AHORITA = r("ahorit(?:a|ica|o)")

    // ── Horas ── (grupos: 1 hora, 2 minutos, 3 "y …", 4 "menos …", 5 marca)
    private const val MARCA = "am|pm|de la manana|en la manana|por la manana|de la tarde|en la tarde|por la tarde|" +
        "de la noche|en la noche|por la noche|de la madrugada|en la madrugada|del mediodia|de la mananita"
    private const val MARCA_PEGADA = "am|pm|de la manana|de la tarde|de la noche|de la madrugada|del mediodia"
    private const val MIN = "(?::(\\d{2}))?(?: y (media|cuarto|\\d{1,2})| menos (cuarto|\\d{1,2}))?(?: en punto)?(?: (?:horas|hrs|h)$E)?"
    private val HORA_CON_PREFIJO = Regex(
        "$B(?:a|para|desde|hasta|a partir de|como a|a eso de|tipo|sobre|antes de|despues de|por ahi de|entre|y a|de|y) " +
            "las? (\\d{1,2})$MIN(?: ?($MARCA))?$E"
    )
    private val HORA_LAS_MARCA = Regex("${B}las? (\\d{1,2})$MIN ?($MARCA)$E")
    private val HORA_RELOJ = Regex("(?<![\\d/:'])(\\d{1,2}):(\\d{2})()()(?: ?($MARCA))?(?![\\d/:'])")
    private val HORA_MARCA = Regex("(?<![a-z0-9/:'])(\\d{1,2})()(?: y (media|cuarto))?() ?($MARCA_PEGADA)$E")
    private val HORA_SUELTA = Regex("^(?:a |para |como a |tipo |sobre )?(?:las? )?(\\d{1,2})$MIN(?: ?($MARCA))?$")
    private val MEDIODIA = r("(?:a |al |para el |el |a eso del |como al )?mediodia|(?:a |para )?(?:la )?medianoche|(?:a )?media noche")

    // ── Períodos pasados ──
    private val ANTEAYER = r("(?:de )?(?:anteayer|antier|antes de ayer)")
    private val AYER = r("(?:de )?ayer")
    private val SEMANA_PASADA = r("(?:la |de la |en la )?semana pasada|(?:la |de la )?semana anterior")
    private val ULTIMOS_DIAS = r("(?:en |de )?(?:los |las )?ultim[oa]s (\\d{1,3}) dias|(?:en |de )?(?:la )?ultima semana()")
    private val DIA_PASADO = r("(?:el |del )?($DIA) pasado")
    private val ESTE_MES = r("(?:en |de )?este mes|en lo que va del mes")

    private fun diaRango(dia: Long) = Rango(dia, sumarDias(dia, 1), TipoRango.DIA)

    // ── Fechas que ComandoCitaVoz no entiende ──
    private val DIA_DEL_MES = r("(?:el|para el|este) dia (\\d{1,2})(?! de)")
    private val PROXIMA_SEMANA = r("(?:la |para la |de la )?(?:proxima semana|semana que viene|otra semana|siguiente semana)")
    private val ESTA_SEMANA = r("(?:en )?esta semana")
    private val FIN_DE_SEMANA = r("(?:este|el|para el|en el|para este) (?:fin de semana|finde)")

    /**
     * @param respuesta true si la frase responde a una pregunta del asistente: acepta una hora
     *   suelta ("8", "las 8 y media") que en una frase normal no se tomaría como hora.
     */
    fun analizar(preparado: String, ahoraMs: Long, respuesta: Boolean = false): Resultado {
        val rec = Recortable(preparado)
        val hoy = inicioDelDia(ahoraMs)

        // 1. Repeticiones.
        var cadaHoras: Int? = null
        var cadaDias: Int? = null
        var vecesAlDia: Int? = null
        var dias: Set<Int>? = null
        rec.buscar(CADA_HORAS)?.let { cadaHoras = it.groupValues[1].toInt(); rec.quitar(it.range) }
        rec.buscar(CADA_HORA)?.let { cadaHoras = 1; rec.quitar(it.range) }
        rec.buscar(VECES_DIA)?.let {
            vecesAlDia = it.groupValues[1].let { n -> if (n == "una" || n == "un" || n.isEmpty()) 1 else n.toInt() }
            rec.quitar(it.range)
        }
        rec.buscar(CADA_DIAS)?.let { cadaDias = it.groupValues[1].toInt(); rec.quitar(it.range) }
        rec.buscar(DIA_POR_MEDIO)?.let { cadaDias = 2; rec.quitar(it.range) }
        rec.buscar(DIARIO)?.let { dias = (1..7).toSet(); rec.quitar(it.range) }
        rec.buscar(LUNES_SABADO)?.let { dias = (1..6).toSet(); rec.quitar(it.range) }
        rec.buscar(LABORABLES)?.let { dias = (1..5).toSet(); rec.quitar(it.range) }
        rec.buscar(FINES)?.let { dias = setOf(6, 7); rec.quitar(it.range) }
        rec.buscar(LISTA_DIAS)?.let { m ->
            dias = (dias ?: emptySet()) + NOMBRE_DIA.findAll(m.value).mapNotNull { NUMERO_DIA[it.value] }.toSet()
            rec.quitar(m.range)
        }

        // 1b. Períodos pasados (para el historial). Se quitan antes de buscar fechas futuras:
        // "el lunes pasado" no es el lunes que viene.
        var rangoPasado: Rango? = null
        rec.buscar(ANTEAYER)?.let { rangoPasado = diaRango(sumarDias(hoy, -2)); rec.quitar(it.range) }
        if (rangoPasado == null) rec.buscar(AYER)?.let { rangoPasado = diaRango(sumarDias(hoy, -1)); rec.quitar(it.range) }
        rec.buscar(SEMANA_PASADA)?.let { m ->
            val lunes = sumarDias(hoy, 1 - diaDeLaSemana(hoy))
            rangoPasado = Rango(sumarDias(lunes, -7), lunes, TipoRango.SEMANA)
            rec.quitar(m.range)
        }
        rec.buscar(ULTIMOS_DIAS)?.let { m ->
            val n = m.groupValues[1].let { if (it.isEmpty()) 7 else it.toInt() }.coerceIn(1, 366)
            rangoPasado = Rango(sumarDias(hoy, 1 - n), sumarDias(hoy, 1), TipoRango.DIAS)
            rec.quitar(m.range)
        }
        rec.buscar(DIA_PASADO)?.let { m ->
            val d = NUMERO_DIA.getValue(m.groupValues[1])
            val atras = ((diaDeLaSemana(hoy) - d + 7) % 7).let { if (it == 0) 7 else it }
            rangoPasado = diaRango(sumarDias(hoy, -atras))
            rec.quitar(m.range)
        }
        rec.buscar(ESTE_MES)?.let { m ->
            val primero = Calendar.getInstance().apply { timeInMillis = hoy; set(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
            rangoPasado = Rango(primero, sumarDias(hoy, 1), TipoRango.MES)
            rec.quitar(m.range)
        }

        // 2. Desplazamientos ("en 2 horas" desde ahora; "pospónlo una hora" desde la hora que ya tenía).
        var instanteRelativo: Long? = null
        var diaRelativo: Long? = null
        var desplazamiento: Int? = null
        val enMedia = rec.buscar(EN_MEDIA_HORA)
        if (enMedia != null) {
            instanteRelativo = ahoraMs + 30 * 60_000L
            rec.quitar(enMedia.range)
        } else rec.buscar(EN_DURACION)?.let { m ->
            val minutos = duracionMin(m.groupValues[1], m.groupValues[2], m.groupValues[3].isNotEmpty())
            if (m.groupValues[2].startsWith("dia") || m.groupValues[2].startsWith("semana")) {
                diaRelativo = sumarDias(hoy, minutos / (24 * 60))
            } else instanteRelativo = ahoraMs + minutos * 60_000L
            rec.quitar(m.range)
        }
        if (instanteRelativo == null && diaRelativo == null && VERBO_CORRER.containsMatchIn(rec.p)) {
            rec.buscar(CORRIMIENTO)?.let { m ->
                val minutos = duracionMin(m.groupValues[1], m.groupValues[2], m.groupValues[3].isNotEmpty())
                val antes = m.groupValues[4].let { it == "mas temprano" || it == "antes" } ||
                    Regex("${B}adelant[a-z]*").containsMatchIn(rec.p)
                desplazamiento = if (antes) -minutos else minutos
                rec.quitar(m.range)
            }
        }

        // 3. Horas (con su "de la mañana/tarde/noche" pegado).
        val horas = mutableListOf<Pair<Int, HoraDicha>>()
        for (re in listOf(HORA_CON_PREFIJO, HORA_LAS_MARCA, HORA_RELOJ, HORA_MARCA)) {
            for (m in rec.todos(re)) {
                hora(m)?.let { horas += m.range.first to it }
                rec.quitar(m.range)
            }
        }
        rec.todos(MEDIODIA).forEach { m ->
            horas += m.range.first to HoraDicha(if (m.value.contains("noche")) 0 else 12 * 60, emptyList())
            rec.quitar(m.range)
        }
        if (respuesta && horas.isEmpty()) {
            HORA_SUELTA.find(rec.p.trim())?.let { m ->
                hora(m)?.let { horas += 0 to it }
                rec.quitar(rec.p.indexOf(rec.p.trim()).let { it until it + rec.p.trim().length })
            }
        }
        horas.sortBy { it.first }

        // 4. Partes del día sin hora exacta.
        var parte: ParteDelDia? = null
        var hoyPorParte = false
        rec.buscar(ESTA_PARTE)?.let { m ->
            parte = parteDe(m.groupValues[1].ifEmpty { m.groupValues[2] })
            hoyPorParte = true
            rec.quitar(m.range)
        }
        if (parte == null) rec.buscar(PARTE)?.let { m ->
            parte = parteDe(m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty())
            rec.quitar(m.range)
        }
        // "Ahorita a las 8:30": solo si la hora es ambigua y no se dijo mañana/tarde/noche. Se
        // quita del texto para que no quede en el motivo ("reunión", no "reunión ahorita").
        var ahorita = false
        if (parte == null && horas.firstOrNull()?.second?.opciones?.isNotEmpty() == true) {
            rec.buscar(AHORITA)?.let { ahorita = true; rec.quitar(it.range) }
        }

        // 5. Semanas y "el día 15".
        val proximaSemana = rec.buscar(PROXIMA_SEMANA)?.also { rec.quitar(it.range) } != null
        val estaSemana = rec.buscar(ESTA_SEMANA)?.also { rec.quitar(it.range) } != null
        val finDeSemana = rec.buscar(FIN_DE_SEMANA)?.also { rec.quitar(it.range) } != null
        var diaMs: Long? = null
        var opcionesDia = emptyList<Long>()
        rec.buscar(DIA_DEL_MES)?.let { m ->
            diaMs = diaDelMes(m.groupValues[1].toInt(), hoy)
            rec.quitar(m.range)
        }

        // 6. La fecha, con el intérprete que ya usa la app (sin las horas: esas ya se tomaron).
        val nombreDia = NOMBRE_DIA.find(rec.p)?.let { NUMERO_DIA[it.value] }
        // "El próximo martes" / "el martes que viene" dicho un martes: el de la semana siguiente.
        val proximoDia = Regex("${B}proxim[oa] (?:$DIA)|(?:$DIA) (?:que viene|proximo)$E").containsMatchIn(rec.p)
        var resto = rec.resto()
        if (diaMs == null) {
            val c = ComandoCitaVoz.cuando(rec.t, ahoraMs, Lengua.ES)
            if (c != null && c.dias.isNotEmpty()) {
                resto = c.resto
                val d = c.dias
                when {
                    d.size == 1 -> diaMs = d[0]
                    d[1] - d[0] < 8 * DIA_MS -> {
                        // "El jueves": si hoy es jueves no se sabe si es hoy o el de la otra semana.
                        if (proximaSemana && nombreDia != null) diaMs = diaEnSemanaSiguiente(hoy, nombreDia)
                        else if (proximoDia && d[0] == hoy) diaMs = d[1]
                        else if (d[0] == hoy) opcionesDia = listOf(d[0], d[1]) else diaMs = d[0]
                    }
                    else -> diaMs = if (d[0] >= hoy) d[0] else d[1]
                }
            }
        }

        // 7. Armar el momento.
        var minuto: Int? = null
        var opcionesMinuto = emptyList<Int>()
        val primera = horas.firstOrNull()?.second
        if (primera != null) {
            minuto = primera.minuto
            opcionesMinuto = primera.opciones
        }
        instanteRelativo?.let { ms ->
            diaMs = inicioDelDia(ms)
            val cal = Calendar.getInstance().apply { timeInMillis = ms }
            minuto = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            opcionesMinuto = emptyList()
        }
        diaRelativo?.let { if (diaMs == null) diaMs = it }
        if (hoyPorParte && diaMs == null && opcionesDia.isEmpty()) diaMs = hoy
        val p = parte
        if (minuto == null && opcionesMinuto.isNotEmpty() && p != null) {
            elegir(opcionesMinuto, p)?.let { minuto = it; opcionesMinuto = emptyList() }
        }
        // "Ahorita": es hoy (si no se dijo otro día) y, de las dos lecturas, la más cercana a la
        // hora del teléfono, en vez de preguntar "¿de la mañana o de la noche?".
        if (ahorita && minuto == null && opcionesMinuto.isNotEmpty()) {
            if (diaMs == null && opcionesDia.isEmpty()) diaMs = hoy
            minuto = masCercana(opcionesMinuto, diaMs ?: hoy, ahoraMs)
            opcionesMinuto = emptyList()
        }
        val momento = if (diaMs != null || opcionesDia.isNotEmpty() || minuto != null || opcionesMinuto.isNotEmpty() || p != null) {
            Momento(diaMs, opcionesDia, minuto, opcionesMinuto, p)
        } else null

        // 8. Rango para consultas.
        val dia = diaMs ?: opcionesDia.firstOrNull()
        val rango = when {
            dia != null -> Rango(dia, sumarDias(dia, 1), TipoRango.DIA)
            proximaSemana -> lunesSiguiente(hoy).let { Rango(it, sumarDias(it, 7), TipoRango.SEMANA) }
            estaSemana -> Rango(hoy, lunesSiguiente(hoy), TipoRango.SEMANA)
            finDeSemana -> finDeSemana(hoy)
            else -> null
        }
        val semanaSinDia = (proximaSemana || estaSemana || finDeSemana) && dia == null
        // "Esta semana" y "hoy" también sirven para el historial: hasta el final de hoy.
        if (rangoPasado == null) {
            if (estaSemana) rangoPasado = Rango(sumarDias(hoy, 1 - diaDeLaSemana(hoy)), sumarDias(hoy, 1), TipoRango.SEMANA)
            else if (dia == hoy) rangoPasado = diaRango(hoy)
        }

        return Resultado(
            momento, rango, horas.map { it.second }, dias, cadaHoras, cadaDias, vecesAlDia,
            desplazamiento, rangoPasado, rangoPasado?.let { it.hastaMs <= hoy } ?: false, semanaSinDia, resto.replace(Regex("\\s+"), " ").trim()
        )
    }

    // ── Horas ──

    private fun hora(m: MatchResult): HoraDicha? {
        val g = m.groupValues
        var h = g[1].toIntOrNull() ?: return null
        var min = g.getOrNull(2)?.toIntOrNull() ?: 0
        when (val y = g.getOrNull(3).orEmpty()) {
            "" -> Unit
            "media" -> min += 30
            "cuarto" -> min += 15
            else -> min += y.toIntOrNull() ?: 0
        }
        val menos = g.getOrNull(4).orEmpty()
        if (menos.isNotEmpty()) {
            val q = if (menos == "cuarto") 15 else menos.toIntOrNull() ?: 0
            h -= 1
            min = 60 - q
            if (h == 0) h = 12 // "la una menos cuarto" = 12:45
        }
        if (h !in 0..23 || min !in 0..59) return null
        val marca = g.getOrNull(5).orEmpty()
        if (marca.isNotEmpty()) return ComandoCitaVoz.minutoDelDia(h, min, marca)?.let { HoraDicha(it, emptyList()) }
        if (h == 0 || h > 12) return HoraDicha(h * 60 + min, emptyList())
        return HoraDicha(null, opciones(h, min))
    }

    /** Las dos lecturas de una hora sin "de la mañana/tarde/noche": 8 → 8:00 y 20:00; 12 → 12:00 y 0:00. */
    fun opciones(h: Int, m: Int): List<Int> =
        if (h == 12) listOf(12 * 60 + m, m) else listOf(h * 60 + m, (h + 12) * 60 + m)

    /**
     * De las lecturas de una hora ambigua en el día [diaMs], la más cercana a [ahoraMs]: la
     * próxima que todavía no llega; si ya pasaron todas, la más reciente (y luego se avisa que
     * ya pasó). "Ahorita a las 8:30" dicho a las 10 a. m. → 20:30; dicho a las 7 a. m. → 8:30.
     */
    fun masCercana(opciones: List<Int>, diaMs: Long, ahoraMs: Long): Int {
        val futuras = opciones.filter { instante(diaMs, it) > ahoraMs }
        return futuras.minByOrNull { instante(diaMs, it) }
            ?: opciones.minBy { kotlin.math.abs(instante(diaMs, it) - ahoraMs) }
    }

    /** De dos lecturas de una hora, la que cae en [parte] ("de la noche" → 20:00). */
    fun elegir(opciones: List<Int>, parte: ParteDelDia): Int? {
        val o = opciones.firstOrNull() ?: return null
        var h = (o / 60) % 12
        if (h == 0) h = 12
        return ComandoCitaVoz.minutoDelDia(h, o % 60, parte.marca)
    }

    private fun parteDe(palabra: String): ParteDelDia? = when {
        palabra.startsWith("madrugada") -> ParteDelDia.MADRUGADA
        palabra.startsWith("manan") || palabra == "temprano" -> ParteDelDia.MANANA
        palabra.startsWith("tarde") -> ParteDelDia.TARDE
        palabra.startsWith("noche") -> ParteDelDia.NOCHE
        else -> null
    }

    private fun duracionMin(cantidad: String, unidad: String, yMedia: Boolean): Int {
        val q = when (cantidad) {
            "un", "una" -> 1.0
            "media", "medio" -> 0.5
            else -> cantidad.toDoubleOrNull() ?: 0.0
        }
        val porUnidad = when {
            unidad.startsWith("minuto") -> 1
            unidad.startsWith("hora") -> 60
            unidad.startsWith("dia") -> 24 * 60
            else -> 7 * 24 * 60
        }
        return (q * porUnidad).toInt() + if (yMedia && unidad.startsWith("hora")) 30 else 0
    }

    // ── Calendario (zona horaria del teléfono) ──

    private const val DIA_MS = 24L * 60 * 60 * 1000

    fun inicioDelDia(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun instante(diaMs: Long, minuto: Int): Long = Calendar.getInstance().apply {
        timeInMillis = diaMs
        set(Calendar.HOUR_OF_DAY, minuto / 60); set(Calendar.MINUTE, minuto % 60)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun sumarDias(diaMs: Long, n: Int): Long = Calendar.getInstance().apply {
        timeInMillis = diaMs
        add(Calendar.DAY_OF_MONTH, n)
    }.timeInMillis

    /** 1 = lunes … 7 = domingo. */
    fun diaDeLaSemana(ms: Long): Int {
        val d = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.DAY_OF_WEEK)
        return ((d + 5) % 7) + 1
    }

    private fun lunesSiguiente(hoy: Long): Long = sumarDias(hoy, 8 - diaDeLaSemana(hoy))

    private fun diaEnSemanaSiguiente(hoy: Long, dia: Int): Long = sumarDias(lunesSiguiente(hoy), dia - 1)

    private fun finDeSemana(hoy: Long): Rango {
        val d = diaDeLaSemana(hoy)
        val desde = if (d >= 6) hoy else sumarDias(hoy, 6 - d)
        return Rango(desde, lunesSiguiente(hoy), TipoRango.FIN_DE_SEMANA)
    }

    /** "El día 15": este mes si todavía no pasó; si no, el mes siguiente. null si no existe. */
    private fun diaDelMes(n: Int, hoy: Long): Long? {
        if (n !in 1..31) return null
        val cal = Calendar.getInstance().apply { timeInMillis = hoy }
        if (n < cal.get(Calendar.DAY_OF_MONTH)) cal.add(Calendar.MONTH, 1)
        if (n > cal.getActualMaximum(Calendar.DAY_OF_MONTH)) return null
        cal.set(Calendar.DAY_OF_MONTH, n)
        return cal.timeInMillis
    }
}
