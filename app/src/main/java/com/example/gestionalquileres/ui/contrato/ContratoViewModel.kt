package com.example.gestionalquileres.ui.contrato

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gestionalquileres.data.network.RecomendacionRetrofitProvider
import com.example.gestionalquileres.data.remote.InquilinoRecomendacionDto
import com.example.gestionalquileres.data.remote.RecomendacionApiService
import com.example.gestionalquileres.data.remote.RecomendacionRequestDto
import com.example.gestionalquileres.data.remote.UnidadRecomendacionInputDto
import com.example.gestionalquileres.domain.comoMonto
import com.example.gestionalquileres.domain.cumpleSolvencia
import com.example.gestionalquileres.domain.ingresoMinimoRequerido
import com.example.gestionalquileres.domain.model.AppResult
import com.example.gestionalquileres.domain.model.Contrato
import android.os.SystemClock
import com.example.gestionalquileres.data.remote.UnidadRecomendadaDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import com.example.gestionalquileres.domain.model.Inmueble
import com.example.gestionalquileres.domain.model.Inquilino
import com.example.gestionalquileres.domain.model.UnidadAlquilable
import com.example.gestionalquileres.domain.model.onFailure
import com.example.gestionalquileres.domain.model.onSuccess
import com.example.gestionalquileres.domain.repository.ContratoRepository
import com.example.gestionalquileres.domain.repository.InmuebleRepository
import com.example.gestionalquileres.domain.repository.InquilinoRepository
import com.example.gestionalquileres.domain.repository.UnidadAlquilableRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class ContratoViewModel @Inject constructor(
    private val contratoRepository: ContratoRepository,
    private val inquilinoRepository: InquilinoRepository,
    private val inmuebleRepository: InmuebleRepository,
    private val unidadAlquilableRepository: UnidadAlquilableRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ContratoUiState())
    val uiState: StateFlow<ContratoUiState> = _uiState.asStateFlow()

    private val recomendacionApi: RecomendacionApiService =
        RecomendacionRetrofitProvider.apiService
    // ------------------------------------------------------------------
    // Helpers privados
    // ------------------------------------------------------------------

    private fun iniciarOperacion() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null, successMessage = null) }
    }

    private fun fallo(mensaje: String) {
        _uiState.update { it.copy(isLoading = false, errorMessage = mensaje) }
    }

    /** Error de validación: no hubo operación en curso, así que no toca isLoading. */
    private fun mostrarError(mensaje: String) {
        _uiState.update { it.copy(errorMessage = mensaje) }
    }

    // ------------------------------------------------------------------
    // Carga de datos
    // ------------------------------------------------------------------

    fun cargarDatosIniciales() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            contratoRepository.obtenerContratosActivosPagina()
                .onSuccess { pagina ->
                    _uiState.update {
                        it.copy(isLoading = false, contratosActivos = pagina.items, siguientePagina = pagina.siguiente)
                    }
                }
                .onFailure { fallo("Error al cargar los contratos.") }
        }
    }

    fun cargarMasContratos() {
        val cursor = _uiState.value.siguientePagina ?: return
        if (_uiState.value.cargandoMas) return
        _uiState.update { it.copy(cargandoMas = true) }

        viewModelScope.launch {
            contratoRepository.obtenerContratosActivosPagina(despues = cursor)
                .onSuccess { pagina ->
                    _uiState.update { estado ->
                        estado.copy(
                            cargandoMas = false,
                            contratosActivos = (estado.contratosActivos + pagina.items).distinctBy { it.idContrato },
                            siguientePagina = pagina.siguiente
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(cargandoMas = false, errorMessage = error.message ?: "No se pudieron cargar más contratos.")
                    }
                }
        }
    }

    private var jobFormulario: Job? = null
    private var ultimaCargaFormulario = 0L
    private var ultimoDespertarIA = 0L

    /**
     * Datos de los selectores. Room responde al instante; las unidades vienen de Firestore y se
     * cargan SIN bloquear el formulario (cargandoUnidades).
     * [forzar] = false (precarga): se omite si hubo una carga hace menos de 2 minutos.
     */
    private fun cargarDatosFormulario(forzar: Boolean) {
        if (jobFormulario?.isActive == true) return   // ya hay una carga en curso: se reutiliza
        val ahora = SystemClock.elapsedRealtime()
        if (!forzar && ultimaCargaFormulario != 0L && ahora - ultimaCargaFormulario < REFRESCO_PRECARGA_MS) return

        jobFormulario = viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null) }

            val (contratosResult, inquilinosResult, inmueblesResult) = coroutineScope {
                val contratos = async { contratoRepository.obtenerContratosActivos() }
                val inquilinos = async { inquilinoRepository.obtenerTodos() }
                val inmuebles = async { inmuebleRepository.obtenerTodos() }
                Triple(contratos.await(), inquilinos.await(), inmuebles.await())
            }

            if (contratosResult is AppResult.Exito &&
                inquilinosResult is AppResult.Exito &&
                inmueblesResult is AppResult.Exito
            ) {
                _uiState.update {
                    it.copy(
                        contratosParaFormulario = contratosResult.valor,
                        listaInquilinos = inquilinosResult.valor,
                        cargandoUnidades = true
                    )
                }
                val unidades = cargarUnidadesDisponibles(inmueblesResult.valor)
                _uiState.update { it.conUnidadesActualizadas(unidades) }
                ultimaCargaFormulario = SystemClock.elapsedRealtime()

                // Si ya se eligió inquilino mientras cargaban las unidades, se pide la recomendación ahora
                _uiState.value.inquilinoSeleccionado?.let { onInquilinoSeleccionado(it) }
            } else {
                fallo("Error al cargar los datos para el formulario de contratos.")
            }
        }
    }

    /** Aplica la lista fresca de unidades; si la elegida ya no está libre, limpia la selección. */
    private fun ContratoUiState.conUnidadesActualizadas(
        unidades: List<Pair<Inmueble, UnidadAlquilable>>
    ): ContratoUiState {
        val elegida = unidadSeleccionada
        val sigueLibre = elegida == null || unidades.any { (_, u) -> u.id == elegida.id }
        val base = copy(
            listaUnidadesDisponibles = ordenarUnidades(unidades, inquilinoSeleccionado, recomendaciones),
            cargandoUnidades = false
        )
        return if (sigueLibre) base else base.copy(
            inmuebleSeleccionado = null,
            unidadSeleccionada = null,
            errorMessage = "La unidad elegida ya no está disponible."
        ).conSolvenciaEvaluada()
    }

    /** Con IA: por afinidad. Sin IA: por relación ingreso/renta. Sin inquilino: sin reordenar. */
    private fun ordenarUnidades(
        unidades: List<Pair<Inmueble, UnidadAlquilable>>,
        inquilino: Inquilino?,
        recomendaciones: List<UnidadRecomendadaDto>
    ): List<Pair<Inmueble, UnidadAlquilable>> = when {
        inquilino == null -> unidades
        recomendaciones.isNotEmpty() -> unidades.sortedByDescending { (_, unidad) ->
            recomendaciones.find { it.idUnidad == unidad.id }?.scoreAfinidad ?: -1.0
        }
        else -> unidades.sortedWith(
            compareByDescending<Pair<Inmueble, UnidadAlquilable>> { (_, unidad) ->
                inquilino.sueldo >= 2.0 * unidad.precioRenta
            }.thenByDescending { (_, unidad) ->
                inquilino.sueldo / unidad.precioRenta.coerceAtLeast(1.0)
            }
        )
    }

    /** Llamar al entrar a Contratos: al abrir el formulario las unidades ya suelen estar listas. */
    fun precargarFormulario() = cargarDatosFormulario(forzar = false)

    /** Despierta el servicio de IA en segundo plano (como mucho una vez cada 10 min). */
    fun despertarServicioIA() {
        val ahora = SystemClock.elapsedRealtime()
        if (ultimoDespertarIA != 0L && ahora - ultimoDespertarIA < REPETIR_DESPERTAR_MS) return
        ultimoDespertarIA = ahora
        viewModelScope.launch { runCatching { recomendacionApi.despertar() } }
    }

    /** Pide las unidades de todos los inmuebles a la vez en lugar de una consulta tras otra. */
    private suspend fun cargarUnidadesDisponibles(
        inmuebles: List<Inmueble>
    ): List<Pair<Inmueble, UnidadAlquilable>> = coroutineScope {
        inmuebles
            .map { inmueble ->
                async { inmueble to unidadAlquilableRepository.obtenerUnidadesPorInmueble(inmueble.idInmueble) }
            }
            .awaitAll()
            .flatMap { (inmueble, resultado) ->
                if (resultado is AppResult.Exito) {
                    resultado.valor
                        .filter { !it.estaOcupada && it.precioRenta > 0.0 }
                        .map { unidad -> inmueble to unidad }
                } else {
                    emptyList()
                }
            }
    }

    // ------------------------------------------------------------------
    // Formulario
    // ------------------------------------------------------------------

    /** Deja el formulario en blanco. Se llama al abrirlo para que no queden datos de un intento anterior. */
    fun prepararNuevoContrato() {
        _uiState.update {
            it.copy(
                inquilinoSeleccionado = null,
                inmuebleSeleccionado = null,
                unidadSeleccionada = null,
                fechaInicio = "",
                fechaFin = "",
                esSolvente = null,
                mensajeSolvencia = "",
                recomendaciones = emptyList(),   // evita mostrar puntajes de la vez anterior
                errorMessage = null
            )
        }
        cargarDatosFormulario(forzar = true)     // siempre refresca, pero sin bloquear el formulario
    }

    fun seleccionarInquilino(inquilino: Inquilino) {
        _uiState.update { it.copy(inquilinoSeleccionado = inquilino).conSolvenciaEvaluada() }
        onInquilinoSeleccionado(inquilino)
    }

    fun seleccionarUnidad(inmueble: Inmueble, unidad: UnidadAlquilable) {
        _uiState.update {
            it.copy(inmuebleSeleccionado = inmueble, unidadSeleccionada = unidad).conSolvenciaEvaluada()
        }
    }

    fun actualizarFechas(inicio: String, fin: String) {
        _uiState.update { it.copy(fechaInicio = inicio, fechaFin = fin) }
    }

    /** La regla vive en domain/Solvencia.kt; aquí solo se arma el estado y el mensaje. */
    private fun ContratoUiState.conSolvenciaEvaluada(umbralAprobacion: Double = 50.0): ContratoUiState {
        val inquilino = inquilinoSeleccionado
        val unidad = unidadSeleccionada
        if (inquilino == null || unidad == null) {
            return copy(esSolvente = null, mensajeSolvencia = "")
        }

        val renta = unidad.precioRenta
        if (renta <= 0.0 || inquilino.sueldo <= 0.0) {
            return copy(esSolvente = false, mensajeSolvencia = "Ingreso o renta no válidos.")
        }

        val recomendacion = recomendaciones.find { it.idUnidad == unidad.id }
        if (recomendacion != null) {
            val aprobado = recomendacion.scoreAfinidad >= umbralAprobacion
            val detalle = if (recomendacion.motivo.isNotBlank()) " · ${recomendacion.motivo}" else ""
            val mensaje = if (aprobado) {
                "Aprobado por modelo IA · Afinidad ${recomendacion.scoreAfinidad.toInt()}/100$detalle"
            } else {
                "Rechazado por modelo IA · Afinidad ${recomendacion.scoreAfinidad.toInt()}/100$detalle"
            }
            return copy(esSolvente = aprobado, mensajeSolvencia = mensaje)
        }

        // Respaldo cuando el modelo IA no está disponible
        val ratio = inquilino.sueldo / renta.coerceAtLeast(1.0)
        val esAptoFallback = ratio >= 1.5
        val mensajeFallback = "Evaluación de respaldo (sin conexión a IA) · Relación ingreso/renta: ${String.format("%.1f", ratio)}x"
        return copy(esSolvente = esAptoFallback, mensajeSolvencia = mensajeFallback)
    }

    fun onInquilinoSeleccionado(inquilino: Inquilino) {
        val disponibles = _uiState.value.listaUnidadesDisponibles
        if (disponibles.isEmpty()) {
            // Las unidades aún cargan: al llegar, cargarDatosFormulario vuelve a pedir la recomendación
            _uiState.update { it.copy(inquilinoSeleccionado = inquilino) }
            return
        }
        _uiState.update {
            it.copy(
                inquilinoSeleccionado = inquilino,
                cargandoRecomendaciones = true,
                avisoRecomendacion = null
            )
        }

        viewModelScope.launch {
            val request = RecomendacionRequestDto(
                inquilino = InquilinoRecomendacionDto(
                    sueldo = inquilino.sueldo,
                    edad = inquilino.edad
                ),
                unidades = disponibles.map { (inmueble, unidad) ->
                    UnidadRecomendacionInputDto(
                        id = unidad.id,
                        precioRenta = unidad.precioRenta,
                        piso = unidad.piso,
                        numeroUnidad = unidad.numeroUnidad,
                        distrito = inmueble.distrito,
                        numeroPisos = inmueble.numeroPisos,
                        unidadesPorPiso = inmueble.unidadesPorPiso
                    )
                }
            )

            // Con el servicio dormido puede tardar ~1 min: se espera poco y, si no responde, rige el respaldo local.
            val respuestas: List<UnidadRecomendadaDto>? = try {
                withTimeoutOrNull(TIEMPO_MAX_IA_MS) { recomendacionApi.recomendarUnidades(request) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("RecomendacionIA", "Fallo al llamar API", e)
                null
            }
            if (respuestas == null) {
                android.util.Log.w("RecomendacionIA", "Sin respuesta de la IA: se usa la evaluación de respaldo")
            }

            _uiState.update { estado ->
                // Si mientras tanto se eligió a otro inquilino, esta respuesta ya no aplica
                if (estado.inquilinoSeleccionado?.idInquilino != inquilino.idInquilino) return@update estado
                estado.copy(
                    listaUnidadesDisponibles = ordenarUnidades(
                        estado.listaUnidadesDisponibles, inquilino, respuestas.orEmpty()
                    ),
                    recomendaciones = respuestas.orEmpty(),
                    cargandoRecomendaciones = false
                ).conSolvenciaEvaluada()
            }
        }
    }
    fun registrarContrato() {
        val actual = _uiState.value
        val inquilino = actual.inquilinoSeleccionado
        val inmueble = actual.inmuebleSeleccionado
        val unidad = actual.unidadSeleccionada

        if (inquilino == null || inmueble == null || unidad == null) {
            mostrarError("Debe seleccionar un inquilino y una unidad.")
            return
        }
        if (actual.esSolvente != true) {
            mostrarError("No se puede registrar el contrato: El inquilino no cuenta con solvencia aprobada.")
            return
        }
        if (actual.fechaInicio.isBlank() || actual.fechaFin.isBlank()) {
            mostrarError("Las fechas de inicio y fin son obligatorias.")
            return
        }

        val inicio = runCatching { LocalDate.parse(actual.fechaInicio) }.getOrNull()
        val fin = runCatching { LocalDate.parse(actual.fechaFin) }.getOrNull()

        if (inicio == null || fin == null) {
            mostrarError("Formato de fecha inválido.")
            return
        }
        if (inicio.isBefore(LocalDate.now())) {
            mostrarError("La fecha de inicio no puede ser anterior a la fecha actual.")
            return
        }
        if (!fin.isAfter(inicio)) {
            mostrarError("La fecha de fin debe ser posterior a la fecha de inicio.")
            return
        }
        if (fin.isBefore(inicio.plusMonths(DURACION_MINIMA_MESES))) {
            mostrarError("El contrato debe tener una duración mínima de $DURACION_MINIMA_MESES meses.")
            return
        }

        viewModelScope.launch {
            iniciarOperacion()

            val nuevoContrato = Contrato(
                inmuebleId = inmueble.idInmueble,
                direccionInmueble = inmueble.direccion,
                distritoInmueble = inmueble.distrito,
                unidadId = unidad.id,
                nombreUnidad = unidad.nombreFormateado,
                inquilinoId = inquilino.idInquilino,
                nombreInquilino = inquilino.nombre,
                dniInquilino = inquilino.dni,
                precioRentaAcordado = unidad.precioRenta,
                ingresoMensualInquilino = inquilino.sueldo,
                fechaInicio = actual.fechaInicio,
                fechaFin = actual.fechaFin
            )

            contratoRepository.registrarContrato(nuevoContrato)
                .onSuccess {
                    _uiState.update { estado ->
                        estado.copy(
                            isLoading = false,
                            successMessage = "Contrato registrado con éxito.",
                            inquilinoSeleccionado = null,
                            inmuebleSeleccionado = null,
                            unidadSeleccionada = null,
                            fechaInicio = "",
                            fechaFin = "",
                            esSolvente = null,
                            mensajeSolvencia = ""
                        )
                    }
                    cargarDatosIniciales()
                }
                .onFailure { error -> fallo(error.message ?: "Error al registrar el contrato.") }
        }
    }

    fun finalizarContrato(idContrato: String, inmuebleId: String, unidadId: String) {
        viewModelScope.launch {
            iniciarOperacion()
            contratoRepository.finalizarContrato(idContrato, inmuebleId, unidadId)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            successMessage = "Contrato finalizado y unidad liberada correctamente."
                        )
                    }
                    cargarDatosIniciales()
                }
                .onFailure { error -> fallo(error.message ?: "Error al finalizar el contrato.") }
        }
    }

    fun limpiarMensajes() {
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }
    }

    private companion object {
        const val TIEMPO_MAX_IA_MS = 15_000L
        const val REFRESCO_PRECARGA_MS = 2 * 60 * 1000L
        const val REPETIR_DESPERTAR_MS = 10 * 60 * 1000L
    }
}