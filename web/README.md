# EdgeMesh Web Ecosystem (`web/`)

**Next.js (App Router) + TypeScript + Tailwind CSS** public product landing page and multi-tenant MLOps Control Plane communicating directly with `services/gateway-go` via **`connect-web`** (generated into `web/src/gen/`).

## Planned Scope (Phase 3)

- **Public Landing Page:** Interactive Edge vs. Cloud Cost & Latency Calculator, system architecture overview, physical device FP32/FP16/INT8 benchmarks, Android APK download, and read-only Sandbox.
- **Unified Auth:** Shared Sign In / Sign Up portal backed by `ControlPlaneService` JWT + RBAC (`INSPECTOR`, `ML_ENGINEER`, `ORG_ADMIN`).
- **3 Core Control Plane Workspaces:**
  1. **Live Inspection Hub:** Real-time synced feed (`WatchOrgUpdates` + `ListInspections`) with bounding-box overlays, cloud VLM diagnostics, edge-resolved savings KPIs, and PDF audit export.
  2. **Active Learning Queue:** Bounding-box verification/relabeling (`SubmitHumanLabel`) + `pgvector` similar-failure clustering (`FindSimilarFailures`) + YOLO/COCO export.
  3. **Drift & Canary OTA Registry:** Rolling confidence-drift alerts (`ListDriftAlerts`), fleet benchmark charts (`GetFleetBenchmarks`), and percentage-based Canary OTA rollouts & instant rollback (`PublishModelVersion`, `UpdateRolloutPolicy`).

See [../../docs/ROADMAP.md](../../docs/ROADMAP.md) and [../../docs/CONTRACT.md](../../docs/CONTRACT.md).
