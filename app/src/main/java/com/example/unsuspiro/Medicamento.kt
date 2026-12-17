package com.example.unsuspiro

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/** Rango permitido para "cada X horas". */
val RANGO_FRECUENCIA = 1..24

/** Máximo de horas fijas por medicina (más ya no cabe con letra grande). */
const val MAX_HORAS_FIJAS = 12

/** Días de la semana: 1 = lunes … 7 = domingo. */
val TODOS_LOS_DIAS: Set<Int> = (1..7).toSet()
val NOMBRES_DIAS = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")
val INICIALES_DIAS = listOf("L", "M", "X", "J", "V", "S", "D")
val NOMBRES_DIAS_EN = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
val INICIALES_DIAS_EN = listOf("M", "T", "W", "T", "F", "S", "S")
/** Portugués de Brasil, también lunes primero. */
val NOMBRES_DIAS_PT = listOf("Segunda-feira", "Terça-feira", "Quarta-feira", "Quinta-feira", "Sexta-feira", "Sábado", "Domingo")
// Portugués: 3 letras, porque con una sola se repetirían (S = segunda, sexta y sábado).
val INICIALES_DIAS_PT = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")

/** Nombres de los días (lunes en el índice 0) en el idioma pedido; español por defecto. */
fun nombresDias(ingles: Boolean = false): List<String> = nombresDias(Lengua.de(ingles))

fun nombresDias(lengua: Lengua): List<String> = when (lengua) {
    Lengua.ES -> NOMBRES_DIAS
    Lengua.EN -> NOMBRES_DIAS_EN
    Lengua.PT -> NOMBRES_DIAS_PT
}

/** Iniciales de los días (lunes primero) en el idioma pedido; español por defecto. */
fun inicialesDias(ingles: Boolean = false): List<String> = inicialesDias(Lengua.de(ingles))

fun inicialesDias(lengua: Lengua): List<String> = when (lengua) {
    Lengua.ES -> INICIALES_DIAS
    Lengua.EN -> INICIALES_DIAS_EN
    Lengua.PT -> INICIALES_DIAS_PT
}

data class Medicamento(
    val id: Long,
    val nombre: String,
    val dosis: String,
    /** Minutos desde la medianoche (0..1439) de la primera toma. */
    val horaInicioMin: Int,
    /** Modo intervalo: cada cuántas horas (1..24). Se ignora si hay [horasFijas]. */
    val frecuenciaHoras: Int,
    val dias: Set<Int>,
    /**
     * Modo horas fijas: horas exactas elegidas a mano, en minutos desde la medianoche.
     * Vacía = modo intervalo.
     */
    val horasFijas: List<Int> = emptyList(),
    /**
     * Modo de prueba: si es > 0, se toma cada estos minutos en lugar de cada
     * [frecuenciaHoras]. Solo para probar alarmas durante el desarrollo.
     */
    val intervaloMinutos: Int = 0,
    /**
     * Modo intervalo: instante exacto de la PRIMERA toma. Todas las tomas salen de aquí
     * sumando el intervalo (12:00 PM, 4:00 PM, 8:00 PM…). 0 = guardada antes de existir
     * este campo: se usa [anclaMs] calculada a partir de [horaInicioMin].
     */
    val inicioMs: Long = 0L,
    /**
     * Modo intervalo: recálculos por confirmación real, ordenados por [Reajuste.desdeMs].
     * Al confirmar una toma, las siguientes se cuentan desde la hora de confirmación.
     */
    val reajustes: List<Reajuste> = emptyList(),
    /** Adulto o niño/bebé: solo cambia las opciones de dosis del formulario. */
    val paciente: Paciente = Paciente.ADULTO
) {
    val usaHorasFijas: Boolean get() = horasFijas.isNotEmpty()

    val tomasPorDia: Int get() = horariosDelDia.size

    /**
     * Horas de toma de un día, en minutos desde la medianoche y ordenadas.
     *
     * Intervalo: desde la primera toma, cada [frecuenciaHoras] mientras no se completen
     * 24 h. Si el intervalo no divide 24 (ej. cada 5 h desde las 9:00 → 9, 14, 19, 0, 5),
     * la cuenta vuelve a empezar cada día a la hora de la primera toma.
     */
    // by lazy: se calcula una vez por medicina (con intervalos de prueba de 1 minuto
    // son 1440 horarios y el Dashboard los consulta cada segundo).
    val horariosDelDia: List<Int> by lazy {
        if (usaHorasFijas) {
            horasFijas.map { it.mod(MINUTOS_DIA) }.distinct().sorted()
        } else {
            (0 until MINUTOS_DIA step pasoMinutos)
                .map { (horaInicioMin + it) % MINUTOS_DIA }
                .sorted()
        }
    }

    val esPrueba: Boolean get() = !usaHorasFijas && intervaloMinutos > 0

    /**
     * Minuto en que se registró la medicina (los ids nuevos son la hora de creación); 0 si
     * no se sabe. Las tomas anteriores no existieron para el paciente: no son "omitidas".
     */
    val creadaMs: Long
        get() = if (id >= 1_000_000_000_000L) id - id % 60_000L else 0L

    /**
     * Primera toma de la serie. Para medicinas antiguas (sin [inicioMs]) es el día en que se
     * crearon a la [horaInicioMin]: genera exactamente las mismas horas que antes, así las
     * tomas ya marcadas siguen coincidiendo.
     */
    val anclaMs: Long by lazy {
        if (inicioMs > 0) inicioMs
        else Calendar.getInstance().apply {
            // Los ids nuevos son la fecha de creación; los muy viejos no: se usa una fecha fija.
            timeInMillis = if (id >= 1_000_000_000_000L) id else 1_577_880_000_000L // 1 ene 2020
            set(Calendar.HOUR_OF_DAY, horaInicioMin / 60)
            set(Calendar.MINUTE, horaInicioMin % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /** Minutos entre tomas en modo intervalo. */
    internal val pasoMinutos: Int
        get() = if (intervaloMinutos > 0) intervaloMinutos.coerceIn(1, 60)
        else frecuenciaHoras.coerceIn(RANGO_FRECUENCIA) * 60

    /**
     * Modo intervalo: la serie por tramos. El primero sale de [anclaMs] y llega hasta la
     * primera toma reajustada (incluida); cada reajuste abre un tramo que empieza un
     * intervalo después de su hora de confirmación. Así las tomas pasadas no cambian.
     */
    internal val tramos: List<Tramo> by lazy {
        val paso = pasoMinutos * 60_000L
        buildList {
            add(Tramo(anclaMs, anclaMs, reajustes.firstOrNull()?.desdeMs ?: Long.MAX_VALUE))
            reajustes.forEachIndexed { i, r ->
                add(Tramo(r.anclaMs, maxOf(r.anclaMs + paso, r.desdeMs + 1), reajustes.getOrNull(i + 1)?.desdeMs ?: Long.MAX_VALUE))
            }
        }
    }

    /** "Cada 8 h" o "3 horas fijas", para tarjetas y listas (en español). */
    val descripcionFrecuencia: String
        get() = descripcionFrecuencia(ingles = false)

    /**
     * "Cada 8 h" / "Every 8 h" según el idioma. Solo para mostrar: no se guarda.
     * Las pantallas pasan Idioma.lengua() (o Idioma.esIngles() en la versión antigua).
     */
    fun descripcionFrecuencia(ingles: Boolean): String = descripcionFrecuencia(Lengua.de(ingles))

    /** "Cada 8 h" / "Every 8 h" / "A cada 8 h". */
    fun descripcionFrecuencia(lengua: Lengua): String = when (lengua) {
        Lengua.EN -> when {
            esPrueba -> if (intervaloMinutos == 1) "Every minute (test)" else "Every $intervaloMinutos min (test)"
            !usaHorasFijas -> if (frecuenciaHoras == 1) "Every hour" else "Every $frecuenciaHoras h"
            tomasPorDia == 1 -> "1 fixed time"
            else -> "$tomasPorDia fixed times"
        }
        Lengua.PT -> when {
            esPrueba -> if (intervaloMinutos == 1) "A cada minuto (teste)" else "A cada $intervaloMinutos min (teste)"
            !usaHorasFijas -> if (frecuenciaHoras == 1) "A cada hora" else "A cada $frecuenciaHoras h"
            tomasPorDia == 1 -> "1 horário fixo"
            else -> "$tomasPorDia horários fixos"
        }
        Lengua.ES -> descripcionFrecuenciaEs()
    }

    private fun descripcionFrecuenciaEs(): String = when {
        esPrueba -> if (intervaloMinutos == 1) "Cada minuto (prueba)" else "Cada $intervaloMinutos min (prueba)"
        !usaHorasFijas -> if (frecuenciaHoras == 1) "Cada hora" else "Cada $frecuenciaHoras h"
        tomasPorDia == 1 -> "1 hora fija"
        else -> "$tomasPorDia horas fijas"
    }

    fun aJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("nombre", nombre)
        .put("dosis", dosis)
        .put("horaInicioMin", horaInicioMin)
        .put("frecuenciaHoras", frecuenciaHoras)
        .put("dias", JSONArray(dias.sorted()))
        .put("horasFijas", JSONArray(horariosFijosOrdenados()))
        .put("intervaloMinutos", intervaloMinutos)
        .put("inicioMs", inicioMs)
        .put("reajustes", JSONArray().apply {
            reajustes.forEach { put(JSONObject().put("d", it.desdeMs).put("a", it.anclaMs)) }
        })
        .put("paciente", paciente.clave)

    private fun horariosFijosOrdenados(): List<Int> = horasFijas.map { it.mod(MINUTOS_DIA) }.distinct().sorted()

    companion object {
        const val MINUTOS_DIA = 24 * 60

        /**
         * Primera toma al registrar una medicina: HOY a la hora elegida. Si esa hora ya
         * pasó, la serie empezó esta mañana y la próxima toma es la siguiente de la serie
         * (ej. primera 8:00 AM cada 4 h, registrada a las 10:00 AM → próxima 12:00 PM).
         */
        fun anclaDeHoy(horaInicioMin: Int, ahoraMs: Long): Long = Calendar.getInstance().apply {
            timeInMillis = ahoraMs
            set(Calendar.HOUR_OF_DAY, horaInicioMin / 60)
            set(Calendar.MINUTE, horaInicioMin % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        /**
         * Primera toma de una medicina nueva del formulario. Si se dejó la hora actual con la
         * que se abrió ([abiertaMs], al minuto), es ese instante aunque se guarde minutos
         * después o ya sea otro día. Si se eligió otra hora o el formulario quedó abierto
         * demasiado tiempo, es [anclaDeHoy].
         */
        internal fun inicioDeNueva(horaInicioMin: Int, abiertaMs: Long, ahoraMs: Long): Long {
            val abierta = Calendar.getInstance().apply { timeInMillis = abiertaMs }
            val dejoHoraActual =
                abierta.get(Calendar.HOUR_OF_DAY) * 60 + abierta.get(Calendar.MINUTE) == horaInicioMin
            return if (dejoHoraActual && ahoraMs - abiertaMs < ListaHoy.RETRASO_MAX_MARCAR_MS) abiertaMs
            else anclaDeHoy(horaInicioMin, ahoraMs)
        }

        /**
         * Id de una medicina nueva (su fecha de registro). Si su primera toma es la hora en que
         * se abrió el formulario, el id queda en ese minuto: así [creadaMs] no la deja por
         * fuera y aparece en la "Lista de hoy" para confirmarla.
         */
        internal fun idDeNueva(inicioMs: Long, abiertaMs: Long, ahoraMs: Long): Long =
            if (inicioMs == abiertaMs) inicioMs + ahoraMs % 60_000L else ahoraMs

        fun desdeJson(o: JSONObject): Medicamento? {
            val nombre = o.optString("nombre").trim()
            if (nombre.isEmpty()) return null
            val freq = o.optInt("frecuenciaHoras", 8).takeIf { it in RANGO_FRECUENCIA } ?: 8
            // Guardados antes de existir las horas fijas no traen este campo: modo intervalo.
            val fijasJson = o.optJSONArray("horasFijas")
            val fijas = buildList {
                if (fijasJson != null) for (i in 0 until fijasJson.length()) {
                    fijasJson.optInt(i, -1).takeIf { it in 0 until MINUTOS_DIA }?.let(::add)
                }
            }.distinct().sorted().take(MAX_HORAS_FIJAS)
            val diasJson = o.optJSONArray("dias")
            val dias = buildSet {
                if (diasJson != null) for (i in 0 until diasJson.length()) {
                    diasJson.optInt(i).takeIf { it in 1..7 }?.let(::add)
                }
            }.ifEmpty { TODOS_LOS_DIAS }
            val reajustesJson = o.optJSONArray("reajustes")
            val reajustes = buildList {
                if (reajustesJson != null && fijas.isEmpty()) for (i in 0 until reajustesJson.length()) {
                    val r = reajustesJson.optJSONObject(i) ?: continue
                    val d = r.optLong("d", 0L)
                    val a = r.optLong("a", 0L)
                    if (d > 0 && a > 0) add(Reajuste(d, a))
                }
            }.distinctBy { it.desdeMs }.sortedBy { it.desdeMs }
            return Medicamento(
                id = o.optLong("id", System.currentTimeMillis()),
                nombre = nombre,
                dosis = o.optString("dosis").trim(),
                horaInicioMin = o.optInt("horaInicioMin", 9 * 60).mod(MINUTOS_DIA),
                frecuenciaHoras = freq,
                dias = dias,
                horasFijas = fijas,
                intervaloMinutos = o.optInt("intervaloMinutos", 0).coerceIn(0, 60),
                inicioMs = o.optLong("inicioMs", 0L).coerceAtLeast(0L),
                reajustes = reajustes,
                // Guardadas antes de existir el campo: adulto.
                paciente = Paciente.desdeClave(o.optString("paciente", Paciente.ADULTO.clave))
            )
        }

        /** Nunca lanza: si el JSON guardado está dañado devuelve lo que se pueda leer. */
        fun listaDesdeJson(json: String?): List<Medicamento> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(json)
                (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(::desdeJson) }
            } catch (e: Exception) {
                emptyList()
            }
        }

        fun listaAJson(lista: List<Medicamento>): String =
            JSONArray().apply { lista.forEach { put(it.aJson()) } }.toString()
    }
}

/**
 * La toma programada a las [desdeMs] se confirmó a las [anclaMs]: desde ahí la serie
 * sigue cada intervalo (8:00 AM confirmada a las 8:30 AM, cada 8 h → 4:30 PM).
 */
data class Reajuste(val desdeMs: Long, val anclaMs: Long)

/** Un tramo de la serie de intervalo: [anclaMs] + k·intervalo dentro de [desdeMs]..[hastaMs]. */
internal data class Tramo(val anclaMs: Long, val desdeMs: Long, val hastaMs: Long)

/** Una toma concreta en el calendario. */
data class Toma(
    val medicamento: Medicamento,
    val instanteMs: Long,
    val minutoDelDia: Int,
    /** -1 = ayer, 0 = hoy, 1 = mañana, … */
    val diasDesdeHoy: Int
) {
    /** Identificador único de esta toma, para recordar si ya se tomó. */
    val clave: String get() = "${medicamento.id}@$instanteMs"
}

/**
 * Cuánto tiempo sigue vigente una toma después de su hora.
 *
 * 0 = al cumplirse la hora, la toma cuenta como completada y el conteo regresivo salta
 * de inmediato a la siguiente dosis (de la misma u otra medicina).
 * Con un valor mayor (ej. 30 * 60 * 1000L) la toma se queda como "¡Es hora!" ese tiempo
 * para que el paciente alcance a marcarla con "Ya la tomé".
 */
const val MARGEN_TOMA_MS = 0L

/** Cálculo de horarios. Usa Calendar (no java.time) porque minSdk es 24. */
object Agenda {

    /** Convierte Calendar.DAY_OF_WEEK (domingo = 1) a 1 = lunes … 7 = domingo. */
    fun diaSemana(cal: Calendar): Int = ((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7) + 1

    private fun inicioDelDia(ms: Long): Calendar = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun tomasDelDia(meds: List<Medicamento>, dia: Calendar, offset: Int): List<Toma> {
        val diaSem = diaSemana(dia)
        val (fijas, intervalo) = meds.partition { it.usaHorasFijas }
        return (tomasDeIntervalo(intervalo, dia, offset) + tomasFijas(fijas, dia, offset, diaSem))
            .sortedBy { it.instanteMs }
    }

    /**
     * Modo intervalo: la serie ancla + k·intervalo que cae dentro de este día, tramo por
     * tramo (ver [Medicamento.tramos]). Nada antes de la primera toma. Las tomas de días
     * no elegidos se saltan.
     */
    private fun tomasDeIntervalo(meds: List<Medicamento>, dia: Calendar, offset: Int): List<Toma> {
        if (meds.isEmpty()) return emptyList()
        val desde = dia.timeInMillis
        val hasta = (dia.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
        val c = Calendar.getInstance()
        return meds.flatMap { m ->
            val paso = m.pasoMinutos * 60_000L
            buildList {
                for (tramo in m.tramos) {
                    val lo = maxOf(desde, tramo.desdeMs)
                    val hi = minOf(hasta - 1, tramo.hastaMs)
                    if (lo > hi) continue
                    val k0 = if (lo <= tramo.anclaMs) 0L else (lo - tramo.anclaMs + paso - 1) / paso
                    var t = tramo.anclaMs + k0 * paso
                    while (t <= hi) {
                        c.timeInMillis = t
                        if (diaSemana(c) in m.dias) {
                            add(Toma(m, t, c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE), offset))
                        }
                        t += paso
                    }
                }
            }
        }
    }

    /** Los reajustes de más de esto se funden en el ancla para que la lista no crezca sin fin. */
    private const val RETENCION_REAJUSTES_MS = 3L * 24 * 60 * 60 * 1000

    /**
     * Recálculo por confirmación real: la toma de las [instanteMs] se confirmó a las
     * [confirmadaMs], así que la próxima pasa a ser confirmadaMs + intervalo (redondeado al
     * minuto). Ej.: 8:00 AM cada 8 h, confirmada a las 8:30 AM → próxima 4:30 PM.
     *
     * null = no se recalcula: horas fijas, una toma que no existe en la serie, o una
     * confirmación atrasada cuando ya pasó la hora de la toma siguiente (se marca, pero
     * no se mueve el horario por una dosis vieja).
     */
    fun reanclar(m: Medicamento, instanteMs: Long, confirmadaMs: Long): Medicamento? {
        if (m.usaHorasFijas) return null
        if (tomasEntre(listOf(m), instanteMs, instanteMs).isEmpty()) return null
        val siguiente = siguienteDe(m, instanteMs)
        if (siguiente != null && siguiente.instanteMs <= confirmadaMs) return null

        val ancla = confirmadaMs - confirmadaMs % 60_000L
        val lista = m.reajustes.filter { it.desdeMs < instanteMs } + Reajuste(instanteMs, ancla)
        val conNuevo = m.copy(reajustes = lista)

        // Los reajustes viejos se funden: la serie arranca en la primera toma del tramo
        // más reciente que se descarta (mismo horario hacia adelante).
        val viejos = lista.count { it.desdeMs < confirmadaMs - RETENCION_REAJUSTES_MS }
        if (viejos == 0) return conNuevo
        val tramo = conNuevo.tramos[viejos]
        val paso = m.pasoMinutos * 60_000L
        val k0 = if (tramo.desdeMs <= tramo.anclaMs) 0L else (tramo.desdeMs - tramo.anclaMs + paso - 1) / paso
        return m.copy(inicioMs = tramo.anclaMs + k0 * paso, reajustes = lista.drop(viejos))
    }

    /** [reanclar] sobre la lista completa a partir de la clave "medId@instante". null = sin cambios. */
    fun reanclarLista(meds: List<Medicamento>, clave: String, confirmadaMs: Long): List<Medicamento>? {
        val id = clave.substringBefore('@').toLongOrNull() ?: return null
        val instante = clave.substringAfter('@').toLongOrNull() ?: return null
        val m = meds.firstOrNull { it.id == id } ?: return null
        val nuevo = reanclar(m, instante, confirmadaMs) ?: return null
        return meds.map { if (it.id == id) nuevo else it }
    }

    /** "Deshacer" de una toma: quita su reajuste y el horario vuelve a ser el de antes. null = sin cambios. */
    fun quitarReajuste(meds: List<Medicamento>, clave: String): List<Medicamento>? {
        val id = clave.substringBefore('@').toLongOrNull() ?: return null
        val instante = clave.substringAfter('@').toLongOrNull() ?: return null
        val m = meds.firstOrNull { it.id == id } ?: return null
        if (m.reajustes.none { it.desdeMs == instante }) return null
        return meds.map { if (it.id == id) it.copy(reajustes = it.reajustes.filterNot { r -> r.desdeMs == instante }) else it }
    }

    /** Modo horas fijas (medicinas guardadas antes): las mismas horas cada día elegido. */
    private fun tomasFijas(meds: List<Medicamento>, dia: Calendar, offset: Int, diaSem: Int): List<Toma> {
        return meds.filter { diaSem in it.dias }.flatMap { m ->
            m.horariosDelDia.map { min ->
                val c = (dia.clone() as Calendar).apply {
                    set(Calendar.HOUR_OF_DAY, min / 60)
                    set(Calendar.MINUTE, min % 60)
                }
                Toma(m, c.timeInMillis, min, offset)
            }
        }.sortedBy { it.instanteMs }
    }

    /** Todas las tomas programadas entre dos instantes (ambos incluidos), en orden. */
    fun tomasEntre(meds: List<Medicamento>, desdeMs: Long, hastaMs: Long): List<Toma> {
        if (meds.isEmpty() || hastaMs < desdeMs) return emptyList()
        val hoy = inicioDelDia(System.currentTimeMillis())
        val dia = inicioDelDia(desdeMs)
        val resultado = mutableListOf<Toma>()
        while (dia.timeInMillis <= hastaMs) {
            val offset = ((dia.timeInMillis - hoy.timeInMillis) / (24L * 60 * 60 * 1000)).toInt()
            tomasDelDia(meds, dia, offset).filterTo(resultado) { it.instanteMs in desdeMs..hastaMs }
            dia.add(Calendar.DAY_OF_MONTH, 1)
        }
        return resultado.sortedBy { it.instanteMs }
    }

    /** Todas las tomas programadas para hoy (pasadas y futuras). */
    fun tomasDeHoy(meds: List<Medicamento>, ahoraMs: Long): List<Toma> =
        tomasDelDia(meds, inicioDelDia(ahoraMs), 0)

    /**
     * La siguiente toma de UNA medicina: la primera que no se ha marcado como tomada y
     * cuya hora no pasó hace más de [margenMs]. Empieza en ayer para cubrir una toma de
     * las 11:50 PM que sigue dentro del margen pasada la medianoche.
     */
    fun siguienteDe(m: Medicamento, ahoraMs: Long, tomadas: Set<String> = emptySet(), margenMs: Long = 0L): Toma? {
        val dia = inicioDelDia(ahoraMs).apply { add(Calendar.DAY_OF_MONTH, -1) }
        for (offset in -1..7) {
            tomasDelDia(listOf(m), dia, offset)
                .firstOrNull { it.instanteMs > ahoraMs - margenMs && it.clave !in tomadas }
                ?.let { return it }
            dia.add(Calendar.DAY_OF_MONTH, 1)
        }
        return null
    }

    /** La siguiente toma de cada medicina (una por medicina), de la más cercana a la más lejana. */
    fun siguientePorMedicamento(
        meds: List<Medicamento>,
        ahoraMs: Long,
        tomadas: Set<String> = emptySet(),
        margenMs: Long = 0L
    ): List<Toma> = meds.mapNotNull { siguienteDe(it, ahoraMs, tomadas, margenMs) }.sortedBy { it.instanteMs }

    /** La toma más inmediata de todas (null si no hay medicinas). */
    fun proximaToma(
        meds: List<Medicamento>,
        ahoraMs: Long,
        tomadas: Set<String> = emptySet(),
        margenMs: Long = 0L
    ): Toma? = siguientePorMedicamento(meds, ahoraMs, tomadas, margenMs).firstOrNull()

    /** Descarta registros de tomas de hace más de 3 días para que no crezcan sin fin. */
    fun podarTomadas(tomadas: Set<String>, ahoraMs: Long): Set<String> {
        val limite = ahoraMs - 3L * 24 * 60 * 60 * 1000
        return tomadas.filterTo(mutableSetOf()) { c ->
            (c.substringAfter('@').toLongOrNull() ?: 0L) > limite
        }
    }

    /**
     * "Faltan 1 hora y 5 minutos" ("1 hour and 5 minutes left" con [ingles]), para
     * lectores de pantalla. Portugués: "Faltam 1 hora e 5 minutos", "Falta 1 minuto".
     */
    fun describirRestante(restanteMs: Long, ingles: Boolean = false): String =
        describirRestante(restanteMs, Lengua.de(ingles))

    fun describirRestante(restanteMs: Long, lengua: Lengua): String {
        val minutosTotales = (restanteMs.coerceAtLeast(0) + 59_999) / 60_000
        val h = minutosTotales / 60
        val m = minutosTotales % 60
        if (lengua == Lengua.PT) {
            val partes = buildList {
                if (h > 0) add(if (h == 1L) "1 hora" else "$h horas")
                if (m > 0 || h == 0L) add(if (m == 1L) "1 minuto" else "$m minutos")
            }
            // Singular solo si es exactamente "1 hora" o "1 minuto"; "1 hora e 5 minutos" va en plural.
            val verbo = if (partes.size == 1 && (h == 1L || (h == 0L && m == 1L))) "Falta" else "Faltam"
            return "$verbo " + partes.joinToString(" e ")
        }
        if (lengua == Lengua.EN) {
            val partes = buildList {
                if (h > 0) add(if (h == 1L) "1 hour" else "$h hours")
                if (m > 0 || h == 0L) add(if (m == 1L) "1 minute" else "$m minutes")
            }
            return partes.joinToString(" and ") + " left"
        }
        val partes = buildList {
            if (h > 0) add(if (h == 1L) "1 hora" else "$h horas")
            if (m > 0 || h == 0L) add(if (m == 1L) "1 minuto" else "$m minutos")
        }
        return "Faltan " + partes.joinToString(" y ")
    }

    fun formatearHora(minutoDelDia: Int): String {
        val h = minutoDelDia / 60
        val m = minutoDelDia % 60
        val amPm = if (h >= 12) "PM" else "AM"
        val h12 = if (h % 12 == 0) 12 else h % 12
        return String.format(Locale.ROOT, "%d:%02d %s", h12, m, amPm)
    }

    fun formatearCuentaRegresiva(restanteMs: Long): String {
        val total = (restanteMs.coerceAtLeast(0) + 999) / 1000 // redondeo hacia arriba
        return String.format(Locale.ROOT, "%02d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
    }

    /** "Hoy", "Mañana" o el nombre del día ("Today", "Tomorrow"… con [ingles]). */
    fun etiquetaDia(toma: Toma, ingles: Boolean = false): String = etiquetaDia(toma, Lengua.de(ingles))

    /** "Hoy" / "Today" / "Hoje", "Mañana" / "Tomorrow" / "Amanhã"… o el nombre del día. */
    fun etiquetaDia(toma: Toma, lengua: Lengua): String {
        fun t(es: String, en: String, pt: String) = when (lengua) {
            Lengua.ES -> es
            Lengua.EN -> en
            Lengua.PT -> pt
        }
        return when (toma.diasDesdeHoy) {
            -1 -> t("Ayer", "Yesterday", "Ontem")
            0 -> t("Hoy", "Today", "Hoje")
            1 -> t("Mañana", "Tomorrow", "Amanhã")
            else -> {
                val c = Calendar.getInstance().apply { timeInMillis = toma.instanteMs }
                nombresDias(lengua)[diaSemana(c) - 1]
            }
        }
    }

    fun describirDias(dias: Set<Int>, ingles: Boolean = false): String = describirDias(dias, Lengua.de(ingles))

    /** "Todos los días" / "Every day" / "Todos os dias", "Lunes a viernes"…, o la lista de días. */
    fun describirDias(dias: Set<Int>, lengua: Lengua): String {
        fun t(es: String, en: String, pt: String) = when (lengua) {
            Lengua.ES -> es
            Lengua.EN -> en
            Lengua.PT -> pt
        }
        return when {
            dias.size == 7 -> t("Todos los días", "Every day", "Todos os dias")
            dias == setOf(1, 2, 3, 4, 5) -> t("Lunes a viernes", "Monday to Friday", "Segunda a sexta")
            dias == setOf(6, 7) -> t("Fines de semana", "Weekends", "Fins de semana")
            else -> dias.sorted().joinToString(", ") { nombresDias(lengua)[it - 1] }
        }
    }
}
