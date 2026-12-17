package com.example.unsuspiro

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// "Ideas para escribir" del editor de hojas: preguntas cortas para arrancar, según la emoción
// del diario. Solo Journaling; todo sale de los textos de la app (sin internet ni IA).

private val TintaIdeas = Color(0xFF2B2B2B)
private val TintaIdeasSuave = Color(0xFF7A746C)
private val FondoTarjetaIdea = Color(0xFFF7F5F0)
private val BordeTarjetaIdea = Color(0xFFE6E2D9)

/** Reglas de las ideas, sin Android (se prueban en DiarioTest). */
object IdeasDiario {
    /** Cuántas se muestran a la vez. */
    const val POR_RONDA = 4

    /**
     * Las [POR_RONDA] ideas de la [ronda] ("Otra idea" suma 1): 3 de la emoción del diario
     * ([propias]) y 1 general; sin emoción, todas generales. Rotan sin repetirse dentro de una
     * ronda mientras la lista alcance.
     */
    fun elegir(propias: List<String>, generales: List<String>, ronda: Int): List<String> {
        val r = ronda.coerceAtLeast(0)
        fun tomar(lista: List<String>, cuantas: Int, desde: Int): List<String> =
            if (lista.isEmpty()) emptyList()
            else List(minOf(cuantas, lista.size)) { lista[(desde + it) % lista.size] }
        return if (propias.isEmpty()) tomar(generales, POR_RONDA, r * POR_RONDA)
        else tomar(propias, POR_RONDA - 1, r * (POR_RONDA - 1)) + tomar(generales, 1, r)
    }

    /** Lo que se escribe en la hoja: la frase y un renglón nuevo para seguir escribiendo. */
    fun textoAInsertar(frase: String): String = frase.trim() + "\n"
}

@ArrayRes
private fun ideasDe(base: EmocionBase): Int = when (base) {
    EmocionBase.FELIZ -> R.array.diario_ideas_feliz
    EmocionBase.ENAMORADO -> R.array.diario_ideas_enamorado
    EmocionBase.TRISTE -> R.array.diario_ideas_triste
    EmocionBase.ENOJADO -> R.array.diario_ideas_enojado
    EmocionBase.NEUTRAL -> R.array.diario_ideas_neutral
}

@StringRes
private fun subtituloIdeas(base: EmocionBase?): Int = when (base) {
    EmocionBase.FELIZ -> R.string.diario_ideas_para_feliz
    EmocionBase.ENAMORADO -> R.string.diario_ideas_para_enamorado
    EmocionBase.TRISTE -> R.string.diario_ideas_para_triste
    EmocionBase.ENOJADO -> R.string.diario_ideas_para_enojado
    EmocionBase.NEUTRAL -> R.string.diario_ideas_para_neutral
    null -> R.string.diario_ideas_para_general
}

/**
 * Panel de abajo con las ideas del [animo] del diario (o generales) y "Otra idea". "Usar frase"
 * llama a [onUsar] con el texto a poner en la hoja; el panel se cierra ahí mismo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HojaIdeas(animo: AnimoDiario?, onUsar: (String) -> Unit, onCerrar: () -> Unit) {
    val base = animo?.base
    val propias = if (base != null) stringArrayResource(ideasDe(base)).toList() else emptyList()
    val generales = stringArrayResource(R.array.diario_ideas_general).toList()
    // Empieza distinto cada día; "Otra idea" avanza.
    var ronda by rememberSaveable { mutableIntStateOf((System.currentTimeMillis() / 86_400_000L).toInt()) }
    val ideas = remember(propias, generales, ronda) { IdeasDiario.elegir(propias, generales, ronda) }

    ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        contentColor = TintaIdeas
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .background((animo?.let(::colorAnimo) ?: Color(0xFFF2C94C)).copy(alpha = 0.35f), CircleShape)
                ) {
                    if (animo != null) IconoAnimo(animo, if (animo.conImagen) 30.dp else 22.dp)
                    else Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = TintaIdeas, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.diario_ideas_titulo), color = TintaIdeas, fontSize = 19.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() }
                    )
                    Text(stringResource(subtituloIdeas(base)), color = TintaIdeasSuave, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            ideas.forEach { frase ->
                TarjetaIdea(frase, onUsar = { onUsar(IdeasDiario.textoAInsertar(frase)) })
                Spacer(Modifier.height(10.dp))
            }
            OutlinedButton(
                onClick = { ronda++ },
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = TintaIdeas, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.diario_ideas_otra), color = TintaIdeas, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Una idea: la frase y, a la derecha, "Usar frase". */
@Composable
private fun TarjetaIdea(frase: String, onUsar: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(FondoTarjetaIdea, RoundedCornerShape(16.dp))
            .border(1.dp, BordeTarjetaIdea, RoundedCornerShape(16.dp))
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Text(frase, color = TintaIdeas, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = onUsar, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.diario_ideas_usar), fontWeight = FontWeight.Bold, color = Color(0xFF3D7BF4))
        }
    }
}
