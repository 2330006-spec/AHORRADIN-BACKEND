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
import java.sql.Connection
import java.sql.DriverManager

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

    val databaseUrl = System.getenv("DATABASE_URL")
    val dbManager = if (databaseUrl != null) {
        PostgresManager(databaseUrl)
    } else {
        InMemoryManager()
    }

    // Initialize tables if using Postgres
    dbManager.init()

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
            call.respond(dbManager.getMetas())
        }

        post("/metas") {
            val request = call.receive<CreateMetaRequest>()
            val nuevaMeta = dbManager.addMeta(request)
            call.respond(HttpStatusCode.Created, nuevaMeta)
        }

        put("/metas/{id}") {
            val id = call.parameters["id"]?.toIntOrNull()
            if (id == null) {
                call.respond(HttpStatusCode.BadRequest, "ID inválido")
                return@put
            }
            println("PUT /metas/$id")
            val request = call.receive<UpdateMetaRequest>()
            val metaActualizada = dbManager.actualizarMeta(id, request)

            if (metaActualizada != null) {
                println("META ACTUALIZADA")
                call.respond(metaActualizada)
            } else {
                println("ERROR ACTUALIZANDO META")
                call.respond(HttpStatusCode.NotFound, "Meta no encontrada")
            }
        }

        get("/movimientos") {
            call.respond(dbManager.getMovimientos())
        }

        post("/movimientos") {
            val request = call.receive<CreateMovimientoRequest>()
            val nuevoMovimiento = dbManager.addMovimiento(request)
            call.respond(HttpStatusCode.Created, nuevoMovimiento)
        }
    }
}

interface DBManager {
    fun init()
    fun getMetas(): List<Meta>
    fun addMeta(request: CreateMetaRequest): Meta
    fun actualizarMeta(id: Int, request: UpdateMetaRequest): Meta?
    fun getMovimientos(): List<Movimiento>
    fun addMovimiento(request: CreateMovimientoRequest): Movimiento
}

class InMemoryManager : DBManager {
    private val metas = mutableListOf(
        Meta(1, "Laptop", 25000.0, 12000.0),
        Meta(2, "Fondo de emergencia", 10000.0, 3500.0),
        Meta(3, "Viaje", 15000.0, 5000.0)
    )

    private val movimientos = mutableListOf(
        Movimiento(1, "Depósito nómina", 3300.0, true, "Hoy"),
        Movimiento(2, "Cafetería Starbucks", 45.0, false, "16 May")
    )

    override fun init() {}

    override fun getMetas(): List<Meta> = metas

    override fun addMeta(request: CreateMetaRequest): Meta {
        val nueva = Meta(metas.size + 1, request.nombre, request.objetivo, request.ahorrado)
        metas.add(nueva)
        return nueva
    }

    override fun actualizarMeta(id: Int, request: UpdateMetaRequest): Meta? {
        val index = metas.indexOfFirst { it.id == id }
        if (index != -1) {
            val actualizada = Meta(id, request.nombre, request.objetivo, request.ahorrado)
            metas[index] = actualizada
            return actualizada
        }
        return null
    }

    override fun getMovimientos(): List<Movimiento> = movimientos

    override fun addMovimiento(request: CreateMovimientoRequest): Movimiento {
        val nuevo = Movimiento(movimientos.size + 1, request.description, request.amount, request.isIncome, request.date.ifBlank { "Hoy" })
        movimientos.add(nuevo)
        return nuevo
    }
}

class PostgresManager(private val rawUrl: String) : DBManager {
    private val jdbcUrl: String by lazy {
        if (rawUrl.startsWith("postgres://") || rawUrl.startsWith("postgresql://")) {
            val userInfoPart = rawUrl.substringAfter("://").substringBefore("@")
            val rest = rawUrl.substringAfter("@")
            val parts = userInfoPart.split(":")
            val user = parts[0]
            val password = if (parts.size > 1) parts[1] else ""
            "jdbc:postgresql://$rest?user=$user&password=$password"
        } else {
            rawUrl
        }
    }

    private fun getConnection(): Connection {
        return DriverManager.getConnection(jdbcUrl)
    }

    override fun init() {
        getConnection().use { conn ->
            conn.createStatement().execute("""
                CREATE TABLE IF NOT EXISTS metas (
                    id SERIAL PRIMARY KEY,
                    nombre VARCHAR(255) NOT NULL,
                    objetivo DOUBLE PRECISION NOT NULL,
                    ahorrado DOUBLE PRECISION NOT NULL
                )
            """.trimIndent())

            conn.createStatement().execute("""
                CREATE TABLE IF NOT EXISTS movimientos (
                    id SERIAL PRIMARY KEY,
                    descripcion VARCHAR(255) NOT NULL,
                    monto DOUBLE PRECISION NOT NULL,
                    tipo VARCHAR(50) NOT NULL,
                    fecha VARCHAR(100) NOT NULL
                )
            """.trimIndent())
        }
    }

    override fun getMetas(): List<Meta> {
        val list = mutableListOf<Meta>()
        getConnection().use { conn ->
            val rs = conn.createStatement().executeQuery("SELECT * FROM metas ORDER BY id")
            while (rs.next()) {
                list.add(Meta(rs.getInt("id"), rs.getString("nombre"), rs.getDouble("objetivo"), rs.getDouble("ahorrado")))
            }
        }
        return list
    }

    override fun addMeta(request: CreateMetaRequest): Meta {
        getConnection().use { conn ->
            val stmt = conn.prepareStatement(
                "INSERT INTO metas (nombre, objetivo, ahorrado) VALUES (?, ?, ?)",
                java.sql.Statement.RETURN_GENERATED_KEYS
            )
            stmt.setString(1, request.nombre)
            stmt.setDouble(2, request.objetivo)
            stmt.setDouble(3, request.ahorrado)
            stmt.executeUpdate()
            val rs = stmt.generatedKeys
            if (rs.next()) {
                return Meta(rs.getInt(1), request.nombre, request.objetivo, request.ahorrado)
            }
            throw Exception("Failed to insert meta")
        }
    }

    override fun actualizarMeta(id: Int, request: UpdateMetaRequest): Meta? {
        getConnection().use { conn ->
            val stmt = conn.prepareStatement(
                "UPDATE metas SET nombre = ?, objetivo = ?, ahorrado = ? WHERE id = ?"
            )
            stmt.setString(1, request.nombre)
            stmt.setDouble(2, request.objetivo)
            stmt.setDouble(3, request.ahorrado)
            stmt.setInt(4, id)
            val updatedRows = stmt.executeUpdate()
            return if (updatedRows > 0) {
                Meta(id, request.nombre, request.objetivo, request.ahorrado)
            } else {
                null
            }
        }
    }

    override fun getMovimientos(): List<Movimiento> {
        val list = mutableListOf<Movimiento>()
        getConnection().use { conn ->
            val rs = conn.createStatement().executeQuery("SELECT * FROM movimientos ORDER BY id")
            while (rs.next()) {
                list.add(
                    Movimiento(
                        rs.getInt("id"),
                        rs.getString("descripcion"),
                        rs.getDouble("monto"),
                        rs.getString("tipo") == "INCOME",
                        rs.getString("fecha")
                    )
                )
            }
        }
        return list
    }

    override fun addMovimiento(request: CreateMovimientoRequest): Movimiento {
        getConnection().use { conn ->
            val stmt = conn.prepareStatement(
                "INSERT INTO movimientos (descripcion, monto, tipo, fecha) VALUES (?, ?, ?, ?)",
                java.sql.Statement.RETURN_GENERATED_KEYS
            )
            stmt.setString(1, request.description)
            stmt.setDouble(2, request.amount)
            stmt.setString(3, if (request.isIncome) "INCOME" else "EXPENSE")
            stmt.setString(4, request.date.ifBlank { "Hoy" })
            stmt.executeUpdate()
            val rs = stmt.generatedKeys
            if (rs.next()) {
                return Movimiento(
                    rs.getInt(1),
                    request.description,
                    request.amount,
                    request.isIncome,
                    request.date.ifBlank { "Hoy" }
                )
            }
            throw Exception("Failed to insert movimiento")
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
data class UpdateMetaRequest(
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
