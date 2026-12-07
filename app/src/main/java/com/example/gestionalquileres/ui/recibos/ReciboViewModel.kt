package com.example.gestionalquileres.ui.recibos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gestionalquileres.data.repository.ContratoRepositoryImpl
import com.example.gestionalquileres.data.repository.ReciboRepositoryImpl
import com.example.gestionalquileres.domain.model.Contrato
import com.example.gestionalquileres.domain.model.EstadoPago
import com.example.gestionalquileres.domain.model.FiltroRecibos
import com.example.gestionalquileres.domain.model.Recibo
import com.example.gestionalquileres.domain.model.onFailure
import com.example.gestionalquileres.domain.model.onSuccess
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class ReciboViewModel @Inject constructor(
    private val reciboRepository: ReciboRepositoryImpl,
    private val contratoRepository: ContratoRepositoryImpl
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReciboUiState())
    val uiState: StateFlow<ReciboUiState> = _uiState.asStateFlow()

    // ---------- Helpers privados ----------

    private fun iniciarOperacion() =
        _uiState.update { it.copy(isLoading = true, errorMessage = null, successMessage = null) }

    private fun fallo(error: Exception, mensajePorDefecto: String) =
        _uiState.update { it.copy(isLoading = false, errorMessage = error.message ?: mensajePorDefecto) }

    private fun mostrarError(mensaje: String) =
        _uiState.update { it.copy(errorMessage = mensaje) }

    // Convierte texto ingresado a Double no negativo redondeado a 2 decimales (evita fallos con coma decimal o valores negativos).
    private fun String.aMontoDouble(): Double =
        trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0)?.redondearDosDecimales() ?: 0.0

    // Usa BigDecimal con HALF_UP para evitar errores de precisión binaria típicos de Double en dinero.
    private fun Double.redondearDosDecimales(): Double =
        BigDecimal.valueOf(this).setScale(2, RoundingMode.HALF_UP).toDouble()

    // ---------- Navegación interna ----------

    fun mostrarFormularioRegistro(mostrar: Boolean) =
        _uiState.update { it.copy(mostrandoFormularioRegistro = mostrar) }

    fun volverAlListado() =
        _uiState.update { it.copy(mostrandoFormularioRegistro = false) }

    fun limpiarMensajes() =
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }

    // ---------- Búsqueda y filtros rápidos ----------

    fun actualizarTextoBusqueda(texto: String) =
        _uiState.update { it.copy(textoBusqueda = texto) }

    fun actualizarFiltroEstado(filtro: String) {
        val filtrosPermitidos = setOf(
            ReciboUiState.FILTRO_TODOS,
            ReciboUiState.FILTRO_PENDIENTES,
            ReciboUiState.FILTRO_COBRADOS
        )
        if (filtro in filtrosPermitidos) {
            _uiState.update { it.copy(filtroEstado = filtro) }
        }
    }

    // ---------- Contratos (formulario y filtro) ----------

    fun cargarContratos() {
        if (_uiState.value.contratosActivos.isNotEmpty()) return // Evita volver a consultar si ya están cargados en memoria.
        viewModelScope.launch {
            contratoRepository.obtenerContratosActivos()
                .onSuccess { contratos -> _uiState.update { it.copy(contratosActivos = contratos) } }
                .onFailure { error ->
                    mostrarError(error.message ?: "No se pudieron cargar los contratos.")
                }
        }
    }

    fun cargarContratosParaCobro() = cargarContratos()

    // ---------- Generar recibo ----------

    fun generarRecibo(
        contrato: Contrato,
        inputAgua: String,
        inputLuz: String,
        inputMantenimiento: String = "",
        inputIpc: String = ""
    ) {
        viewModelScope.launch {
            iniciarOperacion()

            val agua = inputAgua.aMontoDouble()
            val luz = inputLuz.aMontoDouble()
            val mantenimiento = inputMantenimiento.aMontoDouble()
            val ipc = inputIpc.aMontoDouble()
            val renta = contrato.precioRentaAcordado.redondearDosDecimales()

            // Calcula el IGV (18%) sobre la renta base con aritmética decimal exacta.
            val igv = BigDecimal.valueOf(renta)
                .multiply(BigDecimal("0.18"))
                .setScale(2, RoundingMode.HALF_UP)
                .toDouble()

            // Suma renta, IGV y conceptos adicionales sin arrastrar errores de punto flotante.
            val total = BigDecimal.valueOf(renta)
                .add(BigDecimal.valueOf(igv))
                .add(BigDecimal.valueOf(agua))
                .add(BigDecimal.valueOf(luz))
                .add(BigDecimal.valueOf(mantenimiento))
                .add(BigDecimal.valueOf(ipc))
                .setScale(2, RoundingMode.HALF_UP)
                .toDouble()

            val reciboParcial = Recibo(
                idContrato = contrato.idContrato,
                nombreInquilino = contrato.nombreInquilino,
                dniInquilino = contrato.dniInquilino,
                direccionInmueble = contrato.direccionInmueble,
                distritoInmueble = contrato.distritoInmueble,
                nombreUnidad = contrato.nombreUnidad,
                fechaEmision = LocalDate.now().toString(),
                rentaBase = renta,
                montoIgv = igv,
                agua = agua,
                luz = luz,
                mantenimiento = mantenimiento,
                montoTotal = total,
                estadoPago = EstadoPago.PENDIENTE.valor
            )

            reciboRepository.generarYGuardarRecibo(reciboParcial)
                .onSuccess { generado ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            mostrandoFormularioRegistro = false,
                            successMessage = "Recibo ${generado.numeroUnico} generado correctamente."
                        )
                    }
                    cargarHistorialRecibos() // Refresca el historial para incluir el recibo recién creado.
                }
                .onFailure { error -> fallo(error, "Error al generar recibo.") }
        }
    }

    // ---------- Historial paginado ----------

    fun cargarHistorialRecibos() {
        val filtro = _uiState.value.filtro
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            reciboRepository.obtenerPagina(filtro)
                .onSuccess { pagina ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            recibos = pagina.items.distinctBy { item -> item.idRecibo }, // Evita elementos duplicados por idRecibo.
                            siguientePagina = pagina.siguiente // Guarda el cursor de la siguiente página (o null si ya no hay más).
                        )
                    }
                }
                .onFailure { error -> fallo(error, "Error al cargar historial.") }
        }
    }

    fun cargarMasRecibos() {
        val cursor = _uiState.value.siguientePagina ?: return // Si no hay cursor de siguiente página, no hace nada.
        if (_uiState.value.cargandoMas) return // Evita disparar varias cargas paginadas en paralelo.
        val filtro = _uiState.value.filtro
        _uiState.update { it.copy(cargandoMas = true) }

        viewModelScope.launch {
            reciboRepository.obtenerPagina(filtro, despues = cursor) // Solicita la siguiente página a partir del cursor actual.
                .onSuccess { pagina ->
                    _uiState.update { estado ->
                        estado.copy(
                            cargandoMas = false,
                            recibos = (estado.recibos + pagina.items).distinctBy { it.idRecibo }, // Anexa los nuevos ítems evitando duplicados.
                            siguientePagina = pagina.siguiente
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            cargandoMas = false,
                            errorMessage = error.message ?: "No se pudieron cargar más recibos."
                        )
                    }
                }
        }
    }

    // ---------- Filtros ----------

    private fun aplicarFiltro(nuevo: FiltroRecibos) {
        _uiState.update { it.copy(filtro = nuevo, recibos = emptyList(), siguientePagina = null) } // Reinicia lista y cursor antes de consultar con el nuevo filtro.
        cargarHistorialRecibos()
    }

    fun filtrarPorContrato(idContrato: String?) =
        aplicarFiltro(_uiState.value.filtro.copy(idContrato = idContrato, numero = null)) // Limpia búsqueda por número al filtrar por contrato.

    fun filtrarPorFechas(desde: String?, hasta: String?) {
        val d = desde?.takeIf { it.isNotBlank() }
        val h = hasta?.takeIf { it.isNotBlank() }
        if (d != null && h != null && d > h) { // Valida coherencia del rango antes de consultar.
            mostrarError("La fecha \"Desde\" no puede ser posterior a \"Hasta\".")
            return
        }
        aplicarFiltro(_uiState.value.filtro.copy(desde = d, hasta = h, numero = null))
    }

    fun buscarPorNumero() {
        val numero = _uiState.value.textoBusqueda.trim()
        aplicarFiltro(FiltroRecibos(numero = numero.ifBlank { null })) // Aplica búsqueda por número exacto reiniciando los demás criterios.
    }

    fun filtrarPorEstado(estado: EstadoPago?) =
        aplicarFiltro(_uiState.value.filtro.copy(estado = estado, numero = null))

    fun limpiarFiltros() {
        _uiState.update { it.copy(textoBusqueda = "", filtroEstado = ReciboUiState.FILTRO_TODOS) }
        aplicarFiltro(FiltroRecibos())
    }

    // ---------- Control de cobros ----------

    fun cambiarEstadoPago(recibo: Recibo) {
        if (_uiState.value.idReciboActualizando != null) return // Bloquea cambios simultáneos mientras otro recibo se está actualizando.
        val estaCobrado = recibo.estado() == EstadoPago.PAGADO
        val nuevoEstadoEnum = if (estaCobrado) EstadoPago.PENDIENTE else EstadoPago.PAGADO // Alterna entre PAGADO y PENDIENTE.
        val nuevoEstadoTexto = nuevoEstadoEnum.valor

        // NUEVO: nombre con el que se menciona el recibo en el mensaje
        val etiqueta = recibo.numeroUnico.takeIf { it.isNotBlank() }?.let { "Recibo $it" } ?: "Recibo"

        _uiState.update {
            it.copy(
                idReciboActualizando = recibo.idRecibo,
                errorMessage = null,
                successMessage = null   // NUEVO: no arrastrar un mensaje anterior
            )
        } // Marca qué tarjeta está actualizando.

        viewModelScope.launch {
            reciboRepository.actualizarEstadoPago(recibo.idRecibo, nuevoEstadoTexto)
                .onSuccess {
                    _uiState.update { estado ->
                        val filtroEstado = estado.filtro.estado
                        val actualizados = estado.recibos.mapNotNull { actual ->
                            when {
                                actual.idRecibo != recibo.idRecibo -> actual
                                filtroEstado != null && filtroEstado != nuevoEstadoEnum -> null // Si hay filtro de estado activo y ya no coincide, quita el recibo de la vista filtrada.
                                else -> actual.copy(estadoPago = nuevoEstadoTexto) // Actualiza el estado del recibo en la lista local.
                            }
                        }
                        estado.copy(
                            idReciboActualizando = null,
                            recibos = actualizados,
                            // NUEVO: mensaje de la acción realizada
                            successMessage = if (nuevoEstadoEnum == EstadoPago.PAGADO) {
                                "$etiqueta marcado como pagado."
                            } else {
                                "$etiqueta devuelto a pendiente."
                            }
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            idReciboActualizando = null,
                            errorMessage = error.message ?: "No se pudo actualizar el estado del recibo."
                        )
                    }
                }
        }
    }
}