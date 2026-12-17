package com.example.unsuspiro.asistente

import com.example.unsuspiro.asistente.Intencion.*
import com.example.unsuspiro.asistente.Senal.*

enum class Confianza {
    /** Una intención clara. */
    SEGURA,
    /** Dos intenciones casi empatadas: hay que preguntar cuál. */
    DUDOSA,
    /** Nada reconocible. */
    DESCONOCIDA
}

data class Clasificacion(
    val intencion: Intencion,
    val confianza: Confianza,
    /** Con [Confianza.DUDOSA]: la otra intención posible. */
    val alternativa: Intencion? = null,
    /** Con [Intencion.NO_PERMITIDA]: por qué. */
    val rechazo: MotivoRechazo? = null,
    val puntajes: Map<Intencion, Int> = emptyMap()
)

/**
 * Decide qué quiere la persona sumando puntos por cada indicio: las [Senal] de la frase (que ya
 * agrupan sinónimos y formas coloquiales), si es una pregunta, si dice una fecha, si queda una
 * actividad ("llamar a Juan"), si dice una dosis…
 *
 * Es un sistema de reglas: entiende las formas de hablar que tiene previstas. Si dos intenciones
 * quedan casi empatadas responde [Confianza.DUDOSA] (el motor pregunta) y si nada alcanza el
 * mínimo, [Confianza.DESCONOCIDA] (el motor dice que no entendió). Nunca adivina.
 */
object IntentClassifier {

    const val MINIMO = 4
    const val MARGEN = 2

    private val INFINITIVO = Regex("^(?:[a-záéíóúñ]+(?:ar|er|ir)(?:me|te|le|lo|la|los|las|se)?)$")
    /** "¿Qué me toca mañana?": tomas programadas, no la lista de medicamentos. */
    private val TOCA = Regex("\\b(?:me toca[n]?|tengo que tomar(?:me)?|debo tomar(?:me)?)\\b")
    private val NO_SON_ACTIVIDAD = setOf("mañana", "lugar", "hogar", "mar", "par", "ayer", "mujer", "cualquier")
    private val VERBO_CAMBIO_INFINITIVO = Regex("^(?:cambiar|modificar|editar|corregir|actualizar|renombrar)$")
    private val ESPACIOS = Regex("\\s+")

    /**
     * "Editar video mañana a las 8 de la mañana": el verbo de cambio en infinitivo es la actividad
     * que se quiere recordar, no una orden sobre un recordatorio existente. Solo cuando:
     * - hay día y hora dichos;
     * - la actividad empieza por ese infinitivo y tiene algo después ("editar video");
     * - no nombra un recordatorio, cita o tarea, ni señala uno ("el de…", "ese", "edítalo");
     * - no es pregunta ni pide mover, eliminar o cambiar el texto ("que diga…").
     * Fuera de eso, "editar/cambiar" sigue siendo cambiar un recordatorio (y se pregunta cuál).
     */
    fun actividadConVerboDeCambio(f: Frase, dt: DateTimeParser.Resultado): Boolean {
        val m = dt.momento ?: return false
        if (m.diaMs == null || !m.tieneHora) return false
        if (f.esPregunta || f.tiene(RECORDATORIO) || f.tiene(MOVER) || f.tiene(ELIMINAR)) return false
        val palabras = EntityExtractor.descripcion(dt.resto, f.original)?.trim()?.split(ESPACIOS) ?: return false
        if (palabras.size < 2) return false
        if (!VERBO_CAMBIO_INFINITIVO.matches(LanguageProcessor.sinTildes(palabras[0].lowercase()))) return false
        if (EntityExtractor.nuevoTexto(dt.resto, f.original).nuevo != null) return false
        return EntityExtractor.referencia(dt.resto) == null
    }

    fun clasificar(f: Frase, dt: DateTimeParser.Resultado): Clasificacion {
        val p = mutableMapOf<Intencion, Int>()
        fun suma(i: Intencion, n: Int) { p[i] = (p[i] ?: 0) + n }

        val pregunta = f.esPregunta
        val rec = f.tiene(RECORDATORIO)
        val medNombrado = f.tiene(MEDICAMENTO) || f.tiene(FARMACO)
        // "¿Qué me toca tomar hoy?": habla de medicamentos aunque no los nombre.
        val med = medNombrado || (f.tiene(TOMAR) && !f.tiene(RECORDAR) && !f.tiene(ORDEN_CREAR) && (pregunta || f.tiene(TOMA_HECHA)))
        val momento = dt.momento != null
        val pideCrear = f.tiene(RECORDAR) || f.tiene(ORDEN_CREAR)
        val dosis = EntityExtractor.tieneDosis(f.preparado)
        val frecuencia = dt.cadaHoras != null || dt.vecesAlDia != null
        val descripcion = EntityExtractor.descripcion(dt.resto, f.original)

        // ── Conversación ──
        if (f.tiene(SI) || f.tiene(SI_DEBIL)) suma(CONFIRMAR, 10)
        if (f.tiene(NO)) suma(NEGAR, 10)
        if (f.tiene(Senal.CONTINUAR)) suma(Intencion.CONTINUAR, 10)
        if (f.tiene(Senal.AYUDA)) suma(Intencion.AYUDA, 7)

        // ── Lo que el asistente nunca hace ──
        var rechazo: MotivoRechazo? = null
        fun rechazar(m: MotivoRechazo, n: Int) {
            if ((p[NO_PERMITIDA] ?: 0) < n) { p[NO_PERMITIDA] = n; rechazo = m }
        }
        if (f.tiene(CAMBIO_TRATAMIENTO)) rechazar(MotivoRechazo.CAMBIAR_TRATAMIENTO, 12)
        if (medNombrado && !rec && !pideCrear && !f.tiene(TOMA_HECHA) && (f.tiene(MOVER) || f.tiene(CAMBIAR))) {
            rechazar(MotivoRechazo.CAMBIAR_TRATAMIENTO, 9)
        }
        if (f.tiene(DEJAR_MEDICAMENTO) && !pideCrear) rechazar(MotivoRechazo.ELIMINAR_MEDICAMENTO, 10)
        // "Elimina el acetaminofén": se propone con nombre y dosis, y se pide confirmación.
        if (f.tiene(ELIMINAR) && medNombrado && !rec) suma(Intencion.MED_ELIMINAR, 9)
        if (f.tiene(Senal.CONSEJO_MEDICO) && !pideCrear) rechazar(MotivoRechazo.CONSEJO_MEDICO, 8)

        // ── Medicamentos ──
        if (f.tiene(TOMA_HECHA)) {
            // "¿Ya me tomé la de las 8?" es una consulta del historial; sin pregunta, registrar la toma.
            if (pregunta) suma(MED_HISTORIAL, 7) else if (!dt.soloPasado) suma(MED_MARCAR_TOMADA, 9)
        }
        // ── Historial ──
        if (!pideCrear) {
            if (f.tiene(HISTORIAL)) suma(MED_HISTORIAL, 6 + (if (medNombrado) 1 else 0))
            if (f.tiene(RESUMEN)) suma(MED_HISTORIAL, if (med || f.tiene(TOMAR)) 7 else 5)
            // "¿Qué pastillas tomé ayer?", "¿se me pasó alguna dosis la semana pasada?"
            if (dt.soloPasado && (med || f.tiene(TOMAR)) && (pregunta || f.tiene(CONSULTA) || f.tiene(ATRASO))) suma(MED_HISTORIAL, 6)
        }
        if (!f.tiene(TOMA_HECHA) && !f.tiene(RECORDAR) && !pregunta) {
            if (f.tiene(INICIO_TRATAMIENTO)) suma(MED_AGREGAR, 6)
            if (f.tiene(AGREGAR) && medNombrado && !f.tiene(ORDEN_CREAR)) suma(MED_AGREGAR, 6)
            // "Agrega omega 3 cada 24 horas": con "cada N horas" (o "N veces al día") es un
            // medicamento aunque el nombre no esté en la lista de conocidos. No si habla de un
            // recordatorio, alarma o cita ("agrega una alarma cada 2 horas").
            else if (f.tiene(AGREGAR) && frecuencia && !rec && !f.tiene(ORDEN_CREAR)) suma(MED_AGREGAR, 6)
            // "Tengo que tomar ibuprofeno de 400 cada 8 horas": es un tratamiento, no un recordatorio suelto.
            if (f.tiene(OBLIGACION) && f.tiene(TOMAR) && (dosis || frecuencia)) suma(MED_AGREGAR, 5)
            if ((p[MED_AGREGAR] ?: 0) > 0) {
                if (dosis) suma(MED_AGREGAR, 2)
                if (frecuencia) suma(MED_AGREGAR, 2)
            }
        }
        if (f.tiene(LISTA_MEDS)) {
            suma(MED_LISTA, 6 + (if (pregunta) 1 else 0))
            if (f.tiene(PENDIENTE) || f.tiene(ATRASO) || f.tiene(PROXIMA)) suma(MED_LISTA, -3)
            if (dt.rango != null) suma(MED_LISTA, -2)
            // "Pon la pastilla de la presión en mis medicamentos": es agregar, no consultar.
            if (f.tiene(AGREGAR) && !pregunta && !f.tiene(CONSULTA)) suma(MED_LISTA, -4)
        }
        if (med && !pideCrear) {
            if (f.tiene(PENDIENTE)) suma(MED_PENDIENTES, 5)
            if (f.tiene(ATRASO)) suma(MED_PENDIENTES, 5)
            if (dt.rango != null && (pregunta || f.tiene(CONSULTA))) suma(MED_PENDIENTES, 3)
            if (dt.rango != null && TOCA.containsMatchIn(f.plano)) suma(MED_PENDIENTES, 3)
            // "¿Me salté alguna toma?": habla de lo que ya pasó.
            if (f.tiene(HISTORIAL) && !f.tiene(PENDIENTE)) suma(MED_PENDIENTES, -4)
            if ((p[MED_PENDIENTES] ?: 0) > 0 && pregunta) suma(MED_PENDIENTES, 1)
            // Lo pendiente nunca está en el pasado.
            if (dt.soloPasado) suma(MED_PENDIENTES, -6)
            // "¿Qué dosis omití?" es historial, aunque diga "qué dosis".
            if (f.tiene(INFO) && !f.tiene(HISTORIAL)) suma(MED_INFO, 6)
        }
        if (f.tiene(PROXIMA) && !pideCrear && (med || !rec)) suma(MED_PROXIMAS, if (med) 7 else 5)

        // ── Recordatorios: crear ──
        if (pideCrear) suma(REC_CREAR, 7)
        if (!pregunta && momento) {
            if (f.tiene(OBLIGACION) && !pideCrear) suma(REC_CREAR, 5)
            if (f.tiene(TENGO) && !f.tiene(OBLIGACION) && !pideCrear && descripcion != null) suma(REC_CREAR, 4)
            // "Comprar pan mañana": una actividad en infinitivo con fecha.
            val primera = descripcion?.substringBefore(' ')?.lowercase()
            if (!pideCrear && !f.tiene(OBLIGACION) && primera != null && primera !in NO_SON_ACTIVIDAD &&
                INFINITIVO.matches(primera)
            ) suma(REC_CREAR, 4)
        }
        // "Editar video mañana a las 8": crear, no cambiar (ver actividadConVerboDeCambio).
        val actividadDeCambio = actividadConVerboDeCambio(f, dt)
        if (actividadDeCambio) suma(REC_CREAR, 8)
        if (f.tiene(ELIMINAR) || f.tiene(MOVER)) suma(REC_CREAR, -5)

        // ── Recordatorios: consultar ──
        var consulta = 0
        // Solo es una consulta de agenda si habla de agenda, de un día o de "qué tengo" ("cuéntame un chiste" no).
        val anclaAgenda = rec || dt.rango != null || f.tiene(PENDIENTE) || f.tiene(TENGO) ||
            Regex("(?<![a-z])(?:que hay|hay algo)(?![a-z])").containsMatchIn(f.plano)
        if (f.tiene(CONSULTA)) consulta += 3
        if (pregunta) consulta += 2
        if (rec) consulta += 2
        if (dt.rango != null && (pregunta || f.tiene(CONSULTA))) consulta += 2
        if (f.tiene(PENDIENTE)) consulta += 1
        if (f.tiene(PROXIMA) && rec) consulta += 3
        if (med) consulta -= 5
        if (pideCrear) consulta -= 4
        if (f.tiene(ATRASO)) consulta -= 3
        if (f.tiene(ELIMINAR) || f.tiene(MOVER) || f.tiene(CAMBIAR)) consulta -= 4
        if (consulta > 0 && anclaAgenda) suma(REC_CONSULTAR, consulta)

        if (f.tiene(ATRASO) && !med) suma(REC_ATRASADOS, 6 + (if (rec) 1 else 0) + (if (pregunta) 1 else 0))

        // ── Recordatorios: cambiar y eliminar ──
        val textoNuevo = EntityExtractor.nuevoTexto(dt.resto, f.original).nuevo
        val corre = dt.desplazamientoMin != null
        if (f.tiene(MOVER)) suma(REC_CAMBIAR_FECHA, 6 + (if (momento || corre) 1 else 0))
        if (f.tiene(CAMBIAR) && !actividadDeCambio) {
            when {
                textoNuevo != null && !momento -> suma(REC_CAMBIAR_TEXTO, 8)
                Regex("(?<![a-z])(?:texto|nombre|lo que dice|descripcion|contenido)(?![a-z])").containsMatchIn(f.plano) && !momento ->
                    suma(REC_CAMBIAR_TEXTO, 7)
                momento || corre -> suma(REC_CAMBIAR_FECHA, 7)
                else -> {
                    // "Cambia el recordatorio": no se sabe si la fecha o el texto.
                    suma(REC_CAMBIAR_FECHA, 4)
                    suma(REC_CAMBIAR_TEXTO, 4)
                }
            }
        }
        if (f.tiene(ELIMINAR)) suma(REC_ELIMINAR, 7 + (if (rec) 1 else 0))

        // ── Decidir ──
        val orden = p.filterValues { it > 0 }.entries.sortedByDescending { it.value }
        val primera = orden.firstOrNull()
        if (primera == null || primera.value < MINIMO) return Clasificacion(DESCONOCIDA, Confianza.DESCONOCIDA, puntajes = p)
        // Lo no permitido gana siempre: ante la duda, no se toca el tratamiento.
        if (primera.key == NO_PERMITIDA || (p[NO_PERMITIDA] ?: 0) >= MINIMO + 4) {
            return Clasificacion(NO_PERMITIDA, Confianza.SEGURA, rechazo = rechazo, puntajes = p)
        }
        val segunda = orden.getOrNull(1)
        if (segunda != null && segunda.value >= MINIMO && primera.value - segunda.value < MARGEN) {
            return Clasificacion(primera.key, Confianza.DUDOSA, alternativa = segunda.key, puntajes = p)
        }
        return Clasificacion(primera.key, Confianza.SEGURA, puntajes = p)
    }
}
