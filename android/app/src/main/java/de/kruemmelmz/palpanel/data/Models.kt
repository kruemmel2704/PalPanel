package de.kruemmelmz.palpanel.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class PlayerInfo(
    val name: String = "",
    val accountName: String = "",
    val playerId: String = "",
    val steamId: String = "",
    val ip: String = "",
    val ping: Int = 0,
    val level: Int = 1,
    val location: String = "",
    val buildingCount: Int = 0,
)

@Serializable
data class ServerStatus(
    val isOnline: Boolean = false,
    val state: String = "Offline",
    val statusMessage: String = "",
    val serverName: String = "",
    val serverVersion: String = "",
    val playerCount: Int = 0,
    val maxPlayers: Int = 32,
    val cpuPercent: Double = 0.0,
    val memoryUsedMb: Double = 0.0,
    val memoryTotalMb: Double = 0.0,
    val memoryPercent: Double = 0.0,
    val uptimeSeconds: Long = 0,
    val uptimeFormatted: String = "",
    val serverFps: Int = 0,
    val inGameDays: Int = 0,
    val serverFpsAverage: Double = 0.0,
    val serverFrameTimeMs: Double = 0.0,
    val baseCampCount: Int = -1,
    val serverDescription: String = "",
    val worldGuid: String = "",
    val players: List<PlayerInfo> = emptyList(),
)

@Serializable
data class WorldOption(
    val key: String = "",
    val type: String = "raw",
    val value: kotlinx.serialization.json.JsonElement? = null,
    val options: List<String>? = null,
    val locked: Boolean = false,
    val secret: Boolean = false,
    val isSet: Boolean = true,
)

@Serializable
data class BanEntry(
    val steamId: String = "",
    val name: String = "",
    val reason: String = "",
    val bannedAt: String? = null,
    val source: String = "panel",
)

@Serializable
data class ActionResult(
    val success: Boolean = false,
    val message: String = "",
    val details: String? = null,
)

@Serializable
data class RconResponse(
    val success: Boolean = false,
    val message: String = "",
    val output: String = "",
)

@Serializable
data class BackupInfo(
    val id: String = "",
    val fileName: String = "",
    val sizeBytes: Long = 0,
    val sizeFormatted: String = "",
    val createdAt: String = "",
)

@Serializable
data class UpdateState(
    val running: Boolean = false,
    val phase: String = "",
    val lastSuccess: Boolean? = null,
    val lastMessage: String? = null,
    val installedBuildId: String? = null,
    val installedAt: String? = null,
    val log: List<String> = emptyList(),
)

@Serializable
data class Diagnostics(
    val processRunning: Boolean = false,
    val processDetails: String = "",
    val restApiReachable: Boolean = false,
    val restApiDetails: String = "",
    val rconReachable: Boolean = false,
    val rconDetails: String = "",
)

/** Panel-Einstellungen werden roh gehalten, damit beim Speichern kein Feld verloren geht. */
typealias PanelConfig = JsonObject
