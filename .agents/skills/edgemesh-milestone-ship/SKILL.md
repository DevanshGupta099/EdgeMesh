---
name: edgemesh-milestone-ship
description: >-
  Executes the EdgeMesh pre-commit and milestone shipping checklist: verifies
  no secrets or gitignored artifacts are staged, ensures docs/SETUP.md and
  docs/ROADMAP.md match the code, validates tests and linters, and prepares a
  clean conventional commit and push to origin/main. Use before committing or
  finishing any EdgeMesh milestone.
---

# EdgeMesh Milestone Shipping Checklist

Run all commands from the **repository root** (never from a subdirectory like `proto/` or `mobile/`).

## Steps

1. **Inspect Working Tree & Scope Isolation:**
   ```bash
   git status
   git diff --stat
   ```
   Verify only files intended for the current milestone are staged. If `/mobile` and backend/infra changes exist together, split them into clean, focused commits unless explicitly shipping both.

2. **Secret & Gitignore Safety Check:**
   Confirm NONE of the following are tracked or staged:
   - `.env`, `.env.local`, `mobile/local.properties`
   - Real API keys (`GEMINI_API_KEY`, Supabase service keys, production `JWT_SECRET`)
   - Build outputs (`node_modules/`, `.next/`, `.venv/`, `mobile/*/build/`, `*.pt`, `*.onnx`)

3. **Documentation & Portability Sync:**
   Verify these files reflect every change in the milestone:
   - `docs/SETUP.md` — Any new CLI tool, env var, port, Docker service, or gitignored artifact is documented with fresh-machine setup steps.
   - `.env.example` — Every new env var has a safe dev placeholder.
   - `docs/CONTRACT.md` — Matches `proto/edgemesh/v1/*.proto` and `infra/sql/*.sql`.
   - `docs/ROADMAP.md` — Completed checkboxes updated accurately.
   - `docs/adr/` — New architectural decisions recorded if stack/design changed.

4. **Run Available Verification Gates:**
   - Protobuf (if `buf` installed): `cd proto && buf lint` (then `cd ..`).
   - Infra (if Docker changed): `docker compose -f infra/docker-compose.yml config --quiet` + health probes.
   - Mobile (if `/mobile` changed): `:shared:testAndroidHostTest :androidApp:assembleDebug --no-daemon`.
   - Go / Python / Web tests (once those services exist in Milestones 9+).

5. **Commit & Push with Conventional Commit Format:**
   Use scopes `mobile`, `proto`, `infra`, `gateway`, `worker`, `web`, `mlops`, or `docs`:
   ```bash
   git add <explicit-paths>
   git commit -m "<type>(<scope>): <concise summary>"
   git push origin main
   git rev-parse --short HEAD
   ```

## Validation

- `git status` shows a clean working tree (or only intentionally deferred changes).
- `git log -1 --stat` confirms zero secrets or build artifacts entered the commit.
- Remote `origin/main` is up to date and GitHub Actions CI passes.
