package storage

import (
	"context"
	"errors"
	"fmt"
	"net/url"
	"path"
	"strings"
	"time"

	"github.com/minio/minio-go/v7"
	"github.com/minio/minio-go/v7/pkg/credentials"
)

// CropSigner issues short-lived, org-scoped presigned S3 URLs so binary ROI crops
// upload directly from mobile devices to object storage without touching Go Gateway RAM.
type CropSigner interface {
	PresignCropPut(ctx context.Context, orgID, idempotencyKey, contentType string) (uploadURL, objectKey string, err error)
	PresignCropGet(ctx context.Context, orgID, objectKey string) (signedURL string, err error)
	Ping(ctx context.Context) error
}

// S3Client wraps an internal client (for health checks inside Docker) and a public
// offline SigV4 signing client (configured with explicit Region so presigned URLs carry
// the exact public Host header expected by Android Emulator / Web browsers).
type S3Client struct {
	internalClient *minio.Client
	presignClient  *minio.Client
	cropsBucket    string
	presignTTL     time.Duration
}

// NewS3Client builds dual MinIO/Silo clients for internal probes and public SigV4 presigning.
func NewS3Client(
	internalEndpoint string,
	publicEndpoint string,
	accessKey string,
	secretKey string,
	cropsBucket string,
	region string,
	presignTTL time.Duration,
) (*S3Client, error) {
	if region == "" {
		region = "us-east-1"
	}
	if presignTTL <= 0 {
		presignTTL = 5 * time.Minute
	}

	intHost, intSecure, err := parseEndpoint(internalEndpoint)
	if err != nil {
		return nil, fmt.Errorf("parse internal S3 endpoint: %w", err)
	}
	pubHost, pubSecure, err := parseEndpoint(publicEndpoint)
	if err != nil {
		return nil, fmt.Errorf("parse public S3 endpoint: %w", err)
	}

	internalClient, err := minio.New(intHost, &minio.Options{
		Creds:        credentials.NewStaticV4(accessKey, secretKey, ""),
		Secure:       intSecure,
		Region:       region,
		BucketLookup: minio.BucketLookupPath,
	})
	if err != nil {
		return nil, fmt.Errorf("init internal S3 client: %w", err)
	}

	// Explicit Region + BucketLookupPath allows minio-go to compute SigV4 presigned URLs
	// 100% locally without making a network round-trip to publicEndpoint (e.g. 10.0.2.2:9000).
	presignClient, err := minio.New(pubHost, &minio.Options{
		Creds:        credentials.NewStaticV4(accessKey, secretKey, ""),
		Secure:       pubSecure,
		Region:       region,
		BucketLookup: minio.BucketLookupPath,
	})
	if err != nil {
		return nil, fmt.Errorf("init presign S3 client: %w", err)
	}

	return &S3Client{
		internalClient: internalClient,
		presignClient:  presignClient,
		cropsBucket:    cropsBucket,
		presignTTL:     presignTTL,
	}, nil
}

// PresignCropPut returns a 5-minute org-scoped presigned PUT URL and canonical object key.
func (s *S3Client) PresignCropPut(
	ctx context.Context,
	orgID string,
	idempotencyKey string,
	contentType string,
) (string, string, error) {
	safeOrg := sanitizeSegment(orgID)
	safeKey := sanitizeSegment(idempotencyKey)
	if safeOrg == "" || safeKey == "" {
		return "", "", errors.New("org_id and client_idempotency_key are required")
	}

	ext := extensionForContentType(contentType)
	objectKey := path.Join("org_"+safeOrg, "crops", safeKey+ext)

	signed, err := s.presignClient.PresignedPutObject(ctx, s.cropsBucket, objectKey, s.presignTTL)
	if err != nil {
		return "", "", fmt.Errorf("presign put %s: %w", objectKey, err)
	}
	return signed.String(), objectKey, nil
}

// PresignCropGet returns a short-lived GET URL only if objectKey belongs to orgID's prefix.
func (s *S3Client) PresignCropGet(ctx context.Context, orgID, objectKey string) (string, error) {
	safeOrg := sanitizeSegment(orgID)
	expectedPrefix := "org_" + safeOrg + "/"
	cleanKey := strings.TrimPrefix(strings.TrimSpace(objectKey), "/")
	if safeOrg == "" || !strings.HasPrefix(cleanKey, expectedPrefix) {
		return "", errors.New("object key is outside authenticated organization scope")
	}

	signed, err := s.presignClient.PresignedGetObject(ctx, s.cropsBucket, cleanKey, s.presignTTL, url.Values{})
	if err != nil {
		return "", fmt.Errorf("presign get %s: %w", cleanKey, err)
	}
	return signed.String(), nil
}

// Ping verifies the crops bucket is reachable on the internal Silo/MinIO endpoint.
func (s *S3Client) Ping(ctx context.Context) error {
	exists, err := s.internalClient.BucketExists(ctx, s.cropsBucket)
	if err != nil {
		return err
	}
	if !exists {
		return fmt.Errorf("S3 bucket %q does not exist", s.cropsBucket)
	}
	return nil
}

func parseEndpoint(raw string) (host string, secure bool, err error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return "", false, errors.New("empty endpoint")
	}
	if !strings.Contains(trimmed, "://") {
		return strings.TrimSuffix(trimmed, "/"), false, nil
	}
	u, err := url.Parse(trimmed)
	if err != nil {
		return "", false, err
	}
	if u.Host == "" {
		return "", false, fmt.Errorf("missing host in %q", raw)
	}
	return u.Host, strings.EqualFold(u.Scheme, "https"), nil
}

func sanitizeSegment(in string) string {
	var b strings.Builder
	for _, r := range strings.TrimSpace(in) {
		if (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z') || (r >= '0' && r <= '9') || r == '-' || r == '_' {
			b.WriteRune(r)
		}
	}
	return b.String()
}

func extensionForContentType(contentType string) string {
	lower := strings.ToLower(strings.TrimSpace(contentType))
	switch {
	case strings.Contains(lower, "webp"):
		return ".webp"
	case strings.Contains(lower, "jpeg"), strings.Contains(lower, "jpg"):
		return ".jpg"
	case strings.Contains(lower, "png"):
		return ".png"
	case strings.Contains(lower, "text/plain"):
		return ".txt"
	default:
		return ".webp"
	}
}
