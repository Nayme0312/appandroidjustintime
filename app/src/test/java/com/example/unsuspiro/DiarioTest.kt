package com.example.unsuspiro

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiarioTest {
    private val a = EntradaDiario(
        1L, "Lunes",
        listOf(
            Diario.hojaAnterior("Línea 1\n\"Línea\" 2", emptyList()),
            PaginaDiario(
                listOf(
                    ElementoHoja(
                        "t1", TipoElemento.TEXTO, 0.1f, 0.2f, 0.5f, texto = "Hoja 2", tamano = 19f, color = 0xFFF8B4B4,
                        fuente = FuenteDiario.SERIF, negrita = true, cursiva = true, subrayado = true, tachado = true,
                        resaltado = true, alineacion = AlineacionTexto.DERECHA, vinetas = true, opacidad = 0.5f,
                        bloqueado = true, enlace = "https://ejemplo.org"
                    ),
                    ElementoHoja("i1", TipoElemento.IMAGEN, 0.2f, 0.3f, 0.6f, imagen = "x.jpg", proporcion = 1.5f),
                    ElementoHoja("i2", TipoElemento.IMAGEN, -0.1f, 0.7f, 0.4f, imagen = "y.jpg")
                )
            )
        ),
        Diario.PERSONAL, 100L
    )
    private val b = EntradaDiario(2L, "", listOf(Diario.hojaAnterior("Reunión", emptyList())), "c9", 200L, 250L, favorita = true, animo = AnimoDiario.CANSADO)
    private val datos = DatosDiario(
        listOf(a, b), listOf(CategoriaDiario("c9", "Viajes")),
        coloresGuardados = listOf(0xFF112233, 0xFFABCDEF),
        paletas = listOf(PaletaColores("Mía", List(12) { 0xFF000000 + it })),
        plantillas = listOf(PlantillaHoja("p1", "Gratitud", PaginaDiario(listOf(ElementoHoja("t", TipoElemento.TEXTO, 0.1f, 0.1f, 0.6f, texto = "Hoy agradezco")))))
    )

    @Test
    fun jsonConservaTodo() {
        assertEquals(datos, Diario.desdeJson(Diario.aJson(datos)))
    }

    @Test
    fun guardarReemplazaLaMismaEntrada() {
        val r = Diario.guardar(datos, a.copy(titulo = "Martes"))
        assertEquals(2, r.entradas.size)
        assertEquals("Martes", r.entradas.first { it.id == 1L }.titulo)
    }

    @Test
    fun filtraYOrdenaPorMasReciente() {
        assertEquals(listOf(2L, 1L), Diario.visibles(datos, null).map { it.id })
        assertEquals(listOf(1L), Diario.visibles(datos, Diario.PERSONAL).map { it.id })
    }

    @Test
    fun eliminarCategoriaConservaSusEntradas() {
        val r = Diario.eliminarCategoria(datos, "c9")
        assertEquals(emptyList<CategoriaDiario>(), r.categorias)
        assertEquals(listOf(Diario.PERSONAL, Diario.PERSONAL), r.entradas.map { it.categoria })
    }

    @Test
    fun favoritaSeMarcaYSeQuita() {
        val marcada = Diario.alternarFavorita(datos, 1L)
        assertEquals(listOf(true, true), marcada.entradas.map { it.favorita })
        assertEquals(datos, Diario.alternarFavorita(marcada, 1L))
    }

    @Test
    fun filtraPorAnimoYCategoria() {
        assertEquals(listOf(2L), Diario.visibles(datos, null, AnimoDiario.CANSADO).map { it.id })
        assertEquals(emptyList<Long>(), Diario.visibles(datos, Diario.PERSONAL, AnimoDiario.CANSADO).map { it.id })
    }

    @Test
    fun entradaAnteriorSinAnimoSeLee() {
        val viejo = """{"version":1,"entradas":[{"id":1,"titulo":"t","texto":"x","categoria":"personal","creada":5}],"categorias":[]}"""
        assertEquals(null, Diario.desdeJson(viejo).entradas.single().animo)
        assertEquals(null, Diario.desdeJson(viejo).entradas.single().portada)
    }

    @Test
    fun portadaPersonalizadaSeConserva() {
        val portada = PortadaDiario(
            EstiloPortada.EDITORIAL, Diario.PALETA_PORTADA[3], FuenteDiario.MANUSCRITA,
            tituloX = 0.15f, tituloY = -0.2f, giro = 23.5f, escala = 1.3f
        )
        val c = EntradaDiario(3L, "Viaje", listOf(PaginaDiario()), Diario.PERSONAL, 300L, animo = AnimoDiario.GENIAL, portada = portada)
        val d = datos.copy(entradas = datos.entradas + c)
        assertEquals(d, Diario.desdeJson(Diario.aJson(d)))
    }

    @Test
    fun estilosNuevosYTituloEnVariasLineasSeConservan() {
        listOf(EstiloPortada.CUERO, EstiloPortada.TAPA_DURA, EstiloPortada.TELA).forEachIndexed { i, estilo ->
            val c = EntradaDiario(
                10L + i, "La vida\nde un siervo", listOf(PaginaDiario()), Diario.PERSONAL, 300L,
                portada = PortadaDiario(estilo, Diario.PALETA_PORTADA[i])
            )
            val d = datos.copy(entradas = datos.entradas + c)
            assertEquals(d, Diario.desdeJson(Diario.aJson(d)))
        }
        // Los ids guardados de los diseños anteriores no cambian.
        assertEquals(listOf("clasico", "minimalista", "espiral", "editorial"), EstiloPortada.entries.take(4).map { it.id })
    }

    @Test
    fun copiaImportadaSeJuntaSinBorrarLoPropio() {
        val aEnOtroTelefono = a.copy(titulo = "Lunes editado")
        val nuevo = EntradaDiario(9L, "Viaje", listOf(PaginaDiario()), "c7", 900L)
        val copia = DatosDiario(
            listOf(aEnOtroTelefono, nuevo),
            listOf(CategoriaDiario("c9", "Viajes"), CategoriaDiario("c7", "Sueños")),
            coloresGuardados = listOf(0xFF112233, 0xFF445566),
            plantillas = listOf(PlantillaHoja("p2", "Metas", PaginaDiario()))
        )
        val r = CopiaDiario.combinar(datos, copia)
        // b se conserva; a se reemplaza por la versión de la copia; el nuevo se agrega.
        assertEquals(listOf(b, aEnOtroTelefono, nuevo), r.entradas)
        assertEquals(listOf("c9", "c7"), r.categorias.map { it.id })
        assertEquals(listOf(0xFF112233, 0xFFABCDEF, 0xFF445566), r.coloresGuardados)
        assertEquals(datos.paletas, r.paletas) // la copia no traía paletas: quedan las propias
        assertEquals(listOf("p1", "p2"), r.plantillas.map { it.id })
        // Importar la misma copia dos veces no duplica nada.
        assertEquals(r, CopiaDiario.combinar(r, copia))
    }

    @Test
    fun animosNuevosYDeMascotaSeGuardanYCambian() {
        // Los ids de siempre no cambian (diarios ya guardados).
        assertEquals(
            listOf("genial", "tranquilo", "cansado", "estresado", "triste"),
            AnimoDiario.DE_PLANTILLA.map { it.id }
        )
        assertEquals(5, AnimoDiario.DE_MASCOTA.size)
        assertEquals(11, AnimoDiario.CLASICOS.size)
        assertEquals(5, AnimoDiario.DE_PANDA.size)
        assertEquals(AnimoDiario.entries.size, AnimoDiario.entries.map { it.id }.toSet().size) // ids únicos
        // Cambiar el ánimo de un diario guardado, a uno de la mascota, y que se lea igual.
        val cambiado = Diario.cambiarAnimo(datos, 2L, AnimoDiario.MASCOTA_ENAMORADA)
        assertEquals(AnimoDiario.MASCOTA_ENAMORADA, cambiado.entradas.first { it.id == 2L }.animo)
        assertEquals(a, cambiado.entradas.first { it.id == 1L }) // los demás no se tocan
        assertEquals(cambiado, Diario.desdeJson(Diario.aJson(cambiado)))
        assertEquals(null, Diario.cambiarAnimo(cambiado, 2L, null).entradas.first { it.id == 2L }.animo)
    }

    @Test
    fun conjuntoDeAnimosDecideLaFila() {
        // Cada tema muestra únicamente lo suyo, sin mezclarse.
        assertEquals(AnimoDiario.DE_MASCOTA, ConjuntoAnimo.MASCOTA.animos)
        assertEquals(AnimoDiario.DE_PANDA, ConjuntoAnimo.PANDA.animos)
        assertEquals(AnimoDiario.DE_ZORRO, ConjuntoAnimo.ZORRO.animos)
        assertEquals(AnimoDiario.DE_KOALA, ConjuntoAnimo.KOALA.animos)
        assertTrue(ConjuntoAnimo.CLASICOS.animos.none { it.conImagen })
        assertEquals(AnimoDiario.entries.size, ConjuntoAnimo.entries.sumOf { it.animos.size }) // ninguno sobra ni falta
        // Todos los temas con personaje tienen las 5 emociones base, en el mismo orden.
        listOf(ConjuntoAnimo.MASCOTA, ConjuntoAnimo.PANDA, ConjuntoAnimo.ZORRO, ConjuntoAnimo.KOALA).forEach { t ->
            assertEquals(EmocionBase.entries.toList(), t.animos.map { it.base })
        }
        assertEquals(ConjuntoAnimo.CLASICOS, ConjuntoAnimo.deId(null)) // sin preferencia guardada
        assertEquals(ConjuntoAnimo.CLASICOS, ConjuntoAnimo.deId("animales")) // tema que ya no existe
        assertEquals(ConjuntoAnimo.KOALA, ConjuntoAnimo.deId("koala"))
    }

    @Test
    fun renombrarCategoriaConservaSuIdYSusDiarios() {
        val propia = datos.copy(categorias = listOf(CategoriaDiario("c9", "Viajes")), plantillas = emptyList())
        // "Personal" con nombre propio: el id no cambia y sus diarios siguen ahí.
        val r = Diario.renombrarCategoria(propia, Diario.PERSONAL, "  Mi vida  ")
        assertEquals(mapOf(Diario.PERSONAL to "Mi vida"), r.nombresPredeterminadas)
        assertEquals(Diario.visibles(propia, Diario.PERSONAL), Diario.visibles(r, Diario.PERSONAL))
        assertEquals(r, Diario.desdeJson(Diario.aJson(r))) // se guarda y se lee
        // Vacío: vuelve al nombre de la app.
        assertTrue(Diario.renombrarCategoria(r, Diario.PERSONAL, " ").nombresPredeterminadas.isEmpty())
        // Una propia: cambia solo el nombre.
        val v = Diario.renombrarCategoria(r, "c9", "Viajes 2027")
        assertEquals(listOf(CategoriaDiario("c9", "Viajes 2027")), v.categorias)
        assertEquals(Diario.visibles(r, "c9"), Diario.visibles(v, "c9"))
        assertEquals(v, Diario.renombrarCategoria(v, "c9", "")) // vacío no cambia una propia
        // Eliminar una categoría ya no borra los nombres, colores ni plantillas.
        assertEquals(v.nombresPredeterminadas, Diario.eliminarCategoria(v, "c9").nombresPredeterminadas)
        // Un diario guardado antes (sin el campo) se lee sin nombres propios.
        assertTrue(Diario.desdeJson(Diario.aJson(datos).replace(",\"nombresPredeterminadas\":{}", "")).nombresPredeterminadas.isEmpty())
    }

    @Test
    fun ocultarCategoriaSoloEsconde() {
        val oculta = Diario.alternarOcultaCategoria(datos, Diario.PERSONAL)
        // No sale en la cuadrícula ("Todos" ni su categoría)...
        assertTrue(Diario.visibles(oculta, null).none { it.categoria == Diario.PERSONAL })
        assertTrue(Diario.visibles(oculta, Diario.PERSONAL).isEmpty())
        // ...pero no se borra ni cambia de categoría, y en Organizar se ve.
        assertEquals(datos.entradas, oculta.entradas)
        assertEquals(Diario.visibles(datos, null), Diario.visibles(oculta, null, incluirOcultas = true))
        // Se guarda y se lee; tocar el ojito otra vez la vuelve a mostrar.
        assertEquals(oculta, Diario.desdeJson(Diario.aJson(oculta)))
        assertEquals(Diario.visibles(datos, null), Diario.visibles(Diario.alternarOcultaCategoria(oculta, Diario.PERSONAL), null))
    }

    @Test
    fun ideasParaEscribirRotanYSeUbicanLibres() {
        val propias = listOf("p1", "p2", "p3", "p4", "p5", "p6")
        val generales = listOf("g1", "g2", "g3", "g4", "g5", "g6", "g7", "g8")
        // 3 de la emoción + 1 general; "Otra idea" trae otras.
        assertEquals(listOf("p1", "p2", "p3", "g1"), IdeasDiario.elegir(propias, generales, 0))
        assertEquals(listOf("p4", "p5", "p6", "g2"), IdeasDiario.elegir(propias, generales, 1))
        // Sin emoción: 4 generales.
        assertEquals(listOf("g5", "g6", "g7", "g8"), IdeasDiario.elegir(emptyList(), generales, 1))
        assertEquals("Hoy aprendí que…\n", IdeasDiario.textoAInsertar("  Hoy aprendí que…  "))
        // El cuadro nuevo no cae encima de otro.
        val arriba = ElementoHoja("t", TipoElemento.TEXTO, 0.08f, 0.06f, 0.6f, texto = "Hola")
        assertEquals(0.06f, Diario.alturaLibre(emptyList()), 0.001f)
        assertEquals(0.18f, Diario.alturaLibre(listOf(arriba)), 0.001f)
    }

    @Test
    fun notasRapidasSePublicanOrdenanYGuardan() {
        var d = Diario.publicarNota(datos, "  Gracias por el día  ", AnimoDiario.PANDA_FELIZ, 1_000L)
        d = Diario.publicarNota(d, "Segunda", null, 1_000L) // misma hora: id distinto
        d = Diario.publicarNota(d, "   ", null, 2_000L) // vacía: no se publica
        assertEquals(2, d.notas.size)
        assertEquals(listOf(1_000L, 1_001L), d.notas.map { it.id })
        assertEquals("Gracias por el día", d.notas.first().texto)
        // La más reciente arriba.
        val d2 = Diario.publicarNota(d, "Tercera", null, 5_000L)
        assertEquals("Tercera", Diario.notasRecientes(d2).first().texto)
        // Ánimo, borrar, y se guarda y lee igual; los diarios de antes se leen sin notas.
        val d3 = Diario.eliminarNota(Diario.cambiarAnimoNota(d2, 1_001L, AnimoDiario.MASCOTA_TRISTE), 1_000L)
        assertEquals(AnimoDiario.MASCOTA_TRISTE, d3.notas.first { it.id == 1_001L }.animo)
        assertTrue(d3.notas.none { it.id == 1_000L })
        assertEquals(d3, Diario.desdeJson(Diario.aJson(d3)))
        assertEquals(Diario.MAX_NOTA, Diario.notaAlEscribir("x".repeat(900)).length)
        // La copia de seguridad las junta sin duplicar.
        assertEquals(d3.notas.size, CopiaDiario.combinar(d3, d3).notas.size)
        // Con foto: se publica aunque no tenga texto, se guarda y entra en la copia.
        val conFoto = Diario.publicarNota(d3, "", null, 9_000L, foto = "abc.jpg")
        assertEquals("abc.jpg", conFoto.notas.last().foto)
        assertEquals(conFoto, Diario.desdeJson(Diario.aJson(conFoto)))
        assertTrue("abc.jpg" in CopiaDiario.imagenesUsadas(conFoto))
    }

    @Test
    fun insigniaYFiltroUsanLaEmocionBase() {
        // La insignia: la mascota feliz con el tema Panda se ve como el panda feliz.
        assertEquals(AnimoDiario.PANDA_FELIZ, AnimoDiario.MASCOTA_FELIZ.enTema(ConjuntoAnimo.PANDA))
        assertEquals(AnimoDiario.GENIAL, AnimoDiario.KOALA_FELIZ.enTema(ConjuntoAnimo.CLASICOS))
        assertEquals(AnimoDiario.CANSADO, AnimoDiario.CANSADO.enTema(ConjuntoAnimo.ZORRO)) // sin equivalente: igual
        // El filtro: "Feliz" del panda encuentra el diario creado feliz con la mascota.
        val conMascota = Diario.cambiarAnimo(datos, 2L, AnimoDiario.MASCOTA_FELIZ)
        assertEquals(listOf(2L), Diario.visibles(conMascota, null, AnimoDiario.PANDA_FELIZ).map { it.id })
        assertEquals(listOf(2L), Diario.visibles(conMascota, null, AnimoDiario.GENIAL).map { it.id })
        assertTrue(Diario.visibles(conMascota, null, AnimoDiario.ZORRO_TRISTE).isEmpty())
        // Lo guardado no cambia al verlo con otro tema.
        assertEquals("mascota_feliz", conMascota.entradas.first { it.id == 2L }.animo?.id)
    }

    @Test
    fun tituloAceptaRenglonesConTope() {
        assertEquals("La vida\nde un siervo", Diario.tituloAlEscribir("La vida\r\nde un siervo"))
        assertEquals("1\n2\n3\n4", Diario.tituloAlEscribir("1\n2\n3\n4\n5"))
        assertEquals("La vida \n", Diario.tituloAlEscribir("La vida \n")) // mientras se escribe no recorta
        assertEquals("La vida\nde un siervo", Diario.tituloLimpio("\n  La vida  \n de un siervo \n\n"))
        assertEquals("La vida de un siervo", Diario.tituloEnUnaLinea("La vida\n\nde un siervo"))
    }

    @Test
    fun portadaConValoresDesconocidosUsaLosPredeterminados() {
        val json = """{"version":1,"entradas":[{"id":1,"titulo":"t","texto":"","categoria":"personal","creada":5,""" +
            """"portada":{"estilo":"otro","fuente":"otra"}}],"categorias":[]}"""
        assertEquals(PortadaDiario(), Diario.desdeJson(json).entradas.single().portada)
    }

    @Test
    fun tituloFueraDeLimitesSeRecorta() {
        val p = PortadaDiario(tituloX = 3f, tituloY = -3f, giro = 400f, escala = 0.01f).limitada()
        assertEquals(PortadaDiario.MAX_DESPLAZAMIENTO, p.tituloX)
        assertEquals(-PortadaDiario.MAX_DESPLAZAMIENTO, p.tituloY)
        assertEquals(PortadaDiario.MIN_ESCALA, p.escala)
    }

    @Test
    fun giroNoTieneTope() {
        assertEquals(40f, PortadaDiario(giro = 400f).limitada().giro)
        assertEquals(-180f, PortadaDiario(giro = 180f).limitada().giro) // mismo ángulo que 180°
        assertEquals(-170f, PortadaDiario(giro = 190f).limitada().giro)
        assertEquals(135f, PortadaDiario(giro = -225f).limitada().giro)
        assertEquals(PortadaDiario.GIRO_INICIAL, PortadaDiario().limitada().giro)
    }

    @Test
    fun diarioAnteriorConTextoPasaASerLaHoja1() {
        val viejo = """{"version":1,"entradas":[{"id":1,"titulo":"t","texto":"hola","categoria":"personal","creada":5}],"categorias":[]}"""
        assertEquals(listOf(Diario.hojaAnterior("hola", emptyList())), Diario.desdeJson(viejo).entradas.single().paginas)
    }

    @Test
    fun sinHojasQuedaUnaEnBlanco() {
        val json = """{"version":1,"entradas":[{"id":1,"titulo":"t","paginas":[],"categoria":"personal","creada":5}],"categorias":[]}"""
        assertEquals(listOf(PaginaDiario()), Diario.desdeJson(json).entradas.single().paginas)
    }

    @Test
    fun imagenesDeTodasLasHojas() {
        assertEquals(listOf("x.jpg", "y.jpg"), Diario.imagenesDe(a))
    }

    @Test
    fun hojaConTextoEImagenesSinPosicionSeAcomoda() {
        val json = """{"version":1,"entradas":[{"id":1,"titulo":"t","paginas":[{"texto":"hola","imagenes":["a.jpg"]}],""" +
            """"categoria":"personal","creada":5}],"categorias":[]}"""
        val hoja = Diario.desdeJson(json).entradas.single().paginas.single()
        assertEquals(listOf(TipoElemento.TEXTO, TipoElemento.IMAGEN), hoja.elementos.map { it.tipo })
        assertEquals("hola", hoja.elementos[0].texto)
        assertEquals(listOf("a.jpg"), hoja.imagenes)
    }

    @Test
    fun elementoFueraDeLaHojaSeAcerca() {
        val e = ElementoHoja("x", TipoElemento.IMAGEN, x = 5f, y = -5f, ancho = 9f, imagen = "a.jpg").limitado()
        assertEquals(1.5f, e.ancho)
        assertEquals(0.9f, e.x)
        assertEquals(-0.05f, e.y)
    }

    @Test
    fun elementoAnteriorConEscalaPasaATamano() {
        val json = """{"version":1,"categorias":[],"entradas":[{"id":1,"titulo":"x","categoria":"personal","creada":1,
            "paginas":[{"elementos":[{"id":"t","tipo":"texto","x":0.1,"y":0.1,"ancho":0.5,"escala":2.0,"texto":"hola"}]}]}]}"""
        val el = Diario.desdeJson(json).entradas.single().paginas.single().elementos.single()
        assertEquals(34f, el.tamano)
        assertEquals(ElementoHoja.COLOR_INICIAL, el.color)
        assertEquals(AlineacionTexto.IZQUIERDA, el.alineacion)
        assertEquals(1f, el.opacidad)
        assertEquals(false, el.bloqueado)
        assertEquals(null, el.enlace)
    }

    @Test
    fun sinColoresNiPlantillasQuedanLasDeLaApp() {
        val d = Diario.desdeJson("""{"version":1,"categorias":[],"entradas":[]}""")
        assertEquals(emptyList<Long>(), d.coloresGuardados)
        assertEquals(emptyList<PlantillaHoja>(), d.plantillas)
        assertEquals(Diario.PALETAS_INICIALES, d.paletasVisibles)
        assertEquals(true, Diario.PALETAS_INICIALES.all { it.colores.size == 12 })
        assertEquals(12, Diario.PASTELES.size)
    }

    @Test
    fun alineacionDaLaVuelta() {
        assertEquals(AlineacionTexto.CENTRO, AlineacionTexto.IZQUIERDA.siguiente())
        assertEquals(AlineacionTexto.DERECHA, AlineacionTexto.CENTRO.siguiente())
        assertEquals(AlineacionTexto.IZQUIERDA, AlineacionTexto.DERECHA.siguiente())
    }

    @Test
    fun tamanoYOpacidadSeLimitan() {
        val e = ElementoHoja("x", TipoElemento.TEXTO, 0.1f, 0.1f, 0.5f, tamano = 500f, opacidad = 3f).limitado()
        assertEquals(ElementoHoja.TAMANO_MAX, e.tamano)
        assertEquals(1f, e.opacidad)
    }

    @Test
    fun trazosYFormasSeConservan() {
        val hoja = PaginaDiario(
            listOf(
                ElementoHoja("f", TipoElemento.FORMA, 0.2f, 0.3f, 0.4f, proporcion = 0.2f, color = 0xFFE53935, forma = FormaDiario.FLECHA),
                ElementoHoja(
                    "g", TipoElemento.FORMA, 0.1f, 0.5f, 0.3f, proporcion = 0.8f, color = 0xFF1E88E5,
                    forma = FormaDiario.BURBUJA, relleno = 0xFFFDE8A6, grosorTrazo = 6.5f
                )
            ),
            listOf(TrazoHoja("t", PuntaDibujo.MARCADOR, 0xFF1E88E5, Diario.GROSORES_DIBUJO[2], listOf(0.1f, 0.2f, 0.5f, 0.25f)))
        )
        val d = DatosDiario(listOf(EntradaDiario(9L, "D", listOf(hoja), Diario.PERSONAL, 1L)))
        assertEquals(d, Diario.desdeJson(Diario.aJson(d)))
    }

    @Test
    fun formaSinFiguraSeOmite() {
        val json = """{"version":1,"categorias":[],"entradas":[{"id":1,"titulo":"x","categoria":"personal","creada":1,
            "paginas":[{"elementos":[{"id":"f","tipo":"forma","x":0.1,"y":0.1,"ancho":0.5}],"trazos":[{"id":"t","puntos":[0.1]}]}]}]}"""
        val hoja = Diario.desdeJson(json).entradas.single().paginas.single()
        assertEquals(emptyList<ElementoHoja>(), hoja.elementos)
        assertEquals(emptyList<TrazoHoja>(), hoja.trazos)
    }

    @Test
    fun formaAnteriorQuedaSinRellenoYConTrazoDe3() {
        val json = """{"version":1,"categorias":[],"entradas":[{"id":1,"titulo":"x","categoria":"personal","creada":1,
            "paginas":[{"elementos":[{"id":"f","tipo":"forma","forma":"rectangulo","x":0.1,"y":0.1,"ancho":0.5}]}]}]}"""
        val el = Diario.desdeJson(json).entradas.single().paginas.single().elementos.single()
        assertEquals(null, el.relleno)
        assertEquals(ElementoHoja.GROSOR_TRAZO_INICIAL, el.grosorTrazo)
    }

    // Borrador parcial: línea horizontal de 0.1 a 0.9 en una hoja de 1000 x 1000 px, grosor
    // 0.004 (4 px; medio grosor 2 px), borrador de 50 px → corta 52 px a cada lado del centro.
    private val linea = TrazoHoja("l", PuntaDibujo.LAPIZ, 0xFF242424, 0.004f, listOf(0.1f, 0.5f, 0.9f, 0.5f))

    @Test
    fun borradorEnMedioPartElTrazo() {
        val r = Diario.borrarEnTrazos(listOf(linea), listOf(500f, 500f), 50f, 1000f, 1000f)
        assertEquals(2, r.size)
        assertEquals("l", r[0].id)
        assertEquals(0.448f, r[0].puntos[2], 0.001f)
        assertEquals(0.552f, r[1].puntos[0], 0.001f)
        assertEquals(0.9f, r[1].puntos[2], 0.001f)
    }

    @Test
    fun borradorEnLaPuntaAcortaElTrazo() {
        val r = Diario.borrarEnTrazos(listOf(linea), listOf(900f, 500f), 50f, 1000f, 1000f)
        assertEquals(1, r.size)
        assertEquals(0.1f, r[0].puntos[0], 0.001f)
        assertEquals(0.848f, r[0].puntos[2], 0.001f)
    }

    @Test
    fun borradorLejosNoCambiaNada() {
        assertEquals(listOf(linea), Diario.borrarEnTrazos(listOf(linea), listOf(500f, 100f), 50f, 1000f, 1000f))
    }

    @Test
    fun borradorSobreUnPuntoLoQuita() {
        val punto = TrazoHoja("p", PuntaDibujo.PLUMA, 0xFF242424, 0.004f, listOf(0.5f, 0.5f, 0.5f, 0.5f))
        assertEquals(emptyList<TrazoHoja>(), Diario.borrarEnTrazos(listOf(punto), listOf(510f, 500f), 20f, 1000f, 1000f))
    }

    @Test
    fun plantillasYSusCamposSeConservan() {
        val hoja = PaginaDiario(
            plantillas = listOf(
                PlantillaEnHoja("a", PlantillaNativa.RUTINA_DIARIA),
                PlantillaEnHoja("b", PlantillaNativa.POEMA, x = 0.3f, y = 0.4f, escala = 0.5f)
            ),
            campos = mapOf("a/fecha" to "14 dic 2026", "a/tareas" to "Comprar pan\nLlamar a mamá", "a/manana_2" to "1", "b/titulo" to "Luna"),
            estilos = mapOf(
                "a/tareas" to ElementoHoja(
                    "a/tareas", TipoElemento.TEXTO, 0f, 0f, 1f, fuente = FuenteDiario.CAVEAT, color = 0xFF1E88E5,
                    tramos = listOf(TramoTexto(0, 7, FormatoTramo(negrita = true, color = 0xFFE53935)), TramoTexto(8, 11, FormatoTramo(resaltado = false)))
                )
            )
        )
        val d = DatosDiario(listOf(EntradaDiario(5L, "R", listOf(hoja), Diario.PERSONAL, 1L)))
        assertEquals(d, Diario.desdeJson(Diario.aJson(d)))
    }

    @Test
    fun hojaSinPlantillaQuedaLimpia() {
        val json = """{"version":1,"categorias":[],"entradas":[{"id":1,"titulo":"x","categoria":"personal","creada":1,
            "paginas":[{"elementos":[],"plantilla":"no_existe","campos":{"a":"b"}}]}]}"""
        val hoja = Diario.desdeJson(json).entradas.single().paginas.single()
        assertEquals(emptyList<PlantillaEnHoja>(), hoja.plantillas)
        assertEquals(emptyMap<String, String>(), hoja.campos)
    }

    @Test
    fun plantillaUnicaAnteriorPasaAHojaCompleta() {
        val json = """{"version":1,"categorias":[],"entradas":[{"id":1,"titulo":"x","categoria":"personal","creada":1,
            "paginas":[{"elementos":[],"plantilla":"notas_rayadas","campos":{"notas":"Hola"}}]}]}"""
        val hoja = Diario.desdeJson(json).entradas.single().paginas.single()
        assertEquals(listOf(PlantillaEnHoja("p0", PlantillaNativa.NOTAS_RAYADAS)), hoja.plantillas)
        assertEquals(mapOf("p0/notas" to "Hola"), hoja.campos)
    }

    @Test
    fun plantillaAchicadaQuedaEnLimites() {
        val pl = PlantillaEnHoja("a", PlantillaNativa.CARTA, x = 2f, y = -3f, escala = 0.01f).limitada()
        assertEquals(PlantillaEnHoja.ESCALA_MIN, pl.escala)
        assertEquals(0.9f, pl.x, 0.0001f)
        assertEquals(-PlantillaEnHoja.ESCALA_MIN + 0.05f, pl.y, 0.0001f)
    }

    // ───────── Formato de partes del texto ─────────

    private val negrita = FormatoTramo(negrita = true)

    @Test
    fun formatoSoloEnLoElegido() {
        val tramos = Diario.aplicarFormato(emptyList(), 10, 2, 5) { it.copy(negrita = true) }
        assertEquals(listOf(TramoTexto(2, 5, negrita)), tramos)
    }

    @Test
    fun loEscritoAntesNoCambia() {
        // "Hola" sin formato; con negrita pendiente en el cursor se escribe " mundo".
        val tramos = Diario.ajustarTramos(emptyList(), "Hola", "Hola mundo", negrita, cursor = 10)
        assertEquals(listOf(TramoTexto(4, 10, negrita)), tramos)
    }

    @Test
    fun loEscritoSigueElFormatoAnterior() {
        val tramos = Diario.ajustarTramos(listOf(TramoTexto(0, 4, negrita)), "Hola", "Hola!", cursor = 5)
        assertEquals(listOf(TramoTexto(0, 5, negrita)), tramos)
    }

    @Test
    fun escribirAntesMueveElFormato() {
        val tramos = Diario.ajustarTramos(listOf(TramoTexto(4, 9, negrita)), "Hola mundo", "¡Hola mundo", cursor = 1)
        assertEquals(listOf(TramoTexto(5, 10, negrita)), tramos)
    }

    @Test
    fun borrarAchicaElFormato() {
        val tramos = Diario.ajustarTramos(listOf(TramoTexto(0, 6, negrita)), "abcdefgh", "abgh", cursor = 2)
        assertEquals(listOf(TramoTexto(0, 2, negrita)), tramos)
    }

    @Test
    fun letrasRepetidasUsanElCursor() {
        // "aa" → "aaa" con el cursor en 1: la letra nueva es la primera.
        val tramos = Diario.ajustarTramos(emptyList(), "aa", "aaa", negrita, cursor = 1)
        assertEquals(listOf(TramoTexto(0, 1, negrita)), tramos)
    }

    @Test
    fun quitarNegritaDeParteDeUnCuadroEnNegrita() {
        val el = ElementoHoja("t", TipoElemento.TEXTO, 0f, 0f, 1f, texto = "abcdef", negrita = true)
        assertTrue(Diario.rasgoEnTodo(el, RasgoTexto.NEGRITA, 6, 1, 3))
        val tramos = Diario.aplicarFormato(el.tramos, 6, 1, 3) { RasgoTexto.NEGRITA.con(it, false) }
        assertFalse(Diario.rasgoEnTodo(el.copy(tramos = tramos), RasgoTexto.NEGRITA, 6, 0, 6))
        assertTrue(Diario.rasgoEnTodo(el.copy(tramos = tramos), RasgoTexto.NEGRITA, 6, 3, 6))
    }

    // ───────── Fondos ─────────

    @Test
    fun fondosSeConservan() {
        val dibujado = PaginaDiario(fondo = FondoHoja(FondoNativo.PERGAMINO, opacidad = 0.5f))
        val foto = PaginaDiario(fondo = FondoHoja(imagen = "abc.jpg", opacidad = 0.3f))
        val d = DatosDiario(listOf(EntradaDiario(6L, "F", listOf(dibujado, foto, PaginaDiario()), Diario.PERSONAL, 1L)))
        assertEquals(d, Diario.desdeJson(Diario.aJson(d)))
    }

    @Test
    fun fotoDeFondoCuentaComoImagenUsada() {
        val hoja = PaginaDiario(fondo = FondoHoja(imagen = "fondo.jpg"))
        val e = EntradaDiario(7L, "F", listOf(hoja), Diario.PERSONAL, 1L)
        assertEquals(listOf("fondo.jpg"), Diario.imagenesDe(e))
        // No cuenta para el tope de fotos por hoja.
        assertEquals(emptyList<String>(), hoja.imagenes)
    }

    @Test
    fun fondoDanadoQuedaBlancoYOpacidadLimitada() {
        val json = """{"version":1,"categorias":[],"entradas":[{"id":1,"titulo":"x","categoria":"personal","creada":1,
            "paginas":[{"elementos":[],"fondo":{"tipo":"no_existe"}},{"elementos":[],"fondo":{"imagen":"../x.jpg"}},
            {"elementos":[],"fondo":{"tipo":"noche","opacidad":0}}]}]}"""
        val hojas = Diario.desdeJson(json).entradas.single().paginas
        assertEquals(null, hojas[0].fondo)
        assertEquals(null, hojas[1].fondo)
        assertEquals(FondoHoja(FondoNativo.NOCHE, opacidad = FondoHoja.OPACIDAD_MIN), hojas[2].fondo)
    }

    // ── Cuadro de texto nuevo al tocar la hoja ──

    @Test
    fun textoNuevoNaceEnElToqueYCompacto() {
        // Hoja de 1000 × 2000 px, relleno 10 px, línea 40 px: el cursor queda en el toque.
        val l = Diario.lugarTextoNuevo(0.3f, 0.5f, 1000f, 2000f, 10f, 40f)
        assertEquals(0.3f - 0.01f, l.x, 0.0001f)
        assertEquals(0.5f - 30f / 2000f, l.y, 0.0001f)
        assertEquals(Diario.ANCHO_TEXTO_NUEVO, l.ancho, 0.0001f)
    }

    @Test
    fun textoNuevoJuntoAlBordeDerechoQuedaDentro() {
        // Cerca del borde: se angosta y, si no cabe, se corre a la izquierda.
        val cerca = Diario.lugarTextoNuevo(0.65f, 0.1f, 1000f, 2000f, 10f, 40f)
        assertEquals(0.64f, cerca.x, 0.0001f)
        assertEquals(0.36f, cerca.ancho, 0.0001f)
        val borde = Diario.lugarTextoNuevo(0.98f, 0.1f, 1000f, 2000f, 10f, 40f)
        assertEquals(Diario.ANCHO_TEXTO_NUEVO_MIN, borde.ancho, 0.0001f)
        assertEquals(1f - Diario.ANCHO_TEXTO_NUEVO_MIN, borde.x, 0.0001f)
        assertTrue(borde.x + borde.ancho <= 1f + 0.0001f)
    }

    @Test
    fun textoNuevoEnEsquinasNoSeSale() {
        val arriba = Diario.lugarTextoNuevo(0f, 0f, 1000f, 2000f, 10f, 40f)
        assertEquals(0f, arriba.x, 0f)
        assertEquals(0f, arriba.y, 0f)
        val abajo = Diario.lugarTextoNuevo(0.5f, 1f, 1000f, 2000f, 10f, 40f)
        assertEquals(0.95f, abajo.y, 0.0001f)
        val abajoAlta = Diario.lugarTextoNuevo(0.5f, 1f, 1000f, 500f, 10f, 40f)
        assertEquals(1f - 60f / 500f, abajoAlta.y, 0.0001f)
        // Lo que se crea sigue igual después de limitado().
        val el = ElementoHoja("n", TipoElemento.TEXTO, abajo.x, abajo.y, abajo.ancho)
        assertEquals(el, el.limitado())
    }

    // ── Mis plantillas, orientación y bloques de las plantillas ──

    private val rutinaH = PlantillaEnHoja(
        "q", PlantillaNativa.RUTINA_HORIZONTAL,
        bloques = mapOf("metas" to AjusteBloque(0.1f, -0.05f), "sueno" to AjusteBloque(quitado = true))
    )

    @Test
    fun orientacionYBloquesSeConservanEnJson() {
        val hojaGuardada = PaginaDiario(
            elementos = listOf(ElementoHoja("f", TipoElemento.FORMA, 0.2f, 0.2f, 0.3f, forma = FormaDiario.ESTRELLA)),
            trazos = listOf(TrazoHoja("z", PuntaDibujo.PLUMA, 0xFF123456, 0.01f, listOf(0.1f, 0.1f, 0.2f, 0.3f))),
            plantillas = listOf(PlantillaEnHoja("n", PlantillaNativa.POEMA, x = 0.1f, y = 0.2f, escala = 0.5f)),
            estilos = mapOf("n/titulo" to ElementoHoja("n/titulo", TipoElemento.TEXTO, 0f, 0f, 1f, negrita = true)),
            fondo = FondoHoja(FondoNativo.LUNA_SOL, opacidad = 0.6f)
        )
        val d = DatosDiario(
            entradas = listOf(a.copy(paginas = listOf(PaginaDiario(), PaginaDiario(plantillas = listOf(rutinaH), horizontal = true)))),
            plantillas = listOf(
                PlantillaHoja("x", "Mi rutina", PaginaDiario(plantillas = listOf(rutinaH), horizontal = true)),
                PlantillaHoja("y", "Mi hoja", hojaGuardada)
            )
        )
        val leido = Diario.desdeJson(Diario.aJson(d))
        assertEquals(d, leido)
        assertEquals(listOf(false, true), leido.entradas.single().paginas.map { it.horizontal })
    }

    @Test
    fun bloquesSinCambiosNoSeGuardanYLaPlantillaDejaDeEstarCompleta() {
        assertTrue(PlantillaEnHoja("p", PlantillaNativa.MI_DIA).completa)
        assertFalse(rutinaH.completa)
        val conVacio = PaginaDiario(plantillas = listOf(rutinaH.copy(bloques = rutinaH.bloques + ("fecha" to AjusteBloque()))))
        val leida = Diario.desdeJson(Diario.aJson(DatosDiario(entradas = listOf(a.copy(paginas = listOf(conVacio)))))).entradas.single().paginas.single()
        assertEquals(rutinaH.bloques, leida.plantillas.single().bloques)
    }

    @Test
    fun plantillasDeLaAppTienenBloquesValidos() {
        PlantillaNativa.entries.forEach { p ->
            val d = disenoDe(p)
            val ids = d.bloques.map { it.id }
            assertEquals("bloques repetidos en $p", ids.size, ids.toSet().size)
            val campos = d.bloques.flatMap { it.campos }.map { it.id }
            assertEquals("campos repetidos en $p", campos.size, campos.toSet().size)
            d.bloques.forEach { b ->
                assertTrue("$p/${b.id} fuera de la hoja", b.x >= -0.001f && b.y >= -0.001f && b.x + b.ancho <= 1.001f && b.y + b.alto <= 1.001f)
            }
        }
        // Las de cuaderno con anillos de cada orientación.
        assertEquals(
            listOf(PlantillaNativa.RUTINA_HORIZONTAL, PlantillaNativa.SEMANA_HORIZONTAL, PlantillaNativa.METAS_HORIZONTAL),
            PlantillaNativa.entries.filter { it.horizontal }
        )
    }

    // ── Stickers y emojis ──

    @Test
    fun stickersSeGuardanConSuGiro() {
        val hoja = PaginaDiario(
            elementos = listOf(
                ElementoHoja("s1", TipoElemento.STICKER, 0.2f, 0.3f, 0.3f, sticker = StickerNativo.RAMO.id, giro = 35f),
                ElementoHoja("s2", TipoElemento.STICKER, 0.5f, 0.5f, 0.2f, proporcion = 1f, sticker = Diario.PREFIJO_EMOJI + "\uD83D\uDD25")
            )
        )
        val leida = Diario.desdeJson(Diario.aJson(DatosDiario(entradas = listOf(a.copy(paginas = listOf(hoja)))))).entradas.single().paginas.single()
        assertEquals(hoja.elementos, leida.elementos)
        // Giro normalizado y stickers desconocidos fuera.
        assertEquals(-170f, ElementoHoja("g", TipoElemento.STICKER, 0f, 0f, 0.3f, sticker = "sol", giro = 190f).limitado().giro, 0.001f)
        assertFalse(Diario.stickerValido("dinosaurio"))
        assertFalse(Diario.stickerValido(Diario.PREFIJO_EMOJI + "hola"))
        assertTrue(Diario.stickerValido(StickerNativo.GATO.id))
    }

    @Test
    fun emojisDelTextoSeEncuentranEnteros() {
        val fuego = "\uD83D\uDD25"
        val corazon = "\u2764\uFE0F"
        val texto = "Hoy $fuego y $corazon fin"
        val e = Diario.emojis(texto)
        assertEquals(listOf(fuego, corazon), e.map { texto.substring(it.first, it.last + 1) })
        assertEquals(emptyList<IntRange>(), Diario.emojis("Sin emojis 123 #"))
        // Elegido: el de la selección; con el cursor quieto, el que está junto al cursor; si no, el último.
        val iFuego = texto.indexOf(fuego)
        assertEquals(e[0], Diario.emojiElegido(texto, iFuego, iFuego + 2))
        assertEquals(e[0], Diario.emojiElegido(texto, iFuego + 2, iFuego + 2))
        assertEquals(e[1], Diario.emojiElegido(texto, 0, 0))
        assertEquals(null, Diario.emojiElegido("nada", 0, 0))
    }

    @Test
    fun trazosSeSimplificanSinCambiarSuForma() {
        // Una recta con 1000 puntos queda en sus dos extremos.
        val recta = (0 until 1000).flatMap { listOf(it.toFloat(), 2f * it) }
        assertEquals(listOf(0f, 0f, 999f, 1998f), Diario.simplificarTrazo(recta, 0.5f, 1500))
        // Una curva conserva la forma: ningún punto original queda a más de la tolerancia.
        val curva = (0 until 2000).flatMap { val t = it / 100f; listOf(t * 50f, kotlin.math.sin(t) * 80f) }
        val simple = Diario.simplificarTrazo(curva, 0.5f, 1500)
        assertTrue(simple.size < curva.size)
        assertEquals(curva.take(2), simple.take(2))
        assertEquals(curva.takeLast(2), simple.takeLast(2))
        // Con tope: nunca más puntos que el máximo.
        val zigzag = (0 until 3000).flatMap { listOf(it.toFloat(), if (it % 2 == 0) 0f else 40f) }
        assertTrue(Diario.simplificarTrazo(zigzag, 0.5f, 1500).size / 2 <= 1500)
        // Muy cortos: igual.
        assertEquals(listOf(1f, 2f, 3f, 4f), Diario.simplificarTrazo(listOf(1f, 2f, 3f, 4f), 0.5f, 1500))
    }

    @Test
    fun monoDelFondoSeGuardaYSeLimita() {
        val hojas = listOf(
            PaginaDiario(fondo = FondoHoja(FondoNativo.PAPEL_VINO, mono = 1.4f)),
            PaginaDiario(fondo = FondoHoja(FondoNativo.PAPEL_VINO, mono = 0f)),
            PaginaDiario(fondo = FondoHoja(FondoNativo.PAPEL_VINO))
        )
        val leidas = Diario.desdeJson(Diario.aJson(DatosDiario(entradas = listOf(a.copy(paginas = hojas))))).entradas.single().paginas
        assertEquals(hojas.map { it.fondo }, leidas.map { it.fondo })
        // Quitado = 0; si no, entre el mínimo y el máximo.
        assertEquals(0f, FondoHoja(FondoNativo.PAPEL_VINO, mono = -3f).limitado().mono, 0f)
        assertEquals(FondoHoja.MONO_MAX, FondoHoja(FondoNativo.PAPEL_VINO, mono = 9f).limitado().mono, 0f)
        assertEquals(FondoHoja.MONO_MIN, FondoHoja(FondoNativo.PAPEL_VINO, mono = 0.1f).limitado().mono, 0f)
    }

    @Test
    fun etiquetasDePlantillaSeEditanYSeGuardan() {
        val pl = PlantillaEnHoja("d", PlantillaNativa.DESTINOS_SONADOS)
        val hoja = PaginaDiario(plantillas = listOf(pl))
        // Títulos y secciones son etiquetas editables; los renglones no.
        assertTrue(esEtiquetaDe(hoja, pl.clave("t")))
        assertTrue(esEtiquetaDe(hoja, pl.clave("e_deseos_a")))
        assertFalse(esEtiquetaDe(hoja, pl.clave("deseos_a_0")))
        assertFalse(esEtiquetaDe(hoja, "otra/t"))
        // Lo escrito y una etiqueta borrada del todo se conservan al guardar.
        val editada = hoja.copy(campos = mapOf(pl.clave("t") to "Recetas favoritas", pl.clave("e_deseos_a") to Diario.ETIQUETA_VACIA))
        val leida = Diario.desdeJson(Diario.aJson(DatosDiario(entradas = listOf(a.copy(paginas = listOf(editada)))))).entradas.single().paginas.single()
        assertEquals(editada.campos, leida.campos)
    }

    @Test
    fun musicaYFotosDeViajeSeGuardan() {
        val datos = DatosMusica("Viva la vida", "Coldplay", "Atardecer en la playa", EstiloMusica.OCEANO)
        val pl = PlantillaEnHoja("v", PlantillaNativa.POSTAL_RECUERDO)
        val hoja = PaginaDiario(
            plantillas = listOf(pl),
            campos = mapOf(pl.clave("foto") to Diario.PREFIJO_FOTO_CAMPO + "postal.jpg", pl.clave("lugar") to "Cartagena"),
            elementos = listOf(
                ElementoHoja("m", TipoElemento.MUSICA, 0.1f, 0.3f, 0.72f, proporcion = PROPORCION_MUSICA, imagen = "portada.jpg", musica = datos)
            )
        )
        val leida = Diario.desdeJson(Diario.aJson(DatosDiario(entradas = listOf(a.copy(paginas = listOf(hoja)))))).entradas.single().paginas.single()
        assertEquals(hoja.elementos, leida.elementos)
        assertEquals(hoja.campos, leida.campos)
        // La foto del marco y la portada cuentan como archivos de la hoja (no se borran al limpiar).
        assertTrue(leida.archivos.containsAll(listOf("postal.jpg", "portada.jpg")))
        // Las 6 plantillas de viaje: verticales, con algo para escribir, y las de foto con su marco.
        val viajes = listOf(
            PlantillaNativa.DESTINOS_SONADOS, PlantillaNativa.ITINERARIO, PlantillaNativa.BITACORA_RUTA,
            PlantillaNativa.LISTA_MALETA, PlantillaNativa.GASTOS_VIAJE, PlantillaNativa.POSTAL_RECUERDO
        )
        viajes.forEach { p ->
            assertFalse(p.horizontal)
            assertTrue("$p sin campos", disenoDe(p).bloques.flatMap { it.campos }.any { it.tipo == TipoCampo.BLOQUE || it.tipo == TipoCampo.CASILLA })
        }
        assertEquals(2, disenoDe(PlantillaNativa.DESTINOS_SONADOS).bloques.flatMap { it.campos }.count { it.tipo == TipoCampo.FOTO })
        assertEquals(1, disenoDe(PlantillaNativa.POSTAL_RECUERDO).bloques.flatMap { it.campos }.count { it.tipo == TipoCampo.FOTO })
    }

    @Test
    fun metasDelAnioSeTachanYSeGuardan() {
        // La escalera: un escalón (bloque) por meta, cada meta con su casilla para tacharla.
        val escalera = disenoDe(PlantillaNativa.ESCALERA_METAS)
        val metas = escalera.bloques.filter { it.id.startsWith("escalon_") }
        assertEquals(8, metas.size)
        assertTrue(metas.all { b -> b.campos.single().tipo == TipoCampo.CASILLA })
        listOf(PlantillaNativa.SENDERO_METAS, PlantillaNativa.METAS_AREAS, PlantillaNativa.LISTA_METAS).forEach { p ->
            assertTrue("$p sin metas tachables", disenoDe(p).bloques.flatMap { it.campos }.count { it.tipo == TipoCampo.CASILLA } >= 6)
        }
        // Texto y tachado de cada meta quedan en la hoja (y en el JSON).
        val pl = PlantillaEnHoja("e", PlantillaNativa.ESCALERA_METAS)
        val hoja = PaginaDiario(plantillas = listOf(pl), campos = mapOf(pl.clave("meta_0") to "1", pl.clave("meta_0_t") to "Correr 5 km"))
        val leida = Diario.desdeJson(Diario.aJson(DatosDiario(entradas = listOf(a.copy(paginas = listOf(hoja)))))).entradas.single().paginas.single()
        assertEquals(hoja.campos, leida.campos)
    }

    @Test
    fun bloqueMovidoOQuitadoSeColoca() {
        val d = disenoDe(PlantillaNativa.RUTINA_HORIZONTAL)
        val colocados = d.colocado(rutinaH.bloques)
        assertTrue(colocados.none { it.id == "sueno" })
        assertEquals(d.bloques.size - 1, colocados.size)
        val antes = d.bloques.first { it.id == "metas" }
        val despues = colocados.first { it.id == "metas" }
        assertEquals(antes.x + 0.1f, despues.x, 0.0001f)
        assertEquals(antes.y - 0.05f, despues.y, 0.0001f)
        assertEquals(antes.campos.map { it.x + 0.1f }, despues.campos.map { it.x })
    }

    @Test
    fun plantillaPropiaAnteriorSeLeeComoHoja() {
        val json = """{"version":1,"entradas":[],"categorias":[],"plantillas":[
            {"id":"v","nombre":"Vieja","elementos":[{"id":"t","tipo":"texto","x":0.1,"y":0.1,"ancho":0.6,"texto":"Hola"}]}]}"""
        val p = Diario.desdeJson(json).plantillas.single()
        assertEquals("Vieja", p.nombre)
        assertEquals(listOf("Hola"), p.hoja.elementos.map { it.texto })
    }

    @Test
    fun guardarHojaComoPlantillaQuitaFotosYLoEscrito() {
        val hoja = PaginaDiario(
            elementos = listOf(
                ElementoHoja("t", TipoElemento.TEXTO, 0.1f, 0.1f, 0.6f, texto = "Título"),
                ElementoHoja("i", TipoElemento.IMAGEN, 0.1f, 0.5f, 0.6f, imagen = "foto.jpg")
            ),
            plantillas = listOf(PlantillaEnHoja("p", PlantillaNativa.CARTA)),
            campos = mapOf("p/cuerpo" to "Querido diario"),
            fondo = FondoHoja(imagen = "fondo.jpg"),
            horizontal = true
        )
        val d = Diario.disenoParaPlantilla(hoja)
        assertEquals(listOf("Título"), d.elementos.map { it.texto })
        assertTrue(d.elementos.none { it.id == "t" })
        assertEquals(emptyMap<String, String>(), d.campos)
        assertEquals(null, d.fondo)
        assertEquals(hoja.plantillas, d.plantillas)
        assertTrue(d.horizontal)
    }

    @Test
    fun aplicarDisenoReemplazaPlantillaVaciaYConservaLoDemas() {
        val hoja = PaginaDiario(
            elementos = listOf(ElementoHoja("mio", TipoElemento.TEXTO, 0.1f, 0.1f, 0.6f, texto = "Lo mío")),
            plantillas = listOf(
                PlantillaEnHoja("vacia", PlantillaNativa.NOTAS_RAYADAS),
                PlantillaEnHoja("usada", PlantillaNativa.CARTA, escala = 0.5f)
            ),
            campos = mapOf("usada/cuerpo" to "Hola", "vacia/fecha" to "hoy"),
            fondo = FondoHoja(FondoNativo.KRAFT)
        )
        val bloques = mapOf("titulo" to AjusteBloque(quitado = true))
        val propia = PlantillaHoja(
            "x", "Mía", PaginaDiario(
                elementos = listOf(ElementoHoja("t", TipoElemento.TEXTO, 0.2f, 0.2f, 0.5f, texto = "Plantilla")),
                plantillas = listOf(PlantillaEnHoja("a", PlantillaNativa.MI_DIA, bloques = bloques)),
                estilos = mapOf("a/tareas" to ElementoHoja("a/tareas", TipoElemento.TEXTO, 0f, 0f, 1f, cursiva = true)),
                fondo = FondoHoja(FondoNativo.AURORA)
            )
        )
        val r = Diario.aplicarDiseno(hoja, propia)!!
        assertEquals(listOf("Lo mío", "Plantilla"), r.elementos.map { it.texto })
        assertEquals("mio", r.elementos[0].id)
        assertTrue(r.elementos[1].id != "t")
        // La vacía a hoja completa se va (con su fecha); la usada se queda; la nueva va encima.
        assertEquals(listOf("usada"), r.plantillas.dropLast(1).map { it.id })
        val nueva = r.plantillas.last()
        assertEquals(PlantillaNativa.MI_DIA, nueva.tipo)
        assertEquals(bloques, nueva.bloques)
        assertTrue(nueva.id != "a")
        assertEquals(mapOf("usada/cuerpo" to "Hola"), r.campos)
        assertEquals(true, r.estilos[nueva.clave("tareas")]?.cursiva)
        assertEquals(FondoNativo.AURORA, r.fondo?.tipo)
        // Sin fondo propio, la hoja conserva el suyo.
        assertEquals(FondoNativo.KRAFT, Diario.aplicarDiseno(hoja, propia.copy(hoja = propia.hoja.copy(fondo = null)))!!.fondo?.tipo)
    }

    @Test
    fun aplicarDisenoRespetaElTopeDePlantillas() {
        val llena = PaginaDiario(
            plantillas = List(Diario.MAX_PLANTILLAS_HOJA) { PlantillaEnHoja("p$it", PlantillaNativa.CARTA, escala = 0.5f) }
        )
        val propia = PlantillaHoja("x", "Mía", PaginaDiario(plantillas = listOf(PlantillaEnHoja("a", PlantillaNativa.LISTAS_PASTEL))))
        assertEquals(null, Diario.aplicarDiseno(llena, propia))
    }

    // ───── Toma de agua ─────

    @Test
    fun aguaEmpiezaEnCeroCadaDiaYConservaLaMeta() {
        val ayer = AguaDiario(metaMl = 2500, vasoMl = 330, dia = "20261215", tomadoMl = 1800)
        val hoy = ayer.deHoy("20261216")
        assertEquals(0, hoy.tomadoMl)
        assertEquals(2500, hoy.metaMl)
        assertEquals(330, hoy.vasoMl)
        assertEquals(ayer, ayer.deHoy("20261215"))
    }

    @Test
    fun aguaNoSeBorraSiLaFechaSeAtrasa() {
        val hoy = AguaDiario(dia = "20261216", tomadoMl = 1500)
        // Reloj atrasado a ayer: se sigue con lo de hoy, no empieza en 0 ni lo pisa.
        assertEquals(hoy, hoy.deHoy("20261215"))
        val mas = hoy.sumar(250, "20261215")
        assertEquals("20261216", mas.dia)
        assertEquals(1750, mas.tomadoMl)
        // De vuelta a la fecha real: está todo.
        assertEquals(1750, mas.deHoy("20261216").tomadoMl)
        // Un día nuevo de verdad sí empieza en 0.
        assertEquals(0, mas.deHoy("20261217").tomadoMl)
        // Sin día guardado, se toma el de hoy.
        assertEquals("20261216", AguaDiario().sumar(250, "20261216").dia)
    }

    @Test
    fun aguaSumaRestaSinBajarDeCero() {
        val a = AguaDiario().sumar(250, "20261216").sumar(250, "20261216")
        assertEquals(500, a.tomadoMl)
        assertEquals(0, a.sumar(-900, "20261216").tomadoMl)
        assertEquals(0.25f, a.progreso, 0.0001f)
    }

    @Test
    fun aguaBarraRedondeaDeCincuentaEnCincuenta() {
        assertEquals(1000, AguaDiario.mlEnFraccion(0.5f, 2000))
        assertEquals(1050, AguaDiario.mlEnFraccion(0.52f, 2000))
        assertEquals(2000, AguaDiario.mlEnFraccion(1.4f, 2000))
        assertEquals(0, AguaDiario.mlEnFraccion(-1f, 2000))
    }

    // ───── Mis ahorros ─────

    @Test
    fun alcanciaPintaLosEscalonesNuevosConElColorElegido() {
        val rosa = AlcanciaDiario.COLORES[0]
        val verde = AlcanciaDiario.COLORES[4]
        var a = AlcanciaDiario().configurar("", 1000, 10)
        a = a.echar(250) // escalones 0, 1 y la mitad del 2
        assertEquals(3, a.tocados)
        assertEquals(2, a.llenos)
        assertEquals(setOf(0, 1, 2), a.colores.keys)
        assertTrue(a.colores.values.all { it == rosa })
        a = a.copy(color = verde).echar(150) // 400: llega al 3
        assertEquals(rosa, a.colorNivel(2))
        assertEquals(verde, a.colorNivel(3))
        // Sacar suelta los colores de los escalones que quedan vacíos.
        a = a.sacar(300)
        assertEquals(setOf(0), a.colores.keys)
        assertEquals(0, a.sacar(5000).ahorrado)
    }

    @Test
    fun alcanciaTocarSoloPintaNuncaLlena() {
        val morado = AlcanciaDiario.COLORES[6]
        var a = AlcanciaDiario().configurar("", 1000, 10).echar(200).copy(color = morado)
        a = a.pintarNivel(0) // ya tenía ahorro: se pinta
        assertEquals(200, a.ahorrado)
        assertEquals(morado, a.colorNivel(0))
        // Un escalón vacío (incluido el último) no cambia nada: no se llena por un toque.
        assertEquals(a, a.pintarNivel(5))
        assertEquals(a, a.pintarNivel(9))
    }

    @Test
    fun montosConPuntosDeMiles() {
        assertEquals("3.000.000", AlcanciaDiario.conPuntos("3000000"))
        assertEquals("950", AlcanciaDiario.conPuntos("950"))
        assertEquals("12.500", AlcanciaDiario.conPuntos("12500"))
        assertEquals("$ 1.250.000", dineroTexto(1_250_000))
        // El campo guarda solo dígitos, aunque se pegue con puntos.
        assertEquals("3000000", AlcanciaDiario.montoAlEscribir("3.000.000"))
        assertEquals("50", AlcanciaDiario.montoAlEscribir("0050"))
    }

    @Test
    fun cursorSaltaLosPuntosDeMiles() {
        val t = MilesConPuntos.filter(androidx.compose.ui.text.AnnotatedString("3000000"))
        assertEquals("3.000.000", t.text.text)
        assertEquals(9, t.offsetMapping.originalToTransformed(7)) // al final
        assertEquals(1, t.offsetMapping.originalToTransformed(1)) // después del 3
        assertEquals(5, t.offsetMapping.originalToTransformed(4)) // "3.000|.000"
        assertEquals(7, t.offsetMapping.originalToTransformed(5)) // "3.000.0|00"
        assertEquals(1, t.offsetMapping.transformedToOriginal(2)) // justo después del primer punto
        assertEquals(7, t.offsetMapping.transformedToOriginal(9))
    }

    @Test
    fun alcanciaElUltimoEscalonEsLaMetaExacta() {
        val a = AlcanciaDiario().configurar("", 1001, 3)
        assertEquals(333, a.valorNivel(0))
        assertEquals(1001, a.valorNivel(2))
        // Nunca más escalones que la meta.
        assertEquals(4, AlcanciaDiario().configurar("", 4, 10).niveles)
    }

    @Test
    fun aguaYAlcanciaSeGuardanEnElJsonDelDiario() {
        val d = DatosDiario(
            agua = AguaDiario(metaMl = 3000, vasoMl = 500, dia = "20261216", tomadoMl = 1250),
            alcancia = AlcanciaDiario().configurar("Viaje", 500_000, 8).echar(130_000)
        )
        assertEquals(d, Diario.desdeJson(Diario.aJson(d)))
        // Un diario anterior (sin estas claves) los lee sin usar.
        val viejo = Diario.desdeJson(Diario.aJson(DatosDiario()).replace("\"agua\"", "\"x1\"").replace("\"alcancia\"", "\"x2\""))
        assertEquals(AguaDiario(), viejo.agua)
        assertEquals(AlcanciaDiario(), viejo.alcancia)
    }

    // ───── Libro por defecto ─────

    @Test
    fun libroFijoMarcaYBorraHorasYNiveles() {
        val f = LibroFijo.fecha(2026, 11, 16)
        assertEquals("2026-12-16", f)
        var l = LibroFijo().conHora(f, 23, 1).conHora(f, 2, 2)
        assertEquals(1, l.horaDescanso(f, 23))
        assertEquals(2, l.horaDescanso(f, 2))
        assertEquals(2, l.horasMarcadas(f))
        l = l.conHora(f, 23, 0).conHora(f, 2, 0)
        assertTrue(l.descanso.isEmpty()) // sin horas marcadas no queda nada guardado
        l = l.conNivel(LibroFijo.REG_ANSIEDAD, f, 3)
        assertEquals(3, l.nivel(LibroFijo.REG_ANSIEDAD, f))
        assertEquals(0, l.nivel(LibroFijo.REG_TIBURON, f))
        assertEquals(0, l.conNivel(LibroFijo.REG_ANSIEDAD, f, 0).nivel(LibroFijo.REG_ANSIEDAD, f))
    }

    @Test
    fun lecturaAvanzaYSeTermina() {
        var i = ItemLectura(1, TipoLectura.LIBRO, "Cien años", total = 3)
        i = i.avanzar(1)
        assertEquals(EstadoLectura.EN_CURSO, i.estado)
        i = i.avanzar(5)
        assertEquals(3, i.avance)
        assertEquals(EstadoLectura.TERMINADO, i.estado)
        assertEquals(EstadoLectura.EN_CURSO, i.avanzar(-1).estado)
        val peli = ItemLectura(2, TipoLectura.PELICULA, "Coco").siguienteEstado().siguienteEstado()
        assertEquals(EstadoLectura.TERMINADO, peli.estado)
        assertEquals(LibroFijo(), LibroFijo().agregarLectura(ItemLectura(3, TipoLectura.SERIE, "  ")))
    }

    @Test
    fun libroFijoSeGuardaEnElJsonYSeCombina() {
        val f = LibroFijo.fecha(2026, 0, 5)
        val libro = LibroFijo(
            titulo = "Mi año\n2026",
            // Diseño, color, letra y título movido/girado/agrandado, como en los demás diarios.
            portada = PortadaDiario(
                estilo = EstiloPortada.CUERO, color = Diario.PALETA_PORTADA[3], fuente = FuenteDiario.CAVEAT,
                tituloX = 0.2f, tituloY = -0.25f, giro = 15f, escala = 1.5f
            )
        )
            .conMejor(f, "Vi el mar")
            .conHora(f, 22, 1)
            .conNivel(LibroFijo.REG_CALIFICAR, f, 5)
            .agregarLectura(ItemLectura(10, TipoLectura.SERIE, "Dark", avance = 4, total = 26, estrellas = 4))
        val d = DatosDiario(libroFijo = libro)
        assertEquals(d, Diario.desdeJson(Diario.aJson(d)))
        // Al importar una copia: lo local manda y se suman los días que faltan.
        val otro = LibroFijo.fecha(2026, 0, 6)
        val copia = LibroFijo(titulo = "Otro").conMejor(f, "De la copia").conMejor(otro, "Nuevo")
        val r = LibroFijo.combinar(libro, copia)
        assertEquals("Mi año\n2026", r.titulo)
        assertEquals("Vi el mar", r.mejor(f))
        assertEquals("Nuevo", r.mejor(otro))
        assertEquals("Otro", LibroFijo.combinar(LibroFijo(), copia).titulo)
    }

    @Test
    fun diasFuturosDelLibroFijo() {
        val hoy = LibroFijo.fecha(2026, 11, 16)
        assertFalse(esDiaFuturo(hoy, hoy))
        assertFalse(esDiaFuturo(LibroFijo.fecha(2026, 11, 15), hoy))
        assertTrue(esDiaFuturo(LibroFijo.fecha(2026, 11, 17), hoy))
        assertTrue(esDiaFuturo(LibroFijo.fecha(2027, 0, 1), hoy))
        assertFalse(esDiaFuturo(LibroFijo.fecha(2025, 11, 31), hoy))
    }

    @Test
    fun libroFijoLeePortadaViejaSoloConColor() {
        // Antes del editor completo solo se guardaba el color: se conserva sobre la tapa dura.
        val viejo = org.json.JSONObject().put("titulo", "X").put("color", Diario.PALETA_PORTADA[2])
        val l = LibroFijo.leer(viejo)
        assertEquals(EstiloPortada.TAPA_DURA, l.portada.estilo)
        assertEquals(Diario.PALETA_PORTADA[2], l.portada.color)
    }

    @Test
    fun notaDeVozSeGuardaYCuentaComoArchivo() {
        val nota = ElementoHoja(
            "v", TipoElemento.AUDIO, 0.2f, 0.4f, 0.7f,
            proporcion = PROPORCION_AUDIO, audio = "nota.m4a", duracionMs = 83_000L
        )
        val hoja = PaginaDiario(elementos = listOf(nota))
        val leida = Diario.desdeJson(Diario.aJson(DatosDiario(entradas = listOf(a.copy(paginas = listOf(hoja)))))).entradas.single().paginas.single()
        // Posición, tamaño, archivo y duración vuelven iguales.
        assertEquals(hoja.elementos, leida.elementos)
        // El archivo cuenta como de la hoja: no se borra al limpiar y va en la copia .zip.
        assertTrue("nota.m4a" in leida.archivos)
        assertEquals(listOf("nota.m4a"), leida.audios)
        assertEquals("01:23", tiempoAudio(83_000L))
        assertEquals("10:00", tiempoAudio(Diario.MAX_AUDIO_MS))
        // Tamaño y duración dentro de los límites.
        val limitada = nota.copy(ancho = 5f, duracionMs = Diario.MAX_AUDIO_MS * 3).limitado()
        assertEquals(1f, limitada.ancho, 0f)
        assertEquals(Diario.MAX_AUDIO_MS, limitada.duracionMs)
    }

    @Test
    fun notaDeVozSinArchivoORutaSeOmite() {
        val nota = ElementoHoja("v", TipoElemento.AUDIO, 0.1f, 0.1f, 0.6f, proporcion = PROPORCION_AUDIO, audio = "ok.m4a", duracionMs = 5000L)
        val hoja = PaginaDiario(elementos = listOf(nota, nota.copy(id = "sin"), nota.copy(id = "ruta")))
        val raiz = JSONObject(Diario.aJson(DatosDiario(entradas = listOf(a.copy(paginas = listOf(hoja))))))
        val lista = raiz.getJSONArray("entradas").getJSONObject(0).getJSONArray("paginas").getJSONObject(0).getJSONArray("elementos")
        lista.getJSONObject(1).remove("audio")
        lista.getJSONObject(2).put("audio", "../../secreto.m4a")
        val leidos = Diario.desdeJson(raiz.toString()).entradas.single().paginas.single().elementos
        // Sin archivo o con una ruta, la nota no se carga (nunca se lee fuera de la carpeta del diario).
        assertEquals(listOf("v"), leidos.map { it.id })
    }
}
