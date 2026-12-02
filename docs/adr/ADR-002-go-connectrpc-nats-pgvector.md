# ADR-002: Go + ConnectRPC + NATS JetStream + Neon `pgvector` Over Kafka & REST Monoliths

- **Status:** Accepted
- **Date:** 2026-12-02
- **Scope:** `/proto`, `/services/gateway-go`, `/services/ai-worker-py`, `/web`, `/infra`

---

## Context

EdgeMesh's cloud control plane must satisfy four competing constraints on a **₹0 open-source / credit-card-free student budget** (Render Free 512 MB RAM with 15-min idle sleep, Neon Free PostgreSQL, Vercel Hobby):

1. **Bursty Edge Fan-In:** Field devices reconnecting after hours in Airplane Mode flush batches of 40+ inspections and telemetry rollups at once; ingestion acks must remain `≤ 120 ms` p95.
2. **Polyglot Contract Safety:** Mobile (Kotlin/KMP), Gateway (Go), AI Workers (Python), and Web Control Plane (Next.js/TypeScript) must stay strictly synchronized without hand-maintaining duplicate OpenAPI/Swagger specs.
3. **Decoupled Slow Cloud AI:** Gemini Multimodal / Ollama root-cause inference takes 1.5–4 seconds and enforces free-tier RPM limits; it must never block mobile sync batches or drop jobs on HTTP 429.
4. **Vector Failure Clustering Without Extra Paid Services:** Active Learning reviewers need cosine-similarity search across recurring edge failures without provisioning a separate Pinecone/Weaviate/Qdrant cluster.

---

## Decision

Adopt a clean polyglot control-plane architecture anchored by four open-source primitives:

1. **Protobuf + ConnectRPC (`buf` + `connect-go` + `connect-web`):** One `proto/edgemesh/v1/*.proto` source of truth generates Go servers (`services/gateway-go/gen`) and browser-native TypeScript clients (`web/src/gen`), while speaking Connect Protocol v1 JSON natively with KMP's Ktor client (`EdgeMeshApiClient.kt`) — zero Envoy/gRPC-Web proxy required.
2. **Go Core Ingestion Gateway (`services/gateway-go`):** Compiled static binary (~25–50 MB RAM, `< 2 s` Render Free cold start) handling JWT/RBAC, idempotent batch SQL writes (`ON CONFLICT (client_idempotency_key) DO NOTHING`), 5-minute org-scoped presigned PUT URLs (bypassing Go RAM for WebP crops), and deterministic MurmurHash3 canary cohort resolution.
3. **NATS JetStream (`nats:2.10-alpine`) Over Apache Kafka:** Single lightweight Go broker (<30 MB RAM vs. multi-GB Kafka/KRaft clusters) providing durable streams, pull-consumer backpressure, DLQ retries, and built-in `Nats-Msg-Id` deduplication for `edge.escalation.requested`, `edge.inspection.synced`, `edge.telemetry.batch`, and `mlops.drift.alert`.
4. **PostgreSQL 17 + `pgvector` (Docker locally / Neon Free in cloud):** Consolidates multi-tenant relational tables, JSONB detections, time-series telemetry, and `vector(384)` HNSW cosine-similarity failure clustering (`failure_embeddings`) in a single ACID database.

---

## Alternatives Rejected

- **Apache Kafka + Schema Registry:** Excessive RAM/CPU footprint for free-tier cloud demos and slow local developer startup; overkill when NATS JetStream provides identical at-least-once replay and deduplication semantics at ~1% of the memory cost.
- **Single FastAPI / Node.js REST Monolith:** Slower cold starts, higher idle memory under bursty concurrent mobile syncs, and weaker multi-language contract guarantees compared to `buf breaking` + ConnectRPC.
- **Dedicated Vector DB (Pinecone / Qdrant Cloud):** Introduces cross-store consistency bugs, extra credentials, and multi-tenant isolation risk vs. transactional `org_id`-scoped joins inside PostgreSQL + `pgvector`.

---

## Tradeoffs & Mitigations

- **Two Backend Languages (Go + Python):** Isolates latency-sensitive network/RPC ingestion in Go while keeping PyTorch/Pydantic/Gemini/Ollama/sentence-transformers in Python (`services/ai-worker-py`).
- **Render Free Idle Sleep:** Go's `< 2 s` boot time paired with Ktor `HttpTimeout` (15 s connect / 30 s request), WorkManager exponential backoff, and cursor-based reconnect (`cursor_event_id`) on `WatchOrgUpdates` absorbs free-tier cold starts gracefully.
- **`protojson` `int64` Encoding Nuance:** Per Proto3 JSON specification, `int64` fields (e.g., `ModelManifest.file_size_bytes`) serialize as JSON strings in Go `protojson` while unmarshaling both numbers and strings; Milestone 9 integration tests will explicitly verify end-to-end JSON interoperability against `/mobile`.
