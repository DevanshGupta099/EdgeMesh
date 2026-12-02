package config

import (
	"fmt"
	"os"
	"strconv"
	"strings"
	"time"
)

// Config holds all runtime settings loaded from environment variables.
type Config struct {
	Port                string
	DatabaseURL         string
	NatsURL             string
	MinioEndpoint       string
	MinioPublicEndpoint string
	MinioAccessKey      string
	MinioSecretKey      string
	MinioCropsBucket    string
	MinioModelsBucket   string
	MinioRegion         string
	JWTSecret           string
	JWTIssuer           string
	JWTTTL              time.Duration
	CORSAllowedOrigins  []string
	ClockSkewThreshold  time.Duration
	PresignTTL          time.Duration
}

// Load reads environment variables with safe local development defaults matching .env.example.
func Load() (Config, error) {
	port := envOrDefault("GATEWAY_PORT", "8080")
	// Render and Cloud Run inject PORT; honor it when GATEWAY_PORT is not explicitly set.
	if os.Getenv("GATEWAY_PORT") == "" && os.Getenv("PORT") != "" {
		port = os.Getenv("PORT")
	}

	ttlMinutes, err := envIntOrDefault("JWT_TTL_MINUTES", 60)
	if err != nil || ttlMinutes <= 0 {
		return Config{}, fmt.Errorf("invalid JWT_TTL_MINUTES: %w", err)
	}

	corsRaw := envOrDefault("CORS_ALLOWED_ORIGINS", "http://localhost:3000,http://127.0.0.1:3000")
	var origins []string
	for _, item := range strings.Split(corsRaw, ",") {
		trimmed := strings.TrimSpace(item)
		if trimmed != "" {
			origins = append(origins, trimmed)
		}
	}

	jwtSecret := envOrDefault("JWT_SECRET", "change-me-in-local-env-minimum-32-chars")
	if len(jwtSecret) < 16 {
		return Config{}, fmt.Errorf("JWT_SECRET must be at least 16 characters")
	}

	minioEndpoint := envOrDefault("MINIO_ENDPOINT", "http://localhost:9000")
	minioPublic := envOrDefault("MINIO_PUBLIC_ENDPOINT", minioEndpoint)

	return Config{
		Port:                port,
		DatabaseURL:         envOrDefault("DATABASE_URL", "postgres://edgemesh:edgemesh_dev_pass@localhost:5432/edgemesh?sslmode=disable"),
		NatsURL:             envOrDefault("NATS_URL", "nats://localhost:4222"),
		MinioEndpoint:       minioEndpoint,
		MinioPublicEndpoint: minioPublic,
		MinioAccessKey:      envOrDefault("MINIO_ROOT_USER", "edgemesh"),
		MinioSecretKey:      envOrDefault("MINIO_ROOT_PASSWORD", "edgemesh_minio_pass"),
		MinioCropsBucket:    envOrDefault("MINIO_CROPS_BUCKET", "edgemesh-crops"),
		MinioModelsBucket:   envOrDefault("MINIO_MODELS_BUCKET", "edgemesh-models"),
		MinioRegion:         envOrDefault("MINIO_REGION", "us-east-1"),
		JWTSecret:           jwtSecret,
		JWTIssuer:           envOrDefault("JWT_ISSUER", "edgemesh-local"),
		JWTTTL:              time.Duration(ttlMinutes) * time.Minute,
		CORSAllowedOrigins:  origins,
		ClockSkewThreshold:  5 * time.Minute,
		PresignTTL:          5 * time.Minute,
	}, nil
}

func envOrDefault(key, fallback string) string {
	if val := strings.TrimSpace(os.Getenv(key)); val != "" {
		return val
	}
	return fallback
}

func envIntOrDefault(key string, fallback int) (int, error) {
	raw := strings.TrimSpace(os.Getenv(key))
	if raw == "" {
		return fallback, nil
	}
	return strconv.Atoi(raw)
}
