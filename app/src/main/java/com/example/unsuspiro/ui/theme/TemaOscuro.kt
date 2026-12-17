package com.example.unsuspiro.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * Tema oscuro de Calendario, Recordatorios, Medicinas y sus hojas/diálogos: mismo fondo negro
 * que Inicio y el acento elegido en Ajustes ([AcentoApp]).
 *
 * - [TemaOscuroJit] envuelve SOLO esas pantallas: inicio de sesión, alarma, aviso de cita,
 *   suscripción e historial siguen con sus colores (no se tocan).
 * - Dentro, los componentes de Material (calendario de fechas, campos, diálogos) salen oscuros
 *   sin configurarlos uno por uno, y los botones de BotonesJit usan el acento por defecto.
 * - Contrastes sobre [FondoDashboard] / [TarjetaDashboard]: texto ≥ 11:1, apoyo ≥ 7:1,
 *   bordes de campo ≥ 3:1.
 */
object Oscuro {
    val fondo = FondoDashboard
    val tarjeta = TarjetaDashboard
    val tarjetaAlta = TarjetaDashboardAlta
    /** Campos de texto, filas y controles dentro de una tarjeta. */
    val campo = FilaDashboard
    /** Borde fino de tarjetas. */
    val borde = BordeDashboard
    /** Contorno de campos y controles (más visible que [borde]: 3:1). */
    val bordeCampo = Color(0xFF5B6B64)

    val texto = Color.White
    val textoSecundario = TextoSecundarioDash
    /** Etiquetas y ayudas (≈7:1). */
    val textoApagado = Color(0xFF9AA8A1)
    /** Días pasados o deshabilitados. */
    val textoDeshabilitado = Color(0xFF5F6B66)

    val acento: Color get() = NeonVerde
    /** Texto e íconos encima del acento (casi negro: ≥ 6:1 con los tres acentos). */
    val sobreAcento = FondoDashboard
    /** Fondo suave del acento ya mezclado con la tarjeta (opaco). */
    val acentoSuave: Color get() = NeonVerde.copy(alpha = 0.16f).compositeOver(TarjetaDashboard)

    val error = RojoErrorNeon
    val errorSuave = RojoErrorNeon.copy(alpha = 0.14f).compositeOver(TarjetaDashboard)
}

/** true dentro de [TemaOscuroJit]: los botones y la rueda de hora eligen su versión oscura. */
val LocalSuperficieOscura = staticCompositionLocalOf { false }

@Composable
fun TemaOscuroJit(content: @Composable () -> Unit) {
    val acento = Oscuro.acento
    val esquema = darkColorScheme(
        primary = acento,
        onPrimary = Oscuro.sobreAcento,
        primaryContainer = Oscuro.acentoSuave,
        onPrimaryContainer = Color.White,
        secondary = acento,
        onSecondary = Oscuro.sobreAcento,
        secondaryContainer = Oscuro.acentoSuave,
        onSecondaryContainer = Color.White,
        tertiary = acento,
        onTertiary = Oscuro.sobreAcento,
        tertiaryContainer = Oscuro.acentoSuave,
        onTertiaryContainer = Color.White,
        background = Oscuro.fondo,
        onBackground = Color.White,
        surface = Oscuro.tarjeta,
        onSurface = Color.White,
        surfaceVariant = Oscuro.campo,
        onSurfaceVariant = Oscuro.textoSecundario,
        surfaceContainerLowest = Oscuro.fondo,
        surfaceContainerLow = Oscuro.tarjeta,
        surfaceContainer = Oscuro.tarjeta,
        surfaceContainerHigh = Oscuro.tarjeta,
        surfaceContainerHighest = Oscuro.campo,
        inverseSurface = Color.White,
        inverseOnSurface = Oscuro.fondo,
        outline = Oscuro.bordeCampo,
        outlineVariant = Oscuro.borde,
        error = Oscuro.error,
        onError = Oscuro.fondo,
        scrim = Color.Black
    )
    MaterialTheme(
        colorScheme = esquema,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes
    ) {
        CompositionLocalProvider(LocalSuperficieOscura provides true, content = content)
    }
}
