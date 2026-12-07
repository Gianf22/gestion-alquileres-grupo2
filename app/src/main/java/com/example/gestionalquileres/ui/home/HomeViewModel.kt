package com.example.gestionalquileres.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gestionalquileres.domain.model.AppResult
import com.example.gestionalquileres.domain.model.Contrato
import com.example.gestionalquileres.domain.model.EstadoPago
import com.example.gestionalquileres.domain.model.Recibo
import com.example.gestionalquileres.domain.model.UserRole
import com.example.gestionalquileres.domain.notificaciones.EvaluadorAlertas
import com.example.gestionalquileres.domain.notificaciones.ReglasNotificacion
import com.example.gestionalquileres.domain.notificaciones.TipoAlerta
import com.example.gestionalquileres.domain.repository.ContratoRepository
import com.example.gestionalquileres.domain.repository.DashboardRepository
import com.example.gestionalquileres.domain.repository.ReciboRepository
import com.example.gestionalquileres.domain.sumarMontos
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.inject.Inject

private const val RECIBOS_RECIENTES = 3
private val FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val dashboardRepository: DashboardRepository,
    private val reciboRepository: ReciboRepository,
    private val contratoRepository: ContratoRepository,
    private val evaluador: EvaluadorAlertas
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var jobCarga: Job? = null

    /** Carga los datos del rol. Conserva lo ya mostrado mientras recarga. */
    fun cargar(rol: UserRole) {
        jobCarga?.cancel()
        _uiState.update { it.copy(cargando = true, errorMessage = null) }

        jobCarga = viewModelScope.launch {
            val mes = YearMonth.now()
            val hoy = LocalDate.now()
            val esSecretario = rol == UserRole.SECRETARIO

            val resumenDef = async {
                dashboardRepository.obtenerResumenGeneral(
                    mes.atDay(1).toString(),
                    mes.atEndOfMonth().toString()
                )
            }
            val recibosDef = async<AppResult<List<Recibo>>> {
                if (esSecretario) reciboRepository.obtenerParaAlertas(mes)
                else AppResult.Exito(emptyList())
            }
            val contratosDef = async { contratoRepository.obtenerContratosActivos() }
            val recientesDef = async<AppResult<List<Recibo>>> {
                if (esSecretario) reciboRepository.obtenerRecientes(RECIBOS_RECIENTES)
                else AppResult.Exito(emptyList())
            }

            val resumen = resumenDef.await()
            val recibos = recibosDef.await()
            val contratos = contratosDef.await()
            val recientes = recientesDef.await()

            val resumenOk = when (resumen) {
                is AppResult.Exito -> resumen.valor
                is AppResult.Error -> null
            }
            val listaRecibos: List<Recibo> = when (recibos) {
                is AppResult.Exito -> recibos.valor
                is AppResult.Error -> emptyList()
            }
            val listaContratos: List<Contrato> = when (contratos) {
                is AppResult.Exito -> contratos.valor
                is AppResult.Error -> emptyList()
            }

            val recibosDisponibles = esSecretario && recibos is AppResult.Exito
            val contratosDisponibles = contratos is AppResult.Exito

            // Alertas: el secretario necesita recibos; el admin, contratos.
            // En Inicio solo se muestra lo VENCIDO; lo que está por vencer va en las listas.
            val alertas = if ((esSecretario && recibosDisponibles) || (!esSecretario && contratosDisponibles)) {
                evaluador.evaluar(rol, listaRecibos, listaContratos, hoy)
                    .filter { it.tipo == TipoAlerta.RECIBO_VENCIDO || it.tipo == TipoAlerta.CONTRATO_VENCIDO }
            } else null

            // Secretario
            val vencimientos = if (recibosDisponibles) construirVencimientos(listaRecibos, hoy) else null
            val ultimos = if (esSecretario && recientes is AppResult.Exito) {
                construirUltimos(recientes.valor)
            } else null
            val sinEmitir = if (recibosDisponibles && contratosDisponibles) {
                construirSinEmitir(listaRecibos, listaContratos, hoy)
            } else null

            // Admin
            val finContratos = if (!esSecretario && contratosDisponibles) {
                construirFinContratos(listaContratos, hoy)
            } else null
            val renta = if (!esSecretario && contratosDisponibles) calcularRenta(listaContratos) else null

            val faltanDatos = resumenOk == null || alertas == null || (esSecretario && !contratosDisponibles)

            _uiState.update {
                it.copy(
                    cargando = false,
                    resumen = resumenOk ?: it.resumen,
                    alertas = alertas ?: it.alertas,
                    proximosVencimientos = vencimientos ?: it.proximosVencimientos,
                    sinEmitir = sinEmitir ?: it.sinEmitir,
                    ultimosRecibos = ultimos ?: it.ultimosRecibos,
                    proximosFinContrato = finContratos ?: it.proximosFinContrato,
                    rentaMensualEsperada = renta ?: it.rentaMensualEsperada,
                    errorMessage = if (faltanDatos) "No se pudieron cargar todos los datos." else null
                )
            }
        }
    }

    // ---------- Secretario ----------

    /** Recibos pendientes que aún no vencen, del que vence antes al que vence después. */
    private fun construirVencimientos(recibos: List<Recibo>, hoy: LocalDate): List<VencimientoRecibo> =
        recibos
            .filter { it.estado() == EstadoPago.PENDIENTE }
            .mapNotNull { recibo ->
                val emision = recibo.fechaEmision.aFecha() ?: return@mapNotNull null
                val vencimiento = emision.plusDays(ReglasNotificacion.DIAS_GRACIA_RECIBO.toLong())
                val dias = ChronoUnit.DAYS.between(hoy, vencimiento)
                if (dias < 0) return@mapNotNull null   // los vencidos van en "Requiere atención"
                VencimientoRecibo(
                    inquilino = recibo.nombreInquilino,
                    unidad = recibo.nombreUnidad,
                    numero = recibo.numeroUnico,
                    monto = recibo.montoTotal,
                    diasRestantes = dias,
                    urgente = dias <= ReglasNotificacion.DIAS_AVISO_PREVIO_RECIBO
                )
            }
            .sortedBy { it.diasRestantes }

    private fun construirUltimos(recibos: List<Recibo>): List<ReciboReciente> =
        recibos
            .sortedByDescending { it.fechaEmision }
            .take(RECIBOS_RECIENTES)
            .map { recibo ->
                ReciboReciente(
                    numero = recibo.numeroUnico,
                    inquilino = recibo.nombreInquilino,
                    unidad = recibo.nombreUnidad,
                    monto = recibo.montoTotal,
                    fecha = recibo.fechaEmision.aFecha()?.format(FORMATO_FECHA) ?: recibo.fechaEmision,
                    pagado = recibo.estado() == EstadoPago.PAGADO
                )
            }

    /** Misma regla que el recordatorio de emisión de las notificaciones. */
    private fun construirSinEmitir(
        recibos: List<Recibo>,
        contratos: List<Contrato>,
        hoy: LocalDate
    ): List<ContratoSinRecibo> {
        val mes = YearMonth.from(hoy)
        val conReciboEsteMes = recibos
            .filter { recibo -> recibo.fechaEmision.aFecha()?.let { YearMonth.from(it) == mes } == true }
            .map { it.idContrato }
            .toSet()

        return contratos
            .filter { contrato ->
                val inicio = contrato.fechaInicio.aFecha()
                val fin = contrato.fechaFin.aFecha()
                contrato.active &&
                        inicio != null && !inicio.isAfter(hoy) &&
                        (fin == null || !fin.isBefore(hoy)) &&
                        contrato.idContrato !in conReciboEsteMes
            }
            .map { ContratoSinRecibo(inquilino = it.nombreInquilino, unidad = it.nombreUnidad) }
    }

    // ---------- Admin ----------

    /** Contratos vigentes que aún no vencen, del que termina antes al que termina después. */
    private fun construirFinContratos(contratos: List<Contrato>, hoy: LocalDate): List<FinContrato> {
        val ventanaAviso = ReglasNotificacion.DIAS_AVISO_CONTRATO.maxOrNull() ?: 0
        return contratos
            .filter { it.active }
            .mapNotNull { contrato ->
                val fin = contrato.fechaFin.aFecha() ?: return@mapNotNull null
                val dias = ChronoUnit.DAYS.between(hoy, fin)
                if (dias < 0) return@mapNotNull null   // los vencidos van en "Requiere atención"
                FinContrato(
                    inquilino = contrato.nombreInquilino,
                    unidad = contrato.nombreUnidad,
                    fechaFin = fin.format(FORMATO_FECHA),
                    diasRestantes = dias,
                    urgente = dias <= ventanaAviso
                )
            }
            .sortedBy { it.diasRestantes }
    }

    /** Suma de la renta acordada de los contratos vigentes (sin IGV ni servicios). */
    private fun calcularRenta(contratos: List<Contrato>): Double =
        sumarMontos(*contratos.filter { it.active }.map { it.precioRentaAcordado }.toDoubleArray())

    /** Las fechas de la app son "yyyy-MM-dd" (a veces con hora detrás). Si no se entienden, se ignoran. */
    private fun String.aFecha(): LocalDate? =
        runCatching { LocalDate.parse(trim().take(10)) }.getOrNull()
}