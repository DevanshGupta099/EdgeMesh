package server

import (
	"context"
	"errors"
	"fmt"
	"strconv"
	"strings"

	"connectrpc.com/connect"
	edgemeshv1 "github.com/DevanshGupta099/EdgeMesh/services/gateway-go/gen/edgemesh/v1"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/auth"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/repo"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/storage"
)

// ControlPlaneServer implements edgemesh.v1.ControlPlaneService.
type ControlPlaneServer struct {
	store  repo.Store
	tokens *auth.TokenManager
	signer storage.CropSigner
}

func NewControlPlaneServer(
	store repo.Store,
	tokens *auth.TokenManager,
	signer storage.CropSigner,
) *ControlPlaneServer {
	return &ControlPlaneServer{
		store:  store,
		tokens: tokens,
		signer: signer,
	}
}

func (s *ControlPlaneServer) SignIn(
	ctx context.Context,
	req *connect.Request[edgemeshv1.SignInRequest],
) (*connect.Response[edgemeshv1.SignInResponse], error) {
	email := strings.ToLower(strings.TrimSpace(req.Msg.GetEmail()))
	password := req.Msg.GetPassword()
	if email == "" || password == "" {
		return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("email and password are required"))
	}

	user, err := s.store.GetUserByEmail(ctx, email)
	if errors.Is(err, repo.ErrNotFound) {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("invalid email or password"))
	}
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("lookup user: %w", err))
	}

	if req.Msg.OrgId != nil && strings.TrimSpace(*req.Msg.OrgId) != "" && strings.TrimSpace(*req.Msg.OrgId) != user.OrgID {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("invalid email or password"))
	}

	if err := auth.CheckPassword(user.PasswordHash, password); err != nil {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("invalid email or password"))
	}

	token, exp, err := s.tokens.Issue(user.ID, user.OrgID, user.Email, user.Role)
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("issue jwt: %w", err))
	}

	return connect.NewResponse(&edgemeshv1.SignInResponse{
		AccessToken:      token,
		ExpiresAtEpochMs: exp.UnixMilli(),
		User: &edgemeshv1.UserProfile{
			Id:    user.ID,
			OrgId: user.OrgID,
			Email: user.Email,
			Role:  user.Role,
		},
	}), nil
}

func (s *ControlPlaneServer) SignUp(
	ctx context.Context,
	req *connect.Request[edgemeshv1.SignUpRequest],
) (*connect.Response[edgemeshv1.SignUpResponse], error) {
	email := strings.ToLower(strings.TrimSpace(req.Msg.GetEmail()))
	password := req.Msg.GetPassword()
	orgID := strings.TrimSpace(req.Msg.GetOrgId())
	role := strings.ToUpper(strings.TrimSpace(req.Msg.GetRole()))

	if email == "" || !strings.Contains(email, "@") {
		return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("valid email address is required"))
	}
	if len(password) < 6 {
		return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("password must be at least 6 characters"))
	}
	if orgID == "" {
		return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("org_id is required"))
	}

	passwordHash, err := auth.HashPassword(password)
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("hash password: %w", err))
	}

	user, err := s.store.CreateUserAndOrgIfNeeded(ctx, orgID, email, passwordHash, role)
	if errors.Is(err, repo.ErrConflict) {
		return nil, connect.NewError(connect.CodeAlreadyExists, errors.New("account with this email already exists"))
	}
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("create account: %w", err))
	}

	token, exp, err := s.tokens.Issue(user.ID, user.OrgID, user.Email, user.Role)
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("issue jwt: %w", err))
	}

	return connect.NewResponse(&edgemeshv1.SignUpResponse{
		AccessToken:      token,
		ExpiresAtEpochMs: exp.UnixMilli(),
		User: &edgemeshv1.UserProfile{
			Id:    user.ID,
			OrgId: user.OrgID,
			Email: user.Email,
			Role:  user.Role,
		},
	}), nil
}

func (s *ControlPlaneServer) ListInspections(
	ctx context.Context,
	req *connect.Request[edgemeshv1.ListInspectionsRequest],
) (*connect.Response[edgemeshv1.ListInspectionsResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}

	offset := 0
	if req.Msg.PageToken != nil && strings.TrimSpace(*req.Msg.PageToken) != "" {
		parsed, err := strconv.Atoi(strings.TrimSpace(*req.Msg.PageToken))
		if err != nil || parsed < 0 {
			return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("invalid page_token"))
		}
		offset = parsed
	}

	rows, nextToken, totalCount, err := s.store.ListInspections(ctx, repo.ListInspectionsFilter{
		OrgID:             claims.OrgID, // Strict JWT tenant scope
		DomainPack:        req.Msg.DomainPack,
		RoutingDecision:   req.Msg.RoutingDecision,
		HumanReviewStatus: req.Msg.HumanReviewStatus,
		PageSize:          req.Msg.GetPageSize(),
		Offset:            offset,
	})
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("list inspections: %w", err))
	}

	summaries := make([]*edgemeshv1.InspectionSummary, 0, len(rows))
	for _, r := range rows {
		summaries = append(summaries, s.toProtoInspectionSummary(ctx, claims.OrgID, r))
	}

	resp := &edgemeshv1.ListInspectionsResponse{
		Inspections: summaries,
		TotalCount:  totalCount,
	}
	if nextToken != "" {
		resp.NextPageToken = &nextToken
	}
	return connect.NewResponse(resp), nil
}

func (s *ControlPlaneServer) SubmitHumanLabel(
	ctx context.Context,
	req *connect.Request[edgemeshv1.SubmitHumanLabelRequest],
) (*connect.Response[edgemeshv1.SubmitHumanLabelResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}
	if !claims.HasRole(auth.RoleMLEngineer, auth.RoleOrgAdmin) {
		return nil, connect.NewError(connect.CodePermissionDenied, errors.New("ML_ENGINEER or ORG_ADMIN role required to submit Active Learning labels"))
	}

	inspectionID := strings.TrimSpace(req.Msg.GetInspectionId())
	verifiedLabel := strings.TrimSpace(req.Msg.GetVerifiedLabel())
	reviewStatus := strings.ToUpper(strings.TrimSpace(req.Msg.GetHumanReviewStatus()))
	if inspectionID == "" || verifiedLabel == "" {
		return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("inspection_id and verified_label are required"))
	}
	if reviewStatus == "" {
		reviewStatus = "APPROVED"
	}
	if reviewStatus != "PENDING" && reviewStatus != "APPROVED" && reviewStatus != "CORRECTED" {
		return nil, connect.NewError(connect.CodeInvalidArgument, fmt.Errorf("invalid human_review_status: %s", reviewStatus))
	}

	correctedJSON := marshalDetectionBoxes(req.Msg.GetCorrectedBoxes())
	updatedAt, err := s.store.SubmitHumanLabel(
		ctx,
		claims.OrgID,
		inspectionID,
		claims.UserID,
		verifiedLabel,
		reviewStatus,
		correctedJSON,
	)
	if errors.Is(err, repo.ErrNotFound) {
		return nil, connect.NewError(connect.CodeNotFound, fmt.Errorf("inspection %q not found", inspectionID))
	}
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("submit human label: %w", err))
	}

	return connect.NewResponse(&edgemeshv1.SubmitHumanLabelResponse{
		InspectionId:      inspectionID,
		HumanReviewStatus: reviewStatus,
		UpdatedAtEpochMs:  updatedAt.UnixMilli(),
	}), nil
}

func (s *ControlPlaneServer) FindSimilarFailures(
	ctx context.Context,
	req *connect.Request[edgemeshv1.FindSimilarFailuresRequest],
) (*connect.Response[edgemeshv1.FindSimilarFailuresResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}
	inspectionID := strings.TrimSpace(req.Msg.GetInspectionId())
	if inspectionID == "" {
		return nil, connect.NewError(connect.CodeInvalidArgument, errors.New("inspection_id is required"))
	}

	rows, err := s.store.FindSimilarFailures(ctx, claims.OrgID, inspectionID, req.Msg.GetLimit())
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("find similar failures: %w", err))
	}

	matches := make([]*edgemeshv1.SimilarFailureMatch, 0, len(rows))
	for _, r := range rows {
		matches = append(matches, &edgemeshv1.SimilarFailureMatch{
			Inspection:       s.toProtoInspectionSummary(ctx, claims.OrgID, r.Inspection),
			CosineSimilarity: r.CosineSimilarity,
		})
	}
	return connect.NewResponse(&edgemeshv1.FindSimilarFailuresResponse{Matches: matches}), nil
}

func (s *ControlPlaneServer) ListDriftAlerts(
	ctx context.Context,
	req *connect.Request[edgemeshv1.ListDriftAlertsRequest],
) (*connect.Response[edgemeshv1.ListDriftAlertsResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}

	rows, err := s.store.ListDriftAlerts(ctx, claims.OrgID, req.Msg.DomainPack, req.Msg.Status)
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("list drift alerts: %w", err))
	}

	alerts := make([]*edgemeshv1.DriftAlert, 0, len(rows))
	for _, a := range rows {
		alerts = append(alerts, &edgemeshv1.DriftAlert{
			Id:                 a.ID,
			OrgId:              a.OrgID,
			DomainPack:         a.DomainPack,
			ModelVersion:       a.ModelVersion,
			PsiScore:           a.PsiScore,
			BaselineConfidence: a.BaselineConfidence,
			RollingConfidence:  a.RollingConfidence,
			SampleCount:        a.SampleCount,
			Status:             a.Status,
			CreatedAtEpochMs:   a.CreatedAt.UnixMilli(),
		})
	}
	return connect.NewResponse(&edgemeshv1.ListDriftAlertsResponse{Alerts: alerts}), nil
}

func (s *ControlPlaneServer) GetDashboardSummary(
	ctx context.Context,
	req *connect.Request[edgemeshv1.GetDashboardSummaryRequest],
) (*connect.Response[edgemeshv1.GetDashboardSummaryResponse], error) {
	claims, ok := auth.ClaimsFromContext(ctx)
	if !ok {
		return nil, connect.NewError(connect.CodeUnauthenticated, errors.New("missing authenticated context"))
	}

	row, err := s.store.GetDashboardSummary(ctx, claims.OrgID, req.Msg.GetWindowHours())
	if err != nil {
		return nil, connect.NewError(connect.CodeInternal, fmt.Errorf("get dashboard summary: %w", err))
	}

	var edgePct float32
	if row.TotalInspections > 0 {
		edgePct = (float32(row.LocalResolvedCount) * 100.0) / float32(row.TotalInspections)
	}

	return connect.NewResponse(&edgemeshv1.GetDashboardSummaryResponse{
		TotalInspections:    row.TotalInspections,
		LocalResolvedCount:  row.LocalResolvedCount,
		CloudEscalatedCount: row.CloudEscalatedCount,
		EdgeResolvedPercent: edgePct,
		PendingHumanReviews: row.PendingHumanReviews,
		ActiveDeviceCount:   row.ActiveDeviceCount,
		OpenDriftAlertCount: row.OpenDriftAlertCount,
		P95EdgeLatencyMs:    row.P95EdgeLatencyMs,
	}), nil
}

func (s *ControlPlaneServer) toProtoInspectionSummary(
	ctx context.Context,
	orgID string,
	row repo.InspectionRow,
) *edgemeshv1.InspectionSummary {
	summary := &edgemeshv1.InspectionSummary{
		Id:                   row.ID,
		ClientIdempotencyKey: row.ClientIdempotencyKey,
		OrgId:                row.OrgID,
		DeviceId:             row.DeviceID,
		ModelVersion:         row.ModelVersion,
		DomainPack:           row.DomainPack,
		RoutingDecision:      row.RoutingDecision,
		TopConfidence:        row.TopConfidence,
		Detections:           unmarshalDetectionBoxes(row.DetectionsJSON),
		CropObjectKey:        row.CropObjectKey,
		CapturedAtEpochMs:    row.CapturedAtClient.UnixMilli(),
		SyncedAtEpochMs:      row.SyncedAtServer.UnixMilli(),
		DeviceSequenceNum:    row.DeviceSequenceNum,
		ClockSkewFlagged:     row.ClockSkewFlagged,
	}

	if row.CropObjectKey != nil && *row.CropObjectKey != "" && s.signer != nil {
		if signed, err := s.signer.PresignCropGet(ctx, orgID, *row.CropObjectKey); err == nil {
			summary.CropSignedUrl = &signed
		}
	}

	if row.Escalation != nil {
		summary.Escalation = &edgemeshv1.CloudEscalationDetail{
			Provider:          row.Escalation.Provider,
			VerifiedLabel:     row.Escalation.VerifiedLabel,
			SeverityScore:     row.Escalation.SeverityScore,
			RootCauseSummary:  row.Escalation.RootCauseSummary,
			LlmLatencyMs:      row.Escalation.LlmLatencyMs,
			HumanReviewStatus: row.Escalation.HumanReviewStatus,
			CorrectedBoxes:    unmarshalDetectionBoxes(row.Escalation.CorrectedBoxesJSON),
			ReviewedBy:        row.Escalation.ReviewedBy,
			UpdatedAtEpochMs:  row.Escalation.UpdatedAt.UnixMilli(),
		}
	}

	return summary
}
