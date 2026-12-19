import React, { useEffect, useRef, useState } from 'react';
import { Download, Loader2 } from 'lucide-react';
import { serverApi } from '../services/api';

const fmt = (d) => (d ? new Date(d).toLocaleString('de-DE') : '–');

export default function UpdateCard() {
  const [state, setState] = useState(null);
  const [error, setError] = useState(null);
  const logRef = useRef(null);

  const load = async () => {
    try {
      setState(await serverApi.getUpdateState());
    } catch (err) {
      setError(err.message);
    }
  };

  useEffect(() => {
    load();
  }, []);

  useEffect(() => {
    if (!state?.running) return undefined;
    const t = setInterval(load, 2500);
    return () => clearInterval(t);
  }, [state?.running]);

  useEffect(() => {
    if (logRef.current) logRef.current.scrollTop = logRef.current.scrollHeight;
  }, [state?.log?.length]);

  const start = async () => {
    if (!window.confirm('Server jetzt aktualisieren?\n\nLäuft er, werden die Spieler 60 s vorher informiert, die Welt gespeichert und der Server danach neu gestartet. Vorher wird automatisch eine Sicherung erstellt.')) return;
    setError(null);
    try {
      await serverApi.startUpdate();
      await load();
    } catch (err) {
      setError(err.message);
    }
  };

  const running = state?.running;
  const showLog = running || (state?.log?.length ?? 0) > 0;

  return (
    <div
      style={{
        background: 'var(--bg-card)',
        border: '1px solid var(--border-card)',
        borderRadius: 'var(--radius-lg)',
        padding: '20px 24px',
        marginBottom: '28px',
      }}
    >
      <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', justifyContent: 'space-between', gap: '12px' }}>
        <div>
          <div style={{ fontWeight: 700, fontSize: '1.05rem' }}>Server-Update (steamcmd)</div>
          <div style={{ color: 'var(--text-secondary)', fontSize: '0.85rem', marginTop: '4px' }}>
            Installierter Build: <strong style={{ color: '#38bdf8' }}>{state?.installedBuildId || 'unbekannt'}</strong>
            {' • '}zuletzt aktualisiert: {fmt(state?.installedAt)}
          </div>
          {state?.lastMessage && !running && (
            <div style={{ marginTop: '4px', fontSize: '0.85rem', color: state.lastSuccess ? 'var(--accent-emerald)' : 'var(--accent-rose)' }}>
              {state.lastMessage}
            </div>
          )}
          {error && <div style={{ marginTop: '4px', fontSize: '0.85rem', color: 'var(--accent-rose)' }}>{error}</div>}
        </div>
        <button className="btn btn-primary" onClick={start} disabled={running} style={{ padding: '10px 18px' }}>
          {running ? <Loader2 size={16} className="animate-spin" /> : <Download size={16} />}
          {running ? state.phase : 'Auf Updates prüfen & installieren'}
        </button>
      </div>
      {showLog && (
        <pre
          ref={logRef}
          style={{
            marginTop: '14px',
            maxHeight: '220px',
            overflow: 'auto',
            background: 'var(--bg-input)',
            borderRadius: 'var(--radius-md)',
            padding: '12px',
            fontFamily: "'JetBrains Mono', monospace",
            fontSize: '0.75rem',
            color: 'var(--text-secondary)',
            whiteSpace: 'pre-wrap',
          }}
        >
          {state.log.join('\n')}
        </pre>
      )}
    </div>
  );
}
