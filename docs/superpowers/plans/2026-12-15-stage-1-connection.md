# Stage 1: Connection Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** A phone pairs with LoupixDeck once by QR code and can then connect to it over an encrypted, authenticated WebSocket.

**Architecture:** LoupixDeck gets a process-wide, opt-in Kestrel server in `Services/RemoteDeck/` and a window that works without any connected deck. The app gets packages for protocol, connection, pairing, storage and UI. Both sides follow `docs/protocol.md`. No deck content is sent yet.

**Tech Stack:** Desktop: .NET 10, ASP.NET Core framework reference, System.Text.Json, QRCoder, Avalonia 12, xUnit. App: Kotlin, Compose, OkHttp, kotlinx.serialization, CameraX, ZXing core, JUnit 4.

**Spec:** [2026-12-15-remote-deck-design.md](../specs/2026-12-15-remote-deck-design.md)

## Global Constraints

- Desktop work happens in the worktree `C:\!Code\LoupixDeck-wt-remote-deck`, branch `feature/remote-deck-connection`, created from `origin/master`. App work: branch `feature/connection` in this repository. Nothing is pushed.
- The server is off by default. While it is off, no port is open.
- Nothing on the desktop side or in the protocol may depend on Android.
- The QR code is valid once and for two minutes. The token has 256 random bits; LoupixDeck stores only its hash.
- The port is never changed silently. The default is 47815.
- The app accepts only the certificate key from the QR code. The scanner works without Google Play services.
- Every visible string is a resource: `en.json`, `de.json` and `es.json` in LoupixDeck, `values` and `values-de` in the app.
- C#: explicit types, file-scoped namespaces, `[ObservableProperty]` on partial properties, no nullable annotations in the main project.
- Commit messages carry no AI attribution.

## Decisions made in this plan

- **The remote decks window opens from the main window's header, not from the settings window.** Settings belong to the selected device and are disabled without one, so a user whose only deck is a phone could never turn the feature on.
- Server switch and port are stored in `remote-devices.json` with the devices.
- mDNS, automatic connection on start and reconnecting belong to stage 3. In this stage the user taps a host.
- Grid and dial fields are added to the store in stage 2 as optional fields.

## Review Focus

1. A PC with VPN and virtual adapters has many addresses: the reachable LAN address comes first, and an unreachable one costs the app at most 3 seconds.
2. `remote-devices.json` is damaged or was written by a newer version: the old file is kept, unknown fields survive a save, and LoupixDeck starts.
3. The same phone connects twice, or a second phone takes over its id: the newer connection wins, the older one closes, and closing the older one does not unregister the newer one.
4. A client sends garbage, a huge message or nothing before it has authenticated: the connection closes and nothing else is affected.
5. The user refuses the camera or the local network permission: the app explains it and pasting the link still works.

## File structure

LoupixDeck (`LoupixDeck/Services/RemoteDeck/` unless noted):

| File | Responsibility |
| --- | --- |
| `RemoteDeckProtocol.cs` | Version, limits, reasons, message records, parsing and writing |
| `RemoteDeckCertificate.cs` | Create and load the certificate, fingerprint |
| `RemoteDeviceStore.cs` | `remote-devices.json` |
| `PairingCodes.cs` | The one-time code |
| `AttemptLimiter.cs` | Rate limit per address |
| `RemoteDeckAuthenticator.cs` | First message in, welcome or rejection out |
| `RemoteDeckSession.cs` | One authenticated connection: send queue, receive loop, keep-alive |
| `RemoteDeckServer.cs` | Kestrel, WebSocket endpoint, session registry |
| `PairingLink.cs`, `LanAddresses.cs` | Content of the QR code |
| `RemoteDeckService.cs` | Facade for UI and startup |
| `ViewModels/RemoteDeck/RemoteDecksViewModel.cs`, `Views/RemoteDecksWindow.axaml` | UI |
| `LoupixDeck.RemoteDeck.Tests/` | Tests |

LoupixPad (`app/src/main/java/com/loupixdeck/pad/`):

| File | Responsibility |
| --- | --- |
| `protocol/Messages.kt`, `protocol/PairingLink.kt` | Wire format, QR content |
| `connection/PinnedTls.kt`, `connection/HostConnection.kt` | Pinning, connecting, greeting, keep-alive |
| `storage/HostStore.kt`, `storage/TokenCipher.kt` | Paired hosts, Keystore encryption |
| `pairing/QrScanner.kt` | Camera preview and QR decoding |
| `ui/PadViewModel.kt`, `ui/HostsScreen.kt`, `ui/PairScreen.kt`, `ui/ConnectionScreen.kt` | State and screens |

---

### Task 1: Protocol document

**Files:** Create `docs/protocol.md`.

**Produces:** the names every later task uses.

- [x] **Step 1: Write `docs/protocol.md`** with these values:
  - Endpoint `wss://<address>:<port>/deck`; version 1.0; text messages are JSON objects with `type`.
  - `pair`: `protocol{major,minor}`, `capabilities[]`, `code`, `client{name,kind,version}`. `hello`: the same with `id` and `token` in place of `code`.
  - `welcome`: `protocol`, `capabilities[]`, `host{id,name,version}`, `device{id,token?}`; the token is present only after `pair`.
  - `rejected`: `protocol`, `reason`: `protocol-version`, `code-invalid`, `token-invalid`, `rate-limited`, `bad-message`, `removed`, `replaced`, `internal`. Then the host closes with 1008.
  - `ping` and `pong` carry `n`. The host pings every 5 seconds; either side drops the connection after 15 seconds without a message. Messages of the app level, because browsers cannot send WebSocket pings.
  - Limits: first message within 5 seconds; client messages up to 16 KiB; five failed attempts in a minute block an address for a minute.
  - Pairing link: `https://<address>:<port>/pair#v=1&h=<host id>&n=<host name>&a=<address>,<address>&f=<fingerprint>&c=<code>`, values percent-encoded. The fingerprint is base64url without padding of SHA-256 over the DER SubjectPublicKeyInfo.
- [x] **Step 2: Commit** plan and document.

### Task 2: Messages, certificate, pairing link (desktop)

**Files:** Create `RemoteDeckProtocol.cs`, `RemoteDeckCertificate.cs`, `PairingLink.cs`, `LanAddresses.cs`, project `LoupixDeck.RemoteDeck.Tests` (add to `LoupixDeck.slnx`).

**Produces:**
- `RemoteDeckProtocol.TryParse(ReadOnlySpan<byte> utf8, out RemoteDeckMessage message)`; `byte[] RemoteDeckProtocol.Write(RemoteDeckMessage message)`
- `X509Certificate2 RemoteDeckCertificate.LoadOrCreate(string path)`; `string RemoteDeckCertificate.Fingerprint(X509Certificate2)`
- `string PairingLink.Build(PairingLinkData data)`; `IReadOnlyList<string> LanAddresses.Get()`

- [x] **Step 1: Write failing tests:** a `pair` message parses into its fields; an unknown field is ignored; an unknown type yields type and no error; `[]`, `{}`, truncated JSON and a numeric `type` return false; `LoadOrCreate` twice gives the same fingerprint; a damaged certificate file is kept as `.bad` and replaced; on Unix the file mode is 600; a host name with `&`, `#` and an umlaut survives a round trip through the link; `LanAddresses.Order` puts addresses of adapters with a gateway first and drops loopback and 169.254.
- [x] **Step 2: Run** `dotnet test LoupixDeck.RemoteDeck.Tests`; expected: build failure.
- [x] **Step 3: Implement.** ECDSA P-256, valid 20 years, PFX without password. Load without `EphemeralKeySet`, which Windows refuses for TLS servers. Only a `CryptographicException` counts as damaged; an IO error is passed on, so a locked file never costs the user their pairings.
- [x] **Step 4: Run the tests;** expected: pass. **Step 5: Commit.**

### Task 3: Store, codes, limiter, authenticator (desktop)

**Files:** Create `RemoteDeviceStore.cs`, `PairingCodes.cs`, `AttemptLimiter.cs`, `RemoteDeckAuthenticator.cs` and their tests.

**Produces:**
- `RemoteDeviceStore(string path)`: `HostId`, `Enabled`, `Port`, `Devices`, `RemoteDevice Pair(string name, string kind, string takeOverId, out string token)`, `RemoteDevice Authenticate(string id, string token)`, `void Remove(string id)`, `event Action Changed`
- `PairingCodes(TimeProvider)`: `PairingCode Issue(string takeOverId)`, `bool TryRedeem(string code, out string takeOverId)`, `void Cancel()`
- `AttemptLimiter(TimeProvider)`: `bool IsBlocked(IPAddress)`, `void Fail(IPAddress)`
- `AuthResult RemoteDeckAuthenticator.Authenticate(RemoteDeckMessage first, IPAddress remote)`

- [x] **Step 1: Write failing tests:** a paired device authenticates with its token after the store is reloaded; the file contains no token; a removed device stays in the file, fails to authenticate and can be taken over with the same id; taking over invalidates the old token; unknown JSON fields survive a save; a damaged file is kept as `.bad`; a code works once; it fails at 2:00 minutes; a new code replaces the previous one; a wrong code does not use up the right one; the sixth attempt after five failures is `rate-limited` even with a valid code, and allowed again after a minute; major version 2 gives `protocol-version` and does not use up the code.
- [x] **Step 2: Run;** expected: build failure. **Step 3: Implement.** Ids are 16 hex characters. Tokens are compared in constant time. Saving writes a temporary file and moves it. **Step 4: Run;** expected: pass. **Step 5: Commit.**

### Task 4: Server and sessions (desktop)

**Files:** Create `RemoteDeckSession.cs`, `RemoteDeckServer.cs`, `RemoteDeckService.cs`; modify `LoupixDeck.csproj` (framework reference), `ServiceCollectionExtensions.cs` (`AddRootServices`), `App.axaml.cs` (start after the window exists).

**Produces:**
- `RemoteDeckServer`: `Task StartAsync(int port, X509Certificate2 certificate)`, `Task StopAsync()`, `int Port`, `IReadOnlyCollection<RemoteDeckSession> Sessions`, `event Action SessionsChanged`, `void Disconnect(string deviceId, string reason)`
- `IRemoteDeckService`: `RemoteDeckState State` (`Off`, `Starting`, `Running`, `Failed`), `string Error`, `bool PortInUse`, `int Port`, `IReadOnlyList<RemoteDeviceInfo> Devices` (with `IsConnected`, `IsRemoved`), `event Action Changed`, `Task SetEnabledAsync(bool)`, `Task SetPortAsync(int)`, `PairingOffer CreateOffer(string takeOverId)`, `void CancelOffer()`, `void Remove(string id)`, `void StartIfEnabled()`

- [x] **Step 1: Write failing tests** over a real loopback connection with `ClientWebSocket`: pairing, then `hello` with the issued token, both get `welcome`; a reused code gets `code-invalid`; a client that checks a foreign fingerprint fails in the handshake; silence closes the connection after the timeout (shortened by an option); a 20 KiB first message and binary data close it; a second connection of the same device closes the first with `replaced` and stays registered; `Remove` closes with `removed`, and the next `hello` gets `token-invalid`; starting on a used port reports `PortInUse`; after `StopAsync` the port refuses connections.
- [x] **Step 2: Run;** expected: build failure.
- [x] **Step 3: Implement.** Use `WebApplication.CreateEmptyBuilder`, so environment variables and an `appsettings.json` in the working directory have no effect, and replace `IHostLifetime`, because the default one takes over SIGTERM, which `App` handles. At most 16 unauthenticated connections at a time.
- [x] **Step 4: Run all test projects;** expected: pass. Check the publish scripts for framework-dependent builds. **Step 5: Commit.**

### Task 5: Remote decks window (desktop)

**Files:** Create `RemoteDecksViewModel.cs`, `RemoteDecksWindow.axaml(.cs)`; modify `MainShellViewModel.cs`, `MainWindow.axaml`, `App.axaml.cs`, `Directory.Packages.props` (QRCoder), the three language files.

**Consumes:** `IRemoteDeckService`.

- [x] **Step 1: Implement the window:** switch, port field with Apply, error text, list of devices with state and Remove (asks first), "Add device" with a choice between a new device and each existing or removed one, the QR code with remaining time, a button to copy the link. The code is cancelled when the window closes and the panel closes by itself after a successful pairing.
- [x] **Step 2: Build** for Windows and with `-r linux-x64 -p:OS=Unix` (without the second one a Windows machine compiles the `WINDOWS` branches); expected: no errors.
- [x] **Step 3: Start LoupixDeck** and check the window without a connected deck, in both themes. **Step 4: Commit.**

### Task 6: Protocol and connection (app)

**Files:** Create `protocol/*`, `connection/*` and tests in `app/src/test`; modify the version catalog and `app/build.gradle.kts`.

**Produces:**
- `PairingLink.parse(text: String): PairingLink?`
- `HostConnection(client info)`: `suspend fun pair(link): Outcome`, `suspend fun connect(host): Outcome`, `val state: StateFlow<ConnectionState>`, `fun close()`
- `Failure`: `Unreachable`, `WrongCertificate`, `UpdateHost`, `UpdateApp`, `CodeInvalid`, `TokenInvalid`, `RateLimited`, `Removed`, `Replaced`, `Lost`

- [x] **Step 1: Write failing tests:** the link of the desktop test parses to the same values; links with a missing part, another scheme or a higher major version are refused, the latter as "update"; with a mock TLS server: the right fingerprint connects, a foreign one gives `WrongCertificate`; an unreachable first address falls through to the second; a `rejected` message maps to its failure; a `ping` is answered with the same `n`.
- [x] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest`; expected: failure. **Step 3: Implement.** Addresses are tried one after the other with a connect timeout of 3 seconds. **Step 4: Run;** expected: pass. **Step 5: Commit.**

### Task 7: Storage, scanner and screens (app)

**Files:** Create `storage/*`, `pairing/*`, the screens and `PadViewModel`; modify `MainActivity.kt`, the manifest and strings; delete `StartScreen.kt`.

- [x] **Step 1: Implement storage.** A JSON file in `noBackupFilesDir`; the token is encrypted with AES-GCM and a Keystore key. A host whose token cannot be decrypted stays listed and asks to be paired again.
- [x] **Step 2: Implement the screens:** host list with remove, pairing by camera or pasted link, connection state with retry and "pair again". Ask for `ACCESS_LOCAL_NETWORK` before the first connection on SDK 37 and explain a refusal.
- [x] **Step 3: Run** `assembleDebug`, `lintDebug` and `assembleRelease`; expected: no errors. **Step 4: Commit.**

### Task 8: Verification on the phone

- [x] **Step 1:** Pair against the running LoupixDeck, reconnect after an app restart, remove the device on the desktop, take it over again. Portrait and landscape, English and German.
- [x] **Step 2:** Expired code, reused code, foreign certificate, port in use, server off, refused permissions.
- [x] **Step 3:** Start the server on Linux.
- [x] **Step 4:** Update the status in `CLAUDE.md` and record in the design what `ACCESS_LOCAL_NETWORK` requires. Commit.
