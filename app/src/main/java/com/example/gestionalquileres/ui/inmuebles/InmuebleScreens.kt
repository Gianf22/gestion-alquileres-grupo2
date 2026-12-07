package com.example.gestionalquileres.ui.inmuebles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import com.example.gestionalquileres.ui.common.accionOcultandoTeclado
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.gestionalquileres.domain.model.Inmueble
import com.example.gestionalquileres.ui.common.AppTopBar
import com.example.gestionalquileres.ui.common.BotonSincronizar
import com.example.gestionalquileres.ui.common.PieDePaginacion
import com.example.gestionalquileres.ui.common.rememberVersionDatos
import com.example.gestionalquileres.ui.navigation.OcultarBarraMientras

// Pantalla principal: decide qué se muestra (listado, formulario, edición o detalle)
@Composable
fun InmuebleScreen(
    viewModel: InmuebleViewModel,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val detalle = uiState.inmuebleEnDetalle
    val enEdicion = uiState.inmuebleSeleccionado
    val enSubpantalla = detalle != null || enEdicion != null || uiState.mostrandoFormularioRegistro

    val versionDatos = rememberVersionDatos()
    LaunchedEffect(versionDatos) { viewModel.cargarPrimeraPagina() }

    // Muestra errores/éxitos como Snackbar y los limpia
    LaunchedEffect(uiState.errorMessage, uiState.successMessage) {
        val mensaje = uiState.errorMessage ?: uiState.successMessage
        if (mensaje != null) {
            snackbarHostState.showSnackbar(mensaje)
            viewModel.limpiarMensajes()
        }
    }

    val volver: () -> Unit = {
        if (enSubpantalla) viewModel.volverAlListado() else onVolver()
    }

    BackHandler(onBack = volver)
    OcultarBarraMientras(enSubpantalla)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                titulo = when {
                    detalle != null -> detalle.distrito
                    uiState.mostrandoFormularioRegistro -> "Registrar Inmueble"
                    enEdicion != null -> "Modificar Inmueble"
                    else -> "Lista de Inmuebles"
                },
                subtitulo = detalle?.let { "${it.direccion} ${it.numeroDireccion}" },
                actions = { if (!enSubpantalla) BotonSincronizar() },
                onVolver = if (enSubpantalla) volver else null
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!enSubpantalla) {
                FloatingActionButton(onClick = { viewModel.mostrarFormularioRegistro(true) }) {
                    Icon(Icons.Default.Add, contentDescription = "Nuevo inmueble")
                }
            }
        }
    ) { paddingValues ->
        Box(Modifier.fillMaxSize().padding(paddingValues)) {
            when {
                detalle != null -> DetalleInmuebleScreen(
                    unidades = uiState.unidadesAlquilables,
                    cargando = uiState.cargandoUnidades,
                    onActualizarPrecio = { unidadId, precio ->
                        viewModel.actualizarPrecioUnidad(detalle.idInmueble, unidadId, precio)
                    }
                )

                uiState.mostrandoFormularioRegistro -> RegistrarInmuebleScreen(
                    onGuardar = viewModel::registrar,
                    onCancelar = viewModel::volverAlListado,
                    guardando = uiState.isLoading
                )

                enEdicion != null -> EditarInmuebleScreen(
                    inmueble = enEdicion,
                    onGuardar = viewModel::actualizar,
                    onCancelar = viewModel::volverAlListado,
                    guardando = uiState.isLoading
                )

                else -> ListadoInmuebles(
                    uiState = uiState,
                    onTipoBusqueda = viewModel::actualizarTipoBusqueda,
                    onTextoBusqueda = viewModel::actualizarTextoBusqueda,
                    onBuscar = viewModel::buscar,
                    onMostrarTodos = viewModel::mostrarTodos,
                    onCargarMas = viewModel::cargarMas,
                    onVerDetalle = viewModel::verDetalle,
                    onModificar = viewModel::seleccionarInmuebleParaEditar,
                    onDarDeBaja = viewModel::seleccionarInmuebleParaBaja,
                    onSeleccionarFoto = viewModel::alSeleccionarFotoMiniatura
                )
            }
        }
    }

    // Diálogo: dar de baja
    uiState.inmuebleDarDeBaja?.let { inmueble ->
        AlertDialog(
            onDismissRequest = { viewModel.seleccionarInmuebleParaBaja(null) },
            title = { Text("Dar de baja") },
            text = { Text("¿Deseas dar de baja el inmueble ${inmueble.direccion} ${inmueble.numeroDireccion}?") },
            confirmButton = {
                TextButton(onClick = { viewModel.darDeBaja(inmueble.idInmueble) }) {
                    Text("Sí", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.seleccionarInmuebleParaBaja(null) }) { Text("No") }
            }
        )
    }

    // Diálogo: reactivar un inmueble que estaba en el historial
    uiState.inmuebleInactivoDetectado?.let { inactivo ->
        AlertDialog(
            onDismissRequest = viewModel::cancelarReactivacion,
            title = { Text("Inmueble encontrado en el historial") },
            text = {
                Text(
                    "Ya existe un inmueble dado de baja en ${inactivo.direccion} " +
                            "${inactivo.numeroDireccion} (${inactivo.distrito}).\n\n" +
                            "Se restaurará con sus ${inactivo.numeroPisos} pisos × " +
                            "${inactivo.unidadesPorPiso} unidades y los precios que tenía. " +
                            "La cantidad de pisos y unidades no se modifica; solo se actualizan " +
                            "dirección, código postal y fotografía con lo que ingresaste.\n\n" +
                            "¿Deseas reactivarlo?"
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.reactivarInmueble(inactivo) }) { Text("Reactivar") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelarReactivacion) { Text("Cancelar") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListadoInmuebles(
    uiState: InmuebleUiState,
    onTipoBusqueda: (TipoBusqueda) -> Unit,
    onTextoBusqueda: (String) -> Unit,
    onBuscar: () -> Unit,
    onMostrarTodos: () -> Unit,
    onCargarMas: () -> Unit,
    onVerDetalle: (Inmueble) -> Unit,
    onModificar: (Inmueble) -> Unit,
    onDarDeBaja: (Inmueble) -> Unit,
    onSeleccionarFoto: (Inmueble) -> Unit
) {
    val buscar = accionOcultandoTeclado(onBuscar)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Tipo de búsqueda
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TipoBusqueda.values().forEach { tipo ->
                FilterChip(
                    selected = uiState.tipoBusqueda == tipo,
                    onClick = { onTipoBusqueda(tipo) },
                    label = { Text(tipo.etiqueta) }
                )
            }
        }

        // Campo de búsqueda
        OutlinedTextField(
            value = uiState.textoBusqueda,
            onValueChange = onTextoBusqueda,
            placeholder = { Text("Buscar por ${uiState.tipoBusqueda.etiqueta}...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Buscar") },
            shape = RoundedCornerShape(24.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { buscar() }),
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = buscar) { Text("Buscar") }
            OutlinedButton(onClick = accionOcultandoTeclado(onMostrarTodos)) { Text("Mostrar todos") }
        }

        Spacer(Modifier.size(8.dp))

        val visibles = remember(uiState.inmuebles, uiState.filtroAplicado, uiState.tipoFiltroAplicado) {
            uiState.inmueblesVisibles
        }

        // El botón solo aparece sin búsqueda activa (al buscar se cargan todas las páginas solas)
        val mostrarPie = uiState.cargandoMas || (uiState.hayMas && uiState.filtroAplicado.isBlank())

        when {
            uiState.isLoading || (visibles.isEmpty() && uiState.cargandoMas) ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

            visibles.isEmpty() -> Text(
                if (uiState.filtroAplicado.isBlank()) "No hay inmuebles registrados."
                else "No se encontraron inmuebles para \"${uiState.filtroAplicado}\"."
            )

            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 80.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(visibles, key = { it.idInmueble }) { inmueble ->
                    InmuebleCard(
                        inmueble = inmueble,
                        onModificar = onModificar,
                        onDarDeBaja = onDarDeBaja,
                        onVerDetalle = onVerDetalle,
                        onSeleccionarFoto = onSeleccionarFoto
                    )
                }
                if (mostrarPie) {
                    item(key = "pie-paginacion") {
                        PieDePaginacion(cargando = uiState.cargandoMas, onCargarMas = onCargarMas)
                    }
                }
            }
        }
    }
}