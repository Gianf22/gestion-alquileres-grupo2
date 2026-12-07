package com.example.gestionalquileres.data.repository

import com.example.gestionalquileres.data.network.NetworkMonitor
import com.example.gestionalquileres.data.remote.FirestoreRemoteDataSource
import com.example.gestionalquileres.data.remote.safeApiCall
import com.example.gestionalquileres.domain.model.AppResult
import com.example.gestionalquileres.domain.model.FotoRepository
import com.example.gestionalquileres.domain.model.MAX_BASE64_FOTO_COMPLETA
import com.example.gestionalquileres.domain.model.TipoFoto
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import javax.inject.Inject

class FotoRepositoryImpl @Inject constructor(
    private val remote: FirestoreRemoteDataSource,
    private val networkMonitor: NetworkMonitor
) : FotoRepository {

    private companion object {
        // Firestore no lanza error al escribir sin internet: deja la operación en cola y
        // espera. Con este límite la app no se queda "guardando" indefinidamente.
        const val TIMEOUT_ESCRITURA_MS = 20_000L
    }

    /** Id del documento en la colección "fotos": por ejemplo "inquilino_abc123". */
    private fun docId(tipo: TipoFoto, idPropietario: String) = "${tipo.prefijo}_$idPropietario"

    override suspend fun guardar(
        tipo: TipoFoto,
        idPropietario: String,
        base64: String
    ): AppResult<Unit> = safeApiCall {
        require(idPropietario.isNotBlank()) { "El ID del propietario es obligatorio." }
        require(base64.length <= MAX_BASE64_FOTO_COMPLETA) {
            "La foto excede el tamaño máximo permitido."
        }
        if (!networkMonitor.isCurrentlyOnline()) {
            throw IOException("Sin conexión a internet.")
        }

        withTimeoutOrNull(TIMEOUT_ESCRITURA_MS) {
            remote.guardarFoto(docId(tipo, idPropietario), base64)
        } ?: throw IOException("Tiempo de espera agotado al guardar la foto.")
    }

    override suspend fun obtener(
        tipo: TipoFoto,
        idPropietario: String
    ): AppResult<String?> = safeApiCall {
        require(idPropietario.isNotBlank()) { "El ID del propietario es obligatorio." }
        remote.obtenerFoto(docId(tipo, idPropietario))
    }

    override suspend fun eliminar(
        tipo: TipoFoto,
        idPropietario: String
    ): AppResult<Unit> = safeApiCall {
        require(idPropietario.isNotBlank()) { "El ID del propietario es obligatorio." }
        if (!networkMonitor.isCurrentlyOnline()) {
            throw IOException("Sin conexión a internet.")
        }

        withTimeoutOrNull(TIMEOUT_ESCRITURA_MS) {
            remote.eliminarFoto(docId(tipo, idPropietario))
        } ?: throw IOException("Tiempo de espera agotado al eliminar la foto.")
    }
}