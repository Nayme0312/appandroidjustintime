package com.example.unsuspiro

/** Para quién es el tratamiento. Cambia las opciones de dosis del formulario. */
enum class Paciente {
    ADULTO,
    /** Niño o bebé: dosis en gotas, ml, cucharaditas o personalizada. */
    NINO;

    /** Valor que se guarda en el JSON de DataStore. */
    val clave: String get() = name.lowercase()

    companion object {
        /** Medicinas guardadas antes de existir este campo (o con un valor raro) → adulto. */
        fun desdeClave(clave: String?): Paciente = entries.firstOrNull { it.clave == clave } ?: ADULTO
    }
}

/**
 * Dosis para niños y bebés: una cantidad + una unidad ("5 gotas", "2,5 ml", "1 cucharadita").
 *
 * La dosis se sigue guardando como texto (igual que "1 pastilla"), así el Dashboard, las
 * alarmas, la voz, el historial y el PDF/Excel la muestran sin ningún cambio.
 * Funciones puras: se prueban en DosisPediatricaTest.
 */
object DosisPediatrica {

    enum class Unidad { GOTAS, ML, CUCHARADITAS, PERSONALIZADA }

    /** Cantidad válida: "5", "2,5", "2.5", "0.75" o una fracción simple "1/2". */
    private val CANTIDAD = Regex("""^(\d{1,3}([.,]\d{1,2})?|\d{1,2}/\d{1,2})$""")

    fun cantidadValida(cantidad: String): Boolean {
        val c = cantidad.trim()
        if (!CANTIDAD.matches(c)) return false
        // "0", "0,0" o "0/3" no son una dosis; "1/0" tampoco.
        if (c.contains('/')) {
            val (a, b) = c.split('/').map { it.toInt() }
            return a > 0 && b > 0
        }
        return c.replace(',', '.').toDouble() > 0
    }

    /** Lo que se puede escribir en el campo de cantidad: dígitos, una coma/punto o "/". */
    fun limpiarCantidad(texto: String): String =
        texto.filter { it.isDigit() || it == ',' || it == '.' || it == '/' }.take(6)

    private fun esUno(cantidad: String) = cantidad.trim().let { it == "1" || it == "1,0" || it == "1.0" }

    /**
     * "5 gotas", "1 gota", "2,5 ml", "1 cucharadita" (inglés: "5 drops", "1 teaspoon";
     * portugués: "5 gotas", "1 colher de chá", "2 colheres de chá").
     * null si la cantidad no es válida o la unidad es [Unidad.PERSONALIZADA] (texto libre).
     */
    fun componer(cantidad: String, unidad: Unidad, ingles: Boolean = false): String? =
        componer(cantidad, unidad, Lengua.de(ingles))

    fun componer(cantidad: String, unidad: Unidad, lengua: Lengua): String? {
        val c = cantidad.trim()
        if (!cantidadValida(c) || unidad == Unidad.PERSONALIZADA) return null
        val uno = esUno(c)
        val palabra = when (unidad) {
            Unidad.GOTAS -> when (lengua) {
                Lengua.EN -> if (uno) "drop" else "drops"
                Lengua.ES, Lengua.PT -> if (uno) "gota" else "gotas"
            }
            Unidad.ML -> "ml"
            Unidad.CUCHARADITAS -> when (lengua) {
                Lengua.EN -> if (uno) "teaspoon" else "teaspoons"
                Lengua.ES -> if (uno) "cucharadita" else "cucharaditas"
                Lengua.PT -> if (uno) "colher de chá" else "colheres de chá"
            }
            Unidad.PERSONALIZADA -> return null
        }
        return "$c $palabra"
    }

    private val UNIDADES_TEXTO = mapOf(
        "gota" to Unidad.GOTAS, "gotas" to Unidad.GOTAS, "drop" to Unidad.GOTAS, "drops" to Unidad.GOTAS,
        "ml" to Unidad.ML, "mililitro" to Unidad.ML, "mililitros" to Unidad.ML, "cc" to Unidad.ML,
        "milliliter" to Unidad.ML, "milliliters" to Unidad.ML,
        "cucharadita" to Unidad.CUCHARADITAS, "cucharaditas" to Unidad.CUCHARADITAS,
        "cdta" to Unidad.CUCHARADITAS, "cdtas" to Unidad.CUCHARADITAS,
        "teaspoon" to Unidad.CUCHARADITAS, "teaspoons" to Unidad.CUCHARADITAS, "tsp" to Unidad.CUCHARADITAS,
        // Portugués: la unidad tiene tres palabras ("colher de chá").
        "colher de chá" to Unidad.CUCHARADITAS, "colheres de chá" to Unidad.CUCHARADITAS
    )

    /**
     * Lo contrario de [componer], para abrir el formulario al editar: "5 gotas" → ("5", GOTAS),
     * "2 colheres de chá" → ("2", CUCHARADITAS).
     * Si no es una cantidad + unidad conocida, null (se abre en Personalizada con el texto).
     */
    fun separar(dosis: String): Pair<String, Unidad>? {
        val partes = dosis.trim().split(Regex("""\s+"""))
        if (partes.size < 2) return null
        val cantidad = partes.first()
        if (!cantidadValida(cantidad)) return null
        val u = UNIDADES_TEXTO[partes.drop(1).joinToString(" ").lowercase()] ?: return null
        return cantidad to u
    }
}
