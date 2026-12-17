package com.example.unsuspiro.asistente

import com.example.unsuspiro.EstadoDosis
import com.example.unsuspiro.Medicamento
import com.example.unsuspiro.RecordatorioCita
import com.example.unsuspiro.RegistroDosis

/**
 * Datos de ejemplo con forma real (los mismos tipos que guarda la app). "Ahora": martes
 * 24/11/2026 a las 10:00.
 *
 * - Losartán 50 mg: hora fija 8:00, todos los días. Hoy ya se tomó.
 * - Metformina 850 mg: cada 12 h desde las 7:00 (7:00 y 19:00), todos los días. La de hoy 7:00 se omitió.
 * - Ibuprofeno 400 mg: horas fijas 14:00 y 22:00, de lunes a viernes.
 * - Recordatorios: cita con el dentista mañana 15:00, pagar la luz el viernes 18:00 (personal),
 *   llamar a mamá hoy 9:00 (ya sonó, sin atender), control de presión el 2/12 9:00 (cita).
 */
abstract class PruebaConDatos : PruebaAsistente() {

    protected val losartan get() = Medicamento(
        id = ms(2026, 11, 1, 7, 0), nombre = "Losartán", dosis = "50 mg", horaInicioMin = hm(8), frecuenciaHoras = 24,
        dias = (1..7).toSet(), horasFijas = listOf(hm(8))
    )
    protected val metformina get() = Medicamento(
        id = ms(2026, 11, 1, 7, 1), nombre = "Metformina", dosis = "850 mg", horaInicioMin = hm(7), frecuenciaHoras = 12,
        dias = (1..7).toSet(), inicioMs = ms(2026, 11, 1, 7, 0)
    )
    protected val ibuprofeno get() = Medicamento(
        id = ms(2026, 11, 1, 7, 2), nombre = "Ibuprofeno", dosis = "400 mg", horaInicioMin = hm(14), frecuenciaHoras = 24,
        dias = (1..5).toSet(), horasFijas = listOf(hm(14), hm(22))
    )

    private fun registro(m: Medicamento, dia: Int, h: Int, estado: EstadoDosis): RegistroDosis {
        val t = ms(2026, 11, dia, h, 0)
        return RegistroDosis("${m.id}@$t", m.id, m.nombre, m.dosis, t, estado, t + 60_000)
    }

    protected fun historial(): List<RegistroDosis> = listOf(
        // Domingo 22 (el ibuprofeno no toca los domingos).
        registro(losartan, 22, 8, EstadoDosis.TOMADA),
        registro(metformina, 22, 7, EstadoDosis.TOMADA),
        registro(metformina, 22, 19, EstadoDosis.TOMADA),
        // Lunes 23 (ayer).
        registro(metformina, 23, 7, EstadoDosis.TOMADA),
        registro(losartan, 23, 8, EstadoDosis.TOMADA),
        registro(ibuprofeno, 23, 14, EstadoDosis.TOMADA),
        registro(metformina, 23, 19, EstadoDosis.OMITIDA),
        registro(ibuprofeno, 23, 22, EstadoDosis.TOMADA),
        // Hoy.
        registro(metformina, 24, 7, EstadoDosis.OMITIDA),
        registro(losartan, 24, 8, EstadoDosis.TOMADA)
    )

    protected fun recordatorios(): List<RecordatorioCita> = listOf(
        RecordatorioCita(101, "cita con el dentista", ms(2026, 11, 25, 15, 0)),
        RecordatorioCita(102, "pagar la luz", ms(2026, 11, 27, 18, 0), general = true),
        RecordatorioCita(103, "llamar a mamá", ms(2026, 11, 24, 9, 0), sonoMs = ms(2026, 11, 24, 9, 0), general = true),
        RecordatorioCita(104, "control de presión", ms(2026, 12, 2, 9, 0))
    )

    protected open fun medicamentos(): List<Medicamento> = listOf(losartan, metformina, ibuprofeno)

    protected fun datos(en: Long = ahora): Instantanea = Instantanea(
        medicamentos = medicamentos(),
        tomadas = setOf("${losartan.id}@${ms(2026, 11, 24, 8, 0)}", "${losartan.id}@${ms(2026, 11, 23, 8, 0)}"),
        historial = historial(),
        recordatorios = recordatorios(),
        ahoraMs = en
    )

    protected open val asistente: Asistente get() = Asistente(FuenteDatos { datos(it) })

    /** Una conversación con el asistente: cada frase usa el contexto que dejó la anterior. */
    protected inner class Conversacion(var ctx: ConversationContext = ConversationContext.VACIO, var en: Long = ahora) {
        lateinit var ultimo: Asistente.Turno
        fun di(t: String): String {
            ultimo = asistente.responder(t, en, ctx)
            ctx = ultimo.contexto
            en += 5_000
            return ultimo.texto
        }
    }

    protected fun responde(t: String): String = asistente.responder(t, ahora).texto
}
