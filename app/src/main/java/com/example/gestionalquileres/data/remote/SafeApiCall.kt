package com.example.gestionalquileres.data.remote

import com.example.gestionalquileres.domain.model.AppResult
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Ejecuta una operación remota (Firestore) y convierte cualquier fallo en AppResult.Error
 * con un mensaje entendible. Mantiene el nombre original para no tocar los repositorios.
 */
inline fun <T> safeApiCall(apiCall: () -> T): AppResult<T> {
    return try {
        AppResult.Exito(apiCall())
    } catch (e: CancellationException) {
        throw e // No se debe tragar la cancelación de corrutinas.
    } catch (e: FirebaseFirestoreException) {
        android.util.Log.e("FIRESTORE_ERROR", "${e.code}: ${e.message}", e)
        val mensaje = when (e.code) {
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "Error de red. Verifica tu conexión a internet."
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "No tienes permiso para realizar esta operación."
            FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                "Tu sesión expiró. Inicia sesión nuevamente."
            FirebaseFirestoreException.Code.NOT_FOUND ->
                "El registro no existe en el servidor."
            else -> "Error del servidor (${e.code}): ${e.message}"
        }
        AppResult.Error(Exception(mensaje, e))
    } catch (e: FirebaseNetworkException) {
        android.util.Log.e("FIRESTORE_ERROR", "Error de red: ${e.message}", e)
        AppResult.Error(Exception("Error de red. Verifica tu conexión a internet.", e))
    } catch (e: IOException) {
        android.util.Log.e("FIRESTORE_ERROR", "Error de red: ${e.message}", e)
        AppResult.Error(Exception("Error de red. Verifica tu conexión a internet.", e))
    } catch (e: Exception) {
        android.util.Log.e("FIRESTORE_ERROR", "Error inesperado: ${e.message}", e)
        AppResult.Error(e)
    }
}