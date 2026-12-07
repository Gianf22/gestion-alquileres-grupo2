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
import com.example.gestionalquileres.domain.model.calcularClaveDireccion
import com.example.gestionalquileres.domain.model.claveDireccion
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
        return safeApiCall { inmuebleDao.obtenerActivos().map { it.toDomain() } }
    }

    override suspend fun obtenerPagina(
        limite: Int,
        despues: CursorPagina?
    ): AppResult<Pagina<Inmueble>> {
        return safeApiCall {
            val tamano = limite.coerceAtLeast(1)
            val cursorId = (despues as? CursorInmuebleId)?.ultimoId
            val filas = inmuebleDao.obtenerPagina(cursorId, tamano + 1).map { it.toDomain() }

            val hayMas = filas.size > tamano
            val items = if (hayMas) filas.take(tamano) else filas
            Pagina(
                items = items,
                siguiente = if (hayMas) CursorInmuebleId(items.last().idInmueble) else null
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
            val clave = calcularClaveDireccion(distrito, direccion, numeroDireccion)

            // Servidor: solo los inmuebles de ese distrito (activos o dados de baja).
            val remotos = if (networkMonitor.isCurrentlyOnline()) {
                remote.buscarInmueblesPorDistrito(distrito.trim()).map { it.aDomain() }
            } else {
                emptyList()
            }
            // Local: activos, incluye los creados offline que aún no se suben.
            val locales = inmuebleDao.obtenerActivos().map { it.toDomain() }

            val coincidencias = (remotos + locales)
                .distinctBy { it.idInmueble } // si está en ambos, gana el del servidor (más reciente)
                .filter { (excluirId == null || it.idInmueble != excluirId) && it.claveDireccion == clave }

            coincidencias.firstOrNull { it.active } ?: coincidencias.firstOrNull()
        }
    }

    suspend fun obtenerPorCodigoPostal(codigoPostal: String): AppResult<List<Inmueble>> {
        return safeApiCall {
            inmuebleDao.obtenerActivos()
                .filter { it.codigoPostal == codigoPostal }
                .map { it.toDomain() }
        }
    }

    suspend fun obtenerPorDistrito(distrito: String): AppResult<List<Inmueble>> {
        return safeApiCall {
            inmuebleDao.obtenerActivos()
                .filter { it.distrito.contains(distrito, ignoreCase = true) }
                .map { it.toDomain() }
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