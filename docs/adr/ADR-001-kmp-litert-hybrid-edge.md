# ADR-001: KMP + Compose Multiplatform + LiteRT INT8 + Confidence-Gated Hybrid Edge Routing

- **Status:** Accepted
- **Date:** 2026-12-02
- **Scope:** `/mobile` (`:androidApp`, `:shared`, `iosApp`)

---

## Context

Industrial, logistics, and facility visual inspection runs in basements, loading docks, and field sites with poor or zero connectivity. We had to choose both the **mobile cross-platform architecture** and the **inference placement strategy**:

1. **Cloud-Only Vision AI:** Every captured frame (2–4 MB full-res JPEG) hits a remote vision/VLM API — unusable offline, adds 200–600 ms+ round-trip latency, and incurs linear per-frame API bills.
2. **Flutter / React Native + Native Plugins:** Requires crossing Dart Platform Channels / FFI or JS bridges on every live camera frame (30 fps) to reach hardware delegates and embedded ML runtimes.
3. **Kotlin Multiplatform (KMP) + Compose Multiplatform (CMP) + LiteRT INT8 + Confidence-Gated Hybrid Router:** Direct native JVM/ART + LLVM compilation with zero-bridge CameraX/LiteRT integration and selective cloud escalation.

---

## Decision

Build EdgeMesh's mobile edge tier with **Kotlin Multiplatform + Compose Multiplatform**, running **quantized INT8 LiteRT (`CompiledModel` API 2.4.1)** on-device behind a three-band **Confidence-Gated Hybrid Router** (`HybridConfidenceRouter`):

- **High confidence (`≥ 0.75`):** Resolved locally (`LOCAL_RESOLVED`) at ₹0 cloud LLM cost; lightweight metadata queues in Room SQLite (`sync_outbox`) for fleet analytics and drift tracking.
- **Ambiguous band (`0.35 – 0.74`) or manual pin:** Extracts only the padded union ROI, resizes to `≤ 640px`, compresses to WebP (`q=80`), and queues (`PENDING_ESCALATION`) for asynchronous cloud multimodal VLM root-cause verification.
- **Low noise (`< 0.35`):** Discarded locally (`DISCARDED`); zero storage or cloud cost.

---

## Measured On-Device Evidence (Phase 1 Emulator Benchmark)

Before finalizing Phase 2 contracts, we benchmarked the bundled `4.56 MB` INT8 detector (`edgemesh_detector_int8.tflite`) and Android WebP ROI cropper inside `/mobile`:

| Metric | Measured Result | Engineering Target (SLA) | Comparison vs. Cloud-Only Full Frame |
| :--- | :--- | :--- | :--- |
| **Inference Latency (p50)** | **11.9 ms** | `≤ 50 ms` | **~20–50× faster** than 250–600 ms cloud RTT |
| **Inference Latency (p95)** | **13.7 ms** | `≤ 50 ms` | Well inside 30 fps frame budget (`33.3 ms`) |
| **Sustained Throughput** | **83.2 fps** | `≥ 20 fps` | Smooth 60 FPS Compose bounding-box overlay |
| **Escalated Payload Size** | **6.9 KB WebP ROI** | `≤ 35 KB` | **>99% bandwidth reduction** vs. 2–4 MB full camera frame |
| **Offline Availability** | **100% (Room SQLite + Outbox)** | 100% offline durability | Cloud-only fails 100% in Airplane Mode |
| **Routine Cloud LLM Spend** | **₹0 (`≥ 70%` local resolution)** | `≥ 70%` cost reduction | Eliminates per-frame API calls on routine scans |

---

## Tradeoffs & Mitigations

- **Delegate Fragmentation Across Android SoCs:** Handled via explicit LiteRT fallback (`NPU → GPU → CPU/XNNPACK`) paired with `ThermalGovernor` throttling (`30 → 20 → 10 → 5 fps`, forcing `CPU` at `CRITICAL`).
- **iOS Native ML/Camera Parity:** ~85% of code (UI, ViewModels, Router, Room KMP, Outbox Sync, OTA Manager, Ktor ConnectRPC client) is already shared across Android and iOS (`macos-latest` CI verifies `:shared:linkDebugFrameworkIosSimulatorArm64`). Native `AVFoundation` + CoreML/LiteRT iOS bridges are isolated behind `expect`/`actual` interfaces for Phase 2; until then, `IosVisionEngine.isLiveCaptureSupported = false` boots iOS cleanly into `SIM` mode.
- **Model Staleness / Drift:** Mitigated by streaming `LOCAL_RESOLVED` confidence metadata to the backend drift detector and pushing verified INT8 updates Over-The-Air via `OtaModelManager` (SHA-256 + dry-run probe + atomic swap + full-metadata rollback).
