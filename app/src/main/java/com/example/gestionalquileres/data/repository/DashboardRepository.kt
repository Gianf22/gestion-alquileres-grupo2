package com.example.gestionalquileres.data.repository

import com.example.gestionalquileres.data.local.dao.ContratoDao
import com.example.gestionalquileres.data.local.dao.FilaEstado
import com.example.gestionalquileres.data.local.dao.FilaMesEstado
import com.example.gestionalquileres.data.local.dao.InmuebleDao
import com.example.gestionalquileres.data.local.dao.ReciboDao
import com.example.gestionalquileres.domain.model.AppResult
import com.example.gestionalquileres.domain.model.CobranzaMes
import com.example.gestionalquileres.domain.model.Deudor
import com.example.gestionalquileres.domain.model.EstadoPago
import com.example.gestionalquileres.domain.model.IngresoMensual
import com.example.gestionalquileres.domain.model.ResumenGeneral
import com.example.gestionalquileres.domain.redondearMonto
import com.example.gestionalquileres.domain.repository.DashboardRepository
import com.example.gestionalquileres.domain.sumarMontos
import java.time.YearMonth
import javax.inject.Inject

private const val TOP_DEUDORES = 5
private const val SIN_NOMBRE = "Inquilino sin registrar"

/**
 * Las cifras se calculan en SQL (Room) y llegan ya agrupadas: no se cargan los recibos en memoria.
 * Los contratos siguen leyéndose de su caché local (aún no están en Room).
 */
class DashboardRepositoryImpl @Inject constructor(
    private val contratoDao: ContratoDao,        // antes: ContratoRepositoryImpl
    private val reciboDao: ReciboDao,
    private val inmuebleDao: InmuebleDao
) : DashboardRepository {

    /** El SQL ya agrupa con CriterioEstado: aquí solo llegan "Pagado" y "Pendiente". */
    private val estadosPagado = setOf(EstadoPago.PAGADO.valor)
    private val estadosPendiente = setOf(EstadoPago.PENDIENTE.valor)

    // sumarMontos redondea cada monto y suma con BigDecimal: evita el ruido de coma flotante del SUM de SQL.
    private fun List<FilaEstado>.cantidadDe(estados: Set<String>): Int =
        filter { it.estadoPago in estados }.sumOf { it.cantidad }

    private fun List<FilaEstado>.montoDe(estados: Set<String>): Double =
        sumarMontos(*filter { it.estadoPago in estados }.map { it.total }.toDoubleArray())

    private fun List<FilaMesEstado>.montoDe(mes: String, estados: Set<String>): Double =
        sumarMontos(*filter { it.mes == mes && it.estadoPago in estados }.map { it.total }.toDoubleArray())

    override suspend fun obtenerResumenGeneral(
        fechaInicio: String,
        fechaFin: String
    ): AppResult<ResumenGeneral> = appResultOf {
        val pendientes = reciboDao.totalPendientes()
        val delMes = reciboDao.totalesPorEstado(fechaInicio, fechaFin)

        ResumenGeneral(
            unidadesTotales = inmuebleDao.totalUnidades(),
            contratosVigentes = contratoDao.contarActivos(),
            recibosPendientes = pendientes.cantidad,
            montoPendiente = pendientes.total.redondearMonto(),
            cobradoDelMes = delMes.montoDe(estadosPagado)
        )
    }

    override suspend fun obtenerCobranzaMes(
        fechaInicio: String,
        fechaFin: String
    ): AppResult<CobranzaMes> = appResultOf {
        val filas = reciboDao.totalesPorEstado(fechaInicio, fechaFin)

        CobranzaMes(
            recibosPagados = filas.cantidadDe(estadosPagado),
            recibosPendientes = filas.cantidadDe(estadosPendiente),
            montoCobrado = filas.montoDe(estadosPagado),
            montoPorCobrar = filas.montoDe(estadosPendiente),
            mayoresDeudores = mayoresDeudores()
        )
    }

    /** Cobrado y por cobrar de cada uno de los últimos [cantidadMeses] meses (el más antiguo primero). */
    override suspend fun obtenerIngresosUltimosMeses(
        cantidadMeses: Int
    ): AppResult<List<IngresoMensual>> = appResultOf {
        val mesActual = YearMonth.now()
        val primerMes = mesActual.minusMonths((cantidadMeses - 1).toLong())
        val filas = reciboDao.totalesPorMesYEstado(
            desde = primerMes.atDay(1).toString(),
            hasta = mesActual.atEndOfMonth().toString()
        )

        (cantidadMeses - 1 downTo 0).map { atras ->
            val mes = mesActual.minusMonths(atras.toLong())
            val clave = mes.toString() // "2026-12", igual que substr(fechaEmision, 1, 7)
            IngresoMensual(
                mes = mes,
                montoCobrado = filas.montoDe(clave, estadosPagado),
                montoPorCobrar = filas.montoDe(clave, estadosPendiente)
            )
        }
    }

    /** Los contratos con más deuda pendiente de TODOS los meses; ordena y limita la propia base de datos. */
    private suspend fun mayoresDeudores(): List<Deudor> =
        reciboDao.mayoresDeudores(TOP_DEUDORES).map { fila ->
            Deudor(
                idContrato = fila.idContrato,
                nombreInquilino = fila.nombreInquilino.ifBlank { SIN_NOMBRE },
                nombreUnidad = fila.nombreUnidad,
                recibosPendientes = fila.recibosPendientes,
                montoAdeudado = fila.montoAdeudado.redondearMonto()
            )
        }
}