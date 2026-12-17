package com.example.unsuspiro

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Firebase Analytics: embudo registro → planes → pago → compra y uso de las funciones.
 *
 * Reglas:
 * - NUNCA lanza ni bloquea: cada llamada va en try/catch y logEvent es asíncrono. Si Firebase
 *   no está iniciado (p. ej. antes del primer desbloqueo) el evento se descarta.
 * - NUNCA envía datos personales: solo códigos fijos (método, origen, id de producto, moneda,
 *   código de error, orderId de Google Play). Sin correo, nombre ni uid; sin setUserId.
 *   [limpiar] filtra cualquier parámetro fuera de [PARAMETROS_PERMITIDOS].
 * - Compras: `purchase` va SIN `value` (los ingresos los da el in_app_purchase automático de
 *   Google Play; con value se sumarían dos veces) y solo una vez por orderId ([debeRegistrarCompra]).
 * - En el APK debug la recolección está apagada desde el manifiesto (firebase_analytics_
 *   collection_enabled), salvo al compilar con -PanalyticsDebug=true. En release siempre activa.
 */
object Metricas {
    private const val TAG = "Metricas"

    // ---- Nombres de eventos (GA4 recomendados y propios) ----
    const val SIGN_UP = "sign_up"
    const val LOGIN = "login"
    const val PAYWALL_VIEW = "paywall_view"
    const val SELECT_ITEM = "select_item"
    const val BEGIN_CHECKOUT = "begin_checkout"
    const val PURCHASE = "purchase"
    const val PURCHASE_CANCEL = "purchase_cancel"
    const val PURCHASE_PENDING = "purchase_pending"
    const val PURCHASE_ERROR = "purchase_error"
    const val PURCHASE_RESTORED = "purchase_restored"
    const val TRIAL_START = "trial_start"
    const val TRIAL_EXPIRED = "trial_expired"
    const val MEDICINE_SAVED = "medicine_saved"
    const val DOSE_CONFIRMED = "dose_confirmed"
    const val REMINDER_CREATED = "reminder_created"

    // ---- Parámetros ----
    const val P_METHOD = "method"
    const val P_ORIGEN = "origen"
    const val P_ITEM_ID = "item_id"
    const val P_CURRENCY = "currency"
    const val P_TRANSACTION_ID = "transaction_id"
    const val P_CODIGO = "codigo"
    const val P_ETAPA = "etapa"
    const val P_MODO = "modo"
    const val P_TIPO = "tipo"

    /** Únicos parámetros que pueden salir de la app. */
    val PARAMETROS_PERMITIDOS = setOf(
        P_METHOD, P_ORIGEN, P_ITEM_ID, P_CURRENCY, P_TRANSACTION_ID, P_CODIGO, P_ETAPA, P_MODO, P_TIPO
    )

    // ---- Valores fijos ----
    const val METODO_GOOGLE = "google"
    const val METODO_CORREO = "correo"

    const val ORIGEN_MEDICINAS = "medicinas"
    const val ORIGEN_RECORDATORIO = "recordatorio"
    const val ORIGEN_VOZ_AJUSTES = "voz_ajustes"
    const val ORIGEN_AJUSTES = "ajustes"
    const val ORIGEN_AVISO_PAUSA = "aviso_pausa"
    const val ORIGEN_DIARIO = "diario"

    /** Propiedades de usuario. */
    const val PROP_TIPO_BUILD = "tipo_build"
    const val PROP_ESTADO_ACCESO = "estado_acceso"
    const val ESTADO_PRUEBA = "prueba"
    const val ESTADO_PREMIUM = "premium"
    const val ESTADO_SIN_PLAN = "sin_plan"
    const val ESTADO_VERIFICACION = "verificacion"

    private const val LARGO_MAX = 100

    // ---- Funciones puras (MetricasTest) ----

    /**
     * Deja solo parámetros permitidos con valores cortos y sin "@" (ningún correo puede salir
     * aunque alguien lo pase por error). Valores vacíos o nulos se omiten.
     */
    fun limpiar(params: Map<String, Any?>): Map<String, Any> =
        params.filterKeys { it in PARAMETROS_PERMITIDOS }
            .mapNotNull { (k, v) ->
                when (v) {
                    null -> null
                    is String -> v.takeIf { it.isNotBlank() && '@' !in it }?.take(LARGO_MAX)?.let { k to it }
                    is Int, is Long -> k to v
                    is Boolean -> k to v.toString()
                    else -> null
                }
            }.toMap()

    /** Clave para no contar dos veces la misma compra: orderId, o el token si Play no da orderId. */
    fun claveCompra(orderId: String?, purchaseToken: String): String =
        orderId?.takeIf { it.isNotBlank() } ?: "token:${purchaseToken.hashCode()}"

    /** true si esa compra aún no se registró como `purchase`. */
    fun debeRegistrarCompra(clave: String, yaRegistradas: Set<String>): Boolean = clave !in yaRegistradas

    /** Estado para la propiedad de usuario [PROP_ESTADO_ACCESO] (sin el modo pruebas). */
    fun estadoAcceso(accesoPlan: AccesoPremium, accesoConPrueba: AccesoPremium): String = when {
        accesoPlan == AccesoPremium.COMPLETO -> ESTADO_PREMIUM
        accesoPlan == AccesoPremium.VERIFICACION_REQUERIDA -> ESTADO_VERIFICACION
        accesoConPrueba == AccesoPremium.COMPLETO -> ESTADO_PRUEBA
        else -> ESTADO_SIN_PLAN
    }

    // ---- Envío ----

    private fun analytics(context: Context): FirebaseAnalytics? {
        val app = context.applicationContext
        if (FirebaseApp.getApps(app).isEmpty()) return null
        return FirebaseAnalytics.getInstance(app)
    }

    /** Envía un evento. Nunca lanza. */
    fun evento(context: Context, nombre: String, params: Map<String, Any?> = emptyMap()) {
        try {
            val fa = analytics(context) ?: return
            val bundle = Bundle()
            limpiar(params).forEach { (k, v) ->
                when (v) {
                    is String -> bundle.putString(k, v)
                    is Int -> bundle.putLong(k, v.toLong())
                    is Long -> bundle.putLong(k, v)
                }
            }
            fa.logEvent(nombre, bundle)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo registrar el evento $nombre", e)
        }
    }

    /** Propiedad de usuario con un valor fijo. Nunca lanza. */
    fun propiedad(context: Context, nombre: String, valor: String) {
        try {
            analytics(context)?.setUserProperty(nombre, valor)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo fijar la propiedad $nombre", e)
        }
    }

    // ---- Compras: una sola vez por orderId ----

    private const val PREFS = "metricas"
    private const val K_COMPRAS = "compras_registradas"
    private const val K_MONEDA = "moneda_"
    private const val MAX_COMPRAS_GUARDADAS = 100

    /** Moneda del último begin_checkout de ese producto (Purchase no trae la moneda). */
    fun recordarMoneda(context: Context, productId: String, moneda: String) {
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(K_MONEDA + productId, moneda).apply()
        }
    }

    /**
     * `purchase` de una compra NUEVA que la app acaba de confirmar (acknowledge) con éxito.
     * Las restauradas ya vienen confirmadas y nunca llegan aquí; si dos caminos confirman la
     * misma compra, el orderId guardado evita el duplicado. Sin value (ver arriba). Nunca lanza.
     */
    @Synchronized
    fun compra(context: Context, productId: String, orderId: String?, purchaseToken: String) {
        try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val ya = prefs.getStringSet(K_COMPRAS, emptySet()).orEmpty()
            val clave = claveCompra(orderId, purchaseToken)
            if (!debeRegistrarCompra(clave, ya)) return
            prefs.edit().putStringSet(K_COMPRAS, (ya + clave).toList().takeLast(MAX_COMPRAS_GUARDADAS).toSet()).commit()
            evento(
                context, PURCHASE,
                mapOf(
                    P_ITEM_ID to productId,
                    P_CURRENCY to prefs.getString(K_MONEDA + productId, null),
                    P_TRANSACTION_ID to orderId
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo registrar la compra", e)
        }
    }

    // ---- Prueba vencida: una vez por cuenta en este teléfono ----

    private const val K_PRUEBA_VENCIDA = "prueba_vencida_"

    /** trial_expired la primera vez que se ve vencida la prueba de esa cuenta. Nunca lanza. */
    @Synchronized
    fun pruebaVencida(context: Context, uid: String) {
        try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            // El uid solo se usa como clave local; no se envía.
            val clave = K_PRUEBA_VENCIDA + uid.hashCode()
            if (prefs.getBoolean(clave, false)) return
            prefs.edit().putBoolean(clave, true).apply()
            evento(context, TRIAL_EXPIRED)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo registrar el fin de la prueba", e)
        }
    }
}
