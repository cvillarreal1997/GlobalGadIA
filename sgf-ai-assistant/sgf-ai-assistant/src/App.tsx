import React, { useState, useEffect } from 'react';
import ChatPanel from './components/ChatPanel';
import MapPanel from './components/MapPanel';
import { chatService } from './services/chatService';
import './index.css';

const MODULES = [
  { icon: '🏠', label: 'Catastro',   active: true  },
  { icon: '💰', label: 'Valoración', active: false },
  { icon: '📋', label: 'Patentes',   active: false },
  { icon: '📊', label: 'Alcabalas',  active: false },
  { icon: '💧', label: 'Agua',       active: false },
];

// ── Parsea el texto markdown del predio para mostrarlo en la card ──
function parsePredioInfo(text: string): Record<string, string> {
  const fields: Record<string, string> = {};
  const lines = text.split('\n');
  for (const line of lines) {
    const m = line.match(/\*\*([^*]+):\*\*\s*(.+)/);
    if (m) fields[m[1].trim()] = m[2].trim();
  }
  return fields;
}

// ── Predio info card ──────────────────────────────────────────────
const FIELD_ICONS: Record<string, string> = {
  'Clave Catastral': '🔑',
  'Nombre': '🏡',
  'Dirección': '📍',
  'Propietario': '👤',
  'Cédula/RUC': '🪪',
  'Área Terreno': '📐',
  'Área Construcción': '🏗️',
  'Dominio': '📜',
};

const PredioCard: React.FC<{ info: string; onClose: () => void }> = ({ info, onClose }) => {
  const fields = parsePredioInfo(info);
  const hasFields = Object.keys(fields).length > 0;

  return (
    <div style={{
      position: 'absolute', bottom: 18, left: '50%',
      transform: 'translateX(-50%)',
      zIndex: 600, width: 440,
      background: 'rgba(13,27,46,0.93)',
      backdropFilter: 'blur(14px)',
      borderRadius: 16,
      border: '1px solid rgba(255,136,0,0.3)',
      boxShadow: '0 8px 40px rgba(0,0,0,0.5), 0 0 0 1px rgba(255,136,0,0.1)',
      overflow: 'hidden',
      animation: 'sgSlideUp 0.35s cubic-bezier(0.34,1.56,0.64,1) both',
    }}>
      {/* Header */}
      <div style={{
        display: 'flex', alignItems: 'center', justifyContent: 'space-between',
        padding: '12px 16px',
        background: 'linear-gradient(90deg, rgba(255,136,0,0.15) 0%, transparent 100%)',
        borderBottom: '1px solid rgba(255,136,0,0.15)',
      }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <div style={{
            width: 28, height: 28, borderRadius: 8,
            background: 'linear-gradient(135deg,#ff9d42,#e67700)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            fontSize: 14, boxShadow: '0 0 12px rgba(255,136,0,0.4)',
          }}>🏠</div>
          <div>
            <div style={{ fontSize: 12, fontWeight: 700, color: '#fff' }}>Predio Catastral</div>
            <div style={{ fontSize: 9.5, color: '#64748b', textTransform: 'uppercase', letterSpacing: 1 }}>Sistema SmartGAD · Tena</div>
          </div>
        </div>
        <button onClick={onClose} style={{
          background: 'rgba(255,255,255,0.06)', border: '1px solid rgba(255,255,255,0.1)',
          borderRadius: 6, color: '#64748b', cursor: 'pointer',
          width: 26, height: 26, fontSize: 14, fontFamily: 'inherit',
          display: 'flex', alignItems: 'center', justifyContent: 'center',
        }}>✕</button>
      </div>

      {/* Fields */}
      <div style={{ padding: '12px 16px', display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px 12px' }}>
        {hasFields ? Object.entries(fields).map(([k, v]) => (
          <div key={k} style={{
            background: 'rgba(255,255,255,0.04)',
            borderRadius: 8, padding: '8px 10px',
            border: '1px solid rgba(255,255,255,0.06)',
            gridColumn: ['Clave Catastral', 'Nombre', 'Dirección'].includes(k) ? 'span 2' : 'span 1',
          }}>
            <div style={{ fontSize: 9, color: '#475569', textTransform: 'uppercase', letterSpacing: 1, marginBottom: 3 }}>
              {FIELD_ICONS[k] || '•'} {k}
            </div>
            <div style={{ fontSize: 12.5, color: '#e2e8f0', fontWeight: 600 }}>{v}</div>
          </div>
        )) : (
          <div style={{ gridColumn: 'span 2', color: '#64748b', fontSize: 12, textAlign: 'center', padding: '8px 0' }}>
            {info.includes('no tiene geometría') ? '⚠️ Predio sin geometría en la base de datos' : info}
          </div>
        )}
      </div>

      {/* Footer */}
      <div style={{
        padding: '8px 16px',
        borderTop: '1px solid rgba(255,255,255,0.05)',
        display: 'flex', alignItems: 'center', justifyContent: 'space-between',
      }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
          <div style={{ width: 6, height: 6, borderRadius: '50%', background: '#22c55e', boxShadow: '0 0 6px #22c55e' }} />
          <span style={{ fontSize: 10, color: '#475569' }}>Datos en tiempo real</span>
        </div>
        <span style={{ fontSize: 10, color: '#334155' }}>{new Date().toLocaleString('es-EC', { dateStyle: 'short', timeStyle: 'short' })}</span>
      </div>
    </div>
  );
};

// ── App ────────────────────────────────────────────────────────────
function App() {
  const [selectedGeometry, setSelectedGeometry] = useState<any>(null);
  const [predioInfo, setPredioInfo]             = useState<string | null>(null);
  const [currentClave, setCurrentClave]         = useState<string | undefined>(undefined);
  const [chatVisible, setChatVisible]           = useState(true);
  const [now, setNow]                           = useState(new Date());

  useEffect(() => {
    const t = setInterval(() => setNow(new Date()), 1000);
    return () => clearInterval(t);
  }, []);

  const handlePredioFound = (geo: any, info: string) => {
    setSelectedGeometry(geo);
    if (info) {
      setPredioInfo(info);
      // Extraer clave catastral del texto para usarla en el pin click
      const m = info.match(/Clave Catastral[^*]*\*\*[:\s]*([0-9\-]+)/);
      if (m) setCurrentClave(m[1].trim());
    }
  };

  const handleMarkerClick = async (clave: string) => {
    try {
      const response = await chatService.sendMessage(clave, []);
      if (response.success && response.data) {
        setPredioInfo(response.data);
      }
    } catch (e) {
      console.error('[App] Error al obtener info del predio:', e);
    }
  };

  return (
    <div style={{
      display: 'flex', flexDirection: 'column',
      width: '100vw', height: '100vh', overflow: 'hidden',
      fontFamily: "'Inter', sans-serif",
    }}>

      {/* ══════════════ NAVBAR ══════════════ */}
      <header style={{
        height: 56, flexShrink: 0, zIndex: 1000,
        background: 'linear-gradient(90deg, #0a1628 0%, #0d1b2e 40%, #0a1628 100%)',
        borderBottom: '1px solid rgba(255,136,0,0.18)',
        boxShadow: '0 2px 28px rgba(0,0,0,0.5)',
        display: 'flex', alignItems: 'center', padding: '0 18px', gap: 0,
      }}>

        {/* Brand */}
        <div style={{ display: 'flex', alignItems: 'center', gap: 11, marginRight: 20 }}>
          <div style={{
            width: 38, height: 38, borderRadius: 11, fontSize: 18,
            background: 'linear-gradient(135deg, #ff9d42 0%, #e67700 100%)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            boxShadow: '0 0 22px rgba(255,136,0,0.6)', border: '1px solid rgba(255,255,255,0.1)',
          }}>🏛️</div>
          <div>
            <div style={{ fontSize: 20, fontWeight: 800, color: '#fff', lineHeight: 1, letterSpacing: '-0.5px' }}>
              Smart<span style={{ color: '#ff8800' }}>GAD</span>
            </div>
            <div style={{ fontSize: 8, color: '#475569', letterSpacing: 2.5, textTransform: 'uppercase', marginTop: 2 }}>
              Plataforma Municipal Inteligente
            </div>
          </div>
        </div>

        <div style={{ width: 1, height: 30, background: 'rgba(255,255,255,0.07)', marginRight: 18 }} />

        {/* Módulos */}
        <nav style={{ display: 'flex', gap: 3 }}>
          {MODULES.map(m => (
            <button key={m.label} title={!m.active ? 'Próximamente' : ''} style={{
              padding: '5px 12px', borderRadius: 7, fontSize: 11, fontWeight: 600,
              background: m.active ? 'rgba(255,136,0,0.14)' : 'transparent',
              border: m.active ? '1px solid rgba(255,136,0,0.4)' : '1px solid transparent',
              color: m.active ? '#ffaa44' : '#334155',
              cursor: 'default', fontFamily: 'inherit', whiteSpace: 'nowrap',
            }}>
              {m.icon} {m.label}
            </button>
          ))}
        </nav>

        <div style={{ flex: 1 }} />

        {/* Municipio + reloj + IA */}
        <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>

          <div style={{
            padding: '4px 12px', borderRadius: 20,
            background: 'rgba(255,255,255,0.03)',
            border: '1px solid rgba(255,255,255,0.06)',
            display: 'flex', alignItems: 'center', gap: 6,
          }}>
            <span style={{ fontSize: 11 }}>📍</span>
            <span style={{ fontSize: 11, color: '#64748b', fontWeight: 500 }}>Municipio de Tena</span>
          </div>

          {/* Reloj */}
          <div style={{
            padding: '4px 12px', borderRadius: 20,
            background: 'rgba(255,255,255,0.03)',
            border: '1px solid rgba(255,255,255,0.06)',
            fontVariantNumeric: 'tabular-nums',
          }}>
            <span style={{ fontSize: 12, color: '#94a3b8', fontWeight: 600, letterSpacing: 0.5 }}>
              {now.toLocaleTimeString('es-EC', { hour: '2-digit', minute: '2-digit', second: '2-digit' })}
            </span>
          </div>

          {/* IA activa */}
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <div style={{
              width: 7, height: 7, borderRadius: '50%', background: '#22c55e',
              boxShadow: '0 0 10px #22c55e', animation: 'sgPulse 2s ease-in-out infinite',
            }} />
            <span style={{ fontSize: 11, color: '#475569' }}>IA Activa</span>
          </div>

          <div style={{ width: 1, height: 24, background: 'rgba(255,255,255,0.07)' }} />

          {/* Toggle chat */}
          <button
            onClick={() => setChatVisible(v => !v)}
            style={{
              display: 'flex', alignItems: 'center', gap: 6,
              padding: '6px 14px', borderRadius: 8,
              background: chatVisible ? 'rgba(255,136,0,0.15)' : 'rgba(255,255,255,0.04)',
              border: '1px solid ' + (chatVisible ? 'rgba(255,136,0,0.45)' : 'rgba(255,255,255,0.08)'),
              color: chatVisible ? '#ffaa44' : '#475569',
              cursor: 'pointer', fontFamily: 'inherit', fontSize: 12, fontWeight: 600,
              transition: 'all 0.2s',
            }}
          >
            <span>🤖</span>
            <span>{chatVisible ? 'Ocultar' : 'Asistente'}</span>
          </button>
        </div>
      </header>

      {/* ══════════════ BODY ══════════════ */}
      <div style={{ flex: 1, display: 'flex', overflow: 'hidden', position: 'relative' }}>

        {/* MAPA */}
        <div style={{ flex: 1, position: 'relative', overflow: 'hidden' }}>
          <MapPanel geometry={selectedGeometry} currentClave={currentClave} onMarkerClick={handleMarkerClick} />

          {/* Predio card */}
          {predioInfo && (
            <PredioCard info={predioInfo} onClose={() => setPredioInfo(null)} />
          )}

          {/* Badge inferior-izquierdo */}
          <div style={{
            position: 'absolute', bottom: 18, left: 18, zIndex: 500,
            background: 'rgba(10,22,40,0.88)', backdropFilter: 'blur(12px)',
            borderRadius: 12, padding: '8px 15px',
            border: '1px solid rgba(255,136,0,0.2)',
            boxShadow: '0 4px 20px rgba(0,0,0,0.35)',
          }}>
            <div style={{ fontSize: 9.5, color: '#334155', textTransform: 'uppercase', letterSpacing: 1.5 }}>
              Municipio de Tena · Ecuador
            </div>
            <div style={{ fontSize: 12.5, color: '#ff8800', fontWeight: 700, marginTop: 2 }}>
              🗺️ Smart<span style={{ color: '#fff' }}>GAD</span> Maps
            </div>
          </div>
        </div>

        {/* CHAT SIDEBAR */}
        <div style={{
          width: chatVisible ? 432 : 0,
          flexShrink: 0, overflow: 'hidden',
          transition: 'width 0.32s cubic-bezier(0.4,0,0.2,1)',
          borderLeft: chatVisible ? '1px solid rgba(255,136,0,0.1)' : 'none',
          boxShadow: chatVisible ? '-6px 0 28px rgba(0,0,0,0.12)' : 'none',
          background: '#ffffff',
        }}>
          <div style={{ width: 432, height: '100%' }}>
            <ChatPanel
              onGeometryFound={(geo) => setSelectedGeometry(geo)}
              onPredioFound={handlePredioFound}
            />
          </div>
        </div>
      </div>

      <style>{`
        @keyframes sgPulse {
          0%,100% { opacity:1; box-shadow:0 0 10px #22c55e; }
          50%      { opacity:0.5; box-shadow:0 0 4px #22c55e; }
        }
        @keyframes sgSlideUp {
          from { opacity:0; transform:translateX(-50%) translateY(30px); }
          to   { opacity:1; transform:translateX(-50%) translateY(0); }
        }
      `}</style>
    </div>
  );
}

export default App;
