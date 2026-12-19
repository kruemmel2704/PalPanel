using System.Text.RegularExpressions;
using Microsoft.AspNetCore.SignalR;
using PalPanel.Server.Hubs;
using PalPanel.Server.Models;

namespace PalPanel.Server.Services;

public class UpdateState
{
    public bool Running { get; set; }
    public string Phase { get; set; } = "Bereit";
    public DateTime? StartedAt { get; set; }
    public DateTime? FinishedAt { get; set; }
    public bool? LastSuccess { get; set; }
    public string? LastMessage { get; set; }
    public string? InstalledBuildId { get; set; }
    public DateTime? InstalledAt { get; set; }
    public List<string> Log { get; set; } = new();
}

/// <summary>
/// Aktualisiert den Palworld-Server per steamcmd: Ankündigung → Speichern → Stoppen → Sicherung →
/// app_update → ggf. wieder starten. Fortschritt geht per SignalR an die Oberfläche.
/// </summary>
public class ServerUpdateService
{
    private const string AppId = "2394010";
    private readonly ILogger<ServerUpdateService> _logger;
    private readonly PalPanelConfig _config;
    private readonly IServiceScopeFactory _scopeFactory;
    private readonly IHubContext<ServerHub, IServerHubClient> _hub;
    private readonly IBackupManagerService _backups;
    private readonly UpdateState _state = new();
    private readonly object _lock = new();

    public ServerUpdateService(ILogger<ServerUpdateService> logger, PalPanelConfig config, IServiceScopeFactory scopeFactory,
        IHubContext<ServerHub, IServerHubClient> hub, IBackupManagerService backups)
    {
        _logger = logger;
        _config = config;
        _scopeFactory = scopeFactory;
        _hub = hub;
        _backups = backups;
    }

    public UpdateState GetState()
    {
        lock (_lock)
        {
            (_state.InstalledBuildId, _state.InstalledAt) = ReadInstalledBuild();
            return new UpdateState
            {
                Running = _state.Running,
                Phase = _state.Phase,
                StartedAt = _state.StartedAt,
                FinishedAt = _state.FinishedAt,
                LastSuccess = _state.LastSuccess,
                LastMessage = _state.LastMessage,
                InstalledBuildId = _state.InstalledBuildId,
                InstalledAt = _state.InstalledAt,
                Log = _state.Log.TakeLast(200).ToList(),
            };
        }
    }

    public (string? BuildId, DateTime? UpdatedAt) ReadInstalledBuild()
    {
        try
        {
            var manifest = Path.Combine(_config.ServerWorkingDirectory, "steamapps", $"appmanifest_{AppId}.acf");
            if (!File.Exists(manifest)) return (null, null);
            var text = File.ReadAllText(manifest);
            var build = Regex.Match(text, "\"buildid\"\\s+\"(\\d+)\"");
            var updated = Regex.Match(text, "\"LastUpdated\"\\s+\"(\\d+)\"");
            return (build.Success ? build.Groups[1].Value : null,
                updated.Success ? DateTimeOffset.FromUnixTimeSeconds(long.Parse(updated.Groups[1].Value)).UtcDateTime : null);
        }
        catch
        {
            return (null, null);
        }
    }

    public bool TryStart(out string message)
    {
        lock (_lock)
        {
            if (_state.Running)
            {
                message = "Ein Update läuft bereits.";
                return false;
            }
            if (!File.Exists(_config.SteamCmdPath))
            {
                message = $"steamcmd nicht gefunden: {_config.SteamCmdPath}";
                return false;
            }
            _state.Running = true;
            _state.StartedAt = DateTime.UtcNow;
            _state.FinishedAt = null;
            _state.LastSuccess = null;
            _state.LastMessage = null;
            _state.Log.Clear();
        }
        _ = Task.Run(RunAsync);
        message = "Update gestartet.";
        return true;
    }

    private void Phase(string phase)
    {
        lock (_lock) _state.Phase = phase;
        AddLog($"== {phase}");
    }

    private void AddLog(string line)
    {
        line = line.Replace("\u001b[0m", "").TrimEnd();
        if (line.Length == 0) return;
        lock (_lock)
        {
            _state.Log.Add(line);
            if (_state.Log.Count > 1000) _state.Log.RemoveRange(0, _state.Log.Count - 1000);
        }
        _ = _hub.Clients.All.ReceiveLogLine("[Update] " + line);
    }

    private async Task RunAsync()
    {
        bool success = false;
        string message;
        try
        {
            using var scope = _scopeFactory.CreateScope();
            var server = scope.ServiceProvider.GetRequiredService<IPalworldServerService>();
            var rcon = scope.ServiceProvider.GetRequiredService<IPalworldRconService>();
            var rest = scope.ServiceProvider.GetRequiredService<IPalworldRestService>();

            ExpectedStop.Mark(TimeSpan.FromMinutes(60));
            var before = ReadInstalledBuild().BuildId;
            var wasOnline = (await server.GetStatusAsync()).IsOnline;

            if (wasOnline)
            {
                Phase("Spieler werden informiert");
                var announced = _config.EnableRestApi && await rest.AnnounceAsync("Server-Update: Neustart in 60 Sekunden");
                if (!announced) await rcon.BroadcastAsync("Server_update_restart_in_60_seconds");
                await Task.Delay(TimeSpan.FromSeconds(60));

                Phase("Server wird gestoppt");
                var stop = await server.StopServerAsync();
                if (!stop.Success) throw new InvalidOperationException($"Stoppen fehlgeschlagen: {stop.Message}");
                for (int i = 0; i < 60 && (await server.GetStatusAsync()).IsOnline; i++) await Task.Delay(1000);
            }

            Phase("Sicherung des Spielstands");
            var backup = await _backups.CreateBackupAsync("vor-update");
            AddLog(backup != null ? $"Sicherung: {backup.FileName}" : "Keine Sicherung erstellt (kein Spielstand-Ordner?)");

            Phase("steamcmd lädt das Update");
            var args = new List<string>
            {
                "+force_install_dir", _config.ServerWorkingDirectory,
                "+login", "anonymous",
                "+app_update", AppId,
            };
            if (_config.ValidateOnUpdate) args.Add("validate");
            args.Add("+quit");
            var (_, stderr, exit) = await ProcessRunner.RunAsync(_config.SteamCmdPath, args, timeout: TimeSpan.FromMinutes(45), onOutputLine: AddLog);
            if (exit != 0) throw new InvalidOperationException($"steamcmd beendet mit Code {exit} {stderr.Trim()}");

            var after = ReadInstalledBuild().BuildId;
            message = before == after ? $"Server ist aktuell (Build {after})." : $"Aktualisiert: Build {before ?? "?"} → {after ?? "?"}.";

            if (wasOnline)
            {
                Phase("Server wird gestartet");
                var start = await server.StartServerAsync();
                if (!start.Success) throw new InvalidOperationException($"{message} Start fehlgeschlagen: {start.Message}");
            }
            success = true;
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Server-Update fehlgeschlagen");
            message = $"Update fehlgeschlagen: {ex.Message}";
        }

        AddLog(message);
        lock (_lock)
        {
            _state.Running = false;
            _state.Phase = success ? "Fertig" : "Fehler";
            _state.FinishedAt = DateTime.UtcNow;
            _state.LastSuccess = success;
            _state.LastMessage = message;
        }
        await _hub.Clients.All.ReceiveNotification("Server-Update", message, success ? "success" : "error");
    }
}
