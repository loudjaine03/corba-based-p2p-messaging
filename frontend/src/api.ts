// Client for the local peer service's WebSocket API.
// The browser never talks to other peers directly: it only talks to its OWN
// peer service on 127.0.0.1, which does the CORBA P2P communication.

export type Presence = "ONLINE" | "AWAY" | "OFFLINE";
export type MessageStatus = "PENDING" | "DELIVERED" | "RECEIVED" | "FAILED";

export interface Peer {
  peerId: string;
  username: string;
  fingerprint: string;
  status: Presence;
  lastSeen: number;
  contact: boolean;
  reachable: boolean;
}

export interface Message {
  messageId: string;
  peerId: string;
  senderId: string;
  direction: "IN" | "OUT";
  timestamp: number;
  status: MessageStatus;
  text: string;
}

export interface Self {
  peerId: string;
  username: string;
  fingerprint: string;
  ior: string;
  host: string;
  discovery: boolean;
}

export interface NodeStatus {
  registered: boolean;
  unlocked: boolean;
  instance: string;
  username?: string;
}

// Events pushed by the server (not answers to a request)
export type ServerEvent =
  | { type: "hello"; status: NodeStatus }
  | { type: "peerUpdate"; peer: Peer }
  | { type: "message"; message: Message }
  | { type: "status"; messageId: string; peerId: string; status: MessageStatus; reason?: string };

type Pending = { resolve: (v: any) => void; reject: (e: Error) => void; timer: number };

export class PeerClient {
  private ws?: WebSocket;
  private nextId = 1;
  private pending = new Map<number, Pending>();
  private listeners = new Set<(e: ServerEvent) => void>();
  private connListeners = new Set<(connected: boolean) => void>();
  private closedByUser = false;

  constructor(private url: string) {}

  connect() {
    this.closedByUser = false;
    const ws = new WebSocket(this.url);
    this.ws = ws;
    ws.onopen = () => this.connListeners.forEach((l) => l(true));
    ws.onclose = () => {
      this.connListeners.forEach((l) => l(false));
      this.pending.forEach((p) => {
        clearTimeout(p.timer);
        p.reject(new Error("Connection to peer service lost"));
      });
      this.pending.clear();
      if (!this.closedByUser) setTimeout(() => this.connect(), 2000); // auto-reconnect
    };
    ws.onmessage = (ev) => {
      let data: any;
      try {
        data = JSON.parse(ev.data);
      } catch {
        return;
      }
      if (data.id !== undefined && this.pending.has(data.id)) {
        const p = this.pending.get(data.id)!;
        this.pending.delete(data.id);
        clearTimeout(p.timer);
        if (data.type === "error") p.reject(new Error(data.message));
        else p.resolve(data);
        return;
      }
      if (data.type === "error") return;
      this.listeners.forEach((l) => l(data as ServerEvent));
    };
  }

  close() {
    this.closedByUser = true;
    this.ws?.close();
  }

  onEvent(l: (e: ServerEvent) => void) {
    this.listeners.add(l);
    return () => {
      this.listeners.delete(l);
    };
  }

  onConnection(l: (connected: boolean) => void) {
    this.connListeners.add(l);
    return () => {
      this.connListeners.delete(l);
    };
  }

  request<T = any>(type: string, body: Record<string, unknown> = {}, timeoutMs = 15000): Promise<T> {
    return new Promise((resolve, reject) => {
      if (!this.ws || this.ws.readyState !== WebSocket.OPEN) {
        reject(new Error("Not connected to the peer service"));
        return;
      }
      const id = this.nextId++;
      const timer = window.setTimeout(() => {
        this.pending.delete(id);
        reject(new Error("The peer service did not answer in time"));
      }, timeoutMs);
      this.pending.set(id, { resolve, reject, timer });
      this.ws.send(JSON.stringify({ ...body, type, id }));
    });
  }

  register(username: string, password: string) {
    return this.request<{ self: Self; peers: Peer[] }>("register", { username, password }, 60000);
  }
  login(username: string, password: string) {
    return this.request<{ self: Self; peers: Peer[] }>("login", { username, password }, 60000);
  }
  peers() {
    return this.request<{ peers: Peer[] }>("peers");
  }
  history(peerId: string, limit = 200) {
    return this.request<{ messages: Message[] }>("history", { peerId, limit });
  }
  send(peerId: string, text: string) {
    return this.request<{ message: Message }>("send", { peerId, text });
  }
  connectIor(ior: string) {
    return this.request<{ peer: Peer }>("connectIor", { ior }, 20000);
  }
  logout() {
    return this.request("logout");
  }
}

/** Finds which WebSocket port belongs to this UI. */
export async function resolveWsUrl(): Promise<string> {
  const q = new URLSearchParams(window.location.search).get("ws");
  if (q && /^\d{2,5}$/.test(q)) return `ws://127.0.0.1:${q}`;
  try {
    // When the UI is served by the peer service itself, it tells us its port.
    const r = await fetch("/config.json");
    if (r.ok) {
      const cfg = await r.json();
      if (typeof cfg.wsPort === "number") return `ws://127.0.0.1:${cfg.wsPort}`;
    }
  } catch {
    /* dev server: fall through */
  }
  return "ws://127.0.0.1:7001";
}
