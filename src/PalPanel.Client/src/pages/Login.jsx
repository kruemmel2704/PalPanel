import React, { useState } from 'react';
import { Lock, LogIn } from 'lucide-react';
import { authApi } from '../services/api';

export default function Login({ configured, onLoggedIn }) {
  const [password, setPassword] = useState('');
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await authApi.login(password);
      setPassword('');
      onLoggedIn();
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div style={{ minHeight: '100vh', display: 'grid', placeItems: 'center', padding: '24px' }}>
      <form
        onSubmit={submit}
        style={{
          width: '100%',
          maxWidth: '380px',
          background: 'var(--bg-card)',
          border: '1px solid var(--border-card)',
          borderRadius: 'var(--radius-lg)',
          boxShadow: 'var(--shadow-card)',
          padding: '32px',
          display: 'flex',
          flexDirection: 'column',
          gap: '18px',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
          <Lock size={22} color="var(--accent-cyan)" />
          <h1 style={{ fontSize: '1.4rem', fontWeight: 700 }}>PalPanel</h1>
        </div>
        {!configured ? (
          <p style={{ color: 'var(--accent-amber)', fontSize: '0.9rem' }}>
            Es ist noch kein Panel-Passwort gesetzt. Auf dem Server setzen mit:
            <br />
            <code>palpanel-passwort</code>
          </p>
        ) : (
          <>
            <label style={{ display: 'flex', flexDirection: 'column', gap: '6px', fontSize: '0.85rem', color: 'var(--text-secondary)' }}>
              Passwort
              <input
                type="password"
                className="input-control"
                autoFocus
                autoComplete="current-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
            </label>
            {error && <div style={{ color: 'var(--accent-rose)', fontSize: '0.85rem' }}>{error}</div>}
            <button type="submit" className="btn btn-primary" disabled={busy || !password}>
              <LogIn size={16} />
              Anmelden
            </button>
          </>
        )}
      </form>
    </div>
  );
}
