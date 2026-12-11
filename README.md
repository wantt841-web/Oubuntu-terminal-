# Terminal — Universal Ubuntu Linux for Android

Terminal runs a genuine Ubuntu 24.04 LTS (Noble Numbat) or 22.04 LTS (Jammy Jellyfish) ARM64 / ARM32 userspace on Android 8.0 Oreo (API 26) and newer, including LineageOS and Magisk-rooted devices.

## Architecture Highlights
- **Compatibility & Network**: Detects CPU/ABI (`arm64-v8a`, `armeabi-v7a`), kernel arch, Android API level, LineageOS/ROM, RAM/storage, SELinux status, and live Wi-Fi/cellular DNS (`ConnectivityManager` -> `/etc/resolv.conf`).
- **Root Permission Manager**: Explicitly requests root via `su` only on user action, verifies effective UID `0`, detects Magisk/KernelSU/APatch/LineageOS `su`, tests `chroot` compatibility, and records privileged actions to a local Room audit log.
- **Dual Execution Engine**: Auto-selects genuine `chroot` when authorized root is granted, or unprivileged `PRoot` when unrooted.
- **Ubuntu Installer**: Fetches official Canonical `SHA256SUMS`, downloads `ubuntu-base` tarballs with resume/retry, verifies SHA-256 integrity, extracts preserving symlinks/permissions, and configures `ports.ubuntu.com` APT repositories.
- **Terminal, Files, Packages & Processes**: Multi-tab ANSI terminal with 3 privilege profiles (`Ubuntu User`, `Ubuntu Root`, `Android Root Shell`), `apt`/`dpkg` package manager, Ubuntu + SAF file browser/editor, and live process/resource telemetry.

## Building an APK on GitHub
This repository includes a ready-to-run GitHub Actions workflow at `.github/workflows/android-apk.yml`:
1. Push this project to GitHub (`main` or `master` branch) or trigger **Actions -> Build Terminal APK -> Run workflow**.
2. GitHub Actions automatically decodes `debug.keystore.base64`, runs unit tests, and builds `Terminal-debug-apk` (`app-debug.apk`), available for download under the workflow run's **Artifacts** section.
3. *(Optional)* To also produce a signed Release APK on GitHub, add repository secrets `KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD`.

## Packaging PRoot for Non-Root Devices
Android 10+ SELinux blocks executing binaries from writable app data directories. To enable non-root PRoot mode on Android 10+:
1. Place NDK-compiled `libproot.so` (and optional `libproot-loader.so`) into:
   - `app/src/main/jniLibs/arm64-v8a/libproot.so`
   - `app/src/main/jniLibs/armeabi-v7a/libproot.so`
2. Build the APK (`useLegacyPackaging = true` is already configured).

## Testing
Run offline JVM unit tests:
```bash
./gradlew :app:testDebugUnitTest --tests "com.example.ExampleUnitTest"
```
Run full unit + Robolectric suite (requires internet on first run to fetch Robolectric SDK):
```bash
./gradlew :app:testDebugUnitTest
```
