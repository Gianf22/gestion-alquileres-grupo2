package com.example.gestionalquileres.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.gestionalquileres.R
import com.example.gestionalquileres.domain.comoMonto
import com.example.gestionalquileres.domain.model.AppUser
import com.example.gestionalquileres.domain.model.UserRole
import com.example.gestionalquileres.domain.notificaciones.Alerta
import com.example.gestionalquileres.domain.notificaciones.TipoAlerta
import com.example.gestionalquileres.ui.common.rememberVersionDatos
import com.example.gestionalquileres.ui.dashboard.TarjetaCifra
import com.example.gestionalquileres.ui.navigation.Rutas
import com.example.gestionalquileres.ui.notificaciones.SolicitarPermisoNotificaciones
import com.example.gestionalquileres.ui.theme.DangerRed
import com.example.gestionalquileres.ui.theme.ExitoVerde
import com.example.gestionalquileres.ui.theme.PrimaryBlue

private const val MAX_VISIBLES = 5
private val AmarilloAviso = Color(0xFFB26A00)      // ámbar oscuro: se lee bien sobre blanco
private val GrisTexto = Color(0xFF555555)
private val TextoOscuro = Color(0xFF222222)
private val FormaTarjeta = RoundedCornerShape(16.dp)

/**
 * Pestaña "Inicio": qué hay que hacer ahora.
 * Secretario: vencidos, próximos vencimientos, recibos por emitir y últimos recibos.
 * Admin: ocupación, renta esperada, contratos vencidos y próximos fines de contrato.
 */
@Composable
fun HomeScreen(
    user: AppUser,
    onLogout: () -> Unit,
    onIrA: (String) -> Unit,
    paddingInferior: Dp = 0.dp,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val esAdmin = user.role == UserRole.ADMIN.name
    val rol = if (esAdmin) UserRole.ADMIN else UserRole.SECRETARIO
    val roleText = if (esAdmin) "Administrador" else "Secretario"
    val uiState by viewModel.uiState.collectAsState()
    val resumen = uiState.resumen

    SolicitarPermisoNotificaciones()

    val versionDatos = rememberVersionDatos()
    LaunchedEffect(rol, versionDatos) { viewModel.cargar(rol) }

    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(id = R.drawable.edificio2),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alpha = 0.73f
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .padding(bottom = paddingInferior),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // BIENVENIDA
            TarjetaBlanca {
                Text(
                    text = "¡Bienvenido!",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextoOscuro
                )
                Text(
                    text = user.email,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF333333)
                )
                Text(
                    text = "Rol: $roleText",
                    style = MaterialTheme.typography.titleSmall,
                    color = PrimaryBlue
                )
                if (!esAdmin && resumen != null) {
                    Text(
                        text = "Por cobrar: ${resumen.montoPendiente.comoMonto()} " +
                                "(${resumen.recibosPendientes} pendientes)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = DangerRed
                    )
                }
            }

            if (uiState.cargando) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // ADMIN: cifras clave
            if (esAdmin) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TarjetaCifra(
                        titulo = "Ocupación",
                        valor = resumen?.let { "${it.porcentajeOcupacion}%" } ?: "—",
                        detalle = resumen?.let { "${it.unidadesOcupadas} de ${it.unidadesTotales} unidades" },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(FormaTarjeta)
                            .clickable { onIrA(Rutas.INMUEBLES) }
                    )
                    TarjetaCifra(
                        titulo = "Renta mensual esperada",
                        valor = uiState.rentaMensualEsperada?.comoMonto() ?: "—",
                        detalle = resumen?.let { "${it.contratosVigentes} contratos · sin IGV" },
                        colorValor = ExitoVerde,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(FormaTarjeta)
                            .clickable { onIrA(Rutas.CONTRATOS) }
                    )
                }
            }

            // LO VENCIDO (ambos roles)
            TarjetaAlertas(
                alertas = uiState.alertas,
                cargando = uiState.cargando,
                textoVerTodo = if (esAdmin) "Ver contratos" else "Ver recibos",
                rutaVerTodo = if (esAdmin) Rutas.CONTRATOS else Rutas.RECIBOS,
                onIrA = onIrA
            )

            if (esAdmin) {
                TarjetaLista(
                    titulo = "Próximos fines de contrato",
                    vacio = "No hay contratos por terminar.",
                    cargando = uiState.cargando,
                    items = uiState.proximosFinContrato,
                    textoVerTodo = "Ver contratos",
                    rutaVerTodo = Rutas.CONTRATOS,
                    onIrA = onIrA
                ) { contrato ->
                    FilaDato(
                        titulo = "${contrato.inquilino} · ${contrato.unidad}",
                        detalle = "Termina ${contrato.fechaFin} · ${enDias(contrato.diasRestantes)}",
                        colorDetalle = if (contrato.urgente) AmarilloAviso else GrisTexto,
                        onClick = { onIrA(Rutas.CONTRATOS) }
                    )
                }
            } else {
                TarjetaLista(
                    titulo = "Próximos vencimientos",
                    vacio = "No hay recibos pendientes por vencer.",
                    cargando = uiState.cargando,
                    items = uiState.proximosVencimientos,
                    textoVerTodo = "Ver recibos",
                    rutaVerTodo = Rutas.RECIBOS,
                    onIrA = onIrA
                ) { recibo ->
                    FilaDato(
                        titulo = "${recibo.inquilino} · ${recibo.unidad}",
                        detalle = "N° ${recibo.numero} · vence ${enDias(recibo.diasRestantes)}",
                        colorDetalle = if (recibo.urgente) AmarilloAviso else GrisTexto,
                        derecha = recibo.monto.comoMonto(),
                        onClick = { onIrA(Rutas.RECIBOS) }
                    )
                }

                TarjetaLista(
                    titulo = "Faltan por emitir este mes",
                    vacio = "Todos los contratos vigentes ya tienen recibo este mes.",
                    cargando = uiState.cargando,
                    items = uiState.sinEmitir,
                    textoVerTodo = "Emitir recibos",
                    rutaVerTodo = Rutas.RECIBOS,
                    onIrA = onIrA
                ) { contrato ->
                    FilaDato(
                        titulo = "${contrato.inquilino} · ${contrato.unidad}",
                        detalle = "Sin recibo este mes",
                        colorDetalle = PrimaryBlue,
                        onClick = { onIrA(Rutas.RECIBOS) }
                    )
                }

                TarjetaLista(
                    titulo = "Últimos recibos",
                    vacio = "Aún no hay recibos emitidos.",
                    cargando = uiState.cargando,
                    items = uiState.ultimosRecibos,
                    textoVerTodo = "Ver todos",
                    rutaVerTodo = Rutas.RECIBOS,
                    onIrA = onIrA
                ) { recibo ->
                    FilaDato(
                        titulo = "${recibo.inquilino} · ${recibo.unidad}",
                        detalle = "N° ${recibo.numero} · ${recibo.fecha}",
                        colorDetalle = GrisTexto,
                        derecha = recibo.monto.comoMonto(),
                        subDerecha = if (recibo.pagado) "Pagado" else "Pendiente",
                        colorSubDerecha = if (recibo.pagado) ExitoVerde else DangerRed,
                        onClick = { onIrA(Rutas.RECIBOS) }
                    )
                }
            }

            // ERROR (con reintento)
            if (uiState.errorMessage != null) {
                TarjetaBlanca {
                    Text(
                        text = uiState.errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DangerRed
                    )
                    TextButton(onClick = { viewModel.cargar(rol) }) { Text("Reintentar") }
                }
            }

            // El secretario cierra sesión desde su pestaña "Perfil"
            if (esAdmin) {
                Button(
                    onClick = onLogout,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.90f),
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(text = "Cerrar sesión", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

// ---------- Componentes ----------

@Composable
private fun TarjetaBlanca(contenido: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FormaTarjeta,
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.92f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            contenido()
        }
    }
}

/** Tarjeta con título y una lista corta; si hay más de [MAX_VISIBLES], indica cuántos faltan. */
@Composable
private fun <T> TarjetaLista(
    titulo: String,
    vacio: String,
    cargando: Boolean,
    items: List<T>,
    textoVerTodo: String,
    rutaVerTodo: String,
    onIrA: (String) -> Unit,
    fila: @Composable (T) -> Unit
) {
    TarjetaBlanca {
        Text(
            text = if (items.isEmpty()) titulo else "$titulo (${items.size})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = TextoOscuro
        )

        if (items.isEmpty()) {
            Text(
                text = if (cargando) "Cargando…" else vacio,
                style = MaterialTheme.typography.bodyMedium,
                color = GrisTexto
            )
        } else {
            Spacer(modifier = Modifier.height(4.dp))
            items.take(MAX_VISIBLES).forEach { fila(it) }
            if (items.size > MAX_VISIBLES) {
                Text(
                    text = "y ${items.size - MAX_VISIBLES} más…",
                    style = MaterialTheme.typography.bodySmall,
                    color = GrisTexto
                )
            }
            TextButton(onClick = { onIrA(rutaVerTodo) }) { Text(textoVerTodo) }
        }
    }
}

/** Fila de dos líneas, con un dato opcional alineado a la derecha. */
@Composable
private fun FilaDato(
    titulo: String,
    detalle: String,
    colorDetalle: Color,
    onClick: () -> Unit,
    derecha: String? = null,
    subDerecha: String? = null,
    colorSubDerecha: Color = GrisTexto
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = titulo,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = TextoOscuro,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = detalle,
                style = MaterialTheme.typography.bodySmall,
                color = colorDetalle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (derecha != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = derecha,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextoOscuro
                )
                if (subDerecha != null) {
                    Text(
                        text = subDerecha,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = colorSubDerecha
                    )
                }
            }
        }
    }
}

@Composable
private fun TarjetaAlertas(
    alertas: List<Alerta>,
    cargando: Boolean,
    textoVerTodo: String,
    rutaVerTodo: String,
    onIrA: (String) -> Unit
) {
    TarjetaBlanca {
        Text(
            text = if (alertas.isEmpty()) "Requiere atención" else "Requiere atención (${alertas.size})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = TextoOscuro
        )

        if (alertas.isEmpty()) {
            Text(
                text = if (cargando) "Revisando…" else "Nada vencido. Todo al día.",
                style = MaterialTheme.typography.bodyMedium,
                color = GrisTexto
            )
        } else {
            Spacer(modifier = Modifier.height(4.dp))
            alertas.take(MAX_VISIBLES).forEach { alerta ->
                FilaAlerta(alerta = alerta, onClick = { onIrA(destinoDe(alerta.tipo)) })
            }
            if (alertas.size > MAX_VISIBLES) {
                Text(
                    text = "y ${alertas.size - MAX_VISIBLES} más…",
                    style = MaterialTheme.typography.bodySmall,
                    color = GrisTexto
                )
            }
            TextButton(onClick = { onIrA(rutaVerTodo) }) { Text(textoVerTodo) }
        }
    }
}

@Composable
private fun FilaAlerta(alerta: Alerta, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(10.dp)
                .clip(CircleShape)
                .background(colorDe(alerta.tipo))
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = alerta.titulo,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = TextoOscuro
            )
            Text(
                text = alerta.mensaje,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF444444),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ---------- Utilidades ----------

private fun enDias(dias: Long): String = when (dias) {
    0L -> "hoy"
    1L -> "en 1 día"
    else -> "en $dias días"
}

private fun colorDe(tipo: TipoAlerta): Color = when (tipo) {
    TipoAlerta.RECIBO_VENCIDO, TipoAlerta.CONTRATO_VENCIDO -> DangerRed
    TipoAlerta.RECIBO_POR_VENCER, TipoAlerta.CONTRATO_POR_VENCER -> AmarilloAviso
    TipoAlerta.EMITIR_RECIBOS -> PrimaryBlue
}

private fun destinoDe(tipo: TipoAlerta): String = when (tipo) {
    TipoAlerta.RECIBO_VENCIDO,
    TipoAlerta.RECIBO_POR_VENCER,
    TipoAlerta.EMITIR_RECIBOS -> Rutas.RECIBOS
    TipoAlerta.CONTRATO_VENCIDO,
    TipoAlerta.CONTRATO_POR_VENCER -> Rutas.CONTRATOS
}