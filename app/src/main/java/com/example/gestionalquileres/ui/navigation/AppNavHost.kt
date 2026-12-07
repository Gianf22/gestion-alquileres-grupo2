package com.example.gestionalquileres.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.gestionalquileres.ui.home.PerfilScreen
import androidx.lifecycle.ViewModel
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.navigation.compose.currentBackStackEntryAsState
import com.example.gestionalquileres.ui.common.BarraNavegacionCurva
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.gestionalquileres.BuildConfig
import com.example.gestionalquileres.data.chat.GeminiAsistenteService
import com.example.gestionalquileres.domain.model.AppUser
import com.example.gestionalquileres.domain.model.UserRole
import com.example.gestionalquileres.notificaciones.DestinoNotificacion
import com.example.gestionalquileres.ui.asistente.AsistenteScreen
import com.example.gestionalquileres.ui.asistente.AsistenteViewModel
import com.example.gestionalquileres.ui.contrato.ContratoScreen
import com.example.gestionalquileres.ui.dashboard.DashboardScreen
import com.example.gestionalquileres.ui.home.HomeScreen
import com.example.gestionalquileres.ui.inmuebles.InmuebleScreen
import com.example.gestionalquileres.ui.inquilinos.InquilinoScreen
import com.example.gestionalquileres.ui.recibos.ReciboScreen
import com.example.gestionalquileres.ui.asistente.AsistenteHistorialStore
/**
- Grafo de navegación de la parte autenticada.
- Cada pantalla obtiene su ViewModel con hiltViewModel(), ligado a su entrada del back stack:
- se crea al entrar y se destruye al salir.
 */
@Composable
fun AppNavHost(
    user: AppUser,
    onLogout: () -> Unit
) {
    val navController = rememberNavController()
    val esAdmin = user.role == UserRole.ADMIN.name

    // Cierra sesión limpiando también el historial del asistente (la usan Inicio y Perfil)
    val cerrarSesion: () -> Unit = {
        AsistenteHistorialStore.limpiar()
        onLogout()
    }

    val destinoPendiente by DestinoNotificacion.pendiente.collectAsState()
    LaunchedEffect(destinoPendiente) {
        val destino = destinoPendiente ?: return@LaunchedEffect
        val permitidas = if (esAdmin) {
            setOf(Rutas.INQUILINOS, Rutas.INMUEBLES, Rutas.CONTRATOS, Rutas.CHATBOT)
        } else {
            setOf(Rutas.RECIBOS, Rutas.DASHBOARD, Rutas.CHATBOT)
        }
        if (destino in permitidas) navController.irATab(destino)
        DestinoNotificacion.consumir()
    }

    // Ruta visible ahora y pestañas del rol (para la barra inferior)
    val entradaActual by navController.currentBackStackEntryAsState()
    val rutaActual = entradaActual?.destination?.route
    val destinosBarra = remember(esAdmin) { DestinosBarra.paraRol(esAdmin) }

    // Teclado abierto: se detecta con derivedStateOf para no recomponer en cada fotograma de la animación
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val tecladoVisible by remember { derivedStateOf { ime.getBottom(density) > 0 } }

    val mostrarBarra = DestinosBarra.esRutaDeBarra(rutaActual, esAdmin) &&
            !BarraNavegacionEstado.oculta &&
            !tecladoVisible

    Scaffold(
        bottomBar = {
            if (mostrarBarra) {
                BarraNavegacionCurva(
                    destinos = destinosBarra,
                    rutaActual = rutaActual,
                    onSeleccionar = { destino -> navController.irATab(destino.ruta) }
                )
            }
        }
    ) { innerPadding ->
        // Alto que ocupa la barra (incluye la zona del gesto del sistema)
        val altoBarra = innerPadding.calculateBottomPadding()
        val paddingInferior = PaddingValues(bottom = altoBarra)

        NavHost(navController = navController, startDestination = Rutas.HOME) {

            composable(Rutas.HOME) {
                HomeScreen(
                    user = user,
                    onLogout = cerrarSesion,
                    onIrA = { ruta -> navController.irATab(ruta) },
                    paddingInferior = altoBarra
                )
            }

            if (esAdmin) {
                composable(Rutas.INQUILINOS) {
                    ConBarra(paddingInferior) {
                        InquilinoScreen(viewModel = hiltViewModel(), onVolver = { navController.volver() })
                    }
                }
                composable(Rutas.INMUEBLES) {
                    ConBarra(paddingInferior) {
                        InmuebleScreen(viewModel = hiltViewModel(), onVolver = { navController.volver() })
                    }
                }
                composable(Rutas.CONTRATOS) {
                    ConBarra(paddingInferior) {
                        ContratoScreen(viewModel = hiltViewModel(), onVolver = { navController.volver() })
                    }
                }
            } else {
                composable(Rutas.RECIBOS) {
                    ConBarra(paddingInferior) {
                        ReciboScreen(viewModel = hiltViewModel(), onVolver = { navController.volver() })
                    }
                }
                composable(Rutas.DASHBOARD) {
                    ConBarra(paddingInferior) {
                        DashboardScreen(viewModel = hiltViewModel(), onVolver = { navController.volver() })
                    }
                }
                composable(Rutas.PERFIL) {
                    PerfilScreen(
                        user = user,
                        onLogout = cerrarSesion,
                        paddingInferior = altoBarra
                    )
                }
            }

            composable(Rutas.CHATBOT) {
                val geminiService = remember {
                    GeminiAsistenteService(apiKey = BuildConfig.GEMINI_API_KEY)
                }
                val asistenteViewModel: AsistenteViewModel = viewModel(
                    factory = object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T {
                            return AsistenteViewModel(geminiService) as T
                        }
                    }
                )
                ConBarra(paddingInferior) {
                    AsistenteScreen(
                        viewModel = asistenteViewModel,
                        onVolver = { navController.volver() }
                    )
                }
            }
        }
    }
}

/**
 * Navegación entre pestañas de la barra inferior: mantiene la pila en Inicio + pestaña actual
 * y conserva el estado (filtros, scroll) de cada pestaña al volver a ella.
 */
private fun NavHostController.irATab(ruta: String) =
    navigate(ruta) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

/** Evita vaciar el back stack si "volver" se dispara dos veces seguidas. */
private fun NavHostController.volver() {
    if (previousBackStackEntry != null) popBackStack()
}

/**
 * Envuelve una pantalla con su propio Scaffold: la sube por encima de la barra inferior
 * y avisa de que ese espacio ya está consumido (evita doble margen en el Scaffold interno).
 */
@Composable
private fun ConBarra(padding: PaddingValues, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .consumeWindowInsets(padding)
    ) {
        content()
    }
}