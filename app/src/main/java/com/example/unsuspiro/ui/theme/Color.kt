package com.example.unsuspiro.ui.theme

import androidx.compose.ui.graphics.Color

// ── Paleta de marca JUST IN TIME ──
// Un solo lugar para los colores. La identidad es VERDE: los nombres se conservan (toda la app
// los usa); solo se afinaron tonos y contrastes para una apariencia más serena y profesional.
// Los acentos "neón" ahora son verdes esmeralda/menta suaves, sin brillos exagerados.

// Verdes principales (formularios, hojas y diálogos claros)
val VerdePrincipal = Color(0xFF1E6B38)
val VerdeBrillo = Color(0xFF2E8B57)
val VerdeTexto = Color(0xFF1B5A2E)
val VerdeTextoProfundo = Color(0xFF123521)
val VerdeClaroTarjeta = Color(0xFFDFEDE2)
val VerdeContenedor = Color(0xFFCBE7D2)

// Fondos y bordes claros
val FondoGrisVerdoso = Color(0xFFF1F5F2)
val FondoFormulario = Color(0xFFF4F7F5)
val BordeSuave = Color(0xFFB8C2BA) // contorno de campos: se mantiene para que se distingan
val RojoAlerta = Color(0xFFB3261E)

// Login (blanco limpio)
val TarjetaGrisClara = Color(0xFFF4F4F5)
val BordeGrisElegante = Color(0xFFE4E4E7)
val TextoNegroPuro = Color(0xFF09090B)
val TextoGris = Color(0xFF52525B) // contraste 7.7:1 sobre blanco

// Acentos sobre superficies oscuras (botones "Guardar", suscripción, alarma)
val VerdeNeon = Color(0xFF34D39A)      // antes 00E6A1: menta más suave, mismo carácter
val DoradoPremium = Color(0xFFF2C94C)  // antes FFD700: dorado menos estridente
val TarjetaOscura = Color(0xFF1A1D1C)
val BordeOscuro = Color(0xFF3D4541)
val TextoGrisClaro = Color(0xFFB7BEBA)
val RojoErrorNeon = Color(0xFFFF8A80)

// Dashboard oscuro: grafito con matiz verde (antes azul pizarra) para reforzar la identidad.
val FondoDashboard = Color(0xFF0B110F)
val TarjetaDashboard = Color(0xFF121A17)
val TarjetaDashboardAlta = Color(0xFF15201C) // parte alta de las tarjetas
val FilaDashboard = Color(0xFF1A2521)
val BordeDashboard = Color(0xFF26342F)
// Acento de las superficies oscuras: lo elige la persona en Ajustes (ver AcentoApp.kt).
// Se conservan los nombres para no tocar las pantallas; con el acento verde (el predeterminado)
// los valores son exactamente los de antes: 3DD68C, 9CE8BF, 2FB872 y 0E4A2B.
val NeonVerde: Color get() = AcentoApp.actual.principal
val NeonVerdeClaro: Color get() = AcentoApp.actual.claro
val CurvaVerdeClara: Color get() = AcentoApp.actual.curvaClara
val CurvaVerdeOscura: Color get() = AcentoApp.actual.curvaOscura
/** Verde FIJO de "tomada" en el historial: no sigue el acento para no confundirse con "omitida" (rojo). */
val VerdeEstadoTomada = Color(0xFF3DD68C)
val TextoSecundarioDash = Color(0xFFC2CEC8) // contraste ≥ 11:1 sobre FondoDashboard
// Colores secundarios de estados y datos (se conservan)
val LavandaDosis = Color(0xFFB9C2E6)
val AmarilloHora = Color(0xFFF2E6A0)
