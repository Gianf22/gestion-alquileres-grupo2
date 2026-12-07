package com.example.gestionalquileres.ui.asistente

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gestionalquileres.data.chat.GeminiAsistenteService
import com.example.gestionalquileres.domain.model.AsistenteUiState
import com.example.gestionalquileres.domain.model.MensajeAsistente
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AsistenteViewModel(
    private val geminiService: GeminiAsistenteService
) : ViewModel() {

    private val _estadoLocal = MutableStateFlow(EstadoEntradaAsistente())

    val uiState: StateFlow<AsistenteUiState> = combine(
        AsistenteHistorialStore.mensajes,
        _estadoLocal
    ) { mensajes, local ->
        AsistenteUiState(
            mensajes = mensajes,
            entrada = local.entrada,
            cargando = local.cargando
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AsistenteUiState(mensajes = AsistenteHistorialStore.mensajes.value)
    )

    private var siguienteId: Long
        get() = ((AsistenteHistorialStore.mensajes.value.maxOfOrNull { it.id } ?: 1L) + 1L)
        set(_) {}

    fun actualizarEntrada(texto: String) {
        _estadoLocal.update { it.copy(entrada = texto) }
    }

    fun enviarMensaje(textoPersonalizado: String? = null) {
        val textoAEnviar = (textoPersonalizado ?: uiState.value.entrada).trim()
        if (textoAEnviar.isEmpty() || uiState.value.cargando) return

        val nuevoMensajeUsuario = MensajeAsistente(
            id = siguienteId,
            texto = textoAEnviar,
            esUsuario = true
        )

        AsistenteHistorialStore.agregarMensaje(nuevoMensajeUsuario)
        val historialParaEnviar = AsistenteHistorialStore.mensajes.value

        _estadoLocal.update { local ->
            local.copy(
                entrada = if (textoPersonalizado == null) "" else local.entrada,
                cargando = true
            )
        }

        viewModelScope.launch {
            val resultado = geminiService.generarRespuesta(historialParaEnviar)

            val textoRespuesta = resultado.getOrElse { error ->
                Log.e("AsistenteVM", "Fallo al consultar Gemini: ${error.message}", error)
                "No pude conectarme con el servicio de IA en este momento. Verifica tu conexión a internet o la configuración de tu clave API e inténtalo de nuevo."
            }

            AsistenteHistorialStore.agregarMensaje(
                MensajeAsistente(
                    id = siguienteId,
                    texto = textoRespuesta,
                    esUsuario = false
                )
            )

            _estadoLocal.update { it.copy(cargando = false) }
        }
    }

    fun limpiarHistorialSesion() {
        AsistenteHistorialStore.limpiar()
    }

    private data class EstadoEntradaAsistente(
        val entrada: String = "",
        val cargando: Boolean = false
    )
}