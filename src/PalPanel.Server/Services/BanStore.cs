using System.Text.Json;
using PalPanel.Server.Models;

namespace PalPanel.Server.Services;

public class BanEntry
{
    public string SteamId { get; set; } = string.Empty;
    public string Name { get; set; } = string.Empty;
    public string Reason { get; set; } = string.Empty;
    public DateTime? BannedAt { get; set; }
    /// <summary>"panel" = über PalPanel gebannt, "server" = nur in banlist.txt des Servers.</summary>
    public string Source { get; set; } = "panel";
}

/// <summary>
/// Palworld liefert per API keine Bann-Liste. PalPanel merkt sich eigene Banns (bans.json)
/// und liest zusätzlich die banlist.txt des Servers (Pal/Saved/SaveGames/banlist.txt).
/// </summary>
public class BanStore
{
    private static readonly JsonSerializerOptions Opts = new() { WriteIndented = true, PropertyNameCaseInsensitive = true };
    private readonly string _path = Path.Combine(ConfigStore.DataDirectory, "bans.json");
    private readonly PalPanelConfig _config;
    private readonly object _lock = new();

    public BanStore(PalPanelConfig config) => _config = config;

    private List<BanEntry> Load()
    {
        try
        {
            return File.Exists(_path) ? JsonSerializer.Deserialize<List<BanEntry>>(File.ReadAllText(_path), Opts) ?? new() : new();
        }
        catch
        {
            return new();
        }
    }

    private void Save(List<BanEntry> list)
    {
        Directory.CreateDirectory(ConfigStore.DataDirectory);
        var tmp = _path + ".tmp";
        File.WriteAllText(tmp, JsonSerializer.Serialize(list, Opts));
        File.Move(tmp, _path, overwrite: true);
    }

    public void Add(string steamId, string name, string reason)
    {
        lock (_lock)
        {
            var list = Load();
            list.RemoveAll(b => b.SteamId == steamId);
            list.Add(new BanEntry { SteamId = steamId, Name = name, Reason = reason, BannedAt = DateTime.UtcNow });
            Save(list);
        }
    }

    public void Remove(string steamId)
    {
        lock (_lock)
        {
            var list = Load();
            if (list.RemoveAll(b => b.SteamId == steamId) > 0) Save(list);
        }
    }

    public List<BanEntry> GetAll()
    {
        List<BanEntry> list;
        lock (_lock) list = Load();
        try
        {
            var file = Path.Combine(_config.SaveDirectoryPath, "banlist.txt");
            if (File.Exists(file))
            {
                foreach (var line in File.ReadAllLines(file).Select(l => l.Trim()).Where(l => l.Length > 0 && !l.StartsWith('#')))
                {
                    if (!list.Any(b => b.SteamId == line))
                        list.Add(new BanEntry { SteamId = line, Source = "server" });
                }
            }
        }
        catch { }
        return list.OrderByDescending(b => b.BannedAt ?? DateTime.MinValue).ToList();
    }
}
