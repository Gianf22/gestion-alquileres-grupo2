package com.example.gestionalquileres.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Espejo local de la colección de contratos de Firestore. Solo se escribe tras una operación online. */
@Entity(tableName = "contratos")
data class ContratoEntity(
    @PrimaryKey val idContrato: String,
    val inmuebleId: String,
    val direccionInmueble: String,
    val distritoInmueble: String,
    val unidadId: String,
    val nombreUnidad: String,
    val inquilinoId: String,
    val nombreInquilino: String,
    val dniInquilino: String,
    val precioRentaAcordado: Double,
    val ingresoMensualInquilino: Double,
    val fechaInicio: String,
    val fechaFin: String,
    val active: Boolean
)