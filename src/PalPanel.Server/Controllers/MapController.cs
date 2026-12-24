using Microsoft.AspNetCore.Mvc;
using PalPanel.Server.Services;

namespace PalPanel.Server.Controllers;

[ApiController]
[Route("api/map")]
public class MapController : ControllerBase
{
    private readonly MapService _map;

    public MapController(MapService map) => _map = map;

    [HttpGet("config")]
    public ActionResult<MapSettings> GetConfig() => Ok(_map.Settings);

    [HttpPost("config")]
    public ActionResult SaveConfig([FromBody] MapSettings s)
    {
        var errors = _map.UpdateSettings(s);
        return errors.Count == 0 ? Ok(_map.Settings) : BadRequest(new { message = string.Join(" ", errors) });
    }

    [HttpGet("image")]
    public ActionResult GetImage()
    {
        var img = _map.GetImage();
        if (img == null) return NotFound(new { message = "Kein Kartenbild hochgeladen." });
        Response.Headers.CacheControl = "private, max-age=3600";
        return PhysicalFile(img.Value.Path, img.Value.ContentType);
    }

    [HttpPost("image")]
    [RequestSizeLimit(26 * 1024 * 1024)]
    public async Task<ActionResult> UploadImage(IFormFile file)
    {
        if (file == null) return BadRequest(new { message = "Keine Datei." });
        await using var s = file.OpenReadStream();
        var err = await _map.SaveImageAsync(s, file.Length);
        return err == null ? Ok(_map.Settings) : BadRequest(new { message = err });
    }

    [HttpDelete("image")]
    public ActionResult DeleteImage()
    {
        _map.DeleteImage();
        return Ok(_map.Settings);
    }

    /// <summary>Positionsverlauf aller Spieler der letzten Minuten (max. 180).</summary>
    [HttpGet("tracks")]
    public ActionResult GetTracks([FromQuery] int minutes = 30) => Ok(_map.GetTracks(minutes));
}
