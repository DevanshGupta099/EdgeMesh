# EdgeMesh — Repository Agent Rules (`AGENTS.md`)

You are working on **EdgeMesh**, a Hybrid Edge-Cloud Visual Intelligence & On-Device MLOps Platform built on a 100% open-source, ₹0 budget stack.

## Canonical Documentation (Read Before Designing or Editing)

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Canonical v1.0 architecture, Mermaid diagrams, SLAs, and 10-point Resilience Matrix.
- [docs/CONTRACT.md](docs/CONTRACT.md) — Locked ConnectRPC / Protobuf wire contract, PostgreSQL + `pgvector` schema, and NATS JetStream topology.
- [docs/SETUP.md](docs/SETUP.md) — Full fresh-machine onboarding, toolchain versions, gitignored artifacts, and local Docker/mobile bring-up.
- [docs/ROADMAP.md](docs/ROADMAP.md) — Phase 0–4 milestone tracker and remaining backlog.
- [docs/ENGINEERING_STANDARDS.md](docs/ENGINEERING_STANDARDS.md) — Non-negotiable engineering guardrails and mobile audit ledger.
- [docs/adr/](docs/adr/ADR-001-kmp-litert-hybrid-edge.md) — Binding Architecture Decision Records (`ADR-001` through `ADR-004`).

## Non-Negotiable Architecture Invariants

1. **Single Contract Source of Truth (`/proto/edgemesh/v1/`):**
   - Never drift field names between `proto/edgemesh/v1/*.proto` (`snake_case`) and `mobile/shared/src/commonMain/kotlin/com/edgemesh/app/data/remote/EdgeMeshWireDtos.kt` (`camelCase`).
   - Never delete or reuse Protobuf field numbers; keep `buf lint` (`STANDARD`) and `buf breaking` (`FILE`) green.
   - Watch the `protojson` `int64` JSON-string rule whenever returning `int64` fields to mobile.
2. **Zero Hardcoded Secrets, Fake Hashes, or Fabricated Metrics:**
   - Never commit `.env`, API keys (`GEMINI_API_KEY`), JWT secrets, or real credentials. Only commit `.env.example`.
   - In `/mobile`, keep all bundled fallback model metadata exclusively in `BundledModelCatalog.kt` and identity defaults in `AppPreferences.kt`.
   - Never ship fake SHA-256 hex digests, dead URLs, or hardcoded live benchmark numbers pretending to be hardware measurements.
3. **Multi-Tenant Isolation & Auth Hygiene:**
   - Always derive `org_id` strictly from verified JWT claims on the server—never trust client request payload `org_id` for authorization or SQL scoping.
   - Local mobile sandbox markers (`em-sandbox-*`) must never be sent as `Authorization: Bearer` headers over HTTP.
   - Keep `android:allowBackup="false"`, enforce HTTPS for non-loopback OTA downloads, and match exact URL origin (`protocol`, `host`, `port`) before attaching auth headers.
4. **Media Offload & End-to-End Idempotency:**
   - Never proxy ROI WebP crop bytes through Go Gateway RAM; always issue short-lived (5-minute) org-scoped presigned PUT URLs directly to S3-compatible storage (`pgsty/silo` locally, Supabase Storage in cloud).
   - Both `LOCAL_RESOLVED` (metadata-only) and `CLOUD_ESCALATED` (with WebP ROI crop) must flow through Room's transactional `sync_outbox` with RFC 9562 UUIDv7 `client_idempotency_key`.
   - Enforce `ON CONFLICT (client_idempotency_key) DO NOTHING` in PostgreSQL and `Nats-Msg-Id` deduplication in NATS JetStream.
   - Always protect pending `sync_outbox` crop paths during 200 MB LRU eviction.
5. **Safe Atomic OTA & Schema Evolution:**
   - OTA activation must always stage to `.tmp` → verify SHA-256 → run isolated dry-run inference → atomically promote → snapshot the prior `ModelManifest` for full-metadata rollback.
   - Every Room entity edit requires incrementing `@Database(version = ...)` and adding an explicit `Migration`.
   - Every Postgres schema edit requires an idempotent numbered SQL migration in `infra/sql/`.
6. **₹0 Open-Source Stack Discipline:**
   - Do not introduce paid SaaS dependencies, Kafka clusters, or proprietary container registries.
   - Official `minio/minio` and `minio/mc` images were removed from Docker Hub; use `pgsty/silo:latest` and `pgsty/mc:latest` in local Docker Compose.
7. **Milestone Scope & Documentation Sync:**
   - Respect explicit per-milestone folder boundaries (e.g., do not touch `/mobile` when a backend/infra milestone forbids it).
   - Whenever contracts, env vars, ports, Docker services, or gitignored artifacts change, update `docs/SETUP.md`, `docs/CONTRACT.md`, `.env.example`, and `docs/ROADMAP.md` in the same change.

## Workspace Skills (Slash-Commandable Workflows)

Activate these project skills in `.agents/skills/` for recurring procedures:
- `/edgemesh-bootstrap` — Fresh-machine setup, tool verification, `.env` creation, Docker boot, and end-to-end health checks.
- `/edgemesh-proto-sync` — Edit `.proto` contracts, run `buf lint`/`buf breaking`/`buf generate`, and verify mobile DTO parity.
- `/edgemesh-infra-verify` — Boot, inspect, troubleshoot, or cleanly reset the local Docker (`pgvector`, NATS JetStream, Silo/MinIO, optional OTel/Prometheus/Grafana) stack.
- `/edgemesh-mobile-verify` — Verify Android host tests, Room schema export, Debug APK assembly, and iOS framework build rules.
- `/edgemesh-milestone-ship` — Pre-commit security/doc/test checklist and clean conventional commit & push workflow.
