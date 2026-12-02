package server

import (
	"context"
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
)

const maxTelemetrySamplesPerBatch = 500

// TelemetryServer implements edgemesh.v1.TelemetryService.
type TelemetryServer struct {
	store   repo.Store
	bus     bus.EventPublisher
	metrics *Metrics
	logger  *slog.Logger
}

func NewTelemetryServer(
	store repo.Store,
	eventBus bus.EventPublisher,
	metrics *Metrics,
	logger *slog.Logger,
) *TelemetryServer {
	return &TelemetryServer{
		store:   store,
		bus:     eventBus,
		metrics: metrics,
		logger:  logger,
	}
}

func (s *TelemetryServer) IngestTelemetryBatch(
	ctx context.Context,
	req *connect.Request[edgemeshv1.IngestTelemetryBatchRequest],
) (*connect.Response[edgemeshv1.IngestTelemetryBatchResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}

	rawSamples := req.Msg.GetSamples()
	if len(rawSamples) > maxTelemetrySamplesPerBatch {
		return nil, connect.NewError(connect.CodeInvalidArgument, fmt.Errorf("max %d telemetry samples per batch", maxTelemetrySamplesPerBatch))
	}

	deviceID := strings.TrimSpace(req.Msg.GetDeviceId())
	if deviceID == "" {
		deviceID = "unknown-device"
	}

	now := time.Now().UTC()
	inputs := make([]repo.TelemetrySampleInput, 0, len(rawSamples))
	for _, sample := range rawSamples {
		captured := now
		if sample.GetCapturedAtEpochMs() > 0 {
			captured = time.UnixMilli(sample.GetCapturedAtEpochMs()).UTC()
		}
		thermal := strings.ToUpper(strings.TrimSpace(sample.GetThermalState()))
		if thermal == "" {
			thermal = "NOMINAL"
		}
		delegate := strings.ToUpper(strings.TrimSpace(sample.GetActiveDelegate()))
		if delegate == "" {
			delegate = "CPU"
		}
		inputs = append(inputs, repo.TelemetrySampleInput{
			ThermalState:       thermal,
			ActiveDelegate:     delegate,
			RollingFps:         sample.GetRollingFps(),
			InferenceLatencyMs: sample.GetInferenceLatencyMs(),
			HeapUsedMb:         sample.GetHeapUsedMb(),
			CapturedAtClient:   captured,
		})
	}

	count, err := s.store.InsertTelemetryBatch(ctx, claims.OrgID, deviceID, inputs)
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("insert telemetry batch: %w", err))
	}

	if count > 0 {
		if s.metrics != nil {
			s.metrics.TelemetrySamplesTotal.Add(int64(count))
		}
		if s.bus != nil {
			if err := s.bus.PublishTelemetryBatch(ctx, bus.TelemetryBatchEvent{
				OrgID:           claims.OrgID,
				DeviceID:        deviceID,
				SampleCount:     int(count),
				IngestedEpochMs: now.UnixMilli(),
			}); err != nil && s.logger != nil {
				s.logger.Warn("failed to publish edge.telemetry.batch", "device_id", deviceID, "err", err)
			}
		}
	}

	return connect.NewResponse(&edgemeshv1.IngestTelemetryBatchResponse{
		IngestedCount: count,
	}), nil
}

func (s *TelemetryServer) GetFleetBenchmarks(
	ctx context.Context,
	req *connect.Request[edgemeshv1.GetFleetBenchmarksRequest],
) (*connect.Response[edgemeshv1.GetFleetBenchmarksResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}

	rollups, thermal, activeDevices, err := s.store.GetFleetBenchmarks(
		ctx,
		claims.OrgID,
		req.Msg.DomainPack,
		req.Msg.ModelVersion,
		req.Msg.GetWindowHours(),
	)
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("get fleet benchmarks: %w", err))
	}

	protoRollups := make([]*edgemeshv1.DelegateBenchmarkRollup, 0, len(rollups))
	for _, r := range rollups {
		protoRollups = append(protoRollups, &edgemeshv1.DelegateBenchmarkRollup{
			ActiveDelegate:    r.ActiveDelegate,
			ModelVersion:      r.ModelVersion,
			P50LatencyMs:      r.P50LatencyMs,
			P95LatencyMs:      r.P95LatencyMs,
			AvgFps:            r.AvgFps,
			AvgHeapMb:         r.AvgHeapMb,
			SampleCount:       r.SampleCount,
			ActiveDeviceCount: r.ActiveDeviceCount,
		})
	}

	protoThermal := make([]*edgemeshv1.ThermalStateCount, 0, len(thermal))
	for _, tb := range thermal {
		protoThermal = append(protoThermal, &edgemeshv1.ThermalStateCount{
			ThermalState: tb.ThermalState,
			SampleCount:  tb.SampleCount,
		})
	}

	return connect.NewResponse(&edgemeshv1.GetFleetBenchmarksResponse{
		Rollups:            protoRollups,
		ThermalBreakdown:   protoThermal,
		TotalActiveDevices: activeDevices,
	}), nil
}
