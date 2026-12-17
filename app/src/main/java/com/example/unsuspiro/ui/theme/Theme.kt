package com.example.unsuspiro.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Esquema fijo de marca. Las pantallas dibujan fondos claros propios, así que el tema
 * no sigue el modo oscuro del sistema ni los colores dinámicos del fondo de pantalla:
 * antes, en modo oscuro, los campos de texto mostraban texto blanco sobre fondo blanco
 * y los diálogos salían con colores morados del sistema.
 */
private val EsquemaUnSuspiro = lightColorScheme(
    primary = VerdePrincipal,
    onPrimary = Color.White,
    primaryContainer = VerdeClaroTarjeta,
    onPrimaryContainer = VerdeTextoProfundo,
    secondary = VerdeBrillo,
    onSecondary = Color.White,
    secondaryContainer = VerdeContenedor,
    onSecondaryContainer = VerdeTextoProfundo,
    tertiary = VerdeBrillo,
    onTertiary = Color.White,
    tertiaryContainer = VerdeContenedor,
    onTertiaryContainer = VerdeTextoProfundo,
    background = FondoGrisVerdoso,
    onBackground = Color(0xFF1A1C1A),
    surface = Color.White,
    onSurface = Color(0xFF1A1C1A),
    surfaceVariant = Color(0xFFE3EBE4),
    onSurfaceVariant = Color(0xFF3F4941),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = FondoFormulario,
    surfaceContainer = FondoFormulario,
    surfaceContainerHigh = FondoFormulario,
    surfaceContainerHighest = Color(0xFFE3EBE4),
    outline = Color(0xFF6F7970),
    outlineVariant = BordeSuave,
    error = RojoAlerta,
    onError = Color.White
)

/** Formas de Material 3 alineadas con [Radios]: esquinas suaves y consistentes. */
private val FormasUnSuspiro = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(Radios.chico),
    medium = RoundedCornerShape(Radios.campo),
    large = RoundedCornerShape(Radios.tarjeta),
    extraLarge = RoundedCornerShape(Radios.hoja)
)

@Composable
fun UnsuspiroTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = EsquemaUnSuspiro,
        typography = Typography,
        shapes = FormasUnSuspiro,
        content = content
    )
}
