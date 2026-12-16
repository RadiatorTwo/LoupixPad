# Remote deck stage 4: grid and dials — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The user sets columns, rows and dials of every phone in LoupixDeck. Keys survive a smaller grid, and the phone shows dials as bars with label and value that can be turned and pressed.

**Architecture:** A `RemoteDeckShape` per paired device lives in the store and replaces the fixed geometry. A new shape gives the device a new link, ends the connection and attaches the device again; the config is fitted to the shape while it loads. Dial values go from the controller through the device into the link, which sends only what changed. The app draws the bars around the grid, with layout and swipe rules in plain functions.

**Tech Stack:** .NET 10, Avalonia 12, xUnit; Kotlin, Compose, JUnit 4. No new dependencies.

**Spec:** [2026-12-15-remote-deck-design.md](../specs/2026-12-15-remote-deck-design.md), [protocol.md](../../protocol.md) (becomes 1.3 in task 1)

**Branches:** `feature/grid-and-dials` here, `feature/remote-deck-grid-dials` in LoupixDeck (`../LoupixDeck-wt-remote-deck`), both from `origin/master` with stage 3 merged. Desktop paths are relative to `LoupixDeck/` there, tests to `LoupixDeck.RemoteDeck.Tests/`.

## Global Constraints

- USB decks, old configs and plugins behave as before. No SDK change. Files of stage 3 (`remote-devices.json`, `config_remote-deck*.json`, `hosts.json`) load without loss.
- Limits: 1 to 8 columns, 1 to 8 rows, 0 to 6 dials. Default 4 columns, 3 rows, 2 dials. Keys stay at 180 px.
- Protocol 1.2 and 1.3 work with each other in both directions. Nothing in the protocol depends on Android.
- Plugin code (`GetAdjustmentValue`, folder `GetValue`) never runs on the UI thread, the input thread or under `SkiaRenderGate.Sync`.
- The value of a dial never jumps to the finger. Turning is relative; up is clockwise.
- Desktop strings go into `en`, `de` and `es`, app strings into `values` and `values-de`.
- Nothing is pushed. No AI attribution in commits.

## Decisions

- **A new grid ends the connection** without `rejected`. The client reconnects after half a second, as after any drop, and gets the new `layout`. No second layout within a connection, so clients of version 1.2 cope as well.
- **`turn` and `values` as field names.** `steps` and `dials` already have another type in `vibrate` and `layout`, and both sides parse all messages into one class.
- **Parked keys belong to their page** and keep row and column. In a folder, a key whose cell is taken by the Back or Next tile is parked too. Otherwise opening the folder would move it to another cell for good.
- **The config remembers the grid its pages were saved with.** Without that field it is 4 x 3, which was the only grid so far. Fitting happens while the config loads, so a grid changed while the phone was away works the same way.
- **Dials are only hidden, never parked.** A rotary page keeps more dials than the device has; this is already so for imported pages.
- **Existing phones get the two default dials** with this version.
- **Packages only warn** about a different grid, as the design says. Imported keys are not rearranged.
- **Not in this stage:** page indicator, page direction, separate wallpaper (5).

## Review Focus

1. The grid changes while the phone is connected and a key is held: the key is released, no old config overwrites the new one, and the device comes back with the new grid (task 3).
2. The grid changes back and forth within a second, or while the phone is away: one device, last shape, no key lost (tasks 2 and 3).
3. A plugin reports NaN, a value outside 0 to 1, throws, or blocks for seconds: the bar shows no value or a clamped one, and keys and turns go on working (tasks 4 and 5).
4. A dial is turned very fast, or a plugin refreshes its value hundreds of times a second: every step counts, and the messages stay limited (tasks 4 and 5).
5. The finger leaves the bar, a second finger lands on it, or the connection drops during a swipe: no press by accident, nothing stays held (tasks 4 and 7).

## Tasks

### Task 1: Protocol 1.3 (both)

**Files:** modify `docs/protocol.md`; desktop `Services/RemoteDeck/RemoteDeckProtocol.cs`, `ProtocolTests.cs`; app `protocol/Messages.kt`, `ProtocolTest.kt`

**Produces:**
- Desktop: `RemoteDeckMessage.Values` (`IReadOnlyList<DialValue>`), `Turn` (`int?`); `DialValue(int Index, string Label, double? Value, string Text)`; types `Dials`, `Dial`.
- App: `Message.dials: Int?`, `values: List<DialValue>?`, `turn: Int?`; `DialValue(val index: Int, val label: String = "", val value: Double? = null, val text: String? = null)`; types `DIALS`, `DIAL`.

- [x] Specify, with the version raised to 1.3 in text and examples:
  - `dials` in `layout` is 0 to 6. Dials are counted from 0. With dials on both sides, the first half (rounded up) is on the left, each side in order. A host without dials sends 0.
  - Host to client: `{ "type": "dials", "values": [{ "index": 0, "label": "Volume", "value": 0.42, "text": "42%" }] }`. Sent after `layout` and on changes. An entry replaces everything known about that dial; dials that are not listed stay as they are. `value` is from 0 to 1. A missing `value` means a dial without a scale, a missing `text` one without a caption. It is not answered.
  - Client to host: `{ "type": "dial", "index": 0, "turn": -3 }`, positive is clockwise, -100 to 100 without 0, and steps may be added up. `{ "type": "dial", "index": 0, "down": true }` and `false` for a press. The host ignores an unknown index, a turn outside the range, and a repeated `down` or `up`. Held dials are released when the connection ends.
  - Layout: when the user changes the grid, the host closes the connection without `rejected`. The client connects again and gets the new `layout`.
- [x] Test each message against the JSON above on both sides, see the tests fail, implement, see them pass.
- [x] Commit in each repository.

### Task 2: Fit a config to a shape (desktop)

**Files:** create `Services/RemoteDeck/RemoteDeckShape.cs`, `Services/RemoteDeck/ShapeFitter.cs`, `Models/ParkedKey.cs`; modify `Models/TouchButtonPage.cs`, `Models/LoupedeckConfig.cs`; test `ShapeFitterTests.cs`

**Produces:**
- `sealed record RemoteDeckShape(int Columns, int Rows, int Dials)` with `static RemoteDeckShape Default` (4, 3, 2), `static RemoteDeckShape From(int? columns, int? rows, int? dials)` (missing values become the default, others are clamped to the limits), `DeviceGeometry Geometry` (the values of today's `RemoteDeckDevice.KnownGeometry` with this grid).
- `sealed class ParkedKey { int Row; int Column; TouchButton Button; }`, `TouchButtonPage.ParkedKeys` (`List<ParkedKey>`, written only when not empty).
- `LoupedeckConfig.GridColumns`, `GridRows` (`int?`, not written when null; only remote decks set them).
- `static class ShapeFitter { static void Fit(LoupedeckConfig config, RemoteDeckShape shape); }`

- [x] Tests:
  - `ShrinkAndGrowBringsEveryKeyBack`: a 4 x 3 page with 12 different keys goes to 3 x 2, 8 x 8, 1 x 1 and back to 4 x 3. Every key object is at its old index with its old `Index`, and `ParkedKeys` is empty. Also through JSON between the steps.
  - `KeyKeepsRowAndColumn`: from 4 to 5 columns, the key at index 4 is at index 5 and index 4 is empty.
  - `FolderTilesParkInsteadOfMoving`: a folder with two pages, keys on all free cells, 4 x 3 to 4 x 2 and back. Nothing lies under a Back or Next tile in between (`FolderGrid.BackSlotIndex`, `NextSlotIndex`), and afterwards all keys are in their old cells. Nested folders too.
  - `OccupiedCellKeepsTheParkedKey`: when the old cell is in use, the parked key stays parked.
  - `EveryProfileIsFitted`: pages in inactive workspaces and profiles, in `CompanionLink.OwnProfiles` and in `ParkedCompanionProfiles.Profiles`. Folders with `IsMirror` are left alone.
  - `OldConfigIsFourByThree`: a config of stage 3 without the new fields is unchanged by the default shape except for dials added up to 2; with 5 x 3 its keys keep row and column.
  - `DialsOnlyGrow`: 6 assigned dials, shape with 1 dial: all 6 stay in the page.
- [x] Implement `Fit`. Nothing to do for touch pages when the stored grid equals the shape. Otherwise, for each page: place the keys of the page first and the parked ones after them, each at its row and column, when that cell is inside the grid, not covered by a folder tile and free. Keys move as objects. Those that do not fit are parked, unless `ButtonSnapshot.IsEmpty`. Surplus keys of imported pages count with the old columns, so they are parked below the grid. Then pad the rotary pages and store the new grid.
- [x] Run the test project, commit.

### Task 3: Shape per device (desktop)

**Files:** modify `Services/RemoteDeck/RemoteDeviceStore.cs`, `RemoteDeckLink.cs`, `RemoteDeckLinks.cs`, `RemoteDeckServer.cs`, `RemoteDeckSession.cs`, `RemoteDeckService.cs`, `LoupedeckDevice/Device/RemoteDeckDevice.cs`, `ServiceCollectionExtensions.cs`, `App.axaml.cs`, `Controllers/IDeviceController.cs`; test `AuthenticationTests.cs`, `LinkTests.cs`, `ServerTests.cs`

**Consumes:** task 2.

**Produces:**
- `RemoteDevice.Shape`, `RemoteDeviceInfo.Shape`, `RemoteDeviceStore.SetShape(string id, RemoteDeckShape shape)`; optional `columns`, `rows`, `dials` in `remote-devices.json`.
- `RemoteDeckLink(string deviceId, RemoteDeckShape shape)`, `RemoteDeckLink.Shape`, `RemoteDeckLinks(TimeSpan detachDelay, Func<string, RemoteDeckShape> shapeOf)`, `RemoteDeckLinks.Replace(string deviceId)`, `RemoteDeckLink RemoteDeckLinks.Connect(...)`; `RemoteDeckDevice.Link`.
- `IRemoteDeckService.SetShape(string deviceId, RemoteDeckShape shape)`; `Task IDeviceController.SaveConfigAsync()` (exists in the class).

- [x] Tests:
  - A `remote-devices.json` of stage 3 gives every device the default shape. A stored shape survives a reload, a removal and a takeover. Values outside the limits in the file are clamped.
  - `NewShapeStartsOver`: with a connected client, `SetShape` closes the socket without `rejected`. The deck is detached, also when the client never returns. The next connection gets `layout` with the new numbers, then keys starting with batch 1. The end of the old connection does not detach the new deck. The same shape again does nothing.
  - `HeldKeyIsReleasedByANewShape`.
  - The device has the columns, rows, key count and `RotaryCount` of its link, and a press on the last key of an 8 x 8 grid raises `OnTouch` with slot 63.
- [x] Implement. `Replace` ends the old link's loops and releases its held input, creates the new link, marks the deck as detached and raises `AttachedChanged`. The server then closes the session with `EndpointUnavailable`. `Register` uses the link that `Connect` returns, so a shape set in between cannot leave it on the old one. A link is no longer the same one for as long as the app runs; correct the comment at `RemoteDeckLinks.Get`.
- [x] `AddDeviceServices` fetches the link once, derives geometry from it (`resolved` with a changed `Info`), gives the same link to the device and calls `ShapeFitter.Fit` after `EnsureDefaultProfile`, for remote decks only.
- [x] `ReconcileRemoteDecksAsync` also detaches a host whose device does not run on the current link. Before attaching a deck that it detached, it awaits `SaveConfigAsync` of the old controller, because the save in `Shutdown` is only queued and would overwrite the fitted config. A deck that was selected in the main window is selected again.
- [x] Run all test projects (`dotnet test LoupixDeck.slnx`), commit.

### Task 4: Dials in link and device (desktop)

**Files:** modify `Services/RemoteDeck/RemoteDeckLink.cs`, `LoupedeckDevice/Device/LoupedeckDevice.cs`, `RemoteDeckDevice.cs`; test `LinkTests.cs` (device tests are there too)

**Consumes:** `DialValue`, `Turn` (task 1), `RemoteDeckLink.Shape` (task 3).

**Produces:**
- `RemoteDeckLink.SetDials(IReadOnlyList<DialValue> dials)`, events `DialTurned(int index, int steps)`, `DialPressed(int index, bool down)`.
- `virtual bool LoupedeckDevice.ShowsDialValues` (`false`), `virtual void LoupedeckDevice.SetDials(IReadOnlyList<DialValue> dials)` (does nothing); protected `EmitButton(ButtonType, ButtonEventType)` and `EmitRotate(ButtonType, sbyte)`.

- [x] Tests:
  - `OnlyChangedDialsAreSent`: two dials, then one new value, gives a message with both and one with the changed dial. The same values again send nothing. A client that connects later gets all dials after `layout`.
  - `DialFloodIsLimited`: 500 values within 100 ms lead to at most 6 messages, and the last one has the last value. No message while two batches are unanswered.
  - `OddValuesAreTamed`: NaN and infinity become a missing value, 1.7 becomes 1, a null label an empty one.
  - `TurnsArriveInOrder`: turns and key presses raise their events in the order they came. Index 2 of 2 dials, 0, 101 and -101 are ignored. Nothing is merged or dropped.
  - `HeldDialIsReleased` on disconnect; a repeated `down` is ignored.
  - The device raises `OnRotate` and `OnButton` with `KNOB_TL, KNOB_CL, KNOB_BL, KNOB_TR, KNOB_CR, KNOB_BR` for dials 0 to 5.
- [x] Implement. All input goes through the existing input channel. Dials leave in the send loop, before the keys, with its pause of 33 ms and its stop at two unanswered batches.
- [x] Run the test project, commit.

### Task 5: Values from the controller (desktop)

**Files:** create `Controllers/LoupedeckLiveSController.DialValues.cs`, `Services/RemoteDeck/LatestOnly.cs`; modify `Controllers/LoupedeckLiveSController.cs`; test `LatestOnlyTests.cs`

**Consumes:** `ShowsDialValues`, `SetDials` (task 4).

**Produces:** `private void RefreshDialValues()` in the controller; `sealed class LatestOnly(Func<Task> work) { void Request(); }`, which runs `work` in the background, never twice at a time, and once more when a request came meanwhile.

- [x] Test `LatestOnly`: 100 requests during a slow run lead to exactly one more run; a run that throws does not stop later ones.
- [x] Implement `RefreshDialValues`. It does nothing unless `ShowsDialValues`. Otherwise it collects, for each dial of the device:
  - while a plugin folder is open, label and value of its `RotaryOverrides`, as `FolderStripOverrides` and `PullFolderDialValues` do, with index 0 to 5;
  - while exclusive mode owns `RotaryTurn`, an empty label and no value;
  - otherwise `DisplayText` and `ResolveDialAdjustmentValue` of the current rotary page.
  One dial that throws has no value; the others are sent.
- [x] Call it at the start of `RedrawSideStrips`, which already runs on start, page and workspace change, wake and the end of takeovers, and from `RefreshDialsForCommand` (when a shown dial is bound to the command), `RefreshAdjustmentIndicator`, `OnRotaryPageChanged`, `OnExclusiveStateChanged` and `RedrawFolderState`, each before its check for side strips. Listen to `PropertyChanged` of the shown dials as `LoupedeckLiveSController.DialLabels.cs` does, so an edited label or command appears at once; `Shutdown` lets go of them.
- [x] Run all test projects. Try it with `--virtual-device` for a deck with side strips: strips as before. Commit.

### Task 6: Settings, main window and packages (desktop)

**Files:** modify `ViewModels/RemoteDeck/RemoteDecksViewModel.cs`, `Views/RemoteDecksWindow.axaml`, `Views/Devices/RemoteDeckLayout.axaml(.cs)`, `ViewModels/MainWindowViewModel.cs`, `Models/Portable/ProfilePackageManifest.cs`, `Services/Portable/ProfilePackageService.cs`, strings; test `PackageGridTests.cs`

**Consumes:** `IRemoteDeckService.SetShape`, `RemoteDeviceInfo.Shape` (task 3).

**Produces:** `ProfilePackageManifest.SourceColumns`, `SourceRows` (`int?`, not written when null); `public static string ProfilePackageService.GridWarning(ProfilePackageManifest manifest, DeviceGeometry target)` (null when the grids are equal or the source is unknown).

- [x] Each row in the list of devices gets selectors for columns (1 to 8), rows (1 to 8) and dials (0 to 6) and "Apply" / „Übernehmen“, enabled only when something differs. A refresh of the list (connect, disconnect) keeps a choice that was not applied yet. Hint: "Keys outside a smaller grid are kept and return when the grid grows again." / „Tasten außerhalb eines kleineren Rasters bleiben erhalten und kehren zurück, wenn es wieder wächst.“ A write error is shown like the one of a removal.
- [x] Main window: keys stay square for every grid, as large as fits into 640 x 480. Below them is one knob per dial with its label, only as many as the device has, with selection, editor, drag and drop and context menu as in `LoupedeckLiveSLayout`, and its rotary page pager. Without dials, knobs and pager are hidden.
- [x] Test `GridWarning`: 3 x 4 into 4 x 3 and 4 x 3 into 5 x 3 warn and name both grids, equal grids and an old package without the fields do not. Export writes the fields, `ClassifyDevice` adds the warning to its parts, also when the slugs are equal.
- [x] Look at it in the running app with 1 x 1, 4 x 3 and 8 x 8, and with 0, 2 and 6 dials. Run all test projects, commit.

### Task 7: Dial bars (app)

**Files:** modify `deck/Deck.kt`, `ui/DeckScreen.kt`, `ui/PadApp.kt`, strings; create `deck/DialSwipe.kt`, `ui/DeckArrangement.kt`, `ui/DialBar.kt`; test `DeckTest.kt`, `DialSwipeTest.kt`, `DeckArrangementTest.kt`

**Consumes:** `DialValue`, `turn` (task 1).

**Produces:**
- `DeckState.dials: List<DialState> = emptyList()`, `data class DialState(val label: String = "", val value: Double? = null, val text: String? = null)`; `Deck.turn(index: Int, steps: Int)`, `Deck.pressDial(index: Int)` (sends down, then up).
- `class DialSwipe(stepPx: Float, slopPx: Float) { fun move(dy: Float): Int; val isTap: Boolean }`
- `fun arrangeDeck(width: Float, height: Float, columns: Int, rows: Int, dials: Int): DeckArrangement` in dp, with `data class DeckArrangement(val keySize: Float, val left: Int, val right: Int, val below: Int, val barWidth: Float, val barHeight: Float)`
- `DeckScreen(..., onTurn: (Int, Int) -> Unit, onDialPress: (Int) -> Unit)`; `@Composable fun DialBar(number, state, onTurn, onPress, modifier)`.

- [x] Tests:
  - `Deck`: `layout` with 2 dials gives two empty ones, without the field none, with 9 six. `dials` replaces the listed ones completely, ignores unknown indexes, clamps the value, does not change `batch` and sends no `shown`.
  - `DialSwipe`: with a step of 10, moves of -4, -4, -4 give 0, 0, 1 and keep 2 over; -35 gives 3; down gives negative steps; a change of direction drops what is left over and needs a full step. `isTap` is true until the movement reaches the slop once, and stays false after that.
  - `arrangeDeck`: landscape (wider than high) puts 1, 2, 3, 5 and 6 dials as 1+0, 1+1, 2+1, 3+2 and 3+3 on the sides at full height; portrait puts all below. Without dials the key size is today's. For every grid and dial count on 360 x 780 and 780 x 360, everything fits on the screen, and bars are at least 44 wide and, in portrait, 140 high.
- [x] Implement `DialBar`: a rounded bar filled from the bottom up to `value`, `text` in the middle, `label` at the bottom, each on one line with an ellipsis. Without a value there is no fill, only the label. Touching brightens it at once. A step is 14 dp. One finger controls a bar until it lifts, also outside; others are ignored on that bar. A lift without movement presses the dial; a cancelled gesture does not. Bars and keys work at the same time.
- [x] In portrait, the bars keep clear of the gesture area at the bottom (`WindowInsets.safeGestures`). Off, dimmed and status overlay cover the bars as they do the keys.
- [x] For TalkBack: the label, or "Dial 1" / „Regler 1“, the text as state, click to press, and the actions "Turn up" / „Hochdrehen“ and "Turn down" / „Herunterdrehen“.
- [x] `:app:testDebugUnitTest`, `:app:lintDebug`. On the phone in both orientations with 0, 1, 2, 3 and 6 dials. Show the portrait layout to the user, because the design calls it tentative. Commit.

### Task 8: Verification

- [x] All desktop test projects; build for Windows and Linux (`-r linux-x64 -p:OS=Unix`); app unit tests and lint.
- [x] Back up the config folder first. Then start with the files of stage 3: same keys in the same cells, two dials added.
- [x] On the phone: 4 x 3 to 3 x 2, 8 x 8 and back, with keys in all cells, on two pages, in a folder with two pages and in an inactive profile. Every key is back in its place and runs its command. Also with the phone away during the change.
- [x] Dials on the phone: volume turned slowly and fast, pressed, changed from outside while the phone watches; page change; a plugin folder with dial overrides; a label edited in LoupixDeck.
- [x] `--virtual-device` with side strips next to the phone: dials and strips as before.
- [x] The app of stage 3 against the new host with 2 dials: keys work, no dials, no stall.
- [x] Record results and open points here, update the status in `CLAUDE.md`, commit.

## Results (2026-12-16)

All desktop test projects pass (`RemoteDeck.Tests`: 103), Windows and Linux build, app unit tests and lint pass.

- Config of stage 3: keys in the same cells, grid and two dials added. The old file of the test instance was put back afterwards.
- Phone and host: 4 x 3 with 24 keys on two pages, and the same in an inactive profile, to 3 x 2, 8 x 8, 5 x 3 and back, partly while the app was closed. Every key was back in its cell with its command.
- Folders with two pages are covered by `ShapeFitterTests` only.
- Dials: fast and slow swipes, press, a value changed by something else, labels and values of an open plugin folder, 0 to 6 dials in both orientations, dimmed while the connection is gone.
- App of stage 3 against the new host with 3 dials: keys and folders work, no dials. It connects again by itself after a grid change.
- `--virtual-device razer-stream-controller`: side strips as before.

Changed against the plan: bars at the sides are at least 56 dp wide, because "50%" did not fit into 44.

Fixed after the final review: a fast swipe ran a command without a step count, or the dial of a plugin folder, only once per message (on the phone 7 of 11 steps before, 11 of 11 after); a swipe that had turned a dial could also press it; a folder whose keys were all parked was deleted without a question.

Fixed afterwards, on `fix/remote-deck-parked-keys-and-slow-plugins` in the LoupixDeck repository: a slow plugin held back the labels and values of all dials (tried on the phone with a plugin that takes 5 s), and renaming or deleting a folder did not reach parked keys (covered by `ParkedFolderLinkTests` only).

## Open

- A very fast swipe may end with one step back (seen once in four swipes in a folder, cause not confirmed).
- Not tried by hand: two fingers at a time on bars and keys, TalkBack on the phone (names are there), double click and drag and drop on the knobs in the main window, a label edited while the phone watches, the import warning in the dialog, the Linux build on Linux.
- In a grid with one column, the tile for the next page of a folder would be where Back is; Back wins.
- An editor left open during a grid change edits the old pages.
