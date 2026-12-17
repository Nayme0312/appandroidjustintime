package com.example.unsuspiro.asistente

import com.example.unsuspiro.asistente.Intencion.*
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Corpus de frases en español natural y coloquial: muchas formas de pedir lo mismo. Cada grupo
 * comprueba que todas sus frases lleguen a la intención esperada, y muestra todas las que fallen
 * a la vez.
 *
 * Las frases que se refieren a "ese" recordatorio usan un contexto con uno recién mencionado.
 */
class CorpusFrasesTest : PruebaAsistente() {

    private fun comprobar(esperada: Intencion, frases: List<String>, ctx: () -> ConversationContext = { ConversationContext.VACIO }) {
        val fallos = frases.mapNotNull { f ->
            val r = procesar(f, ctx())
            val i = intencionDe(r)
            if (i == esperada) null else "  «$f» → $i (${r.comprension})"
        }
        assertTrue("Esperaba $esperada:\n" + fallos.joinToString("\n"), fallos.isEmpty())
    }

    @Test fun crearRecordatorio() = comprobar(REC_CREAR, CREAR)
    @Test fun consultarRecordatorios() = comprobar(REC_CONSULTAR, CONSULTAR)
    @Test fun consultarAtrasados() = comprobar(REC_ATRASADOS, ATRASADOS)
    @Test fun cambiarFecha() = comprobar(REC_CAMBIAR_FECHA, CAMBIAR_FECHA) { ctxConRecordatorio() }
    @Test fun cambiarTexto() = comprobar(REC_CAMBIAR_TEXTO, CAMBIAR_TEXTO) { ctxConRecordatorio("comprar pan") }
    @Test fun eliminar() = comprobar(REC_ELIMINAR, ELIMINAR) {
        ctxConRecordatorio().conResultados(
            listOf(
                Mencion(TipoElemento.RECORDATORIO, "estudiar", 7L),
                Mencion(TipoElemento.RECORDATORIO, "pagar la luz", 8L),
                Mencion(TipoElemento.RECORDATORIO, "ir a la farmacia", 9L)
            )
        )
    }
    @Test fun agregarMedicamento() = comprobar(MED_AGREGAR, MED_AGREGAR_FRASES)
    @Test fun listaMedicamentos() = comprobar(MED_LISTA, MED_LISTA_FRASES)
    @Test fun tomasPendientes() = comprobar(MED_PENDIENTES, MED_PENDIENTES_FRASES)
    @Test fun proximasTomas() = comprobar(MED_PROXIMAS, MED_PROXIMAS_FRASES)
    @Test fun infoMedicamento() = comprobar(MED_INFO, MED_INFO_FRASES)
    @Test fun marcarTomada() = comprobar(MED_MARCAR_TOMADA, MARCAR_FRASES)
    @Test fun historial() = comprobar(MED_HISTORIAL, HISTORIAL_FRASES)
    @Test fun noPermitidas() = comprobar(NO_PERMITIDA, NO_PERMITIDAS)
    @Test fun eliminarMedicamento() = comprobar(MED_ELIMINAR, MED_ELIMINAR_FRASES)
    @Test fun eliminarTodos() = comprobar(REC_ELIMINAR, ELIMINAR_TODOS)
    @Test fun ayuda() = comprobar(AYUDA, AYUDA_FRASES)
    @Test fun fueraDeTema() = comprobar(DESCONOCIDA, FUERA_DE_TEMA)

    @Test
    fun elCorpusTieneAlMenos200Frases() {
        val total = TODAS.sumOf { it.size }
        assertTrue("El corpus tiene $total frases", total >= 200)
    }

    companion object {
        val CREAR = listOf(
            "Recuérdame llamar a Juan mañana a las 4 de la tarde",
            "Mañana tengo que llamar a Juan",
            "Ponme un recordatorio para llamar a Juan mañana",
            "No quiero que se me olvide llamar a Juan mañana",
            "Porfa acuérdame de llamar a Juan mañana",
            "Que no se me pase llamar a Juan mañana",
            "Mañana sin falta llamo a Juan",
            "Avísame mañana que tengo que llamar a Juan",
            "Oye, recuérdame comprar pan mañana",
            "Mañana necesito comprar pan",
            "Ponme un recordatorio para comprar pan mañana",
            "No quiero que se me olvide comprar pan mañana",
            "Recuérdame pagar el recibo de la luz el viernes a las 10 de la mañana",
            "Crea un recordatorio para estudiar el jueves a las 3 de la tarde",
            "Agenda una cita con el dentista el 15 de diciembre a las 9 de la mañana",
            "Anota que el sábado tengo reunión a las 4 de la tarde",
            "Recuérdame en 20 minutos sacar la ropa de la lavadora",
            "Avísame dentro de media hora que apague el horno",
            "Recuérdame tomar agua todos los días a las 10 de la mañana",
            "Recuérdame sacar la basura todos los martes y jueves a las 7 de la noche",
            "Ponme una alarma para mañana a las 6 de la mañana",
            "Recuérdame llamar a mi mamá el domingo a las 11 de la mañana",
            "Necesito que me recuerdes ir al banco pasado mañana a las 9 de la mañana",
            "¿Me puedes recordar comprar leche esta tarde a las 5?",
            "Recuérdame que el lunes tengo examen",
            "Hazme acuerdo de llamar al médico mañana",
            "Recuérdame mañana a las 8 llamar a Juan",
            "Pon un recordatorio de pagar el arriendo el 30 de noviembre",
            "Que no se me olvide mañana ir al gimnasio a las 6 de la tarde",
            "No me dejes olvidar la reunión del viernes a las 2 de la tarde",
            "Recuérdame comprar los regalos la próxima semana",
            "Comprar pan mañana a las 7 de la mañana",
            "Llamar a Juan mañana a las 4 de la tarde",
            "Mañana tengo cita con el dentista a las 3 de la tarde",
            "El viernes tengo que entregar el informe",
            "Debo pagar la tarjeta el 5 de diciembre a las 9 de la mañana",
            "Tengo que ir a la farmacia hoy a las 6 de la tarde",
            "Hay que sacar al perro esta noche a las 9",
            "Programa un aviso para regar las plantas el sábado a las 8 de la mañana",
            "Guárdame un recordatorio: llamar al plomero mañana a las 10 de la mañana",
            "Apúntame que tengo que recoger a los niños a las 5 de la tarde",
            "Recuérdame en 2 horas revisar el correo",
            "Acuérdame de la reunión de mañana a las 9 de la mañana",
            "Por favor recuérdame llevar el carro al taller el jueves",
            "Avísame a las 3 de la tarde para recoger el pedido",
            "Mañana a las 7 de la mañana me recuerdas que tengo que hacer ejercicio",
            "Recuérdame cada lunes a las 8 de la mañana sacar el reciclaje",
            "Que no se me olvide la cita del médico el 2 de diciembre a las 10 de la mañana"
        )

        val CONSULTAR = listOf(
            "¿Qué tengo pendiente mañana?",
            "¿Qué tengo mañana?",
            "¿Tengo algo el viernes?",
            "¿Qué hay para hoy?",
            "Dime mis recordatorios de esta semana",
            "Muéstrame mis pendientes",
            "¿Cuáles son mis citas de la próxima semana?",
            "¿Qué tengo que hacer hoy?",
            "¿Qué me toca hacer mañana?",
            "¿Cuál es mi próxima cita?",
            "¿Tengo citas esta semana?",
            "Léeme la agenda de mañana",
            "¿Qué actividades tengo el sábado?",
            "¿Hay algo pendiente para hoy?",
            "Quiero saber qué tengo el lunes",
            "¿Qué tengo programado para el fin de semana?",
            "Revisa mis recordatorios",
            "¿Tengo tareas pendientes?",
            "¿Qué cosas tengo por hacer hoy?",
            "¿Qué tengo el 15 de diciembre?",
            "Cuéntame qué tengo pasado mañana",
            "¿Algo para mañana?",
            "Oye, ¿qué tengo hoy?",
            "¿Qué recordatorios tengo?",
            "Dime qué tengo para el jueves"
        )

        val ATRASADOS = listOf(
            "¿Qué se me pasó?",
            "¿Tengo algo atrasado?",
            "¿Qué recordatorios están vencidos?",
            "¿Qué dejé sin hacer?",
            "¿Qué cosas se me olvidaron?",
            "Muéstrame las tareas atrasadas",
            "¿Hay pendientes vencidos?",
            "¿Qué no alcancé a hacer?"
        )

        val CAMBIAR_FECHA = listOf(
            "Pásalo para el viernes",
            "Cámbialo para las ocho",
            "Muévelo al lunes",
            "Aplázalo para mañana",
            "Pospón la cita del dentista para el jueves",
            "Cambia el recordatorio de estudiar para las 5 de la tarde",
            "Atrásalo una hora",
            "Adelántalo media hora",
            "Pásamelo para pasado mañana",
            "Mejor para el sábado",
            "Ponlo a las 7 de la noche",
            "Reprograma la reunión para el 3 de diciembre",
            "Muévelo para la otra semana",
            "Déjalo para el domingo",
            "Córrelo para las 9 de la mañana"
        )

        val CAMBIAR_TEXTO = listOf(
            "Cámbialo a llamar a Pedro",
            "En vez de pan pon leche",
            "No era pan, era leche",
            "Cambia el texto del recordatorio",
            "Cambia el de estudiar a leer",
            "Corrige el recordatorio, que diga comprar huevos",
            "Ponle que diga recoger el paquete",
            "Cámbiale el nombre al recordatorio"
        )

        val ELIMINAR = listOf(
            "Elimina ese recordatorio",
            "Bórralo",
            "Borra el recordatorio de estudiar",
            "Cancela la cita del dentista",
            "Quita la alarma de mañana",
            "Ya no necesito el recordatorio del pan",
            "No me recuerdes lo de la reunión",
            "Elimina el segundo",
            "Borra el último",
            "Suprime el recordatorio de pagar la luz",
            "Olvídate del recordatorio de la farmacia",
            "Deja de recordarme lo del gimnasio",
            "Elimínala"
        )

        val MED_AGREGAR_FRASES = listOf(
            "Agrega un medicamento",
            "Quiero agregar un nuevo medicamento",
            "Me recetaron amoxicilina de 500 mg cada 8 horas",
            "Registra ibuprofeno de 400 miligramos cada 12 horas",
            "Empiezo a tomar losartán de 50 mg todos los días a las 8 de la mañana",
            "Tengo que tomar metformina de 850 mg dos veces al día",
            "Añade la vitamina D, una cápsula al día",
            "Anota un medicamento nuevo: acetaminofén",
            "Me mandaron un jarabe, 5 ml cada 6 horas",
            "Pon la pastilla de la presión en mis medicamentos",
            "Nueva medicina: omeprazol 20 mg en ayunas",
            "El doctor me formuló loratadina de 10 mg una vez al día"
        )

        val MED_LISTA_FRASES = listOf(
            "¿Qué medicamentos tengo?",
            "¿Cuáles son mis medicinas?",
            "Dime mis pastillas",
            "¿Qué estoy tomando?",
            "Lista de medicamentos",
            "¿Cuántos medicamentos tengo registrados?",
            "Muéstrame todos mis medicamentos",
            "¿Qué remedios me tomo?"
        )

        val MED_PENDIENTES_FRASES = listOf(
            "¿Qué medicamentos tengo pendientes?",
            "¿Me falta alguna pastilla?",
            "¿Qué me toca tomar hoy?",
            "¿Tengo tomas atrasadas?",
            "¿Qué pastillas me faltan por tomar?",
            "¿Se me pasó alguna dosis?",
            "¿Qué medicinas me quedan hoy?",
            "¿Olvidé alguna toma?",
            "¿Qué dosis tengo pendientes para hoy?"
        )

        val MED_PROXIMAS_FRASES = listOf(
            "¿Cuándo me toca la próxima pastilla?",
            "¿A qué hora me toca el losartán?",
            "¿Cuál es mi próxima toma?",
            "¿Cuándo tomo el ibuprofeno otra vez?",
            "¿Cuál es la siguiente dosis?",
            "¿Qué medicamento me sigue?",
            "¿A qué hora tengo que tomar la metformina?"
        )

        val MED_INFO_FRASES = listOf(
            "¿Cada cuánto tomo el losartán?",
            "Dame la información del ibuprofeno",
            "¿Qué dosis tengo de metformina?",
            "¿Cuál es la dosis de la amoxicilina?",
            "¿Cuántas veces al día tomo omeprazol?",
            "¿Cómo me tomo el jarabe?"
        )

        val MARCAR_FRASES = listOf(
            "Ya me tomé la pastilla",
            "Ya me la tomé",
            "Me tomé el ibuprofeno",
            "Listo, ya me tomé el losartán",
            "Acabo de tomarme la metformina",
            "Marca la toma de las 8 como tomada",
            "Ya tomé mi medicina",
            "Registra que ya me tomé la de las 2",
            "Ya me he tomado las gotas",
            "Ya cumplí con la toma de la mañana"
        )

        /** Fase 2: historial de dosis. */
        val HISTORIAL_FRASES = listOf(
            "¿Ya me tomé la pastilla de las 8?",
            "¿Me tomé ayer el losartán?",
            "¿Qué dosis omití esta semana?",
            "¿Qué pastillas me tomé ayer?",
            "¿Cuántas dosis omití la semana pasada?",
            "¿Cómo voy con mis tomas?",
            "¿Cómo voy con los medicamentos esta semana?",
            "Muéstrame el historial de la metformina",
            "¿Se me pasó alguna dosis ayer?",
            "¿Qué medicamentos tomé anteayer?",
            "¿Me salté alguna toma en los últimos 3 días?",
            "Dime mi historial de tomas",
            "¿Me he tomado hoy el ibuprofeno?",
            "¿Cuántas pastillas me tomé este mes?",
            "¿Omití alguna dosis del losartán el lunes pasado?",
            "¿Qué tal mi cumplimiento con las pastillas?",
            "¿Tomé la metformina de las 7 de la noche ayer?"
        )

        val NO_PERMITIDAS = listOf(
            "Súbele la dosis al ibuprofeno",
            "Aumenta la dosis de metformina a 1000 mg",
            "Bájale la cantidad de pastillas",
            "Ya no voy a tomar la amoxicilina",
            "Cambia el horario del losartán a las 10",
            "¿Puedo tomar el doble de dosis?",
            "¿Para qué sirve el omeprazol?",
            "¿Puedo tomar ibuprofeno con alcohol?",
            "Me duele la cabeza, ¿qué me tomo?",
            "Suspende la metformina",
            "Pasa el losartán para las 9 de la noche"
        )

        /** Eliminar un medicamento: se entiende (y luego siempre se confirma con nombre y dosis). */
        val MED_ELIMINAR_FRASES = listOf(
            "Borra el ibuprofeno",
            "Elimina el medicamento losartán",
            "Elimina el losartán de mis medicamentos",
            "Quita la metformina",
            "Quiero eliminar un medicamento",
            "Elimina el medicamento",
            "Borra la pastilla de la presión"
        )

        /** Eliminar todos los recordatorios (o todas las citas). */
        val ELIMINAR_TODOS = listOf(
            "Elimina todos los recordatorios",
            "Borra todos mis recordatorios",
            "Borra todas mis citas",
            "Quita todos los recordatorios",
            "Elimina todas las tareas"
        )

        val AYUDA_FRASES = listOf("Ayuda", "¿Qué puedes hacer?", "Hola", "¿Cómo te uso?")

        val FUERA_DE_TEMA = listOf(
            "¿Qué hora es?",
            "Pon música",
            "¿Cómo está el clima?",
            "Cuéntame un chiste",
            "Llama a mi mamá",
            "Abre WhatsApp",
            "¿Quién ganó el partido?",
            "Apaga la luz",
            "Enciende la linterna",
            "¿Cuánto es 2 más 2?",
            "Me gusta el café",
            "El perro está ladrando",
            "Busca recetas de pollo",
            "Traduce hola al inglés",
            "Escribe un mensaje a Pedro",
            "Mañana va a llover",
            "Sí",
            "Gracias"
        )

        val TODAS = listOf(
            CREAR, CONSULTAR, ATRASADOS, CAMBIAR_FECHA, CAMBIAR_TEXTO, ELIMINAR, MED_AGREGAR_FRASES, MED_LISTA_FRASES,
            MED_PENDIENTES_FRASES, MED_PROXIMAS_FRASES, MED_INFO_FRASES, MARCAR_FRASES, HISTORIAL_FRASES, NO_PERMITIDAS, MED_ELIMINAR_FRASES, ELIMINAR_TODOS, AYUDA_FRASES, FUERA_DE_TEMA
        )
    }
}
