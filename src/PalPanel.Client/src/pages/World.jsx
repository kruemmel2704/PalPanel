import React, { useEffect, useMemo, useState } from 'react';
import { Globe, RefreshCw, Search, Pencil, Save, X, Lock, Clock } from 'lucide-react';
import { worldApi } from '../services/api';
import { WORLD_GROUPS, worldLabel, worldValue } from '../services/worldSettings';

const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);

// Vergleicht ini-Wert mit dem Wert des laufenden Servers (Schlüssel ohne Groß/Klein)
const liveValue = (live, key) => {
  if (!live) return undefined;
  const k = Object.keys(live).find((x) => x.toLowerCase() === key.toLowerCase());
  return k === undefined ? undefined : live[k];
};

function Editor({ opt, value, onChange }) {
  if (opt.locked) return <span style={{ color: 'var(--text-muted)', display: 'inline-flex', gap: 6, alignItems: 'center' }}><Lock size={13} />{opt.secret ? (opt.isSet ? 'gesetzt' : 'leer') : worldValue(opt.value)}</span>;
  switch (opt.type) {
    case 'bool':
      return <input type="checkbox" checked={!!value} onChange={(e) => onChange(e.target.checked)} style={{ width: 18, height: 18, accentColor: '#06b6d4' }} />;
    case 'int':
    case 'float':
      return (
        <input type="number" className="input-control" style={{ width: 130, padding: '6px 10px' }} step={opt.type === 'int' ? 1 : 0.1}
          value={value} onChange={(e) => onChange(e.target.value === '' ? '' : Number(e.target.value))} />
      );
    case 'enum':
      return (
        <select className="input-control" style={{ width: 180, padding: '6px 10px' }} value={value} onChange={(e) => onChange(e.target.value)}>
          {(opt.options || [value]).map((o) => <option key={o} value={o}>{o}</option>)}
        </select>
      );
    case 'list':
      return (
        <span style={{ display: 'inline-flex', gap: 10, flexWrap: 'wrap', justifyContent: 'flex-end' }}>
          {(opt.options || []).map((o) => (
            <label key={o} style={{ display: 'inline-flex', gap: 4, alignItems: 'center' }}>
              <input type="checkbox" checked={(value || []).includes(o)}
                onChange={(e) => onChange(e.target.checked ? [...(value || []), o] : (value || []).filter((x) => x !== o))} />
              {o}
            </label>
          ))}
        </span>
      );
    case 'string':
      return (
        <input className="input-control" style={{ width: 240, padding: '6px 10px' }} maxLength={200}
          type={opt.secret ? 'password' : 'text'}
          placeholder={opt.secret ? (opt.isSet ? 'gesetzt – leer lassen = unverändert' : 'kein Passwort') : ''}
          value={value ?? ''} onChange={(e) => onChange(e.target.value.replace(/["\n\r]/g, ''))} />
      );
    default:
      return <span>{worldValue(opt.value)}</span>;
  }
}

export default function World({ serverStatus }) {
  const [options, setOptions] = useState(null);
  const [live, setLive] = useState(null);
  const [error, setError] = useState(null);
  const [query, setQuery] = useState('');
  const [edit, setEdit] = useState(false);
  const [draft, setDraft] = useState({});
  const [announce, setAnnounce] = useState(10);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);

  const load = async () => {
    setError(null);
    try {
      setOptions(await worldApi.getConfig());
    } catch (err) {
      setError(err.message);
    }
    try {
      setLive(await worldApi.getSettings());
    } catch {
      setLive(null);
    }
  };

  useEffect(() => {
    load();
  }, []);

  const byKey = useMemo(() => Object.fromEntries((options || []).map((o) => [o.key, o])), [options]);
  const changes = useMemo(() => {
    const c = {};
    Object.entries(draft).forEach(([k, v]) => {
      const o = byKey[k];
      if (!o) return;
      if (o.secret) { if (v !== '' && v !== undefined) c[k] = v; return; }
      if (v === '' && (o.type === 'int' || o.type === 'float')) return;
      if (!same(v, o.value)) c[k] = v;
    });
    return c;
  }, [draft, byKey]);

  const groups = useMemo(() => {
    if (!options) return [];
    const q = query.trim().toLowerCase();
    const keys = options.map((o) => o.key);
    const used = new Set();
    const match = (k) => !q || k.toLowerCase().includes(q) || worldLabel(k).toLowerCase().includes(q) || worldValue(byKey[k]?.value).toLowerCase().includes(q);
    return WORLD_GROUPS.map((g) => {
      const ks = keys.filter((k) => g.test(k) && !used.has(k));
      ks.forEach((k) => used.add(k));
      return { title: g.title, keys: ks.filter(match) };
    }).filter((g) => g.keys.length);
  }, [options, query, byKey]);

  const online = serverStatus?.isOnline;
  const nChanges = Object.keys(changes).length;

  const apply = async () => {
    const list = Object.keys(changes).map((k) => `• ${worldLabel(k)}`).join('\n');
    const txt = online
      ? `${nChanges} Änderung(en) übernehmen?\n\n${list}\n\nDer Server wird dafür ${announce > 0 ? `nach ${announce} s Ankündigung ` : ''}gestoppt und wieder gestartet.`
      : `${nChanges} Änderung(en) speichern?\n\n${list}\n\nWirksam beim nächsten Start.`;
    if (!window.confirm(txt)) return;
    setBusy(true);
    setResult(null);
    try {
      const res = await worldApi.saveConfig(changes, announce);
      setResult({ type: 'success', text: res.message });
      setDraft({});
      setEdit(false);
      await load();
      setTimeout(load, 30000);
    } catch (err) {
      setResult({ type: 'error', text: err.message });
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="page-wrapper animate-fade-in">
      <div className="glass-panel" style={{ padding: '24px 32px', marginBottom: '24px', display: 'flex', flexWrap: 'wrap', gap: '16px', alignItems: 'center' }}>
        <Globe size={28} color="#22d3ee" />
        <div style={{ flex: 1, minWidth: '220px' }}>
          <h2 style={{ fontSize: '1.4rem', fontWeight: 800 }}>Welt-Einstellungen</h2>
          <p style={{ color: 'var(--text-secondary)', fontSize: '0.85rem' }}>
            Aus PalWorldSettings.ini. Änderungen werden bei laufendem Server per Neustart übernommen (vorher wird die ini gesichert).
            {serverStatus?.worldGuid ? ` Welt-ID: ${serverStatus.worldGuid}` : ''}
          </p>
        </div>
        <div style={{ position: 'relative', minWidth: '220px' }}>
          <Search size={16} style={{ position: 'absolute', left: 12, top: 12, color: 'var(--text-muted)' }} />
          <input className="input-control" style={{ paddingLeft: '36px' }} placeholder="Suchen …" value={query} onChange={(e) => setQuery(e.target.value)} />
        </div>
        <button className="btn btn-secondary btn-icon" onClick={load} title="Neu laden"><RefreshCw size={16} /></button>
        {!edit ? (
          <button className="btn btn-primary" onClick={() => { setDraft({}); setEdit(true); }} disabled={!options}>
            <Pencil size={16} /> Bearbeiten
          </button>
        ) : (
          <button className="btn btn-secondary" onClick={() => { setDraft({}); setEdit(false); }}><X size={16} /> Abbrechen</button>
        )}
      </div>

      {(error || result) && (
        <div className="glass-panel" style={{ padding: '14px 24px', marginBottom: '24px', color: (error || result.type === 'error') ? 'var(--accent-rose)' : 'var(--accent-emerald)' }}>
          {error || result.text}
        </div>
      )}

      {edit && (
        <div className="glass-panel" style={{ position: 'sticky', top: 8, zIndex: 5, padding: '14px 24px', marginBottom: '20px', display: 'flex', gap: 14, alignItems: 'center', flexWrap: 'wrap' }}>
          <strong>{nChanges} Änderung(en)</strong>
          {online && (
            <label style={{ display: 'inline-flex', gap: 8, alignItems: 'center', fontSize: '0.85rem', color: 'var(--text-secondary)' }}>
              Spieler vorher informieren:
              <select className="input-control" style={{ width: 120, padding: '6px 10px' }} value={announce} onChange={(e) => setAnnounce(Number(e.target.value))}>
                <option value={0}>sofort</option>
                <option value={10}>10 s</option>
                <option value={60}>1 min</option>
                <option value={300}>5 min</option>
              </select>
            </label>
          )}
          <span style={{ flex: 1 }} />
          <button className="btn btn-success" disabled={!nChanges || busy} onClick={apply}>
            <Save size={16} /> {busy ? 'Übernehme …' : online ? 'Übernehmen & neu starten' : 'Speichern'}
          </button>
        </div>
      )}

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(380px, 1fr))', gap: '20px' }}>
        {groups.map((g) => (
          <div key={g.title} className="glass-panel" style={{ padding: '20px 24px' }}>
            <h3 style={{ fontSize: '1rem', fontWeight: 700, marginBottom: '12px', color: 'var(--accent-cyan-light)' }}>{g.title}</h3>
            {g.keys.map((k) => {
              const o = byKey[k];
              const lv = liveValue(live, k);
              const pending = online && !o.secret && lv !== undefined && !same(lv, o.value) && !(typeof lv === 'number' && Math.abs(lv - o.value) < 1e-6);
              const changed = k in changes;
              return (
                <div key={k} title={k}
                  style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '12px', padding: '7px 0', borderBottom: '1px solid var(--border-subtle)', fontSize: '0.88rem', background: changed ? 'rgba(6,182,212,0.08)' : undefined }}>
                  <span style={{ color: 'var(--text-secondary)' }}>
                    {worldLabel(k)}
                    {pending && <span title={`Laufender Server: ${worldValue(lv)}`} style={{ marginLeft: 8, color: 'var(--accent-amber)', display: 'inline-flex', alignItems: 'center', gap: 3, fontSize: '0.75rem' }}><Clock size={12} />nach Neustart</span>}
                  </span>
                  {edit ? (
                    <Editor opt={o} value={k in draft ? draft[k] : (o.secret ? '' : o.value)} onChange={(v) => setDraft((d) => ({ ...d, [k]: v }))} />
                  ) : (
                    <span style={{ fontWeight: 600, textAlign: 'right', wordBreak: 'break-word', display: 'inline-flex', gap: 6, alignItems: 'center' }}>
                      {o.locked && <Lock size={12} color="var(--text-muted)" />}
                      {o.secret ? (o.isSet ? 'gesetzt' : 'leer') : worldValue(o.value)}
                    </span>
                  )}
                </div>
              );
            })}
          </div>
        ))}
      </div>
    </div>
  );
}
