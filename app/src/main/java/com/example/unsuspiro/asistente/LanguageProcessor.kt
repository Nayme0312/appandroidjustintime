package com.example.unsuspiro.asistente

import com.example.unsuspiro.ComandoCitaVoz
import com.example.unsuspiro.Lengua
import java.text.Normalizer
import java.util.Locale

/**
 * Señales que se reconocen en una frase: cada una agrupa muchos sinónimos y formas coloquiales
 * ("recuérdame", "avísame", "que no se me olvide"… → [RECORDAR]). El clasificador de intenciones
 * combina estas señales con la fecha, las entidades y el contexto: no depende de una sola palabra.
 */
enum class Senal {
    RECORDAR, ORDEN_CREAR, OBLIGACION, TENGO, ELIMINAR, CAMBIAR, MOVER,
    TOMA_HECHA, TOMAR, AGREGAR, INICIO_TRATAMIENTO,
    MEDICAMENTO, FARMACO, HISTORIAL, RESUMEN, RECORDATORIO, ATRASO, PENDIENTE, PROXIMA, INFO, LISTA_MEDS, CONSULTA,
    /** [SI]: "sí", "claro", "dale". [SI_DEBIL]: "ok", "vale", "listo": no basta para borrar ni registrar tomas. */
    CONTINUAR, SI, SI_DEBIL, SI_INICIO, NO, NO_INICIO, AYUDA,
    CAMBIO_TRATAMIENTO, DEJAR_MEDICAMENTO, CONSEJO_MEDICO
}

/**
 * Una frase ya normalizada.
 *
 * @param preparado minúsculas, con tildes, números en cifras ("ocho" → "8"), sin muletillas ni
 *   puntuación. Es el texto del que salen las descripciones.
 * @param plano [preparado] sin tildes y con la MISMA longitud (carácter por carácter): las
 *   posiciones encontradas en [plano] valen también en [preparado].
 */
data class Frase(
    val original: String,
    val preparado: String,
    val plano: String,
    val senales: Set<Senal>,
    val esPregunta: Boolean
) {
    fun tiene(s: Senal): Boolean = s in senales
}

/**
 * Texto al que se le van quitando partes (fechas, horas, órdenes…) sin mover las demás: lo
 * quitado se cambia por espacios del mismo largo. Las búsquedas se hacen sin tildes y lo que
 * queda conserva las tildes.
 */
internal class Recortable(texto: String) {
    var t: String = texto
        private set
    var p: String = LanguageProcessor.alinear(texto)
        private set

    fun quitar(r: IntRange) {
        if (r.isEmpty()) return
        val blancos = " ".repeat(r.last - r.first + 1)
        t = t.replaceRange(r, blancos)
        p = p.replaceRange(r, blancos)
    }

    fun buscar(re: Regex): MatchResult? = re.find(p)
    fun todos(re: Regex): List<MatchResult> = re.findAll(p).toList()

    /** Quita todas las apariciones de [re]; true si quitó algo. */
    fun quitarTodos(re: Regex): Boolean {
        val ms = todos(re)
        ms.forEach { quitar(it.range) }
        return ms.isNotEmpty()
    }

    /** El texto de [r] con tildes. */
    fun original(r: IntRange): String = t.substring(r.first, r.last + 1)

    fun resto(): String = t.replace(Regex("""\s+"""), " ").trim()
}

/**
 * Normaliza lo que entrega el reconocedor de voz (sin puntuación, con números en cifras o en
 * palabras, con muletillas) y detecta las [Senal] de la frase. Solo español en esta fase.
 */
object LanguageProcessor {

    private const val B = "(?<![a-z0-9])"
    private const val E = "(?![a-z0-9])"
    private fun w(p: String) = Regex("$B(?:$p)$E")

    /** Minúsculas y sin tildes, conservando el largo exacto ("mañana" → "manana"). */
    fun alinear(texto: String): String {
        val sb = StringBuilder(texto.length)
        for (ch in texto.lowercase(Locale.ROOT)) {
            val base = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
                .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
            sb.append(if (base.length == 1) base[0] else ch)
        }
        return sb.toString()
    }

    fun sinTildes(texto: String): String = alinear(texto).replace(Regex("""\s+"""), " ").trim()

    /** Nombres frecuentes de medicamentos: ayudan a reconocer que se habla de uno aunque no se diga "pastilla". */
    val FARMACOS: Regex = w(
            "acetaminofen|paracetamol|ibuprofeno|naproxeno|diclofenaco|aspirina|dipirona|tramadol|losartan|enalapril|" +
                "amlodipino|valsartan|captopril|metoprolol|carvedilol|propranolol|furosemida|hidroclorotiazida|espironolactona|" +
                "metformina|glibenclamida|sitagliptina|insulina|omeprazol|esomeprazol|pantoprazol|ranitidina|amoxicilina|" +
                "azitromicina|cefalexina|ciprofloxacina|claritromicina|doxiciclina|metronidazol|loratadina|cetirizina|" +
                "desloratadina|salbutamol|budesonida|montelukast|atorvastatina|rosuvastatina|simvastatina|levotiroxina|" +
                "prednisona|prednisolona|dexametasona|clonazepam|alprazolam|lorazepam|sertralina|fluoxetina|escitalopram|" +
                "quetiapina|warfarina|rivaroxaban|apixaban|clopidogrel|acido folico|sulfato ferroso|hierro|calcio|" +
                "vitamina [a-z0-9]+|complejo b|melatonina|levocetirizina|ketorolaco|meloxicam|colchicina|alopurinol|" +
                "tamsulosina|finasterida|anticonceptiv[a-z]*|omega(?: \\d{1,2})*"
    )

    // ── Limpieza ─────────────────────────────────────────────────────────────────────────────

    private val MULETILLA_INICIO = Regex(
        "^(?:oye|oiga|mira|eh+|em+|mm+|bueno|pues|a ver|hey|ey|hola asistente|oye asistente|asistente|" +
            "ok|okey|vale|entonces|y bueno)[\\s,]+"
    )
    private val PETICION_INICIO = Regex(
        "^(?:me\\s+)?(?:puedes|podr[ií]as|puede|podr[ií]a|pod[eé]s|quiero\\s+que|quisiera\\s+que|" +
            "necesito\\s+que|me\\s+gustar[ií]a\\s+que|te\\s+pido\\s+que|ser[ií]as\\s+tan\\s+amable\\s+de)\\s+"
    )
    private val CORTESIA = Regex(
        "(?<!\\p{L})(?:por\\s+favor|porfa(?:vor)?|porfis|plis|please|xfa|gracias|" +
            "si\\s+me\\s+haces\\s+el\\s+favor|hazme\\s+el\\s+favor\\s+de|me\\s+haces\\s+el\\s+favor\\s+de)(?!\\p{L})"
    )
    private val DECENAS = mapOf("treinta" to 30, "cuarenta" to 40, "cincuenta" to 50)
    private val UNIDADES = mapOf(
        "uno" to 1, "una" to 1, "un" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5,
        "seis" to 6, "siete" to 7, "ocho" to 8, "nueve" to 9
    )
    private val DECENA_Y_UNIDAD = Regex("(?<!\\p{L})(treinta|cuarenta|cincuenta)(?:\\s+y\\s+(uno|una|un|dos|tres|cuatro|cinco|seis|siete|ocho|nueve))?(?!\\p{L})")

    /** Quita muletillas y cortesías, y normaliza formas coloquiales. */
    internal fun limpiar(texto: String): String {
        var t = texto.lowercase(Locale.ROOT)
            // "8.30" → "8:30". La coma decimal ("2,5 ml") se marca con ' porque ComandoCitaVoz.preparar
            // borra comas y puntos; EntityExtractor la devuelve a coma.
            .replace(Regex("(?<!\\d)(\\d{1,2})\\.(\\d{2})(?!\\d)"), "$1:$2")
            .replace(Regex("(\\d)[,.](\\d)"), "$1'$2")
            .replace(Regex("[¿?¡!,;.\"“”«»()]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        // "p. m." quedó como "p m" → "pm".
        t = t.replace(Regex("(?<!\\p{L})([ap])\\s+m(?!\\p{L})"), "$1m")
        t = CORTESIA.replace(t, " ").replace(Regex("\\s+"), " ").trim()
        var antes: String
        do {
            antes = t
            t = MULETILLA_INICIO.replace(t, "").trim()
            t = PETICION_INICIO.replace(t, "").trim()
        } while (t != antes)
        t = t.replace(Regex("(?<!\\p{L})pa'?(?=\\s)"), "para")
            .replace(Regex("(?<!\\p{L})pal(?!\\p{L})"), "para el")
            .replace(Regex("(?<!\\p{L})[qk](?!\\p{L})"), "que")
        t = DECENA_Y_UNIDAD.replace(t) { m ->
            val n = DECENAS.getValue(m.groupValues[1]) + (UNIDADES[m.groupValues[2]] ?: 0)
            n.toString()
        }
        return t.replace(Regex("\\s+"), " ").trim()
    }

    // ── Preguntas ────────────────────────────────────────────────────────────────────────────

    private val INTERROGATIVO_INICIO = Regex(
        "^(?:y\\s+)?(?:que|cual|cuales|cuando|cuanto|cuantos|cuantas|donde|a que hora|dime|decirme|me dices|" +
            "muestrame|mostrarme|ensename|cuentame|leeme|quiero saber|quiero ver|necesito saber|sabes|" +
            "hay algo|tengo algo|tengo alg[uo]n[ao]?s?|me falta|me queda|me toca algo|" +
            "tengo (?:citas|recordatorios|pendientes|tareas|actividades|cosas|medicamentos|pastillas)|" +
            "hay (?:citas|recordatorios|pendientes|tareas|algo))$E"
    )
    private val INTERROGATIVO_TILDE = Regex("(?<!\\p{L})(?:qué|cuál|cuáles|cuándo|cuánto|cuántos|cuántas|dónde)(?!\\p{L})")

    // ── Señales (sobre el texto sin tildes) ──────────────────────────────────────────────────

    private val REGLAS: List<Pair<Senal, Regex>> = listOf(
        Senal.RECORDAR to w(
            "recuerd[ae]me|recordarme|recordar|recuerdes|recuerdas|recuerde|recuerdale|recordarle|acuerd[ae]me|acordarme|" +
                "avis[ae]me|avisarme|avises|alert[ae]me|no (?:quiero|quisiera) que se me olvide|" +
                "(?:que )?no se me (?:olvide|pase|vaya a olvidar|puede olvidar|debe olvidar|olvida)|" +
                "no me dejes olvidar(?:me)?|no (?:quiero|puedo|debo) olvidar(?:me)?|" +
                "tienes que recordarme|me tienes que recordar|hazme acuerdo|me haces acuerdo|haceme acuerdo|me hace acuerdo"
        ),
        Senal.ORDEN_CREAR to w(
            "(?:pon|ponme|ponle|poner|ponerme|crea|creame|crear|haz|hazme|hacer|agrega|agregame|agregar|anade|" +
                "anademe|anadir|programa|programame|programar|guarda|guardame|guardar|anota|anotame|anotar|apunta|" +
                "apuntame|apuntar|mete|meteme|registra|registrame|configura|activa|activame)" +
                "(?: (?:un|una|el|la|nuevo|nueva|otro|otra|mi))* (?:recordatorio|aviso|alarma|nota|tarea|actividad|" +
                "pendiente|evento|cita)s?|agendame|agendar|agendarme|agenda (?:una?|el|la|mi|para)|anotame|apuntame|(?:anota|apunta|anotame|apuntame) que"
        ),
        Senal.OBLIGACION to w("tengo que|tengo q|tendre que|tendria que|debo|deberia|necesito|hay que|tengo pendiente|no puedo dejar de|sin falta"),
        Senal.TENGO to w("tengo|tendre|voy a tener"),
        Senal.ELIMINAR to w(
            "elimin[a-z]*|borr[a-z]*|quit[a-z]*|suprim[a-z]*|cancel[a-z]+|anul[a-z]*|descart[a-z]*|deshaz[a-z]*|" +
                "sacalo|sacala|olvida (?:el|la|lo|los|las|ese|esa|mi)|olvidate (?:de|del)|" +
                "ya no (?:necesito|quiero|hace falta|va|es necesario)|(?:ya )?no me (?:recuerdes|avises)|" +
                "deja de (?:recordarme|avisarme)"
        ),
        Senal.CAMBIAR to w(
            "cambi[a-z]*|modific[a-z]*|edit[a-z]*|corrig[a-z]*|corrij[a-z]*|actualiz[a-z]*|renombr[a-z]*|" +
                "en vez de|en lugar de|no era|que sea|que diga|mejor (?:el|la|para|a las|a la|ponlo|ponla|que sea|en)"
        ),
        Senal.MOVER to w(
            "pasa(?:lo|la|los|las|melo|mela)?|muev[ae][a-z]*|mover(?:lo|la)?|aplaz[a-z]*|pospon[a-z]*|pospong[a-z]*|" +
                "posterg[a-z]*|corre(?:lo|la)|adelant[a-z]*|atras[ae](?:lo|la|los|las)?|retras[ae](?:lo|la|los|las)?|" +
                "reprogram[a-z]*|pon(?:lo|la|los|las)|dej[ae](?:lo|la) para|traslad[a-z]*|recorr[a-z]*"
        ),
        Senal.TOMA_HECHA to w(
            "marc[a-z]*(?: [a-z0-9:]+){0,6} como (?:tomad[ao]s?|hech[ao]s?)|ya (?:me )?(?:la |lo |las |los )?tome|me (?:la |lo |las |los )?tome|ya (?:me )?(?:la |lo |las |los )?(?:he|habia) tomado|" +
                "acabo de tomar(?:me)?(?:la|lo)?|me acabo de tomar|marc[a-z]* (?:como )?tomad[ao]s?|" +
                "marc[a-z]* (?:la|mi|el) (?:toma|dosis|pastilla|medicamento|medicina) como (?:tomad[ao]|hech[ao])|" +
                "registr[a-z]* (?:la |mi )?toma|ya (?:cumpli|hice) (?:con )?(?:la |mi )?toma|ya tome"
        ),
        Senal.TOMAR to w("tom[oae]|tomar(?:me|la|lo|las|los)?|tomando|tomamos|tomarse"),
        Senal.AGREGAR to w("agreg[a-z]*|anad[a-z]*|registr[a-z]*|anot[a-z]*|apunt[a-z]*|pon|ponme|ponle|poner|inclu[a-z]*|crea|creame|crear|nuev[oa]|guard[a-z]*|mete[a-z]*"),
        Senal.INICIO_TRATAMIENTO to w(
            "me (?:recetaron|receto|mandaron|mando|formularon|formulo|indicaron|dieron|ordenaron)|" +
                "(?:empiezo|empece|comienzo|comence|empezare|voy a empezar|voy a comenzar) a tomar|" +
                "(?:nuevo|nueva|otro|otra) (?:medicamento|medicina|remedio|tratamiento)"
        ),
        Senal.FARMACO to FARMACOS,
        Senal.HISTORIAL to w(
            "historial|registro de (?:tomas|dosis)|omit[a-z]*|me salte|deje de tomar|perdi|" +
                "(?:he|habia) tomado|me (?:he|habia) tomado|tome (?:ayer|anteayer|antier|el|la|los|las|esta|este)|" +
                "cuant[ao]s (?:dosis|tomas|pastillas|medicamentos|medicinas) (?:me )?(?:tome|he tomado|omiti|perdi|deje)"
        ),
        Senal.RESUMEN to w("como voy|como vamos|como me ha ido|como llevo|cumplimiento|adherencia|que tan (?:bien|juicios[oa])"),
        Senal.MEDICAMENTO to w(
            "medicamentos?|medicinas?|medicacion(?:es)?|pastill[a-z]*|pastas?|tabletas?|capsulas?|pildoras?|remedios?|" +
                "jarabes?|gotas|inyeccion(?:es)?|ampollas?|tratamientos?|dosis|tomas?|antibiotic[a-z]*|vitaminas?|" +
                "inhalador(?:es)?|insulina|parches?|comprimidos?"
        ),
        Senal.RECORDATORIO to w(
            "recordatorios?|avisos?|alarmas?|actividad(?:es)?|tareas?|pendientes?|citas?|agenda|eventos?|" +
                "compromisos?|notas?|cosas (?:que|por) hacer|planes|reuniones?|quehaceres"
        ),
        Senal.ATRASO to w(
            "atrasad[a-z]*|vencid[a-z]*|retrasad[a-z]*|se me (?:paso|pasaron|olvido|olvidaron|fue|fueron)|olvide|" +
                "no (?:hice|alcance|pude hacer|he hecho)|deje sin|sin hacer|perdi|incumpl[a-z]*|me salte|" +
                "quedaron sin|quedo sin|no (?:tome|me tome|he tomado)"
        ),
        Senal.PENDIENTE to w("pendientes?|me falta[a-z]*|me queda[a-z]*|falta[a-z]*|por hacer|todavia|aun no"),
        Senal.PROXIMA to w(
            "proxim[a-z]*|siguiente|(?:que|cual) (?:[a-z]+ )?(?:me )?sigue|cuando me toca|cuando (?:tomo|debo tomar|tengo que tomar|me tomo)|" +
                "a que hora (?:me toca|tomo|debo tomar|tengo que tomar|me tomo)|que hora (?:me toca|tomo)|" +
                "la que sigue|lo que sigue"
        ),
        Senal.INFO to w(
            "informacion|info|datos|detalles|(?:cual es|dime) (?:la|mi) dosis|dosis (?:de|del)|cuanto (?:tomo|debo tomar|me toca|me tomo)|que dosis|cada cuanto|" +
                "cuantas veces|como (?:tomo|me tomo|se toma)|horarios? (?:de|del)"
        ),
        Senal.LISTA_MEDS to w(
            "(?:que|cuales|cuantos|cuantas) (?:son )?(?:mis |los |las )?(?:medicamentos|medicinas|pastillas|remedios|" +
                "tratamientos|medicaciones|pastas)|mis (?:medicamentos|medicinas|pastillas|remedios)|" +
                "lista de (?:medicamentos|medicinas|pastillas)|todos (?:mis|los) (?:medicamentos|medicinas)|" +
                "que (?:tomo|estoy tomando|me tomo)"
        ),
        Senal.CONSULTA to w(
            "dime|decirme|me dices|muestrame|mostrarme|ensename|cuentame|leeme|consulta|consultar|revisa|revisar|" +
                "quiero saber|quiero ver|necesito saber|listame|repasa|repasame|que tengo|que hay|tengo algo|hay algo|" +
                "que me toca|que me falta|que me queda"
        ),
        Senal.AYUDA to w("ayuda|ayudame|que puedes hacer|que sabes hacer|como funcionas|como te uso|como se usa|para que sirves|quien eres|que eres"),
        Senal.CAMBIO_TRATAMIENTO to w(
            "(?:sub[ei][a-z]*|aument[a-z]*|increment[a-z]*|baj[ae][a-z]*|reduc[a-z]*|disminu[a-z]*|duplic[a-z]*|" +
                "triplic[a-z]*|cambi[a-z]*|modific[a-z]*|ajust[a-z]*|muev[a-z]*|mover)(?: [a-z0-9]+){0,4} " +
                "(?:dosis|cantidad|miligramos|mg|frecuencia)|(?:tomar|tomarme|tomo|tomate|toma) (?:el )?(?:doble|triple)|" +
                "(?:doble|triple|mitad) de (?:la )?dosis|" +
                "(?:cambi[a-z]*|modific[a-z]*|ajust[a-z]*|muev[a-z]*|mover|pas[ao][a-z]*)(?: [a-z0-9]+){0,3} " +
                "(?:horario|hora|horas) (?:de|del|de la|de mi) (?:[a-z]+ ){0,2}(?:medicamento|medicina|pastilla|" +
                "remedio|toma|dosis|tratamiento)"
        ),
        Senal.DEJAR_MEDICAMENTO to w("deja[a-z]* de tomar|ya no (?:voy a )?tom[a-z]*|suspend[a-z]*|interrump[a-z]*|dejar el tratamiento"),
        Senal.CONSEJO_MEDICO to w(
            "para que sirve|efectos? secundarios?|contraindicac[a-z]*|interacc[a-z]*|" +
                "puedo (?:tomar|mezclar|tomarme|beber|combinar)|es (?:malo|bueno|peligroso|seguro) (?:tomar|mezclar|combinar)|" +
                "me hace (?:dano|mal)|que (?:me )?(?:tomo|puedo tomar|me recomiendas|recomiendas) para|me duele|" +
                "tengo (?:dolor|fiebre|gripa|gripe|tos)|con alcohol|embarazada|sobredosis|" +
                "que pasa si (?:me )?(?:tomo|no tomo|olvido|mezclo)|cuanto (?:puedo|maximo)|es normal que"
        )
    )

    /** Un "sí" claro: sirve para confirmar cualquier acción. */
    private val SI_FRASE = Regex(
        "^(?:si|sip|sii+|claro|claro que si|dale|hazlo|confirmo|confirmado|correcto|exacto|eso es|de acuerdo|" +
            "afirmativo|por supuesto|adelante|andale|de una|asi es|simon|hagale|claro dale|" +
            "si (?:claro|si|hazlo|dale|correcto|eso|esta bien|confirmo|exacto|perfecto|de acuerdo|por supuesto|seguro|" +
            "senor|senora|adelante|va|listo|bueno|eso es|asi es|por favor|borralo|borrala|eliminalo|eliminala|" +
            "registrala|registralo|marcala|marcalo|guardalo|guardala|cambialo|cambiala|muevelo|muevela))$"
    )
    /** "Ok", "vale", "listo": puede ser solo "te escuché". Basta para crear un recordatorio, no para borrar ni registrar. */
    private val SI_DEBIL_FRASE = Regex(
        "^(?:ok|okay|okey|oki|vale|va|perfecto|esta bien|bueno|listo|aja|ajam|sale|obvio|seguro|bien|entendido|genial|super)$"
    )
    private val NO_FRASE = Regex(
        "^(?:no|nop|nope|nel|nada|mejor no|no no|negativo|cancela|cancelar|cancelalo|cancelala|olvidalo|olvidala|" +
            "olvidate|dejalo|dejala|dejalo asi|no lo hagas|para|detente|alto|ni se te ocurra|todavia no|aun no|" +
            "no por ahora|ahora no|no quiero|ninguno|ninguna|no hagas nada|no importa|mejor dejalo|no se|" +
            "no mejor no|no gracias|mejor olvidalo|no cancela|no cancelalo)$"
    )
    private val SALUDO = Regex("^(?:hola|buenas|buenos dias|buenas tardes|buenas noches|hola que tal)$")
    private val CONTINUAR_FRASE = Regex(
        "^(?:y )?(?:despues|luego|que mas|algo mas|sigue|siguiente|el resto|los demas|las demas|continua|mas|" +
            "que sigue|y que mas)(?: (?:que|que mas) (?:tengo|hay|sigue))?(?: (?:que )?tengo)?$"
    )

    fun procesar(texto: String): Frase {
        val limpio = limpiar(texto)
        val preparado = ComandoCitaVoz.preparar(limpio, Lengua.ES)
        val plano = alinear(preparado)
        val senales = mutableSetOf<Senal>()
        for ((s, re) in REGLAS) if (re.containsMatchIn(plano)) senales += s
        // "Que no se me olvide" pide un recordatorio: no habla de algo atrasado.
        if (Senal.RECORDAR in senales) senales -= Senal.ATRASO
        // "No me recuerdes…" es lo contrario de recordar.
        if (Regex("$B(?:ya )?no me (?:recuerdes|avises)|deja de (?:recordarme|avisarme)$E").containsMatchIn(plano)) {
            senales -= Senal.RECORDAR
        }
        // "No me la he tomado" / "no me tomé la pastilla" no es una toma hecha.
        if (Regex("${B}no (?:me )?(?:la |lo |las |los )?(?:he |habia )?tom").containsMatchIn(plano)) {
            senales -= Senal.TOMA_HECHA
        }
        if (SI_FRASE.matches(plano)) senales += Senal.SI
        else if (SI_DEBIL_FRASE.matches(plano)) senales += Senal.SI_DEBIL
        // "Sí, pero a las 9": "sí" con tilde (el condicional "si" no la lleva).
        else if (Regex("^(?:sí|claro|dale|de acuerdo)\\s").containsMatchIn(preparado)) senales += Senal.SI_INICIO
        if (NO_FRASE.matches(plano)) senales += Senal.NO
        else if (Regex("^(?:no|mejor no|nel)\\s").containsMatchIn(plano)) senales += Senal.NO_INICIO
        if (SALUDO.matches(plano)) senales += Senal.AYUDA
        if (CONTINUAR_FRASE.matches(plano)) senales += Senal.CONTINUAR
        val pregunta = texto.contains('?') || texto.contains('¿') ||
            INTERROGATIVO_INICIO.containsMatchIn(plano) || INTERROGATIVO_TILDE.containsMatchIn(preparado)
        return Frase(texto, preparado, plano, senales, pregunta)
    }
}
