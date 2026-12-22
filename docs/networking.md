# Pixel Dungeon COOP – Networking

Status: 2026-12-06 · protocol version 3

How two devices play one game: state sync, transport, connecting and encryption. The game rules and the
design decisions (E1–E84) are in `docs/coop-design.md`; this document refers to them as "(→ E48)".

## 1. Overview

- **Only the host runs the game logic** (actor thread, `Random`, level generation). The client sends
  **intents** (move here, drink item 4711); the host checks and executes them and sends the resulting state.
  So it doesn't matter that `Random` is global and that animations slow the logic down.
- **No lockstep:** SPD doesn't compute deterministically across devices (animation callbacks, thread
  timing, order of hash sets); a single deviation would make the games drift apart. (→ E61)
- **Prompts** that the logic opens for a hero (target selection, item selection, windows) go to the player
  of that hero (`PlayerPrompt`, 2.6).

Layers:

```
 Game       turn token, intents, prompts, mirrored windows, events, applying states on the client
 ─────────────────────────────────────────────────────────────────────────────────────────────
 Sync       state tree → canonical binary form → delta to the previous state, checksum,
            acknowledgement, keyframe on mismatch
 ─────────────────────────────────────────────────────────────────────────────────────────────
 Transport  UDP, channel R (reliable, ordered) and channel U (unreliable), sessions with resume,
            encryption (AES-GCM), direct or over MQTT relays
```

The sync layer only knows the transport through `send(channel, bytes)` / `receive()`, so it can be tested
without a network, also with simulated packet loss (7).

Goals: the client shows exactly the host's state after every turn (checked by checksum); no error (packet
loss, exception, restart, network change) leads to a hang, the state is equal again within seconds; a normal
turn fits in one UDP packet; only holders of the invite can play, everything is encrypted.

## 2. State sync

### 2.1 Capturing only at consistent points

- The state is captured **on the actor thread**, never on the render thread:
  - in `Hero.ready()` (via `CoopUI.onHeroReady`), before the actor thread waits – the normal case, once per
    input,
  - in `Actor.process()` **between two acts**, at most every 0.5 s – intermediate states while a hero walks,
    rests or searches,
  - on floor change and at the end of the game.
- At these points the actor thread is the only one changing the game state, so the captured state is
  consistent.
- Capturing means building `Dungeon.gameBundle()` + `Dungeon.levelBundle()` and converting them at once into
  the canonical binary form (2.2). The result is immutable and goes to the network thread as "state n".

### 2.2 State tree and canonical binary form

- The basis is SPD's `Bundle`, so none of the ~200 game classes had to change. `com.watabou.utils.StateTree`
  (SPD-classes) turns the bundle's JSON tree into a compact, immutable binary form:
  - typed values: integers as varints, `float`/`double` as raw bits, booleans, strings, objects, arrays,
  - boolean arrays (`visited`, `mapped`) as bit fields,
  - strings (above all the long class names in `__className`) through a **string table** per session: the
    text is sent once, then only its number,
  - object keys sorted, so the form is unique regardless of the order in `JSONObject` and the JSON library
    (Android has its own `org.json`).
- The **checksum** (CRC32) is computed over this binary form, never over JSON text, so host and client
  compute on the same bytes.
- Keys that change constantly but mean nothing to the client (e.g. `last_played`) are on a short exclusion
  list.

### 2.3 Deltas and keyframes

The host remembers the last sent state n‑1 and sends only the difference for state n:

| Node | Compared | Sent |
|---|---|---|
| object | per key, recursively | changed keys with their new value, removed keys |
| array of objects with identity | by identity: `id` (actors, also buffs), `item_id` (items), `pos` (heaps, plants, traps), class name (blobs) | new order only if it changed; changed elements as partial delta, new elements in full, removed ones by identity |
| array of numbers/booleans (`map`, `visited`, `mapped`, blob fields) | element by element | changed ranges as (start, length, values) or the whole array, whichever is shorter |
| other arrays | as a whole | the whole array |

- Every delta carries `seq` (n), `base` (n‑1), the **checksum of state n**, the turn token (2.5) and the index
  of the waiting hero.
- Deltas go over the **reliable, ordered channel R**, so they arrive complete and in order, also relative to
  prompts and log messages: a prompt about a new item always comes after the state containing it.
- The client applies the delta to its copy, recomputes the checksum and acknowledges. On a mismatch it asks
  for a resync and the host sends a **keyframe**: the full state, deflate-compressed and fragmented. Keyframes
  are only sent on joining or rejoining, after a resync and on floor change; the host caches the keyframe of
  the current level.
- Why a delta chain over a reliable channel instead of the Quake model (always the delta to the last
  *acknowledged* state)? States come at most every few hundred milliseconds and their order relative to
  prompts and messages matters. The ordered chain is simpler and just as small; checksum and keyframe make it
  robust.

### 2.4 Applying on the client

- The client loads every state completely (game and level from the bundle) and binds the running scene
  again (`GameScene.doRebindSnapshot`): sprites, tilemaps where cells changed, level effects (torches, wind,
  water) where the cells they depend on changed. The scene is only rebuilt on a keyframe or floor change.
  On the desktop this takes 12–60 ms; applying only changed objects is a possible next step (8).
- Because every state brings new hero and item objects, displays that remember a hero compare the player
  index (ping, talent blinking, status pane), and an open backpack is rebuilt with the new objects.
- If a state can't be applied three times, the client shows "Saved game can't be loaded" with the debug log
  instead of waiting forever.
- The client keeps its own journal notes and saves them per game in `coop_notes/<seed>.dat`; the host's own
  notes are not shown to the client.

### 2.5 Turn token and intents

- Every capture in `Hero.ready()` gets a running **turn token**. The client may only send input when the
  current state says "waiting for hero X with token T" and X is its hero.
- Every intent carries the token and its own running number `iid`. The host
  - applies it only if the token is current and the hero really waits,
  - ignores duplicates (same `iid`),
  - **always** answers: either a new state follows (action executed), or `nack(iid, reason)`, after which the
    client can give input again and shows a hint. The answer `ir` tells the client whether a prompt follows
    (e.g. a wand's target selection), so a quick tap in between is held and used as the answer
    (`NetClient.holdTap`, at most 3 s old).
- `ready` on the client only comes from the host's state; the client never guesses.
- **Safety net:** without a state or `nack` 3–4 s after an intent, the client asks with `status`; the host
  answers with its current token and seq, and a delta or keyframe follows if the client is behind.
- **Intent `plan`:** a new target while the hero can't act (partner's turn or own walk running, → E70). It
  needs no turn token; the host applies it when the actor thread waits, otherwise between two acts
  (`NetHost.betweenActs`). If it arrives after the hero is on turn again, it counts as a normal cell input.
- The host sends the action markers (→ E51, E59) as their own message `plans` on every change, with a version
  number so an older state can't replace a newer marker.

### 2.6 Prompts and mirrored windows

- Target selection, item selection and windows of the game logic go through `PlayerPrompt` to the player
  whose hero is on turn or whose intent is being executed.
- Prompt IDs include the session number; answered IDs are cleared with every new session. Every prompt names
  the seq of the state it refers to; through channel R that state is always applied already. On resuming a
  session the host sends all open prompts again.
- **Windows are mirrored generically** (`WindowCodec`, `WndRemote`): the host builds the window invisibly and
  sends texts, images, frames and buttons; clicks go back and are executed on the host. Sliders are sent as
  invisible buttons with "-"/"+".
- Player 2 gets the same alchemy scene as player 1 (`CoopAlchemy`): the host sends `alchemy`, the client opens
  `AlchemyScene` on its copy of the game. Only brewing and energizing are intents (`brew`, `energize`), executed
  on the host with hero 2's items; `alchres` brings back the result. New states refill the input slots by the
  ids of their backpack stacks. The trinket catalyst's choice is a mirrored window in the game scene.

### 2.7 Events

Animations, sounds, particles, status texts, pings and the like go to the client as light events over the
unreliable channel U (`NetEvents`): moves, attacks, bolts, misses, particles (`Emitter`, by factory name),
splashes, flares, beams, lightning, screen flash and shake, jumps, hit flashes, spell icons above heroes.
Events carry the seq of their state; the client drops events of a state it has already passed. The state stays
the truth and corrects any deviation.

## 3. Transport: UDP

### 3.1 Why UDP

The synchronization would also run over TCP, but for phone-to-phone play over Wi-Fi, hotspot or the internet
UDP has clear advantages:
- **No connection that can break:** if a phone switches from Wi-Fi to mobile data or the NAT changes the port,
  packets simply keep flowing; the host recognizes the partner by the session, not by the address (3.5).
- **Retransmission under own control:** the packets are tiny; they are repeated quickly and never after long
  exponential pauses like TCP after several losses.
- **No jam by cosmetics:** animations and sounds go unreliably (channel U) and don't hold the state up.
- **Exact connection display:** heartbeat and packet loss are directly measurable.

The price is an own small reliability layer with fragmentation for keyframes (`NetLink`).

### 3.2 Packet format

| Field | Size | Content |
|---|---|---|
| magic | 2 B | `SK` |
| protocol | 1 B | version (3); both sides must match |
| type | 1 B | handshake / data |
| session | 4 B | random session number, chosen by the host |
| seq | 4 B | packet number (also the nonce for encryption) |
| ack | 4 B | highest packet number received |
| ack bits | 8 B | receipt of the 64 packets before it |
| payload | ≤ 1,150 B | sequence of messages: channel (1 B), length (varint), data; encrypted |
| auth tag | 16 B | AES-GCM |

A packet is at most 1,200 bytes, so it passes VPN tunnels (MTU 1,280) and mobile networks without IP
fragmentation. Several messages are bundled into one packet; acknowledgements travel in every packet.

### 3.3 Channels and retransmission

| Channel | Guarantee | Content |
|---|---|---|
| R | reliable, ordered, fragmented | deltas, keyframes, intents, `nack`, `status`, prompts, answers, log, chat, lobby, badges, game end, pause |
| U | unreliable, latest only | animations, sounds, status texts, pings, heartbeat |

- Channel R: every message has a number and is repeated until a packet containing it is acknowledged. The
  timeout is `RTO = smoothed RTT + max(30 ms, 4 × variation)` as in TCP (RFC 6298), at least 80 ms, at most
  3 s, doubled on every further retry (up to 4 s). At most 48 fragments (direct) or 16 (over relays) are in
  flight, never more than one acknowledgement can cover; relays deliver packets in bursts, and fewer at a
  time arrive faster. The receiver buffers and delivers in order. Messages over 1,100 bytes are fragmented.
- At most 4,096 open fragments; beyond that a new session with a keyframe starts. The host collects nothing
  while the partner is away and sends everything again afterwards.

### 3.4 Heartbeat and connection loss

- A heartbeat goes every 0.5 s when nothing else is sent.
- After 3 s of silence the game shows "Connection disturbed …" as a small hint and keeps running.
- After 20 s without player 2 the host gets the window "Connection lost": wait for player 2, or save and quit
  (→ E83). Waiting asks again after the next 20 s.

### 3.5 Session, resume, network change

- The host accepts packets of the session from **any** sender address as long as they decrypt correctly, and
  switches the reply address. So the game survives a network change without reconnecting.
- After an app pause or standby the client simply keeps sending; the host brings it up to date with `status`
  or a keyframe. The host keeps a session resumable for 10 minutes.
- If the host no longer has the session (e.g. the app restarted), it answers `unknown session` and the client
  joins again (handshake, keyframe).

### 3.6 Threads

- One network thread per side: `DatagramSocket.receive()` with a 20 ms timeout, then the send queue and due
  retransmissions. On Android nothing network related runs on the main thread
  (`NetworkOnMainThreadException`).
- Received messages reach the game through queues and are handled on the render thread; the host applies
  intents there too (`Hero.handle()` + `next()` are made for that).
- Checksum, canonical form and compression run outside the send lock.

## 4. Connecting

### 4.1 Reachability

Two phones on mobile data usually can't reach each other directly: carriers almost always use carrier-grade
NAT (no own public IPv4) and block incoming connections. Port forwarding only works if the host sits behind a
home router with a real public IPv4; direct IPv6 sometimes works but isn't reliable. Hence invite, hole
punching and relays.

### 4.2 Invite and answer

Instead of typing a code, the host shares an **invite** through a messenger (→ E48): `CoopInvite`, one text
line `SPDKOOP1I.<base64url>`, as the file `spd-koop-einladung.spdkoop` and at the same time as message text.
It contains:
- protocol and game version,
- an invite ID and a random **256-bit secret**,
- all addresses of the host: LAN, IPv6, VPN interfaces and the public address with port found by STUN,
- the relay brokers the host is connected to (4.5).

The secret stays valid until the host chooses "New invite", so rejoining after a restart works; the client
remembers the last invite. The invite should be sent over an end-to-end encrypted messenger: whoever has it
can join. On Android the file can be opened with the game directly from the messenger (`InviteProvider`,
intent filter in `AndroidLauncher`); otherwise it is pasted or picked with the system file picker.

If the client can't reach the host, it offers **"Send answer to host"** after 4 s: an answer file
`spd-koop-antwort.spdkoop` (`SPDKOOP1A.…`) with its own addresses, signed with the invite's secret. It goes
back over the same messenger. An answer is valid for 15 minutes; old answers, answers to another invite or
answers opened while not hosting do nothing.

### 4.3 Handshake and encryption

1. Client → host `HELLO` (invite ID, nonce, public ECDH key P-256, padded to 200 bytes).
2. Host → client `COOKIE` (36 bytes) as long as the client doesn't send a valid cookie for its address. Only
   then does the host create state. Every answer is smaller than the request, so the host can't be abused as
   an amplifier against third parties.
3. Host → client `WELCOME` (session ID, nonce, public key), signed with the secret.
4. Key per direction = HMAC-SHA256(secret, ECDH secret ‖ SHA-256(transcript)). The client proves with its
   first encrypted packet that it knows the secret; only then the session counts on the host.

After that every data packet is encrypted with AES-128-GCM, the header is authenticated too, and a window over
the packet numbers prevents replays (`NetCrypto`). Because the secret has 256 bits, guessing is pointless, also
offline. Failed attempts only slow down the sender concerned (5 in 60 s → ignored for 60 s), so an attacker
can't lock the host. A `REJECT` only counts if nothing else arrives for 4 s; `PUNCH` packets need the matching
invite ID.

### 4.4 Hole punching and STUN

1. The client tries all addresses of the invite at the same time (every 0.5 s).
2. With an answer file, the host sends small `PUNCH` packets to all addresses of the client for 90 s while the
   client keeps sending `HELLO`. Both routers see outgoing traffic to the other side and let the answers in.

This works with most home routers and mobile networks (endpoint-independent NAT, IPv6 with firewall). With
symmetric NAT on both sides only a relay helps (4.5).

The public address comes from STUN servers (`stun.l.google.com`, `stun1`–`stun4.l.google.com`,
`stun.cloudflare.com`), over IPv4 and IPv6 for IPv6-only mobile networks. Name lookup is retried until it
works (every 10 s, later every 10 min); answers to the last 16 requests are accepted. If the servers report
different ports (symmetric NAT), the lobby diagnosis says so. STUN servers only see the IP address, no game
data.

### 4.5 Relays over public MQTT brokers

If neither the direct connection nor hole punching works (client isolation in Wi-Fi, strict NAT in mobile
networks), the packets go over public MQTT brokers without an account (`MqttRelay`, → E54).

- **Brokers:** by default `mqtts://broker.hivemq.com:8883`, `mqtts://broker.emqx.io:8883` and
  `mqtts://test.mosquitto.org:8886` (`MqttRelay.DEFAULT_BROKERS`). Only TLS (`mqtts://`) and host names are
  allowed, no IP addresses; the certificate is always checked against the name. Players can change the list in
  title screen → Settings → data tab → "Relay servers" (`WndCoopBrokers`, at most 8, setting `coop_brokers`). The invite carries the
  host's brokers; the client uses them before its own (`NetLink.startRelays`).
- **Name resolution:** if the network doesn't resolve a broker name, the game asks 1.1.1.1 or 8.8.8.8 over
  HTTPS (addressed by IP), then uses the addresses normal DNS returned last. All addresses of a broker are
  tried, IPv4 first (some brokers publish IPv6 addresses that refuse port 8883).
- **Topics and sealing:** host and client connect to all brokers when hosting or joining. The topic is derived
  from the invite's secret and has no recognizable prefix. Because public brokers allow wildcard subscriptions,
  everything over relays is additionally sealed with a key from the secret (AES-GCM envelope), so strangers can
  neither read nor inject handshake packets.
- For `NetLink` the brokers are just more "addresses": handshake, AES-GCM, reliability and resume run
  unchanged; brokers only see encrypted packets, IP addresses and data volume.
- The client tries direct addresses and relays at the same time and takes a relay answer only after 1.5 s, so a
  direct path wins. Over relays every packet goes over all connected brokers; if one fails, another delivers.
  Duplicates are dropped by the replay window, duplicates of pure acknowledgements aren't answered. Pings keep
  the broker connection alive at least every 15 s.
- Limits: public brokers are meant for testing and give no availability guarantee.

### 4.6 Alternatives not taken

- **Tailscale/ZeroTier:** solve reachability with WireGuard and their own relays, but need an app and an account
  on both devices and only one VPN can be active on Android. It was the first fallback; the built-in relays
  replaced it. A VPN still works: its addresses are part of the invite.
- **WireGuard in the game:** solves encryption, not reachability, and would need a VPN service or an own network
  stack on Android. The built-in protocol uses the same principle (ECDH key exchange plus AEAD per packet).
- **TURN with an account, own relay server:** need accounts or operating a server.

## 5. Robustness and diagnostics

- **Autosave:** the host saves every 30 s at a safe point (actor thread waiting) (→ E64), on pause and when the
  app goes to the background, and tells the client "host paused".
- **After a crash:** if the app ends during an online game, the next start offers "Host again" (host, continues
  the save) or "Join again" (client, with the last invite).
- **Foreground service** (Android, `CoopService`, type specialUse): runs with a silent notification while the
  game is online (hosting, joining, playing), so Android doesn't freeze or kill the game in the background, e.g.
  while fetching an answer in the messenger. From Android 13 the game asks for the notification permission on
  the first online game; without it the service still runs, just invisibly. The screen stays on during an online
  game.
- **Joining is noticeable:** banner, sound, vibration, updated service notification and, in the background, an
  own notification (sent directly from the network thread).
- **Debug log** (`coop/DebugLog`, → E62): the last 2,000 lines (network, game log, errors), saved on pause and crash.
  It can be shared from the error dialogs (crash report, state of the host can't be loaded).
- **Crash report** (`coop/CrashReport`): on a crash the share dialog opens at once (Android, own task); otherwise
  the next start offers the report.
- **Hang report** (`coop/HangWatch`): if the game draws nothing for more than 6 s in the foreground, it writes a
  report with the stacks of all threads and the debug log, because Android ends a hanging game without a Java
  error. If the game recovers, the report is dropped; otherwise the title screen offers it on the next start.
- **Response time graph** (`ui/NetGraph`, switchable in the game menu): packet RTT per half second (green
  < 150 ms, yellow < 400 ms, red), square-root scale up to 1 s. White dots (client): time from own input to the
  host's answer; if they lie well above the bars, the host is slow. "R" after the value: connection over relay.

## 6. Measurements

Desktop in a VM:

| Measurement | Value |
|---|---|
| normal turn (delta) | median 30–57 bytes, at most ~460 bytes |
| keyframe (whole state) | ~5.5 KB instead of ~28 KB uncompressed |
| intent / answer | 22–50 bytes / 16 bytes |
| capturing on the host | 2–20 ms |
| applying on the client | 12–60 ms (load game, load level, bind scene) |
| mirrored window | up to ~6.7 KB |
| response time direct / over relays | 10–70 ms / 140–220 ms (peaks up to ~700 ms) |
| idle traffic over relays | ~600 bytes in 4 s |

Long-running test over relays only (two instances, test autopilot): a floor with fights, potions, scrolls,
pickups, a simulated client crash with rejoin and continuing after a host restart – over 650 states without a
load error; a short network outage of the VM (both brokers unreachable) was bridged by itself.

## 7. Tests

- Unit tests (`./gradlew SPD-classes:test core:test`):
  - `StateTreeTest`: 3,000 random delta chains, skipped deltas, canonical form, bundle round trip, size of a
    typical turn.
  - `NetLinkTest`: order and content of 100 messages per direction up to 50 KB with **20 % loss per direction
    and 80 ms delay**, wrong invite, wrong secret, crash and restart of the host, leaving, invite/answer,
    relay-only connection with idle traffic measurement, forged and old answers, relay envelopes, broker URLs,
    brokers in the invite. One test talks to the public brokers.
- The transport has a **disturbance simulator** (packet loss, delay, jitter, duplicates, reordering) and a packet
  trace; game tests with two desktop instances use them through system properties, see
  `tools/coop-test/README.md`. Every checksum mismatch is logged with a path diff (`[COOP]` on stderr in debug
  builds), because it points to a bug in the delta or in applying it.

## 8. Known limitations

- The client loads every state completely (12–60 ms on the desktop, more on weak phones). Applying only changed
  objects is possible because unchanged subtrees are shared; mirrored windows could also be sent as deltas.
- Text input inside mirrored windows (e.g. own notes) doesn't go over the network; notes are local. Notes on a
  single item (`customNoteID`) don't survive a state on the client.
- Mirrored windows only transmit the visible part of scroll areas.
- Effects created by factories at call time and sprite tints outside buffs are not sent; on a monster's death
  particles can appear twice on the client.
- With symmetric NAT on both sides and no working broker, no connection is possible.
- Public brokers give no availability guarantee.

## 9. Classes

| Class | Task |
|---|---|
| `com.watabou.utils.StateTree` (SPD-classes) | immutable state tree from a `Bundle`, canonical binary form, checksum, delta/patch, string table |
| `coop.net.Net` | mode (none / host / client), index of the own hero, tick per frame, routing of opened invites, answers and save exports |
| `coop.net.NetLink` | UDP: handshake, AES-GCM, channels R/U, retransmission, fragmentation, heartbeat, session resume, address change, STUN, hole punching, relays, disturbance simulator |
| `coop.net.NetCrypto` | ECDH P-256, HMAC-SHA256, AES-GCM |
| `coop.net.MqttRelay` | relay over public MQTT brokers (TLS), broker URLs, name resolution with DNS over HTTPS |
| `coop.net.CoopInvite` | invite and answer (format, signature), addresses of the device, receiving opened files |
| `coop.net.NetSession` | messages as binary trees over `NetLink`, string tables per session |
| `coop.net.StateSync` | host: delta or keyframe with checksum; client: mirror tree, patch, check, resync |
| `coop.net.NetHost` | lobby, capturing only while the actor thread is idle, turn token, checking and always answering intents, prompts to player 2, reconnect, autosave, lost-connection window |
| `coop.net.NetClient` | lobby, applying states to the running scene, intents with turn token, asking on a missing answer, answer file |
| `coop.net.PlayerPrompt`, `PlayerPrompts` | target selection, item selection and windows of the logic go to the right player |
| `coop.net.WindowCodec`, `WndRemote` | generic window mirroring |
| `coop.net.NetEvents` | animations, sounds and effects for the client over channel U |
| `coop.net.NetChat` | chat and ping (`effects/PingMark`) |
| `coop.net.NetBag` | tells the partner whether the own backpack is open |
| `android.CoopService` | foreground service while online |
| `android.InviteProvider` | hands invite files read-only to the messenger |
| `ui.NetGraph` | response time graph |
