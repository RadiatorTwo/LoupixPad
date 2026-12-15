# Remote deck stage 3: everyday use — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Once paired, the phone needs no more attention: it connects on start, comes back by itself after an interruption or a changed address, follows the brightness and vibration of LoupixDeck, and shows the deck in fullscreen.

**Architecture:** Brightness and vibration go through `RemoteDeckDevice` into `RemoteDeckLink`, which keeps the brightness for the next connection. The host announces itself by mDNS while its server runs. In the app, a loop in the view model keeps the connection alive, with its rules in pure functions; discovery is a flow that runs only while something collects it.

**Tech Stack:** .NET 10, `Makaretu.Dns.Multicast.New` 0.38.0, xUnit; Kotlin, Compose, OkHttp, `NsdManager`, JUnit 4.

**Spec:** [2026-12-15-remote-deck-design.md](../specs/2026-12-15-remote-deck-design.md), [protocol.md](../../protocol.md) (becomes 1.2 in task 1)

**Branches:** `feature/everyday-use` here, `feature/remote-deck-everyday` in LoupixDeck (`../LoupixDeck-wt-remote-deck`), both from `origin/master` with stage 2 merged.

## Global Constraints

- USB decks, old configs and plugins behave as before. No SDK change. An existing `hosts.json` loads unchanged.
- Protocol 1.1 and 1.2 work with each other in both directions. Nothing in the protocol depends on Android or on the haptic chip of the Loupedeck family.
- Retries have growing pauses, at most 10 seconds apart. The connection runs only while the deck is visible.
- The host's brightness sets the brightness of the app window only, never that of the phone.
- The announcement exists only while the server runs.
- Desktop strings go into `en`, `de` and `es`, app strings into `values` and `values-de`.
- Nothing is pushed. No AI attribution in commits.

## Decisions

- **No `off` message.** LoupixDeck switches a deck off by setting the brightness to 0, and afterwards raises it again for keys that stay active. Brightness 0 therefore means a black screen in the app. Keys still report presses, as on real hardware.
- **Vibration is sent as steps of duration and strength**, not as an effect number. The host translates the effect numbers.
- **The app follows the phone's setting for touch vibration** (`USAGE_TOUCH`). Devices without a motor ignore the message.
- **The deck is always in fullscreen.** There is no setting. A swipe from the edge shows the system bars for a moment, and back leads to the list of computers.
- **mDNS library on the desktop:** one code path for Windows and Linux. The last release is from November 2024, so only `HostAnnouncement` knows it, and a failure costs nothing but discovery.
- **Discovery never asks for the network permission.** Without it, the list shows paired computers only. The permission is still requested before the first connection.
- **Pairing is never retried automatically**, because the code works once.
- **Not in this stage:** grid settings and dials (4), page direction, page indicator and separate wallpaper (5).

## Review Focus

1. The host accepts a connection and drops it at once, again and again: the pauses still grow (task 4).
2. The phone goes to the background while it retries: no attempts run there, and it connects when it returns (task 5).
3. LoupixDeck changed its port or address since the last connection: the app connects through the announced one and stores it (tasks 4 and 5).
4. The deck was switched off or dimmed while the phone was away: the new connection starts with that brightness (task 2).
5. A long vibration runs when the connection drops or the app goes to the background: it stops (task 6).

## Tasks

### Task 1: Protocol 1.2 (both)

**Files:** modify `docs/protocol.md`; desktop `Services/RemoteDeck/RemoteDeckProtocol.cs`, `ProtocolTests.cs`; app `protocol/Messages.kt`, `ProtocolTest.kt`

**Produces:**
- Desktop: `RemoteDeckMessage.Level` (`double?`), `Steps` (`IReadOnlyList<VibrationStep>`), `VibrationStep(int Ms, double Strength)`, types `Brightness`, `Vibrate`.
- App: `Message.level: Double?`, `steps: List<VibrationStep>?`, `VibrationStep(val ms: Int, val strength: Double)`, types `BRIGHTNESS`, `VIBRATE`.

- [x] Specify, with the version raised to 1.2:
  - `{ "type": "brightness", "level": 0.8 }`, 0 to 1, host to client. Sent after `layout` and on every change. At 0 the client shows a black screen and still reports presses. Without the message the client keeps its own brightness.
  - `{ "type": "vibrate", "steps": [{ "ms": 20, "strength": 1.0 }] }`. Strength 0 is a pause. A new message replaces a running one, an empty list stops it. At most 32 steps and 15 seconds in total; the client ignores a longer one. It ends with the connection.
  - Section "Discovery": service `_loupixdeck._tcp`, instance name is the host name, TXT `v=1` (major version) and `h=<host id>`. The announcement is a hint and proves nothing; the fingerprint decides.
- [x] Test both messages against the JSON above on both sides, see the tests fail, implement, see them pass.
- [x] Commit in each repository.

### Task 2: Brightness and vibration (desktop)

**Files:** create `Services/RemoteDeck/RemoteVibration.cs`; modify `RemoteDeckLink.cs`, `LoupedeckDevice/Device/LoupedeckDevice.cs` (`SetBrightness` and `Vibrate` become `virtual`), `RemoteDeckDevice.cs`; test `LinkTests.cs`

**Produces:** `RemoteDeckLink.SetBrightness(double level)`, `RemoteDeckLink.Vibrate(IReadOnlyList<VibrationStep> steps)`, `RemoteVibration.Steps(byte effect)`.

- [x] Tests:
  - `BrightnessIsSentOnChangeAndToANewClient`: `SetBrightness(0.5)` twice sends one message with 0.5. A client that connects later gets `layout`, then `brightness` 0.5. Before the first call a new client gets none. 1.7 becomes 1.
  - `VibrationReachesOnlyAConnectedClient`: `device.Vibrate(Short)` sends one step; without a client nothing is sent, and nothing is made up for on connect. `Vibrate(Off)` sends an empty list.
  - `EveryEffectHasSteps`: every value in `VibrationPatternCatalog.All`, and an unknown byte, gives 1 to 32 steps of together at most 15 000 ms with strengths from 0 to 1.
- [x] Implement. `HasVibration` of `KnownGeometry` becomes `true`, so the vibration settings appear for remote decks. Translation table:

| Effects | Steps (ms @ strength) |
| --- | --- |
| `Short`, `SharpClick` | 20 @ 1 |
| `StrongClickMed` / `StrongClickSoft` | 20 @ 0.6 / 15 @ 0.3 |
| `SoftBump` | 30 @ 0.5 |
| `Medium` / `TripleClick` | 2 or 3 times 20 @ 1, with 80 @ 0 between |
| `StrongBuzz` | 150 @ 1 |
| `Long` / `LongAlert` / `VeryLong` | 750 / 1000 / 11 500 @ 1 |
| `Low`, `ShortLow`, `ShortLower` | 100 @ 0.6 / 0.4 / 0.2 |
| `Lower`, `Lowest` | 150 @ 1 / 0.8 |
| `Rumble5` to `Rumble1` | 300 @ 0.5 / 0.4 / 0.3 / 0.2 / 0.1 |
| `Ascend*` | 5 x 60 @ 0.2 to 1, `AscendFast` 5 x 30 |
| `Descend*` | 5 x 60 @ 1 to 0.2, `DescendFast` 5 x 30 |
| `RiseFall`, `Buzz` | 5 x 60 / 5 x 30 @ 0.1 to 0.5 |
| `Rev*` | 5 x 60 @ 0.5 to 0.1, `RevFaster` and `RevFastest` 5 x 30 |
| anything else | 20 @ 1 |

- [x] Run all test projects (`dotnet test LoupixDeck.slnx`), commit.

### Task 3: Announcement (desktop)

**Files:** create `Services/RemoteDeck/HostAnnouncement.cs`; modify `RemoteDeckService.cs`, `Directory.Packages.props`, `LoupixDeck.csproj`; test `AnnouncementTests.cs`

**Produces:** `HostAnnouncement : IDisposable` with `static ServiceProfile CreateProfile(string hostId, string hostName, int port, IReadOnlyList<string> addresses)`, `Start(string hostId, string hostName, int port)`, `Stop()`; `RemoteDeckServerOptions.Announce` (`bool`, default `true`, `false` in tests).

- [x] Test `ProfileFollowsTheProtocol`: service `_loupixdeck._tcp`, the port, the TXT values `v=1` and `h=<id>`, an A record per address. A host name with a dot, a space or an umlaut stays one label. Two profiles of one host have equal names.
- [x] Implement. Start after the server runs, stop before it stops, and say goodbye on a normal exit. The addresses come from `LanAddresses.Get()` and are renewed on `NetworkChange.NetworkAddressChanged`, debounced by 2 seconds. Errors are logged and never change the state of the server.
- [x] Check on the running app that the phone or another computer sees the service, and that it disappears when remote decks are turned off. Commit.

### Task 4: Rules for connecting (app)

**Files:** create `connection/Reconnect.kt`, `connection/HostDiscovery.kt`; modify `storage/HostStore.kt`; test `ReconnectTest.kt`, `HostStoreTest.kt`

**Produces:**
- `fun Failure.isTemporary(): Boolean`
- `class RetryPauses { fun next(): Duration; fun connectionEnded(lasted: Duration) }`
- `data class DiscoveredHost(val id: String, val name: String, val addresses: List<String>, val port: Int)`
- `class HostDiscovery(context: Context) { val hosts: Flow<List<DiscoveredHost>> }`
- `PairedHost.lastUsed: Long = 0`, `PairedHost.endpoint(found: DiscoveredHost?): Endpoint`, `PairedHost.connectedTo(address: String, endpoint: Endpoint, now: Long): PairedHost`

- [x] Tests:
  - Temporary are exactly `UNREACHABLE`, `LOST`, `HOST_ERROR` and `RATE_LIMITED`.
  - Pauses are 0.5, 1, 2, 4, 8, 10, 10 seconds. A connection of 10 seconds or more starts them over, a shorter one does not.
  - `endpoint(found)` lists the known addresses that are announced, then the other announced ones, then the other known ones, without duplicates, and takes the announced port. The fingerprint is always the stored one. Without `found` it is the stored endpoint.
  - `connectedTo` puts the address that worked first, stores the port and keeps at most 6 addresses.
  - A `hosts.json` from stage 2 (fixed text in the test, without `lastUsed`) loads with all values. Parse through the serializer, because `AtomicFile` needs a device.
- [x] Implement. `HostDiscovery` is a `callbackFlow` around `NsdManager`: it emits an empty list first, resolves one service at a time (older systems refuse two), keeps only IPv4 addresses, ignores entries without `h` or with another `v`, removes lost ones, and stops the discovery when nothing collects it. Without the permission, or when the system refuses, it stays at the empty list.
- [x] `:app:testDebugUnitTest`, `:app:lintDebug`, commit.

### Task 5: Staying connected (app)

**Files:** modify `ui/PadViewModel.kt`, `ui/PadApp.kt`, `ui/ConnectionScreen.kt`, `ui/HostsScreen.kt`, `ui/DeckScreen.kt`, strings

**Consumes:** everything from task 4.

**Produces:** `ConnectionStatus.Retrying(val problem: Problem, val picture: DeckState<ImageBitmap>?)`; `PadViewModel.discovered: StateFlow<List<DiscoveredHost>>` (paired ones left out); `DeckScreen(..., statusText: String? = null)`.

- [x] The loop: connect, run, and on a temporary failure show `Retrying` and wait. A wait ends early when discovery reports other addresses or another port for this host than the last attempt used. Any other failure ends in `Failed`, as today. The user can leave at any time.
- [x] After a drop, the last picture stays, dimmed and without input, with the status line "Connection lost. Reconnecting…" / „Verbindung verloren. Verbinde neu…“. It goes away with the first batch of the new connection. Without a picture, `ConnectionScreen` shows the reason, a progress indicator and "Trying again…" / „Neuer Versuch läuft…“.
- [x] In the background nothing runs except a pairing that has already started. On return the loop starts with a new `RetryPauses` and the last picture.
- [x] On a fresh start, the app connects to the host with the highest `lastUsed`, if the list is not empty and the permission is there. Going back to the list does not trigger it again; neither does a rotation.
- [x] The list shows discovered computers that are not paired under "In your network" / „In deinem Netzwerk“, with "Scan the QR code in LoupixDeck to pair" / „Zum Koppeln den QR-Code in LoupixDeck scannen“. A tap opens the pairing screen. Paired computers that were found show "Available" / „Erreichbar“.
- [x] Unit tests, lint. On the phone: cold start, LoupixDeck quit and restarted, Wi-Fi off and on by the user, background and return, remove the device while connected (no retry). Commit.

### Task 6: Brightness, vibration and fullscreen (app)

**Files:** modify `deck/Deck.kt`, `ui/DeckScreen.kt`, `ui/PadViewModel.kt`, `AndroidManifest.xml` (`VIBRATE`); create `deck/DeckVibrator.kt`, `ui/DeckWindow.kt`; test `DeckTest.kt`

**Produces:** `DeckState.brightness: Double? = null`; `Deck(decode, send, vibrate: (List<VibrationStep>) -> Unit)`; `DeckVibrator(context).play(steps)`, `.stop()`; `@Composable fun DeckWindowEffect(brightness: Double?)`.

- [x] Tests: `brightness` changes the state, also before the first `keys`, and is clamped to 0..1; a new `layout` keeps it; a `vibrate` with more than 32 steps, more than 15 seconds or a negative duration is ignored; an empty list gets through.
- [x] Implement. `DeckVibrator` uses `createWaveform(timings, amplitudes, -1)`, on/off only for motors without amplitude control, and `VibrationAttributes.USAGE_TOUCH` from API 33. It stops when the connection ends.
- [x] `DeckWindowEffect` sets `screenBrightness` of the window and hides the system bars with `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`; both go back to normal when the deck leaves the screen. At brightness 0 the keys are covered in black and stay touchable. The picture shown while reconnecting keeps fullscreen and brightness.
- [x] Unit tests, lint. On the phone in both orientations: brightness slider in LoupixDeck, deck off and on, every kind of vibration from the table once, bars by swipe, list of computers with normal bars and brightness. Commit.

### Task 7: Verification

- [x] All desktop test projects; build for Windows and Linux (`-r linux-x64 -p:OS=Unix`); an old config loads unchanged.
- [x] Two clients at once, each with its own config, pages and brightness: the phone and an emulator or a small test client in the scratchpad. Removing one leaves the other connected.
- [ ] PC standby and back: the phone reconnects by itself. The user triggers the standby.
- [x] A changed port in LoupixDeck: the phone finds the computer again without pairing.
- [x] `--virtual-device` next to the phone: brightness and vibration as before.
- [x] Record results and open points here, update the status in `CLAUDE.md`, commit.

## Results

Tried on 2026-12-15 with a Galaxy S23 Ultra (Android 17) and a debug build of LoupixDeck on Windows, in
portrait and landscape. What was not tried is listed under "Open".

Changed during the work:

- The status `Connecting(problem, picture)` took the place of a separate `Retrying`. `discovered` contains
  all hosts, and the list leaves out the paired ones.
- Found services are looked up again every 5 seconds. After a crash of the host, Android goes on reporting
  the old port.
- `PairedHost.endpoints(found)` returns the announced addresses and, after them, the known ones with the
  known port. A forged announcement can therefore delay a connection but not prevent it.
- A wrong certificate is tried again as well, because another computer can have the address while the
  host is away. The screen shows the reason and offers pairing meanwhile.
- The display stays on only while the host is connected. Otherwise a phone would be lit all night after
  the computer was shut down.

Open:

- PC standby, Wi-Fi off and on, and removing the connected device have not been tried on the phone yet.
  `ServerTests` and `ReconnectTest` cover the removal.
- The announcement has not been tried on Linux; only the build was checked.
- A computer that crashed can be shown as "Available" until Android notices that it is gone.
- Below Android 13, vibrations do not follow the phone's setting for touch vibration.
- The search for hosts goes on for up to 15 seconds in the background. No connections are attempted.
