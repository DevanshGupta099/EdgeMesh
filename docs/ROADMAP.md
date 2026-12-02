# EdgeMesh — Phased Execution Roadmap & Current Gap Tracker

Legend: `[x]` Complete · `[~]` Partial / In Progress · `[ ]` Not Started

---

## Current Repository Reality Check

As of this checkpoint, **Phase 0 / Milestone 8** (`/proto` + `/infra` + `/docs` + `.agents/`), **Phase 1** (`/mobile` Android KMP + LiteRT + Room + Mobile CI), and **Milestone 9 (`services/gateway-go` + `backend-ci.yml`)** are implemented, while **Milestone 10 (`services/ai-worker-py`)**, **Domain Models (`/mlops`)**, **Phase 3 (Next.js Web Control Plane)**, and **Phase 4 (OTel + Grafana + k6 + Walkthrough)** remain to be built.

---

## Phase 0 / Milestone 8: Architecture, Contract Lock & Local Infra (Antigravity IDE)
- [x] Canonical `/docs` governance created (`SETUP.md`, `ARCHITECTURE.md`, `CONTRACT.md`, `ROADMAP.md`, `ENGINEERING_STANDARDS.md`)
- [x] Antigravity workspace governance created (`AGENTS.md`, `.agents/rules/*.md`, and 5 slash-commandable skills under `.agents/skills/`)
- [x] Architecture Decision Records (`ADR-001-kmp-litert-hybrid-edge.md`, `ADR-002-go-connectrpc-nats-pgvector.md`, `ADR-003`, `ADR-004`) authored
- [x] Created `/proto/edgemesh/v1/` (`sync.proto`, `models.proto`, `telemetry.proto`, `control_plane.proto`) strictly matching [CONTRACT.md](CONTRACT.md) and mobile wire DTOs
- [x] Configured `proto/buf.yaml` (`STANDARD` lint + `FILE` breaking) and `proto/buf.gen.yaml` (`connect-go` + `bufbuild/es`)
- [x] Created `/infra/docker-compose.yml` (`pgvector/pgvector:pg17`, `nats:2.10-alpine`, `pgsty/silo:latest`, `pgsty/mc:latest`, optional `obs` profile with OTel/Prometheus/Grafana), `.env.example`, root `.gitignore`, and SQL migrations (`001_init_schema.sql`, `002_seed_dev.sql`)
- [x] Verify local Docker stack (`pgvector 0.8.7`, `pgcrypto 1.3`, 9 tables, seeded `model_versions`, NATS JetStream, Silo S3 buckets healthy)
- [x] Add GitHub Actions `buf lint` + `buf breaking` + Go Gateway CI gate (`.github/workflows/backend-ci.yml`) alongside `mobile-ci.yml`

## Phase 1: EdgeMesh Mobile App (Android Studio — KMP + Compose Multiplatform)
- [x] KMP + Compose Multiplatform project (`:androidApp`, `:shared`, `iosApp`) with Material 3 Monochrome Titanium UI
- [x] Android CameraX live viewfinder + LiteRT 2.4.1 `CompiledModel` INT8 inference (`NPU → GPU → CPU` + XNNPACK fallback)
- [x] Confidence-Gated Hybrid Router (`≥ 0.75` local, `0.35–0.74` padded WebP ROI escalation, `< 0.35` discard)
- [x] Room KMP SQLite (`v3` with `MIGRATION_1_2`, `MIGRATION_2_3`), transactional `sync_outbox`, protected 200 MB LRU cache, WorkManager background sync
- [x] OTA Model Manager (HTTPS guard, origin-matched auth, SHA-256 verification, isolated dry-run smoke test, atomic promotion, full-metadata rollback + artifact cleanup)
- [x] GitHub Actions Mobile CI (`.github/workflows/mobile-ci.yml`: Android unit tests + Debug APK + macOS iOS Simulator framework link)
- [~] iOS Native Hardware Bridges (`iosMain`): Room SQLite, Ktor Darwin, POSIX atomic file storage, `NSProcessInfo` thermal telemetry, and `TFL3` validation are wired; **remaining:** AVFoundation camera feed, CoreML/LiteRT iOS inference, native WebP/JPEG cropper, and `BGTaskScheduler` sync
- [ ] Replace generic bundled COCO detector (`edgemesh_detector_int8.tflite`) with trained domain packs (`LOGISTICS`, `SAFETY`, `FACILITY`) hosted on Hugging Face Hub
- [ ] Replace local sandbox auth fallback with real OIDC/Supabase Auth token exchange once Phase 2 Identity Plane is live

## Phase 2: Polyglot Backend, Event Bus & AI Pipeline (Antigravity IDE)
- [x] `/services/gateway-go`: Go 1.24 + `connect-go` Core Gateway implementing `SyncService`, `ModelRegistryService`, `TelemetryService`, and `ControlPlaneService` (+ `/healthz`, `/metrics`, `h2c`, multi-stage `Dockerfile`, Compose `--profile app`)
- [x] JWT + Multi-Tenant RBAC interceptor (unary + server-streaming) enforcing JWT-only `org_id` scoping and rejecting `em-sandbox-*` tokens
- [x] Presigned WebP crop upload generator (dual `minio-go/v7` offline SigV4 signer targeting `MINIO_PUBLIC_ENDPOINT`, 5-min TTL, org-prefixed keys)
- [x] Deterministic Canary OTA cohort resolver (`MurmurHash3_32(org:device:semver) % 100`) + transactional rollout/rollback policy updates
- [ ] `/services/ai-worker-py` *(Milestone 10)*: Python/FastAPI async workers:
  - [ ] Escalation Worker (NATS pull consumer + DLQ, Gemini Multimodal Free Tier + local Ollama fallback, strict Pydantic JSON output)
  - [ ] Embedding Worker (`pgvector` HNSW failure vectors)
  - [ ] Drift Detector Worker (rolling PSI / KS-test publishing `mlops.drift.alert`)
- [ ] `/mlops`: Ultralytics YOLO training + FP32 / FP16 / INT8 export scripts tracked in MLflow + v1/v2 `.tflite` models published to Hugging Face Hub

## Phase 3: Public Website & Multi-Tenant Control Plane (Antigravity IDE)
- [ ] `/web`: Next.js App Router + TypeScript + Tailwind CSS connected directly to Go via `connect-web`
- [ ] Public Landing Page (live Edge vs. Cloud Cost & Latency Calculator, architecture overview, hardware benchmarks, Android APK download, read-only Sandbox)
- [ ] Unified Auth (Login/Signup shared with mobile via Supabase Auth / OIDC)
- [ ] Live Inspection Hub (server-streamed feed with cursor reconnect, bounding-box overlays, cloud VLM explanations, PDF audit export)
- [ ] Active Learning & Human-in-the-Loop Queue (bounding-box verification/correction + `pgvector` visually/semantically similar failure bulk triage + YOLO/COCO dataset export)
- [ ] Drift & Canary OTA Registry Console (rolling confidence-drift charts, v1 vs. v2 benchmark comparisons, percentage canary slider & instant rollback)
- [ ] Zero-cost cloud deployment: Vercel Hobby (`/web`) + Render Free (Go/Python) + Neon Free (Postgres + `pgvector`) + Supabase Auth & Storage + Hugging Face Hub

## Phase 4: Production Hardening & Specialization Proof
- [ ] OpenTelemetry distributed trace propagation (`Mobile → Go → NATS → Python`) + Prometheus + Grafana dashboards
- [ ] Physical Android hardware benchmark tables (FP32 vs. FP16 vs. INT8: p50/p95 ms, FPS, model MB, RAM, thermal impact) published in `/docs/BENCHMARKS.md`
- [ ] Reproducible `k6` load test scripts against Go Gateway proving `≤ 120 ms` p95 ingestion ack latency
- [ ] Full monorepo CI regression gates (Go tests, Python pytest, Next.js build/lint, `buf breaking`, Android/iOS builds)
- [ ] 3-minute engineering walkthrough video: Airplane Mode live scan → reconnect batch sync → cloud VLM escalation → Active Learning label → Canary OTA v2 rollout back to phone
