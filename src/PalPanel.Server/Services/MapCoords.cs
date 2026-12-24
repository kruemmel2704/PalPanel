namespace PalPanel.Server.Services;

/// <summary>
/// Umrechnung Palworld-Weltkoordinaten → Kartenkoordinaten (wie auf der Ingame-Karte).
/// Community-Formel (u. a. palworld-save-tools/PalEdit): Karte-X aus Welt-Y, Karte-Y aus Welt-X.
/// Versatz und Maßstab sind in den Einstellungen anpassbar, falls ein Spiel-Update sie ändert.
/// </summary>
public static class MapCoords
{
    public static double OffsetX { get; set; } = 157664.55791065;
    public static double OffsetY { get; set; } = -123467.1611767;
    public static double Scale { get; set; } = 462.962962963;

    public static double ToMapX(double worldY) => (worldY - OffsetX) / Scale;
    public static double ToMapY(double worldX) => (worldX - OffsetY) / Scale;
}
