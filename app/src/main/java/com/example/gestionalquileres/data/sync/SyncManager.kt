package com.example.gestionalquileres.data.sync

import com.example.gestionalquileres.data.local.dao.InmuebleDao
import com.example.gestionalquileres.data.local.dao.InquilinoDao
import com.example.gestionalquileres.data.local.dao.PendingOperationDao
import com.example.gestionalquileres.data.local.dao.ReciboDao
import com.example.gestionalquileres.data.local.entity.InmuebleEntity
import com.example.gestionalquileres.data.local.entity.InquilinoEntity
import com.example.gestionalquileres.data.local.entity.PendingOperationEntity
import com.example.gestionalquileres.data.local.entity.ReciboEntity
import com.example.gestionalquileres.data.network.NetworkMonitor
import com.example.gestionalquileres.data.remote.FirestoreRemoteDataSource
import com.example.gestionalquileres.data.remote.InmuebleDto
import com.example.gestionalquileres.data.remote.InquilinoDto
import com.example.gestionalquileres.data.remote.ReciboDto
import com.google.gson.Gson
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncManager @Inject constructor(
    private val pendingOperationDao: PendingOperationDao,
    private val inmuebleDao: InmuebleDao,
    private val inquilinoDao: InquilinoDao,
    private val reciboDao: ReciboDao,
    private val remote: FirestoreRemoteDataSource,
    private val networkMonitor: NetworkMonitor,
    private val gson: Gson
) {
    // Evita que dos sincronizaciones corran a la vez y dupliquen trabajo.
    private val mutex = Mutex()

    /** Guarda una operación pendiente (se enviará a Firestore cuando haya internet). */
    suspend fun encolarOperacion(
        entityType: String,
        operationType: String,
        entityId: String,
        payload: Any
    ) {
        pendingOperationDao.encolar(
            PendingOperationEntity(
                entityType = entityType,
                operationType = operationType,
                entityId = entityId,
                payloadJson = gson.toJson(payload)
            )
        )
    }

    /** Envía la cola pendiente en orden y luego concilia Room con lo que hay en Firestore. */
    suspend fun sincronizarTodo(): Result<Unit> = mutex.withLock {
        if (!networkMonitor.isCurrentlyOnline()) {
            return Result.failure(IllegalStateException("Sin conexión a internet"))
        }

        return runCatching {
            val pendientes = pendingOperationDao.obtenerPendientesOrdenados()

            for (op in pendientes) {
                when (op.entityType) {
                    "INMUEBLE" -> procesarInmueble(op)
                    "INQUILINO" -> procesarInquilino(op)
                    "RECIBO" -> procesarRecibo(op)
                }
                pendingOperationDao.eliminar(op)
            }

            conciliarInmuebles()
            conciliarInquilinos()
            conciliarRecibos()
        }
    }

    // ───────────── Procesamiento de la cola ─────────────

    private suspend fun procesarInmueble(op: PendingOperationEntity) {
        val dto = gson.fromJson(op.payloadJson, InmuebleDto::class.java)
        val id = dto.id?.takeIf { it.isNotBlank() } ?: op.entityId

        when (op.operationType) {
            "CREATE" -> {
                // Inmueble + unidades en lote atómico; el id ya es el definitivo.
                val creado = remote.guardarInmuebleConUnidades(dto.copy(id = id))
                inmuebleDao.upsert(creado.toEntity(id, "SYNCED"))
            }
            "UPDATE" -> {
                val actualizado = remote.guardarInmueble(dto.copy(id = id))
                inmuebleDao.upsert(actualizado.toEntity(id, "SYNCED"))
            }
        }
    }

    private suspend fun procesarInquilino(op: PendingOperationEntity) {
        val entity = gson.fromJson(op.payloadJson, InquilinoEntity::class.java)
        val id = entity.idInquilino.ifBlank { op.entityId }

        when (op.operationType) {
            "CREATE", "UPDATE" -> {
                // set completo: crea o actualiza sin duplicar.
                remote.guardarInquilino(entity.toDto(id))
                inquilinoDao.upsert(entity.copy(idInquilino = id, syncStatus = "SYNCED"))
            }
        }
    }

    private suspend fun procesarRecibo(op: PendingOperationEntity) {
        val entity = gson.fromJson(op.payloadJson, ReciboEntity::class.java)
        val id = entity.idRecibo.ifBlank { op.entityId }

        when (op.operationType) {
            "CREATE" -> {
                // Conserva el número provisional que el usuario ya vio y ajusta el contador.
                val creado = remote.guardarReciboConNumero(entity.toDto(id))
                reciboDao.upsert(
                    entity.copy(
                        idRecibo = id,
                        numeroUnico = creado.numeroUnico?.takeIf { it.isNotBlank() } ?: entity.numeroUnico,
                        syncStatus = "SYNCED"
                    )
                )
            }
            "UPDATE" -> {
                remote.actualizarEstadoPago(id, entity.estadoPago)
                reciboDao.upsert(entity.copy(idRecibo = id, syncStatus = "SYNCED"))
            }
        }
    }

    // ───────────── Conciliación (Firestore → Room) ─────────────

    private suspend fun conciliarInmuebles() {
        val entidades = remote.obtenerInmuebles()
            .filter { it.active && !it.id.isNullOrBlank() }
            .map { it.toEntity(it.id!!, "SYNCED") }
        inmuebleDao.upsertAll(entidades)
        val ids = entidades.map { it.id }
        if (ids.isNotEmpty()) {
            inmuebleDao.eliminarObsoletosSincronizados(ids)
        }
    }

    private suspend fun conciliarInquilinos() {
        val entidades = remote.obtenerInquilinos()
            .filter { it.active && !it.idInquilino.isNullOrBlank() }
            .map { dto ->
                InquilinoEntity(
                    idInquilino = dto.idInquilino!!,
                    nombre = dto.nombre,
                    dni = dto.dni,
                    telefono = dto.telefono,
                    edad = dto.edad,
                    sexo = dto.sexo,
                    fotografia = dto.fotografia ?: "",
                    active = dto.active,
                    sueldo = dto.sueldo,
                    syncStatus = "SYNCED"
                )
            }
        inquilinoDao.upsertAll(entidades)
        val ids = entidades.map { it.idInquilino }
        if (ids.isNotEmpty()) {
            inquilinoDao.eliminarObsoletosSincronizados(ids)
        }
    }

    private suspend fun conciliarRecibos() {
        val entidades = remote.obtenerRecibos()
            .filter { !it.idRecibo.isNullOrBlank() }
            .map { dto ->
                ReciboEntity(
                    idRecibo = dto.idRecibo!!,
                    nombreInquilino = dto.nombreInquilino,
                    dniInquilino = dto.dniInquilino,
                    direccionInmueble = dto.direccionInmueble,
                    distritoInmueble = dto.distritoInmueble,
                    nombreUnidad = dto.nombreUnidad,
                    numeroUnico = dto.numeroUnico ?: "",
                    idContrato = dto.idContrato ?: "",
                    fechaEmision = dto.fechaEmision,
                    rentaBase = dto.rentaBase,
                    montoIgv = dto.montoIgv,
                    agua = dto.agua,
                    luz = dto.luz,
                    mantenimiento = dto.mantenimiento,
                    montoTotal = dto.montoTotal,
                    estadoPago = dto.estadoPago,
                    syncStatus = "SYNCED"
                )
            }
        reciboDao.upsertAll(entidades)
        val ids = entidades.map { it.idRecibo }
        if (ids.isNotEmpty()) {
            reciboDao.eliminarObsoletosSincronizados(ids)
        }
    }

    // ───────────── Mapeos ─────────────

    private fun InmuebleDto.toEntity(idFinal: String, status: String) = InmuebleEntity(
        id = idFinal,
        distrito = distrito,
        direccion = direccion,
        numeroDireccion = numeroDireccion,
        codigoPostal = codigoPostal,
        numeroPisos = numeroPisos,
        unidadesPorPiso = unidadesPorPiso,
        fotografia = fotografia,
        active = active,
        syncStatus = status
    )

    private fun InquilinoEntity.toDto(idFinal: String) = InquilinoDto(
        idInquilino = idFinal,
        nombre = nombre,
        dni = dni,
        telefono = telefono,
        edad = edad,
        sexo = sexo,
        fotografia = fotografia,
        active = active,
        sueldo = sueldo
    )

    private fun ReciboEntity.toDto(idFinal: String) = ReciboDto(
        idRecibo = idFinal,
        nombreInquilino = nombreInquilino,
        dniInquilino = dniInquilino,
        direccionInmueble = direccionInmueble,
        distritoInmueble = distritoInmueble,
        nombreUnidad = nombreUnidad,
        numeroUnico = numeroUnico,
        idContrato = idContrato.ifBlank { null },
        fechaEmision = fechaEmision,
        rentaBase = rentaBase,
        montoIgv = montoIgv,
        agua = agua,
        luz = luz,
        mantenimiento = mantenimiento,
        montoTotal = montoTotal,
        estadoPago = estadoPago
    )
}