# EdgeMesh Core Gateway (`services/gateway-go`)

High-concurrency **Go + ConnectRPC (`connect-go`)** edge ingestion, authentication, presigned object-upload, and deterministic canary OTA control plane.

## Planned Scope (Milestone 9)

- **Generated RPC stubs (`gen/`):** Generated directly from `proto/edgemesh/v1/*.proto` via `buf generate`.
- **Services Implemented:**
  - `edgemesh.v1.SyncService` (`RequestPresignedUploads`, `SyncInspectionBatch`, `WatchOrgUpdates`)
  - `edgemesh.v1.ModelRegistryService` (`CheckModelUpdate`, `ListModelVersions`, `PublishModelVersion`, `UpdateRolloutPolicy`)
  - `edgemesh.v1.TelemetryService` (`IngestTelemetryBatch`, `GetFleetBenchmarks`)
  - `edgemesh.v1.ControlPlaneService` (`SignIn`, `SignUp`, `ListInspections`, `SubmitHumanLabel`, `FindSimilarFailures`, `ListDriftAlerts`, `GetDashboardSummary`)
- **Engineering Invariants:**
  - Strict JWT/RBAC interceptor deriving `org_id` exclusively from verified token claims.
  - Idempotent PostgreSQL ingestion (`ON CONFLICT (client_idempotency_key) DO NOTHING`) + NATS JetStream `Nats-Msg-Id` deduplication.
  - Direct-to-MinIO / Supabase Storage 5-minute org-scoped presigned PUT URLs (no image bytes buffered in Go RAM).
  - Deterministic MurmurHash3 canary cohorting (`0..99`) for OTA model rollouts.
  - Note on `protojson`: `int64` fields (e.g. `ModelManifest.file_size_bytes`) follow standard Proto3 JSON encoding; verify mobile `EdgeMeshWireDtos` JSON leniency / codec compatibility during Milestone 9 integration testing.

See [../../docs/CONTRACT.md](../../docs/CONTRACT.md) and [../../docs/ARCHITECTURE.md](../../docs/ARCHITECTURE.md).
