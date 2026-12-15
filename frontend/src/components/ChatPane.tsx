import { FormEvent, KeyboardEvent, useEffect, useRef, useState } from "react";
import { Message, Peer } from "../api";

interface Props {
  peer: Peer;
  messages: Message[];
  onSend: (text: string) => Promise<void>;
}

const MAX = 4000;

function time(ts: number) {
  const d = new Date(ts);
  const today = new Date().toDateString() === d.toDateString();
  return today
    ? d.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })
    : d.toLocaleString([], { day: "2-digit", month: "short", hour: "2-digit", minute: "2-digit" });
}

function StatusIcon({ m }: { m: Message }) {
  if (m.direction === "IN") return null;
  switch (m.status) {
    case "PENDING":
      return <span className="st pending" title="Queued: will be delivered when the peer is reachable">◷</span>;
    case "DELIVERED":
      return <span className="st delivered" title="Delivered and stored by the peer">✓✓</span>;
    case "FAILED":
      return <span className="st failed" title="Rejected by the peer">!</span>;
    default:
      return null;
  }
}

export default function ChatPane({ peer, messages, onSend }: Props) {
  const [text, setText] = useState("");
  const [sending, setSending] = useState(false);
  const bottom = useRef<HTMLDivElement>(null);

  useEffect(() => {
    bottom.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages.length, peer.peerId]);

  const submit = async (e?: FormEvent) => {
    e?.preventDefault();
    const t = text.trim();
    if (!t || sending) return;
    setSending(true);
    try {
      await onSend(t);
      setText("");
    } finally {
      setSending(false);
    }
  };

  const onKey = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      submit();
    }
  };

  return (
    <main className="chat">
      <header className="chat-header">
        <span className={"dot " + peer.status} />
        <div>
          <div className="chat-title">{peer.username}</div>
          <div className="fp">
            {peer.fingerprint} · {peer.status.toLowerCase()}
            {peer.status !== "ONLINE" && peer.lastSeen > 0 && <> · last seen {time(peer.lastSeen)}</>}
          </div>
        </div>
        <div className="e2e" title="End-to-end encrypted: only you and this peer can read these messages">
          🔒 end-to-end encrypted
        </div>
      </header>

      <div className="messages">
        {messages.length === 0 && (
          <div className="no-messages muted">No messages yet. Say hello to {peer.username}!</div>
        )}
        {messages.map((m) => (
          <div key={m.messageId} className={"msg " + (m.direction === "OUT" ? "out" : "in")}>
            <div className="bubble">
              <div className="text">{m.text}</div>
              <div className="meta">
                {time(m.timestamp)} <StatusIcon m={m} />
              </div>
            </div>
          </div>
        ))}
        <div ref={bottom} />
      </div>

      {peer.status !== "ONLINE" && (
        <div className="offline-note">
          {peer.username} is offline. Messages will be queued and delivered automatically when they reconnect.
        </div>
      )}

      <form className="composer" onSubmit={submit}>
        <textarea
          value={text}
          onChange={(e) => setText(e.target.value.slice(0, MAX))}
          onKeyDown={onKey}
          placeholder={`Message ${peer.username}…  (Enter to send, Shift+Enter for a new line)`}
          rows={2}
        />
        <div className="composer-side">
          <span className="counter">{text.length}/{MAX}</span>
          <button type="submit" disabled={!text.trim() || sending}>
            Send
          </button>
        </div>
      </form>
    </main>
  );
}
