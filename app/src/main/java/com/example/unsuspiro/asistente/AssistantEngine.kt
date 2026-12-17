package com.example.unsuspiro.asistente

import com.example.unsuspiro.asistente.Accion.*
import com.example.unsuspiro.asistente.ConversationContext.Pendiente

/** Lo que se entendió de una frase y el contexto con el que seguir la conversación. */
data class Respuesta(val comprension: Comprension, val contexto: ConversationContext)

/**
 * Motor de comprensión: recibe una frase (lo que entregó el reconocedor de voz) y el contexto
 * de la conversación, y devuelve qué se entendió.
 *
 * Es una función pura: no lee ni cambia medicamentos, recordatorios, alarmas ni datos. Ejecutar
 * lo entendido será trabajo de la fase de acciones.
 *
 * Reglas de seguridad:
 * - Lo que falta se pregunta; nunca se inventa una fecha, una hora, una dosis ni una frecuencia.
 * - Una hora sin "de la mañana/tarde/noche" se pregunta.
 * - Registrar una toma, agregar un medicamento, cambiar o borrar un recordatorio siempre piden
 *   un "sí" claro ("ok" o "vale" no bastan para estas acciones).
 * - "Ese", "bórralo" sin saber a cuál se refiere: se pregunta cuál.
 * - Cambiar dosis u horarios de un medicamento, dejarlo o dar consejo médico: se rechaza.
 * - Si dos intenciones son igual de probables, se pregunta cuál.
 */
object AssistantEngine {

    fun procesar(
        texto: String,
        ahoraMs: Long,
        contexto: ConversationContext = ConversationContext.VACIO
    ): Respuesta = Turno(contexto.vigenteEn(ahoraMs), ahoraMs).procesar(texto)

    private class Turno(val ctx: ConversationContext, val ahora: Long) {

        private val sinPendiente = ctx.copy(pendiente = null)

        fun procesar(texto: String): Respuesta {
            val f = LanguageProcessor.procesar(texto)
            val pend = ctx.pendiente
            if (f.plano.isBlank()) return repetirOFin(pend, Comprension.NoEntendida)
            if (pend != null) {
                responderPendiente(f, pend)?.let { return it }
                // No respondió a lo pendiente: quizá es otra petición. Si tampoco se entiende, se repite la pregunta.
                val nueva = interpretar(f, DateTimeParser.analizar(f.preparado, ahora), null)
                return if (nueva.comprension == Comprension.NoEntendida) repetir(pend) else nueva
            }
            return interpretar(f, DateTimeParser.analizar(f.preparado, ahora), null)
        }

        // ── Frases nuevas ────────────────────────────────────────────────────────────────────

        private fun interpretar(f: Frase, dt: DateTimeParser.Resultado, forzada: Intencion?): Respuesta {
            if (forzada == null) eliptica(f, dt)?.let { return it }
            val cls = IntentClassifier.clasificar(f, dt)
            val intencion = forzada ?: when (cls.confianza) {
                Confianza.SEGURA -> cls.intencion
                Confianza.DUDOSA -> return preguntar(
                    Pregunta(TipoPregunta.INTENCION, opcionesIntencion = listOfNotNull(cls.intencion, cls.alternativa)),
                    null, f.original
                )
                Confianza.DESCONOCIDA -> {
                    // Solo una fecha u hora, después de hablar de un recordatorio: ¿moverlo o crear otro?
                    if (dt.momento != null && soloFecha(dt) && ctx.ultimaMencion?.tipo == TipoElemento.RECORDATORIO) {
                        return preguntar(
                            Pregunta(TipoPregunta.INTENCION, opcionesIntencion = listOf(Intencion.REC_CAMBIAR_FECHA, Intencion.REC_CREAR)),
                            null, f.original
                        )
                    }
                    return fin(Comprension.NoEntendida)
                }
            }
            return when (intencion) {
                Intencion.NO_PERMITIDA -> fin(Comprension.Rechazar(cls.rechazo ?: MotivoRechazo.CAMBIAR_TRATAMIENTO))
                Intencion.CONFIRMAR -> fin(Comprension.NoEntendida) // "sí" sin nada que confirmar
                Intencion.NEGAR -> fin(Comprension.Cancelada)
                Intencion.AYUDA -> fin(Comprension.Ayuda)
                Intencion.DESCONOCIDA -> fin(Comprension.NoEntendida)
                Intencion.CONTINUAR -> {
                    val anterior = ctx.ultimaConsulta
                        ?: return preguntar(Pregunta(TipoPregunta.QUE_CONSULTAR), null)
                    ejecutar(ContinuarConsulta(anterior, ctx.pagina + 1), confirmada = false)
                }
                else -> avanzar(construir(intencion, f, dt, forzada != null))
            }
        }

        /** "¿Y mañana?", "¿y el viernes?" después de una consulta: la misma consulta para otro día. */
        private fun eliptica(f: Frase, dt: DateTimeParser.Resultado): Respuesta? {
            if (!soloFecha(dt) || dt.momento?.tieneHora == true) return null
            val anterior = ctx.ultimaConsulta
            // "¿Y la semana pasada?" después de consultar el historial.
            if (anterior is ConsultarHistorial) {
                val r = dt.rangoPasado ?: return null
                return ejecutar(anterior.copy(rango = r), confirmada = false)
            }
            val rango = dt.rango ?: return null
            val nueva = when (anterior) {
                is ConsultarRecordatorios -> anterior.copy(rango = rango)
                is TomasPendientes -> anterior.copy(rango = rango)
                else -> return null
            }
            if (nueva is ConsultarRecordatorios && rango.tipo == TipoRango.DIA && rango.desdeMs < DateTimeParser.inicioDelDia(ahora)) return null
            return ejecutar(nueva, confirmada = false)
        }

        private val RELLENO = setOf("y", "que", "tengo", "hay", "para", "el", "la", "los", "las", "de", "del", "entonces", "ahora", "en", "me", "toca", "pasa")

        private fun soloFecha(dt: DateTimeParser.Resultado): Boolean =
            dt.resto.split(" ").filter { it.isNotBlank() }.all { LanguageProcessor.sinTildes(it) in RELLENO }

    private val LISTADO = Regex("^(?:y )?(?:que|cuales|cuantas|cuantos)\\b")
    private val OMITIDAS = Regex("(?<![a-z])(?:omit[a-z]*|me salte|perdi|se me (?:paso|pasaron|olvido|olvidaron)|olvide|no (?:me )?(?:la |lo )?tome|deje de tomar)(?![a-z])")
        private val TOMADAS = Regex("(?<![a-z])(?:tome|tomado|tomaste|me tome)(?![a-z])")

        /** "¿Qué citas tengo?" frente a "¿qué tareas tengo?": el campo `general` de los recordatorios. */
        private fun tipoRecordatorio(f: Frase): TipoRecordatorio = when {
            Regex("(?<![a-z])(?:citas?|medic[oa]s?|doctor[a]?|dentista|odontolog[oa]|consultas?|controles|control|examen(?:es)?|vacunas?|terapias?|especialista)(?![a-z])")
                .containsMatchIn(f.plano) -> TipoRecordatorio.CITAS
            Regex("(?<![a-z])(?:tareas?|actividad(?:es)?|personales|quehaceres|cosas (?:que|por) hacer)(?![a-z])")
                .containsMatchIn(f.plano) -> TipoRecordatorio.PERSONALES
            else -> TipoRecordatorio.TODOS
        }

        private fun construir(i: Intencion, f: Frase, dt: DateTimeParser.Resultado, elegida: Boolean): Accion = when (i) {
            Intencion.REC_CREAR -> CrearRecordatorio(
                descripcion = EntityExtractor.descripcion(dt.resto, f.original),
                momento = dt.momento,
                repeticion = dt.repeticion,
                // "Editar video mañana a las 8 de la mañana" también se crea de una (pedido del usuario).
                explicita = elegida || f.tiene(Senal.RECORDAR) || f.tiene(Senal.ORDEN_CREAR) || f.tiene(Senal.OBLIGACION) ||
                    IntentClassifier.actividadConVerboDeCambio(f, dt)
            )
            Intencion.REC_CONSULTAR -> ConsultarRecordatorios(dt.rango, soloPendientes = f.tiene(Senal.PENDIENTE), tipo = tipoRecordatorio(f))
            Intencion.MED_HISTORIAL -> {
                // "¿Ya me tomé la de las 8?" verifica; "¿Qué pastillas me tomé ayer?" pide la lista.
                val verificar = f.tiene(Senal.TOMA_HECHA) && f.esPregunta && !LISTADO.containsMatchIn(f.plano)
                ConsultarHistorial(
                    nombre = EntityExtractor.nombreMedicamento(dt.resto, f.original),
                    rango = dt.rangoPasado ?: dt.rango?.takeIf { it.desdeMs <= ahora }
                        ?: if (verificar) DateTimeParser.inicioDelDia(ahora).let { Rango(it, DateTimeParser.sumarDias(it, 1), TipoRango.DIA) } else null,
                    estado = when {
                        OMITIDAS.containsMatchIn(f.plano) || f.tiene(Senal.ATRASO) -> EstadoConsultado.OMITIDAS
                        f.tiene(Senal.TOMA_HECHA) || TOMADAS.containsMatchIn(f.plano) -> EstadoConsultado.TOMADAS
                        else -> EstadoConsultado.TODAS
                    },
                    momento = dt.momento?.takeIf { it.tieneHora },
                    verificar = verificar,
                    resumen = f.tiene(Senal.RESUMEN)
                )
            }
            Intencion.REC_ATRASADOS -> ConsultarAtrasados
            Intencion.REC_CAMBIAR_FECHA -> CambiarFecha(EntityExtractor.referencia(dt.resto), dt.momento, dt.desplazamientoMin)
            Intencion.REC_CAMBIAR_TEXTO -> {
                val c = EntityExtractor.nuevoTexto(dt.resto, f.original)
                CambiarTexto(c.objetivo ?: EntityExtractor.referencia(dt.resto), c.nuevo, c.reemplaza)
            }
            Intencion.REC_ELIMINAR -> {
                val todos = TODOS.find(f.plano)
                if (todos != null) Eliminar(null, todos = true, soloCitas = todos.groupValues[1].startsWith("cita"))
                else Eliminar(EntityExtractor.referencia(dt.resto))
            }
            Intencion.MED_ELIMINAR -> EliminarMedicamento(
                if (TODOS_MEDICAMENTOS.containsMatchIn(f.plano)) null
                else EntityExtractor.nombreMedicamento(QUITAR_AL_ELIMINAR.replace(dt.resto, " ").trim(), f.original)
            )
            Intencion.MED_AGREGAR -> AgregarMedicamento(EntityExtractor.medicamento(f, dt))
            Intencion.MED_LISTA -> ConsultarMedicamentos
            Intencion.MED_INFO -> InfoMedicamento(EntityExtractor.nombreMedicamento(dt.resto, f.original))
            Intencion.MED_PROXIMAS -> ProximasTomas(EntityExtractor.nombreMedicamento(dt.resto, f.original))
            Intencion.MED_PENDIENTES -> TomasPendientes(dt.rango, soloAtrasadas = f.tiene(Senal.ATRASO))
            Intencion.MED_MARCAR_TOMADA -> MarcarTomada(EntityExtractor.nombreMedicamento(dt.resto, f.original), dt.momento)
            else -> error("Sin acción para $i")
        }

        // ── Completar una acción: preguntar lo que falta o confirmar ─────────────────────────

        private fun avanzar(a: Accion): Respuesta = when (a) {
            is CrearRecordatorio -> avanzarCrear(a)
            is CambiarFecha -> avanzarCambiarFecha(a)
            is CambiarTexto -> {
                val obj = a.objetivo ?: a.reemplaza?.takeIf { ctx.ultimaMencion == null }?.let { Referencia.Texto(it) }
                resolver(obj, a, MotivoRechazo.CAMBIAR_TRATAMIENTO) { r ->
                    val lista = a.copy(objetivo = r)
                    if (lista.nuevoTexto == null) preguntar(Pregunta(TipoPregunta.NUEVO_TEXTO), lista) else confirmar(lista)
                }
            }
            is Eliminar -> when {
                // Todos, o "elimina el recordatorio" sin nada mencionado: lo resuelve el planeador con los datos
                // reales (el único que haya, o la lista para elegir).
                a.todos -> confirmar(a)
                a.objetivo == null && ctx.ultimaMencion?.tipo != TipoElemento.RECORDATORIO -> confirmar(a)
                // "Bórralo" justo después de hablar de un medicamento: ese medicamento (con confirmación).
                a.objetivo == Referencia.Contexto && ctx.ultimaMencion?.tipo == TipoElemento.MEDICAMENTO ->
                    confirmar(EliminarMedicamento(ctx.ultimaMencion!!.descripcion, ctx.ultimaMencion!!.id))
                else -> resolver(a.objetivo, a, MotivoRechazo.ELIMINAR_MEDICAMENTO) { r -> confirmar(a.copy(objetivo = r)) }
            }
            is EliminarMedicamento -> confirmar(a)
            is AgregarMedicamento -> preguntaMedicamento(a.datos)?.let { preguntar(it, a) } ?: confirmar(a)
            is MarcarTomada -> {
                val nombre = a.nombre ?: ctx.ultimaMencion?.takeIf { it.tipo == TipoElemento.MEDICAMENTO }?.descripcion
                confirmar(a.copy(nombre = nombre))
            }
            is InfoMedicamento -> {
                val nombre = a.nombre ?: ctx.ultimaMencion?.takeIf { it.tipo == TipoElemento.MEDICAMENTO }?.descripcion
                if (nombre == null) preguntar(Pregunta(TipoPregunta.CUAL_MEDICAMENTO), a) else ejecutar(InfoMedicamento(nombre), false)
            }
            else -> ejecutar(a, confirmada = false)
        }

        private fun avanzarCrear(a: CrearRecordatorio): Respuesta {
            if (a.descripcion == null) return preguntar(Pregunta(TipoPregunta.DESCRIPCION), a)
            val m = a.momento
            if (m == null || (!m.tieneDia && !m.tieneHora)) return preguntar(Pregunta(TipoPregunta.FECHA), a)
            if (m.opcionesDia.isNotEmpty()) return preguntar(Pregunta(TipoPregunta.DIA_SEMANA, opcionesDia = m.opcionesDia), a)
            if (m.opcionesMinuto.isNotEmpty()) return preguntar(Pregunta(TipoPregunta.AM_PM, opcionesMinuto = m.opcionesMinuto), a)
            val minuto = m.minuto ?: return preguntar(Pregunta(TipoPregunta.HORA), a)
            val dia = m.diaMs ?: primerDia(a.repeticion, minuto)
                ?: return preguntar(Pregunta(TipoPregunta.FECHA), a)
            val completo = m.copy(diaMs = dia)
            if (completo.instanteMs()!! <= ahora) {
                return preguntar(Pregunta(TipoPregunta.FECHA_PASADA), a.copy(momento = completo.copy(diaMs = null)))
            }
            val lista = a.copy(momento = completo)
            return if (lista.explicita) ejecutar(lista, confirmada = false) else confirmar(lista)
        }

        /**
         * Solo se dijo la hora: hoy si todavía no pasó. Si se repite ("todos los lunes a las 8"),
         * el primer día que toque. Un recordatorio único con la hora ya pasada se pregunta (null).
         */
        private fun primerDia(rep: Repeticion?, minuto: Int): Long? {
            val hoy = DateTimeParser.inicioDelDia(ahora)
            for (n in 0..7) {
                val dia = DateTimeParser.sumarDias(hoy, n)
                if (DateTimeParser.instante(dia, minuto) <= ahora) continue
                val sirve = when (rep) {
                    null -> n == 0
                    is Repeticion.Semanal -> DateTimeParser.diaDeLaSemana(dia) in rep.dias
                    else -> true
                }
                if (sirve) return dia
                if (rep == null) return null
            }
            return null
        }

        private fun avanzarCambiarFecha(a: CambiarFecha): Respuesta =
            resolver(a.objetivo, a, MotivoRechazo.CAMBIAR_TRATAMIENTO) { r ->
                val lista = a.copy(objetivo = r)
                val m = a.momento
                when {
                    m == null && a.desplazamientoMin == null -> preguntar(Pregunta(TipoPregunta.NUEVA_FECHA), lista)
                    m == null -> confirmar(lista)
                    m.opcionesDia.isNotEmpty() -> preguntar(Pregunta(TipoPregunta.DIA_SEMANA, opcionesDia = m.opcionesDia), lista)
                    m.opcionesMinuto.isNotEmpty() -> preguntar(Pregunta(TipoPregunta.AM_PM, opcionesMinuto = m.opcionesMinuto), lista)
                    !m.tieneDia && m.minuto == null -> preguntar(Pregunta(TipoPregunta.NUEVA_FECHA), lista)
                    m.instanteMs()?.let { it <= ahora } == true ->
                        preguntar(Pregunta(TipoPregunta.FECHA_PASADA), lista.copy(momento = m.copy(diaMs = null)))
                    else -> confirmar(lista)
                }
            }

        /** Lo que falta para agregar un medicamento, en orden. Nada se completa por cuenta propia. */
        /**
         * Solo lo indispensable: el nombre y cada cuánto se toma. Lo que no se dijo toma los
         * mismos valores que el formulario (todos los días, primera toma a la hora actual) y la
         * dosis queda vacía: nada se inventa y todo se muestra en el resumen antes de guardar.
         * Si se dijo una hora sin "de la mañana/noche", se pregunta (eso sí es una duda).
         */
        private fun preguntaMedicamento(d: DatosMedicamento): Pregunta? = when {
            d.nombre == null -> Pregunta(TipoPregunta.MED_NOMBRE)
            d.frecuenciaHoras == null && d.horasFijas.isEmpty() -> Pregunta(TipoPregunta.MED_FRECUENCIA)
            d.horasFijas.isEmpty() && d.horaInicio == null && d.opcionesHoraInicio.isNotEmpty() ->
                Pregunta(TipoPregunta.AM_PM, opcionesMinuto = d.opcionesHoraInicio)
            else -> null
        }

        /**
         * A qué recordatorio se refiere. "Ese" / sin decirlo: lo último mencionado. "El segundo":
         * de la última lista. Si no se puede saber, se pregunta cuál. Si es un medicamento, se rechaza.
         */
        private fun resolver(
            ref: Referencia?,
            accion: Accion,
            siEsMedicamento: MotivoRechazo,
            seguir: (Referencia) -> Respuesta
        ): Respuesta {
            val cual = Pregunta(TipoPregunta.CUAL_RECORDATORIO)
            val resuelta: Referencia = when (ref) {
                null, Referencia.Contexto -> ctx.ultimaMencion?.let { Referencia.Elemento(it) }
                    ?: return preguntar(cual, accion)
                is Referencia.Ordinal -> {
                    val lista = ctx.ultimaLista
                    val i = if (ref.n == -1) lista.lastIndex else ref.n - 1
                    lista.getOrNull(i)?.let { Referencia.Elemento(it) } ?: return preguntar(cual, accion)
                }
                is Referencia.Texto -> {
                    val clave = LanguageProcessor.sinTildes(ref.texto)
                    val candidatos = (ctx.ultimaLista + listOfNotNull(ctx.ultimaMencion)).distinct()
                        .filter { LanguageProcessor.sinTildes(it.descripcion).contains(clave) }
                    candidatos.singleOrNull()?.let { Referencia.Elemento(it) } ?: ref
                }
                is Referencia.Elemento -> ref
            }
            if (resuelta is Referencia.Elemento && resuelta.mencion.tipo == TipoElemento.MEDICAMENTO) {
                return fin(Comprension.Rechazar(siEsMedicamento))
            }
            return seguir(resuelta)
        }

        // ── Respuestas a lo pendiente ────────────────────────────────────────────────────────

        private fun responderPendiente(f: Frase, pend: Pendiente): Respuesta? {
            if (f.tiene(Senal.NO)) return fin(Comprension.Cancelada)
            val a = pend.accion
            if (pend.esperaConfirmacion && a != null) return responderConfirmacion(f, a)
            val q = pend.pregunta ?: return null
            if (q.tipo == TipoPregunta.INTENCION) {
                val elegida = elegirIntencion(f, q.opcionesIntencion) ?: return null
                val original = LanguageProcessor.procesar(pend.textoOriginal ?: return null)
                return Turno(sinPendiente, ahora).interpretar(original, DateTimeParser.analizar(original.preparado, ahora), elegida)
            }
            if (a == null) return null
            // "No, de la noche": el "no" corrige, no cancela.
            val texto = if (f.tiene(Senal.NO_INICIO) || f.tiene(Senal.SI_INICIO)) f.preparado.substringAfter(' ') else f.preparado
            val dt = DateTimeParser.analizar(texto, ahora, respuesta = true)
            // Una petición distinta y clara (p. ej. "¿qué tengo mañana?" cuando se esperaba la descripción).
            val cls = IntentClassifier.clasificar(f, DateTimeParser.analizar(f.preparado, ahora))
            if (cls.confianza == Confianza.SEGURA && cls.intencion != a.intencion &&
                (cls.puntajes[cls.intencion] ?: 0) >= 7 && cls.intencion !in RESPUESTAS
            ) return null
            val nueva = aplicarRespuesta(a, q, f, dt) ?: return null
            if (nueva == a) return null
            return Turno(sinPendiente, ahora).avanzar(nueva)
        }

        private val RESPUESTAS = setOf(Intencion.CONFIRMAR, Intencion.NEGAR, Intencion.DESCONOCIDA)

        private fun responderConfirmacion(f: Frase, a: Accion): Respuesta? {
            if (f.tiene(Senal.SI)) return ejecutar(a, confirmada = true)
            if (f.tiene(Senal.SI_DEBIL)) {
                // "Ok" basta para crear un recordatorio; para lo demás se vuelve a preguntar.
                return if (a is CrearRecordatorio) ejecutar(a, confirmada = true) else confirmar(a)
            }
            // Corrección antes de confirmar: "mejor a las 9", "sí, pero el viernes", "no, para el lunes".
            val texto = if (f.tiene(Senal.NO_INICIO) || f.tiene(Senal.SI_INICIO)) f.preparado.substringAfter(' ') else f.preparado
            val dt = DateTimeParser.analizar(texto, ahora, respuesta = true)
            if (dt.momento != null || dt.desplazamientoMin != null) {
                val corregida = when (a) {
                    is CrearRecordatorio -> dt.momento?.let { a.copy(momento = a.momento?.con(it) ?: it) }
                    is CambiarFecha -> a.copy(
                        momento = dt.momento?.let { a.momento?.con(it) ?: it } ?: a.momento,
                        desplazamientoMin = dt.desplazamientoMin ?: a.desplazamientoMin
                    )
                    else -> null
                }
                if (corregida != null) {
                    val r = Turno(sinPendiente, ahora).avanzar(corregida)
                    // Lo corregido siempre se vuelve a confirmar, aunque al principio no hiciera falta.
                    val c = r.comprension
                    return if (c is Comprension.Ejecutar && corregida is CrearRecordatorio) confirmar(c.accion) else r
                }
            }
            if (f.tiene(Senal.NO_INICIO)) return fin(Comprension.Cancelada)
            return null
        }

        private fun aplicarRespuesta(a: Accion, q: Pregunta, f: Frase, dt: DateTimeParser.Resultado): Accion? = when (a) {
            is CrearRecordatorio -> when (q.tipo) {
                TipoPregunta.DESCRIPCION -> (EntityExtractor.descripcion(dt.resto, f.original)
                    ?: EntityExtractor.textoLibre(dt.resto, f.original))?.let { d ->
                    a.copy(descripcion = d, momento = combinar(a.momento, dt.momento), repeticion = dt.repeticion ?: a.repeticion)
                }
                TipoPregunta.AM_PM -> elegirHora(a.momento, f, dt)?.let { a.copy(momento = it) }
                TipoPregunta.DIA_SEMANA -> elegirDia(a.momento, f, dt)?.let { a.copy(momento = it) }
                TipoPregunta.FECHA, TipoPregunta.HORA, TipoPregunta.FECHA_PASADA ->
                    dt.momento?.let { a.copy(momento = combinar(a.momento, it), repeticion = dt.repeticion ?: a.repeticion) }
                else -> null
            }
            is CambiarFecha -> when (q.tipo) {
                TipoPregunta.CUAL_RECORDATORIO -> referenciaRespuesta(f, dt)?.let { a.copy(objetivo = it) }
                TipoPregunta.AM_PM -> elegirHora(a.momento, f, dt)?.let { a.copy(momento = it) }
                TipoPregunta.DIA_SEMANA -> elegirDia(a.momento, f, dt)?.let { a.copy(momento = it) }
                TipoPregunta.NUEVA_FECHA, TipoPregunta.FECHA_PASADA, TipoPregunta.HORA -> when {
                    dt.momento != null -> a.copy(momento = combinar(a.momento, dt.momento))
                    dt.desplazamientoMin != null -> a.copy(desplazamientoMin = dt.desplazamientoMin)
                    else -> null
                }
                else -> null
            }
            is CambiarTexto -> when (q.tipo) {
                TipoPregunta.CUAL_RECORDATORIO -> referenciaRespuesta(f, dt)?.let { a.copy(objetivo = it) }
                TipoPregunta.NUEVO_TEXTO -> (EntityExtractor.nuevoTexto(dt.resto, f.original).nuevo
                    ?: EntityExtractor.textoLibre(dt.resto, f.original))?.let { a.copy(nuevoTexto = it, reemplaza = null) }
                else -> null
            }
            is Eliminar -> if (q.tipo == TipoPregunta.CUAL_RECORDATORIO) referenciaRespuesta(f, dt)?.let { a.copy(objetivo = it) } else null
            // "¿Cuál quieres eliminar?" → "el losartán".
            is EliminarMedicamento -> nombreRespuesta(q, f, dt)?.let { a.copy(nombre = it, id = null) }
            is AgregarMedicamento -> a.copy(datos = a.datos.con(EntityExtractor.datosRespuesta(f, dt, a.datos, q.tipo)))
            is InfoMedicamento -> nombreRespuesta(q, f, dt)?.let { InfoMedicamento(it) }
            is ProximasTomas -> nombreRespuesta(q, f, dt)?.let { ProximasTomas(it) }
            is ConsultarHistorial -> nombreRespuesta(q, f, dt)?.let { a.copy(nombre = it) }
            // "¿Cuál tomaste?" → "la metformina".
            is MarcarTomada -> nombreRespuesta(q, f, dt)?.let { a.copy(nombre = it) }
            else -> null
        }

        private fun nombreRespuesta(q: Pregunta, f: Frase, dt: DateTimeParser.Resultado): String? =
            if (q.tipo != TipoPregunta.CUAL_MEDICAMENTO) null
            else EntityExtractor.nombreMedicamento(dt.resto, f.original) ?: EntityExtractor.textoLibre(dt.resto, f.original)

        private fun combinar(antes: Momento?, nuevo: Momento?): Momento? =
            if (nuevo == null) antes else antes?.con(nuevo) ?: nuevo

        private fun elegirHora(m: Momento?, f: Frase, dt: DateTimeParser.Resultado): Momento? {
            m ?: return null
            val minuto = EntityExtractor.amPm(f, dt, m.opcionesMinuto) ?: return null
            return m.copy(minuto = minuto, opcionesMinuto = emptyList())
        }

        private fun elegirDia(m: Momento?, f: Frase, dt: DateTimeParser.Resultado): Momento? {
            m ?: return null
            val dia = EntityExtractor.diaElegido(f, dt, m.opcionesDia) ?: return null
            return m.copy(diaMs = dia, opcionesDia = emptyList())
        }

        private fun referenciaRespuesta(f: Frase, dt: DateTimeParser.Resultado): Referencia? =
            EntityExtractor.referencia(dt.resto)
                ?: EntityExtractor.textoLibre(dt.resto, f.original)?.let { Referencia.Texto(it) }

        private val PALABRAS_INTENCION: Map<Intencion, Regex> = mapOf(
            Intencion.REC_CREAR to Regex("(?<![a-z])(?:crea|crear|nuevo|nueva|otro|otra|recuerda|recordar|agrega|anade)"),
            Intencion.REC_CAMBIAR_FECHA to Regex("(?<![a-z])(?:cambi|muev|mover|pas[ae]|fecha|hora|dia|aplaz|pospon)"),
            Intencion.REC_CAMBIAR_TEXTO to Regex("(?<![a-z])(?:texto|nombre|lo que dice|descripcion|contenido)"),
            Intencion.REC_ELIMINAR to Regex("(?<![a-z])(?:borr|elimin|quit)"),
            Intencion.REC_CONSULTAR to Regex("(?<![a-z])(?:consult|ver|saber|revisar)"),
            Intencion.MED_AGREGAR to Regex("(?<![a-z])(?:medicamento|medicina|tratamiento)")
        )

        /** Cuál de las [opciones] eligió: "la primera", "crear uno nuevo", "cambiarlo"… */
        private fun elegirIntencion(f: Frase, opciones: List<Intencion>): Intencion? {
            val t = f.plano
            if (Regex("(?<![a-z])(?:primer[oa]?|lo primero|la primera|el primero)(?![a-z])").containsMatchIn(t)) return opciones.firstOrNull()
            if (Regex("(?<![a-z])(?:segund[oa]|lo segundo|lo otro|la otra|el otro)(?![a-z])").containsMatchIn(t)) return opciones.getOrNull(1)
            // "Texto" y "nombre" antes que "cambiar": "cambia el texto" es cambiar el texto.
            val orden = opciones.sortedByDescending { it == Intencion.REC_CAMBIAR_TEXTO }
            orden.firstOrNull { PALABRAS_INTENCION[it]?.containsMatchIn(t) == true }?.let { return it }
            val cls = IntentClassifier.clasificar(f, DateTimeParser.analizar(f.preparado, ahora))
            return cls.intencion.takeIf { it in opciones }
        }

        // ── Resultados ───────────────────────────────────────────────────────────────────────

        private fun fin(c: Comprension) = Respuesta(c, sinPendiente.copy(instanteMs = ahora))

        private fun preguntar(p: Pregunta, borrador: Accion?, textoOriginal: String? = null) =
            Respuesta(Comprension.Preguntar(p, borrador), ctx.copy(pendiente = Pendiente(borrador, p, textoOriginal), instanteMs = ahora))

        private fun confirmar(a: Accion) =
            Respuesta(Comprension.Confirmar(a), ctx.copy(pendiente = Pendiente(a, null), instanteMs = ahora))

        /** Vuelve a hacer la pregunta pendiente (la respuesta no sirvió). */
        private fun repetir(p: Pendiente): Respuesta {
            val c = if (p.esperaConfirmacion) Comprension.Confirmar(p.accion!!) else Comprension.Preguntar(p.pregunta!!, p.accion)
            return Respuesta(c, ctx.copy(instanteMs = ahora))
        }

        private fun repetirOFin(p: Pendiente?, c: Comprension) = if (p != null) repetir(p) else fin(c)

        private fun ejecutar(a: Accion, confirmada: Boolean): Respuesta {
            var nuevo = sinPendiente.copy(instanteMs = ahora)
            when (a) {
                is CrearRecordatorio -> nuevo = nuevo.copy(
                    ultimaMencion = Mencion(TipoElemento.RECORDATORIO, a.descripcion.orEmpty(), instanteMs = a.momento?.instanteMs())
                )
                is ConsultarRecordatorios, ConsultarAtrasados, ConsultarMedicamentos, is ProximasTomas, is TomasPendientes, is ConsultarHistorial ->
                    nuevo = nuevo.copy(ultimaConsulta = a, pagina = 0, ultimaLista = emptyList())
                is ContinuarConsulta -> nuevo = nuevo.copy(pagina = a.pagina)
                is CambiarFecha -> (a.objetivo as? Referencia.Elemento)?.let { e ->
                    val inst = a.momento?.instanteMs() ?: e.mencion.instanteMs
                    nuevo = nuevo.copy(ultimaMencion = e.mencion.copy(instanteMs = inst))
                }
                is CambiarTexto -> (a.objetivo as? Referencia.Elemento)?.let { e ->
                    val texto = a.nuevoTexto?.let { n ->
                        a.reemplaza?.let { e.mencion.descripcion.replace(it, n, ignoreCase = true) } ?: n
                    } ?: e.mencion.descripcion
                    nuevo = nuevo.copy(ultimaMencion = e.mencion.copy(descripcion = texto))
                }
                is Eliminar, is EliminarMedicamento -> nuevo = nuevo.copy(ultimaMencion = null)
                is MarcarTomada -> a.nombre?.let { nuevo = nuevo.copy(ultimaMencion = Mencion(TipoElemento.MEDICAMENTO, it)) }
                is InfoMedicamento -> a.nombre?.let { nuevo = nuevo.copy(ultimaMencion = Mencion(TipoElemento.MEDICAMENTO, it)) }
                is AgregarMedicamento -> a.datos.nombre?.let { nuevo = nuevo.copy(ultimaMencion = Mencion(TipoElemento.MEDICAMENTO, it)) }
            }
            return Respuesta(Comprension.Ejecutar(a, confirmada), nuevo)
        }
    }
}

/** "Todos los recordatorios", "todas mis citas": el grupo 1 dice de qué. */
private val TODOS = Regex(
    "(?<![a-z])tod[oa]s (?:l[oa]s |mis |tus )?(?:demas |otr[oa]s )?(recordatorios|citas|avisos|actividades|tareas|pendientes|alarmas)(?![a-z])"
)

/** "Elimina … de mis medicamentos": el verbo y "de mis medicamentos" no son parte del nombre. */
private val QUITAR_AL_ELIMINAR = Regex(
    "(?<![a-záéíóú])(?:b[oó]rr|elim[ií]n|qu[ií]t|s[aá]c)[a-záéíóú]*|" +
        "(?<![a-záéíóú])(?:quiero|quisiera|necesito|puedes|podr[ií]as|por favor|ay[uú]dame a|hay que|vamos a)(?![a-záéíóú])|(?<![a-z])(?:de|en) (?:la lista de )?(?:mis|tus|los|las) (?:medicamentos|medicinas|pastillas|remedios)(?![a-z])",
    RegexOption.IGNORE_CASE
)

/** "Todos mis medicamentos": no hay un nombre; se pregunta cuál (nunca se borran todos de una vez). */
private val TODOS_MEDICAMENTOS = Regex("(?<![a-z])tod[oa]s (?:l[oa]s |mis |tus )?(?:medicamentos|medicinas|pastillas|remedios)(?![a-z])")
