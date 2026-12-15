import { FormEvent, useState } from "react";
import { NodeStatus, Peer, PeerClient, Self } from "../api";

interface Props {
  client: PeerClient;
  status: NodeStatus;
  onDone: (self: Self, peers: Peer[]) => void;
}


// First run: create the identity. After: unlock with the password. 
export default function AuthScreen({ client, status, onDone }: Props) {
  const registering = !status.registered;
  const [username, setUsername] = useState(status.username ?? "");
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    if (registering && password !== confirm) {
      setError("Passwords do not match");
      return;
    }
    setBusy(true);
    try {
      const r = registering ? await client.register(username, password) : await client.login(username, password);
      onDone(r.self, r.peers);
    } catch (err) {
      setError((err as Error).message);
    } finally {
      setBusy(false);
      setPassword("");
      setConfirm("");
    }
  };

  return (
    <div className="center-screen">
      <form className="card auth" onSubmit={submit}>
        <div className="logo">DirectTalk</div>
        <p className="muted">
          Peer instance <b>{status.instance}</b> ·{" "}
          {registering ? "create your identity" : status.unlocked ? "online, log in to continue" : "locked"}
        </p>
        <label>
          Username
          <input
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            autoFocus
            autoComplete="username"
            pattern="[A-Za-z0-9_.\-]{3,32}"
            title="3-32 characters: letters, digits, _ . -"
            required
            readOnly={!registering && !!status.username}
          />
        </label>
        <label>
          Password
          <input
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            autoComplete={registering ? "new-password" : "current-password"}
            minLength={8}
            required
          />
        </label>
        {registering && (
          <label>
            Confirm password
            <input
              type="password"
              value={confirm}
              onChange={(e) => setConfirm(e.target.value)}
              autoComplete="new-password"
              minLength={8}
              required
            />
          </label>
        )}
        {error && <div className="error">{error}</div>}
        <button type="submit" disabled={busy}>
          {busy ? (registering ? "Generating keys…" : "Unlocking…") : registering ? "Create identity" : "Log in"}
        </button>
        {registering && (
          <p className="hint">
            Your password protects your private keys (Argon2id + AES-256-GCM). It cannot be recovered, so keep it
            safe.
          </p>
        )}
      </form>
    </div>
  );
}
