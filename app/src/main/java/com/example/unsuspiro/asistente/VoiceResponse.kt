package com.example.unsuspiro.asistente

import com.example.unsuspiro.asistente.ResultadoConsulta.*
import java.util.Calendar

/**
 * Convierte lo entendido y lo consultado en una respuesta breve en español, para mostrar y
 * (en una fase posterior) leer en voz alta.
 *
 * Todo lo que se dice sale del resultado de la consulta: nombres, dosis, horas y fechas reales.
 * Si no hay datos, se dice que no hay; nunca se completa con ejemplos ni suposiciones.
 */
object VoiceResponse {

    // ── Consultas ────────────────────────────────────────────────────────────────────────────

    fun resultado(r: ResultadoConsulta, ahoraMs: Long): String = when (r) {
        DatosNoDisponibles -> "Todavía estoy cargando tu información. Inténtalo de nuevo en un momento."

        is Medicamentos -> lista(
            r.pagina,
            vacia = "No tienes medicamentos registrados.",
            inicio = { n -> "Tienes ${cantidad(n, "medicamento registrado", "medicamentos registrados", false)}" },
            elemento = { it.etiqueta }
        )

        is PendientesHoy -> {
            val p = r.pendientes
            val base = if (p.indice > 0) siguientes(p) { tomaCorta(it, ahoraMs) }
            else if (p.total == 0) "No te quedan tomas pendientes para hoy."
            else "Te ${if (p.total == 1) "queda" else "quedan"} ${cantidad(p.total, "toma", "tomas", true)} para hoy: " +
                enumerar(p.elementos.map { tomaCorta(it, ahoraMs) }) + "." + mas(p)
            if (p.indice == 0 && r.sinConfirmar.isNotEmpty()) {
                base + " Además, ${if (r.sinConfirmar.size == 1) "una toma de hoy está" else "${numero(r.sinConfirmar.size, true)} tomas de hoy están"} sin confirmar: " +
                    enumerar(r.sinConfirmar.take(Pagina.TAM).map { tomaCorta(it, ahoraMs) }) + "."
            } else base
        }

        is Atrasadas -> lista(
            r.pagina,
            vacia = "No tienes tomas atrasadas hoy.",
            inicio = { n -> "Tienes ${cantidad(n, "toma", "tomas", true)} de hoy sin confirmar" },
            elemento = { tomaCorta(it, ahoraMs) }
        )

        is TomasDelPeriodo -> lista(
            r.pagina,
            vacia = "No tienes tomas programadas ${periodo(r.rango, ahoraMs)}.",
            inicio = { n -> "${periodo(r.rango, ahoraMs).replaceFirstChar { it.uppercase() }} te ${if (n == 1) "toca" else "tocan"} ${cantidad(n, "toma", "tomas", true)}" },
            elemento = { if (r.rango.tipo == TipoRango.DIA) tomaCorta(it, ahoraMs) else "${it.nombre} ${cuando(it.instanteMs, ahoraMs)}" }
        )

        is Proximas -> {
            val m = r.medicamento
            val primera = r.pagina.elementos.firstOrNull()
            when {
                m != null && primera == null -> "${m.etiqueta} no tiene próximas tomas programadas."
                m != null -> "La próxima toma de ${m.etiqueta} es ${cuando(primera!!.instanteMs, ahoraMs)}."
                r.pagina.indice > 0 -> siguientes(r.pagina) { "${it.nombre} ${cuando(it.instanteMs, ahoraMs)}" }
                primera == null -> "No tienes próximas tomas programadas."
                else -> "Tu próxima toma es ${etiqueta(primera)} ${cuando(primera.instanteMs, ahoraMs)}." +
                    r.pagina.elementos.drop(1).takeIf { it.isNotEmpty() }?.let { resto ->
                        " Después: " + enumerar(resto.map { "${it.nombre} ${cuando(it.instanteMs, ahoraMs)}" }) + "."
                    }.orEmpty() + mas(r.pagina)
            }
        }

        is Info -> {
            val m = r.medicamento
            val dosis = if (m.dosis.isBlank()) "" else ", ${m.dosis}"
            "${m.nombre}$dosis, ${horario(m)}, ${dias(m.dias)}." +
                (r.proxima?.let { " La próxima toma es ${cuando(it.instanteMs, ahoraMs)}." } ?: " No tiene próximas tomas programadas.")
        }

        is HistorialDosis -> historial(r, ahoraMs)
        is EstadoDeTomas -> estadoDeTomas(r, ahoraMs)

        is Resumen -> {
            val total = r.tomadas + r.omitidas
            val cuando = periodo(r.rango, ahoraMs)
            if (total == 0) "No hay dosis registradas en tu historial $cuando."
            else "${cuando.replaceFirstChar { it.uppercase() }} tomaste ${r.tomadas} de $total dosis registradas " +
                "(${r.tomadas * 100 / total} %)" + if (r.omitidas > 0) " y ${if (r.omitidas == 1) "se omitió una" else "se omitieron ${r.omitidas}"}." else "."
        }

        is Recordatorios -> {
            val c = r.consulta
            val (uno, varios) = when (c.tipo) {
                TipoRecordatorio.CITAS -> "cita" to "citas"
                TipoRecordatorio.PERSONALES -> "recordatorio personal" to "recordatorios personales"
                TipoRecordatorio.TODOS -> "recordatorio" to "recordatorios"
            }
            val femenino = c.tipo == TipoRecordatorio.CITAS
            val pendientes = if (c.soloPendientes) " pendientes" else ""
            val cuando = c.rango?.let { periodo(it, ahoraMs) }
            lista(
                r.pagina,
                vacia = if (cuando != null) "No tienes $varios$pendientes $cuando."
                else "No tienes $varios ${if (femenino) "próximas" else "próximos"}.",
                inicio = { n ->
                    if (cuando != null) "${cuando.replaceFirstChar { it.uppercase() }} tienes ${cantidad(n, uno, varios, femenino)}$pendientes"
                    else "Tienes ${cantidad(n, uno, varios, femenino)} ${if (n == 1) (if (femenino) "próxima" else "próximo") else (if (femenino) "próximas" else "próximos")}"
                },
                elemento = {
                    if (c.rango?.tipo == TipoRango.DIA) "${it.motivo} ${aLas(minutoDelDia(it.instanteMs))}"
                    else "${it.motivo} ${cuando(it.instanteMs, ahoraMs)}"
                }
            )
        }

        is RecordatoriosAtrasados -> lista(
            r.pagina,
            vacia = "No tienes recordatorios atrasados.",
            inicio = { n -> "Tienes ${cantidad(n, "recordatorio", "recordatorios", false)} sin atender" },
            elemento = { "${it.motivo}, que era ${cuando(it.instanteMs, ahoraMs)}" }
        )

        is NoEncontrado -> if (r.dicho.isBlank()) "No encontré ese medicamento." else "No encontré «${r.dicho}» entre tus medicamentos."
        is VariosMedicamentos -> "Encontré varios: ${enumerar(r.opciones, "o")}. ¿Cuál de ellos?"
        is NoDisponibleTodavia -> "Entendí que quieres ${queHace(r.accion)}. Por ahora solo puedo consultar tu información; " +
            "esa función estará disponible más adelante."
    }

    private fun historial(r: HistorialDosis, ahoraMs: Long): String {
        val c = r.consulta
        val de = r.medicamento?.let { " de $it" }.orEmpty()
        val cuando = c.rango?.let { periodo(it, ahoraMs) } ?: "en tu historial"
        val aviso = if (r.incompleto) " Solo guardo el historial de los últimos ${com.example.unsuspiro.Historial.DIAS_GUARDADOS} días." else ""
        val p = r.pagina
        // Si se preguntó por un día, basta la hora ("ayer: Losartán a las 8"); si no, día y hora.
        val unDia = c.rango?.tipo == TipoRango.DIA
        val sinEstado = { t: TomaVista -> if (unDia) tomaCorta(t, ahoraMs) else registroSinEstado(t, ahoraMs) }
        val conEstado = { t: TomaVista -> sinEstado(t) + if (t.estado == EstadoToma.TOMADA) ", tomada" else ", omitida" }
        if (p.indice > 0) return siguientes(p, conEstado)
        val texto = when (c.estado) {
            EstadoConsultado.OMITIDAS ->
                if (r.omitidas == 0) "No hay dosis$de omitidas $cuando."
                else "${cuando.replaceFirstChar { it.uppercase() }} ${if (r.omitidas == 1) "se omitió una dosis" else "se omitieron ${r.omitidas} dosis"}$de: " +
                    enumerar(p.elementos.map(sinEstado)) + "." + mas(p)
            EstadoConsultado.TOMADAS ->
                if (r.tomadas == 0) "No hay dosis$de tomadas $cuando."
                else "${cuando.replaceFirstChar { it.uppercase() }} tomaste ${if (r.tomadas == 1) "una dosis" else "${r.tomadas} dosis"}$de: " +
                    enumerar(p.elementos.map(sinEstado)) + "." + mas(p)
            EstadoConsultado.TODAS ->
                if (p.total == 0) "No hay dosis$de registradas $cuando."
                else "${cuando.replaceFirstChar { it.uppercase() }} hay ${p.total} ${if (p.total == 1) "dosis registrada" else "dosis registradas"}$de: " +
                    "${r.tomadas} ${if (r.tomadas == 1) "tomada" else "tomadas"} y ${r.omitidas} ${if (r.omitidas == 1) "omitida" else "omitidas"}. " +
                    "Las más recientes: " + enumerar(p.elementos.map(conEstado)) + "." + mas(p)
        }
        return texto + aviso
    }

    private fun estadoDeTomas(r: EstadoDeTomas, ahoraMs: Long): String {
        val de = r.medicamento?.let { " de $it" }.orEmpty()
        val hora = r.consulta.momento?.let { m -> (listOfNotNull(m.minuto) + m.opcionesMinuto).firstOrNull() }
        if (r.tomas.isEmpty()) {
            val a = hora?.let { " " + aLas(it) }.orEmpty()
            val dia = r.consulta.rango?.let { " " + periodo(it, ahoraMs) }.orEmpty()
            return "No encontré ninguna toma$de$a$dia."
        }
        return r.tomas.take(Pagina.TAM).joinToString(" ") { t ->
            val toma = "La toma de ${etiqueta(t)} ${cuando(t.instanteMs, ahoraMs)}"
            when (t.estado) {
                EstadoToma.TOMADA -> "$toma está registrada como tomada."
                EstadoToma.OMITIDA -> "$toma quedó como omitida."
                EstadoToma.SIN_CONFIRMAR -> "$toma está sin confirmar."
                EstadoToma.PENDIENTE -> "$toma todavía no llega."
            }
        } + if (r.tomas.size > Pagina.TAM) " Hay ${r.tomas.size - Pagina.TAM} más." else ""
    }

    // ── Lo que entendió el motor ─────────────────────────────────────────────────────────────

    fun pregunta(p: Pregunta, borrador: Accion?): String = when (p.tipo) {
        TipoPregunta.INTENCION -> "¿Quieres " + enumerar(p.opcionesIntencion.map(::intencion), "o") + "?"
        TipoPregunta.QUE_CONSULTAR -> "¿Qué quieres consultar: tus medicamentos, tus tomas o tus recordatorios?"
        TipoPregunta.CUAL_MEDICAMENTO -> "¿De qué medicamento?"
        TipoPregunta.AM_PM -> "¿" + enumerar(p.opcionesMinuto.map { aLas(it).replaceFirst("a la", "A la").replaceFirst("a las", "A las") }, "o") + "?"
        TipoPregunta.DIA_SEMANA -> "¿Hoy o el de la próxima semana?"
        TipoPregunta.CUAL_RECORDATORIO -> "¿Cuál recordatorio?"
        TipoPregunta.DESCRIPCION -> "¿Qué quieres que te recuerde?"
        TipoPregunta.FECHA -> "¿Para qué día?"
        TipoPregunta.HORA -> "¿A qué hora?"
        TipoPregunta.FECHA_PASADA -> "Esa hora ya pasó. ¿Para cuándo lo dejo?"
        TipoPregunta.NUEVA_FECHA -> "¿Para cuándo lo cambio?"
        TipoPregunta.NUEVO_TEXTO -> "¿Qué quieres que diga ahora?"
        TipoPregunta.MED_NOMBRE -> "¿Cómo se llama el medicamento?"
        TipoPregunta.MED_DOSIS -> "¿Qué dosis tomas? Por ejemplo: 500 mg o 1 tableta."
        TipoPregunta.MED_UNIDAD -> "¿En qué unidad? Por ejemplo: mg, ml o tabletas."
        TipoPregunta.MED_FRECUENCIA -> "¿Cada cuántas horas lo tomas?"
        TipoPregunta.MED_HORA_INICIO -> "¿A qué hora es la primera toma?"
        TipoPregunta.MED_DIAS -> "¿Qué días lo tomas? Por ejemplo: todos los días o de lunes a viernes."
    }

    // ── Acciones (fase 3) ────────────────────────────────────────────────────────────────────

    const val SIN_CAMBIOS = "De acuerdo, no hice ningún cambio."
    const val CAMBIO_ALGO = "Algo cambió desde que te pregunté, así que no hice ningún cambio. Si quieres, pídemelo de nuevo."
    const val FALLO = "No pude completar el cambio. Revisa la pantalla correspondiente para ver cómo quedó."
    const val FECHA_YA_PASO = "Esa fecha y hora ya pasaron. ¿Para cuándo lo cambio?"

    private fun nombreRec(general: Boolean) = if (general) "el recordatorio" else "la cita"

    private fun etiqueta(nombre: String, dosis: String) = if (dosis.isBlank()) nombre else "$nombre $dosis"

    /** El resumen exacto de lo que se hará, con la pregunta de confirmación. */
    fun propuesta(op: Operacion, ahoraMs: Long): String = contraer(propuestaSin(op, ahoraMs))

    private fun propuestaSin(op: Operacion, ahoraMs: Long): String = when (op) {
        is Operacion.CrearRecordatorio ->
            "Voy a crear ${nombreRec(op.general ?: true)} «${op.motivo}» para ${cuando(op.instanteMs, ahoraMs)}" +
                (if (op.corrido) " (un minuto después: ya hay otro a esa hora)" else "") + ". ¿Confirmas?"
        is Operacion.CambiarRecordatorio -> {
            val r = op.antes
            when {
                op.motivo != r.motivo -> "Voy a cambiar ${nombreRec(r.general)} de ${cuando(r.instanteMs, ahoraMs)}: " +
                    "ahora dice «${r.motivo}» y pasará a decir «${op.motivo}». ¿Confirmas?"
                else -> "Voy a mover ${nombreRec(r.general)} «${r.motivo}» de ${cuando(r.instanteMs, ahoraMs)} a ${cuando(op.instanteMs, ahoraMs)}. ¿Confirmas?"
            }
        }
        is Operacion.EliminarRecordatorio ->
            "Voy a eliminar ${nombreRec(op.recordatorio.general)} «${op.recordatorio.motivo}» de ${cuando(op.recordatorio.instanteMs, ahoraMs)}. ¿Confirmas?"
        is Operacion.RestaurarRecordatorio ->
            "¿Recupero ${nombreRec(op.recordatorio.general)} «${op.recordatorio.motivo}» para ${cuando(op.recordatorio.instanteMs, ahoraMs)}?"
        is Operacion.EliminarRecordatorios -> {
            val l = op.recordatorios
            val que = if (op.soloCitas) (if (l.size == 1) "tu cita" else "tus ${l.size} citas") else (if (l.size == 1) "tu recordatorio" else "tus ${l.size} recordatorios")
            "Voy a eliminar $que: " + listaRecordatorios(l, ahoraMs) + ". ¿Confirmas?"
        }
        is Operacion.RestaurarRecordatorios -> {
            val l = op.recordatorios
            val pasados = when (op.yaPasaron) {
                0 -> ""
                1 -> "Uno ya pasó y no se puede recuperar. "
                else -> "${op.yaPasaron} ya pasaron y no se pueden recuperar. "
            }
            pasados + (if (l.size == 1) "¿Recupero «${l[0].motivo}» para ${cuando(l[0].instanteMs, ahoraMs)}?"
            else "¿Recupero los ${l.size} recordatorios: " + listaRecordatorios(l, ahoraMs) + "?")
        }
        is Operacion.EliminarMedicamento ->
            "Voy a eliminar ${etiqueta(op.medicamento.nombre, op.medicamento.dosis)} de tus medicamentos. " +
                "Se cancelarán sus alarmas y su historial se conserva. ¿Confirmas?"
        // Corta (pedido del usuario): solo el nombre. Horario, dosis y días se guardan igual que antes.
        // Si ya hay uno con el mismo nombre, se dice cuál y con la dosis, para distinguirlos.
        is Operacion.AgregarMedicamento ->
            if (op.parecido != null) "Ya tienes ${op.parecido}; este irá aparte. ¿Agregar ${etiqueta(op.nombre, op.dosis)}? ¿Confirmas?"
            else "¿Agregar ${op.nombre}? ¿Confirmas?"
        is Operacion.RegistrarToma ->
            "¿Registro como tomada la dosis de ${etiqueta(op.nombre, op.dosis)} de ${cuando(op.instanteMs, ahoraMs)}?"
    }

    /** "Cada 8 horas, desde las 8 de la mañana (8 de la mañana, 4 de la tarde y 12 de la noche)". */
    fun serie(op: Operacion.AgregarMedicamento): String {
        val f = op.frecuenciaHoras
        val desde = aLas(op.horaInicioMin)
        // Sin hora dicha: "empezando ahora", para que se note que la primera toma es la actual.
        val inicio = if (op.inicioAhora) "empezando ahora" else "desde ${desde.removePrefix("a ")}"
        return when {
            f == 24 -> if (op.inicioAhora) "una vez al día, empezando ahora ($desde)" else "una vez al día, $desde"
            24 % f == 0 && 24 / f <= 4 ->
                "cada $f horas, $inicio (" + enumerar((0 until 24 / f).map { horaSola((op.horaInicioMin + it * f * 60) % (24 * 60)) }) + ")"
            else -> "${if (f == 1) "cada hora" else "cada $f horas"}, " + if (op.inicioAhora) "empezando ahora ($desde)" else inicio
        }
    }

    fun preguntaTipo(op: Operacion.CrearRecordatorio): String =
        "¿«${op.motivo}» es una cita médica o un recordatorio personal?"

    fun segundaConfirmacion(op: Operacion.AgregarMedicamento): String =
        "¿Seguro? Tendrás ${op.parecido} y ${etiqueta(op.nombre, op.dosis)} por separado. ¿Confirmas?"

    fun hecho(op: Operacion, ahoraMs: Long): String = contraer(hechoSin(op, ahoraMs))

    private fun hechoSin(op: Operacion, ahoraMs: Long): String = when (op) {
        // Respuesta corta (pedido del usuario): la fecha y la hora se calculan y guardan igual.
        is Operacion.CrearRecordatorio ->
            (if (op.general == false) "Cita programada." else "Recordatorio creado.") +
                // Ya había otro a esa hora: quedó un minuto después.
                if (op.corrido) " Ya había otro a esa hora; quedó ${aLas(minutoDelDia(op.instanteMs))}." else ""
        is Operacion.CambiarRecordatorio ->
            if (op.motivo != op.antes.motivo) "Listo, ahora dice «${op.motivo}»."
            else "Listo, «${op.motivo}» quedó para ${cuando(op.instanteMs, ahoraMs)}."
        is Operacion.EliminarRecordatorio -> "Listo, eliminé «${op.recordatorio.motivo}». Si fue un error, di «deshazlo»."
        is Operacion.RestaurarRecordatorio -> "Listo, recuperé «${op.recordatorio.motivo}» para ${cuando(op.recordatorio.instanteMs, ahoraMs)}."
        is Operacion.EliminarRecordatorios -> {
            val n = op.recordatorios.size
            val que = if (op.soloCitas) (if (n == 1) "tu cita" else "tus $n citas") else (if (n == 1) "tu recordatorio" else "tus $n recordatorios")
            "Listo, eliminé $que. Si fue un error, di «deshazlo»."
        }
        is Operacion.RestaurarRecordatorios ->
            if (op.recordatorios.size == 1) "Listo, recuperé «${op.recordatorios[0].motivo}»." else "Listo, recuperé ${op.recordatorios.size} recordatorios."
        is Operacion.EliminarMedicamento -> "Listo, eliminé ${etiqueta(op.medicamento.nombre, op.medicamento.dosis)} de tus medicamentos."
        // Respuesta corta: horario, dosis y alarmas se guardan igual (ya se leyeron al confirmar).
        is Operacion.AgregarMedicamento -> "${op.nombre} programado."
        is Operacion.RegistrarToma -> "Listo, registré como tomada la dosis de ${etiqueta(op.nombre, op.dosis)} ${aLas(minutoDelDia(op.instanteMs))}."
    }

    fun problema(p: Problema, ahoraMs: Long): String = contraer(problemaSin(p, ahoraMs))

    private fun problemaSin(p: Problema, ahoraMs: Long): String = when (p) {
        Problema.RequierePremium -> "Para crear recordatorios o agregar medicamentos necesitas Premium, igual que en las pantallas de la app."
        Problema.Recurrente -> "Todavía no puedo crear recordatorios que se repiten. Puedo crearlo para un solo día si me dices cuál."
        is Problema.RecordatorioNoEncontrado ->
            if (p.dicho.isNullOrBlank()) "No encontré ese recordatorio." else "No encontré ningún recordatorio de «${p.dicho}»."
        is Problema.RecordatorioRepetido ->
            "Ya tienes «${p.existente.motivo}» para ${cuando(p.existente.instanteMs, ahoraMs)}, así que no lo dupliqué."
        is Problema.TextoNoEncontrado -> "El recordatorio dice «${p.motivo}» y no encontré «${p.buscado}» en él. No hice ningún cambio."
        Problema.SinCambios -> "Eso es lo mismo que ya tiene, así que no hice ningún cambio."
        is Problema.YaPaso -> "Esa hora (${cuando(p.instanteMs, ahoraMs)}) ya pasó, así que no hice ningún cambio."
        is Problema.RestaurarYaExiste -> "«${p.recordatorio.motivo}» ya está en tus recordatorios, así que no hice nada."
        is Problema.MedicamentoRepetido -> "Ya tienes ${p.etiqueta} registrado, así que no lo agregué otra vez."
        is Problema.FrecuenciaNoValida -> "La frecuencia debe ser de 1 a 24 horas; ${p.horas} horas no es posible. No guardé nada."
        Problema.HorasFijas -> "Por voz puedo agregar medicamentos que se toman cada cierto número de horas. " +
            "Para horas fijas como esas, usa la pantalla de medicamentos."
        Problema.EmpiezaOtroDia -> "Por voz solo puedo agregar medicamentos que empiezan hoy. Para otra fecha de inicio, usa la pantalla de medicamentos."
        is Problema.MedicamentoNoEncontrado -> "No encontré «${p.dicho}» entre tus medicamentos."
        is Problema.SinRecordatorios -> if (p.soloCitas) "No tienes citas guardadas." else "No tienes recordatorios guardados."
        Problema.SinMedicamentos -> "No tienes medicamentos registrados."
        Problema.NadaQueRecuperar -> "Ya no puedo recuperarlos: o ya existen otra vez o su hora ya pasó."
        is Problema.TomaYaRegistrada ->
            "La toma de ${etiqueta(p.nombre, p.dosis)} de ${cuando(p.instanteMs, ahoraMs)} ya estaba registrada. No la registré otra vez."
        is Problema.TomaTodaviaNo ->
            "Todavía no es la hora de ${etiqueta(p.nombre, p.dosis)}: la próxima toma es ${cuando(p.instanteMs, ahoraMs)}. Solo se registran tomas cuya hora ya llegó."
        is Problema.SinTomasPorRegistrar ->
            if (p.nombre == null) "No tienes tomas por registrar en este momento."
            else "No tienes ninguna toma de ${p.nombre} por registrar en este momento."
    }

    /** "a el sábado" → "al sábado", "de el sábado" → "del sábado". */
    private fun contraer(t: String) = t.replace(" a el ", " al ").replace(" de el ", " del ")

    const val NADA_QUE_DESHACER = "No hay nada que deshacer: solo puedo recuperar recordatorios que eliminé en esta conversación."
    const val NECESITO_CUAL = "Necesito saber cuál. Dímelo por su nombre, por su día o por su orden, por ejemplo «el primero»."

    fun elegirRecordatorio(l: List<com.example.unsuspiro.RecordatorioCita>, ahoraMs: Long): String =
        "Encontré varios: " + enumerar(l.take(4).map { "«${it.motivo}» ${cuando(it.instanteMs, ahoraMs)}" }, "o") + ". ¿Cuál?"

    fun elegirMedicamento(l: List<com.example.unsuspiro.Medicamento>): String =
        "Tienes " + (if (l.size == 2) "dos" else "varios") + " medicamentos: " +
            enumerar(l.take(5).map { etiqueta(it.nombre, it.dosis) }, "y") + (if (l.size > 5) " y ${l.size - 5} más" else "") +
            ". ¿Cuál quieres eliminar?"

    /** "«a» mañana a las 8, «b» el viernes a las 9 y 3 más". */
    private fun listaRecordatorios(l: List<com.example.unsuspiro.RecordatorioCita>, ahoraMs: Long): String {
        val partes = l.take(5).map { "«${it.motivo}» ${cuando(it.instanteMs, ahoraMs)}" }
        return if (l.size > 5) partes.joinToString(", ") + " y ${l.size - 5} más" else enumerar(partes)
    }

    fun elegirToma(l: List<TomaVista>, ahoraMs: Long): String =
        "Tienes varias tomas por registrar: " + enumerar(l.take(4).map { "${etiqueta(it.nombre, it.dosis)} ${aLas(minutoDelDia(it.instanteMs))}" }, "o") + ". ¿Cuál tomaste?"

    fun rechazo(m: MotivoRechazo): String = when (m) {
        MotivoRechazo.CAMBIAR_TRATAMIENTO ->
            "No puedo cambiar dosis ni horarios de tus medicamentos. Eso se hace en la pantalla del medicamento, según la indicación de tu médico."
        MotivoRechazo.ELIMINAR_MEDICAMENTO ->
            "No puedo eliminar medicamentos ni suspender tratamientos. Consulta con tu médico antes de dejar un medicamento."
        MotivoRechazo.CONSEJO_MEDICO ->
            "No puedo dar consejos médicos. Para eso consulta con tu médico o farmacéutico."
    }

    const val NO_ENTENDI = "No te entendí. Puedes preguntarme por tus medicamentos, tus próximas tomas, tu historial o tus recordatorios."
    const val CANCELADO = "De acuerdo."
    const val AYUDA = "Puedo decirte qué medicamentos tienes, qué tomas te quedan hoy, cuándo es tu próxima toma, " +
        "cómo vas con tu historial y qué citas o recordatorios tienes. Por ejemplo: «¿qué me toca tomar hoy?» o «¿qué tengo mañana?»."

    private fun intencion(i: Intencion): String = when (i) {
        Intencion.REC_CREAR -> "crear un recordatorio"
        Intencion.REC_CAMBIAR_FECHA -> "cambiar la fecha o la hora"
        Intencion.REC_CAMBIAR_TEXTO -> "cambiar el texto"
        Intencion.REC_ELIMINAR -> "eliminar un recordatorio"
        Intencion.REC_CONSULTAR -> "consultar tus recordatorios"
        Intencion.REC_ATRASADOS -> "ver lo atrasado"
        Intencion.MED_AGREGAR -> "agregar un medicamento"
        Intencion.MED_ELIMINAR -> "eliminar un medicamento"
        Intencion.MED_LISTA -> "ver tus medicamentos"
        Intencion.MED_INFO -> "la información de un medicamento"
        Intencion.MED_PROXIMAS -> "saber tu próxima toma"
        Intencion.MED_PENDIENTES -> "ver tus tomas pendientes"
        Intencion.MED_MARCAR_TOMADA -> "registrar una toma"
        Intencion.MED_HISTORIAL -> "consultar tu historial"
        else -> "otra cosa"
    }

    private fun queHace(a: Accion): String = when (a) {
        is Accion.CrearRecordatorio -> "crear un recordatorio"
        is Accion.CambiarFecha -> "cambiar la fecha de un recordatorio"
        is Accion.CambiarTexto -> "cambiar el texto de un recordatorio"
        is Accion.Eliminar -> "eliminar un recordatorio"
        is Accion.EliminarMedicamento -> "eliminar un medicamento"
        is Accion.AgregarMedicamento -> "agregar un medicamento"
        is Accion.MarcarTomada -> "registrar una toma"
        is Accion.ContinuarConsulta -> queHace(a.anterior)
        else -> "hacer un cambio"
    }

    // ── Piezas ───────────────────────────────────────────────────────────────────────────────

    private fun <T> lista(p: Pagina<T>, vacia: String, inicio: (Int) -> String, elemento: (T) -> String): String = when {
        p.indice > 0 -> siguientes(p, elemento)
        p.total == 0 -> vacia
        else -> inicio(p.total) + ": " + enumerar(p.elementos.map(elemento)) + "." + mas(p)
    }

    /** "¿Y después?": la página siguiente, o que ya no hay más. */
    private fun <T> siguientes(p: Pagina<T>, elemento: (T) -> String): String =
        if (p.elementos.isEmpty()) "Eso es todo." else "También: " + enumerar(p.elementos.map(elemento)) + "." + mas(p)

    private fun mas(p: Pagina<*>): String = when (p.restantes) {
        0 -> ""
        1 -> " Hay uno más; di «¿y después?» para escucharlo."
        else -> " Hay ${p.restantes} más; di «¿y después?» para escucharlos."
    }

    private fun etiqueta(t: TomaVista) = if (t.dosis.isBlank()) t.nombre else "${t.nombre} ${t.dosis}"

    private fun tomaCorta(t: TomaVista, ahoraMs: Long) = "${etiqueta(t)} ${aLas(minutoDelDia(t.instanteMs))}"

    private fun registroSinEstado(t: TomaVista, ahoraMs: Long) = "${etiqueta(t)} ${cuando(t.instanteMs, ahoraMs)}"

    /** "Cada 8 horas (a las 6 de la mañana, 2 de la tarde y 10 de la noche)". */
    fun horario(m: MedicamentoVista): String = when {
        m.cadaMinutos != null -> if (m.cadaMinutos == 1) "cada minuto (modo de prueba)" else "cada ${m.cadaMinutos} minutos (modo de prueba)"
        m.horasFijas -> enumerar(m.horarios.map { aLas(it) })
        else -> {
            val cada = if (m.cadaHoras == 1) "cada hora" else "cada ${m.cadaHoras} horas"
            if (m.horarios.size in 1..4) "$cada (" + enumerar(m.horarios.map { horaSola(it) }) + ")" else cada
        }
    }

    fun dias(d: Set<Int>): String = when {
        d.size == 7 -> "todos los días"
        d == (1..5).toSet() -> "de lunes a viernes"
        d == setOf(6, 7) -> "los fines de semana"
        d.isEmpty() -> "sin días elegidos"
        else -> "los " + enumerar(d.sorted().map { NOMBRES_DIAS[it - 1] })
    }

    private val NOMBRES_DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábados", "domingos")
    private val DIA_SEMANA = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    private val MESES = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre"
    )

    /** "8 de la mañana", "8:30 de la noche", "12 del mediodía", "12 de la noche". */
    fun horaSola(minuto: Int): String {
        val h = minuto / 60
        val m = minuto % 60
        val h12 = when { h == 0 -> 12; h > 12 -> h - 12; else -> h }
        val reloj = if (m == 0) "$h12" else "$h12:${m.toString().padStart(2, '0')}"
        val parte = when (h) {
            0 -> "de la noche"
            in 1..5 -> "de la madrugada"
            in 6..11 -> "de la mañana"
            12 -> "del mediodía"
            in 13..18 -> "de la tarde"
            else -> "de la noche"
        }
        return "$reloj $parte"
    }

    /** "a las 8 de la mañana", "a la 1 de la tarde". */
    fun aLas(minuto: Int): String {
        val h12 = (minuto / 60).let { when { it == 0 -> 12; it > 12 -> it - 12; else -> it } }
        return (if (h12 == 1) "a la " else "a las ") + horaSola(minuto)
    }

    /** "hoy", "mañana", "ayer", "el viernes", "el 15 de diciembre". */
    fun dia(ms: Long, ahoraMs: Long): String {
        val hoy = DateTimeParser.inicioDelDia(ahoraMs)
        val d = DateTimeParser.inicioDelDia(ms)
        val dif = Math.round((d - hoy) / 86_400_000.0).toInt()
        val cal = Calendar.getInstance().apply { timeInMillis = ms }
        val anio = cal.get(Calendar.YEAR)
        val anioHoy = Calendar.getInstance().apply { timeInMillis = ahoraMs }.get(Calendar.YEAR)
        return when (dif) {
            0 -> "hoy"
            1 -> "mañana"
            2 -> "pasado mañana"
            -1 -> "ayer"
            -2 -> "anteayer"
            in 3..6 -> "el " + DIA_SEMANA[DateTimeParser.diaDeLaSemana(ms) - 1]
            in -6..-3 -> "el " + DIA_SEMANA[DateTimeParser.diaDeLaSemana(ms) - 1] + " pasado"
            else -> "el ${cal.get(Calendar.DAY_OF_MONTH)} de ${MESES[cal.get(Calendar.MONTH)]}" + if (anio != anioHoy) " de $anio" else ""
        }
    }

    /** "mañana a las 3 de la tarde". */
    fun cuando(ms: Long, ahoraMs: Long): String = "${dia(ms, ahoraMs)} ${aLas(minutoDelDia(ms))}"

    /** "mañana", "la próxima semana", "en los últimos 7 días". */
    fun periodo(r: Rango, ahoraMs: Long): String {
        val hoy = DateTimeParser.inicioDelDia(ahoraMs)
        val lunes = DateTimeParser.sumarDias(hoy, 1 - DateTimeParser.diaDeLaSemana(hoy))
        return when (r.tipo) {
            TipoRango.DIA -> dia(r.desdeMs, ahoraMs)
            TipoRango.SEMANA -> when {
                r.desdeMs == DateTimeParser.sumarDias(lunes, 7) -> "la próxima semana"
                r.desdeMs == DateTimeParser.sumarDias(lunes, -7) -> "la semana pasada"
                else -> "esta semana"
            }
            TipoRango.FIN_DE_SEMANA -> "este fin de semana"
            TipoRango.MES -> "este mes"
            TipoRango.DIAS -> {
                val n = Math.round((r.hastaMs - r.desdeMs) / 86_400_000.0).toInt()
                "en los últimos $n días"
            }
        }
    }

    private fun minutoDelDia(ms: Long): Int =
        Calendar.getInstance().apply { timeInMillis = ms }.let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    /** "una toma", "dos tomas", "un medicamento". */
    private fun cantidad(n: Int, singular: String, plural: String, femenino: Boolean) =
        "${numero(n, femenino)} ${if (n == 1) singular else plural}"

    private fun numero(n: Int, femenino: Boolean): String = when (n) {
        1 -> if (femenino) "una" else "un"
        in 2..10 -> listOf("dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve", "diez")[n - 2]
        else -> n.toString()
    }

    fun enumerar(partes: List<String>, y: String = "y"): String = when (partes.size) {
        0 -> ""
        1 -> partes[0]
        else -> {
            // "y" ante "i"/"hi" se vuelve "e" ("Metformina e Ibuprofeno"); "o" ante "o"/"ho", "u".
            val siguiente = LanguageProcessor.sinTildes(partes.last())
            val conjuncion = when {
                y == "y" && (siguiente.startsWith("i") || siguiente.startsWith("hi")) && !siguiente.startsWith("hie") -> "e"
                y == "o" && (siguiente.startsWith("o") || siguiente.startsWith("ho")) -> "u"
                else -> y
            }
            partes.dropLast(1).joinToString(", ") + " $conjuncion " + partes.last()
        }
    }
}
