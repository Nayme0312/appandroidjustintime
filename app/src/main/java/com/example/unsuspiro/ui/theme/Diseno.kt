package com.example.unsuspiro.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ───────────────────────────────────────────────────────────────
//  Sistema de diseño de JUST IN TIME.
//  Radios, espacios, alturas, elevaciones y estilos de iconos y botones en un solo lugar.
//  Las pantallas nuevas o modernizadas usan estos valores en lugar de números sueltos.
//
//  Reglas:
//  - Iconos: conjunto Material "Rounded" (Icons.Rounded / Icons.AutoMirrored.Rounded).
//  - Botones: forma de píldora, alto mínimo 52 dp (principal 56 dp); jerarquía
//    Principal (relleno) > Secundario (contorno) > Texto.
//  - Tarjetas: superficie plana con UN solo recurso de separación (borde fino O elevación
//    leve, nunca ambos), radio 20 dp.
//  - Sin sombras de color ni brillos neón; degradados solo donde aportan profundidad.
// ───────────────────────────────────────────────────────────────

/**
 * Colores semánticos de las pantallas modernizadas (Dashboard, hojas, formularios, calendario,
 * navegación). Son NUEVOS: no cambian los colores de marca de Color.kt, que también usan las
 * pantallas protegidas (inicio de sesión, alarma, aviso de cita e historial).
 */
object ColoresJit {
    // ── Superficies claras ──
    /** Fondo verde muy suave: notas, filas resaltadas, controles. */
    val mentaSuave = Color(0xFFF1F8F2)
    /** Resalte de "es hora" en fondos claros. */
    val mentaResaltada = Color(0xFFE4F5EA)
    /** Verde muy oscuro para detalles sobre verde de marca. */
    val verdeNoche = Color(0xFF0F3D1E)

    // ── Textos sobre fondos claros ──
    /** Dosis y datos secundarios. */
    val textoVerdeSecundario = Color(0xFF4A6B53)
    /** Etiquetas, ayudas y textos de apoyo (contraste 5.6:1 sobre blanco; antes 6B756D, 4.7:1). */
    val textoApagado = Color(0xFF5E6A62)
    /** Textos deshabilitados o de días pasados. */
    val textoDeshabilitado = Color(0xFF9AA39D)

    /** Fondo de la etiqueta "No se confirmó" (texto en RojoAlerta: contraste 5.9:1). */
    val rojoSuave = Color(0xFFFDECEA)

    // ── Bordes claros ──
    val divisorClaro = Color(0xFFE3EBE5)
    val bordeOpcion = Color(0xFFD5DCD6)

    // ── Superficies oscuras (Dashboard y barra) ──
    /** Pista vacía de los anillos de progreso. */
    val pistaAnillo = Color(0xFF1E2A24)
    /** Fondo de la barra de navegación inferior. */
    val fondoBarra = Color(0xFF111915)

    /**
     * Colores de los recordatorios en el calendario: vivos y con texto blanco legible
     * (contraste ≥ 4.5:1). El primero es el verde de marca.
     */
    val paletaRecordatorios = listOf(
        Color(0xFF1F6B33), // verde
        Color(0xFF1565C0), // azul
        Color(0xFF7B3FA0), // morado
        Color(0xFFB4431A), // naranja tostado
        Color(0xFF00796B), // verde azulado
        Color(0xFFAD1457), // frambuesa
        Color(0xFF4E5BA6), // índigo
        Color(0xFF8A5A00)  // ámbar oscuro
    )
}

/** Radios de esquina. */
object Radios {
    val chico = 10.dp      // chips, etiquetas
    val campo = 14.dp      // campos de texto, filas tocables
    val tarjeta = 20.dp    // tarjetas y celdas destacadas
    val hoja = 28.dp       // hojas inferiores y diálogos
}

/** Formas listas para usar. */
object Formas {
    val chico = RoundedCornerShape(Radios.chico)
    val campo = RoundedCornerShape(Radios.campo)
    val tarjeta = RoundedCornerShape(Radios.tarjeta)
    val hoja = RoundedCornerShape(topStart = Radios.hoja, topEnd = Radios.hoja)
    /** Píldora: todos los botones de acción. */
    val boton = RoundedCornerShape(percent = 50)
}

/** Escala de espacios (múltiplos de 4). */
object Espacios {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
}

/** Alturas mínimas: áreas táctiles cómodas. */
object Alturas {
    val boton = 52.dp
    val botonPrincipal = 56.dp
    val tactilMinima = 48.dp
}

/** Elevaciones (sombras neutras y leves). */
object Elevaciones {
    val ninguna = 0.dp
    val tarjeta = 1.dp
    val flotante = 6.dp
}

/** Tamaños de icono. */
object TamIconos {
    val chico = 20.dp
    val normal = 24.dp
    val grande = 28.dp
}

/**
 * Escala tipográfica de las pantallas modernizadas. Tamaños generosos (pensados para leerse
 * sin esfuerzo) y pocos pesos: Bold para títulos y datos, Black solo para cifras grandes.
 * No reemplaza Type.kt (lo usan también las pantallas protegidas).
 */
object Tipografia {
    val tituloPantalla = 25.sp   // encabezado de pantalla completa
    val tituloHoja = 24.sp       // encabezado de hoja inferior
    val tituloDialogo = 22.sp    // títulos de diálogo y nombre destacado
    val valorCampo = 22.sp       // valor de un campo tocable (fecha, hora, cantidad)
    val tituloTarjeta = 20.sp    // nombre en una tarjeta de lista
    val tituloSeccion = 19.sp
    val cuerpo = 17.sp
    val apoyo = 15.sp
    val etiqueta = 13.sp
    val pesoTitulo = FontWeight.Bold
    val pesoCifra = FontWeight.Black // solo números grandes (contadores, ruedas)
}

/** Tamaños de texto de los botones. */
object TextoBoton {
    val principal = 18.sp
    val normal = 16.sp
}

/** Bordes finos y discretos. */
object Bordes {
    val sutilClaro = BorderStroke(1.dp, ColoresJit.divisorClaro)
    val sutilOscuro = BorderStroke(1.dp, BordeDashboard)
}

/** Icono de confirmación usado en estados "tomada" (relleno = estado completado). */
val IconoCompletado = Icons.Rounded.Check
