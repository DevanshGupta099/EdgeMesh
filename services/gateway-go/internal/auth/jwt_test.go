package auth

import (
	"testing"
	"time"
)

func TestTokenIssueVerifyAndRejectTampered(t *testing.T) {
	tm := NewTokenManager("super-secret-dev-key-at-least-32-bytes", "edgemesh-test", 15*time.Minute)
	fixedNow := time.Date(2026, 12, 2, 12, 0, 0, 0, time.UTC)
	tm.nowFn = func() time.Time { return fixedNow }

	tok, exp, err := tm.Issue("user-1", "org-edgemesh-ind", "admin@edgemesh.local", RoleOrgAdmin)
	if err != nil {
		t.Fatalf("Issue failed: %v", err)
	}
	if !exp.Equal(fixedNow.Add(15 * time.Minute)) {
		t.Fatalf("unexpected expiry: got %v", exp)
	}

	claims, err := tm.Verify(tok)
	if err != nil {
		t.Fatalf("Verify failed: %v", err)
	}
	if claims.OrgID != "org-edgemesh-ind" || claims.Role != RoleOrgAdmin || claims.UserID != "user-1" {
		t.Fatalf("unexpected claims: %+v", claims)
	}
	if !claims.HasRole(RoleMLEngineer, RoleOrgAdmin) {
		t.Fatalf("expected HasRole to match ORG_ADMIN")
	}
	if claims.HasRole(RoleInspector) {
		t.Fatalf("expected HasRole to reject non-matching role")
	}

	// Tampered signature rejected
	if _, err := tm.Verify(tok + "corrupt"); err == nil {
		t.Fatalf("expected tampered token verification to fail")
	}

	// Sandbox session marker rejected
	if _, err := tm.Verify(SandboxSessionPrefix + "019ab600-0000-7000-8000-000000000001"); err == nil {
		t.Fatalf("expected sandbox session marker to be rejected")
	}

	// Expired token rejected
	tm.nowFn = func() time.Time { return fixedNow.Add(16 * time.Minute) }
	if _, err := tm.Verify(tok); err == nil {
		t.Fatalf("expected expired token verification to fail")
	}
}

func TestBcryptHashAndVerify(t *testing.T) {
	hash, err := HashPassword("edgemesh-dev-admin")
	if err != nil {
		t.Fatalf("HashPassword failed: %v", err)
	}
	if err := CheckPassword(hash, "edgemesh-dev-admin"); err != nil {
		t.Fatalf("expected valid password to pass: %v", err)
	}
	if err := CheckPassword(hash, "wrong-password"); err == nil {
		t.Fatalf("expected wrong password to fail")
	}
}
