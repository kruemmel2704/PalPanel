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

    public WorldController(IPalworldRestService rest) => _rest = rest;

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
