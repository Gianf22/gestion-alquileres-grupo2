package com.example.gestionalquileres.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v1 → v2: añade la tabla `contratos`. No toca ninguna tabla existente
 * (inmuebles, inquilinos, recibos y operaciones_pendientes conservan sus datos).
 * El SQL debe coincidir exactamente con ContratoEntity.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `contratos` (" +
                    "`idContrato` TEXT NOT NULL, " +
                    "`inmuebleId` TEXT NOT NULL, " +
                    "`direccionInmueble` TEXT NOT NULL, " +
                    "`distritoInmueble` TEXT NOT NULL, " +
                    "`unidadId` TEXT NOT NULL, " +
                    "`nombreUnidad` TEXT NOT NULL, " +
                    "`inquilinoId` TEXT NOT NULL, " +
                    "`nombreInquilino` TEXT NOT NULL, " +
                    "`dniInquilino` TEXT NOT NULL, " +
                    "`precioRentaAcordado` REAL NOT NULL, " +
                    "`ingresoMensualInquilino` REAL NOT NULL, " +
                    "`fechaInicio` TEXT NOT NULL, " +
                    "`fechaFin` TEXT NOT NULL, " +
                    "`active` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`idContrato`))"
        )
    }
}