package com.example.gestionalquileres.data.repository

import com.example.gestionalquileres.data.local.dao.ReciboDao
import com.example.gestionalquileres.data.local.entity.ReciboEntity
import com.example.gestionalquileres.data.network.NetworkMonitor
import com.example.gestionalquileres.data.remote.ReciboDto
import com.example.gestionalquileres.data.remote.safeApiCall
import com.example.gestionalquileres.data.sync.SyncManager
import com.example.gestionalquileres.domain.model.AppResult
import com.example.gestionalquileres.domain.model.CursorPagina
import com.example.gestionalquileres.domain.model.EstadoPago
import com.example.gestionalquileres.domain.model.FiltroRecibos
import com.example.gestionalquileres.domain.model.Pagina
import com.example.gestionalquileres.domain.model.Recibo
import com.example.gestionalquileres.domain.repository.ReciboRepository
import com.example.gestionalquileres.notificaciones.IdsNotificacion
import com.example.gestionalquileres.notificaciones.NotificacionHelper
import com.example.gestionalquileres.data.remote.Colecciones
import com.example.gestionalquileres.data.remote.FirestoreRemoteDataSource
import java.time.YearMonth
import javax.inject.Inject

class ReciboRepositoryImpl @Inject constructor(
    private val remote: FirestoreRemoteDataSource,
    private val reciboDao: ReciboDao,
    private val networkMonitor: NetworkMonitor,
    private val syncManager: SyncManager,
    private val notificacionHelper: NotificacionHelper
) : ReciboRepository {

    /** Última fila vista: número del recibo (REC-00012 → 12) + id como desempate. */
    private data class CursorRecibo(val numero: Int, val idRecibo: String) : CursorPagina

    private fun Recibo.numeroOrden(): Int = numeroUnico.removePrefix("REC-").toIntOrNull() ?: 0

    override suspend fun generarYGuardarRecibo(reciboParcial: Recibo): AppResult<Recibo> {
        return safeApiCall {
            val idGenerado = reciboParcial.idRecibo.ifBlank { remote.nuevoId(Colecciones.RECIBOS) }

            if (networkMonitor.isCurrentlyOnline()) {
                // Si numeroUnico viene vacío, el data source lo asigna en una transacción atómica.
                val dtoAEnviar = ReciboDto(
                    idRecibo = idGenerado,
                    nombreInquilino = reciboParcial.nombreInquilino,
                    dniInquilino = reciboParcial.dniInquilino,
                    direccionInmueble = reciboParcial.direccionInmueble,
                    distritoInmueble = reciboParcial.distritoInmueble,
                    nombreUnidad = reciboParcial.nombreUnidad,
                    numeroUnico = reciboParcial.numeroUnico.ifBlank { null },
                    idContrato = reciboParcial.idContrato.ifBlank { null },
                    fechaEmision = reciboParcial.fechaEmision,
                    rentaBase = reciboParcial.rentaBase,
                    montoIgv = reciboParcial.montoIgv,
                    agua = reciboParcial.agua,
                    luz = reciboParcial.luz,
                    mantenimiento = reciboParcial.mantenimiento,
                    montoTotal = reciboParcial.montoTotal,
                    estadoPago = reciboParcial.estadoPago
                )

                val dtoCreado = remote.guardarReciboConNumero(dtoAEnviar)
                val dominioCreado = dtoCreado.aDomain().copy(idRecibo = idGenerado)
                reciboDao.upsert(dominioCreado.toEntity(syncStatus = "SYNCED"))
                dominioCreado
            } else {
                val numeroGenerado = reciboParcial.numeroUnico.ifBlank {
                    val siguiente = maxOf(reciboDao.contar(), reciboDao.maxNumeroRecibo()) + 1
                    "REC-${siguiente.toString().padStart(5, '0')}"
                }

                val reciboOffline = reciboParcial.copy(
                    idRecibo = idGenerado,
                    numeroUnico = numeroGenerado
                )
                val entityOffline = reciboOffline.toEntity(syncStatus = "PENDING_CREATE")
                reciboDao.upsert(entityOffline)
                syncManager.encolarOperacion(
                    entityType = "RECIBO",
                    operationType = "CREATE",
                    entityId = idGenerado,
                    payload = entityOffline
                )
                reciboOffline
            }
        }
    }

    override suspend fun obtenerParaAlertas(mes: YearMonth): AppResult<List<Recibo>> {
        return safeApiCall {
            reciboDao.obtenerParaAlertas(mes.toString()).map { it.toDomain() }
        }
    }

    override suspend fun obtenerRecientes(limite: Int): AppResult<List<Recibo>> {
        return safeApiCall {
            reciboDao.obtenerRecientes(limite).map { it.toDomain() }
        }
    }

    override suspend fun obtenerPagina(
        filtro: FiltroRecibos,
        limite: Int,
        despues: CursorPagina?
    ): AppResult<Pagina<Recibo>> {
        return safeApiCall {
            val tamano = limite.coerceAtLeast(1)
            val numeroBuscado = filtro.numero?.trim()?.takeIf { it.isNotEmpty() }

            if (numeroBuscado != null) {
                // Búsqueda por número exacto: ignora los demás filtros, sin siguiente página.
                Pagina(
                    items = reciboDao.buscarPorNumero(numeroBuscado, tamano).map { it.toDomain() },
                    siguiente = null
                )
            } else {
                val cursor = despues as? CursorRecibo
                val filas = reciboDao.obtenerPagina(
                    idContrato = filtro.idContrato?.takeIf { it.isNotBlank() },
                    estado = when (filtro.estado) {
                        EstadoPago.PAGADO -> 1
                        EstadoPago.PENDIENTE -> 0
                        null -> null
                    },
                    desde = filtro.desde?.trim()?.takeIf { it.isNotEmpty() },
                    hasta = filtro.hasta?.trim()?.takeIf { it.isNotEmpty() },
                    ultimoNumero = cursor?.numero,
                    ultimoId = cursor?.idRecibo,
                    limite = tamano + 1 // una fila de más: si llega, existe otra página
                ).map { it.toDomain() }

                val hayMas = filas.size > tamano
                val items = if (hayMas) filas.take(tamano) else filas
                Pagina(
                    items = items,
                    siguiente = if (hayMas) CursorRecibo(items.last().numeroOrden(), items.last().idRecibo) else null
                )
            }
        }
    }

    override suspend fun actualizarEstadoPago(
        idRecibo: String,
        nuevoEstado: String
    ): AppResult<Unit> {
        val esValido = nuevoEstado.equals(EstadoPago.PENDIENTE.valor, ignoreCase = true) ||
                nuevoEstado.equals(EstadoPago.PAGADO.valor, ignoreCase = true) ||
                nuevoEstado.equals("COBRADO", ignoreCase = true) // Valida estados permitidos incluyendo alias ("COBRADO").

        if (!esValido) {
            return AppResult.Error(IllegalArgumentException("El estado del recibo no es válido."))
        }

        if (idRecibo.isBlank()) {
            return AppResult.Error(Exception("El ID del recibo es obligatorio."))
        }

        return safeApiCall {
            if (networkMonitor.isCurrentlyOnline()) {
                remote.actualizarEstadoPago(idRecibo, nuevoEstado)
                val actual = reciboDao.obtenerPorId(idRecibo)
                if (actual != null) {
                    reciboDao.upsert(actual.copy(estadoPago = nuevoEstado, syncStatus = "SYNCED")) // Sincroniza el nuevo estado en Room como "SYNCED".
                }
            } else {
                val actual = reciboDao.obtenerPorId(idRecibo)
                    ?: throw IllegalStateException("No se encontró el recibo local para actualizar offline.") // Evita encolar un update huérfano si el registro no existe en Room.
                val actualizadoEntity = actual.copy(
                    estadoPago = nuevoEstado,
                    syncStatus = "PENDING_UPDATE" // Marca la actualización como pendiente para sincronizar cuando haya conexión.
                )
                reciboDao.upsert(actualizadoEntity)
                syncManager.encolarOperacion( // Encola la operación UPDATE en SyncManager para su envío posterior.
                    entityType = "RECIBO",
                    operationType = "UPDATE",
                    entityId = idRecibo,
                    payload = actualizadoEntity
                )
            }

            // Si el recibo quedó pagado, ya no hace falta su aviso en la barra de notificaciones.
            if (EstadoPago.desde(nuevoEstado) == EstadoPago.PAGADO) {
                notificacionHelper.cancelar(IdsNotificacion.deRecibo(idRecibo))
            }
        }
    }

    // Mapea el DTO de red al modelo de dominio normalizando campos anulables a valores por defecto seguros.
    private fun ReciboDto.aDomain(): Recibo {
        return Recibo(
            idRecibo = idRecibo ?: "",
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
            estadoPago = estadoPago
        )
    }

    // Convierte la entidad persistida en Room hacia el modelo de dominio usado por ViewModel y UI.
    private fun ReciboEntity.toDomain(): Recibo {
        return Recibo(
            idRecibo = idRecibo,
            nombreInquilino = nombreInquilino,
            dniInquilino = dniInquilino,
            direccionInmueble = direccionInmueble,
            distritoInmueble = distritoInmueble,
            nombreUnidad = nombreUnidad,
            numeroUnico = numeroUnico,
            idContrato = idContrato,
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

    // Transforma el modelo de dominio a entidad de Room adjuntando el estado de sincronización ("SYNCED", "PENDING_CREATE", "PENDING_UPDATE").
    private fun Recibo.toEntity(syncStatus: String): ReciboEntity {
        return ReciboEntity(
            idRecibo = idRecibo,
            nombreInquilino = nombreInquilino,
            dniInquilino = dniInquilino,
            direccionInmueble = direccionInmueble,
            distritoInmueble = distritoInmueble,
            nombreUnidad = nombreUnidad,
            numeroUnico = numeroUnico,
            idContrato = idContrato,
            fechaEmision = fechaEmision,
            rentaBase = rentaBase,
            montoIgv = montoIgv,
            agua = agua,
            luz = luz,
            mantenimiento = mantenimiento,
            montoTotal = montoTotal,
            estadoPago = estadoPago,
            syncStatus = syncStatus
        )
    }
}