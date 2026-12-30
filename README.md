# Yoiya

Cross-platform Japanese lyrics translation and offline dictionary workbench built with Kotlin and Compose Multiplatform for Android and Desktop.

## Requirements

- JDK 17
- Android SDK (required for Android builds)

## Build & Run

```bash
# Desktop app
./gradlew :desktopApp:run

# Android debug APK
./gradlew :app:assembleDebug

# Shared module tests
./gradlew :shared:desktopTest
```

On Windows PowerShell, you can use `.\gradlew.bat` or `.\run-desktop.ps1` (create a gitignored `local.env.ps1` if your JDK/SDK paths are not in global environment variables).

## License

This project is licensed under the terms of the [LICENSE](LICENSE) file.

### Third-Party Fonts

- **LXGW WenKai** — SIL Open Font License 1.1
- **HarmonyOS Sans** — HarmonyOS Sans License
