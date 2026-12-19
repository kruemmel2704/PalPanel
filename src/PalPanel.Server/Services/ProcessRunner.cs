using System.Diagnostics;

namespace PalPanel.Server.Services;

/// <summary>
/// Startet Programme direkt mit einer Argumentliste – ohne Shell.
/// Dadurch können Werte aus der Konfiguration keine Shell-Befehle einschleusen.
/// </summary>
public static class ProcessRunner
{
    public static async Task<(string Stdout, string Stderr, int ExitCode)> RunAsync(
        string fileName,
        IEnumerable<string> args,
        string? workingDirectory = null,
        TimeSpan? timeout = null,
        Action<string>? onOutputLine = null,
        CancellationToken cancellationToken = default)
    {
        var psi = new ProcessStartInfo
        {
            FileName = fileName,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            UseShellExecute = false,
            CreateNoWindow = true,
        };
        foreach (var a in args) psi.ArgumentList.Add(a);
        if (!string.IsNullOrEmpty(workingDirectory)) psi.WorkingDirectory = workingDirectory;

        try
        {
            using var proc = new Process { StartInfo = psi };
            var stdout = new System.Text.StringBuilder();
            var stderr = new System.Text.StringBuilder();
            proc.OutputDataReceived += (_, e) =>
            {
                if (e.Data == null) return;
                lock (stdout) stdout.AppendLine(e.Data);
                onOutputLine?.Invoke(e.Data);
            };
            proc.ErrorDataReceived += (_, e) =>
            {
                if (e.Data == null) return;
                lock (stderr) stderr.AppendLine(e.Data);
                onOutputLine?.Invoke(e.Data);
            };

            if (!proc.Start()) return (string.Empty, $"Konnte {fileName} nicht starten", -1);
            proc.BeginOutputReadLine();
            proc.BeginErrorReadLine();

            using var cts = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken);
            cts.CancelAfter(timeout ?? TimeSpan.FromSeconds(30));
            try
            {
                await proc.WaitForExitAsync(cts.Token);
            }
            catch (OperationCanceledException)
            {
                try { proc.Kill(entireProcessTree: true); } catch { }
                return (stdout.ToString(), $"Zeitüberschreitung bei {fileName}", -1);
            }
            proc.WaitForExit(); // Ausgabe-Puffer leeren
            return (stdout.ToString(), stderr.ToString(), proc.ExitCode);
        }
        catch (Exception ex)
        {
            return (string.Empty, ex.Message, -1);
        }
    }
}
