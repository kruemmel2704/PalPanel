using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using PalPanel.Server.Models;

namespace PalPanel.Server.Services;

public class PalworldRestService : IPalworldRestService
{
    private readonly HttpClient _httpClient;
    private readonly ILogger<PalworldRestService> _logger;
    private readonly PalPanelConfig _config;

    public PalworldRestService(HttpClient httpClient, ILogger<PalworldRestService> logger, PalPanelConfig config)
    {
        _httpClient = httpClient;
        _logger = logger;
        _config = config;
    }

    private HttpRequestMessage CreateRequest(HttpMethod method, string path, string? jsonBody = null)
    {
        var url = $"{_config.RestApiUrl.TrimEnd('/')}/{path.TrimStart('/')}";
        var request = new HttpRequestMessage(method, url);

        // Basic Auth: admin:<AdminPassword>
        var username = string.IsNullOrEmpty(_config.RestApiUser) ? "admin" : _config.RestApiUser;
        var password = _config.RestApiPassword ?? "";
        var authString = Convert.ToBase64String(Encoding.UTF8.GetBytes($"{username}:{password}"));
        request.Headers.Authorization = new AuthenticationHeaderValue("Basic", authString);

        if (!string.IsNullOrEmpty(jsonBody))
        {
            request.Content = new StringContent(jsonBody, Encoding.UTF8, "application/json");
        }

        return request;
    }

    public async Task<List<PlayerInfo>?> GetPlayersAsync()
    {
        if (!_config.EnableRestApi) return null;

        try
        {
            using var request = CreateRequest(HttpMethod.Get, "/v1/api/players");
            using var response = await _httpClient.SendAsync(request);

            if (!response.IsSuccessStatusCode)
            {
                _logger.LogDebug("Palworld REST API /v1/api/players returned status: {Status}", response.StatusCode);
                return null;
            }

            var json = await response.Content.ReadAsStringAsync();
            using var doc = JsonDocument.Parse(json);
            
            var playersList = new List<PlayerInfo>();
            if (doc.RootElement.TryGetProperty("players", out var playersElement) && playersElement.ValueKind == JsonValueKind.Array)
            {
                foreach (var p in playersElement.EnumerateArray())
                {
                    // Palworld liefert ping/Koordinaten als Kommazahl, level als Ganzzahl – robust lesen
                    var locX = Num(p, "location_x");
                    var locY = Num(p, "location_y");
                    playersList.Add(new PlayerInfo
                    {
                        Name = Str(p, "name"),
                        AccountName = Str(p, "accountName"),
                        PlayerId = Str(p, "playerId"),
                        SteamId = Str(p, "userId"),
                        Ip = Str(p, "ip"),
                        Ping = (int)Math.Round(Num(p, "ping")),
                        Level = Math.Max(1, (int)Num(p, "level")),
                        BuildingCount = (int)Num(p, "building_count"),
                        WorldX = locX,
                        WorldY = locY,
                        MapX = Math.Round(MapCoords.ToMapX(locY), 1),
                        MapY = Math.Round(MapCoords.ToMapY(locX), 1),
                        Location = $"{MapCoords.ToMapX(locY):F0}, {MapCoords.ToMapY(locX):F0}"
                    });
                }
            }

            return playersList;
        }
        catch (Exception ex)
        {
            _logger.LogDebug("REST API GetPlayers failed: {Message}", ex.Message);
            return null;
        }
    }

    public async Task<ServerStatus?> GetServerInfoAsync()
    {
        if (!_config.EnableRestApi) return null;

        try
        {
            using var request = CreateRequest(HttpMethod.Get, "/v1/api/info");
            using var response = await _httpClient.SendAsync(request);

            if (!response.IsSuccessStatusCode)
            {
                _logger.LogDebug("Palworld REST API /v1/api/info returned status: {Status}", response.StatusCode);
                return null;
            }

            var json = await response.Content.ReadAsStringAsync();
            using var doc = JsonDocument.Parse(json);
            
            var serverName = doc.RootElement.TryGetProperty("servername", out var sn) ? sn.GetString() ?? "" : "";
            var version = doc.RootElement.TryGetProperty("version", out var v) ? v.GetString() ?? "" : "";
            var description = Str(doc.RootElement, "description");
            var worldGuid = Str(doc.RootElement, "worldguid");

            // Also try to query metrics for FPS & uptime
            long uptimeSeconds = 0;
            int fps = 0, currentPlayers = -1, maxPlayers = 0, days = 0, baseCamps = -1;
            double fpsAvg = 0, frameTime = 0;
            try
            {
                using var metricsReq = CreateRequest(HttpMethod.Get, "/v1/api/metrics");
                using var metricsResp = await _httpClient.SendAsync(metricsReq);
                if (metricsResp.IsSuccessStatusCode)
                {
                    var mJson = await metricsResp.Content.ReadAsStringAsync();
                    using var mDoc = JsonDocument.Parse(mJson);
                    var m = mDoc.RootElement;
                    uptimeSeconds = (long)Num(m, "uptime");
                    fps = (int)Num(m, "serverfps");
                    currentPlayers = m.TryGetProperty("currentplayernum", out _) ? (int)Num(m, "currentplayernum") : -1;
                    maxPlayers = (int)Num(m, "maxplayernum");
                    days = (int)Num(m, "days");
                    fpsAvg = Num(m, "serverfpsaverage");
                    frameTime = Num(m, "serverframetime");
                    baseCamps = m.TryGetProperty("basecampnum", out _) ? (int)Num(m, "basecampnum") : -1;
                }
            }
            catch { }

            return new ServerStatus
            {
                IsOnline = true,
                State = "Online",
                ServerName = serverName,
                ServerVersion = version,
                UptimeSeconds = uptimeSeconds,
                ServerFps = fps,
                PlayerCount = currentPlayers,
                MaxPlayers = maxPlayers,
                InGameDays = days,
                ServerFpsAverage = Math.Round(fpsAvg, 1),
                ServerFrameTimeMs = Math.Round(frameTime, 1),
                BaseCampCount = baseCamps,
                ServerDescription = description,
                WorldGuid = worldGuid
            };
        }
        catch (Exception ex)
        {
            _logger.LogDebug("REST API GetServerInfo failed: {Message}", ex.Message);
            return null;
        }
    }

    public async Task<bool> SaveWorldAsync()
    {
        if (!_config.EnableRestApi) return false;

        try
        {
            using var request = CreateRequest(HttpMethod.Post, "/v1/api/save", "{}");
            using var response = await _httpClient.SendAsync(request);
            return response.IsSuccessStatusCode;
        }
        catch (Exception ex)
        {
            _logger.LogDebug("REST API SaveWorld failed: {Message}", ex.Message);
            return false;
        }
    }

    public async Task<bool> AnnounceAsync(string message)
    {
        if (!_config.EnableRestApi) return false;

        try
        {
            var body = JsonSerializer.Serialize(new { message });
            using var request = CreateRequest(HttpMethod.Post, "/v1/api/announce", body);
            using var response = await _httpClient.SendAsync(request);
            return response.IsSuccessStatusCode;
        }
        catch (Exception ex)
        {
            _logger.LogDebug("REST API Announce failed: {Message}", ex.Message);
            return false;
        }
    }

    public async Task<bool> KickPlayerAsync(string userId, string? message = null)
    {
        if (!_config.EnableRestApi) return false;

        try
        {
            var body = JsonSerializer.Serialize(new { userid = userId, message = message ?? "Kicked by admin" });
            using var request = CreateRequest(HttpMethod.Post, "/v1/api/kick", body);
            using var response = await _httpClient.SendAsync(request);
            return response.IsSuccessStatusCode;
        }
        catch (Exception ex)
        {
            _logger.LogDebug("REST API Kick failed: {Message}", ex.Message);
            return false;
        }
    }

    public async Task<bool> BanPlayerAsync(string userId, string? message = null)
    {
        if (!_config.EnableRestApi) return false;

        try
        {
            var body = JsonSerializer.Serialize(new { userid = userId, message = message ?? "Banned by admin" });
            using var request = CreateRequest(HttpMethod.Post, "/v1/api/ban", body);
            using var response = await _httpClient.SendAsync(request);
            return response.IsSuccessStatusCode;
        }
        catch (Exception ex)
        {
            _logger.LogDebug("REST API Ban failed: {Message}", ex.Message);
            return false;
        }
    }

    /// <summary>Geordnetes Herunterfahren mit Wartezeit und Nachricht (speichert vorher).</summary>
    public async Task<bool> StopServerAsync(int waitTimeSeconds = 10, string message = "Stopping server")
    {
        if (!_config.EnableRestApi) return false;
        try
        {
            var body = JsonSerializer.Serialize(new { waittime = Math.Clamp(waitTimeSeconds, 0, 3600), message });
            using var request = CreateRequest(HttpMethod.Post, "/v1/api/shutdown", body);
            using var response = await _httpClient.SendAsync(request);
            return response.IsSuccessStatusCode;
        }
        catch (Exception ex)
        {
            _logger.LogDebug("REST API Shutdown failed: {Message}", ex.Message);
            return false;
        }
    }

    /// <summary>Sofortiges Beenden ohne Speichern (/v1/api/stop).</summary>
    public async Task<bool> ForceStopAsync()
    {
        if (!_config.EnableRestApi) return false;
        try
        {
            using var request = CreateRequest(HttpMethod.Post, "/v1/api/stop", "{}");
            using var response = await _httpClient.SendAsync(request);
            return response.IsSuccessStatusCode;
        }
        catch (Exception ex)
        {
            _logger.LogDebug("REST API Stop failed: {Message}", ex.Message);
            return false;
        }
    }

    public async Task<bool> UnbanPlayerAsync(string userId)
    {
        if (!_config.EnableRestApi) return false;
        try
        {
            using var request = CreateRequest(HttpMethod.Post, "/v1/api/unban", JsonSerializer.Serialize(new { userid = userId }));
            using var response = await _httpClient.SendAsync(request);
            return response.IsSuccessStatusCode;
        }
        catch (Exception ex)
        {
            _logger.LogDebug("REST API Unban failed: {Message}", ex.Message);
            return false;
        }
    }

    public async Task<JsonElement?> GetSettingsAsync()
    {
        if (!_config.EnableRestApi) return null;
        try
        {
            using var request = CreateRequest(HttpMethod.Get, "/v1/api/settings");
            using var response = await _httpClient.SendAsync(request);
            if (!response.IsSuccessStatusCode) return null;
            using var doc = JsonDocument.Parse(await response.Content.ReadAsStringAsync());
            return doc.RootElement.Clone();
        }
        catch (Exception ex)
        {
            _logger.LogDebug("REST API Settings failed: {Message}", ex.Message);
            return null;
        }
    }

    private static string Str(JsonElement e, string name) =>
        e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() ?? "" : "";

    private static double Num(JsonElement e, string name)
    {
        if (!e.TryGetProperty(name, out var v)) return 0;
        return v.ValueKind switch
        {
            JsonValueKind.Number => v.GetDouble(),
            JsonValueKind.String when double.TryParse(v.GetString(), System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out var d) => d,
            _ => 0
        };
    }
}
