# EdgeMesh Async AI & MLOps Workers (`services/ai-worker-py`)

Python + FastAPI asynchronous worker suite consuming durable NATS JetStream streams without blocking mobile ingestion acknowledgements.

## Planned Scope (Milestone 10)

1. **Escalation Worker (`edge.escalation.requested`):**
   - Pull consumer with bounded concurrency, exponential backoff retries, and Dead-Letter Queue (DLQ).
   - Fetches ~7–25 KB WebP ROI crops from MinIO / Supabase Storage.
   - Invokes **Google Gemini Multimodal API (Free Tier)** with **local Ollama vision fallback**, validating strict structured JSON via Pydantic and writing `verified_label`, `severity_score`, and `root_cause_summary` into `cloud_escalations`.
2. **Failure Embedding Worker:**
   - Computes 384-dim embeddings and upserts into `failure_embeddings` (`pgvector` HNSW cosine index) so Active Learning reviewers can bulk-triage visually/semantically recurring edge failures.
3. **Rolling Confidence Drift Detector (`edge.inspection.synced`):**
   - Computes Population Stability Index (PSI) and rolling median confidence per `(org_id, domain_pack, model_version)` using server receipt timestamps (flagging client clock skew), inserting into `drift_alerts` and publishing `mlops.drift.alert`.

See [../../docs/ARCHITECTURE.md](../../docs/ARCHITECTURE.md) and [../../docs/CONTRACT.md](../../docs/CONTRACT.md).
