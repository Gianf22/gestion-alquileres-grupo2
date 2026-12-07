package com.example.gestionalquileres.ui.common

import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

/** Botón para la barra superior: sincroniza con el servidor y muestra progreso. */
@Composable
fun BotonSincronizar(viewModel: SincronizacionViewModel = hiltViewModel()) {
    val sincronizando by viewModel.sincronizando.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.mensajes.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    IconButton(onClick = viewModel::sincronizar, enabled = !sincronizando) {
        if (sincronizando) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Icon(Icons.Default.Refresh, contentDescription = "Sincronizar")
        }
    }
}

/** Número que cambia cuando termina una sincronización. Úsalo como clave de LaunchedEffect para releer Room. */
@Composable
fun rememberVersionDatos(viewModel: SincronizacionViewModel = hiltViewModel()): Int {
    val version by viewModel.version.collectAsState()
    return version
}