package com.example.unsuspiro

import org.json.JSONArray
import org.json.JSONObject

enum class EstadoDosis { TOMADA, OMITIDA }

/**
 * Una dosis del historial. Guarda nombre y dosis tal como estaban, así el historial se
 * sigue leyendo aunque la medicina se edite o se elimine.
 */
data class RegistroDosis(
    /** Igual que [Toma.clave]: "medId@instante". */
    val clave: String,
    val medId: Long,
    val nombre: String,
    val dosis: String,
    /** Hora programada de la toma. */
    val instanteMs: Long,
    val estado: EstadoDosis,
    /** Cuándo se marcó (tomada) o cuándo se dio por perdida (omitida). */
    val registradoMs: Long
)

/** Cómo fue un día para la tarjeta "Resumen semanal" (constancia). */
enum class DiaConstancia {
    /** Todas las tomas registradas de ese día se cumplieron. */
    COMPLETO,
    /** Unas sí y otras no. */
    PARCIAL,
    /** Ninguna se cumplió. */
    OMITIDO,
    /** No hubo tomas registradas (sin medicinas ese día, o hoy todavía nada). */
    SIN_TOMAS
}

/**
 * Constancia de los últimos 7 días, a partir del historial (solo lectura).
 * @param dias los 7 días; el último es hoy.
 * @param cumplidos días COMPLETOS de esos 7.
 * @param conTomas días que tuvieron tomas de esos 7 (los SIN_TOMAS no cuentan).
 * @param racha días COMPLETOS seguidos hasta hoy, en todo el historial guardado. Un día sin
 *   tomas no la corta (por ejemplo, una medicina que solo se toma entre semana).
 */
data class Constancia(val dias: List<DiaConstancia>, val cumplidos: Int, val conTomas: Int, val racha: Int)

/** Lógica del historial de dosis. Funciones puras: se prueban en HistorialTest. */
object Historial {

    /**
     * Una toma sin marcar pasa a "Omitida" 30 minutos después de su hora: la alarma suena
     * hasta 10 minutos y quedan 20 de margen por si la toma un poco tarde. Si después
     * confirma "Ya la tomé", el registro se corrige a "Tomada".
     */
    const val MARGEN_OMISION_MS = 30L * 60 * 1000
    private const val DIA_MS = 24L * 60 * 60 * 1000
    /** Días de historial que la app promete guardar (atajo "30 días", exportar por voz). */
    const val DIAS_RETENCION = 30
    /**
     * Periodo de gracia: los registros NO se borran justo el día 30, sino 5 días después.
     * Así, si el usuario se olvida de exportar ese día, no pierde nada.
     */
    const val DIAS_GRACIA = 5
    /** Días que de verdad se guardan antes de borrar (30 + 5 de gracia = 35). */
    const val DIAS_GUARDADOS = DIAS_RETENCION + DIAS_GRACIA
    /** Lo más viejo que esto se borra solo (35 días). */
    const val RETENCION_MS = DIAS_GUARDADOS * DIA_MS
    /** Desde esta antigüedad se avisa que el registro se borrará pronto. */
    const val AVISO_BORRADO_MS = 25L * DIA_MS
    /** Tope de registros, por si hay muchas medicinas con tomas frecuentes. */
    const val MAX_REGISTROS = 3000
    /** Al revisar omisiones tras mucho tiempo sin abrir la app, no se mira más atrás de esto. */
    private const val VENTANA_MAX_MS = 14L * 24 * 60 * 60 * 1000

    /** Los ids de medicinas nuevas son la hora de creación (ver PantallaAgregarMedicamento). */
    private const val ID_ES_FECHA_DESDE = 1_000_000_000_000L

    fun claveDe(medId: Long, instanteMs: Long) = "$medId@$instanteMs"

    /**
     * Adherencia de los últimos 7 días (el último es hoy): tomadas / registradas de cada
     * día, de 0 a 1. null = ese día no tiene dosis registradas.
     */
    fun adherenciaSemanal(lista: List<RegistroDosis>, ahoraMs: Long): List<Float?> {
        val hoy = java.util.Calendar.getInstance().apply {
            timeInMillis = ahoraMs
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }
        return (6 downTo 0).map { atras ->
            val desde = (hoy.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_MONTH, -atras) }.timeInMillis
            val hasta = (hoy.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_MONTH, -atras + 1) }.timeInMillis
            val delDia = lista.filter { it.instanteMs in desde until hasta }
            if (delDia.isEmpty()) null else delDia.count { it.estado == EstadoDosis.TOMADA }.toFloat() / delDia.size
        }
    }

    /** Constancia de los últimos 7 días y racha actual (ver [Constancia]). */
    fun constancia(lista: List<RegistroDosis>, ahoraMs: Long): Constancia {
        val hoy = java.util.Calendar.getInstance().apply {
            timeInMillis = ahoraMs
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }
        // Índice 0 = hoy, 1 = ayer… hasta lo que guarda el historial (35 días).
        val porDia = (0 until DIAS_GUARDADOS).map { atras ->
            val desde = (hoy.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_MONTH, -atras) }.timeInMillis
            val hasta = (hoy.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_MONTH, -atras + 1) }.timeInMillis
            estadoDelDia(lista.filter { it.instanteMs in desde until hasta })
        }
        val semana = porDia.take(7).reversed()
        return Constancia(
            dias = semana,
            cumplidos = semana.count { it == DiaConstancia.COMPLETO },
            conTomas = semana.count { it != DiaConstancia.SIN_TOMAS },
            racha = porDia.asSequence().filter { it != DiaConstancia.SIN_TOMAS }.takeWhile { it == DiaConstancia.COMPLETO }.count()
        )
    }

    private fun estadoDelDia(delDia: List<RegistroDosis>): DiaConstancia {
        if (delDia.isEmpty()) return DiaConstancia.SIN_TOMAS
        val tomadas = delDia.count { it.estado == EstadoDosis.TOMADA }
        return when (tomadas) {
            delDia.size -> DiaConstancia.COMPLETO
            0 -> DiaConstancia.OMITIDO
            else -> DiaConstancia.PARCIAL
        }
    }

    private fun partesDe(clave: String): Pair<Long, Long>? {
        val id = clave.substringBefore('@').toLongOrNull() ?: return null
        val t = clave.substringAfter('@').toLongOrNull() ?: return null
        return id to t
    }

    /** Marca (o corrige de "Omitida" a "Tomada") una dosis. */
    fun registrarTomada(lista: List<RegistroDosis>, meds: List<Medicamento>, clave: String, ahoraMs: Long): List<RegistroDosis> {
        val (id, instante) = partesDe(clave) ?: return lista
        val med = meds.firstOrNull { it.id == id }
        val previo = lista.firstOrNull { it.clave == clave }
        val nuevo = RegistroDosis(
            clave = clave,
            medId = id,
            nombre = med?.nombre ?: previo?.nombre ?: "Medicina",
            dosis = med?.dosis ?: previo?.dosis.orEmpty(),
            instanteMs = instante,
            estado = EstadoDosis.TOMADA,
            registradoMs = ahoraMs
        )
        return lista.filterNot { it.clave == clave } + nuevo
    }

    /**
     * Desmarcar: si la hora ya pasó hace más del margen queda como omitida; si no,
     * se quita del historial (todavía está a tiempo de tomarla).
     */
    fun quitarTomada(lista: List<RegistroDosis>, clave: String, ahoraMs: Long): List<RegistroDosis> {
        val previo = lista.firstOrNull { it.clave == clave } ?: return lista
        val resto = lista.filterNot { it.clave == clave }
        return if (previo.instanteMs < ahoraMs - MARGEN_OMISION_MS) {
            resto + previo.copy(estado = EstadoDosis.OMITIDA, registradoMs = ahoraMs)
        } else resto
    }

    /**
     * Tomas programadas en (desdeMs, hastaMs] que nadie marcó: se registran como omitidas.
     * Se omiten las medicinas en modo prueba (sonarían cada minuto) y las tomas anteriores
     * a la creación de la medicina.
     */
    fun omitidasNuevas(
        meds: List<Medicamento>,
        historial: List<RegistroDosis>,
        tomadas: Set<String>,
        desdeMs: Long,
        hastaMs: Long,
        ahoraMs: Long
    ): List<RegistroDosis> {
        if (hastaMs <= desdeMs) return emptyList()
        val desde = maxOf(desdeMs, hastaMs - VENTANA_MAX_MS)
        val conocidas = historial.mapTo(HashSet()) { it.clave } + tomadas
        val reales = meds.filterNot { it.esPrueba }
        return Agenda.tomasEntre(reales, desde, hastaMs)
            .filter { t ->
                val creada = t.medicamento.id.takeIf { it >= ID_ES_FECHA_DESDE } ?: 0L
                t.instanteMs > desde && t.instanteMs >= creada && t.clave !in conocidas
            }
            .map { t ->
                RegistroDosis(t.clave, t.medicamento.id, t.medicamento.nombre, t.medicamento.dosis,
                    t.instanteMs, EstadoDosis.OMITIDA, ahoraMs)
            }
    }

    /** Borra lo más viejo que [RETENCION_MS] (35 días) y deja como máximo [MAX_REGISTROS]. */
    fun podar(lista: List<RegistroDosis>, ahoraMs: Long): List<RegistroDosis> =
        lista.filter { it.instanteMs > ahoraMs - RETENCION_MS }
            .sortedByDescending { it.instanteMs }
            .take(MAX_REGISTROS)

    /** true si algún registro tiene más de 25 días: avisa con tiempo antes de la limpieza (día 35). */
    fun hayProximosABorrar(lista: List<RegistroDosis>, ahoraMs: Long): Boolean =
        lista.any { it.instanteMs <= ahoraMs - AVISO_BORRADO_MS }

    // ── Pantalla: pestañas, páginas y fecha de cada tarjeta ──

    /** Pestañas del Historial. El texto de cada una sale de strings_historial.xml (PantallaHistorial). */
    enum class Filtro { TODAS, TOMADAS, OMITIDAS }

    /** Registros por página: pocos, para que la lista se dibuje rápido aunque haya miles. */
    const val TAM_PAGINA = 12

    /** Filtra por estado; siempre el más reciente primero. */
    fun filtrar(lista: List<RegistroDosis>, filtro: Filtro): List<RegistroDosis> =
        lista.filter {
            when (filtro) {
                Filtro.TODAS -> true
                Filtro.TOMADAS -> it.estado == EstadoDosis.TOMADA
                Filtro.OMITIDAS -> it.estado == EstadoDosis.OMITIDA
            }
        }.sortedByDescending { it.instanteMs }

    /** Una página de la lista. [indice] empieza en 0; [total] es al menos 1 (lista vacía = 1 página). */
    data class Pagina(val registros: List<RegistroDosis>, val indice: Int, val total: Int)

    /** Corta la página pedida; si ya no existe (la lista se achicó), devuelve la última. */
    fun pagina(lista: List<RegistroDosis>, indice: Int, tam: Int = TAM_PAGINA): Pagina {
        val total = maxOf(1, (lista.size + tam - 1) / tam)
        val i = indice.coerceIn(0, total - 1)
        return Pagina(lista.drop(i * tam).take(tam), i, total)
    }

    // Nombres de días y meses por idioma. Las funciones de fecha reciben una [Lengua]
    // (desde Android se pasa Idioma.lengua()); las versiones con `ingles` siguen para el código
    // antiguo (false = español, el idioma base). Portugués: día/mes/año, como el español.
    private val MESES_CORTOS = listOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic")
    private val MESES_CORTOS_EN = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val MESES_CORTOS_PT = listOf("Jan", "Fev", "Mar", "Abr", "Mai", "Jun", "Jul", "Ago", "Set", "Out", "Nov", "Dez")

    private fun nombreDia(c: java.util.Calendar, lengua: Lengua): String =
        nombresDias(lengua)[Agenda.diaSemana(c) - 1]

    /** "25 Mar - 12:00 PM" (inglés: "Mar 25 - 12:00 PM") */
    fun fechaTarjeta(ms: Long, ingles: Boolean = false): String = fechaTarjeta(ms, Lengua.de(ingles))

    /** "25 Mar - 12:00 PM" / "Mar 25 - 12:00 PM" / "25 Out - 12:00 PM". */
    fun fechaTarjeta(ms: Long, lengua: Lengua): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        val dia = c.get(java.util.Calendar.DAY_OF_MONTH)
        val mes = c.get(java.util.Calendar.MONTH)
        val fecha = when (lengua) {
            Lengua.EN -> "${MESES_CORTOS_EN[mes]} $dia"
            Lengua.PT -> "$dia ${MESES_CORTOS_PT[mes]}"
            Lengua.ES -> "$dia ${MESES_CORTOS[mes]}"
        }
        return "$fecha - ${horaCorta(ms)}"
    }

    // ── Rangos de fechas para exportar ──
    // Todos los rangos son [desdeMs, hastaMs): desde la medianoche local del primer día
    // hasta la medianoche local del día siguiente al último. Los días se suman con Calendar
    // (no con 24 h fijas) para que los cambios de horario no corran un día.

    private fun sumarDias(medianocheMs: Long, dias: Int): Long = java.util.Calendar.getInstance().apply {
        timeInMillis = medianocheMs
        add(java.util.Calendar.DAY_OF_MONTH, dias)
    }.timeInMillis

    /** Los últimos [dias] días contando hoy: con 15 es de hace 14 días a hoy, ambos completos. */
    fun rangoUltimosDias(dias: Int, ahoraMs: Long): Pair<Long, Long> {
        val hoy = inicioDelDia(ahoraMs)
        return sumarDias(hoy, -(dias.coerceAtLeast(1) - 1)) to sumarDias(hoy, 1)
    }

    /** Registros con hora programada dentro de [desdeMs, hastaMs). */
    fun enRango(lista: List<RegistroDosis>, desdeMs: Long, hastaMs: Long): List<RegistroDosis> =
        lista.filter { it.instanteMs >= desdeMs && it.instanteMs < hastaMs }

    /**
     * El selector de fechas de Material usa la medianoche UTC de cada día. Esto la pasa
     * a la medianoche LOCAL del mismo día del calendario (si no, en Colombia, UTC-5,
     * el "15 de octubre" del selector sería el 14 a las 7 PM).
     */
    fun diaLocalDesdeUtc(utcMs: Long): Long {
        val u = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMs }
        return java.util.Calendar.getInstance().apply {
            clear()
            set(u.get(java.util.Calendar.YEAR), u.get(java.util.Calendar.MONTH), u.get(java.util.Calendar.DAY_OF_MONTH))
        }.timeInMillis
    }

    /** Lo contrario: el día local de [localMs] como medianoche UTC, para el selector. */
    fun utcDesdeDiaLocal(localMs: Long): Long {
        val l = java.util.Calendar.getInstance().apply { timeInMillis = localMs }
        return java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(l.get(java.util.Calendar.YEAR), l.get(java.util.Calendar.MONTH), l.get(java.util.Calendar.DAY_OF_MONTH))
        }.timeInMillis
    }

    /** Selección del calendario (UTC; [finUtc] null = un solo día) → rango local [desde, hasta). */
    fun rangoDesdeSelector(inicioUtc: Long, finUtc: Long?): Pair<Long, Long> {
        val a = diaLocalDesdeUtc(inicioUtc)
        val b = diaLocalDesdeUtc(finUtc ?: inicioUtc)
        return minOf(a, b) to sumarDias(maxOf(a, b), 1)
    }

    /** Días que abarca un rango [desde, hasta) de días completos. */
    fun diasEnRango(desdeMs: Long, hastaMs: Long): Int {
        var n = 0
        var d = desdeMs
        while (d < hastaMs && n < 400) { d = sumarDias(d, 1); n++ }
        return n
    }

    /** "15/10/2026 al 22/10/2026" (o un solo día). Inglés: "10/15/2026 to 10/22/2026". */
    fun descripcionPeriodo(desdeMs: Long, hastaMs: Long, ingles: Boolean = false): String =
        descripcionPeriodo(desdeMs, hastaMs, Lengua.de(ingles))

    /** Portugués: "15/10/2026 a 22/10/2026". */
    fun descripcionPeriodo(desdeMs: Long, hastaMs: Long, lengua: Lengua): String {
        val ultimo = fechaCorta(hastaMs - 1, lengua)
        val primero = fechaCorta(desdeMs, lengua)
        return when {
            primero == ultimo -> primero
            lengua == Lengua.EN -> "$primero to $ultimo"
            lengua == Lengua.PT -> "$primero a $ultimo"
            else -> "$primero al $ultimo"
        }
    }

    /** "14/10/2026" (día/mes/año); en inglés "10/14/2026" (mes/día/año). */
    fun fechaCorta(ms: Long, ingles: Boolean = false): String = fechaCorta(ms, Lengua.de(ingles))

    /** Español y portugués: día/mes/año; inglés: mes/día/año. */
    fun fechaCorta(ms: Long, lengua: Lengua): String {
        val ingles = lengua == Lengua.EN
        val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        val dia = c.get(java.util.Calendar.DAY_OF_MONTH)
        val mes = c.get(java.util.Calendar.MONTH) + 1
        return String.format(
            java.util.Locale.ROOT, "%02d/%02d/%04d",
            if (ingles) mes else dia, if (ingles) dia else mes, c.get(java.util.Calendar.YEAR)
        )
    }

    /** "9:00 AM" */
    fun horaCorta(ms: Long): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        return Agenda.formatearHora(c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE))
    }

    /** "Lunes 14/10/2026" (inglés: "Monday 10/14/2026"): encabezado de cada día en los reportes. */
    fun encabezadoReporte(inicioDiaMs: Long, ingles: Boolean = false): String =
        encabezadoReporte(inicioDiaMs, Lengua.de(ingles))

    /** Portugués: "Segunda-feira 14/10/2026". */
    fun encabezadoReporte(inicioDiaMs: Long, lengua: Lengua): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = inicioDiaMs }
        return "${nombreDia(c, lengua)} ${fechaCorta(inicioDiaMs, lengua)}"
    }

    /** Registros agrupados por día (más reciente primero) para los reportes. */
    fun porDiaParaReporte(lista: List<RegistroDosis>): List<Pair<Long, List<RegistroDosis>>> =
        lista.sortedByDescending { it.instanteMs }.groupBy { inicioDelDia(it.instanteMs) }.toList()

    /** Texto de la columna Medicamento en PDF y Excel: "Aspirina (100 mg)" + marca si se eliminó. */
    fun textoMedicamento(r: RegistroDosis, activa: Boolean, txtEliminada: String): String = buildString {
        append(r.nombre)
        if (r.dosis.isNotBlank()) append(" (").append(r.dosis).append(")")
        if (!activa) append(" · ").append(txtEliminada)
    }

    /** Un día del historial, con sus conteos. */
    data class GrupoDia(
        /** Medianoche del día: sirve de clave estable para la lista. */
        val inicioDiaMs: Long,
        val etiqueta: String,
        val registros: List<RegistroDosis>,
        val tomadas: Int,
        val omitidas: Int
    )

    private val NOMBRES_MESES = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre"
    )

    private fun inicioDelDia(ms: Long): Long = java.util.Calendar.getInstance().apply {
        timeInMillis = ms
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    private val NOMBRES_MESES_EN = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    private val NOMBRES_MESES_PT = listOf(
        "janeiro", "fevereiro", "março", "abril", "maio", "junho",
        "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"
    )

    /** "Hoy", "Ayer" o "Lunes 14 de octubre" (inglés: "Today", "Yesterday" o "Monday, October 14"). */
    fun etiquetaFecha(ms: Long, ahoraMs: Long, ingles: Boolean = false): String =
        etiquetaFecha(ms, ahoraMs, Lengua.de(ingles))

    /** Portugués: "Hoje", "Ontem" o "Segunda-feira, 14 de outubro". */
    fun etiquetaFecha(ms: Long, ahoraMs: Long, lengua: Lengua): String {
        val dia = inicioDelDia(ms)
        val hoy = inicioDelDia(ahoraMs)
        val ayer = inicioDelDia(hoy - 12L * 60 * 60 * 1000) // a prueba de cambios de horario
        if (dia == hoy) return when (lengua) {
            Lengua.ES -> "Hoy"
            Lengua.EN -> "Today"
            Lengua.PT -> "Hoje"
        }
        if (dia == ayer) return when (lengua) {
            Lengua.ES -> "Ayer"
            Lengua.EN -> "Yesterday"
            Lengua.PT -> "Ontem"
        }
        val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        val numero = c.get(java.util.Calendar.DAY_OF_MONTH)
        val mes = c.get(java.util.Calendar.MONTH)
        return when (lengua) {
            Lengua.EN -> "${nombreDia(c, lengua)}, ${NOMBRES_MESES_EN[mes]} $numero"
            Lengua.PT -> "${nombreDia(c, lengua)}, $numero de ${NOMBRES_MESES_PT[mes]}"
            Lengua.ES -> "${nombreDia(c, lengua)} $numero de ${NOMBRES_MESES[mes]}"
        }
    }

    /** Agrupa por día (más reciente primero) para la lista del Historial. */
    fun agruparPorDia(lista: List<RegistroDosis>, ahoraMs: Long, ingles: Boolean = false): List<GrupoDia> =
        agruparPorDia(lista, ahoraMs, Lengua.de(ingles))

    fun agruparPorDia(lista: List<RegistroDosis>, ahoraMs: Long, lengua: Lengua): List<GrupoDia> =
        lista.sortedByDescending { it.instanteMs }
            .groupBy { inicioDelDia(it.instanteMs) }
            .map { (dia, registros) ->
                val tomadas = registros.count { it.estado == EstadoDosis.TOMADA }
                GrupoDia(dia, etiquetaFecha(dia, ahoraMs, lengua), registros, tomadas, registros.size - tomadas)
            }

    /** Para la pantalla: más reciente primero; por defecto solo medicinas activas. */
    fun paraMostrar(lista: List<RegistroDosis>, idsActivos: Set<Long>, soloActivas: Boolean): List<RegistroDosis> =
        lista.filter { !soloActivas || it.medId in idsActivos }.sortedByDescending { it.instanteMs }

    // ── JSON (DataStore) ──

    fun listaAJson(lista: List<RegistroDosis>): String = JSONArray().apply {
        lista.forEach {
            put(
                JSONObject()
                    .put("c", it.clave)
                    .put("m", it.medId)
                    .put("n", it.nombre)
                    .put("d", it.dosis)
                    .put("t", it.instanteMs)
                    .put("e", if (it.estado == EstadoDosis.TOMADA) "T" else "O")
                    .put("r", it.registradoMs)
            )
        }
    }.toString()

    /** Nunca lanza: si el JSON está dañado devuelve lo que se pueda leer. */
    fun listaDesdeJson(json: String?): List<RegistroDosis> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val clave = o.optString("c").takeIf { it.contains('@') } ?: return@mapNotNull null
                RegistroDosis(
                    clave = clave,
                    medId = o.optLong("m"),
                    nombre = o.optString("n").ifBlank { "Medicina" },
                    dosis = o.optString("d"),
                    instanteMs = o.optLong("t"),
                    estado = if (o.optString("e") == "T") EstadoDosis.TOMADA else EstadoDosis.OMITIDA,
                    registradoMs = o.optLong("r")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
