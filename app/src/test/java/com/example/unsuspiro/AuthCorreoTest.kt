package com.example.unsuspiro

import org.junit.Assert.assertEquals
import org.junit.Test

class AuthCorreoTest {

    @Test
    fun codigosDeFirebase_seTraducen() {
        assertEquals(ErrorAuth.CONTRASENA_CORTA, ErrorAuth.desdeCodigo("ERROR_WEAK_PASSWORD"))
        assertEquals(ErrorAuth.CORREO_REGISTRADO, ErrorAuth.desdeCodigo("ERROR_EMAIL_ALREADY_IN_USE"))
        assertEquals(ErrorAuth.CORREO_INVALIDO, ErrorAuth.desdeCodigo("ERROR_INVALID_EMAIL"))
        assertEquals(ErrorAuth.SIN_INTERNET, ErrorAuth.desdeCodigo("ERROR_NETWORK_REQUEST_FAILED"))
        assertEquals(ErrorAuth.DEMASIADOS_INTENTOS, ErrorAuth.desdeCodigo("ERROR_TOO_MANY_REQUESTS"))
    }

    @Test
    fun credencialesIncorrectas_mismoMensajeExistaONoElCorreo() {
        listOf("ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND").forEach {
            assertEquals(ErrorAuth.CREDENCIALES, ErrorAuth.desdeCodigo(it))
        }
    }

    @Test
    fun codigoDesconocido_noRevientaLaPantalla() {
        assertEquals(ErrorAuth.DESCONOCIDO, ErrorAuth.desdeCodigo(null))
        assertEquals(ErrorAuth.DESCONOCIDO, ErrorAuth.desdeCodigo("ERROR_NUEVO"))
        assertEquals(ErrorAuth.DESCONOCIDO, ErrorAuth.desde(IllegalStateException()))
    }

    @Test
    fun idiomaDeLosCorreos_segunElTelefono_conEspanolDeRespaldo() {
        assertEquals("es", AuthCorreo.codigoIdioma(Idioma.lengua(java.util.Locale("es", "CO"))))
        assertEquals("en", AuthCorreo.codigoIdioma(Idioma.lengua(java.util.Locale.US)))
        assertEquals("pt-BR", AuthCorreo.codigoIdioma(Idioma.lengua(java.util.Locale("pt", "BR"))))
        assertEquals("es", AuthCorreo.codigoIdioma(Idioma.lengua(java.util.Locale.FRANCE)))
    }

    @Test
    fun correo_seNormaliza() {
        assertEquals("ana@correo.com", AuthCorreo.normalizar("  Ana@Correo.COM "))
    }

    @Test
    fun selectorGoogleCancelado_noEsError() {
        val cancelado = android.app.Activity.RESULT_CANCELED
        assertEquals(FalloGoogle.CANCELADO, AuthCorreo.falloGoogle(cancelado, null))
        assertEquals(FalloGoogle.CANCELADO, AuthCorreo.falloGoogle(cancelado, 12501))
        assertEquals(FalloGoogle.CANCELADO, AuthCorreo.falloGoogle(cancelado, 16))
    }

    @Test
    fun selectorGoogle_erroresRealesSeMuestran() {
        val cancelado = android.app.Activity.RESULT_CANCELED
        assertEquals(FalloGoogle.SIN_INTERNET, AuthCorreo.falloGoogle(cancelado, 7))
        // DEVELOPER_ERROR (configuración OAuth) llega con RESULT_CANCELED: no se oculta.
        assertEquals(FalloGoogle.ERROR, AuthCorreo.falloGoogle(cancelado, 10))
        assertEquals(FalloGoogle.ERROR, AuthCorreo.falloGoogle(android.app.Activity.RESULT_OK, 8))
    }

    @Test
    fun usuarioBorradoODeshabilitado_cierraSesion_redNo() {
        assertEquals(true, AuthCorreo.esUsuarioInvalido("ERROR_USER_NOT_FOUND"))
        assertEquals(true, AuthCorreo.esUsuarioInvalido("ERROR_USER_DISABLED"))
        assertEquals(false, AuthCorreo.esUsuarioInvalido("ERROR_USER_TOKEN_EXPIRED"))
        assertEquals(false, AuthCorreo.esUsuarioInvalido("ERROR_NETWORK_REQUEST_FAILED"))
        assertEquals(false, AuthCorreo.esUsuarioInvalido(null))
    }
}
