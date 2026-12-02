package main

import (
	"context"
	"errors"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"connectrpc.com/connect"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/gen/edgemesh/v1/edgemeshv1connect"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/auth"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/bus"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/config"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/repo"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/server"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/storage"
	"golang.org/x/net/http2"
	"golang.org/x/net/http2/h2c"
)

func main() {
	logger := slog.New(slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo}))
	slog.SetDefault(logger)

	cfg, err := config.Load()
	if err != nil {
		logger.Error("failed to load configuration", "err", err)
		os.Exit(1)
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	store, err := connectPostgresWithRetry(ctx, cfg.DatabaseURL, logger)
	if err != nil {
		logger.Error("postgres initialization failed", "err", err)
		os.Exit(1)
	}
	defer store.Close()

	eventBus, err := connectNatsWithRetry(ctx, cfg.NatsURL, logger)
	if err != nil {
		logger.Error("nats jetstream initialization failed", "err", err)
		os.Exit(1)
	}
	defer eventBus.Close()

	s3Signer, err := storage.NewS3Client(
		cfg.MinioEndpoint,
		cfg.MinioPublicEndpoint,
		cfg.MinioAccessKey,
		cfg.MinioSecretKey,
		cfg.MinioCropsBucket,
		cfg.MinioRegion,
		cfg.PresignTTL,
	)
	if err != nil {
		logger.Error("s3 signer initialization failed", "err", err)
		os.Exit(1)
	}

	tokenManager := auth.NewTokenManager(cfg.JWTSecret, cfg.JWTIssuer, cfg.JWTTTL)
	authInterceptor := auth.NewAuthInterceptor(
		tokenManager,
		edgemeshv1connect.ControlPlaneServiceSignInProcedure,
		edgemeshv1connect.ControlPlaneServiceSignUpProcedure,
	)
	opts := connect.WithInterceptors(authInterceptor)
	metrics := &server.Metrics{}

	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", server.HealthHandler(store, eventBus, s3Signer))
	mux.HandleFunc("GET /metrics", metrics.Handler())

	syncPath, syncHandler := edgemeshv1connect.NewSyncServiceHandler(
		server.NewSyncServer(store, eventBus, s3Signer, metrics, cfg.ClockSkewThreshold, logger),
		opts,
	)
	mux.Handle(syncPath, syncHandler)

	modelsPath, modelsHandler := edgemeshv1connect.NewModelRegistryServiceHandler(
		server.NewModelRegistryServer(store),
		opts,
	)
	mux.Handle(modelsPath, modelsHandler)

	telPath, telHandler := edgemeshv1connect.NewTelemetryServiceHandler(
		server.NewTelemetryServer(store, eventBus, metrics, logger),
		opts,
	)
	mux.Handle(telPath, telHandler)

	cpPath, cpHandler := edgemeshv1connect.NewControlPlaneServiceHandler(
		server.NewControlPlaneServer(store, tokenManager, s3Signer),
		opts,
	)
	mux.Handle(cpPath, cpHandler)

	muxWithMiddleware := server.CORSMiddleware(
		cfg.CORSAllowedOrigins,
		server.RequestLogger(logger, metrics, mux),
	)
	handler := h2c.NewHandler(muxWithMiddleware, &http2.Server{})

	httpServer := &http.Server{
		Addr:              ":" + cfg.Port,
		Handler:           handler,
		ReadHeaderTimeout: 10 * time.Second,
	}

	go func() {
		logger.Info("EdgeMesh Go Core Gateway listening",
			"port", cfg.Port,
			"minio_public_endpoint", cfg.MinioPublicEndpoint,
		)
		if err := httpServer.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			logger.Error("http server error", "err", err)
			stop()
		}
	}()

	<-ctx.Done()
	logger.Info("shutting down EdgeMesh gateway gracefully...")
	shutdownCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	if err := httpServer.Shutdown(shutdownCtx); err != nil {
		logger.Warn("graceful shutdown error", "err", err)
	}
}

func connectPostgresWithRetry(ctx context.Context, databaseURL string, logger *slog.Logger) (*repo.PostgresStore, error) {
	var lastErr error
	for attempt := 1; attempt <= 10; attempt++ {
		store, err := repo.NewPostgresStore(ctx, databaseURL)
		if err == nil {
			logger.Info("connected to PostgreSQL + pgvector")
			return store, nil
		}
		lastErr = err
		logger.Warn("waiting for postgres...", "attempt", attempt, "err", err)
		select {
		case <-ctx.Done():
			return nil, ctx.Err()
		case <-time.After(2 * time.Second):
		}
	}
	return nil, lastErr
}

func connectNatsWithRetry(ctx context.Context, natsURL string, logger *slog.Logger) (*bus.JetStreamBus, error) {
	var lastErr error
	for attempt := 1; attempt <= 10; attempt++ {
		eventBus, err := bus.NewJetStreamBus(ctx, natsURL, logger)
		if err == nil {
			logger.Info("connected to NATS JetStream and ensured 4 streams")
			return eventBus, nil
		}
		lastErr = err
		logger.Warn("waiting for nats jetstream...", "attempt", attempt, "err", err)
		select {
		case <-ctx.Done():
			return nil, ctx.Err()
		case <-time.After(2 * time.Second):
		}
	}
	return nil, lastErr
}
