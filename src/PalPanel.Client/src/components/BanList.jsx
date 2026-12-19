import React, { useEffect, useState } from 'react';
import { ShieldBan, ShieldCheck, RefreshCw } from 'lucide-react';
import { playersApi } from '../services/api';

const fmt = (d) => (d ? new Date(d).toLocaleString('de-DE') : '–');

export default function BanList({ reload, isOnline }) {
  const [bans, setBans] = useState([]);
  const [manualId, setManualId] = useState('');
  const [msg, setMsg] = useState(null);
  const [busy, setBusy] = useState(false);

  const load = async () => {
    try {
      setBans(await playersApi.getBans());
    } catch (err) {
      setMsg({ type: 'error', text: err.message });
    }
  };

  useEffect(() => {
    load();
  }, [reload]);

  const unban = async (steamId) => {
    if (!window.confirm(`${steamId} entbannen?`)) return;
    setBusy(true);
    setMsg(null);
    try {
      const res = await playersApi.unban(steamId);
      setMsg({ type: res.success ? 'success' : 'error', text: res.message });
      if (res.success) setManualId('');
      await load();
    } catch (err) {
      setMsg({ type: 'error', text: err.message });
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="glass-panel" style={{ padding: '24px', marginTop: '24px' }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: '10px', marginBottom: '16px' }}>
        <ShieldBan size={20} color="#f43f5e" />
        <h3 style={{ fontSize: '1.1rem', fontWeight: 700, flex: 1 }}>Gebannte Spieler ({bans.length})</h3>
        <button className="btn btn-secondary btn-icon" onClick={load} title="Neu laden">
          <RefreshCw size={16} />
        </button>
      </div>

      {msg && (
        <div style={{ marginBottom: '12px', fontSize: '0.85rem', color: msg.type === 'error' ? 'var(--accent-rose)' : 'var(--accent-emerald)' }}>
          {msg.text}
        </div>
      )}

      {bans.length === 0 ? (
        <p style={{ color: 'var(--text-muted)', fontSize: '0.9rem' }}>Niemand gebannt.</p>
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
          {bans.map((b) => (
            <div
              key={b.steamId}
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: '12px',
                padding: '10px 14px',
                background: 'var(--bg-input)',
                borderRadius: 'var(--radius-md)',
              }}
            >
              <div style={{ flex: 1, minWidth: 0 }}>
                <div style={{ fontWeight: 600 }}>{b.name || b.steamId}</div>
                <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
                  {b.name ? `${b.steamId} · ` : ''}
                  {b.source === 'server' ? 'aus banlist.txt des Servers' : `gebannt ${fmt(b.bannedAt)}`}
                  {b.reason ? ` · Grund: ${b.reason}` : ''}
                </div>
              </div>
              <button className="btn btn-success btn-sm" disabled={busy || !isOnline} onClick={() => unban(b.steamId)}>
                <ShieldCheck size={14} /> Entbannen
              </button>
            </div>
          ))}
        </div>
      )}

      <div style={{ display: 'flex', gap: '10px', marginTop: '16px' }}>
        <input
          className="input-control"
          placeholder="Steam-ID manuell entbannen (z. B. steam_7656119…)"
          value={manualId}
          onChange={(e) => setManualId(e.target.value)}
        />
        <button className="btn btn-secondary" disabled={busy || !isOnline || !manualId.trim()} onClick={() => unban(manualId.trim())}>
          Entbannen
        </button>
      </div>
      {!isOnline && (
        <p style={{ marginTop: '8px', fontSize: '0.8rem', color: 'var(--text-muted)' }}>
          Entbannen geht nur, solange der Server läuft.
        </p>
      )}
    </div>
  );
}
