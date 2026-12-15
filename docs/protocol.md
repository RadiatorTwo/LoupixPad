# Remote deck protocol

Version 1.3. This document specifies how a remote deck (the client, for example LoupixPad) talks to
LoupixDeck (the host). It covers discovery, pairing, greeting, the connection check, keys, dials,
brightness and vibration. Messages for the rest are added with the stages that need them; see the
[design](superpowers/specs/2026-12-15-remote-deck-design.md).

## Transport

- WebSocket over TLS 1.2 or newer: `wss://<address>:<port>/deck`. The default port is 47815.
- Control messages are UTF-8 JSON objects in text messages. Every message has a string field `type`.
- Binary messages carry images. A client never sends binary messages.
- The host's certificate is self-signed. The client accepts exactly one public key, the one whose
  fingerprint was in the pairing link, and ignores name, issuer and validity.

The fingerprint is SHA-256 over the DER-encoded SubjectPublicKeyInfo of the certificate, written as
base64url without padding (43 characters).

## Versions

The first message of each side has `protocol` with `major` and `minor`, and `capabilities`, a list of
strings. No capabilities are defined so far.

- Different major versions cannot talk to each other. The host answers with `rejected` and the reason
  `protocol-version`. If the host's major version is lower, LoupixDeck needs an update, otherwise the
  client does.
- Unknown message types, fields and capabilities are ignored. A minor version can therefore add to the
  protocol, but never change the meaning of something that exists.

## Discovery

While its server runs, the host announces itself by mDNS (DNS-SD):

| Part | Value |
| --- | --- |
| Service | `_loupixdeck._tcp` |
| Instance name | The host name |
| TXT `v` | Major protocol version |
| TXT `h` | Host id |

A client that is paired with the host uses it to find the host again after its address or port changed.
The announcement is only a hint and proves nothing: anyone in the network can send one. What counts is
the fingerprint from the pairing link.

## Pairing link

The QR code contains this URL:

```
https://<address>:<port>/pair#v=1&h=<host id>&n=<host name>&a=<address>,<address>&f=<fingerprint>&c=<code>
```

| Field | Content |
| --- | --- |
| `v` | Major protocol version |
| `h` | Host id, stays the same for an installation of LoupixDeck |
| `n` | Host name to display |
| `a` | All LAN addresses of the host, the most likely one first |
| `f` | Fingerprint |
| `c` | One-time code |

Values are percent-encoded. All addresses use the port of the URL. The code is valid for one pairing
and for two minutes. The host has one valid code at a time; a new one replaces the previous one.

## Greeting

The client sends the first message within 5 seconds, either `pair` or `hello`.

```json
{
  "type": "pair",
  "protocol": { "major": 1, "minor": 3 },
  "capabilities": [],
  "imageCache": 128,
  "code": "q3J0...",
  "client": { "name": "Galaxy S23 Ultra", "kind": "android", "version": "0.1.0" }
}
```

```json
{
  "type": "hello",
  "protocol": { "major": 1, "minor": 3 },
  "capabilities": [],
  "imageCache": 128,
  "id": "4f1c9a0be2d37756",
  "token": "pV9x...",
  "client": { "name": "Galaxy S23 Ultra", "kind": "android", "version": "0.1.0" }
}
```

The host answers with `welcome`:

```json
{
  "type": "welcome",
  "protocol": { "major": 1, "minor": 3 },
  "capabilities": [],
  "host": { "id": "c0a8...", "name": "DESKTOP", "version": "1.40.0" },
  "device": { "id": "4f1c9a0be2d37756", "token": "pV9x..." }
}
```

`device.token` is present only in the answer to `pair`. The client stores id and token and uses them
for every later `hello`. Pairing also completes the greeting, so the connection can be used right away.

After pairing, the client must store the token before it does anything else: the host keeps only a hash
and cannot send the token again.

## Rejection

The host can send `rejected` as an answer to the greeting or at any later time. It then closes the
connection with code 1008.

```json
{ "type": "rejected", "protocol": { "major": 1, "minor": 3 }, "reason": "token-invalid" }
```

| Reason | Meaning |
| --- | --- |
| `protocol-version` | The major versions differ |
| `code-invalid` | The code is wrong, expired or was already used |
| `token-invalid` | The device is unknown, or it was removed or taken over |
| `rate-limited` | Too many failed attempts from this address |
| `bad-message` | The first message was not a valid `pair` or `hello` |
| `removed` | The user removed the device while it was connected |
| `replaced` | The device connected a second time; the newer connection stays |
| `internal` | The host could not complete the request |

A client treats an unknown reason like `internal`. It does not reconnect automatically after
`removed`, `replaced`, `token-invalid` or `protocol-version`.

## Connection check

```json
{ "type": "ping", "n": 17 }
```

The receiver answers with `pong` and the same `n`. The host sends a `ping` every 5 seconds; the client
may send its own. Each side drops the connection when nothing has arrived for 15 seconds. These are
ordinary messages rather than WebSocket pings, because web pages cannot send or see those.

## Keys and dials

All of this starts after the greeting. Keys are counted from 0, row by row from the top left. Dials are
counted from 0 as well.

### Layout

```json
{ "type": "layout", "columns": 4, "rows": 3, "dials": 2, "keySize": 180 }
```

The host sends it once after the greeting, before anything else in this section. `keySize` is the edge
length of the key images in pixels; the client scales them to its screen. Keys are empty until they get
their first image.

`dials` is from 0 to 6; a host without dials sends 0. A client that shows dials on both sides of the keys
puts the first half (rounded up) on the left and the others on the right, each side in order.

When the user changes the grid, the host closes the connection without `rejected`. The client connects
again as after any interruption and gets the new `layout`.

### Images

A binary message:

| Bytes | Content |
| --- | --- |
| 0 | Kind of the message: 1 is an image. The client ignores other kinds |
| 1 to 8 | Image id |
| from 9 | The image as WebP, possibly with transparency |

JSON messages write the id as 16 lowercase hex digits in the same byte order. Equal ids mean equal
images. An image is not shown when it arrives; it only becomes known.

The client keeps every image until the host tells it to forget it or the connection ends:

```json
{ "type": "forget", "images": ["91b2c3d4e5f60718"] }
```

`imageCache` in `pair` or `hello` states how many images the client can keep. A missing value or one
below 64 counts as 64. The host stays within it, except for the few images of the latest batch until
the `forget` that follows it.

### Showing images

```json
{ "type": "keys", "n": 5, "keys": [{ "index": 0, "image": "91b2c3d4e5f60718" }] }
```

The client shows all listed keys in one step; the others stay as they are. Once they are on the screen,
it answers:

```json
{ "type": "shown", "n": 5 }
```

`n` starts at 1 for every connection and grows by 1. The host has at most two batches on the way that
were not answered. Meanwhile it keeps only the newest image of each key, so a slow network lowers the
frame rate and adds no delay. A client therefore has to answer every batch, also one it could not show.

### Presses

```json
{ "type": "key", "index": 3, "down": true }
```

The client sends it when a finger touches a key and, with `down` set to `false`, when it lets go.
Several keys can be held at a time. The host ignores an unknown index, a second `down` for a held key and
an `up` for one that is not held. When the connection ends, the host releases all held keys.

### Dials

```json
{ "type": "dials", "values": [{ "index": 0, "label": "Volume", "value": 0.42, "text": "42%" }] }
```

The host sends it after `layout` and whenever something about a dial changes. An entry replaces
everything known about that dial; dials that are not listed stay as they are. `value` is from 0 to 1. A
missing `value` means a dial without a scale, a missing `text` one without a caption. The client does not
answer it, and ignores entries with an unknown index.

### Turning and pressing dials

```json
{ "type": "dial", "index": 0, "turn": -3 }
```

`turn` is the number of steps, from -100 to 100 without 0; positive is clockwise. The client may add up
steps of one dial.

```json
{ "type": "dial", "index": 0, "down": true }
```

The client sends it when a dial is pressed and, with `down` set to `false`, when it is released. The host
ignores an unknown index, a turn outside the range, a second `down` for a held dial and an `up` for one
that is not held. When the connection ends, the host releases all held dials.

### Brightness

```json
{ "type": "brightness", "level": 0.8 }
```

The host sends it after `layout` and whenever the brightness changes. `level` is from 0 to 1 and applies
to the display while the client shows the deck. At 0 the deck is switched off: the client shows a black
screen, but still reports presses and answers batches. Without this message, the client keeps its own
brightness.

### Vibration

```json
{ "type": "vibrate", "steps": [{ "ms": 20, "strength": 1.0 }, { "ms": 80, "strength": 0 }] }
```

The client plays the steps one after the other. `strength` is from 0 to 1, and 0 is a pause. A new
message replaces a vibration that still runs, and an empty list stops it. A message has at most 32 steps
and 15 seconds in total; the client ignores one with more. A vibration ends with the connection. A
client without a motor ignores the message, and one that cannot vary the strength treats every value
above 0 the same.

### Short interruptions

When the connection drops, the device stays active in LoupixDeck for 10 seconds. A client that returns
gets `layout`, the brightness, all dials and the images of all keys again in either case.

## Limits

- Messages from the client: 16 KiB. A larger one closes the connection with code 1009.
- Five failed greetings from one address within a minute block that address for one minute. During that
  time every greeting gets `rate-limited`.
- The host limits the number of connections that have not completed the greeting.

A wrong, missing or late greeting has no effect other than closing the connection.
