package com.example.unsuspiro.asistente

import com.example.unsuspiro.AlarmScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Eliminar por voz: un medicamento (con nombre y dosis a la vista, siempre con "sí"), el único
 * recordatorio sin tener que decir cuál, y todos los recordatorios con una sola confirmación y
 * "deshazlo".
 */
class AccionesEliminarTest : PruebaAcciones() {

    private val PROPUESTA_LOSARTAN =
        "Voy a eliminar Losartán 50 mg de tus medicamentos. Se cancelarán sus alarmas y su historial se conserva. ¿Confirmas?"

    // ── Medicamentos ─────────────────────────────────────────────────────────────────────────

    @Test
    fun eliminarUnMedicamentoPorNombre() {
        val c = Conversacion()
        assertEquals(PROPUESTA_LOSARTAN, c.di("Elimina el losartán"))
        // Ni "vale" ni "gracias" bastan para borrar.
        assertEquals(PROPUESTA_LOSARTAN, c.di("vale"))
        assertEquals(PROPUESTA_LOSARTAN, c.di("gracias"))
        sinLlamadas()
        assertEquals("Listo, eliminé Losartán 50 mg de tus medicamentos.", c.di("sí"))
        assertEquals(listOf("eliminarMedicamento:${losartan.id}"), app.llamadas)
        // Los demás medicamentos, el historial y los recordatorios no cambian.
        assertEquals(listOf(metformina, ibuprofeno), app.datos.medicamentos)
        assertEquals(historial(), app.datos.historial)
        assertEquals(recordatorios(), recordatorios)
        // Ya no tiene alarmas.
        val tomas = AlarmScheduler.tomasAProgramar(app.datos.medicamentos, app.datos.tomadas, c.en)
        assertTrue(tomas.none { it.medicamento.id == losartan.id })
        // Un "sí" más no borra otra cosa, y "deshazlo" no recupera un recordatorio por error.
        c.di("sí")
        assertEquals(VoiceResponse.NADA_QUE_DESHACER, c.di("deshazlo"))
        assertEquals(1, app.llamadas.size)
    }

    @Test
    fun medicamentoQueNoExisteNoBorraNada() {
        val c = Conversacion()
        assertEquals("No encontré «Acetaminofén» entre tus medicamentos.", c.di("Elimina acetaminofén"))
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun unicoMedicamentoSinDecirCualSePropone() {
        app.datos = app.datos.copy(medicamentos = listOf(losartan))
        val c = Conversacion()
        assertEquals(PROPUESTA_LOSARTAN, c.di("Elimina el medicamento"))
        c.di("sí")
        assertEquals(listOf("eliminarMedicamento:${losartan.id}"), app.llamadas)
    }

    @Test
    fun variosSinDecirCualPreguntaYSeEligePorOrden() {
        val c = Conversacion()
        assertEquals(
            "Tienes varios medicamentos: Losartán 50 mg, Metformina 850 mg e Ibuprofeno 400 mg. ¿Cuál quieres eliminar?",
            c.di("Elimina el medicamento")
        )
        // Un "sí" no elige ninguno.
        c.di("sí")
        sinLlamadas()
        assertEquals(
            "Voy a eliminar Metformina 850 mg de tus medicamentos. Se cancelarán sus alarmas y su historial se conserva. ¿Confirmas?",
            c.di("el segundo")
        )
        c.di("sí")
        assertEquals(listOf("eliminarMedicamento:${metformina.id}"), app.llamadas)
    }

    @Test
    fun variosSinDecirCualSeEligePorNombreYSePuedeCancelar() {
        val c = Conversacion()
        c.di("Quiero eliminar un medicamento")
        assertTrue(c.di("el ibuprofeno").startsWith("Voy a eliminar Ibuprofeno 400 mg"))
        assertEquals(VoiceResponse.SIN_CAMBIOS, c.di("no"))
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun todosMisMedicamentosNuncaSeBorranDeUnaVez() {
        val c = Conversacion()
        assertTrue(c.di("Borra todos mis medicamentos").endsWith("¿Cuál quieres eliminar?"))
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun siElMedicamentoCambiaAntesDelSiNoSeBorra() {
        val c = Conversacion()
        assertEquals(PROPUESTA_LOSARTAN, c.di("Elimina el losartán"))
        // Entre la propuesta y el "sí" cambió su dosis en la pantalla.
        app.datos = app.datos.copy(medicamentos = app.datos.medicamentos.map { if (it.id == losartan.id) it.copy(dosis = "100 mg") else it })
        assertEquals(VoiceResponse.CAMBIO_ALGO, c.di("sí"))
        sinLlamadas()
    }

    @Test
    fun eliminarMedicamentoNoTocaLosRecordatoriosConElMismoNombre() {
        val c = Conversacion()
        c.di("Borra el ibuprofeno")
        c.di("sí")
        assertEquals(listOf("eliminarMedicamento:${ibuprofeno.id}"), app.llamadas)
        assertEquals(recordatorios(), recordatorios)
    }

    // ── Un solo recordatorio ─────────────────────────────────────────────────────────────────

    @Test
    fun unicoRecordatorioSinDecirCualSeProponeDirecto() {
        for (frase in listOf("Elimina el recordatorio", "Elimina recordatorio", "Borra mi recordatorio")) {
            prepararApp()
            app.datos = app.datos.copy(recordatorios = recordatorios().take(1))
            val c = Conversacion()
            assertEquals(frase, "Voy a eliminar la cita «cita con el dentista» de mañana a las 3 de la tarde. ¿Confirmas?", c.di(frase))
            sinLlamadas()
            assertEquals("Listo, eliminé «cita con el dentista». Si fue un error, di «deshazlo».", c.di("sí"))
            assertEquals(listOf("eliminar:101"), app.llamadas)
            // Y se puede deshacer.
            c.di("deshazlo")
            c.di("sí")
            assertEquals(listOf("eliminar:101", "restaurar:101"), app.llamadas)
        }
    }

    @Test
    fun variosRecordatoriosSinDecirCualLosListaYPregunta() {
        val c = Conversacion()
        val r = c.di("Elimina el recordatorio")
        assertTrue(r, r.startsWith("Encontré varios: «llamar a mamá»") && r.endsWith("¿Cuál?"))
        c.di("sí")
        sinLlamadas()
        assertTrue(c.di("el de pagar la luz").startsWith("Voy a eliminar el recordatorio «pagar la luz»"))
        c.di("sí")
        assertEquals(listOf("eliminar:102"), app.llamadas)
    }

    @Test
    fun sinRecordatoriosLoDice() {
        app.datos = app.datos.copy(recordatorios = emptyList())
        assertEquals("No tienes recordatorios guardados.", responde("Elimina el recordatorio"))
        sinLlamadas()
    }

    @Test
    fun siAparecioOtroRecordatorioAntesDelSiNoSeBorra() {
        app.datos = app.datos.copy(recordatorios = recordatorios().take(1))
        val c = Conversacion()
        c.di("Elimina el recordatorio")
        // Se agregó otro desde la pantalla: ya no es "el único".
        app.datos = app.datos.copy(recordatorios = recordatorios().take(2))
        assertEquals(VoiceResponse.CAMBIO_ALGO, c.di("sí"))
        sinLlamadas()
    }

    // ── Todos los recordatorios ──────────────────────────────────────────────────────────────

    @Test
    fun eliminarTodosConUnaSolaConfirmacionYDeshacer() {
        val c = Conversacion()
        val propuesta = c.di("Elimina todos los recordatorios")
        assertEquals(
            "Voy a eliminar tus 4 recordatorios: «llamar a mamá» hoy a las 9 de la mañana, «cita con el dentista» mañana a las 3 de la tarde, " +
                "«pagar la luz» el viernes a las 6 de la tarde y «control de presión» el 2 de diciembre a las 9 de la mañana. ¿Confirmas?",
            propuesta
        )
        assertEquals(propuesta, c.di("gracias"))
        assertEquals(propuesta, c.di("vale"))
        sinLlamadas()
        assertEquals("Listo, eliminé tus 4 recordatorios. Si fue un error, di «deshazlo».", c.di("sí"))
        assertEquals(listOf("eliminar:103", "eliminar:101", "eliminar:102", "eliminar:104"), app.llamadas)
        assertTrue(recordatorios.isEmpty())
        // Los medicamentos no se tocan.
        assertEquals(medicamentos(), app.datos.medicamentos)

        // "Deshazlo": vuelven los que todavía no pasaron (igual que al deshacer uno) y se avisa del que no.
        assertEquals(
            "Uno ya pasó y no se puede recuperar. ¿Recupero los 3 recordatorios: «cita con el dentista» mañana a las 3 de la tarde, " +
                "«pagar la luz» el viernes a las 6 de la tarde y «control de presión» el 2 de diciembre a las 9 de la mañana?",
            c.di("deshazlo")
        )
        c.di("vale")
        assertEquals(4, app.llamadas.size)
        assertEquals("Listo, recuperé 3 recordatorios.", c.di("sí"))
        assertEquals(recordatorios().filter { it.id != 103L }.toSet(), recordatorios.toSet())
        // Un segundo "sí" no repite nada.
        c.di("sí")
        assertEquals(7, app.llamadas.size)
    }

    @Test
    fun noCancelaEliminarTodos() {
        val c = Conversacion()
        c.di("Borra todos mis recordatorios")
        assertEquals(VoiceResponse.SIN_CAMBIOS, c.di("no"))
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun todasMisCitasSoloBorraLasCitas() {
        val c = Conversacion()
        assertEquals(
            "Voy a eliminar tus 2 citas: «cita con el dentista» mañana a las 3 de la tarde y «control de presión» el 2 de diciembre a las 9 de la mañana. ¿Confirmas?",
            c.di("Borra todas mis citas")
        )
        c.di("sí")
        assertEquals(listOf("eliminar:101", "eliminar:104"), app.llamadas)
        assertEquals(setOf(102L, 103L), recordatorios.map { it.id }.toSet())
    }

    @Test
    fun siLaListaCambiaAntesDelSiNoSeBorraNinguno() {
        val c = Conversacion()
        c.di("Elimina todos los recordatorios")
        app.datos = app.datos.copy(recordatorios = recordatorios().drop(1))
        assertEquals(VoiceResponse.CAMBIO_ALGO, c.di("sí"))
        sinLlamadas()
    }

    @Test
    fun todosSinRecordatoriosLoDice() {
        app.datos = app.datos.copy(recordatorios = emptyList())
        assertEquals("No tienes recordatorios guardados.", responde("Elimina todos los recordatorios"))
        sinLlamadas()
    }
}
