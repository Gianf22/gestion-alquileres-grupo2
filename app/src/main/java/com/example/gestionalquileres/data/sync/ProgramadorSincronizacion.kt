package com.example.gestionalquileres.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object ProgramadorSincronizacion {
    private const val NOMBRE = "sincronizacion_periodica_v1"

    fun activar(context: Context) {
        val pedido = PeriodicWorkRequestBuilder<SincronizacionWorker>(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(NOMBRE, ExistingPeriodicWorkPolicy.KEEP, pedido)
    }

    fun desactivar(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(NOMBRE)
    }
}