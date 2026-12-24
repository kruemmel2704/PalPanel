using Microsoft.AspNetCore.DataProtection;
using Microsoft.AspNetCore.Authentication.Cookies;
using Microsoft.AspNetCore.Authorization;
using PalPanel.Server.Hubs;
using PalPanel.Server.Models;
using PalPanel.Server.Services;

// Passwort setzen: PalPanel.Server --set-password  (liest das Passwort von stdin)
if (args.Contains("--set-password"))
{
    var pw = Console.In.ReadLine() ?? "";
    try
    {
        new AuthStore().SetPassword(pw.TrimEnd('\r', '\n'));
        Console.WriteLine("Panel-Passwort gesetzt.");
        return 0;
    }
    catch (Exception ex)
    {
        Console.Error.WriteLine(ex.Message);
        return 1;
    }
}

// API-Token (z. B. Stream Deck) neu erzeugen: PalPanel.Server --create-api-token  (gibt das Token einmalig aus)
if (args.Contains("--create-api-token"))
{
    Console.WriteLine(ApiToken.Create());
    return 0;
}

var builder = WebApplication.CreateBuilder(args);

// Konfiguration: appsettings/Umgebung als Startwerte, danach settings.json aus dem Datenordner
var palConfig = new PalPanelConfig();
builder.Configuration.GetSection("PalPanelConfig").Bind(palConfig);
builder.Services.AddSingleton(palConfig);
builder.Services.AddSingleton<ConfigStore>();
builder.Services.AddSingleton<AuthStore>();

// Register Services
builder.Services.AddHttpClient<IPalworldRestService, PalworldRestService>(client =>
{
    client.Timeout = TimeSpan.FromSeconds(5);
});
builder.Services.AddSingleton<IPalworldRconService, PalworldRconService>();
builder.Services.AddScoped<IPalworldServerService, LinuxServerProcessService>();
builder.Services.AddSingleton<IBackupManagerService, BackupManagerService>();
builder.Services.AddSingleton<ServerUpdateService>();
builder.Services.AddSingleton<BanStore>();
builder.Services.AddSingleton<WorldConfigService>();
builder.Services.AddSingleton<MapService>();

// Register Background Monitor
builder.Services.AddHostedService<ServerMonitorWorker>();

// Anmeldung per Cookie; alles außer Login und statischen Dateien erfordert Anmeldung
builder.Services.AddAuthentication("PalPanel")
    // Bearer-Header -> API-Token, sonst Cookie
    .AddPolicyScheme("PalPanel", "Cookie oder API-Token", o =>
    {
        o.ForwardDefaultSelector = ctx =>
            ctx.Request.Headers.Authorization.ToString().StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase)
                ? ApiToken.Scheme
                : CookieAuthenticationDefaults.AuthenticationScheme;
    })
    .AddScheme<Microsoft.AspNetCore.Authentication.AuthenticationSchemeOptions, ApiTokenHandler>(ApiToken.Scheme, null)
    .AddCookie(o =>
    {
        o.Cookie.Name = "palpanel_auth";
        o.Cookie.HttpOnly = true;
        o.Cookie.SameSite = SameSiteMode.Strict;
        o.Cookie.SecurePolicy = CookieSecurePolicy.SameAsRequest;
        o.ExpireTimeSpan = TimeSpan.FromDays(7);
        o.SlidingExpiration = true;
        // API: 401/403 statt Weiterleitung auf eine Login-Seite
        o.Events.OnRedirectToLogin = ctx => { ctx.Response.StatusCode = 401; return Task.CompletedTask; };
        o.Events.OnRedirectToAccessDenied = ctx => { ctx.Response.StatusCode = 403; return Task.CompletedTask; };
    });
builder.Services.AddAuthorization();

// Schlüssel für Cookies dauerhaft speichern (sonst ist man nach jedem Neustart abgemeldet)
builder.Services.AddDataProtection()
    .PersistKeysToFileSystem(new DirectoryInfo(Path.Combine(ConfigStore.DataDirectory, "keys")))
    .SetApplicationName("PalPanel");

// Add Controllers & SignalR
builder.Services.AddControllers(o =>
    {
        o.Filters.Add(new Microsoft.AspNetCore.Mvc.Authorization.AuthorizeFilter());
    })
    .AddJsonOptions(options =>
    {
        options.JsonSerializerOptions.Converters.Add(new System.Text.Json.Serialization.JsonStringEnumConverter());
        options.JsonSerializerOptions.PropertyNameCaseInsensitive = true;
    });
builder.Services.AddSignalR();
if (builder.Environment.IsDevelopment())
{
    builder.Services.AddEndpointsApiExplorer();
    builder.Services.AddSwaggerGen();
}

var app = builder.Build();

// Gespeicherte Einstellungen laden, bevor Dienste darauf zugreifen
app.Services.GetRequiredService<ConfigStore>();
app.Services.GetRequiredService<MapService>();   // Kalibrierung der Karte sofort anwenden
if (!app.Services.GetRequiredService<AuthStore>().IsConfigured)
{
    app.Logger.LogWarning("Kein Panel-Passwort gesetzt – Anmeldung nicht möglich. Setzen mit: echo '<passwort>' | PalPanel.Server --set-password");
}

// Hinter Cloudflare + NPM: nur Anfragen vom vertrauten Proxy (PALPANEL_TRUSTED_PROXIES) dürfen
// Client-IP (CF-Connecting-IP, sonst X-Forwarded-For) und Protokoll (X-Forwarded-Proto) vorgeben.
var trustedProxies = (Environment.GetEnvironmentVariable("PALPANEL_TRUSTED_PROXIES") ?? "")
    .Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
    .Select(p => System.Net.IPAddress.TryParse(p, out var ip) ? ip : null).OfType<System.Net.IPAddress>().ToHashSet();
app.Use(async (ctx, next) =>
{
    var remote = ctx.Connection.RemoteIpAddress;
    if (remote != null && remote.IsIPv4MappedToIPv6) remote = remote.MapToIPv4();
    if (remote != null && trustedProxies.Contains(remote))
    {
        var cf = ctx.Request.Headers["CF-Connecting-IP"].ToString();
        var xff = ctx.Request.Headers["X-Forwarded-For"].ToString().Split(',').Select(x => x.Trim()).LastOrDefault(x => x.Length > 0);
        if (System.Net.IPAddress.TryParse(cf, out var real) || System.Net.IPAddress.TryParse(xff, out real))
            ctx.Connection.RemoteIpAddress = real;
        var proto = ctx.Request.Headers["X-Forwarded-Proto"].ToString();
        if (proto is "https" or "http") ctx.Request.Scheme = proto;
    }
    await next();
});

if (app.Environment.IsDevelopment())
{
    app.UseSwagger();
    app.UseSwaggerUI();
}

// Grundlegende Sicherheits-Header
app.Use(async (ctx, next) =>
{
    ctx.Response.Headers["X-Content-Type-Options"] = "nosniff";
    ctx.Response.Headers["X-Frame-Options"] = "DENY";
    ctx.Response.Headers["Referrer-Policy"] = "same-origin";
    await next();
});

// CSRF-Schutz: verändernde API-Aufrufe müssen den Header X-PalPanel tragen
// (Browser senden eigene Header nicht bei Cross-Site-Formularen; zusätzlich SameSite=Strict)
app.Use(async (ctx, next) =>
{
    if (ctx.Request.Path.StartsWithSegments("/api")
        && !HttpMethods.IsGet(ctx.Request.Method) && !HttpMethods.IsHead(ctx.Request.Method)
        && ctx.Request.Headers["X-PalPanel"] != "1"
        && !ctx.Request.Headers.Authorization.ToString().StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase))
    {
        ctx.Response.StatusCode = 400;
        await ctx.Response.WriteAsJsonAsync(new { message = "Fehlender X-PalPanel-Header." });
        return;
    }
    await next();
});

app.UseDefaultFiles();
app.UseStaticFiles();

app.UseRouting();
app.UseAuthentication();
app.UseAuthorization();

app.MapControllers();
app.MapHub<ServerHub>("/hubs/server").RequireAuthorization();

// SPA Fallback
app.MapFallbackToFile("index.html").AllowAnonymous();

app.Run();
return 0;
