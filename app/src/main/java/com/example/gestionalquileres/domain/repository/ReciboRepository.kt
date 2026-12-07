package com.example.gestionalquileres.domain.repository

import com.example.gestionalquileres.domain.model.AppResult
import com.example.gestionalquileres.domain.model.CursorPagina
import com.example.gestionalquileres.domain.model.EstadoPago
import com.example.gestionalquileres.domain.model.FiltroRecibos
import com.example.gestionalquileres.domain.model.Pagina
import com.example.gestionalquileres.domain.model.Recibo
import com.example.gestionalquileres.domain.model.TAMANO_PAGINA
import java.time.YearMonth

interface ReciboRepository {
    suspend fun generarYGuardarRecibo(reciboParcial: Recibo): AppResult<Recibo>
    suspend fun actualizarEstadoPago(idRecibo: String, nuevoEstado: String): AppResult<Unit>

    /** Sobrecarga útil si algún componente de UI pasa [EstadoPago] tipado. */
    suspend fun actualizarEstadoPago(idRecibo: String, nuevoEstado: EstadoPago): AppResult<Unit> =
        actualizarEstadoPago(idRecibo, nuevoEstado.valor)

    /** Historial paginado, del más reciente al más antiguo, con filtros opcionales. */
    suspend fun obtenerPagina(
        filtro: FiltroRecibos = FiltroRecibos(),
        limite: Int = TAMANO_PAGINA,
        despues: CursorPagina? = null
    ): AppResult<Pagina<Recibo>>

    /** Lo que necesitan las alertas y el Inicio: todos los pendientes + los recibos emitidos en [mes]. */
    suspend fun obtenerParaAlertas(mes: YearMonth): AppResult<List<Recibo>>

    /** Los [limite] recibos más recientes por fecha de emisión. */
    suspend fun obtenerRecientes(limite: Int): AppResult<List<Recibo>>
}