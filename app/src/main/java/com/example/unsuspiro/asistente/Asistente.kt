package com.example.unsuspiro.asistente

import com.example.unsuspiro.RecordatorioCita
import com.example.unsuspiro.asistente.ConversationContext.Pendiente
import java.util.Calendar

/**
 * Punto de entrada del asistente.
 *
 * Une el motor de comprensión, las consultas sobre los datos reales, las acciones y la
 * redacción de la respuesta.
 *
 * Acciones (fase 3), siempre en tres pasos:
 * 1. Lo entendido se convierte en una [Operacion] exacta contra los datos reales
 *    ([AccionesAsistente]); si falta algo o hay dudas, se pregunta y no se propone nada.
 * 2. Se muestra el resumen y se espera la confirmación. Solo esa operación queda pendiente.
 * 3. Con el "sí", se vuelve a leer todo y se vuelve a planear: si el elemento cambió o ya no
 *    existe, no se hace nada. Si coincide, se ejecuta una sola vez con el [Ejecutor].
 *
 * Sin [ejecutor] (como en la fase 2), lo que cambiaría datos se reconoce pero no se hace.
 */
class Asistente(private val fuente: FuenteDatos, private val ejecutor: Ejecutor? = null) {

    data class Turno(
        /** Texto para mostrar y leer. */
        val texto: String,
        /** Lo que entendió el motor (null en los pasos propios de una propuesta, como "deshazlo"). */
        val comprension: Comprension?,
        /** Resultado de la consulta, si la hubo. */
        val resultado: ResultadoConsulta?,
        /** Contexto para la siguiente frase. */
        val contexto: ConversationContext,
        /** La operación que se ejecutó en este turno, si se ejecutó alguna. */
        val ejecutada: Operacion? = null
    )

    fun responder(frase: String, ahoraMs: Long, contexto: ConversationContext = ConversationContext.VACIO): Turno {
        val ctx = contexto.vigenteEn(ahoraMs)
        val ej = ejecutor
        if (ej != null) {
            val prop = ctx.propuesta
            if (prop != null && propia(prop)) responderPropia(frase, ahoraMs, ctx, prop, ej)?.let { return it }
            elegirTomaPorOrden(frase, ahoraMs, ctx, ej)?.let { return it }
            responderCual(frase, ahoraMs, ctx)?.let { return it }
            elegirMedicamento(frase, ahoraMs, ctx, ej)?.let { return it }
            if (DESHACER.containsMatchIn(LanguageProcessor.procesar(frase).plano)) {
                if (ctx.eliminados.isNotEmpty()) return deshacerVarios(ctx.eliminados, ahoraMs, ctx)
                val borrado = ctx.eliminado
                    // "Deshazlo" sin nada eliminado en esta conversación: no se interpreta como otra orden.
                    ?: return Turno(VoiceResponse.NADA_QUE_DESHACER, null, null, ctx.copy(pendiente = null, propuesta = null, instanteMs = ahoraMs))
                return deshacer(borrado, ahoraMs, ctx)
            }
        }
        return conMotor(frase, ahoraMs, ctx, ej)
    }

    private fun conMotor(frase: String, ahoraMs: Long, ctx: ConversationContext, ej: Ejecutor?): Turno {
        // Una propuesta que el motor no conoce (pasos propios) se descarta si la frase habla de otra cosa.
        val base = if (ctx.propuesta?.let(::propia) == true) ctx.copy(propuesta = null, pendiente = null) else ctx
        val previa = base.propuesta
        val r = AssistantEngine.procesar(frase, ahoraMs, base)
        val nctx = r.contexto.copy(propuesta = null)
        return when (val c = r.comprension) {
            is Comprension.Ejecutar -> when {
                !ConsultasAsistente.modifica(c.accion) -> consultar(c.accion, c, ahoraMs, nctx)
                ej == null -> noDisponible(c.accion, c, nctx)
                // "¿Qué quieres que te recuerde?" → "sí" / "vale": eso no es el texto de un recordatorio.
                soloRespuesta(c.accion) && base.pendiente?.pregunta != null -> repreguntar(base, c, ahoraMs)
                // Un "sí" solo ejecuta la operación que se mostró, y nada más.
                c.confirmada && previa != null && previa.accion == c.accion -> confirmado(previa, c, ahoraMs, nctx, ej)
                // Nunca se ejecuta sin una propuesta mostrada: primero se propone.
                else -> proponer(c.accion, c, ahoraMs, nctx.copy(ultimaMencion = base.ultimaMencion), ej)
            }
            is Comprension.Confirmar -> when {
                ej == null -> noDisponible(c.accion, c, nctx)
                // Se repite la misma pregunta (p. ej. "vale" no basta para borrar): sigue la misma propuesta.
                previa != null && previa.accion == c.accion -> Turno(VoiceResponse.propuesta(previa.operacion, ahoraMs), c, null, nctx.copy(propuesta = previa))
                else -> proponer(c.accion, c, ahoraMs, nctx, ej)
            }
            is Comprension.Preguntar -> {
                val b = c.borrador
                if (ej == null && b != null && ConsultasAsistente.modifica(b)) noDisponible(b, c, nctx)
                else Turno(VoiceResponse.pregunta(c.pregunta, b), c, null, nctx)
            }
            is Comprension.Rechazar -> Turno(VoiceResponse.rechazo(c.motivo), c, null, nctx)
            Comprension.Cancelada -> Turno(if (previa != null) VoiceResponse.SIN_CAMBIOS else VoiceResponse.CANCELADO, c, null, nctx)
            Comprension.Ayuda -> Turno(VoiceResponse.AYUDA, c, null, nctx)
            Comprension.NoEntendida -> Turno(VoiceResponse.NO_ENTENDI, c, null, nctx)
        }
    }

    // ── Consultas (fase 2) ───────────────────────────────────────────────────────────────────

    private fun consultar(a: Accion, c: Comprension, ahoraMs: Long, ctx: ConversationContext): Turno {
        val datos = fuente.leer(ahoraMs) ?: return sinDatos(c, ctx)
        val res = ConsultasAsistente.ejecutar(a, datos)
        val texto = VoiceResponse.resultado(res, ahoraMs)
        val nuevo = when (res) {
            // "¿Cuál de ellos?": la respuesta ("el de 100") completa la misma consulta.
            is ResultadoConsulta.VariosMedicamentos -> {
                val sinNombre = when (a) {
                    is Accion.InfoMedicamento -> a.copy(nombre = null)
                    is Accion.ProximasTomas -> a.copy(nombre = null)
                    is Accion.ConsultarHistorial -> a.copy(nombre = null)
                    else -> null
                }
                if (sinNombre != null) ctx.copy(pendiente = Pendiente(sinNombre, Pregunta(TipoPregunta.CUAL_MEDICAMENTO))) else ctx
            }
            else -> {
                val m = ConsultasAsistente.menciones(res)
                if (m.isEmpty()) ctx else ctx.conResultados(m)
            }
        }
        return Turno(texto, c, res, nuevo)
    }

    private fun sinDatos(c: Comprension?, ctx: ConversationContext) = Turno(
        VoiceResponse.resultado(ResultadoConsulta.DatosNoDisponibles, 0L), c, ResultadoConsulta.DatosNoDisponibles,
        ctx.copy(pendiente = null, propuesta = null)
    )

    private fun noDisponible(a: Accion, c: Comprension, ctx: ConversationContext): Turno {
        val res = ResultadoConsulta.NoDisponibleTodavia(a)
        // Se olvida la acción a medio armar: un "sí" después no debe hacer nada.
        return Turno(VoiceResponse.resultado(res, 0L), c, res, ctx.copy(pendiente = null))
    }

    // ── Acciones (fase 3) ────────────────────────────────────────────────────────────────────

    /**
     * Crear un recordatorio pedido de forma clara ("recuérdame…", "ponme un recordatorio…") se
     * hace sin pedir "sí": solo se pregunta lo que falte (día, hora, cita o personal). Si la
     * frase no deja claro que es un pedido ("comprar pan mañana a las 7"), se pregunta antes.
     * Medicamentos, tomas, cambios y eliminaciones siguen pidiendo confirmación.
     */
    private fun directo(a: Accion): Boolean = a is Accion.CrearRecordatorio && a.explicita && !soloRespuesta(a)

    /** El texto del recordatorio es solo una respuesta ("sí", "vale", "ok"…), no algo que recordar. */
    private fun soloRespuesta(a: Accion): Boolean {
        val d = (a as? Accion.CrearRecordatorio)?.descripcion ?: return false
        return SOLO_RESPUESTA.matches(LanguageProcessor.sinTildes(d).lowercase().replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim())
    }

    /** Se vuelve a hacer la misma pregunta, con el mismo contexto: no se crea nada. */
    private fun repreguntar(base: ConversationContext, c: Comprension, ahoraMs: Long): Turno {
        val p = base.pendiente!!
        return Turno(VoiceResponse.pregunta(p.pregunta!!, p.accion), c, null, base.copy(instanteMs = ahoraMs))
    }

    /** Etapas que responde el asistente (no el motor): tipo de recordatorio, segunda confirmación y "deshazlo". */
    private fun propia(p: Propuesta) = p.etapa != Etapa.CONFIRMAR || p.accion == null

    /** Paso 1: la operación exacta y su resumen, o por qué no se puede. */
    private fun proponer(a: Accion, c: Comprension, ahoraMs: Long, ctx: ConversationContext, ej: Ejecutor): Turno {
        val d = fuente.leer(ahoraMs) ?: return sinDatos(c, ctx)
        val sinPendiente = ctx.copy(pendiente = null)
        return when (val p = AccionesAsistente.planear(a, d, ej.premiumActivo())) {
            is Plan.Listo -> {
                val op = p.operacion
                if (op is Operacion.CrearRecordatorio && op.general == null) {
                    Turno(VoiceResponse.preguntaTipo(op), c, null, sinPendiente.copy(propuesta = Propuesta(a, op, Etapa.TIPO_RECORDATORIO)))
                } else if (op is Operacion.CrearRecordatorio && directo(a)) {
                    // Pedido claro de crear un recordatorio: se crea de una, sin pedir "sí".
                    ejecutar(op, c, ahoraMs, sinPendiente.copy(propuesta = null, instanteMs = ahoraMs), ej)
                } else {
                    Turno(VoiceResponse.propuesta(op, ahoraMs), c, null, ctx.copy(pendiente = Pendiente(a, null), propuesta = Propuesta(a, op)))
                }
            }
            is Plan.NoSePuede -> Turno(VoiceResponse.problema(p.problema, ahoraMs), c, null, sinPendiente)
            is Plan.ElegirRecordatorio -> Turno(
                VoiceResponse.elegirRecordatorio(p.opciones, ahoraMs), c, null,
                ctx.copy(
                    pendiente = Pendiente(sinObjetivo(a), Pregunta(TipoPregunta.CUAL_RECORDATORIO)),
                    ultimaLista = p.opciones.map(AccionesAsistente::mencion)
                )
            )
            is Plan.ElegirMedicamento -> Turno(
                VoiceResponse.elegirMedicamento(p.opciones), c, null,
                ctx.copy(
                    pendiente = Pendiente(Accion.EliminarMedicamento(null), Pregunta(TipoPregunta.CUAL_MEDICAMENTO)),
                    ultimaLista = p.opciones.map { Mencion(TipoElemento.MEDICAMENTO, "${it.nombre} ${it.dosis}".trim(), it.id) }
                )
            )
            is Plan.ElegirToma -> Turno(
                VoiceResponse.elegirToma(p.opciones, ahoraMs), c, null,
                ctx.copy(
                    pendiente = Pendiente(Accion.MarcarTomada(null, (a as? Accion.MarcarTomada)?.momento), Pregunta(TipoPregunta.CUAL_MEDICAMENTO)),
                    ultimaLista = p.opciones.map { Mencion(TipoElemento.MEDICAMENTO, it.nombre, it.medId, it.instanteMs) }
                )
            )
            is Plan.NuevaFecha -> Turno(
                VoiceResponse.FECHA_YA_PASO, c, null,
                ctx.copy(pendiente = Pendiente(p.accion, Pregunta(TipoPregunta.NUEVA_FECHA)))
            )
        }
    }

    private fun sinObjetivo(a: Accion): Accion = when (a) {
        is Accion.Eliminar -> a.copy(objetivo = null)
        is Accion.CambiarFecha -> a.copy(objetivo = null)
        is Accion.CambiarTexto -> a.copy(objetivo = null)
        else -> a
    }

    /**
     * Paso 3: llegó el "sí". Se vuelve a leer y a planear con los datos de ahora; solo si la
     * operación es la misma que se mostró, se ejecuta.
     */
    private fun confirmado(prop: Propuesta, c: Comprension?, ahoraMs: Long, ctx: ConversationContext, ej: Ejecutor): Turno {
        val limpio = ctx.copy(pendiente = null, propuesta = null, instanteMs = ahoraMs)
        val d = fuente.leer(ahoraMs) ?: return sinDatos(c, limpio)
        val op = prop.operacion
        val actual = prop.accion?.let { AccionesAsistente.planear(it, d, ej.premiumActivo()) }
            ?: when (op) {
                is Operacion.RestaurarRecordatorio -> AccionesAsistente.restaurar(op.recordatorio, d)
                is Operacion.RestaurarRecordatorios -> AccionesAsistente.restaurarVarios(op.recordatorios, d)
                else -> return Turno(VoiceResponse.CAMBIO_ALGO, c, null, limpio)
            }
        if (actual !is Plan.Listo || !coincide(actual.operacion, op)) {
            val texto = if (actual is Plan.NoSePuede) VoiceResponse.problema(actual.problema, ahoraMs) else VoiceResponse.CAMBIO_ALGO
            return Turno(texto, c, null, limpio)
        }
        // Mismo nombre con otra dosis: un segundo "sí", con la advertencia.
        if (op is Operacion.AgregarMedicamento && op.parecido != null && prop.etapa == Etapa.CONFIRMAR) {
            return Turno(VoiceResponse.segundaConfirmacion(op), c, null, limpio.copy(propuesta = prop.copy(etapa = Etapa.CONFIRMAR_OTRA_VEZ)))
        }
        return ejecutar(op, c, ahoraMs, limpio, ej)
    }

    /** Lo planeado otra vez es lo mismo que se mostró (el tipo de recordatorio lo eligió la persona). */
    private fun coincide(nueva: Operacion, mostrada: Operacion): Boolean = when {
        nueva is Operacion.CrearRecordatorio && mostrada is Operacion.CrearRecordatorio && nueva.general == null ->
            nueva.copy(general = mostrada.general) == mostrada
        // "Empezando ahora": el minuto puede cambiar entre el resumen y el "sí"; se guarda el que se mostró.
        nueva is Operacion.AgregarMedicamento && mostrada is Operacion.AgregarMedicamento && nueva.inicioAhora && mostrada.inicioAhora ->
            nueva.copy(horaInicioMin = mostrada.horaInicioMin) == mostrada
        // Los mismos recordatorios por recuperar (el aviso de los que ya pasaron no cuenta).
        nueva is Operacion.RestaurarRecordatorios && mostrada is Operacion.RestaurarRecordatorios ->
            nueva.recordatorios == mostrada.recordatorios
        // El mismo medicamento (id, nombre y dosis): marcar una toma entre medio no lo vuelve otro.
        nueva is Operacion.EliminarMedicamento && mostrada is Operacion.EliminarMedicamento ->
            nueva.medicamento.id == mostrada.medicamento.id && nueva.medicamento.nombre == mostrada.medicamento.nombre &&
                nueva.medicamento.dosis == mostrada.medicamento.dosis
        else -> nueva == mostrada
    }

    private fun ejecutar(op: Operacion, c: Comprension?, ahoraMs: Long, ctx: ConversationContext, ej: Ejecutor): Turno {
        val nuevo: ConversationContext = try {
            when (op) {
                is Operacion.CrearRecordatorio -> {
                    val r = ej.crearRecordatorio(op.motivo, op.instanteMs, op.general ?: true, ahoraMs)
                    ctx.conMencion(AccionesAsistente.mencion(r))
                }
                is Operacion.CambiarRecordatorio -> {
                    val r = ej.actualizarRecordatorio(op.antes.id, op.motivo, op.instanteMs, op.antes.general, ahoraMs)
                        ?: return Turno(VoiceResponse.FALLO, c, null, ctx)
                    ctx.conMencion(AccionesAsistente.mencion(r))
                }
                is Operacion.EliminarRecordatorio -> {
                    ej.eliminarRecordatorio(op.recordatorio.id)
                    ctx.copy(
                        ultimaMencion = null,
                        ultimaLista = ctx.ultimaLista.filterNot { it.tipo == TipoElemento.RECORDATORIO && it.id == op.recordatorio.id },
                        eliminado = op.recordatorio,
                        eliminados = emptyList()
                    )
                }
                is Operacion.RestaurarRecordatorio -> {
                    ej.restaurarRecordatorio(op.recordatorio, ahoraMs)
                    ctx.copy(eliminado = null).conMencion(AccionesAsistente.mencion(op.recordatorio))
                }
                is Operacion.EliminarRecordatorios -> {
                    val hechos = mutableListOf<RecordatorioCita>()
                    try {
                        for (r in op.recordatorios) { ej.eliminarRecordatorio(r.id); hechos += r }
                    } catch (e: Exception) {
                        // Lo que sí se eliminó se puede recuperar con "deshazlo".
                        return Turno(VoiceResponse.FALLO, c, null, ctx.copy(eliminado = null, eliminados = hechos.toList()))
                    }
                    val ids = hechos.map { it.id }.toSet()
                    ctx.copy(
                        ultimaMencion = null,
                        ultimaLista = ctx.ultimaLista.filterNot { it.tipo == TipoElemento.RECORDATORIO && it.id in ids },
                        eliminado = null,
                        eliminados = hechos.toList()
                    )
                }
                is Operacion.RestaurarRecordatorios -> {
                    for (r in op.recordatorios) ej.restaurarRecordatorio(r, ahoraMs)
                    ctx.copy(eliminados = emptyList(), ultimaMencion = null)
                }
                is Operacion.EliminarMedicamento -> {
                    ej.eliminarMedicamento(op.medicamento.id)
                    ctx.copy(
                        ultimaMencion = null,
                        ultimaLista = ctx.ultimaLista.filterNot { it.tipo == TipoElemento.MEDICAMENTO && it.id == op.medicamento.id },
                        // "Deshazlo" no recupera medicamentos: que no recupere por error un recordatorio anterior.
                        eliminado = null,
                        eliminados = emptyList()
                    )
                }
                is Operacion.AgregarMedicamento -> {
                    val m = AccionesAsistente.medicamento(op, ahoraMs)
                    ej.guardarMedicamento(m)
                    ctx.conMencion(Mencion(TipoElemento.MEDICAMENTO, m.nombre, m.id))
                }
                is Operacion.RegistrarToma -> {
                    ej.marcarTomada(op.clave)
                    ctx.conMencion(Mencion(TipoElemento.MEDICAMENTO, op.nombre, op.medId, op.instanteMs))
                }
            }
        } catch (e: Exception) {
            return Turno(VoiceResponse.FALLO, c, null, ctx)
        }
        return Turno(VoiceResponse.hecho(op, ahoraMs), c, null, nuevo, ejecutada = op)
    }

    /** Respuestas a las etapas propias. null: la frase habla de otra cosa (la propuesta se descarta). */
    private fun responderPropia(frase: String, ahoraMs: Long, ctx: ConversationContext, prop: Propuesta, ej: Ejecutor): Turno? {
        val f = LanguageProcessor.procesar(frase)
        val listo = ctx.copy(instanteMs = ahoraMs)
        if (prop.etapa == Etapa.TIPO_RECORDATORIO) {
            val op = prop.operacion as Operacion.CrearRecordatorio
            val general = when {
                PERSONAL.containsMatchIn(f.plano) -> true
                ES_CITA.containsMatchIn(f.plano) -> false
                f.tiene(Senal.NO) || f.tiene(Senal.NO_INICIO) -> return Turno(VoiceResponse.SIN_CAMBIOS, null, null, listo.copy(propuesta = null, pendiente = null))
                else -> return null
            }
            val elegida = op.copy(general = general)
            val accion = prop.accion ?: return null
            // Ya se sabe si es cita o personal: un pedido claro se crea de una.
            if (directo(accion)) return ejecutar(elegida, null, ahoraMs, listo.copy(propuesta = null, pendiente = null), ej)
            return Turno(
                VoiceResponse.propuesta(elegida, ahoraMs), Comprension.Confirmar(accion), null,
                listo.copy(pendiente = Pendiente(accion, null), propuesta = prop.copy(operacion = elegida, etapa = Etapa.CONFIRMAR))
            )
        }
        // Segunda confirmación y "deshazlo": solo un "sí" claro.
        return when {
            f.tiene(Senal.SI) -> confirmado(prop, null, ahoraMs, listo, ej)
            f.tiene(Senal.NO) || f.tiene(Senal.NO_INICIO) -> Turno(VoiceResponse.SIN_CAMBIOS, null, null, listo.copy(propuesta = null, pendiente = null))
            f.tiene(Senal.SI_DEBIL) -> Turno(
                if (prop.etapa == Etapa.CONFIRMAR_OTRA_VEZ) VoiceResponse.segundaConfirmacion(prop.operacion as Operacion.AgregarMedicamento)
                else VoiceResponse.propuesta(prop.operacion, ahoraMs),
                null, null, listo
            )
            else -> null
        }
    }

    /**
     * Respuestas a "¿cuál?" que el motor no entiende: un "sí" no elige nada (se vuelve a preguntar)
     * y una fecha ("el del viernes") elige el único de la lista que cae ese día.
     */
    private fun responderCual(frase: String, ahoraMs: Long, ctx: ConversationContext): Turno? {
        val pend = ctx.pendiente ?: return null
        val q = pend.pregunta ?: return null
        val a = pend.accion ?: return null
        if ((q.tipo != TipoPregunta.CUAL_RECORDATORIO && q.tipo != TipoPregunta.CUAL_MEDICAMENTO) || !ConsultasAsistente.modifica(a)) return null
        val f = LanguageProcessor.procesar(frase)
        if (f.tiene(Senal.SI) || f.tiene(Senal.SI_DEBIL)) {
            return Turno(VoiceResponse.NECESITO_CUAL, Comprension.Preguntar(q, a), null, ctx.copy(instanteMs = ahoraMs))
        }
        if (q.tipo != TipoPregunta.CUAL_RECORDATORIO || ctx.ultimaLista.isEmpty()) return null
        val dt = DateTimeParser.analizar(f.preparado, ahoraMs, respuesta = true)
        val dia = dt.momento?.diaMs ?: dt.rango?.takeIf { it.tipo == TipoRango.DIA }?.desdeMs ?: return null
        val minuto = dt.momento?.minuto
        val lista = ctx.ultimaLista
        val i = lista.indices.filter { idx ->
            val ms = lista[idx].instanteMs ?: return@filter false
            DateTimeParser.inicioDelDia(ms) == dia && (minuto == null || minutoDelDia(ms) == minuto)
        }.singleOrNull() ?: return null
        val orden = listOf("el primero", "el segundo", "el tercero", "el cuarto", "el quinto").getOrNull(i) ?: return null
        return conMotor(orden, ahoraMs, ctx, ejecutor)
    }

    private fun minutoDelDia(ms: Long): Int =
        Calendar.getInstance().apply { timeInMillis = ms }.let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    /** "La primera", "la segunda": elegir entre las tomas que se acaban de leer. */
    private fun elegirTomaPorOrden(frase: String, ahoraMs: Long, ctx: ConversationContext, ej: Ejecutor): Turno? {
        val pend = ctx.pendiente ?: return null
        val a = pend.accion as? Accion.MarcarTomada ?: return null
        if (pend.pregunta?.tipo != TipoPregunta.CUAL_MEDICAMENTO) return null
        val plano = LanguageProcessor.procesar(frase).plano
        val i = ORDINALES.entries.firstOrNull { Regex("(?<![a-z])${it.key}(?![a-z])").containsMatchIn(plano) }?.value ?: return null
        val lista = ctx.ultimaLista
        val m = (if (i == -1) lista.lastOrNull() else lista.getOrNull(i)) ?: return null
        val cal = Calendar.getInstance().apply { timeInMillis = m.instanteMs ?: return null }
        val elegida = a.copy(nombre = m.descripcion, momento = Momento(minuto = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)))
        val c = Comprension.Confirmar(elegida)
        return proponer(elegida, c, ahoraMs, ctx.copy(pendiente = null, instanteMs = ahoraMs), ej)
    }

    private fun deshacerVarios(l: List<RecordatorioCita>, ahoraMs: Long, ctx: ConversationContext): Turno {
        val listo = ctx.copy(pendiente = null, instanteMs = ahoraMs)
        val d = fuente.leer(ahoraMs) ?: return sinDatos(null, listo)
        return when (val p = AccionesAsistente.restaurarVarios(l, d)) {
            is Plan.Listo -> Turno(VoiceResponse.propuesta(p.operacion, ahoraMs), null, null, listo.copy(propuesta = Propuesta(null, p.operacion)))
            is Plan.NoSePuede -> Turno(VoiceResponse.problema(p.problema, ahoraMs), null, null, listo.copy(propuesta = null, eliminados = emptyList()))
            else -> Turno(VoiceResponse.NO_ENTENDI, null, null, listo)
        }
    }

    /**
     * "¿Cuál quieres eliminar?" → "el segundo" o "el losartán de 100": se elige de la lista que se
     * acaba de leer, por id. Si no queda claro cuál, null (sigue el motor, que vuelve a preguntar).
     */
    private fun elegirMedicamento(frase: String, ahoraMs: Long, ctx: ConversationContext, ej: Ejecutor): Turno? {
        val pend = ctx.pendiente ?: return null
        if (pend.accion !is Accion.EliminarMedicamento || pend.pregunta?.tipo != TipoPregunta.CUAL_MEDICAMENTO) return null
        val f = LanguageProcessor.procesar(frase)
        if (f.tiene(Senal.NO) || f.tiene(Senal.NO_INICIO)) return null
        val lista = ctx.ultimaLista.filter { it.tipo == TipoElemento.MEDICAMENTO && it.id != null }
        if (lista.isEmpty()) return null
        val porOrden = ORDINALES.entries.firstOrNull { Regex("(?<![a-z])${it.key}(?![a-z])").containsMatchIn(f.plano) }?.value
            ?.let { i -> if (i == -1) lista.lastOrNull() else lista.getOrNull(i) }
        val m = porOrden ?: (CoincidenciaNombres.buscar(f.plano, lista) { it.descripcion } as? CoincidenciaNombres.Resultado.Unico)?.elemento
            ?: return null
        val elegida = Accion.EliminarMedicamento(m.descripcion, m.id)
        return proponer(elegida, Comprension.Confirmar(elegida), ahoraMs, ctx.copy(pendiente = null, instanteMs = ahoraMs), ej)
    }

    private fun deshacer(r: RecordatorioCita, ahoraMs: Long, ctx: ConversationContext): Turno {
        val listo = ctx.copy(pendiente = null, instanteMs = ahoraMs)
        val d = fuente.leer(ahoraMs) ?: return sinDatos(null, listo)
        return when (val p = AccionesAsistente.restaurar(r, d)) {
            is Plan.Listo -> Turno(VoiceResponse.propuesta(p.operacion, ahoraMs), null, null, listo.copy(propuesta = Propuesta(null, p.operacion)))
            is Plan.NoSePuede -> Turno(VoiceResponse.problema(p.problema, ahoraMs), null, null, listo.copy(propuesta = null, eliminado = null))
            else -> Turno(VoiceResponse.NO_ENTENDI, null, null, listo)
        }
    }

    private companion object {
        val DESHACER = Regex(
            "(?<![a-z])(?:deshaz(?:lo|la)?|deshacer|deshace|recuperal[oa]|recupera(?:r)?|restaural[oa]|restaurar|" +
                "devuelvel[oa]|vuelve a poner(?:lo|la)|ponl[oa] de nuevo|no (?:lo|la) (?:borres|elimines))(?![a-z])"
        )
        val ES_CITA = Regex("(?<![a-z])(?:cita|medica|medico|de salud|del medico|con el medico|consulta medica)(?![a-z])")
        val PERSONAL = Regex("(?<![a-z])(?:personal|no es (?:una )?cita|no es medic[oa]|recordatorio normal|normal|tarea|actividad|otra cosa)(?![a-z])")
        val SOLO_RESPUESTA = Regex(
            "(?:si|no|vale|dale|ok|okay|okey|gracias|muchas gracias|claro|bueno|listo|de acuerdo|acuerdo|perfecto|exacto|correcto|" +
                "eso|ya|aja|hecho|venga|confirmo|confirmado|adelante|hazlo)(?: (?:si|claro|vale|dale|gracias|por favor|hazlo))*"
        )
        val ORDINALES = linkedMapOf(
            "primer[oa]?" to 0, "segund[oa]" to 1, "tercer[oa]?" to 2, "ultim[oa]" to -1
        )
    }
}
