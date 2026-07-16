package com.example.ahorradin_backend

import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080

    embeddedServer(
        Netty,
        host = "0.0.0.0",
        port = port,
        module = Application::module
    ).start(wait = true)
}

fun Application.module() {
    install(ContentNegotiation) {
        json()
    }

    val metas = mutableListOf(
        Meta(1, "Laptop", 25000.0, 12000.0),
        Meta(2, "Fondo de emergencia", 10000.0, 3500.0),
        Meta(3, "Viaje", 15000.0, 5000.0)
    )

    val movimientos = mutableListOf(
        Movimiento(1, "Depósito nómina", 3300.0, true, "Hoy"),
        Movimiento(2, "Cafetería Starbucks", 45.0, false, "16 May")
    )

    routing {
        get("/") {
            call.respondText("Servidor de Ahorradín funcionando")
        }

        post("/login") {
            val request = call.receive<LoginRequest>()

            if (request.usuario == "admin" && request.contrasena == "1234") {
                call.respond(
                    LoginResponse(
                        token = "token_backend_ahorradin",
                        mensaje = "Login exitoso desde backend",
                        success = true
                    )
                )
            } else {
                call.respond(
                    HttpStatusCode.Unauthorized,
                    LoginResponse(
                        token = null,
                        mensaje = "Credenciales inválidas",
                        success = false
                    )
                )
            }
        }

        get("/metas") {
            call.respond(metas)
        }

        post("/metas") {
            val request = call.receive<CreateMetaRequest>()

            val nuevaMeta = Meta(
                id = metas.size + 1,
                nombre = request.nombre,
                objetivo = request.objetivo,
                ahorrado = request.ahorrado
            )

            metas.add(nuevaMeta)
            call.respond(HttpStatusCode.Created, nuevaMeta)
        }

        get("/movimientos") {
            call.respond(movimientos)
        }

        post("/movimientos") {
            val request = call.receive<CreateMovimientoRequest>()

            val nuevoMovimiento = Movimiento(
                id = movimientos.size + 1,
                description = request.description,
                amount = request.amount,
                isIncome = request.isIncome,
                date = request.date.ifBlank { "Hoy" }
            )

            movimientos.add(nuevoMovimiento)
            call.respond(HttpStatusCode.Created, nuevoMovimiento)
        }
    }
}

@Serializable
data class LoginRequest(
    val usuario: String,
    val contrasena: String
)

@Serializable
data class LoginResponse(
    val token: String? = null,
    val mensaje: String,
    val success: Boolean
)

@Serializable
data class Meta(
    val id: Int,
    val nombre: String,
    val objetivo: Double,
    val ahorrado: Double
)

@Serializable
data class CreateMetaRequest(
    val nombre: String,
    val objetivo: Double,
    val ahorrado: Double
)

@Serializable
data class Movimiento(
    val id: Int,
    val description: String,
    val amount: Double,
    val isIncome: Boolean,
    val date: String
)

@Serializable
data class CreateMovimientoRequest(
    val description: String,
    val amount: Double,
    val isIncome: Boolean,
    val date: String = "Hoy"
)