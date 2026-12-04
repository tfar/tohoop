# Releasing

A release is a tag `vX.Y.Z` on `main` (ADR-0006). The release workflow builds the APK, the
DMG and the MSI, signs `SHA256SUMS` and publishes them. Tag only after the checks below.

## 1. Build and run the release builds

| Platform | Build | Check |
|---|---|---|
| Android | `./gradlew :androidApp:assembleRelease`, then zipalign and sign with a test key | Install on the API 37 emulator. Open a list, the task editor and the statistics. |
| Desktop (JVM) | `./gradlew :desktopApp:createDistributable` | Start the app. Open the settings. |
| macOS (native) | `scripts/package-macos-app.sh X.Y.Z out/Tohoop-X.Y.Z.dmg` | Start the app with an empty `TOHOOP_DATA_DIR`. It must reach the onboarding. |

## 2. Use what changed on both apps

The Compose app and the native macOS app are two UIs (ADR-0033).
`scripts/check-ui-parity.py` proves that both call each ViewModel event. It does not prove that
a sheet or dialog works. Before a tag, open every sheet and dialog that the release changed,
on Android and on macOS:

- [ ] the task editor, with each group
- [ ] "Change tracked time": change the day, the start and the end; save
- [ ] "Fix time" in the timer bar after 4 hours
- [ ] Settings → Notifications: summary time, "behind" reminder, the lists
- [ ] the list's notification dialog

Add the sheets and dialogs of new features to this list.

## 3. After the workflow

1. Download `SHA256SUMS`, `SHA256SUMS.sig` and the three files.
2. Check the signature with the update key in `core/data/.../UpdateModel.kt`, then `shasum -a 256 -c SHA256SUMS`.
