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

Authoritative executable DDL lives in [infra/sql/001_init_schema.sql](../infra/sql/001_init_schema.sql) and local dev seed in [infra/sql/002_seed_dev.sql](../infra/sql/002_seed_dev.sql) (9 tables: `organizations`, `users`, `devices`, `model_versions`, `inspections`, `cloud_escalations`, `failure_embeddings` with HNSW `vector(384)` cosine index, `device_telemetry`, and `drift_alerts`).

Every tenant-owned table carries `org_id` and **must** be filtered by the JWT-derived `org_id` inside the Go Gateway repository layer (never trusting client request payload `org_id`).

```sql
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TYPE user_role AS ENUM ('INSPECTOR', 'ML_ENGINEER', 'ORG_ADMIN');
CREATE TYPE domain_pack AS ENUM ('LOGISTICS', 'SAFETY', 'FACILITY');
CREATE TYPE routing_decision AS ENUM ('LOCAL_RESOLVED', 'CLOUD_ESCALATED');
CREATE TYPE escalation_provider AS ENUM ('GEMINI', 'OLLAMA');
CREATE TYPE human_review_status AS ENUM ('PENDING', 'APPROVED', 'CORRECTED');
CREATE TYPE model_status AS ENUM ('STAGING', 'CANARY', 'ACTIVE', 'ROLLED_BACK', 'ARCHIVED');

CREATE TABLE organizations (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE users (
    id UUID PRIMARY KEY,
    org_id TEXT NOT NULL REFERENCES organizations(id),
    email TEXT NOT NULL UNIQUE,
    role user_role NOT NULL DEFAULT 'INSPECTOR',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE devices (
    device_id TEXT NOT NULL,
    org_id TEXT NOT NULL REFERENCES organizations(id),
    os TEXT NOT NULL,
    soc_chipset TEXT,
    active_delegate TEXT,
    installed_model_version TEXT,
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (org_id, device_id)
);

CREATE TABLE model_versions (
    id TEXT PRIMARY KEY,
    org_id TEXT NOT NULL REFERENCES organizations(id),
    domain_pack domain_pack NOT NULL,
    semver TEXT NOT NULL,
    quantization_type TEXT NOT NULL DEFAULT 'INT8',
    file_size_bytes BIGINT NOT NULL,
    sha256_hash TEXT NOT NULL,
    artifact_url TEXT NOT NULL,
    rollout_percentage INT NOT NULL DEFAULT 0 CHECK (rollout_percentage BETWEEN 0 AND 100),
    status model_status NOT NULL DEFAULT 'STAGING',
    benchmark_map_score REAL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (org_id, domain_pack, semver)
);

CREATE TABLE inspections (
    id UUID PRIMARY KEY,
    client_idempotency_key UUID NOT NULL UNIQUE,
    org_id TEXT NOT NULL REFERENCES organizations(id),
    device_id TEXT NOT NULL,
    model_version TEXT NOT NULL,
    domain_pack domain_pack NOT NULL,
    routing_decision routing_decision NOT NULL,
    top_confidence REAL NOT NULL,
    detections_jsonb JSONB NOT NULL DEFAULT '[]'::jsonb,
    crop_storage_key TEXT,
    device_sequence_num BIGINT NOT NULL,
    captured_at_client TIMESTAMPTZ NOT NULL,
    synced_at_server TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    clock_skew_flagged BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_inspections_org_synced ON inspections (org_id, synced_at_server DESC);
CREATE INDEX idx_inspections_org_pack_ver ON inspections (org_id, domain_pack, model_version, synced_at_server DESC);

CREATE TABLE cloud_escalations (
    inspection_id UUID PRIMARY KEY REFERENCES inspections(id) ON DELETE CASCADE,
    org_id TEXT NOT NULL REFERENCES organizations(id),
    provider escalation_provider NOT NULL,
    verified_label TEXT NOT NULL,
    severity_score REAL NOT NULL CHECK (severity_score BETWEEN 0.0 AND 1.0),
    root_cause_summary TEXT NOT NULL,
    llm_latency_ms INT NOT NULL,
    human_review_status human_review_status NOT NULL DEFAULT 'PENDING',
    corrected_boxes_jsonb JSONB,
    reviewed_by UUID REFERENCES users(id),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- NOTE: Dimension 384 matches text embeddings (all-MiniLM-L6-v2 on root_cause + labels).
-- If switching Embedding Worker to image embeddings (OpenCLIP/SigLIP), migrate column to vector(512).
CREATE TABLE failure_embeddings (
    inspection_id UUID PRIMARY KEY REFERENCES inspections(id) ON DELETE CASCADE,
    org_id TEXT NOT NULL REFERENCES organizations(id),
    embedding vector(384) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_failure_embeddings_hnsw
    ON failure_embeddings USING hnsw (embedding vector_cosine_ops);

CREATE TABLE device_telemetry (
    id BIGSERIAL PRIMARY KEY,
    org_id TEXT NOT NULL REFERENCES organizations(id),
    device_id TEXT NOT NULL,
    model_version TEXT,
    avg_latency_ms REAL NOT NULL,
    p95_latency_ms REAL,
    avg_fps REAL NOT NULL,
    heap_used_mb REAL,
    thermal_state TEXT NOT NULL,
    delegate_used TEXT NOT NULL,
    captured_at_client TIMESTAMPTZ NOT NULL,
    ingested_at_server TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_telemetry_org_time ON device_telemetry (org_id, ingested_at_server DESC);
```

---

## 3. NATS JetStream Streams & Deduplication

| Stream | Subject | Publisher | Consumer(s) | Dedup Key (`Nats-Msg-Id`) |
| :--- | :--- | :--- | :--- | :--- |
| `EDGE_INSPECTIONS` | `edge.inspection.synced` | Go Gateway | Drift Detector, Live Feed Fan-out | `insp:<client_idempotency_key>` |
| `EDGE_ESCALATIONS` | `edge.escalation.requested` | Go Gateway | Python Escalation Worker (pull, bounded concurrency + DLQ) | `esc:<client_idempotency_key>` |
| `EDGE_TELEMETRY` | `edge.telemetry.batch` | Go Gateway | Telemetry Aggregator / Prometheus Exporter | `tel:<device_id>:<ts>` |
| `MLOPS_ALERTS` | `mlops.drift.alert` | Python Drift Detector | Go Gateway `WatchOrgUpdates` Stream | `drift:<org_id>:<pack>:<ver>:<bucket>` |
