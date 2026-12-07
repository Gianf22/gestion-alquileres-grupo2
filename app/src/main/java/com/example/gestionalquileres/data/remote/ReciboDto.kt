package com.example.gestionalquileres.data.remote

/*
 * De qué va este archivo:
 * Define el DTO (Data Transfer Object) de recibo que se guarda y se lee en la colección
 * "recibos" de Firestore.
 *
 * Cómo se relaciona con otros archivos:
 * - FirestoreRemoteDataSource: lee y escribe `ReciboDto` en Firestore.
 * - ReciboRepositoryImpl: convierte `ReciboDto` al modelo de dominio `Recibo` mediante `aDomain()`,
 *   y construye `ReciboDto` a partir de `Recibo` antes de enviarlo al servidor.
 * - ReciboEntity y Recibo: el DTO es exclusivo de red; la BD local usa `ReciboEntity` y la UI/ViewModel usan `Recibo`.
 */

import com.google.gson.annotations.SerializedName
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class ReciboDto(
    @SerializedName("id") val idRecibo: String? = null, // Id del documento en Firestore; es nullable porque al crear un recibo nuevo aún no existe.
    @SerializedName("nombreInquilino") val nombreInquilino: String = "",
    @SerializedName("dniInquilino") val dniInquilino: String = "",
    @SerializedName("direccionInmueble") val direccionInmueble: String = "",
    @SerializedName("distritoInmueble") val distritoInmueble: String = "",
    @SerializedName("nombreUnidad") val nombreUnidad: String = "",
    @SerializedName("numeroUnico") val numeroUnico: String? = null, // Nullable por si el backend asigna o devuelve vacío el correlativo al crear.
    @SerializedName("idContrato") val idContrato: String? = null, // Nullable para permitir enviar null cuando no hay contrato asociado o el campo está vacío.
    @SerializedName("fechaEmision") val fechaEmision: String = "",
    @SerializedName("rentaBase") val rentaBase: Double = 0.0,
    @SerializedName("montoIgv") val montoIgv: Double = 0.0,
    @SerializedName("agua") val agua: Double = 0.0,
    @SerializedName("luz") val luz: Double = 0.0,
    @SerializedName("mantenimiento") val mantenimiento: Double = 0.0,
    @SerializedName("montoTotal") val montoTotal: Double = 0.0,
    @SerializedName("estadoPago") val estadoPago: String = "Pendiente", // Valor por defecto inicial del recibo cuando no viene especificado en el JSON.
    // Hora del servidor de la última escritura. Siempre null al ESCRIBIR: Firestore la rellena sola.
    @get:ServerTimestamp @SerializedName("updatedAt") val updatedAt: Date? = null
)