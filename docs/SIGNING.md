# Release signing (Aurel Player)

Every published APK is signed with the owner's own key. CI fails when the key is missing.
The key never enters the repository or any chat.

## 1. The key

Use the Aurel Server key (`aurelserver-release.jks`), or make a new one:

```
keytool -genkeypair -v -keystore aurelplayer-release.jks -alias aurelplayer -keyalg RSA -keysize 4096 -validity 10000
```

Back it up in two places: if it is lost, every user has to uninstall and reinstall the app.

## 2. Four GitHub secrets (MedRAM-RAM/AurelPlayer > Settings > Secrets and variables > Actions)

| Secret | Value |
| --- | --- |
| `AURELPLAYER_KEYSTORE_BASE64` | `base64 -w0 <file>.jks` (macOS: `base64 -i <file>.jks`) |
| `AURELPLAYER_KEY_ALIAS` | the alias (`aurelserver` or `aurelplayer`) |
| `AURELPLAYER_KEYSTORE_PASSWORD` | the store password |
| `AURELPLAYER_KEY_PASSWORD` | the key password |

## 3. Build

Every push builds `assembleRelease` and prints the certificate with `apksigner`. Aurel Server pins that certificate's
SHA-256 (`gateway/PlayerLinkActivity.kt`): change it there when the key changes.

Local build: export `AURELPLAYER_KEYSTORE_PATH` and the three other variables, then `./gradlew :app:assembleRelease`.
