# LoupixPad

[![Latest release](https://img.shields.io/github/v/release/RadiatorTwo/LoupixPad)](https://github.com/RadiatorTwo/LoupixPad/releases/latest)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](#install)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

**Turn your Android phone or tablet into a control deck for your computer.**

LoupixPad is the companion app for [LoupixDeck](https://github.com/RadiatorTwo/LoupixDeck), similar to
Elgato Stream Deck Mobile. It shows keys and dials on the touchscreen, and LoupixDeck runs your
commands, macros and plugins on the computer. You do not need a hardware deck.

[**Download the APK**](https://github.com/RadiatorTwo/LoupixPad/releases/latest/download/LoupixPad.apk) ·
[**Release notes**](https://github.com/RadiatorTwo/LoupixPad/releases) ·
[**Report a bug**](https://github.com/RadiatorTwo/LoupixPad/issues/new)

## Features

- **Your own layout:** up to 8 columns, 8 rows and 6 dials, set for each device in LoupixDeck
- **A full deck:** every phone has its own profiles, pages and settings, next to USB decks and other
  phones
- **Live keys:** images, text and animations appear as LoupixDeck renders them
- **Wallpapers:** pictures and videos fill the screen behind the keys, with separate settings for
  portrait and landscape
- **Quick pairing:** scan a QR code once, and the app then connects by itself
- **Reliable connection:** the app reconnects after an interruption and finds the computer again when
  its address changes
- **Several computers:** pair one phone with more than one LoupixDeck
- **Private:** connections are encrypted and stay in your local network, without an account or a cloud
  service
- **English and German** interface

## Install

You need:

- a phone or tablet with Android 8.0 or newer
- [LoupixDeck](https://github.com/RadiatorTwo/LoupixDeck/releases/latest) 1.77.0 or newer on a Windows
  or Linux computer
- both devices in the same network

Then set it up:

1. Download [LoupixPad.apk](https://github.com/RadiatorTwo/LoupixPad/releases/latest/download/LoupixPad.apk)
   on the phone and open it. Android asks you to allow installs from your browser or file manager.
2. In LoupixDeck, open **Remote decks** from the header of the main window and turn on
   **Allow remote decks**.
3. Select **Show QR code** and scan the code with LoupixPad. Without a camera, use **Copy link** and
   paste the link in the app.

The code works once and expires after two minutes. The phone then appears in LoupixDeck as a deck of
its own, where you assign commands to its keys and dials.

To update, install the newer APK over the old one. The paired computers are kept.

## Use

| To do this | Do this |
| --- | --- |
| Press or hold a key | Touch it, and lift your finger to release it |
| Turn a dial | Swipe up or down on its bar |
| Press a dial | Tap its bar |
| Change the page | Swipe the page indicator below the keys, or tap its left or right half |
| Change columns, rows or dials | Open **Remote decks** in LoupixDeck |
| Return to the list of computers | Go back with the Android back gesture or button |

If you make the grid smaller, LoupixDeck keeps the keys outside it. They return when the grid grows
again.

After reinstalling the app or changing phones, choose the previous device under **Pair as** in
LoupixDeck before you show the QR code. The phone then takes over its profiles and settings.

## If the phone cannot connect

- Check that LoupixDeck is running and **Allow remote decks** is on.
- Allow LoupixDeck in the computer's firewall. It uses TCP port 47815 unless you changed it.
- Check that both devices are in the same network. Guest networks often separate devices.
- On Android 17 and newer, allow LoupixPad to access the local network.

## Build

Requirements: JDK 17 or newer and the Android SDK, with `ANDROID_HOME` set (or `sdk.dir` in
`local.properties`). Gradle comes with the wrapper. Missing SDK platforms are downloaded during the
build if the SDK licenses are accepted.

```powershell
.\gradlew.bat :app:assembleDebug   # build the APK
.\gradlew.bat :app:installDebug    # build and install on the connected device
adb shell am start -n com.loupixdeck.pad.debug/com.loupixdeck.pad.MainActivity
```

On Linux and macOS use `./gradlew`. The debug build installs next to a release build.

## Documentation

- [Requirements](docs/requirements.md): what the app has to do
- [Remote deck design](docs/superpowers/specs/2026-12-15-remote-deck-design.md): the approved design
  for the app, the desktop side and the protocol
- [Protocol](docs/protocol.md): the messages between the app and LoupixDeck
- [Integration notes](docs/integration-notes.md): how LoupixDeck managed devices before this
  project
- [Releasing](docs/releasing.md): how to publish a new version

## License

LoupixPad is released under the [MIT License](LICENSE). The app lists the licenses of the libraries it
uses.
