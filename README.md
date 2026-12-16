# LoupixPad

Turns an Android phone or tablet into a deck for
[LoupixDeck](https://github.com/RadiatorTwo/LoupixDeck), similar to Elgato Stream Deck Mobile. The
app shows keys, dials and wallpapers and reports your input. LoupixDeck on the computer does
everything else.

## Install

You need Android 8.0 or newer and [LoupixDeck](https://github.com/RadiatorTwo/LoupixDeck/releases/latest)
1.77.0 or newer on a Windows or Linux computer in the same network.

1. Download [LoupixPad.apk](https://github.com/RadiatorTwo/LoupixPad/releases/latest/download/LoupixPad.apk)
   on the phone and open it. Android asks you to allow installs from your browser or file manager.
2. In LoupixDeck, open **Remote decks** from the header of the main window and turn on
   **Allow remote decks**.
3. Select **Show QR code** and scan the code with LoupixPad. Without a camera, use **Copy link** and
   paste the link in the app.

The code works once and expires after two minutes. The phone then appears in LoupixDeck as a deck of
its own, with its own profiles, pages and settings.

To update, install the newer APK over the old one. The paired computers are kept.

### If the phone cannot connect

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

[MIT](LICENSE)
