package server

import (
	"context"
	"strings"
	"testing"
	"time"

	"connectrpc.com/connect"
	edgemeshv1 "github.com/DevanshGupta099/EdgeMesh/services/gateway-go/gen/edgemesh/v1"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/auth"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/bus"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/repo"
)

func TestSyncInspectionBatchIdempotencyTenantIsolationAndClockSkew(t *testing.T) {
	store := newFakeStore()
	eventBus := &fakeBus{}
	signer := &fakeSigner{}
	metrics := &Metrics{}
	fixedNow := time.Date(2026, 12, 2, 12, 0, 0, 0, time.UTC)

	srv := NewSyncServer(store, eventBus, signer, metrics, 5*time.Minute, nil)
	srv.nowFn = func() time.Time { return fixedNow }

	ctx := auth.WithClaims(context.Background(), &auth.Claims{
		UserID: "user-1",
		OrgID:  "org-edgemesh-ind",
		Email:  "inspector@edgemesh.local",
		Role:   auth.RoleInspector,
	})

	validCrop := "org_org-edgemesh-ind/crops/key-esc-1.webp"
	evilCrop := "org_org-victim/crops/stolen.webp"

	req := connect.NewRequest(&edgemeshv1.SyncInspectionBatchRequest{
		OrgId:    "org-spoofed-by-client", // Must be ignored in favor of JWT claims.OrgID
		DeviceId: "em-android-01",
		Inspections: []*edgemeshv1.InspectionItem{
			{
				Id:                   "key-local-1",
				ClientIdempotencyKey: "key-local-1",
				OrgId:                "org-spoofed-by-client",
				DeviceId:             "em-android-01",
				ModelVersion:         "v1.0.0",
				DomainPack:           "LOGISTICS",
				RoutingDecision:      "LOCAL_RESOLVED",
				TopConfidence:        0.91,
				CapturedAtEpochMs:    fixedNow.Add(-10 * time.Second).UnixMilli(),
				DeviceSequenceNum:    1,
			},
			{
				Id:                   "key-esc-1",
				ClientIdempotencyKey: "key-esc-1",
				OrgId:                "org-spoofed-by-client",
				DeviceId:             "em-android-01",
				ModelVersion:         "v1.0.0",
				DomainPack:           "LOGISTICS",
				RoutingDecision:      "CLOUD_ESCALATED",
				TopConfidence:        0.54,
				CropObjectKey:        &validCrop,
				CapturedAtEpochMs:    fixedNow.Add(-12 * time.Minute).UnixMilli(), // > 5m skew
				DeviceSequenceNum:    2,
			},
			{
				Id:                   "key-evil-crop",
				ClientIdempotencyKey: "key-evil-crop",
				DeviceId:             "em-android-01",
				ModelVersion:         "v1.0.0",
				DomainPack:           "LOGISTICS",
				RoutingDecision:      "CLOUD_ESCALATED",
				TopConfidence:        0.50,
				CropObjectKey:        &evilCrop,
				CapturedAtEpochMs:    fixedNow.UnixMilli(),
				DeviceSequenceNum:    3,
			},
		},
	})

	resp, err := srv.SyncInspectionBatch(ctx, req)
	if err != nil {
		t.Fatalf("SyncInspectionBatch failed: %v", err)
	}
	if len(resp.Msg.Results) != 3 {
		t.Fatalf("expected 3 results, got %d", len(resp.Msg.Results))
	}
	if !resp.Msg.Results[0].Accepted || !resp.Msg.Results[1].Accepted {
		t.Fatalf("expected valid items to be accepted: %+v", resp.Msg.Results)
	}
	if resp.Msg.Results[2].Accepted {
		t.Fatalf("expected cross-tenant crop_object_key item to be rejected")
	}
	if len(eventBus.syncedEvents) != 2 {
		t.Fatalf("expected 2 inspection.synced events, got %d", len(eventBus.syncedEvents))
	}
	if len(eventBus.escalationEvents) != 1 {
		t.Fatalf("expected exactly 1 escalation.requested event, got %d", len(eventBus.escalationEvents))
	}
	if store.inspections["key-local-1"].OrgID != "org-edgemesh-ind" {
		t.Fatalf("expected JWT org_id scoping, got %q", store.inspections["key-local-1"].OrgID)
	}
	if store.inspections["key-local-1"].ClockSkewFlagged {
		t.Fatalf("10s delta should not flag clock skew")
	}
	if !store.inspections["key-esc-1"].ClockSkewFlagged {
		t.Fatalf("12m delta must flag clock_skew_flagged=true")
	}

	// Retry exact same batch: must remain idempotent and NOT duplicate NATS events.
	resp2, err := srv.SyncInspectionBatch(ctx, req)
	if err != nil {
		t.Fatalf("retry SyncInspectionBatch failed: %v", err)
	}
	if !resp2.Msg.Results[0].Accepted || !resp2.Msg.Results[1].Accepted {
		t.Fatalf("idempotent retry should still ack accepted=true")
	}
	if len(eventBus.escalationEvents) != 1 {
		t.Fatalf("idempotent retry must NOT re-publish escalation job, got %d", len(eventBus.escalationEvents))
	}
}

func TestModelRegistryRBACAndCanaryCheck(t *testing.T) {
	store := newFakeStore()
	store.models["logistics-v1.1.0-int8"] = repo.ModelVersionRow{
		ID:                  "logistics-v1.1.0-int8",
		OrgID:               "org-edgemesh-ind",
		DomainPack:          "LOGISTICS",
		Semver:              "v1.1.0",
		QuantizationType:    "INT8",
		FileSizeBytes:       4563519,
		Sha256Hash:          strings.Repeat("a", 64),
		DownloadURL:         "https://huggingface.co/edgemesh/logistics-v1.1.0-int8.tflite",
		CanaryCohortPercent: 100,
		Status:              "ACTIVE",
		CreatedAt:           time.Now().UTC(),
	}

	srv := NewModelRegistryServer(store)

	inspectorCtx := auth.WithClaims(context.Background(), &auth.Claims{
		UserID: "u-insp",
		OrgID:  "org-edgemesh-ind",
		Email:  "field@edgemesh.local",
		Role:   auth.RoleInspector,
	})
	mlCtx := auth.WithClaims(context.Background(), &auth.Claims{
		UserID: "u-ml",
		OrgID:  "org-edgemesh-ind",
		Email:  "ml@edgemesh.local",
		Role:   auth.RoleMLEngineer,
	})

	// Inspector cannot publish models
	_, err := srv.PublishModelVersion(inspectorCtx, connect.NewRequest(&edgemeshv1.PublishModelVersionRequest{
		DomainPack:          "LOGISTICS",
		Semver:              "v1.2.0",
		FileSizeBytes:       1024,
		Sha256Hash:          strings.Repeat("b", 64),
		DownloadUrl:         "https://huggingface.co/edgemesh/v1.2.0.tflite",
		CanaryCohortPercent: 20,
	}))
	if connect.CodeOf(err) != connect.CodePermissionDenied {
		t.Fatalf("expected CodePermissionDenied for INSPECTOR, got %v", err)
	}

	// ML_ENGINEER can publish models
	pubResp, err := srv.PublishModelVersion(mlCtx, connect.NewRequest(&edgemeshv1.PublishModelVersionRequest{
		DomainPack:          "LOGISTICS",
		Semver:              "v1.2.0",
		FileSizeBytes:       4563519,
		Sha256Hash:          strings.Repeat("b", 64),
		DownloadUrl:         "https://huggingface.co/edgemesh/v1.2.0.tflite",
		CanaryCohortPercent: 100,
	}))
	if err != nil {
		t.Fatalf("ML_ENGINEER PublishModelVersion failed: %v", err)
	}
	if pubResp.Msg.Model.Status != "ACTIVE" {
		t.Fatalf("expected ACTIVE status for 100%% publish, got %s", pubResp.Msg.Model.Status)
	}

	// Device on v1.0.0 gets updateAvailable=true
	checkResp, err := srv.CheckModelUpdate(inspectorCtx, connect.NewRequest(&edgemeshv1.CheckModelUpdateRequest{
		DeviceId:       "em-android-01",
		DomainPack:     "LOGISTICS",
		CurrentSemver:  "v1.0.0",
		ActiveDelegate: "GPU",
	}))
	if err != nil {
		t.Fatalf("CheckModelUpdate failed: %v", err)
	}
	if !checkResp.Msg.UpdateAvailable || checkResp.Msg.Manifest == nil {
		t.Fatalf("expected updateAvailable=true for older device")
	}

	// Device already on latest semver gets updateAvailable=false
	upToDateResp, err := srv.CheckModelUpdate(inspectorCtx, connect.NewRequest(&edgemeshv1.CheckModelUpdateRequest{
		DeviceId:       "em-android-01",
		DomainPack:     "LOGISTICS",
		CurrentSemver:  checkResp.Msg.Manifest.Semver,
		ActiveDelegate: "GPU",
	}))
	if err != nil {
		t.Fatalf("CheckModelUpdate up-to-date failed: %v", err)
	}
	if upToDateResp.Msg.UpdateAvailable {
		t.Fatalf("expected updateAvailable=false when already on latest semver")
	}
}

// ==================== IN-MEMORY TEST FAKES ====================

type fakeBus struct {
	syncedEvents     []bus.InspectionSyncedEvent
	escalationEvents []bus.EscalationRequestedEvent
	telemetryEvents  []bus.TelemetryBatchEvent
}

func (f *fakeBus) PublishInspectionSynced(_ context.Context, ev bus.InspectionSyncedEvent) error {
	f.syncedEvents = append(f.syncedEvents, ev)
	return nil
}
func (f *fakeBus) PublishEscalationRequested(_ context.Context, ev bus.EscalationRequestedEvent) error {
	f.escalationEvents = append(f.escalationEvents, ev)
	return nil
}
func (f *fakeBus) PublishTelemetryBatch(_ context.Context, ev bus.TelemetryBatchEvent) error {
	f.telemetryEvents = append(f.telemetryEvents, ev)
	return nil
}
func (f *fakeBus) SubscribeOrgUpdates(_ context.Context, _ string) (<-chan bus.LiveUpdateEvent, func(), error) {
	ch := make(chan bus.LiveUpdateEvent)
	return ch, func() { close(ch) }, nil
}
func (f *fakeBus) Ping() error { return nil }
func (f *fakeBus) Close()      {}

type fakeSigner struct{}

func (f *fakeSigner) PresignCropPut(_ context.Context, orgID, key, _ string) (string, string, error) {
	objKey := "org_" + orgID + "/crops/" + key + ".webp"
	return "http://10.0.2.2:9000/edgemesh-crops/" + objKey + "?sig=test", objKey, nil
}
func (f *fakeSigner) PresignCropGet(_ context.Context, _, objectKey string) (string, error) {
	return "http://10.0.2.2:9000/edgemesh-crops/" + objectKey + "?sig=get", nil
}
func (f *fakeSigner) Ping(_ context.Context) error { return nil }

type fakeStore struct {
	inspections map[string]repo.InsertInspectionInput
	models      map[string]repo.ModelVersionRow
}

func newFakeStore() *fakeStore {
	return &fakeStore{
		inspections: make(map[string]repo.InsertInspectionInput),
		models:      make(map[string]repo.ModelVersionRow),
	}
}

func (s *fakeStore) Ping(context.Context) error { return nil }
func (s *fakeStore) Close()                     {}
func (s *fakeStore) GetUserByEmail(context.Context, string) (*repo.UserRow, error) {
	return nil, repo.ErrNotFound
}
func (s *fakeStore) CreateUserAndOrgIfNeeded(context.Context, string, string, string, string) (*repo.UserRow, error) {
	return nil, repo.ErrNotFound
}
func (s *fakeStore) UpsertDevice(context.Context, string, string, string, string, string) error {
	return nil
}
func (s *fakeStore) InsertInspectionIdempotent(_ context.Context, in repo.InsertInspectionInput) (bool, *repo.EscalationRow, time.Time, error) {
	if _, exists := s.inspections[in.ClientIdempotencyKey]; exists {
		return false, nil, time.Now().UTC(), nil
	}
	s.inspections[in.ClientIdempotencyKey] = in
	return true, nil, time.Now().UTC(), nil
}
func (s *fakeStore) GetActiveModelCandidate(_ context.Context, orgID, domainPack string) (*repo.ModelVersionRow, error) {
	var best *repo.ModelVersionRow
	for _, m := range s.models {
		if m.OrgID == orgID && m.DomainPack == domainPack && (m.Status == "ACTIVE" || m.Status == "CANARY") {
			copyM := m
			if best == nil || copyM.CreatedAt.After(best.CreatedAt) {
				best = &copyM
			}
		}
	}
	if best == nil {
		return nil, repo.ErrNotFound
	}
	return best, nil
}
func (s *fakeStore) ListModelVersions(_ context.Context, orgID string, _ *string) ([]repo.ModelVersionRow, error) {
	var out []repo.ModelVersionRow
	for _, m := range s.models {
		if m.OrgID == orgID {
			out = append(out, m)
		}
	}
	return out, nil
}
func (s *fakeStore) PublishModelVersion(_ context.Context, in repo.PublishModelInput) (*repo.ModelVersionRow, error) {
	row := repo.ModelVersionRow{
		ID:                  in.ID,
		OrgID:               in.OrgID,
		DomainPack:          in.DomainPack,
		Semver:              in.Semver,
		QuantizationType:    in.QuantizationType,
		FileSizeBytes:       in.FileSizeBytes,
		Sha256Hash:          in.Sha256Hash,
		DownloadURL:         in.DownloadURL,
		CanaryCohortPercent: in.CanaryCohortPercent,
		Status:              in.Status,
		BenchmarkMapScore:   in.BenchmarkMapScore,
		CreatedAt:           time.Now().UTC().Add(time.Second),
	}
	s.models[row.ID] = row
	return &row, nil
}
func (s *fakeStore) UpdateRolloutPolicy(context.Context, string, string, int32, bool) (*repo.ModelVersionRow, error) {
	return nil, repo.ErrNotFound
}
func (s *fakeStore) InsertTelemetryBatch(_ context.Context, _, _ string, samples []repo.TelemetrySampleInput) (int32, error) {
	return int32(len(samples)), nil
}
func (s *fakeStore) GetFleetBenchmarks(context.Context, string, *string, *string, int32) ([]repo.DelegateBenchmarkRow, []repo.ThermalBreakdownRow, int32, error) {
	return nil, nil, 0, nil
}
func (s *fakeStore) ListInspections(context.Context, repo.ListInspectionsFilter) ([]repo.InspectionRow, string, int64, error) {
	return nil, "", 0, nil
}
func (s *fakeStore) SubmitHumanLabel(context.Context, string, string, string, string, string, []byte) (time.Time, error) {
	return time.Now().UTC(), nil
}
func (s *fakeStore) FindSimilarFailures(context.Context, string, string, int32) ([]repo.SimilarFailureRow, error) {
	return nil, nil
}
func (s *fakeStore) ListDriftAlerts(context.Context, string, *string, *string) ([]repo.DriftAlertRow, error) {
	return nil, nil
}
func (s *fakeStore) GetDashboardSummary(context.Context, string, int32) (*repo.DashboardSummaryRow, error) {
	return &repo.DashboardSummaryRow{}, nil
}
