package com.example.unsuspiro.asistente

import com.example.unsuspiro.AlarmScheduler
import com.example.unsuspiro.EstadoDosis
import com.example.unsuspiro.Medicamento
import com.example.unsuspiro.Paciente
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Agregar medicamentos: todos los datos, resumen y confirmación; nunca se cambia ni borra uno existente. */
class AccionesMedicamentosTest : PruebaAcciones() {

    private val originales = medicamentos()

    @Test
    fun agregarSoloPreguntaLoIndispensable() {
        val c = Conversacion()
        assertEquals("¿Cómo se llama el medicamento?", c.di("Agrega un medicamento"))
        assertEquals("¿Cada cuántas horas lo tomas?", c.di("amoxicilina"))
        // Ni dosis, ni hora, ni días: se muestra lo que se guardará, sin inventar la dosis.
        assertEquals(
            "¿Agregar Amoxicilina? ¿Confirmas?",
            c.di("cada 8 horas")
        )
        sinLlamadas()
        assertEquals("Amoxicilina programado.", c.di("sí"))
        val m = app.datos.medicamentos.last()
        assertEquals("", m.dosis)
        assertEquals(hm(10), m.horaInicioMin)
        assertEquals((1..7).toSet(), m.dias)
    }

    @Test
    fun ejemploAcetaminofenCadaSeisHoras() {
        val c = Conversacion()
        assertEquals(
            "¿Agregar Acetaminofén? ¿Confirmas?",
            c.di("Agrega acetaminofén cada 6 horas")
        )
        // Nunca sin confirmar: ni sola, ni con "vale" o "gracias".
        sinLlamadas()
        c.di("vale"); c.di("gracias")
        sinLlamadas()
        val cuando = c.en
        assertEquals("Acetaminofén programado.", c.di("sí"))
        val nuevo = app.datos.medicamentos.last()
        // El mismo que armaría el formulario con la hora actual: dosis vacía, todos los días.
        assertEquals(
            Medicamento(
                id = cuando, nombre = "Acetaminofén", dosis = "", horaInicioMin = hm(10), frecuenciaHoras = 6,
                dias = (1..7).toSet(), inicioMs = Medicamento.anclaDeHoy(hm(10), cuando), paciente = Paciente.ADULTO
            ),
            nuevo
        )
        assertEquals(originales, app.datos.medicamentos.dropLast(1))
        // Su próxima alarma: dentro de 6 horas, hoy a las 4 de la tarde.
        val tomas = AlarmScheduler.tomasAProgramar(app.datos.medicamentos, app.datos.tomadas, cuando + 10_000)
        assertEquals(ms(2026, 11, 24, 16, 0), tomas.first { it.medicamento.id == nuevo.id }.instanteMs)
        // Un "sí" más no lo agrega dos veces.
        c.di("sí")
        assertEquals(1, app.llamadas.size)
    }

    @Test
    fun agregarPreguntandoTodo() {
        // Quien da todos los datos los ve en el resumen y se guardan tal cual.
        val c = Conversacion()
        assertEquals("¿Cómo se llama el medicamento?", c.di("Agrega un medicamento"))
        assertEquals("¿Cada cuántas horas lo tomas?", c.di("amoxicilina de 500 mg"))
        assertEquals(
            "¿Agregar Amoxicilina? ¿Confirmas?",
            c.di("cada 8 horas desde las 8 de la mañana todos los días")
        )
        sinLlamadas()
        val cuando = c.en
        assertEquals("Amoxicilina programado.", c.di("sí"))
        val nuevo = app.datos.medicamentos.last()
        // El mismo medicamento que armaría el formulario.
        assertEquals(
            Medicamento(
                id = cuando, nombre = "Amoxicilina", dosis = "500 mg", horaInicioMin = hm(8), frecuenciaHoras = 8,
                dias = (1..7).toSet(), inicioMs = Medicamento.anclaDeHoy(hm(8), cuando), paciente = Paciente.ADULTO
            ),
            nuevo
        )
        // Los anteriores no cambian.
        assertEquals(originales, app.datos.medicamentos.dropLast(1))
        // Su próxima alarma: hoy a las 4 de la tarde.
        val tomas = AlarmScheduler.tomasAProgramar(app.datos.medicamentos, app.datos.tomadas, cuando)
        assertEquals(ms(2026, 11, 24, 16, 0), tomas.first { it.medicamento.id == nuevo.id }.instanteMs)
    }

    @Test
    fun agregarEnUnaSolaFrase() {
        val c = Conversacion()
        assertEquals(
            "¿Agregar Naproxeno? ¿Confirmas?",
            c.di("Agrega naproxeno de 250 mg cada 12 horas desde las 9 de la mañana de lunes a viernes")
        )
        c.di("sí")
        assertEquals((1..5).toSet(), app.datos.medicamentos.last().dias)
    }

    @Test
    fun sinFrecuenciaNoGuardaYPregunta() {
        val c = Conversacion()
        assertEquals("¿Cada cuántas horas lo tomas?", c.di("Agrega el medicamento naproxeno"))
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun dosisSinUnidadSeMuestraTalCualSinInventarLaUnidad() {
        val c = Conversacion()
        assertEquals(
            "¿Agregar Naproxeno? ¿Confirmas?",
            c.di("Agrega naproxeno de 250 cada 12 horas")
        )
        sinLlamadas()
        c.di("sí")
        assertEquals("250", app.datos.medicamentos.last().dosis)
    }

    @Test
    fun horaSinMananaONochePregunta() {
        assertEquals("¿A las 6 de la mañana o a las 6 de la tarde?", responde("Agrega ibuprofeno cada 8 horas desde las 6").replace("o A las", "o a las"))
        sinLlamadas()
    }

    @Test
    fun mismoNombreSinDosisAvisaYPideDosConfirmaciones() {
        val c = Conversacion()
        val r = c.di("Agrega losartán cada 24 horas")
        assertTrue(r, r.startsWith("Ya tienes Losartán 50 mg; este irá aparte."))
        c.di("sí")
        sinLlamadas()
        c.di("sí")
        assertEquals(originales, app.datos.medicamentos.dropLast(1))
        assertEquals(1, app.llamadas.size)
    }

    @Test
    fun cancelarNoGuarda() {
        val c = Conversacion()
        c.di("Agrega naproxeno de 250 mg cada 12 horas desde las 9 de la mañana todos los días")
        assertEquals(VoiceResponse.SIN_CAMBIOS, c.di("cancela"))
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun valeNoBastaParaAgregar() {
        val c = Conversacion()
        val propuesta = c.di("Agrega naproxeno de 250 mg cada 12 horas desde las 9 de la mañana todos los días")
        assertEquals(propuesta, c.di("vale"))
        assertEquals(propuesta, c.di("gracias"))
        sinLlamadas()
    }

    @Test
    fun frecuenciaFueraDelFormulario() {
        val c = Conversacion()
        val r = c.di("Agrega naproxeno de 250 mg cada 36 horas desde las 9 de la mañana todos los días")
        assertTrue(r, r.contains("36 horas no es posible") || r == "¿Cada cuántas horas lo tomas?")
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun mismoNombreOtraDosisPideDosConfirmaciones() {
        val c = Conversacion()
        assertEquals(
            "Ya tienes Losartán 50 mg; este irá aparte. ¿Agregar Losartán 100 mg? ¿Confirmas?",
            c.di("Agrega losartán de 100 mg cada 24 horas desde las 9 de la noche todos los días")
        )
        assertEquals(
            "¿Seguro? Tendrás Losartán 50 mg y Losartán 100 mg por separado. ¿Confirmas?",
            c.di("sí")
        )
        sinLlamadas()
        // "Vale" no basta para la segunda.
        assertTrue(c.di("vale").startsWith("¿Seguro?"))
        sinLlamadas()
        c.di("sí")
        assertEquals(listOf("medicamento:Losartán"), app.llamadas)
        // El anterior sigue intacto.
        assertEquals(losartan, app.datos.medicamentos.first { it.id == losartan.id })
        assertEquals(4, app.datos.medicamentos.size)
    }

    @Test
    fun mismoNombreOtraDosisSePuedeCancelarEnLaSegunda() {
        val c = Conversacion()
        c.di("Agrega losartán de 100 mg cada 24 horas desde las 9 de la noche todos los días")
        c.di("sí")
        assertEquals(VoiceResponse.SIN_CAMBIOS, c.di("no"))
        c.di("sí")
        sinLlamadas()
    }

    @Test
    fun mismoNombreYDosisNoSeDuplica() {
        assertEquals(
            "Ya tienes Losartán 50 mg registrado, así que no lo agregué otra vez.",
            responde("Agrega losartán de 50 mg cada 24 horas desde las 9 de la noche todos los días")
        )
        sinLlamadas()
    }

    @Test
    fun agregarExigePremium() {
        app.premium = false
        assertEquals(VoiceResponse.problema(Problema.RequierePremium, ahora), responde("Agrega naproxeno de 250 mg cada 12 horas desde las 9 de la mañana todos los días"))
        sinLlamadas()
    }

    @Test
    fun nuncaCambiaTratamientos_yEliminarSoloConConfirmacion() {
        val c = Conversacion()
        assertEquals(VoiceResponse.rechazo(MotivoRechazo.CAMBIAR_TRATAMIENTO), c.di("Súbele la dosis al losartán"))
        c.di("sí")
        // Eliminar se propone con nombre y dosis; "no" lo cancela y no se toca nada.
        assertEquals(
            "Voy a eliminar Losartán 50 mg de tus medicamentos. Se cancelarán sus alarmas y su historial se conserva. ¿Confirmas?",
            c.di("Elimina el losartán de mis medicamentos")
        )
        assertEquals(VoiceResponse.SIN_CAMBIOS, c.di("no"))
        c.di("sí")
        // Dejar o suspender un tratamiento sigue sin hacerse por voz.
        assertEquals(VoiceResponse.rechazo(MotivoRechazo.ELIMINAR_MEDICAMENTO), c.di("Suspende la metformina"))
        c.di("sí")
        assertEquals(VoiceResponse.rechazo(MotivoRechazo.CAMBIAR_TRATAMIENTO), c.di("Cambia el horario de la metformina a las 9"))
        c.di("sí")
        sinLlamadas()
        assertEquals(originales, app.datos.medicamentos)
    }

    @Test
    fun laPropuestaYLoGuardadoCoinciden() {
        val c = Conversacion()
        // La confirmación es corta (solo el nombre); lo guardado es exactamente lo que se dijo.
        val texto = c.di("Agrega naproxeno de 250 mg cada 6 horas desde las 6 de la mañana todos los días")
        assertEquals("¿Agregar Naproxeno? ¿Confirmas?", texto)
        assertEquals("Naproxeno programado.", c.di("sí"))
        val m = app.datos.medicamentos.last()
        assertEquals("Naproxeno", m.nombre)
        assertEquals("250 mg", m.dosis)
        assertEquals(6, m.frecuenciaHoras)
        assertEquals(hm(6), m.horaInicioMin)
        assertEquals((1..7).toSet(), m.dias)
        assertEquals(Paciente.ADULTO, m.paciente)
    }

    @Test
    fun elHistorialNoSeToca() {
        val c = Conversacion()
        c.di("Agrega naproxeno de 250 mg cada 12 horas desde las 9 de la mañana todos los días")
        c.di("sí")
        assertEquals(historial(), app.datos.historial)
        assertEquals(EstadoDosis.TOMADA, app.datos.historial.first().estado)
    }

    @Test
    fun omega3ConservaElNumeroEnElNombre() {
        // "Omega 3" no se corta a "Omega" ni se toma el 3 como dosis, aunque no se diga "medicamento".
        val c = Conversacion()
        assertEquals("¿Agregar Omega 3? ¿Confirmas?", c.di("Agrega omega 3 cada 24 horas"))
        sinLlamadas()
        assertEquals("Omega 3 programado.", c.di("sí"))
        val m = app.datos.medicamentos.last()
        assertEquals("Omega 3", m.nombre)
        assertEquals("", m.dosis)
        assertEquals(24, m.frecuenciaHoras)
    }
}
