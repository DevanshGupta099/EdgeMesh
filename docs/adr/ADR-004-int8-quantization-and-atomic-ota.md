# ADR-004: INT8 Post-Training Quantization & Two-Phase Atomic OTA Model Loader

- **Status:** Accepted
- **Date:** 2026-12-02
- **Scope:** `/mobile` (`OtaModelManager`, `AndroidLiteRtVisionEngine`, `EdgeMeshDatabase`), `/services/gateway-go`, `/mlops`

## Context

Shipping updated vision models through Google Play / Apple App Store review cycles takes days and blocks rapid active-learning iteration when field drift is detected. Conversely, downloading raw `.tflite` FlatBuffers over unreliable cellular networks and loading them directly into native LiteRT memory risks segfaults, permanent boot-loops, or silent fleet-wide accuracy regressions.

## Decision

1. **Quantization Policy:** Export production edge models as **INT8 quantized `.tflite`** artifacts (calibrated on representative domain datasets in `/mlops`), verified against FP32 and FP16 baselines in MLflow so mAP degradation stays minimal while meeting the `≤ 50 ms` p95 latency SLA and `< 10 MB` cellular download budget.
2. **Deterministic Canary Rollout:** Go Gateway hashes `MurmurHash3_32(org_id + ":" + device_id + ":" + semver) % 100` so percentage rollouts (`10% → 50% → 100%`) map deterministically to stable device cohorts without per-device assignment tables.
3. **Two-Phase Atomic OTA Activation & Full-Metadata Rollback (`OtaModelManager`):**
   - Reject non-HTTPS downloads on non-loopback hosts; enforce a `128 MB` size ceiling; only attach `Authorization: Bearer` on strict parsed same-origin URLs (never to third-party CDNs or lookalike domains).
   - Stage download into `models/tmp/<id>.tmp` (fsynced on Android).
   - Compute streaming SHA-256 and reject with `REJECTED_TAMPERED` (+ delete temp file) on any mismatch.
   - Run an isolated dry-run inference probe (`visionEngine.validateModelCandidate`) inside a crash guard; reject with `REJECTED_CORRUPT` (+ delete temp file) on failure.
   - Atomically promote (`Files.move(..., ATOMIC_MOVE)` on Android, POSIX `rename()` on iOS) to `models/<id>.tflite`.
   - Snapshot the complete previous `ModelManifest` into Room (`previousManifestJson`, DB v3 `MIGRATION_2_3`) so `rollbackActiveModel()` restores exact prior `id`, `semver`, `sha256Hash`, and `localFilePath`, reloads the engine, and deletes the discarded artifact from disk.

## Consequences & Tradeoffs

- **Positive:** Zero app-store round-trips to deploy improved models; devices cannot boot-loop on corrupt/tampered downloads; rollbacks leave DB metadata and on-disk weights 100% consistent.
- **Tradeoff:** Requires maintaining exact SHA-256 digests and semantic versions in the OTA registry and verifying real physical device latency across FP32/FP16/INT8 in Phase 4 benchmarks.
