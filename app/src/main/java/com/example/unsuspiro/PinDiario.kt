package com.example.unsuspiro

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** Reglas del PIN de Journaling, sin Android. */
object ReglaPin {
    const val LARGO = 4
    /** Fallos seguidos permitidos antes de la primera espera. */
    const val INTENTOS_LIBRES = 5

    fun valido(pin: String): Boolean = pin.length == LARGO && pin.all { it in '0'..'9' }

    /** Cuánto hay que esperar después del fallo número [fallos]. */
    fun esperaMs(fallos: Int): Long = when {
        fallos < INTENTOS_LIBRES -> 0L
        fallos == INTENTOS_LIBRES -> 30_000L
        fallos == INTENTOS_LIBRES + 1 -> 60_000L
        fallos == INTENTOS_LIBRES + 2 -> 5 * 60_000L
        else -> 15 * 60_000L
    }

    /**
     * Fin de la espera vigente. Si el reloj del teléfono se atrasó, la espera nunca dura más de
     * lo que le corresponde a [fallos].
     */
    fun finEspera(hastaMs: Long, fallos: Int, ahoraMs: Long): Long =
        minOf(hastaMs, ahoraMs + esperaMs(fallos))
}

enum class EstadoPin {
    /** Nunca se creó: se pide crearlo al entrar. */
    SIN_CONFIGURAR,
    ACTIVO,
    /** La persona lo desactivó: se entra directo, sin volver a ofrecerlo. */
    DESACTIVADO
}

sealed interface ResultadoPin {
    data object Correcto : ResultadoPin
    /** [hastaMs] > 0: hay que esperar hasta esa hora para volver a intentar. */
    data class Incorrecto(val hastaMs: Long) : ResultadoPin
    /** No se pudo comprobar (falla del Keystore). Nunca abre el diario. */
    data object Error : ResultadoPin
}

/**
 * PIN de Journaling, solo en este teléfono y uno por cuenta. Es independiente del inicio de
 * sesión: no lee ni escribe SessionManager, Firebase ni el antiguo acceso con PIN.
 *
 * El PIN NUNCA se guarda. Se guarda un HMAC-SHA256 con sal, calculado con una llave del Android
 * Keystore que no puede salir del teléfono: copiar el archivo no sirve para probar los 10.000 PIN.
 *
 * Las funciones usan disco y Keystore: llamarlas fuera del hilo principal.
 */
object AlmacenPinDiario {
    private const val TAG = "PinDiario"
    private const val PREFS = "diario_pin"
    private const val LLAVE = "jit_diario_pin_hmac"
    private const val KEYSTORE = "AndroidKeyStore"

    private const val ACTIVO = "activo"
    private const val DESACTIVADO = "desactivado"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun estado(context: Context, cuenta: String): EstadoPin =
        when (prefs(context).getString(clave(cuenta, "estado"), null)) {
            null -> EstadoPin.SIN_CONFIGURAR
            DESACTIVADO -> EstadoPin.DESACTIVADO
            else -> EstadoPin.ACTIVO
        }

    /** Fin de la espera por intentos fallidos (0 = no hay espera). */
    fun esperaHasta(context: Context, cuenta: String, ahoraMs: Long = System.currentTimeMillis()): Long {
        val p = prefs(context)
        val hasta = p.getLong(clave(cuenta, "hasta"), 0L)
        if (hasta <= ahoraMs) return 0L
        val fin = ReglaPin.finEspera(hasta, p.getInt(clave(cuenta, "fallos"), 0), ahoraMs)
        if (fin != hasta) p.edit().putLong(clave(cuenta, "hasta"), fin).commit()
        return fin
    }

    /** Crea o reemplaza el PIN. @return false si no se pudo guardar (queda lo que había). */
    fun guardar(context: Context, cuenta: String, pin: String): Boolean {
        if (!ReglaPin.valido(pin)) return false
        val sal = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val resultado = try {
            huella(llave(crear = true) ?: return false, sal, cuenta, pin)
        } catch (e: Exception) { // el Keystore también lanza excepciones propias del fabricante
            Log.w(TAG, "No se pudo crear el PIN: ${e.javaClass.simpleName}")
            return false
        }
        return prefs(context).edit()
            .putString(clave(cuenta, "estado"), ACTIVO)
            .putString(clave(cuenta, "sal"), Base64.encodeToString(sal, Base64.NO_WRAP))
            .putString(clave(cuenta, "huella"), Base64.encodeToString(resultado, Base64.NO_WRAP))
            .remove(clave(cuenta, "fallos"))
            .remove(clave(cuenta, "hasta"))
            .commit()
    }

    fun verificar(context: Context, cuenta: String, pin: String): ResultadoPin {
        val ahora = System.currentTimeMillis()
        val espera = esperaHasta(context, cuenta, ahora)
        if (espera > 0L) return ResultadoPin.Incorrecto(espera)

        val p = prefs(context)
        val correcto = try {
            val sal = Base64.decode(p.getString(clave(cuenta, "sal"), null) ?: return ResultadoPin.Error, Base64.NO_WRAP)
            val guardada = Base64.decode(p.getString(clave(cuenta, "huella"), null) ?: return ResultadoPin.Error, Base64.NO_WRAP)
            val secreta = llave(crear = false) ?: return ResultadoPin.Error
            MessageDigest.isEqual(guardada, huella(secreta, sal, cuenta, pin))
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo comprobar el PIN: ${e.javaClass.simpleName}")
            return ResultadoPin.Error
        }
        if (correcto) {
            p.edit().remove(clave(cuenta, "fallos")).remove(clave(cuenta, "hasta")).commit()
            return ResultadoPin.Correcto
        }
        // Los fallos se guardan: cerrar la app no reinicia la cuenta.
        val fallos = p.getInt(clave(cuenta, "fallos"), 0) + 1
        val duracion = ReglaPin.esperaMs(fallos)
        val hasta = if (duracion > 0L) ahora + duracion else 0L
        p.edit().putInt(clave(cuenta, "fallos"), fallos).putLong(clave(cuenta, "hasta"), hasta).commit()
        return ResultadoPin.Incorrecto(hasta)
    }

    /** Llamar solo después de [verificar]. Las entradas del diario no se tocan. */
    fun desactivar(context: Context, cuenta: String): Boolean = prefs(context).edit()
        .putString(clave(cuenta, "estado"), DESACTIVADO)
        .remove(clave(cuenta, "sal"))
        .remove(clave(cuenta, "huella"))
        .remove(clave(cuenta, "fallos"))
        .remove(clave(cuenta, "hasta"))
        .commit()

    private fun clave(cuenta: String, campo: String) = AlmacenDiario.resumenCuenta(cuenta) + "_" + campo

    private fun llave(crear: Boolean): SecretKey? {
        val almacen = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (almacen.getKey(LLAVE, null) as? SecretKey)?.let { return it }
        if (!crear) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KEYSTORE).run {
            init(KeyGenParameterSpec.Builder(LLAVE, KeyProperties.PURPOSE_SIGN).build())
            generateKey()
        }
    }

    private fun huella(llave: SecretKey, sal: ByteArray, cuenta: String, pin: String): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(llave)
            update(sal)
            update(cuenta.toByteArray(Charsets.UTF_8))
            doFinal(pin.toByteArray(Charsets.UTF_8))
        }
}
