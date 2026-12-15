import { useCallback, useEffect, useRef, useState } from "react";
import { Message, NodeStatus, Peer, PeerClient, Self, ServerEvent, resolveWsUrl } from "./api";
import AuthScreen from "./components/AuthScreen";
import Sidebar from "./components/Sidebar";
import ChatPane from "./components/ChatPane";
import ConnectDialog from "./components/ConnectDialog";

export default function App() {
  const [client, setClient] = useState<PeerClient | null>(null);
  const [connected, setConnected] = useState(false);
  const [status, setStatus] = useState<NodeStatus | null>(null);
  const [self, setSelf] = useState<Self | null>(null);
  const [peers, setPeers] = useState<Record<string, Peer>>({});
  const [messages, setMessages] = useState<Record<string, Message[]>>({});
  const [selected, setSelected] = useState<string | null>(null);
  const [unread, setUnread] = useState<Record<string, number>>({});
  const [toast, setToast] = useState<string | null>(null);
  const [showConnect, setShowConnect] = useState(false);
  const selectedRef = useRef<string | null>(null);
  selectedRef.current = selected;

  const notify = useCallback((msg: string) => {
    setToast(msg);
    window.setTimeout(() => setToast((t) => (t === msg ? null : t)), 4000);
  }, []);

  // Connect to the local peer service
  useEffect(() => {
    let c: PeerClient | null = null;
    let cancelled = false;
    resolveWsUrl().then((url) => {
      if (cancelled) return;
      c = new PeerClient(url);
      c.onConnection((ok) => {
        setConnected(ok);
        if (!ok) setSelf(null); // a new connection must authenticate again
      });
      setClient(c);
      c.connect();
    });
    return () => {
      cancelled = true;
      c?.close();
    };
  }, []);

  const addMessage = useCallback((m: Message) => {
    setMessages((all) => {
      const list = all[m.peerId] ?? [];
      if (list.some((x) => x.messageId === m.messageId)) return all;
      const next = [...list, m].sort((a, b) => a.timestamp - b.timestamp);
      return { ...all, [m.peerId]: next };
    });
  }, []);

  // Server-pushed events
  useEffect(() => {
    if (!client) return;
    return client.onEvent((e: ServerEvent) => {
      switch (e.type) {
        case "hello":
          setStatus(e.status);
          break;
        case "peerUpdate":
          setPeers((p) => ({ ...p, [e.peer.peerId]: e.peer }));
          break;
        case "message":
          addMessage(e.message);
          if (e.message.direction === "IN" && selectedRef.current !== e.message.peerId) {
            setUnread((u) => ({ ...u, [e.message.peerId]: (u[e.message.peerId] ?? 0) + 1 }));
          }
          break;
        case "status":
          setMessages((all) => {
            const list = all[e.peerId];
            if (!list) return all;
            return {
              ...all,
              [e.peerId]: list.map((m) => (m.messageId === e.messageId ? { ...m, status: e.status } : m)),
            };
          });
          if (e.status === "FAILED") notify(`Message rejected by peer: ${e.reason ?? "unknown reason"}`);
          break;
      }
    });
  }, [client, addMessage, notify]);

  const onAuthenticated = (s: Self, list: Peer[]) => {
    setSelf(s);
    const map: Record<string, Peer> = {};
    list.forEach((p) => (map[p.peerId] = p));
    setPeers(map);
    setStatus((st) => (st ? { ...st, registered: true, unlocked: true, username: s.username } : st));
  };

  const selectPeer = async (peerId: string) => {
    setSelected(peerId);
    setUnread((u) => ({ ...u, [peerId]: 0 }));
    if (!client) return;
    try {
      const r = await client.history(peerId);
      setMessages((all) => {
        const known = new Map((all[peerId] ?? []).map((m) => [m.messageId, m]));
        r.messages.forEach((m) => known.set(m.messageId, m));
        return { ...all, [peerId]: [...known.values()].sort((a, b) => a.timestamp - b.timestamp) };
      });
    } catch (err) {
      notify((err as Error).message);
    }
  };

  const send = async (text: string) => {
    if (!client || !selected) return;
    try {
      const r = await client.send(selected, text);
      addMessage(r.message);
    } catch (err) {
      notify((err as Error).message);
    }
  };

  const connectIor = async (ior: string) => {
    if (!client) return;
    const r = await client.connectIor(ior);
    setPeers((p) => ({ ...p, [r.peer.peerId]: r.peer }));
    setShowConnect(false);
    selectPeer(r.peer.peerId);
  };

  const logout = async () => {
    try {
      await client?.logout();
    } finally {
      setSelf(null);
      setSelected(null);
      setMessages({});
    }
  };

  if (!client || !connected || !status) {
    return (
      <div className="center-screen">
        <div className="card">
          <div className="logo">DirectTalk</div>
          <p className="muted">Connecting to your local peer service…</p>
          <p className="hint">
            Make sure the peer is running (<code>scripts/run-peer</code>).
          </p>
        </div>
      </div>
    );
  }

  if (!self) {
    return <AuthScreen client={client} status={status} onDone={onAuthenticated} />;
  }

  const peerList = Object.values(peers);
  const current = selected ? peers[selected] : undefined;

  return (
    <div className="layout">
      <Sidebar
        self={self}
        peers={peerList}
        selected={selected}
        unread={unread}
        onSelect={selectPeer}
        onConnect={() => setShowConnect(true)}
        onLogout={logout}
        notify={notify}
      />
      {current ? (
        <ChatPane peer={current} messages={messages[current.peerId] ?? []} onSend={send} />
      ) : (
        <main className="chat empty">
          <div>
            <h2>Welcome, {self.username}</h2>
            <p className="muted">
              Peers on your network appear on the left automatically. Select one to start a conversation.
            </p>
            <p className="muted small">
              Messages are end-to-end encrypted (X25519 + AES-256-GCM) and stored encrypted in your own local MongoDB.
            </p>
          </div>
        </main>
      )}
      {showConnect && <ConnectDialog onCancel={() => setShowConnect(false)} onConnect={connectIor} />}
      {toast && <div className="toast">{toast}</div>}
    </div>
  );
}
