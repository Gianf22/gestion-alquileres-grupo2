package com.example.gestionalquileres.ui.recibos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.gestionalquileres.domain.comoMonto
import com.example.gestionalquileres.domain.limpiarMonto
import com.example.gestionalquileres.domain.model.Contrato
import com.example.gestionalquileres.domain.model.etiqueta
import com.example.gestionalquileres.ui.common.CampoTexto

@OptIn(ExperimentalMaterial3Api::class) // Necesario porque ExposedDropdownMenuBox usa APIs experimentales de Material 3.
@Composable
fun RegistrarReciboScreen(
    uiState: ReciboUiState,
    onCargarContratos: () -> Unit,
    onGuardar: (Contrato, String, String, String) -> Unit,
    onCancelar: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    // ¡Un solo estado agrupado en lugar de 4 variables sueltas!
    var formState by remember { mutableStateOf(ReciboFormState()) } // Agrupa contrato, agua, luz y mantenimiento en un único estado inmutable.

    LaunchedEffect(Unit) {
        onCargarContratos() // Dispara la carga de contratos vigentes al abrir el formulario.
    }

    val guardar: () -> Unit = {
        formState.contratoSeleccionado?.let { contrato -> // Solo permite guardar si existe un contrato seleccionado.
            if (!uiState.isLoading) onGuardar(contrato, formState.agua, formState.luz, formState.mantenimiento) // Evita envíos duplicados mientras guarda.
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding() // Ajusta el espacio cuando aparece el teclado en pantalla.
            .verticalScroll(rememberScrollState()) // Permite desplazar el formulario en pantallas pequeñas o con teclado abierto.
            .padding(16.dp)
    ) {
        // Dropdown para seleccionar a quién cobrar
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded }
        ) {
            OutlinedTextField(
                value = formState.contratoSeleccionado?.etiqueta() ?: "Seleccione un contrato vigente",
                onValueChange = {},
                readOnly = true,
                label = { Text("Contrato (Inquilino / Unidad)") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                if (uiState.contratosActivos.isEmpty()) {
                    DropdownMenuItem(text = { Text("No hay contratos vigentes") }, onClick = { expanded = false })
                } else {
                    uiState.contratosActivos.forEach { contrato ->
                        DropdownMenuItem(
                            text = { Text(contrato.etiqueta()) },
                            onClick = {
                                formState = formState.copy(contratoSeleccionado = contrato) // Crea una copia del estado actual con el contrato elegido.
                                expanded = false
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Campo de Renta Base (Bloqueado)
        OutlinedTextField(
            value = (formState.contratoSeleccionado?.precioRentaAcordado ?: 0.0).comoMonto(), // Refleja automáticamente la renta acordada del contrato elegido y la formatea.
            onValueChange = {},
            label = { Text("Renta Base Acordada (Fija)") },
            readOnly = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(16.dp))
        Text(text = "Servicios del mes (Opcional)", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(8.dp))

        // Campos variables utilizando el estado unificado con `.copy(...)`
        CampoTexto(
            formState.agua, { formState = formState.copy(agua = limpiarMonto(it)) }, // Filtra/sanea caracteres inválidos en el monto de agua antes de actualizar el estado.
            "Agua", KeyboardType.Decimal
        )
        Spacer(modifier = Modifier.height(8.dp))
        CampoTexto(
            formState.luz, { formState = formState.copy(luz = limpiarMonto(it)) }, // Sanea el monto de luz y actualiza solo ese campo en `formState`.
            "Luz", KeyboardType.Decimal
        )
        Spacer(modifier = Modifier.height(8.dp))
        CampoTexto(
            formState.mantenimiento, { formState = formState.copy(mantenimiento = limpiarMonto(it)) }, // Sanea el monto de mantenimiento y actualiza `formState`.
            "Mantenimiento", KeyboardType.Decimal,
            imeAction = ImeAction.Done, // Cambia la tecla del teclado a "Listo" en el último campo.
            onDone = guardar // Permite guardar directamente desde la tecla "Listo" del teclado.
        )
        Spacer(modifier = Modifier.height(24.dp))

        // Botones de acción
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onCancelar, enabled = !uiState.isLoading, modifier = Modifier.weight(1f)) {
                Text("Cancelar")
            }
            Button(
                onClick = guardar,
                enabled = formState.contratoSeleccionado != null && !uiState.isLoading, // Bloquea Guardar sin contrato o durante una operación en curso.
                modifier = Modifier.weight(1f)
            ) {
                if (uiState.isLoading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) // Muestra spinner compacto dentro del botón mientras guarda.
                else Text("Guardar")
            }
        }
    }
}