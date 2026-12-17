package com.example.unsuspiro.asistente

import com.example.unsuspiro.Altavoz
import com.example.unsuspiro.AvisoVoz
import com.example.unsuspiro.ControlVoz
import com.example.unsuspiro.FaseVoz
import com.example.unsuspiro.Microfono
import com.example.unsuspiro.ResultadoMicrofono
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Fase 4: la voz conectada al asistente real (fases 1-3) sobre una [AppFalsa].
 * Micrófono y altavoz falsos; Dispatchers.Unconfined: cada paso ocurre cuando la prueba lo decide.
 */
class ControlVozTest : PruebaAcciones() {

    private class MicrofonoFalso : Microfono {
        var parcial: ((String) -> Unit)? = null
        var pendiente: CompletableDeferred<ResultadoMicrofono>? = null
        var terminados = 0
        var escuchas = 0
        override suspend fun escuchar(alParcial: (String) -> Unit): ResultadoMicrofono {
            escuchas++
            parcial = alParcial
            return CompletableDeferred<ResultadoMicrofono>().also { pendiente = it }.await()
        }
        override fun terminar() { terminados++ }
        fun entrega(texto: String) = pendiente!!.complete(ResultadoMicrofono.Texto(texto))
        fun entrega(r: ResultadoMicrofono) = pendiente!!.complete(r)
    }

    private class AltavozFalso : Altavoz {
        val dichos = mutableListOf<String>()
        var pendiente: CompletableDeferred<Unit>? = null
        var callados = 0
        override suspend fun hablar(texto: String) {
            dichos += texto
            CompletableDeferred<Unit>().also { pendiente = it }.await()
        }
        override fun callar() { callados++; pendiente?.complete(Unit) }
        fun termina() = pendiente!!.complete(Unit)
    }

    private val mic = MicrofonoFalso()
    private val voz = AltavozFalso()
    private var reloj = 0L
    /** Cuántas veces se llamó al asistente. */
    private var llamadasAsistente = 0
    private var asistenteFalla = false
    private var hayInternet = true
    private var hayRed = true
    private lateinit var control: ControlVoz
    private val estado get() = control.estado.value

    @Before
    fun prepararControl() {
        reloj = ahora
        control = ControlVoz(
            alcance = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            microfono = mic,
            altavoz = voz,
            asistente = {
                llamadasAsistente++
                if (asistenteFalla) Asistente({ error("falla") }, app) else asistente
            },
            frase = { "aviso:$it" },
            reloj = { reloj },
            hayInternet = { hayInternet },
            hayRed = { hayRed }
        )
    }

    /** Mantiene pulsado, habla 2 s, suelta y el reconocedor entrega [texto]. Deja la voz hablando. */
    private fun di(texto: String) {
        assertTrue(control.pulsar())
        reloj += 2_000
        control.soltar()
        mic.entrega(texto)
    }

    /** [di] y deja terminar la voz. Devuelve lo que se mostró. */
    private fun diYEscucha(texto: String): String {
        di(texto)
        voz.termina()
        assertEquals(FaseVoz.LISTO, estado.fase)
        return estado.respuesta!!
    }

    // ── Flujo normal ──

    @Test
    fun escuchaProcesaHablaYVuelveAListo() {
        assertEquals(FaseVoz.LISTO, estado.fase)
        assertTrue(control.pulsar())
        assertEquals(FaseVoz.ESCUCHANDO, estado.fase)
        mic.parcial!!("qué medicamentos")
        assertEquals("qué medicamentos", estado.pregunta)

        reloj += 2_000
        control.soltar()
        assertEquals(1, mic.terminados)
        mic.entrega("  ¿Qué medicamentos tengo?  ")

        assertEquals(FaseVoz.HABLANDO, estado.fase)
        assertEquals("¿Qué medicamentos tengo?", estado.pregunta)
        val esperado = asistente.responder("¿Qué medicamentos tengo?", ahora).texto
        assertEquals(esperado, estado.respuesta)
        assertEquals(listOf(esperado), voz.dichos)
        voz.termina()
        assertEquals(FaseVoz.LISTO, estado.fase)
        assertEquals(esperado, estado.respuesta)
        sinLlamadas()
    }

    @Test
    fun laRespuestaEsLaDelAsistenteReal() {
        val pantalla = diYEscucha("¿Qué tengo mañana?")
        assertEquals(asistente.responder("¿Qué tengo mañana?", ahora).texto, pantalla)
    }

    @Test
    fun laVozNoLeeComillasPeroLaPantallaSi() {
        diYEscucha("Elimina el recordatorio del dentista")
        assertTrue(estado.respuesta!!.contains("«cita con el dentista»"))
        assertFalse(voz.dichos.last().contains("«"))
        assertTrue(voz.dichos.last().contains("cita con el dentista"))
    }

    @Test
    fun elContextoSeConservaEntreFrases() {
        diYEscucha("¿Qué tengo pendiente mañana?")
        val siguiente = diYEscucha("¿Y después qué tengo?")
        assertFalse(siguiente == com.example.unsuspiro.asistente.VoiceResponse.NO_ENTENDI)
    }

    // ── Confirmaciones por voz (las reglas son las de la fase 3) ──

    @Test
    fun eliminarPorVozConSiEjecutaUnaSolaVez() {
        val propuesta = diYEscucha("Elimina el recordatorio del dentista")
        assertTrue(propuesta.endsWith("¿Confirmas?"))
        assertTrue(estado.esperaConfirmacion)
        sinLlamadas()

        diYEscucha("sí")
        assertEquals(listOf("eliminar:101"), app.llamadas)
        assertFalse(estado.esperaConfirmacion)
        // Otro "sí" no repite nada.
        diYEscucha("sí")
        assertEquals(listOf("eliminar:101"), app.llamadas)
    }

    @Test
    fun graciasNoConfirma() {
        diYEscucha("Elimina el recordatorio del dentista")
        diYEscucha("gracias")
        sinLlamadas()
    }

    @Test
    fun noCancela() {
        diYEscucha("Elimina el recordatorio del dentista")
        diYEscucha("no")
        assertFalse(estado.esperaConfirmacion)
        diYEscucha("sí")
        sinLlamadas()
    }

    @Test
    fun crearRecordatorioPorVozCompleto() {
        assertEquals("¿Para qué día?", diYEscucha("Recuérdame pagar la luz"))
        // Preguntas: la ventana no se cierra.
        assertFalse(estado.cerrar)
        diYEscucha("Mañana a las siete")
        assertFalse(estado.esperaConfirmacion)
        assertFalse(estado.cerrar)
        sinLlamadas()
        // Pedido claro y con todos los datos: se crea de una, sin botones de confirmación.
        assertEquals("Recordatorio creado.", diYEscucha("De la noche"))
        assertFalse(estado.esperaConfirmacion)
        // Creado con éxito y ya dicho: la ventana se cierra sola.
        assertTrue(estado.cerrar)
        assertEquals(listOf("crear:pagar la luz"), app.llamadas)
        // Un "sí" después no repite nada.
        diYEscucha("Sí")
        assertEquals(listOf("crear:pagar la luz"), app.llamadas)
    }

    @Test
    fun fraseDudosaSiguePidiendoConfirmacion() {
        diYEscucha("Pagar la factura mañana a las 9 de la mañana")
        assertTrue(estado.esperaConfirmacion)
        // Espera "sí"/"no": no se cierra.
        assertFalse(estado.cerrar)
        sinLlamadas()
        assertTrue(control.decir("sí"))
        voz.termina()
        assertEquals(listOf("crear:pagar la factura"), app.llamadas)
        assertTrue(estado.cerrar)
    }

    @Test
    fun noSeCierraSiNoEntiendeNiAlEliminar() {
        diYEscucha("Cuéntame un chiste")
        assertFalse(estado.cerrar)
        assertFalse(estado.agregado)
        diYEscucha("Elimina el recordatorio del dentista")
        control.decir("sí")
        voz.termina()
        assertEquals(listOf("eliminar:101"), app.llamadas)
        // Solo agregar/crear cierra la ventana.
        assertFalse(estado.cerrar)
    }

    @Test
    fun callarLaRespuestaDeUnaCreacionTambienCierra() {
        di("Recuérdame pagar la luz mañana a las 7 de la noche")
        assertEquals(FaseVoz.HABLANDO, estado.fase)
        assertFalse(estado.cerrar)
        // Ya guardado: la ventana se quita sin esperar a que termine la voz.
        assertTrue(estado.agregado)
        control.callar()
        assertTrue(estado.cerrar)
    }

    @Test
    fun botonSiVaPorElMismoCamino() {
        diYEscucha("Elimina el recordatorio del dentista")
        assertTrue(control.decir("sí"))
        voz.termina()
        assertEquals("sí", estado.pregunta)
        assertEquals(listOf("eliminar:101"), app.llamadas)
    }

    @Test
    fun botonNoCancela() {
        diYEscucha("Elimina el recordatorio del dentista")
        assertTrue(control.decir("no"))
        voz.termina()
        sinLlamadas()
        assertFalse(estado.esperaConfirmacion)
    }

    @Test
    fun botonMientrasHablaCortaLaVozYResponde() {
        di("Elimina el recordatorio del dentista")
        assertEquals(FaseVoz.HABLANDO, estado.fase)
        assertTrue(control.decir("sí"))
        assertTrue(voz.callados >= 1)
        assertEquals(listOf("eliminar:101"), app.llamadas)
    }

    @Test
    fun cerrarOlvidaLaPropuesta_unSiPosteriorNoConfirma() {
        diYEscucha("Elimina el recordatorio del dentista")
        control.olvidar()
        assertEquals(FaseVoz.LISTO, estado.fase)
        assertNull(estado.respuesta)
        assertFalse(estado.esperaConfirmacion)
        assertNull(control.contexto.propuesta)
        diYEscucha("sí")
        sinLlamadas()
    }

    @Test
    fun propuestaCaducadaNoSeConfirmaPorVoz() {
        diYEscucha("Elimina el recordatorio del dentista")
        reloj += ConversationContext.DURACION_MS + 1_000
        diYEscucha("sí")
        sinLlamadas()
    }

    @Test
    fun ningunaFraseDelCorpusEjecutaNadaPorSiSola_salvoCrearUnRecordatorioPedido() {
        for (frase in CorpusFrasesTest.TODAS.flatten()) {
            prepararApp()
            control.olvidar()
            di(frase)
            voz.pendiente?.complete(Unit)
            assertTrue("«$frase» ejecutó ${app.llamadas}", app.llamadas.size <= 1 && app.llamadas.all { it.startsWith("crear:") })
            assertEquals(FaseVoz.LISTO, estado.fase)
        }
    }

    // ── Cerrar ("X") en cualquier estado ──

    @Test
    fun cerrarMientrasEscuchaCortaYNoProcesaNada() {
        assertTrue(control.pulsar())
        control.olvidar()
        assertEquals(FaseVoz.LISTO, estado.fase)
        assertNull(estado.pregunta)
        mic.pendiente!!.complete(ResultadoMicrofono.Texto("Elimina el recordatorio del dentista"))
        assertEquals(0, llamadasAsistente)
        sinLlamadas()
        // Se puede volver a usar.
        assertTrue(control.pulsar())
    }

    @Test
    fun cerrarMientrasHablaCallaYLimpia() {
        di("¿Qué medicamentos tengo?")
        assertEquals(FaseVoz.HABLANDO, estado.fase)
        control.olvidar()
        assertTrue(voz.callados >= 1)
        assertEquals(FaseVoz.LISTO, estado.fase)
        assertNull(estado.respuesta)
        assertNull(estado.aviso)
    }

    @Test
    fun cerrarConPropuestaPendienteMientrasHablaNoConfirmaDespues() {
        di("Elimina el recordatorio del dentista")
        assertTrue(estado.esperaConfirmacion)
        control.olvidar()
        assertFalse(estado.esperaConfirmacion)
        assertNull(control.contexto.propuesta)
        assertTrue(control.decir("sí"))
        voz.termina()
        sinLlamadas()
    }

    @Test
    fun cerrarDosVecesNoFalla() {
        control.olvidar()
        control.olvidar()
        assertEquals(FaseVoz.LISTO, estado.fase)
    }

    // ── Una sola cosa a la vez ──

    @Test
    fun pulsarMientrasEscuchaNoAbreOtraEscucha() {
        assertTrue(control.pulsar())
        assertFalse(control.pulsar())
        assertFalse(control.decir("sí"))
        assertEquals(1, mic.escuchas)
    }

    @Test
    fun soltarDosVecesSoloTerminaUnaVez() {
        control.pulsar()
        control.soltar()
        control.soltar()
        assertEquals(1, mic.terminados)
    }

    @Test
    fun pulsarMientrasHablaCortaLaVozYEscucha() {
        di("¿Qué medicamentos tengo?")
        assertEquals(FaseVoz.HABLANDO, estado.fase)
        assertTrue(control.pulsar())
        assertTrue(voz.callados >= 1)
        assertEquals(FaseVoz.ESCUCHANDO, estado.fase)
        assertEquals(2, mic.escuchas)
    }

    @Test
    fun unaFraseLlamaAlAsistenteUnaSolaVez() {
        diYEscucha("¿Qué medicamentos tengo?")
        assertEquals(1, llamadasAsistente)
    }

    @Test
    fun callarDetieneLaVozYConservaLaRespuesta() {
        di("¿Qué medicamentos tengo?")
        val respuesta = estado.respuesta
        control.callar()
        assertEquals(FaseVoz.LISTO, estado.fase)
        assertEquals(respuesta, estado.respuesta)
    }

    @Test
    fun detenerTodoMientrasEscuchaNoProcesaNada() {
        control.pulsar()
        control.detenerTodo()
        assertEquals(FaseVoz.LISTO, estado.fase)
        // Si el reconocedor entregara algo tarde, ya no se procesa.
        mic.pendiente!!.complete(ResultadoMicrofono.Texto("Elimina el recordatorio del dentista"))
        assertEquals(0, llamadasAsistente)
        assertTrue(voz.dichos.isEmpty())
        sinLlamadas()
    }

    @Test
    fun detenerTodoConservaLaConversacion() {
        diYEscucha("Elimina el recordatorio del dentista")
        control.detenerTodo()
        diYEscucha("sí")
        assertEquals(listOf("eliminar:101"), app.llamadas)
    }

    // ── Errores y avisos ──

    @Test
    fun sinTextoTrasUnToqueCorto_pideMantener() {
        control.pulsar()
        reloj += 200
        control.soltar()
        mic.entrega("   ")
        assertEquals(AvisoVoz.PULSACION_CORTA, estado.aviso)
        assertEquals(listOf("aviso:PULSACION_CORTA"), voz.dichos)
        voz.termina()
        assertEquals(FaseVoz.LISTO, estado.fase)
        assertEquals(0, llamadasAsistente)
    }

    @Test
    fun sinTextoTrasHablar_noSeEscucho() {
        control.pulsar()
        reloj += 3_000
        control.soltar()
        mic.entrega("")
        assertEquals(AvisoVoz.NO_SE_ESCUCHO, estado.aviso)
        assertEquals(0, llamadasAsistente)
    }

    @Test
    fun avisosDelMicrofono() {
        val casos = mapOf(
            ResultadoMicrofono.SinPermiso to AvisoVoz.SIN_PERMISO,
            ResultadoMicrofono.SinConexion to AvisoVoz.SIN_CONEXION,
            ResultadoMicrofono.NoDisponible to AvisoVoz.NO_DISPONIBLE
        )
        for ((resultado, aviso) in casos) {
            control.pulsar()
            mic.entrega(resultado)
            assertEquals(aviso, estado.aviso)
            assertNull(estado.respuesta)
            reloj += 5_000
            voz.termina()
            assertEquals(FaseVoz.LISTO, estado.fase)
        }
        assertEquals(0, llamadasAsistente)
        sinLlamadas()
    }

    @Test
    fun sinInternet_avisaYCierraLaVentana() {
        hayInternet = false
        // Tres formas de fallar sin red: error de red, "no disponible" y silencio tras hablar.
        for (r in listOf(ResultadoMicrofono.SinConexion, ResultadoMicrofono.NoDisponible, ResultadoMicrofono.Texto(""))) {
            control.pulsar()
            assertFalse(estado.cerrar)
            reloj += 3_000
            control.soltar()
            mic.entrega(r)
            assertEquals(AvisoVoz.SIN_CONEXION, estado.aviso)
            // Mientras habla, la ventana sigue abierta.
            assertFalse(estado.cerrar)
            reloj += 5_000
            voz.termina()
            assertTrue(estado.cerrar)
        }
        assertEquals(0, llamadasAsistente)
    }

    @Test
    fun sinRed_avisaAlPulsarSinAbrirElMicrofono() {
        hayRed = false
        assertTrue(control.pulsar())
        assertEquals(0, mic.escuchas)
        assertEquals(FaseVoz.HABLANDO, estado.fase)
        assertEquals(AvisoVoz.SIN_CONEXION, estado.aviso)
        assertEquals(listOf("aviso:SIN_CONEXION"), voz.dichos)
        // Soltar el botón no corta el aviso ni cierra la ventana.
        control.soltar()
        assertEquals(FaseVoz.HABLANDO, estado.fase)
        assertFalse(estado.cerrar)
        reloj += 5_000
        voz.termina()
        assertTrue(estado.cerrar)
    }

    @Test
    fun sinRed_callarOSalirDeLaAppTambienCierra() {
        hayRed = false
        control.pulsar()
        control.callar()
        assertTrue(estado.cerrar)
        control.pulsar()
        assertFalse(estado.cerrar)
        control.detenerTodo()
        assertTrue(estado.cerrar)
        control.olvidar()
        assertFalse(estado.cerrar)
    }

    @Test
    fun conInternet_losOtrosAvisosNoCierran() {
        control.pulsar()
        mic.entrega(ResultadoMicrofono.NoDisponible)
        assertEquals(AvisoVoz.NO_DISPONIBLE, estado.aviso)
        voz.termina()
        assertFalse(estado.cerrar)
    }

    @Test
    fun unAvisoNoBorraLaPropuestaPendiente() {
        diYEscucha("Elimina el recordatorio del dentista")
        control.pulsar()
        mic.entrega(ResultadoMicrofono.SinConexion)
        reloj += 5_000
        voz.termina()
        assertTrue(estado.esperaConfirmacion)
        diYEscucha("sí")
        assertEquals(listOf("eliminar:101"), app.llamadas)
    }

    @Test
    fun siElAsistenteFallaNuncaQuedaProcesando_niConservaLaPropuesta() {
        diYEscucha("Elimina el recordatorio del dentista")
        asistenteFalla = true
        di("¿Qué tengo mañana?")
        assertEquals(AvisoVoz.ERROR, estado.aviso)
        voz.termina()
        assertEquals(FaseVoz.LISTO, estado.fase)
        assertNull(control.contexto.propuesta)
        asistenteFalla = false
        diYEscucha("sí")
        sinLlamadas()
    }

    @Test
    fun sinAsistenteConectadoAvisa() {
        val sinAsistente = ControlVoz(
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), mic, voz,
            asistente = { null }, frase = { "aviso:$it" }, reloj = { reloj }
        )
        sinAsistente.pulsar()
        reloj += 2_000
        sinAsistente.soltar()
        mic.entrega("¿Qué medicamentos tengo?")
        assertEquals(AvisoVoz.ERROR, sinAsistente.estado.value.aviso)
    }
}
