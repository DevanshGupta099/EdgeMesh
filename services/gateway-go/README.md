# EdgeMesh Core Gateway (`services/gateway-go`)

High-concurrency **Go 1.24 + ConnectRPC (`connect-go`)** edge ingestion, JWT/RBAC authentication, direct-to-S3 presigned crop offload, deterministic MurmurHash3 canary OTA, telemetry aggregation, and `pgvector` control-plane API.

## Architecture & Package Layout

| Path | Responsibility |
| :--- | :--- |
| `cmd/gateway/main.go` | Startup retry loops (Postgres + NATS), ConnectRPC handler registration, `h2c` (HTTP/1.1 + HTTP/2 cleartext) server on `:8080`, graceful shutdown |
| `gen/edgemesh/v1/` | Generated Protobuf + `connect-go` stubs from `proto/edgemesh/v1/*.proto` (`buf generate`) |
| `internal/config/` | Environment loader honoring `GATEWAY_PORT`/`PORT`, Postgres, NATS, Silo/MinIO, JWT, CORS, 5-min presign TTL, and 5-min clock-skew threshold |
| `internal/auth/` | HS256 JWT issuance/verification (rejects `em-sandbox-*` local mobile tokens), `pgcrypto`-compatible bcrypt hashing, ConnectRPC unary + streaming auth interceptor, RBAC helpers (`INSPECTOR`, `ML_ENGINEER`, `ORG_ADMIN`) |
| `internal/canary/` | Zero-dependency canonical 32-bit MurmurHash3 (`Sum32`) and deterministic cohort bucketing (`Bucket(orgID, deviceID, semver) % 100`) |
| `internal/storage/` | Dual `minio-go/v7` S3 client: internal client for Docker bucket health checks + offline SigV4 `presignClient` bound to `MINIO_PUBLIC_ENDPOINT` with explicit `Region` and `BucketLookupPath` |
| `internal/bus/` | NATS JetStream publisher auto-provisioning all 4 streams (`EDGE_INSPECTIONS`, `EDGE_ESCALATIONS`, `EDGE_TELEMETRY`, `MLOPS_ALERTS`) with `Nats-Msg-Id` deduplication and tenant-filtered `WatchOrgUpdates` subscriptions |
| `internal/repo/` | `pgxpool` PostgreSQL + `pgvector` repository enforcing strict JWT `org_id` isolation, `ON CONFLICT (client_idempotency_key) DO NOTHING`, transactional canary/GA/rollback updates, `percentile_cont(0.50/0.95)` fleet rollups, and HNSW cosine similarity (`<=>`) |
| `internal/server/` | ConnectRPC service implementations (`SyncService`, `ModelRegistryService`, `TelemetryService`, `ControlPlaneService`), `/healthz`, `/metrics`, CORS, and structured JSON request logging |

## Implemented ConnectRPC & HTTP Endpoints

- **Public HTTP:**
  - `GET /healthz` — Probes PostgreSQL, NATS JetStream, and Silo S3 bucket readiness (`200 OK` or `503 Service Unavailable`)
  - `GET /metrics` — Prometheus text counters (`edgemesh_gateway_requests_total`, `edgemesh_inspections_ingested_total`, `edgemesh_escalations_published_total`, `edgemesh_telemetry_samples_total`)
- **Public Auth RPCs:**
  - `edgemesh.v1.ControlPlaneService/SignIn`
  - `edgemesh.v1.ControlPlaneService/SignUp`
- **Authenticated RPCs (`Authorization: Bearer <jwt>`):**
  - `edgemesh.v1.SyncService/{RequestPresignedUploads, SyncInspectionBatch, WatchOrgUpdates}`
  - `edgemesh.v1.ModelRegistryService/{CheckModelUpdate, ListModelVersions, PublishModelVersion*, UpdateRolloutPolicy*}`
  - `edgemesh.v1.TelemetryService/{IngestTelemetryBatch, GetFleetBenchmarks}`
  - `edgemesh.v1.ControlPlaneService/{ListInspections, SubmitHumanLabel*, FindSimilarFailures, ListDriftAlerts, GetDashboardSummary}`

*\*Requires `ML_ENGINEER` or `ORG_ADMIN` JWT role (`INSPECTOR` receives `permission_denied`).*

## Running & Testing

### 1. Generate Protobuf Stubs (`gen/`)

With local `buf`:
```cmd
cd proto
buf lint
buf generate
cd ..
```

Or via Docker (no local `buf` install required):
```cmd
docker run --rm -v "%CD%:/work" -w /work/proto bufbuild/buf:latest lint
docker run --rm -v "%CD%:/work" -w /work/proto bufbuild/buf:latest generate
```

### 2. Run via Docker Compose (`--profile app` — No Local Go Required)

```cmd
docker compose -f infra/docker-compose.yml --profile app up -d --build gateway-go
```
The multi-stage [`Dockerfile`](Dockerfile) automatically runs `go mod tidy`, executes all Go unit tests (`go test -v ./...`), and builds a static Alpine non-root runtime listening on `:8080`.

### 3. Run Natively with Local Go 1.24+

```cmd
cd services/gateway-go
go mod tidy
go test -v -race ./...
go run ./cmd/gateway
```

## Quick Smoke Test (`curl`)

```cmd
curl -s http://localhost:8080/healthz
curl -s -X POST http://localhost:8080/edgemesh.v1.ControlPlaneService/SignIn ^
  -H "Content-Type: application/json" ^
  -H "Connect-Protocol-Version: 1" ^
  -d "{\"email\":\"admin@edgemesh.local\",\"password\":\"edgemesh-dev-admin\"}"
```

> **Mobile `protojson` `int64` Compatibility:** Standard ConnectRPC `protojson` encodes Protobuf `int64` fields (such as `ModelManifest.file_size_bytes`) as JSON strings (e.g. `"4563519"`) and omits proto3 zero-value fields (`false`, `0`). The KMP mobile client handles both via `ProtoInt64Serializer` and proto3-safe defaults in `mobile/shared/src/commonMain/kotlin/com/edgemesh/app/data/remote/EdgeMeshWireDtos.kt`.

See [../../docs/CONTRACT.md](../../docs/CONTRACT.md) and [../../docs/ARCHITECTURE.md](../../docs/ARCHITECTURE.md).
