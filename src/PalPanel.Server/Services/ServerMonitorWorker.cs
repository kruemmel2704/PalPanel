using Microsoft.AspNetCore.SignalR;
using PalPanel.Server.Hubs;
using PalPanel.Server.Models;

namespace PalPanel.Server.Services;

public class ServerMonitorWorker : BackgroundService
{
    private readonly ILogger<ServerMonitorWorker> _logger;
    private readonly IServiceProvider _serviceProvider;
    private readonly IHubContext<ServerHub, IServerHubClient> _hubContext;
    private readonly PalPanelConfig _config;

    private bool _wasOnline = false;
    private readonly HashSet<string> _previousPlayerSteamIds = new();

    public ServerMonitorWorker(
        ILogger<ServerMonitorWorker> logger,
        IServiceProvider serviceProvider,
        IHubContext<ServerHub, IServerHubClient> hubContext,
        PalPanelConfig config)
    {
        _logger = logger;
        _serviceProvider = serviceProvider;
        _hubContext = hubContext;
        _config = config;
    }

    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        _logger.LogInformation("Palworld ServerMonitorWorker started.");

        while (!stoppingToken.IsCancellationRequested)
        {
            try
            {
                using var scope = _serviceProvider.CreateScope();
                var serverService = scope.ServiceProvider.GetRequiredService<IPalworldServerService>();

                var status = await serverService.GetStatusAsync();
                var metrics = await serverService.GetMetricsAsync();
                metrics.PlayerCount = status.PlayerCount;

                // Positionen für die Karte mitschreiben
                _serviceProvider.GetRequiredService<MapService>().Record(status.Players);

                // Broadcast Status & Metrics via SignalR
                await _hubContext.Clients.All.ReceiveStatus(status);
                await _hubContext.Clients.All.ReceivePlayers(status.Players);
                await _hubContext.Clients.All.ReceiveMetrics(metrics);

                // Detect Player Join / Leave notifications
                var currentPlayerSteamIds = status.Players.Select(p => p.SteamId).Where(id => !string.IsNullOrEmpty(id)).ToHashSet();
                
                // Joined players
                foreach (var player in status.Players)
                {
                    if (!string.IsNullOrEmpty(player.SteamId) && !_previousPlayerSteamIds.Contains(player.SteamId) && _wasOnline)
                    {
                        await _hubContext.Clients.All.ReceiveNotification(
                            "Spieler beigetreten",
                            $"{player.Name} ist dem Server beigetreten.",
                            "info"
                        );
                    }
                }

                // Left players
                if (_wasOnline)
                {
                    var leftIds = _previousPlayerSteamIds.Except(currentPlayerSteamIds);
                    if (leftIds.Any())
                    {
                        await _hubContext.Clients.All.ReceiveNotification(
                            "Spieler gegangen",
                            "Ein Spieler hat den Server verlassen.",
                            "default"
                        );
                    }
                }

                _previousPlayerSteamIds.Clear();
                foreach (var id in currentPlayerSteamIds)
                {
                    _previousPlayerSteamIds.Add(id);
                }

                // Auto-Restart logic if crashed
                if (_config.AutoRestartOnCrash && _wasOnline && !status.IsOnline
                    && !ExpectedStop.Active
                    && !_serviceProvider.GetRequiredService<ServerUpdateService>().GetState().Running)
                {
                    _logger.LogWarning("Palworld server appears to have crashed! Triggering auto-restart...");
                    await _hubContext.Clients.All.ReceiveNotification("Absturz erkannt", "Server unerwartet beendet – starte neu …", "warning");
                    await serverService.StartServerAsync();
                }

                _wasOnline = status.IsOnline;

                // Automatische Sicherung, solange der Server läuft
                if (status.IsOnline && _config.AutoBackupIntervalHours > 0)
                {
                    var backups = _serviceProvider.GetRequiredService<IBackupManagerService>();
                    var last = backups.GetLastAutoBackupUtc();
                    if (last == null || DateTime.UtcNow - last.Value >= TimeSpan.FromHours(_config.AutoBackupIntervalHours))
                    {
                        _logger.LogInformation("Erstelle automatische Sicherung");
                        var b = await backups.CreateAutoBackupAsync();
                        if (b != null)
                            await _hubContext.Clients.All.ReceiveNotification("Sicherung", $"Automatische Sicherung erstellt ({b.SizeFormatted}).", "success");
                    }
                }
            }
            catch (Exception ex)
            {
                _logger.LogError(ex, "Error in ServerMonitorWorker iteration");
            }

            int delaySeconds = Math.Max(2, _config.RefreshIntervalSeconds);
            await Task.Delay(TimeSpan.FromSeconds(delaySeconds), stoppingToken);
        }
    }
}
