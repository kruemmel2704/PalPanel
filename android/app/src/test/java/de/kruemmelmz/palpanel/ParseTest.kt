package de.kruemmelmz.palpanel

import de.kruemmelmz.palpanel.data.BackupInfo
import de.kruemmelmz.palpanel.data.BanEntry
import de.kruemmelmz.palpanel.data.WorldOption
import de.kruemmelmz.palpanel.data.MapSettings
import de.kruemmelmz.palpanel.data.Track
import de.kruemmelmz.palpanel.data.PlayerInfo
import kotlinx.serialization.json.JsonObject
import de.kruemmelmz.palpanel.data.Diagnostics
import de.kruemmelmz.palpanel.data.ServerStatus
import de.kruemmelmz.palpanel.data.UpdateState
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Echte Antworten des Panels (aufgenommen am 2026-12-19) müssen sich einlesen lassen. */
class ParseTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private fun res(n: String) = javaClass.classLoader!!.getResource(n)!!.readText()

    @Test fun status() {
        val s = json.decodeFromString<ServerStatus>(res("server_status.json"))
        assertTrue(s.isOnline)
        assertEquals(1, s.playerCount)
        assertEquals("Lars", s.players.first().name)
        assertTrue(s.serverFps > 0)
        assertTrue(s.serverFpsAverage > 0)
        assertTrue(s.baseCampCount >= 0)
        assertTrue(s.worldGuid.isNotBlank())
    }

    @Test fun bans() {
        val b = json.decodeFromString<List<BanEntry>>(res("players_bans.json"))
        assertEquals(2, b.size)
        assertEquals("server", b[1].source)
    }

    @Test fun world() {
        val w = json.parseToJsonElement(res("world_settings.json")) as JsonObject
        assertTrue(w.size > 50)
        assertTrue(w.keys.none { it.contains("password", ignoreCase = true) })
    }

    @Test fun backups() {
        val b = json.decodeFromString<List<BackupInfo>>(res("backups.json"))
        assertTrue(b.isNotEmpty())
        assertTrue(b.all { it.id.startsWith("palworld_backup_") })
    }

    @Test fun update() {
        val u = json.decodeFromString<UpdateState>(res("server_update.json"))
        assertTrue(!u.installedBuildId.isNullOrBlank())
    }

    @Test fun diagnostics() {
        val d = json.decodeFromString<Diagnostics>(res("server_diagnostics.json"))
        assertTrue(d.restApiReachable)
    }

    @Test fun worldConfig() {
        val w = json.decodeFromString<List<WorldOption>>(res("world_config.json"))
        assertTrue(w.size > 100)
        assertTrue(w.filter { it.secret }.all { it.value == null || it.value is kotlinx.serialization.json.JsonNull })
        assertTrue(w.first { it.key == "AdminPassword" }.locked)
        assertEquals("list", w.first { it.key == "CrossplayPlatforms" }.type)
    }

    @Test fun map() {
        val m = json.decodeFromString<MapSettings>(res("map_config.json"))
        assertTrue(m.right > m.left && m.top > m.bottom)
        assertTrue(!m.embedUrl.isNullOrBlank())
        val t = json.decodeFromString<Map<String, Track>>(res("map_tracks.json"))
        assertTrue(t.values.all { tr -> tr.points.all { it.size == 3 } })
        val p = json.decodeFromString<List<PlayerInfo>>(res("players.json"))
        assertTrue(p.all { it.worldX != 0.0 || it.worldY != 0.0 })
    }
}
