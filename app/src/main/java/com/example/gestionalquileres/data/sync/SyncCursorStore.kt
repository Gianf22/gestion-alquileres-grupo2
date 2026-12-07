package com.example.gestionalquileres.data.sync

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Guarda, por usuario y colección, la última marca `updatedAt` (hora del SERVIDOR) vista.
 * Con ella la sincronización pide solo los documentos modificados desde entonces.
 */
@Singleton
class SyncCursorStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("sync_cursores", Context.MODE_PRIVATE)

    private fun clave(uid: String, coleccion: String) = "cursor_${uid}_$coleccion"
    private fun claveCompleta(uid: String) = "completa_$uid"

    /** null = no hay cursor: toca descarga completa de esa colección. */
    fun cursor(uid: String, coleccion: String): Long? =
        prefs.getLong(clave(uid, coleccion), SIN_CURSOR).takeIf { it != SIN_CURSOR }

    fun guardarCursor(uid: String, coleccion: String, valor: Long) {
        prefs.edit().putLong(clave(uid, coleccion), valor).apply()
    }

    /** Desde dónde consultar: el cursor menos un margen de solapamiento. */
    fun inicioDeConsulta(cursor: Long): Date = Date(maxOf(0L, cursor - SOLAPE_MS))

    /**
     * Cursor a usar ahora, o null si hay que descargar la colección completa:
     * se pidió completa, no hay cursor, o la tabla local está vacía (algo la vació).
     */
    suspend fun cursorParaSincronizar(
        uid: String,
        coleccion: String,
        completa: Boolean,
        filasLocales: suspend () -> Int
    ): Long? {
        if (completa) return null
        val cursor = cursor(uid, coleccion) ?: return null
        return if (filasLocales() == 0) null else cursor
    }

    /** true si nunca se hizo una descarga completa, pasaron más de 7 días, o el reloj retrocedió. */
    fun necesitaCompleta(uid: String): Boolean {
        val ultima = prefs.getLong(claveCompleta(uid), 0L)
        val ahora = System.currentTimeMillis()
        return ultima == 0L || ahora < ultima || ahora - ultima > INTERVALO_COMPLETA_MS
    }

    fun marcarCompleta(uid: String) {
        prefs.edit().putLong(claveCompleta(uid), System.currentTimeMillis()).apply()
    }

    /** Olvida los cursores y la marca de descarga completa de un usuario (se usa al cerrar sesión). */
    fun olvidar(uid: String) {
        val prefijoCursor = "cursor_${uid}_"
        val marcaCompleta = claveCompleta(uid)
        val editor = prefs.edit()
        prefs.all.keys
            .filter { it.startsWith(prefijoCursor) || it == marcaCompleta }
            .forEach { editor.remove(it) }
        editor.apply()
    }

    private companion object {
        const val SIN_CURSOR = -1L
        const val SOLAPE_MS = 2 * 60 * 1000L
        const val INTERVALO_COMPLETA_MS = 7L * 24 * 60 * 60 * 1000
    }
}