package com.example.unsuspiro

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Para qué se está pidiendo el PIN. */
enum class TramitePin { ENTRAR, CREAR, CAMBIAR, DESACTIVAR }

/** Qué se escribe ahora en el teclado. */
enum class PasoPin { ACTUAL, NUEVO, CONFIRMAR }

/**
 * Puerta de Journaling. [abierto] vive solo en memoria: al salir de la pantalla, mandar la app a
 * segundo plano o si Android la cierra, se vuelve a pedir el PIN.
 */
class PinDiarioViewModel(app: Application) : AndroidViewModel(app) {

    /** null = todavía no se ha leído. */
    var estado by mutableStateOf<EstadoPin?>(null)
        private set
    /** true = ya se puede ver el contenido. */
    var abierto by mutableStateOf(false)
        private set
    /** Trámite en pantalla; null = ninguno (se ve el contenido si está [abierto]). */
    var tramite by mutableStateOf<TramitePin?>(null)
        private set
    var paso by mutableStateOf(PasoPin.ACTUAL)
        private set
    var digitos by mutableStateOf("")
        private set
    /** Aviso bajo los puntos (texto de error); null = ninguno. */
    @get:StringRes
    var mensaje by mutableStateOf<Int?>(null)
        private set
    /** Hora en que termina la espera por intentos fallidos; 0 = no hay. */
    var esperaHastaMs by mutableLongStateOf(0L)
        private set
    var ocupado by mutableStateOf(false)
        private set

    private var cuenta: String? = null
    private var nuevo = ""

    fun usarCuenta(nueva: String?) {
        if (nueva == cuenta) return
        cuenta = nueva
        estado = null
        bloquear()
        if (nueva == null) return
        viewModelScope.launch {
            val (leido, espera) = withContext(Dispatchers.IO) {
                AlmacenPinDiario.estado(getApplication(), nueva) to AlmacenPinDiario.esperaHasta(getApplication(), nueva)
            }
            if (nueva != cuenta) return@launch
            estado = leido
            esperaHastaMs = espera
            prepararEntrada()
        }
    }

    /** Vuelve a cerrar la puerta y olvida lo que se estuviera escribiendo. */
    fun bloquear() {
        abierto = false
        prepararEntrada()
    }

    private fun prepararEntrada() {
        when (estado) {
            null -> empezar(null, PasoPin.ACTUAL)
            EstadoPin.SIN_CONFIGURAR -> empezar(TramitePin.CREAR, PasoPin.NUEVO)
            EstadoPin.ACTIVO -> empezar(TramitePin.ENTRAR, PasoPin.ACTUAL)
            EstadoPin.DESACTIVADO -> {
                empezar(null, PasoPin.ACTUAL)
                abierto = true
            }
        }
    }

    // ───────── Opciones (candado de la pantalla) ─────────

    fun activar() {
        if (abierto && estado == EstadoPin.DESACTIVADO) empezar(TramitePin.CREAR, PasoPin.NUEVO)
    }

    fun cambiar() {
        if (abierto && estado == EstadoPin.ACTIVO) empezar(TramitePin.CAMBIAR, PasoPin.ACTUAL)
    }

    fun desactivar() {
        if (abierto && estado == EstadoPin.ACTIVO) empezar(TramitePin.DESACTIVAR, PasoPin.ACTUAL)
    }

    /**
     * Atrás o "Cancelar".
     * @return true si se vuelve al contenido; false si hay que salir de Journaling.
     */
    fun cancelar(): Boolean {
        if (!abierto) return false
        empezar(null, PasoPin.ACTUAL)
        return true
    }

    // ───────── Teclado ─────────

    fun tocar(digito: Int) {
        if (ocupado || tramite == null || digitos.length >= ReglaPin.LARGO) return
        if (paso == PasoPin.ACTUAL && esperaHastaMs > System.currentTimeMillis()) return
        mensaje = null
        digitos += digito
        if (digitos.length == ReglaPin.LARGO) completar(digitos)
    }

    fun borrar() {
        if (!ocupado) digitos = digitos.dropLast(1)
    }

    private fun completar(pin: String) {
        when (paso) {
            PasoPin.ACTUAL -> comprobarActual(pin)
            PasoPin.NUEVO -> {
                nuevo = pin
                digitos = ""
                paso = PasoPin.CONFIRMAR
            }
            PasoPin.CONFIRMAR ->
                if (pin == nuevo) guardarNuevo(pin)
                else {
                    nuevo = ""
                    digitos = ""
                    paso = PasoPin.NUEVO
                    mensaje = R.string.diario_pin_no_coincide
                }
        }
    }

    private fun comprobarActual(pin: String) = enDisco({ AlmacenPinDiario.verificar(getApplication(), it, pin) }) { r ->
        digitos = ""
        when (r) {
            ResultadoPin.Correcto -> {
                esperaHastaMs = 0L
                when (tramite) {
                    TramitePin.ENTRAR -> {
                        empezar(null, PasoPin.ACTUAL)
                        abierto = true
                    }
                    TramitePin.CAMBIAR -> paso = PasoPin.NUEVO
                    TramitePin.DESACTIVAR -> quitar()
                    else -> Unit
                }
            }
            is ResultadoPin.Incorrecto -> {
                esperaHastaMs = r.hastaMs
                mensaje = R.string.diario_pin_incorrecto
            }
            ResultadoPin.Error -> mensaje = R.string.diario_pin_error
        }
    }

    private fun guardarNuevo(pin: String) = enDisco({ AlmacenPinDiario.guardar(getApplication(), it, pin) }) { bien ->
        if (bien) {
            estado = EstadoPin.ACTIVO
            empezar(null, PasoPin.ACTUAL)
            abierto = true
        } else {
            nuevo = ""
            digitos = ""
            paso = PasoPin.NUEVO
            mensaje = R.string.diario_pin_error
        }
    }

    private fun quitar() = enDisco({ AlmacenPinDiario.desactivar(getApplication(), it) }) { bien ->
        if (bien) {
            estado = EstadoPin.DESACTIVADO
            empezar(null, PasoPin.ACTUAL)
        } else {
            mensaje = R.string.diario_pin_error
        }
    }

    /** Identifica el trámite en curso: si se bloquea o cancela a la mitad, su resultado no abre nada. */
    private var turno = 0

    private fun <T> enDisco(trabajo: (String) -> T, alTerminar: (T) -> Unit) {
        val de = cuenta ?: return
        val mio = turno
        ocupado = true
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { trabajo(de) }
            if (mio == turno) {
                ocupado = false
                alTerminar(r)
            } else if (de == cuenta) {
                // Se interrumpió, pero el disco pudo cambiar (PIN creado, quitado o fallo contado).
                val (leido, espera) = withContext(Dispatchers.IO) {
                    AlmacenPinDiario.estado(getApplication(), de) to AlmacenPinDiario.esperaHasta(getApplication(), de)
                }
                if (de == cuenta) {
                    esperaHastaMs = espera
                    if (leido != estado) {
                        estado = leido
                        bloquear()
                    }
                }
            }
        }
    }

    private fun empezar(t: TramitePin?, p: PasoPin) {
        turno++
        ocupado = false
        tramite = t
        paso = p
        digitos = ""
        nuevo = ""
        mensaje = null
    }
}
