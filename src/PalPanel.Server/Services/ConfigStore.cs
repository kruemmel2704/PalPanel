using System.Text.Json;
using System.Text.RegularExpressions;
using PalPanel.Server.Models;

namespace PalPanel.Server.Services;

/// <summary>
/// Hält die Panel-Konfiguration, speichert sie dauerhaft als JSON und prüft Eingaben.
/// </summary>
public class ConfigStore
{
    private static readonly JsonSerializerOptions JsonOpts = new()
    {
        WriteIndented = true,
        PropertyNameCaseInsensitive = true,
    };

    private static readonly Regex SafeName = new(@"^[A-Za-z0-9][A-Za-z0-9_.@-]{0,63}$");
    private static readonly Regex SafeHost = new(@"^[A-Za-z0-9][A-Za-z0-9.:-]{0,252}$");

    private readonly string _path;
    private readonly ILogger<ConfigStore> _logger;
    private readonly object _lock = new();

    public PalPanelConfig Config { get; }

    public static string DataDirectory =>
        Environment.GetEnvironmentVariable("PALPANEL_DATA") is { Length: > 0 } d ? d : "/var/lib/palpanel";

    public ConfigStore(PalPanelConfig config, ILogger<ConfigStore> logger)
    {
        Config = config;
        _logger = logger;
        _path = Path.Combine(DataDirectory, "settings.json");

        if (File.Exists(_path))
        {
            try
            {
                var saved = JsonSerializer.Deserialize<PalPanelConfig>(File.ReadAllText(_path), JsonOpts);
                if (saved != null)
                {
                    var errors = Validate(saved);
                    if (errors.Count == 0) Apply(saved, keepSecretsIfEmpty: false);
                    else _logger.LogWarning("Gespeicherte Einstellungen ungültig, nutze Standardwerte: {Errors}", string.Join("; ", errors));
                }
            }
            catch (Exception ex)
            {
                _logger.LogError(ex, "Konnte {Path} nicht lesen", _path);
            }
        }

        FillPasswordsFromIni();
    }

    /// <summary>Prüft die Werte, die später in Befehle/Pfade einfließen.</summary>
    public static List<string> Validate(PalPanelConfig c)
    {
        var e = new List<string>();
        if (!SafeName.IsMatch(c.SteamUser ?? "")) e.Add("Linux-Benutzer enthält ungültige Zeichen.");
        if (!SafeName.IsMatch(c.SystemdServiceName ?? "")) e.Add("Systemd-Dienstname enthält ungültige Zeichen.");
        if (!SafeName.IsMatch(c.DockerContainerName ?? "")) e.Add("Docker-Containername enthält ungültige Zeichen.");
        if (!SafeName.IsMatch(c.SshUsername ?? "")) e.Add("SSH-Benutzer enthält ungültige Zeichen.");
        if (!SafeHost.IsMatch(c.SshHost ?? "")) e.Add("SSH-Host ist ungültig.");
        if (!SafeHost.IsMatch(c.RconHost ?? "")) e.Add("RCON-Host ist ungültig.");
        foreach (var (label, p) in new[]
                 {
                     ("PalServer-Skript", c.ServerExecutablePath),
                     ("Arbeitsverzeichnis", c.ServerWorkingDirectory),
                     ("Spielstand-Ordner", c.SaveDirectoryPath),
                     ("Sicherungs-Ordner", c.BackupDirectoryPath),
                     ("steamcmd", c.SteamCmdPath),
                 })
        {
            if (string.IsNullOrWhiteSpace(p) || !Path.IsPathRooted(p) || p.Contains("..") || p.IndexOfAny(new[] { '\n', '\r', '\0', '\'', '"', '`', '$', ';', '&', '|' }) >= 0)
                e.Add($"{label}: absoluter Pfad ohne Sonderzeichen erforderlich.");
        }
        if (!Uri.TryCreate(c.RestApiUrl, UriKind.Absolute, out var u) || (u.Scheme != "http" && u.Scheme != "https"))
            e.Add("REST-API-URL ist ungültig.");
        if (c.RconPort is < 1 or > 65535 || c.SshPort is < 1 or > 65535) e.Add("Port außerhalb 1–65535.");
        if (c.RefreshIntervalSeconds is < 2 or > 300) e.Add("Aktualisierungsintervall 2–300 s.");
        if (c.MaxPlayers is < 1 or > 128) e.Add("Max. Spieler 1–128.");
        if (c.AutoBackupIntervalHours is < 0 or > 168) e.Add("Sicherungsintervall 0–168 h.");
        if (c.AutoBackupKeep is < 1 or > 500) e.Add("Anzahl aufzubewahrender Sicherungen 1–500.");
        if (c.ServerName?.Length > 100) e.Add("Servername zu lang.");
        return e;
    }

    public List<string> Update(PalPanelConfig updated)
    {
        var errors = Validate(updated);
        if (errors.Count > 0) return errors;
        lock (_lock)
        {
            Apply(updated, keepSecretsIfEmpty: true);
            FillPasswordsFromIni();
            Save();
        }
        return errors;
    }

    private void Apply(PalPanelConfig s, bool keepSecretsIfEmpty)
    {
        var c = Config;
        c.ServerName = s.ServerName;
        c.ExecutionMode = s.ExecutionMode;
        c.SteamUser = s.SteamUser;
        c.SystemdServiceName = s.SystemdServiceName;
        c.UseSudoForSystemctl = s.UseSudoForSystemctl;
        c.ServerExecutablePath = s.ServerExecutablePath;
        c.ServerWorkingDirectory = s.ServerWorkingDirectory;
        c.SaveDirectoryPath = s.SaveDirectoryPath;
        c.BackupDirectoryPath = s.BackupDirectoryPath;
        c.SteamCmdPath = s.SteamCmdPath;
        c.ValidateOnUpdate = s.ValidateOnUpdate;
        c.SshHost = s.SshHost;
        c.SshPort = s.SshPort;
        c.SshUsername = s.SshUsername;
        c.SshKeyPath = s.SshKeyPath;
        c.DockerContainerName = s.DockerContainerName;
        c.EnableRcon = s.EnableRcon;
        c.RconHost = s.RconHost;
        c.RconPort = s.RconPort;
        c.EnableRestApi = s.EnableRestApi;
        c.RestApiUrl = s.RestApiUrl;
        c.RestApiUser = s.RestApiUser;
        c.RefreshIntervalSeconds = s.RefreshIntervalSeconds;
        c.AutoRestartOnCrash = s.AutoRestartOnCrash;
        c.MaxPlayers = s.MaxPlayers;
        c.AutoBackupIntervalHours = s.AutoBackupIntervalHours;
        c.AutoBackupKeep = s.AutoBackupKeep;

        if (!keepSecretsIfEmpty || !string.IsNullOrEmpty(s.SshPassword)) c.SshPassword = s.SshPassword ?? "";
        if (!keepSecretsIfEmpty || !string.IsNullOrEmpty(s.RconPassword)) c.RconPassword = s.RconPassword ?? "";
        if (!keepSecretsIfEmpty || !string.IsNullOrEmpty(s.RestApiPassword)) c.RestApiPassword = s.RestApiPassword ?? "";
    }

    private void Save()
    {
        Directory.CreateDirectory(DataDirectory);
        var tmp = _path + ".tmp";
        File.WriteAllText(tmp, JsonSerializer.Serialize(Config, JsonOpts));
        if (!OperatingSystem.IsWindows()) File.SetUnixFileMode(tmp, UnixFileMode.UserRead | UnixFileMode.UserWrite);
        File.Move(tmp, _path, overwrite: true);
        _logger.LogInformation("Einstellungen gespeichert ({Path})", _path);
    }

    /// <summary>
    /// Leere RCON-/REST-Passwörter werden mit dem AdminPassword aus PalWorldSettings.ini belegt.
    /// </summary>
    private void FillPasswordsFromIni()
    {
        if (!string.IsNullOrEmpty(Config.RconPassword) && !string.IsNullOrEmpty(Config.RestApiPassword)) return;
        var adminPw = ReadIniAdminPassword();
        if (string.IsNullOrEmpty(adminPw)) return;
        if (string.IsNullOrEmpty(Config.RconPassword)) Config.RconPassword = adminPw;
        if (string.IsNullOrEmpty(Config.RestApiPassword)) Config.RestApiPassword = adminPw;
    }

    public string? ReadIniAdminPassword()
    {
        try
        {
            var ini = Path.Combine(Config.ServerWorkingDirectory, "Pal", "Saved", "Config", "LinuxServer", "PalWorldSettings.ini");
            if (!File.Exists(ini)) return null;
            var m = Regex.Match(File.ReadAllText(ini), "AdminPassword=\"([^\"]*)\"");
            return m.Success && m.Groups[1].Value.Length > 0 ? m.Groups[1].Value : null;
        }
        catch
        {
            return null;
        }
    }
}
