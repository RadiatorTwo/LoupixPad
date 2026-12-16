# Remote deck stage 5: wallpaper, pages and full-screen content — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The phone shows the wallpaper full screen behind transparent keys, slides pages, has a page indicator, and plays videos and the screensaver over the whole screen.

**Architecture:** A client with the capability `layers` gets the background, the keys and the cover separately. `RemoteDeckLink` holds the newest state of each and sends it on three lanes, so keys overtake frames and frames overtake wallpapers. The key renderer leaves the wallpaper out when the config says that it is a layer of its own; wallpapers and frames go through the same renderers and decoders as today, at the phone's size. The app draws the layers on top of each other and keeps wallpapers on disk.

**Tech Stack:** .NET 10, Avalonia 12, SkiaSharp, xUnit; Kotlin, Compose, JUnit 4. No new dependencies.

**Spec:** [2026-12-16-stage-5-polish-design.md](../specs/2026-12-16-stage-5-polish-design.md), [protocol.md](../../protocol.md) (becomes 1.4 in task 1)

**Branches:** `feature/polish` here, `feature/remote-deck-polish` in LoupixDeck (`../LoupixDeck-wt-remote-deck`), both from `origin/master` with stage 4 merged. Desktop paths are relative to `LoupixDeck/` there, tests to `LoupixDeck.RemoteDeck.Tests/`.

## Global Constraints

- USB decks and clients without `layers` render exactly as before. No SDK change. Files of stage 4 load without loss; new fields are optional and not written while empty.
- Screen: 1080 x 2400 until reported; sides from 240 to 8192 px. Frames: short side at most 540 px. Wallpaper cache of the app: 64 MB, least recently used first out.
- At most one frame unanswered, at most one wallpaper announcement unanswered. Keys and dials go before frames, frames before wallpapers.
- Slide 180 ms. Indicator at least 48 dp high, always reserved; above 10 pages "3 / 14".
- Nothing heavy on the UI thread, the input thread or, in the app, the thread that handles key images.
- Desktop strings go into `en`, `de` and `es`, app strings into `values` and `values-de`.
- Nothing is pushed. No AI attribution in commits.

## Decisions

- **The id of a wallpaper is the hash of its WebP file**, so equal ids mean equal pictures also after a restart of either side.
- **The client answers every `wallpaper` with `need`,** also with an empty list. The host announces the next one only after the answer and the transfer. Dragging a slider therefore never queues pictures.
- **Wallpapers are rendered apart from `WallpaperSlot.Baked`.** That cache holds one size per slot for good, which would be 10 MB per page at a phone's size.
- **The renderer knows by a runtime flag on the config** that the wallpaper is a layer. It exists only for remote decks with a `layers` client and is never saved.
- **A video wallpaper for layers has its own small player** next to `WallpaperAnimationManager`, whose job is to draw keys into frames. That one stays idle for such a deck.

## Review Focus

1. The phone is turned, or the page changes back and forth, while a wallpaper is on its way: the newest state wins and nothing is stuck waiting for an answer (tasks 2 and 8).
2. The connection drops during a frame, a slide or a running screensaver: after the reconnect the cover is there or gone, as on the host, and keys are not left half way (tasks 2 and 8).
3. A wallpaper file is missing or damaged, on the host's or the phone's disk: black or transferred again, never a crash or an endless request (tasks 4 and 8).
4. Page with video, next page with the same video, next with a still, plugin folder on top: the background follows and the last frame does not stay over the still (task 5).
5. A USB deck gets a page that has only a landscape background: it looks like a page without a wallpaper (task 3).

## Tasks

### Task 1: Protocol 1.4 (both)

**Files:** `docs/protocol.md`; desktop `Services/RemoteDeck/RemoteDeckProtocol.cs`, `ProtocolTests.cs`; app `protocol/Messages.kt`, `ProtocolTest.kt`

**Produces:** message types `screen`, `wallpaper`, `need`, `frame`, `clear`, `wake`, `pages`, `page`; fields `Width, Height, Portrait, Landscape, Slide, Layer, Count, Current`; `RemoteDeckProtocol.LayersCapability`, `WriteWallpaper(ulong id, ReadOnlySpan<byte> webp, int offset, int length)`, `WriteFrame(FrameLayer layer, long number, ReadOnlySpan<byte> webp)`; `enum FrameLayer : byte { Background, Cover }`.

- [ ] Test each message and both binary layouts against `protocol.md` on both sides, implement, commit.

### Task 2: Link, session and store (desktop)

**Files:** `RemoteDeckLink.cs`, `RemoteDeckLinks.cs`, `RemoteDeckSession.cs`, `RemoteDeckServer.cs`, `RemoteDeviceStore.cs`, `RemoteDeckService.cs`, new `RemoteLayers.cs`, `RemoteScreen.cs`; `LinkTests.cs`, `ServerTests.cs`, `StoreTests.cs`

**Produces:**
- `record struct RemoteScreen(int ShortSide, int LongSide)` with `Default`, `From(int?, int?)`, `Size(bool landscape)`, `FrameSize(bool landscape)`.
- `enum SendLane { Keys, Frames, Wallpapers }`; `IRemoteDeckSession.Send(message, lane)`, `SendImage(byte[])`, `SendFrame(byte[])`, `SendWallpaper(EncodedWallpaper, Action sent)`.
- `RemoteDeckLink`: `Layered`, `Screen`→unchanged, `Display` (`RemoteScreen`), `IsLandscape`, `SetWallpapers(EncodedWallpaper portrait, EncodedWallpaper landscape)`, `SetFrame(FrameLayer, byte[] webp)`, `ClearFrame(FrameLayer)`, `TakesFrame(FrameLayer)`, `SetPages(int count, int current)`, `Show(int slide = 0)`; events `LayersChanged`, `DisplayChanged`, `PageTurned(int)`, `Woken`.

- [ ] Tests: layered client gets pages, wallpaper and frames, another one none of them; one frame and one wallpaper at a time, newest wins; keys overtake frames and wallpapers in the session; pieces are complete; reconnect sends frames and pages again; slide with changed keys only, also without any; odd sizes ignored; screen survives a store reload, a stage 4 file loads.
- [ ] Implement, commit.

### Task 3: Landscape slot (desktop)

**Files:** `Models/TouchButtonPage.cs`, `Registry/DeviceGeometry.cs` (`HasOrientations`), clipboard, snapshot, folder converter, starter profiles where they copy slots; new `WallpaperSlotTests.cs`

**Produces:** `TouchButtonPage.LandscapeWallpaper`, not written while empty; `HasAnyWallpaper` and `HasOwnBackground` count it only with `Geometry.HasOrientations`.

- [ ] Tests: old JSON loads, empty slot not written, round trip, copy of page and background, USB geometry ignores it.
- [ ] Implement, commit.

### Task 4: Transparent keys and wallpaper images (desktop)

**Files:** `Utils/BitmapHelper.cs`, `LoupedeckConfig.cs` (`WallpaperIsLayer`), `LoupedeckDevice.cs`, `RemoteDeckDevice.cs`, new `Services/RemoteDeck/RemoteWallpaper.cs`, new `Controllers/LoupedeckLiveSController.RemoteLayers.cs`; new `RemoteWallpaperTests.cs`

**Produces:** `RemoteWallpaper.SlotFor(page, landscape)`, `Render(...)`, `Encode(...)`; the controller pushes wallpapers with `LatestOnly`.

- [ ] Tests: key without, with half-transparent and with opaque background; back tile; without any background black as before; landscape fallback fills and keeps dim and mirror; dim rendered in; exact size; missing file gives none.
- [ ] Implement, commit.

### Task 5: Moving content (desktop)

**Files:** `FullDisplayFrameWriter.cs`, `ScreensaverAnimationSource.cs`, `PluginFullDisplayAnimationSource.cs`, `WallpaperAnimationManager.cs`, `ScreensaverManager.cs`, new `Services/Animation/LayerVideoSource.cs`; tests for the writer's target

- [ ] Background video per orientation, screensaver and plugin screensaver as cover, `wake`, restart on turning. Commit.

### Task 6: Pages and slide (desktop)

**Files:** `TouchPageAnimator.cs`, `LoupedeckLiveSController.RemoteLayers.cs`

- [ ] `pages` for pages and custom folders, none in plugin folders and takeovers; `page` through the animator and the folder paging; slide only with the setting. Commit.

### Task 7: Settings and main window (desktop)

**Files:** `TouchPageWallpaperSettingsViewModel.cs`, its view, `RemoteDeckLayout.axaml(.cs)`, `en/de/es.json`

- [ ] Portrait and landscape targets with previews in the phone's shape, landscape shows what it falls back to; wallpaper behind the grid in the main window. Commit.

### Task 8: App layers

**Files:** `deck/Deck.kt`, new `deck/Layers.kt`, new `storage/WallpaperStore.kt`, `ui/DeckScreen.kt`, `ui/DeckArrangement.kt`, new `ui/PageIndicator.kt`, `ui/PadViewModel.kt`, strings; tests for each non-UI part

- [ ] Wallpaper store (LRU, damaged file, pieces), state and answers, layout with the reserved indicator.
- [ ] Layers on screen: 1:1 background, cross-fade, frames, cover with `wake`, slide, indicator. Commit per part.

### Task 9: Verification

- [ ] All tests, Windows and Linux build, lint.
- [ ] The list in the spec's Verification on the phone and with `--virtual-device`; results below.
- [ ] Fresh review of both branches, fixes, status in `CLAUDE.md`.

## Results

## Open
