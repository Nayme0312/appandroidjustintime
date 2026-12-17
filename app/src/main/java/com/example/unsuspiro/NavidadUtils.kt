package com.example.unsuspiro

import android.os.Build
import androidx.annotation.RequiresApi
import java.time.LocalDate
import java.util.Calendar

/**
 * Temporada navideña de la app: del 27 de noviembre de 2026 al 7 de enero de 2027, ambos
 * inclusive. Fuera de ese rango el efecto de nieve se apaga solo, sin otra versión.
 */
private const val INICIO_NAVIDAD = 2026_11_27
private const val FIN_NAVIDAD = 2027_01_07

/** Regla base con año, mes (1-12) y día. Función pura: NavidadUtilsTest. */
fun esTemporadaNavidena(anio: Int, mes: Int, dia: Int): Boolean =
    (anio * 10_000 + mes * 100 + dia) in INICIO_NAVIDAD..FIN_NAVIDAD

/**
 * Misma regla con [LocalDate]. Ojo: java.time solo existe desde Android 8 (API 26) y la app
 * admite API 24 sin desugaring; en la UI usar [esTemporadaNavidenaHoy].
 */
@RequiresApi(Build.VERSION_CODES.O)
fun esTemporadaNavidena(hoy: LocalDate = LocalDate.now()): Boolean =
    esTemporadaNavidena(hoy.year, hoy.monthValue, hoy.dayOfMonth)

/** La fecha de hoy del teléfono (zona horaria local), segura en cualquier versión de Android. */
fun esTemporadaNavidenaHoy(): Boolean {
    val c = Calendar.getInstance()
    return esTemporadaNavidena(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
}
