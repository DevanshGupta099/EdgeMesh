package server

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"strings"
	"time"

	"connectrpc.com/connect"
	edgemeshv1 "github.com/DevanshGupta099/EdgeMesh/services/gateway-go/gen/edgemesh/v1"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/auth"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/bus"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/repo"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/storage"
)

const (
	maxPresignUploadsPerCall = 100
	maxCropBytes             = 10 * 1024 * 1024 // 10 MB safety ceiling per ROI crop
	maxInspectionsPerBatch   = 200
)

// SyncServer implements edgemesh.v1.SyncService.
type SyncServer struct {
	store              repo.Store
	bus                bus.EventPublisher
	signer             storage.CropSigner
	metrics            *Metrics
	clockSkewThreshold time.Duration
	nowFn              func() time.Time
	logger             *slog.Logger
}

func NewSyncServer(
	store repo.Store,
	eventBus bus.EventPublisher,
	signer storage.CropSigner,
	metrics *Metrics,
	clockSkewThreshold time.Duration,
	logger *slog.Logger,
) *SyncServer {
	if clockSkewThreshold <= 0 {
		clockSkewThreshold = 5 * time.Minute
	}
	return &SyncServer{
		store:              store,
		bus:                eventBus,
		signer:             signer,
		metrics:            metrics,
		clockSkewThreshold: clockSkewThreshold,
		nowFn:              time.Now,
		logger:             logger,
	}
}

func (s *SyncServer) RequestPresignedUploads(
	ctx context.Context,
	req *connect.Request[edgemeshv1.RequestPresignedUploadsRequest],
) (*connect.Response[edgemeshv1.RequestPresignedUploadsResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}
	uploads := req.Msg.GetUploads()
	if len(uploads) > maxPresignUploadsPerCall {
		return nil, connect.NewError(connect.CodeInvalidArgument, fmt.Errorf("max %d uploads per request", maxPresignUploadsPerCall))
	}

	targets := make([]*edgemeshv1.PresignedUploadTarget, 0, len(uploads))
	for _, u := range uploads {
		if strings.TrimSpace(u.GetClientIdempotencyKey()) == "" {
			return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("client_idempotency_key is required"))
		}
		if u.GetByteSize() < 0 || u.GetByteSize() > maxCropBytes {
			return nil, connect.NewError(connect.CodeInvalidArgument, fmt.Errorf("crop byte_size out of bounds (max %d bytes)", maxCropBytes))
		}
		// Always scope object keys to JWT-verified claims.OrgID (never req.Msg.OrgId).
		uploadURL, objectKey, err := s.signer.PresignCropPut(
			ctx,
			claims.OrgID,
			u.GetClientIdempotencyKey(),
			u.GetContentType(),
		)
		if err != nil {
			return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("presign upload: %w", err))
		}
		targets = append(targets, &edgemeshv1.PresignedUploadTarget{
			ClientIdempotencyKey: u.GetClientIdempotencyKey(),
			UploadUrl:            uploadURL,
			ObjectKey:            objectKey,
		})
	}

	return connect.NewResponse(&edgemeshv1.RequestPresignedUploadsResponse{Urls: targets}), nil
}

func (s *SyncServer) SyncInspectionBatch(
	ctx context.Context,
	req *connect.Request[edgemeshv1.SyncInspectionBatchRequest],
) (*connect.Response[edgemeshv1.SyncInspectionBatchResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}

	items := req.Msg.GetInspections()
	if len(items) > maxInspectionsPerBatch {
		return nil, connect.NewError(connect.CodeInvalidArgument, fmt.Errorf("max %d inspections per batch", maxInspectionsPerBatch))
	}

	var latestModelVersion string
	if len(items) > 0 {
		latestModelVersion = items[len(items)-1].GetModelVersion()
	}
	if devID := strings.TrimSpace(req.Msg.GetDeviceId()); devID != "" {
		_ = s.store.UpsertDevice(ctx, claims.OrgID, devID, "ANDROID", "", latestModelVersion)
	}

	now := s.nowFn().UTC()
	results := make([]*edgemeshv1.SyncAck, 0, len(items))

	for _, item := range items {
		key := strings.TrimSpace(item.GetClientIdempotencyKey())
		if key == "" {
			errMsg := "missing client_idempotency_key"
			results = append(results, &edgemeshv1.SyncAck{
				Accepted:     false,
				ErrorMessage: &errMsg,
			})
			continue
		}

		pack := strings.ToUpper(strings.TrimSpace(item.GetDomainPack()))
		if !isValidDomainPack(pack) {
			errMsg := fmt.Sprintf("unsupported domain_pack: %s", item.GetDomainPack())
			results = append(results, &edgemeshv1.SyncAck{
				ClientIdempotencyKey: key,
				Accepted:             false,
				ErrorMessage:         &errMsg,
			})
			continue
		}

		decision := strings.ToUpper(strings.TrimSpace(item.GetRoutingDecision()))
		if !isValidRoutingDecision(decision) {
			errMsg := fmt.Sprintf("unsupported routing_decision: %s", item.GetRoutingDecision())
			results = append(results, &edgemeshv1.SyncAck{
				ClientIdempotencyKey: key,
				Accepted:             false,
				ErrorMessage:         &errMsg,
			})
			continue
		}

		inspectionID := strings.TrimSpace(item.GetId())
		if inspectionID == "" {
			inspectionID = key
		}
		deviceID := strings.TrimSpace(item.GetDeviceId())
		if deviceID == "" {
			deviceID = strings.TrimSpace(req.Msg.GetDeviceId())
		}

		capturedAt := now
		if item.GetCapturedAtEpochMs() > 0 {
			capturedAt = time.UnixMilli(item.GetCapturedAtEpochMs()).UTC()
		}
		skew := now.Sub(capturedAt)
		if skew < 0 {
			skew = -skew
		}
		clockSkewFlagged := skew > s.clockSkewThreshold

		var cropKey *string
		if item.CropObjectKey != nil && strings.TrimSpace(*item.CropObjectKey) != "" {
			cleanCropKey := strings.TrimPrefix(strings.TrimSpace(*item.CropObjectKey), "/")
			expectedPrefix := "org_" + sanitizeOrgForKey(claims.OrgID) + "/"
			if !strings.HasPrefix(cleanCropKey, expectedPrefix) {
				errMsg := "crop_object_key outside authenticated organization prefix"
				results = append(results, &edgemeshv1.SyncAck{
					ClientIdempotencyKey: key,
					Accepted:             false,
					ErrorMessage:         &errMsg,
				})
				continue
			}
			cropKey = &cleanCropKey
		}

		detJSON := marshalDetectionBoxes(item.GetDetections())

		inserted, existingEsc, syncedAt, err := s.store.InsertInspectionIdempotent(ctx, repo.InsertInspectionInput{
			ID:                   inspectionID,
			ClientIdempotencyKey: key,
			OrgID:                claims.OrgID, // Strict JWT tenant scope
			DeviceID:             deviceID,
			ModelVersion:         strings.TrimSpace(item.GetModelVersion()),
			DomainPack:           pack,
			RoutingDecision:      decision,
			TopConfidence:        clampUnitFloat(item.GetTopConfidence()),
			DetectionsJSON:       detJSON,
			CropObjectKey:        cropKey,
			CapturedAtClient:     capturedAt,
			DeviceSequenceNum:    item.GetDeviceSequenceNum(),
			ClockSkewFlagged:     clockSkewFlagged,
		})
		if err != nil {
			errMsg := err.Error()
			results = append(results, &edgemeshv1.SyncAck{
				ClientIdempotencyKey: key,
				Accepted:             false,
				ErrorMessage:         &errMsg,
			})
			continue
		}

		if inserted {
			if s.metrics != nil {
				s.metrics.InspectionsIngestedTotal.Add(1)
			}
			var cropStr string
			if cropKey != nil {
				cropStr = *cropKey
			}
			if s.bus != nil {
				if err := s.bus.PublishInspectionSynced(ctx, bus.InspectionSyncedEvent{
					EventID:              "insp-" + key,
					OrgID:                claims.OrgID,
					InspectionID:         inspectionID,
					ClientIdempotencyKey: key,
					DeviceID:             deviceID,
					DomainPack:           pack,
					ModelVersion:         item.GetModelVersion(),
					RoutingDecision:      decision,
					TopConfidence:        clampUnitFloat(item.GetTopConfidence()),
					CropObjectKey:        cropStr,
					SyncedAtEpochMs:      syncedAt.UnixMilli(),
				}); err != nil && s.logger != nil {
					s.logger.Warn("failed to publish edge.inspection.synced", "key", key, "err", err)
				}

				if decision == "CLOUD_ESCALATED" {
					if err := s.bus.PublishEscalationRequested(ctx, bus.EscalationRequestedEvent{
						EventID:              "esc-" + key,
						OrgID:                claims.OrgID,
						InspectionID:         inspectionID,
						ClientIdempotencyKey: key,
						DeviceID:             deviceID,
						DomainPack:           pack,
						ModelVersion:         item.GetModelVersion(),
						TopConfidence:        clampUnitFloat(item.GetTopConfidence()),
						CropObjectKey:        cropStr,
						DetectionsJSON:       string(detJSON),
						SyncedAtEpochMs:      syncedAt.UnixMilli(),
					}); err != nil && s.logger != nil {
						s.logger.Warn("failed to publish edge.escalation.requested", "key", key, "err", err)
					} else if s.metrics != nil {
						s.metrics.EscalationsPublishedTotal.Add(1)
					}
				}
			}
		}

		ack := &edgemeshv1.SyncAck{
			ClientIdempotencyKey: key,
			Accepted:             true,
		}
		if existingEsc != nil {
			rc := existingEsc.RootCauseSummary
			sev := existingEsc.SeverityScore
			ack.CloudRootCause = &rc
			ack.CloudSeverityScore = &sev
		}
		results = append(results, ack)
	}

	return connect.NewResponse(&edgemeshv1.SyncInspectionBatchResponse{Results: results}), nil
}

func (s *SyncServer) WatchOrgUpdates(
	ctx context.Context,
	req *connect.Request[edgemeshv1.WatchOrgUpdatesRequest],
	stream *connect.ServerStream[edgemeshv1.WatchOrgUpdatesResponse],
) error {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}
	if s.bus == nil {
		return connect.NewError(connect.CodeUnavailable, errors.New("event bus unavailable"))
	}

	events, cleanup, err := s.bus.SubscribeOrgUpdates(ctx, claims.OrgID)
	if err != nil {
		return connect.NewError(connect.CodeInternal, fmt.Errorf("subscribe org updates: %w", err))
	}
	defer cleanup()

	heartbeat := time.NewTicker(25 * time.Second)
	defer heartbeat.Stop()

	for {
		select {
		case <-ctx.Done():
			return nil
		case ev, open := <-events:
			if !open {
				return nil
			}
			if err := stream.Send(&edgemeshv1.WatchOrgUpdatesResponse{
				EventId:          ev.EventID,
				EventType:        ev.EventType,
				OrgId:            ev.OrgID,
				PayloadJson:      ev.PayloadJSON,
				EmittedAtEpochMs: ev.EmittedAtMillis,
			}); err != nil {
				return err
			}
		case ts := <-heartbeat.C:
			if err := stream.Send(&edgemeshv1.WatchOrgUpdatesResponse{
				EventId:          fmt.Sprintf("hb-%d", ts.UnixMilli()),
				EventType:        "heartbeat",
				OrgId:            claims.OrgID,
				PayloadJson:      "{}",
				EmittedAtEpochMs: ts.UnixMilli(),
			}); err != nil {
				return err
			}
		}
	}
}

type wireDetectionJSON struct {
	Left       float32 `json:"left"`
	Top        float32 `json:"top"`
	Right      float32 `json:"right"`
	Bottom     float32 `json:"bottom"`
	ClassID    int32   `json:"classId"`
	Label      string  `json:"label"`
	Confidence float32 `json:"confidence"`
}

func marshalDetectionBoxes(boxes []*edgemeshv1.DetectionBox) []byte {
	if len(boxes) == 0 {
		return []byte("[]")
	}
	out := make([]wireDetectionJSON, 0, len(boxes))
	for _, b := range boxes {
		out = append(out, wireDetectionJSON{
			Left:       b.GetLeft(),
			Top:        b.GetTop(),
			Right:      b.GetRight(),
			Bottom:     b.GetBottom(),
			ClassID:    b.GetClassId(),
			Label:      b.GetLabel(),
			Confidence: b.GetConfidence(),
		})
	}
	encoded, err := json.Marshal(out)
	if err != nil {
		return []byte("[]")
	}
	return encoded
}

func unmarshalDetectionBoxes(raw []byte) []*edgemeshv1.DetectionBox {
	if len(raw) == 0 {
		return nil
	}
	var parsed []wireDetectionJSON
	if err := json.Unmarshal(raw, &parsed); err != nil {
		return nil
	}
	out := make([]*edgemeshv1.DetectionBox, 0, len(parsed))
	for _, b := range parsed {
		out = append(out, &edgemeshv1.DetectionBox{
			Left:       b.Left,
			Top:        b.Top,
			Right:      b.Right,
			Bottom:     b.Bottom,
			ClassId:    b.ClassID,
			Label:      b.Label,
			Confidence: b.Confidence,
		})
	}
	return out
}

func isValidDomainPack(pack string) bool {
	return pack == "LOGISTICS" || pack == "SAFETY" || pack == "FACILITY"
}

func isValidRoutingDecision(decision string) bool {
	return decision == "LOCAL_RESOLVED" || decision == "CLOUD_ESCALATED" || decision == "DISCARDED"
}

func clampUnitFloat(v float32) float32 {
	if v < 0 {
		return 0
	}
	if v > 1 {
		return 1
	}
	return v
}

func sanitizeOrgForKey(orgID string) string {
	var b strings.Builder
	for _, r := range strings.TrimSpace(orgID) {
		if (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z') || (r >= '0' && r <= '9') || r == '-' || r == '_' {
			b.WriteRune(r)
		}
	}
	return b.String()
}
