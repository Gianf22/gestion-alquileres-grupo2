package com.example.gestionalquileres.data.repository

import com.example.gestionalquileres.data.local.dao.InquilinoDao
import com.example.gestionalquileres.data.local.entity.InquilinoEntity
import com.example.gestionalquileres.data.network.NetworkMonitor
import com.example.gestionalquileres.data.remote.Colecciones
import com.example.gestionalquileres.data.remote.FirestoreRemoteDataSource
import com.example.gestionalquileres.data.remote.InquilinoDto
import com.example.gestionalquileres.data.remote.safeApiCall
import com.example.gestionalquileres.data.sync.SyncManager
import com.example.gestionalquileres.domain.model.AppResult
import com.example.gestionalquileres.domain.model.CursorPagina
import com.example.gestionalquileres.domain.model.Inquilino
import com.example.gestionalquileres.domain.model.Pagina
import com.example.gestionalquileres.domain.repository.InquilinoRepository
import javax.inject.Inject

class InquilinoRepositoryImpl @Inject constructor(
    private val remote: FirestoreRemoteDataSource,
    private val inquilinoDao: InquilinoDao,
    private val networkMonitor: NetworkMonitor,
    private val syncManager: SyncManager
) : InquilinoRepository {

    override suspend fun registrar(inquilino: Inquilino): AppResult<Inquilino> {
        return safeApiCall {
            // El id se genera aquí (también offline) y es el definitivo en Firestore.
            val id = inquilino.idInquilino.ifBlank { remote.nuevoId(Colecciones.INQUILINOS) }
            val nuevo = inquilino.copy(idInquilino = id, active = true)

            if (networkMonitor.isCurrentlyOnline()) {
                val guardado = remote.guardarInquilino(nuevo.toDto()).toDomain(idFallback = id)
                inquilinoDao.upsert(guardado.toEntity(syncStatus = "SYNCED"))
                guardado
            } else {
                val entityOffline = nuevo.toEntity(syncStatus = "PENDING_CREATE")
                inquilinoDao.upsert(entityOffline)
                syncManager.encolarOperacion(
                    entityType = "INQUILINO",
                    operationType = "CREATE",
                    entityId = id,
                    payload = entityOffline
                )
                nuevo
            }
        }
    }

    override suspend fun obtenerTodos(): AppResult<List<Inquilino>> {
        return safeApiCall { inquilinoDao.obtenerActivos().map { it.toDomain() } }
    }

    override suspend fun obtenerPorDni(dni: String): AppResult<List<Inquilino>> {
        return safeApiCall {
            inquilinoDao.obtenerActivos().filter { it.dni == dni }.map { it.toDomain() }
        }
    }

    override suspend fun obtenerPorNombre(nombre: String): AppResult<List<Inquilino>> {
        return safeApiCall {
            inquilinoDao.obtenerActivos()
                .filter { it.nombre.contains(nombre, ignoreCase = true) }
                .map { it.toDomain() }
        }
    }

    override suspend fun actualizar(inquilino: Inquilino): AppResult<Inquilino> {
        if (inquilino.idInquilino.isBlank()) {
            return AppResult.Error(Exception("El ID del inquilino es obligatorio."))
        }

        return safeApiCall {
            if (networkMonitor.isCurrentlyOnline()) {
                val actualizado = remote.guardarInquilino(inquilino.toDto())
                    .toDomain(idFallback = inquilino.idInquilino)
                inquilinoDao.upsert(actualizado.toEntity(syncStatus = "SYNCED"))
                actualizado
            } else {
                val entityOffline = inquilino.toEntity(syncStatus = "PENDING_UPDATE")
                inquilinoDao.upsert(entityOffline)
                syncManager.encolarOperacion(
                    entityType = "INQUILINO",
                    operationType = "UPDATE",
                    entityId = inquilino.idInquilino,
                    payload = entityOffline
                )
                inquilino
            }
        }
    }

    override suspend fun darDeBaja(idInquilino: String): AppResult<Unit> {
        if (idInquilino.isBlank()) {
            return AppResult.Error(Exception("El ID del inquilino es obligatorio."))
        }

        return safeApiCall {
            val actual = inquilinoDao.obtenerActivos().firstOrNull { it.idInquilino == idInquilino }
            if (networkMonitor.isCurrentlyOnline()) {
                if (actual != null) {
                    // set completo: funciona aunque el documento aún no exista en Firestore.
                    remote.guardarInquilino(actual.toDomain().copy(active = false).toDto())
                    inquilinoDao.upsert(actual.copy(active = false, syncStatus = "SYNCED"))
                } else {
                    remote.darDeBajaInquilino(idInquilino)
                    inquilinoDao.eliminarPorId(idInquilino)
                }
            } else {
                val baseEntity = actual
                    ?: throw IllegalStateException("No se encontró el inquilino local para dar de baja offline.")
                val inactivoEntity = baseEntity.copy(active = false, syncStatus = "PENDING_UPDATE")
                inquilinoDao.upsert(inactivoEntity)
                syncManager.encolarOperacion(
                    entityType = "INQUILINO",
                    operationType = "UPDATE",
                    entityId = idInquilino,
                    payload = inactivoEntity
                )
            }
        }
    }

    private data class CursorInquilino(val nombre: String, val idInquilino: String) : CursorPagina

    override suspend fun obtenerPagina(
        limite: Int,
        despues: CursorPagina?
    ): AppResult<Pagina<Inquilino>> {
        return safeApiCall {
            val tamano = limite.coerceAtLeast(1)
            val cursor = despues as? CursorInquilino
            val filas = inquilinoDao
                .obtenerPagina(cursor?.nombre, cursor?.idInquilino, tamano + 1)
                .map { it.toDomain() }

            val hayMas = filas.size > tamano
            val items = if (hayMas) filas.take(tamano) else filas
            Pagina(
                items = items,
                siguiente = if (hayMas) CursorInquilino(
                    items.last().nombre,
                    items.last().idInquilino
                ) else null
            )
        }
    }

    override suspend fun buscarPorDniCualquiera(dni: String): AppResult<Inquilino?> {
        return safeApiCall {
            // 1) Local: un activo con ese DNI (incluye los creados offline aún sin subir). 0 lecturas.
            val local = inquilinoDao.buscarActivoPorDni(dni)?.toDomain()

            when {
                local != null -> local

                // 2) Servidor: solo los documentos con ese DNI, para detectar uno dado de baja.
                networkMonitor.isCurrentlyOnline() -> {
                    val coincidencias = remote.buscarInquilinosPorDni(dni).map { it.toDomain() }
                    coincidencias.firstOrNull { it.active } ?: coincidencias.firstOrNull()
                }

                else -> null
            }
        }
    }

    override suspend fun reactivarYActualizar(inquilino: Inquilino): AppResult<Inquilino> {
        return actualizar(inquilino.copy(active = true))
    }

    // ───────────── Mapeos ─────────────

    private fun Inquilino.toDto(): InquilinoDto = InquilinoDto(
        idInquilino = idInquilino,
        nombre = nombre,
        dni = dni,
        telefono = telefono,
        edad = edad,
        sexo = sexo,
        fotografia = fotografia,
        active = active,
        sueldo = sueldo
    )

    private fun InquilinoDto.toDomain(idFallback: String = ""): Inquilino = Inquilino(
        idInquilino = idInquilino?.takeIf { it.isNotBlank() } ?: idFallback,
        nombre = nombre,
        dni = dni,
        telefono = telefono,
        edad = edad,
        sexo = sexo,
        fotografia = fotografia,
        active = active,
        sueldo = sueldo
    )

    private fun InquilinoEntity.toDomain(): Inquilino = Inquilino(
        idInquilino = idInquilino,
        nombre = nombre,
        dni = dni,
        telefono = telefono,
        edad = edad,
        sexo = sexo,
        fotografia = fotografia,
        active = active,
        sueldo = sueldo
    )

    private fun Inquilino.toEntity(syncStatus: String): InquilinoEntity = InquilinoEntity(
        idInquilino = idInquilino,
        nombre = nombre,
        dni = dni,
        telefono = telefono,
        edad = edad,
        sexo = sexo,
        fotografia = fotografia ?: "",
        active = active,
        sueldo = sueldo,
        syncStatus = syncStatus
    )
}