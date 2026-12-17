package com.example.unsuspiro.asistente

/**
 * Lo que el asistente recuerda de la conversación en curso, para entender frases incompletas
 * ("pásalo para el viernes", "¿y después?", "sí").
 *
 * Es inmutable y vive solo en memoria: no se guarda en el teléfono (la memoria persistente es de
 * una fase posterior). Caduca a los [DURACION_MS] sin hablar, para que un "bórralo" dicho mucho
 * después no se aplique a algo de una conversación vieja.
 */
data class ConversationContext(
    /** Acción a medio armar (falta un dato) o esperando un "sí". */
    val pendiente: Pendiente? = null,
    /** Lo último nombrado: el destino de "ese", "bórralo", "cámbialo". */
    val ultimaMencion: Mencion? = null,
    /** Última consulta hecha, para "¿y después?" o "¿y mañana?". */
    val ultimaConsulta: Accion? = null,
    /** Páginas ya leídas de [ultimaConsulta]. */
    val pagina: Int = 0,
    /** Resultado de la última consulta, para "el segundo" o "el último" (lo llena la fase de acciones). */
    val ultimaLista: List<Mencion> = emptyList(),
    /** Momento de la última frase. */
    val instanteMs: Long = 0L,
    /** Operación exacta mostrada a la persona, esperando su respuesta. Solo ella puede ejecutarse con un "sí". */
    val propuesta: Propuesta? = null,
    /** Recordatorio eliminado en esta conversación, tal como estaba: para "deshazlo". */
    val eliminado: com.example.unsuspiro.RecordatorioCita? = null,
    /** Recordatorios eliminados juntos ("elimina todos") en esta conversación: para "deshazlo". */
    val eliminados: List<com.example.unsuspiro.RecordatorioCita> = emptyList()
) {
    /**
     * @param pregunta null: se espera un "sí" o un "no" para [accion].
     * @param textoOriginal con [TipoPregunta.INTENCION]: la frase que se volverá a interpretar
     *   cuando la persona diga qué quiso decir.
     */
    data class Pendiente(
        val accion: Accion?,
        val pregunta: Pregunta?,
        val textoOriginal: String? = null
    ) {
        val esperaConfirmacion: Boolean get() = pregunta == null && accion != null
    }

    fun vigente(ahoraMs: Long): Boolean = instanteMs > 0L && ahoraMs - instanteMs in 0..DURACION_MS

    /** Este contexto si sigue vigente; si caducó, uno vacío. */
    fun vigenteEn(ahoraMs: Long): ConversationContext = if (vigente(ahoraMs)) this else VACIO

    /** La fase de acciones llama a esto con los elementos reales encontrados en una consulta. */
    fun conResultados(lista: List<Mencion>): ConversationContext =
        copy(ultimaLista = lista, ultimaMencion = lista.singleOrNull() ?: ultimaMencion)

    /** La fase de acciones llama a esto cuando identifica el elemento real (con su id). */
    fun conMencion(m: Mencion?): ConversationContext = copy(ultimaMencion = m)

    companion object {
        const val DURACION_MS = 2 * 60_000L
        val VACIO = ConversationContext()
    }
}
