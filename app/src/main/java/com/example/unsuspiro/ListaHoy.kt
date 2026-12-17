package com.example.unsuspiro

import java.util.Calendar

/** Cómo va cada toma del itinerario del Dashboard. */
internal enum class EstadoItinerario { Tomada, Pendiente, SinConfirmar }

/**
 * Qué muestran las tarjetas "Tomas de hoy" y "Lista de hoy" del Dashboard.
 * Funciones puras: se prueban en ListaHoyTest.
 */
internal object ListaHoy {

    fun estadoDe(t: Toma, tomadas: Set<String>, ahoraMs: Long): EstadoItinerario = when {
        t.clave in tomadas -> EstadoItinerario.Tomada
        t.instanteMs > ahoraMs - MARGEN_TOMA_MS -> EstadoItinerario.Pendiente
        else -> EstadoItinerario.SinConfirmar // ya pasó su hora y nadie la marcó
    }

    /**
     * Las tomas de hoy, en orden de hora, sin las anteriores al registro de cada medicina:
     * una medicina agregada a las 10 PM con primera toma a las 9 AM no tiene tomas
     * "sin confirmar" de esta mañana (aún no existía).
     */
    fun tomasDeHoy(meds: List<Medicamento>, ahoraMs: Long): List<Toma> =
        Agenda.tomasDeHoy(meds, ahoraMs).filter { it.instanteMs >= it.medicamento.creadaMs }

    /**
     * "Pendientes hoy" (tarjeta Recordatorios): tomas de hoy cuya hora aún no llega y que
     * no se han marcado. Baja al marcar una toma y cuando su hora pasa sin marcarse.
     */
    fun pendientesDeHoy(tomasHoy: List<Toma>, tomadas: Set<String>, ahoraMs: Long): List<Toma> =
        tomasHoy.filter { estadoDe(it, tomadas, ahoraMs) == EstadoItinerario.Pendiente }

    /**
     * Hasta cuánto después de su hora se puede marcar una toma con "Ya la tomé". Si es un
     * intervalo más corto (cada 1 h), el límite es el intervalo: así nunca hay dos tomas
     * de la misma medicina esperando a la vez.
     */
    const val RETRASO_MAX_MARCAR_MS = 2L * 60 * 60 * 1000

    fun ventanaMarcar(m: Medicamento): Long {
        val paso = m.pasoMinutos * 60_000L
        return if (m.usaHorasFijas || paso <= 0) RETRASO_MAX_MARCAR_MS else minOf(RETRASO_MAX_MARCAR_MS, paso)
    }

    /**
     * Solo se puede marcar una toma cuya hora ya llegó: nunca una dosis anticipada.
     * Pasada la hora, se puede marcar con retraso (ver [siguientesParaMarcar]); si ya se
     * registró como omitida en el historial, al marcarla se corrige a "Tomada".
     */
    fun sePuedeMarcar(instanteMs: Long, ahoraMs: Long): Boolean = instanteMs <= ahoraMs

    /**
     * La toma de cada medicina que muestran "Lista de hoy", "Recordatorios" y el asistente:
     * la que ya pasó su hora y aún no se marca (hasta [ventanaMarcar] de retraso), o si no
     * hay, la siguiente. Nunca una toma anterior al registro de la medicina.
     * El contador del Dashboard no usa esto: sigue saltando a la próxima dosis a su hora.
     */
    fun siguientesParaMarcar(meds: List<Medicamento>, ahoraMs: Long, tomadas: Set<String>): List<Toma> =
        meds.mapNotNull { m ->
            var margen = ventanaMarcar(m)
            if (m.creadaMs > 0) margen = minOf(margen, (ahoraMs - m.creadaMs + 1).coerceAtLeast(0))
            Agenda.siguienteDe(m, ahoraMs, tomadas, margen)
        }.sortedBy { it.instanteMs }

    /** Las tomas de mañana (de 0:00 a 23:59), en orden de hora. */
    fun tomasDeManana(meds: List<Medicamento>, ahoraMs: Long): List<Toma> {
        val manana = Calendar.getInstance().apply {
            timeInMillis = ahoraMs
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, 1)
        }
        val desde = manana.timeInMillis
        manana.add(Calendar.DAY_OF_MONTH, 1)
        return Agenda.tomasEntre(meds, desde, manana.timeInMillis - 1)
    }

    /**
     * "Tomas de hoy": solo las dosis de hoy ya confirmadas, las [n] más recientes en orden
     * de hora. Nunca muestra pendientes (esas están en "Lista de hoy" y en la tarjeta principal).
     */
    fun confirmadasDeHoy(tomasHoy: List<Toma>, tomadas: Set<String>, n: Int): List<Toma> =
        tomasHoy.filter { it.clave in tomadas }.takeLast(n)

    /**
     * "Lista de hoy": el itinerario alrededor de "ahora", con la última toma ya pasada como
     * referencia y las siguientes por tomar.
     *
     * Si sobran filas, se completan con las primeras tomas de [manana], en orden de hora:
     * así una medicina recién agregada cuya próxima toma ya es mañana (por ejemplo, de
     * noche) siempre se ve. Vacía solo si no hay nada ni hoy ni mañana.
     */
    fun itinerario(
        tomasHoy: List<Toma>,
        manana: List<Toma>,
        tomadas: Set<String>,
        ahoraMs: Long,
        n: Int
    ): List<Toma> {
        val primeraPendiente = tomasHoy.indexOfFirst { estadoDe(it, tomadas, ahoraMs) == EstadoItinerario.Pendiente }
        if (primeraPendiente < 0) {
            if (manana.isEmpty()) return emptyList()
            // La última de hoy como referencia (si la hay) y lo que viene mañana.
            val referencia = if (n >= 2) tomasHoy.takeLast(1) else emptyList()
            return referencia + manana.take(n - referencia.size)
        }
        if (tomasHoy.size <= n) return tomasHoy + manana.take(n - tomasHoy.size)
        val inicio = (primeraPendiente - 1).coerceIn(0, tomasHoy.size - n)
        return tomasHoy.subList(inicio, inicio + n)
    }
}
