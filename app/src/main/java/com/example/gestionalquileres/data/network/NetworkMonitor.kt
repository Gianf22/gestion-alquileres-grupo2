package com.example.gestionalquileres.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

// Indica a Dagger Hilt que se cree una única instancia de NetworkMonitor para toda la app (Singleton).
@Singleton
// Permite a Hilt inyectar NetworkMonitor automáticamente usando el contexto de aplicación (@ApplicationContext),
// evitando fugas de memoria al no depender del ciclo de vida de una Activity.
class NetworkMonitor @Inject constructor(
    @ApplicationContext private val context: Context
) {

    // Obtiene el servicio del sistema Android encargado de consultar y escuchar cambios de red.
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    // Flujo mutable interno que guarda el estado inicial de conectividad al crear la clase.
    private val _isOnline = MutableStateFlow(checkCurrentConnectivity())
    // Versión pública de solo lectura (StateFlow) para que otras clases (como ViewModels) observen cambios en vivo.
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    // Callback que escucha eventos del sistema cuando cambia o se pierde la red.
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        // Se dispara cuando una red se vuelve disponible; reevalúa la conectividad real.
        override fun onAvailable(network: Network) {
            _isOnline.value = checkCurrentConnectivity()
        }

        // Se dispara cuando cambian las capacidades de la red (por ejemplo, cuando Android valida que sí hay salida a internet).
        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            _isOnline.value = hasValidatedInternet(networkCapabilities)
        }

        // Se dispara cuando se pierde una red; vuelve a comprobar si queda alguna otra red activa válida.
        override fun onLost(network: Network) {
            _isOnline.value = checkCurrentConnectivity()
        }

        // Se dispara si no fue posible obtener una red solicitada; marca el estado como desconectado.
        override fun onUnavailable() {
            _isOnline.value = false
        }
    }

    // Bloque de inicialización: se ejecuta una vez al instanciar NetworkMonitor.
    init {
        // Construye una petición para observar redes con capacidad de internet.
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        // Registra el callback en ConnectivityManager para empezar a recibir cambios de red.
        connectivityManager.registerNetworkCallback(request, networkCallback)
    }

    // Función pública: otras clases (como un ViewModel) pueden llamarla directamente para saber si hay internet ahora mismo.
    fun isCurrentlyOnline(): Boolean {
        // Llama a checkCurrentConnectivity() para revisar la red activa y validar si tiene salida a internet real.
        val current = checkCurrentConnectivity()
        // Actualiza el StateFlow interno (_isOnline) con el resultado obtenido para que el estado observable no quede desactualizado.
        _isOnline.value = current
        // Devuelve true si hay internet validado o false si no lo hay.
        return current
    }

    // Revisa la red activa actual y sus capacidades; si no hay red activa o capacidades, devuelve false.
    // Función privada: solo la usa esta misma clase como paso intermedio para revisar la red actual.
    private fun checkCurrentConnectivity(): Boolean {
        // Pide al sistema cuál es la red activa en este instante (Wi-Fi, datos, etc.).
        // Si es null (no hay ninguna red activa), corta la función aquí mismo y devuelve false.
        val activeNetwork = connectivityManager.activeNetwork ?: return false

        // Pide las capacidades/propiedades de esa red activa.
        // Si no se pueden obtener (es null), corta aquí y devuelve false.
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false

        // Si sí existen tanto la red activa como sus capacidades, pasa esas capacidades a hasValidatedInternet()
        // para comprobar si de verdad hay conexión a internet.
        return hasValidatedInternet(capabilities)
    }

    // Función privada: recibe las capacidades de una red y decide si equivalen a internet validado.
    private fun hasValidatedInternet(capabilities: NetworkCapabilities): Boolean {
        // Regla 1: verifica si la red está pensada para llevar tráfico de internet (NET_CAPABILITY_INTERNET).
        val hasInternetCapability =
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)

        // Regla 2: verifica si Android ya probó y validó que realmente hay salida a internet (NET_CAPABILITY_VALIDATED).
        // Esto evita que cuente como "online" un Wi-Fi sin internet o bloqueado por un portal de inicio de sesión.
        val isValidated =
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

        // Solo devuelve true si se cumplen AMBAS condiciones (&&); si falta cualquiera, devuelve false.
        return hasInternetCapability && isValidated
    }
}