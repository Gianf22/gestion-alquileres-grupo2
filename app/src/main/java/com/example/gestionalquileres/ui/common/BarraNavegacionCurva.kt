package com.example.gestionalquileres.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gestionalquileres.ui.navigation.DestinoBarra
import com.example.gestionalquileres.ui.navigation.DestinosBarra
import com.example.gestionalquileres.ui.navigation.Rutas
import com.example.gestionalquileres.ui.theme.PrimaryBlue
import com.example.gestionalquileres.ui.theme.SecondaryBlue

/** Forma del botón flotante central. */
enum class FormaBotonCentral { CIRCULO, HEXAGONO }

// Medidas de la barra
private val AlturaContenido = 60.dp      // alto de la fila de iconos
private val AlturaArco = 14.dp           // cuánto sube el centro respecto a las esquinas
private val RadioEsquina = 28.dp         // redondeo de las esquinas superiores
private val TamanoBotonCentral = 62.dp
private val SobresaleBoton = 16.dp       // cuánto asoma el botón por encima de la barra

/**
 * Barra de navegación inferior con borde superior curvo y botón central flotante.
 *
 * @param destinos pestañas del rol (ver [DestinosBarra]); la marcada con esCentral es el botón flotante.
 * @param rutaActual ruta visible ahora, para marcar la pestaña seleccionada.
 * @param onSeleccionar se llama al tocar cualquier pestaña (incluido el botón central).
 */
@Composable
fun BarraNavegacionCurva(
    destinos: List<DestinoBarra>,
    rutaActual: String?,
    onSeleccionar: (DestinoBarra) -> Unit,
    modifier: Modifier = Modifier,
    forma: FormaBotonCentral = FormaBotonCentral.CIRCULO
) {
    val density = LocalDensity.current
    val formaBarra = remember(density) {
        BarraCurvaShape(
            radioEsquina = with(density) { RadioEsquina.toPx() },
            alturaArco = with(density) { AlturaArco.toPx() }
        )
    }

    Box(modifier = modifier.fillMaxWidth()) {

        // Fondo de la barra (con la forma curva y sombra)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = SobresaleBoton),
            shape = formaBarra,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp
        ) {
            // El padding de navigationBars deja libre la zona del gesto del sistema,
            // pero el fondo de la barra sí llega hasta abajo.
            Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(AlturaContenido + AlturaArco)
                        .padding(top = AlturaArco, start = 8.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    destinos.forEach { destino ->
                        if (destino.esCentral) {
                            // Hueco reservado para el botón flotante
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            ItemBarra(
                                destino = destino,
                                seleccionado = destino.ruta == rutaActual,
                                onClick = { onSeleccionar(destino) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
            }
        }

        // Botón flotante central
        destinos.firstOrNull { it.esCentral }?.let { central ->
            BotonCentral(
                destino = central,
                seleccionado = central.ruta == rutaActual,
                forma = forma,
                onClick = { onSeleccionar(central) },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

@Composable
private fun ItemBarra(
    destino: DestinoBarra,
    seleccionado: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val color by animateColorAsState(
        targetValue = if (seleccionado) PrimaryBlue else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "colorItemBarra"
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = destino.icono,
            contentDescription = destino.etiqueta,
            tint = color,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = destino.etiqueta,
            color = color,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BotonCentral(
    destino: DestinoBarra,
    seleccionado: Boolean,
    forma: FormaBotonCentral,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val formaBoton: Shape = if (forma == FormaBotonCentral.CIRCULO) CircleShape else HexagonoShape

    Box(
        modifier = modifier
            .size(TamanoBotonCentral)
            .shadow(8.dp, formaBoton)
            .clip(formaBoton)
            .background(Brush.verticalGradient(listOf(SecondaryBlue, PrimaryBlue)))
            .then(
                if (seleccionado) Modifier.border(3.dp, Color.White, formaBoton) else Modifier
            )
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = destino.icono,
            contentDescription = destino.etiqueta,
            tint = Color.White,
            modifier = Modifier.size(30.dp)
        )
    }
}

/** Hexágono con punta arriba y abajo (como en la segunda imagen de referencia). */
private val HexagonoShape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(w / 2f, 0f)
    lineTo(w, h * 0.25f)
    lineTo(w, h * 0.75f)
    lineTo(w / 2f, h)
    lineTo(0f, h * 0.75f)
    lineTo(0f, h * 0.25f)
    close()
}

/** Barra con esquinas superiores redondeadas y el borde superior arqueado hacia el centro. */
private class BarraCurvaShape(
    private val radioEsquina: Float,
    private val alturaArco: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val w = size.width
        val h = size.height
        val r = radioEsquina
        val a = alturaArco

        val path = Path().apply {
            moveTo(0f, h)
            lineTo(0f, a + r)
            quadraticBezierTo(0f, a, r, a)                 // esquina izquierda
            quadraticBezierTo(w / 2f, -a, w - r, a)        // arco: el punto más alto queda en y = 0
            quadraticBezierTo(w, a, w, a + r)              // esquina derecha
            lineTo(w, h)
            close()
        }
        return Outline.Generic(path)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFE5E5E5)
@Composable
private fun PreviewBarraAdmin() {
    BarraNavegacionCurva(
        destinos = DestinosBarra.admin,
        rutaActual = Rutas.INQUILINOS,
        onSeleccionar = {}
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFE5E5E5)
@Composable
private fun PreviewBarraSecretarioHexagono() {
    BarraNavegacionCurva(
        destinos = DestinosBarra.secretario,
        rutaActual = Rutas.CHATBOT,
        onSeleccionar = {},
        forma = FormaBotonCentral.HEXAGONO
    )
}