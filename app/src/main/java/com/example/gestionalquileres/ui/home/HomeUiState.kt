package com.example.gestionalquileres.ui.home

import com.example.gestionalquileres.domain.model.ResumenGeneral
import com.example.gestionalquileres.domain.notificaciones.Alerta

/** Recibo pendiente que aún no vence. [urgente] = entra en la ventana de aviso. */
data class VencimientoRecibo(
    val inquilino: String,
    val unidad: String,
    val numero: String,
    val monto: Double,
    val diasRestantes: Long,
    val urgente: Boolean
)

/** Contrato vigente sin recibo emitido este mes. */
data class ContratoSinRecibo(
    val inquilino: String,
    val unidad: String
)

data class ReciboReciente(
    val numero: String,
    val inquilino: String,
    val unidad: String,
    val monto: Double,
    val fecha: String,
    val pagado: Boolean
)

/** Contrato vigente que aún no vence, ordenado por cercanía de su fin. */
data class FinContrato(
    val inquilino: String,
    val unidad: String,
    val fechaFin: String,
    val diasRestantes: Long,
    val urgente: Boolean
)

data class HomeUiState(
    val cargando: Boolean = true,
    val resumen: ResumenGeneral? = null,
    val alertas: List<Alerta> = emptyList(),          // solo lo vencido
    // Secretario
    val proximosVencimientos: List<VencimientoRecibo> = emptyList(),
    val sinEmitir: List<ContratoSinRecibo> = emptyList(),
    val ultimosRecibos: List<ReciboReciente> = emptyList(),
    // Admin
    val proximosFinContrato: List<FinContrato> = emptyList(),
    val rentaMensualEsperada: Double? = null,
    val errorMessage: String? = null
)