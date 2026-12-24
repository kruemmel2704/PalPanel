const API_BASE = '/api';

async function request(endpoint, options = {}) {
  const url = `${API_BASE}${endpoint}`;
  const defaultHeaders = {
    'Content-Type': 'application/json',
    'X-PalPanel': '1',
  };

  const response = await fetch(url, {
    credentials: 'same-origin',
    ...options,
    headers: {
      ...defaultHeaders,
      ...options.headers,
    },
  });

  if (response.status === 401 && !endpoint.startsWith('/auth/')) {
    window.dispatchEvent(new Event('palpanel:unauthorized'));
  }

  if (!response.ok) {
    let errorMsg = `HTTP Error ${response.status}`;
    try {
      const data = await response.json();
      if (data && (data.message || data.error)) {
        errorMsg = data.message || data.error;
      }
    } catch {
      // not json
    }
    throw new Error(errorMsg);
  }

  // If response is a file (blob)
  const contentType = response.headers.get('content-type');
  if (contentType && contentType.includes('application/zip')) {
    return response.blob();
  }

  return response.json();
}

export const serverApi = {
  getStatus: () => request('/server/status'),
  getMetrics: () => request('/server/metrics'),
  startServer: () => request('/server/start', { method: 'POST' }),
  stopServer: () => request('/server/stop', { method: 'POST' }),
  restartServer: () => request('/server/restart', { method: 'POST' }),
  getLogs: (lines = 50) => request(`/server/logs?lines=${lines}`),
  getDiagnostics: () => request('/server/diagnostics'),
  getUpdateState: () => request('/server/update'),
  startUpdate: () => request('/server/update', { method: 'POST' }),
  shutdown: (seconds, message) =>
    request('/server/shutdown', { method: 'POST', body: JSON.stringify({ seconds, message }) }),
  forceStop: () => request('/server/force-stop', { method: 'POST' }),
};

export const mapApi = {
  getConfig: () => request('/map/config'),
  saveConfig: (cfg) => request('/map/config', { method: 'POST', body: JSON.stringify(cfg) }),
  getTracks: (minutes = 30) => request(`/map/tracks?minutes=${minutes}`),
  deleteImage: () => request('/map/image', { method: 'DELETE' }),
  uploadImage: async (file) => {
    const fd = new FormData();
    fd.append('file', file);
    const res = await fetch('/api/map/image', { method: 'POST', body: fd, credentials: 'same-origin', headers: { 'X-PalPanel': '1' } });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.message || `HTTP ${res.status}`);
    return data;
  },
};

export const worldApi = {
  getSettings: () => request('/world/settings'),
  getConfig: () => request('/world/config'),
  saveConfig: (changes, announceSeconds = 10) =>
    request('/world/config', { method: 'POST', body: JSON.stringify({ changes, announceSeconds }) }),
};

export const authApi = {
  me: () => request('/auth/me'),
  login: (password) =>
    request('/auth/login', { method: 'POST', body: JSON.stringify({ password }) }),
  logout: () => request('/auth/logout', { method: 'POST' }),
  changePassword: (currentPassword, newPassword) =>
    request('/auth/password', {
      method: 'POST',
      body: JSON.stringify({ currentPassword, newPassword }),
    }),
};

export const playersApi = {
  getPlayers: () => request('/players'),
  kickPlayer: (steamId, playerId, message, name) =>
    request('/players/kick', {
      method: 'POST',
      body: JSON.stringify({ steamId, playerId, message, name }),
    }),
  banPlayer: (steamId, playerId, message, name) =>
    request('/players/ban', {
      method: 'POST',
      body: JSON.stringify({ steamId, playerId, message, name }),
    }),
  getBans: () => request('/players/bans'),
  unban: (steamId) => request('/players/unban', { method: 'POST', body: JSON.stringify({ steamId }) }),
};

export const rconApi = {
  executeCommand: (command) =>
    request('/rcon/execute', {
      method: 'POST',
      body: JSON.stringify({ command }),
    }),
  broadcast: (message) =>
    request('/rcon/broadcast', {
      method: 'POST',
      body: JSON.stringify({ message }),
    }),
  saveWorld: () => request('/rcon/save', { method: 'POST' }),
  shutdown: (seconds = 10, message = 'Server is shutting down.') =>
    request('/rcon/shutdown', {
      method: 'POST',
      body: JSON.stringify({ seconds, message }),
    }),
};

export const backupsApi = {
  getBackups: () => request('/backups'),
  createBackup: (customName) =>
    request('/backups/create', {
      method: 'POST',
      body: JSON.stringify({ customName }),
    }),
  deleteBackup: (id) => request(`/backups/${id}`, { method: 'DELETE' }),
  restoreBackup: (id) => request(`/backups/${id}/restore`, { method: 'POST' }),
  downloadUrl: (id) => `/api/backups/${id}/download`,
};

export const configApi = {
  getConfig: () => request('/config'),
  updateConfig: (config) =>
    request('/config', {
      method: 'POST',
      body: JSON.stringify(config),
    }),
};
