package com.example.unsuspiro

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/**
 * Recordatorio de una cita médica, control, vacuna, etc. Va APARTE de las medicinas: no tiene
 * dosis, ni intervalo, ni tomas, ni historial, y no usa el tono de alarma.
 *
 * @param sonoMs cuándo se mostró el aviso (0 = todavía no ha sonado).
 * @param general true si es un recordatorio general ("pagar el recibo"), no una cita: cambia
 *   solo el texto del aviso. Los JSON guardados antes no lo traen y quedan como cita (false).
 */
data class RecordatorioCita(
    val id: Long,
    val motivo: String,
    val instanteMs: Long,
    val sonoMs: Long = 0L,
    val general: Boolean = false
)

/** Lo que se entendió de "agrega alarma para el jueves, cita control general a las 8 am". */
sealed interface ComandoCita {
    /** [horaSupuesta]: no se dijo la hora y quedó la de [ComandoCitaVoz.HORA_POR_DEFECTO_MIN]. */
    data class Entendida(val motivo: String, val instanteMs: Long, val horaSupuesta: Boolean) : ComandoCita
    /** La fecha y hora dichas ya pasaron ("hoy a las 7 am" dicho a las 9). No se guarda nada. */
    data class YaPaso(val motivo: String) : ComandoCita
    /**
     * Pide una cita, consulta o vacuna pero no dijo el día ("agrega una cita a las 8"). No se
     * guarda nada y tampoco se toma como una medicina: se pide la fecha.
     */
    data class FaltaFecha(val motivo: String) : ComandoCita
}

/**
 * Reconoce por voz los recordatorios de citas y vacunas en los idiomas de la app (español,
 * inglés y portugués): día de la semana o fecha + hora + motivo. Funciones puras: se prueban
 * en ComandoCitaTest.
 *
 * - "agrega alarma para el jueves, cita control general a las 8 am"
 * - "agregar cita el 26 de noviembre a las 8 am"
 * - "add an appointment on November 26 at 8 am" / "remind me on Thursday about my check-up"
 * - "adicionar consulta no dia 26 de novembro às 8 da manhã" / "lembre-me na quinta da vacina"
 *
 * Solo responde si hay intención ("agrega", "add", "adicionar"…), una palabra de cita
 * ("cita", "appointment", "consulta", "vacuna", "vaccine", "vacina"…) y un día o fecha.
 * Una orden con "cada X horas" / "every X hours" / "a cada X horas" nunca es una cita: sigue
 * siendo de medicinas. Nada de esto crea medicinas, tomas ni registros del historial.
 */
object ComandoCitaVoz {

    /** 8:00 AM: la hora si no se dice ninguna. */
    const val HORA_POR_DEFECTO_MIN = 8 * 60

    private const val BI = """(?<![\p{L}\d])"""
    private const val BD = """(?![\p{L}\d])"""
    private fun palabra(p: String) = Regex("$BI(?:$p)$BD")

    /** Minúsculas y sin tildes: "Miércoles" → "miercoles", "amanhã" → "amanha". */
    private fun sinTildes(texto: String): String =
        java.text.Normalizer.normalize(texto.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

    /** Fecha con el nombre del mes: en qué grupo están el día, el mes y el año. */
    private class FechaMes(val regex: Regex, val iDia: Int, val iMes: Int, val iAnio: Int)

    /**
     * Las palabras de cada idioma. Cada patrón de [horas] tiene 4 grupos, en este orden:
     * hora, minutos, minutos extra ("y media", "e meia") y parte del día ("pm", "de la tarde").
     */
    private class Vocabulario(
        val intencion: Regex,
        val clave: Regex,
        /** Palabras que solo pueden ser una cita o vacuna (si falta el día, se pregunta). */
        val claveFuerte: Regex,
        val frecuencia: Regex,
        val horas: List<Regex>,
        val mediodia: Regex,
        val marcaSuelta: Regex,
        val meses: Map<String, Int>,
        val fechasMes: List<FechaMes>,
        /** "14/12": día/mes (es, pt) o mes/día (en, como en EE. UU.). */
        val fechaNumerica: Regex,
        val mesPrimero: Boolean,
        val relativa: Regex,
        /** "hoy", "tomorrow", "depois de amanha" (sin tildes) → días desde hoy. */
        val relativos: Map<String, Int>,
        val diasSemana: List<Regex>,
        /** Nombre del día sin tildes ni "-feira" → día de [Calendar]. */
        val dias: Map<String, Int>,
        val numeros: Map<String, Int>,
        val prepararExtra: (String) -> String,
        val palabrasOrden: Regex,
        val conectores: Set<String>,
        val normalizarMotivo: (String) -> String
    )

    private fun alternativas(claves: Collection<String>) = claves.sortedByDescending { it.length }.joinToString("|")

    // ---- Español ---------------------------------------------------------------------------

    private val MESES_ES = mapOf(
        "enero" to 1, "febrero" to 2, "marzo" to 3, "abril" to 4, "mayo" to 5, "junio" to 6,
        "julio" to 7, "agosto" to 8, "septiembre" to 9, "setiembre" to 9, "octubre" to 10,
        "noviembre" to 11, "diciembre" to 12
    )
    private val MES_ES = alternativas(MESES_ES.keys)
    private const val DIA_ES = "lunes|martes|mi[eé]rcoles|jueves|viernes|s[aá]bado|domingo"
    private const val MARCA_ES = "am|pm|de\\s+la\\s+ma[ñn]ana|en\\s+la\\s+ma[ñn]ana|por\\s+la\\s+ma[ñn]ana|" +
        "de\\s+la\\s+tarde|en\\s+la\\s+tarde|por\\s+la\\s+tarde|de\\s+la\\s+noche|en\\s+la\\s+noche|" +
        "por\\s+la\\s+noche|de\\s+la\\s+madrugada|del\\s+mediod[ií]a"

    private val TILDES_ES = mapOf(
        "medica" to "médica", "medico" to "médico", "medicas" to "médicas", "medicos" to "médicos",
        "vacunacion" to "vacunación", "odontologo" to "odontólogo", "odontologa" to "odontóloga",
        "examenes" to "exámenes", "ecografia" to "ecografía", "revision" to "revisión",
        "optometria" to "optometría", "cardiologo" to "cardiólogo", "ginecologo" to "ginecólogo",
        "dermatologo" to "dermatólogo", "psicologo" to "psicólogo"
    )

    /**
     * "cita control general" → "cita médica de control general"; "cita" → "cita médica";
     * "con el dentista" → "cita con el dentista"; vacío → "" (se usa el texto genérico).
     */
    private fun motivoEspanol(motivo: String): String {
        var m = motivo.trim().split(' ').filter { it.isNotEmpty() }.joinToString(" ") { TILDES_ES[it] ?: it }
        if (m.isEmpty()) return ""
        if (m.startsWith("con ")) m = "cita $m"
        return when {
            m == "cita" || m == "citas" -> "cita médica"
            // "cita vacuna de la influenza" → "cita de vacuna de la influenza".
            m.startsWith("cita vacuna") -> "cita de " + m.removePrefix("cita ").trim()
            Regex("""^cita\s+(?!médica|con\s|de\s|del\s|para\s|en\s|a\s)(.+)$""").matches(m) ->
                "cita médica de " + m.removePrefix("cita ").trim()
            else -> m
        }
    }

    private val ES = Vocabulario(
        intencion = palabra(
            "agrega(?:r|me|le)?|añad(?:e|ir|eme)|anad(?:e|ir|eme)|pon(?:er|me|erme|le)?|programa(?:r|me|le)?|" +
                "crea(?:r|me)?|recu[eé]rda(?:me|le)|recordar(?:me|le)?|agenda(?:r|me)?|guarda(?:r|me)?|" +
                "apunta(?:r|me)?|anota(?:r|me)?|activa(?:r|me)?"
        ),
        clave = palabra(
            "alarmas?|recordatorios?|avisos?|citas?|vacunas?|vacunaci[oó]n|control(?:es)?|consultas?|" +
                "m[eé]dic[oa]s?|doctor(?:a)?|ex[aá]men(?:es)?|odont[oó]log[oa]|dentista|terapias?|chequeos?|" +
                "laboratorio|ecograf[ií]a|especialista|pediatra"
        ),
        claveFuerte = palabra("citas?|vacunas?|vacunaci[oó]n|consultas?|chequeos?"),
        frecuencia = Regex("""${BI}cada\s+(?:\d+|una?)\s*(?:horas?|h|minutos?|d[ií]as?)$BD"""),
        horas = listOf(
            // "a las 8", "a las 8:30 pm", "a las 3 y media de la tarde", "a la 1".
            Regex(
                "$BI(?:a|para|desde)\\s+las?\\s+(\\d{1,2})(?::(\\d{2}))?(?:\\s+y\\s+(media|cuarto|\\d{1,2}))?" +
                    "(?:\\s+en\\s+punto)?(?:\\s*($MARCA_ES))?$BD"
            ),
            Regex("$BI" + "alas\\s+(\\d{1,2})(?::(\\d{2}))?()(?:\\s*($MARCA_ES))?$BD"),
            // "8:00", "15:30", "8:00 am".
            Regex("""(?<![\d/:])(\d{1,2}):(\d{2})(?![\d/:])()(?:\s*($MARCA_ES))?$BD"""),
            // "8 am", "3 de la tarde".
            Regex("""(?<![\d/:])(\d{1,2})()(?:\s+y\s+(media|cuarto))?\s*($MARCA_ES)$BD""")
        ),
        mediodia = Regex("""$BI(?:a\s+|al\s+)?mediod[ií]a$BD"""),
        marcaSuelta = Regex("""$BI(?:de|en|por)\s+la\s+(?:ma[ñn]ana|tarde|noche|madrugada)$BD"""),
        meses = MESES_ES,
        fechasMes = listOf(
            // "el jueves 14 de diciembre", "14 de diciembre de 2026".
            FechaMes(
                Regex("$BI(?:el\\s+)?(?:(?:$DIA_ES)\\s+)?(\\d{1,2})\\s+de\\s+($MES_ES)(?:\\s+(?:de|del)\\s+(\\d{4}))?$BD"),
                1, 2, 3
            ),
            // "diciembre 14".
            FechaMes(Regex("$BI(?:el\\s+)?($MES_ES)\\s+(\\d{1,2})()$BD"), 2, 1, 3)
        ),
        fechaNumerica = Regex("$BI(?:el\\s+)?(?:(?:$DIA_ES)\\s+)?(?<![\\d/])(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?(?![\\d/])"),
        mesPrimero = false,
        relativa = Regex("$BI(?:para\\s+)?(pasado\\s+ma[ñn]ana|ma[ñn]ana|hoy)$BD"),
        relativos = mapOf("hoy" to 0, "manana" to 1, "pasado manana" to 2),
        // "el jueves", "el próximo lunes", "este viernes", "el martes que viene".
        diasSemana = listOf(
            Regex("$BI(?:(?:el|este|esta)\\s+)?(?:pr[oó]xim[oa]\\s+)?($DIA_ES)(?:\\s+(?:que\\s+viene|pr[oó]ximo))?$BD")
        ),
        dias = mapOf(
            "lunes" to Calendar.MONDAY, "martes" to Calendar.TUESDAY, "miercoles" to Calendar.WEDNESDAY,
            "jueves" to Calendar.THURSDAY, "viernes" to Calendar.FRIDAY, "sabado" to Calendar.SATURDAY,
            "domingo" to Calendar.SUNDAY
        ),
        numeros = linkedMapOf(
            "treinta y una" to 31, "treinta y uno" to 31, "treinta" to 30,
            "veintinueve" to 29, "veintiocho" to 28, "veintisiete" to 27, "veintiséis" to 26, "veintiseis" to 26,
            "veinticinco" to 25, "veinticuatro" to 24, "veintitrés" to 23, "veintitres" to 23,
            "veintidós" to 22, "veintidos" to 22, "veintiuno" to 21, "veintiún" to 21, "veintiun" to 21,
            "veinte" to 20, "diecinueve" to 19, "dieciocho" to 18, "diecisiete" to 17, "dieciséis" to 16,
            "dieciseis" to 16, "quince" to 15, "catorce" to 14, "trece" to 13, "doce" to 12, "once" to 11,
            "diez" to 10, "nueve" to 9, "ocho" to 8, "siete" to 7, "seis" to 6, "cinco" to 5,
            "cuatro" to 4, "tres" to 3, "dos" to 2
        ),
        prepararExtra = { texto ->
            var t = texto.replace(Regex("""(las?\s+\d{1,2})\.(\d{2})(?!\d)"""), "$1:$2")
            // "a la una" / "el uno de enero": solo ahí "una"/"uno" es un número (no en "una cita").
            t = t.replace(Regex("""$BI(a|para|desde)\s+la\s+una$BD"""), "$1 la 1")
            t = t.replace(Regex("""$BI(?:un[oa]|primero)\s+de\s+($MES_ES)$BD"""), "1 de $1")
            t
        },
        palabrasOrden = palabra("(?:una?\\s+|el\\s+|la\\s+)?(?:nueva\\s+)?(?:alarma|recordatorio|aviso)s?"),
        conectores = setOf(
            "para", "de", "del", "el", "la", "los", "las", "un", "una", "que", "tengo", "tienes", "tiene",
            "hay", "a", "al", "y", "por", "en", "me", "le", "sobre", "este", "esta", "e", "o"
        ),
        normalizarMotivo = ::motivoEspanol
    )

    // ---- Inglés ----------------------------------------------------------------------------

    private val MESES_EN = mapOf(
        "january" to 1, "february" to 2, "march" to 3, "april" to 4, "may" to 5, "june" to 6,
        "july" to 7, "august" to 8, "september" to 9, "october" to 10, "november" to 11, "december" to 12,
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "jun" to 6, "jul" to 7, "aug" to 8,
        "sept" to 9, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12
    )
    private val MES_EN = alternativas(MESES_EN.keys)
    private const val DIA_EN = "monday|tuesday|wednesday|thursday|friday|saturday|sunday"
    private const val MARCA_EN = "am|pm|in\\s+the\\s+morning|in\\s+the\\s+afternoon|in\\s+the\\s+evening|at\\s+night|tonight"
    private const val SUFIJO_ORDINAL = "(?:st|nd|rd|th)?"

    private val UNIDADES_EN = listOf("", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
    private val ORDINALES_UNIDAD_EN = listOf("", "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth")

    /** "twenty one" → 21 … "two" → 2. "one" solo se convierte en "at one" (ver prepararExtra del inglés). */
    private val NUMEROS_EN: Map<String, Int> = LinkedHashMap<String, Int>().apply {
        put("thirty one", 31)
        put("thirty", 30)
        for (u in 9 downTo 1) put("twenty ${UNIDADES_EN[u]}", 20 + u)
        put("twenty", 20)
        listOf(
            "nineteen" to 19, "eighteen" to 18, "seventeen" to 17, "sixteen" to 16, "fifteen" to 15,
            "fourteen" to 14, "thirteen" to 13, "twelve" to 12, "eleven" to 11, "ten" to 10
        ).forEach { (w, n) -> put(w, n) }
        for (u in 9 downTo 2) put(UNIDADES_EN[u], u)
    }

    /** "twenty sixth" → 26, "first" → 1: solo junto a un mes ("November twenty sixth"). */
    private val ORDINALES_EN: Map<String, Int> = LinkedHashMap<String, Int>().apply {
        put("thirty first", 31)
        put("thirtieth", 30)
        for (u in 9 downTo 1) put("twenty ${ORDINALES_UNIDAD_EN[u]}", 20 + u)
        put("twentieth", 20)
        listOf(
            "nineteenth" to 19, "eighteenth" to 18, "seventeenth" to 17, "sixteenth" to 16, "fifteenth" to 15,
            "fourteenth" to 14, "thirteenth" to 13, "twelfth" to 12, "eleventh" to 11, "tenth" to 10
        ).forEach { (w, n) -> put(w, n) }
        for (u in 9 downTo 1) put(ORDINALES_UNIDAD_EN[u], u)
    }

    /**
     * "Remember that today you have …": "doctor appointment" → "a doctor appointment",
     * "appointment" → "a doctor's appointment", "my check up" → "your check up",
     * "with the dentist" → "an appointment with the dentist".
     */
    private fun motivoIngles(motivo: String): String {
        var m = motivo.trim().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
        if (m.isEmpty()) return ""
        if (m.startsWith("with ")) return "an appointment $m"
        if (m == "appointment" || m == "appointments" || m == "appt") return "a doctor's appointment"
        if (m.startsWith("my ")) return "your " + m.removePrefix("my ")
        val primera = m.substringBefore(' ')
        if (primera in setOf("a", "an", "the", "your")) return m
        // Sin artículo si es plural ("vaccines"), con "an" ante vocal ("an eye exam").
        val plural = primera.endsWith("s") && !primera.endsWith("ss") && !primera.endsWith("'s")
        if (plural) return m
        m = (if (primera.first() in "aeiou") "an " else "a ") + m
        return m
    }

    private val EN = Vocabulario(
        intencion = palabra("add(?:ing)?|set(?:\\s+up)?|create|schedule|remind(?:\\s+me)?|put|save|make|book|note"),
        clave = palabra(
            "alarms?|reminders?|appointments?|appt|doctor(?:'s|s)?|dr|check\\s?-?\\s?ups?|checkups?|vaccines?|" +
                "vaccinations?|shots?|consultations?|dentist(?:'s)?|exams?|visits?|therapy|lab|tests?|" +
                "follow\\s?-?\\s?ups?|pediatrician|specialist"
        ),
        claveFuerte = palabra("appointments?|appt|vaccines?|vaccinations?|check\\s?-?\\s?ups?|checkups?|flu\\s+shot"),
        frecuencia = Regex("""${BI}every\s+(?:\d+\s*)?(?:hours?|h|minutes?|days?)$BD"""),
        horas = listOf(
            // "at 8", "at 8:30 pm", "at 8 30 am", "at 8 o'clock in the morning".
            Regex(
                "$BI(?:at|by)\\s+(\\d{1,2})(?:(?::|\\s+)(\\d{2}))?()(?:\\s+o['’]?\\s?clock)?(?:\\s*($MARCA_EN))?$BD"
            ),
            Regex("""(?<![\d/:])(\d{1,2}):(\d{2})(?![\d/:])()(?:\s*($MARCA_EN))?$BD"""),
            Regex("""(?<![\d/:])(\d{1,2})()()(?:\s+o['’]?\s?clock)?\s*($MARCA_EN)$BD""")
        ),
        mediodia = Regex("""$BI(?:at\s+)?(?:noon|midday)$BD"""),
        marcaSuelta = Regex("""$BI(?:in\s+the\s+(?:morning|afternoon|evening)|at\s+night|tonight)$BD"""),
        meses = MESES_EN,
        fechasMes = listOf(
            // "November 26", "on Thursday November 26th 2026", "Dec 14".
            FechaMes(
                Regex("$BI(?:on\\s+)?(?:(?:$DIA_EN)\\s+)?($MES_EN)\\s+(?:the\\s+)?(\\d{1,2})$SUFIJO_ORDINAL(?:\\s+(\\d{4}))?$BD"),
                2, 1, 3
            ),
            // "26 November", "the 26th of November".
            FechaMes(
                Regex("$BI(?:on\\s+)?(?:(?:$DIA_EN)\\s+)?(?:the\\s+)?(\\d{1,2})$SUFIJO_ORDINAL\\s+(?:of\\s+)?($MES_EN)(?:\\s+(\\d{4}))?$BD"),
                1, 2, 3
            )
        ),
        fechaNumerica = Regex("$BI(?:on\\s+)?(?:(?:$DIA_EN)\\s+)?(?<![\\d/])(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?(?![\\d/])"),
        mesPrimero = true,
        relativa = Regex("$BI(?:for\\s+|on\\s+)?((?:the\\s+)?day\\s+after\\s+tomorrow|tomorrow|today)$BD"),
        relativos = mapOf("today" to 0, "tomorrow" to 1, "day after tomorrow" to 2, "the day after tomorrow" to 2),
        // "Thursday", "on Thursday", "this Friday", "next Monday".
        diasSemana = listOf(Regex("$BI(?:on\\s+)?(?:(?:this|next|coming)\\s+)?($DIA_EN)(?:\\s+next\\s+week)?$BD")),
        dias = mapOf(
            "monday" to Calendar.MONDAY, "tuesday" to Calendar.TUESDAY, "wednesday" to Calendar.WEDNESDAY,
            "thursday" to Calendar.THURSDAY, "friday" to Calendar.FRIDAY, "saturday" to Calendar.SATURDAY,
            "sunday" to Calendar.SUNDAY
        ),
        numeros = NUMEROS_EN,
        prepararExtra = { texto ->
            // "twenty-one", "twenty-sixth": con espacio, como los demás números.
            var t = texto.replace(Regex("""(\p{L})-(\p{L})"""), "$1 $2")
            ORDINALES_EN.forEach { (w, n) ->
                val ord = Regex.escape(w)
                t = t.replace(Regex("$BI($MES_EN)\\s+(?:the\\s+)?$ord$BD"), "$1 $n")
                t = t.replace(Regex("$BI(?:the\\s+)?$ord\\s+of\\s+($MES_EN)$BD"), "$n of $1")
            }
            t.replace(Regex("""$BI(at|by)\s+one$BD"""), "$1 1")
        },
        palabrasOrden = palabra("(?:(?:an?|the|new)\\s+)*(?:alarms?|reminders?)"),
        conectores = setOf(
            "for", "on", "at", "the", "a", "an", "to", "about", "my", "i", "have", "has", "that", "of",
            "in", "and", "me", "it", "is", "there", "please", "up"
        ),
        normalizarMotivo = ::motivoIngles
    )

    // ---- Portugués -------------------------------------------------------------------------

    private val MESES_PT = mapOf(
        "janeiro" to 1, "fevereiro" to 2, "março" to 3, "marco" to 3, "abril" to 4, "maio" to 5,
        "junho" to 6, "julho" to 7, "agosto" to 8, "setembro" to 9, "outubro" to 10,
        "novembro" to 11, "dezembro" to 12
    )
    private val MES_PT = alternativas(MESES_PT.keys)
    private const val FEIRA = "(?:\\s*-?\\s*feira)"
    /** Con "-feira", o sábado/domingo: siempre son un día. */
    private const val DIA_PT_LARGO = "segunda$FEIRA|ter[cç]a$FEIRA|quarta$FEIRA|quinta$FEIRA|sexta$FEIRA|s[aá]bado|domingo"
    /** "segunda", "quinta" a secas: solo con "na"/"nesta"… ("a segunda dose" no es un día). */
    private const val DIA_PT_CORTO = "segunda|ter[cç]a|quarta|quinta|sexta"
    private const val MARCA_PT = "am|pm|da\\s+manh[aã]|de\\s+manh[aã]|pela\\s+manh[aã]|da\\s+tarde|[àa]\\s+tarde|" +
        "pela\\s+tarde|da\\s+noite|[àa]\\s+noite|pela\\s+noite|da\\s+madrugada|do\\s+meio\\s*-?\\s*dia"

    private val TILDES_PT = mapOf(
        "medica" to "médica", "medico" to "médico", "vacinacao" to "vacinação", "revisao" to "revisão",
        "laboratorio" to "laboratório", "odontologo" to "odontólogo", "cardiologista" to "cardiologista"
    )

    /** "consulta" → "uma consulta médica"; "com o dentista" → "uma consulta com o dentista". */
    private fun motivoPortugues(motivo: String): String {
        var m = motivo.trim().split(' ').filter { it.isNotEmpty() }.joinToString(" ") { TILDES_PT[it] ?: it }
        if (m.isEmpty()) return ""
        if (m.startsWith("com ")) m = "consulta $m"
        return when {
            m == "consulta" || m == "consultas" -> "uma consulta médica"
            m.startsWith("consulta") -> "uma $m"
            m.startsWith("vacina") -> "a $m"
            else -> m
        }
    }

    private val PREFIJO_DIA_PT = "(?:na|no|nesta|neste|nessa|nesse|para\\s+a|para\\s+o|pra|pro|em)"

    private val PT = Vocabulario(
        intencion = palabra(
            "adiciona(?:r)?|adicione|acrescenta(?:r)?|acrescente|coloca(?:r)?|coloque|p[oõ]e|cria(?:r)?|crie|" +
                "programa(?:r)?|programe|agenda(?:r)?|agende|lembra(?:r)?|lembre(?:\\s*-?\\s*me)?|me\\s+lembra|" +
                "anota(?:r)?|anote|marca(?:r)?|marque|salva(?:r)?|salve|bota(?:r)?|bote"
        ),
        clave = palabra(
            "alarmes?|lembretes?|avisos?|consultas?|vacinas?|vacina[cç][aã]o|exames?|m[eé]dic[oa]s?|doutor(?:a)?|" +
                "dr|dentista|retorno|check\\s?-?\\s?up|terapia|laborat[oó]rio|pediatra|especialista|revis[aã]o"
        ),
        claveFuerte = palabra("consultas?|vacinas?|vacina[cç][aã]o|exames?|retorno"),
        frecuencia = Regex(
            """$BI(?:a\s+)?cada\s+(?:\d+\s*)?(?:horas?|h|minutos?|dias?)$BD|${BI}de\s+\d+\s+em\s+\d+\s+horas?$BD"""
        ),
        horas = listOf(
            // "às 8", "às 8h30", "às 8:30 da manhã", "às 3 e meia da tarde", "às 8 horas".
            Regex(
                "$BI(?:[àa]s|para\\s+as|pras|at[eé]\\s+as)\\s+(\\d{1,2})(?:(?::|h)(\\d{2})?)?" +
                    "(?:\\s+e\\s+(meia|\\d{1,2}))?(?:\\s*horas?)?(?:\\s*($MARCA_PT))?$BD"
            ),
            // "8:30", "8h30".
            Regex("""(?<![\d/:])(\d{1,2})(?::|h)(\d{2})(?![\d/:])()(?:\s*($MARCA_PT))?$BD"""),
            // "8 da manhã", "3 e meia da tarde".
            Regex("""(?<![\d/:])(\d{1,2})h?()(?:\s+e\s+(meia))?(?:\s*horas?)?\s*($MARCA_PT)$BD"""),
            // "8h".
            Regex("""(?<![\d/:])(\d{1,2})h()()()$BD""")
        ),
        mediodia = Regex("""$BI(?:ao\s+)?meio\s*-?\s*dia$BD"""),
        marcaSuelta = Regex("""$BI(?:de|da|pela|[àa]|na)\s+(?:manh[aã]|tarde|noite|madrugada)$BD"""),
        meses = MESES_PT,
        fechasMes = listOf(
            // "26 de novembro", "no dia 26 de novembro de 2026".
            FechaMes(
                Regex("$BI(?:(?:no|para\\s+o|pro|em)\\s+)?(?:dia\\s+)?(\\d{1,2})\\s+de\\s+($MES_PT)(?:\\s+de\\s+(\\d{4}))?$BD"),
                1, 2, 3
            )
        ),
        fechaNumerica = Regex("$BI(?:(?:no|para\\s+o|pro|em)\\s+)?(?:dia\\s+)?(?<![\\d/])(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?(?![\\d/])"),
        mesPrimero = false,
        relativa = Regex("$BI(?:para\\s+|pra\\s+)?(depois\\s+de\\s+amanh[aã]|amanh[aã]|hoje)$BD"),
        relativos = mapOf("hoje" to 0, "amanha" to 1, "depois de amanha" to 2),
        diasSemana = listOf(
            Regex("$BI(?:$PREFIJO_DIA_PT\\s+)?(?:pr[oó]xim[oa]\\s+)?($DIA_PT_LARGO)$BD"),
            Regex("$BI$PREFIJO_DIA_PT\\s+(?:pr[oó]xim[oa]\\s+)?($DIA_PT_CORTO)$BD")
        ),
        dias = mapOf(
            "segunda" to Calendar.MONDAY, "terca" to Calendar.TUESDAY, "quarta" to Calendar.WEDNESDAY,
            "quinta" to Calendar.THURSDAY, "sexta" to Calendar.FRIDAY, "sabado" to Calendar.SATURDAY,
            "domingo" to Calendar.SUNDAY
        ),
        numeros = linkedMapOf(
            "trinta e uma" to 31, "trinta e um" to 31, "trinta" to 30,
            "vinte e nove" to 29, "vinte e oito" to 28, "vinte e sete" to 27, "vinte e seis" to 26,
            "vinte e cinco" to 25, "vinte e quatro" to 24, "vinte e três" to 23, "vinte e tres" to 23,
            "vinte e duas" to 22, "vinte e dois" to 22, "vinte e uma" to 21, "vinte e um" to 21, "vinte" to 20,
            "dezenove" to 19, "dezanove" to 19, "dezoito" to 18, "dezessete" to 17, "dezassete" to 17,
            "dezesseis" to 16, "dezasseis" to 16, "quinze" to 15, "catorze" to 14, "quatorze" to 14,
            "treze" to 13, "doze" to 12, "onze" to 11, "dez" to 10, "nove" to 9, "oito" to 8, "sete" to 7,
            "seis" to 6, "cinco" to 5, "quatro" to 4, "três" to 3, "tres" to 3, "duas" to 2, "dois" to 2
        ),
        prepararExtra = { texto ->
            // "à uma" / "primeiro de janeiro": solo ahí "uma"/"um" es un número (no en "uma consulta").
            var t = texto.replace(Regex("""$BI(?:[àa]s?|para\s+as|pras)\s+uma$BD"""), "às 1")
            t = t.replace(Regex("""$BI(?:um|primeiro)\s+de\s+($MES_PT)$BD"""), "1 de $1")
            t
        },
        palabrasOrden = palabra("(?:(?:um|uma|o|a|novo|nova)\\s+)*(?:alarmes?|lembretes?|avisos?)"),
        conectores = setOf(
            "para", "pra", "pro", "de", "do", "da", "dos", "das", "o", "a", "os", "as", "um", "uma", "que",
            "tenho", "tem", "no", "na", "em", "e", "me", "sobre", "dia", "ao", "à"
        ),
        normalizarMotivo = ::motivoPortugues
    )

    private fun vocabulario(lengua: Lengua): Vocabulario = when (lengua) {
        Lengua.ES -> ES
        Lengua.EN -> EN
        Lengua.PT -> PT
    }

    // ---- Análisis común --------------------------------------------------------------------

    /** Minúsculas, "a. m." → "am", "14-12" → "14/12", sin signos y con los números en dígitos. Conserva las tildes. */
    internal fun preparar(texto: String, lengua: Lengua = Lengua.ES): String {
        val v = vocabulario(lengua)
        var t = texto.lowercase(Locale.ROOT)
        t = t.replace(Regex("""(?<!\p{L})a\.?\s?m\.?(?!\p{L})"""), " am ")
        t = t.replace(Regex("""(?<!\p{L})p\.?\s?m\.?(?!\p{L})"""), " pm ")
        t = t.replace(Regex("""(\d)\s*-\s*(\d)"""), "$1/$2")
        // "8.30 am" → "8:30 am".
        t = t.replace(Regex("""(?<![\d/])(\d{1,2})\.(\d{2})(?=\s*(?:am|pm)(?!\p{L}))"""), "$1:$2")
        t = v.prepararExtra(t)
        t = t.replace(Regex("""[,;!?¿¡"“”«»()\[\].]"""), " ")
        v.numeros.forEach { (w, n) -> t = t.replace(Regex("$BI${Regex.escape(w)}$BD"), n.toString()) }
        return t.replace(Regex("""\s+"""), " ").trim()
    }

    /** Hora y minutos dichos → minuto del día. null si no es una hora válida. */
    internal fun minutoDelDia(h: Int, m: Int, marca: String?): Int? {
        if (h !in 0..23 || m !in 0..59) return null
        val k = marca?.let(::sinTildes).orEmpty()
        val noche = listOf("noche", "noite", "night").any { k.endsWith(it) } || k == "tonight"
        val pm = k == "pm" || noche || listOf("tarde", "afternoon", "evening").any { k.endsWith(it) }
        val am = k == "am" || listOf("manana", "manha", "madrugada", "morning").any { k.endsWith(it) }
        val mediodia = k.contains("mediodia") || k.contains("meio") || k.contains("noon")
        val hora = when {
            h > 12 -> h // 24 horas: "15:30"
            mediodia -> 12
            noche && h == 12 -> 0
            pm -> if (h < 12) h + 12 else 12
            am -> if (h == 12) 0 else h
            // Sin "am/pm": de 1 a 6 se entiende de la tarde (las citas casi nunca son de madrugada).
            h in 1..6 -> h + 12
            else -> h
        }
        return hora * 60 + m
    }

    private fun minutosExtra(texto: String?): Int = when (texto) {
        null, "" -> 0
        "media", "meia" -> 30
        "cuarto" -> 15
        else -> texto.toIntOrNull() ?: 0
    }

    private class Hallazgo(val minuto: Int, val rango: IntRange)

    private fun buscarHora(t: String, v: Vocabulario): Hallazgo? {
        for (r in v.horas) {
            val m = r.find(t) ?: continue
            val g = m.groupValues
            val minutos = (g[2].toIntOrNull() ?: 0) + minutosExtra(g[3])
            minutoDelDia(g[1].toInt(), minutos, g[4].ifEmpty { null })?.let { return Hallazgo(it, m.range) }
        }
        v.mediodia.find(t)?.let { return Hallazgo(12 * 60, it.range) }
        return null
    }

    /** Fecha encontrada: el día (a las 00:00) y si se puede pasar al año siguiente. */
    private class Fecha(val cal: Calendar, val rango: IntRange, val tipo: Tipo)
    private enum class Tipo { DIA_SEMANA, FECHA_SIN_ANIO, FECHA_CON_ANIO, RELATIVA }

    private fun inicioDelDia(ms: Long): Calendar = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }

    /** Día/mes/año → Calendar a las 00:00; null si la fecha no existe (31 de febrero). */
    private fun fechaValida(dia: Int, mes: Int, anio: Int): Calendar? = try {
        Calendar.getInstance().apply {
            isLenient = false
            clear()
            set(anio, mes - 1, dia, 0, 0, 0)
            timeInMillis // valida
        }
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun anio(texto: String?, actual: Int): Int? = when {
        texto.isNullOrEmpty() -> null
        texto.length == 2 -> 2000 + texto.toInt()
        texto.length == 4 -> texto.toInt()
        else -> null
    }.takeIf { it == null || it >= actual - 1 }

    private fun conAnio(cal: Calendar, rango: IntRange, a: Int?) =
        Fecha(cal, rango, if (a != null) Tipo.FECHA_CON_ANIO else Tipo.FECHA_SIN_ANIO)

    private fun buscarFecha(t: String, ahoraMs: Long, v: Vocabulario): Fecha? {
        val hoy = inicioDelDia(ahoraMs)
        val anioActual = hoy.get(Calendar.YEAR)
        for (f in v.fechasMes) {
            val m = f.regex.find(t) ?: continue
            val g = m.groupValues
            val mes = v.meses[g[f.iMes]] ?: continue
            val a = anio(g[f.iAnio], anioActual)
            val cal = fechaValida(g[f.iDia].toInt(), mes, a ?: anioActual) ?: return null
            return conAnio(cal, m.range, a)
        }
        v.fechaNumerica.find(t)?.let { m ->
            val p = m.groupValues[1].toInt()
            val s = m.groupValues[2].toInt()
            // En inglés va primero el mes ("12/14"); si el primero no puede ser mes, es el día.
            val (dia, mes) = when {
                v.mesPrimero && p <= 12 -> s to p
                !v.mesPrimero && s > 12 && p <= 12 -> s to p
                else -> p to s
            }
            val a = anio(m.groupValues[3], anioActual)
            val cal = fechaValida(dia, mes, a ?: anioActual) ?: return null
            return conAnio(cal, m.range, a)
        }
        v.relativa.find(t)?.let { m ->
            val dias = v.relativos[sinTildes(m.groupValues[1])] ?: 0
            return Fecha((hoy.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, dias) }, m.range, Tipo.RELATIVA)
        }
        for (r in v.diasSemana) {
            val m = r.find(t) ?: continue
            val nombre = sinTildes(m.groupValues[1]).replace(Regex("""\s*-?\s*feira$"""), "")
            val objetivo = v.dias[nombre] ?: continue
            val faltan = (objetivo - hoy.get(Calendar.DAY_OF_WEEK) + 7) % 7
            return Fecha((hoy.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, faltan) }, m.range, Tipo.DIA_SEMANA)
        }
        return null
    }

    /**
     * Interpreta la frase en el idioma del teléfono. null si no es un recordatorio de cita (así
     * la orden sigue su camino normal: medicinas, eliminar, exportar…).
     */
    fun interpretar(texto: String, ahoraMs: Long, lengua: Lengua = Lengua.ES): ComandoCita? {
        val v = vocabulario(lengua)
        val t = preparar(texto, lengua)
        if (!v.intencion.containsMatchIn(t) || !v.clave.containsMatchIn(t) || v.frecuencia.containsMatchIn(t)) return null

        // La hora primero: así "de la mañana" no se confunde con "mañana" (el día).
        val hora = buscarHora(t, v)
        val sinHora = hora?.let { t.replaceRange(it.rango, " ") } ?: t
        val sinMarcas = v.marcaSuelta.replace(sinHora, " ")
        val fecha = buscarFecha(sinMarcas, ahoraMs, v)
            // Es una cita o vacuna pero sin día: se pregunta (nunca se guarda como medicina).
            ?: return if (v.claveFuerte.containsMatchIn(t)) ComandoCita.FaltaFecha(limpiarMotivo(sinMarcas, v)) else null
        val motivo = limpiarMotivo(sinMarcas.replaceRange(fecha.rango, " "), v)

        val minuto = hora?.minuto ?: HORA_POR_DEFECTO_MIN
        val cal = (fecha.cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, minuto / 60)
            set(Calendar.MINUTE, minuto % 60)
        }
        if (cal.timeInMillis <= ahoraMs) {
            when (fecha.tipo) {
                // "el jueves" dicho un jueves después de la hora: el de la próxima semana.
                Tipo.DIA_SEMANA -> cal.add(Calendar.DAY_OF_MONTH, 7)
                // "14 de diciembre" ya pasado este año: el del año siguiente (si no es hoy mismo).
                Tipo.FECHA_SIN_ANIO -> if (cal.timeInMillis < inicioDelDia(ahoraMs).timeInMillis) cal.add(Calendar.YEAR, 1)
                else -> Unit
            }
            if (cal.timeInMillis <= ahoraMs) return ComandoCita.YaPaso(motivo)
        }
        return ComandoCita.Entendida(motivo, cal.timeInMillis, horaSupuesta = hora == null)
    }

    /**
     * Fecha y hora dichas en una frase cualquiera, para los recordatorios generales
     * ([ComandoRecordatorioGeneralVoz]). Usa las mismas reglas que las citas.
     *
     * @param instanteMs null si la fecha (y hora) dichas ya pasaron.
     * @param pasadoAManana solo se dijo la hora, ya pasó hoy y quedó para mañana.
     * @param resto la frase preparada (minúsculas, con tildes) sin la fecha ni la hora.
     */
    internal class Cuando(
        val instanteMs: Long?,
        val horaSupuesta: Boolean,
        val pasadoAManana: Boolean,
        val resto: String,
        /** Días (a las 00:00) que puede significar la fecha dicha; vacío si no se dijo fecha. */
        val dias: List<Long> = emptyList(),
        /** Minuto del día dicho; null si no se dijo hora. */
        val minutoDicho: Int? = null
    ) {
        /** true si [ms] cae en la fecha y la hora dichas (lo que no se dijo no filtra). */
        fun coincide(ms: Long): Boolean {
            val cal = Calendar.getInstance().apply { timeInMillis = ms }
            val minuto = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            if (minutoDicho != null && minuto != minutoDicho) return false
            if (dias.isEmpty()) return true
            cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis in dias
        }
    }

    /** null si la frase no dice ni fecha ni hora. */
    internal fun cuando(texto: String, ahoraMs: Long, lengua: Lengua): Cuando? {
        val v = vocabulario(lengua)
        val t = preparar(texto, lengua)
        val hora = buscarHora(t, v)
        val sinHora = hora?.let { t.replaceRange(it.rango, " ") } ?: t
        val sinMarcas = v.marcaSuelta.replace(sinHora, " ")
        val fecha = buscarFecha(sinMarcas, ahoraMs, v)
        if (hora == null && fecha == null) return null
        val resto = (fecha?.let { sinMarcas.replaceRange(it.rango, " ") } ?: sinMarcas)
            .replace(Regex("""\s+"""), " ").trim()

        if (fecha == null) {
            // Solo la hora: hoy; si ya pasó, mañana (y se avisa).
            val minutoHora = hora!!.minuto
            val cal = inicioDelDia(ahoraMs).apply {
                set(Calendar.HOUR_OF_DAY, minutoHora / 60)
                set(Calendar.MINUTE, minutoHora % 60)
            }
            val manana = cal.timeInMillis <= ahoraMs
            if (manana) cal.add(Calendar.DAY_OF_MONTH, 1)
            return Cuando(cal.timeInMillis, horaSupuesta = false, pasadoAManana = manana, resto = resto, minutoDicho = minutoHora)
        }

        // "El jueves" puede ser hoy o el de la otra semana; "14 de diciembre", este año o el siguiente.
        val dias = listOfNotNull(
            fecha.cal.timeInMillis,
            if (fecha.tipo == Tipo.DIA_SEMANA) (fecha.cal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 7) }.timeInMillis else null,
            if (fecha.tipo == Tipo.FECHA_SIN_ANIO) (fecha.cal.clone() as Calendar).apply { add(Calendar.YEAR, 1) }.timeInMillis else null
        )
        val minuto = hora?.minuto ?: HORA_POR_DEFECTO_MIN
        val cal = (fecha.cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, minuto / 60)
            set(Calendar.MINUTE, minuto % 60)
        }
        if (cal.timeInMillis <= ahoraMs) {
            when (fecha.tipo) {
                Tipo.DIA_SEMANA -> cal.add(Calendar.DAY_OF_MONTH, 7)
                Tipo.FECHA_SIN_ANIO -> if (cal.timeInMillis < inicioDelDia(ahoraMs).timeInMillis) cal.add(Calendar.YEAR, 1)
                else -> Unit
            }
        }
        val instante = cal.timeInMillis.takeIf { it > ahoraMs }
        return Cuando(instante, horaSupuesta = hora == null, pasadoAManana = false, resto = resto, dias = dias, minutoDicho = hora?.minuto)
    }

    /** Lo que queda de la frase sin la orden, la fecha ni la hora: "cita control general". */
    private fun limpiarMotivo(resto: String, v: Vocabulario): String {
        var t = v.intencion.replace(resto, " ")
        t = v.palabrasOrden.replace(t, " ")
        var palabras = t.split(Regex("""\s+""")).filter { it.isNotBlank() }
        while (palabras.isNotEmpty() && palabras.first() in v.conectores) palabras = palabras.drop(1)
        while (palabras.isNotEmpty() && palabras.last() in v.conectores) palabras = palabras.dropLast(1)
        return v.normalizarMotivo(palabras.joinToString(" "))
    }

    /** Para las pruebas: el motivo tal como se dirá ("cita control general" → "cita médica de control general"). */
    internal fun normalizarMotivo(motivo: String, lengua: Lengua = Lengua.ES): String = vocabulario(lengua).normalizarMotivo(motivo)

    /**
     * "ok", "gracias", "entiendo", "vale", "perfecto" y sus equivalentes básicos detienen el
     * recordatorio (también en inglés y portugués). Sin palabras muy comunes ("ya", "sí") para
     * que una conversación de fondo no lo apague sin querer.
     */
    private val CONFIRMACIONES = listOf(
        "ok", "okay", "okey", "oki", "okei", "oquei", "gracias", "entiendo", "entendido", "entendi",
        "vale", "perfecto", "listo", "de acuerdo", "esta bien", "recibido",
        "thanks", "thank you", "got it", "understood",
        "obrigado", "obrigada", "beleza", "perfeito", "ta bom"
    )

    fun esConfirmacion(texto: String): Boolean {
        val t = RespuestaVoz.normalizar(texto)
        if (t.isEmpty()) return false
        return CONFIRMACIONES.any { " $t ".contains(" $it ") }
    }

    fun algunaConfirma(alternativas: List<String>): Boolean = alternativas.any(::esConfirmacion)
}

/**
 * Guarda y programa los recordatorios de citas. Usan su propio almacenamiento (legible antes
 * del primer desbloqueo), su propio receptor y su propio canal de notificación (campanita corta):
 * no tocan las alarmas, tomas, pospuestas ni el historial de las medicinas.
 */
object RecordatoriosCita {

    const val ACCION_CITA = "com.example.unsuspiro.action.CITA_RECORDATORIO"
    const val ACCION_ENTENDIDO = "com.example.unsuspiro.action.CITA_ENTENDIDO"
    /** Aviso previo de voz de las reuniones (2 minutos antes). Solo habla: sin notificación ni tono. */
    const val ACCION_PREVIO = "com.example.unsuspiro.action.CITA_AVISO_PREVIO"
    const val EXTRA_ID = "cita_id"
    const val EXTRA_MOTIVO = "cita_motivo"
    /** true si es un recordatorio general (cambia solo el texto del aviso). */
    const val EXTRA_GENERAL = "cita_general"
    /** Hora programada del recordatorio: la voz dice esa hora (con su mañana/tarde/noche). */
    const val EXTRA_INSTANTE = "cita_instante"

    private const val TAG = "RecordatoriosCita"
    private const val PREFS = "recordatorios_citas"
    private const val K_LISTA = "lista_json"
    /**
     * Recordatorios atendidos con "Entendido" (misma forma que la lista), para la barra
     * "Progreso del día" del calendario. Se guardan con su fecha y hora programadas: cuentan
     * como completados del día en que estaban. Se borran al pasar el día (limpiarDiasPasados).
     */
    private const val K_ATENDIDOS = "atendidos_json"
    /** v2: con campanita y vibración. Android no deja cambiar el sonido de un canal ya creado. */
    const val CANAL_CITAS = "recordatorios_citas_v2"
    /** El canal mudo de versiones anteriores: dependía solo de la voz. Se borra al crear el nuevo. */
    private const val CANAL_CITAS_ANTERIOR = "recordatorios_citas_v1"
    private val VIBRACION = longArrayOf(0, 400, 250, 400)
    /** Si el celular estuvo apagado a la hora, el aviso sale apenas se pueda (mismo día). */
    private const val RETRASO_AL_REPROGRAMAR_MS = 3_000L

    private fun prefs(context: Context) = AlmacenArranque.prefs(context, PREFS)

    // ---- Almacenamiento -------------------------------------------------------------------

    private val _version = MutableStateFlow(0)

    /**
     * Cambia cada vez que se guarda la lista (agregar por voz, sonar, "Entendido", eliminar):
     * el panel "ESTADO GENERAL" vuelve a leer y actualiza el contador de recordatorios.
     */
    val version: StateFlow<Int> = _version.asStateFlow()

    @Synchronized
    fun leer(context: Context): List<RecordatorioCita> = desdeJson(prefs(context).getString(K_LISTA, null))

    @Synchronized
    private fun escribir(context: Context, lista: List<RecordatorioCita>) {
        prefs(context).edit().putString(K_LISTA, aJson(lista)).apply()
        _version.update { it + 1 }
    }

    /** Los atendidos con "Entendido" que aún no se limpiaron (hoy). Solo para el progreso del día. */
    @Synchronized
    fun leerAtendidos(context: Context): List<RecordatorioCita> = desdeJson(prefs(context).getString(K_ATENDIDOS, null))

    /**
     * [atendidos] con [cita] agregada (una sola vez por id) y sin los de días anteriores a
     * [ahoraMs]. Función pura: CalendarioRecordatoriosTest.
     */
    internal fun conAtendido(atendidos: List<RecordatorioCita>, cita: RecordatorioCita, ahoraMs: Long): List<RecordatorioCita> =
        soloDesdeHoy(atendidos.filterNot { it.id == cita.id } + cita, ahoraMs)

    /** Solo los de hoy (desde las 00:00 de [ahoraMs]) en adelante. */
    internal fun soloDesdeHoy(lista: List<RecordatorioCita>, ahoraMs: Long): List<RecordatorioCita> {
        val inicio = Calendar.getInstance().apply {
            timeInMillis = ahoraMs
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return lista.filter { it.instanteMs >= inicio }
    }

    internal fun aJson(lista: List<RecordatorioCita>): String = JSONArray().apply {
        lista.forEach {
            put(
                JSONObject().put("id", it.id).put("motivo", it.motivo).put("instante", it.instanteMs).put("sono", it.sonoMs)
                    .apply { if (it.general) put("general", true) }
            )
        }
    }.toString()

    internal fun desdeJson(json: String?): List<RecordatorioCita> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val a = JSONArray(json)
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                RecordatorioCita(
                    o.getLong("id"), o.optString("motivo"), o.getLong("instante"), o.optLong("sono", 0L),
                    general = o.optBoolean("general", false)
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Lista de recordatorios ilegible", e)
            emptyList()
        }
    }

    fun buscar(context: Context, id: Long): RecordatorioCita? = leer(context).firstOrNull { it.id == id }

    /** Guarda un recordatorio nuevo y lo programa. */
    @Synchronized
    fun agregar(
        context: Context,
        motivo: String,
        instanteMs: Long,
        ahoraMs: Long = System.currentTimeMillis(),
        general: Boolean = false
    ): RecordatorioCita {
        val ctx = context.applicationContext
        val actuales = leer(ctx)
        val id = maxOf(ahoraMs, (actuales.maxOfOrNull { it.id } ?: 0L) + 1)
        val nuevo = RecordatorioCita(id, motivo, instanteMs, general = general)
        escribir(ctx, actuales + nuevo)
        reprogramar(ctx, ahoraMs)
        // Analytics: solo el tipo (cita o general), nunca el motivo ni la fecha.
        Metricas.evento(ctx, Metricas.REMINDER_CREATED, mapOf(Metricas.P_TIPO to if (general) "general" else "cita"))
        AnimacionMascota.pedir() // la mascota del Dashboard lo celebra
        return nuevo
    }

    /** Ya sonó: no se vuelve a programar (aunque se reinicie el celular) hasta que se atienda. */
    @Synchronized
    fun marcarSonado(context: Context, id: Long, ahoraMs: Long = System.currentTimeMillis()): RecordatorioCita? {
        val lista = leer(context)
        val cita = lista.firstOrNull { it.id == id } ?: return null
        if (cita.sonoMs > 0) return null // Android lo entregó dos veces: se avisa una sola
        escribir(context, lista.map { if (it.id == id) it.copy(sonoMs = ahoraMs) else it })
        return cita
    }

    /**
     * "Entendido" (botón o voz): se quita el recordatorio, su aviso y su alarma, y queda
     * anotado como completado de su día (barra "Progreso del día").
     */
    @Synchronized
    fun atender(context: Context, id: Long, ahoraMs: Long = System.currentTimeMillis()) {
        val ctx = context.applicationContext
        val cita = leer(ctx).firstOrNull { it.id == id }
        if (cita != null) {
            prefs(ctx).edit().putString(K_ATENDIDOS, aJson(conAtendido(leerAtendidos(ctx), cita, ahoraMs))).apply()
        }
        quitar(ctx, id)
    }

    /**
     * Eliminar desde la lista de "ESTADO GENERAL", el calendario o el asistente: quita el
     * recordatorio, su alarma programada y su aviso si estaba en pantalla. No cuenta como
     * completado. Solo toca la lista de citas, nunca medicinas ni historial.
     */
    @Synchronized
    fun eliminar(context: Context, id: Long) = quitar(context.applicationContext, id)

    private fun quitar(ctx: Context, id: Long) {
        escribir(ctx, leer(ctx).filterNot { it.id == id })
        NotificationManagerCompat.from(ctx).cancel(codigo(id))
        ctx.getSystemService(AlarmManager::class.java)?.let { cancelarAlarma(ctx, it, id) }
    }

    /**
     * Editar desde la lista de recordatorios (botón de lápiz): cambia motivo, fecha/hora y tipo
     * conservando el mismo id. Se quita el aviso y la alarma anteriores, se marca como
     * "no ha sonado" y se vuelve a programar con la nueva hora. Devuelve null si ya no existe.
     */
    @Synchronized
    fun actualizar(
        context: Context,
        id: Long,
        motivo: String,
        instanteMs: Long,
        general: Boolean,
        ahoraMs: Long = System.currentTimeMillis()
    ): RecordatorioCita? {
        val ctx = context.applicationContext
        val lista = leer(ctx)
        val nueva = conEdicion(lista, id, motivo, instanteMs, general) ?: return null
        NotificationManagerCompat.from(ctx).cancel(codigo(id))
        ctx.getSystemService(AlarmManager::class.java)?.let { cancelarAlarma(ctx, it, id) }
        escribir(ctx, nueva)
        reprogramar(ctx, ahoraMs)
        return nueva.firstOrNull { it.id == id }
    }

    /**
     * [lista] con el recordatorio [id] editado: mismo id, nuevos datos y "ya sonó" en 0, para
     * que vuelva a sonar en su nueva fecha y hora. null si no existe. Función pura: RecordatoriosVencidosTest.
     */
    internal fun conEdicion(
        lista: List<RecordatorioCita>,
        id: Long,
        motivo: String,
        instanteMs: Long,
        general: Boolean
    ): List<RecordatorioCita>? {
        if (lista.none { it.id == id }) return null
        return lista.map {
            if (it.id == id) it.copy(motivo = motivo, instanteMs = instanteMs, sonoMs = 0L, general = general) else it
        }
    }

    /**
     * Los recordatorios de días ANTERIORES a hoy (antes de las 00:00 de [ahoraMs]). Los de hoy,
     * aunque ya hayan sonado sin confirmar, se conservan para poder editarlos o reprogramarlos.
     * Función pura (misma regla que [planificar]): RecordatoriosVencidosTest.
     */
    internal fun deDiasPasados(lista: List<RecordatorioCita>, ahoraMs: Long): List<RecordatorioCita> =
        planificar(lista, ahoraMs).filterIsInstance<Plan.Descartar>().map { it.cita }

    /**
     * Quita los recordatorios de días anteriores, con su alarma y su aviso. A diferencia de
     * [reprogramar], NO vuelve a armar ninguna alarma: solo limpia. Se llama al abrir o volver
     * a la app y al ver el Dashboard (también al pasar la medianoche con la pantalla abierta).
     * Si no hay nada vencido no escribe nada. Nunca lanza. Devuelve cuántos quitó.
     */
    @Synchronized
    fun limpiarDiasPasados(context: Context, ahoraMs: Long = System.currentTimeMillis()): Int {
        return try {
            val ctx = context.applicationContext
            // Los completados de días anteriores ya no cuentan: cada fecha empieza en cero.
            val atendidos = leerAtendidos(ctx)
            val atendidosHoy = soloDesdeHoy(atendidos, ahoraMs)
            if (atendidosHoy.size != atendidos.size) {
                prefs(ctx).edit().putString(K_ATENDIDOS, aJson(atendidosHoy)).apply()
                _version.update { it + 1 }
            }
            val lista = leer(ctx)
            val vencidos = deDiasPasados(lista, ahoraMs).map { it.id }.toSet()
            if (vencidos.isEmpty()) return 0
            val am = ctx.getSystemService(AlarmManager::class.java)
            vencidos.forEach { id ->
                am?.let { cancelarAlarma(ctx, it, id) }
                NotificationManagerCompat.from(ctx).cancel(codigo(id))
            }
            escribir(ctx, lista.filterNot { it.id in vencidos })
            vencidos.size
        } catch (e: Exception) {
            Log.w(TAG, "No se pudieron limpiar los recordatorios vencidos", e)
            0
        }
    }

    /**
     * "Deshacer" de una eliminación por voz: vuelven los recordatorios tal como estaban (mismo
     * id, motivo, hora y tipo) y se vuelven a programar. Los que ya estén no se duplican.
     */
    @Synchronized
    fun restaurar(context: Context, lista: List<RecordatorioCita>, ahoraMs: Long = System.currentTimeMillis()) {
        if (lista.isEmpty()) return
        val ctx = context.applicationContext
        escribir(ctx, conRestaurados(leer(ctx), lista))
        reprogramar(ctx, ahoraMs)
    }

    /** [actuales] más los de [restaurar] que falten (por id). Función pura: ComandoEliminarRecordatorioTest. */
    internal fun conRestaurados(actuales: List<RecordatorioCita>, restaurar: List<RecordatorioCita>): List<RecordatorioCita> {
        val ids = actuales.map { it.id }.toSet()
        return actuales + restaurar.filter { it.id !in ids }.distinctBy { it.id }
    }

    // ---- Programación ---------------------------------------------------------------------

    /** Qué hacer con cada recordatorio (función pura: ComandoCitaTest). */
    internal sealed interface Plan {
        data class Programar(val cita: RecordatorioCita, val disparoMs: Long) : Plan
        /** Ya sonó hoy y espera confirmación: se deja, sin volver a sonar. */
        data class Esperando(val cita: RecordatorioCita) : Plan
        /** De un día anterior: ya no sirve. */
        data class Descartar(val cita: RecordatorioCita) : Plan
    }

    internal fun planificar(lista: List<RecordatorioCita>, ahoraMs: Long): List<Plan> {
        val inicioHoy = Calendar.getInstance().apply {
            timeInMillis = ahoraMs
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return lista.map { c ->
            when {
                c.instanteMs < inicioHoy -> Plan.Descartar(c)
                c.sonoMs > 0 -> Plan.Esperando(c)
                c.instanteMs > ahoraMs -> Plan.Programar(c, c.instanteMs)
                else -> Plan.Programar(c, ahoraMs + RETRASO_AL_REPROGRAMAR_MS)
            }
        }
    }

    /** Idempotente: se llama al agregar, al reiniciar el celular y al cambiar la hora. Nunca lanza. */
    @Synchronized
    fun reprogramar(context: Context, ahoraMs: Long = System.currentTimeMillis()) {
        try {
            val ctx = context.applicationContext
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return
            val planes = planificar(leer(ctx), ahoraMs)
            val exactas = AlarmScheduler.puedeProgramarExactas(ctx)
            planes.forEach { p ->
                when (p) {
                    is Plan.Programar -> {
                        armar(ctx, am, p.cita, p.disparoMs, exactas)
                        // Reuniones: aviso previo de voz 2 minutos antes (si aún hay tiempo).
                        val previo = FraseRecordatorio.disparoPrevio(p.cita, ahoraMs)
                        if (previo != null) armarPrevio(ctx, am, p.cita.id, previo, exactas)
                        else cancelarPrevio(ctx, am, p.cita.id)
                    }
                    is Plan.Esperando -> cancelarPrevio(ctx, am, p.cita.id)
                    is Plan.Descartar -> {
                        cancelarAlarma(ctx, am, p.cita.id)
                        NotificationManagerCompat.from(ctx).cancel(codigo(p.cita.id))
                    }
                }
            }
            val descartadas = planes.filterIsInstance<Plan.Descartar>().map { it.cita.id }.toSet()
            if (descartadas.isNotEmpty()) escribir(ctx, leer(ctx).filterNot { it.id in descartadas })
        } catch (e: Exception) {
            Log.w(TAG, "No se pudieron programar los recordatorios de citas", e)
        }
    }

    fun codigo(id: Long): Int = "cita:$id".hashCode()

    /** Uri propio: nunca se confunde con la alarma de una medicina. */
    private fun intentCita(ctx: Context, id: Long) = Intent(ctx, CitaReceiver::class.java)
        .setAction(ACCION_CITA)
        .setData(Uri.parse("unsuspiro://cita/$id"))
        .putExtra(EXTRA_ID, id)

    private fun armar(ctx: Context, am: AlarmManager, cita: RecordatorioCita, disparoMs: Long, exactas: Boolean) {
        val pi = PendingIntent.getBroadcast(
            ctx, codigo(cita.id), intentCita(ctx, cita.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (exactas) {
            try {
                // setAlarmClock, como las tomas: Android sale del reposo (Doze) antes de la hora
                // y no la retrasa. setExactAndAllowWhileIdle tiene un cupo por app en reposo (en
                // Android 11 y anteriores, una cada ~9 min): el aviso previo de 2 minutos o el
                // reloj parlante lo gastaban y el recordatorio llegaba tarde.
                val alAbrir = PendingIntent.getActivity(
                    ctx, codigo(cita.id),
                    Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(disparoMs, alAbrir), pi)
                Log.i(TAG, "Recordatorio ${cita.id} programado: ${java.util.Date(disparoMs)} (exacta)")
                return
            } catch (e: SecurityException) {
                // El permiso se retiró justo ahora: sigue abajo con la aproximada.
            }
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, disparoMs, pi)
        Log.w(TAG, "Recordatorio ${cita.id} programado: ${java.util.Date(disparoMs)} (APROXIMADA: falta el permiso de alarmas exactas)")
    }

    /** Código y Uri propios del aviso previo: nunca reemplaza ni cancela la alarma principal. */
    private fun codigoPrevio(id: Long): Int = "cita_previo:$id".hashCode()

    private fun intentPrevio(ctx: Context, id: Long) = Intent(ctx, CitaReceiver::class.java)
        .setAction(ACCION_PREVIO)
        .setData(Uri.parse("unsuspiro://cita-previo/$id"))
        .putExtra(EXTRA_ID, id)

    private fun armarPrevio(ctx: Context, am: AlarmManager, id: Long, disparoMs: Long, exactas: Boolean) {
        val pi = PendingIntent.getBroadcast(
            ctx, codigoPrevio(id), intentPrevio(ctx, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        programarExacta(am, pi, disparoMs, exactas)
    }

    private fun cancelarPrevio(ctx: Context, am: AlarmManager, id: Long) {
        PendingIntent.getBroadcast(
            ctx, codigoPrevio(id), intentPrevio(ctx, id),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let { am.cancel(it); it.cancel() }
    }

    /** Solo para el aviso previo de voz; el recordatorio usa setAlarmClock (ver [armar]). */
    private fun programarExacta(am: AlarmManager, pi: PendingIntent, disparoMs: Long, exactas: Boolean) {
        try {
            // Exacta y despierta al celular en reposo; no usa setAlarmClock para no cambiar
            // el ícono de "próxima alarma" por un aviso que es solo una ayuda.
            if (exactas) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, disparoMs, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, disparoMs, pi)
        } catch (e: SecurityException) {
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, disparoMs, pi) }
        }
    }

    /** Cancela la alarma del recordatorio y, si tiene, su aviso previo de voz. */
    private fun cancelarAlarma(ctx: Context, am: AlarmManager, id: Long) {
        PendingIntent.getBroadcast(
            ctx, codigo(id), intentCita(ctx, id),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let { am.cancel(it); it.cancel() }
        cancelarPrevio(ctx, am, id)
    }

    // ---- Aviso ----------------------------------------------------------------------------

    /**
     * "Recuerda que hoy tienes cita médica de control general" (sin la hora). Si es un
     * recordatorio [general]: "Recuerda: pagar el recibo".
     */
    fun frase(context: Context, motivo: String, general: Boolean = false): String {
        // "llamar a mi tío" → "llamar a tu tío", igual que en la voz.
        val m = FraseRecordatorio.segundaPersona(motivo, Idioma.lengua())
        return if (general && m.isNotBlank()) context.getString(R.string.recordatorio_voz_recuerda, m)
        else context.getString(R.string.cita_voz_recuerda, m.ifBlank { context.getString(R.string.cita_motivo_generico) })
    }

    /**
     * Lo que DICE la voz al sonar: "Son las ocho y 47 de la noche, tienes reunión de ecommerce".
     * Dice la hora PROGRAMADA ([instanteMs]) en palabras y con su franja; si no se conoce o el
     * aviso llegó muy tarde, la hora actual. La notificación sigue mostrando [frase].
     */
    fun fraseHablada(
        context: Context,
        motivo: String,
        instanteMs: Long?,
        ahoraMs: Long = System.currentTimeMillis(),
        nombre: String? = null
    ): String =
        FraseRecordatorio.alSonar(motivo.ifBlank { context.getString(R.string.cita_motivo_generico) }, instanteMs, ahoraMs, Idioma.lengua(), nombre)

    /** Aviso previo de una reunión: "Carlos, en dos minutos, a las ocho y 47 de la noche, tienes reunión de ecommerce". */
    fun frasePrevio(context: Context, cita: RecordatorioCita, ahoraMs: Long = System.currentTimeMillis(), nombre: String? = null): String =
        FraseRecordatorio.previo(
            cita.motivo.ifBlank { context.getString(R.string.cita_motivo_generico) },
            cita.instanteMs,
            ahoraMs,
            Idioma.lengua(),
            nombre
        )

    /**
     * Nombre guardado para que la voz lo diga (también con el teléfono bloqueado, desde la copia
     * de arranque). null si no hay o no se pudo leer: la frase se dice sin nombre.
     */
    suspend fun nombreParaVoz(context: Context): String? =
        runCatching { MensajeVoz.primerNombre(AlmacenArranque.sesionActual(context).nombre) }.getOrNull()

    /**
     * Campanita corta (1,6 s), distinta del tono de las tomas. Por nombre y no por número: el
     * canal guarda esta Uri y los números de recurso pueden cambiar al actualizar la app.
     */
    private fun sonido(ctx: Context): Uri =
        Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${ctx.packageName}/raw/${ctx.resources.getResourceEntryName(R.raw.aviso_nocturno_campanita)}")

    private fun crearCanal(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.deleteNotificationChannel(CANAL_CITAS_ANTERIOR) }
        nm.createNotificationChannel(
            NotificationChannel(CANAL_CITAS, ctx.getString(R.string.cita_canal_nombre), NotificationManager.IMPORTANCE_HIGH).apply {
                description = ctx.getString(R.string.cita_canal_descripcion)
                // Aviso tranquilo: campanita y vibración cortas, no el tono de alarma. Las
                // reproduce Android, así que suenan aunque la voz no pueda arrancar con la
                // pantalla apagada. USAGE_ALARM: volumen de alarma, igual que la voz.
                setSound(
                    sonido(ctx),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                enableVibration(true)
                vibrationPattern = VIBRACION
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                // Numerito/punto en el ícono de la app (si el launcher lo muestra).
                setShowBadge(true)
            }
        )
    }

    /** Notificación con pantalla completa (sobre el bloqueo) y el botón "Entendido". */
    fun mostrarAviso(context: Context, cita: RecordatorioCita) {
        val ctx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Recordatorio ${cita.id} sin notificación: falta el permiso de notificaciones")
            return
        }
        crearCanal(ctx)
        val codigo = codigo(cita.id)
        val pantalla = PendingIntent.getActivity(
            ctx, codigo,
            Intent(ctx, CitaActivity::class.java)
                .setData(Uri.parse("unsuspiro://cita/${cita.id}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtra(EXTRA_ID, cita.id)
                .putExtra(EXTRA_MOTIVO, cita.motivo)
                .putExtra(EXTRA_GENERAL, cita.general)
                .putExtra(EXTRA_INSTANTE, cita.instanteMs),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val entendido = PendingIntent.getBroadcast(
            ctx, codigo,
            Intent(ctx, CitaReceiver::class.java)
                .setAction(ACCION_ENTENDIDO)
                .setData(Uri.parse("unsuspiro://cita/${cita.id}"))
                .putExtra(EXTRA_ID, cita.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val texto = frase(ctx, cita.motivo, cita.general)
        val n = NotificationCompat.Builder(ctx, CANAL_CITAS)
            .setSmallIcon(R.drawable.ic_notificacion_pildora)
            .setContentTitle(ctx.getString(if (cita.general) R.string.recordatorio_notif_titulo else R.string.cita_notif_titulo))
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // Android 7 (en 8+ lo define el canal).
            .setSound(sonido(ctx), AudioManager.STREAM_ALARM)
            .setVibrate(VIBRACION)
            .setContentIntent(pantalla)
            .setFullScreenIntent(pantalla, true)
            .addAction(R.drawable.ic_notificacion_pildora, ctx.getString(R.string.cita_boton_entendido), entendido)
            .setAutoCancel(false)
            .build()
        try {
            // Android solo lanza la pantalla completa (y enciende la pantalla) con una
            // notificación NUEVA: si quedaba una con el mismo id en la barra, la de ahora sería
            // solo una actualización y el aviso esperaría al desbloqueo. Se quita primero.
            NotificationManagerCompat.from(ctx).cancel(codigo)
            NotificationManagerCompat.from(ctx).notify(codigo, n)
        } catch (e: SecurityException) {
            // Permiso de notificaciones retirado.
        }
    }
}

/** Recibe la hora de un recordatorio de cita, su aviso previo de voz (reuniones) y el botón "Entendido". */
class CitaReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val id = intent.getLongExtra(RecordatoriosCita.EXTRA_ID, -1L)
        when (intent.action) {
            RecordatoriosCita.ACCION_ENTENDIDO -> {
                RecordatoriosCita.atender(app, id)
                AsistenteVoz.detener(app)
            }
            RecordatoriosCita.ACCION_CITA -> {
                // El procesador no se duerme hasta publicar el aviso y encender la pantalla.
                val despierto = mantenerDespierto(app, "alarma_cita")
                val pendiente = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO + manejadorErrores).launch {
                    try {
                        // Sin plan y pasada la prueba gratuita de 24 h (o Premium bloqueado por
                        // 30 días sin verificar), los recordatorios quedan en pausa igual que las
                        // alarmas de medicinas. No se marca como sonado: si se activa un plan,
                        // RecordatoriosCita.reprogramar lo vuelve a armar (si sigue siendo de hoy).
                        val s = AlmacenArranque.sesionActual(app)
                        val permitido = ReglaSuscripcion.alarmasPermitidas(
                            ReglaSuscripcion.accesoEfectivo(s, System.currentTimeMillis(), ModoPruebas.activo)
                        )
                        if (!permitido) {
                            Log.i(TAG, "Recordatorio $id en pausa: sin plan ni prueba vigente")
                            return@launch
                        }
                        val cita = RecordatoriosCita.marcarSonado(app, id) ?: return@launch
                        Log.i(TAG, "Suena el recordatorio $id, ${System.currentTimeMillis() - cita.instanteMs} ms después de su hora")
                        // Aislado: si la notificación falla, la voz se intenta igual.
                        paso("aviso de recordatorio") { RecordatoriosCita.mostrarAviso(app, cita) }
                        // Si la pantalla del aviso no aparece (Android bloqueó la pantalla completa
                        // o el celular está en uso), el asistente lo dice igual, una vez, y se
                        // enciende la pantalla para que se vea la notificación.
                        delay(ESPERA_PANTALLA_CITA_MS)
                        // Solo actúa si la pantalla sigue apagada (algunas marcas abren el aviso
                        // sin encenderla).
                        encenderPantalla(app)
                        if (!CitaActivity.visible) {
                            val frase = RecordatoriosCita.fraseHablada(
                                app, cita.motivo, cita.instanteMs, nombre = RecordatoriosCita.nombreParaVoz(app)
                            )
                            if (!AsistenteVoz.hablar(app, frase, repeticiones = 1, volumenMinimo = true)) {
                                // Android no dejó arrancar el servicio (pasa en segundo plano sin el
                                // permiso de alarmas exactas): se dice desde aquí, como el reloj.
                                val fin = CompletableDeferred<Unit>()
                                VozSinServicio.decir(app, frase) { fin.complete(Unit) }
                                fin.await()
                            }
                        }
                    } finally {
                        pendiente.finish()
                        despierto.soltar()
                    }
                }
            }
            // Reunión en 2 minutos: SOLO voz (sin notificación, pantalla ni tono de alarma).
            // No marca nada: a la hora exacta suena el aviso normal con su frase completa.
            RecordatoriosCita.ACCION_PREVIO -> {
                val pendiente = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO + manejadorErrores).launch {
                    try {
                        val s = AlmacenArranque.sesionActual(app)
                        val ahora = System.currentTimeMillis()
                        val permitido = ReglaSuscripcion.alarmasPermitidas(
                            ReglaSuscripcion.accesoEfectivo(s, ahora, ModoPruebas.activo)
                        )
                        if (!permitido) return@launch
                        // Se revisa de nuevo: pudo editarse, eliminarse o atenderse entretanto.
                        val cita = RecordatoriosCita.buscar(app, id) ?: return@launch
                        if (!FraseRecordatorio.previoVigente(cita, ahora)) return@launch
                        AsistenteVoz.hablar(
                            app, RecordatoriosCita.frasePrevio(app, cita, ahora, RecordatoriosCita.nombreParaVoz(app)),
                            repeticiones = 1, volumenMinimo = true
                        )
                    } finally {
                        pendiente.finish()
                    }
                }
            }
        }
    }

    private fun encenderPantalla(app: Context) {
        val pm = app.getSystemService(PowerManager::class.java) ?: return
        if (pm.isInteractive) return
        @Suppress("DEPRECATION")
        runCatching {
            pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "unsuspiro:pantalla_cita"
            ).acquire(30_000L)
        }
    }

    private companion object {
        const val TAG = "CitaReceiver"
        const val ESPERA_PANTALLA_CITA_MS = 2_000L
    }
}
