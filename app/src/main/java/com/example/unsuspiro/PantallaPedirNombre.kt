package com.example.unsuspiro

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.TemaOscuroJit
import com.example.unsuspiro.ui.theme.Tipografia

/**
 * "¿Cómo te llamas?": se muestra UNA vez tras iniciar sesión si no hay un nombre real (al entrar
 * con correo se guarda el genérico "Campeón"; con Google suele venir el nombre y no se pregunta).
 * El asistente de voz lo usa en los avisos ("Carlos, son las ocho de la noche, tienes reunión").
 * "Ahora no" deja el genérico: la voz habla sin nombre. Se puede cambiar luego en Ajustes.
 * Solo guarda el nombre: no toca la prueba de 24 h, la suscripción ni las medicinas.
 */
@Composable
fun PantallaPedirNombre(onGuardar: (String) -> Unit, onAhoraNo: () -> Unit) {
    IconosBarrasSistema(oscuros = false) // fondo oscuro: íconos claros
    var nombre by rememberSaveable { mutableStateOf("") }
    val valido = NombreUsuario.limpiar(nombre) != null
    val guardar = { if (valido) onGuardar(nombre) }

    TemaOscuroJit {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .background(Oscuro.fondo)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp)
        ) {
            Spacer(Modifier.height(24.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(84.dp)
                    .background(Oscuro.acentoSuave, CircleShape)
                    .border(2.dp, Oscuro.acento, CircleShape)
            ) {
                Icon(Icons.Rounded.Person, contentDescription = null, tint = Oscuro.acento, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.nombre_inicial_titulo),
                color = Oscuro.texto, fontSize = Tipografia.tituloPantalla, fontWeight = Tipografia.pesoTitulo,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.nombre_inicial_explicacion),
                color = Oscuro.textoSecundario, fontSize = 16.sp, lineHeight = 22.sp, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = nombre,
                onValueChange = { nombre = it.take(NombreUsuario.LARGO_MAX) },
                placeholder = { Text(stringResource(R.string.nombre_inicial_ejemplo)) },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(fontSize = 19.sp, color = Oscuro.texto),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Oscuro.tarjeta,
                    unfocusedContainerColor = Oscuro.tarjeta,
                    focusedBorderColor = Oscuro.acento,
                    unfocusedBorderColor = Oscuro.bordeCampo,
                    focusedTextColor = Oscuro.texto,
                    unfocusedTextColor = Oscuro.texto,
                    cursorColor = Oscuro.acento,
                    focusedPlaceholderColor = Oscuro.textoApagado,
                    unfocusedPlaceholderColor = Oscuro.textoApagado
                ),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { guardar() }),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(24.dp))
            BotonPrincipalJit(
                texto = stringResource(R.string.nombre_inicial_guardar),
                onClick = guardar,
                enabled = valido,
                modifier = Modifier.fillMaxWidth(0.8f)
            )
            Spacer(Modifier.height(8.dp))
            BotonTextoVivo(onClick = onAhoraNo, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.nombre_inicial_ahora_no), color = Oscuro.textoSecundario, fontSize = 17.sp)
            }
        }
    }
}
