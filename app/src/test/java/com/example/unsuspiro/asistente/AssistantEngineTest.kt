package com.example.unsuspiro.asistente

import com.example.unsuspiro.asistente.Accion.*
import com.example.unsuspiro.asistente.Comprension.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Conversaciones de varios turnos y reglas de seguridad. "Ahora": martes 24/11/2026 10:00. */
class AssistantEngineTest : PruebaAsistente() {

    /** Una conversación: cada frase usa el contexto que dejó la anterior. */
    private inner class Charla(var ctx: ConversationContext = ConversationContext.VACIO, var en: Long = ahora) {
        fun di(t: String): Comprension {
            val r = AssistantEngine.procesar(t, en, ctx)
            ctx = r.contexto
            en += 5_000
            return r.comprension
        }
    }

    private inline fun <reified T> Comprension.como(): T = this as? T ?: run { fail("Esperaba ${T::class.simpleName}: $this"); error("") }

    private fun Comprension.pregunta(): TipoPregunta = como<Preguntar>().pregunta.tipo

    // ── Crear recordatorios ──────────────────────────────────────────────────────────────────

    @Test
    fun pideLoQueFaltaPasoAPaso() {
        val c = Charla()
        val r1 = c.di("Recuérdame llamar a Juan").como<Preguntar>()
        assertEquals(TipoPregunta.FECHA, r1.pregunta.tipo)
        assertEquals("llamar a Juan", (r1.borrador as CrearRecordatorio).descripcion)

        val r2 = c.di("mañana a las 8").como<Preguntar>()
        assertEquals(TipoPregunta.AM_PM, r2.pregunta.tipo)
        assertEquals(listOf(hm(8), hm(20)), r2.pregunta.opcionesMinuto)

        val r3 = c.di("de la noche").como<Ejecutar>()
        val a = r3.accion as CrearRecordatorio
        assertEquals("llamar a Juan", a.descripcion)
        assertEquals(ms(2026, 11, 25, 20, 0), a.momento!!.instanteMs())
        assertNull(c.ctx.pendiente)
        assertEquals("llamar a Juan", c.ctx.ultimaMencion!!.descripcion)
    }

    @Test
    fun noUnaRespuestaQueCorrigeNoCancela() {
        val c = Charla()
        c.di("Recuérdame llamar a Juan mañana a las 8")
        val r = c.di("No, de la noche").como<Ejecutar>()
        assertEquals(ms(2026, 11, 25, 20, 0), (r.accion as CrearRecordatorio).momento!!.instanteMs())
    }

    @Test
    fun completoYPedidoSeEjecutaSinPreguntar() {
        val r = procesar("Recuérdame llamar a Juan mañana a las 4 de la tarde").comprension.como<Ejecutar>()
        assertEquals(ms(2026, 11, 25, 16, 0), (r.accion as CrearRecordatorio).momento!!.instanteMs())
    }

    @Test
    fun soloLaHoraEsHoySiTodaviaNoPasa() {
        val r = procesar("Recuérdame llamar a Juan a las 3 de la tarde").comprension.como<Ejecutar>()
        assertEquals(ms(2026, 11, 24, 15, 0), (r.accion as CrearRecordatorio).momento!!.instanteMs())
    }

    @Test
    fun unaHoraQueYaPasoSePregunta() {
        val c = Charla()
        assertEquals(TipoPregunta.FECHA_PASADA, c.di("Recuérdame llamar a Juan hoy a las 8 de la mañana").pregunta())
        val r = c.di("mañana").como<Ejecutar>()
        assertEquals(ms(2026, 11, 25, 8, 0), (r.accion as CrearRecordatorio).momento!!.instanteMs())
    }

    @Test
    fun unDiaSinHoraPreguntaLaHora() {
        val c = Charla()
        assertEquals(TipoPregunta.HORA, c.di("Recuérdame pagar el arriendo el viernes").pregunta())
        assertEquals(TipoPregunta.AM_PM, c.di("a las 10").pregunta())
        val r = c.di("de la mañana").como<Ejecutar>()
        assertEquals(ms(2026, 11, 27, 10, 0), (r.accion as CrearRecordatorio).momento!!.instanteMs())
    }

    @Test
    fun elJuevesDichoUnJuevesSePregunta() {
        val jueves = ms(2026, 11, 26, 10, 0)
        val c = Charla(en = jueves)
        val p = c.di("Recuérdame ir al banco el jueves a las 3 de la tarde").como<Preguntar>()
        assertEquals(TipoPregunta.DIA_SEMANA, p.pregunta.tipo)
        assertEquals(listOf(dia(26), dia(3, 12)), p.pregunta.opcionesDia)
        val r = c.di("el de la próxima semana").como<Ejecutar>()
        assertEquals(ms(2026, 12, 3, 15, 0), (r.accion as CrearRecordatorio).momento!!.instanteMs())
    }

    @Test
    fun sinOrdenExplicitaSeConfirmaAntesDeCrear() {
        val c = Charla()
        val conf = c.di("Comprar pan mañana a las 7 de la mañana").como<Confirmar>()
        assertEquals("comprar pan", (conf.accion as CrearRecordatorio).descripcion)
        // Para crear basta un "ok".
        val r = c.di("ok").como<Ejecutar>()
        assertTrue(r.confirmada)
    }

    @Test
    fun repeticionSemanal() {
        val r = procesar("Recuérdame sacar la basura todos los martes y jueves a las 7 de la noche").comprension.como<Ejecutar>()
        val a = r.accion as CrearRecordatorio
        assertEquals(Repeticion.Semanal(setOf(2, 4)), a.repeticion)
        assertEquals(ms(2026, 11, 24, 19, 0), a.momento!!.instanteMs())
    }

    @Test
    fun repeticionCuyoPrimerDiaEsOtraSemana() {
        // Hoy es martes: el primer lunes es el 30.
        val a = procesar("Recuérdame sacar el reciclaje cada lunes a las 8 de la mañana").comprension
            .como<Ejecutar>().accion as CrearRecordatorio
        assertEquals(ms(2026, 11, 30, 8, 0), a.momento!!.instanteMs())
    }

    @Test
    fun recordatorioDeTomarUnaPastillaNoAgregaUnMedicamento() {
        val r = procesar("Recuérdame tomar la pastilla a las 9 de la noche").comprension.como<Ejecutar>()
        assertTrue(r.accion is CrearRecordatorio)
    }

    // ── Consultas y contexto ─────────────────────────────────────────────────────────────────

    @Test
    fun yDespuesQueTengoSigueLaMismaConsulta() {
        val c = Charla()
        val a = c.di("¿Qué tengo pendiente mañana?").como<Ejecutar>().accion as ConsultarRecordatorios
        assertEquals(Rango(manana, dia(26), TipoRango.DIA), a.rango)
        assertTrue(a.soloPendientes)
        val s1 = c.di("¿Y después qué tengo?").como<Ejecutar>().accion as ContinuarConsulta
        assertEquals(a, s1.anterior)
        assertEquals(1, s1.pagina)
        assertEquals(2, (c.di("¿qué más?").como<Ejecutar>().accion as ContinuarConsulta).pagina)
    }

    @Test
    fun yElViernesRepiteLaConsultaParaOtroDia() {
        val c = Charla()
        c.di("¿Qué tengo mañana?")
        val a = c.di("¿Y el viernes?").como<Ejecutar>().accion as ConsultarRecordatorios
        assertEquals(dia(27), a.rango!!.desdeMs)
    }

    @Test
    fun yMananaSigueHablandoDeMedicamentos() {
        val c = Charla()
        c.di("¿Qué medicamentos tengo pendientes hoy?")
        val a = c.di("¿y mañana?").como<Ejecutar>().accion as TomasPendientes
        assertEquals(manana, a.rango!!.desdeMs)
    }

    @Test
    fun yDespuesSinConsultaPreguntaQueConsultar() {
        assertEquals(TipoPregunta.QUE_CONSULTAR, procesar("¿Y después?").comprension.pregunta())
    }

    // ── Cambiar y eliminar con contexto ──────────────────────────────────────────────────────

    @Test
    fun pasaloParaElViernesYCambialoParaLasOcho() {
        val c = Charla()
        c.di("Recuérdame llamar a Juan mañana a las 4 de la tarde")

        val mover = c.di("Pásalo para el viernes").como<Confirmar>().accion as CambiarFecha
        assertEquals("llamar a Juan", (mover.objetivo as Referencia.Elemento).mencion.descripcion)
        assertEquals(dia(27), mover.momento!!.diaMs)

        // Corrección antes de confirmar: la hora sin "mañana/noche" se pregunta.
        assertEquals(TipoPregunta.AM_PM, c.di("Cámbialo para las ocho").pregunta())
        val conf = c.di("de la mañana").como<Confirmar>().accion as CambiarFecha
        assertEquals(ms(2026, 11, 27, 8, 0), conf.momento!!.instanteMs())

        val r = c.di("sí").como<Ejecutar>()
        assertTrue(r.confirmada)
        assertEquals(ms(2026, 11, 27, 8, 0), c.ctx.ultimaMencion!!.instanteMs)
    }

    @Test
    fun atrasaloUnaHoraEsUnDesplazamiento() {
        val a = procesar("Atrásalo una hora", ctxConRecordatorio()).comprension.como<Confirmar>().accion as CambiarFecha
        assertEquals(60, a.desplazamientoMin)
        assertNull(a.momento)
    }

    @Test
    fun eliminarPideConfirmacionYUnSiClaro() {
        val c = Charla(ctxConRecordatorio())
        val e = c.di("Elimina ese recordatorio").como<Confirmar>().accion as Eliminar
        assertEquals(7L, (e.objetivo as Referencia.Elemento).mencion.id)
        // "Ok" y "gracias" no bastan para borrar: se vuelve a preguntar.
        c.di("ok").como<Confirmar>()
        c.di("gracias").como<Confirmar>()
        assertTrue(c.di("sí").como<Ejecutar>().confirmada)
        assertNull(c.ctx.ultimaMencion)
    }

    @Test
    fun mejorNoCancela() {
        val c = Charla(ctxConRecordatorio())
        c.di("Bórralo")
        assertEquals(Cancelada, c.di("Mejor no"))
        assertNull(c.ctx.pendiente)
    }

    @Test
    fun eliminaEseSinContextoPreguntaCual() {
        val c = Charla()
        assertEquals(TipoPregunta.CUAL_RECORDATORIO, c.di("Elimina ese").pregunta())
        val e = c.di("el de estudiar").como<Confirmar>().accion as Eliminar
        assertEquals(Referencia.Texto("estudiar"), e.objetivo)
    }

    @Test
    fun elSegundoDeLaUltimaLista() {
        val lista = listOf(
            Mencion(TipoElemento.RECORDATORIO, "estudiar", 1L),
            Mencion(TipoElemento.RECORDATORIO, "pagar la luz", 2L)
        )
        val ctx = ConversationContext(instanteMs = ahora).conResultados(lista)
        val e = procesar("Borra el segundo", ctx).comprension.como<Confirmar>().accion as Eliminar
        assertEquals(2L, (e.objetivo as Referencia.Elemento).mencion.id)
        // Fuera de la lista: se pregunta cuál.
        assertEquals(TipoPregunta.CUAL_RECORDATORIO, procesar("Borra el quinto", ctx).comprension.pregunta())
    }

    @Test
    fun elDeEstudiarSeIdentificaEnLaLista() {
        val lista = listOf(
            Mencion(TipoElemento.RECORDATORIO, "estudiar inglés", 1L),
            Mencion(TipoElemento.RECORDATORIO, "pagar la luz", 2L)
        )
        val ctx = ConversationContext(instanteMs = ahora).conResultados(lista)
        val e = procesar("Elimina el recordatorio de estudiar", ctx).comprension.como<Confirmar>().accion as Eliminar
        assertEquals(1L, (e.objetivo as Referencia.Elemento).mencion.id)
    }

    @Test
    fun elContextoCaduca() {
        val c = Charla()
        c.di("Recuérdame llamar a Juan mañana a las 4 de la tarde")
        c.en += 3 * 60_000
        assertEquals(TipoPregunta.CUAL_RECORDATORIO, c.di("Bórralo").pregunta())
    }

    @Test
    fun cambiarElTexto() {
        val c = Charla(ctxConRecordatorio("comprar pan"))
        val a = c.di("En vez de pan pon leche").como<Confirmar>().accion as CambiarTexto
        assertEquals("leche", a.nuevoTexto)
        assertEquals("pan", a.reemplaza)
        c.di("sí")
        assertEquals("comprar leche", c.ctx.ultimaMencion!!.descripcion)
    }

    @Test
    fun cambiarSinDecirQueSePregunta() {
        val c = Charla(ctxConRecordatorio())
        val p = c.di("Cambia el recordatorio").como<Preguntar>()
        assertEquals(TipoPregunta.INTENCION, p.pregunta.tipo)
        assertEquals(TipoPregunta.NUEVA_FECHA, c.di("la fecha").pregunta())
        val a = c.di("para el jueves").como<Confirmar>().accion as CambiarFecha
        assertEquals(dia(26), a.momento!!.diaMs)
    }

    @Test
    fun unaHoraSueltaPreguntaSiMoverOCrear() {
        val c = Charla(ctxConRecordatorio())
        val p = c.di("a las 9").como<Preguntar>()
        assertEquals(listOf(Intencion.REC_CAMBIAR_FECHA, Intencion.REC_CREAR), p.pregunta.opcionesIntencion)
        val p2 = c.di("muévelo").como<Preguntar>()
        assertEquals(TipoPregunta.AM_PM, p2.pregunta.tipo)
        assertTrue((p2.borrador as CambiarFecha).objetivo is Referencia.Elemento)
    }

    // ── Medicamentos ─────────────────────────────────────────────────────────────────────────

    @Test
    fun agregarUnMedicamentoPideCadaDatoYConfirma() {
        val c = Charla()
        assertEquals(TipoPregunta.MED_NOMBRE, c.di("Agrega un medicamento").pregunta())
        // Solo lo indispensable: nombre y frecuencia. Dosis, hora y días no se piden.
        assertEquals(TipoPregunta.MED_FRECUENCIA, c.di("ibuprofeno de 400 miligramos").pregunta())
        val conf = c.di("cada 8 horas").como<Confirmar>().accion as AgregarMedicamento
        // El motor no inventa nada: lo no dicho sigue vacío (los valores del formulario se aplican al planear).
        assertEquals(DatosMedicamento(nombre = "Ibuprofeno", dosis = "400 miligramos", frecuenciaHoras = 8), conf.datos)
        // Para guardar un medicamento no basta un "ok".
        c.di("ok").como<Confirmar>()
        assertTrue(c.di("sí, guárdalo").como<Ejecutar>().confirmada)
    }

    @Test
    fun agregarConCasiTodoEnUnaFrase() {
        val c = Charla()
        val d = (c.di("Me recetaron amoxicilina de 500 mg cada 8 horas").como<Confirmar>().accion as AgregarMedicamento).datos
        assertEquals("Amoxicilina", d.nombre)
        assertEquals("500 mg", d.dosis)
        assertEquals(8, d.frecuenciaHoras)
        assertNull(d.horaInicio)
        assertNull(d.dias)
        // Una hora dudosa sí se pregunta.
        assertEquals(TipoPregunta.AM_PM, Charla().di("Agrega amoxicilina cada 8 horas desde las 7").pregunta())
    }

    @Test
    fun agregarConHorasFijasNoPideHoraDeInicio() {
        val c = Charla()
        val d = (c.di("Empiezo a tomar metformina de 850 mg a las 8 de la mañana y a las 8 de la noche de lunes a viernes").como<Confirmar>().accion as AgregarMedicamento).datos
        assertEquals(listOf(hm(8), hm(20)), d.horasFijas)
        assertEquals((1..5).toSet(), d.dias)
        assertNull(d.horaInicio)
    }

    @Test
    fun marcarUnaTomaSiempreSeConfirma() {
        val c = Charla()
        val conf = c.di("Ya me tomé el losartán").como<Confirmar>().accion as MarcarTomada
        assertEquals("Losartán", conf.nombre)
        c.di("vale").como<Confirmar>()
        assertTrue(c.di("sí").como<Ejecutar>().confirmada)
    }

    @Test
    fun marcarLaDeLasOcho() {
        val a = procesar("Ya me tomé la de las 8 de la mañana").comprension.como<Confirmar>().accion as MarcarTomada
        assertEquals(hm(8), a.momento!!.minuto)
        assertNull(a.nombre)
    }

    @Test
    fun infoSinNombrePreguntaCual() {
        val c = Charla()
        assertEquals(TipoPregunta.CUAL_MEDICAMENTO, c.di("Dame la información del medicamento").pregunta())
        val a = c.di("el omeprazol").como<Ejecutar>().accion as InfoMedicamento
        assertEquals("Omeprazol", a.nombre)
    }

    // ── Seguridad ────────────────────────────────────────────────────────────────────────────

    @Test
    fun nuncaCambiaUnTratamiento() {
        assertEquals(Rechazar(MotivoRechazo.CAMBIAR_TRATAMIENTO), procesar("Súbele la dosis al ibuprofeno").comprension)
        assertEquals(Rechazar(MotivoRechazo.CAMBIAR_TRATAMIENTO), procesar("Pasa el losartán para las 9 de la noche").comprension)
        // Eliminar un medicamento ya no se rechaza: se pide confirmación (y suspenderlo sigue rechazado).
        assertEquals(Confirmar(EliminarMedicamento("Ibuprofeno")), procesar("Borra el ibuprofeno").comprension)
        assertEquals(Rechazar(MotivoRechazo.ELIMINAR_MEDICAMENTO), procesar("Suspende el ibuprofeno").comprension)
        assertEquals(Rechazar(MotivoRechazo.CONSEJO_MEDICO), procesar("¿Puedo tomar ibuprofeno con alcohol?").comprension)
    }

    @Test
    fun borraloDespuesDeHablarDeUnMedicamentoPideConfirmarEseMedicamento() {
        val c = Charla()
        c.di("¿Cada cuánto tomo el losartán?")
        val a = c.di("Bórralo").como<Confirmar>().accion as EliminarMedicamento
        assertEquals("Losartán", a.nombre)
        c.di("¿Cada cuánto tomo el losartán?")
        assertEquals(Rechazar(MotivoRechazo.CAMBIAR_TRATAMIENTO), c.di("Pásalo para las 10 de la noche"))
    }

    @Test
    fun siSinNadaPendienteNoHaceNada() {
        assertEquals(NoEntendida, procesar("Sí").comprension)
        assertEquals(Cancelada, procesar("No").comprension)
    }

    @Test
    fun fueraDeTemaNoSeEntiende() {
        assertEquals(NoEntendida, procesar("Pon música").comprension)
        assertEquals(NoEntendida, procesar("").comprension)
    }

    @Test
    fun ruidoDuranteUnaPreguntaLaRepite() {
        val c = Charla()
        c.di("Recuérdame llamar a Juan")
        assertEquals(TipoPregunta.FECHA, c.di("blablá").pregunta())
        assertEquals(TipoPregunta.FECHA, c.di("gracias").pregunta())
    }

    @Test
    fun otraPeticionClaraDejaLaPendiente() {
        val c = Charla()
        c.di("Recuérdame llamar a Juan")
        val a = c.di("¿Qué tengo mañana?").como<Ejecutar>().accion
        assertTrue(a is ConsultarRecordatorios)
        assertNull(c.ctx.pendiente)
    }

    @Test
    fun dudaEntreDosIntencionesPregunta() {
        val r = procesar("Cambia el recordatorio", ctxConRecordatorio()).comprension.como<Preguntar>()
        assertEquals(TipoPregunta.INTENCION, r.pregunta.tipo)
        assertNull(r.borrador)
    }
}
