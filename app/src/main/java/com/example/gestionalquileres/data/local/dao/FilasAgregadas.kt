package com.example.gestionalquileres.data.local.dao

/** Cantidad y suma de un grupo de recibos. */
data class TotalRecibos(val cantidad: Int, val total: Double)

/** Totales de recibos agrupados por estado de pago ("Pendiente", "Pagado", "Cobrado"). */
data class FilaEstado(val estadoPago: String, val cantidad: Int, val total: Double)

/** Totales por mes ("2026-12") y estado, para el gráfico de tendencia. */
data class FilaMesEstado(
    val mes: String,
    val estadoPago: String,
    val cantidad: Int,
    val total: Double
)

/** Deuda pendiente agrupada por contrato. */
data class FilaDeudor(
    val idContrato: String,
    val nombreInquilino: String,
    val nombreUnidad: String,
    val recibosPendientes: Int,
    val montoAdeudado: Double
)