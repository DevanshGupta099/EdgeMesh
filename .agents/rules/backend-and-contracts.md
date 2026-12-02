# EdgeMesh — Contract & Backend Engineering Rules

Applies whenever working in `proto/`, `services/gateway-go/`, `services/ai-worker-py/`, `infra/`, or `web/`.

## Protobuf & ConnectRPC Rules

- Keep all v1 contracts inside `proto/edgemesh/v1/` under `package edgemesh.v1;` with `option go_package = "github.com/DevanshGupta099/EdgeMesh/services/gateway-go/gen/edgemesh/v1;edgemeshv1";`.
- Every RPC method `Foo` must use unique `FooRequest` and `FooResponse` messages (`buf` `STANDARD` lint compliance).
- Keep mobile-facing enum-like fields (`domain_pack`, `routing_decision`, `thermal_state`, `active_delegate`) as `string` to preserve 1:1 ConnectRPC `protojson` compatibility with `mobile/.../EdgeMeshWireDtos.kt`.
- Never manually edit generated code under `services/gateway-go/gen/` or `web/src/gen/`; regenerate exclusively via `buf generate` from `proto/`.

## Go Gateway (`services/gateway-go`) Rules

- Extract `org_id`, `user_id`, and `role` solely from the verified JWT interceptor context; ignore untrusted tenant IDs in request bodies when querying or mutating PostgreSQL.
- Keep `SyncInspectionBatch` acknowledgements under `120 ms` p95: persist idempotently (`ON CONFLICT (client_idempotency_key) DO NOTHING`), publish to NATS JetStream with `Nats-Msg-Id`, and return immediately without waiting on cloud LLM calls.
- Flag `clock_skew_flagged = true` when `|synced_at_server - captured_at_client| > 5 minutes`.
- Use deterministic `MurmurHash3_32(org_id + ":" + device_id + ":" + semver) % 100` for canary OTA cohort resolution.
- Scope presigned S3 PUT/GET URLs to `org_<org_id>/...` with a 5-minute TTL.

## Python AI Workers (`services/ai-worker-py`) Rules

- Consume `edge.escalation.requested` via durable NATS JetStream pull consumers with bounded concurrency, exponential backoff, and a Dead-Letter Queue (DLQ).
- Validate all Gemini Multimodal / Ollama structured outputs through strict Pydantic models before writing to `cloud_escalations`.
- Always support local Ollama fallback when `GEMINI_API_KEY` is unset or rate-limited (`429`) in local development.
- Compute rolling confidence drift (PSI / KS-test) using verified `synced_at_server` timestamps so skewed client clocks cannot poison drift alerts.

## PostgreSQL & Docker Infra (`infra/`) Rules

- Keep all SQL scripts in `infra/sql/` strictly idempotent (`IF NOT EXISTS`, `ON CONFLICT DO NOTHING`) and numbered sequentially (`001_...`, `002_...`).
- Preserve the 9 core tables (`organizations`, `users`, `devices`, `model_versions`, `inspections`, `cloud_escalations`, `failure_embeddings`, `device_telemetry`, `drift_alerts`) and the `pgvector` HNSW cosine index (`vector_cosine_ops`).
- Use `pgsty/silo:latest` + `pgsty/mc:latest` (never deleted Docker Hub `minio/minio` or `minio/mc`).
- Keep observability containers (`otel-collector`, `prometheus`, `grafana`) behind `profiles: ["obs"]` so default `docker compose up -d` stays fast and lightweight.
