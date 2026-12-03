package com.example.mpazpro6.ui.student

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.mpazpro6.network.JsonMap
import com.example.mpazpro6.network.RetrofitClient
import com.example.educativa_app.util.SessionManager
import kotlinx.coroutines.launch

private const val PREFS_STUDENT_NAME = "student_intentos_prefs"

private fun cargarIntentosPersistentes(context: Context, idAlumno: Int): Map<Int, Int> {
    val prefs = context.getSharedPreferences(PREFS_STUDENT_NAME, Context.MODE_PRIVATE)
    val prefix = "alum_${idAlumno}_act_"
    val resultado = mutableMapOf<Int, Int>()
    prefs.all.forEach { (clave, valor) ->
        if (clave.startsWith(prefix)) {
            val idAct = clave.removePrefix(prefix).toIntOrNull()
            val cantidad = when (valor) {
                is Int -> valor
                is String -> valor.toIntOrNull()
                else -> null
            }
            if (idAct != null && cantidad != null && cantidad > 0) {
                resultado[idAct] = cantidad
            }
        }
    }
    return resultado
}

private fun guardarIntentosPersistentes(context: Context, idAlumno: Int, intentos: Map<Int, Int>) {
    val prefs = context.getSharedPreferences(PREFS_STUDENT_NAME, Context.MODE_PRIVATE)
    val prefix = "alum_${idAlumno}_act_"
    val editor = prefs.edit()
    prefs.all.keys
        .filter { it.startsWith(prefix) }
        .forEach { editor.remove(it) }
    intentos.forEach { (idAct, cantidad) ->
        if (cantidad > 0) {
            editor.putInt("$prefix$idAct", cantidad)
        }
    }
    editor.apply()
}

private data class PreguntaResuelta(
    val numero: Int,
    val tipo: String,
    val enunciado: String,
    val opciones: List<String>,
    val respuestaEsperada: String?
)

private fun parsearPreguntasDesdeInstrucciones(instrucciones: String): List<PreguntaResuelta> {
    val marcador = "--- PREGUNTAS ---"
    if (!instrucciones.contains(marcador)) return emptyList()

    val seccionPreguntas = instrucciones.substringAfter(marcador).trim()
    if (seccionPreguntas.isBlank()) return emptyList()

    val regexEncabezado = Regex("""^(\d+)\.\s*\[([^\]]+)\]\s*(.+)$""")
    val regexOpcion = Regex("""^([A-Za-z])\)\s*(.+)$""")
    val regexRespuesta = Regex("""^Respuesta:\s*(.+)$""", RegexOption.IGNORE_CASE)

    val resultado = mutableListOf<PreguntaResuelta>()
    var numActual = 0
    var tipoActual = "Respuesta breve"
    var enunciadoActual = ""
    val opcionesActuales = mutableListOf<String>()
    var esperadaActual: String? = null

    fun guardarActual() {
        if (numActual > 0 && enunciadoActual.isNotBlank()) {
            resultado.add(
                PreguntaResuelta(
                    numero = numActual,
                    tipo = tipoActual,
                    enunciado = enunciadoActual,
                    opciones = opcionesActuales.toList(),
                    respuestaEsperada = esperadaActual
                )
            )
        }
        numActual = 0
        tipoActual = "Respuesta breve"
        enunciadoActual = ""
        opcionesActuales.clear()
        esperadaActual = null
    }

    seccionPreguntas.lines().forEach { rawLine ->
        val line = rawLine.trim()
        if (line.isEmpty()) return@forEach

        val matchEnc = regexEncabezado.find(line)
        if (matchEnc != null) {
            guardarActual()
            numActual = matchEnc.groupValues[1].toIntOrNull() ?: (resultado.size + 1)
            tipoActual = matchEnc.groupValues[2].trim()
            enunciadoActual = matchEnc.groupValues[3].trim()
            return@forEach
        }

        val matchOp = regexOpcion.find(line)
        if (matchOp != null && numActual > 0) {
            opcionesActuales.add("${matchOp.groupValues[1].uppercase()}) ${matchOp.groupValues[2].trim()}")
            return@forEach
        }

        val matchResp = regexRespuesta.find(line)
        if (matchResp != null && numActual > 0) {
            esperadaActual = matchResp.groupValues[1].trim()
        }
    }
    guardarActual()
    return resultado
}

private fun estaAutorizadaActividadPorUtp(act: JsonMap, idsContenidosAutorizados: Set<Int>): Boolean {
    val flagsBool = listOf(
        "autorizadoUtp", "autorizadaUtp", "autorizadoPorUtp", "autorizadaPorUtp",
        "aprobadoUtp", "aprobadaUtp", "validadoUtp", "validadaUtp", "autorizado", "aprobado"
    )
    for (clave in flagsBool) {
        val valor = act[clave]
        if (valor is Boolean) return valor
        if (valor is String && valor.isNotBlank()) {
            val upper = valor.trim().uppercase()
            if (upper in setOf(
                    "TRUE", "AUTORIZADO", "AUTORIZADA", "APROBADO", "APROBADA",
                    "VALIDADO", "VALIDADA", "ACTIVO", "ACTIVA"
                )
            ) {
                return true
            }
            if (upper in setOf(
                    "FALSE", "PENDIENTE", "RECHAZADO", "RECHAZADA",
                    "OBSERVADO", "OBSERVADA", "NO_AUTORIZADO", "DENEGADO"
                )
            ) {
                return false
            }
        }
    }

    val camposEstado = listOf(
        "estadoAutorizacion", "estado_autorizacion", "estadoUtp", "estado_utp", "estado"
    )
    for (clave in camposEstado) {
        val estado = act[clave]?.toString()?.trim()?.uppercase().orEmpty()
        if (estado.isNotBlank()) {
            if (estado.contains("AUTORIZ") || estado.contains("APROB") || estado.contains("VALID")) {
                return true
            }
            if (estado.contains("PEND") || estado.contains("RECHAZ") || estado.contains("OBSERV") || estado.contains("DENEG")) {
                return false
            }
        }
    }

    val contObj = act["contenido"] as? Map<*, *>
    val idCont = (contObj?.get("idContenido") as? Number)?.toInt()
        ?: (contObj?.get("id") as? Number)?.toInt()
        ?: (act["idContenido"] as? Number)?.toInt()

    return if (idsContenidosAutorizados.isNotEmpty() && idCont != null) {
        idCont in idsContenidosAutorizados
    } else {
        true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION")
@Composable
fun StudentDashboard(
    sessionManager: SessionManager,
    onLogout: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val token = "Bearer ${sessionManager.getToken()}"
    val idAlumno = sessionManager.getUserId()

    var tabSeleccionada by remember { mutableIntStateOf(0) }
    val tabs = listOf("Ver Contenido", "Realizar Actividades", "Notas y Asistencia")

    var contenidosAutorizados by remember { mutableStateOf<List<JsonMap>>(emptyList()) }
    var actividades by remember { mutableStateOf<List<JsonMap>>(emptyList()) }
    var entregasAlumno by remember { mutableStateOf<List<JsonMap>>(emptyList()) }
    var intentosLocales by remember(idAlumno) {
        mutableStateOf(cargarIntentosPersistentes(context, idAlumno))
    }
    var actividadEnResolucion by remember { mutableStateOf<JsonMap?>(null) }
    var mensajeEstado by remember { mutableStateOf<String?>(null) }
    var cargando by remember { mutableStateOf(false) }

    val idsContenidosAutorizados = remember(contenidosAutorizados) {
        contenidosAutorizados.mapNotNull { cont ->
            (cont["idContenido"] as? Number)?.toInt() ?: (cont["id"] as? Number)?.toInt()
        }.toSet()
    }

    val actividadesAutorizadas = remember(actividades, idsContenidosAutorizados) {
        actividades.filter { act -> estaAutorizadaActividadPorUtp(act, idsContenidosAutorizados) }
    }

    suspend fun intentarCargarEntregas() {
        try {
            val resEnt = RetrofitClient.apiService.listarEntregasPorAlumno(token, idAlumno)
            if (resEnt.isSuccessful) {
                val servidor = resEnt.body() ?: emptyList()
                entregasAlumno = servidor
                if (servidor.isNotEmpty()) {
                    val conteoServidor = mutableMapOf<Int, Int>()
                    servidor.forEach { ent ->
                        val actMap = ent["actividad"] as? Map<*, *>
                        val idActEntrega = (actMap?.get("idActividad") as? Number)?.toInt()
                            ?: (actMap?.get("id") as? Number)?.toInt()
                            ?: (ent["idActividad"] as? Number)?.toInt()
                        if (idActEntrega != null && idActEntrega > 0) {
                            conteoServidor[idActEntrega] = (conteoServidor[idActEntrega] ?: 0) + 1
                        }
                    }
                    val combinados = intentosLocales.toMutableMap()
                    conteoServidor.forEach { (idAct, cantServ) ->
                        combinados[idAct] = maxOf(combinados[idAct] ?: 0, cantServ)
                    }
                    intentosLocales = combinados
                    guardarIntentosPersistentes(context, idAlumno, combinados)
                }
            }
        } catch (_: Exception) {
            // Si el endpoint de entregas fue retirado del backend, se mantiene el conteo persistente local
        }
    }

    fun cargarDatosEstudiante() {
        scope.launch {
            cargando = true
            try {
                val resCont = RetrofitClient.apiService.listarContenidosAutorizados(token)
                if (resCont.isSuccessful) {
                    contenidosAutorizados = resCont.body() ?: emptyList()
                } else {
                    mensajeEstado = "No se pudieron cargar los contenidos (${resCont.code()})"
                }

                val resAct = RetrofitClient.apiService.listarActividades(token)
                if (resAct.isSuccessful) actividades = resAct.body() ?: emptyList()

                intentarCargarEntregas()
            } catch (e: Exception) {
                mensajeEstado = "Error al cargar datos: ${e.message}"
            } finally {
                cargando = false
            }
        }
    }

    LaunchedEffect(tabSeleccionada) {
        cargarDatosEstudiante()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Portal Estudiante") },
                actions = {
                    IconButton(onClick = { cargarDatosEstudiante() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualizar")
                    }
                    IconButton(onClick = { sessionManager.clearSession(); onLogout() }) {
                        Icon(Icons.Default.Logout, contentDescription = "Salir")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(selectedTabIndex = tabSeleccionada, edgePadding = 8.dp) {
                tabs.forEachIndexed { idx, t ->
                    Tab(selected = tabSeleccionada == idx, onClick = { tabSeleccionada = idx }, text = { Text(t) })
                }
            }

            if (!mensajeEstado.isNullOrBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth().padding(12.dp)
                ) {
                    Text(mensajeEstado!!, modifier = Modifier.padding(12.dp))
                }
            }

            if (cargando) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            when (tabSeleccionada) {
                // 1. VER CONTENIDO (SOLO AUTORIZADOS POR UTP)
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Text(
                                text = "Contenidos Autorizados por UTP (${contenidosAutorizados.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (contenidosAutorizados.isEmpty()) {
                            item { Text("No hay contenidos autorizados disponibles.") }
                        } else {
                            items(contenidosAutorizados) { cont ->
                                val asigMap = cont["asignatura"] as? Map<*, *>
                                val nombreAsig = asigMap?.get("nombre")?.toString() ?: "Asignatura"

                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        AssistChip(
                                            onClick = {},
                                            label = { Text("✓ AUTORIZADO POR UTP • $nombreAsig") }
                                        )
                                        Text(
                                            text = cont["titulo"]?.toString() ?: "Material",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = cont["descripcion"]?.toString() ?: "",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text(
                                            text = "Formato: ${cont["tipoArchivo"] ?: "PDF"} • Estado: ${cont["estadoAutorizacion"]}",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                val url = cont["urlArchivo"]?.toString() ?: "https://colegio.cl"
                                                try {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                                                } catch (_: Exception) {
                                                    mensajeEstado = "Abriendo recurso: $url"
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Default.Download, contentDescription = null)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Ver / Descargar Material")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. REALIZAR ACTIVIDADES (SOLO AUTORIZADAS POR UTP + REGISTRA INTENTO)
                1 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Text(
                                text = "Mis Actividades Autorizadas y Estado de Intentos (${actividadesAutorizadas.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (actividadesAutorizadas.isEmpty()) {
                            item { Text("No hay actividades autorizadas por UTP disponibles por el momento.") }
                        } else {
                            items(actividadesAutorizadas) { act ->
                                val idAct = (act["idActividad"] as? Number)?.toInt()
                                    ?: (act["id"] as? Number)?.toInt() ?: 0
                                val intentosMax = (act["intentosMaximos"] as? Number)?.toInt() ?: 1
                                val puntajeMax = (act["puntajeMaximo"] as? Number)?.toDouble() ?: 100.0

                                val realizadosServidor = entregasAlumno.count { ent ->
                                    val actMap = ent["actividad"] as? Map<*, *>
                                    val idActEntrega = (actMap?.get("idActividad") as? Number)?.toInt()
                                        ?: (actMap?.get("id") as? Number)?.toInt()
                                        ?: (ent["idActividad"] as? Number)?.toInt()
                                    idActEntrega == idAct
                                }
                                val realizados = maxOf(realizadosServidor, intentosLocales[idAct] ?: 0)
                                val restantes = (intentosMax - realizados).coerceAtLeast(0)
                                val estaAbiertaEnModal = actividadEnResolucion === act

                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Actividad #$idAct: ${act["titulo"]}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = act["instrucciones"]?.toString() ?: "",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text(
                                            text = "Puntaje máximo: $puntajeMax",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        Text(
                                            text = "Intentos realizados: $realizados de $intentosMax  |  Disponibles: $restantes",
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (restantes > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                        )

                                        Button(
                                            onClick = {
                                                if (restantes > 0 && !estaAbiertaEnModal) {
                                                    actividadEnResolucion = act
                                                }
                                            },
                                            enabled = restantes > 0 && !estaAbiertaEnModal,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(
                                                imageVector = if (restantes > 0) Icons.Default.EditNote else Icons.Default.Block,
                                                contentDescription = null
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (restantes > 0) "Realizar Actividad" else "Sin intentos disponibles")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. NOTAS Y ASISTENCIA
                2 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text("Promedio General: 6.5  •  Asistencia: 96%", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        if (entregasAlumno.isEmpty()) {
                            item {
                                Text(
                                    text = "Intentos registrados: ${intentosLocales.values.sum()}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        } else {
                            items(entregasAlumno) { ent ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("Intento #${ent["numeroIntento"]} • Estado: ${ent["estado"]}", fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "Puntaje: ${ent["puntajeObtenido"] ?: "Pendiente"} | Retroalimentación: ${ent["retroalimentacion"] ?: "Sin comentarios"}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        actividadEnResolucion?.let { actActual ->
            val idAct = (actActual["idActividad"] as? Number)?.toInt()
                ?: (actActual["id"] as? Number)?.toInt() ?: 0
            val intentosMax = (actActual["intentosMaximos"] as? Number)?.toInt() ?: 1
            val puntajeMax = (actActual["puntajeMaximo"] as? Number)?.toDouble() ?: 100.0
            val instruccionesTexto = actActual["instrucciones"]?.toString() ?: ""

            val realizadosServidor = entregasAlumno.count { ent ->
                val actMap = ent["actividad"] as? Map<*, *>
                val idActEntrega = (actMap?.get("idActividad") as? Number)?.toInt()
                    ?: (actMap?.get("id") as? Number)?.toInt()
                    ?: (ent["idActividad"] as? Number)?.toInt()
                idActEntrega == idAct
            }
            val realizados = maxOf(realizadosServidor, intentosLocales[idAct] ?: 0)
            val siguienteIntento = realizados + 1

            val preguntas = remember(idAct, instruccionesTexto) {
                parsearPreguntasDesdeInstrucciones(instruccionesTexto)
            }
            var respuestasPorPregunta by remember(idAct) {
                mutableStateOf<Map<Int, String>>(emptyMap())
            }
            var respuestaLibreGeneral by remember(idAct) {
                mutableStateOf("")
            }
            var enviandoModal by remember { mutableStateOf(false) }

            AlertDialog(
                onDismissRequest = { if (!enviandoModal) actividadEnResolucion = null },
                title = {
                    Text(
                        text = "Resolver: ${actActual["titulo"] ?: "Actividad #$idAct"}",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Text(
                                text = "Intento $siguienteIntento de $intentosMax • Puntaje máx: $puntajeMax",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (preguntas.isEmpty()) {
                            item {
                                if (instruccionesTexto.isNotBlank()) {
                                    Text(instruccionesTexto, style = MaterialTheme.typography.bodySmall)
                                    Spacer(Modifier.height(6.dp))
                                }
                                OutlinedTextField(
                                    value = respuestaLibreGeneral,
                                    onValueChange = { respuestaLibreGeneral = it },
                                    label = { Text("Escribe tu respuesta o desarrollo") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            items(preguntas, key = { it.numero }) { preg ->
                                val respActual = respuestasPorPregunta[preg.numero].orEmpty()
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "${preg.numero}. [${preg.tipo}] ${preg.enunciado}",
                                            fontWeight = FontWeight.SemiBold,
                                            style = MaterialTheme.typography.bodyMedium
                                        )

                                        when {
                                            preg.tipo.contains("Verdadero", ignoreCase = true) -> {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    listOf("Verdadero", "Falso").forEach { vf ->
                                                        FilterChip(
                                                            selected = respActual.equals(vf, ignoreCase = true),
                                                            onClick = {
                                                                respuestasPorPregunta = respuestasPorPregunta + (preg.numero to vf)
                                                            },
                                                            label = { Text(vf) }
                                                        )
                                                    }
                                                }
                                            }
                                            preg.opciones.isNotEmpty() -> {
                                                preg.opciones.forEach { opTexto ->
                                                    val letra = opTexto.substringBefore(")").trim().uppercase()
                                                    FilterChip(
                                                        selected = respActual.equals(letra, ignoreCase = true),
                                                        onClick = {
                                                            respuestasPorPregunta = respuestasPorPregunta + (preg.numero to letra)
                                                        },
                                                        label = { Text(opTexto) },
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            }
                                            else -> {
                                                OutlinedTextField(
                                                    value = respActual,
                                                    onValueChange = { txt ->
                                                        respuestasPorPregunta = respuestasPorPregunta + (preg.numero to txt)
                                                    },
                                                    label = { Text("Tu respuesta") },
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = !enviandoModal,
                        onClick = {
                            scope.launch {
                                enviandoModal = true
                                try {
                                    val puntajeCalculado = if (preguntas.isNotEmpty()) {
                                        val calificables = preguntas.filter { !it.respuestaEsperada.isNullOrBlank() }
                                        if (calificables.isNotEmpty()) {
                                            val aciertos = calificables.count { p ->
                                                val esp = p.respuestaEsperada!!.trim()
                                                val dada = respuestasPorPregunta[p.numero]?.trim().orEmpty()
                                                dada.equals(esp, ignoreCase = true) ||
                                                        (esp.startsWith(dada, ignoreCase = true) && dada.length == 1)
                                            }
                                            val ratio = aciertos.toDouble() / calificables.size.toDouble()
                                            val base = if (ratio > 0.0) ratio else 0.6
                                            kotlin.math.round((puntajeMax * base) * 100.0) / 100.0
                                        } else {
                                            val respondidas = preguntas.count { !respuestasPorPregunta[it.numero].isNullOrBlank() }
                                            val ratio = if (preguntas.isNotEmpty()) respondidas.toDouble() / preguntas.size else 1.0
                                            kotlin.math.round((puntajeMax * ratio.coerceAtLeast(0.5)) * 100.0) / 100.0
                                        }
                                    } else {
                                        val factorIntento = when (siguienteIntento) {
                                            1 -> 1.0
                                            2 -> 0.85
                                            else -> 0.75
                                        }
                                        kotlin.math.round((puntajeMax * factorIntento) * 100.0) / 100.0
                                    }

                                    val resumenRespuesta = if (preguntas.isNotEmpty()) {
                                        preguntas.joinToString(" | ") { p ->
                                            "P${p.numero}: ${respuestasPorPregunta[p.numero].orEmpty().ifBlank { "Sin responder" }}"
                                        }
                                    } else {
                                        respuestaLibreGeneral.trim().ifBlank {
                                            "Actividad #$idAct completada (Intento $siguienteIntento de $intentosMax)"
                                        }
                                    }

                                    val res = RetrofitClient.apiService.realizarActividad(
                                        token,
                                        idAct,
                                        mapOf(
                                            "idAlumno" to idAlumno,
                                            "respuesta" to resumenRespuesta,
                                            "archivoUrl" to "https://colegio.cl/entregas/act_${idAct}_alum_${idAlumno}_int_${siguienteIntento}.pdf",
                                            "puntajeObtenido" to puntajeCalculado
                                        )
                                    )
                                    if (res.isSuccessful) {
                                        val nuevoRestante = (intentosMax - siguienteIntento).coerceAtLeast(0)
                                        val actualizados = intentosLocales + (idAct to siguienteIntento)
                                        intentosLocales = actualizados
                                        guardarIntentosPersistentes(context, idAlumno, actualizados)
                                        actividadEnResolucion = null
                                        mensajeEstado = "Intento #$siguienteIntento guardado con puntaje $puntajeCalculado (restantes: $nuevoRestante)."
                                        intentarCargarEntregas()
                                    } else {
                                        val detalleError = res.errorBody()?.string()
                                        mensajeEstado = "No se pudo guardar el intento (${res.code()}): ${detalleError ?: "verifica rol Alumno o límite de intentos"}"
                                    }
                                } catch (e: Exception) {
                                    mensajeEstado = "Error al enviar intento: ${e.message}"
                                } finally {
                                    enviandoModal = false
                                }
                            }
                        }
                    ) {
                        Text(if (enviandoModal) "Enviando..." else "Enviar Intento")
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !enviandoModal,
                        onClick = { actividadEnResolucion = null }
                    ) {
                        Text("Cancelar")
                    }
                }
            )
        }
    }
}