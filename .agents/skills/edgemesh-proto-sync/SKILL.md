---
name: edgemesh-proto-sync
description: >-
  Safely modifies EdgeMesh Protobuf v1 contracts, validates backward
  compatibility with buf lint and buf breaking, regenerates Go and TypeScript
  stubs, and audits 1:1 ConnectRPC JSON parity with the KMP mobile client. Use
  whenever adding or changing RPCs, fields, or services under proto/edgemesh/v1/.
---

# EdgeMesh Protobuf Contract Sync

Keep `proto/edgemesh/v1/*.proto` as the single source of truth across Go, TypeScript (`connect-web`), Python workers, and Kotlin (`/mobile`).

## Steps

1. **Read Mobile Wire DTOs Before Editing:**
   Always read:
   - `mobile/shared/src/commonMain/kotlin/com/edgemesh/app/data/remote/EdgeMeshWireDtos.kt`
   - `mobile/shared/src/commonMain/kotlin/com/edgemesh/app/data/remote/EdgeMeshApiClient.kt`
   - `docs/CONTRACT.md`

2. **Apply Backward-Compatible `.proto` Changes:**
   - Never delete or reuse existing field numbers; add new fields with fresh tags only.
   - Use `lower_snake_case` field names so ConnectRPC `protojson` serializes 1:1 to mobile's `camelCase` DTO properties.
   - Keep `option go_package = "github.com/DevanshGupta099/EdgeMesh/services/gateway-go/gen/edgemesh/v1;edgemeshv1";` identical across all files in `proto/edgemesh/v1/`.
   - Give every RPC `Foo` unique `FooRequest` and `FooResponse` messages (`STANDARD` lint rule).
   - Flag any new `int64` response fields consumed by mobile (remember `protojson` encodes `int64` as JSON strings).

3. **Run Buf Lint, Breaking Check, and Code Generation:**
   From the repository root:
   ```bash
   cd proto
   buf lint
   buf breaking --against ../.git#branch=main,subdir=proto
   buf generate
   ```

4. **Synchronize Downstream Docs & Tests:**
   - Update `docs/CONTRACT.md` for any new RPC, field, or event subject.
   - If mobile wire behavior changed (and `/mobile` is in scope for the milestone), update `EdgeMeshWireDtos.kt` + `RemoteSyncTransportTest.kt` / `OutboxSyncEngineTest.kt`.
   - Verify generated Go (`services/gateway-go/gen/`) and TypeScript (`web/src/gen/`) build cleanly once those services exist.

## Validation

- `buf lint` returns exit code `0` with zero warnings.
- `buf breaking` returns exit code `0` against `main`.
- Every mobile RPC path in `EdgeMeshApiClient.kt` matches `/edgemesh.v1.<Service>/<Method>` and every JSON key matches `EdgeMeshWireDtos.kt`.
