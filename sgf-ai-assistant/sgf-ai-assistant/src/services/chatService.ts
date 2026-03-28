import axios from 'axios';

export interface ChatMessage {
  id: string;
  role: 'user' | 'ai';
  content: string;
  timestamp: Date;
  isError?: boolean;
  tieneDescarga?: boolean;
  downloadUrl?: string;
  totalRegistros?: number;
  tipoDescarga?: string;
}

interface MessageDTO {
  role: 'user' | 'assistant';
  content: string;
}

export interface ChatResponse {
  success: boolean;
  message: string;
  data: string;
  geometry?: string;
  tieneDescarga?: boolean;
  downloadUrl?: string;
  totalRegistros?: number;
  tipoDescarga?: string;
}

const aiApi = axios.create({
  baseURL: '/ai',
  headers: { 'Content-Type': 'application/json' },
  timeout: 120000,
});

export const chatService = {
  sendMessage: async (
    mensaje: string,
    historial: ChatMessage[],
    sessionId?: string
  ): Promise<ChatResponse> => {
    const payload = {
      mensaje,
      sessionId,
      historial: historial.map(m => ({
        role: m.role === 'user' ? 'user' : 'assistant',
        content: m.content,
      })),
    };
    const { data } = await aiApi.post<ChatResponse>('/chat', payload);
    return data;
  },

  healthCheck: async (): Promise<boolean> => {
    try {
      await aiApi.get('/health');
      return true;
    } catch {
      return false;
    }
  },
};