package com.example.gestionalquileres.ui.inquilinos

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.gestionalquileres.domain.model.DatosDniExtraidos
import com.example.gestionalquileres.domain.model.parsearTextoDni
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File

fun crearUriFotoDni(context: Context): Uri {
    val archivoTemporal = File(context.cacheDir, "dni_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        archivoTemporal
    )
}

fun reconocerTextoDniDesdeUri(
    context: Context,
    uri: Uri,
    onResultado: (DatosDniExtraidos) -> Unit,
    onError: (String) -> Unit
) {
    val image = try {
        InputImage.fromFilePath(context, uri)
    } catch (e: Exception) {
        borrarArchivoTemporalSiExiste(context, uri)
        onError("No se pudo leer la imagen capturada: ${e.message}")
        return
    }

    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    recognizer.process(image)
        .addOnSuccessListener { visionText ->
            Log.d("DNI_OCR", "Texto crudo:\n${visionText.text}")
            val datos = parsearTextoDni(visionText.text)
            borrarArchivoTemporalSiExiste(context, uri)

            if (!datos.tieneDatosUtiles()) {
                onError("No se detectaron datos legibles del DNI. Intenta con mejor luz y enfoque.")
            } else {
                onResultado(datos)
            }
        }
        .addOnFailureListener { e ->
            borrarArchivoTemporalSiExiste(context, uri)
            onError("Error al reconocer texto con OCR: ${e.message}")
        }
}

private fun borrarArchivoTemporalSiExiste(context: Context, uri: Uri) {
    runCatching {
        val nombreArchivo = uri.lastPathSegment?.substringAfterLast("/")
        if (!nombreArchivo.isNullOrBlank() && nombreArchivo.startsWith("dni_")) {
            File(context.cacheDir, nombreArchivo).delete()
        }
    }
}