package com.example.gestionalquileres.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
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

    val destinoPendiente by DestinoNotificacion.pendiente.collectAsState()
    LaunchedEffect(destinoPendiente) {
        val destino = destinoPendiente ?: return@LaunchedEffect
        val permitidas = if (esAdmin) {
            setOf(Rutas.INQUILINOS, Rutas.INMUEBLES, Rutas.CONTRATOS, Rutas.CHATBOT)
        } else {
            setOf(Rutas.RECIBOS, Rutas.DASHBOARD, Rutas.CHATBOT)
        }
        if (destino in permitidas) navController.irA(destino)
        DestinoNotificacion.consumir()
    }

    NavHost(navController = navController, startDestination = Rutas.HOME) {

        composable(Rutas.HOME) {
            HomeScreen(
                user = user,
                onLogout = {
                    AsistenteHistorialStore.limpiar()
                    onLogout()
                },
                onIrInquilinos = { navController.irA(Rutas.INQUILINOS) },
                onIrInmuebles = { navController.irA(Rutas.INMUEBLES) },
                onIrContratos = { navController.irA(Rutas.CONTRATOS) },
                onIrRecibos = { navController.irA(Rutas.RECIBOS) },
                onIrDashboard = { navController.irA(Rutas.DASHBOARD) },
                onIrChabot = { navController.irA(Rutas.CHATBOT) }
            )
        }

        if (esAdmin) {
            composable(Rutas.INQUILINOS) {
                InquilinoScreen(viewModel = hiltViewModel(), onVolver = { navController.volver() })
            }
            composable(Rutas.INMUEBLES) {
                InmuebleScreen(viewModel = hiltViewModel(), onVolver = { navController.volver() })
            }
            composable(Rutas.CONTRATOS) {
                ContratoScreen(viewModel = hiltViewModel(), onVolver = { navController.volver() })
            }

        } else {
            composable(Rutas.RECIBOS) {
                ReciboScreen(viewModel = hiltViewModel(), onVolver = { navController.volver() })
            }
            composable(Rutas.DASHBOARD) {
                DashboardScreen(viewModel = hiltViewModel(), onVolver = { navController.volver() })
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
            AsistenteScreen(
                viewModel = asistenteViewModel,
                onVolver = { navController.volver() }
            )
        }
    }
}

/** Evita duplicar la pantalla si el usuario toca el botón dos veces. */
private fun NavHostController.irA(ruta: String) =
    navigate(ruta) { launchSingleTop = true }

/** Evita vaciar el back stack si "volver" se dispara dos veces seguidas. */
private fun NavHostController.volver() {
    if (previousBackStackEntry != null) popBackStack()
}