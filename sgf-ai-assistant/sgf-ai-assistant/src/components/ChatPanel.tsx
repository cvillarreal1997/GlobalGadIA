import React, { useState, useRef, useEffect } from 'react';
import { v4 as uuidv4 } from 'uuid';
import { chatService, ChatMessage } from '../services/chatService';

interface ChatPanelProps {
  onGeometryFound?: (geo: any) => void;
  onPredioFound?:   (geo: any, info: string) => void;
}

const MODULOS = [
  { nombre: 'Catastro',     color: '#ff8800', activo: true,  icon: '🏠' },
  { nombre: 'Valoración',   color: '#e67700', activo: false, icon: '💰' },
  { nombre: 'Patentes',     color: '#e67700', activo: false, icon: '📋' },
  { nombre: 'Alcabalas',    color: '#e67700', activo: false, icon: '📊' },
  { nombre: 'Rentas',       color: '#e67700', activo: false, icon: '💵' },
  { nombre: 'Agua Potable', color: '#e67700', activo: false, icon: '💧' },
];

const SUGGESTIONS = [
  { label: '🏛️ Municipio',   text: 'predios del municipio' },
  { label: '👤 Propietario', text: 'Busca al propietario con cédula 1001234567' },
  { label: '🔍 Predio',      text: 'Busca el predio con clave 0501-001-000-001' },
  { label: '🛣️ Calles',      text: 'Muéstrame todas las calles registradas' },
];

// ── Typing dots ──────────────────────────────────────────────────────
const TypingDots = () => (
  <div style={{ display: 'flex', gap: 4, padding: '8px 2px' }}>
    {[0, 1, 2].map(i => (
      <span key={i} style={{
        width: 7, height: 7, borderRadius: '50%', background: '#ff8800',
        display: 'inline-block', animation: `typing 1.2s infinite ${i * 0.2}s`,
      }} />
    ))}
  </div>
);

// ── Message Bubble ────────────────────────────────────────────────────
const Bubble: React.FC<{ msg: ChatMessage }> = ({ msg }) => {
  const isUser = msg.role === 'user';

  return (
    <div style={{
      display: 'flex',
      justifyContent: isUser ? 'flex-end' : 'flex-start',
      gap: 10,
      padding: '5px 0',
      maxWidth: 780,
      margin: '0 auto',
      width: '100%',
      animation: 'fadeUp 0.3s ease both',
    }}>
      {!isUser && (
        <div style={{
          width: 32, height: 32, minWidth: 32, borderRadius: 8, fontSize: 15,
          background: 'linear-gradient(180deg, #ff9d42 0%, #ff8800 100%)',
          display: 'flex', alignItems: 'center', justifyContent: 'center', marginTop: 2,
          boxShadow: '0 2px 8px rgba(255,136,0,0.3)',
          border: '1px solid #e67700',
        }}>🤖</div>
      )}
      <div style={{
        maxWidth: '82%', padding: '11px 15px', fontSize: 14, lineHeight: 1.7,
        borderRadius: isUser ? '12px 12px 4px 12px' : '12px 12px 12px 4px',
        background: isUser ? 'linear-gradient(135deg, #fff7ed, #ffedd5)' : '#ffffff',
        border: isUser ? '1px solid rgba(255,136,0,0.35)' : '1px solid #e5e7eb',
        color: msg.isError ? '#dc2626' : '#1f2937',
        whiteSpace: 'pre-wrap', wordBreak: 'break-word',
        boxShadow: '0 1px 4px rgba(0,0,0,0.06)',
      }}>
        <div>{msg.content.replace(/\[MAP_DATA:.*?\]/s, '').trim()}</div>
        {msg.tieneDescarga && msg.downloadUrl && (
          <a
            href={msg.downloadUrl}
            download
            style={{
              display: 'inline-flex', alignItems: 'center', gap: 6,
              marginTop: 10, padding: '7px 14px', borderRadius: 8, fontSize: 12, fontWeight: 600,
              background: 'linear-gradient(135deg,#16a34a,#15803d)',
              color: '#fff', textDecoration: 'none',
              boxShadow: '0 2px 8px rgba(22,163,74,0.35)',
              border: '1px solid rgba(255,255,255,0.15)',
            }}
          >
            📥 Exportar Excel{msg.totalRegistros ? ` (${msg.totalRegistros} predios)` : ''}
          </a>
        )}
        <div style={{ fontSize: 10, color: '#9ca3af', marginTop: 5, textAlign: 'right' }}>
          {msg.timestamp.toLocaleTimeString('es-EC', { hour: '2-digit', minute: '2-digit' })}
        </div>
      </div>
      {isUser && (
        <div style={{
          width: 32, height: 32, minWidth: 32, borderRadius: 8, fontSize: 13,
          background: '#fff7ed',
          border: '1px solid rgba(255,136,0,0.3)',
          display: 'flex', alignItems: 'center', justifyContent: 'center', marginTop: 2,
          color: '#ff8800', fontWeight: 700,
        }}>U</div>
      )}
    </div>
  );
};

// ── Main ─────────────────────────────────────────────────────────────
const ChatPanel: React.FC<ChatPanelProps> = ({ onGeometryFound, onPredioFound }) => {
  const [messages, setMessages]   = useState<ChatMessage[]>([]);
  const [input, setInput]         = useState('');
  const [loading, setLoading]     = useState(false);
  const [serviceOk, setServiceOk] = useState<boolean | null>(null);
  const [isMinimized, setIsMinimized] = useState(false);
  const [sessionId]               = useState(() => uuidv4());
  const endRef                    = useRef<HTMLDivElement>(null);
  const taRef                     = useRef<HTMLTextAreaElement>(null);

  useEffect(() => { chatService.healthCheck().then(setServiceOk); }, []);
  useEffect(() => { endRef.current?.scrollIntoView({ behavior: 'smooth' }); }, [messages, loading]);

  const send = async (text?: string) => {
    const msg = (text ?? input).trim();
    if (!msg || loading) return;

    const userMsg: ChatMessage = {
      id: uuidv4(), role: 'user', content: msg, timestamp: new Date(),
    };
    const historialActual = [...messages];

    setMessages(prev => [...prev, userMsg]);
    setInput('');
    if (taRef.current) taRef.current.style.height = 'auto';

    // Permite probar el mapa localmente sin gastar tokens de Claude
    if (msg.toUpperCase() === 'MOCK_TEST') {
      const aiMsg: ChatMessage = {
        id: uuidv4(), role: 'ai',
        content: 'Activando modo de prueba de mapa... Debería aparecer un predio naranja en Tena.',
        timestamp: new Date(),
      };
      setMessages(prev => [...prev, aiMsg]);
      onGeometryFound?.('MOCK_TEST_' + Date.now());
      setLoading(false);
      return;
    }

    setLoading(true);

    try {
      const response = await chatService.sendMessage(msg, historialActual, sessionId);

      // DEBUG: ver qué devuelve el backend
      console.log('[ChatPanel] response completa:', {
        success: response.success,
        geometry: response.geometry != null ? response.geometry.substring(0, 200) : 'NULL/UNDEFINED',
        data: response.data?.substring(0, 100),
      });

      // Extraer y enviar geometría al mapa
      let geoEncontrada = false;
      if (response.success && response.geometry) {
        try {
          const parsed = JSON.parse(response.geometry);

          // Caso 1: GeoJSON directo (tiene "type" con coordinates/features)
          let geo: any = null;
          if (parsed.type && (parsed.coordinates || parsed.features || parsed.geometries)) {
            geo = parsed;
          }
          // Caso 2: PredioRsDTO directo con geometriaGeoJson
          else if (parsed.geometriaGeoJson && parsed.geometriaGeoJson !== 'null') {
            geo = typeof parsed.geometriaGeoJson === 'string'
              ? JSON.parse(parsed.geometriaGeoJson)
              : parsed.geometriaGeoJson;
          }
          // Caso 3: Respuesta con wrapper {success, data: {geometriaGeoJson}}
          else if (parsed.data?.geometriaGeoJson && parsed.data.geometriaGeoJson !== 'null') {
            geo = typeof parsed.data.geometriaGeoJson === 'string'
              ? JSON.parse(parsed.data.geometriaGeoJson)
              : parsed.data.geometriaGeoJson;
          }

          if (geo) {
            console.log('[ChatPanel] Geometría enviada al mapa, tipo:', geo.type);
            onGeometryFound?.(geo);
            onPredioFound?.(geo, response.data || '');
            geoEncontrada = true;
          } else {
            console.warn('[ChatPanel] geometry recibida pero geometriaGeoJson es null — sin polígono en DB');
          }
        } catch (e) {
          console.error('[ChatPanel] Error parseando response.geometry:', e);
        }
      }
      // Fallback legacy [MAP_DATA: ...]
      else if (response.success && response.data) {
        const mapDataMatch = response.data.match(/\[MAP_DATA:\s*(\{.*?\})\s*\]/s);
        if (mapDataMatch) {
          try {
            const geoData = JSON.parse(mapDataMatch[1]);
            onGeometryFound?.(geoData.geometriaGeoJson || geoData);
            geoEncontrada = true;
          } catch (e) {
            console.error('[ChatPanel] Error parseando MAP_DATA:', e);
          }
        }
      }

      const contenido = (response.data || response.message)
        + (geoEncontrada ? '\n\n📍 Predio marcado en el mapa.' : '');

      const aiMsg: ChatMessage = {
        id: uuidv4(), role: 'ai',
        content: contenido,
        timestamp: new Date(),
        isError: !response.success,
        tieneDescarga: response.tieneDescarga ?? false,
        downloadUrl:   response.downloadUrl,
        totalRegistros: response.totalRegistros,
        tipoDescarga:  response.tipoDescarga,
      };
      setMessages(prev => [...prev, aiMsg]);
    } catch {
      setMessages(prev => [...prev, {
        id: uuidv4(), role: 'ai',
        content: 'No se pudo conectar con el asistente. Verifica que el servidor esté activo en el puerto 8092.',
        timestamp: new Date(), isError: true,
      }]);
    } finally {
      setLoading(false);
    }
  };

  const handleKey = (e: React.KeyboardEvent) => {
    if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); send(); }
  };

  const autoResize = (el: HTMLTextAreaElement) => {
    el.style.height = 'auto';
    el.style.height = Math.min(el.scrollHeight, 120) + 'px';
  };

  const chatStarted = messages.length > 0;

  return (
    <>
      <style>{`
        @keyframes typing {
          0%, 60%, 100% { opacity: 0.2; transform: translateY(0); }
          30% { opacity: 1; transform: translateY(-3px); }
        }
        @keyframes fadeUp {
          from { opacity: 0; transform: translateY(8px); }
          to   { opacity: 1; transform: translateY(0); }
        }
        @keyframes pulse {
          0%, 100% { opacity: 1; }
          50% { opacity: 0.4; }
        }
        .chat-scrollbar::-webkit-scrollbar { width: 5px; }
        .chat-scrollbar::-webkit-scrollbar-track { background: #f9fafb; }
        .chat-scrollbar::-webkit-scrollbar-thumb { background: #fed7aa; border-radius: 4px; }
        .chat-scrollbar::-webkit-scrollbar-thumb:hover { background: #fb923c; }
        .suggestion-btn:hover {
          border-color: #ff8800 !important;
          transform: translateY(-2px);
          box-shadow: 0 4px 12px rgba(255,136,0,0.15) !important;
        }
        .new-chat-btn:hover {
          border-color: #ff8800 !important;
          color: #ff8800 !important;
          background: #fff7ed !important;
        }
        .send-btn:hover:not(:disabled) {
          background: linear-gradient(180deg, #ff9d42 0%, #e67700 100%) !important;
          box-shadow: 0 4px 14px rgba(255,136,0,0.4) !important;
          transform: translateY(-1px);
        }
      `}</style>

      <div style={{
        display: 'flex', 
        height: isMinimized ? 'auto' : '100%',
        width: '100%',
        background: '#ffffff',
        fontFamily: "'Inter', sans-serif",
        color: '#1f2937',
        flexDirection: 'column',
        borderRadius: 20,
        boxShadow: '0 12px 40px rgba(0,0,0,0.15)',
        border: '1px solid rgba(255,136,0,0.1)',
        overflow: 'hidden',
        transition: 'all 0.3s cubic-bezier(0.4, 0, 0.2, 1)',
      }}>
        {/* HEADER / DRAG AREA (Internal) */}
        <div style={{ 
          padding: '12px 20px', 
          background: 'linear-gradient(90deg, #fff, #fff7ed)',
          borderBottom: '1px solid #f3f4f6',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          cursor: 'pointer'
        }} onClick={() => setIsMinimized(!isMinimized)}>
           <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
              <div style={{
                width: 32, height: 32,
                background: 'linear-gradient(180deg, #ff9d42 0%, #ff8800 100%)',
                borderRadius: 8,
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                fontSize: 16,
                boxShadow: '0 4px 10px rgba(255,136,0,0.2)',
              }}>🤖</div>
              <div>
                <div style={{ fontSize: 14, fontWeight: 700, color: '#1f2937' }}>
                  Smart<span style={{ color: '#ff8800' }}>GAD</span> <span style={{ color: '#9ca3af', fontWeight: 400 }}>Assistant</span>
                </div>
                <div style={{ fontSize: 9, color: '#9ca3af', textTransform: 'uppercase', letterSpacing: 0.5 }}>
                  Catastro Inteligente · IA
                </div>
              </div>
           </div>
           <button style={{ 
             background: 'transparent', border: 'none', cursor: 'pointer', fontSize: 18, color: '#ff8800' 
           }}>
             {isMinimized ? '＋' : '─'}
           </button>
        </div>

        {!isMinimized && (
          <div style={{ flex: 1, display: 'flex', flexDirection: 'column', overflow: 'hidden' }}>
            {/* ── MODULES CHIPS (Replacing Sidebar) ────────────────── */}
            <div style={{ 
              display: 'flex', gap: 6, padding: '10px 16px', overflowX: 'auto', 
              borderBottom: '1px solid #f3f4f6', background: '#fff'
            }} className="chat-scrollbar">
               {MODULOS.filter(m => m.activo).map(m => (
                 <div key={m.nombre} style={{
                   fontSize: 11, padding: '4px 10px', borderRadius: 16,
                   background: '#fff7ed', border: '1px solid rgba(255,136,0,0.2)',
                   color: '#ff8800', fontWeight: 600, whiteSpace: 'nowrap'
                 }}>{m.icon} {m.nombre}</div>
               ))}
            </div>

          <div className="chat-scrollbar" style={{ flex: 1, overflowY: 'auto', padding: '24px 24px 0' }}>
            {!chatStarted && (
              <div style={{
                textAlign: 'center', padding: '48px 20px 32px',
                maxWidth: 580, margin: '0 auto',
                animation: 'fadeUp 0.5s ease both',
              }}>
                <div style={{
                  width: 68, height: 68,
                  background: 'linear-gradient(180deg, #ff9d42 0%, #ff8800 100%)',
                  borderRadius: 18,
                  display: 'flex', alignItems: 'center', justifyContent: 'center',
                  fontSize: 32, margin: '0 auto 18px',
                  boxShadow: '0 8px 28px rgba(255,136,0,0.3)',
                  border: '1px solid #e67700',
                }}>🤖</div>
                <h1 style={{ fontSize: 24, fontWeight: 700, letterSpacing: '-0.5px', marginBottom: 8, color: '#1f2937' }}>
                  Bienvenido a <span style={{ color: '#ff8800' }}>Smart</span>GAD
                </h1>
                <p style={{ fontSize: 13.5, color: '#6b7280', lineHeight: 1.7, marginBottom: 28 }}>
                  Plataforma inteligente para el Sistema Catastral Municipal.<br />
                  Busca predios, propietarios, calles y ubícalos en el mapa.
                </p>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10, maxWidth: 500, margin: '0 auto' }}>
                  {SUGGESTIONS.map((s, i) => (
                    <button key={i} className="suggestion-btn" onClick={() => send(s.text)} style={{
                      background: '#ffffff', border: '1px solid #e5e7eb', borderRadius: 10,
                      padding: '11px 13px', cursor: 'pointer', textAlign: 'left',
                      fontFamily: 'inherit', transition: 'all 0.2s',
                      boxShadow: '0 1px 4px rgba(0,0,0,0.05)',
                    }}>
                      <div style={{ fontSize: 10, fontWeight: 700, textTransform: 'uppercase', letterSpacing: 0.8, color: '#ff8800', marginBottom: 4 }}>{s.label}</div>
                      <div style={{ fontSize: 12, color: '#6b7280', lineHeight: 1.5 }}>{s.text}</div>
                    </button>
                  ))}
                </div>
              </div>
            )}

            {messages.map(m => <Bubble key={m.id} msg={m} />)}

            {loading && (
              <div style={{ display: 'flex', gap: 10, padding: '5px 0', maxWidth: 780, margin: '0 auto', width: '100%' }}>
                <div style={{
                  width: 32, height: 32, minWidth: 32,
                  background: 'linear-gradient(180deg, #ff9d42 0%, #ff8800 100%)',
                  borderRadius: 8, border: '1px solid #e67700',
                  display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 15,
                  boxShadow: '0 2px 8px rgba(255,136,0,0.25)',
                }}>🤖</div>
                <div style={{ padding: '8px 14px', borderRadius: '12px 12px 12px 4px', background: '#ffffff', border: '1px solid #e5e7eb', boxShadow: '0 1px 4px rgba(0,0,0,0.06)' }}>
                  <TypingDots />
                </div>
              </div>
            )}
            <div ref={endRef} style={{ height: 16 }} />
          </div>

          {/* ── INPUT AREA ─────────────────────────────────────── */}
          <div style={{ padding: '12px 18px 14px', borderTop: '1px solid #f3f4f6', background: '#ffffff' }}>
            <div style={{
              display: 'flex', alignItems: 'flex-end', gap: 8,
              background: '#f9fafb', border: '1px solid #e5e7eb',
              borderRadius: 14, padding: '8px 12px',
              transition: 'border-color 0.2s',
            }}
              onFocusCapture={e => (e.currentTarget as HTMLElement).style.borderColor = '#ff8800'}
              onBlurCapture={e => (e.currentTarget as HTMLElement).style.borderColor = '#e5e7eb'}
            >
              <textarea
                ref={taRef} value={input}
                onChange={e => { setInput(e.target.value); autoResize(e.target); }}
                onKeyDown={handleKey}
                placeholder="Escribe aquí..."
                rows={1}
                style={{
                  flex: 1, background: 'transparent', border: 'none', outline: 'none',
                  color: '#1f2937', fontFamily: 'inherit', fontSize: 13.5,
                  resize: 'none', maxHeight: 100, minHeight: 20, lineHeight: 1.5,
                }}
              />
              <button className="send-btn" onClick={() => send()} disabled={loading || !input.trim()} style={{
                width: 34, height: 34,
                background: loading || !input.trim() ? '#f3f4f6' : 'linear-gradient(180deg, #ff9d42 0%, #ff8800 100%)',
                border: loading || !input.trim() ? '1px solid #e5e7eb' : '1px solid #e67700',
                borderRadius: 8, cursor: loading || !input.trim() ? 'not-allowed' : 'pointer',
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                flexShrink: 0, transition: 'all 0.2s',
                boxShadow: loading || !input.trim() ? 'none' : '0 4px 10px rgba(255,136,0,0.2)',
              }}>
                <svg viewBox="0 0 24 24" width={14} height={14} fill={loading || !input.trim() ? '#9ca3af' : 'white'}>
                  <path d="M2.01 21L23 12 2.01 3 2 10l15 2-15 2z" />
                </svg>
              </button>
            </div>
          </div>

            {/* ── STATUS FOOTER ─────────────────────────────────── */}
            <div style={{
              padding: '6px 16px', borderTop: '1px solid #f3f4f6',
              display: 'flex', alignItems: 'center', gap: 6, background: '#fafafa'
            }}>
               <div style={{
                 width: 6, height: 6, borderRadius: '50%',
                 background: serviceOk === false ? '#ef4444' : '#22c55e',
               }} />
               <span style={{ fontSize: 9, color: '#9ca3af' }}>
                 {serviceOk ? 'Claude Haiku · Activo' : 'Desconectado'}
               </span>
            </div>
          </div>
        )}
      </div>
    </>
  );
};

export default ChatPanel;