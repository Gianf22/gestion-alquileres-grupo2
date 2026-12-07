package com.example.gestionalquileres.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Estado compartido: ¿alguna pantalla pidió ocultar la barra inferior? */
object BarraNavegacionEstado {
    var oculta by mutableStateOf(false)
        internal set
}

/**
 * Oculta la barra inferior mientras [condicion] sea true (formulario, edición, detalle).
 * Al salir de la pantalla, la barra se restaura automáticamente.
 */
@Composable
fun OcultarBarraMientras(condicion: Boolean) {
    DisposableEffect(condicion) {
        BarraNavegacionEstado.oculta = condicion
        onDispose { BarraNavegacionEstado.oculta = false }
    }
}