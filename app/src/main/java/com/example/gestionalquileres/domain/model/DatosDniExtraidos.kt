package com.example.gestionalquileres.domain.model

import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.util.Locale

data class DatosDniExtraidos(
    val numeroDni: String = "",
    val apellidos: String = "",
    val nombres: String = "",
    val sexo: String = "",
    val fechaNacimiento: String = "",
    val edad: Int? = null,
    val textoCrudo: String = ""
) {
    fun tieneDatosUtiles(): Boolean =
        numeroDni.isNotBlank() || apellidos.isNotBlank() || nombres.isNotBlank() || edad != null
}

fun parsearTextoDni(textoCrudo: String): DatosDniExtraidos {
    val lineas = textoCrudo
        .lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    // 1. Número de DNI peruano: 8 dígitos aislados
    val dni = Regex("""\b\d{8}\b""").find(textoCrudo)?.value.orEmpty()

    // 2. Sexo: busca M o F aislado (ej. "M PER" o "M") o palabras MASCULINO / FEMENINO
    val textoMayus = textoCrudo.uppercase()
    val sexo = when {
        Regex("""\b([MF])\s+PER\b""").containsMatchIn(textoMayus) ->
            Regex("""\b([MF])\s+PER\b""").find(textoMayus)!!.groupValues[1]
        Regex("""\bSEXO\b[:\s-]*([MF])\b""").containsMatchIn(textoMayus) ->
            Regex("""\bSEXO\b[:\s-]*([MF])\b""").find(textoMayus)!!.groupValues[1]
        Regex("""\b[MF]\b""").containsMatchIn(textoMayus) ->
            Regex("""\b[MF]\b""").find(textoMayus)!!.value
        textoMayus.contains("FEMENINO") -> "F"
        textoMayus.contains("MASCULINO") -> "M"
        else -> ""
    }

    // 3. Fecha de nacimiento:
    // Soporta "2501 2001" (ddMM yyyy), "25 01 2001" (dd MM yyyy) o "25/01/2001" / "25.01.2001" / "25-01-2001"
    val fechaNormalizada = extraerFechaNacimiento(textoCrudo, lineas)
    val fechaNac = parsearFechaNacimiento(fechaNormalizada)
    val edad = fechaNac?.let { calcularEdad(it) }

    // 4. Apellidos y prenombres / nombres
    val apellidos = extraerCampoEtiquetado(
        lineas = lineas,
        etiquetas = listOf("APELLIDO PATERNO", "APELLIDO MATERNO", "APELLIDOS", "APELLIDO")
    )
    val nombres = extraerCampoEtiquetado(
        lineas = lineas,
        etiquetas = listOf("PRENOMBRES", "PRENOMBRE", "NOMBRES", "NOMBRE")
    )

    return DatosDniExtraidos(
        numeroDni = dni,
        apellidos = apellidos,
        nombres = nombres,
        sexo = sexo,
        fechaNacimiento = fechaNormalizada,
        edad = edad,
        textoCrudo = textoCrudo
    )
}

private fun extraerFechaNacimiento(textoCrudo: String, lineas: List<String>): String {
    // Caso 1: formato con separadores clásicos dd/MM/yyyy, dd-MM-yyyy o dd.MM.yyyy
    Regex("""\b(\d{2})\s*[/.-]\s*(\d{2})\s*[/.-]\s*(\d{4})\b""").find(textoCrudo)?.let { match ->
        val (d, m, y) = match.destructured
        return "$d/$m/$y"
    }

    // Caso 2: formato DNI peruano sin separadores o con espacios, ej. "2501 2001" o "25 01 2001"
    // Buscamos preferentemente cerca de "nacimiento" o en cualquier línea con patrón ddMM yyyy
    val lineasPrioritarias = buildList {
        lineas.forEachIndexed { idx, linea ->
            if (linea.uppercase().contains("NACIMIENTO")) {
                if (idx + 1 < lineas.size) add(lineas[idx + 1])
                if (idx + 2 < lineas.size) add(lineas[idx + 2])
            }
        }
        addAll(lineas)
    }

    for (linea in lineasPrioritarias) {
        val compacta = linea.replace(Regex("""\s+"""), "")
        val matchCompacto = Regex("""(\d{2})(\d{2})(19\d{2}|20\d{2})""").find(compacta)
        if (matchCompacto != null) {
            val (dia, mes, anio) = matchCompacto.destructured
            val dInt = dia.toIntOrNull() ?: continue
            val mInt = mes.toIntOrNull() ?: continue
            if (dInt in 1..31 && mInt in 1..12) {
                return "$dia/$mes/$anio"
            }
        }
    }

    return ""
}

private fun extraerCampoEtiquetado(lineas: List<String>, etiquetas: List<String>): String {
    for (i in lineas.indices) {
        val lineaActual = lineas[i]
        val mayus = lineaActual.uppercase()

        val coincideEtiqueta = etiquetas.any { etiqueta ->
            mayus == etiqueta || mayus.startsWith("$etiqueta:") || mayus.startsWith("$etiqueta ")
        }

        if (coincideEtiqueta) {
            val trasDosPuntos = lineaActual.substringAfter(":", missingDelimiterValue = "").trim()
            if (trasDosPuntos.isNotBlank() && trasDosPuntos.uppercase() !in etiquetas) {
                return limpiarTextoCampo(trasDosPuntos)
            }

            if (i + 1 < lineas.size) {
                val siguiente = lineas[i + 1].trim()
                val siguienteMayus = siguiente.uppercase()
                val esOtraEtiqueta = siguienteMayus.contains("DNI") ||
                        siguienteMayus.contains("SEXO") ||
                        siguienteMayus.contains("NACIONALIDAD") ||
                        siguienteMayus.contains("FECHA") ||
                        siguienteMayus.contains("NACIMIENTO") ||
                        siguienteMayus.contains("NOMBRE") ||
                        siguienteMayus.contains("PRENOMBRE") ||
                        siguienteMayus.contains("APELLIDO")

                if (!esOtraEtiqueta && siguiente.isNotBlank()) {
                    return limpiarTextoCampo(siguiente)
                }
            }
        }
    }
    return ""
}

private fun limpiarTextoCampo(valor: String): String =
    valor.replace(Regex("""[^\p{L}\s'-]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

private fun parsearFechaNacimiento(textoFecha: String): LocalDate? {
    if (textoFecha.isBlank()) return null
    val normalizada = textoFecha
        .replace(" ", "")
        .replace("-", "/")
        .replace(".", "/")
    val formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.getDefault())
    return runCatching { LocalDate.parse(normalizada, formatter) }.getOrNull()
}

fun calcularEdad(fechaNacimiento: LocalDate, hoy: LocalDate = LocalDate.now()): Int {
    if (fechaNacimiento.isAfter(hoy)) return 0
    return Period.between(fechaNacimiento, hoy).years
}