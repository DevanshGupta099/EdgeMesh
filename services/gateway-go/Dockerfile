# syntax=docker/dockerfile:1

# ==================== STAGE 1: BUILD & TEST ====================
FROM golang:1.24-alpine AS builder

WORKDIR /src
RUN apk add --no-cache ca-certificates git

COPY go.mod ./
COPY . .

# Resolve module graph, execute unit tests, and build a static Linux binary.
RUN go mod tidy && \
    go test -v ./... && \
    CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -ldflags="-s -w" -o /out/gateway ./cmd/gateway

# ==================== STAGE 2: MINIMAL RUNTIME ====================
FROM alpine:3.21

RUN apk add --no-cache ca-certificates wget && \
    adduser -D -H -u 10001 edgemesh

WORKDIR /app
COPY --from=builder /out/gateway /app/gateway

USER edgemesh
EXPOSE 8080

HEALTHCHECK --interval=10s --timeout=3s --start-period=5s --retries=5 \
  CMD wget -qO- http://127.0.0.1:8080/healthz || exit 1

ENTRYPOINT ["/app/gateway"]
