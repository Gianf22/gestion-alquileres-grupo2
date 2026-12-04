package com.example.gestionalquileres.domain.model

data class MensajeAsistente(
    val id: Long,
    val texto: String,
    val esUsuario: Boolean
)

data class AsistenteUiState(
    val mensajes: List<MensajeAsistente> = listOf(
        MensajeAsistente(
            id = 1L,
            texto = "¡Hola! Soy tu asistente virtual para la gestión de alquileres. ¿En qué puedo ayudarte hoy?",
            esUsuario = false
        )
    ),
    val entrada: String = "",
    val cargando: Boolean = false,
    val sugerencias: List<String> = listOf(
        "¿Cómo se evalúa la solvencia?",
        "¿Cómo funciona el escaneo de DNI?",
        "¿Qué pasa si reactivo un inquilino?",
        "¿Cómo gestionar los recibos?"
    )
)