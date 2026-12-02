# EdgeMesh — Shared API Contract, Event Streams & Database Schema

This document locks the wire contract between `/mobile`, `/services/gateway-go`, `/services/ai-worker-py`, and `/web`. When scaffolding `/proto/edgemesh/v1/` in Phase 0, every field name below **must** remain 100% JSON-compatible with the existing KMP mobile client.

---

## 1. Locked Mobile ConnectRPC Wire Contract (`edgemesh.v1`)

Implemented in [EdgeMeshApiClient.kt](../mobile/shared/src/commonMain/kotlin/com/edgemesh/app/data/remote/EdgeMeshApiClient.kt) and [EdgeMeshWireDtos.kt](../mobile/shared/src/commonMain/kotlin/com/edgemesh/app/data/remote/EdgeMeshWireDtos.kt).

**Transport headers on every unary RPC:**
- Method: `POST <baseUrl><procedurePath>`
- `Content-Type: application/json` (Connect protocol also accepts `application/proto` on the same paths)
- `Connect-Protocol-Version: 1`
- `Authorization: Bearer <oidc-jwt>` *(omitted in sandbox/offline mode; `em-sandbox-*` local session markers are never sent)*

### 1.1 `SyncService`

#### `POST /edgemesh.v1.SyncService/RequestPresignedUploads`
- **Request:**
  ```json
  {
    "orgId": "org-edgemesh-ind",
    "deviceId": "em-android-a1b2c3d4",
    "uploads": [
      {
        "clientIdempotencyKey": "019ab600-1111-7000-8000-000000000001",
        "contentType": "image/webp",
        "byteSize": 24810
      }
    ]
  }
  ```
- **Response:**
  ```json
  {
    "urls": [
      {
        "clientIdempotencyKey": "019ab600-1111-7000-8000-000000000001",
        "uploadUrl": "https://storage.example/org_.../crops/019ab600....webp?sig=...",
        "objectKey": "org_edgemesh_ind/crops/019ab600-1111-7000-8000-000000000001.webp"
      }
    ]
  }
  ```
- **Media Upload:** Mobile performs `PUT <uploadUrl>` directly to object storage (Supabase Storage / MinIO) with raw bytes and matching `Content-Type` (`image/webp`). Gateway RAM never touches image payloads.

#### `POST /edgemesh.v1.SyncService/SyncInspectionBatch`
- **Request:**
  ```json
  {
    "orgId": "org-edgemesh-ind",
    "deviceId": "em-android-a1b2c3d4",
    "inspections": [
      {
        "id": "019ab600-1111-7000-8000-000000000001",
        "clientIdempotencyKey": "019ab600-1111-7000-8000-000000000001",
        "orgId": "org-edgemesh-ind",
        "deviceId": "em-android-a1b2c3d4",
        "modelVersion": "v1.0.0",
        "domainPack": "LOGISTICS",
        "routingDecision": "CLOUD_ESCALATED",
        "topConfidence": 0.54,
        "detections": [
          {
            "left": 0.15,
            "top": 0.20,
            "right": 0.65,
            "bottom": 0.70,
            "classId": 0,
            "label": "parcel_crush",
            "confidence": 0.54
          }
        ],
        "cropObjectKey": "org_edgemesh_ind/crops/019ab600-1111-7000-8000-000000000001.webp",
        "capturedAtEpochMs": 1796210000000,
        "deviceSequenceNum": 10
      }
    ]
  }
  ```
- **Response:**
  ```json
  {
    "results": [
      {
        "clientIdempotencyKey": "019ab600-1111-7000-8000-000000000001",
        "accepted": true,
        "cloudRootCause": null,
        "cloudSeverityScore": null,
        "errorMessage": null
      }
    ]
  }
  ```
  *(Note: For async escalation, `cloudRootCause` and `cloudSeverityScore` are typically `null` on immediate `<120ms` ack and populated asynchronously by the Python worker, then streamed to web & mobile.)*

#### `POST /edgemesh.v1.SyncService/WatchOrgUpdates` *(Server Stream — Web Control Plane)*
- Streams live synced inspections, completed cloud VLM escalations, and `mlops.drift.alert` events scoped strictly by JWT `org_id`.
- **Resilience requirement:** Accepts an optional `cursorEventId` / `sinceEpochMs` so Next.js (`connect-web`) seamlessly resumes after Render Free idle disconnects without missing events.

### 1.2 `ModelRegistryService`

#### `POST /edgemesh.v1.ModelRegistryService/CheckModelUpdate`
- **Request:**
  ```json
  {
    "orgId": "org-edgemesh-ind",
    "deviceId": "em-android-a1b2c3d4",
    "domainPack": "LOGISTICS",
    "currentSemver": "v1.0.0",
    "activeDelegate": "GPU"
  }
  ```
- **Response:**
  ```json
  {
    "updateAvailable": true,
    "manifest": {
      "id": "logistics-v1.1.0-int8",
      "domainPack": "LOGISTICS",
      "semver": "v1.1.0",
      "quantizationType": "INT8",
      "fileSizeBytes": 4563519,
      "sha256Hash": "2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b",
      "downloadUrl": "https://huggingface.co/.../resolve/main/logistics-v1.1.0-int8.tflite",
      "canaryCohortPercent": 20
    }
  }
  ```
- **Canary Resolution Rule:** Gateway computes `MurmurHash3_32(org_id + ":" + device_id + ":" + candidate_semver) % 100`. Return `updateAvailable: true` iff bucket `< rollout_percentage` and `candidate_semver != currentSemver`.
- **`protojson` `int64` Note:** Per Proto3 JSON specification, `int64` fields (such as `ModelManifest.file_size_bytes`) serialize as JSON strings in Go `protojson` while accepting both numbers and strings on unmarshal. Milestone 9 integration tests must verify exact mobile JSON deserialization compatibility.

#### Web Control Plane RPCs (Phase 2/3)
- `PublishModelVersion` (`ML_ENGINEER` / `ORG_ADMIN` RBAC required)
- `UpdateRolloutPolicy` (canary percentage `0..100` or instant rollback kill switch)

### 1.3 `TelemetryService`

#### `POST /edgemesh.v1.TelemetryService/IngestTelemetryBatch`
- **Request:**
  ```json
  {
    "orgId": "org-edgemesh-ind",
    "deviceId": "em-android-a1b2c3d4",
    "samples": [
      {
        "thermalState": "NOMINAL",
        "activeDelegate": "NPU",
        "rollingFps": 28.4,
        "inferenceLatencyMs": 14.5,
        "heapUsedMb": 120.0,
        "capturedAtEpochMs": 1796200000000
      }
    ]
  }
  ```
- **Response:**
  ```json
  {
    "ingestedCount": 1
  }
  ```
- **Web Control Plane RPC:** `GetFleetBenchmarks` (p50/p95 inference latency by hardware tier, delegate, and model version).

### 1.4 `ControlPlaneService` ([proto/edgemesh/v1/control_plane.proto](../proto/edgemesh/v1/control_plane.proto))
- `SignIn` & `SignUp` (shared JWT auth across mobile & web)
- `ListInspections` (paginated, filterable by `domainPack`, `routingDecision`, `humanReviewStatus`)
- `SubmitHumanLabel` (Active Learning verification / bounding-box correction → updates `cloud_escalations`)
- `FindSimilarFailures` (`pgvector` HNSW cosine-similarity lookup for bulk labeling)
- `ListDriftAlerts` (rolling PSI confidence-drift alerts from `drift_alerts`)
- `GetDashboardSummary` (fleet KPIs: edge-resolved %, cloud savings, pending reviews, active devices, p95 latency)

---

## 2. Core PostgreSQL + `pgvector` Schema (Neon Free / Local Docker)

Authoritative executable DDL lives in **[infra/sql/001_init_schema.sql](../infra/sql/001_init_schema.sql)** and local dev seed in **[infra/sql/002_seed_dev.sql](../infra/sql/002_seed_dev.sql)**. Do not duplicate raw DDL here—always treat `infra/sql/` as the single source of truth.

Every tenant-owned table carries `org_id` and **must** be filtered by the JWT-derived `org_id` inside the Go Gateway repository layer (never trusting client request payload `org_id`).

| # | Table | Primary Key | Key Constraints / Indexes |
| :--- | :--- | :--- | :--- |
| 1 | `organizations` | `id` (`TEXT`) | `slug` `UNIQUE NOT NULL` |
| 2 | `users` | `id` (`UUID`, `gen_random_uuid()`) | `email` `UNIQUE`, `password_hash` (bcrypt), `role` `CHECK ('INSPECTOR','ML_ENGINEER','ORG_ADMIN')` |
| 3 | `devices` | `(org_id, device_id)` | `platform`, `active_delegate`, `installed_model_version`, `last_seen_at` |
| 4 | `model_versions` | `id` (`TEXT`) | `UNIQUE (org_id, domain_pack, semver)`, `download_url`, `canary_cohort_percent` `0..100`, `status` (`STAGING`,`CANARY`,`ACTIVE`,`ROLLED_BACK`,`ARCHIVED`) |
| 5 | `inspections` | `id` (`TEXT`) | `client_idempotency_key` `UNIQUE NOT NULL`, `detections_jsonb`, `crop_object_key`, `captured_at_client`, `synced_at_server`, `device_sequence_num`, `clock_skew_flagged` |
| 6 | `cloud_escalations` | `inspection_id` (`TEXT`, FK → `inspections`) | `provider` (`GEMINI`,`OLLAMA`,`LOOPBACK`), `verified_label`, `severity_score` `0..1`, `root_cause_summary`, `human_review_status` (`PENDING`,`APPROVED`,`CORRECTED`), `corrected_boxes_jsonb` |
| 7 | `failure_embeddings` | `inspection_id` (`TEXT`, FK → `inspections`) | `embedding vector(384)` with **HNSW cosine index** (`USING hnsw (embedding vector_cosine_ops)`) |
| 8 | `device_telemetry` | `id` (`BIGSERIAL`) | `thermal_state`, `active_delegate`, `rolling_fps`, `inference_latency_ms`, `heap_used_mb`, `captured_at_client`, `ingested_at` |
| 9 | `drift_alerts` | `id` (`UUID`, `gen_random_uuid()`) | `domain_pack`, `model_version`, `psi_score`, `baseline_confidence`, `rolling_confidence`, `sample_count`, `status` (`OPEN`,`ACKNOWLEDGED`,`RESOLVED`) |

**Extensions enabled:** `vector` (`pgvector`) and `pgcrypto`.  
**Dev seed (`002_seed_dev.sql`):** Seeds `org-edgemesh-ind`, bcrypt-hashed dev admin (`admin@edgemesh.local`), and the 3 `v1.0.0` INT8 manifests matching mobile's bundled `logistics-v1.0.0-int8` (`file_size_bytes = 4563519`, `sha256_hash = 2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b`).

---

## 3. NATS JetStream Streams & Deduplication

| Stream | Subject | Publisher | Consumer(s) | Dedup Key (`Nats-Msg-Id`) |
| :--- | :--- | :--- | :--- | :--- |
| `EDGE_INSPECTIONS` | `edge.inspection.synced` | Go Gateway | Drift Detector, Live Feed Fan-out | `insp:<client_idempotency_key>` |
| `EDGE_ESCALATIONS` | `edge.escalation.requested` | Go Gateway | Python Escalation Worker (pull, bounded concurrency + DLQ) | `esc:<client_idempotency_key>` |
| `EDGE_TELEMETRY` | `edge.telemetry.batch` | Go Gateway | Telemetry Aggregator / Prometheus Exporter | `tel:<device_id>:<ts>` |
| `MLOPS_ALERTS` | `mlops.drift.alert` | Python Drift Detector | Go Gateway `WatchOrgUpdates` Stream | `drift:<org_id>:<pack>:<ver>:<bucket>` |
