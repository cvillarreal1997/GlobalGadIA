export type MessageRole = 'user' | 'ai';

export interface ChatMessage {
  id: string;
  role: MessageRole;
  content: string;
  timestamp: Date;
  isError?: boolean;
}

export interface ChatRequest {
  mensaje: string;
  sessionId?: string;
}

export interface ChatResponse {
  success: boolean;
  message: string;
  data: string;
  moduloUsado?: string;
}

export interface ModuloInfo {
  nombre: string;
  descripcion: string;
  color: string;
  activo: boolean;
  icon: string;
}
