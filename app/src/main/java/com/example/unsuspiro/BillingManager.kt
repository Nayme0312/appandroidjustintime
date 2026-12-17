package com.example.unsuspiro

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.StringRes
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.consumePurchase
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** ID de la suscripción (planes base mensual y anual) registrada en Google Play Console. */
internal const val PRODUCT_ID_SUSCRIPCION = Planes.ID_SUSCRIPCION

private fun nuevoCliente(context: Context, listener: PurchasesUpdatedListener): BillingClient =
    BillingClient.newBuilder(context.applicationContext)
        .setListener(listener)
        // Billing 8: las compras pendientes se habilitan con PendingPurchasesParams.
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        // Billing 8: reconecta solo si Google Play cierra la conexión.
        .enableAutoServiceReconnection()
        .build()

/**
 * Compra que da Premium: la suscripción (mensual o anual), el plan de por vida o un pago
 * único de 30/365 días que aún no vence.
 */
private fun esCompraPremium(compra: Purchase, ahoraMs: Long = System.currentTimeMillis()) =
    Planes.daPremium(compra.products) && compra.purchaseState == Purchase.PurchaseState.PURCHASED &&
        Planes.vigente(compra.products, compra.purchaseTime, ahoraMs)

/** Pago único de 30/365 días ya pagado y vencido: se consume para poder comprarlo otra vez. */
private fun esPagoUnicoVencido(compra: Purchase, ahoraMs: Long = System.currentTimeMillis()) =
    compra.purchaseState == Purchase.PurchaseState.PURCHASED &&
        Planes.vencidaParaConsumir(compra.products, compra.purchaseTime, ahoraMs)

private fun paramsConsumo(compra: Purchase): ConsumeParams =
    ConsumeParams.newBuilder().setPurchaseToken(compra.purchaseToken).build()

private fun producto(id: String, tipo: String) =
    QueryProductDetailsParams.Product.newBuilder().setProductId(id).setProductType(tipo).build()

/**
 * Envoltura de Google Play Billing para el flujo de COMPRA (pantalla de planes).
 *
 * - Tres planes ([Plan]): la suscripción con sus planes base mensual y anual, y la compra
 *   única "de por vida" (producto integrado que no se consume).
 * - Al conectar consulta los precios reales en Google Play y los entrega con onPrecios;
 *   mientras tanto la pantalla muestra los precios de respaldo en COP.
 * - Usa applicationContext y se cierra con [cerrar].
 * - Reconoce (acknowledge) las compras: sin esto Google reembolsa la suscripción a los 3 días.
 * - Restaura compras existentes al conectar (reinstalación / nuevo inicio de sesión).
 * - El acceso "gratis" cuando Play no responde queda solo para builds de depuración.
 *
 * La verificación periódica (regla de 30 días sin conexión) está en [VerificadorSuscripcion].
 */
class BillingManager(
    context: Context,
    private val onPagoCompletado: () -> Unit,
    private val onError: (String) -> Unit,
    /** Precios de Google Play por plan (solo los que Play devolvió). */
    private val onPrecios: (Map<Plan, PrecioPlan>) -> Unit = {}
) : PurchasesUpdatedListener {

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val esDebug = ModoPruebas.activo

    private val billingClient: BillingClient = nuevoCliente(appContext, this)

    private var conectando = false
    private var cerrado = false
    private var accionPendiente: (() -> Unit)? = null

    /** Detalles de Google Play ya consultados (suscripción y de por vida). */
    private var detallesSuscripcion: ProductDetails? = null
    private var detallesVitalicio: ProductDetails? = null
    /** Pagos únicos de 30/365 días, por productId (solo los que Google Play devolvió). */
    private var detallesUnicos: Map<String, ProductDetails> = emptyMap()

    init {
        conectar()
    }

    private fun texto(@StringRes id: Int) = appContext.getString(id)

    private fun enMain(bloque: () -> Unit) {
        main.post { if (!cerrado) bloque() }
    }

    private fun conectar() {
        if (cerrado || conectando || billingClient.isReady) return
        conectando = true
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) = enMain {
                conectando = false
                val pendiente = accionPendiente
                accionPendiente = null
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    restaurarCompras()
                    consultarPrecios()
                    pendiente?.invoke()
                } else if (pendiente != null) {
                    noDisponible(texto(R.string.sus_error_conectar))
                }
            }

            override fun onBillingServiceDisconnected() = enMain {
                // enableAutoServiceReconnection() se encarga de reconectar.
                conectando = false
            }
        })
    }

    private fun noDisponible(mensaje: String) {
        if (esDebug) onPagoCompletado() // Emulador / desarrollo sin Play Store configurado
        else onError(mensaje)
    }

    /** Ofertas de la suscripción en la forma simple que entiende [Planes.elegirOferta]. */
    private fun ofertas(d: ProductDetails): List<Planes.Oferta> =
        d.subscriptionOfferDetails.orEmpty().mapNotNull { o ->
            val fases = o.pricingPhases.pricingPhaseList
            val ultima = fases.lastOrNull() ?: return@mapNotNull null
            val primera = fases.first()
            // Oferta de primer cobro: exactamente 2 fases y la primera es UN solo periodo igual
            // al de renovación (p. ej. $4.500 el primer mes y luego $2.000/mes). Así los textos
            // "primer mes" / "a partir del segundo mes" siempre son ciertos.
            val esPrimerCobro = fases.size == 2 &&
                primera.billingCycleCount == 1 &&
                primera.billingPeriod == ultima.billingPeriod
            Planes.Oferta(
                offerId = o.offerId,
                periodo = ultima.billingPeriod,
                token = o.offerToken,
                inicial = if (esPrimerCobro) precioDeFase(primera) else null,
                recurrente = precioDeFase(ultima)
            )
        }

    private fun precioDeFase(f: ProductDetails.PricingPhase) =
        PrecioPlan(f.formattedPrice, f.priceAmountMicros, f.priceCurrencyCode)

    /** Precio de la MISMA oferta que se comprará para ese periodo (ver [Planes.elegirOferta]). */
    private fun precioSuscripcion(d: ProductDetails, periodo: String): PrecioPlan? =
        Planes.elegirOferta(ofertas(d), periodo)?.let(Planes::precioDe)

    /**
     * Consulta los productos a la vez (suscripción, de por vida y pagos únicos de 30/365 días)
     * y avisa los precios encontrados. Los pagos únicos van en una consulta aparte: si aún no
     * existen en Play Console, la del de por vida no se ve afectada.
     */
    private fun consultarPrecios(alTerminar: (() -> Unit)? = null) {
        var faltan = 3
        fun listo() = enMain {
            faltan--
            if (faltan > 0) return@enMain
            val precios = buildMap {
                detallesSuscripcion?.let { d ->
                    precioSuscripcion(d, Planes.PERIODO_MES)?.let { put(Plan.MENSUAL, it) }
                    precioSuscripcion(d, Planes.PERIODO_ANIO)?.let { put(Plan.ANUAL, it) }
                }
                detallesVitalicio?.oneTimePurchaseOfferDetails?.let {
                    put(Plan.VITALICIO, PrecioPlan(it.formattedPrice, it.priceAmountMicros, it.priceCurrencyCode))
                }
                for (plan in listOf(Plan.MENSUAL_UNICO, Plan.ANUAL_UNICO)) {
                    detallesUnicos[Planes.productIdDe(plan)]?.oneTimePurchaseOfferDetails?.let {
                        put(plan, PrecioPlan(it.formattedPrice, it.priceAmountMicros, it.priceCurrencyCode))
                    }
                }
            }
            onPrecios(precios)
            alTerminar?.invoke()
        }
        val subs = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(producto(Planes.ID_SUSCRIPCION, BillingClient.ProductType.SUBS)))
            .build()
        // Billing 8: el segundo parámetro es QueryProductDetailsResult.
        billingClient.queryProductDetailsAsync(subs) { r, detalles ->
            val d = detalles.productDetailsList.firstOrNull()
            enMain { if (r.responseCode == BillingClient.BillingResponseCode.OK && d != null) detallesSuscripcion = d }
            listo()
        }
        val inapp = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(producto(Planes.ID_VITALICIO, BillingClient.ProductType.INAPP)))
            .build()
        billingClient.queryProductDetailsAsync(inapp) { r, detalles ->
            val d = detalles.productDetailsList.firstOrNull()
            enMain { if (r.responseCode == BillingClient.BillingResponseCode.OK && d != null) detallesVitalicio = d }
            listo()
        }
        val unicos = QueryProductDetailsParams.newBuilder()
            .setProductList(Planes.IDS_UNICOS_CON_PLAZO.map { producto(it, BillingClient.ProductType.INAPP) })
            .build()
        billingClient.queryProductDetailsAsync(unicos) { r, detalles ->
            val lista = detalles.productDetailsList.associateBy { it.productId }
            enMain { if (r.responseCode == BillingClient.BillingResponseCode.OK && lista.isNotEmpty()) detallesUnicos = lista }
            listo()
        }
    }

    /** Detalles de Google Play del producto que se compra con [plan] (null si aún no llegaron). */
    private fun detallesDe(plan: Plan): ProductDetails? = when (plan) {
        Plan.MENSUAL, Plan.ANUAL -> detallesSuscripcion
        Plan.VITALICIO -> detallesVitalicio
        Plan.MENSUAL_UNICO, Plan.ANUAL_UNICO -> detallesUnicos[Planes.productIdDe(plan)]
    }

    fun lanzarFlujoDePago(activity: Activity, plan: Plan) {
        if (cerrado) return
        if (!billingClient.isReady) {
            accionPendiente = { lanzarFlujoDePago(activity, plan) }
            conectar()
            return
        }
        val detalles = detallesDe(plan)
        if (detalles == null) {
            // Aún no llegaron los detalles (o fallaron): se consultan y se reintenta una vez.
            consultarPrecios {
                val ya = detallesDe(plan)
                if (ya == null) noDisponible(texto(R.string.sus_error_no_disponible))
                else lanzarCon(activity, plan, ya)
            }
            return
        }
        lanzarCon(activity, plan, detalles)
    }

    private fun lanzarCon(activity: Activity, plan: Plan, detalles: ProductDetails) {
        val params = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(detalles)
        val periodo = Planes.periodoDe(plan)
        if (periodo != null) {
            // Suscripción: la oferta de primer cobro si la persona es elegible; si no, el plan
            // base del periodo elegido (mensual P1M o anual P1Y).
            val oferta = Planes.elegirOferta(ofertas(detalles), periodo)
            if (oferta == null) {
                noDisponible(texto(R.string.sus_error_no_disponible))
                return
            }
            params.setOfferToken(oferta.token)
        } else {
            // Compra única (de por vida o pago único de 30/365 días): si Play entrega un token
            // de oferta se usa; si no, basta el producto.
            detalles.oneTimePurchaseOfferDetails?.offerToken?.let { params.setOfferToken(it) }
        }
        val flujo = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(params.build())).build()
        val r = billingClient.launchBillingFlow(activity, flujo)
        if (r.responseCode != BillingClient.BillingResponseCode.OK) {
            noDisponible(texto(R.string.sus_error_abrir_play))
        }
        // Analytics (después de lo anterior, no cambia el flujo). Metricas nunca lanza.
        val productId = Planes.productIdDe(plan)
        if (r.responseCode == BillingClient.BillingResponseCode.OK) {
            val moneda = detalles.oneTimePurchaseOfferDetails?.priceCurrencyCode
                ?: periodo?.let { Planes.elegirOferta(ofertas(detalles), it)?.recurrente?.moneda }
            if (moneda != null) Metricas.recordarMoneda(appContext, productId, moneda)
            Metricas.evento(
                appContext, Metricas.BEGIN_CHECKOUT,
                mapOf(Metricas.P_ITEM_ID to productId, Metricas.P_CURRENCY to moneda)
            )
        } else {
            Metricas.evento(
                appContext, Metricas.PURCHASE_ERROR,
                mapOf(Metricas.P_ETAPA to "abrir", Metricas.P_CODIGO to r.responseCode)
            )
        }
    }

    /** Suscripciones Y compras únicas: así se recupera también el plan de por vida. */
    private fun restaurarCompras() {
        listOf(BillingClient.ProductType.SUBS, BillingClient.ProductType.INAPP).forEach { tipo ->
            val params = QueryPurchasesParams.newBuilder().setProductType(tipo).build()
            billingClient.queryPurchasesAsync(params) { result, compras ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    enMain { compras.forEach(::procesarCompra) }
                }
            }
        }
    }

    /** [desdeFlujo]: llegó del pago recién hecho (onPurchasesUpdated), no de restaurar. Solo para Analytics. */
    private fun procesarCompra(compra: Purchase, desdeFlujo: Boolean = false) {
        // Solo cuentan nuestros productos Premium.
        if (!Planes.daPremium(compra.products)) return
        // Pago único de 30/365 días ya vencido: NO da Premium; se consume para que se pueda
        // volver a comprar. (Nunca aplica a la suscripción ni al de por vida.)
        if (esPagoUnicoVencido(compra)) {
            consumir(compra)
            return
        }
        when (compra.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> {
                // TODO: validar compra.purchaseToken en un servidor propio antes de confiar en ella.
                if (!compra.isAcknowledged) {
                    val ack = AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(compra.purchaseToken)
                        .build()
                    billingClient.acknowledgePurchase(ack) { r ->
                        enMain {
                            if (r.responseCode == BillingClient.BillingResponseCode.OK) onPagoCompletado()
                            else onError(texto(R.string.sus_error_confirmar))
                            // Analytics: purchase solo al confirmar por primera vez (las
                            // restauradas ya vienen confirmadas y no pasan por aquí).
                            if (r.responseCode == BillingClient.BillingResponseCode.OK) {
                                Metricas.compra(appContext, compra.products.firstOrNull().orEmpty(), compra.orderId, compra.purchaseToken)
                            } else {
                                Metricas.evento(
                                    appContext, Metricas.PURCHASE_ERROR,
                                    mapOf(Metricas.P_ETAPA to "confirmar", Metricas.P_CODIGO to r.responseCode)
                                )
                            }
                        }
                    }
                } else {
                    onPagoCompletado()
                }
            }
            Purchase.PurchaseState.PENDING -> {
                onError(texto(R.string.sus_pago_pendiente))
                if (desdeFlujo) {
                    Metricas.evento(
                        appContext, Metricas.PURCHASE_PENDING,
                        mapOf(Metricas.P_ITEM_ID to compra.products.firstOrNull())
                    )
                }
            }
            else -> Unit
        }
    }

    /** Consume un pago único vencido. Si falla, se reintenta en la próxima consulta de compras. */
    private fun consumir(compra: Purchase) {
        billingClient.consumeAsync(paramsConsumo(compra)) { r, _ ->
            if (r.responseCode != BillingClient.BillingResponseCode.OK) {
                Log.w("BillingManager", "No se pudo consumir el pago único vencido: ${r.responseCode} ${r.debugMessage}")
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) = enMain {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases?.forEach { procesarCompra(it, desdeFlujo = true) }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> restaurarCompras()
            BillingClient.BillingResponseCode.USER_CANCELED -> onError(texto(R.string.sus_pago_cancelado))
            else -> onError(texto(R.string.sus_error_pago))
        }
        // Analytics (aparte del manejo anterior, que no cambia). Ya tenía el plan: es una
        // restauración, nunca una compra nueva.
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> Unit
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> Metricas.evento(appContext, Metricas.PURCHASE_RESTORED)
            BillingClient.BillingResponseCode.USER_CANCELED -> Metricas.evento(appContext, Metricas.PURCHASE_CANCEL)
            else -> Metricas.evento(
                appContext, Metricas.PURCHASE_ERROR,
                mapOf(Metricas.P_ETAPA to "pago", Metricas.P_CODIGO to billingResult.responseCode)
            )
        }
    }

    /** Llamar cuando la pantalla deja de mostrarse. */
    fun cerrar() {
        cerrado = true
        accionPendiente = null
        main.removeCallbacksAndMessages(null)
        billingClient.endConnection()
    }
}

/** Resultado de consultar a Google Play si hay Premium activo (suscripción o de por vida). */
sealed interface ResultadoVerificacion {
    /** Google Play confirmó una suscripción activa. */
    data object Activa : ResultadoVerificacion

    /** Google Play respondió que ya no hay suscripción (cancelada o vencida). */
    data object Inactiva : ResultadoVerificacion

    /** Sin internet o Google Play no respondió: no se cambia nada (aplica la regla offline). */
    data object NoVerificable : ResultadoVerificacion
}

/**
 * Verifica con Google Play si hay Premium: suscripción activa (mensual o anual) o el plan
 * de por vida comprado.
 *
 * Solo cuenta como verificación si el teléfono tiene internet VALIDADO: sin conexión, Google
 * Play puede responder con compras guardadas en caché, y eso no debe renovar el plazo de
 * 30 días de [ReglaSuscripcion].
 */
object VerificadorSuscripcion {
    private const val TAG = "VerificadorSuscripcion"
    private const val TIEMPO_MAX_MS = 20_000L

    fun hayInternet(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    suspend fun verificar(context: Context): ResultadoVerificacion {
        if (!hayInternet(context)) return ResultadoVerificacion.NoVerificable
        // Las compras nuevas llegan por la pantalla de suscripción; aquí solo se consulta.
        val cliente = nuevoCliente(context) { _, _ -> }
        return try {
            withTimeoutOrNull(TIEMPO_MAX_MS) { consultar(context, cliente) } ?: ResultadoVerificacion.NoVerificable
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "No se pudo verificar la suscripción", e)
            ResultadoVerificacion.NoVerificable
        } finally {
            cliente.endConnection()
        }
    }

    private suspend fun consultar(context: Context, cliente: BillingClient): ResultadoVerificacion {
        if (!conectar(cliente)) return ResultadoVerificacion.NoVerificable
        var algunaFallo = false
        var compra: Purchase? = null
        // Suscripción (mensual/anual) y compra única (de por vida).
        for (tipo in listOf(BillingClient.ProductType.SUBS, BillingClient.ProductType.INAPP)) {
            val params = QueryPurchasesParams.newBuilder().setProductType(tipo).build()
            // billing-ktx: versión suspend de queryPurchasesAsync.
            val r = cliente.queryPurchasesAsync(params)
            if (r.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                algunaFallo = true
                continue
            }
            val ahora = System.currentTimeMillis()
            // Pagos únicos de 30/365 días vencidos: no cuentan y se consumen para poder
            // comprarlos otra vez. Si el consumo falla se reintenta en la próxima verificación.
            r.purchasesList.filter { esPagoUnicoVencido(it, ahora) }.forEach { vencida ->
                val c = cliente.consumePurchase(paramsConsumo(vencida))
                if (c.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                    Log.w(TAG, "No se pudo consumir el pago único vencido: ${c.billingResult.responseCode}")
                }
            }
            compra = r.purchasesList.firstOrNull { esCompraPremium(it, ahora) }
            if (compra != null) break
        }
        // Si una consulta falló y la otra no encontró nada, no se puede afirmar que no pagó.
        if (compra == null) {
            return if (algunaFallo) ResultadoVerificacion.NoVerificable else ResultadoVerificacion.Inactiva
        }
        if (!compra.isAcknowledged) {
            // Si quedó sin reconocer (la app se cerró a mitad del pago), se reconoce aquí.
            // Si falla se reintenta en la próxima verificación; sin reconocer, Google la
            // reembolsa a los 3 días, así que el fallo debe quedar en el registro.
            val r = cliente.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(compra.purchaseToken).build()
            )
            if (r.responseCode != BillingClient.BillingResponseCode.OK) {
                Log.w(TAG, "No se pudo reconocer la compra: ${r.responseCode} ${r.debugMessage}")
            } else {
                // Analytics: compra que se completó fuera de la pantalla (p. ej. pago pendiente
                // aprobado después). El orderId guardado evita contarla dos veces.
                Metricas.compra(context, compra.products.firstOrNull().orEmpty(), compra.orderId, compra.purchaseToken)
            }
        }
        return ResultadoVerificacion.Activa
    }

    private suspend fun conectar(cliente: BillingClient): Boolean = suspendCancellableCoroutine { cont ->
        cliente.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (cont.isActive) cont.resume(billingResult.responseCode == BillingClient.BillingResponseCode.OK)
            }

            override fun onBillingServiceDisconnected() {
                if (cont.isActive) cont.resume(false)
            }
        })
    }
}
