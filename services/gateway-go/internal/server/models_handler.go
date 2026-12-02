package server

import (
	"context"
	"encoding/hex"
	"errors"
	"fmt"
	"strings"

	"connectrpc.com/connect"
	edgemeshv1 "github.com/DevanshGupta099/EdgeMesh/services/gateway-go/gen/edgemesh/v1"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/auth"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/canary"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/repo"
)

// ModelRegistryServer implements edgemesh.v1.ModelRegistryService.
type ModelRegistryServer struct {
	store repo.Store
}

func NewModelRegistryServer(store repo.Store) *ModelRegistryServer {
	return &ModelRegistryServer{store: store}
}

func (s *ModelRegistryServer) CheckModelUpdate(
	ctx context.Context,
	req *connect.Request[edgemeshv1.CheckModelUpdateRequest],
) (*connect.Response[edgemeshv1.CheckModelUpdateResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}

	pack := strings.ToUpper(strings.TrimSpace(req.Msg.GetDomainPack()))
	if !isValidDomainPack(pack) {
		return nil, connect.NewError(connect.CodeInvalidArgument, fmt.Errorf("invalid domain_pack: %s", req.Msg.GetDomainPack()))
	}

	deviceID := strings.TrimSpace(req.Msg.GetDeviceId())
	currentSemver := strings.TrimSpace(req.Msg.GetCurrentSemver())
	if deviceID != "" {
		_ = s.store.UpsertDevice(ctx, claims.OrgID, deviceID, "ANDROID", req.Msg.GetActiveDelegate(), currentSemver)
	}

	candidate, err := s.store.GetActiveModelCandidate(ctx, claims.OrgID, pack)
	if errors.Is(err, repo.ErrNotFound) {
		return connect.NewResponse(&edgemeshv1.CheckModelUpdateResponse{UpdateAvailable: false}), nil
	}
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("lookup model candidate: %w", err))
	}

	if candidate.Semver == currentSemver {
		return connect.NewResponse(&edgemeshv1.CheckModelUpdateResponse{UpdateAvailable: false}), nil
	}

	if !canary.IsEligible(claims.OrgID, deviceID, candidate.Semver, int(candidate.CanaryCohortPercent)) {
		return connect.NewResponse(&edgemeshv1.CheckModelUpdateResponse{UpdateAvailable: false}), nil
	}

	return connect.NewResponse(&edgemeshv1.CheckModelUpdateResponse{
		UpdateAvailable: true,
		Manifest:        toProtoModelManifest(*candidate),
	}), nil
}

func (s *ModelRegistryServer) ListModelVersions(
	ctx context.Context,
	req *connect.Request[edgemeshv1.ListModelVersionsRequest],
) (*connect.Response[edgemeshv1.ListModelVersionsResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}

	var packFilter *string
	if req.Msg.DomainPack != nil && strings.TrimSpace(*req.Msg.DomainPack) != "" {
		upper := strings.ToUpper(strings.TrimSpace(*req.Msg.DomainPack))
		if !isValidDomainPack(upper) {
			return nil, connect.NewError(connect.CodeInvalidArgument, fmt.Errorf("invalid domain_pack: %s", upper))
		}
		packFilter = &upper
	}

	rows, err := s.store.ListModelVersions(ctx, claims.OrgID, packFilter)
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("list model versions: %w", err))
	}

	models := make([]*edgemeshv1.ModelManifest, 0, len(rows))
	for _, r := range rows {
		models = append(models, toProtoModelManifest(r))
	}
	return connect.NewResponse(&edgemeshv1.ListModelVersionsResponse{Models: models}), nil
}

func (s *ModelRegistryServer) PublishModelVersion(
	ctx context.Context,
	req *connect.Request[edgemeshv1.PublishModelVersionRequest],
) (*connect.Response[edgemeshv1.PublishModelVersionResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}
	if !claims.HasRole(auth.RoleMLEngineer, auth.RoleOrgAdmin) {
		return nil, connect.NewError(connect.CodePermissionDenied, errors.New("ML_ENGINEER or ORG_ADMIN role required to publish models"))
	}

	pack := strings.ToUpper(strings.TrimSpace(req.Msg.GetDomainPack()))
	if !isValidDomainPack(pack) {
		return nil, connect.NewError(connect.CodeInvalidArgument, fmt.Errorf("invalid domain_pack: %s", req.Msg.GetDomainPack()))
	}
	semver := strings.TrimSpace(req.Msg.GetSemver())
	sha := strings.ToLower(strings.TrimSpace(req.Msg.GetSha256Hash()))
	downloadURL := strings.TrimSpace(req.Msg.GetDownloadUrl())
	if semver == "" || downloadURL == "" || !isValidSha256Hex(sha) {
		return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("valid semver, 64-char sha256_hash, and download_url are required"))
	}
	if req.Msg.GetFileSizeBytes() <= 0 {
		return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("file_size_bytes must be positive"))
	}

	quant := strings.ToUpper(strings.TrimSpace(req.Msg.GetQuantizationType()))
	if quant == "" {
		quant = "INT8"
	}
	id := strings.TrimSpace(req.Msg.GetId())
	if id == "" {
		id = fmt.Sprintf("%s-%s-%s", strings.ToLower(pack), semver, strings.ToLower(quant))
	}

	canaryPct := req.Msg.GetCanaryCohortPercent()
	if canaryPct < 0 || canaryPct > 100 {
		return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("canary_cohort_percent must be between 0 and 100"))
	}
	status := "STAGING"
	if canaryPct == 100 {
		status = "ACTIVE"
	} else if canaryPct > 0 {
		status = "CANARY"
	}

	row, err := s.store.PublishModelVersion(ctx, repo.PublishModelInput{
		ID:                  id,
		OrgID:               claims.OrgID,
		DomainPack:          pack,
		Semver:              semver,
		QuantizationType:    quant,
		FileSizeBytes:       req.Msg.GetFileSizeBytes(),
		Sha256Hash:          sha,
		DownloadURL:         downloadURL,
		CanaryCohortPercent: canaryPct,
		Status:              status,
		BenchmarkMapScore:   req.Msg.BenchmarkMapScore,
	})
	if errors.Is(err, repo.ErrConflict) {
		return nil, connect.NewError(connect.CodeAlreadyExists, fmt.Errorf("model version already exists: %s (%s %s)", id, pack, semver))
	}
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("publish model version: %w", err))
	}

	return connect.NewResponse(&edgemeshv1.PublishModelVersionResponse{
		Model: toProtoModelManifest(*row),
	}), nil
}

func (s *ModelRegistryServer) UpdateRolloutPolicy(
	ctx context.Context,
	req *connect.Request[edgemeshv1.UpdateRolloutPolicyRequest],
) (*connect.Response[edgemeshv1.UpdateRolloutPolicyResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}
	if !claims.HasRole(auth.RoleMLEngineer, auth.RoleOrgAdmin) {
		return nil, connect.NewError(connect.CodePermissionDenied, errors.New("ML_ENGINEER or ORG_ADMIN role required to modify rollout policy"))
	}

	modelID := strings.TrimSpace(req.Msg.GetModelId())
	if modelID == "" {
		return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("model_id is required"))
	}
	pct := req.Msg.GetCanaryCohortPercent()
	if !req.Msg.GetRollback() && (pct < 0 || pct > 100) {
		return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("canary_cohort_percent must be between 0 and 100"))
	}

	row, err := s.store.UpdateRolloutPolicy(ctx, claims.OrgID, modelID, pct, req.Msg.GetRollback())
	if errors.Is(err, repo.ErrNotFound) {
		return nil, connect.NewError(connect.CodeNotFound, fmt.Errorf("model %q not found", modelID))
	}
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("update rollout policy: %w", err))
	}

	return connect.NewResponse(&edgemeshv1.UpdateRolloutPolicyResponse{
		Model: toProtoModelManifest(*row),
	}), nil
}

func toProtoModelManifest(row repo.ModelVersionRow) *edgemeshv1.ModelManifest {
	return &edgemeshv1.ModelManifest{
		Id:                  row.ID,
		DomainPack:          row.DomainPack,
		Semver:              row.Semver,
		QuantizationType:    row.QuantizationType,
		FileSizeBytes:       row.FileSizeBytes,
		Sha256Hash:          row.Sha256Hash,
		DownloadUrl:         row.DownloadURL,
		CanaryCohortPercent: row.CanaryCohortPercent,
		Status:              row.Status,
		BenchmarkMapScore:   row.BenchmarkMapScore,
		CreatedAtEpochMs:    row.CreatedAt.UnixMilli(),
	}
}

func isValidSha256Hex(raw string) bool {
	if len(raw) != 64 {
		return false
	}
	_, err := hex.DecodeString(raw)
	return err == nil
}
