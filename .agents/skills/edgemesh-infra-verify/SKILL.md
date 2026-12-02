---
name: edgemesh-infra-verify
description: >-
  Starts, inspects, troubleshoots, or cleanly resets the local EdgeMesh Docker
  Compose stack (PostgreSQL + pgvector, NATS JetStream, Pigsty Silo S3/MinIO,
  and optional OpenTelemetry/Prometheus/Grafana observability profile). Use
  whenever bringing up local services, debugging container failures, or
  re-running SQL init scripts.
---

# EdgeMesh Local Infrastructure Verification

Authoritative compose file: [infra/docker-compose.yml](../../../infra/docker-compose.yml).

## Steps

1. **Start Core Services (or Full Stack with Observability):**
   - Core stack (`postgres`, `nats`, `minio` via `pgsty/silo`, `minio-init` via `pgsty/mc`):
     ```bash
     docker compose -f infra/docker-compose.yml up -d
     ```
   - Core + Observability (`otel-collector`, `prometheus` on `:9090`, `grafana` on `:3001`):
     ```bash
     docker compose -f infra/docker-compose.yml --profile obs up -d
     ```

2. **Verify Container Health:**
   ```bash
   docker compose -f infra/docker-compose.yml ps
   ```
   All long-running services must show `healthy`; `edgemesh-minio-init` must exit `0` (`Exited (0)`).

3. **Run Service-Level Probes:**
   - **PostgreSQL (`:5432`):**
     ```bash
     docker exec -i edgemesh-postgres psql -U edgemesh -d edgemesh -c "SELECT extname, extversion FROM pg_extension WHERE extname IN ('vector','pgcrypto');"
     docker exec -i edgemesh-postgres psql -U edgemesh -d edgemesh -c "\dt"
     docker exec -i edgemesh-postgres psql -U edgemesh -d edgemesh -c "SELECT id, domain_pack, semver, file_size_bytes, sha256_hash, status FROM model_versions;"
     ```
   - **NATS JetStream (`:4222` client, `:8222` monitor):**
     ```bash
     curl -s http://localhost:8222/jsz
     ```
   - **Silo / MinIO S3 (`:9000` API, `:9001` console):**
     ```bash
     curl -i http://localhost:9000/minio/health/live
     docker run --rm --network edgemesh_default --entrypoint /bin/sh pgsty/mc:latest -c "mc alias set local http://minio:9000 edgemesh edgemesh_minio_pass && mc ls local"
     ```
   - **Observability (if `--profile obs` active):**
     Check Prometheus `http://localhost:9090/-/healthy` and Grafana `http://localhost:3001/api/health`.

4. **Clean Reset (When Editing `infra/sql/*.sql`):**
   PostgreSQL only runs `/docker-entrypoint-initdb.d/*.sql` on an empty data volume. To re-apply init scripts cleanly:
   ```bash
   docker compose -f infra/docker-compose.yml down -v
   docker compose -f infra/docker-compose.yml up -d
   ```

## Troubleshooting Notes

- Never replace `pgsty/silo:latest` or `pgsty/mc:latest` with `minio/minio` or `minio/mc` (deleted from Docker Hub).
- If `edgemesh-minio-init` fails, inspect `docker logs edgemesh-minio-init` and `docker logs edgemesh-minio`.
- If port `5432`, `4222`, or `9000` is occupied on the host, override `POSTGRES_PORT`, `NATS_CLIENT_PORT`, or `MINIO_API_PORT` in local `.env`.
