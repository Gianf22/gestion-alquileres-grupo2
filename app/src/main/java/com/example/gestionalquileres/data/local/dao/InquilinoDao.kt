package com.example.gestionalquileres.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.gestionalquileres.data.local.entity.InquilinoEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface InquilinoDao {

    @Query("SELECT * FROM inquilinos WHERE active = 1")
    fun observeActivos(): Flow<List<InquilinoEntity>>

    @Query("SELECT * FROM inquilinos WHERE active = 1")
    suspend fun obtenerActivos(): List<InquilinoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(inquilino: InquilinoEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(inquilinos: List<InquilinoEntity>)

    @Query("DELETE FROM inquilinos WHERE idInquilino = :id")
    suspend fun eliminarPorId(id: String)

    @Query("SELECT * FROM inquilinos WHERE dni = :dni AND active = 1 LIMIT 1")
    suspend fun buscarActivoPorDni(dni: String): InquilinoEntity?

    /** Página de inquilinos activos por nombre (sin distinguir mayúsculas) y luego por id. */
    @Query(
        """
        SELECT * FROM inquilinos
        WHERE active = 1
          AND (:ultimoNombre IS NULL
               OR nombre COLLATE NOCASE > :ultimoNombre COLLATE NOCASE
               OR (nombre COLLATE NOCASE = :ultimoNombre COLLATE NOCASE AND idInquilino > :ultimoId))
        ORDER BY nombre COLLATE NOCASE ASC, idInquilino ASC
        LIMIT :limite
        """
    )
    suspend fun obtenerPagina(ultimoNombre: String?, ultimoId: String?, limite: Int): List<InquilinoEntity>

    @Query("SELECT COUNT(*) FROM inquilinos")
    suspend fun contar(): Int

    @Query("SELECT idInquilino FROM inquilinos WHERE syncStatus = 'SYNCED'")
    suspend fun idsSincronizados(): List<String>

    @Query("DELETE FROM inquilinos WHERE syncStatus = 'SYNCED' AND idInquilino IN (:ids)")
    suspend fun eliminarSincronizadosPorIds(ids: List<String>)
}