package server

import (
	"context"
	"encoding/json"
	"fmt"
	"log/slog"
	"net/http"
	"strings"
	"sync/atomic"
	"time"

	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/bus"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/repo"
	"github.com/DevanshGupta099/EdgeMesh/services/gateway-go/internal/storage"
)

// Metrics tracks lightweight zero-dependency Prometheus counters scraped at /metrics.
type Metrics struct {
	RequestsTotal             atomic.Int64
	InspectionsIngestedTotal  atomic.Int64
	EscalationsPublishedTotal atomic.Int64
	TelemetrySamplesTotal     atomic.Int64
}

func (m *Metrics) Handler() http.HandlerFunc {
	return func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "text/plain; version=0.0.4; charset=utf-8")
		fmt.Fprintf(w, "# HELP edgemesh_gateway_requests_total Total HTTP/ConnectRPC requests handled.\n")
		fmt.Fprintf(w, "# TYPE edgemesh_gateway_requests_total counter\n")
		fmt.Fprintf(w, "edgemesh_gateway_requests_total %d\n", m.RequestsTotal.Load())
		fmt.Fprintf(w, "# HELP edgemesh_inspections_ingested_total Total unique mobile inspections committed to PostgreSQL.\n")
		fmt.Fprintf(w, "# TYPE edgemesh_inspections_ingested_total counter\n")
		fmt.Fprintf(w, "edgemesh_inspections_ingested_total %d\n", m.InspectionsIngestedTotal.Load())
		fmt.Fprintf(w, "# HELP edgemesh_escalations_published_total Total ambiguous ROI escalations published to NATS JetStream.\n")
		fmt.Fprintf(w, "# TYPE edgemesh_escalations_published_total counter\n")
		fmt.Fprintf(w, "edgemesh_escalations_published_total %d\n", m.EscalationsPublishedTotal.Load())
		fmt.Fprintf(w, "# HELP edgemesh_telemetry_samples_total Total edge hardware telemetry samples ingested.\n")
		fmt.Fprintf(w, "# TYPE edgemesh_telemetry_samples_total counter\n")
		fmt.Fprintf(w, "edgemesh_telemetry_samples_total %d\n", m.TelemetrySamplesTotal.Load())
	}
}

// HealthHandler checks PostgreSQL, NATS JetStream, and Silo S3 readiness.
func HealthHandler(store repo.Store, eventBus bus.EventPublisher, signer storage.CropSigner) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		ctx, cancel := context.WithTimeout(r.Context(), 3*time.Second)
		defer cancel()

		checks := map[string]string{
			"postgres": "ok",
			"nats":     "ok",
			"storage":  "ok",
		}
		healthy := true

		if err := store.Ping(ctx); err != nil {
			checks["postgres"] = err.Error()
			healthy = false
		}
		if eventBus != nil {
			if err := eventBus.Ping(); err != nil {
				checks["nats"] = err.Error()
				healthy = false
			}
		}
		if signer != nil {
			if err := signer.Ping(ctx); err != nil {
				checks["storage"] = err.Error()
				healthy = false
			}
		}

		status := http.StatusOK
		state := "ok"
		if !healthy {
			status = http.StatusServiceUnavailable
			state = "degraded"
		}
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(status)
		_ = json.NewEncoder(w).Encode(map[string]any{
			"status":    state,
			"service":   "edgemesh-gateway-go",
			"timestamp": time.Now().UTC().Format(time.RFC3339),
			"checks":    checks,
		})
	}
}

// CORSMiddleware enables browser connect-web calls from configured Next.js origins.
func CORSMiddleware(allowedOrigins []string, next http.Handler) http.Handler {
	allowAll := false
	allowed := make(map[string]struct{}, len(allowedOrigins))
	for _, origin := range allowedOrigins {
		if origin == "*" {
			allowAll = true
		} else {
			allowed[strings.TrimRight(origin, "/")] = struct{}{}
		}
	}

	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		origin := strings.TrimRight(r.Header.Get("Origin"), "/")
		if origin != "" {
			_, ok := allowed[origin]
			if allowAll || ok {
				w.Header().Set("Access-Control-Allow-Origin", origin)
				w.Header().Add("Vary", "Origin")
				w.Header().Set("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
				w.Header().Set("Access-Control-Allow-Headers", "Authorization, Content-Type, Connect-Protocol-Version, Connect-Timeout-Ms, X-User-Agent")
				w.Header().Set("Access-Control-Expose-Headers", "Connect-Protocol-Version")
			}
		}
		if r.Method == http.MethodOptions {
			w.WriteHeader(http.StatusNoContent)
			return
		}
		next.ServeHTTP(w, r)
	})
}

// RequestLogger logs structured request method, path, status, and duration in milliseconds.
func RequestLogger(logger *slog.Logger, metrics *Metrics, next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		if metrics != nil {
			metrics.RequestsTotal.Add(1)
		}
		rec := &statusRecorder{ResponseWriter: w, status: http.StatusOK}
		next.ServeHTTP(rec, r)
		if logger != nil && r.URL.Path != "/healthz" {
			logger.Info("http_request",
				"method", r.Method,
				"path", r.URL.Path,
				"status", rec.status,
				"latency_ms", float64(time.Since(start).Microseconds())/1000.0,
			)
		}
	})
}

type statusRecorder struct {
	http.ResponseWriter
	status int
}

func (r *statusRecorder) WriteHeader(code int) {
	r.status = code
	r.ResponseWriter.WriteHeader(code)
}

func (r *statusRecorder) Flush() {
	if flusher, ok := r.ResponseWriter.(http.Flusher); ok {
		flusher.Flush()
	}
}
