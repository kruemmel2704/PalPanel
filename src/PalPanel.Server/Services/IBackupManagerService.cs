using PalPanel.Server.Models;

namespace PalPanel.Server.Services;

public interface IBackupManagerService
{
    Task<List<BackupInfo>> GetBackupsAsync();
    Task<BackupInfo?> CreateBackupAsync(string? customName = null);
    Task<BackupInfo?> CreateAutoBackupAsync();
    DateTime? GetLastAutoBackupUtc();
    Task<bool> DeleteBackupAsync(string backupId);
    Task<(bool Success, string Message)> RestoreBackupAsync(string backupId);
    string? GetBackupFilePath(string backupId);
}
