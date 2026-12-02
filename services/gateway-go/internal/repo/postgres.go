package repo

import (
	"context"
	"errors"
	"fmt"
	"strconv"
	"strings"
	"time"

	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/auth"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgconn"
	"github.com/jackc/pgx/v5/pgxpool"
)

var (
	ErrNotFound = errors.New("record not found")
	ErrConflict = errors.New("record already exists")
)

type UserRow struct {
	ID           string
	OrgID        string
	Email        string
	PasswordHash string
	Role         string
	CreatedAt    time.Time
}

type ModelVersionRow struct {
	ID                  string
	OrgID               string
	DomainPack          string
	Semver              string
	QuantizationType    string
	FileSizeBytes       int64
	Sha256Hash          string
	DownloadURL         string
	CanaryCohortPercent int32
	Status              string
	BenchmarkMapScore   *float32
	CreatedAt           time.Time
}

type EscalationRow struct {
	InspectionID       string
	OrgID              string
	Provider           string
	VerifiedLabel      string
	SeverityScore      float32
	RootCauseSummary   string
	LlmLatencyMs       int32
	HumanReviewStatus  string
	CorrectedBoxesJSON []byte
	ReviewedBy         *string
	UpdatedAt          time.Time
}

type InspectionRow struct {
	ID                   string
	ClientIdempotencyKey string
	OrgID                string
	DeviceID             string
	ModelVersion         string
	DomainPack           string
	RoutingDecision      string
	TopConfidence        float32
	DetectionsJSON       []byte
	CropObjectKey        *string
	CapturedAtClient     time.Time
	SyncedAtServer       time.Time
	DeviceSequenceNum    int64
	ClockSkewFlagged     bool
	Escalation           *EscalationRow
}

type SimilarFailureRow struct {
	Inspection       InspectionRow
	CosineSimilarity float32
}

type DriftAlertRow struct {
	ID                 string
	OrgID              string
	DomainPack         string
	ModelVersion       string
	PsiScore           float32
	BaselineConfidence float32
	RollingConfidence  float32
	SampleCount        int32
	Status             string
	CreatedAt          time.Time
}

type DelegateBenchmarkRow struct {
	ActiveDelegate    string
	ModelVersion      string
	P50LatencyMs      float32
	P95LatencyMs      float32
	AvgFps            float32
	AvgHeapMb         float32
	SampleCount       int64
	ActiveDeviceCount int32
}

type ThermalBreakdownRow struct {
	ThermalState string
	SampleCount  int64
}

type DashboardSummaryRow struct {
	TotalInspections    int64
	LocalResolvedCount  int64
	CloudEscalatedCount int64
	PendingHumanReviews int64
	ActiveDeviceCount   int32
	OpenDriftAlertCount int32
	P95EdgeLatencyMs    float32
}

type InsertInspectionInput struct {
	ID                   string
	ClientIdempotencyKey string
	OrgID                string
	DeviceID             string
	ModelVersion         string
	DomainPack           string
	RoutingDecision      string
	TopConfidence        float32
	DetectionsJSON       []byte
	CropObjectKey        *string
	CapturedAtClient     time.Time
	DeviceSequenceNum    int64
	ClockSkewFlagged     bool
}

type TelemetrySampleInput struct {
	ThermalState       string
	ActiveDelegate     string
	RollingFps         float32
	InferenceLatencyMs float32
	HeapUsedMb         float32
	CapturedAtClient   time.Time
}

type PublishModelInput struct {
	ID                  string
	OrgID               string
	DomainPack          string
	Semver              string
	QuantizationType    string
	FileSizeBytes       int64
	Sha256Hash          string
	DownloadURL         string
	CanaryCohortPercent int32
	Status              string
	BenchmarkMapScore   *float32
}

type ListInspectionsFilter struct {
	OrgID             string
	DomainPack        *string
	RoutingDecision   *string
	HumanReviewStatus *string
	PageSize          int32
	Offset            int
}

// Store defines all multi-tenant persistence operations (every tenant query scopes strictly by orgID).
type Store interface {
	Ping(ctx context.Context) error
	GetUserByEmail(ctx context.Context, email string) (*UserRow, error)
	CreateUserAndOrgIfNeeded(ctx context.Context, orgID, email, passwordHash, requestedRole string) (*UserRow, error)
	UpsertDevice(ctx context.Context, orgID, deviceID, platform, activeDelegate, installedModelVersion string) error
	InsertInspectionIdempotent(ctx context.Context, in InsertInspectionInput) (inserted bool, existingEscalation *EscalationRow, syncedAt time.Time, err error)
	GetActiveModelCandidate(ctx context.Context, orgID, domainPack string) (*ModelVersionRow, error)
	ListModelVersions(ctx context.Context, orgID string, domainPack *string) ([]ModelVersionRow, error)
	PublishModelVersion(ctx context.Context, in PublishModelInput) (*ModelVersionRow, error)
	UpdateRolloutPolicy(ctx context.Context, orgID, modelID string, canaryPercent int32, rollback bool) (*ModelVersionRow, error)
	InsertTelemetryBatch(ctx context.Context, orgID, deviceID string, samples []TelemetrySampleInput) (int32, error)
	GetFleetBenchmarks(ctx context.Context, orgID string, domainPack, modelVersion *string, windowHours int32) ([]DelegateBenchmarkRow, []ThermalBreakdownRow, int32, error)
	ListInspections(ctx context.Context, filter ListInspectionsFilter) ([]InspectionRow, string, int64, error)
	SubmitHumanLabel(ctx context.Context, orgID, inspectionID, reviewerUserID, verifiedLabel, reviewStatus string, correctedBoxesJSON []byte) (time.Time, error)
	FindSimilarFailures(ctx context.Context, orgID, inspectionID string, limit int32) ([]SimilarFailureRow, error)
	ListDriftAlerts(ctx context.Context, orgID string, domainPack, status *string) ([]DriftAlertRow, error)
	GetDashboardSummary(ctx context.Context, orgID string, windowHours int32) (*DashboardSummaryRow, error)
	Close()
}

// PostgresStore implements Store backed by pgxpool + PostgreSQL 17 + pgvector.
type PostgresStore struct {
	pool *pgxpool.Pool
}

// NewPostgresStore opens a pooled connection to PostgreSQL and pings it.
func NewPostgresStore(ctx context.Context, databaseURL string) (*PostgresStore, error) {
	cfg, err := pgxpool.ParseConfig(databaseURL)
	if err != nil {
		return nil, fmt.Errorf("parse database url: %w", err)
	}
	cfg.MaxConns = 15
	cfg.MinConns = 2
	cfg.MaxConnLifetime = 30 * time.Minute

	pool, err := pgxpool.NewWithConfig(ctx, cfg)
	if err != nil {
		return nil, fmt.Errorf("open pgxpool: %w", err)
	}
	if err := pool.Ping(ctx); err != nil {
		pool.Close()
		return nil, fmt.Errorf("ping postgres: %w", err)
	}
	return &PostgresStore{pool: pool}, nil
}

func (s *PostgresStore) Ping(ctx context.Context) error {
	return s.pool.Ping(ctx)
}

func (s *PostgresStore) Close() {
	if s.pool != nil {
		s.pool.Close()
	}
}

func (s *PostgresStore) GetUserByEmail(ctx context.Context, email string) (*UserRow, error) {
	var row UserRow
	err := s.pool.QueryRow(ctx, `
		SELECT id::text, org_id, email, password_hash, role, created_at
		FROM users
		WHERE LOWER(email) = LOWER($1)
		LIMIT 1
	`, strings.TrimSpace(email)).Scan(
		&row.ID, &row.OrgID, &row.Email, &row.PasswordHash, &row.Role, &row.CreatedAt,
	)
	if errors.Is(err, pgx.ErrNoRows) {
		return nil, ErrNotFound
	}
	if err != nil {
		return nil, err
	}
	return &row, nil
}

func (s *PostgresStore) CreateUserAndOrgIfNeeded(
	ctx context.Context,
	orgID string,
	email string,
	passwordHash string,
	requestedRole string,
) (*UserRow, error) {
	tx, err := s.pool.Begin(ctx)
	if err != nil {
		return nil, err
	}
	defer func() { _ = tx.Rollback(ctx) }()

	cleanOrg := strings.TrimSpace(orgID)
	cleanEmail := strings.ToLower(strings.TrimSpace(email))

	var orgExists bool
	if err := tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM organizations WHERE id = $1)`, cleanOrg).Scan(&orgExists); err != nil {
		return nil, err
	}

	assignedRole := auth.RoleInspector
	if !orgExists {
		slug := strings.TrimPrefix(strings.ToLower(cleanOrg), "org-")
		if slug == "" {
			slug = strings.ToLower(cleanOrg)
		}
		if _, err := tx.Exec(ctx, `
			INSERT INTO organizations (id, slug, name)
			VALUES ($1, $2, $3)
			ON CONFLICT (id) DO NOTHING
		`, cleanOrg, slug, cleanOrg); err != nil {
			return nil, fmt.Errorf("create organization: %w", err)
		}
		// Creator of a brand-new organization becomes its ORG_ADMIN.
		assignedRole = auth.RoleOrgAdmin
	} else if requestedRole == auth.RoleMLEngineer {
		// Prevent self-elevation to ORG_ADMIN on an already existing organization.
		assignedRole = auth.RoleMLEngineer
	}

	var row UserRow
	err = tx.QueryRow(ctx, `
		INSERT INTO users (org_id, email, password_hash, role)
		VALUES ($1, $2, $3, $4)
		ON CONFLICT (email) DO NOTHING
		RETURNING id::text, org_id, email, password_hash, role, created_at
	`, cleanOrg, cleanEmail, passwordHash, assignedRole).Scan(
		&row.ID, &row.OrgID, &row.Email, &row.PasswordHash, &row.Role, &row.CreatedAt,
	)
	if errors.Is(err, pgx.ErrNoRows) {
		return nil, ErrConflict
	}
	if err != nil {
		return nil, err
	}

	if err := tx.Commit(ctx); err != nil {
		return nil, err
	}
	return &row, nil
}

func (s *PostgresStore) UpsertDevice(
	ctx context.Context,
	orgID string,
	deviceID string,
	platform string,
	activeDelegate string,
	installedModelVersion string,
) error {
	if strings.TrimSpace(deviceID) == "" {
		return nil
	}
	if platform == "" {
		platform = "ANDROID"
	}
	if activeDelegate == "" {
		activeDelegate = "CPU"
	}
	_, err := s.pool.Exec(ctx, `
		INSERT INTO devices (device_id, org_id, platform, active_delegate, installed_model_version, last_seen_at)
		VALUES ($1, $2, $3, $4, NULLIF($5, ''), NOW())
		ON CONFLICT (org_id, device_id) DO UPDATE SET
			active_delegate = COALESCE(NULLIF(EXCLUDED.active_delegate, ''), devices.active_delegate),
			installed_model_version = COALESCE(EXCLUDED.installed_model_version, devices.installed_model_version),
			last_seen_at = NOW()
	`, deviceID, orgID, platform, activeDelegate, installedModelVersion)
	return err
}

func (s *PostgresStore) InsertInspectionIdempotent(
	ctx context.Context,
	in InsertInspectionInput,
) (bool, *EscalationRow, time.Time, error) {
	if len(in.DetectionsJSON) == 0 {
		in.DetectionsJSON = []byte("[]")
	}
	var syncedAt time.Time
	err := s.pool.QueryRow(ctx, `
		INSERT INTO inspections (
			id, client_idempotency_key, org_id, device_id, model_version,
			domain_pack, routing_decision, top_confidence, detections_jsonb,
			crop_object_key, captured_at_client, device_sequence_num, clock_skew_flagged
		)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9::jsonb, $10, $11, $12, $13)
		ON CONFLICT (client_idempotency_key) DO NOTHING
		RETURNING synced_at_server
	`,
		in.ID,
		in.ClientIdempotencyKey,
		in.OrgID,
		in.DeviceID,
		in.ModelVersion,
		in.DomainPack,
		in.RoutingDecision,
		in.TopConfidence,
		string(in.DetectionsJSON),
		in.CropObjectKey,
		in.CapturedAtClient,
		in.DeviceSequenceNum,
		in.ClockSkewFlagged,
	).Scan(&syncedAt)

	if err == nil {
		return true, nil, syncedAt, nil
	}
	if !errors.Is(err, pgx.ErrNoRows) {
		return false, nil, time.Time{}, err
	}

	// Duplicate retry: fetch any already-completed cloud escalation for this tenant & key.
	var (
		esc               EscalationRow
		correctedBoxesStr *string
	)
	escErr := s.pool.QueryRow(ctx, `
		SELECT ce.inspection_id, ce.org_id, ce.provider, ce.verified_label, ce.severity_score,
		       ce.root_cause_summary, ce.llm_latency_ms, ce.human_review_status,
		       ce.corrected_boxes_jsonb::text, ce.reviewed_by::text, ce.updated_at, i.synced_at_server
		FROM inspections i
		JOIN cloud_escalations ce ON ce.inspection_id = i.id AND ce.org_id = i.org_id
		WHERE i.client_idempotency_key = $1 AND i.org_id = $2
		LIMIT 1
	`, in.ClientIdempotencyKey, in.OrgID).Scan(
		&esc.InspectionID, &esc.OrgID, &esc.Provider, &esc.VerifiedLabel, &esc.SeverityScore,
		&esc.RootCauseSummary, &esc.LlmLatencyMs, &esc.HumanReviewStatus,
		&correctedBoxesStr, &esc.ReviewedBy, &esc.UpdatedAt, &syncedAt,
	)
	if escErr != nil {
		// Inspection exists for this key (possibly without a completed escalation yet).
		return false, nil, time.Now().UTC(), nil
	}
	if correctedBoxesStr != nil {
		esc.CorrectedBoxesJSON = []byte(*correctedBoxesStr)
	}
	return false, &esc, syncedAt, nil
}

func (s *PostgresStore) GetActiveModelCandidate(ctx context.Context, orgID, domainPack string) (*ModelVersionRow, error) {
	var m ModelVersionRow
	err := s.pool.QueryRow(ctx, `
		SELECT id, org_id, domain_pack, semver, quantization_type, file_size_bytes,
		       sha256_hash, download_url, canary_cohort_percent, status, benchmark_map_score, created_at
		FROM model_versions
		WHERE org_id = $1 AND domain_pack = $2 AND status IN ('CANARY', 'ACTIVE')
		ORDER BY CASE WHEN status = 'CANARY' THEN 0 ELSE 1 END, created_at DESC
		LIMIT 1
	`, orgID, domainPack).Scan(
		&m.ID, &m.OrgID, &m.DomainPack, &m.Semver, &m.QuantizationType, &m.FileSizeBytes,
		&m.Sha256Hash, &m.DownloadURL, &m.CanaryCohortPercent, &m.Status, &m.BenchmarkMapScore, &m.CreatedAt,
	)
	if errors.Is(err, pgx.ErrNoRows) {
		return nil, ErrNotFound
	}
	if err != nil {
		return nil, err
	}
	return &m, nil
}

func (s *PostgresStore) ListModelVersions(ctx context.Context, orgID string, domainPack *string) ([]ModelVersionRow, error) {
	var (
		rows pgx.Rows
		err  error
	)
	if domainPack != nil && strings.TrimSpace(*domainPack) != "" {
		rows, err = s.pool.Query(ctx, `
			SELECT id, org_id, domain_pack, semver, quantization_type, file_size_bytes,
			       sha256_hash, download_url, canary_cohort_percent, status, benchmark_map_score, created_at
			FROM model_versions
			WHERE org_id = $1 AND domain_pack = $2
			ORDER BY created_at DESC, id ASC
		`, orgID, strings.TrimSpace(*domainPack))
	} else {
		rows, err = s.pool.Query(ctx, `
			SELECT id, org_id, domain_pack, semver, quantization_type, file_size_bytes,
			       sha256_hash, download_url, canary_cohort_percent, status, benchmark_map_score, created_at
			FROM model_versions
			WHERE org_id = $1
			ORDER BY domain_pack ASC, created_at DESC
		`, orgID)
	}
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var result []ModelVersionRow
	for rows.Next() {
		var m ModelVersionRow
		if err := rows.Scan(
			&m.ID, &m.OrgID, &m.DomainPack, &m.Semver, &m.QuantizationType, &m.FileSizeBytes,
			&m.Sha256Hash, &m.DownloadURL, &m.CanaryCohortPercent, &m.Status, &m.BenchmarkMapScore, &m.CreatedAt,
		); err != nil {
			return nil, err
		}
		result = append(result, m)
	}
	return result, rows.Err()
}

func (s *PostgresStore) PublishModelVersion(ctx context.Context, in PublishModelInput) (*ModelVersionRow, error) {
	var m ModelVersionRow
	err := s.pool.QueryRow(ctx, `
		INSERT INTO model_versions (
			id, org_id, domain_pack, semver, quantization_type, file_size_bytes,
			sha256_hash, download_url, canary_cohort_percent, status, benchmark_map_score
		)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11)
		RETURNING id, org_id, domain_pack, semver, quantization_type, file_size_bytes,
		          sha256_hash, download_url, canary_cohort_percent, status, benchmark_map_score, created_at
	`,
		in.ID, in.OrgID, in.DomainPack, in.Semver, in.QuantizationType, in.FileSizeBytes,
		strings.ToLower(strings.TrimSpace(in.Sha256Hash)), in.DownloadURL,
		in.CanaryCohortPercent, in.Status, in.BenchmarkMapScore,
	).Scan(
		&m.ID, &m.OrgID, &m.DomainPack, &m.Semver, &m.QuantizationType, &m.FileSizeBytes,
		&m.Sha256Hash, &m.DownloadURL, &m.CanaryCohortPercent, &m.Status, &m.BenchmarkMapScore, &m.CreatedAt,
	)
	if err != nil {
		var pgErr *pgconn.PgError
		if errors.As(err, &pgErr) && pgErr.Code == "23505" {
			return nil, ErrConflict
		}
		return nil, err
	}
	return &m, nil
}

func (s *PostgresStore) UpdateRolloutPolicy(
	ctx context.Context,
	orgID string,
	modelID string,
	canaryPercent int32,
	rollback bool,
) (*ModelVersionRow, error) {
	tx, err := s.pool.Begin(ctx)
	if err != nil {
		return nil, err
	}
	defer func() { _ = tx.Rollback(ctx) }()

	var current ModelVersionRow
	err = tx.QueryRow(ctx, `
		SELECT id, org_id, domain_pack, semver, quantization_type, file_size_bytes,
		       sha256_hash, download_url, canary_cohort_percent, status, benchmark_map_score, created_at
		FROM model_versions
		WHERE id = $1 AND org_id = $2
		FOR UPDATE
	`, modelID, orgID).Scan(
		&current.ID, &current.OrgID, &current.DomainPack, &current.Semver, &current.QuantizationType,
		&current.FileSizeBytes, &current.Sha256Hash, &current.DownloadURL,
		&current.CanaryCohortPercent, &current.Status, &current.BenchmarkMapScore, &current.CreatedAt,
	)
	if errors.Is(err, pgx.ErrNoRows) {
		return nil, ErrNotFound
	}
	if err != nil {
		return nil, err
	}

	var updated ModelVersionRow
	if rollback {
		err = tx.QueryRow(ctx, `
			UPDATE model_versions
			SET status = 'ROLLED_BACK', canary_cohort_percent = 0
			WHERE id = $1 AND org_id = $2
			RETURNING id, org_id, domain_pack, semver, quantization_type, file_size_bytes,
			          sha256_hash, download_url, canary_cohort_percent, status, benchmark_map_score, created_at
		`, modelID, orgID).Scan(
			&updated.ID, &updated.OrgID, &updated.DomainPack, &updated.Semver, &updated.QuantizationType,
			&updated.FileSizeBytes, &updated.Sha256Hash, &updated.DownloadURL,
			&updated.CanaryCohortPercent, &updated.Status, &updated.BenchmarkMapScore, &updated.CreatedAt,
		)
		if err != nil {
			return nil, err
		}

		// Re-activate the most recent prior version for this org & domain pack if one exists.
		_, _ = tx.Exec(ctx, `
			UPDATE model_versions
			SET status = 'ACTIVE', canary_cohort_percent = 100
			WHERE id = (
				SELECT id FROM model_versions
				WHERE org_id = $1 AND domain_pack = $2 AND id != $3 AND status != 'ROLLED_BACK'
				ORDER BY created_at DESC
				LIMIT 1
			)
		`, orgID, current.DomainPack, modelID)
	} else {
		newStatus := "STAGING"
		switch {
		case canaryPercent >= 100:
			canaryPercent = 100
			newStatus = "ACTIVE"
			// Archive prior ACTIVE models for the same pack when promoting to 100% GA.
			if _, err := tx.Exec(ctx, `
				UPDATE model_versions
				SET status = 'ARCHIVED'
				WHERE org_id = $1 AND domain_pack = $2 AND id != $3 AND status IN ('ACTIVE', 'CANARY')
			`, orgID, current.DomainPack, modelID); err != nil {
				return nil, err
			}
		case canaryPercent > 0:
			newStatus = "CANARY"
		default:
			canaryPercent = 0
			newStatus = "STAGING"
		}

		err = tx.QueryRow(ctx, `
			UPDATE model_versions
			SET status = $3, canary_cohort_percent = $4
			WHERE id = $1 AND org_id = $2
			RETURNING id, org_id, domain_pack, semver, quantization_type, file_size_bytes,
			          sha256_hash, download_url, canary_cohort_percent, status, benchmark_map_score, created_at
		`, modelID, orgID, newStatus, canaryPercent).Scan(
			&updated.ID, &updated.OrgID, &updated.DomainPack, &updated.Semver, &updated.QuantizationType,
			&updated.FileSizeBytes, &updated.Sha256Hash, &updated.DownloadURL,
			&updated.CanaryCohortPercent, &updated.Status, &updated.BenchmarkMapScore, &updated.CreatedAt,
		)
		if err != nil {
			return nil, err
		}
	}

	if err := tx.Commit(ctx); err != nil {
		return nil, err
	}
	return &updated, nil
}

func (s *PostgresStore) InsertTelemetryBatch(
	ctx context.Context,
	orgID string,
	deviceID string,
	samples []TelemetrySampleInput,
) (int32, error) {
	if len(samples) == 0 {
		return 0, nil
	}

	batch := &pgx.Batch{}
	var lastDelegate string
	for _, sample := range samples {
		lastDelegate = sample.ActiveDelegate
		batch.Queue(`
			INSERT INTO device_telemetry (
				org_id, device_id, thermal_state, active_delegate,
				rolling_fps, inference_latency_ms, heap_used_mb, captured_at_client
			)
			VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
		`,
			orgID, deviceID, sample.ThermalState, sample.ActiveDelegate,
			sample.RollingFps, sample.InferenceLatencyMs, sample.HeapUsedMb, sample.CapturedAtClient,
		)
	}

	br := s.pool.SendBatch(ctx, batch)
	var inserted int32
	for range samples {
		if _, err := br.Exec(); err != nil {
			_ = br.Close()
			return inserted, err
		}
		inserted++
	}
	if err := br.Close(); err != nil {
		return inserted, err
	}

	_ = s.UpsertDevice(ctx, orgID, deviceID, "ANDROID", lastDelegate, "")
	return inserted, nil
}

func (s *PostgresStore) GetFleetBenchmarks(
	ctx context.Context,
	orgID string,
	domainPack *string,
	modelVersion *string,
	windowHours int32,
) ([]DelegateBenchmarkRow, []ThermalBreakdownRow, int32, error) {
	if windowHours <= 0 {
		windowHours = 24
	}
	since := time.Now().UTC().Add(-time.Duration(windowHours) * time.Hour)

	var mvFilter string
	if modelVersion != nil {
		mvFilter = strings.TrimSpace(*modelVersion)
	}

	rows, err := s.pool.Query(ctx, `
		SELECT dt.active_delegate,
		       COALESCE(d.installed_model_version, 'unknown') AS model_version,
		       COALESCE(percentile_cont(0.50) WITHIN GROUP (ORDER BY dt.inference_latency_ms), 0)::real AS p50_ms,
		       COALESCE(percentile_cont(0.95) WITHIN GROUP (ORDER BY dt.inference_latency_ms), 0)::real AS p95_ms,
		       COALESCE(AVG(dt.rolling_fps), 0)::real AS avg_fps,
		       COALESCE(AVG(dt.heap_used_mb), 0)::real AS avg_heap_mb,
		       COUNT(*)::bigint AS sample_count,
		       COUNT(DISTINCT dt.device_id)::int AS active_device_count
		FROM device_telemetry dt
		LEFT JOIN devices d ON d.org_id = dt.org_id AND d.device_id = dt.device_id
		WHERE dt.org_id = $1
		  AND dt.ingested_at >= $2
		  AND ($3 = '' OR COALESCE(d.installed_model_version, '') = $3)
		GROUP BY dt.active_delegate, COALESCE(d.installed_model_version, 'unknown')
		ORDER BY dt.active_delegate ASC
	`, orgID, since, mvFilter)
	if err != nil {
		return nil, nil, 0, err
	}
	defer rows.Close()

	var rollups []DelegateBenchmarkRow
	for rows.Next() {
		var r DelegateBenchmarkRow
		if err := rows.Scan(
			&r.ActiveDelegate, &r.ModelVersion, &r.P50LatencyMs, &r.P95LatencyMs,
			&r.AvgFps, &r.AvgHeapMb, &r.SampleCount, &r.ActiveDeviceCount,
		); err != nil {
			return nil, nil, 0, err
		}
		rollups = append(rollups, r)
	}
	if err := rows.Err(); err != nil {
		return nil, nil, 0, err
	}

	tRows, err := s.pool.Query(ctx, `
		SELECT thermal_state, COUNT(*)::bigint
		FROM device_telemetry
		WHERE org_id = $1 AND ingested_at >= $2
		GROUP BY thermal_state
		ORDER BY thermal_state ASC
	`, orgID, since)
	if err != nil {
		return nil, nil, 0, err
	}
	defer tRows.Close()

	var breakdown []ThermalBreakdownRow
	for tRows.Next() {
		var tb ThermalBreakdownRow
		if err := tRows.Scan(&tb.ThermalState, &tb.SampleCount); err != nil {
			return nil, nil, 0, err
		}
		breakdown = append(breakdown, tb)
	}
	if err := tRows.Err(); err != nil {
		return nil, nil, 0, err
	}

	var activeDevices int32
	if err := s.pool.QueryRow(ctx, `
		SELECT COUNT(DISTINCT device_id)::int
		FROM device_telemetry
		WHERE org_id = $1 AND ingested_at >= $2
	`, orgID, since).Scan(&activeDevices); err != nil {
		return nil, nil, 0, err
	}

	_ = domainPack // Reserved for future per-pack telemetry filtering.
	return rollups, breakdown, activeDevices, nil
}

func (s *PostgresStore) ListInspections(ctx context.Context, filter ListInspectionsFilter) ([]InspectionRow, string, int64, error) {
	pageSize := filter.PageSize
	if pageSize <= 0 || pageSize > 200 {
		pageSize = 50
	}
	if filter.Offset < 0 {
		filter.Offset = 0
	}

	var (
		packFilter    string
		routingFilter string
		reviewFilter  string
	)
	if filter.DomainPack != nil {
		packFilter = strings.TrimSpace(*filter.DomainPack)
	}
	if filter.RoutingDecision != nil {
		routingFilter = strings.TrimSpace(*filter.RoutingDecision)
	}
	if filter.HumanReviewStatus != nil {
		reviewFilter = strings.TrimSpace(*filter.HumanReviewStatus)
	}

	var totalCount int64
	if err := s.pool.QueryRow(ctx, `
		SELECT COUNT(*)::bigint
		FROM inspections i
		LEFT JOIN cloud_escalations ce ON ce.inspection_id = i.id AND ce.org_id = i.org_id
		WHERE i.org_id = $1
		  AND ($2 = '' OR i.domain_pack = $2)
		  AND ($3 = '' OR i.routing_decision = $3)
		  AND ($4 = '' OR ce.human_review_status = $4)
	`, filter.OrgID, packFilter, routingFilter, reviewFilter).Scan(&totalCount); err != nil {
		return nil, "", 0, err
	}

	rows, err := s.pool.Query(ctx, `
		SELECT i.id, i.client_idempotency_key, i.org_id, i.device_id, i.model_version,
		       i.domain_pack, i.routing_decision, i.top_confidence, i.detections_jsonb::text,
		       i.crop_object_key, i.captured_at_client, i.synced_at_server,
		       i.device_sequence_num, i.clock_skew_flagged,
		       ce.provider, ce.verified_label, ce.severity_score, ce.root_cause_summary,
		       ce.llm_latency_ms, ce.human_review_status, ce.corrected_boxes_jsonb::text,
		       ce.reviewed_by::text, ce.updated_at
		FROM inspections i
		LEFT JOIN cloud_escalations ce ON ce.inspection_id = i.id AND ce.org_id = i.org_id
		WHERE i.org_id = $1
		  AND ($2 = '' OR i.domain_pack = $2)
		  AND ($3 = '' OR i.routing_decision = $3)
		  AND ($4 = '' OR ce.human_review_status = $4)
		ORDER BY i.synced_at_server DESC, i.device_sequence_num DESC
		LIMIT $5 OFFSET $6
	`, filter.OrgID, packFilter, routingFilter, reviewFilter, pageSize, filter.Offset)
	if err != nil {
		return nil, "", 0, err
	}
	defer rows.Close()

	var items []InspectionRow
	for rows.Next() {
		item, err := scanInspectionWithEscalation(rows)
		if err != nil {
			return nil, "", 0, err
		}
		items = append(items, item)
	}
	if err := rows.Err(); err != nil {
		return nil, "", 0, err
	}

	var nextToken string
	nextOffset := filter.Offset + len(items)
	if int64(nextOffset) < totalCount {
		nextToken = strconv.Itoa(nextOffset)
	}
	return items, nextToken, totalCount, nil
}

func (s *PostgresStore) SubmitHumanLabel(
	ctx context.Context,
	orgID string,
	inspectionID string,
	reviewerUserID string,
	verifiedLabel string,
	reviewStatus string,
	correctedBoxesJSON []byte,
) (time.Time, error) {
	if len(correctedBoxesJSON) == 0 {
		correctedBoxesJSON = []byte("[]")
	}

	var exists bool
	if err := s.pool.QueryRow(ctx, `
		SELECT EXISTS(SELECT 1 FROM inspections WHERE id = $1 AND org_id = $2)
	`, inspectionID, orgID).Scan(&exists); err != nil {
		return time.Time{}, err
	}
	if !exists {
		return time.Time{}, ErrNotFound
	}

	var updatedAt time.Time
	err := s.pool.QueryRow(ctx, `
		INSERT INTO cloud_escalations (
			inspection_id, org_id, provider, verified_label, severity_score,
			root_cause_summary, llm_latency_ms, human_review_status,
			corrected_boxes_jsonb, reviewed_by, updated_at
		)
		VALUES ($1, $2, 'LOOPBACK', $3, 0.5, 'Human-verified Active Learning label', 0, $4, $5::jsonb, NULLIF($6, '')::uuid, NOW())
		ON CONFLICT (inspection_id) DO UPDATE SET
			verified_label = EXCLUDED.verified_label,
			human_review_status = EXCLUDED.human_review_status,
			corrected_boxes_jsonb = EXCLUDED.corrected_boxes_jsonb,
			reviewed_by = EXCLUDED.reviewed_by,
			updated_at = NOW()
		WHERE cloud_escalations.org_id = $2
		RETURNING updated_at
	`, inspectionID, orgID, verifiedLabel, reviewStatus, string(correctedBoxesJSON), reviewerUserID).Scan(&updatedAt)
	if err != nil {
		return time.Time{}, err
	}
	return updatedAt, nil
}

func (s *PostgresStore) FindSimilarFailures(
	ctx context.Context,
	orgID string,
	inspectionID string,
	limit int32,
) ([]SimilarFailureRow, error) {
	if limit <= 0 || limit > 50 {
		limit = 10
	}

	rows, err := s.pool.Query(ctx, `
		WITH target AS (
			SELECT embedding
			FROM failure_embeddings
			WHERE inspection_id = $1 AND org_id = $2
			LIMIT 1
		)
		SELECT i.id, i.client_idempotency_key, i.org_id, i.device_id, i.model_version,
		       i.domain_pack, i.routing_decision, i.top_confidence, i.detections_jsonb::text,
		       i.crop_object_key, i.captured_at_client, i.synced_at_server,
		       i.device_sequence_num, i.clock_skew_flagged,
		       ce.provider, ce.verified_label, ce.severity_score, ce.root_cause_summary,
		       ce.llm_latency_ms, ce.human_review_status, ce.corrected_boxes_jsonb::text,
		       ce.reviewed_by::text, ce.updated_at,
		       (1.0 - (fe.embedding <=> target.embedding))::real AS cosine_similarity
		FROM failure_embeddings fe
		CROSS JOIN target
		JOIN inspections i ON i.id = fe.inspection_id AND i.org_id = fe.org_id
		LEFT JOIN cloud_escalations ce ON ce.inspection_id = i.id AND ce.org_id = i.org_id
		WHERE fe.org_id = $2 AND fe.inspection_id != $1
		ORDER BY fe.embedding <=> target.embedding ASC
		LIMIT $3
	`, inspectionID, orgID, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var matches []SimilarFailureRow
	for rows.Next() {
		var (
			item              InspectionRow
			detectionsStr     string
			provider          *string
			verifiedLabel     *string
			severityScore     *float32
			rootCause         *string
			llmLatencyMs      *int32
			humanReviewStatus *string
			correctedBoxesStr *string
			reviewedBy        *string
			updatedAt         *time.Time
			similarity        float32
		)
		if err := rows.Scan(
			&item.ID, &item.ClientIdempotencyKey, &item.OrgID, &item.DeviceID, &item.ModelVersion,
			&item.DomainPack, &item.RoutingDecision, &item.TopConfidence, &detectionsStr,
			&item.CropObjectKey, &item.CapturedAtClient, &item.SyncedAtServer,
			&item.DeviceSequenceNum, &item.ClockSkewFlagged,
			&provider, &verifiedLabel, &severityScore, &rootCause,
			&llmLatencyMs, &humanReviewStatus, &correctedBoxesStr,
			&reviewedBy, &updatedAt,
			&similarity,
		); err != nil {
			return nil, err
		}
		item.DetectionsJSON = []byte(detectionsStr)
		if provider != nil {
			esc := &EscalationRow{
				InspectionID: item.ID,
				OrgID:        item.OrgID,
				Provider:     *provider,
				ReviewedBy:   reviewedBy,
			}
			if verifiedLabel != nil {
				esc.VerifiedLabel = *verifiedLabel
			}
			if severityScore != nil {
				esc.SeverityScore = *severityScore
			}
			if rootCause != nil {
				esc.RootCauseSummary = *rootCause
			}
			if llmLatencyMs != nil {
				esc.LlmLatencyMs = *llmLatencyMs
			}
			if humanReviewStatus != nil {
				esc.HumanReviewStatus = *humanReviewStatus
			}
			if correctedBoxesStr != nil {
				esc.CorrectedBoxesJSON = []byte(*correctedBoxesStr)
			}
			if updatedAt != nil {
				esc.UpdatedAt = *updatedAt
			}
			item.Escalation = esc
		}
		matches = append(matches, SimilarFailureRow{
			Inspection:       item,
			CosineSimilarity: similarity,
		})
	}
	return matches, rows.Err()
}

func (s *PostgresStore) ListDriftAlerts(ctx context.Context, orgID string, domainPack, status *string) ([]DriftAlertRow, error) {
	var packFilter, statusFilter string
	if domainPack != nil {
		packFilter = strings.TrimSpace(*domainPack)
	}
	if status != nil {
		statusFilter = strings.TrimSpace(*status)
	}

	rows, err := s.pool.Query(ctx, `
		SELECT id::text, org_id, domain_pack, model_version, psi_score,
		       baseline_confidence, rolling_confidence, sample_count, status, created_at
		FROM drift_alerts
		WHERE org_id = $1
		  AND ($2 = '' OR domain_pack = $2)
		  AND ($3 = '' OR status = $3)
		ORDER BY created_at DESC
		LIMIT 100
	`, orgID, packFilter, statusFilter)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var alerts []DriftAlertRow
	for rows.Next() {
		var a DriftAlertRow
		if err := rows.Scan(
			&a.ID, &a.OrgID, &a.DomainPack, &a.ModelVersion, &a.PsiScore,
			&a.BaselineConfidence, &a.RollingConfidence, &a.SampleCount, &a.Status, &a.CreatedAt,
		); err != nil {
			return nil, err
		}
		alerts = append(alerts, a)
	}
	return alerts, rows.Err()
}

func (s *PostgresStore) GetDashboardSummary(ctx context.Context, orgID string, windowHours int32) (*DashboardSummaryRow, error) {
	if windowHours <= 0 {
		windowHours = 24
	}
	since := time.Now().UTC().Add(-time.Duration(windowHours) * time.Hour)

	var out DashboardSummaryRow
	if err := s.pool.QueryRow(ctx, `
		SELECT
			COUNT(*)::bigint AS total_inspections,
			COUNT(*) FILTER (WHERE routing_decision = 'LOCAL_RESOLVED')::bigint AS local_resolved,
			COUNT(*) FILTER (WHERE routing_decision = 'CLOUD_ESCALATED')::bigint AS cloud_escalated
		FROM inspections
		WHERE org_id = $1 AND synced_at_server >= $2
	`, orgID, since).Scan(&out.TotalInspections, &out.LocalResolvedCount, &out.CloudEscalatedCount); err != nil {
		return nil, err
	}

	if err := s.pool.QueryRow(ctx, `
		SELECT COUNT(*)::bigint
		FROM cloud_escalations
		WHERE org_id = $1 AND human_review_status = 'PENDING'
	`, orgID).Scan(&out.PendingHumanReviews); err != nil {
		return nil, err
	}

	if err := s.pool.QueryRow(ctx, `
		SELECT COUNT(*)::int
		FROM devices
		WHERE org_id = $1 AND last_seen_at >= $2
	`, orgID, since).Scan(&out.ActiveDeviceCount); err != nil {
		return nil, err
	}

	if err := s.pool.QueryRow(ctx, `
		SELECT COUNT(*)::int
		FROM drift_alerts
		WHERE org_id = $1 AND status = 'OPEN'
	`, orgID).Scan(&out.OpenDriftAlertCount); err != nil {
		return nil, err
	}

	if err := s.pool.QueryRow(ctx, `
		SELECT COALESCE(percentile_cont(0.95) WITHIN GROUP (ORDER BY inference_latency_ms), 0)::real
		FROM device_telemetry
		WHERE org_id = $1 AND ingested_at >= $2
	`, orgID, since).Scan(&out.P95EdgeLatencyMs); err != nil {
		return nil, err
	}

	return &out, nil
}

func scanInspectionWithEscalation(rows pgx.Rows) (InspectionRow, error) {
	var (
		item              InspectionRow
		detectionsStr     string
		provider          *string
		verifiedLabel     *string
		severityScore     *float32
		rootCause         *string
		llmLatencyMs      *int32
		humanReviewStatus *string
		correctedBoxesStr *string
		reviewedBy        *string
		updatedAt         *time.Time
	)
	if err := rows.Scan(
		&item.ID, &item.ClientIdempotencyKey, &item.OrgID, &item.DeviceID, &item.ModelVersion,
		&item.DomainPack, &item.RoutingDecision, &item.TopConfidence, &detectionsStr,
		&item.CropObjectKey, &item.CapturedAtClient, &item.SyncedAtServer,
		&item.DeviceSequenceNum, &item.ClockSkewFlagged,
		&provider, &verifiedLabel, &severityScore, &rootCause,
		&llmLatencyMs, &humanReviewStatus, &correctedBoxesStr,
		&reviewedBy, &updatedAt,
	); err != nil {
		return InspectionRow{}, err
	}
	item.DetectionsJSON = []byte(detectionsStr)
	if provider != nil {
		esc := &EscalationRow{
			InspectionID: item.ID,
			OrgID:        item.OrgID,
			Provider:     *provider,
			ReviewedBy:   reviewedBy,
		}
		if verifiedLabel != nil {
			esc.VerifiedLabel = *verifiedLabel
		}
		if severityScore != nil {
			esc.SeverityScore = *severityScore
		}
		if rootCause != nil {
			esc.RootCauseSummary = *rootCause
		}
		if llmLatencyMs != nil {
			esc.LlmLatencyMs = *llmLatencyMs
		}
		if humanReviewStatus != nil {
			esc.HumanReviewStatus = *humanReviewStatus
		}
		if correctedBoxesStr != nil {
			esc.CorrectedBoxesJSON = []byte(*correctedBoxesStr)
		}
		if updatedAt != nil {
			esc.UpdatedAt = *updatedAt
		}
		item.Escalation = esc
	}
	return item, nil
}
