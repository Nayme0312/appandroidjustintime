package com.example.unsuspiro

import android.app.Activity
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.unsuspiro.ui.theme.BordeOscuro
import com.example.unsuspiro.ui.theme.DoradoPremium
import com.example.unsuspiro.ui.theme.RojoErrorNeon
import com.example.unsuspiro.ui.theme.TarjetaOscura
import com.example.unsuspiro.ui.theme.TextoGrisClaro
import com.example.unsuspiro.ui.theme.VerdeNeon

/**
 * Pantalla de planes Premium (paywall): Mensual, Anual (destacado) y De por vida.
 *
 * Se abre flotando sobre la app cuando alguien sin Premium toca una función protegida
 * (Medicinas, Asistente...). Los precios salen de Google Play; mientras responde se
 * muestran los de respaldo en COP ([Planes.precioRespaldo]).
 *
 * @param onCerrar null = sin botón de cerrar.
 */
@Composable
fun PantallaSuscripcion(
    nombrePaciente: String,
    onPagoExitoso: () -> Unit,
    onCerrar: (() -> Unit)? = null,
    /** Aviso informativo arriba de los planes (prueba gratuita de 24 h terminada); null = sin aviso. */
    avisoPausa: String? = null
) {
    val context = LocalContext.current
    IconosBarrasSistema(oscuros = false) // fondo negro → íconos claros

    var errorMensaje by remember { mutableStateOf<String?>(null) }
    var procesando by remember { mutableStateOf(false) }
    var planElegido by rememberSaveable { mutableStateOf(Planes.PLAN_DESTACADO) }
    // Si se restaura un plan que ya no se vende (p. ej. la suscripción guardada por una
    // versión anterior), vuelve al destacado: nunca se lanza un plan sin tarjeta en pantalla.
    LaunchedEffect(planElegido) {
        if (planElegido !in Planes.PLANES_EN_VENTA) planElegido = Planes.PLAN_DESTACADO
    }
    var preciosPlay by remember { mutableStateOf<Map<Plan, PrecioPlan>>(emptyMap()) }
    // Analytics: select_item con el id del producto (nunca datos personales). No cambia la selección.
    fun elegido(plan: Plan) =
        Metricas.evento(context, Metricas.SELECT_ITEM, mapOf(Metricas.P_ITEM_ID to Planes.productIdDe(plan)))

    // rememberUpdatedState: el BillingManager se crea una sola vez, pero debe llamar
    // siempre a la versión más reciente del callback.
    val onPagoActual by rememberUpdatedState(onPagoExitoso)
    val billingManager = remember {
        BillingManager(
            context = context,
            onPagoCompletado = {
                procesando = false
                onPagoActual()
            },
            onError = { mensaje ->
                procesando = false
                errorMensaje = mensaje
            },
            onPrecios = { preciosPlay = it }
        )
    }
    // Cierra la conexión con Google Play al salir de la pantalla.
    DisposableEffect(billingManager) {
        onDispose { billingManager.cerrar() }
    }

    // País del teléfono: en Estados Unidos los precios de respaldo se muestran en dólares.
    val pais = remember { java.util.Locale.getDefault().country }
    fun precio(plan: Plan) = preciosPlay[plan] ?: Planes.precioRespaldo(plan, pais)
    val nombrePlan = stringResource(
        when (planElegido) {
            Plan.MENSUAL, Plan.MENSUAL_UNICO -> R.string.sus_plan_mensual
            Plan.ANUAL, Plan.ANUAL_UNICO -> R.string.sus_plan_anual
            Plan.VITALICIO -> R.string.sus_plan_vitalicio
        }
    )

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1.0f,
        label = "ButtonPressAnimation"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            // 0. CERRAR (cuando flota sobre la app)
            if (onCerrar != null) {
                Box(Modifier.fillMaxWidth()) {
                    IconButton(
                        onClick = onCerrar,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(52.dp)
                            .background(TarjetaOscura, CircleShape)
                            .border(1.dp, BordeOscuro, CircleShape)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.sus_cerrar), tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }
            }

            // 0b. AVISO DE PAUSA (prueba gratuita terminada). Solo informativo.
            if (avisoPausa != null) {
                Text(
                    text = avisoPausa,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    lineHeight = 23.sp,
                    modifier = Modifier
                        .padding(top = 8.dp, bottom = 16.dp)
                        .fillMaxWidth()
                        .background(TarjetaOscura, RoundedCornerShape(16.dp))
                        .border(1.5.dp, DoradoPremium, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }

            // 1. ÍCONO PREMIUM Y ENCABEZADO
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .background(TarjetaOscura, CircleShape)
                    .border(1.5.dp, DoradoPremium, CircleShape)
            ) {
                Icon(Icons.Rounded.Star, contentDescription = null, tint = DoradoPremium, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.sus_plan_premium),
                color = DoradoPremium,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.sus_proteccion_total),
                color = Color.White,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            // 2. BENEFICIOS
            Spacer(Modifier.height(16.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TarjetaOscura, RoundedCornerShape(20.dp))
                    .border(1.dp, BordeOscuro, RoundedCornerShape(20.dp))
                    .padding(16.dp)
            ) {
                ItemBeneficio(Icons.Rounded.Mic, R.string.sus_beneficio_voz_titulo, R.string.sus_beneficio_voz_desc)
                ItemBeneficio(Icons.Rounded.NotificationsActive, R.string.sus_beneficio_recordatorios_titulo, R.string.sus_beneficio_recordatorios_desc)
                ItemBeneficio(Icons.Rounded.Medication, R.string.sus_beneficio_registro_titulo, R.string.sus_beneficio_registro_desc)
                ItemBeneficio(Icons.Rounded.FileDownload, R.string.sus_beneficio_exportar_titulo, R.string.sus_beneficio_exportar_desc)
                ItemBeneficio(Icons.Rounded.Accessibility, R.string.sus_beneficio_accesibilidad_titulo, R.string.sus_beneficio_accesibilidad_desc)
                ItemBeneficio(Icons.Rounded.Lightbulb, R.string.sus_beneficio_sugerencias_titulo, R.string.sus_beneficio_sugerencias_desc)
            }

            // 3. PLANES
            Spacer(Modifier.height(16.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().selectableGroup()
            ) {
                // Tres planes, todos de pago único sin renovación automática (INAPP). La
                // suscripción suscripcion_mensual_5k ya no se vende aquí, pero quien la tenga
                // la conserva: se sigue reconociendo al restaurar y al verificar.
                // Mensual: pago único por 30 días (plan_mensual_unico).
                TarjetaPlan(
                    nombre = stringResource(R.string.sus_plan_mensual),
                    precio = precio(Plan.MENSUAL_UNICO).texto,
                    sufijo = stringResource(R.string.sus_por_30_dias),
                    seleccionado = planElegido == Plan.MENSUAL_UNICO,
                    insignia = stringResource(R.string.sus_insignia_mensual),
                    onClick = { planElegido = Plan.MENSUAL_UNICO; elegido(Plan.MENSUAL_UNICO) }
                )
                // Anual: pago único por 365 días (plan_anual_unico).
                TarjetaPlan(
                    nombre = stringResource(R.string.sus_plan_anual),
                    precio = precio(Plan.ANUAL_UNICO).texto,
                    sufijo = stringResource(R.string.sus_por_365_dias),
                    seleccionado = planElegido == Plan.ANUAL_UNICO,
                    insignia = stringResource(R.string.sus_mejor_opcion),
                    onClick = { planElegido = Plan.ANUAL_UNICO; elegido(Plan.ANUAL_UNICO) }
                )
                // De por vida: pago único, acceso permanente (acceso_de_por_vida).
                TarjetaPlan(
                    nombre = stringResource(R.string.sus_plan_vitalicio),
                    precio = precio(Plan.VITALICIO).texto,
                    sufijo = stringResource(R.string.sus_pago_unico),
                    seleccionado = planElegido == Plan.VITALICIO,
                    detalle = stringResource(R.string.sus_vitalicio_marketing),
                    onClick = { planElegido = Plan.VITALICIO; elegido(Plan.VITALICIO) }
                )
            }

            // 4. BOTÓN DE PAGO
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp)
            ) {
                errorMensaje?.let {
                    Text(
                        text = it,
                        color = RojoErrorNeon,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .scale(buttonScale)
                        .background(VerdeNeon, RoundedCornerShape(32.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                            enabled = !procesando // evita lanzar el pago dos veces
                        ) {
                            // Dentro de la ventana flotante el context es un envoltorio: se busca la Activity.
                            val activity = context.buscarActivity() ?: return@clickable
                            errorMensaje = null
                            procesando = true
                            billingManager.lanzarFlujoDePago(activity, planElegido)
                        }
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    if (procesando) {
                        CircularProgressIndicator(color = Color.Black, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                    } else {
                        Text(
                            text = stringResource(R.string.sus_boton_continuar, nombrePlan),
                            color = Color.Black,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

/** La Activity detrás de [this] (en un Dialog el context la envuelve en ContextWrapper). */
private fun android.content.Context.buscarActivity(): Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Una opción de plan: nombre, precio grande, insignia opcional y texto de apoyo. */
@Composable
private fun TarjetaPlan(
    nombre: String,
    precio: String,
    sufijo: String,
    seleccionado: Boolean,
    insignia: String? = null,
    /** Mensaje destacado de precio (p. ej. "A partir del segundo mes te queda en..."). */
    nota: String? = null,
    detalle: String? = null,
    onClick: () -> Unit
) {
    val forma = RoundedCornerShape(20.dp)
    val borde = if (seleccionado) VerdeNeon else BordeOscuro
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(if (seleccionado) VerdeNeon.copy(alpha = 0.10f) else TarjetaOscura, forma)
            .border(if (seleccionado) 2.5.dp else 1.dp, borde, forma)
            .selectable(selected = seleccionado, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        if (insignia != null) {
            Text(
                insignia,
                color = Color.Black,
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp,
                modifier = Modifier
                    .background(DoradoPremium, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            )
            Spacer(Modifier.height(8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(
                selected = seleccionado,
                onClick = null, // toda la tarjeta es el objetivo táctil
                colors = RadioButtonDefaults.colors(selectedColor = VerdeNeon, unselectedColor = TextoGrisClaro)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                nombre,
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)) { append(precio) }
                    withStyle(SpanStyle(color = VerdeNeon, fontSize = 14.sp, fontWeight = FontWeight.Bold)) { append(sufijo) }
                },
                textAlign = TextAlign.End
            )
        }
        if (nota != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                nota,
                color = VerdeNeon,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VerdeNeon.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                    .border(1.dp, VerdeNeon.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
        if (detalle != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                detalle,
                color = if (seleccionado) Color.White else TextoGrisClaro,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

/** Fila de beneficio: ícono en recuadro verde suave, título en negrita y descripción breve. */
@Composable
fun ItemBeneficio(icono: ImageVector, @StringRes titulo: Int, @StringRes descripcion: Int) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {} // TalkBack lee título y descripción juntos
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .background(VerdeNeon.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
        ) {
            Icon(
                imageVector = icono,
                contentDescription = null, // el texto ya lo dice
                tint = VerdeNeon,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(titulo),
                color = Color.White,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(descripcion),
                color = TextoGrisClaro,
                fontSize = 15.sp,
                lineHeight = 20.sp
            )
        }
    }
}

/**
 * Se muestra cuando la persona pagó pero lleva [ReglaSuscripcion.DIAS_OFFLINE] días o más
 * sin conexión: hay que verificar la suscripción con Google Play para seguir. Se verifica
 * solo al volver internet; el botón permite reintentar a mano.
 */
@Composable
fun PantallaVerificarSuscripcion(
    verificando: Boolean,
    onVerificar: () -> Unit
) {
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
                    .size(72.dp)
                    .background(TarjetaOscura, CircleShape)
                    .border(1.5.dp, DoradoPremium, CircleShape)
            ) {
                Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = DoradoPremium, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.sus_verificar_titulo),
                color = Color.White,
                fontSize = 25.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.sus_verificar_mensaje, ReglaSuscripcion.DIAS_OFFLINE),
                color = TextoGrisClaro,
                fontSize = 17.sp,
                lineHeight = 23.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = onVerificar,
                enabled = !verificando,
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VerdeNeon, contentColor = Color.Black),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
            ) {
                if (verificando) {
                    CircularProgressIndicator(color = Color.Black, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                } else {
                    Text(
                        text = stringResource(R.string.sus_verificar_boton),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.sus_verificar_alarmas),
                color = TextoGrisClaro,
                fontSize = 15.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

