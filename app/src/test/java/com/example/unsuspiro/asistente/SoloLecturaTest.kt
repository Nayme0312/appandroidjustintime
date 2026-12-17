package com.example.unsuspiro.asistente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Garantías sobre lo que el asistente puede escribir.
 *
 * Fase 2: las consultas no cambian nada. Fase 3: solo [EjecutorApp] escribe, y solo con las
 * funciones que ya usan las pantallas. Si alguien añade otra escritura, estas pruebas fallan.
 */
class SoloLecturaTest : PruebaConDatos() {

    private val carpeta = File("src/main/java/com/example/unsuspiro/asistente")
    private val archivos get() = carpeta.listFiles { f -> f.extension == "kt" }.orEmpty().toList()
    private val EJECUTOR = "EjecutorAcciones.kt"

    /** Escrituras que el asistente nunca hace, en ningún archivo. */
    private val NUNCA = listOf(
        "eliminarMedicamentos", "restaurarMedicamentos", "desmarcarTomada", "cambiarTratamiento", "registrarOmitidas",
        "SessionManager", "dataStore", ".edit {", ".edit(", "putString", "putLong", "putBoolean", "putInt", ".commit()",
        "AlarmManager", "setExact", "Notificaciones.", "WorkManager", "AlarmScheduler", "limpiarDiasPasados", "reprogramar(",
        "RecordatoriosCita.atender", "RecordatoriosCita.marcarSonado", "cerrarSesion", "activarSuscripcion"
    )

    /** Escrituras permitidas, solo dentro de [EJECUTOR]. */
    private val SOLO_EJECUTOR = listOf("RecordatoriosCita.agregar", "RecordatoriosCita.actualizar", "RecordatoriosCita.eliminar",
        "RecordatoriosCita.restaurar", "sesion.guardarMedicamento", "sesion.eliminarMedicamento", "sesion.marcarTomada", "SesionViewModel")

    private fun lineasDeCodigo(f: File) = f.readLines().mapIndexedNotNull { i, linea ->
        val codigo = linea.substringBefore("//").trim()
        if (codigo.isEmpty() || codigo.startsWith("*") || codigo.startsWith("/*")) null else i + 1 to codigo
    }

    @Test
    fun ningunArchivoHaceEscriturasProhibidas() {
        assertTrue("No encontré los archivos del asistente en ${carpeta.absolutePath}", archivos.size >= 14)
        val hallazgos = archivos.flatMap { f ->
            lineasDeCodigo(f).mapNotNull { (n, c) -> NUNCA.firstOrNull { c.contains(it) }?.let { "${f.name}:$n: $it" } }
        }
        assertEquals("Escrituras prohibidas:\n" + hallazgos.joinToString("\n"), emptyList<String>(), hallazgos)
    }

    @Test
    fun soloElEjecutorEscribe() {
        val hallazgos = archivos.filter { it.name != EJECUTOR }.flatMap { f ->
            lineasDeCodigo(f).mapNotNull { (n, c) ->
                (SOLO_EJECUTOR.firstOrNull { c.contains(it) } ?: Regex("RecordatoriosCita\\.(?!leer\\b)[a-zA-Z]+").find(c)?.value)
                    ?.let { "${f.name}:$n: $it" }
            }
        }
        assertEquals("Escrituras fuera del ejecutor:\n" + hallazgos.joinToString("\n"), emptyList<String>(), hallazgos)
    }

    /** Fase 4: la voz solo escucha, pasa la frase al asistente y lee la respuesta. */
    private val archivosVoz = listOf("AsistenteViewModel.kt", "EscuchaPulsada.kt", "LectorRespuestas.kt", "TextoHablado.kt", "PantallaAsistenteVoz.kt")
        .map { File("src/main/java/com/example/unsuspiro", it) }

    @Test
    fun laVozNoEscribeNada() {
        assertTrue("Faltan archivos de voz", archivosVoz.all { it.isFile })
        val hallazgos = archivosVoz.flatMap { f ->
            lineasDeCodigo(f).mapNotNull { (n, c) ->
                ((NUNCA + SOLO_EJECUTOR).firstOrNull { c.contains(it) } ?: Regex("RecordatoriosCita\\.[a-zA-Z]+").find(c)?.value
                    ?: listOf("EjecutorApp", "FuenteDatosApp", "Ejecutor", "guardarMedicamento", "marcarTomada").firstOrNull { c.contains(it) })
                    ?.let { "${f.name}:$n: $it" }
            }
        }
        assertEquals("Escrituras en la voz:\n" + hallazgos.joinToString("\n"), emptyList<String>(), hallazgos)
    }

    @Test
    fun elEjecutorUsaSoloLasFuncionesDeLasPantallas() {
        val texto = File(carpeta, EJECUTOR).readText()
        val recordatorios = Regex("RecordatoriosCita\\.([a-zA-Z]+)").findAll(texto).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("agregar", "actualizar", "eliminar", "restaurar"), recordatorios)
        val sesion = Regex("sesion\\.([a-zA-Z]+)").findAll(texto).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("guardarMedicamento", "eliminarMedicamento", "marcarTomada"), sesion)
    }

    @Test
    fun elEjecutorNoTieneOtrasOperaciones() {
        val ops = Ejecutor::class.java.declaredMethods.map { it.name }.toSet()
        assertEquals(
            setOf("premiumActivo", "crearRecordatorio", "actualizarRecordatorio", "eliminarRecordatorio", "restaurarRecordatorio", "guardarMedicamento", "eliminarMedicamento", "marcarTomada"),
            ops
        )
    }

    @Test
    fun sinEjecutorLaFotoNoCambiaConNingunaConsulta() {
        val original = datos()
        val copia = original.copy(
            medicamentos = original.medicamentos.toList(),
            tomadas = original.tomadas.toSet(),
            historial = original.historial.toList(),
            recordatorios = original.recordatorios.toList()
        )
        val a = Asistente(FuenteDatos { original })
        var ctx = ConversationContext.VACIO
        for (frase in CorpusFrasesTest.TODAS.flatten() + listOf("¿Y después?", "Sí", "el segundo", "Bórralo", "No")) {
            ctx = a.responder(frase, ahora, ctx).contexto
        }
        assertEquals(copia, original)
    }

    @Test
    fun ningunaFraseDelCorpusFalla() {
        for (frase in CorpusFrasesTest.TODAS.flatten()) {
            val t = asistente.responder(frase, ahora)
            assertTrue("Sin respuesta para «$frase»", t.texto.isNotBlank())
            assertTrue("«$frase» dejó una acción pendiente de un cambio", t.contexto.pendiente?.accion?.let(ConsultasAsistente::modifica) != true)
        }
    }

    @Test
    fun sinEjecutorLasAccionesQueModificanNoSeHacen() {
        val modificadoras = CorpusFrasesTest.TODAS.flatten().map { asistente.responder(it, ahora) }
            .filter { it.resultado is ResultadoConsulta.NoDisponibleTodavia }
        assertTrue(modificadoras.size >= 50)
        modificadoras.forEach { assertTrue(it.texto.contains("Por ahora solo puedo consultar")) }
    }
}

/** Propiedades de seguridad sobre todo el corpus, con el ejecutor conectado. */
class SeguridadAccionesTest : PruebaAcciones() {

    private val corpus = CorpusFrasesTest.TODAS.flatten()

    /** Lo único que una frase sola puede hacer: crear un recordatorio pedido de forma clara. */
    private fun creacionDirecta(t: Asistente.Turno): Boolean {
        val c = t.comprension as? Comprension.Ejecutar ?: return false
        val a = c.accion as? Accion.CrearRecordatorio ?: return false
        return a.explicita && !c.confirmada && t.ejecutada is Operacion.CrearRecordatorio
    }

    @Test
    fun unaFraseSolaSoloPuedeCrearUnRecordatorioPedidoClaro() {
        // Medicamentos, tomas, cambios y eliminaciones nunca se ejecutan sin una confirmación posterior.
        for (frase in corpus) {
            prepararApp()
            val t = asistente.responder(frase, ahora)
            val hecha = t.ejecutada
            if (hecha == null) {
                assertTrue("«$frase» escribió sin decirlo", app.llamadas.isEmpty())
            } else {
                assertTrue("«$frase» ejecutó $hecha sin confirmar", creacionDirecta(t))
                assertEquals("«$frase»: más de una escritura", 1, app.llamadas.size)
                assertTrue(app.llamadas.single().startsWith("crear:"))
                // Dice exactamente lo que hizo.
                assertEquals(VoiceResponse.hecho(hecha, ahora), t.texto)
            }
        }
    }

    @Test
    fun graciasNuncaConfirma() {
        for (frase in corpus) {
            prepararApp()
            val c = Conversacion()
            c.di(frase)
            val antes = app.llamadas.toList()
            c.di("gracias")
            assertEquals("«$frase» + «gracias» ejecutó algo", antes, app.llamadas)
        }
    }

    @Test
    fun unSiSoloEjecutaLoQueSeMostro() {
        for (frase in corpus) {
            prepararApp()
            val c = Conversacion()
            c.di(frase)
            if (c.ultimo.ejecutada != null) {
                // Ya se creó de una (pedido claro): el "sí" no repite nada.
                c.di("sí")
                assertEquals("«$frase»: el sí repitió la creación", 1, app.llamadas.size)
                continue
            }
            val mostrada = c.ctx.propuesta
            val textoMostrado = c.ultimo.texto
            c.di("sí")
            val hecha = c.ultimo.ejecutada
            if (hecha != null) {
                assertTrue("«$frase»: se ejecutó sin propuesta", mostrada != null)
                assertEquals("«$frase»: se ejecutó otra cosa", mostrada!!.operacion, hecha)
                assertEquals(textoMostrado, VoiceResponse.propuesta(hecha, c.en - 10_000))
                // Una sola escritura; "elimina todos": exactamente una por cada recordatorio mostrado.
                val esperadas = (hecha as? Operacion.EliminarRecordatorios)?.recordatorios?.size ?: 1
                assertTrue("«$frase»: más escrituras de las mostradas", app.llamadas.size == esperadas)
            } else {
                assertTrue("«$frase»: escribió sin decir qué", app.llamadas.isEmpty())
            }
        }
    }

    @Test
    fun lasConsultasNoEscriben() {
        val consultas = listOf(
            CorpusFrasesTest.CONSULTAR, CorpusFrasesTest.ATRASADOS, CorpusFrasesTest.MED_LISTA_FRASES, CorpusFrasesTest.MED_PENDIENTES_FRASES,
            CorpusFrasesTest.MED_PROXIMAS_FRASES, CorpusFrasesTest.MED_INFO_FRASES, CorpusFrasesTest.HISTORIAL_FRASES
        ).flatten()
        val antes = app.datos
        val c = Conversacion()
        for (f in consultas) { c.di(f); c.di("¿y después?") }
        sinLlamadas()
        assertEquals(antes, app.datos.copy(ahoraMs = antes.ahoraMs))
    }
}
