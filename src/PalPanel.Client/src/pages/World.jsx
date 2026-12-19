import React, { useEffect, useMemo, useState } from 'react';
import { Globe, RefreshCw, Search } from 'lucide-react';
import { worldApi } from '../services/api';
import { WORLD_GROUPS, worldLabel, worldValue } from '../services/worldSettings';

export default function World({ serverStatus }) {
  const [settings, setSettings] = useState(null);
  const [error, setError] = useState(null);
  const [query, setQuery] = useState('');

  const load = async () => {
    setError(null);
    try {
      setSettings(await worldApi.getSettings());
    } catch (err) {
      setError(err.message);
    }
  };

  useEffect(() => {
    load();
  }, []);

  const groups = useMemo(() => {
    if (!settings) return [];
    const q = query.trim().toLowerCase();
    const used = new Set();
    const match = (k) => !q || k.toLowerCase().includes(q) || worldLabel(k).toLowerCase().includes(q) || String(settings[k]).toLowerCase().includes(q);
    const out = WORLD_GROUPS.map((g) => {
      const keys = Object.keys(settings).filter((k) => g.test(k) && !used.has(k));
      keys.forEach((k) => used.add(k));
      return { title: g.title, keys: keys.filter(match) };
    });
    const rest = Object.keys(settings).filter((k) => !used.has(k) && match(k));
    if (rest.length) out.push({ title: 'Sonstiges', keys: rest });
    return out.filter((g) => g.keys.length);
  }, [settings, query]);

  return (
    <div className="page-wrapper animate-fade-in">
      <div className="glass-panel" style={{ padding: '24px 32px', marginBottom: '24px', display: 'flex', flexWrap: 'wrap', gap: '16px', alignItems: 'center' }}>
        <Globe size={28} color="#22d3ee" />
        <div style={{ flex: 1, minWidth: '220px' }}>
          <h2 style={{ fontSize: '1.4rem', fontWeight: 800 }}>Welt-Einstellungen</h2>
          <p style={{ color: 'var(--text-secondary)', fontSize: '0.85rem' }}>
            Live vom Server (Palworld-API, nur lesen). Ändern in PalWorldSettings.ini, wirksam nach Neustart.
            {serverStatus?.worldGuid ? ` Welt-ID: ${serverStatus.worldGuid}` : ''}
          </p>
        </div>
        <div style={{ position: 'relative', minWidth: '240px' }}>
          <Search size={16} style={{ position: 'absolute', left: 12, top: 12, color: 'var(--text-muted)' }} />
          <input className="input-control" style={{ paddingLeft: '36px' }} placeholder="Suchen …" value={query} onChange={(e) => setQuery(e.target.value)} />
        </div>
        <button className="btn btn-secondary btn-icon" onClick={load} title="Neu laden">
          <RefreshCw size={16} />
        </button>
      </div>

      {error && (
        <div className="glass-panel" style={{ padding: '16px 24px', color: 'var(--accent-rose)', marginBottom: '24px' }}>
          {error}
        </div>
      )}

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(360px, 1fr))', gap: '20px' }}>
        {groups.map((g) => (
          <div key={g.title} className="glass-panel" style={{ padding: '20px 24px' }}>
            <h3 style={{ fontSize: '1rem', fontWeight: 700, marginBottom: '12px', color: 'var(--accent-cyan-light)' }}>{g.title}</h3>
            {g.keys.map((k) => (
              <div
                key={k}
                title={k}
                style={{ display: 'flex', justifyContent: 'space-between', gap: '12px', padding: '7px 0', borderBottom: '1px solid var(--border-subtle)', fontSize: '0.88rem' }}
              >
                <span style={{ color: 'var(--text-secondary)' }}>{worldLabel(k)}</span>
                <span style={{ fontWeight: 600, textAlign: 'right', wordBreak: 'break-word' }}>{worldValue(settings[k])}</span>
              </div>
            ))}
          </div>
        ))}
      </div>
    </div>
  );
}
