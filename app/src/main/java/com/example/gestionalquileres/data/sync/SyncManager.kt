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
import android.util.Log
import com.example.gestionalquileres.data.remote.Colecciones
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
    private val cursores: SyncCursorStore,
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

    /**
     * Envía la cola pendiente en orden y luego concilia Room con Firestore.
     * [completa] = true baja las colecciones enteras; false solo los documentos modificados desde el último cursor.
     */
    suspend fun sincronizarTodo(claveUsuario: String, completa: Boolean = false): Result<Unit> = mutex.withLock {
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

            conciliarInmuebles(claveUsuario, completa)
            conciliarInquilinos(claveUsuario, completa)
            conciliarRecibos(claveUsuario, completa)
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

    private suspend fun conciliarInmuebles(uid: String, completa: Boolean) {
        val cursor = cursores.cursorParaSincronizar(uid, Colecciones.INMUEBLES, completa) { inmuebleDao.contar() }

        if (cursor == null) {
            // Descarga completa: reemplaza lo sincronizado y elimina lo que ya no existe.
            val remotos = remote.obtenerInmuebles().filter { !it.id.isNullOrBlank() }
            val activos = remotos.filter { it.active }
            inmuebleDao.upsertAll(activos.map { it.toEntity(it.id!!, "SYNCED") })
            if (activos.isNotEmpty()) {
                val vigentes = activos.map { it.id!! }.toSet()
                (inmuebleDao.idsSincronizados().toSet() - vigentes).chunked(LOTE_IDS)
                    .forEach { inmuebleDao.eliminarSincronizadosPorIds(it) }
            }
            cursores.guardarCursor(uid, Colecciones.INMUEBLES, cursorTrasCompleta(remotos.map { it.updatedAt?.time }))
            Log.d(TAG, "inmuebles: descarga completa (${remotos.size} docs)")
        } else {
            // Incremental: solo lo modificado. Las bajas (active=false) llegan como cambios.
            val cambios = remote.obtenerInmueblesModificados(cursores.inicioDeConsulta(cursor))
                .filter { !it.id.isNullOrBlank() }
            val (activos, inactivos) = cambios.partition { it.active }
            inmuebleDao.upsertAll(activos.map { it.toEntity(it.id!!, "SYNCED") })
            inactivos.map { it.id!! }.chunked(LOTE_IDS).forEach { inmuebleDao.eliminarSincronizadosPorIds(it) }
            cursores.guardarCursor(uid, Colecciones.INMUEBLES, cursorTrasIncremental(cursor, cambios.map { it.updatedAt?.time }))
            Log.d(TAG, "inmuebles: ${cambios.size} cambios (incremental)")
        }
    }

    private suspend fun conciliarInquilinos(uid: String, completa: Boolean) {
        val cursor = cursores.cursorParaSincronizar(uid, Colecciones.INQUILINOS, completa) { inquilinoDao.contar() }

        if (cursor == null) {
            val remotos = remote.obtenerInquilinos().filter { !it.idInquilino.isNullOrBlank() }
            val activos = remotos.filter { it.active }
            inquilinoDao.upsertAll(activos.map { it.toEntitySincronizado() })
            if (activos.isNotEmpty()) {
                val vigentes = activos.map { it.idInquilino!! }.toSet()
                (inquilinoDao.idsSincronizados().toSet() - vigentes).chunked(LOTE_IDS)
                    .forEach { inquilinoDao.eliminarSincronizadosPorIds(it) }
            }
            cursores.guardarCursor(uid, Colecciones.INQUILINOS, cursorTrasCompleta(remotos.map { it.updatedAt?.time }))
            Log.d(TAG, "inquilinos: descarga completa (${remotos.size} docs)")
        } else {
            val cambios = remote.obtenerInquilinosModificados(cursores.inicioDeConsulta(cursor))
                .filter { !it.idInquilino.isNullOrBlank() }
            val (activos, inactivos) = cambios.partition { it.active }
            inquilinoDao.upsertAll(activos.map { it.toEntitySincronizado() })
            inactivos.map { it.idInquilino!! }.chunked(LOTE_IDS).forEach { inquilinoDao.eliminarSincronizadosPorIds(it) }
            cursores.guardarCursor(uid, Colecciones.INQUILINOS, cursorTrasIncremental(cursor, cambios.map { it.updatedAt?.time }))
            Log.d(TAG, "inquilinos: ${cambios.size} cambios (incremental)")
        }
    }

    private suspend fun conciliarRecibos(uid: String, completa: Boolean) {
        val cursor = cursores.cursorParaSincronizar(uid, Colecciones.RECIBOS, completa) { reciboDao.contar() }

        if (cursor == null) {
            val remotos = remote.obtenerRecibos().filter { !it.idRecibo.isNullOrBlank() }
            reciboDao.upsertAll(remotos.map { it.toEntitySincronizado() })
            if (remotos.isNotEmpty()) {
                val vigentes = remotos.map { it.idRecibo!! }.toSet()
                (reciboDao.idsSincronizados().toSet() - vigentes).chunked(LOTE_IDS)
                    .forEach { reciboDao.eliminarSincronizadosPorIds(it) }
            }
            cursores.guardarCursor(uid, Colecciones.RECIBOS, cursorTrasCompleta(remotos.map { it.updatedAt?.time }))
            Log.d(TAG, "recibos: descarga completa (${remotos.size} docs)")
        } else {
            val cambios = remote.obtenerRecibosModificados(cursores.inicioDeConsulta(cursor))
                .filter { !it.idRecibo.isNullOrBlank() }
            reciboDao.upsertAll(cambios.map { it.toEntitySincronizado() })
            cursores.guardarCursor(uid, Colecciones.RECIBOS, cursorTrasIncremental(cursor, cambios.map { it.updatedAt?.time }))
            Log.d(TAG, "recibos: ${cambios.size} cambios (incremental)")
        }
    }

    /** Tras una descarga completa: la mayor updatedAt vista (0 si ningún documento la tiene aún). */
    private fun cursorTrasCompleta(tiempos: List<Long?>): Long = tiempos.filterNotNull().maxOrNull() ?: 0L

    /** Tras una incremental: el cursor nunca retrocede. */
    private fun cursorTrasIncremental(anterior: Long, tiempos: List<Long?>): Long =
        maxOf(anterior, tiempos.filterNotNull().maxOrNull() ?: anterior)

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

    private fun InquilinoDto.toEntitySincronizado() = InquilinoEntity(
        idInquilino = idInquilino!!,
        nombre = nombre,
        dni = dni,
        telefono = telefono,
        edad = edad,
        sexo = sexo,
        fotografia = fotografia ?: "",
        active = active,
        sueldo = sueldo,
        syncStatus = "SYNCED"
    )

    private fun ReciboDto.toEntitySincronizado() = ReciboEntity(
        idRecibo = idRecibo!!,
        nombreInquilino = nombreInquilino,
        dniInquilino = dniInquilino,
        direccionInmueble = direccionInmueble,
        distritoInmueble = distritoInmueble,
        nombreUnidad = nombreUnidad,
        numeroUnico = numeroUnico ?: "",
        idContrato = idContrato ?: "",
        fechaEmision = fechaEmision,
        rentaBase = rentaBase,
        montoIgv = montoIgv,
        agua = agua,
        luz = luz,
        mantenimiento = mantenimiento,
        montoTotal = montoTotal,
        estadoPago = estadoPago,
        syncStatus = "SYNCED"
    )

    private companion object {
        const val TAG = "Sync"
        const val LOTE_IDS = 500 // por debajo del límite de variables de SQLite
    }
}