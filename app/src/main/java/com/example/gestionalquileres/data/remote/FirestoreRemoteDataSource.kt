package com.example.gestionalquileres.data.remote

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton
import com.google.firebase.firestore.FieldValue
import java.util.Date

/** Nombres de las colecciones de Firestore (planas, igual que las tablas anteriores). */
object Colecciones {
    const val INQUILINOS = "inquilinos"
    const val INMUEBLES = "inmuebles"
    const val CONTRATOS = "contratos"
    const val RECIBOS = "recibos"
    const val UNIDADES_ALQUILABLES = "unidadesAlquilables"
    const val FOTOS = "fotos"
    const val CONTADORES = "contadores"
}

@Singleton
class FirestoreRemoteDataSource @Inject constructor(
    private val firestore: FirebaseFirestore
) {

    private fun col(nombre: String): CollectionReference = firestore.collection(nombre)

    /** Genera un id de documento localmente (no hace red). */
    fun nuevoId(coleccion: String): String = col(coleccion).document().id

    private fun idONuevo(idActual: String?, coleccion: String): String =
        idActual?.takeIf { it.isNotBlank() } ?: nuevoId(coleccion)

    /** Subcolección de unidades de un inmueble: inmuebles/{inmuebleId}/unidadesAlquilables */
    private fun unidades(inmuebleId: String): CollectionReference =
        col(Colecciones.INMUEBLES).document(inmuebleId).collection(Colecciones.UNIDADES_ALQUILABLES)

    // ───────────────────────── INQUILINOS ─────────────────────────

    suspend fun obtenerInquilinos(): List<InquilinoDto> =
        col(Colecciones.INQUILINOS).get().await().documents.mapNotNull { doc ->
            doc.toObject(InquilinoDto::class.java)?.copy(idInquilino = doc.id)
        }

    suspend fun obtenerInquilinosModificados(desde: Date): List<InquilinoDto> =
        col(Colecciones.INQUILINOS).whereGreaterThanOrEqualTo(CAMPO_UPDATED_AT, desde)
            .get().await().documents.mapNotNull { doc ->
                doc.toObject(InquilinoDto::class.java)?.copy(idInquilino = doc.id)
            }

    suspend fun guardarInquilino(dto: InquilinoDto): InquilinoDto {
        val id = idONuevo(dto.idInquilino, Colecciones.INQUILINOS)
        val conId = dto.copy(idInquilino = id, updatedAt = null)
        col(Colecciones.INQUILINOS).document(id).set(conId).await()
        return conId
    }

    suspend fun darDeBajaInquilino(id: String) {
        col(Colecciones.INQUILINOS).document(id)
            .update("active", false, CAMPO_UPDATED_AT, FieldValue.serverTimestamp()).await()
    }

    /** Inquilinos (activos o dados de baja) con ese DNI. Lee solo los documentos que coinciden. */
    suspend fun buscarInquilinosPorDni(dni: String): List<InquilinoDto> =
        col(Colecciones.INQUILINOS).whereEqualTo("dni", dni).get().await().documents.mapNotNull { doc ->
            doc.toObject(InquilinoDto::class.java)?.copy(idInquilino = doc.id)
        }

    // ───────────────────────── INMUEBLES ─────────────────────────

    suspend fun obtenerInmuebles(): List<InmuebleDto> =
        col(Colecciones.INMUEBLES).get().await().documents.mapNotNull { doc ->
            doc.toObject(InmuebleDto::class.java)?.copy(id = doc.id)
        }

    suspend fun obtenerInmueblesModificados(desde: Date): List<InmuebleDto> =
        col(Colecciones.INMUEBLES).whereGreaterThanOrEqualTo(CAMPO_UPDATED_AT, desde)
            .get().await().documents.mapNotNull { doc ->
                doc.toObject(InmuebleDto::class.java)?.copy(id = doc.id)
            }

    suspend fun guardarInmueble(dto: InmuebleDto): InmuebleDto {
        val id = idONuevo(dto.id, Colecciones.INMUEBLES)
        val conId = dto.copy(id = id, updatedAt = null)
        col(Colecciones.INMUEBLES).document(id).set(conId).await()
        return conId
    }

    suspend fun darDeBajaInmueble(id: String) {
        col(Colecciones.INMUEBLES).document(id)
            .update("active", false, CAMPO_UPDATED_AT, FieldValue.serverTimestamp()).await()
    }

    /** Inmuebles (activos o dados de baja) de un distrito. Lee solo ese distrito, no la colección entera. */
    suspend fun buscarInmueblesPorDistrito(distrito: String): List<InmuebleDto> =
        col(Colecciones.INMUEBLES).whereEqualTo("distrito", distrito).get().await().documents.mapNotNull { doc ->
            doc.toObject(InmuebleDto::class.java)?.copy(id = doc.id)
        }

    /**
     * Crea el inmueble y todas sus unidades en lote atómico.
     * Id de unidad determinístico ("{inmuebleId}_{numeroUnidad}") → si se reintenta, no se duplica.
     * Si hay más de 499 unidades se divide en varios lotes (Firestore admite 500 operaciones por lote).
     */
    suspend fun guardarInmuebleConUnidades(dto: InmuebleDto): InmuebleDto {
        val id = idONuevo(dto.id, Colecciones.INMUEBLES)
        val inmueble = dto.copy(id = id, updatedAt = null)

        val unidades = buildList {
            for (piso in 1..inmueble.numeroPisos) {
                for (u in 1..inmueble.unidadesPorPiso) {
                    val numUnidad = (piso * 100) + u
                    add(
                        UnidadAlquilableDto(
                            id = "${id}_$numUnidad",
                            inmuebleId = id,
                            piso = piso,
                            numeroUnidad = numUnidad,
                            nombreFormateado = "Depto. $numUnidad",
                            estaOcupada = false,
                            precioRenta = 0.0
                        )
                    )
                }
            }
        }

        val lotes = unidades.chunked(MAX_OPERACIONES_POR_LOTE - 1).ifEmpty { listOf(emptyList()) }
        lotes.forEachIndexed { indice, lote ->
            val batch = firestore.batch()
            if (indice == 0) batch.set(col(Colecciones.INMUEBLES).document(id), inmueble)
            lote.forEach { unidad ->
                batch.set(unidades(id).document(unidad.id!!), unidad)
            }
            batch.commit().await()
        }
        return inmueble
    }

    // ───────────────────────── UNIDADES (subcolección de inmuebles) ─────────────────────────

    suspend fun obtenerUnidadesPorInmueble(inmuebleId: String): List<UnidadAlquilableDto> =
        unidades(inmuebleId).get().await().documents.mapNotNull { doc ->
            doc.toObject(UnidadAlquilableDto::class.java)?.copy(id = doc.id, inmuebleId = inmuebleId)
        }

    suspend fun guardarUnidad(dto: UnidadAlquilableDto): UnidadAlquilableDto {
        val ref = unidades(dto.inmuebleId)
        val id = dto.id?.takeIf { it.isNotBlank() } ?: ref.document().id
        val conId = dto.copy(id = id)
        ref.document(id).set(conId).await()
        return conId
    }

    suspend fun actualizarPrecioRenta(inmuebleId: String, unidadId: String, nuevoPrecio: Double) {
        unidades(inmuebleId).document(unidadId).update("precioRenta", nuevoPrecio).await()
    }

    suspend fun actualizarEstadoOcupacion(inmuebleId: String, unidadId: String, estaOcupada: Boolean) {
        unidades(inmuebleId).document(unidadId).update("estaOcupada", estaOcupada).await()
    }

    // ───────────────────────── CONTRATOS ─────────────────────────

    suspend fun obtenerContratos(): List<ContratoDto> =
        col(Colecciones.CONTRATOS).get().await().documents.mapNotNull { doc ->
            doc.toObject(ContratoDto::class.java)?.copy(id = doc.id)
        }

    suspend fun obtenerContratosModificados(desde: Date): List<ContratoDto> =
        col(Colecciones.CONTRATOS).whereGreaterThanOrEqualTo(CAMPO_UPDATED_AT, desde)
            .get().await().documents.mapNotNull { doc ->
                doc.toObject(ContratoDto::class.java)?.copy(id = doc.id)
            }

    /** Crea el contrato y marca la unidad como ocupada en una sola operación atómica. */
    /** Crea el contrato y marca la unidad como ocupada en una sola operación atómica. */
    suspend fun registrarContratoYOcupar(dto: ContratoDto): ContratoDto {
        val id = idONuevo(dto.id, Colecciones.CONTRATOS)
        val conId = dto.copy(id = id, updatedAt = null)
        val batch = firestore.batch()
        batch.set(col(Colecciones.CONTRATOS).document(id), conId)
        if (conId.unidadId.isNotBlank() && conId.inmuebleId.isNotBlank()) {
            batch.update(unidades(conId.inmuebleId).document(conId.unidadId), "estaOcupada", true)
        }
        batch.commit().await()
        return conId
    }

    /** Finaliza el contrato y libera la unidad (si se indica) en una sola operación atómica. */
    suspend fun finalizarContratoYLiberar(idContrato: String, inmuebleId: String, unidadId: String) {
        val batch = firestore.batch()
        batch.update(
            col(Colecciones.CONTRATOS).document(idContrato),
            "active", false, CAMPO_UPDATED_AT, FieldValue.serverTimestamp()
        )
        if (unidadId.isNotBlank() && inmuebleId.isNotBlank()) {
            batch.update(unidades(inmuebleId).document(unidadId), "estaOcupada", false)
        }
        batch.commit().await()
    }

    // ───────────────────────── RECIBOS ─────────────────────────

    suspend fun obtenerRecibos(): List<ReciboDto> =
        col(Colecciones.RECIBOS).get().await().documents.mapNotNull { doc ->
            doc.toObject(ReciboDto::class.java)?.copy(idRecibo = doc.id)
        }

    suspend fun obtenerRecibosModificados(desde: Date): List<ReciboDto> =
        col(Colecciones.RECIBOS).whereGreaterThanOrEqualTo(CAMPO_UPDATED_AT, desde)
            .get().await().documents.mapNotNull { doc ->
                doc.toObject(ReciboDto::class.java)?.copy(idRecibo = doc.id)
            }

    suspend fun guardarRecibo(dto: ReciboDto): ReciboDto {
        val id = idONuevo(dto.idRecibo, Colecciones.RECIBOS)
        val conId = dto.copy(idRecibo = id, updatedAt = null)
        col(Colecciones.RECIBOS).document(id).set(conId).await()
        return conId
    }

    suspend fun actualizarEstadoPago(idRecibo: String, estadoPago: String) {
        col(Colecciones.RECIBOS).document(idRecibo)
            .update("estadoPago", estadoPago, CAMPO_UPDATED_AT, FieldValue.serverTimestamp()).await()
    }

    /**
     * Guarda el recibo en una transacción atómica junto con el contador "contadores/recibos".
     * - Sin numeroUnico: asigna el siguiente correlativo (REC-00001, REC-00002...).
     * - Con numeroUnico (p. ej. provisional creado offline): lo respeta y sube el contador
     *   hasta ese número para que los siguientes no se repitan.
     */
    suspend fun guardarReciboConNumero(dto: ReciboDto): ReciboDto {
        val id = idONuevo(dto.idRecibo, Colecciones.RECIBOS)
        val base = dto.copy(updatedAt = null)
        val refRecibo = col(Colecciones.RECIBOS).document(id)
        val refContador = col(Colecciones.CONTADORES).document("recibos")
        val numeroProvisto = dto.numeroUnico?.takeIf { it.isNotBlank() }

        return firestore.runTransaction { tx ->
            val actual = tx.get(refContador).getLong("ultimo") ?: 0L

            val nuevoContador: Long
            val conNumero: ReciboDto
            if (numeroProvisto == null) {
                nuevoContador = actual + 1
                conNumero = base.copy(
                    idRecibo = id,
                    numeroUnico = "REC-${nuevoContador.toString().padStart(5, '0')}"   // antes no se asignaba
                )
            } else {
                val numeroProvistoLong = numeroProvisto.removePrefix("REC-").toLongOrNull() ?: 0L
                nuevoContador = maxOf(actual, numeroProvistoLong)
                conNumero = dto.copy(idRecibo = id)
            }

            if (nuevoContador != actual) {
                tx.set(refContador, mapOf("ultimo" to nuevoContador))
            }
            tx.set(refRecibo, conNumero)
            conNumero
        }.await()
    }

    // ───────────────────────── FOTOS ─────────────────────────
    // Documento: fotos/{docId} con el campo "base64" (docId = "{tipo}_{idPropietario}").

    suspend fun guardarFoto(docId: String, base64: String) {
        col(Colecciones.FOTOS).document(docId).set(mapOf(CAMPO_FOTO_BASE64 to base64)).await()
    }

    /** Devuelve el base64, o null si el documento no existe. */
    suspend fun obtenerFoto(docId: String): String? {
        val doc = col(Colecciones.FOTOS).document(docId).get().await()
        return if (doc.exists()) doc.getString(CAMPO_FOTO_BASE64) else null
    }

    /** Eliminar un documento que no existe no da error en Firestore. */
    suspend fun eliminarFoto(docId: String) {
        col(Colecciones.FOTOS).document(docId).delete().await()
    }

    private companion object {
        const val MAX_OPERACIONES_POR_LOTE = 500
        const val CAMPO_FOTO_BASE64 = "base64"
        const val CAMPO_UPDATED_AT = "updatedAt"
    }
}