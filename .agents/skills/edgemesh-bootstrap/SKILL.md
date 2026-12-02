---
name: edgemesh-bootstrap
description: >-
  Guides fresh-machine setup and end-to-end local bring-up of the EdgeMesh
  monorepo after cloning from GitHub. Use when setting up EdgeMesh on a new PC,
  verifying required CLIs, creating gitignored files (.env, local.properties,
  venvs, node_modules), booting the local Docker stack, or troubleshooting
  first-time setup.
---

# EdgeMesh Fresh-Machine Bootstrap

Follow [docs/SETUP.md](../../../docs/SETUP.md) as the complete reference manual. Execute these steps in order from the repository root.

## Steps

1. **Check Local Toolchain:**
   Verify installed versions of `git`, `docker`, `go`, `buf`, `python`, `node`, `npm`, and `java` (JDK 21 for `/mobile`):
   - Windows `cmd`:
     ```cmd
     for %c in (git docker go buf python node npm java) do @echo === %c === & (%c --version 2>nul || echo NOT INSTALLED)
     ```
   - macOS / Linux / Git Bash:
     ```bash
     for c in git docker go buf python3 node npm java; do echo "=== $c ==="; $c --version 2>/dev/null || echo "NOT INSTALLED"; done
     ```
   Report any missing tools with install instructions from `docs/SETUP.md` (Section 2).

2. **Create Local `.env` (Gitignored):**
   If `.env` does not exist at repo root, copy `.env.example` to `.env` (never overwrite an existing `.env` with user secrets). Prompt the user to set `JWT_SECRET` (32+ chars) and optionally `GEMINI_API_KEY` (or leave empty to use local Ollama fallback).

3. **Boot & Verify Local Docker Infrastructure:**
   Run:
   ```bash
   docker compose -f infra/docker-compose.yml up -d
   docker compose -f infra/docker-compose.yml ps
   ```
   Confirm `edgemesh-postgres` (`pgvector/pgvector:pg17`), `edgemesh-nats` (`nats:2.10-alpine`), and `edgemesh-minio` (`pgsty/silo:latest`) are `healthy`, and `edgemesh-minio-init` (`pgsty/mc:latest`) exited `0`.

4. **Validate Schema, Seed, JetStream & S3 Buckets:**
   - Postgres extensions + 9 tables + seeded `logistics-v1.0.0-int8` SHA-256 (`2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b`):
     ```bash
     docker exec -i edgemesh-postgres psql -U edgemesh -d edgemesh -c "SELECT extname, extversion FROM pg_extension WHERE extname IN ('vector','pgcrypto');"
     docker exec -i edgemesh-postgres psql -U edgemesh -d edgemesh -c "\dt"
     docker exec -i edgemesh-postgres psql -U edgemesh -d edgemesh -c "SELECT id, domain_pack, semver, file_size_bytes, sha256_hash, status FROM model_versions;"
     ```
   - NATS JetStream: `curl -s http://localhost:8222/jsz` (verify `"config"` / JetStream active).
   - S3/Silo live health + buckets:
     ```bash
     curl -i http://localhost:9000/minio/health/live
     docker run --rm --network edgemesh_default --entrypoint /bin/sh pgsty/mc:latest -c "mc alias set local http://minio:9000 edgemesh edgemesh_minio_pass && mc ls local"
     ```

5. **Lint & Generate Protobuf Stubs (when `buf` is installed):**
   ```bash
   cd proto && buf lint && buf generate
   ```

6. **Bootstrap Mobile & Phase 2/3 Services (as present):**
   - `/mobile`: Ensure `mobile/local.properties` points to the local Android SDK (`sdk.dir=...`) and run `:shared:testAndroidHostTest :androidApp:assembleDebug --no-daemon`.
   - `/services/gateway-go`: Once `go.mod` exists, run `go mod download && go test ./...`.
   - `/services/ai-worker-py`: Once `requirements.txt`/`pyproject.toml` exists, create `.venv` and install deps.
   - `/web`: Once `package.json` exists, run `npm ci`.

## Validation

Bootstrap is complete when:
- All 3 core containers (`edgemesh-postgres`, `edgemesh-nats`, `edgemesh-minio`) report `healthy`.
- PostgreSQL lists all 9 tables, `vector` + `pgcrypto` extensions, and the exact seeded `logistics-v1.0.0-int8` SHA-256.
- S3 lists both `edgemesh-crops/` and `edgemesh-models/`.
- `.env` exists locally and `git status` confirms `.env` is ignored.
