package com.example.gestionalquileres.data.remote

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Body
import retrofit2.http.POST

data class InquilinoRecomendacionDto(
    @SerializedName("sueldo") val sueldo: Double = 0.0,
    @SerializedName("edad") val edad: Int = 18
)

data class UnidadRecomendacionInputDto(
    @SerializedName("idUnidad") val id: String? = null,
    @SerializedName("precioRenta") val precioRenta: Double = 0.0,
    @SerializedName("piso") val piso: Int = 1,
    @SerializedName("numeroUnidad") val numeroUnidad: Int = 1,
    @SerializedName("distrito") val distrito: String = "",
    @SerializedName("numeroPisos") val numeroPisos: Int = 1,
    @SerializedName("unidadesPorPiso") val unidadesPorPiso: Int = 1
)

data class RecomendacionRequestDto(
    @SerializedName("inquilino") val inquilino: InquilinoRecomendacionDto = InquilinoRecomendacionDto(),
    @SerializedName("unidades") val unidades: List<UnidadRecomendacionInputDto> = emptyList()
)

data class UnidadRecomendadaDto(
    @SerializedName("idUnidad") val idUnidad: String? = null, // antes era Int
    @SerializedName("scoreAfinidad") val scoreAfinidad: Double = 0.0,
    @SerializedName("cumpleSolvencia2x") val cumpleSolvencia2x: Boolean = false,
    @SerializedName("motivo") val motivo: String = ""
)

interface RecomendacionApiService {
    @POST("recomendar")
    suspend fun recomendarUnidades(
        @Body request: RecomendacionRequestDto
    ): List<UnidadRecomendadaDto>

    /** Solo sirve para despertar el servidor (Render lo duerme tras unos 15 min sin uso). Se ignora la respuesta. */
    @GET("/")
    suspend fun despertar(): Response<Unit>
}