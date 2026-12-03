package com.example.mpazpro6.ui.teacher

import android.content.Intent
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
import com.example.mpazpro6.network.RetrofitClient
import com.example.educativa_app.util.SessionManager
import kotlinx.coroutines.launch

private data class PreguntaBorrador(
    val id: Long,
    val tipo: String,
    val enunciado: String,
    val opciones: List<String> = emptyList(),
    val respuestaCorrecta: String
)

private fun formatearInstruccionesConPreguntas(
    instruccionesBase: String,
    preguntas: List<PreguntaBorrador>
): String {
    val sb = StringBuilder()
    if (instruccionesBase.isNotBlank()) {
        sb.appendLine(instruccionesBase.trim())
    }
    if (preguntas.isNotEmpty()) {
        if (sb.isNotEmpty()) sb.appendLine()
        sb.appendLine("--- PREGUNTAS ---")
        preguntas.forEachIndexed { index, p ->
            sb.appendLine("${index + 1}. [${p.tipo}] ${p.enunciado.trim()}")
            if (p.tipo == "Selección múltiple" && p.opciones.isNotEmpty()) {
                p.opciones.forEachIndexed { i, op ->
                    val letra = ('A' + i)
                    sb.appendLine("   $letra) ${op.trim()}")
                }
            }
            if (p.respuestaCorrecta.isNotBlank()) {
                sb.appendLine("   Respuesta: ${p.respuestaCorrecta.trim()}")
            }
        }
    }
    return sb.toString().trim()
}

private fun extraerIdProfesorDeMapa(mapa: Map<*, *>): Int? {
    val directo = (mapa["idProfesor"] as? Number)?.toInt()
        ?: (mapa["id_profesor"] as? Number)?.toInt()
    if (directo != null) return directo

    val profObj = mapa["profesor"] as? Map<*, *>
    return (profObj?.get("idProfesor") as? Number)?.toInt()
        ?: (profObj?.get("id") as? Number)?.toInt()
}

private fun estaAutorizadoPorUtp(mapa: Map<*, *>?, porDefecto: Boolean = false): Boolean {
    if (mapa == null) return porDefecto

    val flagsBool = listOf(
        "autorizadoUtp", "autorizadaUtp", "autorizadoPorUtp", "autorizadaPorUtp",
        "aprobadoUtp", "aprobadaUtp", "validadoUtp", "validadaUtp", "autorizado", "aprobado"
    )
    for (clave in flagsBool) {
        val valor = mapa[clave]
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
        val estado = mapa[clave]?.toString()?.trim()?.uppercase().orEmpty()
        if (estado.isNotBlank()) {
            if (estado.contains("AUTORIZ") || estado.contains("APROB") || estado.contains("VALID")) {
                return true
            }
            if (estado.contains("PEND") || estado.contains("RECHAZ") || estado.contains("OBSERV") || estado.contains("DENEG")) {
                return false
            }
        }
    }

    val utpObj = mapa["utp"] as? Map<*, *>
    if (utpObj != null) {
        return estaAutorizadoPorUtp(utpObj, porDefecto)
    }

    return porDefecto
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION")
@Composable
fun TeacherDashboard(
    sessionManager: SessionManager,
    onLogout: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val token = "Bearer ${sessionManager.getToken()}"
    val idProfesor = sessionManager.getUserId()

    var tabSeleccionada by remember { mutableIntStateOf(0) }
    val tabs = listOf("Contenidos", "Intentos Actividades", "Informe Pedagógico")

    var listaContenidos by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var listaActividades by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var mensajeEstado by remember { mutableStateOf<String?>(null) }
    var cargando by remember { mutableStateOf(false) }

    // 1. Unidades / asignaturas del área del profesor autorizadas por UTP
    val unidadesYAsignaturasAutorizadas = remember(listaContenidos, idProfesor) {
        listaContenidos.mapNotNull { cont ->
            val asig = cont["asignatura"] as? Map<*, *> ?: return@mapNotNull null
            val idAsigMapa = (asig["idAsignatura"] as? Number)?.toInt()
                ?: (asig["id"] as? Number)?.toInt()
                ?: return@mapNotNull null
            val nombreAsig = asig["nombre"]?.toString() ?: "Asignatura #$idAsigMapa"

            val unidadObj = cont["unidad"] as? Map<*, *>
            val profDeUnidad = unidadObj?.let { extraerIdProfesorDeMapa(it) }
            val profDeAsig = extraerIdProfesorDeMapa(asig)
            val profCont = extraerIdProfesorDeMapa(cont)
            val contAutorizado = estaAutorizadoPorUtp(cont, porDefecto = false)

            val esResponsable = (profDeUnidad == idProfesor) ||
                    (profDeAsig == idProfesor) ||
                    (profCont == idProfesor && contAutorizado)

            if (!esResponsable) return@mapNotNull null

            val unidadNombre = unidadObj?.get("nombre")?.toString()
                ?: unidadObj?.get("titulo")?.toString()
                ?: cont["unidadNombre"]?.toString()
                ?: cont["unidad"]?.toString()?.takeIf { !it.startsWith("{") }

            val unidadAutorizada = if (unidadObj != null) {
                estaAutorizadoPorUtp(unidadObj, porDefecto = false) || contAutorizado
            } else {
                estaAutorizadoPorUtp(asig, porDefecto = true) || contAutorizado
            }

            if (unidadAutorizada) {
                val etiqueta =
                    if (!unidadNombre.isNullOrBlank()) "$nombreAsig • $unidadNombre" else nombreAsig
                idAsigMapa to etiqueta
            } else {
                null
            }
        }.distinctBy { it.first }
    }

    val idsUnidadesAutorizadas = remember(unidadesYAsignaturasAutorizadas) {
        unidadesYAsignaturasAutorizadas.map { it.first }.toSet()
    }

    // 2. Contenidos del área del profesor autorizados por UTP
    val contenidosAutorizadosDelProfesor =
        remember(listaContenidos, idsUnidadesAutorizadas, idProfesor) {
            listaContenidos.filter { cont ->
                val asig = cont["asignatura"] as? Map<*, *>
                val idAsigCont = (asig?.get("idAsignatura") as? Number)?.toInt()
                    ?: (asig?.get("id") as? Number)?.toInt()
                val profCont = extraerIdProfesorDeMapa(cont)
                val profAsig = asig?.let { extraerIdProfesorDeMapa(it) }

                val esDeSuArea = (profCont == idProfesor) ||
                        (profAsig == idProfesor) ||
                        (idAsigCont != null && idAsigCont in idsUnidadesAutorizadas)

                val contAutorizado = estaAutorizadoPorUtp(cont, porDefecto = false)
                val unidadObj = cont["unidad"] as? Map<*, *>
                val unidadOk = if (unidadObj != null) {
                    estaAutorizadoPorUtp(unidadObj, porDefecto = false) || contAutorizado
                } else {
                    true
                }
                esDeSuArea && contAutorizado && unidadOk
            }
        }

    val idsContenidosAutorizados = remember(contenidosAutorizadosDelProfesor) {
        contenidosAutorizadosDelProfesor.mapNotNull { cont ->
            (cont["idContenido"] as? Number)?.toInt() ?: (cont["id"] as? Number)?.toInt()
        }.toSet()
    }

    // 3. Actividades del área del profesor autorizadas por UTP
    val actividadesAutorizadasDelProfesor =
        remember(listaActividades, idsContenidosAutorizados, idProfesor) {
            listaActividades.filter { act ->
                val profAct = extraerIdProfesorDeMapa(act)
                val contObj = act["contenido"] as? Map<*, *>
                val idContActMapa = (contObj?.get("idContenido") as? Number)?.toInt()
                    ?: (contObj?.get("id") as? Number)?.toInt()
                    ?: (act["idContenido"] as? Number)?.toInt()
                val esDeSuArea = (profAct == idProfesor) ||
                        (idContActMapa != null && idContActMapa in idsContenidosAutorizados)

                val tieneEstadoPropio = listOf(
                    "autorizadoUtp", "autorizadaUtp", "autorizadoPorUtp", "autorizadaPorUtp",
                    "estadoAutorizacion", "estadoUtp", "estado"
                ).any { act[it] != null }
                val actAutorizada =
                    if (tieneEstadoPropio) estaAutorizadoPorUtp(act, porDefecto = false) else true
                val contAutorizado = if (contObj != null) {
                    estaAutorizadoPorUtp(
                        contObj,
                        porDefecto = idContActMapa in idsContenidosAutorizados
                    )
                } else {
                    idContActMapa == null || idContActMapa in idsContenidosAutorizados
                }

                esDeSuArea && actAutorizada && contAutorizado
            }
        }

    // 1. CrearContenido
    var idAsig by remember { mutableStateOf("1") }
    var tituloMat by remember { mutableStateOf("") }
    var descMat by remember { mutableStateOf("") }
    var tipoArchivo by remember { mutableStateOf("PDF") }
    var urlArchivo by remember { mutableStateOf("https://colegio.cl/docs/guia_nueva.pdf") }

    // 2. DefinirIntentoActividades + Constructor de preguntas
    var idContAct by remember { mutableStateOf("1") }
    var tituloAct by remember { mutableStateOf("") }
    var instAct by remember { mutableStateOf("") }
    var intentosCrear by remember { mutableStateOf("2") }

    val tiposPregunta = listOf("Verdadero / Falso", "Selección múltiple", "Respuesta breve")
    var tipoPreguntaSel by remember { mutableStateOf(tiposPregunta.first()) }
    var enunciadoPregunta by remember { mutableStateOf("") }
    var vfCorrecta by remember { mutableStateOf("Verdadero") }
    var op1 by remember { mutableStateOf("") }
    var op2 by remember { mutableStateOf("") }
    var op3 by remember { mutableStateOf("") }
    var op4 by remember { mutableStateOf("") }
    var correctaMultiple by remember { mutableStateOf("A") }
    var respuestaBreve by remember { mutableStateOf("") }
    var preguntasAgregadas by remember { mutableStateOf<List<PreguntaBorrador>>(emptyList()) }

    var idActModificar by remember { mutableStateOf("1") }
    var nuevosIntentosMax by remember { mutableStateOf("3") }

    // 3. Validar informe pedagógico
    var informeValidado by remember { mutableStateOf(false) }
    var idInformeActual by remember { mutableStateOf<Int?>(null) }
    var idAsigInforme by remember { mutableStateOf("1") }
    var tituloInforme by remember { mutableStateOf("") }
    var periodoInforme by remember { mutableStateOf("2026-S2") }
    var resumenInforme by remember { mutableStateOf("") }

    fun cargarDatosDocente() {
        scope.launch {
            cargando = true
            try {
                val resCont = RetrofitClient.apiService.listarTodosContenidos(token)
                if (resCont.isSuccessful) listaContenidos = resCont.body() ?: emptyList()

                val resAct = RetrofitClient.apiService.listarActividades(token)
                if (resAct.isSuccessful) listaActividades = resAct.body() ?: emptyList()
            } catch (e: Exception) {
                mensajeEstado = "Error de conexión: ${e.message}"
            } finally {
                cargando = false
            }
        }
    }

    LaunchedEffect(Unit) { cargarDatosDocente() }

    LaunchedEffect(
        unidadesYAsignaturasAutorizadas,
        contenidosAutorizadosDelProfesor,
        actividadesAutorizadasDelProfesor
    ) {
        if (unidadesYAsignaturasAutorizadas.isNotEmpty()) {
            val primeraUnidad = unidadesYAsignaturasAutorizadas.first().first.toString()
            if (idAsig.toIntOrNull() !in idsUnidadesAutorizadas) {
                idAsig = primeraUnidad
            }
            if (idAsigInforme.toIntOrNull() !in idsUnidadesAutorizadas) {
                idAsigInforme = primeraUnidad
            }
        }
        if (contenidosAutorizadosDelProfesor.isNotEmpty()) {
            val primerCont = contenidosAutorizadosDelProfesor.first()
            val idPrimerCont = (primerCont["idContenido"] as? Number)?.toInt()
                ?: (primerCont["id"] as? Number)?.toInt()
            if (idPrimerCont != null && idContAct.toIntOrNull() !in idsContenidosAutorizados) {
                idContAct = idPrimerCont.toString()
            }
        }
        if (actividadesAutorizadasDelProfesor.isNotEmpty()) {
            val idsActsPermitidas = actividadesAutorizadasDelProfesor.mapNotNull {
                (it["idActividad"] as? Number)?.toInt() ?: (it["id"] as? Number)?.toInt()
            }.toSet()
            val primeraAct = idsActsPermitidas.firstOrNull()
            if (primeraAct != null && idActModificar.toIntOrNull() !in idsActsPermitidas) {
                idActModificar = primeraAct.toString()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Panel Docente") },
                actions = {
                    IconButton(onClick = { cargarDatosDocente() }) {
                        Icon(
                            Icons.Default.Refresh,
                            "Actualizar"
                        )
                    }
                    IconButton(onClick = { sessionManager.clearSession(); onLogout() }) {
                        Icon(Icons.Default.Logout, "Salir")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(selectedTabIndex = tabSeleccionada, edgePadding = 8.dp) {
                tabs.forEachIndexed { idx, t ->
                    Tab(
                        selected = tabSeleccionada == idx,
                        onClick = { tabSeleccionada = idx },
                        text = { Text(t) })
                }
            }

            mensajeEstado?.let {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth().padding(12.dp)
                ) { Text(it, modifier = Modifier.padding(12.dp)) }
            }

            if (cargando) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            when (tabSeleccionada) {
                // 1. CREAR CONTENIDO Y CONSULTAR (ÁREA DEL PROFESOR + AUTORIZADO POR UTP)
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Text(
                                "Crear Contenido de Estudio",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )

                            if (unidadesYAsignaturasAutorizadas.isNotEmpty()) {
                                Text(
                                    "Unidades / Áreas autorizadas por UTP:",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    unidadesYAsignaturasAutorizadas.forEach { (idU, etiquetaU) ->
                                        FilterChip(
                                            selected = idAsig == idU.toString(),
                                            onClick = { idAsig = idU.toString() },
                                            label = { Text("$etiquetaU (#$idU)") }
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = idAsig,
                                onValueChange = { idAsig = it },
                                label = { Text("ID Unidad / Asignatura autorizada por UTP") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = tituloMat,
                                onValueChange = { tituloMat = it },
                                label = { Text("Título del Material") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = descMat,
                                onValueChange = { descMat = it },
                                label = { Text("Descripción") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = tipoArchivo,
                                onValueChange = { tipoArchivo = it },
                                label = { Text("Tipo Archivo (PDF, PPTX, VIDEO)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = urlArchivo,
                                onValueChange = { urlArchivo = it },
                                label = { Text("URL Archivo") },
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    val asigElegida = idAsig.toIntOrNull()
                                    if (asigElegida == null) {
                                        mensajeEstado = "Ingresa un ID de unidad/asignatura válido."
                                        return@Button
                                    }
                                    if (idsUnidadesAutorizadas.isNotEmpty() && asigElegida !in idsUnidadesAutorizadas) {
                                        mensajeEstado =
                                            "Solo puedes subir contenido en unidades/asignaturas de tu área autorizadas por UTP."
                                        return@Button
                                    }
                                    scope.launch {
                                        val res = RetrofitClient.apiService.subirContenido(
                                            token,
                                            mapOf(
                                                "idProfesor" to idProfesor,
                                                "idAsignatura" to asigElegida,
                                                "titulo" to tituloMat,
                                                "descripcion" to descMat,
                                                "tipoArchivo" to tipoArchivo,
                                                "urlArchivo" to urlArchivo
                                            )
                                        )
                                        if (res.isSuccessful) {
                                            mensajeEstado =
                                                "Contenido creado en tu unidad autorizada por UTP."
                                            tituloMat = ""; descMat = ""
                                            cargarDatosDocente()
                                        } else {
                                            mensajeEstado =
                                                "Error al crear contenido (${res.code()})"
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Crear Contenido") }
                        }

                        item {
                            Text(
                                "Contenidos Autorizados por UTP en tu Área (${contenidosAutorizadosDelProfesor.size})",
                                fontWeight = FontWeight.Bold
                            )
                        }

                        items(contenidosAutorizadosDelProfesor) { cont ->
                            val idC = (cont["idContenido"] as? Number)?.toInt()
                                ?: (cont["id"] as? Number)?.toInt() ?: 0
                            val asigMap = cont["asignatura"] as? Map<*, *>
                            val nomAsig = asigMap?.get("nombre")?.toString() ?: ""
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        "ID #$idC • ${cont["titulo"]}",
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (nomAsig.isNotBlank()) {
                                        Text(
                                            "Área: $nomAsig",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    Text(
                                        cont["descripcion"]?.toString() ?: "",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        "Autorización UTP: ${cont["estadoAutorizacion"] ?: "AUTORIZADO"} | Formato: ${cont["tipoArchivo"]}",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. DEFINIR INTENTO ACTIVIDADES Y CREAR ACTIVIDAD CON PREGUNTAS (ÁREA + UTP)
                1 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Text(
                                "Definir Intentos en Actividad Autorizada por UTP",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedTextField(
                                value = idActModificar,
                                onValueChange = { idActModificar = it },
                                label = { Text("ID Actividad autorizada de tu Área") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = nuevosIntentosMax,
                                onValueChange = { nuevosIntentosMax = it },
                                label = { Text("Nuevo Límite de Intentos Máximos") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    val idAct = idActModificar.toIntOrNull()
                                    val idsActsPermitidas =
                                        actividadesAutorizadasDelProfesor.mapNotNull {
                                            (it["idActividad"] as? Number)?.toInt()
                                                ?: (it["id"] as? Number)?.toInt()
                                        }.toSet()
                                    if (idAct == null || (idsActsPermitidas.isNotEmpty() && idAct !in idsActsPermitidas)) {
                                        mensajeEstado =
                                            "Solo puedes modificar actividades de tu área autorizadas por UTP."
                                        return@Button
                                    }
                                    scope.launch {
                                        val maxInt = nuevosIntentosMax.toIntOrNull() ?: 2
                                        val res = RetrofitClient.apiService.definirIntentoActividad(
                                            token,
                                            idAct,
                                            maxInt
                                        )
                                        if (res.isSuccessful) {
                                            mensajeEstado =
                                                "Límite de intentos de la Actividad #$idAct actualizado a $maxInt intentos."
                                            cargarDatosDocente()
                                        } else {
                                            mensajeEstado = "No se pudo actualizar (${res.code()})"
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Actualizar Límite de Intentos") }
                        }

                        item {
                            HorizontalDivider()
                            Text(
                                "Crear Nueva Actividad y Agregar Preguntas",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )

                            if (contenidosAutorizadosDelProfesor.isNotEmpty()) {
                                Text(
                                    "Contenidos y unidades autorizados por UTP en tu área:",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                contenidosAutorizadosDelProfesor.forEach { cont ->
                                    val idC = (cont["idContenido"] as? Number)?.toInt()
                                        ?: (cont["id"] as? Number)?.toInt() ?: return@forEach
                                    FilterChip(
                                        selected = idContAct == idC.toString(),
                                        onClick = { idContAct = idC.toString() },
                                        label = { Text("#$idC • ${cont["titulo"]}") }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = idContAct,
                                onValueChange = { idContAct = it },
                                label = { Text("ID Contenido Asociado (autorizado por UTP)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = tituloAct,
                                onValueChange = { tituloAct = it },
                                label = { Text("Título Actividad") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = instAct,
                                onValueChange = { instAct = it },
                                label = { Text("Instrucciones Generales") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = intentosCrear,
                                onValueChange = { intentosCrear = it },
                                label = { Text("Intentos Máximos Permitidos") },
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(Modifier.height(6.dp))
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Constructor de Preguntas", fontWeight = FontWeight.Bold)

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        tiposPregunta.forEach { tipo ->
                                            FilterChip(
                                                selected = tipoPreguntaSel == tipo,
                                                onClick = { tipoPreguntaSel = tipo },
                                                label = { Text(tipo, maxLines = 1) }
                                            )
                                        }
                                    }

                                    OutlinedTextField(
                                        value = enunciadoPregunta,
                                        onValueChange = { enunciadoPregunta = it },
                                        label = { Text("Enunciado de la pregunta") },
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    when (tipoPreguntaSel) {
                                        "Verdadero / Falso" -> {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                listOf("Verdadero", "Falso").forEach { opcionVf ->
                                                    FilterChip(
                                                        selected = vfCorrecta == opcionVf,
                                                        onClick = { vfCorrecta = opcionVf },
                                                        label = { Text("Correcta: $opcionVf") }
                                                    )
                                                }
                                            }
                                        }

                                        "Selección múltiple" -> {
                                            OutlinedTextField(
                                                value = op1,
                                                onValueChange = { op1 = it },
                                                label = { Text("Alternativa A") },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = op2,
                                                onValueChange = { op2 = it },
                                                label = { Text("Alternativa B") },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = op3,
                                                onValueChange = { op3 = it },
                                                label = { Text("Alternativa C") },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = op4,
                                                onValueChange = { op4 = it },
                                                label = { Text("Alternativa D") },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = correctaMultiple,
                                                onValueChange = {
                                                    correctaMultiple = it.uppercase().take(1)
                                                },
                                                label = { Text("Letra correcta (A, B, C o D)") },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }

                                        else -> {
                                            OutlinedTextField(
                                                value = respuestaBreve,
                                                onValueChange = { respuestaBreve = it },
                                                label = { Text("Respuesta esperada / pauta (opcional)") },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            if (enunciadoPregunta.isBlank()) {
                                                mensajeEstado =
                                                    "Escribe el enunciado antes de agregar la pregunta."
                                                return@Button
                                            }
                                            val nueva = when (tipoPreguntaSel) {
                                                "Verdadero / Falso" -> PreguntaBorrador(
                                                    id = System.nanoTime(),
                                                    tipo = tipoPreguntaSel,
                                                    enunciado = enunciadoPregunta,
                                                    respuestaCorrecta = vfCorrecta
                                                )

                                                "Selección múltiple" -> PreguntaBorrador(
                                                    id = System.nanoTime(),
                                                    tipo = tipoPreguntaSel,
                                                    enunciado = enunciadoPregunta,
                                                    opciones = listOf(
                                                        op1,
                                                        op2,
                                                        op3,
                                                        op4
                                                    ).filter { it.isNotBlank() },
                                                    respuestaCorrecta = correctaMultiple.ifBlank { "A" }
                                                )

                                                else -> PreguntaBorrador(
                                                    id = System.nanoTime(),
                                                    tipo = tipoPreguntaSel,
                                                    enunciado = enunciadoPregunta,
                                                    respuestaCorrecta = respuestaBreve
                                                )
                                            }
                                            preguntasAgregadas = preguntasAgregadas + nueva
                                            enunciadoPregunta = ""
                                            op1 = ""; op2 = ""; op3 = ""; op4 = ""; respuestaBreve =
                                            ""
                                            mensajeEstado =
                                                "Pregunta agregada (${preguntasAgregadas.size} en total)."
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Agregar Pregunta a la Actividad")
                                    }
                                }
                            }

                            preguntasAgregadas.forEachIndexed { idx, preg ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.padding(10.dp).fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "${idx + 1}. ${preg.enunciado}",
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                "${preg.tipo} • Respuesta: ${preg.respuestaCorrecta.ifBlank { "—" }}",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                        IconButton(onClick = {
                                            preguntasAgregadas =
                                                preguntasAgregadas.filterNot { it.id == preg.id }
                                        }) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Eliminar pregunta"
                                            )
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    val contElegido = idContAct.toIntOrNull()
                                    if (contElegido == null) {
                                        mensajeEstado = "Ingresa un ID de contenido válido."
                                        return@Button
                                    }
                                    if (idsContenidosAutorizados.isNotEmpty() && contElegido !in idsContenidosAutorizados) {
                                        mensajeEstado =
                                            "Solo puedes crear actividades en contenidos y unidades autorizados por UTP en tu área."
                                        return@Button
                                    }
                                    val instruccionesFinales = formatearInstruccionesConPreguntas(
                                        instAct,
                                        preguntasAgregadas
                                    )
                                    val tipoActividadBackend =
                                        if (preguntasAgregadas.any { it.tipo != "Respuesta breve" }) "Quiz" else "Tarea"
                                    scope.launch {
                                        val res = RetrofitClient.apiService.crearActividad(
                                            token,
                                            mapOf(
                                                "idContenido" to contElegido,
                                                "idProfesor" to idProfesor,
                                                "titulo" to tituloAct,
                                                "instrucciones" to instruccionesFinales,
                                                "tipoActividad" to tipoActividadBackend,
                                                "intentosMaximos" to (intentosCrear.toIntOrNull()
                                                    ?: 2),
                                                "puntajeMaximo" to 100.0
                                            )
                                        )
                                        if (res.isSuccessful) {
                                            mensajeEstado =
                                                "Actividad creada en tu área y contenido autorizado por UTP (${preguntasAgregadas.size} pregunta(s))."
                                            tituloAct = ""; instAct = ""
                                            preguntasAgregadas = emptyList()
                                            cargarDatosDocente()
                                        } else {
                                            mensajeEstado =
                                                "Error al crear actividad (${res.code()})"
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Crear Actividad (${preguntasAgregadas.size} preguntas)")
                            }
                        }

                        item {
                            Text(
                                "Actividades Autorizadas por UTP en tu Área (${actividadesAutorizadasDelProfesor.size})",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(actividadesAutorizadasDelProfesor) { act ->
                            val idA = (act["idActividad"] as? Number)?.toInt()
                                ?: (act["id"] as? Number)?.toInt() ?: 0
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        "ID #$idA • ${act["titulo"]}",
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "Intentos máximos configurados: ${act["intentosMaximos"]}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }
                }

// 3. GENERAR, VALIDAR Y DESCARGAR INFORME PEDAGÓGICO
                2 -> {
                    fun formatearBearer(rawToken: String): String {
                        val limpio = rawToken.trim()
                        return if (limpio.startsWith(
                                "Bearer ",
                                ignoreCase = true
                            )
                        ) limpio else "Bearer $limpio"
                    }

                    val idsContenidosAutorizados: Set<Int> = contenidosAutorizadosDelProfesor.mapNotNull { c ->
                        (c["idContenido"] as? Number)?.toInt()
                            ?: (c["id_contenido"] as? Number)?.toInt()
                            ?: (c["id"] as? Number)?.toInt()
                    }.toSet()

                    val actividadesAutorizadasCalculadas = listaActividades.filter { act ->
                        val estadoRaw = (
                                act["estadoAutorizacion"]
                                    ?: act["estado_autorizacion"]
                                    ?: act["estado"]
                                    ?: ""
                                ).toString().trim().uppercase()

                        val idContAct = (
                                (act["idContenido"] as? Number)?.toInt()
                                    ?: (act["id_contenido"] as? Number)?.toInt()
                                    ?: ((act["contenido"] as? Map<*, *>)?.get("idContenido") as? Number)?.toInt()
                                    ?: ((act["contenido"] as? Map<*, *>)?.get("id_contenido") as? Number)?.toInt()
                                )

                        val estaAutorizada = estadoRaw in setOf(
                            "AUTORIZADO", "AUTORIZADA", "APROBADO", "APROBADA",
                            "VALIDADO", "VALIDADA", "ACTIVO", "ACTIVA"
                        )
                        val perteneceAContenidoAutorizado =
                            idContAct != null && idContAct in idsContenidosAutorizados

                        estaAutorizada || perteneceAContenidoAutorizado
                    }

                    val idAsigActual = idAsigInforme.toIntOrNull()
                    val cantActividadesAutorizadas = if (idAsigActual != null) {
                        actividadesAutorizadasCalculadas.count { act ->
                            val idAsigAct = (
                                    (act["idAsignatura"] as? Number)?.toInt()
                                        ?: (act["id_asignatura"] as? Number)?.toInt()
                                        ?: ((act["contenido"] as? Map<*, *>)?.get("idAsignatura") as? Number)?.toInt()
                                        ?: ((act["contenido"] as? Map<*, *>)?.get("id_asignatura") as? Number)?.toInt()
                                        ?: ((act["asignatura"] as? Map<*, *>)?.get("idAsignatura") as? Number)?.toInt()
                                        ?: ((act["asignatura"] as? Map<*, *>)?.get("id_asignatura") as? Number)?.toInt()
                                    )
                            idAsigAct == null || idAsigAct == idAsigActual
                        }
                    } else {
                        actividadesAutorizadasCalculadas.size
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Text(
                                "Generar, Validar y Descargar Informe Pedagógico",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "Resumen Pedagógico Autorizado por UTP",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text("• Contenidos autorizados en tu área: ${contenidosAutorizadosDelProfesor.size}")
                                    Text("• Actividades autorizadas en tu área: $cantActividadesAutorizadas")
                                    Text("• Informe generado ID: ${idInformeActual ?: "Ninguno aún"}")
                                    Text(
                                        "• Estado validación: ${if (informeValidado) "VALIDADO" else "Pendiente de validación"}"
                                    )
                                }
                            }
                        }

                        item {
                            if (unidadesYAsignaturasAutorizadas.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    unidadesYAsignaturasAutorizadas.forEach { (idU, etiquetaU) ->
                                        FilterChip(
                                            selected = idAsigInforme == idU.toString(),
                                            onClick = { idAsigInforme = idU.toString() },
                                            label = { Text("$etiquetaU (#$idU)") }
                                        )
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = idAsigInforme,
                                onValueChange = { idAsigInforme = it },
                                label = { Text("ID Asignatura / Unidad autorizada por UTP") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = tituloInforme,
                                onValueChange = { tituloInforme = it },
                                label = { Text("Título del Informe") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = periodoInforme,
                                onValueChange = { periodoInforme = it },
                                label = { Text("Periodo (ej. 2026-S2)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = resumenInforme,
                                onValueChange = { resumenInforme = it },
                                label = { Text("Resumen de Desempeño") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))

                            Button(
                                onClick = {
                                    val asigInformeElegida = idAsigInforme.toIntOrNull()
                                    if (asigInformeElegida == null ||
                                        (idsUnidadesAutorizadas.isNotEmpty() && asigInformeElegida !in idsUnidadesAutorizadas)
                                    ) {
                                        mensajeEstado =
                                            "Solo puedes generar informes de unidades/asignaturas autorizadas por UTP en tu área."
                                        return@Button
                                    }
                                    if (tituloInforme.isBlank()) {
                                        mensajeEstado = "Ingresa un título para el informe."
                                        return@Button
                                    }
                                    if (token.isBlank()) {
                                        mensajeEstado =
                                            "Sesión sin token válido. Vuelve a iniciar sesión."
                                        return@Button
                                    }
                                    scope.launch {
                                        cargando = true
                                        try {
                                            val res = RetrofitClient.apiService.generarInforme(
                                                formatearBearer(token),
                                                mapOf(
                                                    "idProfesor" to idProfesor,
                                                    "idAsignatura" to asigInformeElegida,
                                                    "titulo" to tituloInforme.trim(),
                                                    "periodo" to periodoInforme.trim(),
                                                    "resumen" to resumenInforme.trim()
                                                )
                                            )
                                            if (res.isSuccessful) {
                                                val body = res.body()
                                                val nuevoId =
                                                    (body?.get("idInforme") as? Number)?.toInt()
                                                        ?: (body?.get("id_informe") as? Number)?.toInt()
                                                idInformeActual = nuevoId
                                                informeValidado = false
                                                mensajeEstado =
                                                    "Informe creado en base de datos${nuevoId?.let { " (ID #$it)" } ?: ""}."
                                            } else {
                                                val errorDetalle =
                                                    res.errorBody()?.string()?.take(160)
                                                mensajeEstado = if (!errorDetalle.isNullOrBlank()) {
                                                    "Error al generar informe (${res.code()}): $errorDetalle"
                                                } else {
                                                    "Error al generar informe (${res.code()})"
                                                }
                                            }
                                        } catch (e: Exception) {
                                            mensajeEstado = "Error de conexión: ${e.message}"
                                        } finally {
                                            cargando = false
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Assessment, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Generar Informe Pedagógico")
                            }
                        }

                        item {
                            OutlinedButton(
                                onClick = {
                                    val idObjetivo = idInformeActual
                                    if (idObjetivo == null) {
                                        mensajeEstado =
                                            "Primero genera un informe para obtener su ID."
                                        return@OutlinedButton
                                    }
                                    if (token.isBlank()) {
                                        mensajeEstado =
                                            "Sesión sin token válido. Vuelve a iniciar sesión."
                                        return@OutlinedButton
                                    }
                                    scope.launch {
                                        cargando = true
                                        try {
                                            val res = RetrofitClient.apiService.validarInforme(
                                                formatearBearer(token),
                                                idObjetivo
                                            )
                                            if (res.isSuccessful) {
                                                informeValidado = true
                                                mensajeEstado =
                                                    "Informe #$idObjetivo validado en el servidor."
                                            } else {
                                                mensajeEstado = "No se pudo validar (${res.code()})"
                                            }
                                        } catch (e: Exception) {
                                            mensajeEstado = "Error de conexión: ${e.message}"
                                        } finally {
                                            cargando = false
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.CheckCircle, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Validar Informe Pedagógico")
                            }
                        }

                        item {
                            Button(
                                onClick = {
                                    val idObjetivo = idInformeActual
                                    if (idObjetivo == null) {
                                        mensajeEstado =
                                            "Primero genera un informe para descargar su PDF."
                                        return@Button
                                    }
                                    if (token.isBlank()) {
                                        mensajeEstado =
                                            "Sesión sin token válido. Vuelve a iniciar sesión."
                                        return@Button
                                    }
                                    scope.launch {
                                        cargando = true
                                        try {
                                            val res = RetrofitClient.apiService.descargarInformePdf(
                                                formatearBearer(token),
                                                idObjetivo
                                            )
                                            if (res.isSuccessful && res.body() != null) {
                                                val outDir =
                                                    java.io.File(context.cacheDir, "informes")
                                                        .apply { mkdirs() }
                                                val outFile = java.io.File(
                                                    outDir,
                                                    "informe_pedagogico_$idObjetivo.pdf"
                                                )
                                                res.body()!!.byteStream().use { input ->
                                                    outFile.outputStream().use { output ->
                                                        input.copyTo(output)
                                                    }
                                                }
                                                val authority =
                                                    "${context.packageName}.fileprovider"
                                                val uri =
                                                    androidx.core.content.FileProvider.getUriForFile(
                                                        context,
                                                        authority,
                                                        outFile
                                                    )
                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(uri, "application/pdf")
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(
                                                    Intent.createChooser(
                                                        intent,
                                                        "Abrir informe PDF"
                                                    )
                                                )
                                                mensajeEstado =
                                                    "PDF del informe #$idObjetivo descargado."
                                            } else {
                                                mensajeEstado =
                                                    "No se pudo descargar el PDF (${res.code()})"
                                            }
                                        } catch (e: Exception) {
                                            mensajeEstado = "Error al descargar PDF: ${e.message}"
                                        } finally {
                                            cargando = false
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.PictureAsPdf, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Descargar Informe Pedagógico (PDF)")
                            }
                        }
                    }
                }
            }
        }
    }
}