package auth

import (
	"context"
	"errors"
	"net/http"
	"strings"

	"connectrpc.com/connect"
)

// AuthInterceptor enforces JWT authentication on both unary and server-streaming ConnectRPC calls,
// skipping explicitly whitelisted public procedures (SignIn, SignUp).
type AuthInterceptor struct {
	tokens           *TokenManager
	publicProcedures map[string]struct{}
}

// NewAuthInterceptor creates a ConnectRPC interceptor validating Authorization: Bearer <jwt>.
func NewAuthInterceptor(tokens *TokenManager, publicProcedures ...string) *AuthInterceptor {
	public := make(map[string]struct{}, len(publicProcedures))
	for _, p := range publicProcedures {
		public[p] = struct{}{}
	}
	return &AuthInterceptor{
		tokens:           tokens,
		publicProcedures: public,
	}
}

func (a *AuthInterceptor) WrapUnary(next connect.UnaryFunc) connect.UnaryFunc {
	return func(ctx context.Context, req connect.AnyRequest) (connect.AnyResponse, error) {
		if _, isPublic := a.publicProcedures[req.Spec().Procedure]; isPublic {
			return next(ctx, req)
		}
		claims, err := a.authenticateHeader(req.Header())
		if err != nil {
			return nil, connect.NewError(connect.CodeUnauthenticated, err)
		}
		return next(WithClaims(ctx, claims), req)
	}
}

func (a *AuthInterceptor) WrapStreamingClient(next connect.StreamingClientFunc) connect.StreamingClientFunc {
	return next
}

func (a *AuthInterceptor) WrapStreamingHandler(next connect.StreamingHandlerFunc) connect.StreamingHandlerFunc {
	return func(ctx context.Context, conn connect.StreamingHandlerConn) error {
		if _, isPublic := a.publicProcedures[conn.Spec().Procedure]; isPublic {
			return next(ctx, conn)
		}
		claims, err := a.authenticateHeader(conn.RequestHeader())
		if err != nil {
			return connect.NewError(connect.CodeUnauthenticated, err)
		}
		return next(WithClaims(ctx, claims), conn)
	}
}

func (a *AuthInterceptor) authenticateHeader(headers http.Header) (*Claims, error) {
	authz := strings.TrimSpace(headers.Get("Authorization"))
	if authz == "" {
		return nil, errors.New("missing Authorization header")
	}
	const prefix = "Bearer "
	if len(authz) <= len(prefix) || !strings.EqualFold(authz[:len(prefix)], prefix) {
		return nil, errors.New("Authorization header must use Bearer scheme")
	}
	rawToken := strings.TrimSpace(authz[len(prefix):])
	return a.tokens.Verify(rawToken)
}
