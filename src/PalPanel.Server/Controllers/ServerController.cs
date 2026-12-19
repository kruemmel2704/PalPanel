using Microsoft.AspNetCore.Mvc;
using PalPanel.Server.Models;
using PalPanel.Server.Services;

namespace PalPanel.Server.Controllers;

[ApiController]
[Route("api/[controller]")]
public class ServerController : ControllerBase
{
    private readonly IPalworldServerService _serverService;
    private readonly ILogger<ServerController> _logger;
    private readonly ServerUpdateService _updateService;
    private readonly IPalworldRestService _rest;
    private readonly IPalworldRconService _rcon;

    public ServerController(IPalworldServerService serverService, ILogger<ServerController> logger, ServerUpdateService updateService,
        IPalworldRestService rest, IPalworldRconService rcon)
    {
        _rest = rest;
        _rcon = rcon;
        _serverService = serverService;
        _logger = logger;
        _updateService = updateService;
    }

    [HttpGet("update")]
    public ActionResult<UpdateState> GetUpdateState() => Ok(_updateService.GetState());

    [HttpPost("update")]
    public ActionResult StartUpdate()
    {
        _logger.LogInformation("API requested server update");
        var ok = _updateService.TryStart(out var message);
        return ok ? Ok(new { success = true, message }) : Conflict(new { success = false, message });
    }

    [HttpGet("status")]
    public async Task<ActionResult<ServerStatus>> GetStatus()
    {
        var status = await _serverService.GetStatusAsync();
        return Ok(status);
    }

    [HttpGet("metrics")]
    public async Task<ActionResult<ServerMetrics>> GetMetrics()
    {
        var metrics = await _serverService.GetMetricsAsync();
        return Ok(metrics);
    }

    [HttpPost("start")]
    public async Task<ActionResult<ServerActionResult>> StartServer()
    {
        _logger.LogInformation("API requested server start");
        var result = await _serverService.StartServerAsync();
        return Ok(result);
    }

    [HttpPost("stop")]
    public async Task<ActionResult<ServerActionResult>> StopServer()
    {
        _logger.LogInformation("API requested server stop");
        var result = await _serverService.StopServerAsync();
        return Ok(result);
    }

    [HttpPost("restart")]
    public async Task<ActionResult<ServerActionResult>> RestartServer()
    {
        _logger.LogInformation("API requested server restart");
        var result = await _serverService.RestartServerAsync();
        return Ok(result);
    }

    /// <summary>Geordnetes Herunterfahren: Spieler werden informiert, nach der Wartezeit speichert und beendet der Server.</summary>
    [HttpPost("shutdown")]
    public async Task<ActionResult> Shutdown([FromBody] ShutdownRequest request)
    {
        var seconds = Math.Clamp(request.Seconds, 0, 3600);
        var message = string.IsNullOrWhiteSpace(request.Message) ? $"Server faehrt in {seconds} Sekunden herunter" : request.Message.Trim();
        _logger.LogInformation("API requested shutdown in {Seconds}s", seconds);
        ExpectedStop.Mark(TimeSpan.FromSeconds(seconds + 180));
        var ok = await _rest.StopServerAsync(seconds, message);
        if (!ok) ok = (await _rcon.ShutdownAsync(seconds, message.Replace(' ', '_'))).Success;
        if (!ok) ExpectedStop.Clear();
        return Ok(new { success = ok, message = ok ? $"Server fährt in {seconds} s herunter." : "Herunterfahren fehlgeschlagen." });
    }

    /// <summary>Sofortiger Stopp ohne Speichern – nur für hängende Server.</summary>
    [HttpPost("force-stop")]
    public async Task<ActionResult> ForceStop()
    {
        _logger.LogWarning("API requested FORCE stop");
        ExpectedStop.Mark(TimeSpan.FromMinutes(3));
        var ok = await _rest.ForceStopAsync();
        if (!ok)
        {
            var r = await _serverService.StopServerAsync();
            ok = r.Success;
        }
        return Ok(new { success = ok, message = ok ? "Server sofort beendet (ohne Speichern)." : "Sofort-Stopp fehlgeschlagen." });
    }

    [HttpGet("logs")]
    public async Task<ActionResult<List<string>>> GetLogs([FromQuery] int lines = 50)
    {
        var logs = await _serverService.GetRecentLogsAsync(lines);
        return Ok(logs);
    }

    [HttpGet("diagnostics")]
    public async Task<ActionResult<ConnectionDiagnostics>> GetDiagnostics()
    {
        var diag = await _serverService.RunDiagnosticsAsync();
        return Ok(diag);
    }
}
