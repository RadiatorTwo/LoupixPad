# Releasing

The workflow `.github/workflows/release.yml` runs when a GitHub release is published. It checks the
version, runs tests and lint, builds and signs the APK and attaches it to the release as
`LoupixPad.apk`. The README links to that file name.

## Publish a version

1. Set `appVersion` in `app/build.gradle.kts`. The version code is calculated from it. Minor and patch
   numbers stay below 100.
2. Install the signed release build on a phone and try it, including pairing. R8 only runs in release
   builds, so a debug build does not show its problems.
3. Write `docs/release-notes/<version>.md`, merge into `master` and push.
4. Publish the release with the tag `v<version>`:

   ```powershell
   gh release create v1.0.0 --target master --title v1.0.0 --notes-file docs/release-notes/1.0.0.md
   ```

The workflow fails if the tag and `appVersion` differ. Started by hand (`gh workflow run release.yml`),
it builds the signed APK as an artifact of the run without a release.

## Signing key

Android installs an update only if it is signed with the same key as the installed app. If the key is
lost, users have to uninstall the app and pair again. Keep a backup of the key and its password outside
of this computer, and never commit either of them.

The workflow reads two repository secrets: `KEYSTORE_BASE64` (the keystore, Base64) and
`KEYSTORE_PASSWORD`. The key alias is `loupixpad`.

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("<keystore>")) | gh secret set KEYSTORE_BASE64
gh secret set KEYSTORE_PASSWORD
```

For a signed build on your own computer, create `keystore.properties` in the repository root. Git
ignores it. Without it, `assembleRelease` builds an unsigned APK.

```properties
storeFile=C:/path/to/release.jks
storePassword=...
keyAlias=loupixpad
```
