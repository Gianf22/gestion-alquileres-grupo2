package com.example.gestionalquileres.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.gestionalquileres.data.local.entity.InmuebleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface InmuebleDao {

    @Query("SELECT * FROM inmuebles WHERE active = 1")
    fun observeActivos(): Flow<List<InmuebleEntity>>

    @Query("SELECT * FROM inmuebles WHERE active = 1")
    suspend fun obtenerActivos(): List<InmuebleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(inmueble: InmuebleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(inmuebles: List<InmuebleEntity>)

    @Query("DELETE FROM inmuebles WHERE id = :id")
    suspend fun eliminarPorId(id: String)

    /** Unidades alquilables totales de los inmuebles activos (pisos × unidades por piso). */
    @Query("SELECT COALESCE(SUM(numeroPisos * unidadesPorPiso), 0) FROM inmuebles WHERE active = 1")
    suspend fun totalUnidades(): Int

    /** Página de inmuebles activos, de id mayor a menor, a partir del último visto. */
    @Query(
        "SELECT * FROM inmuebles WHERE active = 1 AND (:ultimoId IS NULL OR id < :ultimoId) " +
                "ORDER BY id DESC LIMIT :limite"
    )
    suspend fun obtenerPagina(ultimoId: String?, limite: Int): List<InmuebleEntity>

    @Query("SELECT COUNT(*) FROM inmuebles")
    suspend fun contar(): Int

    @Query("SELECT id FROM inmuebles WHERE syncStatus = 'SYNCED'")
    suspend fun idsSincronizados(): List<String>

    /** Solo borra filas ya sincronizadas: protege los cambios locales pendientes. */
    @Query("DELETE FROM inmuebles WHERE syncStatus = 'SYNCED' AND id IN (:ids)")
    suspend fun eliminarSincronizadosPorIds(ids: List<String>)
}