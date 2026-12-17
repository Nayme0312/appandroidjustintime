package com.example.unsuspiro.asistente

import com.example.unsuspiro.Agenda
import com.example.unsuspiro.EstadoDosis
import com.example.unsuspiro.EstadoItinerario
import com.example.unsuspiro.Historial
import com.example.unsuspiro.ListaHoy
import com.example.unsuspiro.Medicamento
import com.example.unsuspiro.RecordatorioCita
import com.example.unsuspiro.RegistroDosis
import com.example.unsuspiro.Toma
import java.util.Calendar

/** Estado de una toma, tal como lo muestran las pantallas. */
enum class EstadoToma { TOMADA, PENDIENTE, SIN_CONFIRMAR, OMITIDA }

data class TomaVista(val medId: Long, val nombre: String, val dosis: String, val instanteMs: Long, val estado: EstadoToma)

/**
 * Un medicamento tal como está guardado. Exactamente uno de [horasFijas], [cadaHoras] o
 * [cadaMinutos] describe su horario.
 */
data class MedicamentoVista(
    val id: Long,
    val nombre: String,
    val dosis: String,
    val horasFijas: Boolean,
    /** Horas del día (minutos desde la medianoche); vacía en el modo de prueba. */
    val horarios: List<Int>,
    val cadaHoras: Int?,
    /** Modo de prueba ("cada minuto"). */
    val cadaMinutos: Int?,
    val dias: Set<Int>
) {
    val etiqueta: String get() = if (dosis.isBlank()) nombre else "$nombre $dosis"
}

data class RecordatorioVista(val id: Long, val motivo: String, val instanteMs: Long, val cita: Boolean, val sonado: Boolean)

/** La parte de una lista que se lee ahora ("¿y después?" pasa a la siguiente). */
data class Pagina<T>(val todos: List<T>, val indice: Int = 0) {
    val elementos: List<T> get() = todos.drop(indice * TAM).take(TAM)
    val restantes: Int get() = (todos.size - (indice + 1) * TAM).coerceAtLeast(0)
    val total: Int get() = todos.size

    companion object {
        /** Elementos por respuesta: más de 3 seguidos ya no se recuerdan al escucharlos. */
        const val TAM = 3
    }
}

/** Respuesta de una consulta: solo datos reales de la foto; nada se completa por cuenta propia. */
sealed interface ResultadoConsulta {
    data object DatosNoDisponibles : ResultadoConsulta
    data class Medicamentos(val pagina: Pagina<MedicamentoVista>) : ResultadoConsulta
    /** Tomas de hoy que faltan (como la tarjeta "Pendientes hoy") y las que pasaron sin marcar. */
    data class PendientesHoy(val pendientes: Pagina<TomaVista>, val sinConfirmar: List<TomaVista>) : ResultadoConsulta
    /** Tomas de hoy cuya hora pasó y nadie marcó. */
    data class Atrasadas(val pagina: Pagina<TomaVista>) : ResultadoConsulta
    /** Tomas programadas en un período futuro ("¿qué me toca mañana?"). */
    data class TomasDelPeriodo(val rango: Rango, val pagina: Pagina<TomaVista>) : ResultadoConsulta
    /** Próxima toma de cada medicamento, o de uno ([medicamento]). */
    data class Proximas(val medicamento: MedicamentoVista?, val pagina: Pagina<TomaVista>) : ResultadoConsulta
    data class Info(val medicamento: MedicamentoVista, val proxima: TomaVista?) : ResultadoConsulta
    /**
     * Registros del historial. [tomadas] y [omitidas] cuentan todo el período (y medicamento),
     * la [pagina] solo el estado pedido. [incompleto]: se pidió algo más viejo de lo que se guarda.
     */
    data class HistorialDosis(
        val consulta: Accion.ConsultarHistorial,
        val medicamento: String?,
        val pagina: Pagina<TomaVista>,
        val tomadas: Int,
        val omitidas: Int,
        val incompleto: Boolean
    ) : ResultadoConsulta
    /** "¿Ya me tomé la de las 8?": el estado de esas tomas. Vacía si no hay ninguna así. */
    data class EstadoDeTomas(val consulta: Accion.ConsultarHistorial, val medicamento: String?, val tomas: List<TomaVista>) : ResultadoConsulta
    /** "¿Cómo voy?": dosis tomadas y omitidas del período (por defecto, los últimos 7 días). */
    data class Resumen(val rango: Rango, val tomadas: Int, val omitidas: Int) : ResultadoConsulta
    data class Recordatorios(val consulta: Accion.ConsultarRecordatorios, val pagina: Pagina<RecordatorioVista>) : ResultadoConsulta
    data class RecordatoriosAtrasados(val pagina: Pagina<RecordatorioVista>) : ResultadoConsulta
    data class NoEncontrado(val dicho: String) : ResultadoConsulta
    /** Varios medicamentos se llaman parecido: hay que preguntar cuál. */
    data class VariosMedicamentos(val dicho: String, val opciones: List<String>) : ResultadoConsulta
    /** Una acción que cambiaría datos: en esta fase no se hace. */
    data class NoDisponibleTodavia(val accion: Accion) : ResultadoConsulta
}

/**
 * Responde las consultas sobre una [Instantanea]. Solo lee: usa las mismas funciones que las
 * pantallas (ListaHoy, Agenda, Historial), así el asistente dice lo mismo que se ve en la app.
 */
object ConsultasAsistente {

    /** Las acciones que cambiarían algo. En esta fase nunca se ejecutan. */
    fun modifica(a: Accion): Boolean = when (a) {
        is Accion.CrearRecordatorio, is Accion.CambiarFecha, is Accion.CambiarTexto, is Accion.Eliminar,
        is Accion.AgregarMedicamento, is Accion.EliminarMedicamento, is Accion.MarcarTomada -> true
        is Accion.ContinuarConsulta -> modifica(a.anterior)
        else -> false
    }

    fun ejecutar(a: Accion, d: Instantanea, pagina: Int = 0): ResultadoConsulta = when (a) {
        is Accion.ContinuarConsulta -> ejecutar(a.anterior, d, a.pagina)
        Accion.ConsultarMedicamentos -> ResultadoConsulta.Medicamentos(Pagina(d.medicamentos.map(::vista), pagina))
        is Accion.TomasPendientes -> pendientes(a, d, pagina)
        is Accion.ProximasTomas -> proximas(a, d, pagina)
        is Accion.InfoMedicamento -> info(a, d)
        is Accion.ConsultarHistorial -> historial(a, d, pagina)
        is Accion.ConsultarRecordatorios -> recordatorios(a, d, pagina)
        Accion.ConsultarAtrasados -> ResultadoConsulta.RecordatoriosAtrasados(
            Pagina(d.recordatorios.filter { it.instanteMs <= d.ahoraMs }.sortedBy { it.instanteMs }.map(::vista), pagina)
        )
        else -> ResultadoConsulta.NoDisponibleTodavia(a)
    }

    // ── Medicamentos y tomas ─────────────────────────────────────────────────────────────────

    private fun pendientes(a: Accion.TomasPendientes, d: Instantanea, pagina: Int): ResultadoConsulta {
        val hoy = DateTimeParser.inicioDelDia(d.ahoraMs)
        val r = a.rango
        if (a.soloAtrasadas) {
            val atrasadas = ListaHoy.tomasDeHoy(d.medicamentos, d.ahoraMs)
                .filter { ListaHoy.estadoDe(it, d.tomadas, d.ahoraMs) == EstadoItinerario.SinConfirmar }
                .map { vista(it, d) }
            return ResultadoConsulta.Atrasadas(Pagina(atrasadas, pagina))
        }
        if (r == null || (r.tipo == TipoRango.DIA && r.desdeMs == hoy)) {
            val deHoy = ListaHoy.tomasDeHoy(d.medicamentos, d.ahoraMs)
            val pendientes = ListaHoy.pendientesDeHoy(deHoy, d.tomadas, d.ahoraMs).map { vista(it, d) }
            val sinConfirmar = deHoy.filter { ListaHoy.estadoDe(it, d.tomadas, d.ahoraMs) == EstadoItinerario.SinConfirmar }
                .map { vista(it, d) }
            return ResultadoConsulta.PendientesHoy(Pagina(pendientes, pagina), sinConfirmar)
        }
        // Un período ya pasado no tiene pendientes: es historial.
        if (r.hastaMs <= hoy) return historial(Accion.ConsultarHistorial(rango = r), d, pagina)
        val manana = DateTimeParser.sumarDias(hoy, 1)
        val tomas = if (r.tipo == TipoRango.DIA && r.desdeMs == manana) {
            ListaHoy.tomasDeManana(d.medicamentos, d.ahoraMs)
        } else {
            Agenda.tomasEntre(d.medicamentos, maxOf(r.desdeMs, d.ahoraMs + 1), r.hastaMs - 1)
        }
        val futuras = tomas.filter { it.instanteMs >= it.medicamento.creadaMs && it.clave !in d.tomadas }
        return ResultadoConsulta.TomasDelPeriodo(r, Pagina(futuras.map { vista(it, d) }, pagina))
    }

    private fun proximas(a: Accion.ProximasTomas, d: Instantanea, pagina: Int): ResultadoConsulta {
        val dicho = a.nombre
        if (dicho == null) {
            val lista = Agenda.siguientePorMedicamento(d.medicamentos, d.ahoraMs, d.tomadas).map { vista(it, d) }
            return ResultadoConsulta.Proximas(null, Pagina(lista, pagina))
        }
        val m = medicamento(dicho, d) { return it }
        val siguiente = Agenda.siguienteDe(m, d.ahoraMs, d.tomadas)
        return ResultadoConsulta.Proximas(vista(m), Pagina(listOfNotNull(siguiente?.let { vista(it, d) }), pagina))
    }

    private fun info(a: Accion.InfoMedicamento, d: Instantanea): ResultadoConsulta {
        val dicho = a.nombre ?: return ResultadoConsulta.NoEncontrado("")
        val m = medicamento(dicho, d) { return it }
        return ResultadoConsulta.Info(vista(m), Agenda.siguienteDe(m, d.ahoraMs, d.tomadas)?.let { vista(it, d) })
    }

    /** El medicamento nombrado; si no hay uno solo, [salir] con "no encontrado" o "¿cuál?". */
    private inline fun medicamento(dicho: String, d: Instantanea, salir: (ResultadoConsulta) -> Nothing): Medicamento =
        when (val r = CoincidenciaNombres.buscar(dicho, d.medicamentos) { "${it.nombre} ${it.dosis}" }) {
            is CoincidenciaNombres.Resultado.Unico -> r.elemento
            is CoincidenciaNombres.Resultado.Varios -> salir(ResultadoConsulta.VariosMedicamentos(dicho, r.opciones.map { vista(it).etiqueta }))
            CoincidenciaNombres.Resultado.Ninguno -> salir(ResultadoConsulta.NoEncontrado(dicho))
        }

    // ── Historial ────────────────────────────────────────────────────────────────────────────

    private fun historial(a: Accion.ConsultarHistorial, d: Instantanea, pagina: Int): ResultadoConsulta {
        val hoy = DateTimeParser.inicioDelDia(d.ahoraMs)
        // Medicamento nombrado: entre los actuales y los que figuran en el historial (pudo borrarse).
        var medIds: Set<Long>? = null
        var nombre: String? = null
        a.nombre?.let { dicho ->
            val etiquetas = (d.medicamentos.map { Triple(it.id, it.nombre, it.dosis) } +
                d.historial.map { Triple(it.medId, it.nombre, it.dosis) }).distinctBy { it.first }
            when (val r = CoincidenciaNombres.buscar(dicho, etiquetas) { "${it.second} ${it.third}" }) {
                is CoincidenciaNombres.Resultado.Unico -> {
                    // Todos los registros con ese mismo nombre (aunque se haya vuelto a crear con otro id).
                    val clave = LanguageProcessor.sinTildes(r.elemento.second)
                    medIds = etiquetas.filter { LanguageProcessor.sinTildes(it.second) == clave }.map { it.first }.toSet()
                    nombre = r.elemento.second
                }
                is CoincidenciaNombres.Resultado.Varios -> {
                    val opciones = r.opciones.map { if (it.third.isBlank()) it.second else "${it.second} ${it.third}" }.distinct()
                    if (opciones.size > 1) return ResultadoConsulta.VariosMedicamentos(dicho, opciones)
                    val clave = LanguageProcessor.sinTildes(r.opciones[0].second)
                    medIds = etiquetas.filter { LanguageProcessor.sinTildes(it.second) == clave }.map { it.first }.toSet()
                    nombre = r.opciones[0].second
                }
                CoincidenciaNombres.Resultado.Ninguno -> return ResultadoConsulta.NoEncontrado(dicho)
            }
        }
        val ids = medIds
        fun delMedicamento(id: Long) = ids == null || id in ids

        if (a.verificar) return verificar(a, d, nombre, ::delMedicamento)

        val rango = a.rango ?: if (a.resumen) Rango(DateTimeParser.sumarDias(hoy, -6), DateTimeParser.sumarDias(hoy, 1), TipoRango.DIAS) else null
        val registros = d.historial
            .filter { delMedicamento(it.medId) && (rango == null || it.instanteMs in rango.desdeMs until rango.hastaMs) }
        val tomadas = registros.count { it.estado == EstadoDosis.TOMADA }
        val omitidas = registros.count { it.estado == EstadoDosis.OMITIDA }
        if (a.resumen) return ResultadoConsulta.Resumen(rango!!, tomadas, omitidas)

        val filtro = when (a.estado) {
            EstadoConsultado.TODAS -> Historial.Filtro.TODAS
            EstadoConsultado.TOMADAS -> Historial.Filtro.TOMADAS
            EstadoConsultado.OMITIDAS -> Historial.Filtro.OMITIDAS
        }
        val lista = Historial.filtrar(registros, filtro).map(::vista)
        val incompleto = rango != null && rango.desdeMs < d.ahoraMs - Historial.RETENCION_MS
        return ResultadoConsulta.HistorialDosis(a, nombre, Pagina(lista, pagina), tomadas, omitidas, incompleto)
    }

    /** "¿Ya me tomé la de las 8?": hoy con las tomas programadas; días pasados con el historial. */
    private fun verificar(
        a: Accion.ConsultarHistorial,
        d: Instantanea,
        nombre: String?,
        delMedicamento: (Long) -> Boolean
    ): ResultadoConsulta {
        val hoy = DateTimeParser.inicioDelDia(d.ahoraMs)
        val rango = a.rango ?: Rango(hoy, DateTimeParser.sumarDias(hoy, 1), TipoRango.DIA)
        val minutos = a.momento?.let { m -> listOfNotNull(m.minuto) + m.opcionesMinuto }.orEmpty()
        fun aLaHora(ms: Long) = minutos.isEmpty() || minutoDelDia(ms) in minutos

        val tomas = if (rango.desdeMs <= hoy && hoy < rango.hastaMs) {
            val deHoy = ListaHoy.tomasDeHoy(d.medicamentos, d.ahoraMs)
                .filter { delMedicamento(it.medicamento.id) && aLaHora(it.instanteMs) }
                .map { vista(it, d) }
            // Sin hora: las de hoy que ya pasaron; si aún no pasó ninguna, la siguiente.
            if (minutos.isEmpty()) deHoy.filter { it.instanteMs <= d.ahoraMs }.ifEmpty { deHoy.take(1) } else deHoy
        } else {
            d.historial.filter { delMedicamento(it.medId) && it.instanteMs in rango.desdeMs until rango.hastaMs && aLaHora(it.instanteMs) }
                .sortedBy { it.instanteMs }
                .map(::vista)
        }
        return ResultadoConsulta.EstadoDeTomas(a.copy(rango = rango), nombre, tomas)
    }

    // ── Recordatorios ────────────────────────────────────────────────────────────────────────

    private fun recordatorios(a: Accion.ConsultarRecordatorios, d: Instantanea, pagina: Int): ResultadoConsulta {
        val r = a.rango
        val lista = d.recordatorios
            .filter {
                when (a.tipo) {
                    TipoRecordatorio.TODOS -> true
                    TipoRecordatorio.CITAS -> !it.general
                    TipoRecordatorio.PERSONALES -> it.general
                }
            }
            .filter { if (r != null) it.instanteMs in r.desdeMs until r.hastaMs else it.instanteMs > d.ahoraMs }
            .filter { !a.soloPendientes || (it.instanteMs > d.ahoraMs && it.sonoMs == 0L) }
            .sortedBy { it.instanteMs }
            .map(::vista)
        return ResultadoConsulta.Recordatorios(a, Pagina(lista, pagina))
    }

    // ── Vistas ───────────────────────────────────────────────────────────────────────────────

    fun vista(m: Medicamento): MedicamentoVista = MedicamentoVista(
        id = m.id,
        nombre = m.nombre,
        dosis = m.dosis,
        horasFijas = m.usaHorasFijas,
        horarios = if (m.esPrueba) emptyList() else m.horariosDelDia,
        cadaHoras = if (!m.usaHorasFijas && !m.esPrueba) m.frecuenciaHoras else null,
        cadaMinutos = if (m.esPrueba) m.intervaloMinutos.coerceIn(1, 60) else null,
        dias = m.dias
    )

    private fun vista(t: Toma, d: Instantanea): TomaVista =
        TomaVista(t.medicamento.id, t.medicamento.nombre, t.medicamento.dosis, t.instanteMs, estado(t, d))

    private fun vista(r: RegistroDosis): TomaVista = TomaVista(
        r.medId, r.nombre, r.dosis, r.instanteMs,
        if (r.estado == EstadoDosis.TOMADA) EstadoToma.TOMADA else EstadoToma.OMITIDA
    )

    private fun vista(r: RecordatorioCita): RecordatorioVista =
        RecordatorioVista(r.id, r.motivo, r.instanteMs, cita = !r.general, sonado = r.sonoMs > 0L)

    /** Igual que el inicio: marcada = tomada; si el historial la dio por omitida, omitida. */
    private fun estado(t: Toma, d: Instantanea): EstadoToma {
        val registro = d.historial.firstOrNull { it.clave == t.clave }
        return when {
            t.clave in d.tomadas || registro?.estado == EstadoDosis.TOMADA -> EstadoToma.TOMADA
            registro?.estado == EstadoDosis.OMITIDA -> EstadoToma.OMITIDA
            t.instanteMs > d.ahoraMs -> EstadoToma.PENDIENTE
            else -> EstadoToma.SIN_CONFIRMAR
        }
    }

    private fun minutoDelDia(ms: Long): Int =
        Calendar.getInstance().apply { timeInMillis = ms }.let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    /** Lo que se leyó, para que "el segundo" o "ese" se refieran a algo real (con su id). */
    fun menciones(r: ResultadoConsulta): List<Mencion> = when (r) {
        is ResultadoConsulta.Medicamentos -> r.pagina.elementos.map { Mencion(TipoElemento.MEDICAMENTO, it.nombre, it.id) }
        is ResultadoConsulta.Info -> listOf(Mencion(TipoElemento.MEDICAMENTO, r.medicamento.nombre, r.medicamento.id))
        is ResultadoConsulta.PendientesHoy -> tomas(r.pendientes.elementos)
        is ResultadoConsulta.Atrasadas -> tomas(r.pagina.elementos)
        is ResultadoConsulta.TomasDelPeriodo -> tomas(r.pagina.elementos)
        is ResultadoConsulta.Proximas -> tomas(r.pagina.elementos)
        is ResultadoConsulta.HistorialDosis -> tomas(r.pagina.elementos)
        is ResultadoConsulta.EstadoDeTomas -> tomas(r.tomas)
        is ResultadoConsulta.Recordatorios -> recordatorios(r.pagina.elementos)
        is ResultadoConsulta.RecordatoriosAtrasados -> recordatorios(r.pagina.elementos)
        else -> emptyList()
    }

    private fun tomas(l: List<TomaVista>) = l.map { Mencion(TipoElemento.MEDICAMENTO, it.nombre, it.medId, it.instanteMs) }
    private fun recordatorios(l: List<RecordatorioVista>) = l.map { Mencion(TipoElemento.RECORDATORIO, it.motivo, it.id, it.instanteMs) }
}
