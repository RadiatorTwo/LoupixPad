# Requirements

LoupixPad acts as a virtual hardware device for
[LoupixDeck](https://github.com/RadiatorTwo/LoupixDeck), similar to how Elgato Stream Deck Mobile
works.

## Core requirements

Connection:

- Connect to the LoupixDeck desktop application over the local network using WebSockets.
- Automatically discover available LoupixDeck instances using mDNS.
- Support device pairing and authentication.
- Automatically reconnect when the connection is lost.
- Remember previously paired hosts.
- Support multiple mobile devices connected simultaneously.

Deck:

- Provide a configurable button grid with adjustable rows and columns.
- Provide dials, shown as bars the user swipes.
- Receive button images, text, animations and state updates from LoupixDeck.
- Send button press, release and touch events back to LoupixDeck.

Display:

- Support portrait and landscape orientation.
- Support an immersive fullscreen mode.

## Thin client

The app renders content and transmits input events. All profiles, pages, actions, plugins and
execution logic remain within the LoupixDeck desktop application.

## Quality goals

- Lightweight and responsive, optimized for low latency, minimal resource consumption and efficient
  network communication.
- Clean, modular architecture and a versioned communication protocol.
- Modern, minimalistic and intuitive UI.

## Precondition for the protocol

Review the existing LoupixDeck architecture before implementing the communication protocol, so that
it integrates properly with the existing device management. A first pass is in
[integration-notes.md](integration-notes.md).
