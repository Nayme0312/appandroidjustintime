package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanesTest {

    @Test
    fun preciosDeRespaldoEnCop() {
        // Mensual: precio fijo de $2.500 cada mes, sin oferta del primer mes.
        assertEquals("$2.500", Planes.precioRespaldo(Plan.MENSUAL).texto)
        assertNull(Planes.precioRespaldo(Plan.MENSUAL).despues)
        assertEquals("$23.000", Planes.precioRespaldo(Plan.ANUAL).texto)
        assertNull(Planes.precioRespaldo(Plan.ANUAL).despues)
        assertEquals("$85.000", Planes.precioRespaldo(Plan.VITALICIO).texto)
        assertEquals(23_000L * 1_000_000, Planes.precioRespaldo(Plan.ANUAL).micros)
        assertEquals("COP", Planes.precioRespaldo(Plan.VITALICIO).moneda)
    }

    @Test
    fun preciosDeRespaldoEnUsdParaEstadosUnidos() {
        assertTrue(Planes.usaDolares("US"))
        assertFalse(Planes.usaDolares("CO"))
        assertFalse(Planes.usaDolares(null))
        assertEquals("$1", Planes.precioRespaldo(Plan.MENSUAL, "US").texto)
        assertNull(Planes.precioRespaldo(Plan.MENSUAL, "US").despues)
        assertEquals("$8", Planes.precioRespaldo(Plan.ANUAL, "US").texto)
        assertEquals("$27", Planes.precioRespaldo(Plan.VITALICIO, "US").texto)
        assertEquals("USD", Planes.precioRespaldo(Plan.ANUAL, "US").moneda)
        assertEquals("$1 USD", Planes.conMoneda(Planes.precioRespaldo(Plan.MENSUAL, "US")))
        // Cualquier otro país sigue en pesos colombianos.
        assertEquals("$23.000", Planes.precioRespaldo(Plan.ANUAL, "CO").texto)
        assertEquals("COP", Planes.precioRespaldo(Plan.ANUAL, "CO").moneda)
    }

    @Test
    fun formatoCop_puntoDeMiles() {
        assertEquals("$0", Planes.formatoCop(0))
        assertEquals("$999", Planes.formatoCop(999))
        assertEquals("$1.000", Planes.formatoCop(1_000))
        assertEquals("$1.234.567", Planes.formatoCop(1_234_567))
    }

    @Test
    fun anualDestacado_ahorroConPreciosDeRenovacion() {
        // El destacado es ahora el Anual de pago único (plan_anual_unico).
        assertEquals(Plan.ANUAL_UNICO, Planes.PLAN_DESTACADO)
        // 2.500 × 12 = 30.000 frente a 23.000 → 23 %.
        assertEquals(23, Planes.ahorroAnualPct(Planes.precioRespaldo(Plan.MENSUAL), Planes.precioRespaldo(Plan.ANUAL)))
        // 4.500 × 12 = 54.000 frente a 48.000 → 11 %
        val mensual = PrecioPlan("$4.500", 4_500_000_000, "COP")
        assertEquals(11, Planes.ahorroAnualPct(mensual, PrecioPlan("$48.000", 48_000_000_000, "COP")))
    }

    @Test
    fun textosDePrecio() {
        assertEquals("$2.500 COP", Planes.conMoneda(Planes.precioRespaldo(Plan.MENSUAL)))
        assertEquals("COP 2,000", Planes.conMoneda(PrecioPlan("COP 2,000", 2_000_000_000, "COP")))
        assertEquals("$1.917 COP", Planes.equivalenteMensual(Planes.precioRespaldo(Plan.ANUAL)))
        assertNull(Planes.equivalenteMensual(PrecioPlan("US$12", 12_000_000, "USD")))
    }

    @Test
    fun ahorro_sinAhorroOMonedasDistintas() {
        val mensual = PrecioPlan("$4.500", 4_500_000_000, "COP")
        assertNull(Planes.ahorroAnualPct(mensual, PrecioPlan("$60.000", 60_000_000_000, "COP")))
        assertNull(Planes.ahorroAnualPct(mensual, PrecioPlan("US$12", 12_000_000, "USD")))
    }

    @Test
    fun productos() {
        assertEquals(Planes.ID_SUSCRIPCION, Planes.productIdDe(Plan.MENSUAL))
        assertEquals(Planes.ID_SUSCRIPCION, Planes.productIdDe(Plan.ANUAL))
        assertEquals(Planes.ID_VITALICIO, Planes.productIdDe(Plan.VITALICIO))
        assertEquals("P1M", Planes.periodoDe(Plan.MENSUAL))
        assertEquals("P1Y", Planes.periodoDe(Plan.ANUAL))
        assertNull(Planes.periodoDe(Plan.VITALICIO))
        assertTrue(Planes.daPremium(listOf(Planes.ID_SUSCRIPCION)))
        assertTrue(Planes.daPremium(listOf(Planes.ID_VITALICIO)))
        assertFalse(Planes.daPremium(listOf("otro_producto")))
    }

    // ── Pagos únicos con plazo (30 / 365 días) ──

    private val dia = 24L * 60 * 60 * 1000
    private val compra = 1_780_000_000_000L // purchaseTime fijo

    @Test
    fun pagosUnicos_idsYTipo() {
        assertEquals("plan_mensual_unico", Planes.ID_MENSUAL_UNICO)
        assertEquals("plan_anual_unico", Planes.ID_ANUAL_UNICO)
        assertEquals(Planes.ID_MENSUAL_UNICO, Planes.productIdDe(Plan.MENSUAL_UNICO))
        assertEquals(Planes.ID_ANUAL_UNICO, Planes.productIdDe(Plan.ANUAL_UNICO))
        // Sin periodo = compra única (INAPP), igual que el de por vida.
        assertNull(Planes.periodoDe(Plan.MENSUAL_UNICO))
        assertNull(Planes.periodoDe(Plan.ANUAL_UNICO))
        assertTrue(Planes.daPremium(listOf(Planes.ID_MENSUAL_UNICO)))
        assertTrue(Planes.daPremium(listOf(Planes.ID_ANUAL_UNICO)))
        assertEquals(30 * dia, Planes.duracionMs(Planes.ID_MENSUAL_UNICO))
        assertEquals(365 * dia, Planes.duracionMs(Planes.ID_ANUAL_UNICO))
        assertNull(Planes.duracionMs(Planes.ID_SUSCRIPCION))
        assertNull(Planes.duracionMs(Planes.ID_VITALICIO))
    }

    @Test
    fun mensualUnico_activoDentroDe30DiasYVencidoDespues() {
        val p = listOf(Planes.ID_MENSUAL_UNICO)
        assertTrue(Planes.vigente(p, compra, compra))
        assertTrue(Planes.vigente(p, compra, compra + 29 * dia))
        assertTrue(Planes.vigente(p, compra, compra + 30 * dia - 1))
        assertFalse(Planes.vigente(p, compra, compra + 30 * dia))
        assertFalse(Planes.vigente(p, compra, compra + 31 * dia))
        assertFalse(Planes.vencidaParaConsumir(p, compra, compra + 30 * dia - 1))
        assertTrue(Planes.vencidaParaConsumir(p, compra, compra + 30 * dia))
    }

    @Test
    fun anualUnico_activoDentroDe365DiasYVencidoDespues() {
        val p = listOf(Planes.ID_ANUAL_UNICO)
        assertTrue(Planes.vigente(p, compra, compra + 31 * dia))
        assertTrue(Planes.vigente(p, compra, compra + 365 * dia - 1))
        assertFalse(Planes.vigente(p, compra, compra + 365 * dia))
        assertFalse(Planes.vigente(p, compra, compra + 400 * dia))
        assertFalse(Planes.vencidaParaConsumir(p, compra, compra + 364 * dia))
        assertTrue(Planes.vencidaParaConsumir(p, compra, compra + 365 * dia))
    }

    @Test
    fun vitalicioYSuscripcion_sinCambios() {
        // Sin vencimiento por tiempo y nunca se consumen, por vieja que sea la compra.
        val mucho = compra + 20 * 365 * dia
        for (id in listOf(Planes.ID_VITALICIO, Planes.ID_SUSCRIPCION)) {
            assertTrue(Planes.vigente(listOf(id), compra, compra))
            assertTrue(Planes.vigente(listOf(id), compra, mucho))
            assertFalse(Planes.vencidaParaConsumir(listOf(id), compra, mucho))
        }
        assertEquals(Planes.ID_SUSCRIPCION, Planes.productIdDe(Plan.MENSUAL))
        assertEquals(Planes.ID_SUSCRIPCION, Planes.productIdDe(Plan.ANUAL))
        assertEquals(Planes.ID_VITALICIO, Planes.productIdDe(Plan.VITALICIO))
        assertEquals("suscripcion_mensual_5k", Planes.ID_SUSCRIPCION)
        assertEquals("acceso_de_por_vida", Planes.ID_VITALICIO)
    }

    @Test
    fun productosAjenos_nuncaDanPremiumNiSeConsumen() {
        assertFalse(Planes.vigente(listOf("otro_producto"), compra, compra))
        assertFalse(Planes.vencidaParaConsumir(listOf("otro_producto"), compra, compra + 400 * dia))
        assertFalse(Planes.vencidaParaConsumir(emptyList(), compra, compra))
    }

    @Test
    fun pantalla_tresPlanesTodosDePagoUnico() {
        // Mensual, Anual y De por vida, en ese orden; ninguno es la suscripción.
        assertEquals(listOf(Plan.MENSUAL_UNICO, Plan.ANUAL_UNICO, Plan.VITALICIO), Planes.PLANES_EN_VENTA)
        assertEquals(
            listOf("plan_mensual_unico", "plan_anual_unico", "acceso_de_por_vida"),
            Planes.PLANES_EN_VENTA.map(Planes::productIdDe)
        )
        // Todos sin periodo = compra única (INAPP), nunca SUBS.
        assertTrue(Planes.PLANES_EN_VENTA.all { Planes.periodoDe(it) == null })
        assertTrue(Planes.PLAN_DESTACADO in Planes.PLANES_EN_VENTA)
        // Quien ya tiene la suscripción la conserva.
        assertTrue(Planes.daPremium(listOf(Planes.ID_SUSCRIPCION)))
    }

    @Test
    fun preciosDeRespaldo_pagosUnicos() {
        assertEquals("$2.500", Planes.precioRespaldo(Plan.MENSUAL_UNICO).texto)
        assertEquals("$23.000", Planes.precioRespaldo(Plan.ANUAL_UNICO).texto)
        assertEquals("$1", Planes.precioRespaldo(Plan.MENSUAL_UNICO, "US").texto)
        assertEquals("$8", Planes.precioRespaldo(Plan.ANUAL_UNICO, "US").texto)
    }

    @Test
    fun elegirOferta_planBaseDelPeriodo() {
        val ofertas = listOf(
            Planes.Oferta(offerId = "prueba-gratis", periodo = "P1M", token = "t-promo"),
            Planes.Oferta(offerId = null, periodo = "P1M", token = "t-mes"),
            Planes.Oferta(offerId = null, periodo = "P1Y", token = "t-anio")
        )
        assertEquals("t-mes", Planes.elegirOferta(ofertas, Planes.PERIODO_MES)?.token)
        assertEquals("t-anio", Planes.elegirOferta(ofertas, Planes.PERIODO_ANIO)?.token)
        assertNull(Planes.elegirOferta(ofertas.take(2), Planes.PERIODO_ANIO))
    }

    @Test
    fun elegirOferta_mensualSiemprePlanBase() {
        val primerMes = PrecioPlan("$4.500", 4_500_000_000, "COP")
        val mes = PrecioPlan("$2.000", 2_000_000_000, "COP")
        val anio = PrecioPlan("$28.800", 28_800_000_000, "COP")
        val ofertas = listOf(
            Planes.Oferta(offerId = null, periodo = "P1M", token = "t-mes", recurrente = mes),
            Planes.Oferta(offerId = "primer-mes", periodo = "P1M", token = "t-oferta", inicial = primerMes, recurrente = mes),
            Planes.Oferta(offerId = null, periodo = "P1Y", token = "t-anio", recurrente = anio)
        )
        // Aunque Play devuelva la oferta de primer mes, se compra el plan base a precio fijo.
        val elegida = Planes.elegirOferta(ofertas, Planes.PERIODO_MES)!!
        assertEquals("t-mes", elegida.token)
        val precio = Planes.precioDe(elegida)!!
        assertEquals("$2.000", precio.texto)
        assertNull(precio.despues)
        // El anual no tiene oferta: plan base, mismo precio en cada ciclo.
        val anual = Planes.precioDe(Planes.elegirOferta(ofertas, Planes.PERIODO_ANIO)!!)!!
        assertEquals("$28.800", anual.texto)
        assertNull(anual.despues)
        // Sin elegibilidad (Play no devuelve la oferta): plan base a $2.000.
        assertEquals("$2.000", Planes.precioDe(Planes.elegirOferta(ofertas.take(1), Planes.PERIODO_MES)!!)?.texto)
    }

    @Test
    fun modoPruebas_desbloqueaTodo() {
        AccesoPremium.entries.forEach {
            assertEquals(AccesoPremium.COMPLETO, ReglaSuscripcion.efectivo(it, modoPruebas = true))
            assertEquals(it, ReglaSuscripcion.efectivo(it, modoPruebas = false))
        }
        // En producción, sin suscripción las alarmas siguen sin sonar.
        assertFalse(ReglaSuscripcion.alarmasPermitidas(ReglaSuscripcion.efectivo(AccesoPremium.SIN_SUSCRIPCION, false)))
        assertTrue(ReglaSuscripcion.alarmasPermitidas(ReglaSuscripcion.efectivo(AccesoPremium.SIN_SUSCRIPCION, true)))
    }
}
