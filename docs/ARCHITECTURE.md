# EdgeMesh — Canonical System Architecture & Engineering Specification (v1.0)

**Project Classification:** Software Engineering Specialization Project (Edge AI Systems, Distributed Sync & Full-Stack MLOps)  
**Target Budget:** ₹0 (100% Open Source & Credit-Card-Free Cloud Tiers)  
**Canonical Authority:** This document supersedes earlier draft notes. Where an earlier pitch mentioned REST/OpenAPI, Kafka, or SQLDelight, the reconciled v1.0 architecture below is binding.

---

## 1. Problem Statement & Core Product Concept

Industrial, logistics, and facility teams rely on visual inspection (damaged parcels, PPE safety compliance, structural wear/leaks). Naive architectures hit a hard boundary:

- **Pure Cloud Vision AI** fails completely in basements, warehouses, and rural sites with intermittent connectivity; incurs 200–600ms+ round-trip latency; and burns bandwidth and API spend on routine frames.
- **Pure On-Device AI** works offline in milliseconds, but quantized mobile weights miss rare edge cases, suffer silent confidence drift when environments change, and require slow app-store releases for model updates.

**EdgeMesh** closes the loop by turning smartphones into managed edge compute nodes backed by a cloud MLOps control plane:

1. **Sub-50ms Local Inference:** Phones run quantized INT8 LiteRT models directly on mobile NPU/GPU/CPU completely offline.
2. **Confidence-Gated Hybrid Routing:**
   - **High confidence (`≥ 0.75`):** Marked `LOCAL_RESOLVED` immediately (₹0 cloud LLM cost). Lightweight metadata still syncs to the backend so fleet analytics and drift monitoring reflect the true distribution.
   - **Ambiguous band (`0.35 – 0.74`) or manual operator pin:** Crops only the padded union ROI (`≤ 640px` WebP, ~15–35 KB — cutting image egress by >85%), persists it in Room SQLite's transactional `sync_outbox`, and escalates asynchronously to a cloud multimodal VLM when online.
   - **Low noise (`< 0.35`):** Marked `DISCARDED` locally; never uploaded.
3. **Active Learning & Canary OTA Rollouts:** Escalated edge crops land in the web triage queue clustered by vector similarity, feed retraining/quantization, and roll out back to fleets Over-The-Air via deterministic canary cohorts with SHA-256 + dry-run verification and instant rollback.

### Domain Inspection Packs

| Pack | Enum | Inspection Scope |
| :--- | :--- | :--- |
| **Logistics Pack** | `LOGISTICS` | Parcel damage (dents, crushed corners, torn labels, wet cartons) & pallet integrity |
| **Safety Pack** | `SAFETY` | Workplace PPE compliance (hard hat, high-vis vest, harness latch, hazard intrusion) |
| **Facility Pack** | `FACILITY` | Structural cracks, pipe corrosion, valve leaks, water/coolant seepage |

---

## 2. Reconciled v1.0 Stack & Architectural Corrections

Earlier project notes contained several stack discrepancies and edge-tier deployment risks. The table below locks the **canonical architecture** so all modules remain consistent:

| Architectural Area | Earlier Draft Note | Canonical v1.0 Decision | Why This Fix Matters |
| :--- | :--- | :--- | :--- |
| **Gateway & RPC Layer** | FastAPI / Node + OpenAPI | **Go (`connect-go`) + ConnectRPC + Protobuf (`buf`)** | Single `.proto` source serves compact binary/JSON RPC for Mobile + browser-native `connect-web` for Next.js with zero Envoy proxy and <2s Render cold starts. |
| **Mobile ConnectRPC Transport** | `connect-kotlin` (JVM-only) | **Ktor 3 (`OkHttp` Android / `Darwin` iOS) speaking ConnectRPC Protocol v1 JSON** | True `commonMain` KMP sharing across Android & iOS while staying 100% wire-compatible with `connect-go` servers on `/edgemesh.v1.*/*`. |
| **Event Bus** | Apache Kafka | **NATS JetStream** | Persistent streams, replay, and `Nats-Msg-Id` deduplication in a single lightweight Go binary (<30 MB RAM vs. GBs for Kafka/KRaft). |
| **Mobile Offline DB** | SQLDelight / Room | **Room KMP (`2.8.5`) + Bundled SQLite (`2.7.1`)** | Already implemented in `/mobile` with compile-time SQL verification and explicit versioned migrations (`MIGRATION_1_2`, `MIGRATION_2_3`). |
| **Failure Clustering Embeddings** | Unspecified 384-dim vector | **Explicit choice: Multimodal/Image embedding (`512-dim` CLIP/SigLIP) OR Gemini root-cause text embedding (`384-dim` `all-MiniLM-L6-v2`)** | Do not conflate text and visual embeddings: `vector(384)` matches `all-MiniLM-L6-v2` (semantic clustering of cloud root-cause text); if clustering raw crops visually, standardize `failure_embeddings` on `vector(512)` with OpenCLIP/MobileCLIP. Lock this in Phase 2 before running DB migrations. |
| **Free-Tier Cloud Worker Hosting** | Always-on Kafka/Python workers | **Local Docker Compose (full NATS + workers) + Cloud-free HTTP-wrapped async worker / webhook fallback on Render Free** | Render Free provides web services (750 hrs/mo, sleeps after 15 min idle), not standalone background workers. Expose a `/healthz` HTTP server alongside the Python NATS consumer and use cursor-based auto-reconnect (`last_event_id`) on `WatchOrgUpdates`. |
| **Local S3 Object Storage** | `minio/minio` + `minio/mc` on Docker Hub | **`pgsty/silo:latest` + `pgsty/mc:latest` (local) / Supabase Storage (cloud)** | Official `minio/minio` and `minio/mc` Docker Hub repositories were removed (`pull access denied`). Pigsty Silo is a 100% drop-in open-source S3/MinIO server preserving `MINIO_ROOT_*` vars, `/minio/health/live`, and `mc` CLI compatibility. |
| **iOS Native ML/Camera** | Assumed parity in Phase 1 | **Android LiteRT + CameraX live in Phase 1; iOS defaults cleanly to SIM mode until Phase 2 AVFoundation + CoreML/LiteRT cinterop** | Prevents broken blank screens on iOS while keeping GitHub Actions macOS framework builds green. |

---

## 3. Non-Functional Requirements (Engineering SLAs)

- **Edge Inference Latency:** `≤ 50 ms` p95 per frame on mid-tier Android GPU/NPU (`≥ 20 FPS` live preview under `NOMINAL` thermals). *(Phase 1 emulator baseline measured: `11.9 ms` p50, `13.7 ms` p95, `83.2 fps`, `6.9 KB` WebP ROI crop.)*
- **Offline Durability:** 100% of `LOCAL_RESOLVED` and `CLOUD_ESCALATED` inspections, WebP ROI crops, and telemetry survive app kills, reboots, and extended Airplane Mode without data loss or duplicate server rows on reconnect.
- **Cloud Cost Reduction:** `≥ 70%` of routine inspections resolved locally without invoking cloud vision/LLM APIs.
- **Gateway Ingestion SLA:** `≤ 120 ms` p95 acknowledgement latency on the Go Edge Gateway under concurrent `k6` load testing.
- **Security & Integrity:** Multi-tenant RBAC (`INSPECTOR`, `ML_ENGINEER`, `ORG_ADMIN`), short-lived OIDC/JWT tokens, strict server-side `org_id` derivation from verified JWT claims, `android:allowBackup="false"`, HTTPS enforcement for remote OTA artifacts, and mandatory SHA-256 + dry-run verification prior to atomic model activation.

---

## 4. Master System Architecture

```mermaid
flowchart TB
    %% ==================== STYLING ====================
    classDef mobile fill:#1e293b,stroke:#38bdf8,stroke-width:2px,color:#f8fafc
    classDef gateway fill:#172554,stroke:#60a5fa,stroke-width:2px,color:#f8fafc
    classDef eventbus fill:#3b0764,stroke:#c084fc,stroke-width:2px,color:#f8fafc
    classDef ai fill:#31102f,stroke:#f472b6,stroke-width:2px,color:#f8fafc
    classDef data fill:#064e3b,stroke:#34d399,stroke-width:2px,color:#f8fafc
    classDef web fill:#1e1b4b,stroke:#818cf8,stroke-width:2px,color:#f8fafc
    classDef obs fill:#451a03,stroke:#fbbf24,stroke-width:2px,color:#f8fafc

    %% ==================== 1. EDGE MOBILE TIER ====================
    subgraph MOBILE ["1. Edge Mobile Tier — Android & iOS (KMP + Compose Multiplatform)"]
        direction TB
        CAM["CameraX (Android) / AVFoundation (iOS)<br/>Upright RGBA Frame Stream"]:::mobile
        LITERT["LiteRT CompiledModel Engine<br/>Delegate Fallback: NPU -> GPU -> CPU<br/>(<50ms INT8 Inference)"]:::mobile
        ROUTER{"Confidence-Gated<br/>Hybrid Router"}:::mobile
        LOCAL_OK["Local Resolved<br/>(Conf >= 0.75 • ₹0 Cloud LLM)"]:::mobile
        CROP["ROI Crop + WebP Compress<br/>(Conf 0.35-0.74 • <=640px ~25 KB)"]:::mobile
        ROOM[("Room KMP SQLite v3<br/>Inspections • SyncOutbox • ModelManifests<br/>(200 MB Protected LRU Cap)")]:::mobile
        SYNC_W["Background Sync Worker<br/>WorkManager / BGTaskScheduler<br/>(UUIDv7 Idempotency + Backoff)"]:::mobile
        OTA_MGR["OTA Model Manager<br/>SHA-256 Verify + Dry-Run Guard<br/>+ Atomic Swap & Full Rollback"]:::mobile

        CAM --> LITERT
        LITERT --> ROUTER
        ROUTER -->|"High Conf (>= 0.75)"| LOCAL_OK
        ROUTER -->|"Ambiguous (0.35-0.74)"| CROP
        LOCAL_OK --> ROOM
        CROP --> ROOM
        ROOM --> SYNC_W
        OTA_MGR -.->|"Atomic Model Swap"| LITERT
    end

    %% ==================== 2. GATEWAY & AUTH PLANE ====================
    subgraph GATEWAY ["2. Core Gateway & Identity Plane (Go + ConnectRPC on Render Free)"]
        direction TB
        AUTH["OIDC / JWT Auth & Multi-Tenant RBAC<br/>(Supabase Auth / Zitadel)"]:::gateway
        GO_GW["EdgeMesh Go Gateway (connect-go)<br/>• Idempotent Batch Ingestion<br/>• Presigned Upload Generator<br/>• Deterministic Canary Hash (0..99)<br/>• Server-Streaming Live Feed"]:::gateway
        AUTH --> GO_GW
    end

    %% ==================== 3. EVENT BUS & AI PIPELINE ====================
    subgraph PIPELINE ["3. Event Bus & Async AI / MLOps Pipeline (NATS JetStream + Python)"]
        direction TB
        NATS[["NATS JetStream Streams<br/>• edge.inspection.synced<br/>• edge.escalation.requested<br/>• edge.telemetry.batch<br/>• mlops.drift.alert"]]:::eventbus
        subgraph WORKERS ["Python / FastAPI Workers"]
            direction LR
            ESC_W["Escalation Worker<br/>Gemini Multimodal Free Tier<br/>+ Local Ollama Fallback<br/>(Strict Pydantic JSON)"]:::ai
            EMB_W["Embedding Worker<br/>Failure Clustering Vectors"]:::ai
            DRIFT_W["Drift Detector<br/>Rolling PSI / KS-Test"]:::ai
        end
        MLOPS["Offline Training & Quantization<br/>PyTorch + Ultralytics + MLflow<br/>(FP32 -> INT8 .tflite Benchmarks)"]:::ai

        NATS -->|"Pull Consumer + DLQ"| ESC_W
        NATS --> EMB_W
        NATS --> DRIFT_W
        DRIFT_W -.->|"Publish Drift Alert"| NATS
    end

    %% ==================== 4. DATA & ARTIFACT PLANE ====================
    subgraph DATA ["4. Data & Artifact Storage Plane (₹0 Free Tiers)"]
        direction TB
        PG[("Neon PostgreSQL + pgvector<br/>Orgs • Devices • Inspections<br/>ModelVersions • Telemetry • HNSW Vectors")]:::data
        OBJ[("Supabase Storage / MinIO<br/>Org-Scoped ROI WebP Crops")]:::data
        HF[("Hugging Face Hub<br/>Immutable Versioned .tflite Weights<br/>+ SHA-256 Manifests")]:::data
    end

    %% ==================== 5. WEB ECOSYSTEM ====================
    subgraph WEB ["5. Web Ecosystem — Next.js App Router (Vercel Hobby)"]
        direction TB
        LANDING["Public Landing Page<br/>Edge vs. Cloud Cost Calculator<br/>Benchmarks • APK Download"]:::web
        WEB_APP["Main Control Plane (connect-web)<br/>• Live Inspection Hub<br/>• Active Learning & Vector Clustering<br/>• Drift Console & Canary OTA Registry"]:::web
    end

    %% ==================== 6. OBSERVABILITY ====================
    subgraph OBS ["6. Observability & Verification"]
        direction LR
        OTEL["OpenTelemetry Collector<br/>Distributed Traces & Metrics"]:::obs
        GRAF["Prometheus + Grafana<br/>Latency p95 • FPS • Drift"]:::obs
        K6["k6 Load Tests &<br/>GitHub Actions CI/CD<br/>(Android + macOS iOS + buf breaking)"]:::obs
        OTEL --> GRAF
    end

    %% ==================== CROSS-PLANE CONNECTIONS ====================
    SYNC_W -->|"1. RequestPresignedUploads &<br/>SyncInspectionBatch (ConnectRPC)"| GO_GW
    SYNC_W -.->|"2. Direct WebP Crop PUT<br/>(Bypasses Gateway RAM)"| OBJ
    OTA_MGR <-->|"CheckModelUpdate RPC"| GO_GW
    HF -.->|"Download Quantized .tflite"| OTA_MGR
    GO_GW <-->|"SQL + pgvector<br/>(ON CONFLICT DO NOTHING)"| PG
    GO_GW -->|"Publish Durable Events<br/>(Nats-Msg-Id Dedup)"| NATS
    GO_GW -.->|"Issue 5-min Org-Scoped URLs"| OBJ
    ESC_W <-->|"Fetch Crop"| OBJ
    ESC_W -->|"Write Verified Label & Severity"| PG
    EMB_W -->|"Upsert Failure Vector"| PG
    DRIFT_W <-->|"Query Rolling Confidence"| PG
    MLOPS -->|"Push Quantized Model"| HF
    MLOPS -->|"Register vNext Metadata"| GO_GW
    WEB_APP <-->|"Connect-Web + Live Stream"| GO_GW
    WEB_APP -.->|"Signed Crop Preview"| OBJ
    LANDING -->|"Auth / Onboarding"| AUTH
    GO_GW -.->|"Traces & Histograms"| OTEL
    WORKERS -.->|"LLM Latency & Error Metrics"| OTEL
    K6 -.->|"Automated Perf & Schema Gates"| GO_GW
```

---

## 5. End-to-End Lifecycle Sequence

```mermaid
sequenceDiagram
    autonumber
    participant Mob as Mobile App (KMP + LiteRT)
    participant Obj as Object Storage (Supabase/MinIO)
    participant GW as Go Gateway (ConnectRPC)
    participant DB as Neon Postgres (+ pgvector)
    participant Bus as NATS JetStream
    participant AI as Python AI & Drift Workers
    participant Web as Next.js Control Plane
    participant HF as Hugging Face Hub

    rect rgb(30, 41, 59)
        Note over Mob: Phase A — Offline Field Inspection (Airplane Mode)
        Mob->>Mob: CameraX frame -> LiteRT INT8 inference (<50ms)
        alt Confidence >= 0.75 (Clear Detection)
            Mob->>Mob: Mark LOCAL_RESOLVED -> Queue lightweight metadata (UUIDv7) in Room
        else Confidence 0.35 - 0.74 (Ambiguous Edge Case)
            Mob->>Mob: Crop ROI (~25 KB WebP) -> Queue PENDING_ESCALATION in Room
        end
    end

    rect rgb(23, 37, 84)
        Note over Mob, DB: Phase B — Reconnect & Idempotent Batch Sync
        Mob->>GW: RequestPresignedUploads(crop_descriptors, JWT)
        GW-->>Mob: 5-min Org-Scoped Presigned PUT URLs
        Mob->>Obj: PUT WebP ROI Crops directly (bypasses Go RAM)
        Mob->>GW: SyncInspectionBatch(records + UUIDv7 keys)
        GW->>DB: INSERT ... ON CONFLICT (client_idempotency_key) DO NOTHING
        GW->>Bus: Publish edge.escalation.requested (Nats-Msg-Id dedup)
        GW-->>Mob: BatchAck (results) — <120ms p95
        Mob->>Mob: Mark Room Outbox SYNCED + Protected LRU prune
    end

    rect rgb(49, 16, 47)
        Note over Bus, Web: Phase C — Cloud Escalation, Vector Clustering & Drift Alert
        Bus->>AI: Pull ambiguous inspection jobs (rate-limited)
        AI->>Obj: Fetch WebP ROI crop
        AI->>AI: Gemini Multimodal API (Ollama fallback) -> Pydantic JSON + Embedding
        AI->>DB: Save verified label, severity & pgvector embedding
        AI->>Bus: Publish mlops.drift.alert (if rolling PSI threshold breached)
        GW-->>Web: Server-Stream live inspection & drift updates
    end

    rect rgb(6, 78, 59)
        Note over Web, Mob: Phase D — Active Learning & Safe Canary OTA Rollout
        Web->>GW: SubmitHumanLabel + Export clustered failures -> Train v1.1 INT8
        Web->>HF: Upload logistics-v1.1-int8.tflite + SHA-256 digest
        Web->>GW: UpdateRolloutPolicy(version="v1.1", canary_percent=20%)
        Mob->>GW: CheckModelUpdate(device_id, current="v1.0")
        GW->>GW: Deterministic MurmurHash(org + device + v1.1) % 100 < 20
        GW-->>Mob: Return v1.1 Manifest + HF URL + Expected SHA-256
        Mob->>HF: Download v1.1 to models/tmp/*.tmp
        Mob->>Mob: Verify SHA-256 -> Dry-run dummy tensor -> Atomic pointer swap
    end
```

---

## 6. Monorepo Module Dependency Map

```mermaid
flowchart LR
    PROTO["/proto/edgemesh/v1/*.proto<br/>Single Source of Truth (buf)"]
    PROTO -->|"Contract + Wire DTO alignment"| MOB["/mobile<br/>KMP + Compose Multiplatform<br/>(Android Studio)"]
    PROTO -->|"buf generate (connect-go)"| GO["/services/gateway-go<br/>Go ConnectRPC Gateway"]
    PROTO -->|"buf generate (connect-web)"| WEB["/web<br/>Next.js Landing + Control Plane"]
    PROTO -->|"buf generate (protobuf/pydantic)"| PY["/services/ai-worker-py<br/>Python AI & Drift Workers"]
    ML["/mlops<br/>Ultralytics + MLflow + INT8 Export"] -.->|"Publishes .tflite"| MOB
    INFRA["/infra<br/>Docker Compose • NATS • OTel • k6"] -.->|"Local Stack & Load Tests"| GO
    INFRA -.-> PY
```

---

## 7. Comprehensive Edge Cases & Resilience Matrix

| # | Failure Mode | Concrete Impact if Ignored | Engineered Mitigation in EdgeMesh |
| :--- | :--- | :--- | :--- |
| 1 | Network drops mid-batch sync (mobile never sees HTTP 200 after server commits) | Duplicate inspection rows & double cloud LLM billing on retry | Client-generated RFC 9562 UUIDv7 `client_idempotency_key`; PostgreSQL `UNIQUE` (`ON CONFLICT DO NOTHING`); NATS JetStream `Nats-Msg-Id` deduplication window. |
| 2 | Corrupted or tampered OTA `.tflite` download | Native LiteRT crash / permanent boot-loop | Two-phase atomic OTA loader: stage in `models/tmp/*.tmp` → verify SHA-256 digest → isolated dry-run dummy tensor inference guard → atomic move + DB snapshot of prior manifest for full-metadata rollback. |
| 3 | NPU/GPU delegate crash or thermal throttling on fragmented Android SoCs | App freeze, ANR, or thermal shutdown | Delegate fallback chain (`NPU → GPU → CPU/XNNPACK`) + `ThermalGovernor` throttling (`30 → 20 → 10 → 5 fps`, forcing `CPU` at `CRITICAL`). |
| 4 | Cloud LLM 429 rate limit, timeout, or malformed JSON | Dropped escalations or corrupted DB rows | NATS JetStream pull consumer with bounded concurrency, jittered exponential backoff, DLQ, strict Pydantic schema validation, and local Ollama fallback in dev. |
| 5 | Client device clock skew (wrong manual clock or offline drift) | Broken timelines & false drift-window alerts | Store both `captured_at_client` and `synced_at_server` plus monotonic `device_sequence_num`. Drift analytics bucket by verified server receipt time and set `clock_skew_flagged = true` whenever `|synced_at_server - captured_at_client| > 5 minutes`. |
| 6 | Unbounded offline crop storage (1,000+ offline captures) | Exhausted device storage & SQLite write failures | Strict 200 MB local crop cache cap via LRU eviction that **protects** all files still referenced by pending `sync_outbox` rows; ROI crops resized to `≤ 640px` WebP (~25 KB each). |
| 7 | Bad vNext model causes silent accuracy regression | Fleet-wide degradation after OTA push | Percentage-based deterministic Canary Cohorts (`10% → 50% → 100%`) + automated rollback alert when vNext rolling median confidence drops `> 15%` or p95 latency breaches budget. |
| 8 | Schema drift between older APKs and newer Go Gateway | Installed mobile apps break on backend deploys | Strict Protobuf backward-compatibility rules enforced by `buf breaking` in CI/CD (never reuse/delete field numbers) + minimum supported client version header negotiation. |
| 9 | Render Free cold starts (sleeping after 15 min idle) | Background sync times out on first request | Go static binary boots in `< 2s`; Ktor `HttpTimeout` (`15s` connect / `30s` request) prevents mutex deadlocks; WorkManager retries with exponential backoff (`30s` base). |
| 10 | Cross-tenant data leakage (Org A accessing Org B's crops/models) | Critical multi-tenant security breach | Every DB query scopes strictly by `org_id` extracted from verified JWT claims (never trusting client request body `org_id`), paired with 5-minute presigned URLs scoped to `org_{id}/...` and strict origin-matched `Authorization` header propagation. |
