import { Peer, Self } from "../api";

interface Props {
  self: Self;
  peers: Peer[];
  selected: string | null;
  unread: Record<string, number>;
  onSelect: (peerId: string) => void;
  onConnect: () => void;
  onLogout: () => void;
  notify: (msg: string) => void;
}

const ORDER = { ONLINE: 0, AWAY: 1, OFFLINE: 2 };

export default function Sidebar({ self, peers, selected, unread, onSelect, onConnect, onLogout, notify }: Props) {
  const sorted = [...peers].sort(
    (a, b) => ORDER[a.status] - ORDER[b.status] || a.username.localeCompare(b.username)
  );
  const online = peers.filter((p) => p.status === "ONLINE").length;

  const copyIor = async () => {
    try {
      await navigator.clipboard.writeText(self.ior);
      notify("Your IOR was copied. Paste it in another peer's “Connect by IOR”.");
    } catch {
      notify("Copy failed. The IOR is also saved in data/<name>/peer.ior");
    }
  };

  return (
    <aside className="sidebar">
      <div className="me">
        <div className="avatar">{self.username[0].toUpperCase()}</div>
        <div className="me-info">
          <div className="me-name">{self.username}</div>
          <div className="fp" title="Your fingerprint. Compare it out loud to verify identities.">
            {self.fingerprint}
          </div>
        </div>
        <button className="ghost small" onClick={onLogout} title="Log out of this browser session">
          Log out
        </button>
      </div>
      <div className="net-status">
        <span className={"dot " + (self.discovery ? "ONLINE" : "AWAY")} />
        {self.discovery ? "Discovery active" : "Discovery off: connect by IOR"} · {self.host}
      </div>

      <div className="section-title">
        Peers <span className="muted">({online} online)</span>
      </div>
      <ul className="peer-list">
        {sorted.length === 0 && <li className="empty-peers">Looking for peers on your network…</li>}
        {sorted.map((p) => (
          <li
            key={p.peerId}
            className={"peer" + (p.peerId === selected ? " selected" : "")}
            onClick={() => onSelect(p.peerId)}
          >
            <span className={"dot " + p.status} title={p.status} />
            <div className="peer-info">
              <div className="peer-name">{p.username}</div>
              <div className="fp">{p.fingerprint}</div>
            </div>
            {(unread[p.peerId] ?? 0) > 0 && <span className="badge">{unread[p.peerId]}</span>}
          </li>
        ))}
      </ul>

      <div className="sidebar-actions">
        <button className="secondary" onClick={onConnect}>
          Connect by IOR
        </button>
        <button className="ghost" onClick={copyIor}>
          Copy my IOR
        </button>
      </div>
    </aside>
  );
}
