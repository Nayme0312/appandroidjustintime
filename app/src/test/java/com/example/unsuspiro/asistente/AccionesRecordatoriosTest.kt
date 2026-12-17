package com.example.unsuspiro.asistente

import com.example.unsuspiro.RecordatorioCita
import com.example.unsuspiro.RecordatoriosCita
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El recordatorio de cualquier plan de alarmas. */
private val RecordatoriosCita.Plan.rec: RecordatorioCita
    get() = when (this) {
        is RecordatoriosCita.Plan.Programar -> cita
        is RecordatoriosCita.Plan.Esperando -> cita
        is RecordatoriosCita.Plan.Descartar -> cita
    }

/**
 * Crear, cambiar, eliminar y recuperar recordatorios. Un pedido claro de crear ("recuérdame…")
 * se hace de una; si la frase no deja claro que es un pedido, se pregunta antes. Cambiar,
 * eliminar y recuperar siempre piden confirmación.
 */
class AccionesRecordatoriosTest : PruebaAcciones() {

    private val originales = recordatorios()

    /** Sin "recuérdame": no queda claro que sea un pedido, así que se pregunta antes de crear. */
    private val DUDOSA = "Pagar la factura mañana a las 9 de la mañana"
    private val PROPUESTA_DUDOSA = "Voy a crear el recordatorio «pagar la factura» para mañana a las 9 de la mañana. ¿Confirmas?"

    // ── Crear ──

    @Test
    fun editarComoActividadConFechaYHoraSeCreaDeUna() {
        // "Editar" es la actividad, no "cambiar un recordatorio": no pregunta "¿cuál recordatorio?".
        val c = Conversacion()
        assertEquals("Recordatorio creado.", c.di("Editar video mañana a las 8 de la mañana"))
        assertEquals(listOf("crear:editar video"), app.llamadas)
        assertEquals(ms(2026, 11, 25, 8, 0), recordatorios.last().instanteMs)
    }

    @Test
    fun cambiarUnRecordatorioNombradoSigueSiendoCambiar() {
        val c = Conversacion()
        assertTrue(c.di("Cambia la cita del dentista para mañana a las 4 de la tarde").startsWith("Voy a mover"))
        sinLlamadas()
    }

    @Test
    fun otroRecordatorioALaMismaHoraQuedaUnMinutoDespues() {
        // El dentista ya está mañana a las 3 de la tarde.
        val c = Conversacion()
        assertEquals(
            "Recordatorio creado. Ya había otro a esa hora; quedó a las 3:01 de la tarde.",
            c.di("Recuérdame comprar pan mañana a las 3 de la tarde")
        )
        assertEquals(ms(2026, 11, 25, 15, 1), recordatorios.last().instanteMs)
        // El que ya estaba no cambia.
        assertEquals(ms(2026, 11, 25, 15, 0), recordatorios.first { it.id == 101L }.instanteMs)
    }

    @Test
    fun minutoLibreSaltaTodosLosOcupados() {
        val ocho = ms(2026, 11, 25, 8, 0)
        val lista = listOf(
            RecordatorioCita(1, "a", ocho),
            RecordatorioCita(2, "b", ms(2026, 11, 25, 8, 1))
        )
        assertEquals(ms(2026, 11, 25, 8, 2), AccionesAsistente.minutoLibre(ocho, lista))
        assertEquals(ms(2026, 11, 25, 9, 0), AccionesAsistente.minutoLibre(ms(2026, 11, 25, 9, 0), lista))
    }

    @Test
    fun ahoritaNoPreguntaMananaONoche() {
        // Son las 10:00: "ahorita a las 8:30" es hoy a las 8:30 de la noche, sin preguntar.
        val c = Conversacion()
        assertEquals("Recordatorio creado.", c.di("Recuérdame pagar la luz ahorita a las 8:30"))
        // "ahorita" no queda en el texto del recordatorio.
        assertEquals(listOf("crear:pagar la luz"), app.llamadas)
        assertEquals(ms(2026, 11, 24, 20, 30), recordatorios.last().instanteMs)
    }

    @Test
    fun ejemploPagarLaLuz() {
        val c = Conversacion()
        assertEquals("¿Para qué día?", c.di("Recuérdame pagar la luz"))
        assertEquals("¿A las 7 de la mañana o A las 7 de la noche?", c.di("Mañana a las siete"))
        // Ya tiene todos los datos: se crea de una, sin pedir "sí".
        assertEquals("Recordatorio creado.", c.di("De la noche"))
        assertEquals(listOf("crear:pagar la luz"), app.llamadas)
        val nuevo = recordatorios.last()
        assertEquals(ms(2026, 11, 25, 19, 0), nuevo.instanteMs)
        assertTrue(nuevo.general)
        // Los que había siguen igual.
        assertEquals(originales, recordatorios.dropLast(1))
        // Su alarma queda programada a esa hora (misma regla que usa RecordatoriosCita.reprogramar).
        val plan = RecordatoriosCita.planificar(recordatorios, c.en).first { it.rec.id == nuevo.id }
        assertEquals(RecordatoriosCita.Plan.Programar(nuevo, nuevo.instanteMs), plan)
    }

    @Test
    fun pedidoClaroSeCreaDeUna() {
        assertEquals(
            "Recordatorio creado.",
            responde("Recuérdame pagar la factura mañana a las 9 de la mañana")
        )
        assertEquals(listOf("crear:pagar la factura"), app.llamadas)
        assertEquals(originales, recordatorios.dropLast(1))
    }

    @Test
    fun pedidoClaroSeCreaUnaSolaVez_unSiDespuesNoRepite() {
        val c = Conversacion()
        c.di("Recuérdame pagar la factura mañana a las 9 de la mañana")
        c.di("sí")
        c.di("dale")
        assertEquals(listOf("crear:pagar la factura"), app.llamadas)
    }

    @Test
    fun fraseDudosaPreguntaAntesDeCrear() {
        val c = Conversacion()
        assertEquals(PROPUESTA_DUDOSA, c.di(DUDOSA))
        sinLlamadas()
        assertEquals("Recordatorio creado.", c.di("sí"))
        assertEquals(listOf("crear:pagar la factura"), app.llamadas)
    }

    @Test
    fun valeYDaleConfirmanCrear() {
        val c = Conversacion()
        assertEquals(PROPUESTA_DUDOSA, c.di(DUDOSA))
        assertTrue(c.di("vale").endsWith(" creado."))
        c.di("Comprar pan mañana a las 6 de la tarde")
        sinLlamadasNuevas(1)
        assertTrue(c.di("dale").endsWith(" creado."))
        assertEquals(2, app.llamadas.size)
    }

    @Test
    fun graciasNoConfirma() {
        val c = Conversacion()
        val propuesta = c.di(DUDOSA)
        assertEquals(PROPUESTA_DUDOSA, propuesta)
        assertEquals(propuesta, c.di("gracias"))
        sinLlamadas()
        assertTrue(c.di("sí").startsWith("Listo"))
        assertEquals(1, app.llamadas.size)
    }

    @Test
    fun mejorNoCancela() {
        val c = Conversacion()
        assertEquals(PROPUESTA_DUDOSA, c.di(DUDOSA))
        assertEquals(VoiceResponse.SIN_CAMBIOS, c.di("mejor no"))
        assertEquals(VoiceResponse.NO_ENTENDI, c.di("sí"))
        sinLlamadas()
        assertEquals(originales, recordatorios)
    }

    @Test
    fun correccionAntesDeConfirmarSeVuelveAMostrar() {
        val c = Conversacion()
        assertEquals(PROPUESTA_DUDOSA, c.di(DUDOSA))
        assertEquals("Voy a crear el recordatorio «pagar la factura» para mañana a las 11 de la mañana. ¿Confirmas?", c.di("mejor a las 11 de la mañana"))
        sinLlamadas()
        c.di("sí")
        assertEquals(ms(2026, 11, 25, 11, 0), recordatorios.last().instanteMs)
    }

    @Test
    fun agregarOtraActividadPreguntaLoQueFalta() {
        val c = Conversacion()
        assertEquals("¿Qué quieres que te recuerde?", c.di("Agrega otra actividad para mañana"))
        assertEquals("¿A qué hora?", c.di("estudiar inglés"))
        assertEquals("Recordatorio creado.", c.di("a las 4 de la tarde"))
        assertEquals("estudiar inglés", recordatorios.last().motivo)
        assertEquals(1, app.llamadas.size)
    }

    @Test
    fun unaRespuestaSueltaNoEsElTextoDelRecordatorio() {
        for (r in listOf("sí", "Sí, claro", "vale", "dale", "ok", "gracias", "de acuerdo")) {
            prepararApp()
            val c = Conversacion()
            assertEquals("¿Qué quieres que te recuerde?", c.di("Ponme una alarma para mañana a las 6 de la mañana"))
            assertEquals("«$r»", "¿Qué quieres que te recuerde?", c.di(r))
            sinLlamadas()
            // La pregunta sigue en pie: el texto de verdad crea el recordatorio.
            assertEquals("Recordatorio creado.", c.di("sacar la basura"))
            assertEquals(listOf("crear:sacar la basura"), app.llamadas)
        }
    }

    @Test
    fun noDuplica() {
        assertEquals(
            "Ya tienes «cita con el dentista» para mañana a las 3 de la tarde, así que no lo dupliqué.",
            responde("Recuérdame la cita con el dentista mañana a las 3 de la tarde")
        )
        sinLlamadas()
    }

    @Test
    fun citaPorPalabrasClave() {
        val c = Conversacion()
        assertEquals(
            "Cita programada.",
            c.di("Recuérdame la cita con el médico el viernes a las 10 de la mañana")
        )
        assertFalse(recordatorios.last().general)
    }

    @Test
    fun siHayDudaPreguntaSiEsCita() {
        val c = Conversacion()
        assertEquals("¿«control de tiroides» es una cita médica o un recordatorio personal?", c.di("Recuérdame el control de tiroides el viernes a las 10 de la mañana"))
        // Un "sí" no responde la pregunta: no se guarda nada.
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun dudaResueltaComoCita() {
        val c = Conversacion()
        c.di("Recuérdame el control de tiroides el viernes a las 10 de la mañana")
        sinLlamadas()
        assertEquals("Cita programada.", c.di("es una cita médica"))
        assertFalse(recordatorios.last().general)
        assertEquals(1, app.llamadas.size)
    }

    @Test
    fun dudaResueltaComoPersonal() {
        val c = Conversacion()
        c.di("Recuérdame el examen de matemáticas el viernes a las 10 de la mañana")
        sinLlamadas()
        assertTrue(c.di("no es una cita, es personal")== "Recordatorio creado.")
        assertTrue(recordatorios.last().general)
        assertEquals(1, app.llamadas.size)
    }

    @Test
    fun dudaCancelada() {
        val c = Conversacion()
        c.di("Recuérdame el control de tiroides el viernes a las 10 de la mañana")
        assertEquals(VoiceResponse.SIN_CAMBIOS, c.di("cancela"))
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun recurrentesTodaviaNo() {
        assertEquals(VoiceResponse.problema(Problema.Recurrente, ahora), responde("Recuérdame tomar agua todos los días a las 8 de la mañana"))
        sinLlamadas()
    }

    @Test
    fun crearExigePremium() {
        app.premium = false
        assertEquals(VoiceResponse.problema(Problema.RequierePremium, ahora), responde("Recuérdame pagar la factura mañana a las 9 de la mañana"))
        sinLlamadas()
    }

    @Test
    fun siPremiumVenceAntesDelSiNoSeCrea() {
        val c = Conversacion()
        assertEquals(PROPUESTA_DUDOSA, c.di(DUDOSA))
        app.premium = false
        assertEquals(VoiceResponse.problema(Problema.RequierePremium, c.en), c.di("sí"))
        sinLlamadas()
    }

    @Test
    fun horaPasadaSePregunta() {
        val c = Conversacion()
        assertEquals("Esa hora ya pasó. ¿Para cuándo lo dejo?", c.di("Recuérdame llamar a Juan hoy a las 8 de la mañana"))
        sinLlamadas()
    }

    private fun sinLlamadasNuevas(antes: Int) = assertEquals(antes, app.llamadas.size)

    // ── Eliminar y deshacer ──

    @Test
    fun eliminarConConfirmacion() {
        val c = Conversacion()
        assertEquals("Voy a eliminar la cita «cita con el dentista» de mañana a las 3 de la tarde. ¿Confirmas?", c.di("Elimina el recordatorio del dentista"))
        sinLlamadas()
        assertEquals("Listo, eliminé «cita con el dentista». Si fue un error, di «deshazlo».", c.di("sí"))
        assertEquals(listOf("eliminar:101"), app.llamadas)
        assertEquals(originales.filterNot { it.id == 101L }, recordatorios)
        assertTrue(RecordatoriosCita.planificar(recordatorios, c.en).none { it.rec.id == 101L })
    }

    @Test
    fun valeNoBastaParaEliminar() {
        val c = Conversacion()
        val propuesta = c.di("Elimina el recordatorio del dentista")
        assertEquals(propuesta, c.di("vale"))
        assertEquals(propuesta, c.di("ok"))
        assertEquals(propuesta, c.di("gracias"))
        sinLlamadas()
        c.di("sí")
        assertEquals(listOf("eliminar:101"), app.llamadas)
    }

    @Test
    fun deshacerRecuperaExactamenteElMismo() {
        val c = Conversacion()
        c.di("Elimina el recordatorio del dentista")
        c.di("sí")
        assertEquals("¿Recupero la cita «cita con el dentista» para mañana a las 3 de la tarde?", c.di("deshazlo"))
        assertEquals("Listo, recuperé «cita con el dentista» para mañana a las 3 de la tarde.", c.di("sí"))
        assertEquals(originales.toSet(), recordatorios.toSet())
        val dentista = recordatorio(101)!!
        assertEquals(RecordatoriosCita.Plan.Programar(dentista, dentista.instanteMs), RecordatoriosCita.planificar(recordatorios, c.en).first { it.rec.id == 101L })
    }

    @Test
    fun deshacerPideUnSiClaro() {
        val c = Conversacion()
        c.di("Elimina el recordatorio del dentista")
        c.di("sí")
        val pregunta = c.di("deshazlo")
        assertEquals(pregunta, c.di("vale"))
        assertEquals(VoiceResponse.SIN_CAMBIOS, c.di("no"))
        assertEquals(listOf("eliminar:101"), app.llamadas)
    }

    @Test
    fun deshacerSoloUnaVez() {
        val c = Conversacion()
        c.di("Elimina el recordatorio del dentista")
        c.di("sí")
        c.di("deshazlo")
        c.di("sí")
        assertEquals(VoiceResponse.NADA_QUE_DESHACER, c.di("deshazlo"))
        c.di("sí")
        assertEquals(listOf("eliminar:101", "restaurar:101"), app.llamadas)
        assertEquals(1, recordatorios.count { it.id == 101L })
    }

    @Test
    fun noSeRecuperaUnoCuyaHoraPaso() {
        val c = Conversacion()
        c.di("¿Tengo algo atrasado?")
        c.di("Bórralo")
        assertEquals("Listo, eliminé «llamar a mamá». Si fue un error, di «deshazlo».", c.di("sí"))
        assertEquals("Esa hora (hoy a las 9 de la mañana) ya pasó, así que no hice ningún cambio.", c.di("deshazlo"))
        assertEquals(listOf("eliminar:103"), app.llamadas)
    }

    @Test
    fun noSeRecuperaSiYaExisteOtroConEseId() {
        val c = Conversacion()
        c.di("Elimina el recordatorio del dentista")
        c.di("sí")
        // Otra parte de la app vuelve a crear uno con ese id antes de "deshazlo".
        app.datos = app.datos.copy(recordatorios = app.datos.recordatorios + RecordatorioCita(101, "otra cosa", ms(2026, 11, 28, 9, 0)))
        assertTrue(c.di("deshazlo").contains("ya está en tus recordatorios"))
        assertEquals(listOf("eliminar:101"), app.llamadas)
        assertEquals("otra cosa", recordatorio(101)!!.motivo)
    }

    @Test
    fun sinEliminarAntesDeshacerNoHaceNada() {
        val c = Conversacion()
        c.di("¿Qué tengo mañana?")
        assertEquals(VoiceResponse.NADA_QUE_DESHACER, c.di("deshazlo"))
        c.di("sí")
        sinLlamadas()
    }

    // ── Cambiar fecha, hora y texto ──

    @Test
    fun moverElSegundoDeLaLista() {
        val c = Conversacion()
        c.di("¿Qué recordatorios tengo?")
        assertEquals(
            "Voy a mover el recordatorio «pagar la luz» del viernes a las 6 de la tarde al sábado a las 6 de la tarde. ¿Confirmas?",
            c.di("Cambia el segundo para el sábado")
        )
        assertEquals("Listo, «pagar la luz» quedó para el sábado a las 6 de la tarde.", c.di("sí"))
        val luz = recordatorio(102)!!
        assertEquals(ms(2026, 11, 28, 18, 0), luz.instanteMs)
        assertEquals(originales.first { it.id == 102L }.copy(instanteMs = luz.instanteMs), luz)
        assertEquals(originales.filterNot { it.id == 102L }, recordatorios.filterNot { it.id == 102L })
        assertEquals(RecordatoriosCita.Plan.Programar(luz, luz.instanteMs), RecordatoriosCita.planificar(recordatorios, c.en).first { it.rec.id == 102L })
    }

    @Test
    fun pasaloParaLasOchoDespuesDeCrearlo() {
        val c = Conversacion()
        c.di("Recuérdame estudiar mañana a las 7 de la noche")
        c.di("sí")
        val id = recordatorios.last().id
        assertEquals(
            "Voy a mover el recordatorio «estudiar» de mañana a las 7 de la noche a mañana a las 8 de la mañana. ¿Confirmas?",
            c.di("Pásalo para las ocho de la mañana")
        )
        c.di("sí")
        assertEquals(ms(2026, 11, 25, 8, 0), recordatorio(id)!!.instanteMs)
    }

    @Test
    fun cambiarSoloElDiaConservaLaHora() {
        val c = Conversacion()
        c.di("Elimina el recordatorio del dentista")
        c.di("no")
        val r = c.di("Cambia la cita del dentista para el viernes")
        assertEquals("Voy a mover la cita «cita con el dentista» de mañana a las 3 de la tarde al viernes a las 3 de la tarde. ¿Confirmas?", r)
    }

    @Test
    fun posponerUnaHora() {
        val c = Conversacion()
        c.di("¿Qué tengo mañana?")
        assertTrue(c.di("Pospónlo una hora").contains("a mañana a las 4 de la tarde"))
        c.di("sí")
        assertEquals(ms(2026, 11, 25, 16, 0), recordatorio(101)!!.instanteMs)
    }

    @Test
    fun moverAUnaHoraPasadaPideOtra() {
        val c = Conversacion()
        assertEquals("Esa hora ya pasó. ¿Para cuándo lo dejo?", c.di("Cambia el recordatorio del dentista para hoy a las 8 de la mañana"))
        sinLlamadas()
        assertTrue(c.di("mañana a las 5 de la tarde").startsWith("Voy a mover la cita «cita con el dentista»"))
        c.di("sí")
        assertEquals(ms(2026, 11, 25, 17, 0), recordatorio(101)!!.instanteMs)
    }

    @Test
    fun cambiarLoQueDice() {
        val c = Conversacion()
        assertEquals("¿Qué quieres que diga ahora?", c.di("Quiero cambiar lo que dice el recordatorio de pagar la luz"))
        assertEquals(
            "Voy a cambiar el recordatorio del viernes a las 6 de la tarde: ahora dice «pagar la luz» y pasará a decir «pagar el agua». ¿Confirmas?",
            c.di("pagar el agua")
        )
        assertEquals("Listo, ahora dice «pagar el agua».", c.di("sí"))
        assertEquals(originales.first { it.id == 102L }.copy(motivo = "pagar el agua"), recordatorio(102))
    }

    @Test
    fun cambiarElTextoEnUnaFrase() {
        val c = Conversacion()
        assertTrue(c.di("Cambia el texto del recordatorio de pagar la luz por pagar el agua").contains("pasará a decir «pagar el agua»"))
        c.di("sí")
        assertEquals("pagar el agua", recordatorio(102)!!.motivo)
    }

    @Test
    fun cambiarUnRecordatorioQueNoExiste() {
        assertEquals("No encontré ningún recordatorio de «gimnasio».", responde("Elimina el recordatorio del gimnasio"))
        sinLlamadas()
    }

    // ── Ambigüedad ──

    private fun conDosLuces() {
        app.datos = app.datos.copy(recordatorios = app.datos.recordatorios + RecordatorioCita(105, "pagar la luz", ms(2026, 11, 25, 19, 0), general = true))
    }

    @Test
    fun dosParecidosPreguntaCualPorFecha() {
        conDosLuces()
        val c = Conversacion()
        assertEquals(
            "Encontré varios: «pagar la luz» mañana a las 7 de la noche o «pagar la luz» el viernes a las 6 de la tarde. ¿Cuál?",
            c.di("Borra el recordatorio de pagar la luz")
        )
        assertEquals(VoiceResponse.NECESITO_CUAL, c.di("sí"))
        assertEquals("Voy a eliminar el recordatorio «pagar la luz» del viernes a las 6 de la tarde. ¿Confirmas?", c.di("el del viernes"))
        c.di("sí")
        assertEquals(listOf("eliminar:102"), app.llamadas)
        assertTrue(recordatorio(105) != null)
    }

    @Test
    fun dosParecidosPreguntaCualPorOrden() {
        conDosLuces()
        val c = Conversacion()
        c.di("Borra el recordatorio de pagar la luz")
        assertTrue(c.di("el primero").contains("de mañana a las 7 de la noche"))
        c.di("sí")
        assertEquals(listOf("eliminar:105"), app.llamadas)
    }

    // ── La confirmación es solo para lo que se mostró ──

    @Test
    fun siDespuesDeOtraPreguntaNoEjecuta() {
        val c = Conversacion()
        c.di("Elimina el recordatorio del dentista")
        c.di("¿Qué tengo mañana?")
        c.di("sí")
        sinLlamadas()
        assertEquals(originales, recordatorios)
    }

    @Test
    fun siDespuesDeOtraPropuestaEjecutaSoloLaUltima() {
        val c = Conversacion()
        c.di("Elimina el recordatorio del dentista")
        c.di("Recuérdame comprar pan mañana a las 6 de la tarde")
        c.di("sí")
        assertEquals(listOf("crear:comprar pan"), app.llamadas)
        assertTrue(recordatorio(101) != null)
    }

    @Test
    fun propuestaCaducadaNoSeEjecuta() {
        val c = Conversacion()
        c.di("Elimina el recordatorio del dentista")
        c.en += ConversationContext.DURACION_MS + 1
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun dosSiEjecutanUnaSolaVez() {
        val c = Conversacion()
        c.di("Elimina el recordatorio del dentista")
        c.di("sí")
        c.di("sí")
        c.di("sí, bórralo")
        assertEquals(listOf("eliminar:101"), app.llamadas)
    }

    @Test
    fun siElRecordatorioCambioAntesDelSiNoSeToca() {
        val c = Conversacion()
        c.di("Elimina el recordatorio del dentista")
        // Mientras tanto, se edita desde la pantalla.
        app.datos = app.datos.copy(recordatorios = RecordatoriosCita.conEdicion(app.datos.recordatorios, 101, "cita con el dentista", ms(2026, 11, 26, 9, 0), false)!!)
        assertEquals(VoiceResponse.CAMBIO_ALGO, c.di("sí"))
        sinLlamadas()
        assertEquals(ms(2026, 11, 26, 9, 0), recordatorio(101)!!.instanteMs)
    }

    @Test
    fun siElRecordatorioSeBorroAntesDelSiNoPasaNada() {
        val c = Conversacion()
        c.di("Cambia la cita del dentista para el viernes")
        app.datos = app.datos.copy(recordatorios = app.datos.recordatorios.filterNot { it.id == 101L })
        assertEquals("No encontré ningún recordatorio de «dentista».", c.di("sí"))
        sinLlamadas()
    }

    @Test
    fun siFallaLaEscrituraNoDiceListo() {
        val c = Conversacion()
        c.di("Elimina el recordatorio del dentista")
        app.fallar = true
        assertEquals(VoiceResponse.FALLO, c.di("sí"))
        assertNull(c.ctx.eliminado)
    }

    @Test
    fun unMedicamentoNoSeBorraComoRecordatorio() {
        val c = Conversacion()
        c.di("¿Cada cuánto tomo la metformina?")
        // "Bórralo" se refiere al medicamento: se propone eliminar ese medicamento, nunca un recordatorio.
        assertEquals(
            "Voy a eliminar Metformina 850 mg de tus medicamentos. Se cancelarán sus alarmas y su historial se conserva. ¿Confirmas?",
            c.di("Bórralo")
        )
        sinLlamadas()
        c.di("sí")
        assertEquals(listOf("eliminarMedicamento:${metformina.id}"), app.llamadas)
        assertEquals(recordatorios(), recordatorios)
    }
}
