package com.example.gestionalquileres.data.local.dao

/*
 * DAO de Room para la tabla `recibos` (fuente local offline-first).
 * Relación: usado por `ReciboRepositoryImpl` sobre `ReciboEntity` para leer, guardar y limpiar caché local.
 */

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.gestionalquileres.data.local.entity.ReciboEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReciboDao {

    @Query("SELECT * FROM recibos")
    fun observeTodos(): Flow<List<ReciboEntity>> // Emite cambios en tiempo real desde Room.

    @Query("SELECT * FROM recibos")
    suspend fun obtenerTodos(): List<ReciboEntity>

    @Query("SELECT * FROM recibos WHERE idRecibo = :id LIMIT 1")
    suspend fun obtenerPorId(id: String): ReciboEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(recibo: ReciboEntity) // Inserta o reemplaza si ya existe el ID.

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(recibos: List<ReciboEntity>)


    @Query("DELETE FROM recibos WHERE idRecibo = :id")
    suspend fun eliminarPorId(id: String)

    // ───────────── Consultas del dashboard (cálculo en SQL, no en memoria) ─────────────

    @Query(
        "SELECT COUNT(*) AS cantidad, COALESCE(SUM(montoTotal), 0.0) AS total " +
                "FROM recibos WHERE ${CriterioEstado.ES_PENDIENTE}"
    )
    suspend fun totalPendientes(): TotalRecibos

    @Query(
        """
        SELECT ${CriterioEstado.GRUPO} AS estadoPago,
               COUNT(*) AS cantidad, COALESCE(SUM(montoTotal), 0.0) AS total
        FROM recibos
        WHERE substr(fechaEmision, 1, 10) BETWEEN :desde AND :hasta
        GROUP BY 1
        """
    )
    suspend fun totalesPorEstado(desde: String, hasta: String): List<FilaEstado>

    @Query(
        """
        SELECT substr(fechaEmision, 1, 7) AS mes, ${CriterioEstado.GRUPO} AS estadoPago,
               COUNT(*) AS cantidad, COALESCE(SUM(montoTotal), 0.0) AS total
        FROM recibos
        WHERE substr(fechaEmision, 1, 10) BETWEEN :desde AND :hasta
        GROUP BY 1, 2
        """
    )
    suspend fun totalesPorMesYEstado(desde: String, hasta: String): List<FilaMesEstado>

    @Query(
        """
        SELECT idContrato,
               COALESCE(MAX(NULLIF(nombreInquilino, '')), '') AS nombreInquilino,
               COALESCE(MAX(NULLIF(nombreUnidad, '')), '') AS nombreUnidad,
               COUNT(*) AS recibosPendientes,
               COALESCE(SUM(montoTotal), 0.0) AS montoAdeudado
        FROM recibos
        WHERE ${CriterioEstado.ES_PENDIENTE}
        GROUP BY idContrato
        ORDER BY montoAdeudado DESC, idContrato ASC
        LIMIT :limite
        """
    )
    suspend fun mayoresDeudores(limite: Int): List<FilaDeudor>

    // ───────────── Consultas del Inicio y de las alertas ─────────────

    /**
     * Lo que necesitan las alertas y el Inicio: todos los pendientes (de cualquier mes)
     * más los recibos emitidos en [mes] ("yyyy-MM"). Mismo criterio que EstadoPago.desde().
     */
    @Query(
        """
        SELECT * FROM recibos
        WHERE ${CriterioEstado.ES_PENDIENTE}
           OR substr(TRIM(fechaEmision), 1, 7) = :mes
        """
    )
    suspend fun obtenerParaAlertas(mes: String): List<ReciboEntity>

    /** Los [limite] recibos más recientes por fecha de emisión (desempate por número). */
    @Query(
        "SELECT * FROM recibos ORDER BY fechaEmision DESC, numeroUnico DESC, idRecibo DESC LIMIT :limite"
    )
    suspend fun obtenerRecientes(limite: Int): List<ReciboEntity>

    // ───────────── Historial paginado (por clave: sin OFFSET, no salta ni repite filas) ─────────────

    /**
     * Página del historial, del número de recibo más alto al más bajo.
     * Parámetro null = filtro desactivado. [estado]: 1 = pagados, 0 = pendientes (criterio de EstadoPago.desde()).
     * [ultimoNumero] + [ultimoId] = última fila de la página anterior (null en la primera página).
     */
    @Query(
        """
        SELECT * FROM recibos
        WHERE (:idContrato IS NULL OR idContrato = :idContrato)
        AND (:estado IS NULL
               OR (:estado = 1 AND ${CriterioEstado.ES_PAGADO})
               OR (:estado = 0 AND ${CriterioEstado.ES_PENDIENTE}))
          AND (:desde IS NULL
               OR (LENGTH(substr(fechaEmision, 1, 10)) = 10 AND substr(fechaEmision, 1, 10) >= :desde))
          AND (:hasta IS NULL
               OR (LENGTH(substr(fechaEmision, 1, 10)) = 10 AND substr(fechaEmision, 1, 10) <= :hasta))
          AND (:ultimoNumero IS NULL
               OR CAST(REPLACE(numeroUnico, 'REC-', '') AS INTEGER) < :ultimoNumero
               OR (CAST(REPLACE(numeroUnico, 'REC-', '') AS INTEGER) = :ultimoNumero AND idRecibo < :ultimoId))
        ORDER BY CAST(REPLACE(numeroUnico, 'REC-', '') AS INTEGER) DESC, idRecibo DESC
        LIMIT :limite
        """
    )
    suspend fun obtenerPagina(
        idContrato: String?,
        estado: Int?,
        desde: String?,
        hasta: String?,
        ultimoNumero: Int?,
        ultimoId: String?,
        limite: Int
    ): List<ReciboEntity>

    /** Búsqueda por número exacto (sin distinguir mayúsculas). */
    @Query("SELECT * FROM recibos WHERE numeroUnico = :numero COLLATE NOCASE ORDER BY idRecibo DESC LIMIT :limite")
    suspend fun buscarPorNumero(numero: String, limite: Int): List<ReciboEntity>

    /** Para el correlativo offline: evita cargar toda la tabla. */
    @Query("SELECT COUNT(*) FROM recibos")
    suspend fun contar(): Int

    @Query("SELECT COALESCE(MAX(CAST(REPLACE(numeroUnico, 'REC-', '') AS INTEGER)), 0) FROM recibos")
    suspend fun maxNumeroRecibo(): Int

    @Query("SELECT idRecibo FROM recibos WHERE syncStatus = 'SYNCED'")
    suspend fun idsSincronizados(): List<String>

    @Query("DELETE FROM recibos WHERE syncStatus = 'SYNCED' AND idRecibo IN (:ids)")
    suspend fun eliminarSincronizadosPorIds(ids: List<String>)

}

/**
 * Criterio ÚNICO de estado para todas las consultas de recibos. Replica EstadoPago.desde():
 * es "pagado" lo que, sin espacios ni mayúsculas, sea "pagado" o "cobrado"; todo lo demás es pendiente.
 * Si cambias el criterio, cámbialo solo aquí. Los textos 'Pagado' y 'Pendiente' de GRUPO
 * deben coincidir con EstadoPago.PAGADO.valor y EstadoPago.PENDIENTE.valor.
 */
object CriterioEstado {
    const val ES_PAGADO = "LOWER(TRIM(estadoPago)) IN ('pagado', 'cobrado')"
    const val ES_PENDIENTE = "LOWER(TRIM(estadoPago)) NOT IN ('pagado', 'cobrado')"

    /** Expresión que normaliza el estado a 'Pagado' o 'Pendiente' (para agrupar). */
    const val GRUPO = "CASE WHEN $ES_PAGADO THEN 'Pagado' ELSE 'Pendiente' END"
}