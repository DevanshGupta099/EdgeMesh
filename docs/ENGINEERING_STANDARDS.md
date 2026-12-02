# EdgeMesh — Engineering Standards & Mobile Hardening Ledger

Every contributor and AI coding agent working in `/mobile`, `/proto`, `/services`, `/web`, `/mlops`, or `/infra` must obey the invariants below. These rules are automatically enforced inside Antigravity via [AGENTS.md](../AGENTS.md), `.agents/rules/*.md`, and `.agents/skills/*/SKILL.md`. For fresh-machine setup, see [docs/SETUP.md](SETUP.md).

---

## 1. Mandatory Project Guardrails

1. **Zero Hardcoded Environment, Identity, or Model Truth:**
   - Never duplicate asset URIs, model SHA-256 digests, file sizes, or default `orgId`/`deviceId` literals across ViewModels or services. In `/mobile`, all bundled fallback defaults live exclusively in [BundledModelCatalog.kt](../mobile/shared/src/commonMain/kotlin/com/edgemesh/app/data/local/BundledModelCatalog.kt) and [AppPreferences.kt](../mobile/shared/src/commonMain/kotlin/com/edgemesh/app/data/local/prefs/AppPreferences.kt).
   - Never invent fake SHA-256 hashes, dead URLs (`ota.edgemesh.io`), or fabricated live benchmark numbers pretending to come from device hardware. Unprovisioned packs must show honest `"OTA pending"` states until downloaded and verified.
2. **Zero Fabricated Auth Tokens on the Wire:**
   - Never derive tokens from deterministic `hashCode()` or client-side credentials.
   - Local sandbox session markers (`em-sandbox-*`) must **never** be transmitted as `Authorization: Bearer` headers over HTTP.
   - All live gateway mutations and queries must validate a real OIDC/JWT token and extract `org_id` exclusively from server-verified claims.
3. **Never Bypass the Outbox for Synced Analytics:**
   - Both `LOCAL_RESOLVED` (metadata-only, `requiresCropUpload = false`) and `CLOUD_ESCALATED` (`requiresCropUpload = true`) records must flow through the transactional `sync_outbox` so fleet dashboards and drift detectors receive the complete confidence distribution.
   - Only `DISCARDED` frames (`< 0.35`) stay strictly local.
4. **Never Pass Binary Media Through API Gateway RAM:**
   - Mobile uploads WebP ROI crops directly to object storage via short-lived org-scoped presigned PUT URLs.
   - Always pass accurate `Content-Type` headers matching actual payload magic bytes/format.
5. **Atomic Safety for Storage & OTA:**
   - LRU cache eviction must always protect files referenced by pending `sync_outbox` rows.
   - OTA promotion must always enforce: HTTPS (non-loopback) → bounded size cap → `.tmp` staging → SHA-256 verification → isolated dry-run inference guard → atomic filesystem promotion → full previous-manifest snapshot for rollback.
6. **Backward-Compatible Schema Evolution:**
   - Every Room entity schema change requires bumping `@Database(version = ...)` and adding an explicit `Migration(old, new)` in [EdgeMeshDatabase.kt](../mobile/shared/src/commonMain/kotlin/com/edgemesh/app/data/local/db/EdgeMeshDatabase.kt).
   - Every Protobuf contract edit must pass `buf breaking` without deleting or reusing field numbers.

---

## 2. Mobile Audit & Remediation Ledger (Completed)

The following defects and hardcoded assumptions identified during the initial `/mobile` code audit have been fixed:

| Area | Issue Found | Fix Applied | Files |
| :--- | :--- | :--- | :--- |
| **Hardcoded Catalog & Fake Hashes** | Duplicated asset URIs, dead `ota.edgemesh.io` URLs, fake placeholder SHA-256 hashes for Safety/Facility showing green "Verified" checkmarks | Consolidated into `BundledModelCatalog`; unprovisioned packs now store empty hash/URL and render `"OTA pending"` honestly | `BundledModelCatalog.kt`, `RoomInspectionRepository.kt`, `InMemoryInspectionRepository.kt`, `EdgeMeshServices.kt`, `ModelsScreen.kt` |
| **Hardcoded Benchmark Strip** | Active INT8 card always displayed static `11.8 ms / 4.4 MB` even before running a test | Active precision card displays `"Run test"` until measured, then updates with live measured `p50Ms`, `avgFps`, and `modelSizeBytes` | `ModelsViewModel.kt` |
| **Online Local Sync & Telemetry Starvation** | Online `LOCAL_RESOLVED` frames were saved directly as `SYNCED` (skipping outbox), starving fleet dashboards, drift detection, and `IngestTelemetryBatch` | `LOCAL_RESOLVED` always queues metadata-only (`PENDING_LOCAL`); `OutboxSyncEngine` also emits telemetry snapshots on quiet periodic syncs | `ScannerViewModel.kt`, `OutboxSyncEngine.kt` |
| **Primary Key Collision Race** | `insp-001` IDs derived from async `sequenceCounter` could collide and silently drop captures via `insertIgnore` | Inspections now use the unique RFC 9562 UUIDv7 `clientIdempotencyKey` as primary key | `ScannerViewModel.kt` |
| **Incomplete OTA Rollback** | Rollback only swapped `localFilePath`, leaving new `semver` & `sha256Hash` in Room (breaking self-check) and leaking `.tflite` files | Room upgraded to v3 (`MIGRATION_2_3`, `previousManifestJson`); rollback restores full previous `ModelManifest` and cleans up discarded local artifacts | `ModelManifest.kt`, `ModelManifestEntity.kt`, `EdgeMeshDatabase.kt`, `RoomInspectionRepository.kt`, `InMemoryInspectionRepository.kt`, `OtaModelManager.kt` |
| **Unsynced Crop Eviction** | 200 MB LRU eviction could delete pending `sync_outbox` crops before upload | Added `protectedPaths` to `LocalFileStorage.enforceLruCapBytes`; `OutboxSyncEngine` protects all queued outbox crops | `LocalFileStorage.kt`, `LocalFileStorage.android.kt`, `LocalFileStorage.ios.kt`, `OutboxSyncEngine.kt` |
| **Network Security & Timeouts** | Ktor client had no `HttpTimeout`; `downloadUrl.startsWith(baseUrl)` leaked Bearer tokens to lookalike domains; unbounded OTA downloads | Installed `HttpTimeout` (15s/30s); switched to strict parsed `Url` origin match (`protocol`, `host`, `port`); enforced HTTPS (non-loopback) and 128 MB max download cap | `EdgeMeshApiClient.kt` |
| **Auth Token Hardcoding & Backup Exposure** | Deterministic `email.hashCode()` session tokens; `android:allowBackup="true"` | Replaced with explicit OIDC/JWT Bearer Token field for Live Gateway + UUIDv7 sandbox session marker blocked from HTTP transmission; disabled Android backup (`allowBackup="false"`) | `AuthViewModel.kt`, `AuthScreen.kt`, `EdgeMeshApiClient.kt`, `AndroidManifest.xml` |
| **Disconnected Delegate Selection** | `ModelsScreen` delegate toggle was local state disconnected from `ScannerViewModel` | Persisted `preferredDelegate` in `AppPreferences` (Android/iOS/InMemory) and wired `ScannerViewModel` to observe it (while honoring `ThermalGovernor` overrides) | `AppPreferences*.kt`, `ModelsViewModel.kt`, `ScannerViewModel.kt` |
| **Content-Type & Telemetry Contract Mismatch** | Simulated ASCII crops uploaded as `image/webp`; test mocked `acceptedSamples` instead of `ingestedCount` | `RemoteSyncTransport` detects magic bytes/extensions (`image/webp`, `image/jpeg`, `text/plain`); simulated crops save as `.txt`; aligned test mock to `ingestedCount` | `RemoteSyncTransport.kt`, `ScannerViewModel.kt`, `OutboxSyncEngineTest.kt` |
| **Camera Mirror, EXIF & Timestamps** | Front-camera bounding boxes horizontally flipped; portrait gallery photos ignored EXIF rotation; UTC timestamps omitted date | Added front-camera horizontal mirroring in CameraX analyzer; added `android.media.ExifInterface` orientation decoding for gallery display/inference/cropping; updated `formatUtcTimestamp` to `YYYY-MM-DD HH:mm:ss UTC` | `CameraPreviewSurface.android.kt`, `ImageDecoder.android.kt`, `FrameCropper.android.kt`, `VisionEngine.android.kt`, `FormatUtils.kt` |
| **iOS Runtime Robustness** | iOS booted into stub `LIVE` camera; non-atomic `remove+move` OTA swap; hardcoded `timestamp=0L` and `NOMINAL` thermal state; always-true OTA validation | Added `isLiveCaptureSupported = false` (defaults iOS to SIM); POSIX `rename()` atomic promotion; `NSProcessInfo` thermal + real clock telemetry; `TFL3` FlatBuffer header check | `VisionEngine.kt`, `VisionEngine.ios.kt`, `LocalFileStorage.ios.kt`, `TelemetryProvider.ios.kt` |
| **ConnectRPC `protojson` Parity** | Go ConnectRPC `protojson` encodes `int64` (`fileSizeBytes`) as JSON strings (`"4563519"`) and omits zero-value fields (`accepted: false`, `canaryCohortPercent: 0`), risking deserialization errors or treating rejected acks as accepted | Added `ProtoInt64Serializer` accepting both JSON strings and numbers, fixed `WireSyncAck.accepted` default to `false` and `WireModelManifest.canaryCohortPercent` default to `0`, and added unit tests | `EdgeMeshWireDtos.kt`, `EdgeMeshWireDtosTest.kt`, `OtaModelManagerTest.kt` |

---

## 3. Remaining Mobile Items Deferred to Phase 2

1. **Encrypted Credential Storage:** Migrate `authToken` persistence from `SharedPreferences` / `NSUserDefaults` to Android Keystore-backed encryption / iOS Keychain when live OIDC/Supabase Auth refresh tokens are wired.
2. **Real OIDC Sign-In Flow:** Connect `AuthViewModel` to Supabase Auth / Zitadel OAuth2 PKCE or password grant + refresh token rotation once the backend Identity Plane is deployed.
3. **Domain-Trained `.tflite` Packs:** Train and quantize dedicated Logistics, Safety, and Facility YOLO INT8 models in `/mlops` and publish to Hugging Face Hub so all three domain packs execute real domain weights.
4. **Release Hardening:** Enable R8 minification (`isMinifyEnabled = true`) with explicit Ktor/Kotlinx Serialization/Room/LiteRT keep rules in `mobile/androidApp/proguard-rules.pro` and replace template launcher icons prior to public APK release.
