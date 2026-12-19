using System.Globalization;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using PalPanel.Server.Models;

namespace PalPanel.Server.Services;

public class WorldOption
{
    public string Key { get; set; } = "";
    /// <summary>bool | int | float | string | enum | list | raw</summary>
    public string Type { get; set; } = "raw";
    public object? Value { get; set; }
    public List<string>? Options { get; set; }
    /// <summary>Vom Panel gesperrt (würde Panel/Portfreigabe kaputt machen).</summary>
    public bool Locked { get; set; }
    /// <summary>Geheimer Wert: wird nie ausgeliefert, nur ob er gesetzt ist.</summary>
    public bool Secret { get; set; }
    public bool IsSet { get; set; }
}

/// <summary>
/// Liest und schreibt OptionSettings=(…) in PalWorldSettings.ini.
/// Palworld schreibt die Datei beim Beenden selbst zurück – deshalb werden Änderungen nur
/// bei gestopptem Server geschrieben (laufender Server: stoppen → schreiben → starten).
/// </summary>
public class WorldConfigService
{
    private const string Prefix = "OptionSettings=(";

    // Diese Schlüssel braucht das Panel bzw. die Portfreigabe – nicht über die Oberfläche änderbar
    private static readonly HashSet<string> LockedKeys = new(StringComparer.OrdinalIgnoreCase)
    {
        "AdminPassword", "RCONEnabled", "RCONPort", "RESTAPIEnabled", "RESTAPIPort", "PublicPort",
    };
    private static readonly HashSet<string> SecretKeys = new(StringComparer.OrdinalIgnoreCase) { "AdminPassword", "ServerPassword" };

    private static readonly Dictionary<string, string[]> EnumOptions = new(StringComparer.OrdinalIgnoreCase)
    {
        ["Difficulty"] = new[] { "None", "Casual", "Normal", "Hard" },
        ["DeathPenalty"] = new[] { "None", "Item", "ItemAndEquipment", "All" },
        ["RandomizerType"] = new[] { "None", "Region", "All" },
        ["LogFormatType"] = new[] { "Text", "Json" },
        ["AllowConnectPlatform"] = new[] { "Steam", "Xbox" },
    };
    private static readonly Dictionary<string, string[]> ListOptions = new(StringComparer.OrdinalIgnoreCase)
    {
        ["CrossplayPlatforms"] = new[] { "Steam", "Xbox", "PS5", "Mac" },
    };

    private static readonly Regex Ident = new(@"^[A-Za-z0-9_]{1,64}$");
    private static readonly Regex Number = new(@"^-?\d+(\.\d+)?$");

    private readonly PalPanelConfig _config;
    private readonly ILogger<WorldConfigService> _logger;
    private readonly IServiceScopeFactory _scopeFactory;
    private readonly SemaphoreSlim _gate = new(1, 1);

    public WorldConfigService(PalPanelConfig config, ILogger<WorldConfigService> logger, IServiceScopeFactory scopeFactory)
    {
        _config = config;
        _logger = logger;
        _scopeFactory = scopeFactory;
    }

    private string IniPath => Path.Combine(_config.ServerWorkingDirectory, "Pal", "Saved", "Config", "LinuxServer", "PalWorldSettings.ini");

    // ---------------------------------------------------------------- Parsen / Schreiben

    private record ParsedIni(string Before, List<(string Key, string Raw)> Entries, string After);

    private static ParsedIni Parse(string text)
    {
        var start = text.IndexOf(Prefix, StringComparison.Ordinal);
        if (start < 0) throw new InvalidDataException("OptionSettings fehlt in PalWorldSettings.ini");
        int i = start + Prefix.Length, depth = 0;
        bool quote = false;
        var entries = new List<(string, string)>();
        var sb = new StringBuilder();
        for (; i < text.Length; i++)
        {
            var c = text[i];
            if (quote)
            {
                sb.Append(c);
                if (c == '"') quote = false;
                continue;
            }
            if (c == '"') { quote = true; sb.Append(c); continue; }
            if (c == '(') { depth++; sb.Append(c); continue; }
            if (c == ')')
            {
                if (depth == 0) { AddEntry(entries, sb.ToString()); i++; break; }
                depth--; sb.Append(c); continue;
            }
            if (c == ',' && depth == 0) { AddEntry(entries, sb.ToString()); sb.Clear(); continue; }
            sb.Append(c);
        }
        return new ParsedIni(text[..start], entries, text[i..]);
    }

    private static void AddEntry(List<(string, string)> entries, string part)
    {
        var eq = part.IndexOf('=');
        if (eq <= 0) return;
        entries.Add((part[..eq].Trim(), part[(eq + 1)..]));
    }

    private static string Serialize(ParsedIni ini) =>
        ini.Before + Prefix + string.Join(",", ini.Entries.Select(e => $"{e.Key}={e.Raw}")) + ")" + ini.After;

    private static string TypeOf(string key, string raw)
    {
        if (ListOptions.ContainsKey(key) || raw.StartsWith('(')) return "list";
        if (EnumOptions.ContainsKey(key)) return "enum";
        if (raw is "True" or "False") return "bool";
        if (raw.StartsWith('"')) return "string";
        if (Number.IsMatch(raw)) return raw.Contains('.') ? "float" : "int";
        if (raw.Length == 0) return "raw";
        return Ident.IsMatch(raw) ? "enum" : "raw";
    }

    private static object? ValueOf(string type, string raw) => type switch
    {
        "bool" => raw == "True",
        "int" => long.Parse(raw, CultureInfo.InvariantCulture),
        "float" => double.Parse(raw, CultureInfo.InvariantCulture),
        "string" => raw.Trim('"'),
        "list" => raw.Trim('(', ')').Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries).ToList(),
        _ => raw,
    };

    public List<WorldOption> Read()
    {
        var ini = Parse(File.ReadAllText(IniPath));
        return ini.Entries.Select(e =>
        {
            var type = TypeOf(e.Key, e.Raw);
            var secret = SecretKeys.Contains(e.Key);
            return new WorldOption
            {
                Key = e.Key,
                Type = secret ? "string" : type,
                Value = secret ? null : ValueOf(type, e.Raw),
                Options = EnumOptions.TryGetValue(e.Key, out var o) ? o.ToList()
                    : ListOptions.TryGetValue(e.Key, out var l) ? l.ToList()
                    : type == "enum" ? new List<string> { e.Raw } : null,
                Locked = LockedKeys.Contains(e.Key) || type == "raw",
                Secret = secret,
                IsSet = !secret || e.Raw.Trim('"').Length > 0,
            };
        }).ToList();
    }

    /// <summary>Prüft Änderungen und wandelt sie in ini-Rohwerte um.</summary>
    private Dictionary<string, string> Validate(ParsedIni ini, Dictionary<string, JsonElement> changes, List<string> errors)
    {
        var result = new Dictionary<string, string>(StringComparer.Ordinal);
        foreach (var (key, val) in changes)
        {
            var entry = ini.Entries.FirstOrDefault(e => e.Key.Equals(key, StringComparison.Ordinal));
            if (entry.Key == null) { errors.Add($"{key}: unbekannte Einstellung"); continue; }
            if (LockedKeys.Contains(key)) { errors.Add($"{key}: im Panel gesperrt"); continue; }
            var type = SecretKeys.Contains(key) ? "string" : TypeOf(key, entry.Raw);
            try
            {
                switch (type)
                {
                    case "bool":
                        result[key] = val.GetBoolean() ? "True" : "False";
                        break;
                    case "int":
                        result[key] = val.GetInt64().ToString(CultureInfo.InvariantCulture);
                        break;
                    case "float":
                        var d = val.GetDouble();
                        if (double.IsNaN(d) || double.IsInfinity(d) || Math.Abs(d) > 1e9) throw new FormatException();
                        result[key] = d.ToString("F6", CultureInfo.InvariantCulture);
                        break;
                    case "string":
                        var s = val.GetString() ?? "";
                        if (s.Length > 200 || s.IndexOfAny(new[] { '"', '\n', '\r', '\0' }) >= 0)
                            throw new FormatException("max. 200 Zeichen, keine Anführungszeichen/Zeilenumbrüche");
                        result[key] = "\"" + s + "\"";
                        break;
                    case "enum":
                        var en = val.GetString() ?? "";
                        if (EnumOptions.TryGetValue(key, out var opts) ? !opts.Contains(en) : !Ident.IsMatch(en))
                            throw new FormatException("ungültiger Wert");
                        result[key] = en;
                        break;
                    case "list":
                        var items = val.EnumerateArray().Select(x => x.GetString() ?? "").ToList();
                        if (ListOptions.TryGetValue(key, out var allowed) ? items.Any(x => !allowed.Contains(x)) : items.Any(x => !Ident.IsMatch(x)))
                            throw new FormatException("ungültiger Eintrag");
                        result[key] = "(" + string.Join(",", items.Distinct()) + ")";
                        break;
                    default:
                        errors.Add($"{key}: nicht bearbeitbar");
                        break;
                }
            }
            catch (Exception ex) when (ex is FormatException or InvalidOperationException)
            {
                errors.Add($"{key}: {(ex is FormatException && ex.Message.Length > 0 && !ex.Message.StartsWith("One of") ? ex.Message : "falscher Typ")}");
            }
        }
        return result;
    }

    private string BackupIni()
    {
        var dir = Path.Combine(ConfigStore.DataDirectory, "ini-backups");
        Directory.CreateDirectory(dir);
        var dest = Path.Combine(dir, $"PalWorldSettings-{DateTime.UtcNow:yyyyMMdd_HHmmss}.ini");
        File.Copy(IniPath, dest, overwrite: true);
        foreach (var old in new DirectoryInfo(dir).GetFiles("PalWorldSettings-*.ini").OrderByDescending(f => f.Name).Skip(30))
            old.Delete();
        return dest;
    }

    private void WriteIni(Dictionary<string, string> raw)
    {
        var ini = Parse(File.ReadAllText(IniPath));   // frisch lesen (Server hat beim Beenden evtl. geschrieben)
        for (int i = 0; i < ini.Entries.Count; i++)
            if (raw.TryGetValue(ini.Entries[i].Key, out var v)) ini.Entries[i] = (ini.Entries[i].Key, v);
        var text = Serialize(ini);
        var check = Parse(text);
        if (check.Entries.Count != ini.Entries.Count) throw new InvalidDataException("Prüfung der neuen ini fehlgeschlagen");
        var tmp = IniPath + ".palpanel-tmp";
        File.WriteAllText(tmp, text, new UTF8Encoding(false));
        File.Move(tmp, IniPath, overwrite: true);
    }

    /// <summary>Änderungen übernehmen. Läuft der Server, wird er dafür gestoppt und wieder gestartet.</summary>
    public async Task<(bool Success, string Message)> ApplyAsync(Dictionary<string, JsonElement> changes, int announceSeconds)
    {
        if (changes.Count == 0) return (false, "Keine Änderungen.");
        if (!await _gate.WaitAsync(0)) return (false, "Es läuft bereits eine Übernahme.");
        try
        {
            var errors = new List<string>();
            var raw = Validate(Parse(File.ReadAllText(IniPath)), changes, errors);
            if (errors.Count > 0) return (false, string.Join("; ", errors));

            using var scope = _scopeFactory.CreateScope();
            var server = scope.ServiceProvider.GetRequiredService<IPalworldServerService>();
            var rest = scope.ServiceProvider.GetRequiredService<IPalworldRestService>();
            var rcon = scope.ServiceProvider.GetRequiredService<IPalworldRconService>();

            var wasOnline = (await server.GetStatusAsync()).IsOnline;
            if (wasOnline)
            {
                ExpectedStop.Mark(TimeSpan.FromSeconds(announceSeconds + 300));
                if (announceSeconds > 0)
                {
                    var msg = $"Neue Welt-Einstellungen: Neustart in {announceSeconds} Sekunden";
                    if (!(_config.EnableRestApi && await rest.AnnounceAsync(msg))) await rcon.BroadcastAsync(msg.Replace(' ', '_'));
                    await Task.Delay(TimeSpan.FromSeconds(Math.Clamp(announceSeconds, 0, 300)));
                }
                var stop = await server.StopServerAsync();
                if (!stop.Success) return (false, $"Server konnte nicht gestoppt werden: {stop.Message}");
                for (int i = 0; i < 60 && (await server.GetStatusAsync()).IsOnline; i++) await Task.Delay(1000);
                await Task.Delay(2000);
            }

            var backup = BackupIni();
            WriteIni(raw);
            _logger.LogInformation("Welt-Einstellungen geändert: {Keys} (Sicherung {Backup})",
                string.Join(", ", raw.Keys.Select(k => SecretKeys.Contains(k) ? k + "=***" : $"{k}={raw[k]}")), Path.GetFileName(backup));

            if (wasOnline)
            {
                var start = await server.StartServerAsync();
                return start.Success
                    ? (true, $"{raw.Count} Einstellung(en) übernommen, Server startet neu.")
                    : (false, $"Gespeichert, aber Start fehlgeschlagen: {start.Message}");
            }
            return (true, $"{raw.Count} Einstellung(en) gespeichert. Wirksam beim nächsten Start.");
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Welt-Einstellungen konnten nicht übernommen werden");
            return (false, $"Fehler: {ex.Message}");
        }
        finally
        {
            _gate.Release();
        }
    }
}
