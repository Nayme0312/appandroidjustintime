package com.example.unsuspiro

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Formas
import com.example.unsuspiro.ui.theme.ColoresJit
import com.example.unsuspiro.ui.theme.LocalSuperficieOscura
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.VerdePrincipal
import com.example.unsuspiro.ui.theme.VerdeTextoProfundo

/**
 * Paginación simple de las listas de "ESTADO GENERAL" (medicinas activas y recordatorios).
 * Independiente del historial paginado. Funciones puras: PaginasListaTest.
 * Las páginas van desde 0 internamente; en pantalla se muestran desde 1.
 */
object PaginasLista {
    const val POR_PAGINA = 4

    fun totalPaginas(cantidad: Int, porPagina: Int = POR_PAGINA): Int =
        if (cantidad <= 0) 1 else (cantidad + porPagina - 1) / porPagina

    /** La página pedida, ajustada al rango válido (por ejemplo tras eliminar el último de la última). */
    fun ajustar(pagina: Int, cantidad: Int, porPagina: Int = POR_PAGINA): Int =
        pagina.coerceIn(0, totalPaginas(cantidad, porPagina) - 1)

    fun <T> deLaPagina(lista: List<T>, pagina: Int, porPagina: Int = POR_PAGINA): List<T> {
        val p = ajustar(pagina, lista.size, porPagina)
        return lista.drop(p * porPagina).take(porPagina)
    }
}

/** "Página X de Y" con botones anterior / siguiente. [pagina] desde 0. */
@Composable
fun ControlPaginas(
    pagina: Int,
    total: Int,
    onAnterior: () -> Unit,
    onSiguiente: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hayAnterior = pagina > 0
    val haySiguiente = pagina < total - 1
    // Oscuro dentro de TemaOscuroJit (hojas de Inicio); el Historial conserva sus colores de siempre.
    val oscuro = LocalSuperficieOscura.current
    val fondo = if (oscuro) Oscuro.campo else ColoresJit.mentaSuave
    val acento = if (oscuro) Oscuro.acento else VerdePrincipal
    val colorTexto = if (oscuro) Oscuro.texto else VerdeTextoProfundo
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .background(fondo, Formas.campo)
            .padding(horizontal = 4.dp)
    ) {
        IconButton(onClick = onAnterior, enabled = hayAnterior, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.lista_pagina_anterior),
                tint = if (hayAnterior) acento else acento.copy(alpha = 0.3f),
                modifier = Modifier.size(30.dp)
            )
        }
        Text(
            stringResource(R.string.lista_pagina_x_de_y, pagina + 1, total),
            color = colorTexto,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
        IconButton(onClick = onSiguiente, enabled = haySiguiente, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(R.string.lista_pagina_siguiente),
                tint = if (haySiguiente) acento else acento.copy(alpha = 0.3f),
                modifier = Modifier.size(30.dp)
            )
        }
    }
}
