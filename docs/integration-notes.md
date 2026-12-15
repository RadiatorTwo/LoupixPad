# Integration notes

First review of LoupixDeck's device management, done at commit `6ff8c6bb` as input for planning. This
is a description of the existing code and a list of open questions, not a design. Paths are relative
to the `LoupixDeck/` project folder in the LoupixDeck repository.

## Decided

- LoupixPad is its own repository. The desktop side of the API lives in LoupixDeck.
- LoupixPad gets its own device class in LoupixDeck instead of emulating an existing model at the
  transport.
- LoupixDeck renders only what it renders for real devices: the content of the keys. The app renders
  its own user interface.
- Each device has one grid size for all pages. It is set in LoupixDeck, because the button
  assignments depend on it.
- The app animates page changes itself. LoupixDeck sends only the new key images, not the frames of
  the slide.
- LoupixDeck sends the wallpaper separately and the app draws it behind the grid, so key images need
  transparency.
- The app has dials, shown as vertical bars the user swipes. In landscape they sit left and right of
  the grid, in portrait next to each other below it. The portrait layout is tentative until it has
  been tried on the phone.
- Swiping a bar is relative, like turning a dial: the value does not jump to the touched position.
  Tapping a bar presses the dial.
- Portrait and landscape show the same grid, so every key keeps its row and column.
- Pairing works by QR code: LoupixDeck shows it, the app scans it. It carries the host's addresses
  and what the app needs to verify the encrypted connection. Pairing happens once per phone and host;
  LoupixDeck lists paired devices and can remove them.
- Network access is off in LoupixDeck by default.
- The number of dials, 0 to 6, is set in LoupixDeck per device, like the grid.

## How LoupixDeck manages devices today

| Concern | Where | What it does |
| --- | --- | --- |
| Model catalog | `Registry/DeviceRegistry.cs` | Static list of supported models, keyed by USB VID/PID, each with a device class and a fixed `DeviceGeometry` |
| Geometry | `Registry/DeviceGeometry.cs` | Key size, columns, rows, panel size, strips, and flags for vibration and LED buttons |
| Identity | `Registry/ResolvedDevice.cs` | Model plus serial; `ScopeKey` (`slug_serial`) identifies one unit |
| Detection | `Utils/ActiveDeviceResolver.cs` | `ResolveAll()` scans USB and adds the virtual device, if one was requested |
| Attach and detach | `Services/HotPlug/HotPlugManager.cs` | Compares the scan with the running hosts, raises `DeviceAttached` and `DeviceDetached` |
| Running devices | `Services/DeviceHostRegistry.cs` | One `DeviceHost` (identity, child DI container, controller) per device; several run in parallel |
| Transport | `LoupedeckDevice/Serial/ISerialConnection.cs` | Byte-level link the device classes talk to |

## Existing virtual device

`--virtual-device <slug>` starts a supported model without hardware. It is the closest existing
relative of LoupixPad:

- `VirtualSerialConnection` implements `ISerialConnection`. It acknowledges every command, and its
  `Inject` method feeds input frames in as if the hardware had sent them.
- `VirtualDeviceState` decodes the RGB565 framebuffer writes and reports frame, LED, brightness and
  vibration changes through events.
- Everything above the transport runs unchanged: controller, pages, plugins and rendering.

## Drawing and input in the device class

`LoupedeckDevice/Device/LoupedeckDevice.cs` is the base class of all models. The controller mostly
draws through virtual methods that address keys by index: `DrawTouchButton`, `DrawTouchSlot`,
`DrawTouchSlotsAtomic`, `DrawTouchGridRegion` and `DrawCenterGridRegion`. A device class can override
them and get each key as a bitmap before it is converted to RGB565.

Other output methods are not virtual yet: `DrawScreen` (full-display animations), `SetBrightness`,
`Vibrate` and `ClearDisplays`. Key indexes count row by row, so changing the number of columns moves
existing buttons to other positions unless the stored pages are converted.

## Dials

- A dial reports relative steps (`RotateEventArgs.Delta`), never an absolute position. Pressing it is
  a button event.
- Commands that implement the SDK interface `IAdjustmentCommand` can report their current value as a
  position from 0 to 1 plus a text such as `75%`. Other commands have no value.
- The SDK has no way to set an absolute value.
- `TryGetRotaryIndex` in the controller knows six dials, plus the wheel of the Loupedeck CT.

## What does not fit yet

- **Grid size.** Columns and rows are fixed per model in the static registry. LoupixPad needs them to
  be adjustable per device.
- **One virtual device per process.** `Utils/VirtualDevice.cs` has the constant serial `VIRTUAL` and
  takes a single model from the command line. Several phones need an identity each.
- **Attach and detach.** Detection is a USB scan, and the hot-plug manager never detaches a virtual
  device. Network devices come and go without any USB event.
- **Frame granularity.** `VirtualDeviceState.FrameChanged` only names the display, not the changed
  area. Sending the whole panel for each changed key would waste bandwidth.
- **Image quality.** The device path renders at 90 px per key in RGB565 for the Loupedeck family.
  Phone screens have a much higher resolution.
- **Network server.** LoupixDeck has no WebSocket server and no mDNS code. The WebSocket framing in
  `SerialConnection` is the serial protocol of the hardware.

## Open questions for planning

These were the questions before the design. The approved answers are in the
[remote deck design](superpowers/specs/2026-12-15-remote-deck-design.md), which wins where the two
documents differ.

1. Does the new class derive from `LoupedeckDevice`, or is a common base without serial code split off
   first?
2. What happens to the buttons outside the grid when it shrinks?
3. Does LoupixDeck send finished key images only, or text and animations as separate data?
4. Which image format and key resolution are used, and how are unchanged images avoided?
5. What exactly does the QR code contain, and which scanner does the app use? Android blocks
   unencrypted traffic by default at the app's target SDK.
   SDK 37 also has the permission `ACCESS_LOCAL_NETWORK`; check what it requires for mDNS and
   WebSocket connections.
6. Which serial identifies a phone, so that its config file stays the same across reinstalls?
7. What happens to a device host in LoupixDeck while its phone is disconnected?
8. How do app and desktop agree on a protocol version, and where is the protocol specified?
9. Do the LED buttons of the real devices have a counterpart in the app?
