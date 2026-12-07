package com.example.gestionalquileres.ui.recibos

import com.example.gestionalquileres.domain.model.Contrato
import com.example.gestionalquileres.domain.model.CursorPagina
import com.example.gestionalquileres.domain.model.EstadoPago
import com.example.gestionalquileres.domain.model.FiltroRecibos
import com.example.gestionalquileres.domain.model.Recibo

data class ReciboUiState(
    // Estados generales
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,

    // Datos principales
    val recibos: List<Recibo> = emptyList(),
    val contratosActivos: List<Contrato> = emptyList(),

    // Paginación y filtros del historial
    val filtro: FiltroRecibos = FiltroRecibos(), // Guarda el estado actual de los filtros aplicados, inicializado vacío/por defecto.
    val siguientePagina: CursorPagina? = null, // Guarda el cursor/referencia de la siguiente página de datos; es `null` cuando no hay más páginas por pedir.
    val cargandoMas: Boolean = false, //indica si en ese preciso instante se está descargando el siguiente bloque de recibos.

    // Guarda el id del recibo cuyo estado se está cambiando en ese momento
    val idReciboActualizando: String? = null,

    // Controles de UI y filtros rápidos
    val mostrandoFormularioRegistro: Boolean = false,
    val textoBusqueda: String = "",
    val filtroEstado: String = FILTRO_TODOS
) {
    companion object { // Bloque estático asociado a la clase
        const val FILTRO_TODOS = "Todos" // Constante de texto para representar el filtro sin restricción de cobro.
        const val FILTRO_PENDIENTES = "Pendientes" // Constante para filtrar recibos aún no cobrados.
        const val FILTRO_COBRADOS = "Cobrados" // Constante para filtrar recibos ya pagados/cobrados.
    }

    val hayMas: Boolean // Propiedad calculada (getter) que indica si existen más páginas de recibos por cargar.
        get() = siguientePagina != null // Devuelve true si `siguientePagina` no es nulo; false cuando ya no hay más páginas.

    /*val recibosFiltrados: List<Recibo> // Propiedad calculada que devuelve la lista de recibos aplicando filtros y búsqueda.
        get() { // Se evalúa cada vez que se lee `recibosFiltrados`.
            val texto = textoBusqueda.trim() // Toma el texto de búsqueda y elimina espacios en blanco al inicio y final.

            return recibos.filter { recibo -> // Filtra la colección completa `recibos` conservando solo los que cumplan las condiciones.
                val coincideEstado = when (filtroEstado) { // Evalúa el filtro de estado seleccionado actualmente.
                    FILTRO_PENDIENTES -> recibo.estado() == EstadoPago.PENDIENTE // Coincide si el recibo está pendiente de pago.
                    FILTRO_COBRADOS -> recibo.estado() == EstadoPago.PAGADO // Coincide si el recibo ya fue pagado.
                    else -> true // Para "Todos" o cualquier otro valor, no restringe por estado.
                } // Cierra el bloque when del estado.

                val coincideBusqueda = texto.isBlank() || // Coincide si no se escribió texto de búsqueda...
                        recibo.numeroUnico.contains(other = texto, ignoreCase = true) || // ...o si el número único contiene el texto (sin distinguir mayúsculas/minúsculas)...
                        recibo.idContrato.contains(other = texto, ignoreCase = true) // ...o si el ID de contrato contiene el texto (sin distinguir mayúsculas/minúsculas).

                coincideEstado && coincideBusqueda // El recibo pasa el filtro solo si cumple tanto el estado como la búsqueda.
            }
        }*/
}