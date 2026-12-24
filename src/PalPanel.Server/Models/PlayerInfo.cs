namespace PalPanel.Server.Models;

public class PlayerInfo
{
    public string Name { get; set; } = string.Empty;
    public string PlayerId { get; set; } = string.Empty;
    public string SteamId { get; set; } = string.Empty;
    public string Ip { get; set; } = string.Empty;
    public int Ping { get; set; } = 0;
    public string Location { get; set; } = string.Empty;
    /// <summary>Weltkoordinaten aus der API (Unreal-Einheiten).</summary>
    public double WorldX { get; set; }
    public double WorldY { get; set; }
    /// <summary>Kartenkoordinaten wie im Spiel angezeigt (X = Ost, Y = Nord).</summary>
    public double MapX { get; set; }
    public double MapY { get; set; }
    public int Level { get; set; } = 1;
    public string AccountName { get; set; } = string.Empty;
    public int BuildingCount { get; set; } = 0;
    public DateTime? ConnectedAt { get; set; }
    public string FormattedConnectedTime { get; set; } = string.Empty;
}
