package canary

import (
	"encoding/binary"
	"math/bits"
)

// Sum32 computes the canonical 32-bit MurmurHash3 (x86_32) hash of data with seed.
// Pure-Go implementation with zero external dependencies.
func Sum32(data []byte, seed uint32) uint32 {
	const (
		c1 uint32 = 0xcc9e2d51
		c2 uint32 = 0x1b873593
	)

	h1 := seed
	nblocks := len(data) / 4

	for i := 0; i < nblocks; i++ {
		k1 := binary.LittleEndian.Uint32(data[i*4:])
		k1 *= c1
		k1 = bits.RotateLeft32(k1, 15)
		k1 *= c2

		h1 ^= k1
		h1 = bits.RotateLeft32(h1, 13)
		h1 = h1*5 + 0xe6546b64
	}

	tail := data[nblocks*4:]
	var k1 uint32
	switch len(tail) {
	case 3:
		k1 ^= uint32(tail[2]) << 16
		fallthrough
	case 2:
		k1 ^= uint32(tail[1]) << 8
		fallthrough
	case 1:
		k1 ^= uint32(tail[0])
		k1 *= c1
		k1 = bits.RotateLeft32(k1, 15)
		k1 *= c2
		h1 ^= k1
	}

	h1 ^= uint32(len(data))
	h1 ^= h1 >> 16
	h1 *= 0x85ebca6b
	h1 ^= h1 >> 13
	h1 *= 0xc2b2ae35
	h1 ^= h1 >> 16

	return h1
}

// Bucket maps (orgID, deviceID, semver) deterministically into a stable cohort bucket in [0, 99].
func Bucket(orgID, deviceID, semver string) int {
	key := orgID + ":" + deviceID + ":" + semver
	return int(Sum32([]byte(key), 0) % 100)
}

// IsEligible returns true if the device falls inside the target canary percentage (0..100).
func IsEligible(orgID, deviceID, semver string, rolloutPercent int) bool {
	if rolloutPercent <= 0 {
		return false
	}
	if rolloutPercent >= 100 {
		return true
	}
	return Bucket(orgID, deviceID, semver) < rolloutPercent
}
