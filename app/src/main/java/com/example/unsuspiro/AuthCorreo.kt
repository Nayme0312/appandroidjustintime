package com.example.unsuspiro

import android.content.Context
import android.util.Log
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.KeyStore
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Errores de Firebase Auth que la pantalla de Login sabe explicar. */
enum class ErrorAuth {
    CONTRASENA_CORTA, CORREO_REGISTRADO, CORREO_INVALIDO, CREDENCIALES,
    SIN_INTERNET, DEMASIADOS_INTENTOS, CUENTA_DESHABILITADA, SIN_SERVICIO, DESCONOCIDO;

    companion object {
        /** Código de [FirebaseAuthException.getErrorCode]. Función pura: AuthCorreoTest. */
        fun desdeCodigo(codigo: String?): ErrorAuth = when (codigo) {
            "ERROR_WEAK_PASSWORD" -> CONTRASENA_CORTA
            "ERROR_EMAIL_ALREADY_IN_USE" -> CORREO_REGISTRADO
            "ERROR_INVALID_EMAIL" -> CORREO_INVALIDO
            // Con la protección contra enumeración de correos (activa por defecto), Firebase
            // responde INVALID_CREDENTIAL tanto si el correo no existe como si la clave está mal.
            "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND",
            "ERROR_INVALID_LOGIN_CREDENTIALS" -> CREDENCIALES
            "ERROR_USER_DISABLED" -> CUENTA_DESHABILITADA
            "ERROR_TOO_MANY_REQUESTS" -> DEMASIADOS_INTENTOS
            "ERROR_NETWORK_REQUEST_FAILED" -> SIN_INTERNET
            "ERROR_OPERATION_NOT_ALLOWED" -> SIN_SERVICIO
            else -> DESCONOCIDO
        }

        fun desde(e: Throwable): ErrorAuth = when (e) {
            is FirebaseNetworkException -> SIN_INTERNET
            is FirebaseTooManyRequestsException -> DEMASIADOS_INTENTOS
            is FirebaseAuthException -> desdeCodigo(e.errorCode)
            else -> DESCONOCIDO
        }
    }
}

/** Cómo terminó un selector de cuentas de Google que no devolvió cuenta. */
enum class FalloGoogle { CANCELADO, SIN_INTERNET, ERROR }

/** Estado del usuario de Firebase tras [AuthCorreo.comprobarUsuario]. */
enum class EstadoUsuarioFirebase {
    /** Sigue existiendo y habilitado. */
    VIGENTE,
    /** Borrado o deshabilitado en Firebase: hay que cerrar la sesión. */
    INVALIDO,
    /** Sin red, error temporal o sin usuario en Firebase: no se cambia nada. */
    NO_VERIFICABLE
}

/** Resultado de una acción de cuenta: el uid de Firebase o el error a mostrar. */
sealed interface ResultadoAuth {
    data class Ok(val uid: String, val correo: String) : ResultadoAuth
    data class Error(val tipo: ErrorAuth) : ResultadoAuth
}

/**
 * Acceso con correo + contraseña mediante Firebase Authentication.
 *
 * Firebase guarda la sesión en el teléfono por su cuenta (sigue abierta sin internet tras
 * el primer ingreso). Los datos de la app (medicinas, historial, tomas, suscripción) siguen
 * en DataStore: aquí solo se obtiene la identidad (uid + correo).
 */
object AuthCorreo {
    const val LARGO_MIN_CONTRASENA = 6
    private const val TAG = "AuthCorreo"

    fun normalizar(correo: String) = correo.trim().lowercase()

    /**
     * Idioma de los correos de Firebase (restablecer contraseña) y de su página web de
     * restablecimiento: el de la app ([Idioma.lengua]), con español para cualquier otro.
     * No se usa useAppLanguage(): con el teléfono en otro idioma (p. ej. francés) mandaría
     * el correo en ese idioma en vez de en español. Función pura: AuthCorreoTest.
     */
    fun codigoIdioma(lengua: Lengua): String = when (lengua) {
        Lengua.ES -> "es"
        Lengua.EN -> "en"
        Lengua.PT -> "pt-BR"
    }

    /**
     * null si Firebase no está configurado en esta compilación. En cada llamada se fija el
     * idioma de los correos según el idioma actual del teléfono (puede cambiar sin reiniciar).
     */
    fun auth(context: Context): FirebaseAuth? = try {
        val app = FirebaseApp.getApps(context).firstOrNull()
            ?: FirebaseApp.initializeApp(context.applicationContext)
        app?.let { FirebaseAuth.getInstance(it) }
            ?.apply { setLanguageCode(codigoIdioma(Idioma.lengua())) }
    } catch (e: Exception) {
        Log.w(TAG, "Firebase Auth no disponible", e)
        null
    }

    suspend fun iniciarSesion(context: Context, correo: String, contrasena: String): ResultadoAuth =
        accion(context, Metricas.METODO_CORREO) { it.signInWithEmailAndPassword(normalizar(correo), contrasena) }

    /**
     * Crea la cuenta y, en segundo plano, envía el correo de verificación (en el idioma
     * fijado en [auth]). El envío no se espera ni se exige: la persona entra igual que antes;
     * si falla solo queda en el log.
     */
    suspend fun crearCuenta(context: Context, correo: String, contrasena: String): ResultadoAuth =
        accion(context, Metricas.METODO_CORREO) {
            it.createUserWithEmailAndPassword(normalizar(correo), contrasena)
                .addOnSuccessListener { r ->
                    r.user?.sendEmailVerification()
                        ?.addOnFailureListener { e -> Log.w(TAG, "No se pudo enviar la verificación de correo", e) }
                }
        }

    /** Entra en Firebase Auth con el idToken de Google Sign-In (proveedor Google). */
    suspend fun iniciarConGoogle(context: Context, idToken: String): ResultadoAuth =
        accion(context, Metricas.METODO_GOOGLE) { it.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)) }

    /**
     * Clasifica el resultado fallido del selector de Google. [statusCode]: el de la
     * ApiException, o null si Google no devolvió datos. Un código de error real (p. ej.
     * DEVELOPER_ERROR 10) se muestra aunque venga con RESULT_CANCELED, para no ocultar
     * fallos de configuración. Función pura: AuthCorreoTest.
     */
    fun falloGoogle(resultCode: Int, statusCode: Int?): FalloGoogle = when (statusCode) {
        // GoogleSignInStatusCodes.SIGN_IN_CANCELLED y CommonStatusCodes.CANCELED.
        12501, 16 -> FalloGoogle.CANCELADO
        // CommonStatusCodes.NETWORK_ERROR.
        7 -> FalloGoogle.SIN_INTERNET
        null -> if (resultCode == android.app.Activity.RESULT_CANCELED) FalloGoogle.CANCELADO else FalloGoogle.ERROR
        else -> FalloGoogle.ERROR
    }

    /**
     * true si Firebase dice que la cuenta ya no existe o fue deshabilitada (códigos de
     * FirebaseAuthInvalidUserException). Función pura: AuthCorreoTest.
     */
    fun esUsuarioInvalido(codigo: String?): Boolean =
        codigo == "ERROR_USER_NOT_FOUND" || codigo == "ERROR_USER_DISABLED"

    /**
     * Pregunta a Firebase (reload) si el usuario con sesión sigue existiendo. Solo
     * [EstadoUsuarioFirebase.INVALIDO] por cuenta borrada o deshabilitada; cualquier fallo
     * de red o temporal es NO_VERIFICABLE para que la app siga funcionando sin internet.
     */
    suspend fun comprobarUsuario(context: Context): EstadoUsuarioFirebase {
        val usuario = auth(context)?.currentUser ?: return EstadoUsuarioFirebase.NO_VERIFICABLE
        return try {
            usuario.reload().esperar()
            EstadoUsuarioFirebase.VIGENTE
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: FirebaseAuthInvalidUserException) {
            Log.w(TAG, "Usuario de Firebase inválido: ${e.errorCode}")
            if (esUsuarioInvalido(e.errorCode)) EstadoUsuarioFirebase.INVALIDO
            else EstadoUsuarioFirebase.NO_VERIFICABLE
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo comprobar el usuario (se mantiene la sesión)", e)
            EstadoUsuarioFirebase.NO_VERIFICABLE
        }
    }

    /** [metodo]: para Analytics (sign_up si la cuenta es nueva, login si no). No cambia el resultado. */
    private suspend fun accion(
        context: Context,
        metodo: String,
        tarea: (FirebaseAuth) -> Task<com.google.firebase.auth.AuthResult>
    ): ResultadoAuth {
        val auth = auth(context) ?: return ResultadoAuth.Error(ErrorAuth.SIN_SERVICIO)
        return try {
            val resultado = tarea(auth).esperar()
            val usuario = resultado.user
                ?: return ResultadoAuth.Error(ErrorAuth.DESCONOCIDO)
            // Solo el método, nunca correo ni uid. Metricas no lanza.
            val nuevo = runCatching { resultado.additionalUserInfo?.isNewUser == true }.getOrDefault(false)
            Metricas.evento(context, if (nuevo) Metricas.SIGN_UP else Metricas.LOGIN, mapOf(Metricas.P_METHOD to metodo))
            ResultadoAuth.Ok(usuario.uid, normalizar(usuario.email ?: ""))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Falló la acción de cuenta", e)
            ResultadoAuth.Error(ErrorAuth.desde(e))
        }
    }

    /**
     * Envía el correo para crear una contraseña nueva. null = enviado. "Correo sin cuenta"
     * también cuenta como enviado: el mensaje es el mismo y no revela qué correos existen.
     */
    suspend fun restablecer(context: Context, correo: String): ErrorAuth? {
        val auth = auth(context) ?: return ErrorAuth.SIN_SERVICIO
        return try {
            auth.sendPasswordResetEmail(normalizar(correo)).esperar()
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo enviar el restablecimiento", e)
            ErrorAuth.desde(e).takeUnless { it == ErrorAuth.CREDENCIALES }
        }
    }

    /**
     * Cierra la sesión de Firebase y la de Google Sign-In (así la próxima vez se vuelve a
     * elegir la cuenta). Los datos locales no se tocan (ver SessionManager.cerrarSesion).
     */
    fun cerrarSesion(context: Context) {
        runCatching { auth(context)?.signOut() }
        runCatching { GoogleSignIn.getClient(context, GoogleSignInOptions.DEFAULT_SIGN_IN).signOut() }
    }

    /**
     * uid del usuario de Firebase con sesión abierta (null = ninguno), cada vez que cambia.
     * Sin Firebase configurado no emite nada: así no se cierra ninguna sesión por error.
     */
    fun uidActual(context: Context): Flow<String?> {
        val auth = auth(context) ?: return emptyFlow()
        return callbackFlow {
            val oyente = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
            auth.addAuthStateListener(oyente)
            awaitClose { auth.removeAuthStateListener(oyente) }
        }.distinctUntilChanged()
    }

    /**
     * Borra lo que dejó el antiguo acceso con PIN (SharedPreferences "acceso_pin" y su llave
     * del Keystore). No toca medicinas, historial ni la sesión abierta.
     */
    fun limpiarPinAntiguo(context: Context) {
        runCatching { context.applicationContext.deleteSharedPreferences("acceso_pin") }
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                .takeIf { it.containsAlias("unsuspiro_acceso_pin_hmac") }
                ?.deleteEntry("unsuspiro_acceso_pin_hmac")
        }
    }
}

/** Espera una Task de Google Play Services sin bloquear el hilo. */
private suspend fun <T> Task<T>.esperar(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { t ->
        val e = t.exception
        when {
            e != null -> cont.resumeWithException(e)
            t.isCanceled -> cont.cancel()
            else -> cont.resume(t.result)
        }
    }
}
