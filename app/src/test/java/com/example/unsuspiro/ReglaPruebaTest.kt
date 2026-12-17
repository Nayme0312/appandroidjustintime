package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prueba gratuita de 24 h: hora del servidor, reloj atrasado y sin verificación. */
class ReglaPruebaTest {

    private val hora = 60L * 60 * 1000
    /** Hora del servidor en que empezó la prueba. */
    private val inicio = 1_765_000_000_000L
    /** El teléfono va 3 días atrasado respecto al servidor: no debe importar. */
    private val desfase = -72 * hora

    /** Verificado con el servidor [horasDesdeInicio] después del inicio. */
    private fun datos(horasDesdeInicio: Long) = DatosPrueba(
        inicioMs = inicio,
        servidorMs = inicio + horasDesdeInicio * hora,
        localMs = inicio + horasDesdeInicio * hora + desfase
    )

    /** Hora del teléfono [horasDesdeInicio] después del inicio (con su desfase). */
    private fun local(horasDesdeInicio: Long) = inicio + horasDesdeInicio * hora + desfase

    private fun sesion(activa: Boolean, prueba: DatosPrueba?, verificadaMs: Long? = null) = Sesion(
        nombre = "María", correo = null, suscripcionActiva = activa,
        suscripcionVerificadaMs = verificadaMs, medicamentos = emptyList(), tomadas = emptySet(),
        uid = "abc", prueba = prueba
    )

    @Test
    fun dentroDeLas24Horas_esVigente() {
        assertTrue(ReglaPrueba.vigente(datos(0), local(0)))
        assertTrue(ReglaPrueba.vigente(datos(0), local(23)))
        assertTrue(ReglaPrueba.vigente(datos(10), local(23)))
    }

    @Test
    fun alCumplirse24Horas_seVence() {
        assertFalse(ReglaPrueba.vigente(datos(0), local(24)))
        assertFalse(ReglaPrueba.vigente(datos(15), local(25)))
        assertTrue(ReglaPrueba.vencida(datos(26), local(26)))
    }

    @Test
    fun laHoraDelServidorManda_noLaDelTelefono() {
        // El servidor dice que ya pasaron 60 h aunque el teléfono "vaya" 3 días atrás.
        assertFalse(ReglaPrueba.vigente(datos(60), local(60)))
    }

    @Test
    fun relojAtrasadoAMano_noDaPrueba() {
        val d = datos(20)
        assertFalse(ReglaPrueba.vigente(d, d.localMs - 2 * hora))
        // Un ajuste pequeño de sincronización no la quita.
        assertTrue(ReglaPrueba.vigente(d, d.localMs - 60_000))
    }

    @Test
    fun sinVerificacionConElServidor_noHayPrueba() {
        assertFalse(ReglaPrueba.vigente(null, local(0)))
        assertFalse(ReglaPrueba.vencida(null, local(0)))
        assertEquals(AccesoPremium.SIN_SUSCRIPCION, ReglaSuscripcion.acceso(sesion(false, null), local(0)))
    }

    @Test
    fun sinPlan_laPruebaDaAccesoCompletoYAlarmas() {
        val acceso = ReglaSuscripcion.acceso(sesion(false, datos(0)), local(10))
        assertEquals(AccesoPremium.COMPLETO, acceso)
        assertTrue(ReglaSuscripcion.alarmasPermitidas(acceso))
    }

    @Test
    fun sinPlan_pasadas24Horas_seBloqueaTodo() {
        val acceso = ReglaSuscripcion.acceso(sesion(false, datos(0)), local(25))
        assertEquals(AccesoPremium.SIN_SUSCRIPCION, acceso)
        assertFalse(ReglaSuscripcion.alarmasPermitidas(acceso))
        assertFalse(ReglaSuscripcion.alarmasPermitidas(ReglaSuscripcion.efectivo(acceso, modoPruebas = false)))
    }

    @Test
    fun conPlanActivo_noImportaLaPrueba() {
        val ahora = local(500)
        val conPlan = sesion(true, datos(0), verificadaMs = ahora - hora)
        assertEquals(AccesoPremium.COMPLETO, ReglaSuscripcion.acceso(conPlan, ahora))
        assertEquals(AccesoPremium.COMPLETO, ReglaSuscripcion.acceso(conPlan.copy(prueba = null), ahora))
    }

    @Test
    fun pagoSinVerificar30Dias_laPruebaNoLoTapa() {
        val ahora = local(10)
        val s = sesion(true, datos(0), verificadaMs = ahora - 31 * 24 * hora)
        assertEquals(AccesoPremium.VERIFICACION_REQUERIDA, ReglaSuscripcion.acceso(s, ahora))
    }
}
