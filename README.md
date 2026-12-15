# LoupixPad

Android app that acts as a virtual hardware device for
[LoupixDeck](https://github.com/RadiatorTwo/LoupixDeck), similar to Elgato Stream Deck Mobile. The
phone or tablet shows a button grid, and LoupixDeck on the desktop does everything else.

**Status:** project scaffold. The app builds and shows a placeholder screen. Discovery, pairing, the
protocol and the button grid are not implemented yet.

## Build

Requirements: JDK 17 or newer and the Android SDK, with `ANDROID_HOME` set (or `sdk.dir` in
`local.properties`). Gradle comes with the wrapper. Missing SDK platforms are downloaded during the
build if the SDK licenses are accepted.

```powershell
.\gradlew.bat :app:assembleDebug   # build the APK
.\gradlew.bat :app:installDebug    # build and install on the connected device
adb shell am start -n com.loupixdeck.pad.debug/com.loupixdeck.pad.MainActivity
```

On Linux and macOS use `./gradlew`. The app runs on Android 8.0 (API 26) and newer.

## Documentation

- [Requirements](docs/requirements.md): what the app has to do
- [Remote deck design](docs/superpowers/specs/2026-12-15-remote-deck-design.md): the approved design
  for the app, the desktop side and the protocol
- [Integration notes](docs/integration-notes.md): how LoupixDeck managed devices before this
  project