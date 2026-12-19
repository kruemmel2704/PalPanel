using System.Security.Claims;
using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Authentication.Cookies;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using PalPanel.Server.Services;

namespace PalPanel.Server.Controllers;

public record LoginRequest(string? Password);
public record ChangePasswordRequest(string? CurrentPassword, string? NewPassword);

[ApiController]
[Route("api/auth")]
public class AuthController : ControllerBase
{
    private readonly AuthStore _auth;
    private readonly ILogger<AuthController> _logger;

    public AuthController(AuthStore auth, ILogger<AuthController> logger)
    {
        _auth = auth;
        _logger = logger;
    }

    private string ClientIp => HttpContext.Connection.RemoteIpAddress?.ToString() ?? "unbekannt";

    [AllowAnonymous]
    [HttpGet("me")]
    public ActionResult Me() =>
        Ok(new { authenticated = User.Identity?.IsAuthenticated == true, configured = _auth.IsConfigured });

    [AllowAnonymous]
    [HttpPost("login")]
    public async Task<ActionResult> Login([FromBody] LoginRequest req)
    {
        if (_auth.IsLockedOut(ClientIp, out var remaining))
            return StatusCode(429, new { message = $"Zu viele Fehlversuche. Bitte in {Math.Ceiling(remaining.TotalMinutes)} min erneut versuchen." });

        if (!_auth.Verify(req.Password ?? ""))
        {
            _auth.RegisterFailure(ClientIp);
            _logger.LogWarning("Fehlgeschlagene Anmeldung von {Ip}", ClientIp);
            await Task.Delay(800);
            return Unauthorized(new { message = "Passwort falsch." });
        }

        _auth.RegisterSuccess(ClientIp);
        var identity = new ClaimsIdentity(new[] { new Claim(ClaimTypes.Name, "admin") }, CookieAuthenticationDefaults.AuthenticationScheme);
        await HttpContext.SignInAsync(CookieAuthenticationDefaults.AuthenticationScheme, new ClaimsPrincipal(identity),
            new AuthenticationProperties { IsPersistent = true });
        _logger.LogInformation("Anmeldung von {Ip}", ClientIp);
        return Ok(new { authenticated = true });
    }

    [HttpPost("logout")]
    public async Task<ActionResult> Logout()
    {
        await HttpContext.SignOutAsync(CookieAuthenticationDefaults.AuthenticationScheme);
        return Ok(new { authenticated = false });
    }

    [HttpPost("password")]
    public ActionResult ChangePassword([FromBody] ChangePasswordRequest req)
    {
        if (!_auth.Verify(req.CurrentPassword ?? ""))
            return BadRequest(new { message = "Aktuelles Passwort ist falsch." });
        try
        {
            _auth.SetPassword(req.NewPassword ?? "");
        }
        catch (ArgumentException ex)
        {
            return BadRequest(new { message = ex.Message });
        }
        _logger.LogInformation("Panel-Passwort geändert");
        return Ok(new { success = true, message = "Passwort geändert." });
    }
}
