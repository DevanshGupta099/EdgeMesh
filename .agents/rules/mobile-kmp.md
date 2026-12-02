# EdgeMesh — Mobile KMP & Edge AI Rules

Applies whenever working inside `mobile/` (`:androidApp`, `:shared`, `iosApp`).

## Multiplatform & Architecture Boundaries

- Keep ~85% of code in `mobile/shared/src/commonMain` (Compose UI, ViewModels, `HybridConfidenceRouter`, `ThermalGovernor`, Room KMP, `OutboxSyncEngine`, `OtaModelManager`, Ktor `EdgeMeshApiClient`).
- Restrict `androidMain` and `iosMain` strictly to `expect`/`actual` platform bridges (camera, LiteRT/CoreML, file storage, preferences, WorkManager/BGTaskScheduler, telemetry, HTTP engine, Room builder).
- Do not introduce downward-to-upward layer inversions (e.g., `data.*` must never import from `feature.*`).
- Ensure every `expect`/`actual` or Kotlin/Native Foundation interop edit keeps GitHub Actions macOS `:shared:linkDebugFrameworkIosSimulatorArm64` green.

## Zero-Hardcoding & Offline Integrity

- Single source of truth for bundled fallback model metadata: `BundledModelCatalog.kt`. Never duplicate asset URIs, byte sizes, or SHA-256 hashes in ViewModels or repositories.
- Single source of truth for default org/device IDs and sandbox session prefix: `AppPreferencesSnapshot.Companion`.
- Unprovisioned domain packs (`SAFETY`, `FACILITY` until OTA-installed) must display honest `"OTA pending"` states—never fake SHA-256 digests or green `"Verified"` badges.
- Benchmark strips must show measured on-device latencies from `VisionEngine.runBenchmark()`, not fabricated live numbers.
- Both `LOCAL_RESOLVED` (`PENDING_LOCAL`, zero crop upload) and `CLOUD_ESCALATED` (`PENDING_ESCALATION`, WebP ROI crop) must enter `sync_outbox` with RFC 9562 UUIDv7 primary/idempotency keys.
- `OutboxSyncEngine` must pass all pending `sync_outbox` crop paths as `protectedPaths` to `LocalFileStorage.enforceLruCapBytes`.

## Security, OTA & Camera Correctness

- `EdgeMeshApiClient` must keep Ktor `HttpTimeout` enabled, enforce HTTPS on non-loopback OTA downloads, enforce the `128 MB` artifact cap, compare strict parsed URL origins (`protocol`, `host`, `port`) before sending `Authorization: Bearer`, and never transmit `em-sandbox-*` tokens.
- Keep `android:allowBackup="false"` in `AndroidManifest.xml`.
- Maintain Room KMP migrations (`MIGRATION_1_2`, `MIGRATION_2_3`, etc.) and export schemas whenever `@Entity` tables change.
- Preserve EXIF orientation decoding (`decodeOrientedBitmap`) on gallery photos and horizontal mirroring on front-camera CameraX frames.
