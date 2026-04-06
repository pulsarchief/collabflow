import { Client } from '@stomp/stompjs';

export interface SocketHandlers {
  onConnect: () => void;
  onMessage: (body: string) => void;
  onClose: () => void;
  onError?: (message: string) => void;
}

/**
 * Thin wrapper around a single STOMP-over-WebSocket connection.
 * Reconnects are deliberately manual (see boardSync's access probe):
 * a blind auto-reconnect would happily rejoin after the server
 * force-disconnected us for a membership/suspension change.
 */
export class BoardSocket {
  private client: Client | null = null;

  connect(token: string, destination: string, handlers: SocketHandlers): void {
    this.disconnect();
    const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    const client = new Client({
      brokerURL: `${proto}//${window.location.host}/ws`,
      connectHeaders: { Authorization: `Bearer ${token}` },
      reconnectDelay: 0,
      onConnect: () => {
        client.subscribe(destination, (message) => handlers.onMessage(message.body));
        handlers.onConnect();
      },
      onWebSocketClose: () => handlers.onClose(),
      onStompError: (frame) => handlers.onError?.(frame.headers.message ?? 'STOMP error'),
      onWebSocketError: () => handlers.onError?.('WebSocket error'),
    });
    this.client = client;
    client.activate();
  }

  disconnect(): void {
    if (this.client) {
      void this.client.deactivate();
      this.client = null;
    }
  }
}
