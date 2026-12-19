using System.IO.Compression;
using System.Text.RegularExpressions;
using PalPanel.Server.Models;

namespace PalPanel.Server.Services;

public class BackupManagerService : IBackupManagerService
{
    private static readonly Regex ValidId = new(@"^palworld_backup_[0-9]{8}_[0-9]{6}_[A-Za-z0-9_.-]{1,60}$");

    private readonly ILogger<BackupManagerService> _logger;
    private readonly PalPanelConfig _config;
    private readonly IPalworldRconService _rconService;
    private readonly IPalworldRestService _restService;
    private readonly IServiceScopeFactory _scopeFactory;
    private readonly SemaphoreSlim _gate = new(1, 1);

    public BackupManagerService(
        ILogger<BackupManagerService> logger,
        PalPanelConfig config,
        IPalworldRconService rconService,
        IPalworldRestService restService,
        IServiceScopeFactory scopeFactory)
    {
        _logger = logger;
        _config = config;
        _rconService = rconService;
        _restService = restService;
        _scopeFactory = scopeFactory;
        EnsureBackupDirectoryExists();
    }

    private void EnsureBackupDirectoryExists()
    {
        try
        {
            Directory.CreateDirectory(_config.BackupDirectoryPath);
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Failed to create backup directory at {Path}", _config.BackupDirectoryPath);
        }
    }

    public Task<List<BackupInfo>> GetBackupsAsync()
    {
        EnsureBackupDirectoryExists();
        var backups = new List<BackupInfo>();

        try
        {
            var dirInfo = new DirectoryInfo(_config.BackupDirectoryPath);
            // Sortierung nach Zeitstempel im Namen (CreationTime ist unter Linux unzuverlässig)
            var files = dirInfo.GetFiles("palworld_backup_*.zip").OrderByDescending(f => f.Name);

            foreach (var f in files)
            {
                backups.Add(new BackupInfo
                {
                    Id = Path.GetFileNameWithoutExtension(f.Name),
                    FileName = f.Name,
                    SizeBytes = f.Length,
                    SizeFormatted = FormatFileSize(f.Length),
                    CreatedAt = f.LastWriteTimeUtc,
                    FilePath = f.FullName
                });
            }
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Error reading backups");
        }

        return Task.FromResult(backups);
    }

    public async Task<BackupInfo?> CreateBackupAsync(string? customName = null)
    {
        await _gate.WaitAsync();
        try
        {
            return await CreateBackupInternalAsync(customName, saveFirst: true);
        }
        finally
        {
            _gate.Release();
        }
    }

    private async Task<BackupInfo?> CreateBackupInternalAsync(string? customName, bool saveFirst)
    {
        EnsureBackupDirectoryExists();

        if (!Directory.Exists(_config.SaveDirectoryPath))
        {
            _logger.LogWarning("Spielstand-Ordner {Path} existiert nicht – keine Sicherung erstellt", _config.SaveDirectoryPath);
            return null;
        }

        if (saveFirst)
        {
            // Welt vorher speichern (REST, sonst RCON); bei gestopptem Server schlägt das still fehl
            try
            {
                var saved = _config.EnableRestApi && await _restService.SaveWorldAsync();
                if (!saved && _config.EnableRcon) await _rconService.SaveWorldAsync();
                await Task.Delay(1500);
            }
            catch (Exception ex)
            {
                _logger.LogDebug("Speichern vor Sicherung nicht möglich: {Message}", ex.Message);
            }
        }

        try
        {
            var timestamp = DateTime.UtcNow.ToString("yyyyMMdd_HHmmss");
            var namePart = string.IsNullOrWhiteSpace(customName) ? "manuell" : SanitizeFileName(customName);
            var fileName = $"palworld_backup_{timestamp}_{namePart}.zip";
            var destPath = Path.Combine(_config.BackupDirectoryPath, fileName);
            var tmpPath = destPath + ".partial";

            await Task.Run(() => ZipFile.CreateFromDirectory(_config.SaveDirectoryPath, tmpPath, CompressionLevel.Optimal, false));
            File.Move(tmpPath, destPath);

            var fileInfo = new FileInfo(destPath);
            _logger.LogInformation("Backup created successfully: {Path} ({Size} bytes)", destPath, fileInfo.Length);

            return new BackupInfo
            {
                Id = Path.GetFileNameWithoutExtension(fileName),
                FileName = fileName,
                SizeBytes = fileInfo.Length,
                SizeFormatted = FormatFileSize(fileInfo.Length),
                CreatedAt = fileInfo.LastWriteTimeUtc,
                FilePath = destPath
            };
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Failed to create backup");
            return null;
        }
    }

    /// <summary>Automatische Sicherung inkl. Aufräumen alter automatischer Sicherungen.</summary>
    public async Task<BackupInfo?> CreateAutoBackupAsync()
    {
        if (!await _gate.WaitAsync(0)) return null;
        try
        {
            var result = await CreateBackupInternalAsync("auto", saveFirst: true);
            var autos = new DirectoryInfo(_config.BackupDirectoryPath)
                .GetFiles("palworld_backup_*_auto.zip")
                .OrderByDescending(f => f.Name)
                .Skip(Math.Max(1, _config.AutoBackupKeep));
            foreach (var old in autos)
            {
                try { old.Delete(); _logger.LogInformation("Alte automatische Sicherung gelöscht: {Name}", old.Name); }
                catch (Exception ex) { _logger.LogWarning("Konnte {Name} nicht löschen: {Message}", old.Name, ex.Message); }
            }
            return result;
        }
        finally
        {
            _gate.Release();
        }
    }

    public DateTime? GetLastAutoBackupUtc()
    {
        try
        {
            var last = new DirectoryInfo(_config.BackupDirectoryPath).GetFiles("palworld_backup_*_auto.zip")
                .OrderByDescending(f => f.Name).FirstOrDefault();
            return last?.LastWriteTimeUtc;
        }
        catch
        {
            return null;
        }
    }

    public Task<bool> DeleteBackupAsync(string backupId)
    {
        try
        {
            var path = GetBackupFilePath(backupId);
            if (path != null && File.Exists(path))
            {
                File.Delete(path);
                return Task.FromResult(true);
            }
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Failed to delete backup {Id}", backupId);
        }
        return Task.FromResult(false);
    }

    /// <summary>
    /// Stellt eine Sicherung wieder her: Server stoppen → aktuellen Stand sichern →
    /// Spielstand-Ordner ersetzen → Server wieder starten, falls er lief.
    /// </summary>
    public async Task<(bool Success, string Message)> RestoreBackupAsync(string backupId)
    {
        var path = GetBackupFilePath(backupId);
        if (path == null) return (false, "Sicherung nicht gefunden.");

        await _gate.WaitAsync();
        try
        {
            using var scope = _scopeFactory.CreateScope();
            var server = scope.ServiceProvider.GetRequiredService<IPalworldServerService>();

            var wasOnline = (await server.GetStatusAsync()).IsOnline;
            ExpectedStop.Mark(TimeSpan.FromMinutes(15));
            if (wasOnline)
            {
                var stop = await server.StopServerAsync();
                if (!stop.Success) return (false, $"Server konnte nicht gestoppt werden: {stop.Message}");
                for (int i = 0; i < 30 && (await server.GetStatusAsync()).IsOnline; i++) await Task.Delay(1000);
            }

            var safety = await CreateBackupInternalAsync("vor-wiederherstellung", saveFirst: false);
            if (safety == null && Directory.Exists(_config.SaveDirectoryPath))
                return (false, "Sicherheitskopie des aktuellen Stands fehlgeschlagen – Wiederherstellung abgebrochen.");

            // In temporären Ordner entpacken, dann austauschen (ExtractToDirectory schützt vor Pfaden außerhalb des Ziels)
            var target = _config.SaveDirectoryPath.TrimEnd('/');
            var staging = target + ".restore-tmp";
            var old = target + ".restore-old";
            if (Directory.Exists(staging)) Directory.Delete(staging, true);
            if (Directory.Exists(old)) Directory.Delete(old, true);
            await Task.Run(() => ZipFile.ExtractToDirectory(path, staging));
            if (Directory.Exists(target)) Directory.Move(target, old);
            Directory.Move(staging, target);
            if (Directory.Exists(old)) Directory.Delete(old, true);

            _logger.LogInformation("Restored backup {Id} to {Path}", backupId, target);

            if (wasOnline)
            {
                var start = await server.StartServerAsync();
                if (!start.Success) return (true, $"Wiederhergestellt, aber Server-Start fehlgeschlagen: {start.Message}");
                return (true, "Sicherung wiederhergestellt und Server neu gestartet.");
            }
            return (true, "Sicherung wiederhergestellt. Der Server war gestoppt und bleibt aus.");
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Failed to restore backup {Id}", backupId);
            return (false, $"Wiederherstellung fehlgeschlagen: {ex.Message}");
        }
        finally
        {
            _gate.Release();
        }
    }

    public string? GetBackupFilePath(string backupId)
    {
        if (string.IsNullOrEmpty(backupId) || !ValidId.IsMatch(backupId)) return null;
        var path = Path.Combine(_config.BackupDirectoryPath, backupId + ".zip");
        return File.Exists(path) ? path : null;
    }

    private static string SanitizeFileName(string name)
    {
        var clean = Regex.Replace(name.Trim().Replace(' ', '_'), @"[^A-Za-z0-9_.-]", "");
        if (clean.Length > 60) clean = clean[..60];
        return clean.Length == 0 ? "manuell" : clean;
    }

    private static string FormatFileSize(long bytes)
    {
        if (bytes >= 1024 * 1024 * 1024)
            return $"{(bytes / (1024.0 * 1024.0 * 1024.0)):F2} GB";
        if (bytes >= 1024 * 1024)
            return $"{(bytes / (1024.0 * 1024.0)):F2} MB";
        if (bytes >= 1024)
            return $"{(bytes / 1024.0):F1} KB";
        return $"{bytes} B";
    }
}
