# Remote deck: LoupixPad as a device in LoupixDeck

Date: 2026-12-15. Status: approved on 2026-12-15.

Points marked **(call)** were proposed while writing this document and approved together with it. Paths without a repository name are relative to the `LoupixDeck/` project folder in the
LoupixDeck repository. Background on the existing code is in
[integration-notes.md](../../integration-notes.md).

## Intent

A phone or tablet becomes a deck for LoupixDeck, similar to Elgato Stream Deck Mobile. In LoupixDeck it
is a full device with its own profiles and pages, next to any USB decks. Later, other clients such as a
web page or an iOS app should be able to use the same interface, so nothing on the desktop side or in
the protocol may depend on Android.

## Goals

- Pair a phone once by QR code, then connect automatically, also after the PC's address changed.
- Keys look and behave as on a real deck, with low latency between touch and command.
- A grid with adjustable rows and columns, and 0 to 6 dials, set per device in LoupixDeck.
- Several phones at the same time.
- Portrait, landscape and immersive fullscreen.
- Existing USB decks, config files and plugins keep working unchanged.

## Non-goals for this version

- The web client and an iOS app. Only the protocol and the naming prepare for them.
- Access from outside the local network.
- Round LED buttons, side strips and the CT wheel in the app **(call)**.
- Setting a dial to an absolute value. It would need an SDK extension.
- Different grids per page, or for portrait and landscape.
- Editing assignments in the app.

## Anti-goals

- Deck logic in the app. Profiles, pages, actions and plugins stay in LoupixDeck.
- A device that can trigger commands without having been paired by the user.
- An open network port for users who do not use this feature.

## Who renders what

LoupixDeck renders only what it renders for real decks: the content of the keys. The app renders its
own interface natively: grid, spacing, key shape, dial bars, press feedback, page animation,
connection state, pairing and settings.

## Approaches

1. **Device class derived from `LoupedeckDevice` (chosen).** It overrides the drawing methods and raises
   the same input events as hardware. Controller, pages, folders and plugins keep working. Small change
   to the base class, low risk for USB decks. It inherits serial code it does not need.
2. **Split a common base without serial code off first.** Cleaner, but 35 files refer to the concrete
   class, and all real decks would need testing again before the app shows anything. It stays possible
   as a later refactoring.
3. **Emulate an existing model at the transport**, as `--virtual-device` does. Rejected: fixed grid,
   RGB565 and whole-panel frames.
4. **A controller of its own.** Rejected: it would duplicate more than 4500 lines of logic.

## Desktop side

### Components

| Component | Scope | Job |
| --- | --- | --- |
| Remote deck server | process | TLS, WebSocket endpoint, authentication. Runs only while enabled |
| Host announcement | process | Announces the server by mDNS while it runs |
| Remote device store | process | Paired devices and their settings, in `remote-devices.json` next to the device configs |
| `RemoteDeckDevice` | device | Device class: turns drawing calls into messages and messages into input events |
| Remote deck layout | device view | Main window view with a grid that follows the configured size |
| Remote decks settings | UI | Switch for the server, QR code, list of paired devices, grid and dial count |

The server is Kestrel through the ASP.NET Core framework reference **(call)**: it brings TLS,
WebSockets and later static files for the web client. `HttpListener` needs administrator setup for TLS
on Windows. The price is size: an empty self-contained app grew by about 14 MB on Windows and Linux
(compressed single file, ReadyToRun, measured with .NET 9), so a release of about 49 MB would become
about 63 MB. The alternative without that growth is `TcpListener` with `SslStream` and
`WebSocket.CreateFromStream`, where the HTTP part and later the file delivery are written by hand.

### Device class and registry

- The class is `RemoteDeckDevice`, the model name "Remote Deck", slug `remote-deck` **(call)**.
- The geometry of a remote deck depends on its settings. Every paired device therefore gets its own
  `DeviceInfo` with its own `DeviceGeometry`. Dependency injection already passes both to the services
  of each device.
- The device object itself gets neither. `LoupedeckDeviceService.StartDevice` creates it through
  `Activator.CreateInstance` with port and baud rate only. Device creation needs a way to build a
  `RemoteDeckDevice` with its geometry and connection, without changing how USB decks are created.
- The store holds columns, rows and dial count, because the geometry is needed before the config is
  loaded.
- The model has no USB identity. It must never match a USB scan, and lookups by VID/PID and by slug have
  to find it.
- `DeviceRegistry.FitOf` treats equal slugs as an exact fit. Package import also compares the number of
  keys, so a package with more keys is already reported. A different shape with the same number of keys
  (3x4 and 4x3) and a smaller grid are not. Packages get optional fields for columns and rows, and the
  import warns when they differ from the target.
- In the base class, `DrawScreen`, `DrawTextButton`, `ShowCenter`, `SetBrightness`, `Vibrate` and
  `ClearDisplays` become overridable, and a device can supply its own connection. Any command that is
  not overridden ends in a connection that acknowledges and drops it, as `VirtualSerialConnection`
  does. Dropped drawing commands are logged in debug builds, so a forgotten one shows up.
- Animated keys are drawn with `show: false` and shown together by `ShowCenter`. The device collects
  them and sends one batch at that point.

### Keys

- Keys are rendered at a fixed 180 px **(call)**. That is twice the 90 px of the Loupedeck family, so
  layers scale cleanly, and a fixed size means stored layers never need rescaling.
- The bitmaps go out before the RGB565 conversion, encoded as WebP with transparency **(call)**.
- The page wallpaper is sent separately and is not baked into the keys. The renderer needs a way to
  leave the wallpaper out. The app draws the wallpaper across the whole screen behind the grid, cropped
  to fill **(call)**.
- Video wallpapers, screensavers and full-display plugin output draw the whole panel through
  `DrawScreen`. The device cuts those frames into key images and limits their rate **(call)**.
- The colour flash of touch feedback is not sent. The app shows its own press feedback at once.
- A page change is not sent as slide frames. The controller takes its existing path without animation;
  the device announces the direction and sends the new keys as one batch.

### Input

- Key press and release enter the existing path for physical keys: a synthetic touch at the centre of
  the key. Press and hold keeps working.
- Dial steps raise `OnRotate`, dial taps raise `OnButton` with the matching knob id. Dials sit on shared
  rotary pages, since the device has no side strips.
- When a connection drops, all held keys and dials are released.

### Dials

LoupixDeck sends each dial's label and, for adjustment commands, its value from 0 to 1 and its text.
Today `RefreshDialsForCommand` and the indicator updates do nothing on devices without side strips. They
need a path that tells the remote deck about a changed value.

### Changing the grid

- A key keeps its row and column. Keys outside a smaller grid are parked in the page and return when the
  grid grows again.
- Pages store buttons as a flat list by index, so a resize reorders every page of every profile,
  including custom folders. Parked keys are a new optional field, so other configs are not affected.
- Limits: 1 to 8 columns and 1 to 8 rows, default 4 columns and 3 rows, 2 dials **(call)**.
- Geometry is fixed while a device runs. Applying a new grid detaches the device and attaches it again.

### Attach and detach

- A remote device attaches when it has authenticated, through the same path in `App.axaml.cs` as a
  hot-plugged USB device.
- If the connection drops, the device stays attached for 10 seconds **(call)**. A reconnect in that time
  gets the full state again. After that it detaches as if it had been unplugged; its config stays.
- The USB reconcile in `HotPlugManager` must leave remote devices alone, as it does for virtual ones.
- The config file follows the existing rule in `DeviceConfigPath`: the first unit gets
  `config_remote-deck.json`, others get their id in the name.

## Pairing and security

1. The user turns on remote decks in the settings. LoupixDeck creates a self-signed certificate once and
   keeps it in the config folder, readable only by the user.
2. "Add device" shows a QR code. It is valid once and for two minutes **(call)**.
3. The QR code is a URL, `https://<address>:<port>/pair#...`. The part after `#` carries the protocol
   version, host id, host name, all LAN addresses, the fingerprint of the certificate's public key and
   the one-time code. Browsers do not send that part over the network, and a later web client can use
   the same QR code.
4. The app connects by TLS and accepts only that fingerprint. It sends the one-time code, its name and
   its type.
5. LoupixDeck issues a device id and a random 256-bit token. It stores only a hash of the token; the app
   keeps the token in storage protected by the Android Keystore and excluded from backups.
6. Later connections present id and token. Removing a device in LoupixDeck invalidates the token and
   closes the connection. The config file and the device's settings are kept **(call)**.

The device id serves as the device's serial. After reinstalling the app or pairing again, a phone would
get a new id and with it an empty deck. The "Add device" dialog therefore offers to take over an
existing or removed device. The phone then gets that device's id, and with it the config, grid and dials
**(call)**.

Wrong codes and tokens are rate-limited. Unauthenticated connections are closed after a few seconds and
cannot trigger anything.

## Protocol

- WebSocket over TLS. Control messages are JSON text, images are binary messages.
- The first message of each side states the protocol version and capabilities. A different major version
  ends the connection with a reason the app can show ("Update LoupixDeck" or "Update LoupixPad"). Unknown
  message types and fields are ignored, so minor versions can add to it.
- The specification lives in `docs/protocol.md` in the LoupixPad repository **(call)** and is written
  before the code of the first stage.

| Direction | Message | Content |
| --- | --- | --- |
| client to host | pair, hello | one-time code, or id and token; version, name, type |
| host to client | welcome, rejected | version, host name; reason |
| host to client | layout | columns, rows, dial count, key size |
| host to client | image (binary) | image id and data |
| host to client | keys | list of key index and image id, with an optional page change direction |
| host to client | wallpaper | image id, opacity |
| host to client | dials | label, value and text per dial |
| host to client | pages | number of pages and the current one |
| host to client | brightness, vibrate, off | device state |
| client to host | key | index, down or up |
| client to host | dial | index and steps, or down or up |
| client to host | page | next or previous |
| both | ping, pong | connection check |

Image ids are content hashes. The client keeps a cache with a size agreed in the greeting, and the host
sends an image only if the client does not have it. For every key only the newest image waits to be sent;
older ones are dropped, so a slow network lowers the frame rate and never builds up delay. Input
messages are never dropped or merged, except that dial steps of one dial may be added up.

## App

- Kotlin and Compose, one Gradle module with packages for protocol, connection, pairing, storage and UI.
- Screens: hosts (paired and discovered), pairing by QR code, deck, settings.
- The app finds paired hosts by host id through mDNS and falls back to the addresses it knows.
  Unpaired hosts appear in the list with a hint to scan the QR code.
- The QR scanner must work without Google Play services **(call)**. Without camera permission the user
  can paste the pairing link.
- On start the app connects to the last used host. After a lost connection it retries with growing
  pauses, at most 10 seconds apart, and keeps the last picture dimmed with a status line **(call)**.
- The connection runs only while the deck is visible **(call)**. The display stays on meanwhile.
- The host's brightness sets the brightness of the app window only, not of the phone **(call)**.
- `ACCESS_LOCAL_NETWORK` is a runtime permission in the group "Nearby devices". Android 17 enforces it
  for apps with `targetSdk` 37 or higher, for connections to LAN addresses as well as for mDNS. Without
  it a TCP connection runs into a timeout that looks like a host that is switched off, so the app asks
  before the first connection and names the permission when it is refused.

### Deck layout

- Portrait and landscape show the same grid. Keys are square and as large as fits.
- Landscape: vertical dial bars at full height, up to three on each side of the grid.
- Portrait: vertical dial bars next to each other below the grid. Tentative until tried on the phone.
- Swiping a bar is relative: up is clockwise, one step per fixed distance. The value never jumps to the
  finger. A tap presses the dial. Bars without a value show only their label.
- A small page indicator shows the current page. Tapping its sides or swiping it changes the page
  **(call)**. Swiping across the keys does not, because a key fires on touch and waiting for a possible
  swipe would delay every press.

## Error handling

- Port in use: the settings show the error and let the user choose another port. The server does not
  switch ports silently, because paired devices remember it.
- Certificate does not match: the app refuses the connection and offers to pair again.
- Token rejected: the app says that the device was removed and offers to pair again.
- A failed image or a dropped connection never affects other devices. Network code never blocks the
  render or UI thread.

## Stages

Each stage is usable on its own and gets its own pull request per repository.

1. **Connection:** protocol document, server, certificate, pairing, greeting; host list and scanner in
   the app. Checks the Android network permission.
2. **Keys:** `RemoteDeckDevice`, key images, presses, attach and detach, main window layout; deck screen
   with the default grid.
3. **Everyday use:** mDNS, reconnect, several phones, brightness, vibration, immersive mode.
4. **Grid and dials:** settings for size and dial count, parking of keys, dial bars with values.
5. **Polish:** separate wallpaper, page indicator and page animation, full-display content.

## Verification

Every stage is tried on the phone against a running LoupixDeck, in portrait and landscape. In addition:

- Stage 1: pairing with an expired or reused code fails, and so does a connection with a foreign
  certificate.
- Stage 2: a USB deck or `--virtual-device` works next to the phone and looks as before. An old config
  loads unchanged.
- Stage 3: Wi-Fi off and on, PC standby, two clients at once.
- Stage 4: shrinking and growing the grid brings every key back to its place, also in folders.
- Latency from touch to command and from command to new image is measured in stage 2 and recorded.
- Windows and Linux builds both run the server.

## Left to the builder

Libraries for mDNS, QR codes and the Android WebSocket client, the default port, exact message field
names, timeouts and rate limits, class boundaries inside the components, and the visual design within
the layout above.
