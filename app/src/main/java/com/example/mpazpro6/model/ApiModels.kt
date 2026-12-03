package com.example.mpazpro6.model

data class LoginRequest(val correo: String, val password: String)

data class AuthResponse(
    val token: String,
    val idUsuario: Int,
    val correo: String,
    val rol: String
)

data class ContenidoDto(
    val idContenido: Int? = null,
    val idProfesor: Int? = null,
    val idAsignatura: Int? = null,
    val titulo: String,
    val descripcion: String?,
    val tipoArchivo: String,
    val urlArchivo: String,
    val estadoAutorizacion: String? = null
)

data class AutorizarRequest(
    val idUtp: Int,
    val aprobado: Boolean,
    val observacion: String
)

data class ActividadDto(
    val idActividad: Int? = null,
    val idContenido: Int,
    val idProfesor: Int,
    val titulo: String,
    val instrucciones: String,
    val tipoActividad: String,
    val intentosMaximos: Int
)

data class IntentoRequest(
    val idAlumno: Int,
    val respuesta: String,
    val archivoUrl: String? = null,
    val puntajeObtenido: Double? = null
)

data class InformeRequest(
    val idProfesor: Int,
    val idAsignatura: Int,
    val titulo: String,
    val periodo: String,
    val resumen: String
)

data class InformeResponse(
    val idInforme: Int,
    val titulo: String,
    val periodo: String,
    val promedioGeneral: Double,
    val porcentajeAprobacion: Double,
    val validado: Boolean
)