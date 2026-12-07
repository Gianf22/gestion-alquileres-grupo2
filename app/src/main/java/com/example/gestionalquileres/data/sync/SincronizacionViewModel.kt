package com.example.gestionalquileres.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gestionalquileres.data.sync.SincronizadorDatos
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SincronizacionViewModel @Inject constructor(
    private val sincronizador: SincronizadorDatos
) : ViewModel() {

    val sincronizando: StateFlow<Boolean> = sincronizador.sincronizando
    val version: StateFlow<Int> = sincronizador.version

    private val _mensajes = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val mensajes: SharedFlow<String> = _mensajes.asSharedFlow()

    /** Sincronización pedida por el usuario (botón o pull-to-refresh). */
    fun sincronizar() {
        viewModelScope.launch {
            sincronizador.sincronizar(forzar = true)
                .onSuccess { _mensajes.tryEmit("Datos actualizados") }
                .onFailure { _mensajes.tryEmit(it.message ?: "No se pudo sincronizar") }
        }
    }
}