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
import androidx.compose.ui.Alignment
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

    val regexEncabezado = Regex("""^(\d+)\.\s*\[([^]]+)\]\s*(.+)$""")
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

    return idsContenidosAutorizados.isEmpty() || idCont == null || idCont in idsContenidosAutorizados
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

    fun sincronizarConteoDesdeRegistros(registros: List<JsonMap>) {
        if (registros.isEmpty()) return
        val conteoServidor = mutableMapOf<Int, Int>()
        registros.forEach { reg ->
            val actMap = reg["actividad"] as? Map<*, *>
            val idActReg = (actMap?.get("idActividad") as? Number)?.toInt()
                ?: (actMap?.get("id") as? Number)?.toInt()
                ?: (reg["idActividad"] as? Number)?.toInt()
            if (idActReg != null && idActReg > 0) {
                conteoServidor[idActReg] = (conteoServidor[idActReg] ?: 0) + 1
            }
        }
        val combinados = intentosLocales.toMutableMap()
        conteoServidor.forEach { (idAct, cantServ) ->
            combinados[idAct] = maxOf(combinados[idAct] ?: 0, cantServ)
        }
        intentosLocales = combinados
        guardarIntentosPersistentes(context, idAlumno, combinados)
    }

    suspend fun intentarCargarEntregas() {
        try {
            val resEnt = RetrofitClient.apiService.listarEntregasPorAlumno(token, idAlumno)
            val listaEntregas = if (resEnt.isSuccessful) resEnt.body().orEmpty() else emptyList()
            val tienePuntajes = listaEntregas.any { (it["puntajeObtenido"] as? Number) != null }

            if (listaEntregas.isNotEmpty() && tienePuntajes) {
                entregasAlumno = listaEntregas
                sincronizarConteoDesdeRegistros(listaEntregas)
                return
            }

            try {
                val resIntentos = RetrofitClient.apiService.listarIntentosPorAlumno(token, idAlumno)
                if (resIntentos.isSuccessful) {
                    val listaIntentos = resIntentos.body().orEmpty()
                    if (listaIntentos.isNotEmpty()) {
                        val mapeados: List<JsonMap> = listaIntentos.map { item ->
                            val base = mutableMapOf<String, Any>(
                                "numeroIntento" to (item["numeroIntento"] ?: 1),
                                "estado" to (item["estado"] ?: "Calificado"),
                                "retroalimentacion" to (item["retroalimentacion"] ?: "Evaluación automática")
                            )
                            item["puntajeObtenido"]?.let { base["puntajeObtenido"] = it }
                            item["actividad"]?.let { base["actividad"] = it }
                            item["idActividad"]?.let { base["idActividad"] = it }
                            base
                        }
                        entregasAlumno = mapeados
                        sincronizarConteoDesdeRegistros(listaIntentos)
                        return
                    }
                }
            } catch (_: Exception) {
                // Si el endpoint de intentos no está disponible aún, se mantiene lo obtenido en entregas
            }

            entregasAlumno = listaEntregas
            if (listaEntregas.isNotEmpty()) {
                sincronizarConteoDesdeRegistros(listaEntregas)
            }
        } catch (_: Exception) {
            // Se mantiene el conteo persistente local si el servidor no responde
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
                    val puntajesMaximosPorActividad: Map<Int, Double> = actividades.mapNotNull { act ->
                        val rawId = act["idActividad"] ?: act["id"]
                        val rawPMax = act["puntajeMaximo"]
                        val id = (rawId as? Number)?.toInt()
                        val pMax = (rawPMax as? Number)?.toDouble()
                        if (id != null && pMax != null && pMax > 0.0) id to pMax else null
                    }.toMap()

                    val entregasConPuntaje = entregasAlumno.mapNotNull { ent ->
                        val puntaje = (ent["puntajeObtenido"] as? Number)?.toDouble() ?: return@mapNotNull null
                        val actMap = ent["actividad"] as? Map<*, *>
                        val idAct = (actMap?.get("idActividad") as? Number)?.toInt()
                            ?: (actMap?.get("id") as? Number)?.toInt()
                            ?: (ent["idActividad"] as? Number)?.toInt()
                        val pMax = (idAct?.let { puntajesMaximosPorActividad[it] } ?: 100.0).coerceAtLeast(1.0)
                        val logro = (puntaje / pMax).coerceIn(0.0, 1.0)
                        val nota = 1.0 + (logro * 6.0)
                        Pair(nota, logro)
                    }

                    val cantidadActividadesEvaluadas = entregasConPuntaje.size
                    val totalActividadesDisponibles = actividadesAutorizadas.size.coerceAtLeast(cantidadActividadesEvaluadas)
                    val promedioNota = if (cantidadActividadesEvaluadas > 0) {
                        val prom = entregasConPuntaje.map { it.first }.average()
                        kotlin.math.round(prom * 10.0) / 10.0
                    } else {
                        null
                    }
                    val progresoPromedio = if (cantidadActividadesEvaluadas > 0) {
                        entregasConPuntaje.map { it.second }.average().toFloat().coerceIn(0f, 1f)
                    } else {
                        0f
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (promedioNota != null) {
                                            "Promedio Calculado: ${"%.1f".format(promedioNota)}"
                                        } else {
                                            "Promedio Calculado: Sin calificaciones aún"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Actividades evaluadas: $cantidadActividadesEvaluadas de $totalActividadesDisponibles  •  Logro: ${(progresoPromedio * 100).toInt()}%",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    LinearProgressIndicator(
                                        progress = { progresoPromedio },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(10.dp)
                                    )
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
                                val puntajeNum = (ent["puntajeObtenido"] as? Number)?.toDouble()
                                val actMap = ent["actividad"] as? Map<*, *>
                                val idAct = (actMap?.get("idActividad") as? Number)?.toInt()
                                    ?: (actMap?.get("id") as? Number)?.toInt()
                                    ?: (ent["idActividad"] as? Number)?.toInt()
                                val pMax = (idAct?.let { puntajesMaximosPorActividad[it] } ?: 100.0).coerceAtLeast(1.0)
                                val notaIndividual = puntajeNum?.let {
                                    val logro = (it / pMax).coerceIn(0.0, 1.0)
                                    "%.1f".format(1.0 + (logro * 6.0))
                                } ?: "Pendiente"

                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = "Intento #${ent["numeroIntento"]} • Estado: ${ent["estado"]} • Nota: $notaIndividual",
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Puntaje: ${ent["puntajeObtenido"] ?: "Pendiente"} / ${pMax.toInt()} | Retroalimentación: ${ent["retroalimentacion"] ?: "Sin comentarios"}",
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
    }

    // Modal para resolver actividad
    actividadEnResolucion?.let { act ->
        val idAct = (act["idActividad"] as? Number)?.toInt()
            ?: (act["id"] as? Number)?.toInt() ?: 0
        val titulo = act["titulo"]?.toString() ?: "Actividad #$idAct"
        val instrucciones = act["instrucciones"]?.toString() ?: ""
        val puntajeMax = (act["puntajeMaximo"] as? Number)?.toDouble() ?: 100.0

        val preguntas = remember(act) { parsearPreguntasDesdeInstrucciones(instrucciones) }
        var respuestasUsuario by remember(act) { mutableStateOf(mapOf<Int, String>()) }
        var respuestaGeneral by remember(act) { mutableStateOf("") }
        var enviando by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = {
                if (!enviando) actividadEnResolucion = null
            },
            title = {
                Text(text = "Resolver: $titulo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (instrucciones.isNotBlank()) {
                        Text(
                            text = "Instrucciones:\n${instrucciones.substringBefore("--- PREGUNTAS ---").trim()}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    if (preguntas.isNotEmpty()) {
                        Text(
                            text = "Preguntas (${preguntas.size}):",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        preguntas.forEach { preg ->
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${preg.numero}. [${preg.tipo}] ${preg.enunciado}",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (preg.opciones.isNotEmpty()) {
                                    preg.opciones.forEach { opcion ->
                                        val letra = opcion.take(2).replace(")", "").trim()
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = respuestasUsuario[preg.numero] == letra || respuestasUsuario[preg.numero] == opcion,
                                                onClick = {
                                                    respuestasUsuario = respuestasUsuario.toMutableMap().apply {
                                                        put(preg.numero, letra)
                                                    }
                                                }
                                            )
                                            Text(text = opcion, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                } else {
                                    OutlinedTextField(
                                        value = respuestasUsuario[preg.numero] ?: "",
                                        onValueChange = { nuevaResp ->
                                            respuestasUsuario = respuestasUsuario.toMutableMap().apply {
                                                put(preg.numero, nuevaResp)
                                            }
                                        },
                                        label = { Text("Tu respuesta") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = preg.tipo == "Respuesta breve"
                                    )
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = respuestaGeneral,
                            onValueChange = { respuestaGeneral = it },
                            label = { Text("Escribe tu respuesta o solución aquí") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            maxLines = 5
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !enviando,
                    onClick = {
                        scope.launch {
                            enviando = true
                            try {
                                var puntajeObtenido = puntajeMax
                                if (preguntas.isNotEmpty()) {
                                    var correctas = 0
                                    var evaluables = 0
                                    preguntas.forEach { p ->
                                        val esp = p.respuestaEsperada?.trim()?.uppercase()
                                        if (!esp.isNullOrBlank()) {
                                            evaluables++
                                            val userResp = respuestasUsuario[p.numero]?.trim()?.uppercase()
                                            if (userResp != null && (userResp == esp || userResp.startsWith(esp))) {
                                                correctas++
                                            }
                                        }
                                    }
                                    if (evaluables > 0) {
                                        puntajeObtenido = (correctas.toDouble() / evaluables.toDouble()) * puntajeMax
                                    }
                                }

                                val puntajeRedondeado = kotlin.math.round(puntajeObtenido * 100.0) / 100.0
                                val textoRespuestas = if (preguntas.isNotEmpty()) {
                                    respuestasUsuario.entries.joinToString("; ") { "P${it.key}: ${it.value}" }
                                } else {
                                    respuestaGeneral.ifBlank { "Entrega enviada" }
                                }

                                val body: JsonMap = mapOf(
                                    "idAlumno" to idAlumno,
                                    "idActividad" to idAct,
                                    "respuesta" to textoRespuestas,
                                    "respuestas" to textoRespuestas,
                                    "puntajeObtenido" to puntajeRedondeado,
                                    "estado" to "ENTREGADO"
                                )

                                var exitoso = false
                                var errorMsg: String? = null
                                try {
                                    val resRealizar = RetrofitClient.apiService.realizarActividad(token, idAct, body)
                                    exitoso = resRealizar.isSuccessful
                                    if (!exitoso) {
                                        errorMsg = resRealizar.errorBody()?.string()
                                    }
                                } catch (e: Exception) {
                                    errorMsg = e.message
                                }

                                if (!exitoso) {
                                    try {
                                        val resEntrega = RetrofitClient.apiService.enviarEntrega(token, body)
                                        exitoso = resEntrega.isSuccessful
                                        if (exitoso) {
                                            errorMsg = null
                                        } else if (errorMsg == null) {
                                            errorMsg = resEntrega.errorBody()?.string()
                                        }
                                    } catch (e: Exception) {
                                        if (errorMsg == null) errorMsg = e.message
                                    }
                                }

                                if (exitoso) {
                                    val conteoActual = intentosLocales[idAct] ?: 0
                                    val nuevosIntentos = intentosLocales.toMutableMap()
                                    nuevosIntentos[idAct] = conteoActual + 1
                                    intentosLocales = nuevosIntentos
                                    guardarIntentosPersistentes(context, idAlumno, nuevosIntentos)

                                    mensajeEstado = "Actividad #$idAct entregada con éxito."
                                    actividadEnResolucion = null
                                    cargarDatosEstudiante()
                                } else {
                                    mensajeEstado = "No se pudo registrar el intento: ${errorMsg ?: "verifica intentos o permisos"}"
                                }
                            } catch (e: Exception) {
                                mensajeEstado = "Error al enviar la entrega: ${e.message}"
                            } finally {
                                enviando = false
                            }
                        }
                    }
                ) {
                    if (enviando) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Enviar Intento")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !enviando,
                    onClick = { actividadEnResolucion = null }
                ) {
                    Text("Cancelar")
                }
            }
        )
    }
}