import React, { useState } from 'react';
import { Power, Zap } from 'lucide-react';
import Modal from './Modal';
import { serverApi } from '../services/api';

const PRESETS = [10, 60, 300, 600];

export default function ShutdownModal({ isOpen, onClose, onDone }) {
  const [seconds, setSeconds] = useState(60);
  const [message, setMessage] = useState('');
  const [busy, setBusy] = useState(false);

  const shutdown = async () => {
    setBusy(true);
    try {
      const res = await serverApi.shutdown(seconds, message.trim() || `Server faehrt in ${seconds} Sekunden herunter`);
      onDone({ text: res.message, type: res.success ? 'success' : 'error' });
      if (res.success) onClose();
    } catch (err) {
      onDone({ text: err.message, type: 'error' });
    } finally {
      setBusy(false);
    }
  };

  const forceStop = async () => {
    if (!window.confirm('Server SOFORT beenden – ohne Speichern?\n\nNur für einen hängenden Server gedacht. Fortschritt seit dem letzten Speichern geht verloren.')) return;
    setBusy(true);
    try {
      const res = await serverApi.forceStop();
      onDone({ text: res.message, type: res.success ? 'success' : 'error' });
      if (res.success) onClose();
    } catch (err) {
      onDone({ text: err.message, type: 'error' });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal isOpen={isOpen} onClose={onClose} title="Server herunterfahren">
      <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
        <p style={{ color: 'var(--text-secondary)', fontSize: '0.9rem' }}>
          Die Spieler bekommen die Nachricht, nach Ablauf der Zeit speichert der Server und beendet sich.
          Er bleibt danach aus (kein automatischer Neustart).
        </p>
        <div>
          <label style={{ display: 'block', fontSize: '0.85rem', color: 'var(--text-secondary)', marginBottom: '6px' }}>
            Wartezeit
          </label>
          <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
            {PRESETS.map((p) => (
              <button
                key={p}
                className={`btn btn-sm ${seconds === p ? 'btn-primary' : 'btn-secondary'}`}
                onClick={() => setSeconds(p)}
              >
                {p < 60 ? `${p} s` : `${p / 60} min`}
              </button>
            ))}
            <input
              type="number"
              min={0}
              max={3600}
              className="input-control"
              style={{ width: '110px' }}
              value={seconds}
              onChange={(e) => setSeconds(Math.max(0, Math.min(3600, Number(e.target.value) || 0)))}
            />
            <span style={{ alignSelf: 'center', color: 'var(--text-muted)', fontSize: '0.85rem' }}>Sekunden</span>
          </div>
        </div>
        <div>
          <label style={{ display: 'block', fontSize: '0.85rem', color: 'var(--text-secondary)', marginBottom: '6px' }}>
            Nachricht an die Spieler
          </label>
          <input
            className="input-control"
            placeholder={`Server faehrt in ${seconds} Sekunden herunter`}
            value={message}
            onChange={(e) => setMessage(e.target.value)}
          />
        </div>
        <div style={{ display: 'flex', justifyContent: 'space-between', gap: '10px', flexWrap: 'wrap', marginTop: '6px' }}>
          <button className="btn btn-danger btn-sm" onClick={forceStop} disabled={busy} title="Ohne Speichern beenden">
            <Zap size={14} /> Sofort-Stopp
          </button>
          <div style={{ display: 'flex', gap: '10px' }}>
            <button className="btn btn-secondary" onClick={onClose} disabled={busy}>
              Abbrechen
            </button>
            <button className="btn btn-warning" onClick={shutdown} disabled={busy}>
              <Power size={16} /> Herunterfahren
            </button>
          </div>
        </div>
      </div>
    </Modal>
  );
}
