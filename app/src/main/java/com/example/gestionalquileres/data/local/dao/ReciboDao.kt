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

    @Query("DELETE FROM recibos WHERE syncStatus = 'SYNCED' AND idRecibo NOT IN (:idsRemotos)")
    suspend fun eliminarObsoletosSincronizados(idsRemotos: List<String>) // Borra solo sincronizados ausentes en servidor; protege pendientes locales.

    @Query("DELETE FROM recibos WHERE idRecibo = :id")
    suspend fun eliminarPorId(id: String)

}