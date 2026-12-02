-- EdgeMesh PostgreSQL + pgvector Production Schema (Migration 001)
-- Idempotent initialization script auto-executed by Docker Postgres entrypoint.

CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Multi-tenant organizations
CREATE TABLE IF NOT EXISTS organizations (
    id         TEXT PRIMARY KEY,
    slug       TEXT NOT NULL UNIQUE,
    name       TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 2. Operators, ML engineers, and workspace admins (shared mobile + web auth)
CREATE TABLE IF NOT EXISTS users (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id        TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    email         TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    role          TEXT NOT NULL CHECK (role IN ('INSPECTOR', 'ML_ENGINEER', 'ORG_ADMIN')),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_users_org_id ON users (org_id);

-- 3. Managed edge smartphones / field compute nodes
CREATE TABLE IF NOT EXISTS devices (
    device_id               TEXT NOT NULL,
    org_id                  TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    platform                TEXT NOT NULL DEFAULT 'ANDROID',
    active_delegate         TEXT NOT NULL DEFAULT 'CPU',
    installed_model_version TEXT,
    last_seen_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (org_id, device_id)
);
CREATE INDEX IF NOT EXISTS idx_devices_last_seen ON devices (org_id, last_seen_at DESC);

-- 4. Quantized OTA model registry & canary rollout policy
CREATE TABLE IF NOT EXISTS model_versions (
    id                    TEXT PRIMARY KEY,
    org_id                TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    domain_pack           TEXT NOT NULL CHECK (domain_pack IN ('LOGISTICS', 'SAFETY', 'FACILITY')),
    semver                TEXT NOT NULL,
    quantization_type     TEXT NOT NULL DEFAULT 'INT8',
    file_size_bytes       BIGINT NOT NULL CHECK (file_size_bytes >= 0),
    sha256_hash           TEXT NOT NULL,
    download_url          TEXT NOT NULL,
    canary_cohort_percent INT NOT NULL DEFAULT 0 CHECK (canary_cohort_percent BETWEEN 0 AND 100),
    status                TEXT NOT NULL DEFAULT 'STAGING'
                          CHECK (status IN ('STAGING', 'CANARY', 'ACTIVE', 'ROLLED_BACK', 'ARCHIVED')),
    benchmark_map_score   REAL,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (org_id, domain_pack, semver)
);
CREATE INDEX IF NOT EXISTS idx_model_versions_lookup
    ON model_versions (org_id, domain_pack, status, created_at DESC);

-- 5. Idempotent mobile inspection log (local-resolved metadata + cloud-escalated records)
CREATE TABLE IF NOT EXISTS inspections (
    id                      TEXT PRIMARY KEY,
    client_idempotency_key  TEXT NOT NULL UNIQUE,
    org_id                  TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    device_id               TEXT NOT NULL,
    model_version           TEXT NOT NULL,
    domain_pack             TEXT NOT NULL CHECK (domain_pack IN ('LOGISTICS', 'SAFETY', 'FACILITY')),
    routing_decision        TEXT NOT NULL CHECK (routing_decision IN ('LOCAL_RESOLVED', 'CLOUD_ESCALATED', 'DISCARDED')),
    top_confidence          REAL NOT NULL CHECK (top_confidence BETWEEN 0.0 AND 1.0),
    detections_jsonb        JSONB NOT NULL DEFAULT '[]'::jsonb,
    crop_object_key         TEXT,
    captured_at_client      TIMESTAMPTZ NOT NULL,
    synced_at_server        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    device_sequence_num     BIGINT NOT NULL DEFAULT 0,
    clock_skew_flagged      BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX IF NOT EXISTS idx_inspections_org_synced
    ON inspections (org_id, synced_at_server DESC);
CREATE INDEX IF NOT EXISTS idx_inspections_org_pack_version
    ON inspections (org_id, domain_pack, model_version, synced_at_server DESC);
CREATE INDEX IF NOT EXISTS idx_inspections_org_routing
    ON inspections (org_id, routing_decision, synced_at_server DESC);

-- 6. Cloud multimodal VLM escalations & Active Learning human review queue
CREATE TABLE IF NOT EXISTS cloud_escalations (
    inspection_id       TEXT PRIMARY KEY REFERENCES inspections(id) ON DELETE CASCADE,
    org_id              TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    provider            TEXT NOT NULL CHECK (provider IN ('GEMINI', 'OLLAMA', 'LOOPBACK')),
    verified_label      TEXT NOT NULL,
    severity_score      REAL NOT NULL CHECK (severity_score BETWEEN 0.0 AND 1.0),
    root_cause_summary  TEXT NOT NULL,
    llm_latency_ms      INT NOT NULL DEFAULT 0 CHECK (llm_latency_ms >= 0),
    human_review_status TEXT NOT NULL DEFAULT 'PENDING'
                        CHECK (human_review_status IN ('PENDING', 'APPROVED', 'CORRECTED')),
    corrected_boxes_jsonb JSONB,
    reviewed_by         UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_cloud_escalations_review
    ON cloud_escalations (org_id, human_review_status, updated_at DESC);

-- 7. 384-dim failure embeddings with pgvector HNSW cosine-similarity index
CREATE TABLE IF NOT EXISTS failure_embeddings (
    inspection_id TEXT PRIMARY KEY REFERENCES inspections(id) ON DELETE CASCADE,
    org_id        TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    embedding     vector(384) NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_failure_embeddings_org ON failure_embeddings (org_id);
CREATE INDEX IF NOT EXISTS idx_failure_embeddings_hnsw
    ON failure_embeddings USING hnsw (embedding vector_cosine_ops);

-- 8. Edge hardware telemetry rollups (latency, FPS, RAM, thermal state, delegate)
CREATE TABLE IF NOT EXISTS device_telemetry (
    id                   BIGSERIAL PRIMARY KEY,
    org_id               TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    device_id            TEXT NOT NULL,
    thermal_state        TEXT NOT NULL,
    active_delegate      TEXT NOT NULL,
    rolling_fps          REAL NOT NULL,
    inference_latency_ms REAL NOT NULL,
    heap_used_mb         REAL NOT NULL,
    captured_at_client   TIMESTAMPTZ NOT NULL,
    ingested_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_device_telemetry_org_ingested
    ON device_telemetry (org_id, ingested_at DESC);
CREATE INDEX IF NOT EXISTS idx_device_telemetry_device
    ON device_telemetry (org_id, device_id, ingested_at DESC);

-- 9. Automated rolling confidence-drift alerts (PSI / KS-test worker output)
CREATE TABLE IF NOT EXISTS drift_alerts (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id              TEXT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    domain_pack         TEXT NOT NULL CHECK (domain_pack IN ('LOGISTICS', 'SAFETY', 'FACILITY')),
    model_version       TEXT NOT NULL,
    psi_score           REAL NOT NULL,
    baseline_confidence REAL NOT NULL,
    rolling_confidence  REAL NOT NULL,
    sample_count        INT NOT NULL CHECK (sample_count >= 0),
    status              TEXT NOT NULL DEFAULT 'OPEN'
                        CHECK (status IN ('OPEN', 'ACKNOWLEDGED', 'RESOLVED')),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_drift_alerts_org_status
    ON drift_alerts (org_id, status, created_at DESC);
