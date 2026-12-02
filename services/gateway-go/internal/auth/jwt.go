package auth

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/golang-jwt/jwt/v5"
	"golang.org/x/crypto/bcrypt"
)

const (
	RoleInspector  = "INSPECTOR"
	RoleMLEngineer = "ML_ENGINEER"
	RoleOrgAdmin   = "ORG_ADMIN"

	SandboxSessionPrefix = "em-sandbox-"
)

// Claims represents the verified multi-tenant identity extracted strictly from a signed JWT.
type Claims struct {
	UserID string `json:"uid"`
	OrgID  string `json:"org_id"`
	Email  string `json:"email"`
	Role   string `json:"role"`
	jwt.RegisteredClaims
}

type contextKey struct{}

// WithClaims stores verified JWT claims in ctx.
func WithClaims(ctx context.Context, claims *Claims) context.Context {
	return context.WithValue(ctx, contextKey{}, claims)
}

// ClaimsFromContext retrieves verified JWT claims from ctx.
func ClaimsFromContext(ctx context.Context) (*Claims, bool) {
	claims, ok := ctx.Value(contextKey{}).(*Claims)
	return claims, ok && claims != nil
}

// HasRole checks whether claims carries one of the permitted RBAC roles.
func (c *Claims) HasRole(allowed ...string) bool {
	if c == nil {
		return false
	}
	for _, role := range allowed {
		if c.Role == role {
			return true
		}
	}
	return false
}

// IsValidRole returns true for recognized EdgeMesh RBAC roles.
func IsValidRole(role string) bool {
	switch role {
	case RoleInspector, RoleMLEngineer, RoleOrgAdmin:
		return true
	default:
		return false
	}
}

// TokenManager signs and validates HS256 JWT tokens.
type TokenManager struct {
	secret []byte
	issuer string
	ttl    time.Duration
	nowFn  func() time.Time
}

// NewTokenManager constructs a TokenManager using an HMAC-SHA256 secret.
func NewTokenManager(secret, issuer string, ttl time.Duration) *TokenManager {
	return &TokenManager{
		secret: []byte(secret),
		issuer: issuer,
		ttl:    ttl,
		nowFn:  time.Now,
	}
}

// Issue creates a signed JWT for the given user identity and returns (token, expiresAt).
func (tm *TokenManager) Issue(userID, orgID, email, role string) (string, time.Time, error) {
	if userID == "" || orgID == "" || email == "" || !IsValidRole(role) {
		return "", time.Time{}, errors.New("invalid claims for token issuance")
	}
	now := tm.nowFn().UTC()
	exp := now.Add(tm.ttl)
	claims := Claims{
		UserID: userID,
		OrgID:  orgID,
		Email:  email,
		Role:   role,
		RegisteredClaims: jwt.RegisteredClaims{
			Issuer:    tm.issuer,
			Subject:   userID,
			IssuedAt:  jwt.NewNumericDate(now),
			ExpiresAt: jwt.NewNumericDate(exp),
		},
	}
	token := jwt.NewWithClaims(jwt.SigningMethodHS256, claims)
	signed, err := token.SignedString(tm.secret)
	if err != nil {
		return "", time.Time{}, fmt.Errorf("sign jwt: %w", err)
	}
	return signed, exp, nil
}

// Verify parses and validates an HS256 Bearer JWT and rejects sandbox markers.
func (tm *TokenManager) Verify(rawToken string) (*Claims, error) {
	trimmed := strings.TrimSpace(rawToken)
	if trimmed == "" {
		return nil, errors.New("missing bearer token")
	}
	if strings.HasPrefix(trimmed, SandboxSessionPrefix) {
		return nil, errors.New("local sandbox marker is not a valid gateway JWT")
	}

	parsed, err := jwt.ParseWithClaims(
		trimmed,
		&Claims{},
		func(t *jwt.Token) (any, error) {
			if _, ok := t.Method.(*jwt.SigningMethodHMAC); !ok {
				return nil, fmt.Errorf("unexpected signing method: %v", t.Header["alg"])
			}
			return tm.secret, nil
		},
		jwt.WithIssuer(tm.issuer),
		jwt.WithTimeFunc(tm.nowFn),
	)
	if err != nil {
		return nil, fmt.Errorf("invalid token: %w", err)
	}
	claims, ok := parsed.Claims.(*Claims)
	if !ok || !parsed.Valid || claims.OrgID == "" || claims.UserID == "" || !IsValidRole(claims.Role) {
		return nil, errors.New("incomplete or invalid JWT claims")
	}
	return claims, nil
}

// HashPassword produces a bcrypt digest compatible with pgcrypto crypt(..., gen_salt('bf')).
func HashPassword(password string) (string, error) {
	hashed, err := bcrypt.GenerateFromPassword([]byte(password), bcrypt.DefaultCost)
	if err != nil {
		return "", err
	}
	return string(hashed), nil
}

// CheckPassword verifies a plaintext password against a bcrypt digest.
func CheckPassword(hash, password string) error {
	return bcrypt.CompareHashAndPassword([]byte(hash), []byte(password))
}
