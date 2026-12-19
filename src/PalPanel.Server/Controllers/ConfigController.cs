using Microsoft.AspNetCore.Mvc;
using PalPanel.Server.Models;
using PalPanel.Server.Services;

namespace PalPanel.Server.Controllers;

[ApiController]
[Route("api/[controller]")]
public class ConfigController : ControllerBase
{
    private readonly ConfigStore _store;

    public ConfigController(ConfigStore store)
    {
        _store = store;
    }

    // Passwörter werden nie ans Frontend ausgeliefert.
    [HttpGet]
    public ActionResult<PalPanelConfig> GetConfig() => Ok(_store.Config.ToPublic());

    [HttpPost]
    public ActionResult<PalPanelConfig> UpdateConfig([FromBody] PalPanelConfig updated)
    {
        if (updated == null) return BadRequest(new { message = "Keine Daten." });
        var errors = _store.Update(updated);
        if (errors.Count > 0) return BadRequest(new { message = string.Join(" ", errors) });
        return Ok(_store.Config.ToPublic());
    }
}
