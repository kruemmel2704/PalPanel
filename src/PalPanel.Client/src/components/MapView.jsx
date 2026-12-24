import React, { useEffect, useRef, useState } from 'react';

const COLORS = ['#22d3ee', '#f59e0b', '#10b981', '#f43f5e', '#a78bfa', '#facc15', '#fb7185', '#34d399', '#60a5fa', '#f97316'];
export const playerColor = (key) => {
  let h = 0;
  for (const c of String(key)) h = (h * 31 + c.charCodeAt(0)) >>> 0;
  return COLORS[h % COLORS.length];
};
export const playerKey = (p) => p.playerId || p.name;

/**
 * Karte mit Spielern und Spuren. Zoom: Mausrad/Knöpfe, Verschieben: Ziehen.
 * focusKey: Spieler, dem die Ansicht folgt (Einzelansicht).
 */
export default function MapView({ settings, hasImage, imageVersion, players, tracks, focusKey, height = 640, onSelect }) {
  const box = useRef(null);
  const [view, setView] = useState({ zoom: 1, x: 0, y: 0 });
  const drag = useRef(null);
  const [size, setSize] = useState({ w: 800, h: 800 });

  const L = settings?.left ?? -1000, R = settings?.right ?? 1000, T = settings?.top ?? 1000, B = settings?.bottom ?? -1000;
  const aspect = hasImage && settings?.imageWidth > 0 ? settings.imageHeight / settings.imageWidth : (T - B) / (R - L);
  const toPct = (x, y) => ({ px: ((x - L) / (R - L)) * 100, py: ((T - y) / (T - B)) * 100 });

  useEffect(() => {
    const el = box.current;
    if (!el) return undefined;
    const ro = new ResizeObserver(() => {
      const w = el.clientWidth;
      setSize({ w, h: w * aspect });
    });
    ro.observe(el);
    return () => ro.disconnect();
  }, [aspect]);

  // Einzelansicht: Spieler mittig halten
  const focus = players.find((p) => playerKey(p) === focusKey);
  useEffect(() => {
    if (!focus || !box.current) return;
    const { px, py } = toPct(focus.mapX, focus.mapY);
    const zoom = Math.max(view.zoom, 3);
    const vw = box.current.clientWidth, vh = Math.min(height, box.current.clientHeight || height);
    setView({ zoom, x: vw / 2 - (px / 100) * size.w * zoom, y: vh / 2 - (py / 100) * size.h * zoom });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [focusKey, focus?.mapX, focus?.mapY, size.w]);

  const zoomAt = (factor, cx, cy) => {
    setView((v) => {
      const z = Math.min(16, Math.max(1, v.zoom * factor));
      const f = z / v.zoom;
      return { zoom: z, x: cx - (cx - v.x) * f, y: cy - (cy - v.y) * f };
    });
  };

  const onWheel = (e) => {
    e.preventDefault();
    const r = box.current.getBoundingClientRect();
    zoomAt(e.deltaY < 0 ? 1.25 : 0.8, e.clientX - r.left, e.clientY - r.top);
  };

  useEffect(() => {
    const el = box.current;
    if (!el) return undefined;
    el.addEventListener('wheel', onWheel, { passive: false });
    return () => el.removeEventListener('wheel', onWheel);
  });

  const onDown = (e) => { drag.current = { sx: e.clientX, sy: e.clientY, x: view.x, y: view.y }; };
  const onMove = (e) => {
    if (!drag.current) return;
    setView((v) => ({ ...v, x: drag.current.x + e.clientX - drag.current.sx, y: drag.current.y + e.clientY - drag.current.sy }));
  };
  const onUp = () => { drag.current = null; };

  const gridLines = [];
  if (!hasImage) {
    const step = 100;
    for (let x = Math.ceil(L / step) * step; x <= R; x += step) gridLines.push({ v: true, at: x });
    for (let y = Math.ceil(B / step) * step; y <= T; y += step) gridLines.push({ v: false, at: y });
  }

  return (
    <div
      ref={box}
      onMouseDown={onDown}
      onMouseMove={onMove}
      onMouseUp={onUp}
      onMouseLeave={onUp}
      style={{ position: 'relative', overflow: 'hidden', height, borderRadius: 'var(--radius-md)', background: '#0b1220', cursor: drag.current ? 'grabbing' : 'grab', userSelect: 'none' }}
    >
      <div style={{ position: 'absolute', left: 0, top: 0, width: size.w, height: size.h, transform: `translate(${view.x}px, ${view.y}px) scale(${view.zoom})`, transformOrigin: '0 0' }}>
        {hasImage ? (
          <img src={`/api/map/image?v=${imageVersion}`} alt="Karte" draggable={false} style={{ width: '100%', height: '100%', display: 'block' }} />
        ) : (
          <svg viewBox="0 0 1000 1000" preserveAspectRatio="none" style={{ width: '100%', height: '100%', display: 'block' }}>
            {gridLines.map((g, i) => {
              const p = g.v ? toPct(g.at, T) : toPct(L, g.at);
              const c = g.at === 0 ? '#334155' : '#1e293b';
              return g.v
                ? <line key={i} x1={p.px * 10} x2={p.px * 10} y1={0} y2={1000} stroke={c} strokeWidth={g.at === 0 ? 2 : 1} vectorEffect="non-scaling-stroke" />
                : <line key={i} y1={p.py * 10} y2={p.py * 10} x1={0} x2={1000} stroke={c} strokeWidth={g.at === 0 ? 2 : 1} vectorEffect="non-scaling-stroke" />;
            })}
          </svg>
        )}

        {/* Spuren */}
        <svg viewBox="0 0 1000 1000" preserveAspectRatio="none" style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', pointerEvents: 'none' }}>
          {Object.entries(tracks || {}).map(([key, t]) => {
            if (focusKey && key !== focusKey) return null;
            const pts = (t.points || []).map(([, x, y]) => { const p = toPct(x, y); return `${p.px * 10},${p.py * 10}`; }).join(' ');
            return pts ? <polyline key={key} points={pts} fill="none" stroke={playerColor(key)} strokeWidth={2.5} strokeOpacity={0.8} strokeLinejoin="round" vectorEffect="non-scaling-stroke" /> : null;
          })}
        </svg>

        {/* Spieler */}
        {players.map((p) => {
          const key = playerKey(p);
          const { px, py } = toPct(p.mapX, p.mapY);
          const dim = focusKey && key !== focusKey;
          return (
            <div
              key={key}
              onMouseDown={(e) => e.stopPropagation()}
              onClick={() => onSelect?.(key)}
              title={`${p.name} · Lv ${p.level} · ${Math.round(p.mapX)}, ${Math.round(p.mapY)}`}
              style={{ position: 'absolute', left: `${px}%`, top: `${py}%`, transform: `translate(-50%, -50%) scale(${1 / view.zoom})`, cursor: 'pointer', opacity: dim ? 0.35 : 1, zIndex: key === focusKey ? 3 : 2 }}
            >
              <div style={{ width: 14, height: 14, borderRadius: '50%', background: playerColor(key), border: '2px solid #fff', boxShadow: '0 0 8px rgba(0,0,0,0.8)', margin: '0 auto' }} />
              <div style={{ marginTop: 3, padding: '1px 6px', borderRadius: 6, background: 'rgba(0,0,0,0.75)', color: '#fff', fontSize: 12, whiteSpace: 'nowrap', fontWeight: 600 }}>{p.name}</div>
            </div>
          );
        })}
      </div>

      <div style={{ position: 'absolute', right: 10, top: 10, display: 'flex', flexDirection: 'column', gap: 6 }} onMouseDown={(e) => e.stopPropagation()}>
        <button className="btn btn-secondary btn-icon" onClick={() => zoomAt(1.4, size.w / 2, height / 2)} title="Hineinzoomen">+</button>
        <button className="btn btn-secondary btn-icon" onClick={() => zoomAt(1 / 1.4, size.w / 2, height / 2)} title="Herauszoomen">−</button>
        <button className="btn btn-secondary btn-icon" onClick={() => setView({ zoom: 1, x: 0, y: 0 })} title="Ganze Karte">⤢</button>
      </div>
      {!hasImage && (
        <div style={{ position: 'absolute', left: 12, bottom: 10, fontSize: 12, color: 'var(--text-muted)' }}>
          Kein Kartenbild – Raster in 100er-Schritten (Kartenkoordinaten)
        </div>
      )}
    </div>
  );
}
