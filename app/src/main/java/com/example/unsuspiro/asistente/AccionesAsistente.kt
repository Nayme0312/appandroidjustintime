package com.example.unsuspiro.asistente

import com.example.unsuspiro.Agenda
import com.example.unsuspiro.ComandoCitaVoz
import com.example.unsuspiro.Lengua
import com.example.unsuspiro.ListaHoy
import com.example.unsuspiro.Medicamento
import com.example.unsuspiro.Paciente
import com.example.unsuspiro.RANGO_FRECUENCIA
import com.example.unsuspiro.RecordatorioCita
import com.example.unsuspiro.Toma
import java.util.Calendar

/**
 * Una operación exacta, ya identificada contra los datos reales: lo que se le muestra a la
 * persona y lo único que su "sí" puede ejecutar.
 *
 * Las que cambian un elemento guardan cómo estaba ([CambiarRecordatorio.antes],
 * [EliminarRecordatorio.recordatorio]): si cambia antes del "sí", la operación deja de coincidir
 * y no se ejecuta.
 */
sealed interface Operacion {
    /**
     * [general] null: no está claro si es una cita o un recordatorio personal (hay que preguntar).
     * [corrido]: ya había otro recordatorio a la hora pedida y este quedó al minuto libre siguiente.
     */
    data class CrearRecordatorio(val motivo: String, val instanteMs: Long, val general: Boolean?, val corrido: Boolean = false) : Operacion
    data class CambiarRecordatorio(val antes: RecordatorioCita, val motivo: String, val instanteMs: Long) : Operacion
    data class EliminarRecordatorio(val recordatorio: RecordatorioCita) : Operacion
    /** "Elimina todos": los que había al mostrarlos; si cambia la lista antes del "sí", no se ejecuta. */
    data class EliminarRecordatorios(val recordatorios: List<RecordatorioCita>, val soloCitas: Boolean) : Operacion
    /** "Deshazlo" después de eliminar todos: los que todavía se pueden recuperar. */
    data class RestaurarRecordatorios(val recordatorios: List<RecordatorioCita>, val yaPasaron: Int = 0) : Operacion
    /** El medicamento tal como estaba al mostrarlo (nombre y dosis); su historial se conserva. */
    data class EliminarMedicamento(val medicamento: Medicamento) : Operacion
    /** "Deshazlo": vuelve el recordatorio que se eliminó en esta conversación, tal como estaba. */
    data class RestaurarRecordatorio(val recordatorio: RecordatorioCita) : Operacion
    /**
     * [parecido]: ya existe uno con el mismo nombre y otra dosis (se avisa y se confirma dos veces).
     * [dosis] vacía: no se dijo (no se inventa). [inicioAhora]: no se dijo la hora de la primera
     * toma y se usa la actual, como el formulario.
     */
    data class AgregarMedicamento(
        val nombre: String,
        val dosis: String,
        val frecuenciaHoras: Int,
        val horaInicioMin: Int,
        val dias: Set<Int>,
        val parecido: String? = null,
        val inicioAhora: Boolean = false
    ) : Operacion
    data class RegistrarToma(val clave: String, val medId: Long, val nombre: String, val dosis: String, val instanteMs: Long) : Operacion
}

/** En qué punto está una operación propuesta. */
enum class Etapa {
    /** Se mostró el resumen y se espera "sí" o "no". */
    CONFIRMAR,
    /** Mismo nombre con otra dosis: después del primer "sí" se pide otro. */
    CONFIRMAR_OTRA_VEZ,
    /** No está claro si es una cita o un recordatorio personal. */
    TIPO_RECORDATORIO
}

/** [accion]: lo entendido por el motor (null en "deshazlo"); se vuelve a planear al confirmar. */
data class Propuesta(val accion: Accion?, val operacion: Operacion, val etapa: Etapa = Etapa.CONFIRMAR)

/** Por qué no se puede proponer una operación. Nunca se ejecuta nada en estos casos. */
sealed interface Problema {
    data object RequierePremium : Problema
    data object Recurrente : Problema
    data class RecordatorioNoEncontrado(val dicho: String?) : Problema
    data class RecordatorioRepetido(val existente: RecordatorioCita) : Problema
    data class TextoNoEncontrado(val motivo: String, val buscado: String) : Problema
    data object SinCambios : Problema
    data class YaPaso(val instanteMs: Long) : Problema
    data class RestaurarYaExiste(val recordatorio: RecordatorioCita) : Problema
    data class MedicamentoRepetido(val etiqueta: String) : Problema
    data class FrecuenciaNoValida(val horas: Int) : Problema
    data object HorasFijas : Problema
    data object EmpiezaOtroDia : Problema
    data class MedicamentoNoEncontrado(val dicho: String) : Problema
    data class TomaYaRegistrada(val nombre: String, val dosis: String, val instanteMs: Long) : Problema
    data class TomaTodaviaNo(val nombre: String, val dosis: String, val instanteMs: Long) : Problema
    data class SinTomasPorRegistrar(val nombre: String?) : Problema
    data class SinRecordatorios(val soloCitas: Boolean) : Problema
    data object SinMedicamentos : Problema
    data object NadaQueRecuperar : Problema
}

/** Resultado de planear una acción. */
sealed interface Plan {
    data class Listo(val operacion: Operacion) : Plan
    data class NoSePuede(val problema: Problema) : Plan
    /** Hay varios recordatorios parecidos: se pregunta cuál. */
    data class ElegirRecordatorio(val opciones: List<RecordatorioCita>) : Plan
    /** Hay varios medicamentos posibles: se pregunta cuál. */
    data class ElegirMedicamento(val opciones: List<Medicamento>) : Plan
    /** Hay varias tomas que se podrían registrar: se pregunta cuál. */
    data class ElegirToma(val opciones: List<TomaVista>) : Plan
    /** La nueva fecha u hora ya pasó: se pide otra. */
    data class NuevaFecha(val accion: Accion) : Plan
}

/**
 * Convierte lo entendido en una operación exacta sobre los datos reales, o explica por qué no se
 * puede. Es lógica pura: no escribe nada. Usa las mismas reglas que las pantallas (tomas que el
 * inicio deja marcar, frecuencias del formulario, motivos normalizados como en la pantalla de
 * recordatorios).
 */
object AccionesAsistente {

    fun planear(a: Accion, d: Instantanea, premium: Boolean): Plan = when (a) {
        is Accion.CrearRecordatorio -> crear(a, d, premium)
        is Accion.CambiarFecha -> cambiarFecha(a, d)
        is Accion.CambiarTexto -> cambiarTexto(a, d)
        is Accion.Eliminar -> eliminar(a, d)
        is Accion.EliminarMedicamento -> eliminarMedicamento(a, d)
        is Accion.AgregarMedicamento -> agregarMedicamento(a.datos, d, premium)
        is Accion.MarcarTomada -> marcarTomada(a, d)
        else -> error("No es una acción que modifique: $a")
    }

    /** "Deshazlo": solo si ya no existe (no se duplica) y su hora no pasó (no sonaría de inmediato). */
    fun restaurar(r: RecordatorioCita, d: Instantanea): Plan = when {
        d.recordatorios.any { it.id == r.id } -> Plan.NoSePuede(Problema.RestaurarYaExiste(r))
        r.instanteMs <= d.ahoraMs -> Plan.NoSePuede(Problema.YaPaso(r.instanteMs))
        else -> Plan.Listo(Operacion.RestaurarRecordatorio(r))
    }

    /** "Deshazlo" de "elimina todos": los que ya no existen y cuya hora no pasó. */
    fun restaurarVarios(lista: List<RecordatorioCita>, d: Instantanea): Plan {
        val ids = d.recordatorios.map { it.id }.toSet()
        val faltan = lista.filter { it.id !in ids }
        // Igual que al deshacer uno: si su hora ya pasó no se recupera (sonaría en el acto).
        val sirven = faltan.filter { it.instanteMs > d.ahoraMs }
        return if (sirven.isEmpty()) Plan.NoSePuede(Problema.NadaQueRecuperar)
        else Plan.Listo(Operacion.RestaurarRecordatorios(sirven, yaPasaron = faltan.size - sirven.size))
    }

    // ── Recordatorios ───────────────────────────────────────────────────────────────────────

    private fun eliminar(a: Accion.Eliminar, d: Instantanea): Plan {
        val ordenados = d.recordatorios.sortedBy { it.instanteMs }
        if (a.todos) {
            val lista = ordenados.filter { !a.soloCitas || !it.general }
            return if (lista.isEmpty()) Plan.NoSePuede(Problema.SinRecordatorios(a.soloCitas))
            else Plan.Listo(Operacion.EliminarRecordatorios(lista, a.soloCitas))
        }
        // "Elimina el recordatorio", sin decir cuál: el único que haya, o se pregunta cuál.
        if (a.objetivo == null) return when (ordenados.size) {
            0 -> Plan.NoSePuede(Problema.SinRecordatorios(false))
            1 -> Plan.Listo(Operacion.EliminarRecordatorio(ordenados[0]))
            else -> Plan.ElegirRecordatorio(ordenados)
        }
        return recordatorio(a.objetivo, d) { Plan.Listo(Operacion.EliminarRecordatorio(it)) }
    }

    // ── Eliminar un medicamento ─────────────────────────────────────────────────────────────

    /** Por id (elegido de una lista), por nombre, o el único registrado. Nunca se elige uno por suposición. */
    private fun eliminarMedicamento(a: Accion.EliminarMedicamento, d: Instantanea): Plan {
        val meds = d.medicamentos
        if (meds.isEmpty()) return Plan.NoSePuede(Problema.SinMedicamentos)
        a.id?.let { id ->
            return meds.firstOrNull { it.id == id }?.let { Plan.Listo(Operacion.EliminarMedicamento(it)) }
                ?: Plan.NoSePuede(Problema.MedicamentoNoEncontrado(a.nombre ?: ""))
        }
        val nombre = a.nombre ?: return if (meds.size == 1) Plan.Listo(Operacion.EliminarMedicamento(meds[0])) else Plan.ElegirMedicamento(meds)
        return when (val b = CoincidenciaNombres.buscar(nombre, meds) { "${it.nombre} ${it.dosis}" }) {
            is CoincidenciaNombres.Resultado.Unico -> Plan.Listo(Operacion.EliminarMedicamento(b.elemento))
            is CoincidenciaNombres.Resultado.Varios -> Plan.ElegirMedicamento(b.opciones)
            CoincidenciaNombres.Resultado.Ninguno -> Plan.NoSePuede(Problema.MedicamentoNoEncontrado(nombre))
        }
    }


    private fun crear(a: Accion.CrearRecordatorio, d: Instantanea, premium: Boolean): Plan {
        if (a.repeticion != null) return Plan.NoSePuede(Problema.Recurrente)
        if (!premium) return Plan.NoSePuede(Problema.RequierePremium)
        val instante = a.momento?.instanteMs() ?: error("CrearRecordatorio sin fecha completa")
        if (instante <= d.ahoraMs) return Plan.NoSePuede(Problema.YaPaso(instante))
        val escrito = a.descripcion.orEmpty().trim().replaceFirstChar { it.lowercase() }
        // Igual que la pantalla de recordatorios: "cita control general" → "cita médica de control general".
        val motivo = ComandoCitaVoz.normalizarMotivo(escrito, Lengua.ES).ifBlank { escrito }
        repetido(motivo, instante, d, sinId = null)?.let { return Plan.NoSePuede(Problema.RecordatorioRepetido(it)) }
        // Otro recordatorio a esa misma hora: este queda en el siguiente minuto libre (8:00 → 8:01).
        val libre = minutoLibre(instante, d.recordatorios)
        return Plan.Listo(Operacion.CrearRecordatorio(motivo, libre, tipoDe(motivo), corrido = libre != instante))
    }

    /**
     * [instanteMs] si ningún recordatorio de [lista] suena en ese minuto; si no, el siguiente minuto
     * libre. Función pura: AccionesRecordatoriosTest.
     */
    internal fun minutoLibre(instanteMs: Long, lista: List<RecordatorioCita>): Long {
        val ocupados = lista.mapTo(HashSet()) { it.instanteMs / 60_000 }
        var minuto = instanteMs / 60_000
        if (minuto !in ocupados) return instanteMs
        while (minuto in ocupados) minuto++
        return minuto * 60_000
    }

    private fun cambiarFecha(a: Accion.CambiarFecha, d: Instantanea): Plan = recordatorio(a.objetivo, d) { r ->
        val m = a.momento
        val instante = when {
            m == null -> r.instanteMs + (a.desplazamientoMin ?: 0) * 60_000L
            // Solo la hora: el mismo día. Solo el día: la misma hora.
            else -> DateTimeParser.instante(m.diaMs ?: DateTimeParser.inicioDelDia(r.instanteMs), m.minuto ?: minutoDelDia(r.instanteMs))
        }
        when {
            instante == r.instanteMs -> Plan.NoSePuede(Problema.SinCambios)
            instante <= d.ahoraMs -> Plan.NuevaFecha(a.copy(objetivo = Referencia.Elemento(mencion(r)), momento = null, desplazamientoMin = null))
            else -> repetido(r.motivo, instante, d, sinId = r.id)?.let { Plan.NoSePuede(Problema.RecordatorioRepetido(it)) }
                ?: Plan.Listo(Operacion.CambiarRecordatorio(r, r.motivo, instante))
        }
    }

    private fun cambiarTexto(a: Accion.CambiarTexto, d: Instantanea): Plan {
        val nuevo = a.nuevoTexto?.trim().orEmpty()
        // "Cambia el texto del recordatorio de pagar la luz por pagar el agua": el objetivo es "pagar la luz".
        fun limpiar(t: String) = sinPrefijo(t).removeSuffix(" por $nuevo").trim()
        val objetivo = (a.objetivo as? Referencia.Texto)?.let { Referencia.Texto(limpiar(it.texto)) } ?: a.objetivo
        val buscado = a.reemplaza?.let(::limpiar)
        return cambiarTexto(objetivo, nuevo, buscado, d)
    }

    private fun cambiarTexto(objetivo: Referencia?, nuevo: String, buscado: String?, d: Instantanea): Plan = recordatorio(objetivo, d) { r ->
        val motivo = if (buscado == null) nuevo.replaceFirstChar { it.lowercase() } else {
            if (!LanguageProcessor.sinTildes(r.motivo).contains(LanguageProcessor.sinTildes(buscado))) {
                return@recordatorio Plan.NoSePuede(Problema.TextoNoEncontrado(r.motivo, buscado))
            }
            r.motivo.replace(buscado, nuevo, ignoreCase = true)
        }
        when {
            motivo.isBlank() || clave(motivo) == clave(r.motivo) -> Plan.NoSePuede(Problema.SinCambios)
            else -> repetido(motivo, r.instanteMs, d, sinId = r.id)?.let { Plan.NoSePuede(Problema.RecordatorioRepetido(it)) }
                ?: Plan.Listo(Operacion.CambiarRecordatorio(r, motivo, r.instanteMs))
        }
    }

    /**
     * El recordatorio al que se refiere la persona, buscado en los datos reales. "Ese" y "el
     * segundo" llegan con su id; un texto ("el del dentista") se busca entre los motivos.
     */
    private inline fun recordatorio(ref: Referencia?, d: Instantanea, seguir: (RecordatorioCita) -> Plan): Plan {
        val lista = d.recordatorios
        return when (ref) {
            is Referencia.Elemento -> {
                val m = ref.mencion
                val r = m.id?.let { id -> lista.firstOrNull { it.id == id } }
                    ?: if (m.id == null) lista.filter { clave(it.motivo) == clave(m.descripcion) && (m.instanteMs == null || it.instanteMs == m.instanteMs) }.singleOrNull() else null
                if (r == null) Plan.NoSePuede(Problema.RecordatorioNoEncontrado(m.descripcion)) else seguir(r)
            }
            is Referencia.Texto -> when (val b = CoincidenciaNombres.buscar(sinPrefijo(ref.texto), lista.sortedBy { it.instanteMs }) { it.motivo }) {
                is CoincidenciaNombres.Resultado.Unico -> seguir(b.elemento)
                is CoincidenciaNombres.Resultado.Varios -> Plan.ElegirRecordatorio(b.opciones)
                CoincidenciaNombres.Resultado.Ninguno -> Plan.NoSePuede(Problema.RecordatorioNoEncontrado(ref.texto))
            }
            // El motor ya resuelve "ese" y "el segundo"; si llegan sin resolver, no se adivina.
            else -> Plan.NoSePuede(Problema.RecordatorioNoEncontrado(null))
        }
    }

    /** "recordatorio de pagar la luz" → "pagar la luz". */
    /** Todos los días (1 = lunes … 7 = domingo): lo que el formulario trae marcado. */
    private val TODOS_LOS_DIAS = (1..7).toSet()

    private val PREFIJO = Regex("^(?:(?:el|la|mi) )?(?:recordatorio|aviso|actividad|tarea|evento)s?(?: (?:de|del|para|que dice))? ", RegexOption.IGNORE_CASE)

    private fun sinPrefijo(t: String) = PREFIJO.replace(t.trim(), "").ifBlank { t.trim() }

    /** Otro recordatorio con el mismo texto a la misma hora (al minuto). */
    private fun repetido(motivo: String, instanteMs: Long, d: Instantanea, sinId: Long?): RecordatorioCita? =
        d.recordatorios.firstOrNull { it.id != sinId && clave(it.motivo) == clave(motivo) && it.instanteMs / 60_000 == instanteMs / 60_000 }

    private fun clave(t: String) = LanguageProcessor.sinTildes(t).trim().replace(Regex("\\s+"), " ")

    fun mencion(r: RecordatorioCita) = Mencion(TipoElemento.RECORDATORIO, r.motivo, r.id, r.instanteMs)

    private val CITA = Regex(
        "(?<![a-z])(?:citas?|medic[oa]s?|doctor[a]?|dentista|odontolog[a-z]*|vacuna[a-z]*|hospital|clinica|especialista|" +
            "pediatra|ginecolog[a-z]*|cardiolog[a-z]*|dermatolog[a-z]*|oftalmolog[a-z]*|optometr[a-z]*|laboratorio|" +
            "fisioterap[a-z]*|cirugia|urgencias|eps|odontologia|psicolog[a-z]*|psiquiatra|nutricionista)(?![a-z])"
    )
    /** Pueden ser médicas o no ("examen de matemáticas", "control del carro"): se pregunta. */
    private val DUDOSA = Regex("(?<![a-z])(?:control(?:es)?|examen(?:es)?|consultas?|terapias?|chequeos?|revision(?:es)?|analisis|prueba)(?![a-z])")

    /** false: cita; true: personal; null: hay duda y se pregunta. */
    fun tipoDe(motivo: String): Boolean? {
        val t = LanguageProcessor.sinTildes(motivo)
        return when {
            CITA.containsMatchIn(t) -> false
            DUDOSA.containsMatchIn(t) -> null
            else -> true
        }
    }

    // ── Medicamentos ────────────────────────────────────────────────────────────────────────

    /** Mismas reglas que el formulario (modo adulto, por intervalo): nada se completa por cuenta propia. */
    private fun agregarMedicamento(m: DatosMedicamento, d: Instantanea, premium: Boolean): Plan {
        if (!premium) return Plan.NoSePuede(Problema.RequierePremium)
        val nombre = m.nombre?.trim()?.replaceFirstChar { it.uppercase() } ?: error("Sin nombre")
        // Lo no dicho: dosis vacía (nunca inventada), todos los días (como el formulario).
        val dosis = (m.dosis ?: m.dosisSinUnidad)?.trim().orEmpty()
        val dias = m.dias ?: TODOS_LOS_DIAS
        m.diaInicioMs?.let { if (it > DateTimeParser.inicioDelDia(d.ahoraMs)) return Plan.NoSePuede(Problema.EmpiezaOtroDia) }
        var frecuencia = m.frecuenciaHoras
        var hora = m.horaInicio
        if (frecuencia == null) {
            // Horas fijas repartidas por igual ("a las 8 y a las 20") son un intervalo exacto; si no, solo en la pantalla.
            val h = m.horasFijas.sorted()
            val paso = if (h.isNotEmpty() && 24 * 60 % h.size == 0) 24 * 60 / h.size else -1
            val parejas = paso > 0 && h.indices.all { i -> (h[(i + 1) % h.size] - h[i] + 24 * 60) % (24 * 60) == paso % (24 * 60) }
            if (!parejas) return Plan.NoSePuede(Problema.HorasFijas)
            frecuencia = paso / 60
            hora = hora ?: h.first()
            if (paso % 60 != 0) return Plan.NoSePuede(Problema.HorasFijas)
        }
        if (frecuencia !in RANGO_FRECUENCIA) return Plan.NoSePuede(Problema.FrecuenciaNoValida(frecuencia))
        // Sin hora dicha: la primera toma es ahora, igual que el formulario recién abierto.
        val inicioAhora = hora == null
        val inicio = hora ?: minutoDelDia(d.ahoraMs)
        val mismoNombre = d.medicamentos.filter { clave(it.nombre) == clave(nombre) }
        mismoNombre.firstOrNull { claveDosis(it.dosis) == claveDosis(dosis) }?.let {
            return Plan.NoSePuede(Problema.MedicamentoRepetido(ConsultasAsistente.vista(it).etiqueta))
        }
        val parecido = mismoNombre.firstOrNull()?.let { ConsultasAsistente.vista(it).etiqueta }
        return Plan.Listo(Operacion.AgregarMedicamento(nombre, dosis, frecuencia, inicio, dias, parecido, inicioAhora))
    }

    private fun claveDosis(t: String) = clave(t).replace(" ", "")

    /** El medicamento que se guardará: el mismo que armaría el formulario al pulsar Guardar en [ahoraMs]. */
    fun medicamento(o: Operacion.AgregarMedicamento, ahoraMs: Long): Medicamento = Medicamento(
        id = ahoraMs,
        nombre = o.nombre,
        dosis = o.dosis,
        horaInicioMin = o.horaInicioMin,
        frecuenciaHoras = o.frecuenciaHoras,
        dias = o.dias,
        inicioMs = Medicamento.anclaDeHoy(o.horaInicioMin, ahoraMs),
        paciente = Paciente.ADULTO
    )

    // ── Tomas ───────────────────────────────────────────────────────────────────────────────

    /** Solo las tomas que el inicio deja marcar (ya llegó su hora y está dentro del margen). */
    private fun marcarTomada(a: Accion.MarcarTomada, d: Instantanea): Plan {
        val minutos = a.momento?.let { listOfNotNull(it.minuto) + it.opcionesMinuto }.orEmpty()
        fun aLaHora(ms: Long) = minutos.isEmpty() || minutoDelDia(ms) in minutos
        val candidatas = ListaHoy.siguientesParaMarcar(d.medicamentos, d.ahoraMs, d.tomadas)
            .filter { ListaHoy.sePuedeMarcar(it.instanteMs, d.ahoraMs) && it.clave !in d.tomadas && aLaHora(it.instanteMs) }

        val dicho = a.nombre
        if (dicho == null) {
            return when (candidatas.size) {
                0 -> Plan.NoSePuede(Problema.SinTomasPorRegistrar(null))
                1 -> Plan.Listo(toma(candidatas[0]))
                else -> Plan.ElegirToma(candidatas.map(::vista))
            }
        }
        val med = when (val b = CoincidenciaNombres.buscar(dicho, d.medicamentos) { "${it.nombre} ${it.dosis}" }) {
            is CoincidenciaNombres.Resultado.Unico -> b.elemento
            is CoincidenciaNombres.Resultado.Varios -> {
                val ids = b.opciones.map { it.id }.toSet()
                val suyas = candidatas.filter { it.medicamento.id in ids }
                return when (suyas.size) {
                    1 -> Plan.Listo(toma(suyas[0]))
                    0 -> Plan.NoSePuede(Problema.SinTomasPorRegistrar(dicho))
                    else -> Plan.ElegirToma(suyas.map(::vista))
                }
            }
            CoincidenciaNombres.Resultado.Ninguno -> return Plan.NoSePuede(Problema.MedicamentoNoEncontrado(dicho))
        }
        candidatas.firstOrNull { it.medicamento.id == med.id }?.let { return Plan.Listo(toma(it)) }
        // No hay una toma suya por registrar: ¿ya estaba registrada o todavía no es la hora?
        val deHoy = ListaHoy.tomasDeHoy(listOf(med), d.ahoraMs).filter { aLaHora(it.instanteMs) }
        deHoy.filter { it.instanteMs <= d.ahoraMs && it.clave in d.tomadas }.maxByOrNull { it.instanteMs }?.let {
            return Plan.NoSePuede(Problema.TomaYaRegistrada(med.nombre, med.dosis, it.instanteMs))
        }
        (deHoy.firstOrNull { it.instanteMs > d.ahoraMs } ?: Agenda.siguienteDe(med, d.ahoraMs, d.tomadas)?.takeIf { minutos.isEmpty() })?.let {
            return Plan.NoSePuede(Problema.TomaTodaviaNo(med.nombre, med.dosis, it.instanteMs))
        }
        return Plan.NoSePuede(Problema.SinTomasPorRegistrar(med.nombre))
    }

    private fun toma(t: Toma) = Operacion.RegistrarToma(t.clave, t.medicamento.id, t.medicamento.nombre, t.medicamento.dosis, t.instanteMs)

    private fun vista(t: Toma) = TomaVista(t.medicamento.id, t.medicamento.nombre, t.medicamento.dosis, t.instanteMs, EstadoToma.SIN_CONFIRMAR)

    private fun minutoDelDia(ms: Long): Int =
        Calendar.getInstance().apply { timeInMillis = ms }.let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
}
