using System.Collections.Concurrent;
using System.Text.Json;
using PalPanel.Server.Models;

namespace PalPanel.Server.Services;

public class MapSettings
{
    /// <summary>Kartenkoordinaten am linken/rechten/oberen/unteren Bildrand.</summary>
    public double Left { get; set; } = -1000;
    public double Right { get; set; } = 1000;
    public double Top { get; set; } = 1000;
    public double Bottom { get; set; } = -1000;
    public double OffsetX { get; set; } = 157664.55791065;
    public double OffsetY { get; set; } = -123467.1611767;
    public double Scale { get; set; } = 462.962962963;
    /// <summary>Einbettbare Online-Karte (iframe, z. B. The Hidden Gaming Lair); leer = aus.</summary>
    public string? EmbedUrl { get; set; }
    public string? EmbedCredit { get; set; }
    public string? EmbedCreditUrl { get; set; }
    /// <summary>Wie Spieler-Weltkoordinaten in den center-Parameter der Einbettung kommen: X,Y | Y,X | -X,Y | X,-Y | Y,-X | -Y,X</summary>
    public string EmbedCenterMode { get; set; } = "X,Y";
    /// <summary>Zoomstufe der Einbettung beim Verfolgen eines Spielers.</summary>
    public double EmbedFollowZoom { get; set; } = 3;
    public string? ImageFile { get; set; }
    public int ImageWidth { get; set; }
    public int ImageHeight { get; set; }
    public DateTime? ImageUpdated { get; set; }
}

public record TrackPoint(long T, double X, double Y);

/// <summary>
/// Kartenbild (vom Admin hochgeladen, liegt nur im Datenordner), Kalibrierung und Positionsverlauf der Spieler.
/// </summary>
public class MapService
{
    private static readonly JsonSerializerOptions Opts = new() { WriteIndented = true, PropertyNameCaseInsensitive = true };
    private const int MaxImageBytes = 25 * 1024 * 1024;
    private static readonly TimeSpan Keep = TimeSpan.FromHours(3);

    private readonly string _dir = Path.Combine(ConfigStore.DataDirectory, "map");
    private readonly object _lock = new();
    private readonly ConcurrentDictionary<string, (string Name, List<TrackPoint> Points)> _tracks = new();
    private MapSettings _settings;

    public MapService()
    {
        _settings = Load();
        Apply();
    }

    private string SettingsPath => Path.Combine(_dir, "map.json");

    private MapSettings Load()
    {
        try
        {
            return File.Exists(SettingsPath) ? JsonSerializer.Deserialize<MapSettings>(File.ReadAllText(SettingsPath), Opts) ?? new() : new();
        }
        catch
        {
            return new();
        }
    }

    private void Save()
    {
        Directory.CreateDirectory(_dir);
        var tmp = SettingsPath + ".tmp";
        File.WriteAllText(tmp, JsonSerializer.Serialize(_settings, Opts));
        File.Move(tmp, SettingsPath, overwrite: true);
    }

    private void Apply()
    {
        MapCoords.OffsetX = _settings.OffsetX;
        MapCoords.OffsetY = _settings.OffsetY;
        MapCoords.Scale = _settings.Scale;
    }

    public MapSettings Settings
    {
        get { lock (_lock) return JsonSerializer.Deserialize<MapSettings>(JsonSerializer.Serialize(_settings))!; }
    }

    public List<string> UpdateSettings(MapSettings s)
    {
        var e = new List<string>();
        bool ok(double v) => !double.IsNaN(v) && !double.IsInfinity(v) && Math.Abs(v) < 1e7;
        if (!new[] { s.Left, s.Right, s.Top, s.Bottom, s.OffsetX, s.OffsetY, s.Scale }.All(ok)) e.Add("Ungültige Zahl.");
        if (s.Right <= s.Left) e.Add("Rechter Rand muss größer als linker sein.");
        if (s.Top <= s.Bottom) e.Add("Oberer Rand muss größer als unterer sein.");
        if (s.Scale <= 0) e.Add("Maßstab muss größer als 0 sein.");
        foreach (var u in new[] { s.EmbedUrl, s.EmbedCreditUrl })
            if (!string.IsNullOrWhiteSpace(u) && (!Uri.TryCreate(u, UriKind.Absolute, out var uri) || uri.Scheme != "https" || u.Length > 500))
                e.Add("Einbettungs-Adressen müssen mit https:// beginnen.");
        if ((s.EmbedCredit ?? "").Length > 120) e.Add("Quellenangabe zu lang.");
        if (!new[] { "X,Y", "Y,X", "-X,Y", "X,-Y", "Y,-X", "-Y,X" }.Contains(s.EmbedCenterMode ?? "")) e.Add("Ungültige Achsen-Zuordnung.");
        if (!ok(s.EmbedFollowZoom) || s.EmbedFollowZoom < 0 || s.EmbedFollowZoom > 20) e.Add("Zoom 0–20.");
        if (e.Count > 0) return e;
        lock (_lock)
        {
            _settings.Left = s.Left; _settings.Right = s.Right; _settings.Top = s.Top; _settings.Bottom = s.Bottom;
            _settings.OffsetX = s.OffsetX; _settings.OffsetY = s.OffsetY; _settings.Scale = s.Scale;
            _settings.EmbedUrl = string.IsNullOrWhiteSpace(s.EmbedUrl) ? null : s.EmbedUrl.Trim();
            _settings.EmbedCredit = string.IsNullOrWhiteSpace(s.EmbedCredit) ? null : s.EmbedCredit.Trim();
            _settings.EmbedCreditUrl = string.IsNullOrWhiteSpace(s.EmbedCreditUrl) ? null : s.EmbedCreditUrl.Trim();
            _settings.EmbedCenterMode = s.EmbedCenterMode;
            _settings.EmbedFollowZoom = s.EmbedFollowZoom;
            Apply();
            Save();
        }
        return e;
    }

    public (string Path, string ContentType)? GetImage()
    {
        lock (_lock)
        {
            if (string.IsNullOrEmpty(_settings.ImageFile)) return null;
            var p = Path.Combine(_dir, _settings.ImageFile);
            if (!File.Exists(p)) return null;
            var ct = Path.GetExtension(p) switch { ".png" => "image/png", ".webp" => "image/webp", _ => "image/jpeg" };
            return (p, ct);
        }
    }

    /// <summary>Speichert ein Kartenbild (PNG/JPEG/WebP, Dateityp anhand der ersten Bytes geprüft).</summary>
    public async Task<string?> SaveImageAsync(Stream input, long length)
    {
        if (length <= 0 || length > MaxImageBytes) return "Bild fehlt oder ist größer als 25 MB.";
        using var ms = new MemoryStream();
        await input.CopyToAsync(ms);
        var b = ms.ToArray();
        string? ext = null;
        int w = 0, h = 0;
        if (b.Length > 24 && b[0] == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47)
        {
            ext = ".png";
            w = (b[16] << 24) | (b[17] << 16) | (b[18] << 8) | b[19];
            h = (b[20] << 24) | (b[21] << 16) | (b[22] << 8) | b[23];
        }
        else if (b.Length > 4 && b[0] == 0xFF && b[1] == 0xD8)
        {
            ext = ".jpg";
            (w, h) = JpegSize(b);
        }
        else if (b.Length > 30 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P')
        {
            ext = ".webp";
        }
        if (ext == null) return "Nur PNG, JPEG oder WebP.";

        lock (_lock)
        {
            Directory.CreateDirectory(_dir);
            foreach (var old in Directory.GetFiles(_dir, "map-image.*")) File.Delete(old);
            var name = "map-image" + ext;
            File.WriteAllBytes(Path.Combine(_dir, name), b);
            _settings.ImageFile = name;
            _settings.ImageWidth = w;
            _settings.ImageHeight = h;
            _settings.ImageUpdated = DateTime.UtcNow;
            Save();
        }
        return null;
    }

    public void DeleteImage()
    {
        lock (_lock)
        {
            foreach (var old in Directory.Exists(_dir) ? Directory.GetFiles(_dir, "map-image.*") : Array.Empty<string>()) File.Delete(old);
            _settings.ImageFile = null;
            _settings.ImageWidth = _settings.ImageHeight = 0;
            Save();
        }
    }

    private static (int, int) JpegSize(byte[] b)
    {
        int i = 2;
        while (i + 9 < b.Length)
        {
            if (b[i] != 0xFF) { i++; continue; }
            var marker = b[i + 1];
            var len = (b[i + 2] << 8) | b[i + 3];
            if (marker is >= 0xC0 and <= 0xCF and not 0xC4 and not 0xC8 and not 0xCC)
                return ((b[i + 7] << 8) | b[i + 8], (b[i + 5] << 8) | b[i + 6]);
            i += 2 + len;
        }
        return (0, 0);
    }

    // ---------------------------------------------------------------- Positionsverlauf

    /// <summary>Vom Monitor bei jeder Abfrage aufgerufen.</summary>
    public void Record(IEnumerable<PlayerInfo> players)
    {
        var now = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
        var cutoff = now - (long)Keep.TotalSeconds;
        foreach (var p in players)
        {
            if (p.WorldX == 0 && p.WorldY == 0) continue;
            var key = !string.IsNullOrEmpty(p.PlayerId) ? p.PlayerId : p.Name;
            var entry = _tracks.GetOrAdd(key, _ => (p.Name, new List<TrackPoint>()));
            lock (entry.Points)
            {
                var last = entry.Points.LastOrDefault();
                // nur speichern, wenn bewegt (> 0,5 Kartenpunkte) oder 30 s vergangen
                if (last == null || Math.Abs(last.X - p.MapX) + Math.Abs(last.Y - p.MapY) > 0.5 || now - last.T >= 30)
                    entry.Points.Add(new TrackPoint(now, p.MapX, p.MapY));
                entry.Points.RemoveAll(t => t.T < cutoff);
            }
            if (entry.Name != p.Name) _tracks[key] = (p.Name, entry.Points);
        }
        foreach (var k in _tracks.Where(kv => { lock (kv.Value.Points) return kv.Value.Points.Count == 0 || kv.Value.Points[^1].T < cutoff; }).Select(kv => kv.Key).ToList())
            _tracks.TryRemove(k, out _);
    }

    public object GetTracks(int minutes)
    {
        var since = DateTimeOffset.UtcNow.ToUnixTimeSeconds() - Math.Clamp(minutes, 1, 180) * 60L;
        return _tracks.ToDictionary(kv => kv.Key, kv =>
        {
            lock (kv.Value.Points)
                return new { name = kv.Value.Name, points = kv.Value.Points.Where(p => p.T >= since).Select(p => new[] { p.T, p.X, p.Y }).ToList() };
        });
    }
}
