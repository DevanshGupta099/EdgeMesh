package canary

import (
	"fmt"
	"testing"
)

func TestMurmurHash3CanonicalVectors(t *testing.T) {
	cases := []struct {
		input string
		seed  uint32
		want  uint32
	}{
		{"", 0, 0x00000000},
		{"", 1, 0x514e28b7},
		{"hello", 0, 0x248bfa47},
		{"The quick brown fox jumps over the lazy dog", 0, 0x2e4ff723},
	}
	for _, tc := range cases {
		got := Sum32([]byte(tc.input), tc.seed)
		if got != tc.want {
			t.Fatalf("Sum32(%q, %d) = 0x%08x, want 0x%08x", tc.input, tc.seed, got, tc.want)
		}
	}
}

func TestCanaryCohortDeterministicAndUniform(t *testing.T) {
	// Sticky determinism for a single device
	b1 := Bucket("org-edgemesh-ind", "em-android-001", "v1.1.0")
	b2 := Bucket("org-edgemesh-ind", "em-android-001", "v1.1.0")
	if b1 != b2 {
		t.Fatalf("bucket must be deterministic: %d != %d", b1, b2)
	}
	if b1 < 0 || b1 >= 100 {
		t.Fatalf("bucket out of range [0,99]: %d", b1)
	}

	// Edge percentages
	if IsEligible("org", "dev", "v1.1.0", 0) {
		t.Fatalf("0%% rollout must never be eligible")
	}
	if !IsEligible("org", "dev", "v1.1.0", 100) {
		t.Fatalf("100%% rollout must always be eligible")
	}

	// Uniformity sanity check across 1,000 devices at 20% canary
	eligible := 0
	const total = 1000
	for i := 0; i < total; i++ {
		if IsEligible("org-edgemesh-ind", fmt.Sprintf("em-device-%04d", i), "v1.1.0", 20) {
			eligible++
		}
	}
	if eligible < 150 || eligible > 250 {
		t.Fatalf("expected ~200/1000 devices in 20%% canary cohort, got %d", eligible)
	}
}
