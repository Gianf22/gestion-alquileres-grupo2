package com.example.gestionalquileres.data.local.entity

/*
 * Entidad de Room para la tabla `recibos`.
 * Relación: mapeada por `ReciboRepositoryImpl` y consultada vía `ReciboDao` (fuente offline-first).
 */

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recibos")
data class ReciboEntity(
    @PrimaryKey val idRecibo: String, // Clave primaria local (UUID o ID remoto).
    val nombreInquilino: String,
    val dniInquilino: String,
    val direccionInmueble: String,
    val distritoInmueble: String,
    val nombreUnidad: String,
    val numeroUnico: String, // Correlativo visible del recibo (ej. REC-00001).
    val idContrato: String,
    val fechaEmision: String,
    val rentaBase: Double,
    val montoIgv: Double,
    val agua: Double,
    val luz: Double,
    val mantenimiento: Double,
    val montoTotal: Double,
    val estadoPago: String,
    val syncStatus: String = "SYNCED" // Estado de sincronización: "SYNCED", "PENDING_CREATE" o "PENDING_UPDATE".
)