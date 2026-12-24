package de.kruemmelmz.palpanel.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(message: String, val code: Int = 0) : IOException(message)

/**
 * Zugriff auf die PalPanel-REST-API.
 * Anmeldung entweder per Panel-Passwort (Cookie palpanel_auth) oder per API-Token (Bearer).
 */
class PalPanelApi(private val settings: Settings) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(130, TimeUnit.SECONDS)   // Start/Stopp/Wiederherstellen dauern
        .build()

    private fun base(): String = settings.serverUrl.trimEnd('/')

    private fun request(path: String): Request.Builder {
        val b = Request.Builder().url(base() + path).header("X-PalPanel", "1")
        val token = settings.apiToken
        val cookie = settings.sessionCookie
        when {
            settings.useToken && token.isNotBlank() -> b.header("Authorization", "Bearer $token")
            cookie.isNotBlank() -> b.header("Cookie", "palpanel_auth=$cookie")
        }
        return b
    }

    private suspend fun call(method: String, path: String, body: String? = null): String = withContext(Dispatchers.IO) {
        val rb = when {
            body != null -> body.toRequestBody(jsonType)
            method == "POST" -> "{}".toRequestBody(jsonType)
            else -> null
        }
        client.newCall(request(path).method(method, rb).build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            // Gleitende Sitzung: neues Cookie übernehmen
            resp.headers("Set-Cookie").firstOrNull { it.startsWith("palpanel_auth=") }?.let {
                settings.sessionCookie = it.substringAfter("palpanel_auth=").substringBefore(';')
            }
            if (!resp.isSuccessful) {
                val msg = runCatching { json.parseToJsonElement(text).jsonObject["message"]?.jsonPrimitive?.content }.getOrNull()
                throw ApiException(
                    when (resp.code) {
                        401 -> msg ?: "Nicht angemeldet"
                        429 -> msg ?: "Zu viele Fehlversuche"
                        else -> msg ?: "HTTP ${resp.code}"
                    }, resp.code
                )
            }
            text
        }
    }

    private suspend inline fun <reified T> get(path: String): T = json.decodeFromString(call("GET", path))
    private suspend inline fun <reified T> post(path: String, body: String? = null): T = json.decodeFromString(call("POST", path, body))

    // --- Anmeldung
    suspend fun login(password: String) {
        val body = buildJsonObject { put("password", password) }.toString()
        val text = withContext(Dispatchers.IO) {
            client.newCall(
                Request.Builder().url(base() + "/api/auth/login").header("X-PalPanel", "1")
                    .post(body.toRequestBody(jsonType)).build()
            ).execute().use { resp ->
                val t = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { json.parseToJsonElement(t).jsonObject["message"]?.jsonPrimitive?.content }.getOrNull()
                    throw ApiException(msg ?: "Anmeldung fehlgeschlagen (HTTP ${resp.code})", resp.code)
                }
                val c = resp.headers("Set-Cookie").firstOrNull { it.startsWith("palpanel_auth=") }
                    ?: throw ApiException("Server hat kein Sitzungs-Cookie gesendet")
                settings.sessionCookie = c.substringAfter("palpanel_auth=").substringBefore(';')
                t
            }
        }
        text.length
    }

    suspend fun logout() {
        runCatching { call("POST", "/api/auth/logout") }
        settings.sessionCookie = ""
    }

    // --- Server
    suspend fun status(): ServerStatus = get("/api/server/status")
    suspend fun start(): ActionResult = post("/api/server/start")
    suspend fun stop(): ActionResult = post("/api/server/stop")
    suspend fun restart(): ActionResult = post("/api/server/restart")
    suspend fun logs(lines: Int = 100): List<String> = get("/api/server/logs?lines=$lines")
    suspend fun diagnostics(): Diagnostics = get("/api/server/diagnostics")
    suspend fun updateState(): UpdateState = get("/api/server/update")
    suspend fun startUpdate(): ActionResult = post("/api/server/update")

    /** Geordnetes Herunterfahren mit Countdown-Nachricht an die Spieler. */
    suspend fun shutdown(seconds: Int, message: String): ActionResult = post(
        "/api/server/shutdown", buildJsonObject { put("seconds", seconds); put("message", message) }.toString()
    )

    /** Sofortiger Stopp ohne Speichern. */
    suspend fun forceStop(): ActionResult = post("/api/server/force-stop")

    /** Welt-Einstellungen (live vom Server, nur lesen). */
    suspend fun worldSettings(): JsonObject = json.parseToJsonElement(call("GET", "/api/world/settings")).jsonObject

    suspend fun mapSettings(): MapSettings = get("/api/map/config")
    suspend fun mapTracks(minutes: Int): Map<String, Track> = get("/api/map/tracks?minutes=$minutes")

    /** Kartenbild als Bytes; null = keins hochgeladen. */
    suspend fun mapImage(): ByteArray? = withContext(Dispatchers.IO) {
        client.newCall(request("/api/map/image").get().build()).execute().use { resp ->
            when {
                resp.code == 404 -> null
                !resp.isSuccessful -> throw ApiException("Kartenbild: HTTP ${resp.code}", resp.code)
                else -> resp.body?.bytes()
            }
        }
    }

    /** Einstellungen aus PalWorldSettings.ini (bearbeitbar). */
    suspend fun worldConfig(): List<WorldOption> = get("/api/world/config")

    /** Änderungen übernehmen; ein laufender Server wird dafür neu gestartet. */
    suspend fun saveWorldConfig(changes: JsonObject, announceSeconds: Int): ActionResult = post(
        "/api/world/config",
        buildJsonObject { put("changes", changes); put("announceSeconds", announceSeconds) }.toString()
    )

    // --- Spieler & RCON
    suspend fun kick(p: PlayerInfo, message: String): ActionResult =
        post("/api/players/kick", kickBody(p, message))

    suspend fun ban(p: PlayerInfo, message: String): ActionResult =
        post("/api/players/ban", kickBody(p, message))

    private fun kickBody(p: PlayerInfo, message: String) = buildJsonObject {
        put("steamId", p.steamId); put("playerId", p.playerId); put("message", message); put("name", p.name)
    }.toString()

    suspend fun bans(): List<BanEntry> = get("/api/players/bans")

    suspend fun unban(steamId: String): ActionResult =
        post("/api/players/unban", buildJsonObject { put("steamId", steamId) }.toString())

    suspend fun rcon(command: String): RconResponse =
        post("/api/rcon/execute", buildJsonObject { put("command", command) }.toString())

    suspend fun broadcast(message: String): ActionResult =
        post("/api/rcon/broadcast", buildJsonObject { put("message", message) }.toString())

    suspend fun saveWorld(): ActionResult = post("/api/rcon/save")

    // --- Sicherungen
    suspend fun backups(): List<BackupInfo> = get("/api/backups")
    suspend fun createBackup(name: String?): BackupInfo =
        post("/api/backups/create", buildJsonObject { if (!name.isNullOrBlank()) put("customName", name) }.toString())

    suspend fun restoreBackup(id: String): ActionResult = post("/api/backups/$id/restore")
    suspend fun deleteBackup(id: String): ActionResult = json.decodeFromString(call("DELETE", "/api/backups/$id"))

    // --- Einstellungen
    suspend fun config(): JsonObject = json.parseToJsonElement(call("GET", "/api/config")).jsonObject
    suspend fun saveConfig(cfg: JsonObject): JsonObject =
        json.parseToJsonElement(call("POST", "/api/config", cfg.toString())).jsonObject

    suspend fun changePassword(current: String, new: String): ActionResult = post(
        "/api/auth/password",
        buildJsonObject { put("currentPassword", current); put("newPassword", new) }.toString()
    )
}
