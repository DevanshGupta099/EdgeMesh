# EdgeMesh — Fresh-Machine Setup & Multi-PC Onboarding Guide

Use this manual whenever you clone `https://github.com/DevanshGupta099/EdgeMesh` onto a **new workstation** (e.g., your main PC) so every gitignored file, local Docker service, Protobuf generator, and Android/KMP toolchain comes up identically.

> **Antigravity Tip:** Once cloned, Antigravity automatically discovers [AGENTS.md](../AGENTS.md), `.agents/rules/*.md`, and all `.agents/skills/*/SKILL.md` slash commands (`/edgemesh-bootstrap`, `/edgemesh-proto-sync`, `/edgemesh-infra-verify`, `/edgemesh-mobile-verify`, `/edgemesh-milestone-ship`) with zero manual setup. You can invoke `/edgemesh-bootstrap` directly inside Antigravity on your main PC to walk through this setup interactively.

---

## 1. What Is Gitignored vs. Tracked in Git

Because build artifacts, secrets, virtualenvs, and local databases are intentionally excluded by [`.gitignore`](../.gitignore) and [`mobile/.gitignore`](../mobile/.gitignore), here is the exact map of what comes from Git and what you recreate locally:

### Already Tracked in Git (Ready Immediately After `git clone`)
- **Agent Governance:** `AGENTS.md`, `.agents/rules/*.md`, `.agents/skills/*/SKILL.md`
- **Documentation & ADRs:** `README.md`, `docs/*.md`, `docs/adr/*.md`
- **Protobuf Contracts:** `proto/buf.yaml`, `proto/buf.gen.yaml`, `proto/edgemesh/v1/*.proto`
- **Local Infrastructure:** `infra/docker-compose.yml`, `infra/sql/001_init_schema.sql`, `infra/sql/002_seed_dev.sql`, `infra/observability/*`, `.env.example`
- **Mobile Bundled ML Assets & Schemas:** `mobile/shared/src/androidMain/assets/models/edgemesh_detector_int8.tflite` (4.56 MB), `labels.txt`, and Room KMP schema JSONs under `mobile/shared/schemas/`
- **CI Workflows:** `.github/workflows/mobile-ci.yml`, `.github/workflows/backend-ci.yml`
- **Go Core Gateway:** `services/gateway-go/` (Go 1.24 + ConnectRPC + `Dockerfile` + generated stubs in `services/gateway-go/gen/`)

### Gitignored (Must Be Recreated Locally on Each Machine)

| Ignored Path | Source / How It Is Recreated | Needed For |
| :--- | :--- | :--- |
| `.env` | Copy `.env.example` → `.env` and fill local secrets | Docker Compose, Go Gateway, Python Workers, Web |
| `mobile/local.properties` | Auto-created when opening `mobile/` in Android Studio (or write `sdk.dir=<Android SDK path>`) | Android Gradle builds & APK assembly |
| `mobile/.gradle/`, `mobile/**/build/` | Auto-populated on first Gradle sync / `gradlew` run | `/mobile` |
| Docker volumes (`edgemesh_pgdata`, `edgemesh_natsdata`, `edgemesh_miniodata`, `edgemesh_promdata`, `edgemesh_grafanadata`) | Auto-created and seeded from `infra/sql/*.sql` + `minio-init` on first `docker compose up -d` | Local backend & storage |
| `services/gateway-go/bin/`, compiled Go binaries | Built via `go build` or Docker (`--profile app`) | Go Gateway |
| `services/ai-worker-py/.venv/` | Created via `python -m venv .venv` + `pip install` (Milestone 10+) | Python AI & Drift Workers |
| `web/node_modules/`, `web/.next/` | Created via `npm ci` + `npm run dev` / `build` (Phase 3+) | Next.js Web App |
| `mlops/mlruns/`, `mlops/datasets/`, `*.pt`, `*.onnx` | Generated during training/quantization; final `.tflite` weights live on Hugging Face Hub / MinIO | `/mlops` |

---

## 2. Required Toolchain & Installation

Install these free, open-source tools on your main workstation before starting Milestone 9+:

| Tool | Required Version | Purpose | Windows Install (`winget`) | macOS Install (`brew`) |
| :--- | :--- | :--- | :--- | :--- |
| **Git** | 2.40+ | Version control | `winget install Git.Git` | `brew install git` |
| **Docker Desktop** | 24+ (Compose v2) | Postgres `pgvector`, NATS JetStream, Silo S3, OTel/Grafana | `winget install Docker.DockerDesktop` | `brew install --cask docker` |
| **JDK 21 (Temurin)** | 21 (matches CI) | `/mobile` Gradle 9.5.1 + AGP 9.1.1 | `winget install EclipseAdoptium.Temurin.21.JDK` | `brew install --cask temurin@21` |
| **Android Studio** | Latest (with SDK API 37) | KMP / Android Emulator & APK builds | `winget install Google.AndroidStudio` | `brew install --cask android-studio` |
| **Go** | 1.24+ | `services/gateway-go` (Milestone 9+) | `winget install GoLang.Go` | `brew install go` |
| **Buf CLI** | v1.47+ (supports `buf.yaml` v2) | Protobuf lint, breaking checks, codegen | `winget install bufbuild.buf` *(or `npm i -g @bufbuild/buf`)* | `brew install bufbuild/buf/buf` |
| **Python** | 3.12+ (3.14 OK) | `services/ai-worker-py` & `/mlops` | `winget install Python.Python.3.12` | `brew install python@3.12` |
| **Node.js & npm** | Node 22+ / npm 10+ | `web/` Next.js Control Plane | `winget install OpenJS.NodeJS.LTS` | `brew install node` |
| **Ollama** *(optional)* | Latest | ₹0 local vision LLM fallback (`llava:7b`) | `winget install Ollama.Ollama` | `brew install --cask ollama` |
| **k6** *(Phase 4)* | Latest | Go Gateway `≤120ms` p95 load testing | `winget install k6.k6` | `brew install k6` |

### Preflight Verification Command

- **Windows Command Prompt (`cmd`):**
  ```cmd
  for %c in (git docker java go buf python node npm) do @echo === %c === & (%c --version 2>nul || echo NOT INSTALLED)
  ```
- **macOS / Linux / Git Bash:**
  ```bash
  for c in git docker java go buf python3 node npm; do echo "=== $c ==="; $c --version 2>/dev/null || echo "NOT INSTALLED"; done
  ```

---

## 3. Step-by-Step Setup on Your Main PC

### Step 1: Clone the Repository
```cmd
git clone https://github.com/DevanshGupta099/EdgeMesh.git
cd EdgeMesh
```
Verify you are on `main`:
```cmd
git status
```

### Step 2: Create Local `.env` From `.env.example`
- **Windows (`cmd`):**
  ```cmd
  copy .env.example .env
  ```
- **macOS / Linux / Git Bash:**
  ```bash
  cp .env.example .env
  ```
Open `.env` and review these key settings:
- `JWT_SECRET`: Replace the placeholder with any random 32+ character string for local JWT signing.
- `GEMINI_API_KEY`: Optional — paste a free key from Google AI Studio, or leave blank to use local Ollama (`OLLAMA_BASE_URL=http://localhost:11434`).
- `MINIO_PUBLIC_ENDPOINT`: Keep `http://10.0.2.2:9000` when testing on the **Android Emulator**; change to `http://127.0.0.1:9000` when using a **physical Android phone via `adb reverse`**.
- `MINIO_REGION`: Defaults to `us-east-1` so `gateway-go` can compute AWS SigV4 presigned URLs offline without reaching `MINIO_PUBLIC_ENDPOINT`.
- `CORS_ALLOWED_ORIGINS`: Comma-separated web origins permitted for browser `connect-web` calls (defaults to `http://localhost:3000,http://127.0.0.1:3000`).
- **Never commit `.env`.** Confirm `git status` does not list `.env`.

### Step 3: Start & Verify Local Docker Infrastructure
Ensure Docker Desktop is running, then launch the core stack (`postgres`, `nats`, `minio`/`pgsty/silo`, `minio-init`):

```cmd
docker compose -f infra/docker-compose.yml up -d
docker compose -f infra/docker-compose.yml ps
```

*(Optional: include OpenTelemetry Collector + Prometheus `:9090` + Grafana `:3001` via `docker compose -f infra/docker-compose.yml --profile obs up -d`.)*

Run all three verification probes:

1. **PostgreSQL 17 + `pgvector` + 9 Tables + Seeded `logistics-v1.0.0-int8` SHA-256:**
   ```cmd
   docker exec -i edgemesh-postgres psql -U edgemesh -d edgemesh -c "SELECT extname, extversion FROM pg_extension WHERE extname IN ('vector','pgcrypto');"
   docker exec -i edgemesh-postgres psql -U edgemesh -d edgemesh -c "\dt"
   docker exec -i edgemesh-postgres psql -U edgemesh -d edgemesh -c "SELECT id, domain_pack, semver, file_size_bytes, sha256_hash, status FROM model_versions;"
   ```
   **Expected:**
   - Extensions `vector` and `pgcrypto` active.
   - All 9 tables present: `cloud_escalations`, `device_telemetry`, `devices`, `drift_alerts`, `failure_embeddings`, `inspections`, `model_versions`, `organizations`, `users`.
   - `logistics-v1.0.0-int8` row has `file_size_bytes = 4563519`, `status = ACTIVE`, and `sha256_hash = 2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b`.

2. **NATS JetStream (`:4222` client, `:8222` HTTP monitor):**
   ```cmd
   curl -s http://localhost:8222/jsz
   ```
   **Expected:** JSON response containing `"config"` / `"memory"` / `"storage"` showing JetStream enabled.

3. **Silo / MinIO-Compatible S3 (`:9000` API, `:9001` Web Console):**
   ```cmd
   curl -i http://localhost:9000/minio/health/live
   docker run --rm --network edgemesh_default --entrypoint /bin/sh pgsty/mc:latest -c "mc alias set local http://minio:9000 edgemesh edgemesh_minio_pass && mc ls local"
   ```
   **Expected:** `HTTP/1.1 200 OK` and both `edgemesh-crops/` (private) and `edgemesh-models/` (downloadable) listed.

### Step 4: Validate & Generate Protobuf Contracts
With local `buf` installed:
```cmd
cd proto
buf lint
buf generate
cd ..
```
Or **without installing `buf` locally** (using Docker from the repo root):
```cmd
docker run --rm -v "%CD%:/work" -w /work/proto bufbuild/buf:latest lint
docker run --rm -v "%CD%:/work" -w /work/proto bufbuild/buf:latest generate
```
This validates `proto/edgemesh/v1/*.proto` against `STANDARD` lint rules and generates Go (`services/gateway-go/gen/`) and TypeScript (`web/src/gen/`) stubs using remote BSR plugins (no local `protoc` install required).

### Step 5: Set Up & Verify `/mobile` (Android Studio / Gradle)
1. Open the **`mobile/`** subfolder (not the repo root) in **Android Studio**.
2. Confirm **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** is set to **JDK 21**.
3. Ensure Android SDK **API 37** (`compileSdk = 37`, `targetSdk = 37`) is installed in SDK Manager. Android Studio will automatically generate the gitignored `mobile/local.properties` (`sdk.dir=...`).
4. Run unit tests, export Room schema (`3.json`), and assemble the Debug APK:
   - **Windows (`cmd`):**
     ```cmd
     cd mobile
     gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug --no-daemon
     cd ..
     ```
   - **macOS / Linux:**
     ```bash
     cd mobile
     ./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug --no-daemon
     cd ..
     ```
5. **Connecting Mobile to Local Backend (Milestone 9+):**
   - **Android Emulator:** Default Gateway URL `http://10.0.2.2:8080` works directly.
   - **Physical Android Phone (USB Debugging):** Run:
     ```cmd
     adb reverse tcp:8080 tcp:8080
     adb reverse tcp:9000 tcp:9000
     ```
     Then set the Gateway URL inside the app to `http://127.0.0.1:8080`.

### Step 6: Run Go Core Gateway & Upcoming Phase 2/3 Services
- **Go Core Gateway (`services/gateway-go`, Milestone 9 — Ready Now):**
  - **Option A — Run in Docker (no local Go install required):**
    ```cmd
    docker compose -f infra/docker-compose.yml --profile app up -d --build gateway-go
    curl -s http://localhost:8080/healthz
    ```
  - **Option B — Run natively with Go 1.24+:**
    ```cmd
    cd services\gateway-go
    go mod tidy
    go test -v -race ./...
    go run ./cmd/gateway
    ```
- **Python AI & Drift Workers (`services/ai-worker-py`, Milestone 10+):**
  ```cmd
  cd services\ai-worker-py
  python -m venv .venv
  .venv\Scripts\activate
  pip install -r requirements.txt
  ```
- **Next.js Control Plane (`web`):** `cd web && npm ci && npm run dev` (runs on `http://localhost:3000`; Grafana uses `http://localhost:3001` so ports never conflict).

---

## 4. Local Service Port Map

| Service | Host Port(s) | Profile | Purpose |
| :--- | :--- | :--- | :--- |
| PostgreSQL 17 + `pgvector` | `5432` | Core | Multi-tenant DB + `vector(384)` HNSW |
| NATS JetStream | `4222` (client), `8222` (HTTP monitor) | Core | Durable event streams & dedup |
| Silo (MinIO-compatible S3) | `9000` (S3 API), `9001` (Web Console) | Core | Presigned ROI crops & local OTA models |
| Go Core Gateway | `8080` | `app` (or local `go run`) | ConnectRPC API (`10.0.2.2:8080` on emulator) |
| Next.js Web Control Plane | `3000` | Local app (P3+) | Landing page & MLOps dashboard |
| OpenTelemetry Collector | `4317` (gRPC), `4318` (HTTP), `8889` (Prom) | `obs` | Distributed traces & metrics |
| Prometheus | `9090` | `obs` | Metrics scraping & queries |
| Grafana | `3001` | `obs` | Fleet latency & drift dashboards |

---

## 5. Known Gotchas & Troubleshooting

1. **Why `pgsty/silo` instead of `minio/minio`?**  
   MinIO removed `minio/minio` and `minio/mc` from Docker Hub (`pull access denied`). `pgsty/silo:latest` and `pgsty/mc:latest` are drop-in open-source community builds preserving identical S3 endpoints, `MINIO_ROOT_*` variables, and `/minio/health/live`.
2. **Re-running `infra/sql/*.sql` after schema changes:**  
   PostgreSQL only executes `/docker-entrypoint-initdb.d/` when the `edgemesh_pgdata` volume is empty. To wipe and re-seed cleanly:
   ```cmd
   docker compose -f infra/docker-compose.yml down -v
   docker compose -f infra/docker-compose.yml up -d
   ```
3. **Port `5432` already allocated (`Bind for 0.0.0.0:5432 failed`):**  
   If a local PostgreSQL service already listens on `5432`, set `POSTGRES_PORT=5433` and update `DATABASE_URL=postgres://edgemesh:edgemesh_dev_pass@localhost:5433/edgemesh?sslmode=disable` in your local `.env`, then re-run `docker compose -f infra/docker-compose.yml up -d`.
4. **Restricted Windows environments blocking PowerShell:**  
   If PowerShell is blocked by Group Policy (`Access is denied`), run all `git`, `docker`, `buf`, and `gradlew.bat` commands in **Command Prompt (`cmd`)** or **Git Bash**.
5. **Always run `git` and `docker compose` from the repo root:**  
   Avoid chained `cd proto && ... && cd ..` commands that leave your shell inside a subfolder when a tool fails.
