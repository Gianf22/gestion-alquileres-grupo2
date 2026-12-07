package com.example.gestionalquileres.data.local.dao

/*
 * DAO de Room para la cola persistente `operaciones_pendientes` (modo offline).
 * Relación: usado por `SyncManager` sobre `PendingOperationEntity` para encolar, leer en orden y borrar al sincronizar.
 */

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import com.example.gestionalquileres.data.local.entity.PendingOperationEntity

@Dao
interface PendingOperationDao {

    @Query("SELECT * FROM operaciones_pendientes ORDER BY createdAt ASC, id ASC")
    suspend fun obtenerPendientesOrdenados(): List<PendingOperationEntity> // Mantiene orden cronológico (FIFO) para replicar cambios al volver la red.

    @Query("SELECT COUNT(*) FROM operaciones_pendientes")
    suspend fun contar(): Int
    @Insert
    suspend fun encolar(operacion: PendingOperationEntity)

    @Delete
    suspend fun eliminar(operacion: PendingOperationEntity) // Elimina la operación una vez enviada con éxito al backend.
}