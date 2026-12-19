namespace PalPanel.Server.Services;

/// <summary>
/// Merkt sich gewollte Stopps (Stopp, Neustart, Herunterfahren, Update, Wiederherstellung),
/// damit der Absturz-Neustart des Panels dann nicht eingreift.
/// </summary>
public static class ExpectedStop
{
    private static long _untilTicks;

    public static void Mark(TimeSpan duration)
    {
        var until = DateTime.UtcNow.Add(duration).Ticks;
        if (until > Interlocked.Read(ref _untilTicks)) Interlocked.Exchange(ref _untilTicks, until);
    }

    public static void Clear() => Interlocked.Exchange(ref _untilTicks, 0);

    public static bool Active => DateTime.UtcNow.Ticks < Interlocked.Read(ref _untilTicks);
}
