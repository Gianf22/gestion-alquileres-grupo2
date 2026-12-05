package com.example.gestionalquileres.data.repository

import com.example.gestionalquileres.data.remote.FirestoreRemoteDataSource
import com.example.gestionalquileres.data.remote.UnidadAlquilableDto
import com.example.gestionalquileres.data.remote.safeApiCall
import com.example.gestionalquileres.domain.model.AppResult
import com.example.gestionalquileres.domain.model.UnidadAlquilable
import com.example.gestionalquileres.domain.repository.UnidadAlquilableRepository
import javax.inject.Inject

class UnidadAlquilableRepositoryImpl @Inject constructor(
    private val remote: FirestoreRemoteDataSource
) : UnidadAlquilableRepository {

    override suspend fun obtenerUnidadesPorInmueble(inmuebleId: String): AppResult<List<UnidadAlquilable>> {
        return safeApiCall {
            remote.obtenerUnidadesPorInmueble(inmuebleId).map { it.aDomain() }
        }
    }

    override suspend fun actualizarPrecioRenta(
        inmuebleId: String,
        unidadId: String,
        nuevoPrecio: Double
    ): AppResult<Unit> {
        if (inmuebleId.isBlank() || unidadId.isBlank()) {
            return AppResult.Error(Exception("Los identificadores son obligatorios."))
        }

        return safeApiCall {
            remote.actualizarPrecioRenta(inmuebleId, unidadId, nuevoPrecio)
        }
    }

    override suspend fun tieneUnidadesOcupadas(inmuebleId: String): AppResult<Boolean> {
        return safeApiCall {
            when (val resultado = obtenerUnidadesPorInmueble(inmuebleId)) {
                is AppResult.Exito -> resultado.valor.any { it.estaOcupada }
                is AppResult.Error -> throw resultado.excepcion
            }
        }
    }

    private fun UnidadAlquilableDto.aDomain(): UnidadAlquilable = UnidadAlquilable(
        id = id ?: "",
        inmuebleId = inmuebleId,
        piso = piso,
        numeroUnidad = numeroUnidad,
        nombreFormateado = nombreFormateado,
        estaOcupada = estaOcupada,
        precioRenta = precioRenta
    )
}