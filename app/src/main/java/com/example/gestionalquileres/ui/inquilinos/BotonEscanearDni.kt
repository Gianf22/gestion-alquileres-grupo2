package com.example.gestionalquileres.ui.inquilinos

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.gestionalquileres.domain.model.DatosDniExtraidos

@Composable
fun BotonEscanearDni(
    modifier: Modifier = Modifier,
    onDatosExtraidos: (DatosDniExtraidos) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    var uriPendiente by remember { mutableStateOf<Uri?>(null) }
    var procesando by remember { mutableStateOf(false) }

    val lanzarCamara = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { fotoTomada ->
        val uri = uriPendiente
        if (fotoTomada && uri != null) {
            procesando = true
            reconocerTextoDniDesdeUri(
                context = context,
                uri = uri,
                onResultado = { datos ->
                    procesando = false
                    onDatosExtraidos(datos)
                },
                onError = { mensaje ->
                    procesando = false
                    onError(mensaje)
                }
            )
        } else {
            procesando = false
        }
    }

    val pedirPermisoCamara = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { concedido ->
        if (concedido) {
            val nuevaUri = crearUriFotoDni(context)
            uriPendiente = nuevaUri
            lanzarCamara.launch(nuevaUri)
        } else {
            onError("Se necesita permiso de cámara para escanear el DNI")
        }
    }

    Button(
        onClick = {
            val tienePermiso = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED

            if (tienePermiso) {
                val nuevaUri = crearUriFotoDni(context)
                uriPendiente = nuevaUri
                lanzarCamara.launch(nuevaUri)
            } else {
                pedirPermisoCamara.launch(Manifest.permission.CAMERA)
            }
        },
        enabled = !procesando,
        modifier = modifier
    ) {
        Text(if (procesando) "Leyendo DNI..." else "Escanear DNI con cámara")
    }
}