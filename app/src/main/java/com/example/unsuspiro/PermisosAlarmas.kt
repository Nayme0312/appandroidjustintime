package com.example.unsuspiro

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.unsuspiro.ui.theme.VerdePrincipal
import com.example.unsuspiro.ui.theme.VerdeTexto

/** Lo que falta para que la alarma suene a tiempo, en el orden en que se pide. */
private enum class PermisoFaltante { Notificaciones, AlarmasExactas, Microfono, PantallaCompleta }

private fun permisoFaltante(ctx: Context, pedirMicrofono: Boolean): PermisoFaltante? = when {
    !NotificationManagerCompat.from(ctx).areNotificationsEnabled() -> PermisoFaltante.Notificaciones
    !AlarmScheduler.puedeProgramarExactas(ctx) -> PermisoFaltante.AlarmasExactas
    pedirMicrofono && ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) !=
        PackageManager.PERMISSION_GRANTED -> PermisoFaltante.Microfono
    Build.VERSION.SDK_INT >= 34 &&
        ctx.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == false ->
        PermisoFaltante.PantallaCompleta
    else -> null
}

internal fun abrirAjustes(ctx: Context, accion: String) {
    val paquete = Uri.parse("package:${ctx.packageName}")
    val intent = Intent(accion, paquete).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    try {
        ctx.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // Algunos fabricantes no tienen la pantalla específica: se abre la info de la app.
        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, paquete))
    }
}

/**
 * Pide, uno por uno y con lenguaje sencillo, los permisos que necesita la alarma:
 * 1. Notificaciones (Android 13+, permiso en tiempo de ejecución).
 * 2. Alarmas exactas (Android 12+; en 13+ viene desactivado en instalaciones nuevas).
 * 3. Micrófono, para apagar la alarma diciendo "ya me la tomé" (solo con la voz activa).
 * 4. Pantalla completa sobre el bloqueo (Android 14+).
 * Se revisa cada vez que la app vuelve al frente (por si el usuario lo activó en Ajustes).
 * "Ahora no" lo oculta hasta que se vuelva a abrir la app. Llamarlo fuera de las
 * pantallas para que "Ahora no" no se olvide al ir y volver del formulario.
 */
@Composable
fun AvisoPermisosAlarmas(mostrar: Boolean, pedirMicrofono: Boolean = false) {
    val ctx = LocalContext.current
    var faltante by remember(pedirMicrofono) { mutableStateOf(permisoFaltante(ctx, pedirMicrofono)) }
    var pospuesto by rememberSaveable { mutableStateOf(false) }
    var notificacionesPedidas by rememberSaveable { mutableStateOf(false) }
    var microfonoPedido by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { faltante = permisoFaltante(ctx, pedirMicrofono) }

    val pedirNotificaciones = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificacionesPedidas = true
        faltante = permisoFaltante(ctx, pedirMicrofono)
    }
    val pedirMicrofonoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        microfonoPedido = true
        faltante = permisoFaltante(ctx, pedirMicrofono)
    }

    val actual = faltante
    if (!mostrar || pospuesto || actual == null) return

    val (titulo, texto) = when (actual) {
        PermisoFaltante.Notificaciones ->
            stringResource(R.string.hojas_permiso_notif_titulo) to stringResource(R.string.hojas_permiso_notif_texto)
        PermisoFaltante.AlarmasExactas ->
            stringResource(R.string.hojas_permiso_exactas_titulo) to stringResource(R.string.hojas_permiso_exactas_texto)
        PermisoFaltante.Microfono ->
            stringResource(R.string.hojas_permiso_mic_titulo) to stringResource(R.string.hojas_permiso_mic_texto)
        PermisoFaltante.PantallaCompleta ->
            stringResource(R.string.hojas_permiso_pantalla_titulo) to stringResource(R.string.hojas_permiso_pantalla_texto)
    }

    AlertDialog(
        onDismissRequest = { pospuesto = true },
        icon = { Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = VerdePrincipal) },
        title = { Text(titulo, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = VerdeTexto, lineHeight = 30.sp) },
        text = { Text(texto, fontSize = 19.sp, lineHeight = 26.sp) },
        confirmButton = {
            BotonVivo(
                onClick = {
                    when (actual) {
                        PermisoFaltante.Notificaciones -> {
                            val puedePedir = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
                                PackageManager.PERMISSION_GRANTED && !notificacionesPedidas
                            when {
                                puedePedir -> pedirNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
                                // Ya se negó una vez (o se apagaron a mano): solo queda Ajustes.
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                                    abrirAjustes(ctx, Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                else -> abrirAjustes(ctx, Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            }
                        }
                        PermisoFaltante.AlarmasExactas ->
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                abrirAjustes(ctx, Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                            }
                        PermisoFaltante.Microfono ->
                            if (!microfonoPedido) {
                                pedirMicrofonoLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                // Ya se negó: Android no vuelve a mostrar el diálogo, solo queda Ajustes.
                                abrirAjustes(ctx, Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            }
                        PermisoFaltante.PantallaCompleta ->
                            if (Build.VERSION.SDK_INT >= 34) {
                                abrirAjustes(ctx, Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                            }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = VerdePrincipal),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            ) {
                Text(stringResource(R.string.hojas_permiso_activar), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            BotonTextoVivo(onClick = { pospuesto = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.hojas_permiso_ahora_no), fontSize = 18.sp)
            }
        }
    )
}
