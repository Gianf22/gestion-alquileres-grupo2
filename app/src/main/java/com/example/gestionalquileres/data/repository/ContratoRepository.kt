package com.example.gestionalquileres.data.repository

import android.content.Context
import com.example.gestionalquileres.data.local.dao.ContratoDao
import com.example.gestionalquileres.data.local.entity.ContratoEntity
import com.example.gestionalquileres.data.network.NetworkMonitor
import com.example.gestionalquileres.data.remote.ContratoDto
import com.example.gestionalquileres.data.remote.FirestoreRemoteDataSource
import com.example.gestionalquileres.data.remote.safeApiCall
import com.example.gestionalquileres.domain.model.AppResult
import com.example.gestionalquileres.domain.model.Contrato
import com.example.gestionalquileres.domain.model.CursorPagina
import com.example.gestionalquileres.domain.model.Pagina
import com.example.gestionalquileres.domain.repository.ContratoRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import com.example.gestionalquileres.data.remote.Colecciones
import com.example.gestionalquileres.data.sync.SyncCursorStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Los contratos se leen SIEMPRE de Room. Solo se escriben tras una operación online
 * (crear / finalizar) o cuando SincronizadorDatos reemplaza la tabla desde Firestore.
 */
@Singleton
class ContratoRepositoryImpl @Inject constructor(
    private val remote: FirestoreRemoteDataSource,
    private val contratoDao: ContratoDao,
    private val networkMonitor: NetworkMonitor,
    private val cursores: SyncCursorStore,
    @ApplicationContext private val context: Context
) : ContratoRepository {

    private val descargaMutex = Mutex()
    @Volatile private var descargaInicialHecha = false

    private data class CursorContratoId(val ultimoId: String) : CursorPagina

    // ───────────────────────── Sincronización ─────────────────────────

    /** Descarga los contratos y reemplaza la tabla local en una transacción. Solo lo llama SincronizadorDatos. */
    suspend fun refrescarDesdeRemoto() {
        val remotos = remote.obtenerContratos().map { it.aDomain().toEntity() }
        contratoDao.reemplazarTodos(remotos)
        descargaInicialHecha = true
        limpiarCacheAntigua()
    }

    /** Sincronización de contratos: completa (reemplaza la tabla) o solo los cambios desde el último cursor. */
    suspend fun sincronizarDesdeRemoto(claveUsuario: String, completa: Boolean) {
        val cursor = cursores.cursorParaSincronizar(claveUsuario, Colecciones.CONTRATOS, completa) {
            contratoDao.contar()
        }

        if (cursor == null) {
            val remotos = remote.obtenerContratos()
            contratoDao.reemplazarTodos(remotos.map { it.aDomain().toEntity() })
            cursores.guardarCursor(
                claveUsuario, Colecciones.CONTRATOS,
                remotos.mapNotNull { it.updatedAt?.time }.maxOrNull() ?: 0L
            )
        } else {
            val cambios = remote.obtenerContratosModificados(cursores.inicioDeConsulta(cursor))
            contratoDao.insertarTodos(cambios.map { it.aDomain().toEntity() }) // incluye los finalizados
            cursores.guardarCursor(
                claveUsuario, Colecciones.CONTRATOS,
                maxOf(cursor, cambios.mapNotNull { it.updatedAt?.time }.maxOrNull() ?: cursor)
            )
        }
        descargaInicialHecha = true
        limpiarCacheAntigua()
    }

    /**
     * Primera vez (p. ej. justo tras la migración, con la tabla vacía): descarga una sola vez
     * si hay internet. Después las lecturas nunca van a la red.
     */
    private suspend fun asegurarDatosIniciales() {
        if (descargaInicialHecha) return
        descargaMutex.withLock {
            if (descargaInicialHecha) return
            if (contratoDao.contar() > 0) {
                descargaInicialHecha = true
                return
            }
            if (networkMonitor.isCurrentlyOnline()) refrescarDesdeRemoto() // marca descargaInicialHecha
        }
    }

    /** Vacía la antigua caché JSON de SharedPreferences (ya no se usa). */
    private fun limpiarCacheAntigua() {
        runCatching {
            context.getSharedPreferences("contratos_cache_prefs", Context.MODE_PRIVATE)
                .edit().clear().apply()
        }
    }

    /** Al cerrar sesión: la próxima sesión debe volver a comprobar si hay datos iniciales. */
    fun reiniciarEstadoDeDescarga() {
        descargaInicialHecha = false
    }

    // ───────────────────────── Escrituras (solo online) ─────────────────────────

    override suspend fun registrarContrato(contrato: Contrato): AppResult<Contrato> {
        return safeApiCall {
            val dtoAEnviar = ContratoDto(
                id = null, // El id se genera en el data source
                inmuebleId = contrato.inmuebleId,
                direccionInmueble = contrato.direccionInmueble,
                distritoInmueble = contrato.distritoInmueble,
                unidadId = contrato.unidadId,
                nombreUnidad = contrato.nombreUnidad,
                inquilinoId = contrato.inquilinoId,
                nombreInquilino = contrato.nombreInquilino,
                dniInquilino = contrato.dniInquilino,
                precioRentaAcordado = contrato.precioRentaAcordado,
                ingresoMensualInquilino = contrato.ingresoMensualInquilino,
                fechaInicio = contrato.fechaInicio,
                fechaFin = contrato.fechaFin,
                active = true
            )

            // Crea el contrato y marca la unidad como ocupada en una sola operación atómica.
            val dtoCreado = remote.registrarContratoYOcupar(dtoAEnviar)

            val creado = dtoCreado.aDomain()
            contratoDao.registrarActivo(creado.toEntity()) // una fila, no se reescribe todo
            creado
        }
    }

    override suspend fun finalizarContrato(
        idContrato: String,
        inmuebleId: String,
        unidadId: String
    ): AppResult<Unit> {
        if (idContrato.isBlank()) {
            return AppResult.Error(Exception("El ID del contrato es obligatorio."))
        }

        return safeApiCall {
            // Finaliza el contrato y libera la unidad en una sola operación atómica.
            remote.finalizarContratoYLiberar(
                idContrato = idContrato,
                inmuebleId = inmuebleId,
                unidadId = unidadId
            )
            contratoDao.marcarFinalizado(idContrato)
        }
    }

    // ───────────────────────── Lecturas (solo Room) ─────────────────────────

    override suspend fun obtenerContratosActivos(): AppResult<List<Contrato>> {
        return safeApiCall {
            asegurarDatosIniciales()
            contratoDao.obtenerActivos().map { it.toDomain() }
        }
    }

    override suspend fun obtenerContratosActivosPagina(
        limite: Int,
        despues: CursorPagina?
    ): AppResult<Pagina<Contrato>> {
        return safeApiCall {
            asegurarDatosIniciales()

            val tamano = limite.coerceAtLeast(1)
            val cursorId = (despues as? CursorContratoId)?.ultimoId
            val filas = contratoDao.obtenerPaginaActivos(cursorId, tamano + 1).map { it.toDomain() }

            val hayMas = filas.size > tamano
            val items = if (hayMas) filas.take(tamano) else filas
            Pagina(
                items = items,
                siguiente = if (hayMas) CursorContratoId(items.last().idContrato) else null
            )
        }
    }

    override suspend fun obtenerContratoActivoPorInquilino(inquilinoId: String): AppResult<Contrato?> {
        return safeApiCall {
            asegurarDatosIniciales()
            contratoDao.buscarActivoPorInquilino(inquilinoId)?.toDomain()
        }
    }

    suspend fun obtenerHistorialCompleto(): AppResult<List<Contrato>> {
        return safeApiCall {
            asegurarDatosIniciales()
            contratoDao.obtenerTodos().map { it.toDomain() }
        }
    }

    override suspend fun reconstruirOcupacion(): AppResult<Int> {
        return safeApiCall { 0 }
    }

    // ───────────────────────── Mapeos ─────────────────────────

    private fun ContratoDto.aDomain(): Contrato = Contrato(
        idContrato = id ?: "",
        inmuebleId = inmuebleId,
        direccionInmueble = direccionInmueble,
        distritoInmueble = distritoInmueble,
        unidadId = unidadId,
        nombreUnidad = nombreUnidad,
        inquilinoId = inquilinoId,
        nombreInquilino = nombreInquilino,
        dniInquilino = dniInquilino,
        precioRentaAcordado = precioRentaAcordado,
        ingresoMensualInquilino = ingresoMensualInquilino,
        fechaInicio = fechaInicio,
        fechaFin = fechaFin,
        active = active
    )

    private fun Contrato.toEntity() = ContratoEntity(
        idContrato = idContrato,
        inmuebleId = inmuebleId,
        direccionInmueble = direccionInmueble,
        distritoInmueble = distritoInmueble,
        unidadId = unidadId,
        nombreUnidad = nombreUnidad,
        inquilinoId = inquilinoId,
        nombreInquilino = nombreInquilino,
        dniInquilino = dniInquilino,
        precioRentaAcordado = precioRentaAcordado,
        ingresoMensualInquilino = ingresoMensualInquilino,
        fechaInicio = fechaInicio,
        fechaFin = fechaFin,
        active = active
    )

    private fun ContratoEntity.toDomain() = Contrato(
        idContrato = idContrato,
        inmuebleId = inmuebleId,
        direccionInmueble = direccionInmueble,
        distritoInmueble = distritoInmueble,
        unidadId = unidadId,
        nombreUnidad = nombreUnidad,
        inquilinoId = inquilinoId,
        nombreInquilino = nombreInquilino,
        dniInquilino = dniInquilino,
        precioRentaAcordado = precioRentaAcordado,
        ingresoMensualInquilino = ingresoMensualInquilino,
        fechaInicio = fechaInicio,
        fechaFin = fechaFin,
        active = active
    )
}