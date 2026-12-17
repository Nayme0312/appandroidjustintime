package com.example.unsuspiro.asistente

/*
 * Núcleo de comprensión del asistente (fase 1): tipos de datos compartidos.
 *
 * Nada de este paquete lee ni cambia medicamentos, recordatorios, alarmas, pantallas ni datos
 * guardados: solo describe lo que se entendió de una frase. Ejecutar las acciones será trabajo
 * de una fase posterior.
 *
 * Días de la semana: 1 = lunes … 7 = domingo (igual que Medicamento.dias).
 * Minutos del día: 0 = 00:00 … 1439 = 23:59.
 */

/** Lo que la persona quiere hacer. */
enum class Intencion {
    MED_AGREGAR, MED_ELIMINAR, MED_LISTA, MED_INFO, MED_PROXIMAS, MED_PENDIENTES, MED_MARCAR_TOMADA, MED_HISTORIAL,
    REC_CREAR, REC_CONSULTAR, REC_ATRASADOS, REC_CAMBIAR_FECHA, REC_CAMBIAR_TEXTO, REC_ELIMINAR,
    CONFIRMAR, NEGAR, CONTINUAR, AYUDA, NO_PERMITIDA, DESCONOCIDA
}

/** Por qué el asistente no hace algo aunque lo haya entendido. */
enum class MotivoRechazo { CAMBIAR_TRATAMIENTO, ELIMINAR_MEDICAMENTO, CONSEJO_MEDICO }

/** Parte del día dicha sin hora exacta. [marca]: como la entiende ComandoCitaVoz.minutoDelDia. */
enum class ParteDelDia(val marca: String) {
    MADRUGADA("de la madrugada"), MANANA("de la mañana"), TARDE("de la tarde"), NOCHE("de la noche")
}

/**
 * Cuándo, para crear o mover algo. Lo que no se dijo queda vacío (nunca se inventa).
 *
 * @param diaMs inicio del día (00:00 hora local) si la fecha quedó clara.
 * @param opcionesDia dos lecturas posibles de la fecha ("el jueves" dicho un jueves: hoy o el de
 *   la semana siguiente). Hay que preguntar.
 * @param minuto minuto del día si la hora quedó clara.
 * @param opcionesMinuto dos lecturas posibles de la hora ("a las 8": 8:00 o 20:00). Hay que preguntar.
 * @param parteDelDia "en la tarde", "esta noche": sirve para resolver una hora ambigua.
 */
data class Momento(
    val diaMs: Long? = null,
    val opcionesDia: List<Long> = emptyList(),
    val minuto: Int? = null,
    val opcionesMinuto: List<Int> = emptyList(),
    val parteDelDia: ParteDelDia? = null
) {
    val tieneDia: Boolean get() = diaMs != null || opcionesDia.isNotEmpty()
    val tieneHora: Boolean get() = minuto != null || opcionesMinuto.isNotEmpty()

    /** Fecha y hora exactas, o null si falta alguna de las dos. */
    fun instanteMs(): Long? {
        val dia = diaMs ?: return null
        val m = minuto ?: return null
        return DateTimeParser.instante(dia, m)
    }

    /** Lo dicho en [nuevo] reemplaza a lo anterior; lo que [nuevo] no dice se conserva. */
    fun con(nuevo: Momento): Momento {
        val fecha = if (nuevo.tieneDia) nuevo else this
        val parte = nuevo.parteDelDia ?: parteDelDia
        var minuto = if (nuevo.tieneHora) nuevo.minuto else this.minuto
        var opciones = if (nuevo.tieneHora) nuevo.opcionesMinuto else this.opcionesMinuto
        if (minuto == null && opciones.isNotEmpty() && parte != null) {
            minuto = DateTimeParser.elegir(opciones, parte)
            if (minuto != null) opciones = emptyList()
        }
        return Momento(fecha.diaMs, fecha.opcionesDia, minuto, opciones, parte)
    }
}

enum class TipoRango { DIA, SEMANA, FIN_DE_SEMANA, DIAS, MES }

/** Período de una consulta ("¿qué tengo mañana?"): desde (incluido) hasta (excluido). */
data class Rango(val desdeMs: Long, val hastaMs: Long, val tipo: TipoRango)

/** Repetición dicha ("todos los lunes", "cada 8 horas"). */
sealed interface Repeticion {
    data object Diaria : Repeticion
    data class Semanal(val dias: Set<Int>) : Repeticion
    data class CadaHoras(val horas: Int) : Repeticion
    data class CadaDias(val dias: Int) : Repeticion
}

enum class TipoElemento { RECORDATORIO, MEDICAMENTO }

/**
 * Algo nombrado en la conversación. [id] lo pondrá la fase de acciones cuando lo encuentre en
 * los datos reales; en esta fase solo se conoce la descripción.
 */
data class Mencion(
    val tipo: TipoElemento,
    val descripcion: String,
    val id: Long? = null,
    val instanteMs: Long? = null
)

/** A qué recordatorio se refiere la persona. */
sealed interface Referencia {
    /** "el de estudiar", "la cita del dentista". */
    data class Texto(val texto: String) : Referencia
    /** "el segundo", "el último" (-1) de la última lista consultada. */
    data class Ordinal(val n: Int) : Referencia
    /** "ese", "bórralo": lo último mencionado (todavía sin resolver). */
    data object Contexto : Referencia
    /** Ya resuelta contra lo último mencionado en la conversación. */
    data class Elemento(val mencion: Mencion) : Referencia
}

/**
 * Datos de un medicamento nuevo tal como se dijeron. Lo que falta queda en null y se pregunta:
 * nunca se completa una dosis, un horario o una frecuencia por cuenta propia.
 */
data class DatosMedicamento(
    val nombre: String? = null,
    /** Dosis con unidad: "400 mg", "1 pastilla", "1/2 tableta de 500 mg". */
    val dosis: String? = null,
    /** Cantidad dicha sin unidad ("ibuprofeno de 400"): hay que preguntar la unidad. */
    val dosisSinUnidad: String? = null,
    val frecuenciaHoras: Int? = null,
    /** Horas fijas dichas ("a las 8 de la mañana y a las 8 de la noche"). */
    val horasFijas: List<Int> = emptyList(),
    val horaInicio: Int? = null,
    val opcionesHoraInicio: List<Int> = emptyList(),
    val dias: Set<Int>? = null,
    /** "desde mañana": día de inicio, si se dijo. */
    val diaInicioMs: Long? = null
) {
    val vacio: Boolean get() = this == DatosMedicamento()

    /** Lo dicho en [o] reemplaza a lo anterior; lo que [o] no dice se conserva. */
    fun con(o: DatosMedicamento): DatosMedicamento {
        val (dosisN, sinUnidadN) = when {
            o.dosis != null -> o.dosis to null
            o.dosisSinUnidad != null -> null to o.dosisSinUnidad
            else -> dosis to dosisSinUnidad
        }
        val (horaN, opcionesN) = when {
            o.horaInicio != null -> o.horaInicio to emptyList()
            o.opcionesHoraInicio.isNotEmpty() -> null to o.opcionesHoraInicio
            else -> horaInicio to opcionesHoraInicio
        }
        return DatosMedicamento(
            nombre = o.nombre ?: nombre,
            dosis = dosisN,
            dosisSinUnidad = sinUnidadN,
            frecuenciaHoras = o.frecuenciaHoras ?: frecuenciaHoras,
            horasFijas = o.horasFijas.ifEmpty { horasFijas },
            horaInicio = horaN,
            opcionesHoraInicio = opcionesN,
            dias = o.dias ?: dias,
            diaInicioMs = o.diaInicioMs ?: diaInicioMs
        )
    }
}

/** Citas (médicas) o recordatorios personales ("pagar la luz"): el campo `general` de RecordatorioCita. */
enum class TipoRecordatorio { TODOS, CITAS, PERSONALES }

/** Qué dosis del historial se piden. */
enum class EstadoConsultado { TODAS, TOMADAS, OMITIDAS }

/** Lo que el asistente haría. En esta fase solo se describe: nada se ejecuta. */
sealed interface Accion {
    val intencion: Intencion

    /** [explicita]: se pidió con "recuérdame", "ponme un recordatorio"…; si no, se confirma. */
    data class CrearRecordatorio(
        val descripcion: String?,
        val momento: Momento?,
        val repeticion: Repeticion? = null,
        val explicita: Boolean = true
    ) : Accion { override val intencion get() = Intencion.REC_CREAR }

    data class ConsultarRecordatorios(
        val rango: Rango?,
        val soloPendientes: Boolean,
        val tipo: TipoRecordatorio = TipoRecordatorio.TODOS
    ) : Accion {
        override val intencion get() = Intencion.REC_CONSULTAR
    }

    data object ConsultarAtrasados : Accion { override val intencion get() = Intencion.REC_ATRASADOS }

    /** [desplazamientoMin]: "pospónlo una hora" (+60), "adelántalo media hora" (-30). */
    data class CambiarFecha(
        val objetivo: Referencia?,
        val momento: Momento?,
        val desplazamientoMin: Int? = null
    ) : Accion { override val intencion get() = Intencion.REC_CAMBIAR_FECHA }

    /**
     * [reemplaza] null: [nuevoTexto] reemplaza toda la descripción ("cámbialo a llamar a Pedro").
     * Si no, solo esa parte ("en vez de pan, leche": "comprar pan" → "comprar leche").
     */
    data class CambiarTexto(val objetivo: Referencia?, val nuevoTexto: String?, val reemplaza: String? = null) : Accion {
        override val intencion get() = Intencion.REC_CAMBIAR_TEXTO
    }

    /**
     * [todos]: "elimina todos los recordatorios" ([soloCitas]: "todas mis citas"). Sin [objetivo] ni
     * nada mencionado: si hay uno solo se propone ese; si hay varios se pregunta cuál.
     */
    data class Eliminar(val objetivo: Referencia?, val todos: Boolean = false, val soloCitas: Boolean = false) : Accion {
        override val intencion get() = Intencion.REC_ELIMINAR
    }

    /** Eliminar un medicamento (siempre con confirmación). [id]: ya elegido de una lista. Sin nombre: el único, o se pregunta cuál. */
    data class EliminarMedicamento(val nombre: String?, val id: Long? = null) : Accion {
        override val intencion get() = Intencion.MED_ELIMINAR
    }

    data class AgregarMedicamento(val datos: DatosMedicamento) : Accion {
        override val intencion get() = Intencion.MED_AGREGAR
    }

    data object ConsultarMedicamentos : Accion { override val intencion get() = Intencion.MED_LISTA }

    data class InfoMedicamento(val nombre: String?) : Accion { override val intencion get() = Intencion.MED_INFO }

    data class ProximasTomas(val nombre: String?) : Accion { override val intencion get() = Intencion.MED_PROXIMAS }

    data class TomasPendientes(val rango: Rango?, val soloAtrasadas: Boolean) : Accion {
        override val intencion get() = Intencion.MED_PENDIENTES
    }

    /**
     * [nombre] null: la toma que corresponda ahora (la fase de acciones la identifica o pregunta).
     * [momento]: "la de las 8", si se dijo.
     */
    data class MarcarTomada(val nombre: String?, val momento: Momento? = null) : Accion {
        override val intencion get() = Intencion.MED_MARCAR_TOMADA
    }

    /**
     * Historial de dosis. [rango] null: todo lo que la app guarda. [verificar]: "¿ya me tomé
     * la de las 8?" (el estado de tomas concretas). [resumen]: "¿cómo voy con mis tomas?".
     */
    data class ConsultarHistorial(
        val nombre: String? = null,
        val rango: Rango? = null,
        val estado: EstadoConsultado = EstadoConsultado.TODAS,
        val momento: Momento? = null,
        val verificar: Boolean = false,
        val resumen: Boolean = false
    ) : Accion { override val intencion get() = Intencion.MED_HISTORIAL }

    /** "¿Y después qué tengo?": la [pagina] siguiente (1, 2…) de la consulta anterior. */
    data class ContinuarConsulta(val anterior: Accion, val pagina: Int) : Accion { override val intencion get() = Intencion.CONTINUAR }
}

/** Qué le falta saber al asistente. Los textos de cada pregunta irán en strings.xml (fase posterior). */
enum class TipoPregunta {
    /** Dos intenciones igual de probables: [Pregunta.opcionesIntencion]. */
    INTENCION,
    QUE_CONSULTAR,
    DESCRIPCION, FECHA, HORA,
    /** Hora sin "de la mañana/tarde/noche": [Pregunta.opcionesMinuto]. */
    AM_PM,
    /** "El jueves" dicho un jueves: [Pregunta.opcionesDia] (hoy o la semana siguiente). */
    DIA_SEMANA,
    FECHA_PASADA,
    CUAL_RECORDATORIO, NUEVA_FECHA, NUEVO_TEXTO,
    CUAL_MEDICAMENTO,
    MED_NOMBRE, MED_DOSIS, MED_UNIDAD, MED_FRECUENCIA, MED_HORA_INICIO, MED_DIAS
}

data class Pregunta(
    val tipo: TipoPregunta,
    val opcionesMinuto: List<Int> = emptyList(),
    val opcionesDia: List<Long> = emptyList(),
    val opcionesIntencion: List<Intencion> = emptyList()
)

/** Resultado de interpretar una frase. */
sealed interface Comprension {
    /** Entendida y completa: lista para ejecutar. [confirmada]: la persona dijo "sí" a la confirmación. */
    data class Ejecutar(val accion: Accion, val confirmada: Boolean = false) : Comprension
    /** Entendida y completa, pero hay que preguntar "¿lo hago?" antes de ejecutarla. */
    data class Confirmar(val accion: Accion) : Comprension
    /** Falta un dato o hay una duda. [borrador]: lo entendido hasta ahora. */
    data class Preguntar(val pregunta: Pregunta, val borrador: Accion?) : Comprension
    /** Entendida pero no permitida (cambiar dosis, borrar medicamentos, consejo médico). */
    data class Rechazar(val motivo: MotivoRechazo) : Comprension
    data object Cancelada : Comprension
    data object Ayuda : Comprension
    data object NoEntendida : Comprension
}
