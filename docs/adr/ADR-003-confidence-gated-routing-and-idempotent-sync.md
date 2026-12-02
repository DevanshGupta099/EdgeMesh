# ADR-003: Confidence-Gated Hybrid Routing & End-to-End Idempotent Offline Sync

- **Status:** Accepted
- **Date:** 2026-12-02
- **Scope:** `/mobile` (`HybridConfidenceRouter`, `OutboxSyncEngine`, `RoomInspectionRepository`), `/services/gateway-go`, `/services/ai-worker-py`

## Context

Two core systems problems dominate field visual inspection:
1. **Unit Economics & Bandwidth:** Sending every camera frame (2–4 MB JPEG) to a cloud vision/VLM API burns API spend and saturates warehouse cellular links.
2. **Intermittent Connectivity:** When connectivity drops mid-HTTP request after the server commits a batch, naive retries create duplicate inspection rows and trigger double cloud LLM billing.

## Decision

1. **Three-Band Confidence-Gated Router (`HybridConfidenceRouter`):**
   - `topConfidence ≥ 0.75` → `LOCAL_RESOLVED` (zero crop upload, zero cloud LLM call; lightweight metadata still queues in `sync_outbox` for fleet analytics and drift monitoring).
   - `0.35 ≤ topConfidence < 0.75` (or explicit `forceEscalate`) → `CLOUD_ESCALATED` (crops padded union ROI resized to `≤ 640px` WebP at ~15–35 KB, reducing media bandwidth by `>85%`, and queues for async VLM verification).
   - `topConfidence < 0.35` → `DISCARDED` locally (never synced).
2. **Three-Layer End-to-End Idempotency:**
   - **Mobile:** Client generates an RFC 9562 **UUIDv7** `client_idempotency_key` (used as both primary key and unique dedup key) inside a Room `@Transaction` writing `inspections` + `sync_outbox` atomically.
   - **Database:** PostgreSQL enforces `UNIQUE (client_idempotency_key)` with `INSERT ... ON CONFLICT (client_idempotency_key) DO NOTHING`.
   - **Event Bus:** Go Gateway publishes escalation jobs with `Nats-Msg-Id: esc:<client_idempotency_key>` so JetStream suppresses duplicate LLM triggers across retries.
3. **Protected 200 MB Local Crop LRU Cap:** `OutboxSyncEngine` passes every `cropLocalPath` still referenced in `sync_outbox` as `protectedPaths` to `LocalFileStorage.enforceLruCapBytes` so offline-queued crops are never evicted before upload.

## Consequences & Tradeoffs

- **Positive:** Cuts cloud VLM API spend by ~70–85% on routine scans; cuts image egress by >85% via WebP ROI cropping; guarantees zero lost or duplicated records across Airplane Mode, app kills, and mid-sync network drops.
- **Tradeoff:** Thresholds (`0.35` / `0.75`) are domain-sensitive and should eventually be configurable per `DomainPack` via server policy rather than fixed defaults.
