package com.example.gestionalquileres.data.sync

import android.os.SystemClock
import com.example.gestionalquileres.data.auth.AuthRepository
import com.example.gestionalquileres.data.network.NetworkMonitor
import com.example.gestionalquileres.data.repository.ContratoRepositoryImpl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import com.example.gestionalquileres.data.local.GestionAlquileresDatabase
import com.example.gestionalquileres.data.local.dao.PendingOperationDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Único punto que baja datos de Firestore a Room.
 * Normalmente solo baja lo modificado (incremental); una vez por semana, la primera vez
 * o a petición hace una descarga completa.
 */
@Singleton
class SincronizadorDatos @Inject constructor(
    private val syncManager: SyncManager,
    private val contratoRepository: ContratoRepositoryImpl,
    private val authRepository: AuthRepository,
    private val networkMonitor: NetworkMonitor,
    private val cursores: SyncCursorStore,
    private val db: GestionAlquileresDatabase,
    private val pendingOperationDao: PendingOperationDao
) {
    private val mutex = Mutex()
    private var ultimoExito = 0L

    private val _sincronizando = MutableStateFlow(false)
    val sincronizando: StateFlow<Boolean> = _sincronizando.asStateFlow()

    /** Sube cada vez que una sincronización termina bien: las pantallas lo observan para releer Room. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    /**
     * [forzar] = true para acciones del usuario o del Worker; false para disparos
     * automáticos (se omiten si hubo una sincronización hace menos de 2 minutos).
     * [completa] = true obliga a descargar todo (p. ej. tras borrar documentos a mano en la consola).
     */
    suspend fun sincronizar(forzar: Boolean = false, completa: Boolean = false): Result<Unit> = mutex.withLock {
        val uid = authRepository.getCurrentUserId()
            ?: return@withLock Result.failure(IllegalStateException("No hay sesión iniciada."))
        if (!networkMonitor.isCurrentlyOnline()) {
            return@withLock Result.failure(IllegalStateException("Sin conexión a internet."))
        }
        val ahora = SystemClock.elapsedRealtime()
        if (!forzar && !completa && ultimoExito != 0L && ahora - ultimoExito < INTERVALO_MINIMO_MS) {
            return@withLock Result.success(Unit)
        }

        val descargaCompleta = completa || cursores.necesitaCompleta(uid)

        _sincronizando.value = true
        try {
            syncManager.sincronizarTodo(uid, descargaCompleta).getOrThrow()
            contratoRepository.sincronizarDesdeRemoto(uid, descargaCompleta)
            if (descargaCompleta) cursores.marcarCompleta(uid)
            ultimoExito = SystemClock.elapsedRealtime()
            _version.update { it + 1 }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _sincronizando.value = false
        }
    }

    /** Cuántos cambios hechos en el teléfono aún no se subieron a Firestore. */
    suspend fun cambiosSinSincronizar(): Int = pendingOperationDao.contar()

    /**
     * Borra todo lo local de la sesión que termina: tablas de Room (incluida la cola de
     * pendientes), cursores y estado en memoria. Usa el mismo mutex que sincronizar(), así que
     * espera a una sincronización en curso y esta no puede volver a escribir después del borrado.
     * Llamar DESPUÉS de cerrar sesión en Firebase, para que no empiece otra sincronización.
     */
    suspend fun limpiarDatosLocales(uid: String?): Unit = mutex.withLock {
        withContext(Dispatchers.IO) { db.clearAllTables() }
        uid?.let { cursores.olvidar(it) }
        contratoRepository.reiniciarEstadoDeDescarga()
        ultimoExito = 0L                 // si no, la sincronización automática del siguiente usuario se omitiría
        _version.update { it + 1 }       // las pantallas abiertas releen Room (ya vacío)
    }

    private companion object {
        const val INTERVALO_MINIMO_MS = 2 * 60 * 1000L
    }
}