package com.example.gestionalquileres

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.example.gestionalquileres.data.network.NetworkMonitor
import com.example.gestionalquileres.data.sync.SincronizadorDatos
import com.example.gestionalquileres.notificaciones.DestinoNotificacion
import com.example.gestionalquileres.ui.navigation.AppRoot
import com.example.gestionalquileres.ui.theme.GestionAlquileresTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var networkMonitor: NetworkMonitor

    @Inject
    lateinit var sincronizador: SincronizadorDatos

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) DestinoNotificacion.leerDe(intent)
        enableEdgeToEdge()

        setContent {
            GestionAlquileresTheme {
                LaunchedEffect(Unit) {
                    var estabaOnline = networkMonitor.isCurrentlyOnline()
                    networkMonitor.isOnline.collect { online ->
                        if (online && !estabaOnline) sincronizador.sincronizar(forzar = true)
                        estabaOnline = online
                    }
                }

                AppRoot()
            }
        }
    }

    /** Cada vez que la app vuelve a primer plano (se omite si se sincronizó hace < 2 min). */
    override fun onStart() {
        super.onStart()
        lifecycleScope.launch { sincronizador.sincronizar() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DestinoNotificacion.leerDe(intent)
    }
}