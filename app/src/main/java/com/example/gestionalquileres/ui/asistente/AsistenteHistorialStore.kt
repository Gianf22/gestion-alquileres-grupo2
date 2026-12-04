package com.example.gestionalquileres.ui.asistente

import com.example.gestionalquileres.domain.model.MensajeAsistente
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object AsistenteHistorialStore {
    private const val MAX_CONVERSACIONES = 6

    private val saludoInicial = MensajeAsistente(
        id = 1L,
        texto = "¡Hola! Soy tu asistente virtual para la gestión de alquileres. ¿En qué puedo ayudarte hoy?",
        esUsuario = false
    )

    private val _mensajes = MutableStateFlow(listOf(saludoInicial))
    val mensajes: StateFlow<List<MensajeAsistente>> = _mensajes.asStateFlow()

    fun agregarMensaje(mensaje: MensajeAsistente) {
        _mensajes.update { actuales ->
            val base = if (actuales.isEmpty()) listOf(saludoInicial) else actuales
            recortarUltimasConversaciones(base + mensaje)
        }
    }

    fun limpiar() {
        _mensajes.value = listOf(saludoInicial)
    }

    /**
     * Conserva el saludo inicial (id = 1L) y como máximo las últimas 6 conversaciones
     * (hasta 6 mensajes de usuario + sus respuestas).
     */
    private fun recortarUltimasConversaciones(lista: List<MensajeAsistente>): List<MensajeAsistente> {
        val saludo = lista.firstOrNull { it.id == 1L } ?: saludoInicial
        val conversacion = lista.filter { it.id != 1L }

        val indicesUsuario = conversacion.indices.filter { conversacion[it].esUsuario }
        if (indicesUsuario.size <= MAX_CONVERSACIONES) {
            return listOf(saludo) + conversacion
        }

        val indiceCorte = indicesUsuario[indicesUsuario.size - MAX_CONVERSACIONES]
        return listOf(saludo) + conversacion.subList(indiceCorte, conversacion.size)
    }
}