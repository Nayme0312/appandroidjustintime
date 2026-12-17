package com.example.unsuspiro

import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Tipografia
import com.example.unsuspiro.ui.theme.ColoresJit
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.delay
import com.example.unsuspiro.ui.theme.Oscuro

// ───────────────────────────────────────────────────────────────
//  Calendario de recordatorios (tarjeta "CALENDARIO" del Dashboard).
//  Solo muestra recordatorios de hoy en adelante; los de días anteriores ni se cargan.
// ───────────────────────────────────────────────────────────────

/** Filtros del calendario. Funciones puras: CalendarioRecordatoriosTest. */
object CalendarioRecordatorios {

    /** Inicio (00:00) del día de [ahoraMs]. */
    fun inicioDelDia(ahoraMs: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ahoraMs
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Solo los de hoy (desde las 00:00) en adelante, ordenados por hora. */
    fun desdeHoy(lista: List<RecordatorioCita>, ahoraMs: Long): List<RecordatorioCita> {
        val inicio = inicioDelDia(ahoraMs)
        return lista.filter { it.instanteMs >= inicio }.sortedBy { it.instanteMs }
    }

    /** Los de [anio]/[mes] (mes de Calendar, 0 = enero) agrupados por día del mes, ordenados por hora. */
    fun porDiaDelMes(lista: List<RecordatorioCita>, anio: Int, mes: Int): Map<Int, List<RecordatorioCita>> {
        val c = Calendar.getInstance()
        return lista.filter {
            c.timeInMillis = it.instanteMs
            c.get(Calendar.YEAR) == anio && c.get(Calendar.MONTH) == mes
        }.sortedBy { it.instanteMs }.groupBy {
            c.timeInMillis = it.instanteMs
            c.get(Calendar.DAY_OF_MONTH)
        }
    }

    /**
     * El recordatorio más próximo a realizar, para el contador del Dashboard cuando no hay
     * medicinas: el primero cuya hora no ha llegado o llegó hace menos de [margenMs] (así se
     * alcanza a ver "¡ES HORA!" un momento). null si no queda ninguno pendiente.
     */
    fun proximoPendiente(lista: List<RecordatorioCita>, ahoraMs: Long, margenMs: Long = 60_000L): RecordatorioCita? =
        lista.filter { it.instanteMs > ahoraMs - margenMs }.minByOrNull { it.instanteMs }

    /**
     * El que se muestra en la celda del día: el próximo que aún no llega; si todos los de ese
     * día ya pasaron (hoy temprano), el más reciente. null si el día no tiene ninguno.
     */
    fun principalDelDia(delDia: List<RecordatorioCita>, ahoraMs: Long): RecordatorioCita? {
        val orden = delDia.sortedBy { it.instanteMs }
        return orden.firstOrNull { it.instanteMs >= ahoraMs } ?: orden.lastOrNull()
    }

    /** Igual, pero prefiere los pendientes: un cumplido solo se muestra si el día ya no tiene otros. */
    fun principalDelDia(delDia: List<RecordatorioCita>, ahoraMs: Long, cumplidos: Set<Long>): RecordatorioCita? =
        principalDelDia(delDia.filterNot { it.id in cumplidos }, ahoraMs) ?: principalDelDia(delDia, ahoraMs)

    /**
     * Los cumplidos ("Entendido") cuya hora cae HOY (00:00 a 23:59:59 de [ahoraMs]). Al pasar
     * la medianoche dejan de mostrarse solos (y la limpieza diaria los borra del almacenamiento).
     */
    fun cumplidosDeHoy(atendidos: List<RecordatorioCita>, ahoraMs: Long): List<RecordatorioCita> {
        val inicio = inicioDelDia(ahoraMs)
        val fin = ProgresoDiario.inicioDiaSiguiente(inicio)
        return atendidos.filter { it.instanteMs >= inicio && it.instanteMs < fin }
    }

    /**
     * Lo que muestra el calendario: los recordatorios guardados de hoy en adelante (pendientes y
     * no confirmados) MÁS los ya cumplidos de hoy, cada id una sola vez, ordenados por hora.
     */
    fun visiblesEnCalendario(
        citas: List<RecordatorioCita>,
        atendidos: List<RecordatorioCita>,
        ahoraMs: Long
    ): List<RecordatorioCita> {
        val ids = citas.mapTo(HashSet()) { it.id }
        return desdeHoy(citas + cumplidosDeHoy(atendidos, ahoraMs).filter { it.id !in ids }.distinctBy { it.id }, ahoraMs)
    }

    /**
     * Celdas de la cuadrícula del mes: null = hueco antes del día 1 o después del último.
     * [primerDiaSemana] con los valores de Calendar (DOMINGO = 1, LUNES = 2…).
     */
    fun celdasDelMes(anio: Int, mes: Int, primerDiaSemana: Int): List<Int?> {
        val c = Calendar.getInstance().apply { clear(); set(anio, mes, 1) }
        val huecos = (c.get(Calendar.DAY_OF_WEEK) - primerDiaSemana + 7) % 7
        val dias = c.getActualMaximum(Calendar.DAY_OF_MONTH)
        val celdas = List<Int?>(huecos) { null } + (1..dias).toList()
        val resto = (7 - celdas.size % 7) % 7
        return celdas + List<Int?>(resto) { null }
    }

    /**
     * true si el recordatorio ya sonó y nadie lo confirmó (su hora ya pasó). Se muestra marcado
     * y se puede reprogramar; si es de un día anterior lo quita la limpieza diaria.
     */
    fun noConfirmado(c: RecordatorioCita, ahoraMs: Long): Boolean = c.sonoMs > 0L && c.instanteMs <= ahoraMs

    /** Mañana (respecto de [ahoraMs]) a la misma hora y minuto de [instanteMs]. */
    fun mananaMismaHora(instanteMs: Long, ahoraMs: Long): Long {
        val hora = Calendar.getInstance().apply { timeInMillis = instanteMs }
        return Calendar.getInstance().apply {
            timeInMillis = ahoraMs
            add(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, hora.get(Calendar.HOUR_OF_DAY))
            set(Calendar.MINUTE, hora.get(Calendar.MINUTE))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /** Cantidad de colores de [PaletaRecordatorios]. */
    const val COLORES = 8

    /** Índice de color estable para un recordatorio (mismo id → mismo color siempre). */
    fun indiceColor(id: Long): Int = (id xor (id ushr 32)).toInt().mod(COLORES)
}

/** Progreso de tomas de un día: [completadas] de [total]. */
data class ProgresoDia(val completadas: Int, val total: Int) {
    val fraccion: Float get() = if (total == 0) 0f else completadas.toFloat() / total
}

/**
 * Barra "Progreso del día" del calendario. Solo LEE: nunca escribe en el historial, las tomas
 * ni las medicinas (el historial del mes se conserva para exportar). Funciones puras.
 */
object ProgresoDiario {

    /** Inicio (00:00 local) del día siguiente a [inicioDiaMs]; respeta cambios de horario. */
    fun inicioDiaSiguiente(inicioDiaMs: Long): Long = Calendar.getInstance().apply {
        timeInMillis = inicioDiaMs
        add(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /**
     * Todo lo programado del día local que empieza en [inicioDiaMs] (de 00:00 a 23:59:59.999):
     * tomas de medicamentos más recordatorios y citas, incluido lo pendiente.
     * Tomas:
     * - total: las programadas ese día (sin las anteriores al registro de cada medicina, igual
     *   que la "Lista de hoy") más las que ya están en el historial de ese día (así un día
     *   pasado cuenta aunque la medicina se haya editado o eliminado). Cada toma una sola vez.
     * - completadas: las marcadas como tomadas ([tomadas]) o registradas TOMADA en el historial.
     * Recordatorios (solo los cuya hora cae en ese día):
     * - total: los que siguen guardados ([recordatorios]) más los ya atendidos ([atendidos]).
     * - completados: los atendidos con "Entendido". Uno eliminado no cuenta.
     * Al completar algo sube el numerador; nada desaparece del conteo.
     */
    fun calcular(
        meds: List<Medicamento>,
        tomadas: Set<String>,
        historial: List<RegistroDosis>,
        inicioDiaMs: Long,
        recordatorios: List<RecordatorioCita> = emptyList(),
        atendidos: List<RecordatorioCita> = emptyList()
    ): ProgresoDia {
        val tomas = tomasDelDia(meds, tomadas, historial, inicioDiaMs)
        val recs = recordatoriosDelDia(recordatorios, atendidos, inicioDiaMs)
        return ProgresoDia(tomas.completadas + recs.completadas, tomas.total + recs.total)
    }

    /** Recordatorios y citas del día que empieza en [inicioDiaMs]: atendidos / todos. Cada id una vez. */
    fun recordatoriosDelDia(
        recordatorios: List<RecordatorioCita>,
        atendidos: List<RecordatorioCita>,
        inicioDiaMs: Long
    ): ProgresoDia {
        val finMs = inicioDiaSiguiente(inicioDiaMs) - 1
        val hechos = atendidos.filter { it.instanteMs in inicioDiaMs..finMs }.mapTo(HashSet()) { it.id }
        val pendientes = recordatorios.filter { it.instanteMs in inicioDiaMs..finMs && it.id !in hechos }.mapTo(HashSet()) { it.id }
        return ProgresoDia(completadas = hechos.size, total = hechos.size + pendientes.size)
    }

    private fun tomasDelDia(
        meds: List<Medicamento>,
        tomadas: Set<String>,
        historial: List<RegistroDosis>,
        inicioDiaMs: Long
    ): ProgresoDia {
        val finMs = inicioDiaSiguiente(inicioDiaMs) - 1
        val programadas = Agenda.tomasEntre(meds, inicioDiaMs, finMs)
            .filter { it.instanteMs >= it.medicamento.creadaMs }
            .map { it.clave }
        val delHistorial = historial.filter { it.instanteMs in inicioDiaMs..finMs }
        val tomadasHistorial = delHistorial.filter { it.estado == EstadoDosis.TOMADA }.mapTo(HashSet()) { it.clave }
        val claves = LinkedHashSet<String>().apply {
            addAll(programadas)
            delHistorial.forEach { add(it.clave) }
        }
        return ProgresoDia(
            completadas = claves.count { it in tomadas || it in tomadasHistorial },
            total = claves.size
        )
    }
}

/**
 * Colores vivos con texto blanco legible (contraste ≥ 4.5:1), su versión suave de fondo y una
 * versión [claro] para íconos y textos sobre el fondo oscuro (≥ 4.5:1 sobre las tarjetas).
 */
private object PaletaRecordatorios {
    private val fuertes = ColoresJit.paletaRecordatorios

    fun fuerte(c: RecordatorioCita): Color = fuertes[CalendarioRecordatorios.indiceColor(c.id)]
    fun suave(c: RecordatorioCita): Color = fuerte(c).copy(alpha = 0.22f)
    fun claro(c: RecordatorioCita): Color = lerp(fuerte(c), Color.White, 0.45f)
}

/** Rojo de la mini-etiqueta "no confirmado": lleva texto blanco encima (contraste 6:1). */
private val RojoEtiqueta = Color(0xFFB3261E) // mismo rojo de marca de los avisos

private fun localeApp(): Locale = when (Idioma.lengua()) {
    Lengua.ES -> Locale.forLanguageTag("es")
    Lengua.EN -> Locale.forLanguageTag("en")
    Lengua.PT -> Locale.forLanguageTag("pt-BR")
}

private fun horaDe(instanteMs: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = instanteMs }
    return Agenda.formatearHora(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE))
}

/** Alto fijo de cada celda: la cuadrícula no crece aunque el día tenga muchos recordatorios. */
private val ALTO_CELDA = 64.dp

/**
 * Hoja de calendario: el mes actual (se puede avanzar a los siguientes, nunca a los pasados).
 * Cada día muestra como máximo un recordatorio en corto y "+N" si hay más. Al tocar el día o
 * el "+N" se abre la lista de ese día; al tocar un recordatorio, su detalle (editar / eliminar).
 * Hoy muestra también los recordatorios ya cumplidos ("Entendido"), marcados con palomita, hasta
 * las 00:00; a esa hora dejan de mostrarse y la limpieza diaria los borra.
 */
@Composable
fun HojaCalendario(
    citas: List<RecordatorioCita>,
    onEliminar: (Long) -> Unit,
    onEditar: (RecordatorioCita) -> Unit,
    onCerrar: () -> Unit,
    /** Solo lectura, para la barra "Progreso del día". */
    medicamentos: List<Medicamento> = emptyList(),
    tomadas: Set<String> = emptySet(),
    historial: List<RegistroDosis> = emptyList()
) {
    // "Ahora" se renueva a las 00:00 si la hoja sigue abierta: hoy, la cuadrícula y la barra
    // pasan solos al nuevo día (fecha local del teléfono).
    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            val actual = System.currentTimeMillis()
            delay((ProgresoDiario.inicioDiaSiguiente(CalendarioRecordatorios.inicioDelDia(actual)) - actual).coerceAtLeast(1_000L))
            ahora = System.currentTimeMillis()
        }
    }
    // Con el teléfono dormido el temporizador puede llegar tarde: al volver a la app se
    // revisa la fecha (también si se cambió la hora del teléfono).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val actual = System.currentTimeMillis()
        if (CalendarioRecordatorios.inicioDelDia(actual) != CalendarioRecordatorios.inicioDelDia(ahora)) ahora = actual
    }
    val hoy = remember(ahora) { Calendar.getInstance().apply { timeInMillis = ahora } }
    val anioHoy = hoy.get(Calendar.YEAR)
    val mesHoy = hoy.get(Calendar.MONTH)
    val diaHoy = hoy.get(Calendar.DAY_OF_MONTH)
    val inicioHoy = remember(ahora) { CalendarioRecordatorios.inicioDelDia(ahora) }

    // Recordatorios ya atendidos con "Entendido" (solo lectura): cuentan como completados.
    val contextoHoja = LocalContext.current
    val versionCitas by RecordatoriosCita.version.collectAsState()
    val atendidos = remember(versionCitas, inicioHoy) { RecordatoriosCita.leerAtendidos(contextoHoja) }

    // Solo de hoy en adelante: los anteriores no se muestran ni se agrupan. Hoy también muestra
    // los ya cumplidos ("Entendido") hasta las 00:00, marcados como cumplidos.
    val cumplidosHoy = remember(atendidos, ahora) {
        CalendarioRecordatorios.cumplidosDeHoy(atendidos, ahora).mapTo(HashSet()) { it.id }
    }
    val proximas = remember(citas, atendidos, ahora) { CalendarioRecordatorios.visiblesEnCalendario(citas, atendidos, ahora) }

    /**
     * Día consultado para la barra (00:00 local). null = sigue a "hoy", también al pasar la
     * medianoche. Tocar un día de la cuadrícula lo elige.
     */
    var diaElegido by rememberSaveable { mutableStateOf<Long?>(null) }
    // A las 00:00: si el día elegido pasó a ser hoy, vuelve a seguir a "hoy" (y así sigue
    // cambiando cada medianoche). Cualquier otro día elegido se queda ligado a su fecha.
    LaunchedEffect(inicioHoy) {
        if (diaElegido == inicioHoy) diaElegido = null
    }
    val diaConsultado = diaElegido ?: inicioHoy
    // Todo lo del día consultado (tomas + recordatorios/citas), filtrado estrictamente por fecha.
    val progreso = remember(medicamentos, tomadas, historial, citas, atendidos, diaConsultado) {
        ProgresoDiario.calcular(medicamentos, tomadas, historial, diaConsultado, citas, atendidos)
    }

    /** Meses desde el actual (0 = este mes). No se puede ir hacia atrás. */
    var desplazamiento by rememberSaveable { mutableIntStateOf(0) }
    val mesVisto = remember(desplazamiento, anioHoy, mesHoy) {
        Calendar.getInstance().apply { clear(); set(anioHoy, mesHoy, 1); add(Calendar.MONTH, desplazamiento) }
    }
    val anio = mesVisto.get(Calendar.YEAR)
    val mes = mesVisto.get(Calendar.MONTH)
    val esMesActual = desplazamiento == 0

    val locale = remember { localeApp() }
    val primerDiaSemana = remember(locale) { Calendar.getInstance(locale).firstDayOfWeek }
    val porDia = remember(proximas, anio, mes) { CalendarioRecordatorios.porDiaDelMes(proximas, anio, mes) }
    val celdas = remember(anio, mes, primerDiaSemana) { CalendarioRecordatorios.celdasDelMes(anio, mes, primerDiaSemana) }

    /** Día cuyo menú de recordatorios está abierto (del mes que se ve). */
    var diaAbierto by rememberSaveable(anio, mes) { mutableStateOf<Int?>(null) }
    var detalle by remember { mutableStateOf<RecordatorioCita?>(null) }
    var aEditar by remember { mutableStateOf<RecordatorioCita?>(null) }
    /** true: el diálogo de edición abre con la fecha de mañana (botón "Programar para mañana"). */
    var editarEnManana by remember { mutableStateOf(false) }
    var aEliminar by remember { mutableStateOf<RecordatorioCita?>(null) }

    val generico = stringResource(R.string.cita_motivo_generico)
    fun nombre(c: RecordatorioCita) = c.motivo.ifBlank { generico }.replaceFirstChar { it.uppercase() }

    // "DICIEMBRE 2026": mes y año en mayúsculas (LLLL = nombre del mes sin "de").
    val tituloMes = remember(anio, mes, locale) {
        java.text.SimpleDateFormat("LLLL yyyy", locale).format(mesVisto.time).uppercase(locale)
    }

    /** 00:00 local de un día del mes que se ve. */
    fun inicioDe(dia: Int): Long = Calendar.getInstance().apply { clear(); set(anio, mes, dia) }.timeInMillis

    // Fecha del día consultado para la barra: "Martes 8 de diciembre" (o "Hoy").
    val esHoyConsultado = diaConsultado == inicioHoy
    val fechaConsultada = remember(diaConsultado, locale) {
        val patron = if (Idioma.lengua() == Lengua.EN) "EEEE, MMMM d" else "EEEE d 'de' MMMM"
        java.text.SimpleDateFormat(patron, locale).format(java.util.Date(diaConsultado)).replaceFirstChar { it.uppercase() }
    }

    HojaModal(
        icono = Icons.Rounded.CalendarMonth,
        titulo = stringResource(R.string.hojas_calendario_titulo),
        subtitulo = null,
        onCerrar = onCerrar,
        textoBoton = stringResource(R.string.hojas_cerrar),
        conEncabezado = false
    ) {
        // Encabezado: < MES AÑO >. No se puede ir a meses pasados (flecha izquierda apagada).
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            FlechaMes(
                icono = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                descripcion = stringResource(R.string.hojas_calendario_mes_anterior),
                activa = !esMesActual,
                onClick = { desplazamiento-- }
            )
            Text(
                tituloMes,
                color = Oscuro.texto, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp, textAlign = TextAlign.Center, maxLines = 1,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            FlechaMes(
                icono = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                descripcion = stringResource(R.string.hojas_calendario_mes_siguiente),
                activa = true,
                onClick = { desplazamiento++ }
            )
        }

        // Progreso del día consultado (hoy por defecto, o el día tocado): X/Y y barra.
        BarraProgresoDia(
            progreso = progreso,
            etiqueta = stringResource(if (esHoyConsultado) R.string.calendario_progreso_hoy else R.string.calendario_progreso_dia),
            fecha = fechaConsultada
        )

        // Iniciales de los días de la semana (dos letras: Lu, Ma, Mi…)
        val iniciales = remember(locale, primerDiaSemana) {
            val nombres = DateFormatSymbols.getInstance(locale).shortWeekdays
            (0 until 7).map { i ->
                val d = (primerDiaSemana - 1 + i) % 7 + 1
                nombres[d].trim().trimEnd('.').take(2).replaceFirstChar { it.uppercase() }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            iniciales.forEach {
                Text(
                    it, color = Oscuro.textoApagado, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                )
            }
        }

        // Cuadrícula del mes (celdas de alto fijo)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            celdas.chunked(7).forEach { semana ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    semana.forEach { dia ->
                        Box(Modifier.weight(1f).height(ALTO_CELDA)) {
                            if (dia != null) {
                                val delDia = porDia[dia].orEmpty()
                                CeldaDia(
                                    dia = dia,
                                    principal = CalendarioRecordatorios.principalDelDia(delDia, ahora, cumplidosHoy),
                                    cumplidos = cumplidosHoy,
                                    ahora = ahora,
                                    total = delDia.size,
                                    nombre = ::nombre,
                                    esHoy = esMesActual && dia == diaHoy,
                                    pasado = esMesActual && dia < diaHoy,
                                    seleccionado = diaAbierto == dia || (diaElegido != null && inicioDe(dia) == diaElegido),
                                    onDia = {
                                        // Elige el día para la barra (tocar hoy vuelve a seguir a "hoy")
                                        // y, si tiene recordatorios, abre su lista como siempre.
                                        val inicio = inicioDe(dia)
                                        diaElegido = if (inicio == inicioHoy) null else inicio
                                        if (delDia.isNotEmpty()) diaAbierto = dia
                                    },
                                    onRecordatorio = { detalle = it }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Menú con todos los recordatorios del día tocado.
    diaAbierto?.let { dia ->
        val delDia = porDia[dia].orEmpty()
        // Si se eliminó el último de ese día, el menú se cierra.
        LaunchedEffect(delDia.isEmpty()) { if (delDia.isEmpty()) diaAbierto = null }
        if (delDia.isNotEmpty()) {
            DialogoRecordatoriosDelDia(
                titulo = remember(anio, mes, dia, locale) {
                    val c = Calendar.getInstance().apply { clear(); set(anio, mes, dia) }
                    java.text.SimpleDateFormat("EEEE d 'de' MMMM".takeIf { Idioma.lengua() != Lengua.EN } ?: "EEEE, MMMM d", locale)
                        .format(c.time).replaceFirstChar { it.uppercase() }
                },
                recordatorios = delDia,
                ahora = ahora,
                cumplidos = cumplidosHoy,
                nombre = ::nombre,
                onRecordatorio = { detalle = it },
                onCerrar = { diaAbierto = null }
            )
        }
    }

    detalle?.let { c ->
        DialogoDetalleRecordatorio(
            cita = c,
            nombre = nombre(c),
            cumplido = c.id in cumplidosHoy,
            noConfirmado = c.id !in cumplidosHoy && CalendarioRecordatorios.noConfirmado(c, System.currentTimeMillis()),
            onProgramarManana = { detalle = null; editarEnManana = true; aEditar = c },
            onEditar = { detalle = null; editarEnManana = false; aEditar = c },
            onEliminar = { detalle = null; aEliminar = c },
            onCerrar = { detalle = null }
        )
    }

    aEditar?.let { cita ->
        val contexto = LocalContext.current
        val actualizado = stringResource(R.string.hojas_citas_editado)
        DialogoEditarCita(
            cita = cita,
            iniciarEnManana = editarEnManana,
            onGuardar = { editada ->
                onEditar(editada)
                aEditar = null
                editarEnManana = false
                Toast.makeText(contexto, actualizado, Toast.LENGTH_SHORT).show()
            },
            onCancelar = { aEditar = null; editarEnManana = false }
        )
    }

    aEliminar?.let { cita ->
        val motivo = cita.motivo.ifBlank { generico }
        AlertDialog(
            onDismissRequest = { aEliminar = null },
            title = { Text(stringResource(R.string.hojas_citas_eliminar_titulo)) },
            text = { Text(stringResource(R.string.hojas_citas_eliminar_mensaje, motivo, fechaCita(cita.instanteMs))) },
            confirmButton = {
                BotonTextoVivo(onClick = {
                    onEliminar(cita.id)
                    aEliminar = null
                }) { Text(stringResource(R.string.inicio_eliminar), color = Oscuro.error) }
            },
            dismissButton = {
                BotonTextoVivo(onClick = { aEliminar = null }) { Text(stringResource(R.string.inicio_cancelar)) }
            }
        )
    }
}

/**
 * Un día de la cuadrícula (alto fijo): número, como máximo un recordatorio en corto con su
 * color y "+N" si ese día tiene más.
 */
@Composable
private fun CeldaDia(
    dia: Int,
    principal: RecordatorioCita?,
    /** Ids de los recordatorios ya cumplidos hoy. */
    cumplidos: Set<Long>,
    ahora: Long,
    total: Int,
    nombre: (RecordatorioCita) -> String,
    esHoy: Boolean,
    pasado: Boolean,
    seleccionado: Boolean,
    onDia: () -> Unit,
    onRecordatorio: (RecordatorioCita) -> Unit
) {
    val forma = RoundedCornerShape(12.dp)
    val mas = total - 1
    val textoMas = if (mas > 0) pluralStringResource(R.plurals.hojas_calendario_mas, mas, mas) else ""
    val cumplido = principal != null && principal.id in cumplidos
    val omitido = principal != null && !cumplido && CalendarioRecordatorios.noConfirmado(principal, ahora)
    val textoOmitido = stringResource(R.string.recordatorio_no_confirmado)
    val textoCumplido = stringResource(R.string.recordatorio_cumplido)
    val descripcion = buildString {
        append(dia)
        principal?.let { append(", ").append(nombre(it)) }
        if (omitido) append(", ").append(textoOmitido)
        if (cumplido) append(", ").append(textoCumplido)
        if (mas > 0) append(", ").append(textoMas)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .clip(forma)
            // Días con actividad: fondo suave del acento. Día abierto: contorno del acento.
            .background(if (total > 0) Oscuro.acentoSuave else Color.Transparent)
            .border(if (seleccionado) 2.dp else 0.dp, if (seleccionado) Oscuro.acento else Color.Transparent, forma)
            .clickable(role = Role.Button, onClick = onDia)
            .semantics { contentDescription = descripcion }
            .padding(horizontal = 2.dp, vertical = 3.dp)
    ) {
        // Hoy: número oscuro dentro de un círculo lleno del acento.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(24.dp)
                .background(if (esHoy) Oscuro.acento else Color.Transparent, CircleShape)
        ) {
            Text(
                "$dia",
                color = when {
                    esHoy -> Oscuro.sobreAcento
                    pasado -> Oscuro.textoDeshabilitado
                    else -> Oscuro.texto
                },
                fontSize = 14.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                fontWeight = if (esHoy || principal != null) FontWeight.ExtraBold else FontWeight.Medium
            )
        }
        if (principal != null) {
            // Mini-etiqueta del próximo recordatorio. Si el día tiene más de uno, tocarla abre la
            // lista con todos (igual que el resto de la celda); si tiene uno solo, su detalle.
            // No confirmado: fondo rojo, "X" y nombre tachado (mismo alto que los demás).
            // Cumplido: su color atenuado y una palomita (sin tachar).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        when {
                            omitido -> RojoEtiqueta
                            cumplido -> PaletaRecordatorios.fuerte(principal).copy(alpha = 0.45f)
                            else -> PaletaRecordatorios.fuerte(principal)
                        }
                    )
                    .clickable(role = Role.Button) { if (total > 1) onDia() else onRecordatorio(principal) }
                    .padding(horizontal = 2.dp, vertical = 1.dp)
            ) {
                if (omitido) {
                    Icon(Icons.Rounded.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                }
                if (cumplido) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                }
                Text(
                    nombre(principal),
                    color = Color.White,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (omitido) TextDecoration.LineThrough else null
                )
            }
        }
        if (total > 0) {
            // Puntos discretos del acento: uno por recordatorio (máx. 3) y "+" si hay más.
            // Toda la celda ya abre la lista del día.
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 3.dp)
            ) {
                repeat(minOf(total, 3)) {
                    Box(Modifier.size(5.dp).background(Oscuro.acento, CircleShape))
                }
                if (total > 3) {
                    Text("+", color = Oscuro.acento, fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

/** Flecha redonda del encabezado para cambiar de mes; apagada (y sin acción) si no aplica. */
@Composable
private fun FlechaMes(icono: ImageVector, descripcion: String, activa: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = activa, modifier = Modifier.size(48.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .background(if (activa) Oscuro.acentoSuave else Oscuro.campo, CircleShape)
        ) {
            Icon(
                icono,
                contentDescription = descripcion,
                tint = if (activa) Oscuro.acento else Oscuro.textoDeshabilitado,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

/**
 * Bloque "Progreso del día": etiqueta, fecha, contador X/Y y barra del acento que se llena.
 * Sin tomas ese día: 0/0, barra vacía y un aviso.
 */
@Composable
private fun BarraProgresoDia(progreso: ProgresoDia, etiqueta: String, fecha: String) {
    val lleno by animateFloatAsState(progreso.fraccion, label = "progresoDia")
    val descripcion = stringResource(R.string.calendario_progreso_desc, progreso.completadas, progreso.total)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Oscuro.tarjeta)
            .border(1.dp, Oscuro.borde, RoundedCornerShape(16.dp))
            .semantics(mergeDescendants = true) { contentDescription = "$etiqueta, $fecha, $descripcion" }
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(etiqueta, color = Oscuro.textoSecundario, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    fecha, color = Oscuro.textoApagado, fontSize = 13.sp, lineHeight = 16.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "${progreso.completadas}/${progreso.total}",
                color = Oscuro.texto, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(CircleShape)
                .background(Oscuro.campo)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(lleno.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(Oscuro.acento)
            )
        }
        if (progreso.total == 0) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.calendario_progreso_sin), color = Oscuro.textoApagado, fontSize = 14.sp)
        }
    }
}

/** Menú con todos los recordatorios de un día; al tocar uno se abre su detalle. */
@Composable
private fun DialogoRecordatoriosDelDia(
    titulo: String,
    recordatorios: List<RecordatorioCita>,
    ahora: Long,
    cumplidos: Set<Long>,
    nombre: (RecordatorioCita) -> String,
    onRecordatorio: (RecordatorioCita) -> Unit,
    onCerrar: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = Oscuro.tarjeta,
        icon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = Oscuro.acento) },
        title = { Text(titulo, color = Oscuro.texto, fontWeight = Tipografia.pesoTitulo, fontSize = Tipografia.tituloDialogo, textAlign = TextAlign.Center) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())
            ) {
                recordatorios.forEach { c ->
                    val cumplido = c.id in cumplidos
                    FilaRecordatorioDia(
                        c, nombre(c),
                        noConfirmado = !cumplido && CalendarioRecordatorios.noConfirmado(c, ahora),
                        cumplido = cumplido
                    ) { onRecordatorio(c) }
                }
            }
        },
        confirmButton = {
            BotonTextoVivo(onClick = onCerrar, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.hojas_cerrar), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Oscuro.acento)
            }
        }
    )
}

/** Fila compacta: franja de color, icono, nombre y hora. */
@Composable
private fun FilaRecordatorioDia(
    cita: RecordatorioCita,
    nombre: String,
    noConfirmado: Boolean,
    cumplido: Boolean,
    onClick: () -> Unit
) {
    val color = PaletaRecordatorios.claro(cita)
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = PaletaRecordatorios.suave(cita)),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 12.dp)) {
            Box(
                Modifier.width(6.dp).height(if (noConfirmado || cumplido) 72.dp else 52.dp)
                    .background(
                        when {
                            noConfirmado -> Oscuro.error
                            cumplido -> Oscuro.acento
                            else -> color
                        }
                    )
            )
            Spacer(Modifier.width(10.dp))
            Icon(
                if (cita.general) Icons.Rounded.NotificationsActive else Icons.Rounded.EventAvailable,
                contentDescription = null, tint = color, modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(
                    nombre, color = Oscuro.texto, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (noConfirmado) {
                    Spacer(Modifier.height(4.dp))
                    EtiquetaNoConfirmado()
                }
                if (cumplido) {
                    Spacer(Modifier.height(4.dp))
                    EtiquetaCumplido()
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(horaDe(cita.instanteMs), color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
}

/** Detalle completo de un recordatorio: nombre, fecha, hora y botones editar / eliminar. */
@Composable
private fun DialogoDetalleRecordatorio(
    cita: RecordatorioCita,
    nombre: String,
    /** Ya cumplido hoy ("Entendido"): solo se muestra; no se edita ni se elimina. */
    cumplido: Boolean,
    noConfirmado: Boolean,
    onProgramarManana: () -> Unit,
    onEditar: () -> Unit,
    onEliminar: () -> Unit,
    onCerrar: () -> Unit
) {
    val locale = remember { localeApp() }
    val color = PaletaRecordatorios.claro(cita)
    val fecha = remember(cita.instanteMs, locale) {
        val patron = when (Idioma.lengua()) {
            Lengua.ES -> "EEEE d 'de' MMMM 'de' yyyy"
            Lengua.EN -> "EEEE, MMMM d, yyyy"
            Lengua.PT -> "EEEE, d 'de' MMMM 'de' yyyy"
        }
        java.text.SimpleDateFormat(patron, locale).format(java.util.Date(cita.instanteMs)).replaceFirstChar { it.uppercase() }
    }
    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = Oscuro.tarjeta,
        icon = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(48.dp).background(PaletaRecordatorios.suave(cita), CircleShape)
            ) {
                Icon(
                    if (cita.general) Icons.Rounded.NotificationsActive else Icons.Rounded.EventAvailable,
                    contentDescription = null, tint = color, modifier = Modifier.size(28.dp)
                )
            }
        },
        title = { Text(nombre, color = Oscuro.texto, fontWeight = FontWeight.Bold, fontSize = 22.sp, textAlign = TextAlign.Center) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (noConfirmado) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { EtiquetaNoConfirmado() }
                }
                if (cumplido) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { EtiquetaCumplido() }
                }
                DatoDetalle(Icons.Rounded.CalendarMonth, stringResource(R.string.cita_manual_fecha), fecha, color)
                DatoDetalle(Icons.Rounded.Schedule, stringResource(R.string.cita_manual_hora), horaDe(cita.instanteMs), color)
                // No confirmado: atajo para pasarlo a mañana a la misma hora (se puede cambiar antes de guardar).
                if (noConfirmado) {
                    BotonPrincipalJit(
                        texto = stringResource(R.string.recordatorio_programar_manana),
                        icono = Icons.Rounded.Update,
                        onClick = onProgramarManana,
                        tamTexto = 16.sp,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    )
                }
                // Editar y Eliminar en una fila: mitad y mitad, el texto nunca se parte.
                // Un cumplido ya no está guardado como pendiente: no hay nada que editar ni eliminar.
                if (!cumplido) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    BotonAccionDetalle(
                        texto = stringResource(R.string.hojas_calendario_editar),
                        icono = Icons.Rounded.Edit,
                        color = Oscuro.acento,
                        onClick = onEditar,
                        modifier = Modifier.weight(1f)
                    )
                    BotonAccionDetalle(
                        texto = stringResource(R.string.inicio_eliminar),
                        icono = Icons.Rounded.DeleteOutline,
                        color = Oscuro.error,
                        onClick = onEliminar,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            BotonTextoVivo(onClick = onCerrar, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.hojas_cerrar), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Oscuro.acento)
            }
        }
    )
}

/** Etiqueta "Cumplido": fondo suave del acento con palomita y texto (no depende solo del color). */
@Composable
private fun EtiquetaCumplido(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(Oscuro.acentoSuave, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            stringResource(R.string.recordatorio_cumplido),
            color = Oscuro.acento, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1
        )
    }
}

/** Etiqueta "No se confirmó": rojo suave con texto e icono en rojo (no depende solo del color). */
@Composable
internal fun EtiquetaNoConfirmado(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(Oscuro.errorSuave, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Oscuro.error, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            stringResource(R.string.recordatorio_no_confirmado),
            color = Oscuro.error, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1
        )
    }
}

/** Botón de acción del detalle: contorno del sistema de diseño, nunca parte el texto. */
@Composable
private fun BotonAccionDetalle(
    texto: String,
    icono: ImageVector,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BotonSecundarioJit(
        texto = texto,
        icono = icono,
        color = color,
        onClick = onClick,
        tamTexto = 15.sp,
        unaLinea = true,
        modifier = modifier
    )
}

@Composable
private fun DatoDetalle(icono: ImageVector, etiqueta: String, valor: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(38.dp).background(color.copy(alpha = 0.12f), CircleShape)
        ) {
            Icon(icono, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(etiqueta, color = Oscuro.textoApagado, fontSize = 13.sp)
            Text(valor, color = Oscuro.texto, fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp)
        }
    }
}
