package com.example.unsuspiro

import kotlin.math.roundToInt

/**
 * Los tres planes Premium. Cómo se configuran en Google Play Console:
 *
 * - [MENSUAL] y [ANUAL]: UNA suscripción ([Planes.ID_SUSCRIPCION]) con dos planes base,
 *   uno que se renueva cada mes (P1M) y otro cada año (P1Y). La app reconoce cada plan
 *   base por su periodo, no por su id, así que el id del plan base puede ser cualquiera.
 * - [VITALICIO]: un producto integrado de compra única ([Planes.ID_VITALICIO]) que NUNCA se
 *   consume: Google Play lo devuelve en cada consulta de compras, para siempre.
 * - [MENSUAL_UNICO] y [ANUAL_UNICO]: productos integrados de compra única
 *   ([Planes.ID_MENSUAL_UNICO], [Planes.ID_ANUAL_UNICO]) que dan Premium por 30 y 365 días
 *   desde la compra (purchaseTime), sin renovarse solos. Al vencer se consumen para poder
 *   comprarlos otra vez. Sirven para medios de pago que Google Play solo ofrece en compras
 *   únicas.
 */
enum class Plan { MENSUAL, ANUAL, VITALICIO, MENSUAL_UNICO, ANUAL_UNICO }

/** Precio que muestra la pantalla: el de Google Play si ya respondió, si no el de respaldo. */
data class PrecioPlan(
    /** Texto listo para mostrar ("$48.000" o lo que formatee Google Play). */
    val texto: String,
    /** Precio en micros (1 peso = 1.000.000 micros), para calcular el ahorro. */
    val micros: Long,
    val moneda: String,
    /**
     * Precio desde el segundo cobro cuando el primero es de oferta. null = siempre cuesta
     * lo mismo (el Mensual siempre: no tiene oferta de primer mes).
     */
    val despues: PrecioPlan? = null
)

/** Funciones puras de los planes: se prueban en PlanesTest. */
object Planes {

    /** Suscripción (mensual + anual). Se conserva el id ya creado en Play Console. */
    const val ID_SUSCRIPCION = "suscripcion_mensual_5k"

    /** Compra única "de por vida". Debe crearse en Play Console con este id exacto. */
    const val ID_VITALICIO = "acceso_de_por_vida"

    /** Compra única que da Premium por [DIAS_MENSUAL_UNICO] días. Crear en Play Console con este id. */
    const val ID_MENSUAL_UNICO = "plan_mensual_unico"

    /** Compra única que da Premium por [DIAS_ANUAL_UNICO] días. Crear en Play Console con este id. */
    const val ID_ANUAL_UNICO = "plan_anual_unico"

    const val DIAS_MENSUAL_UNICO = 30
    const val DIAS_ANUAL_UNICO = 365
    private const val DIA_MS = 24L * 60 * 60 * 1000

    /** Compras únicas con plazo (se consultan como INAPP, aparte del de por vida). */
    val IDS_UNICOS_CON_PLAZO = listOf(ID_MENSUAL_UNICO, ID_ANUAL_UNICO)

    /** Periodos ISO 8601 que usa Google Play en los planes base. */
    const val PERIODO_MES = "P1M"
    const val PERIODO_ANIO = "P1Y"

    /** Precios de respaldo en pesos colombianos (mientras Google Play responde, o sin Play). */
    const val COP_MENSUAL = 2_500L
    const val COP_ANUAL = 23_000L
    const val COP_VITALICIO = 85_000L
    /** Pago único por 30 y por 365 días: mismos valores de respaldo que el mensual y el anual. */
    const val COP_MENSUAL_UNICO = COP_MENSUAL
    const val COP_ANUAL_UNICO = COP_ANUAL

    /** Precios de respaldo en dólares, para teléfonos configurados en Estados Unidos. */
    const val USD_MENSUAL = 1L
    const val USD_ANUAL = 8L
    const val USD_VITALICIO = 27L
    const val USD_MENSUAL_UNICO = USD_MENSUAL
    const val USD_ANUAL_UNICO = USD_ANUAL

    /** País (ISO 3166) cuyos teléfonos ven los precios en dólares. */
    const val PAIS_USD = "US"

    /** El plan que viene marcado al abrir la pantalla: el anual (un solo pago al año). */
    val PLAN_DESTACADO = Plan.ANUAL_UNICO

    /**
     * Los planes que se venden en la pantalla, en orden: Mensual y Anual como pago único con
     * plazo (INAPP) y De por vida. [Plan.MENSUAL] y [Plan.ANUAL] (la suscripción) ya no se
     * venden, pero quien la tenga la conserva: se sigue reconociendo y verificando.
     */
    val PLANES_EN_VENTA = listOf(Plan.MENSUAL_UNICO, Plan.ANUAL_UNICO, Plan.VITALICIO)

    private const val MICROS = 1_000_000L

    fun productIdDe(plan: Plan): String = when (plan) {
        Plan.MENSUAL, Plan.ANUAL -> ID_SUSCRIPCION
        Plan.VITALICIO -> ID_VITALICIO
        Plan.MENSUAL_UNICO -> ID_MENSUAL_UNICO
        Plan.ANUAL_UNICO -> ID_ANUAL_UNICO
    }

    /** Periodo del plan base de la suscripción; null = compra única (INAPP). */
    fun periodoDe(plan: Plan): String? = when (plan) {
        Plan.MENSUAL -> PERIODO_MES
        Plan.ANUAL -> PERIODO_ANIO
        Plan.VITALICIO, Plan.MENSUAL_UNICO, Plan.ANUAL_UNICO -> null
    }

    /** true si la compra da acceso Premium (suscripción o de por vida). */
    fun daPremium(productos: List<String>): Boolean =
        ID_SUSCRIPCION in productos || ID_VITALICIO in productos ||
            productos.any { it in IDS_UNICOS_CON_PLAZO }

    /** Cuánto dura el acceso de un producto, en ms; null = no vence por tiempo (suscripción o de por vida). */
    fun duracionMs(productId: String): Long? = when (productId) {
        ID_MENSUAL_UNICO -> DIAS_MENSUAL_UNICO * DIA_MS
        ID_ANUAL_UNICO -> DIAS_ANUAL_UNICO * DIA_MS
        else -> null
    }

    /**
     * ¿La compra da Premium AHORA? La suscripción y el de por vida, siempre (como hasta hoy:
     * Google Play solo devuelve suscripciones activas); los pagos únicos con plazo, solo si
     * [ahoraMs] < [compraMs] (purchaseTime) + su duración.
     */
    fun vigente(productos: List<String>, compraMs: Long, ahoraMs: Long): Boolean =
        productos.any { id ->
            when (id) {
                ID_SUSCRIPCION, ID_VITALICIO -> true
                else -> duracionMs(id)?.let { ahoraMs < compraMs + it } ?: false
            }
        }

    /**
     * true si es un pago único con plazo que ya venció (y no trae ningún producto vigente):
     * se consume para poder volver a comprarlo sin ITEM_ALREADY_OWNED. Nunca es true para la
     * suscripción ni para el de por vida.
     */
    fun vencidaParaConsumir(productos: List<String>, compraMs: Long, ahoraMs: Long): Boolean =
        productos.isNotEmpty() &&
            productos.all { it in IDS_UNICOS_CON_PLAZO } &&
            !vigente(productos, compraMs, ahoraMs)

    /** "$4.500", "$48.000": pesos con punto de miles, como se escribe en Colombia. */
    fun formatoCop(pesos: Long): String {
        val digitos = pesos.toString()
        val conPuntos = digitos.reversed().chunked(3).joinToString(".").reversed()
        return "$" + conPuntos
    }

    private fun cop(pesos: Long) = PrecioPlan(formatoCop(pesos), pesos * MICROS, "COP")

    private fun usd(dolares: Long) = PrecioPlan("$$dolares", dolares * MICROS, "USD")

    /** true si el país del teléfono (p. ej. Locale.getDefault().country) es Estados Unidos. */
    fun usaDolares(pais: String?): Boolean = pais.equals(PAIS_USD, ignoreCase = true)

    /**
     * Precios de respaldo: en USD si el teléfono está en Estados Unidos ([pais] = "US"),
     * si no en COP. El mensual es un precio fijo, sin oferta del primer mes.
     */
    fun precioRespaldo(plan: Plan, pais: String? = null): PrecioPlan =
        if (usaDolares(pais)) when (plan) {
            Plan.MENSUAL -> usd(USD_MENSUAL)
            Plan.ANUAL -> usd(USD_ANUAL)
            Plan.VITALICIO -> usd(USD_VITALICIO)
            Plan.MENSUAL_UNICO -> usd(USD_MENSUAL_UNICO)
            Plan.ANUAL_UNICO -> usd(USD_ANUAL_UNICO)
        } else when (plan) {
            Plan.MENSUAL -> cop(COP_MENSUAL)
            Plan.ANUAL -> cop(COP_ANUAL)
            Plan.VITALICIO -> cop(COP_VITALICIO)
            Plan.MENSUAL_UNICO -> cop(COP_MENSUAL_UNICO)
            Plan.ANUAL_UNICO -> cop(COP_ANUAL_UNICO)
        }

    /** Lo que se paga en cada renovación (sin la oferta del primer cobro). */
    fun precioRecurrente(precio: PrecioPlan): PrecioPlan = precio.despues ?: precio

    /** "$2.000 COP": agrega la moneda si el texto de Google Play no la trae ya. */
    fun conMoneda(precio: PrecioPlan): String =
        if (precio.texto.contains(precio.moneda)) precio.texto else "${precio.texto} ${precio.moneda}"

    /** Lo que equivale el anual por mes ("$2.400 COP"); solo en COP, si no null. */
    fun equivalenteMensual(anual: PrecioPlan): String? {
        if (anual.moneda != "COP" || anual.micros <= 0) return null
        val pesos = (anual.micros / 12.0 / MICROS).roundToInt().toLong()
        return conMoneda(PrecioPlan(formatoCop(pesos), pesos * MICROS, "COP"))
    }

    /**
     * Cuánto se ahorra con el anual frente a 12 meses del mensual, en % entero, comparando
     * precios de renovación (sin ofertas del primer cobro). null si no hay ahorro o las
     * monedas no coinciden.
     */
    fun ahorroAnualPct(mensual: PrecioPlan, anual: PrecioPlan): Int? {
        val m = precioRecurrente(mensual)
        val a = precioRecurrente(anual)
        if (m.moneda != a.moneda || m.micros <= 0) return null
        val doceMeses = m.micros * 12.0
        val pct = ((1 - a.micros / doceMeses) * 100).roundToInt()
        return pct.takeIf { it > 0 }
    }


    /** Una oferta de la suscripción, tal como la entrega Google Play (simplificada). */
    data class Oferta(
        val offerId: String?,
        /** Periodo de la última fase de precio: la que se repite (P1M, P1Y). */
        val periodo: String,
        val token: String,
        /** Precio del primer cobro si la oferta es "primer periodo a otro precio"; si no, null. */
        val inicial: PrecioPlan? = null,
        /** Precio de la fase que se repite. */
        val recurrente: PrecioPlan? = null
    )

    /**
     * La oferta a comprar para un periodo:
     * - Mensual ([PERIODO_MES]): SIEMPRE el plan base (sin offerId), al precio fijo. Aunque
     *   Play Console aún tenga una oferta de primer mes, no se usa ni se muestra.
     * - Anual: una oferta de primer cobro (con offerId e [Oferta.inicial]) si Google Play
     *   la devuelve porque la persona es elegible; si no, el plan base.
     * null si no hay ninguna para ese periodo.
     */
    fun elegirOferta(ofertas: List<Oferta>, periodo: String): Oferta? {
        val delPeriodo = ofertas.filter { it.periodo == periodo }
        val base = delPeriodo.firstOrNull { it.offerId == null }
        if (periodo == PERIODO_MES) return base
        return delPeriodo.firstOrNull { it.offerId != null && it.inicial != null } ?: base
    }

    /** Precio a mostrar para una oferta: el del primer cobro con [PrecioPlan.despues], o el normal. */
    fun precioDe(oferta: Oferta): PrecioPlan? {
        val recurrente = oferta.recurrente ?: return null
        return oferta.inicial?.copy(despues = recurrente) ?: recurrente
    }
}
