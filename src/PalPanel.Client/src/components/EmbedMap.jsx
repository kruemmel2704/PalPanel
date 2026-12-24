import React, { useEffect, useMemo, useRef, useState } from 'react';
import { playerColor, playerKey } from './MapView';

// Spieler-Weltkoordinaten → center-Parameter der eingebetteten Karte (Zuordnung einstellbar)
const MODES = {
  'X,Y': (x, y) => [x, y],
  'Y,X': (x, y) => [y, x],
  '-X,Y': (x, y) => [-x, y],
  'X,-Y': (x, y) => [x, -y],
  'Y,-X': (x, y) => [y, -x],
  '-Y,X': (x, y) => [-y, x],
};

function buildUrl(base, center, zoom) {
  try {
    const u = new URL(base);
    if (center) u.searchParams.set('center', `${center[0].toFixed(2)},${center[1].toFixed(2)}`);
    if (zoom !== undefined && zoom !== null) u.searchParams.set('zoom', String(zoom));
    return u.toString();
  } catch {
    return base;
  }
}

/**
 * Eingebettete Online-Karte. Mit focus wird sie auf den Spieler zentriert und eine Markierung
 * in die Mitte gelegt; bei Bewegung wird nachgeführt (Neuladen der Einbettung, höchstens alle 10 s).
 */
export default function EmbedMap({ settings, focus, height = 720 }) {
  const mode = MODES[settings.embedCenterMode] || MODES['X,Y'];
  const [centerOf, setCenterOf] = useState(null); // Position, auf die gerade zentriert ist
  const lastLoad = useRef(0);

  useEffect(() => {
    if (!focus) { setCenterOf(null); return; }
    const moved = !centerOf || Math.abs(centerOf.mapX - focus.mapX) + Math.abs(centerOf.mapY - focus.mapY) > 3;
    if (moved && Date.now() - lastLoad.current > 10000) {
      lastLoad.current = Date.now();
      setCenterOf({ worldX: focus.worldX, worldY: focus.worldY, mapX: focus.mapX, mapY: focus.mapY, key: playerKey(focus) });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [focus?.mapX, focus?.mapY, focus && playerKey(focus)]);

  const src = useMemo(() => {
    if (!centerOf) return settings.embedUrl;
    return buildUrl(settings.embedUrl, mode(centerOf.worldX, centerOf.worldY), settings.embedFollowZoom);
  }, [centerOf, settings.embedUrl, settings.embedCenterMode, settings.embedFollowZoom]);

  return (
    <div style={{ position: 'relative' }}>
      <iframe
        key={src}
        src={src}
        title="Online-Karte"
        style={{ width: '100%', height, border: 0, borderRadius: 8, display: 'block' }}
        loading="lazy"
        allowFullScreen
        referrerPolicy="strict-origin-when-cross-origin"
        sandbox="allow-scripts allow-same-origin allow-popups"
      />
      {centerOf && focus && (
        <div style={{ position: 'absolute', left: '50%', top: '50%', transform: 'translate(-50%, -50%)', pointerEvents: 'none', textAlign: 'center' }}>
          <div style={{ width: 22, height: 22, borderRadius: '50%', border: `3px solid ${playerColor(playerKey(focus))}`, background: 'rgba(0,0,0,0.25)', boxShadow: '0 0 0 2px #fff, 0 0 12px rgba(0,0,0,0.8)', margin: '0 auto' }} />
          <div style={{ marginTop: 4, padding: '2px 8px', borderRadius: 6, background: 'rgba(0,0,0,0.8)', color: '#fff', fontSize: 12, fontWeight: 700, whiteSpace: 'nowrap' }}>
            {focus.name} · {Math.round(focus.mapX)}, {Math.round(focus.mapY)}
          </div>
        </div>
      )}
    </div>
  );
}
