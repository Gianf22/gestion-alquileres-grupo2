package com.example.gestionalquileres.data.remote

import com.google.gson.annotations.SerializedName
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class InquilinoDto(
    @SerializedName("id") val idInquilino: String? = null,
    @SerializedName("nombre") val nombre: String = "",
    @SerializedName("dni") val dni: String = "",
    @SerializedName("telefono") val telefono: String = "",
    @SerializedName("edad") val edad: Int = 0,
    @SerializedName("sexo") val sexo: String = "",
    @SerializedName("fotografia") val fotografia: String? = null,
    @SerializedName("active") val active: Boolean = true,
    @SerializedName("sueldo") val sueldo: Double = 0.0,
    // Hora del servidor de la última escritura. Siempre null al ESCRIBIR: Firestore la rellena sola.
    @get:ServerTimestamp @SerializedName("updatedAt") val updatedAt: Date? = null
)