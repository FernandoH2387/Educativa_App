package com.example.mpazpro6.network

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.*

typealias JsonMap = Map<String, @JvmSuppressWildcards Any>

interface ApiService {

    @POST("api/auth/login")
    suspend fun login(@Body credenciales: Map<String, String>): Response<JsonMap>

    @POST("api/auth/register")
    suspend fun register(@Body datos: Map<String, @JvmSuppressWildcards Any>): Response<JsonMap>

    // Asignaturas
    @GET("api/asignaturas")
    suspend fun listarAsignaturas(@Header("Authorization") token: String): Response<List<JsonMap>>

    @POST("api/asignaturas")
    suspend fun crearAsignatura(@Header("Authorization") token: String, @Body asignatura: JsonMap): Response<JsonMap>

    // Contenidos (UTP AutorizarContenido, Docente Crear/Consultar, Estudiante VerContenido)
    @GET("api/contenidos")
    suspend fun listarTodosContenidos(@Header("Authorization") token: String): Response<List<JsonMap>>

    @GET("api/contenidos/pendientes")
    suspend fun listarContenidosPendientes(@Header("Authorization") token: String): Response<List<JsonMap>>

    @GET("api/contenidos/autorizados")
    suspend fun listarContenidosAutorizados(@Header("Authorization") token: String): Response<List<JsonMap>>

    @POST("api/contenidos")
    suspend fun subirContenido(@Header("Authorization") token: String, @Body contenido: JsonMap): Response<JsonMap>

    @PUT("api/contenidos/{id}/autorizar")
    suspend fun autorizarContenido(
        @Header("Authorization") token: String,
        @Path("id") idContenido: Int,
        @Query("idUtp") idUtp: Int,
        @Query("estado") estado: String,
    ): Response<JsonMap>

    // Actividades y Definir Intentos (Docente)
    @GET("api/actividades")
    suspend fun listarActividades(@Header("Authorization") token: String): Response<List<JsonMap>>

    @POST("api/actividades")
    suspend fun crearActividad(@Header("Authorization") token: String, @Body actividad: JsonMap): Response<JsonMap>

    @PUT("api/actividades/{id}/intentos")
    suspend fun definirIntentoActividad(
        @Header("Authorization") token: String,
        @Path("id") idActividad: Int,
        @Query("intentosMaximos") intentosMaximos: Int,
    ): Response<JsonMap>

    // Realizar Actividad (Estudiante)
    @POST("api/actividades/{id}/realizar")
    suspend fun realizarActividad(
        @Header("Authorization") token: String,
        @Path("id") idActividad: Int,
        @Body intento: JsonMap,
    ): Response<JsonMap>

    // Entregas (Estudiante / Docente)
    @GET("api/entregas/alumno/{idAlumno}")
    suspend fun listarEntregasPorAlumno(
        @Header("Authorization") token: String,
        @Path("idAlumno") idAlumno: Int
    ): Response<List<JsonMap>>

    @Suppress("unused")
    @POST("api/entregas")
    suspend fun enviarEntrega(@Header("Authorization") token: String, @Body entrega: JsonMap): Response<JsonMap>

    @Suppress("unused")
    @PUT("api/entregas/{id}/calificar")
    suspend fun calificarEntrega(
        @Header("Authorization") token: String,
        @Path("id") idEntrega: Int,
        @Body calificacion: JsonMap
    ): Response<JsonMap>

    // Informes Pedagógicos
    @POST("api/informes")
    suspend fun generarInforme(
        @Header("Authorization") token: String,
        @Body informe: JsonMap
    ): Response<JsonMap>

    @PUT("api/informes/{idInforme}/validar")
    suspend fun validarInforme(
        @Header("Authorization") token: String,
        @Path("idInforme") idInforme: Int
    ): Response<JsonMap>

    @Suppress("unused")
    @GET("api/informes/profesor/{idProfesor}")
    suspend fun listarInformesPorProfesor(
        @Header("Authorization") token: String,
        @Path("idProfesor") idProfesor: Int
    ): Response<List<JsonMap>>

    @Streaming
    @GET("api/informes/{idInforme}/descargar")
    suspend fun descargarInformePdf(
        @Header("Authorization") token: String,
        @Path("idInforme") idInforme: Int
    ): Response<ResponseBody>

    @GET("api/actividades/intentos/alumno/{idAlumno}")
    suspend fun listarIntentosPorAlumno(
        @Header("Authorization") token: String,
        @Path("idAlumno") idAlumno: Int,
    ): Response<List<JsonMap>>
}