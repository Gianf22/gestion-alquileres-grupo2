package com.example.gestionalquileres.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.ui.graphics.vector.ImageVector

/** Una pestaña de la barra inferior. */
data class DestinoBarra(
    val ruta: String,
    val etiqueta: String,
    val icono: ImageVector,
    val esCentral: Boolean = false   // true = botón flotante del centro
)

/** Pestañas de la barra inferior para cada rol (siempre 5, el centro es el índice 2). */
object DestinosBarra {

    private val inicio = DestinoBarra(Rutas.HOME, "Inicio", Icons.Default.Home)
    private val asistente = DestinoBarra(
        ruta = Rutas.CHATBOT,
        etiqueta = "Asistente",
        icono = Icons.Default.Face,
        esCentral = true
    )

    // Admin
    private val inquilinos = DestinoBarra(Rutas.INQUILINOS, "Inquilinos", Icons.Default.Person)
    private val inmuebles = DestinoBarra(Rutas.INMUEBLES, "Inmuebles", Icons.Default.Place)
    private val contratos = DestinoBarra(Rutas.CONTRATOS, "Contratos", Icons.Default.DateRange)

    // Secretario
    private val recibos = DestinoBarra(Rutas.RECIBOS, "Recibos", Icons.Default.List)
    private val dashboard = DestinoBarra(Rutas.DASHBOARD, "Dashboard", Icons.Default.Info)
    private val perfil = DestinoBarra(Rutas.PERFIL, "Perfil", Icons.Default.AccountCircle)

    val admin: List<DestinoBarra> = listOf(inicio, inquilinos, asistente, inmuebles, contratos)
    val secretario: List<DestinoBarra> = listOf(inicio, recibos, asistente, dashboard, perfil)

    /** Devuelve las pestañas según el rol. */
    fun paraRol(esAdmin: Boolean): List<DestinoBarra> = if (esAdmin) admin else secretario

    /** ¿Esta ruta es una pestaña de la barra? Se usará para mostrar u ocultar la barra. */
    fun esRutaDeBarra(ruta: String?, esAdmin: Boolean): Boolean =
        paraRol(esAdmin).any { it.ruta == ruta }
}