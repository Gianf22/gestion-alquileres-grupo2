package com.example.gestionalquileres.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.gestionalquileres.data.local.entity.ContratoEntity

@Dao
abstract class ContratoDao {

    @Query("SELECT * FROM contratos ORDER BY idContrato ASC")
    abstract suspend fun obtenerTodos(): List<ContratoEntity>

    @Query("SELECT * FROM contratos WHERE active = 1 ORDER BY idContrato ASC")
    abstract suspend fun obtenerActivos(): List<ContratoEntity>

    /** Página de contratos activos, de id mayor a menor, a partir del último visto. */
    @Query(
        "SELECT * FROM contratos WHERE active = 1 AND (:ultimoId IS NULL OR idContrato < :ultimoId) " +
                "ORDER BY idContrato DESC LIMIT :limite"
    )
    abstract suspend fun obtenerPaginaActivos(ultimoId: String?, limite: Int): List<ContratoEntity>

    @Query("SELECT * FROM contratos WHERE inquilinoId = :inquilinoId AND active = 1 LIMIT 1")
    abstract suspend fun buscarActivoPorInquilino(inquilinoId: String): ContratoEntity?

    @Query("SELECT COUNT(*) FROM contratos")
    abstract suspend fun contar(): Int

    @Query("SELECT COUNT(*) FROM contratos WHERE active = 1")
    abstract suspend fun contarActivos(): Int

    @Query("UPDATE contratos SET active = 0 WHERE idContrato = :idContrato")
    abstract suspend fun marcarFinalizado(idContrato: String)

    @Query("DELETE FROM contratos")
    abstract suspend fun borrarTodos()

    @Query("DELETE FROM contratos WHERE unidadId = :unidadId AND active = 1")
    abstract suspend fun borrarActivosDeUnidad(unidadId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertar(contrato: ContratoEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertarTodos(contratos: List<ContratoEntity>)

    /** Reemplazo completo y atómico (sincronización): los lectores nunca ven la tabla vacía a medias. */
    @Transaction
    open suspend fun reemplazarTodos(contratos: List<ContratoEntity>) {
        borrarTodos()
        insertarTodos(contratos)
    }

    /** Contrato recién creado: sustituye a cualquier otro activo de la misma unidad. */
    @Transaction
    open suspend fun registrarActivo(contrato: ContratoEntity) {
        if (contrato.unidadId.isNotBlank()) borrarActivosDeUnidad(contrato.unidadId)
        insertar(contrato)
    }
}