package com.example.unsuspiro

import android.content.ActivityNotFoundException
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.widget.ImageView
import androidx.annotation.RequiresApi
import android.util.Patterns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.unsuspiro.ui.theme.BordeDashboard
import com.example.unsuspiro.ui.theme.FilaDashboard
import com.example.unsuspiro.ui.theme.FondoDashboard
import com.example.unsuspiro.ui.theme.NeonVerde
import com.example.unsuspiro.ui.theme.NeonVerdeClaro
import com.example.unsuspiro.ui.theme.RojoErrorNeon
import com.example.unsuspiro.ui.theme.TarjetaDashboard
import com.example.unsuspiro.ui.theme.TarjetaDashboardAlta
import com.example.unsuspiro.ui.theme.TextoSecundarioDash
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Enlaces legales: pegar aquí las URL públicas de producción (https://…) y listo, se
 * abren en el navegador. Vacías = aún no publicadas: se avisa con un Toast en vez de abrir
 * una página inexistente. Google Play exige la política de privacidad antes de publicar.
 */
/** Documento oficial único: Política de Privacidad y Términos de Servicio. */
private const val URL_LEGAL = "https://docs.google.com/document/d/1cshl1T6cZ4t4oXmOnpoSqkuEs1JUHMUM4saqlEe-m90/edit?tab=t.0"
private const val URL_TERMINOS = URL_LEGAL
private const val URL_PRIVACIDAD = URL_LEGAL

private val FormaBoton = RoundedCornerShape(16.dp)
private val FormaTabs = RoundedCornerShape(14.dp)

private enum class MetodoAcceso { Rapido, Correo }

/**
 * Bienvenida "Dark Neon": reloj, saludo, mascota con onda de radar, pestañas de acceso
 * (rápido con Google / correo y contraseña con Firebase Auth) y enlaces legales.
 *
 * [onLoginExitoso]: nombre, correo y uid de Firebase. Solo se llama tras autenticar en Firebase.
 */
@Composable
fun LoginScreen(onLoginExitoso: (nombre: String, correo: String, uid: String?) -> Unit) {
    val context = LocalContext.current
    val haptica = LocalHapticFeedback.current
    IconosBarrasSistema(oscuros = false) // fondo oscuro: íconos claros

    // Id del texto de error (se traduce al mostrarlo).
    var error by remember { mutableStateOf<Int?>(null) }
    var enCurso by remember { mutableStateOf(false) }
    var metodo by rememberSaveable { mutableStateOf(MetodoAcceso.Rapido) }

    // Entrada en cascada: cabecera → mascota → acceso → pie.
    val entradas = remember { List(4) { Animatable(0f) } }
    LaunchedEffect(Unit) { entradas.forEach { it.animateTo(1f, tween(350)) } }

    val alcanceGoogle = rememberCoroutineScope()
    val googleSignInClient = remember {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            // idToken para Firebase Auth (cliente web OAuth de google-services.json).
            .requestIdToken(context.getString(R.string.default_web_client_id))
            .build()
        GoogleSignIn.getClient(context, gso)
    }

    // Se lee la cuenta del resultado real de Google Sign-In y se entra en Firebase Auth
    // con su idToken: así el usuario queda registrado en Authentication con un uid.
    val launcherGoogle = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        enCurso = false
        // Selector cerrado sin respuesta de Google (RESULT_CANCELED sin datos): no es un error.
        if (result.data == null && AuthCorreo.falloGoogle(result.resultCode, null) == FalloGoogle.CANCELADO) {
            return@rememberLauncherForActivityResult
        }
        try {
            val cuenta = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                .getResult(ApiException::class.java)
            val idToken = cuenta?.idToken
            if (idToken.isNullOrBlank()) {
                error = R.string.login_error_google
                return@rememberLauncherForActivityResult
            }
            enCurso = true
            alcanceGoogle.launch {
                val r = AuthCorreo.iniciarConGoogle(context, idToken)
                enCurso = false
                when (r) {
                    is ResultadoAuth.Ok -> onLoginExitoso(
                        cuenta?.displayName ?: "Campeón",
                        r.correo.ifBlank { cuenta?.email.orEmpty() },
                        r.uid
                    )
                    is ResultadoAuth.Error -> error =
                        if (r.tipo == ErrorAuth.SIN_INTERNET) R.string.login_error_sin_internet
                        else R.string.login_error_google
                }
            }
        } catch (e: ApiException) {
            // Nunca se entra sin una cuenta elegida y autenticada en Firebase (uid real):
            // ni como invitado ni en el APK debug.
            error = when (AuthCorreo.falloGoogle(result.resultCode, e.statusCode)) {
                // Tocó fuera de la tarjeta o "atrás": se queda en el Login, sin error.
                FalloGoogle.CANCELADO -> null
                FalloGoogle.SIN_INTERNET -> R.string.login_error_sin_internet
                FalloGoogle.ERROR -> R.string.login_error_google
            }
        }
    }

    fun iniciarConGoogle() {
        haptica.performHapticFeedback(HapticFeedbackType.LongPress)
        error = null
        enCurso = true
        try {
            launcherGoogle.launch(googleSignInClient.signInIntent)
        } catch (e: ActivityNotFoundException) {
            // Sin Google Play Services (por ejemplo, algunos emuladores o equipos sin Google).
            enCurso = false
            error = R.string.login_error_sin_servicios_google
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FondoDashboard)
    ) {
        // Resplandor verde en la parte superior, también detrás de la barra de estado
        // (Canvas: funciona en todas las versiones; Modifier.blur no hace nada antes de Android 12).
        Canvas(Modifier.fillMaxWidth().fillMaxHeight(0.45f)) {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(NeonVerde.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(size.width / 2f, 0f),
                    radius = size.width * 0.75f
                ),
                radius = size.width * 0.75f,
                center = Offset(size.width / 2f, 0f)
            )
        }

        // maxHeight ya descuenta las barras del sistema: el contenido nunca queda debajo de ellas.
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val altoPantalla = maxHeight
        val diametroMascota = (maxHeight * 0.27f).coerceIn(150.dp, 220.dp)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                // En pantallas altas reparte el aire; en pequeñas, desplaza con scroll.
                .heightIn(min = altoPantalla)
                .padding(horizontal = 22.dp, vertical = 18.dp)
        ) {
            Cabecera(Modifier.alpha(entradas[0].value))

            Spacer(Modifier.height(18.dp))
            MascotaConInsignia(diametroMascota, Modifier.alpha(entradas[1].value))
            Spacer(Modifier.height(22.dp))

            Column(Modifier.fillMaxWidth().alpha(entradas[2].value)) {
                PestanasAcceso(metodo, onCambiar = { metodo = it; error = null })
                Spacer(Modifier.height(14.dp))

                error?.let {
                    Text(
                        text = stringResource(it),
                        color = RojoErrorNeon,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                    )
                }

                AnimatedContent(
                    targetState = metodo,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                    label = "MetodoAcceso"
                ) { m ->
                    when (m) {
                        MetodoAcceso.Rapido -> AccesoRapido(enCurso = enCurso, onGoogle = ::iniciarConGoogle)
                        // Sin nombre real: "Campeón" hace que la voz no use ningún nombre.
                        MetodoAcceso.Correo -> AccesoCorreoContrasena(onIngreso = { correo, uid -> onLoginExitoso("Campeón", correo, uid) })
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            Pie(
                onAbrir = { url, nombre -> abrirEnlace(context, url, nombre) },
                modifier = Modifier.alpha(entradas[3].value)
            )
        }
        }
    }
}

// ───────── Cabecera ─────────

@Composable
private fun Cabecera(modifier: Modifier = Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(58.dp)
                    .shadow(12.dp, RoundedCornerShape(16.dp), ambientColor = NeonVerde, spotColor = NeonVerde)
                    .background(TarjetaDashboardAlta, RoundedCornerShape(16.dp))
                    .border(1.dp, NeonVerde.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            ) {
                Icon(Icons.Outlined.Alarm, contentDescription = null, tint = NeonVerde, modifier = Modifier.size(30.dp))
            }
            // Punto de "alarma activa".
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .size(12.dp)
                    .background(NeonVerde, CircleShape)
                    .border(2.dp, FondoDashboard, CircleShape)
            )
        }
        Spacer(Modifier.height(18.dp))
        val parte1 = stringResource(R.string.login_saludo_parte1)
        val parte2 = stringResource(R.string.login_saludo_parte2)
        Text(
            text = buildAnnotatedString {
                append(parte1)
                withStyle(
                    SpanStyle(
                        color = NeonVerde,
                        shadow = Shadow(NeonVerde.copy(alpha = 0.7f), Offset.Zero, blurRadius = 18f)
                    )
                ) { append(parte2) }
            },
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.login_subtitulo),
            color = Color.White,
            fontSize = 17.sp,
            textAlign = TextAlign.Center
        )
    }
}

// ───────── Mascota con onda e insignia "just in time" ─────────

@Composable
private fun MascotaConInsignia(diametro: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    // La insignia se monta sobre el borde inferior del círculo: el contenedor deja espacio.
    Box(contentAlignment = Alignment.TopCenter, modifier = modifier.height(diametro + 22.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(diametro)) {
            OndaPunteada(Modifier.matchParentSize())
            // Más grande que la imagen anterior (0.5), pero dentro del círculo: el resto del
            // Login (campos y botones) no se mueve porque el círculo mide lo mismo.
            VideoSaludo(Modifier.size(diametro * 0.74f))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .background(TarjetaDashboard, RoundedCornerShape(50))
                .border(1.dp, NeonVerde.copy(alpha = 0.55f), RoundedCornerShape(50))
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text(
                text = "⚙️just in time⚙️",
                color = NeonVerde,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                style = LocalTextStyle.current.copy(
                    shadow = Shadow(NeonVerde.copy(alpha = 0.6f), Offset.Zero, blurRadius = 14f)
                )
            )
        }
    }
}

/**
 * Mascota saludando, con fondo transparente: res/raw/just_saludando.webp (WebP animado
 * hecho a partir del video "just saludado.mp4", sin el fondo de cuadros y recortado a la
 * figura). Arranca sola, en bucle infinito, sin sonido ni controles, ajustada dentro de
 * [modifier] sin deformarse (como ContentScale.Fit).
 *
 * - Se reproduce con AnimatedImageDrawable (Android 9+), sin librerías extra. Un MP4 no
 *   admite transparencia: por eso no se usa MediaPlayer/VideoView.
 * - Mientras carga, en Android 7–8 o si falla, se ve el primer cuadro quieto
 *   (drawable/just_saludando_quieto): la misma mascota, sin saltos al empezar a moverse.
 * - Se pausa con la app en segundo plano y se detiene al salir del Login (DisposableEffect).
 */
@Composable
private fun VideoSaludo(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    // Se decodifica fuera del hilo principal; null mientras carga o si no se puede animar.
    val animacion by produceState<Drawable?>(null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            value = withContext(Dispatchers.IO) { cargarSaludo(context) }
        }
    }

    DisposableEffect(animacion, ciclo) {
        val anim = animacion as? Animatable
        if (anim == null) return@DisposableEffect onDispose { }
        if (ciclo.currentState.isAtLeast(Lifecycle.State.RESUMED)) anim.start()
        // Sin gastar batería con la app en segundo plano.
        val observador = LifecycleEventObserver { _, evento ->
            when (evento) {
                Lifecycle.Event.ON_PAUSE -> anim.stop()
                Lifecycle.Event.ON_RESUME -> anim.start()
                else -> Unit
            }
        }
        ciclo.addObserver(observador)
        onDispose {
            ciclo.removeObserver(observador)
            anim.stop()
        }
    }

    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        val dibujo = animacion
        if (dibujo != null) {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }
                },
                update = { if (it.drawable !== dibujo) it.setImageDrawable(dibujo) },
                onRelease = { it.setImageDrawable(null) },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.just_saludando_quieto),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        }
    }
}

/** El WebP animado en bucle infinito, o null si este teléfono no lo puede decodificar. */
@RequiresApi(Build.VERSION_CODES.P)
private fun cargarSaludo(context: android.content.Context): Drawable? = try {
    val fuente = ImageDecoder.createSource(context.resources, R.raw.just_saludando)
    ImageDecoder.decodeDrawable(fuente).also {
        (it as? AnimatedImageDrawable)?.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
    }
} catch (e: Exception) {
    android.util.Log.w("VideoSaludo", "No se pudo cargar la animación", e)
    null
}

/** Círculo punteado que gira despacio, con un fondo oscuro y una onda de radar que se expande. */
@Composable
private fun OndaPunteada(modifier: Modifier = Modifier) {
    val transicion = rememberInfiniteTransition(label = "Onda")
    val fase by transicion.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2800, easing = LinearEasing)), label = "FaseOnda"
    )
    val giro by transicion.animateFloat(
        0f, 1f, infiniteRepeatable(tween(20000, easing = LinearEasing)), label = "GiroPuntos"
    )
    Canvas(modifier) {
        val rMax = size.minDimension / 2f
        val rAro = rMax * 0.86f
        // Disco interior.
        drawCircle(
            brush = Brush.radialGradient(listOf(TarjetaDashboardAlta, FondoDashboard), center, rAro),
            radius = rAro
        )
        // Onda de radar: nace en el aro y se desvanece hacia afuera.
        repeat(2) { i ->
            val p = (fase + i / 2f) % 1f
            drawCircle(
                color = NeonVerde.copy(alpha = (1f - p) * 0.45f),
                radius = rAro + (rMax - rAro) * p,
                style = Stroke(width = 2.dp.toPx() * (1f - p) + 0.5.dp.toPx())
            )
        }
        // Aro punteado.
        val trazo = 6.dp.toPx()
        val hueco = 7.dp.toPx()
        drawCircle(
            color = NeonVerde.copy(alpha = 0.85f),
            radius = rAro,
            style = Stroke(
                width = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(trazo, hueco), giro * (trazo + hueco) * 8)
            )
        )
    }
}

// ───────── Pestañas ─────────

@Composable
private fun PestanasAcceso(actual: MetodoAcceso, onCambiar: (MetodoAcceso) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(TarjetaDashboard, FormaTabs)
            .border(1.dp, BordeDashboard, FormaTabs)
            .padding(4.dp)
            .selectableGroup()
    ) {
        Pestana(stringResource(R.string.login_pestana_rapido), Icons.Filled.Bolt, actual == MetodoAcceso.Rapido, Modifier.weight(1f)) {
            onCambiar(MetodoAcceso.Rapido)
        }
        Pestana(stringResource(R.string.login_pestana_correo), Icons.Outlined.MailOutline, actual == MetodoAcceso.Correo, Modifier.weight(1f)) {
            onCambiar(MetodoAcceso.Correo)
        }
    }
}

@Composable
private fun Pestana(texto: String, icono: ImageVector, elegida: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val fondo by animateColorAsState(if (elegida) FilaDashboard else Color.Transparent, label = "FondoPestana")
    val color by animateColorAsState(if (elegida) Color.White else TextoSecundarioDash, label = "ColorPestana")
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(fondo)
            .selectable(selected = elegida, role = Role.Tab, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp)
    ) {
        Icon(icono, contentDescription = null, tint = if (elegida) NeonVerde else color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        // Sin maxLines: en pantallas estrechas o con letra grande baja de línea en vez de cortarse.
        Text(
            texto, color = color, fontSize = 15.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
            fontWeight = if (elegida) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

// ───────── Acceso rápido ─────────

@Composable
private fun AccesoRapido(enCurso: Boolean, onGoogle: () -> Unit) {
    val fuente = remember { MutableInteractionSource() }
    val presionado by fuente.collectIsPressedAsState()
    val escala by animateFloatAsState(if (presionado) 0.96f else 1f, label = "EscalaGoogle")

    Column(Modifier.fillMaxWidth()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .scale(escala)
                .heightIn(min = 60.dp)
                .shadow(if (presionado) 3.dp else 12.dp, FormaBoton, ambientColor = NeonVerde, spotColor = NeonVerde)
                .clip(FormaBoton)
                .background(Brush.verticalGradient(listOf(Color(0xFF12301F), Color(0xFF0D1F16))))
                .border(1.5.dp, Brush.horizontalGradient(listOf(NeonVerde, NeonVerdeClaro, NeonVerde)), FormaBoton)
                .clickable(
                    interactionSource = fuente,
                    indication = null,
                    role = Role.Button,
                    enabled = !enCurso,
                    onClick = onGoogle
                )
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(34.dp).background(Color.White, CircleShape)
                ) {
                    if (enCurso) {
                        CircularProgressIndicator(color = NeonVerde, strokeWidth = 3.dp, modifier = Modifier.size(20.dp))
                    } else {
                        // Logo oficial, sin recolorear (guías de marca de Google).
                        Image(
                            painter = painterResource(id = R.drawable.ic_google_logo),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    stringResource(R.string.login_boton_google), color = Color.White, fontSize = 18.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}

// ───────── Correo / contraseña (Firebase Authentication) ─────────

/** Las dos acciones del formulario de correo, separadas a la vista. */
private enum class ModoCuenta { Ingresar, Crear }

/**
 * Correo + contraseña con Firebase Authentication: "Iniciar sesión"
 * (signInWithEmailAndPassword) o "Crear cuenta" (createUserWithEmailAndPassword), y
 * "¿Olvidaste tu contraseña?" (sendPasswordResetEmail). Ver [AuthCorreo].
 * El autocompletado de Android queda activo: el gestor de contraseñas puede guardarla.
 */
@Composable
private fun AccesoCorreoContrasena(onIngreso: (correo: String, uid: String) -> Unit) {
    val context = LocalContext.current
    val alcance = rememberCoroutineScope()
    val teclado = LocalSoftwareKeyboardController.current
    val autocompletar = LocalAutofillManager.current

    var modo by rememberSaveable { mutableStateOf(ModoCuenta.Ingresar) }
    var correo by rememberSaveable { mutableStateOf("") }
    // Las contraseñas no van al estado guardado: no se conservan si Android cierra la pantalla.
    var contrasena by remember { mutableStateOf("") }
    var confirmar by remember { mutableStateOf("") }
    var verContrasena by remember { mutableStateOf(false) }
    var intento by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf(false) }
    var mensaje by remember { mutableStateOf<MensajeCuenta?>(null) }

    val creando = modo == ModoCuenta.Crear
    val correoValido = Patterns.EMAIL_ADDRESS.matcher(correo.trim()).matches()
    val contrasenaValida = contrasena.length >= AuthCorreo.LARGO_MIN_CONTRASENA
    val confirmacionValida = !creando || confirmar == contrasena

    fun cambiarModo(nuevo: ModoCuenta) {
        modo = nuevo
        intento = false
        confirmar = ""
        mensaje = null
    }

    fun enviar() {
        if (ocupado) return
        intento = true
        mensaje = null
        // Al iniciar sesión no se exige el largo mínimo (la cuenta pudo crearse con otra
        // regla): Firebase dirá si la contraseña es incorrecta.
        if (!correoValido || contrasena.isEmpty() || (creando && !contrasenaValida) || !confirmacionValida) return
        teclado?.hide()
        ocupado = true
        alcance.launch {
            val r = if (creando) AuthCorreo.crearCuenta(context, correo, contrasena)
            else AuthCorreo.iniciarSesion(context, correo, contrasena)
            ocupado = false
            when (r) {
                is ResultadoAuth.Ok -> {
                    // Ofrece guardar la contraseña en el gestor de contraseñas de Android.
                    autocompletar?.commit()
                    onIngreso(r.correo.ifBlank { AuthCorreo.normalizar(correo) }, r.uid)
                }
                is ResultadoAuth.Error -> {
                    if (r.tipo == ErrorAuth.CREDENCIALES) contrasena = ""
                    mensaje = MensajeCuenta.Error(r.tipo)
                }
            }
        }
    }

    fun olvideContrasena() {
        if (ocupado) return
        mensaje = null
        if (!correoValido) {
            intento = true
            mensaje = MensajeCuenta.EscribeCorreo
            return
        }
        teclado?.hide()
        ocupado = true
        alcance.launch {
            val error = AuthCorreo.restablecer(context, correo)
            ocupado = false
            mensaje = if (error == null) MensajeCuenta.EnlaceEnviado(AuthCorreo.normalizar(correo))
            else MensajeCuenta.Error(error)
        }
    }

    val colores = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedContainerColor = TarjetaDashboard,
        unfocusedContainerColor = TarjetaDashboard,
        errorContainerColor = TarjetaDashboard,
        errorTextColor = Color.White,
        focusedBorderColor = NeonVerde,
        unfocusedBorderColor = BordeDashboard,
        focusedLabelColor = NeonVerde,
        unfocusedLabelColor = TextoSecundarioDash,
        cursorColor = NeonVerde,
        errorBorderColor = RojoErrorNeon,
        errorLabelColor = RojoErrorNeon,
        errorSupportingTextColor = RojoErrorNeon,
        focusedTrailingIconColor = NeonVerde,
        unfocusedTrailingIconColor = TextoSecundarioDash,
        errorTrailingIconColor = RojoErrorNeon
    )
    val transformacion = if (verContrasena) VisualTransformation.None else PasswordVisualTransformation()
    val ojo: @Composable () -> Unit = {
        IconButton(onClick = { verContrasena = !verContrasena }) {
            Icon(
                if (verContrasena) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                contentDescription = stringResource(
                    if (verContrasena) R.string.login_ocultar_contrasena else R.string.login_mostrar_contrasena
                )
            )
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(if (creando) R.string.login_titulo_crear else R.string.login_titulo_ingresar),
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
        )
        OutlinedTextField(
            value = correo,
            onValueChange = { correo = it; mensaje = null },
            label = { Text(stringResource(R.string.login_campo_correo)) },
            singleLine = true,
            isError = intento && !correoValido,
            supportingText = if (intento && !correoValido) ({ Text(stringResource(R.string.login_error_correo)) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            colors = colores,
            shape = FormaBoton,
            textStyle = LocalTextStyle.current.copy(fontSize = 17.sp),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentType = ContentType.EmailAddress + ContentType.Username }
        )
        Spacer(Modifier.height(10.dp))
        val errorContrasena = intento && (contrasena.isEmpty() || (creando && !contrasenaValida))
        OutlinedTextField(
            value = contrasena,
            onValueChange = { contrasena = it; mensaje = null },
            label = { Text(stringResource(R.string.login_campo_contrasena)) },
            singleLine = true,
            isError = errorContrasena,
            supportingText = when {
                errorContrasena && creando -> ({ Text(stringResource(R.string.login_error_contrasena_corta)) })
                errorContrasena -> ({ Text(stringResource(R.string.login_error_contrasena_vacia)) })
                creando -> ({ Text(stringResource(R.string.login_ayuda_contrasena), color = TextoSecundarioDash) })
                else -> null
            },
            visualTransformation = transformacion,
            trailingIcon = ojo,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = if (creando) ImeAction.Next else ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { enviar() }),
            colors = colores,
            shape = FormaBoton,
            textStyle = LocalTextStyle.current.copy(fontSize = 17.sp),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentType = if (creando) ContentType.NewPassword else ContentType.Password }
        )
        if (creando) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = confirmar,
                onValueChange = { confirmar = it; mensaje = null },
                label = { Text(stringResource(R.string.login_campo_confirmar_contrasena)) },
                singleLine = true,
                isError = intento && !confirmacionValida,
                supportingText = if (intento && !confirmacionValida) ({ Text(stringResource(R.string.login_error_contrasena_no_coincide)) }) else null,
                visualTransformation = transformacion,
                trailingIcon = ojo,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { enviar() }),
                colors = colores,
                shape = FormaBoton,
                textStyle = LocalTextStyle.current.copy(fontSize = 17.sp),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentType = ContentType.NewPassword }
            )
        }
        mensaje?.let { m ->
            Spacer(Modifier.height(8.dp))
            Text(
                textoMensajeCuenta(m),
                color = if (m is MensajeCuenta.EnlaceEnviado) NeonVerdeClaro else RojoErrorNeon,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(12.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(FormaBoton)
                .background(NeonVerde)
                .clickable(role = Role.Button, enabled = !ocupado, onClick = ::enviar)
        ) {
            if (ocupado) {
                CircularProgressIndicator(color = FondoDashboard, strokeWidth = 3.dp, modifier = Modifier.size(24.dp))
            } else {
                Text(
                    stringResource(if (creando) R.string.login_boton_crear_cuenta else R.string.login_boton_iniciar_sesion),
                    color = FondoDashboard, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        // "¿Olvidaste tu contraseña?" solo al iniciar sesión: al crear cuenta no hay nada que olvidar.
        if (!creando) EnlaceCuenta(stringResource(R.string.login_olvide_contrasena), enabled = !ocupado, onClick = ::olvideContrasena)
        // Cambiar entre "Iniciar sesión" y "Crear cuenta".
        EnlaceCuenta(
            stringResource(if (creando) R.string.login_ir_a_ingresar else R.string.login_ir_a_crear),
            enabled = !ocupado,
            onClick = { cambiarModo(if (creando) ModoCuenta.Ingresar else ModoCuenta.Crear) }
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.login_nota_cuenta),
            color = TextoSecundarioDash,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun EnlaceCuenta(texto: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(
            texto, color = NeonVerde, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, textDecoration = TextDecoration.Underline
        )
    }
}

/** Aviso bajo el formulario de correo: se guarda como dato y se traduce al mostrarlo. */
private sealed interface MensajeCuenta {
    data class Error(val tipo: ErrorAuth) : MensajeCuenta
    data object EscribeCorreo : MensajeCuenta
    data class EnlaceEnviado(val correo: String) : MensajeCuenta
}

@Composable
private fun textoMensajeCuenta(m: MensajeCuenta): String = when (m) {
    MensajeCuenta.EscribeCorreo -> stringResource(R.string.login_restablecer_escribe_correo)
    is MensajeCuenta.EnlaceEnviado -> stringResource(R.string.login_restablecer_enviado, m.correo)
    is MensajeCuenta.Error -> stringResource(
        when (m.tipo) {
            ErrorAuth.CONTRASENA_CORTA -> R.string.login_error_contrasena_corta
            ErrorAuth.CORREO_REGISTRADO -> R.string.login_error_correo_registrado
            ErrorAuth.CORREO_INVALIDO -> R.string.login_error_correo
            ErrorAuth.CREDENCIALES -> R.string.login_error_credenciales
            ErrorAuth.SIN_INTERNET -> R.string.login_error_sin_internet
            ErrorAuth.DEMASIADOS_INTENTOS -> R.string.login_error_demasiados_intentos
            ErrorAuth.CUENTA_DESHABILITADA -> R.string.login_error_cuenta_deshabilitada
            ErrorAuth.SIN_SERVICIO -> R.string.login_error_sin_servicio
            ErrorAuth.DESCONOCIDO -> R.string.login_error_desconocido
        }
    )
}

// ───────── Pie ─────────

@Composable
private fun Pie(onAbrir: (String, String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        // Dos insignias con la mitad del ancho cada una: nunca se pisan. Si la pantalla es
        // estrecha o la letra muy grande, cada texto baja de línea dentro de su mitad.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Insignia(
                icono = { Text("💊", fontSize = 18.sp) },
                // Corto a propósito: "Recordatorios" no cabe en media pantalla con letra
                // grande y se partía a mitad de palabra.
                texto = stringResource(R.string.login_insignia_seguro),
                color = Color.White,
                alFinal = false,
                modifier = Modifier.weight(1f)
            )
            Insignia(
                icono = {
                    Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = NeonVerde, modifier = Modifier.size(20.dp))
                },
                texto = stringResource(R.string.login_insignia_seguridad_medica),
                color = NeonVerde,
                alFinal = true,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(14.dp))
        val estiloEnlace = TextLinkStyles(
            SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)
        )
        val legalInicio = stringResource(R.string.login_legal_inicio)
        val terminos = stringResource(R.string.login_legal_terminos)
        val legalY = stringResource(R.string.login_legal_y)
        val privacidad = stringResource(R.string.login_legal_privacidad)
        val legalFin = stringResource(R.string.login_legal_fin)
        Text(
            text = buildAnnotatedString {
                append(legalInicio)
                withLink(LinkAnnotation.Clickable("terminos", estiloEnlace) { onAbrir(URL_TERMINOS, terminos) }) {
                    append(terminos)
                }
                append(legalY)
                withLink(LinkAnnotation.Clickable("privacidad", estiloEnlace) { onAbrir(URL_PRIVACIDAD, privacidad) }) {
                    append(privacidad)
                }
                append(legalFin)
            },
            color = TextoSecundarioDash,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Ícono + texto del pie, alineado al inicio ([alFinal] = false) o al final de su espacio. */
@Composable
private fun Insignia(
    icono: @Composable () -> Unit,
    texto: String,
    color: Color,
    alFinal: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (alFinal) Arrangement.End else Arrangement.Start,
        modifier = modifier
    ) {
        icono()
        Spacer(Modifier.width(6.dp))
        Text(
            texto,
            color = color,
            fontSize = 14.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = if (alFinal) TextAlign.End else TextAlign.Start,
            // weight(1f, fill = false): ocupa solo lo que necesita y, si no cabe, baja de línea.
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

/**
 * Abre un enlace legal en el navegador (Intent ACTION_VIEW con la Uri). Solo acepta
 * direcciones web http(s); si aún no hay URL o no hay navegador, avisa sin cerrar la app.
 */
private fun abrirEnlace(context: android.content.Context, url: String, nombre: String) {
    val uri = android.net.Uri.parse(url.trim())
    if (uri.scheme?.lowercase() !in setOf("https", "http") || uri.host.isNullOrBlank()) {
        Toast.makeText(context, context.getString(R.string.login_enlace_pronto, nombre), Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW, uri)
                .addCategory(android.content.Intent.CATEGORY_BROWSABLE)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.login_enlace_sin_navegador, nombre), Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        // Por ejemplo, un navegador deshabilitado o bloqueado por el perfil de trabajo.
        Toast.makeText(context, context.getString(R.string.login_enlace_error, nombre), Toast.LENGTH_SHORT).show()
    }
}
