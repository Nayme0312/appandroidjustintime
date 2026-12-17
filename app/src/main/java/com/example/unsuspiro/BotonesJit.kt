package com.example.unsuspiro

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.example.unsuspiro.ui.theme.Alturas
import com.example.unsuspiro.ui.theme.Espacios
import com.example.unsuspiro.ui.theme.FondoDashboard
import com.example.unsuspiro.ui.theme.Formas
import com.example.unsuspiro.ui.theme.LocalSuperficieOscura
import com.example.unsuspiro.ui.theme.NeonVerde
import com.example.unsuspiro.ui.theme.TamIconos
import com.example.unsuspiro.ui.theme.TextoBoton
import com.example.unsuspiro.ui.theme.VerdePrincipal

// ───────────────────────────────────────────────────────────────
//  Botones del sistema de diseño (píldora, alturas fijas, jerarquía clara).
//  Se construyen sobre BotonVivo / BotonContornoVivo / BotonTextoVivo, así conservan el
//  efecto de hundirse al presionar. Esos botones base NO cambian (los usan otras pantallas).
// ───────────────────────────────────────────────────────────────

/**
 * Sobre qué fondo va el botón: define el color de marca adecuado. Por defecto se toma del
 * tema: dentro de TemaOscuroJit es [Oscura] (acento elegido en Ajustes).
 */
enum class Superficie { Clara, Oscura }

private fun acento(s: Superficie) = if (s == Superficie.Clara) VerdePrincipal else NeonVerde
private fun sobreAcento(s: Superficie) = if (s == Superficie.Clara) Color.White else FondoDashboard

/** Acción principal: relleno verde, texto en una línea. */
@Composable
fun BotonPrincipalJit(
    texto: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icono: ImageVector? = null,
    enabled: Boolean = true,
    superficie: Superficie = if (LocalSuperficieOscura.current) Superficie.Oscura else Superficie.Clara,
    tamTexto: TextUnit = TextoBoton.principal,
    /** true: nunca parte el texto (palabras cortas en botones estrechos). */
    unaLinea: Boolean = false,
    /** Alto mínimo (crece si el texto lo necesita). Por defecto el de siempre. */
    altoMinimo: Dp = Alturas.botonPrincipal
) {
    val fondo = acento(superficie)
    BotonVivo(
        onClick = onClick,
        enabled = enabled,
        shape = Formas.boton,
        colors = ButtonDefaults.buttonColors(
            containerColor = fondo,
            contentColor = sobreAcento(superficie),
            disabledContainerColor = fondo.copy(alpha = 0.28f),
            disabledContentColor = sobreAcento(superficie).copy(alpha = 0.7f)
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = Espacios.xl, vertical = Espacios.m),
        modifier = modifier.heightIn(min = altoMinimo)
    ) {
        ContenidoBoton(texto, icono, tamTexto, unaLinea)
    }
}

/** Acción secundaria: contorno fino del color de marca (o de [color], p. ej. rojo para eliminar). */
@Composable
fun BotonSecundarioJit(
    texto: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icono: ImageVector? = null,
    enabled: Boolean = true,
    superficie: Superficie = if (LocalSuperficieOscura.current) Superficie.Oscura else Superficie.Clara,
    color: Color = acento(superficie),
    tamTexto: TextUnit = TextoBoton.normal,
    unaLinea: Boolean = false,
    /** Alto mínimo (crece si el texto lo necesita). Por defecto el de siempre. */
    altoMinimo: Dp = Alturas.boton
) {
    BotonContornoVivo(
        onClick = onClick,
        enabled = enabled,
        shape = Formas.boton,
        border = BorderStroke(1.5.dp, if (enabled) color else color.copy(alpha = 0.3f)),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = color,
            disabledContentColor = color.copy(alpha = 0.4f)
        ),
        contentPadding = PaddingValues(horizontal = Espacios.l, vertical = Espacios.s),
        modifier = modifier.heightIn(min = altoMinimo)
    ) {
        ContenidoBoton(texto, icono, tamTexto, unaLinea)
    }
}

@Composable
private fun ContenidoBoton(texto: String, icono: ImageVector?, tamTexto: TextUnit, unaLinea: Boolean) {
    if (icono != null) {
        Icon(icono, contentDescription = null, modifier = Modifier.size(TamIconos.chico))
        Spacer(Modifier.width(Espacios.s))
    }
    Text(
        texto,
        fontSize = tamTexto,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        // Textos largos pueden ocupar dos líneas (letra grande del sistema); los cortos, una.
        maxLines = if (unaLinea) 1 else 2,
        softWrap = !unaLinea,
        overflow = TextOverflow.Ellipsis
    )
}
