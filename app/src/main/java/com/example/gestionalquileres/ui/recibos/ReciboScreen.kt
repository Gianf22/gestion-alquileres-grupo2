package com.example.gestionalquileres.ui.recibos

// Imports de Compose, Material 3, navegación hacia atrás y utilidades del módulo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.gestionalquileres.ui.common.AppTopBar
import com.example.gestionalquileres.ui.common.PieDePaginacion
import com.example.gestionalquileres.ui.navigation.OcultarBarraMientras
import com.example.gestionalquileres.util.ReciboPdfAcciones

/**
 * Pantalla contenedora principal de Recibos.
 * Alterna entre el listado de recibos y el formulario para generar uno nuevo,
 * escuchando el estado reactivo de [ReciboViewModel].
 */
@Composable
fun ReciboScreen(
    viewModel: ReciboViewModel,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState() // Suscribe la pantalla al estado del ViewModel para que se redibuje cuando cambie.
    val snackbarHostState = remember { SnackbarHostState() } // definimos este controlador para que muestren mensajes o advertencias
    //remenber redibuja cada vez la ui
    val enSubpantalla = uiState.mostrandoFormularioRegistro // Guarda si actualmente está abierta la vista para crear un recibo.

    LaunchedEffect(Unit) { viewModel.cargarHistorialRecibos() }

    // Muestra errores/éxitos como Snackbar y los limpia
    LaunchedEffect(uiState.errorMessage, uiState.successMessage) {
        val mensaje = uiState.errorMessage ?: uiState.successMessage
        if (mensaje != null) {
            snackbarHostState.showSnackbar(mensaje)
            viewModel.limpiarMensajes()
        }
    }

    val volver: () -> Unit = { // Define la acción de retroceso según en qué vista te encuentres.
        if (enSubpantalla) viewModel.volverAlListado() else onVolver() // Si estás creando un recibo, regresa al listado; si no, sale de recibos.
    }

    BackHandler(onBack = volver) // Intercepta el botón o gesto atrás del teléfono para ejecutar `volver`.
    OcultarBarraMientras(enSubpantalla)

    Scaffold( // Arma la estructura base de la pantalla (barra superior, Snackbar, botón flotante y contenido).
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                titulo = if (enSubpantalla) "Generar Nuevo Recibo" else "Gestión de Recibos", // Cambia el título de la barra superior según estés en el formulario o en el listado.
                onVolver = if (enSubpantalla) volver else null
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!enSubpantalla) { // Oculta el botón "+" cuando ya estás dentro del formulario de registro.
                FloatingActionButton(onClick = {
                    viewModel.limpiarMensajes() // Borra mensajes anteriores antes de abrir el formulario.
                    viewModel.mostrarFormularioRegistro(true) // Cambia el estado para mostrar el formulario de nuevo recibo.
                }) {
                    Icon(Icons.Default.Add, contentDescription = "Nuevo recibo") // Dibuja el ícono "+" dentro del botón flotante.
                }
            }
        }
    ) { paddingValues -> // Recibe los espacios calculados por el Scaffold (por ejemplo, debajo de la barra superior).
        Box(Modifier
            .fillMaxSize()
            .padding(paddingValues)) {
            if (enSubpantalla) {
                RegistrarReciboScreen( // Muestra la vista del formulario para crear un nuevo recibo.
                    uiState = uiState,
                    onCargarContratos = viewModel::cargarContratos, // Pide al ViewModel los contratos disponibles para el formulario.
                    onGuardar = viewModel::generarRecibo, // Envía al ViewModel los datos para generar el recibo.
                    onCancelar = viewModel::volverAlListado // Cierra el formulario y regresa al listado sin guardar.
                )
            } else {
                ListadoRecibos(uiState = uiState, viewModel = viewModel)
            }
        }
    }
}

/**
 * Renderiza la sección de filtros y la lista desplazable (LazyColumn) de recibos,
 * incluyendo carga inicial, estado vacío, acciones por tarjeta y paginación.
 */
@Composable
private fun ListadoRecibos(
    uiState: ReciboUiState,
    viewModel: ReciboViewModel
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, top = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FiltrosRecibos(
            uiState = uiState,
            onTextoNumero = viewModel::actualizarTextoBusqueda,
            onBuscarNumero = viewModel::buscarPorNumero,
            onAbrirContratos = viewModel::cargarContratos, // NUEVO: carga contratos al abrir el selector de contrato.
            onContrato = viewModel::filtrarPorContrato, // NUEVO: aplica el filtro por contrato elegido.
            onEstado = viewModel::filtrarPorEstado, // NUEVO: filtra recibos por estado (Todos / Pendientes / Pagados).
            onFechas = viewModel::filtrarPorFechas, // NUEVO: filtra recibos por rango de fechas (Desde / Hasta).
            onLimpiar = viewModel::limpiarFiltros // NUEVO: limpia todos los filtros activos.
        )

        if (uiState.isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        } else if (uiState.recibos.isEmpty()) {
            Text(if (uiState.filtro.estaActivo) "No hay recibos con esos filtros." else "No hay recibos generados aún.")
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 88.dp) // evita que el FAB tape la última tarjeta
            ) {
                items(uiState.recibos, key = { it.idRecibo }) { recibo ->
                    ReciboCard(
                        recibo = recibo,
                        actualizando = uiState.idReciboActualizando == recibo.idRecibo, // NUEVO: indica si este recibo está cambiando de estado.
                        onCambiarEstado = { viewModel.cambiarEstadoPago(recibo) }, // NUEVO: marca/cambia el estado de pago del recibo.
                        onVerPdf = { ReciboPdfAcciones.visualizar(context, recibo) }, // NUEVO: abre/visualiza el PDF del recibo.
                        onCompartirPdf = { ReciboPdfAcciones.compartir(context, recibo) } // NUEVO: comparte el PDF del recibo.
                    )
                }
                if (uiState.hayMas || uiState.cargandoMas) { // NUEVO: muestra el pie solo si hay más páginas o se está cargando otra.
                    item(key = "pie-paginacion") { // NUEVO: ítem final de la lista para la paginación.
                        PieDePaginacion(cargando = uiState.cargandoMas, onCargarMas = viewModel::cargarMasRecibos) // NUEVO: muestra spinner o dispara cargar más recibos.
                    }
                }
            }
        }
    }
}