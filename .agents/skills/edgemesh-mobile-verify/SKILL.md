---
name: edgemesh-mobile-verify
description: >-
  Builds, tests, and audits the EdgeMesh KMP + Compose Multiplatform + LiteRT
  mobile app in mobile/. Use when verifying Android unit tests, Room KMP schema
  migrations, Debug APK builds, iOS framework linkage, or auditing mobile code
  for hardcoded values and contract compliance.
---

# EdgeMesh Mobile Verification & Audit

Target directory: `mobile/` (matching `.github/workflows/mobile-ci.yml`).

## Steps

1. **Check Environment Prerequisites:**
   - JDK 21 (`java -version`) configured as Gradle JDK.
   - `mobile/local.properties` present (gitignored) with valid `sdk.dir=...` pointing to Android SDK (API 37 installed).

2. **Run Android Host Tests & Assemble Debug APK:**
   - Windows `cmd`:
     ```cmd
     cd /d mobile
     gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug --no-daemon
     ```
   - macOS / Linux:
     ```bash
     cd mobile
     ./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug --no-daemon
     ```
   - macOS only (matches CI `ios-framework-compile` job):
     ```bash
     ./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 --no-daemon
     ```

3. **Verify Room Schema Export:**
   Confirm `mobile/shared/schemas/com.edgemesh.app.data.local.db.EdgeMeshDatabase/` contains the exported JSON matching `@Database(version = ...)` in `EdgeMeshDatabase.kt` (currently `3.json` for `MIGRATION_2_3`). Commit new schema JSON files so future Room migration tests stay reproducible.

4. **Run Anti-Hardcoding & Contract Audit:**
   Verify:
   - No duplicated bundled asset URIs, SHA-256 digests, or default org/device IDs outside `BundledModelCatalog.kt` and `AppPreferences.kt`.
   - No `em-sandbox-*` tokens leaked into `Authorization: Bearer` headers in `EdgeMeshApiClient.kt`.
   - `android:allowBackup="false"` remains set in `mobile/androidApp/src/main/AndroidManifest.xml`.
   - All 4 ConnectRPC paths and DTO field names match `proto/edgemesh/v1/*.proto`.

5. **Device / Emulator Connectivity Check (Live Gateway Testing):**
   - **Android Emulator:** Use `http://10.0.2.2:8080` (Gateway) and `MINIO_PUBLIC_ENDPOINT=http://10.0.2.2:9000`.
   - **Physical Android via USB:** Run `adb reverse tcp:8080 tcp:8080` and `adb reverse tcp:9000 tcp:9000`, then use `http://127.0.0.1:8080` on device.

## Validation

- `:shared:testAndroidHostTest` passes with 0 failures.
- `mobile/androidApp/build/outputs/apk/debug/androidApp-debug.apk` builds cleanly.
- Room schema export matches current `EdgeMeshDatabase` version.
