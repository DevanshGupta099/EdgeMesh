package bus

import (
	"context"
	"encoding/json"
	"fmt"
	"log/slog"
	"sync"
	"time"

	"github.com/nats-io/nats.go"
	"github.com/nats-io/nats.go/jetstream"
)

const (
	SubjectInspectionSynced    = "edge.inspection.synced"
	SubjectEscalationRequested = "edge.escalation.requested"
	SubjectEscalationCompleted = "edge.escalation.completed"
	SubjectTelemetryBatch      = "edge.telemetry.batch"
	SubjectDriftAlert          = "mlops.drift.alert"
)

// InspectionSyncedEvent is published on every newly ingested inspection (local or escalated).
type InspectionSyncedEvent struct {
	EventID              string  `json:"event_id"`
	OrgID                string  `json:"org_id"`
	InspectionID         string  `json:"inspection_id"`
	ClientIdempotencyKey string  `json:"client_idempotency_key"`
	DeviceID             string  `json:"device_id"`
	DomainPack           string  `json:"domain_pack"`
	ModelVersion         string  `json:"model_version"`
	RoutingDecision      string  `json:"routing_decision"`
	TopConfidence        float32 `json:"top_confidence"`
	CropObjectKey        string  `json:"crop_object_key,omitempty"`
	SyncedAtEpochMs      int64   `json:"synced_at_epoch_ms"`
}

// EscalationRequestedEvent triggers the Python multimodal VLM worker via JetStream pull consumer.
type EscalationRequestedEvent struct {
	EventID              string  `json:"event_id"`
	OrgID                string  `json:"org_id"`
	InspectionID         string  `json:"inspection_id"`
	ClientIdempotencyKey string  `json:"client_idempotency_key"`
	DeviceID             string  `json:"device_id"`
	DomainPack           string  `json:"domain_pack"`
	ModelVersion         string  `json:"model_version"`
	TopConfidence        float32 `json:"top_confidence"`
	CropObjectKey        string  `json:"crop_object_key"`
	DetectionsJSON       string  `json:"detections_json"`
	SyncedAtEpochMs      int64   `json:"synced_at_epoch_ms"`
}

// TelemetryBatchEvent carries a device telemetry rollup onto the telemetry stream.
type TelemetryBatchEvent struct {
	OrgID           string `json:"org_id"`
	DeviceID        string `json:"device_id"`
	SampleCount     int    `json:"sample_count"`
	IngestedEpochMs int64  `json:"ingested_epoch_ms"`
}

// LiveUpdateEvent represents an org-scoped real-time message streamed via WatchOrgUpdates.
type LiveUpdateEvent struct {
	EventID         string
	EventType       string
	OrgID           string
	PayloadJSON     string
	EmittedAtMillis int64
}

// EventPublisher abstracts NATS JetStream publishing and live org-scoped subscriptions.
type EventPublisher interface {
	PublishInspectionSynced(ctx context.Context, ev InspectionSyncedEvent) error
	PublishEscalationRequested(ctx context.Context, ev EscalationRequestedEvent) error
	PublishTelemetryBatch(ctx context.Context, ev TelemetryBatchEvent) error
	SubscribeOrgUpdates(ctx context.Context, orgID string) (<-chan LiveUpdateEvent, func(), error)
	Ping() error
	Close()
}

// JetStreamBus connects to NATS JetStream and manages durable EdgeMesh streams.
type JetStreamBus struct {
	nc     *nats.Conn
	js     jetstream.JetStream
	logger *slog.Logger
}

// NewJetStreamBus connects to NATS and idempotently provisions all 4 canonical JetStream streams.
func NewJetStreamBus(ctx context.Context, natsURL string, logger *slog.Logger) (*JetStreamBus, error) {
	nc, err := nats.Connect(
		natsURL,
		nats.Name("edgemesh-gateway-go"),
		nats.MaxReconnects(-1),
		nats.ReconnectWait(2*time.Second),
	)
	if err != nil {
		return nil, fmt.Errorf("connect nats: %w", err)
	}

	js, err := jetstream.New(nc)
	if err != nil {
		nc.Close()
		return nil, fmt.Errorf("init jetstream: %w", err)
	}

	b := &JetStreamBus{nc: nc, js: js, logger: logger}
	if err := b.ensureStreams(ctx); err != nil {
		nc.Close()
		return nil, err
	}
	return b, nil
}

func (b *JetStreamBus) ensureStreams(ctx context.Context) error {
	configs := []jetstream.StreamConfig{
		{
			Name:        "EDGE_INSPECTIONS",
			Description: "Synced mobile inspection metadata (local-resolved & escalated)",
			Subjects:    []string{SubjectInspectionSynced},
			Storage:     jetstream.FileStorage,
			Retention:   jetstream.LimitsPolicy,
			MaxAge:      7 * 24 * time.Hour,
			Duplicates:  24 * time.Hour,
		},
		{
			Name:        "EDGE_ESCALATIONS",
			Description: "Ambiguous edge crops queued for cloud multimodal VLM escalation",
			Subjects:    []string{SubjectEscalationRequested, SubjectEscalationCompleted},
			Storage:     jetstream.FileStorage,
			Retention:   jetstream.LimitsPolicy,
			MaxAge:      7 * 24 * time.Hour,
			Duplicates:  24 * time.Hour,
		},
		{
			Name:        "EDGE_TELEMETRY",
			Description: "Edge hardware telemetry batches (latency, FPS, RAM, thermal)",
			Subjects:    []string{SubjectTelemetryBatch},
			Storage:     jetstream.FileStorage,
			Retention:   jetstream.LimitsPolicy,
			MaxAge:      3 * 24 * time.Hour,
			Duplicates:  2 * time.Hour,
		},
		{
			Name:        "MLOPS_ALERTS",
			Description: "Automated rolling PSI / KS-test confidence drift alerts",
			Subjects:    []string{SubjectDriftAlert},
			Storage:     jetstream.FileStorage,
			Retention:   jetstream.LimitsPolicy,
			MaxAge:      14 * 24 * time.Hour,
			Duplicates:  24 * time.Hour,
		},
	}

	for _, cfg := range configs {
		if _, err := b.js.CreateOrUpdateStream(ctx, cfg); err != nil {
			return fmt.Errorf("ensure jetstream stream %s: %w", cfg.Name, err)
		}
	}
	return nil
}

func (b *JetStreamBus) PublishInspectionSynced(ctx context.Context, ev InspectionSyncedEvent) error {
	payload, err := json.Marshal(ev)
	if err != nil {
		return err
	}
	msgID := "insp:" + ev.ClientIdempotencyKey
	_, err = b.js.Publish(ctx, SubjectInspectionSynced, payload, jetstream.WithMsgID(msgID))
	return err
}

func (b *JetStreamBus) PublishEscalationRequested(ctx context.Context, ev EscalationRequestedEvent) error {
	payload, err := json.Marshal(ev)
	if err != nil {
		return err
	}
	msgID := "esc:" + ev.ClientIdempotencyKey
	_, err = b.js.Publish(ctx, SubjectEscalationRequested, payload, jetstream.WithMsgID(msgID))
	return err
}

func (b *JetStreamBus) PublishTelemetryBatch(ctx context.Context, ev TelemetryBatchEvent) error {
	payload, err := json.Marshal(ev)
	if err != nil {
		return err
	}
	msgID := fmt.Sprintf("tel:%s:%d", ev.DeviceID, ev.IngestedEpochMs)
	_, err = b.js.Publish(ctx, SubjectTelemetryBatch, payload, jetstream.WithMsgID(msgID))
	return err
}

// SubscribeOrgUpdates streams real-time inspection, escalation, and drift events filtered strictly to orgID.
func (b *JetStreamBus) SubscribeOrgUpdates(ctx context.Context, orgID string) (<-chan LiveUpdateEvent, func(), error) {
	out := make(chan LiveUpdateEvent, 64)
	subjects := []string{
		SubjectInspectionSynced,
		SubjectEscalationCompleted,
		SubjectDriftAlert,
	}

	var subs []*nats.Subscription
	handler := func(msg *nats.Msg) {
		var envelope struct {
			EventID string `json:"event_id"`
			OrgID   string `json:"org_id"`
		}
		if err := json.Unmarshal(msg.Data, &envelope); err != nil {
			return
		}
		// Strict server-side multi-tenant isolation: never emit another tenant's events.
		if envelope.OrgID != orgID {
			return
		}
		eventID := envelope.EventID
		if eventID == "" {
			eventID = fmt.Sprintf("%s-%d", msg.Subject, time.Now().UTC().UnixNano())
		}
		ev := LiveUpdateEvent{
			EventID:         eventID,
			EventType:       msg.Subject,
			OrgID:           orgID,
			PayloadJSON:     string(msg.Data),
			EmittedAtMillis: time.Now().UTC().UnixMilli(),
		}
		select {
		case out <- ev:
		default:
			// Backpressure guard: drop oldest/overflow event for slow browser tab instead of blocking NATS.
			if b.logger != nil {
				b.logger.Warn("WatchOrgUpdates slow consumer dropped event", "org_id", orgID, "subject", msg.Subject)
			}
		}
	}

	for _, subj := range subjects {
		sub, err := b.nc.Subscribe(subj, handler)
		if err != nil {
			for _, existing := range subs {
				_ = existing.Unsubscribe()
			}
			close(out)
			return nil, nil, fmt.Errorf("subscribe %s: %w", subj, err)
		}
		subs = append(subs, sub)
	}

	var once sync.Once
	cleanup := func() {
		once.Do(func() {
			for _, sub := range subs {
				_ = sub.Unsubscribe()
			}
		})
	}

	go func() {
		<-ctx.Done()
		cleanup()
	}()

	return out, cleanup, nil
}

func (b *JetStreamBus) Ping() error {
	if !b.nc.IsConnected() {
		return fmt.Errorf("nats status: %s", b.nc.Status().String())
	}
	return nil
}

func (b *JetStreamBus) Close() {
	if b.nc != nil {
		_ = b.nc.Drain()
	}
}
