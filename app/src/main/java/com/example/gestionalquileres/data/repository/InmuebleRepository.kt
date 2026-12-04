package com.example.gestionalquileres.data.repository

import com.example.gestionalquileres.data.local.dao.InmuebleDao
import com.example.gestionalquileres.data.local.entity.InmuebleEntity
import com.example.gestionalquileres.data.network.NetworkMonitor
import com.example.gestionalquileres.data.remote.Colecciones
import com.example.gestionalquileres.data.remote.FirestoreRemoteDataSource
import com.example.gestionalquileres.data.remote.InmuebleDto
import com.example.gestionalquileres.data.remote.safeApiCall
import com.example.gestionalquileres.data.sync.SyncManager
import com.example.gestionalquileres.domain.model.AppResult
import com.example.gestionalquileres.domain.model.CursorPagina
import com.example.gestionalquileres.domain.model.Inmueble
import com.example.gestionalquileres.domain.model.Pagina
import com.example.gestionalquileres.domain.repository.InmuebleRepository
import javax.inject.Inject

class InmuebleRepositoryImpl @Inject constructor(
    private val remote: FirestoreRemoteDataSource,
    private val inmuebleDao: InmuebleDao,
    private val networkMonitor: NetworkMonitor,
    private val syncManager: SyncManager
) : InmuebleRepository {

    private data class CursorInmuebleId(val ultimoId: String) : CursorPagina

    override suspend fun registrar(inmueble: Inmueble): AppResult<Inmueble> {
        return safeApiCall {
            // El id se genera aquí (también offline) y es el definitivo en Firestore.
            val id = inmueble.idInmueble.ifBlank { remote.nuevoId(Colecciones.INMUEBLES) }
            val nuevo = inmueble.copy(idInmueble = id, active = true)

            if (networkMonitor.isCurrentlyOnline()) {
                // Inmueble + todas sus unidades en lote atómico.
                val guardado = remote.guardarInmuebleConUnidades(nuevo.toDto()).aDomain()
                    .copy(idInmueble = id, active = true)
                inmuebleDao.upsert(guardado.toEntity(syncStatus = "SYNCED"))
                guardado
            } else {
                inmuebleDao.upsert(nuevo.toEntity(syncStatus = "PENDING_CREATE"))
                syncManager.encolarOperacion(
                    entityType = "INMUEBLE",
                    operationType = "CREATE",
                    entityId = id,
                    payload = nuevo.toDto()
                )
                nuevo
            }
        }
    }

    override suspend fun obtenerTodos(): AppResult<List<Inmueble>> {
        return safeApiCall {
            if (networkMonitor.isCurrentlyOnline()) {
                runCatching { syncManager.sincronizarTodo() }
                val entidades = remote.obtenerInmuebles()
                    .filter { it.active && !it.id.isNullOrBlank() }
                    .map { it.aDomain().toEntity(syncStatus = "SYNCED") }
                inmuebleDao.upsertAll(entidades)
                val idsRemotos = entidades.map { it.id }
                if (idsRemotos.isNotEmpty()) {
                    inmuebleDao.eliminarObsoletosSincronizados(idsRemotos)
                }
            }
            inmuebleDao.obtenerActivos().map { it.toDomain() }
        }
    }

    override suspend fun obtenerPagina(
        limite: Int,
        despues: CursorPagina?
    ): AppResult<Pagina<Inmueble>> {
        return safeApiCall {
            val activos = when (val res = obtenerTodos()) {
                is AppResult.Exito -> res.valor.filter { it.active }
                is AppResult.Error -> throw res.excepcion
            }

            val ordenados = activos.sortedByDescending { it.idInmueble }
            val cursorId = (despues as? CursorInmuebleId)?.ultimoId
            val inicioIndex = if (cursorId != null) {
                val idx = ordenados.indexOfFirst { it.idInmueble == cursorId }
                if (idx >= 0) idx + 1 else 0
            } else {
                0
            }

            val tamano = limite.coerceAtLeast(1)
            val rebanada = if (inicioIndex < ordenados.size) {
                ordenados.drop(inicioIndex).take(tamano + 1)
            } else {
                emptyList()
            }

            val hayMas = rebanada.size > tamano
            val itemsPagina = if (hayMas) rebanada.take(tamano) else rebanada
            val siguienteCursor = if (hayMas && itemsPagina.isNotEmpty()) {
                CursorInmuebleId(ultimoId = itemsPagina.last().idInmueble)
            } else {
                null
            }

            Pagina(
                items = itemsPagina,
                siguiente = siguienteCursor
            )
        }
    }

    override suspend fun buscarPorDireccion(
        distrito: String,
        direccion: String,
        numeroDireccion: String,
        excluirId: String?
    ): AppResult<Inmueble?> {
        return safeApiCall {
            val listaActual = when (val res = obtenerTodos()) {
                is AppResult.Exito -> res.valor
                is AppResult.Error -> throw res.excepcion
            }

            val dNorm = distrito.trim().lowercase()
            val dirNorm = direccion.trim().lowercase()
            val numNorm = numeroDireccion.trim().lowercase()

            listaActual.firstOrNull { item ->
                (excluirId == null || item.idInmueble != excluirId) &&
                        item.distrito.trim().lowercase() == dNorm &&
                        item.direccion.trim().lowercase() == dirNorm &&
                        item.numeroDireccion.trim().lowercase() == numNorm
            }
        }
    }

    suspend fun obtenerPorCodigoPostal(codigoPostal: String): AppResult<List<Inmueble>> {
        return safeApiCall {
            if (networkMonitor.isCurrentlyOnline()) {
                remote.obtenerInmuebles()
                    .filter { it.codigoPostal == codigoPostal && it.active }
                    .map { it.aDomain() }
            } else {
                inmuebleDao.obtenerActivos()
                    .filter { it.codigoPostal == codigoPostal && it.active }
                    .map { it.toDomain() }
            }
        }
    }

    suspend fun obtenerPorDistrito(distrito: String): AppResult<List<Inmueble>> {
        return safeApiCall {
            if (networkMonitor.isCurrentlyOnline()) {
                remote.obtenerInmuebles()
                    .filter { it.active }
                    .map { it.aDomain() }
                    .filter { it.distrito.contains(distrito, ignoreCase = true) }
            } else {
                inmuebleDao.obtenerActivos()
                    .filter { it.active && it.distrito.contains(distrito, ignoreCase = true) }
                    .map { it.toDomain() }
            }
        }
    }

    override suspend fun actualizar(inmueble: Inmueble): AppResult<Inmueble> {
        require(inmueble.idInmueble.isNotBlank()) { "El ID del inmueble es obligatorio." }

        return safeApiCall {
            if (networkMonitor.isCurrentlyOnline()) {
                val actualizado = remote.guardarInmueble(inmueble.toDto()).aDomain()
                inmuebleDao.upsert(actualizado.toEntity(syncStatus = "SYNCED"))
                actualizado
            } else {
                inmuebleDao.upsert(inmueble.toEntity(syncStatus = "PENDING_UPDATE"))
                syncManager.encolarOperacion(
                    entityType = "INMUEBLE",
                    operationType = "UPDATE",
                    entityId = inmueble.idInmueble,
                    payload = inmueble.toDto()
                )
                inmueble
            }
        }
    }

    override suspend fun darDeBaja(idInmueble: String): AppResult<Unit> {
        require(idInmueble.isNotBlank()) { "El ID del inmueble es obligatorio." }

        return safeApiCall {
            val actual = inmuebleDao.obtenerActivos().firstOrNull { it.id == idInmueble }
            if (networkMonitor.isCurrentlyOnline()) {
                remote.darDeBajaInmueble(idInmueble)
                if (actual != null) {
                    inmuebleDao.upsert(actual.copy(active = false, syncStatus = "SYNCED"))
                }
            } else {
                val base = actual
                    ?: throw IllegalStateException("No se encontró el inmueble local para dar de baja offline.")
                val inactivoEntity = base.copy(active = false, syncStatus = "PENDING_UPDATE")
                inmuebleDao.upsert(inactivoEntity)
                syncManager.encolarOperacion(
                    entityType = "INMUEBLE",
                    operationType = "UPDATE",
                    entityId = idInmueble,
                    payload = inactivoEntity.toDomain().toDto()
                )
            }
        }
    }

    override suspend fun reactivarYActualizar(inmueble: Inmueble): AppResult<Inmueble> {
        require(inmueble.idInmueble.isNotBlank()) { "El ID del inmueble es obligatorio." }
        return actualizar(inmueble.copy(active = true))
    }

    // ───────────── Mapeos ─────────────

    private fun Inmueble.toDto(): InmuebleDto = InmuebleDto(
        id = idInmueble,
        distrito = distrito,
        direccion = direccion,
        numeroDireccion = numeroDireccion,
        codigoPostal = codigoPostal,
        numeroPisos = numeroPisos,
        unidadesPorPiso = unidadesPorPiso,
        fotografia = fotografia ?: "",
        active = active
    )

    private fun InmuebleDto.aDomain(): Inmueble = Inmueble(
        idInmueble = id ?: "",
        distrito = distrito,
        direccion = direccion,
        numeroDireccion = numeroDireccion,
        codigoPostal = codigoPostal,
        numeroPisos = numeroPisos,
        unidadesPorPiso = unidadesPorPiso,
        fotografia = fotografia ?: "",
        active = active
    )

    private fun InmuebleEntity.toDomain(): Inmueble = Inmueble(
        idInmueble = id,
        distrito = distrito,
        direccion = direccion,
        numeroDireccion = numeroDireccion,
        codigoPostal = codigoPostal,
        numeroPisos = numeroPisos,
        unidadesPorPiso = unidadesPorPiso,
        fotografia = fotografia ?: "",
        active = active
    )

    private fun Inmueble.toEntity(syncStatus: String): InmuebleEntity = InmuebleEntity(
        id = idInmueble,
        distrito = distrito,
        direccion = direccion,
        numeroDireccion = numeroDireccion,
        codigoPostal = codigoPostal,
        numeroPisos = numeroPisos,
        unidadesPorPiso = unidadesPorPiso,
        fotografia = fotografia,
        active = active,
        syncStatus = syncStatus
    )
}