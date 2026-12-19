using System.Collections.Concurrent;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace PalPanel.Server.Services;

/// <summary>
/// Panel-Anmeldung: ein Admin-Passwort (PBKDF2-Hash in auth.json) plus einfache Sperre bei Fehlversuchen.
/// </summary>
public class AuthStore
{
    private const int Iterations = 210_000;
    private readonly string _path = Path.Combine(ConfigStore.DataDirectory, "auth.json");
    private readonly ConcurrentDictionary<string, (int Count, DateTime Until)> _failures = new();
    private readonly object _lock = new();

    private record AuthFile(string Salt, string Hash, int Iterations);

    public bool IsConfigured => File.Exists(_path);

    public bool Verify(string password)
    {
        if (!IsConfigured || string.IsNullOrEmpty(password)) return false;
        AuthFile? f;
        lock (_lock) f = JsonSerializer.Deserialize<AuthFile>(File.ReadAllText(_path));
        if (f == null) return false;
        var hash = Rfc2898DeriveBytes.Pbkdf2(Encoding.UTF8.GetBytes(password), Convert.FromBase64String(f.Salt), f.Iterations, HashAlgorithmName.SHA256, 32);
        return CryptographicOperations.FixedTimeEquals(hash, Convert.FromBase64String(f.Hash));
    }

    public void SetPassword(string password)
    {
        if (password.Length < 10) throw new ArgumentException("Passwort muss mindestens 10 Zeichen haben.");
        var salt = RandomNumberGenerator.GetBytes(16);
        var hash = Rfc2898DeriveBytes.Pbkdf2(Encoding.UTF8.GetBytes(password), salt, Iterations, HashAlgorithmName.SHA256, 32);
        var json = JsonSerializer.Serialize(new AuthFile(Convert.ToBase64String(salt), Convert.ToBase64String(hash), Iterations));
        lock (_lock)
        {
            Directory.CreateDirectory(ConfigStore.DataDirectory);
            var tmp = _path + ".tmp";
            File.WriteAllText(tmp, json);
            if (!OperatingSystem.IsWindows()) File.SetUnixFileMode(tmp, UnixFileMode.UserRead | UnixFileMode.UserWrite);
            File.Move(tmp, _path, overwrite: true);
        }
    }

    /// <summary>true, wenn die IP gerade gesperrt ist (zu viele Fehlversuche).</summary>
    public bool IsLockedOut(string ip, out TimeSpan remaining)
    {
        remaining = TimeSpan.Zero;
        if (_failures.TryGetValue(ip, out var f) && f.Until > DateTime.UtcNow)
        {
            remaining = f.Until - DateTime.UtcNow;
            return true;
        }
        return false;
    }

    public void RegisterFailure(string ip)
    {
        _failures.AddOrUpdate(ip,
            _ => (1, DateTime.MinValue),
            (_, f) =>
            {
                var count = f.Count + 1;
                // ab 5 Fehlversuchen: 1, 2, 4 … bis 15 Minuten Sperre
                var until = count >= 5 ? DateTime.UtcNow.AddMinutes(Math.Min(15, Math.Pow(2, count - 5))) : DateTime.MinValue;
                return (count, until);
            });
    }

    public void RegisterSuccess(string ip) => _failures.TryRemove(ip, out _);
}
