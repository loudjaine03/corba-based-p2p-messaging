import { FormEvent, useState } from "react";

interface Props {
  onCancel: () => void;
  onConnect: (ior: string) => Promise<void>;
}

// Manual connection for networks where UDP multicast is blocked

export default function ConnectDialog({ onCancel, onConnect }: Props) {
  const [ior, setIor] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await onConnect(ior.trim());
    } catch (err) {
      setError((err as Error).message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="modal-backdrop" onClick={onCancel}>
      <form className="card modal" onClick={(e) => e.stopPropagation()} onSubmit={submit}>
        <h3>Connect by IOR</h3>
        <p className="muted small">
          Ask the other person to click <b>Copy my IOR</b> (or open <code>data/&lt;name&gt;/peer.ior</code>) and paste
          it here. Use this when automatic discovery does not work on your network.
        </p>
        <textarea
          value={ior}
          onChange={(e) => setIor(e.target.value)}
          placeholder="IOR:000000000000002..."
          rows={5}
          autoFocus
          required
        />
        {error && <div className="error">{error}</div>}
        <div className="row">
          <button type="button" className="ghost" onClick={onCancel}>
            Cancel
          </button>
          <button type="submit" disabled={busy || !ior.trim().startsWith("IOR:")}>
            {busy ? "Connecting…" : "Connect"}
          </button>
        </div>
      </form>
    </div>
  );
}
