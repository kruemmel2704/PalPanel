using System.Security.Claims;
using System.Security.Cryptography;
using System.Text;
using System.Text.Encodings.Web;
using Microsoft.AspNetCore.Authentication;
using Microsoft.Extensions.Options;

namespace PalPanel.Server.Services;

/// <summary>
/// API-Token für Geräte wie das Stream Deck: "Authorization: Bearer &lt;token&gt;".
/// Gespeichert wird nur der SHA-256-Hash in api_token.sha256 im Datenordner.
/// </summary>
public static class ApiToken
{
    public const string Scheme = "ApiToken";
    private static string HashPath => Path.Combine(ConfigStore.DataDirectory, "api_token.sha256");

    public static string Create()
    {
        var token = Convert.ToBase64String(RandomNumberGenerator.GetBytes(32)).TrimEnd('=').Replace('+', '-').Replace('/', '_');
        Directory.CreateDirectory(ConfigStore.DataDirectory);
        var tmp = HashPath + ".tmp";
        File.WriteAllText(tmp, Hash(token));
        if (!OperatingSystem.IsWindows()) File.SetUnixFileMode(tmp, UnixFileMode.UserRead | UnixFileMode.UserWrite);
        File.Move(tmp, HashPath, overwrite: true);
        return token;
    }

    public static bool Verify(string token)
    {
        if (string.IsNullOrEmpty(token) || !File.Exists(HashPath)) return false;
        var expected = Encoding.ASCII.GetBytes(File.ReadAllText(HashPath).Trim());
        return CryptographicOperations.FixedTimeEquals(expected, Encoding.ASCII.GetBytes(Hash(token)));
    }

    private static string Hash(string token) => Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(token))).ToLowerInvariant();
}

public class ApiTokenHandler : AuthenticationHandler<AuthenticationSchemeOptions>
{
    public ApiTokenHandler(IOptionsMonitor<AuthenticationSchemeOptions> options, ILoggerFactory logger, UrlEncoder encoder)
        : base(options, logger, encoder) { }

    protected override Task<AuthenticateResult> HandleAuthenticateAsync()
    {
        var header = Request.Headers.Authorization.ToString();
        if (!header.StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase)) return Task.FromResult(AuthenticateResult.NoResult());
        if (!ApiToken.Verify(header[7..].Trim())) return Task.FromResult(AuthenticateResult.Fail("Ungültiges API-Token"));
        var identity = new ClaimsIdentity(new[] { new Claim(ClaimTypes.Name, "api") }, ApiToken.Scheme);
        return Task.FromResult(AuthenticateResult.Success(new AuthenticationTicket(new ClaimsPrincipal(identity), ApiToken.Scheme)));
    }

    protected override Task HandleChallengeAsync(AuthenticationProperties properties)
    {
        Response.StatusCode = 401;
        return Task.CompletedTask;
    }
}
