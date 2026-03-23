import React, { useState, useRef, useEffect } from 'react';
import { v4 as uuidv4 } from 'uuid';
import { chatService, ChatMessage } from '../services/chatService';

const MODULOS = [
  { nombre: 'Catastro',     color: '#ff8800', activo: true,  icon: '🏠' },
  { nombre: 'Valoración',   color: '#e67700', activo: false, icon: '💰' },
  { nombre: 'Patentes',     color: '#e67700', activo: false, icon: '📋' },
  { nombre: 'Alcabalas',    color: '#e67700', activo: false, icon: '📊' },
  { nombre: 'Rentas',       color: '#e67700', activo: false, icon: '💵' },
  { nombre: 'Agua Potable', color: '#e67700', activo: false, icon: '💧' },
];

const SUGGESTIONS = [
  { label: '👤 Propietario', text: 'Busca al propietario con cédula 1001234567' },
  { label: '🔍 Predio',      text: 'Busca el predio con clave 0501-001-000-001' },
  { label: '🛣️ Calles',      text: 'Muéstrame todas las calles registradas' },
  { label: '🏘️ Barrios',     text: 'Muéstrame todos los barrios registrados' },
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
        <div>{msg.content}</div>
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
const ChatPanel: React.FC = () => {
  const [messages, setMessages]   = useState<ChatMessage[]>([]);
  const [input, setInput]         = useState('');
  const [loading, setLoading]     = useState(false);
  const [serviceOk, setServiceOk] = useState<boolean | null>(null);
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
    setLoading(true);

    try {
      const response = await chatService.sendMessage(msg, historialActual, sessionId);
      const aiMsg: ChatMessage = {
        id: uuidv4(), role: 'ai',
        content: response.data || response.message,
        timestamp: new Date(),
        isError: !response.success,
      };
      setMessages(prev => [...prev, aiMsg]);
    } catch {
      setMessages(prev => [...prev, {
        id: uuidv4(), role: 'ai',
        content: 'No se pudo conectar con el asistente. Verifica que el servidor esté activo en el puerto 8090.',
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
        display: 'flex', height: '100vh',
        background: '#f9fafb',
        fontFamily: "'Segoe UI', system-ui, sans-serif",
        color: '#1f2937',
      }}>

        {/* ── SIDEBAR ─────────────────────────────────────────── */}
        <div style={{
          width: 255, minWidth: 255,
          background: '#ffffff',
          borderRight: '1px solid #e5e7eb',
          display: 'flex', flexDirection: 'column',
          boxShadow: '2px 0 8px rgba(0,0,0,0.04)',
        }}>
          <div style={{ padding: '16px 16px 12px', borderBottom: '1px solid #f3f4f6' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 14 }}>
              <div style={{
                width: 38, height: 38,
                background: 'linear-gradient(180deg, #ff9d42 0%, #ff8800 100%)',
                borderRadius: 10,
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                fontSize: 18,
                boxShadow: '0 4px 12px rgba(255,136,0,0.3)',
                border: '1px solid #e67700',
              }}>🏛️</div>
              <div>
                <div style={{ fontSize: 15, fontWeight: 700, color: '#1f2937' }}>
                  Global<span style={{ color: '#ff8800' }}>GAD</span>
                </div>
                <div style={{ fontSize: 10, color: '#9ca3af', letterSpacing: '0.5px', textTransform: 'uppercase' }}>
                  Asistente IA
                </div>
              </div>
            </div>

            <button
              className="new-chat-btn"
              onClick={() => setMessages([])}
              style={{
                width: '100%', padding: '7px 12px',
                background: '#ffffff',
                border: '1px solid #e5e7eb',
                borderRadius: 8, color: '#6b7280',
                fontFamily: 'inherit', fontSize: 13,
                cursor: 'pointer',
                display: 'flex', alignItems: 'center', gap: 8,
                transition: 'all 0.2s',
              }}
            >
              ✏️ Nueva conversación
            </button>
          </div>

          <div style={{ padding: '10px 12px 4px', fontSize: 10, fontWeight: 600, textTransform: 'uppercase', letterSpacing: 1, color: '#9ca3af' }}>
            Módulos
          </div>
          <div className="chat-scrollbar" style={{ flex: 1, overflowY: 'auto', padding: '4px 8px' }}>
            {MODULOS.map(m => (
              <div key={m.nombre} style={{
                display: 'flex', alignItems: 'center', gap: 10,
                padding: '8px 10px', borderRadius: 8, marginBottom: 2,
                background: m.activo ? '#fff7ed' : 'transparent',
                border: m.activo ? '1px solid rgba(255,136,0,0.25)' : '1px solid transparent',
                cursor: m.activo ? 'default' : 'not-allowed',
              }}>
                <span style={{ fontSize: 14 }}>{m.icon}</span>
                <span style={{
                  fontSize: 13,
                  color: m.activo ? '#ff8800' : '#9ca3af',
                  fontWeight: m.activo ? 600 : 400,
                  flex: 1,
                }}>{m.nombre}</span>
                <span style={{
                  fontSize: 10, padding: '2px 7px', borderRadius: 20, fontWeight: 600,
                  background: m.activo ? 'rgba(255,136,0,0.1)' : 'rgba(156,163,175,0.1)',
                  color: m.activo ? '#e67700' : '#9ca3af',
                  border: m.activo ? '1px solid rgba(255,136,0,0.2)' : '1px solid transparent',
                }}>
                  {m.activo ? 'Activo' : 'Pronto'}
                </span>
              </div>
            ))}
          </div>

          <div style={{
            padding: '12px 14px',
            borderTop: '1px solid #f3f4f6',
            display: 'flex', alignItems: 'center', gap: 8,
          }}>
            <div style={{
              width: 7, height: 7, borderRadius: '50%',
              background: serviceOk === false ? '#ef4444' : '#22c55e',
              animation: serviceOk !== false ? 'pulse 2s infinite' : 'none',
            }} />
            <span style={{ fontSize: 11, color: '#9ca3af' }}>
              {serviceOk === null ? 'Conectando...' : serviceOk ? 'Claude Haiku · activo' : 'Servicio desconectado'}
            </span>
          </div>
        </div>

        {/* ── MAIN ────────────────────────────────────────────── */}
        <div style={{ flex: 1, display: 'flex', flexDirection: 'column', overflow: 'hidden' }}>

          <div style={{
            display: 'flex', alignItems: 'center', justifyContent: 'space-between',
            padding: '12px 24px',
            borderBottom: '1px solid #e5e7eb',
            background: '#ffffff',
            boxShadow: '0 1px 4px rgba(0,0,0,0.04)',
          }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 13, color: '#6b7280' }}>
              <span style={{ color: '#ff8800' }}>🏠</span>
              <span>Catastro</span>
              <span style={{ color: '#d1d5db' }}>›</span>
              <span style={{ color: '#1f2937', fontWeight: 500 }}>Asistente IA</span>
            </div>
            <div style={{
              display: 'flex', alignItems: 'center', gap: 7,
              padding: '5px 12px',
              background: '#fff7ed',
              border: '1px solid rgba(255,136,0,0.25)',
              borderRadius: 20,
              fontSize: 12, color: '#e67700', fontWeight: 500,
            }}>
              <div style={{ width: 6, height: 6, borderRadius: '50%', background: '#ff8800' }} />
              Claude Haiku · API
            </div>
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
                  Bienvenido a <span style={{ color: '#ff8800' }}>GlobalGAD</span>
                </h1>
                <p style={{ fontSize: 13.5, color: '#6b7280', lineHeight: 1.7, marginBottom: 28 }}>
                  Tu asistente inteligente para el Sistema Integral Municipal.<br />
                  Puedo buscar predios, propietarios, calles y más.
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
          <div style={{ padding: '14px 24px 18px', borderTop: '1px solid #e5e7eb', background: '#ffffff' }}>
            <div style={{
              display: 'flex', alignItems: 'flex-end', gap: 10,
              background: '#fafafa', border: '2px solid #e5e7eb',
              borderRadius: 14, padding: '10px 12px',
              maxWidth: 780, margin: '0 auto', transition: 'border-color 0.2s',
            }}
              onFocusCapture={e => (e.currentTarget as HTMLElement).style.borderColor = '#ff8800'}
              onBlurCapture={e => (e.currentTarget as HTMLElement).style.borderColor = '#e5e7eb'}
            >
              <textarea
                ref={taRef} value={input}
                onChange={e => { setInput(e.target.value); autoResize(e.target); }}
                onKeyDown={handleKey}
                placeholder="Escribe aquí... ej: busca al propietario con cédula 1001234567"
                rows={1}
                style={{
                  flex: 1, background: 'transparent', border: 'none', outline: 'none',
                  color: '#1f2937', fontFamily: 'inherit', fontSize: 14,
                  resize: 'none', maxHeight: 120, minHeight: 22, lineHeight: 1.5,
                }}
              />
              <button className="send-btn" onClick={() => send()} disabled={loading || !input.trim()} style={{
                width: 36, height: 36,
                background: loading || !input.trim() ? '#f3f4f6' : 'linear-gradient(180deg, #ff9d42 0%, #ff8800 100%)',
                border: loading || !input.trim() ? '1px solid #e5e7eb' : '1px solid #e67700',
                borderRadius: 8, cursor: loading || !input.trim() ? 'not-allowed' : 'pointer',
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                flexShrink: 0, transition: 'all 0.2s',
                boxShadow: loading || !input.trim() ? 'none' : '0 4px 12px rgba(255,136,0,0.3)',
              }}>
                <svg viewBox="0 0 24 24" width={16} height={16} fill={loading || !input.trim() ? '#9ca3af' : 'white'}>
                  <path d="M2.01 21L23 12 2.01 3 2 10l15 2-15 2z" />
                </svg>
              </button>
            </div>
            <div style={{ textAlign: 'center', fontSize: 11, color: '#9ca3af', marginTop: 8 }}>
              GlobalGAD IA · Módulo Catastro activo · Datos en tiempo real
            </div>
          </div>
        </div>
      </div>
    </>
  );
};

export default ChatPanel;