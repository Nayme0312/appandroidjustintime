package com.example.unsuspiro

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.example.unsuspiro.ui.theme.AcentoApp
import com.example.unsuspiro.ui.theme.Oscuro
import com.example.unsuspiro.ui.theme.TemaOscuroJit
import com.example.unsuspiro.ui.theme.UnsuspiroTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Recordatorio nocturno con la pantalla apagada o bloqueada: la enciende y muestra el aviso con
 * los íconos flotantes ([EfectoIconosNocturno]). La abre Android desde la notificación
 * (pantalla completa, igual que las tomas y las citas); no usa "Mostrar sobre otras apps".
 *
 * Se cierra sola a los [DURACION_MS] y cede siempre el paso a una medicina o una cita. La
 * notificación queda en la barra. No muestra datos personales: se ve sobre el bloqueo.
 */
class AvisoNocturnoActivity : ComponentActivity() {

    companion object {
        const val DURACION_MS = 6_000L

        /** true mientras está en pantalla (el receptor lo usa para su plan B). */
        @Volatile
        var visible = false
            private set
    }

    private val inicioMs = SystemClock.elapsedRealtime()
    private var cierre: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Una medicina o una cita en pantalla va primero; apagado en Ajustes, no se muestra.
        if (AlarmaActivity.visible || CitaActivity.visible || !AvisoNocturno.leer(this).activo) {
            finish()
            return
        }
        mostrarSobreBloqueo()
        AcentoApp.cargar(this)
        if (savedInstanceState == null) EfectoNocturno.pedir()
        setContent {
            UnsuspiroTheme {
                TemaOscuroJit {
                    IconosBarrasSistema(oscuros = false)
                    Box(Modifier.fillMaxSize().background(Oscuro.fondo)) {
                        ContenidoAvisoNocturno(onProgramar = ::programar, onCerrar = ::cerrar)
                        EfectoIconosNocturno()
                    }
                }
            }
        }
        cierre = lifecycleScope.launch {
            delay(DURACION_MS)
            finish()
        }
    }

    override fun onStart() {
        super.onStart()
        visible = !isFinishing
        // Volvió a verse mucho después (el celular se durmió antes del cierre automático).
        if (cierre?.isActive == true && SystemClock.elapsedRealtime() - inicioMs > DURACION_MS) finish()
    }

    override fun onResume() {
        super.onResume()
        // Al encender la pantalla, Android suele pausar y reanudar esta vista enseguida y eso
        // corta la animación: si no llegó a terminar, se pide otra vez.
        if (!isFinishing) AvisoNocturno.efectoAlVolver(applicationContext)
    }

    override fun onStop() {
        visible = false
        // La tapó la alarma de una medicina o una cita: no debe reaparecer debajo.
        if (AlarmaActivity.visible || CitaActivity.visible) finish()
        super.onStop()
    }

    private fun cerrar() {
        AvisoNocturno.quitar(applicationContext)
        finish()
    }

    /** Abre la app; con el celular bloqueado, Android pide antes el PIN o la huella. */
    private fun programar() {
        cierre?.cancel() // que no se cierre mientras se escribe el PIN
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val km = getSystemService(KeyguardManager::class.java)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || km?.isKeyguardLocked != true) {
            abrirApp()
            return
        }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = abrirApp()
            override fun onDismissError() = abrirApp()
            override fun onDismissCancelled() = finish() // la notificación sigue en la barra
        })
    }

    private fun abrirApp() {
        AvisoNocturno.quitar(applicationContext)
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        finish()
    }

    private fun mostrarSobreBloqueo() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        // Solo mientras dura el aviso: se cierra a los 20 segundos.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

@Composable
private fun ContenidoAvisoNocturno(onProgramar: () -> Unit, onCerrar: () -> Unit) {
    val context = LocalContext.current
    val icono = remember { AvisoNocturno.iconoGrande(context)?.asImageBitmap() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp)
    ) {
        if (icono != null) {
            Image(bitmap = icono, contentDescription = null, modifier = Modifier.size(96.dp))
            Spacer(Modifier.height(28.dp))
        }
        Text(
            stringResource(R.string.aviso_nocturno_pantalla_titulo),
            color = Oscuro.texto, fontSize = 28.sp, lineHeight = 36.sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(40.dp))
        BotonVivo(
            onClick = onProgramar,
            colors = ButtonDefaults.buttonColors(containerColor = Oscuro.acento, contentColor = Oscuro.sobreAcento),
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
        ) {
            Text(stringResource(R.string.aviso_nocturno_boton_programar), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        BotonTextoVivo(onClick = onCerrar, modifier = Modifier.heightIn(min = 52.dp)) {
            Text(stringResource(R.string.sus_ahora_no), color = Oscuro.textoSecundario, fontSize = 18.sp)
        }
    }
}
