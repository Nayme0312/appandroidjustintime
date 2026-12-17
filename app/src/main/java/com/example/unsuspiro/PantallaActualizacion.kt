package com.example.unsuspiro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.TarjetaOscura
import com.example.unsuspiro.ui.theme.TextoGrisClaro
import com.example.unsuspiro.ui.theme.VerdeNeon

/**
 * Pantalla BLOQUEANTE de actualización obligatoria ([VersionObligatoria]). Ocupa toda la app:
 * no tiene botón de cerrar y el botón Atrás no hace nada. Solo "Actualizar ahora", que abre
 * la ficha de la app en Google Play.
 */
@Composable
fun PantallaActualizacionObligatoria() {
    val context = LocalContext.current
    // Atrás no cierra ni salta el bloqueo.
    BackHandler(enabled = true) { }
    IconosBarrasSistema(oscuros = false) // fondo negro → íconos claros

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(88.dp)
                    .background(TarjetaOscura, CircleShape)
                    .border(2.dp, VerdeNeon, CircleShape)
            ) {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = VerdeNeon, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.actualizar_titulo),
                color = Color.White,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.actualizar_mensaje),
                color = TextoGrisClaro,
                fontSize = 19.sp,
                lineHeight = 26.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = { VersionObligatoria.abrirTienda(context) },
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VerdeNeon, contentColor = Color.Black),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
            ) {
                Text(stringResource(R.string.actualizar_boton), fontSize = 21.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}
