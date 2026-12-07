package com.example.gestionalquileres.ui.recibos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.gestionalquileres.domain.model.EstadoPago
import com.example.gestionalquileres.domain.model.etiqueta
import com.example.gestionalquileres.ui.common.CampoFecha
import com.example.gestionalquileres.ui.common.accionOcultandoTeclado
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FiltrosRecibos(
    uiState: ReciboUiState, // Estado actual de recibos, búsqueda, contratos y filtros.
    onTextoNumero: (String) -> Unit, // Callback que envía cada cambio de texto del campo de búsqueda.
    onBuscarNumero: () -> Unit, // Callback que ejecuta la búsqueda cuando se presiona buscar en el teclado.
    onAbrirContratos: () -> Unit, // Callback que solicita cargar los contratos disponibles al desplegar el menú.
    onContrato: (String?) -> Unit, // Callback que aplica el filtro por ID de contrato (o `null` para todos).
    onEstado: (EstadoPago?) -> Unit, // Callback que filtra según el estado de pago seleccionado.
    onFechas: (desde: String?, hasta: String?) -> Unit, // Callback que envía el rango de fechas actualizado (`desde` y `hasta`).
    onLimpiar: () -> Unit // Callback que restablece todos los filtros activos.
) {
    var contratoAbierto by remember { mutableStateOf(false) } // Estado local que controla si el menú desplegable de contratos está abierto o cerrado.
    val filtro = uiState.filtro // Toma la configuración actual de filtros desde el estado de la pantalla.
    val contratoActual = uiState.contratosActivos.firstOrNull { it.idContrato == filtro.idContrato } // Busca el contrato seleccionado para mostrar su etiqueta actual.
    val buscar = accionOcultandoTeclado(onBuscarNumero) // Oculta el teclado y luego busca

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 1) Número exacto (ignora los demás filtros)
        OutlinedTextField(
            value = uiState.textoBusqueda,
            onValueChange = onTextoNumero,
            placeholder = { Text("Número exacto (REC-00001)") }, // Texto de guía cuando el campo está vacío.
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Buscar", tint = Color.Gray) },
            singleLine = true, // Mantiene el campo en una sola línea sin saltos de línea.
            shape = RoundedCornerShape(24.dp), // Bordes redondeados tipo píldora para el campo de búsqueda.
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), // Cambia la tecla de acción del teclado a "Buscar" (lupa).
            keyboardActions = KeyboardActions(onSearch = { buscar() }), // Cierra el teclado y busca al tocar "Buscar" o Enter.
            modifier = Modifier.fillMaxWidth() // Ocupa todo el ancho disponible.
        )

        // 2) Contrato
        ExposedDropdownMenuBox(
            expanded = contratoAbierto,
            onExpandedChange = {
                contratoAbierto = !contratoAbierto
                if (contratoAbierto) onAbrirContratos() // Si se acaba de abrir, pide cargar los contratos activos.
            }
        ) {
            OutlinedTextField(
                value = contratoActual?.etiqueta() ?: "Todos los contratos",
                onValueChange = {},
                readOnly = true,
                label = { Text("Contrato") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = contratoAbierto) }, // Flecha que rota según si el menú está abierto o cerrado.
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = contratoAbierto, onDismissRequest = { contratoAbierto = false }) { // Menú desplegable que se cierra al tocar fuera.
                DropdownMenuItem(
                    text = { Text("Todos los contratos") }, // Opción para quitar el filtro de contrato.
                    onClick = { onContrato(null); contratoAbierto = false } // Limpia el filtro de contrato (`null`) y cierra el menú.
                )
                uiState.contratosActivos.forEach { contrato -> // Genera una opción en el menú por cada contrato activo disponible.
                    DropdownMenuItem(
                        text = { Text(contrato.etiqueta()) }, // Muestra la etiqueta descriptiva del contrato.
                        onClick = { onContrato(contrato.idContrato); contratoAbierto = false } // Filtra por el ID del contrato elegido y cierra el menú.
                    )
                }
            }
        }

        // 3) Estado de pago
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { // Coloca los chips de estado en fila con separación de 8.dp.
            listOf<Pair<String, EstadoPago?>>( // Define las tres opciones rápidas de filtro de estado.
                "Todos" to null, // Sin filtrar por estado.
                "Pendientes" to EstadoPago.PENDIENTE, // Filtra solo recibos pendientes.
                "Pagados" to EstadoPago.PAGADO // Filtra solo recibos pagados.
            ).forEach { (etiqueta, estado) -> // Crea un chip por cada par (texto visible, estado asociado).
                FilterChip( // Chip seleccionable de Material 3 para filtrar.
                    selected = filtro.estado == estado, // Marca el chip como activo si coincide con el estado filtrado actual.
                    onClick = { onEstado(estado) }, // Aplica el nuevo filtro de estado al tocar el chip.
                    label = { Text(etiqueta) } // Texto visible dentro del chip ("Todos", "Pendientes" o "Pagados").
                )
            }
        }

        // 4) Rango de fechas
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { // Coloca ambos selectores de fecha lado a lado.
            CampoFecha( // Selector de fecha inicial del rango.
                label = "Desde", // Etiqueta del campo de fecha inicial.
                fecha = filtro.desde.orEmpty(), // Valor actual de "desde" (o cadena vacía si es null).
                onFechaSeleccionada = { onFechas(it, filtro.hasta) }, // Actualiza "desde" conservando la fecha "hasta" actual.
                fechaMinima = LocalDate.of(2020, 1, 1), // Límite inferior permitido en el selector de fecha.
                fechaMaxima = LocalDate.now(), // Límite superior permitido (no permite fechas futuras a hoy).
                modifier = Modifier.weight(1f) // Reparte el ancho equitativamente con el campo "Hasta".
            )
            CampoFecha( // Selector de fecha final del rango.
                label = "Hasta", // Etiqueta del campo de fecha final.
                fecha = filtro.hasta.orEmpty(), // Valor actual de "hasta" (o cadena vacía si es null).
                onFechaSeleccionada = { onFechas(filtro.desde, it) }, // Actualiza "hasta" conservando la fecha "desde" actual.
                fechaMinima = LocalDate.of(2020, 1, 1), // Límite inferior permitido en el selector de fecha.
                fechaMaxima = LocalDate.now(), // Límite superior permitido (fecha actual).
                modifier = Modifier.weight(1f) // Ocupa la otra mitad del ancho disponible.
            )
        }

        if (filtro.estaActivo) { // Solo muestra el botón para limpiar si hay algún filtro aplicado.
            TextButton(onClick = onLimpiar) { Text("Limpiar filtros") } // Botón de texto que resetea todos los filtros al pulsarlo.
        }
    }
}