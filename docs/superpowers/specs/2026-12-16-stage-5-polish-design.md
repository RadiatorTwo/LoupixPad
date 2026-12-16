# Stage 5: wallpaper, page indicator, page animation and full-screen content

Date: 2026-12-16. Status: approved. The proposals marked **(call)** were accepted with
the changes in [Decisions](#decisions).

This refines stage 5 of the [remote deck design](2026-12-15-remote-deck-design.md) and replaces what that
document says about wallpapers and full-display content. Desktop paths are relative to `LoupixDeck/` in
the LoupixDeck repository.

## Intent

The phone should look like one finished screen instead of a grid of cut-out pictures: the wallpaper runs
through behind the keys, pages slide, and the user sees and changes the page on the phone. What the user
sets in LoupixDeck is exactly what the phone shows.

## Goals

- LoupixDeck renders the wallpaper with all its settings at the pixel size of the phone's screen. The app
  stores it and shows it full screen, 1:1.
- The wallpaper settings of a remote deck have their own mask with separate targets for portrait and
  landscape, like the side displays of the Razer Stream Controller.
- Key images hold only the content of the key. The app puts them on top of the wallpaper.
- Video wallpapers play full screen behind the keys. The screensaver covers the whole screen.
- A page indicator that shows and changes the page, and a sliding page change.

## Non-goals

- Full-screen output of plugins, apart from a screensaver that a plugin provides. It stays in the key
  grid, because plugins draw for the grid's area and touches there are mapped to keys.
- Sliding for custom folders and plugin folders **(call)**. USB decks do not slide there either.
- A separate screensaver for the phone.

## Anti-goals

- The app scaling or cropping a still wallpaper on a full screen.
- A moving background that delays key presses or key images.
- Different behaviour or pictures on USB decks, or an old config that loses its wallpaper.

## Approaches

1. **Only the still wallpaper becomes a layer.** Videos and the screensaver stay cut into keys. Least
   work, but a video plays only on the keys while the gaps show a still picture.
2. **Layers for everything (chosen).** Background, keys and cover are separate layers in the app.
   Plugin output stays in the grid. Video frames are sent smaller than the screen and scaled up in the app.
3. **LoupixDeck renders the whole screen including the keys.** One picture, but every key change sends
   all of it, latency grows, and the app can no longer animate the page change.

## Decisions

Made by the user on 2026-12-16, before the work began:

- The screensaver video fills the screen without distortion; what does not fit is cropped. USB decks keep
  stretching it.
- A screensaver from a plugin covers the whole screen as well. The plugin draws in the shape of the screen.
- A video wallpaper has fit, dim and frame rate per orientation. Size, position and mirroring apply to
  images, as today.
- The room of the page indicator is always reserved, also with a single page.

Settled while planning:

- A page with only a clip has its own background, but later pages do not inherit the clip, as today.
- Between a phone and another deck that follow each other's background, the main slot stands for portrait
  in both directions.
- The pages of a custom folder stop at both ends, as they do in LoupixDeck today.

## Layers in the app

From back to front:

| Layer | Content | Changes when |
| --- | --- | --- |
| Background | Still wallpaper, or the latest video frame; black without either | The wallpaper changes, or per frame |
| Keys | Content of the keys, transparent where there is none | A key changes; slides with the page |
| Dials and page indicator | Drawn by the app | Values and pages change |
| Cover | Screensaver frame | Per frame while it runs |
| Off, status | As today | As today |

The background covers the whole window, also behind system bars and the display cutout. The grid stays
inside the safe area as today.

## Wallpaper

### Screen size

- The app reports the size of its window in pixels and reports it again when it changes. LoupixDeck keeps
  the size per device in `remote-devices.json`, as short and long side, so the settings work while the
  phone is away. Landscape is the same size turned by 90 degrees **(call)**.
- Until a phone has reported a size, 1080 x 2400 is used **(call)**.
- In split screen the window has another shape. Only then the app crops the picture from its centre
  **(call)**. Such a size is not stored: the app reports the size of the whole display.

### Settings

- For a remote deck, the targets in the wallpaper settings are "Portrait" / „Hochkant“ and "Landscape" /
  „Quer“ in place of main, left and right. The mask shows both shapes at once, as it shows panel and side
  displays for the Razer, and the selected one is edited.
- Each target has its own image, video or generated background, with its own scaling, size, position, dim
  and mirroring. A video has only fit, dim and frame rate. The preview has the shape of the phone's
  screen, with its size in pixels.
- The existing main slot is portrait, so a wallpaper that is set today stays. Landscape is a new optional
  slot, not written while it is empty.
- Landscape without a background of its own shows the background of portrait, filling the screen, with its
  dim and mirroring but without its position and size **(call)**. The mask shows this as the preview.
- Inheriting from an earlier page works on the page as a whole, as today: a page with either slot set has
  its own background **(call)**.
- Existing settings were made for a surface of the size of the key grid, 720 x 540 for 4 x 3 keys. They
  load unchanged, but the picture can sit differently on the new surface. This is accepted and goes into
  the release notes.

### Rendering and sending

- The dim is rendered into the wallpaper, so it covers the gaps as well.
- LoupixDeck announces the images of both orientations, so turning the phone needs no transfer. The app
  asks for those it does not have.
- The app keeps wallpapers on disk, at most 64 MB, the least recently used ones go first **(call)**.
  They survive a restart and are deleted when the host is removed.
- A change in the settings reaches the phone while the user drags a slider, limited to the newest state
  **(call)**.
- Encoding and sending never holds back keys or input.
- When the background changes with a page, the app cross-fades.

## Keys

- Key images leave out the page wallpaper and its dim and are transparent there. WebP already carries
  transparency.
- A key's own background colour stays part of its image. A half-transparent one lets the wallpaper
  through.
- Tiles for Back and Next in folders keep their darkening as a half-transparent black.
- An empty key on a background shows only its thin border **(call)**. Without a background, keys look as
  they do today.
- The main window of LoupixDeck shows the same key images on top of the wallpaper for the orientation the
  phone has, cropped to fill the area behind the grid **(call)**. It is a preview and need not match the
  position on the phone to the pixel.

## Moving content

- A video wallpaper is sent as background frames; the keys are not sent again for it. The video plays in
  the shape of the current orientation and starts again when the phone is turned **(call)**.
- The screensaver is sent as cover frames. Touching anywhere on the screen ends it, also between the keys.
  That touch does not run a command, as on USB decks.
- Where something else pauses a video wallpaper today, its last frame stays in the background.
- Frames have the shape of the screen with a short side of at most 540 pixels **(call)** and are scaled up
  by the app. The screensaver video fills them, cropped where needed.
- At most one frame is on the way unanswered. If the network or phone is slow, frames are dropped and the
  newest is sent. Keys and dials go first.
- A screensaver from a plugin is sent the same way. Other full-screen output of plugins and the display
  test commands stay cut into key images.

## Pages

```
[ key ][ key ][ key ][ key ]
[ key ][ key ][ key ][ key ]
        ‹   ○ ● ○ ○   ›
[ dial ]           [ dial ]
```

- The indicator is centred below the grid in both orientations. Tapping its left or right half, or swiping
  it, goes to the previous or next page. Swiping left goes to the next page.
- It is at least 48 dp high to touch, while the drawn part is small **(call)**. In landscape the keys get
  smaller by that height only when there is no free room below them.
- Above 10 pages it shows "3 / 14" in place of dots **(call)**.
- In a custom folder it shows and changes the pages of that folder. With a single page, in a plugin folder
  or while a plugin has taken over the keys, it is hidden. Its room stays reserved, so the keys never
  change their size because of it.
- The page changes through the same paths as the page commands in LoupixDeck, so wrap-around, page names
  and followers keep working. In a custom folder there is no wrap-around.
- On a page change the host sends all keys as one batch with the direction. The app slides the old keys
  out and the new ones in within 180 ms, as on USB decks. The background stays.
- The existing switch for the touch page animation applies: without it, or for changes without a direction
  (workspace, profile, folder), the keys change at once.
- Presses during the slide go to the new page, because LoupixDeck has already changed it.

## Protocol 1.4

Additions only. A client states the capability `layers`.

| Direction | Message | Content |
| --- | --- | --- |
| client to host | screen | size of the display in pixels and current orientation; after `welcome` and on change |
| host to client | wallpaper | image id for portrait and landscape, or none |
| client to host | need | ids of wallpapers it does not have |
| host to client | wallpaper image (binary, new kind) | id and WebP |
| host to client | frame (binary, new kind) | number, layer (background or cover), WebP |
| client to host | frame shown | number |
| host to client | end of a frame layer | background returns to the still wallpaper, or the cover goes away |
| host to client | pages | number of pages and the current one; none hides the indicator |
| client to host | page | one step forward or back |
| client to host | wake | a touch while the cover is shown |
| host to client | keys | optional direction in the existing message |

Wallpapers do not count for `imageCache`.

A client without `layers` gets everything as today: wallpaper in the keys, moving content as key images.
When the same phone returns with or without the capability after an app update, all keys are drawn again.
An old host ignores the new messages, and the app then shows no indicator and no background.

## Compatibility

- USB decks render exactly as before. The key renderer leaves the wallpaper out for remote decks with
  `layers` only.
- Configs and `remote-devices.json` from stage 4 load without loss. New fields are optional.
- Copying a page or its background, profile packages and the cleanup of unused images include the landscape
  slot. On a USB deck, the landscape slot of an imported page is kept and ignored **(call)**.
- No change to the plugin SDK.

## Verification

- On the phone in portrait and landscape: a test picture with a one-pixel grid and markers in the corners
  proves that the wallpaper is shown 1:1 and uncropped.
- Turning the phone, changing the page and reconnecting do not send a wallpaper again that the app has.
- Position, size, fit, dim and mirroring for both orientations, also edited while the phone is away.
- Keys with no, half-transparent and opaque background; folders; the main window.
- Video wallpaper and screensaver: frame rate, data rate and the time from touch to command with and
  without a video, recorded in the plan.
- App of stage 4 with the new host, and the new app with the host of stage 4.
- `--virtual-device` of a Razer Stream Controller: wallpaper, side displays, video and page slide as before.
- A config of stage 4 with wallpapers on several pages.

## Left to the builder

Exact message and field names, the layout of the binary headers, WebP quality, how the renderer is told to
leave out the wallpaper, class boundaries, the order of the work, and the visual design of the indicator
within the description above.
