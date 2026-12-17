package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Analytics: sin datos personales, sin compras duplicadas y estados de acceso correctos. */
class MetricasTest {

    @Test
    fun soloSalenParametrosPermitidos() {
        val r = Metricas.limpiar(
            mapOf(
                Metricas.P_METHOD to "google",
                "email" to "ana@correo.com",
                "nombre" to "Ana",
                "uid" to "abc123"
            )
        )
        assertEquals(mapOf(Metricas.P_METHOD to "google"), r)
    }

    @Test
    fun ningunValorConArroba_aunqueVengaEnUnParametroPermitido() {
        assertTrue(Metricas.limpiar(mapOf(Metricas.P_ORIGEN to "ana@correo.com")).isEmpty())
    }

    @Test
    fun valoresVaciosNulosOLargos() {
        val r = Metricas.limpiar(
            mapOf(Metricas.P_ORIGEN to null, Metricas.P_TIPO to " ", Metricas.P_ITEM_ID to "x".repeat(300), Metricas.P_CODIGO to 7)
        )
        assertEquals(setOf(Metricas.P_ITEM_ID, Metricas.P_CODIGO), r.keys)
        assertEquals(100, (r[Metricas.P_ITEM_ID] as String).length)
        assertEquals(7, r[Metricas.P_CODIGO])
    }

    @Test
    fun laCompraNoLlevaValue() {
        // purchase va sin value para no duplicar los ingresos del in_app_purchase automático.
        assertFalse("value" in Metricas.PARAMETROS_PERMITIDOS)
    }

    @Test
    fun unaCompraSeRegistraUnaSolaVez() {
        val clave = Metricas.claveCompra("GPA.1234-5678", "token")
        assertTrue(Metricas.debeRegistrarCompra(clave, emptySet()))
        assertFalse(Metricas.debeRegistrarCompra(clave, setOf(clave)))
    }

    @Test
    fun sinOrderIdSeUsaElToken() {
        assertEquals(Metricas.claveCompra(null, "tok"), Metricas.claveCompra("", "tok"))
        assertTrue(Metricas.claveCompra(null, "tok") != Metricas.claveCompra(null, "otro"))
    }

    @Test
    fun estadoDeAcceso() {
        val c = AccesoPremium.COMPLETO
        val v = AccesoPremium.VERIFICACION_REQUERIDA
        val n = AccesoPremium.SIN_SUSCRIPCION
        assertEquals(Metricas.ESTADO_PREMIUM, Metricas.estadoAcceso(c, c))
        assertEquals(Metricas.ESTADO_VERIFICACION, Metricas.estadoAcceso(v, v))
        assertEquals(Metricas.ESTADO_PRUEBA, Metricas.estadoAcceso(n, c))
        assertEquals(Metricas.ESTADO_SIN_PLAN, Metricas.estadoAcceso(n, n))
    }

    @Test
    fun nombresDeEventosValidosParaGa4() {
        val nombres = listOf(
            Metricas.SIGN_UP, Metricas.LOGIN, Metricas.PAYWALL_VIEW, Metricas.SELECT_ITEM,
            Metricas.BEGIN_CHECKOUT, Metricas.PURCHASE, Metricas.PURCHASE_CANCEL, Metricas.PURCHASE_PENDING,
            Metricas.PURCHASE_ERROR, Metricas.PURCHASE_RESTORED, Metricas.TRIAL_START, Metricas.TRIAL_EXPIRED,
            Metricas.MEDICINE_SAVED, Metricas.DOSE_CONFIRMED, Metricas.REMINDER_CREATED
        )
        // GA4: letras, números y guion bajo, empieza con letra, máximo 40 caracteres.
        nombres.forEach { assertTrue(it, Regex("^[a-z][a-z0-9_]{0,39}$").matches(it)) }
        assertEquals(nombres.size, nombres.toSet().size)
    }
}
