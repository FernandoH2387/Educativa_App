package com.example.mpazpro6.ui.utp

import android.content.Context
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

private const val PREFS_UTP_NAME = "utp_autorizaciones_prefs"
private const val KEY_ACTIVIDADES_APROBADAS = "actividades_aprobadas_ids"

private fun cargarIdsActividadesAprobadas(context: Context): Set<Int> {
    val prefs = context.getSharedPreferences(PREFS_UTP_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getStringSet(KEY_ACTIVIDADES_APROBADAS, emptySet()).orEmpty()
    return raw.mapNotNull { it.toIntOrNull() }.toSet()
}

private fun guardarIdsActividadesAprobadas(context: Context, ids: Set<Int>) {
    val prefs = context.getSharedPreferences(PREFS_UTP_NAME, Context.MODE_PRIVATE)
    prefs.edit()
        .putStringSet(KEY_ACTIVIDADES_APROBADAS, ids.map { it.toString() }.toSet())
        .apply()
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION")
@Composable
fun UtpDashboard(
    sessionManager: SessionManager,
    onLogout: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val token = "Bearer ${sessionManager.getToken()}"
    val idUtp = sessionManager.getUserId()

    var tabSeleccionada by remember { mutableIntStateOf(0) }
    val tabs = listOf("Autorizar Contenido", "Autorizar Actividades", "Gestión Curricular")

    var contenidosPendientes by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var todosContenidos by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var actividades by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var idsActividadesAprobadasPersistentes by remember {
        mutableStateOf(cargarIdsActividadesAprobadas(context))
    }
    var estadosActividadesLocales by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var asignaturas by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var retroalimentacion by remember { mutableStateOf("") }
    var mensajeEstado by remember { mutableStateOf<String?>(null) }
    var cargando by remember { mutableStateOf(false) }

    // Campos Gestión Curricular
    var codigoAsig by remember { mutableStateOf("") }
    var nombreAsig by remember { mutableStateOf("") }
    var descAsig by remember { mutableStateOf("") }
    var idProfAsig by remember { mutableStateOf("1") }

    fun estadoActividadActual(idAct: Int, act: Map<String, Any>): String {
        if (idAct in idsActividadesAprobadasPersistentes) return "Autorizado"
        return estadosActividadesLocales[idAct]
            ?: act["estadoAutorizacion"]?.toString()
            ?: act["estadoUtp"]?.toString()
            ?: act["estado"]?.toString()
            ?: "Pendiente"
    }

    fun estaActividadAprobada(idAct: Int, act: Map<String, Any>): Boolean {
        if (idAct in idsActividadesAprobadasPersistentes) return true

        val flagBool = act["autorizadoUtp"] as? Boolean
            ?: act["autorizadaUtp"] as? Boolean
            ?: act["autorizado"] as? Boolean
        if (flagBool == true) return true

        val estado = estadoActividadActual(idAct, act).trim().uppercase()
        return estado.contains("AUTORIZ") || estado.contains("APROB") || estado.contains("VALID")
    }

    fun cargarDatos() {
        scope.launch {
            cargando = true
            try {
                val resPend = RetrofitClient.apiService.listarContenidosPendientes(token)
                if (resPend.isSuccessful) contenidosPendientes = resPend.body() ?: emptyList()

                val resTodos = RetrofitClient.apiService.listarTodosContenidos(token)
                if (resTodos.isSuccessful) todosContenidos = resTodos.body() ?: emptyList()

                val resAct = RetrofitClient.apiService.listarActividades(token)
                if (resAct.isSuccessful) actividades = resAct.body() ?: emptyList()

                val resAsig = RetrofitClient.apiService.listarAsignaturas(token)
                if (resAsig.isSuccessful) asignaturas = resAsig.body() ?: emptyList()
            } catch (e: Exception) {
                mensajeEstado = "Error de conexión: ${e.message}"
            } finally {
                cargando = false
            }
        }
    }

    LaunchedEffect(Unit) { cargarDatos() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Panel UTP") },
                actions = {
                    IconButton(onClick = { cargarDatos() }) { Icon(Icons.Default.Refresh, "Actualizar") }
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
                    Tab(selected = tabSeleccionada == idx, onClick = { tabSeleccionada = idx }, text = { Text(t) })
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
                // 1. AUTORIZAR CONTENIDO
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Text("Autorización de Contenidos Docentes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = retroalimentacion,
                                onValueChange = { retroalimentacion = it },
                                label = { Text("Observación pedagógica (opcional)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (contenidosPendientes.isEmpty()) {
                            item { Text("No hay contenidos pendientes de autorización.") }
                        } else {
                            items(contenidosPendientes) { cont ->
                                val idCont = (cont["idContenido"] as? Number)?.toInt() ?: (cont["id"] as? Number)?.toInt() ?: 0
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(cont["titulo"]?.toString() ?: "Contenido #$idCont", fontWeight = FontWeight.Bold)
                                        Text(cont["descripcion"]?.toString() ?: "", style = MaterialTheme.typography.bodySmall)
                                        Text("Estado actual: ${cont["estadoAutorizacion"] ?: "Pendiente"} | Tipo: ${cont["tipoArchivo"] ?: "PDF"}", style = MaterialTheme.typography.labelMedium)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    scope.launch {
                                                        val res = RetrofitClient.apiService.autorizarContenido(token, idCont, idUtp, "Autorizado")
                                                        if (res.isSuccessful) {
                                                            mensajeEstado = "Contenido #$idCont AUTORIZADO para los estudiantes."
                                                            retroalimentacion = ""
                                                            cargarDatos()
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.weight(1f)
                                            ) { Text("Autorizar") }

                                            OutlinedButton(
                                                onClick = {
                                                    scope.launch {
                                                        val res = RetrofitClient.apiService.autorizarContenido(token, idCont, idUtp, "Rechazado")
                                                        if (res.isSuccessful) {
                                                            mensajeEstado = "Contenido #$idCont RECHAZADO."
                                                            cargarDatos()
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.weight(1f)
                                            ) { Text("Rechazar") }
                                        }
                                    }
                                }
                            }
                        }

                        item { Text("Historial General de Contenidos (${todosContenidos.size})", fontWeight = FontWeight.Bold) }
                        items(todosContenidos) { c ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("${c["titulo"]} [${c["estadoAutorizacion"]}]", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // 2. AUTORIZAR ACTIVIDADES
                1 -> {
                    val actividadesPendientes = actividades.filter { act ->
                        val idAct = (act["idActividad"] as? Number)?.toInt() ?: (act["id"] as? Number)?.toInt() ?: 0
                        !estaActividadAprobada(idAct, act)
                    }
                    val actividadesAprobadas = actividades.filter { act ->
                        val idAct = (act["idActividad"] as? Number)?.toInt() ?: (act["id"] as? Number)?.toInt() ?: 0
                        estaActividadAprobada(idAct, act)
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Text("Autorización de Actividades Docentes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = retroalimentacion,
                                onValueChange = { retroalimentacion = it },
                                label = { Text("Observación UTP sobre la actividad (opcional)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (actividadesPendientes.isEmpty()) {
                            item { Text("No hay actividades pendientes por autorizar.") }
                        } else {
                            items(actividadesPendientes) { act ->
                                val idAct = (act["idActividad"] as? Number)?.toInt() ?: (act["id"] as? Number)?.toInt() ?: 0
                                val estadoActual = estadoActividadActual(idAct, act)
                                val contObj = act["contenido"] as? Map<*, *>
                                val tituloCont = contObj?.get("titulo")?.toString()
                                    ?: act["idContenido"]?.toString()?.let { "Contenido #$it" }
                                    ?: "Sin contenido asociado"

                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Actividad #$idAct: ${act["titulo"]?.toString() ?: "Sin título"}",
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Contenido: $tituloCont • Intentos máx: ${act["intentosMaximos"] ?: 1}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text(
                                            text = "Estado UTP: $estadoActual",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    val nuevasAprobadas = idsActividadesAprobadasPersistentes + idAct
                                                    idsActividadesAprobadasPersistentes = nuevasAprobadas
                                                    guardarIdsActividadesAprobadas(context, nuevasAprobadas)
                                                    estadosActividadesLocales = estadosActividadesLocales + (idAct to "Autorizado")
                                                    actividades = actividades.map { itemAct ->
                                                        val idItem = (itemAct["idActividad"] as? Number)?.toInt()
                                                            ?: (itemAct["id"] as? Number)?.toInt() ?: 0
                                                        if (idItem == idAct) {
                                                            itemAct + ("estadoAutorizacion" to "Autorizado") + ("autorizadoUtp" to true)
                                                        } else {
                                                            itemAct
                                                        }
                                                    }
                                                    retroalimentacion = ""
                                                    mensajeEstado = "Actividad #$idAct AUTORIZADA por UTP."
                                                },
                                                modifier = Modifier.weight(1f)
                                            ) { Text("Autorizar") }

                                            OutlinedButton(
                                                onClick = {
                                                    val actualizadas = idsActividadesAprobadasPersistentes - idAct
                                                    idsActividadesAprobadasPersistentes = actualizadas
                                                    guardarIdsActividadesAprobadas(context, actualizadas)
                                                    estadosActividadesLocales = estadosActividadesLocales + (idAct to "Rechazado")
                                                    actividades = actividades.map { itemAct ->
                                                        val idItem = (itemAct["idActividad"] as? Number)?.toInt()
                                                            ?: (itemAct["id"] as? Number)?.toInt() ?: 0
                                                        if (idItem == idAct) {
                                                            itemAct + ("estadoAutorizacion" to "Rechazado") + ("autorizadoUtp" to false)
                                                        } else {
                                                            itemAct
                                                        }
                                                    }
                                                    retroalimentacion = ""
                                                    mensajeEstado = "Actividad #$idAct RECHAZADA por UTP."
                                                },
                                                modifier = Modifier.weight(1f)
                                            ) { Text("Rechazar") }
                                        }
                                    }
                                }
                            }
                        }

                        if (actividadesAprobadas.isNotEmpty()) {
                            item {
                                Text(
                                    "Actividades Aprobadas (${actividadesAprobadas.size})",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            items(actividadesAprobadas) { act ->
                                val idAct = (act["idActividad"] as? Number)?.toInt() ?: (act["id"] as? Number)?.toInt() ?: 0
                                val contObj = act["contenido"] as? Map<*, *>
                                val tituloCont = contObj?.get("titulo")?.toString()
                                    ?: act["idContenido"]?.toString()?.let { "Contenido #$it" }
                                    ?: "Sin contenido asociado"

                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Actividad #$idAct: ${act["titulo"]?.toString() ?: "Sin título"}",
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Contenido: $tituloCont • Intentos máx: ${act["intentosMaximos"] ?: 1}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text(
                                            text = "Esta Actividad esta aprobada para Realizarse",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. GESTIÓN CURRICULAR
                2 -> {
                    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Text("Crear Asignatura en Plan de Estudios", fontWeight = FontWeight.Bold)
                            OutlinedTextField(value = codigoAsig, onValueChange = { codigoAsig = it }, label = { Text("Código (ej. LEN-201)") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = nombreAsig, onValueChange = { nombreAsig = it }, label = { Text("Nombre Asignatura") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = descAsig, onValueChange = { descAsig = it }, label = { Text("Descripción") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = idProfAsig, onValueChange = { idProfAsig = it }, label = { Text("ID Profesor (1-3)") }, modifier = Modifier.fillMaxWidth())
                            Button(
                                onClick = {
                                    scope.launch {
                                        val res = RetrofitClient.apiService.crearAsignatura(
                                            token,
                                            mapOf(
                                                "codigo" to codigoAsig,
                                                "nombre" to nombreAsig,
                                                "descripcion" to descAsig,
                                                "idUtp" to idUtp,
                                                "idProfesor" to (idProfAsig.toIntOrNull() ?: 1)
                                            )
                                        )
                                        if (res.isSuccessful) {
                                            mensajeEstado = "Asignatura creada."
                                            codigoAsig = ""; nombreAsig = ""; descAsig = ""
                                            cargarDatos()
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Guardar Asignatura") }
                        }
                        items(asignaturas) { a ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text("${a["codigo"]} - ${a["nombre"]}", modifier = Modifier.padding(12.dp), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}