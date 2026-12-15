# DirectTalk: Secure Decentralized P2P Messaging (CORBA + MongoDB)
BENSALEM Loudjaine

DirectTalk is a chat application with **no central server**. Every user runs their own
**peer service** (Java, JacORB CORBA, local MongoDB) and a **web UI** (React + TypeScript)
that talks only to that local peer.

```
 Browser (React UI) ──WebSocket(127.0.0.1)──► Peer service (Java) ──► local MongoDB
                                                  │      ▲
                         UDP multicast discovery  │      │  CORBA / IIOP
                                                  ▼      │  (direct, end-to-end encrypted)
                                     other peers: User 1, User 2, ... (same design)
```

| Required concept | Where it is in the code |
|---|---|
| Peer-to-peer architecture | `core/PeerNode`, `network/DiscoveryService`. Each peer is both CORBA client and server |
| MongoDB (one DB per peer) | `storage/MongoStore`: collections `account`, `contacts`, `messages` |
| Multithreading / concurrency | ORB thread pool, `MessagingService` (sender pool + per-peer lanes), discovery threads, heartbeat, event bus |
| CORBA | `idl/DirectTalk.idl`, `corba/OrbManager`, `corba/PeerServiceImpl` |
| Database security | `crypto/*`: AES-256-GCM at rest, Argon2id, key store outside DB, X25519 end-to-end encryption, validation, access control |

For the full design explanation, see **REPORT.md**.
For exact commands and a demo script for your presentation, see **DEMO_GUIDE.md**.

---

## 1. Requirements

- **Java 17** (JDK). Check: `java -version`
- **Maven 3.8+**: `mvn -v`
- **Node.js 18+** (only to build the UI): `node -v`
- **MongoDB 6 or 7** running locally on each computer
  - Install MongoDB Community Server, **or**
  - `docker compose up -d` (uses the included `docker-compose.yml`)

## 2. Build

```bash
scripts/build.sh          # Windows: scripts\build.bat
```
This builds `frontend/dist/` and `backend/target/directtalk-peer.jar` and runs all tests,
including a 3-peer network test.

## 3. Demo on one computer (Loudjaine, User 1, User 2, User 3)

```bash
scripts/demo-local.sh     # Windows: scripts\demo-local.bat
```
Open four browser windows:

- http://127.0.0.1:8001 → Loudjaine
- http://127.0.0.1:8002 → User 1
- http://127.0.0.1:8003 → User 2
- http://127.0.0.1:8004 → User 3

On first use, each page asks you to **create an identity** (username and password, min. 8 characters).
After a few seconds the peers discover each other. Click a peer and chat.

Each peer has its own database (`directtalk_loudjaine`, `directtalk_user1`, ...) and its own key
store (`data/loudjaine/keystore.json`, ...).

Without MongoDB, you can add `--storage memory` for a quick test (nothing is saved).

## 4. Demo on two computers (same Wi-Fi)

On **each** computer: install the requirements, start MongoDB, build, then:

```bash
scripts/run-peer.sh loudjaine 7001 8001       # computer 1
scripts/run-peer.sh user1   7001 8001       # computer 2
```
Open http://127.0.0.1:8001 on each computer.

The peer advertises its first LAN IPv4 address automatically. If the computer has several
network cards (VPN, Docker, VirtualBox), set it explicitly:

```bash
scripts/run-peer.sh loudjaine 7001 8001 --host 192.168.1.23 --multicast-interface wlan0
```

**Firewall:** allow Java on *private* networks, or open UDP port 4446 (discovery) and the CORBA
TCP port. Use a fixed port to make the firewall rule easy: `--corba-port 9001`.

**If discovery does not work** (some campus or hotel networks block multicast), use **Copy my IOR**
on one computer, send the text to the other computer, and paste it in **Connect by IOR**.

## 5. Useful options

| Option | Default | Meaning |
|---|---|---|
| `--name` | `peer` | instance name |
| `--host` | first LAN IPv4 | IP written in this peer's CORBA reference |
| `--corba-port` | automatic | CORBA listening port |
| `--ws-port` / `--ui-port` | 7001 / 8001 | local API / UI ports (bound to 127.0.0.1) |
| `--mongo-uri` | `mongodb://127.0.0.1:27017` | e.g. with credentials `mongodb://user:pass@127.0.0.1:27017/?authSource=admin` |
| `--mongo-db` | `directtalk_<name>` | database name |
| `--storage` | `mongo` | `memory` = no database |
| `--multicast-group` / `--multicast-port` | 239.255.42.99 / 4446 | discovery |

Run `java -jar backend/target/directtalk-peer.jar --help` for all options.

## 6. Development

- UI with hot reload: `cd frontend && npm run dev`, then open `http://localhost:5173/?ws=7001`.
- Tests: `cd backend && mvn test`.
- The CORBA stubs in `backend/src/main/java/DirectTalkIDL/` were generated from `idl/DirectTalk.idl`.
  After changing the IDL, regenerate them with JacORB's IDL compiler (from the JacORB distribution):
  `idl -d backend/src/main/java idl/DirectTalk.idl`

## 7. Project layout

```
idl/DirectTalk.idl                  CORBA interface (the P2P protocol)
backend/                          Java 17 peer service (Maven)
  src/main/java/DirectTalkIDL/        generated CORBA stubs/skeletons
  src/main/java/com/directtalk/
    DirectTalkApp.java                entry point
    config/   PeerConfig            command-line options
    core/     PeerNode, MessagingService, PeerRegistry, PeerState, EventBus
    corba/    OrbManager, PeerServiceImpl (servant)
    network/  DiscoveryService (UDP multicast), HeartbeatService
    storage/  Store, MongoStore, InMemoryStore, Models
    crypto/   Aead (AES-GCM), PasswordHasher (Argon2id), E2eCrypto (X25519), KeyStoreManager, Identity
    api/      WsApiServer (WebSocket), UiHttpServer
    util/     Validator, Json, Threads, LogSetup
  src/test/java/                    CryptoTest, PeerNetworkIT (3 peers)
frontend/                         React + TypeScript (Vite)
scripts/                          build / run / demo scripts (.sh and .bat)
REPORT.md                         project report
```

## 8. Troubleshooting

| Problem | Fix |
|---|---|
| `Cannot use MongoDB at ...` | Start MongoDB (`docker compose up -d`) or use `--storage memory` |
| UI says “Connecting to your local peer service…” | The peer is not running, or wrong port. Check the terminal |
| Peers never appear | Same Wi-Fi? Firewall? Try `--multicast-interface`, or use Connect by IOR |
| Messages stay ◷ (pending) | The other peer is unreachable (firewall on its CORBA port, or offline). They are delivered automatically later |
| `Address already in use` | Another peer uses that port: choose other `--ws-port/--ui-port` |
| Forgot password | Not recoverable by design. Delete `data/<name>/` and the `directtalk_<name>` database to start over |
