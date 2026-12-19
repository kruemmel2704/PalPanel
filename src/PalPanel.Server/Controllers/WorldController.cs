using System.Text.Json;
using System.Text.Json.Nodes;
using Microsoft.AspNetCore.Mvc;
using PalPanel.Server.Services;

namespace PalPanel.Server.Controllers;

[ApiController]
[Route("api/world")]
public class WorldController : ControllerBase
{
    private readonly IPalworldRestService _rest;
    private readonly WorldConfigService _world;

    public WorldController(IPalworldRestService rest, WorldConfigService world)
    {
        _rest = rest;
        _world = world;
    }

    /// <summary>Einstellungen aus PalWorldSettings.ini (bearbeitbar; Passwörter nur als „gesetzt“).</summary>
    [HttpGet("config")]
    public ActionResult<List<WorldOption>> GetConfig()
    {
        try
        {
            return Ok(_world.Read());
        }
        catch (Exception ex)
        {
            return StatusCode(500, new { message = $"PalWorldSettings.ini nicht lesbar: {ex.Message}" });
        }
    }

    public class WorldConfigUpdate
    {
        public Dictionary<string, JsonElement> Changes { get; set; } = new();
        /// <summary>Läuft der Server: Spieler so viele Sekunden vorher informieren (0–300).</summary>
        public int AnnounceSeconds { get; set; } = 10;
    }

    /// <summary>Änderungen übernehmen (laufender Server wird dafür gestoppt und neu gestartet).</summary>
    [HttpPost("config")]
    public async Task<ActionResult> UpdateConfig([FromBody] WorldConfigUpdate req)
    {
        var (ok, message) = await _world.ApplyAsync(req.Changes ?? new(), Math.Clamp(req.AnnounceSeconds, 0, 300));
        return ok ? Ok(new { success = true, message }) : BadRequest(new { success = false, message });
    }

    /// <summary>Welt-Einstellungen des laufenden Servers (nur lesen, ohne Passwörter).</summary>
    [HttpGet("settings")]
    public async Task<ActionResult> GetSettings()
    {
        var s = await _rest.GetSettingsAsync();
        if (s == null) return StatusCode(503, new { message = "Server nicht erreichbar (läuft er?)." });
        var node = JsonNode.Parse(s.Value.GetRawText()) as JsonObject;
        if (node == null) return Ok(new { });
        foreach (var key in node.Select(kv => kv.Key).Where(k => k.Contains("password", StringComparison.OrdinalIgnoreCase)).ToList())
            node.Remove(key);
        return Content(node.ToJsonString(), "application/json");
    }
}
