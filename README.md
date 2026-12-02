# EdgeMesh — Hybrid Edge-Cloud Visual Intelligence & On-Device MLOps Platform

**EdgeMesh** is a closed-loop hybrid visual intelligence platform built on a 100% open-source, ₹0 budget stack. It turns Android and iOS smartphones into managed edge compute nodes running sub-50ms quantized vision inference completely offline, escalating only ambiguous frames asynchronously to cloud multimodal AI, and closing the active-learning loop with canary Over-The-Air (OTA) model rollouts.

## Quick Start on a New Machine

Pulling EdgeMesh onto a new workstation? Follow **[docs/SETUP.md](docs/SETUP.md)** (or run `/edgemesh-bootstrap` in Antigravity) for the complete toolchain checklist, `.env` creation, Docker stack verification, gitignored artifact inventory, and Android Studio setup.

## Canonical Documentation (`/docs` & `.agents/`)

All engineering work across Android Studio (`/mobile`) and Antigravity IDE (`/proto`, `/services`, `/web`, `/mlops`, `/infra`) **must** follow these governing documents:

| Document | Purpose |
| :--- | :--- |
| [docs/SETUP.md](docs/SETUP.md) | **Fresh-machine setup manual**, toolchain installs, gitignored artifact map, Docker probes & troubleshooting |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Canonical v1.0 System Architecture, Mermaid diagrams, SLAs, architecture corrections, and 10-point Resilience Matrix |
| [docs/CONTRACT.md](docs/CONTRACT.md) | Locked ConnectRPC / Protobuf wire contract, PostgreSQL + `pgvector` schema, and NATS JetStream topology |
| [docs/ROADMAP.md](docs/ROADMAP.md) | Phased execution tracker (Phase 0–4), current repo gap analysis, and specialization proof checklist |
| [docs/ENGINEERING_STANDARDS.md](docs/ENGINEERING_STANDARDS.md) | Non-negotiable engineering guardrails, anti-hardcoding policy, and mobile audit/remediation ledger |
| [docs/adr/](docs/adr/ADR-001-kmp-litert-hybrid-edge.md) | Architecture Decision Records (`ADR-001` through `ADR-004`) |
| [AGENTS.md](AGENTS.md) & `.agents/` | Antigravity workspace rules (`.agents/rules/`) and slash-commandable workflow skills (`.agents/skills/`) |

## Monorepo Layout (Target vs. Current Status)

| Path | Role | Current Status |
| :--- | :--- | :--- |
| `AGENTS.md`, `/.agents` | Workspace rules & 5 slash-commandable Antigravity skills (`/edgemesh-*`) | **Active** |
| `/docs` | Setup guide, architecture specs, wire contracts, standards, ADRs | **Active** |
| `/mobile` | Kotlin Multiplatform + Compose Multiplatform + LiteRT 2.4.1 + Room KMP | **Phase 1 Built** (Android complete; iOS native bridges in Phase 2) |
| `/.github/workflows` | CI/CD pipelines (`mobile-ci.yml` + `backend-ci.yml` live; web/python pending) | **Mobile & Backend CI Live** |
| `/proto` | Single-source Protobuf contracts (`buf.yaml`, `buf.gen.yaml`, `edgemesh/v1/*.proto`) | **Milestone 8 Complete** |
| `/infra` | Local Docker Compose (`pgvector`, NATS JetStream, `pgsty/silo` S3, optional OTel/Prometheus/Grafana) + SQL migrations | **Milestone 8 Complete** |
| `/services/gateway-go` | High-concurrency Go 1.24 + `connect-go` Ingestion, Auth/RBAC & Canary OTA Gateway | **Milestone 9 Built** |
| `/services/ai-worker-py` | Python/FastAPI Escalation (Gemini/Ollama), Embedding & Drift Workers | **Pending (Milestone 10)** |
| `/web` | Next.js App Router Landing Page + Multi-Tenant Control Plane (`connect-web`) | **Pending (Phase 3)** |
| `/mlops` | Ultralytics YOLO training, FP32→FP16→INT8 quantization & MLflow tracking | **Pending (Phase 2/4)** |

## Core Engineering Pillars

1. **Sub-50ms Offline Edge Inference:** LiteRT `CompiledModel` API with hardware delegate fallback (`NPU → GPU → CPU`) and thermal FPS throttling (`30 → 20 → 10 → 5 fps`).
2. **Confidence-Gated Hybrid Routing:** High-confidence frames (`≥ 0.75`) resolve locally at ₹0 cloud LLM cost; ambiguous detections (`0.35–0.74`) crop a padded WebP ROI (`≤ 640px`, ~15–35 KB) and queue in Room SQLite for async cloud VLM root-cause analysis.
3. **End-to-End Idempotent Offline Sync:** Client-generated RFC 9562 UUIDv7 keys + transactional SQLite outbox + PostgreSQL `ON CONFLICT DO NOTHING` + NATS `Nats-Msg-Id` deduplication.
4. **Safe Canary OTA Rollouts:** Deterministic `MurmurHash(org + device + version) % 100` cohorting + two-phase `.tmp` download → SHA-256 verification → isolated dry-run inference guard → atomic swap with full-metadata rollback.
