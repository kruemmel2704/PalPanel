import React, { useEffect, useState } from 'react';
import { Map as MapIcon, Crosshair, Users, Upload, Trash2, Settings2, Save, Globe2 } from 'lucide-react';
import MapView, { playerColor, playerKey } from '../components/MapView';
import EmbedMap from '../components/EmbedMap';
import { mapApi } from '../services/api';

const TRACK_OPTIONS = [10, 30, 60, 180];

export default function MapPage({ players, serverStatus }) {
  const [settings, setSettings] = useState(null);
  const [tracks, setTracks] = useState({});
  const [minutes, setMinutes] = useState(30);
  const [focusKey, setFocusKey] = useState(null);
  const [showSetup, setShowSetup] = useState(false);
  const [form, setForm] = useState(null);
  const [msg, setMsg] = useState(null);
  const [imageVersion, setImageVersion] = useState(Date.now());
  const [mode, setMode] = useState('live'); // live | embed

  const loadSettings = async () => {
    try {
      const s = await mapApi.getConfig();
      setSettings(s);
      setForm(s);
    } catch (err) {
      setMsg({ type: 'error', text: err.message });
    }
  };

  useEffect(() => {
    loadSettings();
  }, []);

  useEffect(() => {
    let stop = false;
    const load = async () => {
      try {
        const t = await mapApi.getTracks(minutes);
        if (!stop) setTracks(t);
      } catch {
        /* Spuren sind optional */
      }
    };
    load();
    const t = setInterval(load, 8000);
    return () => { stop = true; clearInterval(t); };
  }, [minutes]);

  const online = (players || []).filter((p) => p.mapX !== undefined);
  const focus = online.find((p) => playerKey(p) === focusKey);
  const hasImage = Boolean(settings?.imageFile);

  const upload = async (e) => {
    const f = e.target.files?.[0];
    if (!f) return;
    setMsg(null);
    try {
      const s = await mapApi.uploadImage(f);
      setSettings(s);
      setForm(s);
      setImageVersion(Date.now());
      setMsg({ type: 'success', text: 'Kartenbild gespeichert.' });
    } catch (err) {
      setMsg({ type: 'error', text: err.message });
    } finally {
      e.target.value = '';
    }
  };

  const removeImage = async () => {
    if (!window.confirm('Kartenbild entfernen?')) return;
    const s = await mapApi.deleteImage();
    setSettings(s);
    setForm(s);
  };

  const saveBounds = async () => {
    try {
      const s = await mapApi.saveConfig(form);
      setSettings(s);
      setForm(s);
      setMsg({ type: 'success', text: 'Kalibrierung gespeichert.' });
    } catch (err) {
      setMsg({ type: 'error', text: err.message });
    }
  };

  const num = (k) => (
    <label key={k} style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
      {{ left: 'Linker Rand (X)', right: 'Rechter Rand (X)', top: 'Oberer Rand (Y)', bottom: 'Unterer Rand (Y)', offsetX: 'Versatz X (Welt)', offsetY: 'Versatz Y (Welt)', scale: 'Maßstab' }[k]}
      <input type="number" className="input-control" style={{ padding: '6px 10px' }} value={form?.[k] ?? ''} onChange={(e) => setForm((f) => ({ ...f, [k]: Number(e.target.value) }))} />
    </label>
  );

  return (
    <div className="page-wrapper animate-fade-in">
      <div className="glass-panel" style={{ padding: '18px 24px', marginBottom: 20, display: 'flex', flexWrap: 'wrap', gap: 12, alignItems: 'center' }}>
        <MapIcon size={26} color="#22d3ee" />
        <h2 style={{ fontSize: '1.3rem', fontWeight: 800, marginRight: 8 }}>Karte</h2>
        <div style={{ display: 'inline-flex', gap: 4, padding: 3, borderRadius: 10, background: 'var(--bg-input)', marginRight: 8 }}>
          <button className={`btn btn-sm ${mode === 'live' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setMode('live')}>
            <Crosshair size={14} /> Live (Spieler)
          </button>
          <button className={`btn btn-sm ${mode === 'embed' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setMode('embed')} disabled={!settings?.embedUrl}
            title={settings?.embedUrl ? '' : 'Unter „Karte einrichten“ eine Einbettungs-Adresse eintragen'}>
            <Globe2 size={14} /> Online-Karte
          </button>
        </div>
        <>
        <button className={`btn btn-sm ${!focusKey ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setFocusKey(null)}>
          <Users size={14} /> Alle ({online.length})
        </button>
        {online.map((p) => (
          <button key={playerKey(p)} className={`btn btn-sm ${focusKey === playerKey(p) ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setFocusKey(playerKey(p))}>
            <span style={{ width: 10, height: 10, borderRadius: '50%', background: playerColor(playerKey(p)), display: 'inline-block' }} /> {p.name}
          </button>
        ))}
        <span style={{ flex: 1 }} />
        {mode === 'live' && <label style={{ fontSize: '0.85rem', color: 'var(--text-secondary)', display: 'inline-flex', gap: 6, alignItems: 'center' }}>
          Spur
          <select className="input-control" style={{ width: 100, padding: '5px 8px' }} value={minutes} onChange={(e) => setMinutes(Number(e.target.value))}>
            {TRACK_OPTIONS.map((m) => <option key={m} value={m}>{m < 60 ? `${m} min` : `${m / 60} h`}</option>)}
          </select>
        </label>}
        </>
        <button className="btn btn-secondary btn-sm" onClick={() => setShowSetup((s) => !s)}><Settings2 size={14} /> Karte einrichten</button>
      </div>

      {msg && <div style={{ marginBottom: 12, color: msg.type === 'error' ? 'var(--accent-rose)' : 'var(--accent-emerald)' }}>{msg.text}</div>}

      {showSetup && form && (
        <div className="glass-panel" style={{ padding: '18px 24px', marginBottom: 20, display: 'flex', flexDirection: 'column', gap: 14 }}>
          <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap' }}>
            <label className="btn btn-primary btn-sm" style={{ cursor: 'pointer' }}>
              <Upload size={14} /> Kartenbild hochladen
              <input type="file" accept="image/png,image/jpeg,image/webp" onChange={upload} style={{ display: 'none' }} />
            </label>
            {hasImage && <button className="btn btn-danger btn-sm" onClick={removeImage}><Trash2 size={14} /> Bild entfernen</button>}
            <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>
              {hasImage ? `Bild: ${settings.imageWidth || '?'}×${settings.imageHeight || '?'} px` : 'PNG, JPEG oder WebP bis 25 MB – z. B. Screenshot der Weltkarte. Bleibt nur auf diesem Server.'}
            </span>
          </div>
          <p style={{ fontSize: '0.82rem', color: 'var(--text-secondary)' }}>
            Kalibrierung: Trage ein, welche Ingame-Koordinaten am Bildrand liegen. Tipp: Ein Spieler stellt sich an eine markante Stelle,
            vergleicht die Koordinaten im Spiel mit der Anzeige hier und ihr passt die Ränder an, bis der Punkt auf dem Bild stimmt.
          </p>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 10 }}>
            {['left', 'right', 'top', 'bottom'].map(num)}
          </div>
          <details>
            <summary style={{ cursor: 'pointer', fontSize: '0.85rem', color: 'var(--text-secondary)' }}>Erweitert: Umrechnung Welt → Karte</summary>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 10, marginTop: 10 }}>
              {['offsetX', 'offsetY', 'scale'].map(num)}
            </div>
          </details>
          <h4 style={{ fontSize: '0.9rem', fontWeight: 700, marginTop: 6 }}>Online-Karte (Einbettung)</h4>
          <p style={{ fontSize: '0.82rem', color: 'var(--text-secondary)' }}>
            Nur Einbettungs-Adressen verwenden, die die Kartenseite selbst zum Einbinden anbietet (Einbettungscode). Die Karte lädt dann dein Browser direkt von dort.
          </p>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(240px, 1fr))', gap: 10 }}>
            {[['embedUrl', 'Einbettungs-Adresse (iframe src)'], ['embedCredit', 'Quellenangabe'], ['embedCreditUrl', 'Link der Quelle']].map(([k, l]) => (
              <label key={k} style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
                {l}
                <input className="input-control" style={{ padding: '6px 10px' }} value={form?.[k] ?? ''} onChange={(e) => setForm((f) => ({ ...f, [k]: e.target.value }))} />
              </label>
            ))}
          </div>
          <div style={{ display: 'flex', gap: 14, flexWrap: 'wrap', alignItems: 'flex-end' }}>
            <label style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
              Achsen-Zuordnung (Zentrieren)
              <select className="input-control" style={{ padding: '6px 10px', width: 140 }} value={form?.embedCenterMode || 'X,Y'} onChange={(e) => setForm((f) => ({ ...f, embedCenterMode: e.target.value }))}>
                {['X,Y', 'Y,X', '-X,Y', 'X,-Y', 'Y,-X', '-Y,X'].map((m) => <option key={m} value={m}>{m}</option>)}
              </select>
            </label>
            <label style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
              Zoom beim Verfolgen
              <input type="number" step="0.5" className="input-control" style={{ padding: '6px 10px', width: 100 }} value={form?.embedFollowZoom ?? 3} onChange={(e) => setForm((f) => ({ ...f, embedFollowZoom: Number(e.target.value) }))} />
            </label>
            <span style={{ fontSize: '0.78rem', color: 'var(--text-muted)', maxWidth: 420 }}>
              Liegt die Markierung beim Verfolgen nicht auf dem Spieler, eine andere Zuordnung wählen und erneut testen.
            </span>
          </div>
          <div><button className="btn btn-success btn-sm" onClick={saveBounds}><Save size={14} /> Speichern</button></div>
        </div>
      )}

      {mode === 'embed' && settings?.embedUrl ? (
        <div className="glass-panel" style={{ padding: 12 }}>
          <EmbedMap settings={settings} focus={focus} />
          <p style={{ margin: '6px 0 0', fontSize: 13 }}>
            {settings.embedCreditUrl ? <a href={settings.embedCreditUrl} target="_blank" rel="noreferrer">{settings.embedCredit || 'Kartenquelle'}</a> : settings.embedCredit}
            <span style={{ color: 'var(--text-muted)' }}>
              {focus ? ' · Karte folgt dem Spieler (alle 10 s). Nach eigenem Verschieben stimmt die Markierung nicht mehr – Spieler erneut anklicken.' : ' · Spieler oben anklicken, um die Karte auf ihn zu zentrieren.'}
            </span>
          </p>
        </div>
      ) : (
      <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1fr) 300px', gap: 20 }}>
        <div className="glass-panel" style={{ padding: 12 }}>
          <MapView
            settings={settings}
            hasImage={hasImage}
            imageVersion={imageVersion}
            players={online}
            tracks={tracks}
            focusKey={focusKey}
            onSelect={setFocusKey}
            height={680}
          />
        </div>
        <div className="glass-panel" style={{ padding: '16px 18px', display: 'flex', flexDirection: 'column', gap: 10 }}>
          <h3 style={{ fontSize: '1rem', fontWeight: 700 }}>{focus ? focus.name : 'Spieler online'}</h3>
          {!serverStatus?.isOnline && <p style={{ color: 'var(--text-muted)' }}>Server ist offline.</p>}
          {serverStatus?.isOnline && online.length === 0 && <p style={{ color: 'var(--text-muted)' }}>Niemand online.</p>}
          {(focus ? [focus] : online).map((p) => (
            <div key={playerKey(p)} onClick={() => setFocusKey(playerKey(p))}
              style={{ padding: '10px 12px', borderRadius: 'var(--radius-md)', background: 'var(--bg-input)', cursor: 'pointer', borderLeft: `4px solid ${playerColor(playerKey(p))}` }}>
              <div style={{ fontWeight: 700 }}>{p.name}</div>
              <div style={{ fontSize: '0.82rem', color: 'var(--text-secondary)' }}>
                Lv {p.level} · {p.ping} ms
              </div>
              <div style={{ fontSize: '0.82rem', color: 'var(--text-secondary)', display: 'flex', gap: 6, alignItems: 'center' }}>
                <Crosshair size={12} /> {Math.round(p.mapX)}, {Math.round(p.mapY)}
              </div>
              {focus && (
                <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)', marginTop: 6 }}>
                  Spur: {(tracks[playerKey(p)]?.points || []).length} Punkte in {minutes < 60 ? `${minutes} min` : `${minutes / 60} h`}
                </div>
              )}
            </div>
          ))}
          {focus && <button className="btn btn-secondary btn-sm" onClick={() => setFocusKey(null)}><Users size={14} /> Alle zeigen</button>}
        </div>
      </div>
      )}
    </div>
  );
}
