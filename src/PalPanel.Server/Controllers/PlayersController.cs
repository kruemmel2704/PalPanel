using Microsoft.AspNetCore.Mvc;
using PalPanel.Server.Models;
using PalPanel.Server.Services;

namespace PalPanel.Server.Controllers;

[ApiController]
[Route("api/[controller]")]
public class PlayersController : ControllerBase
{
    private readonly IPalworldRconService _rconService;
    private readonly IPalworldRestService _restService;
    private readonly PalPanelConfig _config;
    private readonly ILogger<PlayersController> _logger;
    private readonly BanStore _bans;

    public PlayersController(
        IPalworldRconService rconService,
        IPalworldRestService restService,
        PalPanelConfig config,
        ILogger<PlayersController> logger,
        BanStore bans)
    {
        _bans = bans;
        _rconService = rconService;
        _restService = restService;
        _config = config;
        _logger = logger;
    }

    [HttpGet]
    public async Task<ActionResult<List<PlayerInfo>>> GetPlayers()
    {
        List<PlayerInfo>? players = null;
        if (_config.EnableRestApi)
        {
            players = await _restService.GetPlayersAsync();
        }

        if (players == null || players.Count == 0)
        {
            players = await _rconService.GetPlayersAsync();
        }

        return Ok(players ?? new List<PlayerInfo>());
    }

    [HttpPost("kick")]
    public async Task<ActionResult> KickPlayer([FromBody] KickBanRequest request)
    {
        var targetId = !string.IsNullOrEmpty(request.SteamId) ? request.SteamId : request.PlayerId;
        if (string.IsNullOrEmpty(targetId))
        {
            return BadRequest(new { success = false, message = "Target SteamId or PlayerId is required." });
        }

        _logger.LogInformation("Kicking player: {TargetId}", targetId);
        
        bool success = false;
        if (_config.EnableRestApi)
        {
            success = await _restService.KickPlayerAsync(targetId, request.Message);
        }

        if (!success)
        {
            var rconRes = await _rconService.KickPlayerAsync(targetId, request.Message);
            success = rconRes.Success;
        }

        return Ok(new { success, message = success ? $"Spieler {(string.IsNullOrEmpty(request.Name) ? targetId : request.Name)} gekickt." : "Kicken fehlgeschlagen." });
    }

    [HttpPost("ban")]
    public async Task<ActionResult> BanPlayer([FromBody] KickBanRequest request)
    {
        var targetId = !string.IsNullOrEmpty(request.SteamId) ? request.SteamId : request.PlayerId;
        if (string.IsNullOrEmpty(targetId))
        {
            return BadRequest(new { success = false, message = "Target SteamId or PlayerId is required." });
        }

        _logger.LogInformation("Banning player: {TargetId}", targetId);

        bool success = false;
        if (_config.EnableRestApi)
        {
            success = await _restService.BanPlayerAsync(targetId, request.Message);
        }

        if (!success)
        {
            var rconRes = await _rconService.BanPlayerAsync(targetId, request.Message);
            success = rconRes.Success;
        }

        if (success) _bans.Add(targetId, request.Name ?? "", request.Message ?? "");
        return Ok(new { success, message = success ? $"Spieler {(string.IsNullOrEmpty(request.Name) ? targetId : request.Name)} gebannt." : "Bannen fehlgeschlagen." });
    }

    [HttpGet("bans")]
    public ActionResult<List<BanEntry>> GetBans() => Ok(_bans.GetAll());

    [HttpPost("unban")]
    public async Task<ActionResult> Unban([FromBody] UnbanRequest request)
    {
        var id = (request.SteamId ?? "").Trim();
        if (!System.Text.RegularExpressions.Regex.IsMatch(id, @"^[A-Za-z0-9_:\-]{3,64}$"))
            return BadRequest(new { success = false, message = "Ungültige ID (z. B. steam_7656…)." });
        _logger.LogInformation("Unbanning player: {Id}", id);
        var success = await _restService.UnbanPlayerAsync(id);
        if (success) _bans.Remove(id);
        return Ok(new { success, message = success ? $"{id} entbannt." : "Entbannen fehlgeschlagen (läuft der Server?)." });
    }
}
